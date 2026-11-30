package bir.app.api.service;

import bir.app.api.dto.AnswerRequest;
import bir.app.api.dto.CreateReviewSessionRequest;
import bir.app.api.dto.FreeSessionResponse;
import bir.app.api.dto.ReviewFiltersResponse;
import bir.app.api.dto.ReviewSessionResponse;
import bir.app.api.dto.ReviewSessionSummaryResponse;
import bir.app.api.dto.StatsOverviewResponse;
import bir.app.api.entity.AppUser;
import bir.app.api.entity.ExamType;
import bir.app.api.entity.Question;
import bir.app.api.entity.QuestionLearningStatus;
import bir.app.api.entity.ReviewSession;
import bir.app.api.entity.ReviewSessionItem;
import bir.app.api.entity.UserRole;
import bir.app.api.exception.ForbiddenException;
import bir.app.api.repository.ExamTypeRepository;
import bir.app.api.repository.QuestionRepository;
import bir.app.api.repository.ReviewSessionRepository;
import bir.app.api.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ReviewSessionService")
class ReviewSessionServiceTest {

    @Mock
    ReviewSessionRepository reviewSessionRepository;
    @Mock
    QuestionRepository questionRepository;
    @Mock
    ExamTypeRepository examTypeRepository;
    @Mock
    AppUserService appUserService;
    @Mock
    AccessControlService accessControlService;
    @Mock
    UserQuestionStatusService userQuestionStatusService;

    ReviewSessionService service;

    @BeforeEach
    void setUp() {
        service = new ReviewSessionService(
                reviewSessionRepository,
                questionRepository,
                examTypeRepository,
                appUserService,
                accessControlService,
                userQuestionStatusService);
    }

    private static Question question(long id, ExamType examType, String category, String tag) {
        Question question = TestData.question(id, "Pregunta " + id, examType,
                TestData.option("A", "Opción A", true),
                TestData.option("B", "Opción B", false));
        question.setCategory(category);
        question.setTag(tag);
        question.setExplanation("Explicación " + id);
        return question;
    }

    private static ReviewSession reviewSession(Long id, AppUser user, ExamType examType,
                                               String categories, String tags, Question... questions) {
        ReviewSession session = new ReviewSession();
        session.setId(id);
        session.setUser(user);
        session.setExamType(examType);
        session.setCategories(categories);
        session.setTags(tags);
        List<ReviewSessionItem> items = new ArrayList<>();
        for (int i = 0; i < questions.length; i++) {
            ReviewSessionItem item = new ReviewSessionItem();
            item.setSession(session);
            item.setQuestion(questions[i]);
            item.setPosition(i + 1);
            items.add(item);
        }
        session.setItems(items);
        return session;
    }

    private void stubSavedSession() {
        lenient().when(reviewSessionRepository.save(any(ReviewSession.class))).thenAnswer(invocation -> {
            ReviewSession session = invocation.getArgument(0);
            if (session.getId() == null) {
                session.setId(100L);
            }
            return session;
        });
    }

    @Test
    @DisplayName("create falla si examTypeCode es nulo o vacío")
    void createRequiresExamTypeCode() {
        assertThatThrownBy(() -> service.create("demo",
                new CreateReviewSessionRequest(null, List.of(), List.of())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("El banco de preguntas es obligatorio");

        assertThatThrownBy(() -> service.create("demo",
                new CreateReviewSessionRequest("   ", List.of(), List.of())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("El banco de preguntas es obligatorio");

        verify(reviewSessionRepository, never()).save(any(ReviewSession.class));
    }

    @Test
    @DisplayName("un USER sin bancos asignados recibe 403 ForbiddenException al crear repaso")
    void createForbiddenWhenUserHasNoBanks() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        lenient().when(appUserService.requireByUsername("demo"))
                .thenReturn(TestData.user(1L, "demo", UserRole.USER));
        lenient().when(examTypeRepository.findByCode("MIR")).thenReturn(Optional.of(mir));
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(false);
        when(accessControlService.allowedBankCodes("demo")).thenReturn(Set.of());

        assertThatThrownBy(() -> service.create("demo",
                new CreateReviewSessionRequest("MIR", List.of(), List.of())))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("ningún banco");

        verify(reviewSessionRepository, never()).save(any(ReviewSession.class));
    }

    @Test
    @DisplayName("un USER no puede crear un repaso en un banco no asignado")
    void createForbiddenForUnassignedBank() {
        ExamType bir = TestData.examType(2L, "BIR", "Biólogo Interno Residente");
        lenient().when(appUserService.requireByUsername("demo"))
                .thenReturn(TestData.user(1L, "demo", UserRole.USER));
        when(examTypeRepository.findByCode("BIR")).thenReturn(Optional.of(bir));
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(false);
        when(accessControlService.allowedBankCodes("demo")).thenReturn(Set.of("MIR"));

        assertThatThrownBy(() -> service.create("demo",
                new CreateReviewSessionRequest("BIR", List.of(), List.of())))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("No tienes acceso al banco");

        verify(questionRepository, never()).findPlayableIdsForReview(any(), anyBoolean(), anyCollection(), anyString());
    }

    @Test
    @DisplayName("crea un repaso filtrando IDs en SQL por múltiples categorías y múltiples tags, e hidrata solo el primer ítem")
    void createFiltersByMultipleCategoriesAndTagsAndStartsWithOneItem() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        Question match1 = question(1L, mir, "Anatomía", "Tema 1, Huesos");
        Question match2 = question(2L, mir, "Fisiología", "Corazón, Tema 2");

        when(appUserService.requireByUsername("demo"))
                .thenReturn(TestData.user(1L, "demo", UserRole.USER));
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(true);
        when(examTypeRepository.findByCode("MIR")).thenReturn(Optional.of(mir));
        when(questionRepository.findPlayableIdsForReview(
                eq(1L),
                eq(true),
                eq(List.of("anatomía", "fisiología")),
                eq("tema 1\ntema 2")))
                .thenReturn(List.of(1L, 2L));
        lenient().when(questionRepository.findById(1L)).thenReturn(Optional.of(match1));
        lenient().when(questionRepository.findById(2L)).thenReturn(Optional.of(match2));
        stubSavedSession();

        ReviewSessionResponse response = service.create("demo",
                new CreateReviewSessionRequest("MIR",
                        List.of("Anatomía", "Fisiología"),
                        List.of("Tema 1", "Tema 2")));

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.examTypeCode()).isEqualTo("MIR");
        assertThat(response.categories()).containsExactly("Anatomía", "Fisiología");
        assertThat(response.tags()).containsExactly("Tema 1", "Tema 2");
        assertThat(response.totalMatchingQuestions()).isEqualTo(2);
        assertThat(response.answeredCount()).isZero();
        assertThat(response.correctCount()).isZero();
        assertThat(response.accuracy()).isZero();
        assertThat(response.hasMoreQuestions()).isTrue();
        assertThat(response.finished()).isFalse();
        assertThat(response.items()).hasSize(1);

        FreeSessionResponse.Item firstItem = response.items().get(0);
        assertThat(firstItem.position()).isEqualTo(1);
        assertThat(firstItem.questionId()).isIn(1L, 2L);
        assertThat(firstItem.answered()).isFalse();
        assertThat(firstItem.selectedLetter()).isNull();
        assertThat(firstItem.correct()).isNull();
        assertThat(firstItem.correctLetter()).isNull();
        assertThat(firstItem.explanation()).isNull();
    }

    @Test
    @DisplayName("create falla si ninguna pregunta cumple el filtro seleccionado")
    void createThrowsWhenNoQuestionsMatchFilter() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        when(appUserService.requireByUsername("demo"))
                .thenReturn(TestData.user(1L, "demo", UserRole.USER));
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(true);
        when(examTypeRepository.findByCode("MIR")).thenReturn(Optional.of(mir));
        when(questionRepository.findPlayableIdsForReview(
                eq(1L), eq(true), eq(List.of("pediatría")), eq("")))
                .thenReturn(List.of());

        assertThatThrownBy(() -> service.create("demo",
                new CreateReviewSessionRequest("MIR", List.of("Pediatría"), List.of())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No hay preguntas que coincidan con el filtro seleccionado");
    }

    @Test
    @DisplayName("answer revela correcta y explicación, actualiza contadores de cabecera y carga únicamente la siguiente pregunta")
    void answerRevealsCorrectionAndAppendsNextQuestionWhenAvailable() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        AppUser user = TestData.user(1L, "demo", UserRole.USER);
        Question q1 = question(1L, mir, "Anatomía", "Tema 1");
        Question q2 = question(2L, mir, "Fisiología", "Tema 2");

        ReviewSession session = reviewSession(10L, user, mir, null, null, q1);
        when(reviewSessionRepository.findById(10L)).thenReturn(Optional.of(session));
        when(questionRepository.findPlayableIdsForReview(eq(1L), eq(false), anyCollection(), eq("")))
                .thenReturn(List.of(1L, 2L));
        when(questionRepository.findById(2L)).thenReturn(Optional.of(q2));
        stubSavedSession();

        ReviewSessionResponse afterFirst = service.answer("demo", 10L, new AnswerRequest(1, "a"));

        assertThat(afterFirst.answeredCount()).isEqualTo(1);
        assertThat(afterFirst.correctCount()).isEqualTo(1);
        assertThat(session.getAnsweredCount()).isEqualTo(1);
        assertThat(session.getCorrectCount()).isEqualTo(1);
        assertThat(afterFirst.accuracy()).isEqualTo(100d);
        assertThat(afterFirst.hasMoreQuestions()).isTrue();
        assertThat(afterFirst.finished()).isFalse();
        assertThat(afterFirst.byCategory())
                .singleElement()
                .satisfies(cat -> {
                    assertThat(cat.category()).isEqualTo("Anatomía");
                    assertThat(cat.answered()).isEqualTo(1);
                    assertThat(cat.correct()).isEqualTo(1);
                    assertThat(cat.accuracy()).isEqualTo(100d);
                });

        assertThat(afterFirst.items()).hasSize(2);
        FreeSessionResponse.Item item1 = afterFirst.items().get(0);
        assertThat(item1.answered()).isTrue();
        assertThat(item1.selectedLetter()).isEqualTo("A");
        assertThat(item1.correct()).isTrue();
        assertThat(item1.correctLetter()).isEqualTo("A");
        assertThat(item1.explanation()).isEqualTo("Explicación 1");

        FreeSessionResponse.Item item2 = afterFirst.items().get(1);
        assertThat(item2.position()).isEqualTo(2);
        assertThat(item2.questionId()).isEqualTo(2L);
        assertThat(item2.answered()).isFalse();
        assertThat(item2.correctLetter()).isNull();
        assertThat(item2.explanation()).isNull();

        ReviewSessionResponse afterSecond = service.answer("demo", 10L, new AnswerRequest(2, "B"));

        assertThat(afterSecond.answeredCount()).isEqualTo(2);
        assertThat(afterSecond.correctCount()).isEqualTo(1);
        assertThat(session.getAnsweredCount()).isEqualTo(2);
        assertThat(session.getCorrectCount()).isEqualTo(1);
        assertThat(afterSecond.accuracy()).isEqualTo(50d);
        assertThat(afterSecond.hasMoreQuestions()).isFalse();
        assertThat(afterSecond.items()).hasSize(2);
        assertThat(afterSecond.byCategory())
                .extracting(StatsOverviewResponse.CategoryStats::category)
                .containsExactly("Anatomía", "Fisiología");
    }

    @Test
    @DisplayName("answer rechaza responder dos veces la misma posición, letra inválida o repaso ya finalizado")
    void answerValidatesDuplicateAnswerInvalidLetterAndFinishedSession() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        AppUser user = TestData.user(1L, "demo", UserRole.USER);
        Question q1 = question(1L, mir, "Anatomía", "Tema 1");
        ReviewSession session = reviewSession(10L, user, mir, null, null, q1);
        when(reviewSessionRepository.findById(10L)).thenReturn(Optional.of(session));

        assertThatThrownBy(() -> service.answer("demo", 10L, new AnswerRequest(1, "Z")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Opción no válida");

        session.getItems().get(0).setAnsweredAt(LocalDateTime.now());
        assertThatThrownBy(() -> service.answer("demo", 10L, new AnswerRequest(1, "A")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ya ha sido respondida");

        session.setFinishedAt(LocalDateTime.now());
        assertThatThrownBy(() -> service.answer("demo", 10L, new AnswerRequest(1, "A")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ya ha finalizado");
    }

    @Test
    @DisplayName("finish marca finished=true, elimina el ítem pendiente no respondido y recalcula contadores")
    void finishRemovesUnansweredItemAndMarksSessionFinished() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        AppUser user = TestData.user(1L, "demo", UserRole.USER);
        Question q1 = question(1L, mir, "Anatomía", "Tema 1");
        Question q2 = question(2L, mir, "Fisiología", "Tema 2");
        Question q3 = question(3L, mir, "Anatomía", "Tema 3");

        ReviewSession session = reviewSession(10L, user, mir, null, null, q1, q2, q3);
        ReviewSessionItem item1 = session.getItems().get(0);
        item1.setSelectedLetter("A");
        item1.setIsCorrect(true);
        item1.setAnsweredAt(LocalDateTime.now());

        ReviewSessionItem item2 = session.getItems().get(1);
        item2.setSelectedLetter("B");
        item2.setIsCorrect(false);
        item2.setAnsweredAt(LocalDateTime.now());

        when(reviewSessionRepository.findById(10L)).thenReturn(Optional.of(session));
        when(questionRepository.findPlayableIdsForReview(eq(1L), eq(false), anyCollection(), eq("")))
                .thenReturn(List.of(1L, 2L, 3L));
        stubSavedSession();

        ReviewSessionResponse finished = service.finish("demo", 10L);

        assertThat(finished.finished()).isTrue();
        assertThat(finished.hasMoreQuestions()).isFalse();
        assertThat(finished.answeredCount()).isEqualTo(2);
        assertThat(finished.correctCount()).isEqualTo(1);
        assertThat(session.getAnsweredCount()).isEqualTo(2);
        assertThat(session.getCorrectCount()).isEqualTo(1);
        assertThat(finished.accuracy()).isEqualTo(50d);
        assertThat(finished.items()).hasSize(2);
        assertThat(finished.byCategory())
                .extracting(StatsOverviewResponse.CategoryStats::category)
                .containsExactly("Anatomía", "Fisiología");
        verify(reviewSessionRepository).save(session);
    }

    @Test
    @DisplayName("listActive devuelve los repasos en curso usando los contadores de cabecera sin tocar items")
    void listActiveReturnsActiveReviewSessions() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        AppUser user = TestData.user(1L, "demo", UserRole.USER);

        ReviewSession session = new ReviewSession();
        session.setId(15L);
        session.setUser(user);
        session.setExamType(mir);
        session.setCategories("Anatomía");
        session.setTags("Tema 1\nTema 2");
        session.setAnsweredCount(1);
        session.setCorrectCount(1);

        when(reviewSessionRepository.findActiveByUsername("demo")).thenReturn(List.of(session));
        when(questionRepository.findPlayableIdsForReview(
                eq(1L), eq(true), eq(List.of("anatomía")), eq("tema 1\ntema 2")))
                .thenReturn(List.of(1L, 2L));

        List<ReviewSessionSummaryResponse> active = service.listActive("demo");

        assertThat(active).singleElement().satisfies(summary -> {
            assertThat(summary.id()).isEqualTo(15L);
            assertThat(summary.examTypeCode()).isEqualTo("MIR");
            assertThat(summary.categories()).containsExactly("Anatomía");
            assertThat(summary.tags()).containsExactly("Tema 1", "Tema 2");
            assertThat(summary.answeredCount()).isEqualTo(1);
            assertThat(summary.correctCount()).isEqualTo(1);
            assertThat(summary.totalMatchingQuestions()).isEqualTo(2);
            assertThat(summary.finished()).isFalse();
        });
    }

    @Test
    @DisplayName("filters devuelve categorías y tags distintos del banco indicado mediante proyecciones ligeras")
    void filtersReturnsDistinctCategoriesAndTagsForBank() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");

        when(examTypeRepository.findByCode("MIR")).thenReturn(Optional.of(mir));
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(false);
        when(accessControlService.allowedBankCodes("demo")).thenReturn(Set.of("MIR"));
        when(questionRepository.findPlayableDistinctCategoriesByExamTypeId(1L))
                .thenReturn(List.of("Fisiología", "Anatomía"));
        when(questionRepository.findPlayableDistinctRawTagsByExamTypeId(1L))
                .thenReturn(List.of("Corazón, Pulmón", "Huesos, Corazón"));

        ReviewFiltersResponse filters = service.filters("demo", "MIR");

        assertThat(filters.categories()).containsExactly("Anatomía", "Fisiología");
        assertThat(filters.tags()).containsExactly("Corazón", "Huesos", "Pulmón");
    }

    @Test
    @DisplayName("no permite acceder a un repaso de otro usuario")
    void getRejectsSessionOfAnotherUser() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        ReviewSession session = reviewSession(10L,
                TestData.user(2L, "otro", UserRole.USER), mir, null, null,
                question(1L, mir, "Anatomía", "Tema 1"));
        when(reviewSessionRepository.findById(10L)).thenReturn(Optional.of(session));

        assertThatThrownBy(() -> service.get("demo", 10L))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("Repaso no encontrado");
    }

    @Test
    @DisplayName("create con onlyDoubt=true filtra únicamente las preguntas que el usuario tiene en estado DOUBT")
    void createWithOnlyDoubtFiltersByUserDoubtQuestions() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        Question q2 = question(2L, mir, "Anatomía", "Tema 2");

        when(appUserService.requireByUsername("demo"))
                .thenReturn(TestData.user(1L, "demo", UserRole.USER));
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(true);
        when(examTypeRepository.findByCode("MIR")).thenReturn(Optional.of(mir));
        when(questionRepository.findPlayableIdsForReview(eq(1L), eq(false), anyCollection(), eq("")))
                .thenReturn(List.of(1L, 2L));
        when(questionRepository.findById(2L)).thenReturn(Optional.of(q2));
        when(userQuestionStatusService.findQuestionIdsByStatuses("demo", Set.of(QuestionLearningStatus.DOUBT)))
                .thenReturn(Set.of(2L));
        stubSavedSession();

        ReviewSessionResponse response = service.create("demo",
                new CreateReviewSessionRequest("MIR", List.of(), List.of(), true));

        assertThat(response.onlyDoubt()).isTrue();
        assertThat(response.onlyFailed()).isFalse();
        assertThat(response.totalMatchingQuestions()).isEqualTo(1);
        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.questionId()).isEqualTo(2L);
        });
    }

    @Test
    @DisplayName("create con onlyDoubt=true y onlyFailed=true incluye preguntas tanto en DOUBT como en FAILED")
    void createWithOnlyDoubtAndOnlyFailedIncludesBothStatuses() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        Question q2 = question(2L, mir, "Anatomía", "Tema 2");
        Question q3 = question(3L, mir, "Anatomía", "Tema 3");

        when(appUserService.requireByUsername("demo"))
                .thenReturn(TestData.user(1L, "demo", UserRole.USER));
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(true);
        when(examTypeRepository.findByCode("MIR")).thenReturn(Optional.of(mir));
        when(questionRepository.findPlayableIdsForReview(eq(1L), eq(false), anyCollection(), eq("")))
                .thenReturn(List.of(1L, 2L, 3L));
        lenient().when(questionRepository.findById(2L)).thenReturn(Optional.of(q2));
        lenient().when(questionRepository.findById(3L)).thenReturn(Optional.of(q3));
        when(userQuestionStatusService.findQuestionIdsByStatuses(
                "demo", Set.of(QuestionLearningStatus.DOUBT, QuestionLearningStatus.FAILED)))
                .thenReturn(Set.of(2L, 3L));
        stubSavedSession();

        ReviewSessionResponse response = service.create("demo",
                new CreateReviewSessionRequest("MIR", List.of(), List.of(), true, true));

        assertThat(response.onlyDoubt()).isTrue();
        assertThat(response.onlyFailed()).isTrue();
        assertThat(response.totalMatchingQuestions()).isEqualTo(2);
        assertThat(response.items().get(0).questionId()).isIn(2L, 3L);
    }

    @Test
    @DisplayName("answer registra el resultado en UserQuestionStatusService")
    void answerRecordsStatusInUserQuestionStatusService() {
        ExamType mir = TestData.examType(1L, "MIR", "Médico Interno Residente");
        AppUser user = TestData.user(1L, "demo", UserRole.USER);
        Question q1 = question(1L, mir, "Anatomía", "Tema 1");

        ReviewSession session = reviewSession(10L, user, mir, null, null, q1);
        when(reviewSessionRepository.findById(10L)).thenReturn(Optional.of(session));
        when(questionRepository.findPlayableIdsForReview(eq(1L), eq(false), anyCollection(), eq("")))
                .thenReturn(List.of(1L));
        stubSavedSession();

        service.answer("demo", 10L, new AnswerRequest(1, "A"));

        verify(userQuestionStatusService).recordAnswer(user, q1, true);
    }
}
