package bir.app.api.support;

import bir.app.api.entity.QuestionLearningStatus;
import bir.app.api.repository.ExamTypeRepository;
import bir.app.api.repository.MockExamRepository;
import bir.app.api.repository.QuestionRepository;
import bir.app.api.repository.ReviewSessionRepository;
import bir.app.api.repository.SessionItemRepository;
import bir.app.api.repository.UserQuestionStatusRepository;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.env.Environment;
import io.micronaut.context.event.StartupEvent;
import io.micronaut.data.model.Pageable;
import io.micronaut.runtime.event.annotation.EventListener;
import jakarta.inject.Singleton;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Precalienta en el arranque de la aplicación el pool de conexiones HikariCP,
 * el {@code SessionFactory} de Hibernate y el {@code QueryPlanCache} de las
 * consultas más frecuentes ({@code /dudas}, {@code /simulacros}, {@code /questions},
 * {@code /repaso}, {@code /estadisticas}), evitando el cold-start en la primera
 * petición tras reiniciar el contenedor en producción.
 */
@Singleton
@Requires(notEnv = Environment.TEST)
@Requires(property = "bir.warmup.enabled", value = "true", defaultValue = "true")
public class DatabaseWarmupListener {

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseWarmupListener.class);
    private static final String WARMUP_USER = "__warmup__";

    private final ExamTypeRepository examTypeRepository;
    private final QuestionRepository questionRepository;
    private final UserQuestionStatusRepository userQuestionStatusRepository;
    private final MockExamRepository mockExamRepository;
    private final ReviewSessionRepository reviewSessionRepository;
    private final SessionItemRepository sessionItemRepository;

    public DatabaseWarmupListener(ExamTypeRepository examTypeRepository,
                                  QuestionRepository questionRepository,
                                  UserQuestionStatusRepository userQuestionStatusRepository,
                                  MockExamRepository mockExamRepository,
                                  ReviewSessionRepository reviewSessionRepository,
                                  SessionItemRepository sessionItemRepository) {
        this.examTypeRepository = examTypeRepository;
        this.questionRepository = questionRepository;
        this.userQuestionStatusRepository = userQuestionStatusRepository;
        this.mockExamRepository = mockExamRepository;
        this.reviewSessionRepository = reviewSessionRepository;
        this.sessionItemRepository = sessionItemRepository;
    }

    @EventListener
    public void onStartup(StartupEvent event) {
        long startNs = System.nanoTime();
        try {
            runWarmupQueries();
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            LOG.info("Warmup de HikariCP e Hibernate completado en {} ms", elapsedMs);
        } catch (Exception e) {
            LOG.warn("No se pudo completar el warmup inicial de base de datos (continuando arranque): {}",
                    e.getMessage());
        }
    }

    @Transactional
    protected void runWarmupQueries() {
        examTypeRepository.findAllOrderedByCode();
        questionRepository.search("", "", "", "", Pageable.from(0, 1));
        userQuestionStatusRepository.searchAllByUsernameAndStatuses(
                WARMUP_USER,
                List.of(QuestionLearningStatus.DOUBT, QuestionLearningStatus.FAILED),
                "", "", "", "",
                Pageable.from(0, 1));
        mockExamRepository.findAllSummaries();
        reviewSessionRepository.findActiveByUsername(WARMUP_USER);
        sessionItemRepository.aggregateByCategoryGlobal();
    }
}
