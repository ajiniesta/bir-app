package bir.app.api.service;

import bir.app.api.controller.MockExamAttemptController;
import bir.app.api.dto.AnswerRequest;
import bir.app.api.dto.BulkAnswerRequest;
import bir.app.api.dto.MockExamAttemptResponse;
import bir.app.api.entity.AppUser;
import bir.app.api.entity.ExamType;
import bir.app.api.entity.MockExam;
import bir.app.api.entity.MockExamAttempt;
import bir.app.api.entity.Question;
import bir.app.api.entity.UserRole;
import bir.app.api.repository.MockExamAttemptRepository;
import bir.app.api.support.TestData;
import io.micronaut.security.authentication.Authentication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("MockExamAttemptService & Controller - Guardado masivo de respuestas (OMR)")
class MockExamAttemptBulkTest {

    @Mock
    MockExamAttemptRepository attemptRepository;
    @Mock
    MockExamService mockExamService;
    @Mock
    AppUserService appUserService;
    @Mock
    UserQuestionStatusService userQuestionStatusService;

    MockExamAttemptService service;

    @BeforeEach
    void setUp() {
        service = new MockExamAttemptService(attemptRepository, mockExamService, appUserService, userQuestionStatusService);
    }

    private MockExamAttempt startExamWithQuestions(int count) {
        ExamType mir = TestData.examType(1L, "MIR", "MIR");
        AppUser demo = TestData.user(1L, "demo", UserRole.USER);
        Question[] questions = new Question[count];
        for (int i = 0; i < count; i++) {
            questions[i] = TestData.question((long) (i + 1), "Pregunta " + (i + 1), mir,
                    TestData.option("A", "Opción A", i % 2 == 0),
                    TestData.option("B", "Opción B", i % 2 != 0),
                    TestData.option("C", "Opción C", false),
                    TestData.option("D", "Opción D", false));
        }

        MockExam exam = TestData.mockExam(10L, "Simulacro OMR", mir, questions);
        when(mockExamService.requireVisible("demo", 10L)).thenReturn(exam);
        when(appUserService.requireByUsername("demo")).thenReturn(demo);

        final MockExamAttempt[] holder = new MockExamAttempt[1];
        when(attemptRepository.save(any(MockExamAttempt.class))).thenAnswer(invocation -> {
            MockExamAttempt saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(77L);
            }
            holder[0] = saved;
            return saved;
        });

        service.start("demo", 10L);
        when(attemptRepository.findDetailedByIdAndUsername(77L, "demo"))
                .thenAnswer(inv -> Optional.ofNullable(holder[0]));
        return holder[0];
    }

    @Test
    @DisplayName("guarda hasta 210 respuestas de una sola vez dejando el intento en curso y sin revelar respuestas")
    void answerBulkSaves210AnswersLeavingAttemptInProgress() {
        startExamWithQuestions(210);

        List<AnswerRequest> answers = new ArrayList<>();
        String[] letters = {"A", "B", "C", "D"};
        for (int pos = 1; pos <= 205; pos++) {
            answers.add(new AnswerRequest(pos, letters[(pos - 1) % 4]));
        }

        MockExamAttemptResponse response = service.answerBulk("demo", 77L, new BulkAnswerRequest(answers, true));

        assertThat(response.finished()).isFalse();
        assertThat(response.finishedAt()).isNull();
        assertThat(response.totalQuestions()).isEqualTo(210);
        assertThat(response.answeredCount()).isEqualTo(205);
        assertThat(response.correctCount()).isZero();
        assertThat(response.items().get(0).answered()).isTrue();
        assertThat(response.items().get(0).selectedLetter()).isEqualTo("A");
        assertThat(response.items().get(0).correct()).isNull();
        assertThat(response.items().get(0).correctLetter()).isNull();
        assertThat(response.items().get(209).answered()).isFalse();
        assertThat(response.items().get(209).selectedLetter()).isNull();

        // 1 save en start() + 1 único save en answerBulk()
        verify(attemptRepository, times(2)).save(any(MockExamAttempt.class));
    }

    @Test
    @DisplayName("reemplaza respuestas previas cuando replaceExisting es true y conserva previas cuando es false")
    void answerBulkHandlesReplaceExistingFlag() {
        startExamWithQuestions(5);

        // Primero responde 1=A, 2=B, 3=C
        service.answerBulk("demo", 77L, new BulkAnswerRequest(List.of(
                new AnswerRequest(1, "A"),
                new AnswerRequest(2, "B"),
                new AnswerRequest(3, "C")
        ), true));

        // Con replaceExisting=false actualiza la 2 y añade la 4, conservando 1 y 3
        MockExamAttemptResponse merged = service.answerBulk("demo", 77L, new BulkAnswerRequest(List.of(
                new AnswerRequest(2, "D"),
                new AnswerRequest(4, "A")
        ), false));
        assertThat(merged.answeredCount()).isEqualTo(4);
        assertThat(merged.items().get(0).selectedLetter()).isEqualTo("A");
        assertThat(merged.items().get(1).selectedLetter()).isEqualTo("D");
        assertThat(merged.items().get(2).selectedLetter()).isEqualTo("C");
        assertThat(merged.items().get(3).selectedLetter()).isEqualTo("A");

        // Con replaceExisting=true deja solo las enviadas en el nuevo lote (1=B) y limpia el resto
        MockExamAttemptResponse replaced = service.answerBulk("demo", 77L, new BulkAnswerRequest(List.of(
                new AnswerRequest(1, "b")
        ), true));
        assertThat(replaced.answeredCount()).isEqualTo(1);
        assertThat(replaced.items().get(0).selectedLetter()).isEqualTo("B");
        assertThat(replaced.items().get(1).answered()).isFalse();
        assertThat(replaced.items().get(1).selectedLetter()).isNull();
        assertThat(replaced.items().get(2).answered()).isFalse();
    }

    @Test
    @DisplayName("rechaza guardado masivo si el intento ya está entregado")
    void answerBulkRejectsFinishedAttempt() {
        startExamWithQuestions(3);
        service.finish("demo", 77L);

        assertThatThrownBy(() -> service.answerBulk("demo", 77L, new BulkAnswerRequest(
                List.of(new AnswerRequest(1, "A")), true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ya ha sido entregado");
    }

    @Test
    @DisplayName("rechaza posiciones fuera de rango en simulacros de menos de 210 preguntas, duplicadas o letras inválidas")
    void answerBulkValidatesPositionsAndLetters() {
        startExamWithQuestions(10);

        // Posición > N (11 en un simulacro de 10 preguntas) -> 404
        assertThatThrownBy(() -> service.answerBulk("demo", 77L, new BulkAnswerRequest(
                List.of(new AnswerRequest(11, "A")), true)))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("Pregunta no encontrada");

        // Posición duplicada en el mismo lote -> 400
        assertThatThrownBy(() -> service.answerBulk("demo", 77L, new BulkAnswerRequest(
                List.of(new AnswerRequest(1, "A"), new AnswerRequest(1, "B")), true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("duplicada");

        // Letra inexistente -> 400
        assertThatThrownBy(() -> service.answerBulk("demo", 77L, new BulkAnswerRequest(
                List.of(new AnswerRequest(1, "E")), true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Opción no válida");
    }

    @Test
    @DisplayName("MockExamAttemptController.answerBulk delega en MockExamAttemptService")
    void controllerDelegatesAnswerBulk() {
        MockExamAttemptService mockedService = mock(MockExamAttemptService.class);
        MockExamAttemptController controller = new MockExamAttemptController(mockedService);
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn("demo");

        BulkAnswerRequest request = new BulkAnswerRequest(List.of(new AnswerRequest(1, "A")), true);
        MockExamAttemptResponse expected = mock(MockExamAttemptResponse.class);
        when(mockedService.answerBulk("demo", 77L, request)).thenReturn(expected);

        MockExamAttemptResponse result = controller.answerBulk(auth, 77L, request);

        assertThat(result).isSameAs(expected);
        verify(mockedService).answerBulk("demo", 77L, request);
    }
}
