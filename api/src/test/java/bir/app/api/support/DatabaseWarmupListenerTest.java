package bir.app.api.support;

import bir.app.api.repository.ExamTypeRepository;
import bir.app.api.repository.MockExamRepository;
import bir.app.api.repository.QuestionRepository;
import bir.app.api.repository.ReviewSessionRepository;
import bir.app.api.repository.SessionItemRepository;
import bir.app.api.repository.UserQuestionStatusRepository;
import io.micronaut.data.model.Pageable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DatabaseWarmupListener")
class DatabaseWarmupListenerTest {

    @Mock ExamTypeRepository examTypeRepository;
    @Mock QuestionRepository questionRepository;
    @Mock UserQuestionStatusRepository userQuestionStatusRepository;
    @Mock MockExamRepository mockExamRepository;
    @Mock ReviewSessionRepository reviewSessionRepository;
    @Mock SessionItemRepository sessionItemRepository;

    @Test
    @DisplayName("onStartup precalienta los repositorios principales de dudas, simulacros, preguntas, repaso y estadísticas")
    void onStartupWarmsUpCoreRepositories() {
        DatabaseWarmupListener listener = new DatabaseWarmupListener(
                examTypeRepository, questionRepository, userQuestionStatusRepository,
                mockExamRepository, reviewSessionRepository, sessionItemRepository);

        listener.onStartup(null);

        verify(examTypeRepository).findAllOrderedByCode();
        verify(questionRepository).search(eq(""), eq(""), eq(""), eq(""), any(Pageable.class));
        verify(userQuestionStatusRepository).searchAllByUsernameAndStatuses(
                eq("__warmup__"), anyCollection(), eq(""), eq(""), eq(""), eq(""), any(Pageable.class));
        verify(mockExamRepository).findAllSummaries();
        verify(reviewSessionRepository).findActiveByUsername("__warmup__");
        verify(sessionItemRepository).aggregateByCategoryGlobal();
    }

    @Test
    @DisplayName("onStartup captura errores transitorios de BBDD sin abortar el arranque")
    void onStartupSwallowsDatabaseErrorsGracefully() {
        when(examTypeRepository.findAllOrderedByCode()).thenThrow(new RuntimeException("DB starting"));
        DatabaseWarmupListener listener = new DatabaseWarmupListener(
                examTypeRepository, questionRepository, userQuestionStatusRepository,
                mockExamRepository, reviewSessionRepository, sessionItemRepository);

        assertThatCode(() -> listener.onStartup(null)).doesNotThrowAnyException();
    }
}
