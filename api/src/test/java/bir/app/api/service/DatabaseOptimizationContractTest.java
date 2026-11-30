package bir.app.api.service;

import bir.app.api.dto.CreateFreeSessionRequest;
import bir.app.api.dto.CreateReviewSessionRequest;
import bir.app.api.entity.AppUser;
import bir.app.api.entity.ExamType;
import bir.app.api.entity.ProposalStatus;
import bir.app.api.entity.Question;
import bir.app.api.entity.UserRole;
import bir.app.api.repository.AnswerProposalRepository;
import bir.app.api.repository.AppUserRepository;
import bir.app.api.repository.ExamTypeRepository;
import bir.app.api.repository.FreeSessionRepository;
import bir.app.api.repository.MockExamAttemptItemRepository;
import bir.app.api.repository.MockExamAttemptRepository;
import bir.app.api.repository.MockExamRepository;
import bir.app.api.repository.QuestionRepository;
import bir.app.api.repository.ReviewSessionItemRepository;
import bir.app.api.repository.ReviewSessionRepository;
import bir.app.api.repository.SessionItemRepository;
import bir.app.api.repository.UserQuestionStatusRepository;
import bir.app.api.support.TestData;
import io.micronaut.data.model.Page;
import io.micronaut.data.model.Pageable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Contratos TDD de optimización de acceso a base de datos:
 * garantiza que las pantallas críticas no hidraten tablas enteras en memoria,
 * no disparen LIKE '%%' sobre columnas TEXT cuando no hay filtro de texto,
 * y no carguen colecciones hijas innecesarias.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DatabaseOptimizationContractTest")
class DatabaseOptimizationContractTest {

    @Mock QuestionRepository questionRepository;
    @Mock ExamTypeRepository examTypeRepository;
    @Mock MockExamRepository mockExamRepository;
    @Mock MockExamAttemptRepository mockExamAttemptRepository;
    @Mock MockExamAttemptItemRepository mockExamAttemptItemRepository;
    @Mock FreeSessionRepository freeSessionRepository;
    @Mock SessionItemRepository sessionItemRepository;
    @Mock ReviewSessionRepository reviewSessionRepository;
    @Mock ReviewSessionItemRepository reviewSessionItemRepository;
    @Mock UserQuestionStatusRepository userQuestionStatusRepository;
    @Mock AnswerProposalRepository answerProposalRepository;
    @Mock AppUserRepository appUserRepository;
    @Mock AppUserService appUserService;
    @Mock AccessControlService accessControlService;
    @Mock UserQuestionStatusService userQuestionStatusService;

    @Test
    @DisplayName("QuestionService.search envía patrón vacío '' cuando q es nulo o blanco para cortocircuitar LIKE sobre TEXT")
    void questionSearchShortCircuitsEmptyTextFilter() {
        QuestionService questionService = new QuestionService(
                questionRepository, examTypeRepository, mockExamRepository, accessControlService);
        ExamType mir = TestData.examType(1L, "MIR", "MIR");
        Question q = TestData.question(1L, "Enunciado", mir, TestData.option("A", "A", true));
        lenient().when(questionRepository.search(anyString(), anyString(), anyString(), anyString(), any(Pageable.class)))
                .thenReturn(Page.of(List.of(q), Pageable.from(0, 20), 1L));

        questionService.search(1, 20, "   ", "MIR", null, null);

        // No debe pasar "%%" cuando no hay búsqueda por texto
        verify(questionRepository, never()).search(anyString(), anyString(), anyString(), eq("%%"), any(Pageable.class));
        verify(questionRepository).search(eq("MIR"), eq(""), eq(""), eq(""), any(Pageable.class));
    }

    @Test
    @DisplayName("StatisticsService.overview agrega en SQL y jamás invoca findAllAnswered ni findAnsweredByUsername")
    void statisticsOverviewNeverLoadsRawItemEntitiesIntoMemory() {
        StatisticsService statisticsService = new StatisticsService(
                freeSessionRepository,
                sessionItemRepository,
                mockExamAttemptRepository,
                mockExamAttemptItemRepository,
                reviewSessionItemRepository,
                questionRepository,
                accessControlService);

        lenient().when(accessControlService.hasGlobalBankAccess("admin")).thenReturn(true);
        lenient().when(questionRepository.findDistinctCategories()).thenReturn(List.of("Anatomía"));

        statisticsService.overview("admin");

        verify(sessionItemRepository, never()).findAnsweredByUsername(anyString());
        verify(sessionItemRepository, never()).findAllAnswered();
        verify(mockExamAttemptItemRepository, never()).findAnsweredFinishedByUsername(anyString());
        verify(mockExamAttemptItemRepository, never()).findAllAnsweredFinished();
        verify(reviewSessionItemRepository, never()).findAnsweredByUsername(anyString());
        verify(reviewSessionItemRepository, never()).findAllAnswered();
    }

    @Test
    @DisplayName("StatisticsService.questionStats agrega en SQL y jamás carga listas completas de entidades por pregunta")
    void questionStatsNeverLoadsRawItemLists() {
        StatisticsService statisticsService = new StatisticsService(
                freeSessionRepository,
                sessionItemRepository,
                mockExamAttemptRepository,
                mockExamAttemptItemRepository,
                reviewSessionItemRepository,
                questionRepository,
                accessControlService);

        when(questionRepository.existsById(42L)).thenReturn(true);

        statisticsService.questionStats(42L, "demo");

        verify(sessionItemRepository, never()).findAnsweredByQuestionId(42L);
        verify(mockExamAttemptItemRepository, never()).findAnsweredFinishedByQuestionId(42L);
        verify(reviewSessionItemRepository, never()).findAnsweredByQuestionId(42L);
    }

    @Test
    @DisplayName("ReviewSessionService.filters consulta categorías y tags distintos en SQL sin hidratar entidades Question")
    void reviewFiltersNeverLoadsFullQuestionEntities() {
        ReviewSessionService reviewService = new ReviewSessionService(
                reviewSessionRepository, questionRepository, examTypeRepository,
                appUserService, accessControlService, userQuestionStatusService);

        lenient().when(accessControlService.hasGlobalBankAccess("admin")).thenReturn(true);

        reviewService.filters("admin", null);

        verify(questionRepository, never()).findAll();
        verify(questionRepository, never()).findByExamTypeCode(anyString());
    }

    @Test
    @DisplayName("FreeSessionService.create selecciona IDs jugables sin cargar todo el banco con findAll/findByExamTypeCode")
    void freeSessionCreateSelectsPlayableIdsInsteadOfFullBank() {
        FreeSessionService freeService = new FreeSessionService(
                freeSessionRepository, sessionItemRepository, questionRepository,
                examTypeRepository, appUserService, accessControlService, userQuestionStatusService);

        ExamType mir = TestData.examType(1L, "MIR", "MIR");
        AppUser demo = TestData.user(1L, "demo", UserRole.ADMIN);
        Question q1 = TestData.question(10L, "Pregunta 10", mir, TestData.option("A", "Opción A", true));

        when(appUserService.requireByUsername("demo")).thenReturn(demo);
        when(examTypeRepository.findByCode("MIR")).thenReturn(Optional.of(mir));
        lenient().when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(true);
        lenient().when(questionRepository.findByIdIn(any())).thenReturn(List.of(q1));
        lenient().when(freeSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        try {
            freeService.create("demo", new CreateFreeSessionRequest("MIR", null, null, 1));
        } catch (IllegalArgumentException ignored) {
            // En Red Phase podría fallar o cargar findByExamTypeCode; lo que verificamos es que NUNCA llame a findByExamTypeCode
        }

        verify(questionRepository, never()).findByExamTypeCode(anyString());
        verify(questionRepository, never()).findAll();
    }

    @Test
    @DisplayName("ReviewSessionService.create selecciona IDs jugables sin cargar todo el banco con findByExamTypeCode")
    void reviewSessionCreateSelectsPlayableIdsInsteadOfFullBank() {
        ReviewSessionService reviewService = new ReviewSessionService(
                reviewSessionRepository, questionRepository, examTypeRepository,
                appUserService, accessControlService, userQuestionStatusService);

        ExamType mir = TestData.examType(1L, "MIR", "MIR");
        AppUser demo = TestData.user(1L, "demo", UserRole.ADMIN);
        when(appUserService.requireByUsername("demo")).thenReturn(demo);
        when(examTypeRepository.findByCode("MIR")).thenReturn(Optional.of(mir));
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(true);

        try {
            reviewService.create("demo", new CreateReviewSessionRequest("MIR", List.of(), List.of()));
        } catch (IllegalArgumentException ignored) {
        }

        verify(questionRepository, never()).findByExamTypeCode(anyString());
        verify(questionRepository, never()).findAll();
    }

    @Test
    @DisplayName("MockExamService.listFor usa cabeceras sin LEFT JOIN FETCH m.questions ni LEFT JOIN FETCH a.items")
    void mockExamListUsesHeaderCountersWithoutFetchingChildCollections() {
        MockExamService mockExamService = new MockExamService(
                mockExamRepository, mockExamAttemptRepository, questionRepository,
                examTypeRepository, appUserService, accessControlService);

        when(accessControlService.hasGlobalBankAccess("admin")).thenReturn(true);

        var result = mockExamService.listFor("admin");

        assertThat(result).isEmpty();
        verify(mockExamRepository, never()).findAllWithQuestions();
    }

    @Test
    @DisplayName("AnswerProposalService.listForReview delega el filtro de examType a SQL en lugar de traer todas con findOrdered()")
    void answerProposalReviewDelegatesExamTypeFilterToSql() {
        QuestionService questionService = new QuestionService(
                questionRepository, examTypeRepository, mockExamRepository, accessControlService);
        AnswerProposalService proposalService = new AnswerProposalService(
                answerProposalRepository, questionRepository, freeSessionRepository,
                mockExamAttemptRepository, reviewSessionRepository, appUserService, questionService);

        proposalService.listForReview("PENDING", "MIR");

        verify(answerProposalRepository, never()).findOrderedByStatus(ProposalStatus.PENDING);
        verify(answerProposalRepository, never()).findOrdered();
    }

    @Test
    @DisplayName("Opción 3 JSONB: MockExamAttemptItemOption ya no es entidad JPA y MockExamAttemptItem.options persiste en columna options_json JSONB sin @OneToMany")
    void mockExamAttemptOptionsAreCompactedToJsonbColumnWithoutChildTable() throws NoSuchFieldException {
        assertThat(bir.app.api.entity.MockExamAttemptItemOption.class.isAnnotationPresent(jakarta.persistence.Entity.class))
                .as("MockExamAttemptItemOption no debe ser una tabla/entidad JPA independiente")
                .isFalse();

        var optionsField = bir.app.api.entity.MockExamAttemptItem.class.getDeclaredField("options");
        assertThat(optionsField.isAnnotationPresent(jakarta.persistence.OneToMany.class))
                .as("MockExamAttemptItem.options no debe tener relación @OneToMany")
                .isFalse();

        var column = optionsField.getAnnotation(jakarta.persistence.Column.class);
        assertThat(column).isNotNull();
        assertThat(column.name()).isEqualTo("options_json");
        assertThat(column.columnDefinition()).isEqualToIgnoringCase("jsonb");

        var jdbcType = optionsField.getAnnotation(org.hibernate.annotations.JdbcTypeCode.class);
        assertThat(jdbcType).isNotNull();
        assertThat(jdbcType.value()).isEqualTo(org.hibernate.type.SqlTypes.JSON);
    }

    @Test
    @DisplayName("Producción GraalVM: BirAppApi registra en @TypeHint todas las entidades JPA actuales y String[]")
    void birAppApiRegistersAllEntitiesInGraalVmTypeHint() {
        var typeHint = bir.app.api.BirAppApi.class.getAnnotation(io.micronaut.core.annotation.TypeHint.class);
        assertThat(typeHint).isNotNull();
        assertThat(typeHint.value()).contains(
                bir.app.api.entity.ReviewSession.class,
                bir.app.api.entity.ReviewSessionItem.class,
                bir.app.api.entity.UserQuestionStatus.class,
                bir.app.api.entity.QuestionLearningStatus.class,
                String[].class
        );
    }
}
