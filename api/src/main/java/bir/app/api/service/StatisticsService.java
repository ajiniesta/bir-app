package bir.app.api.service;

import bir.app.api.dto.QuestionStatsResponse;
import bir.app.api.dto.StatsOverviewResponse;
import bir.app.api.dto.StatsProjections;
import bir.app.api.repository.FreeSessionRepository;
import bir.app.api.repository.MockExamAttemptItemRepository;
import bir.app.api.repository.MockExamAttemptRepository;
import bir.app.api.repository.QuestionRepository;
import bir.app.api.repository.ReviewSessionItemRepository;
import bir.app.api.repository.SessionItemRepository;
import bir.app.api.support.QuestionTextNormalizer;
import io.micronaut.core.annotation.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.transaction.Transactional;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * Estadísticas de práctica combinando el modo libre, modo repaso y los simulacros entregados.
 *
 * <p>Todas las sumas y agrupaciones por categoría, pregunta y usuario se ejecutan
 * directamente en PostgreSQL mediante proyecciones {@code GROUP BY} / {@code COUNT} / {@code SUM},
 * evitando hidratar entidades históricas en la memoria de la JVM.</p>
 */
@Singleton
public class StatisticsService {

    /** Categoría de las preguntas sin categoría. */
    static final String NO_CATEGORY = "Sin categoría";
    /** Clave que ordena el bucket sin categoría al final. */
    private static final String NO_CATEGORY_KEY = "\uffff";

    private final FreeSessionRepository freeSessionRepository;
    private final SessionItemRepository sessionItemRepository;
    private final MockExamAttemptRepository mockExamAttemptRepository;
    private final MockExamAttemptItemRepository mockExamAttemptItemRepository;
    private final ReviewSessionItemRepository reviewSessionItemRepository;
    private final QuestionRepository questionRepository;
    private final AccessControlService accessControlService;

    public StatisticsService(FreeSessionRepository freeSessionRepository,
                             SessionItemRepository sessionItemRepository,
                             MockExamAttemptRepository mockExamAttemptRepository,
                             MockExamAttemptItemRepository mockExamAttemptItemRepository,
                             QuestionRepository questionRepository,
                             AccessControlService accessControlService) {
        this(freeSessionRepository, sessionItemRepository, mockExamAttemptRepository,
                mockExamAttemptItemRepository, null, questionRepository, accessControlService);
    }

    @Inject
    public StatisticsService(FreeSessionRepository freeSessionRepository,
                             SessionItemRepository sessionItemRepository,
                             MockExamAttemptRepository mockExamAttemptRepository,
                             MockExamAttemptItemRepository mockExamAttemptItemRepository,
                             @Nullable ReviewSessionItemRepository reviewSessionItemRepository,
                             QuestionRepository questionRepository,
                             AccessControlService accessControlService) {
        this.freeSessionRepository = freeSessionRepository;
        this.sessionItemRepository = sessionItemRepository;
        this.mockExamAttemptRepository = mockExamAttemptRepository;
        this.mockExamAttemptItemRepository = mockExamAttemptItemRepository;
        this.reviewSessionItemRepository = reviewSessionItemRepository;
        this.questionRepository = questionRepository;
        this.accessControlService = accessControlService;
    }

    @Transactional
    public StatsOverviewResponse overview(String username) {
        List<StatsProjections.CategoryAggregate> freeByCat =
                nullToEmpty(sessionItemRepository.aggregateByCategoryForUsername(username));
        List<StatsProjections.CategoryAggregate> mockByCat =
                nullToEmpty(mockExamAttemptItemRepository.aggregateFinishedByCategoryForUsername(username));
        List<StatsProjections.CategoryAggregate> reviewByCat = reviewSessionItemRepository == null
                ? List.of()
                : nullToEmpty(reviewSessionItemRepository.aggregateByCategoryForUsername(username));

        long freeSessions = freeSessionRepository.countByUserUsername(username);
        long mockAttempts = mockExamAttemptRepository.countFinishedByUsername(username);
        long answered = sumAnswered(freeByCat) + sumAnswered(mockByCat) + sumAnswered(reviewByCat);
        long correct = sumCorrect(freeByCat) + sumCorrect(mockByCat) + sumCorrect(reviewByCat);

        StatsOverviewResponse.Summary mine = new StatsOverviewResponse.Summary(
                freeSessions,
                mockAttempts,
                answered,
                correct,
                pct(correct, answered),
                byCategory(freeByCat, mockByCat, reviewByCat, myBankCategories(username)));

        StatsOverviewResponse.Global global = null;
        if (accessControlService.hasGlobalBankAccess(username)) {
            List<StatsProjections.CategoryAggregate> allFreeByCat =
                    nullToEmpty(sessionItemRepository.aggregateByCategoryGlobal());
            List<StatsProjections.CategoryAggregate> allMockByCat =
                    nullToEmpty(mockExamAttemptItemRepository.aggregateFinishedByCategoryGlobal());
            List<StatsProjections.CategoryAggregate> allReviewByCat = reviewSessionItemRepository == null
                    ? List.of()
                    : nullToEmpty(reviewSessionItemRepository.aggregateByCategoryGlobal());

            List<StatsProjections.UserAggregate> freeByUser =
                    nullToEmpty(sessionItemRepository.aggregateByUserGlobal());
            List<StatsProjections.UserAggregate> mockByUser =
                    nullToEmpty(mockExamAttemptItemRepository.aggregateFinishedByUserGlobal());
            List<StatsProjections.UserAggregate> reviewByUser = reviewSessionItemRepository == null
                    ? List.of()
                    : nullToEmpty(reviewSessionItemRepository.aggregateByUserGlobal());

            long globalAnswered = sumAnswered(allFreeByCat) + sumAnswered(allMockByCat) + sumAnswered(allReviewByCat);
            long globalCorrect = sumCorrect(allFreeByCat) + sumCorrect(allMockByCat) + sumCorrect(allReviewByCat);
            List<StatsOverviewResponse.UserStats> byUser = byUser(freeByUser, mockByUser, reviewByUser);

            global = new StatsOverviewResponse.Global(
                    byUser.size(),
                    freeSessionRepository.count(),
                    mockExamAttemptRepository.countFinished(),
                    globalAnswered,
                    globalCorrect,
                    pct(globalCorrect, globalAnswered),
                    byCategory(allFreeByCat, allMockByCat, allReviewByCat,
                            nullToEmpty(questionRepository.findDistinctCategories())),
                    byUser);
        }

        return new StatsOverviewResponse(mine, global);
    }

    /**
     * Estadísticas de una pregunta concreta (modo libre + modo repaso + simulacros entregados)
     * resueltas mediante agregaciones SQL COUNT/SUM directas.
     */
    @Transactional
    public QuestionStatsResponse questionStats(Long questionId, String username) {
        if (!questionRepository.existsById(questionId)) {
            throw new NoSuchElementException("Pregunta no encontrada: " + questionId);
        }

        StatsProjections.CountAggregate platformFree =
                zeroIfNull(sessionItemRepository.countAnsweredByQuestionId(questionId));
        StatsProjections.CountAggregate platformMock =
                zeroIfNull(mockExamAttemptItemRepository.countFinishedAnsweredByQuestionId(questionId));
        StatsProjections.CountAggregate platformReview = reviewSessionItemRepository == null
                ? new StatsProjections.CountAggregate(0L, 0L)
                : zeroIfNull(reviewSessionItemRepository.countAnsweredByQuestionId(questionId));

        long platformAnswered = platformFree.answered() + platformMock.answered() + platformReview.answered();
        long platformCorrect = platformFree.correct() + platformMock.correct() + platformReview.correct();
        long platformIncorrect = platformAnswered - platformCorrect;
        QuestionStatsResponse.ScopeStats platform = new QuestionStatsResponse.ScopeStats(
                platformAnswered,
                platformCorrect,
                platformIncorrect,
                pct(platformCorrect, platformAnswered)
        );

        long userAnswered = 0L;
        long userCorrect = 0L;
        if (username != null && !username.isBlank()) {
            StatsProjections.CountAggregate userFree =
                    zeroIfNull(sessionItemRepository.countAnsweredByQuestionIdAndUsername(questionId, username));
            StatsProjections.CountAggregate userMock =
                    zeroIfNull(mockExamAttemptItemRepository.countFinishedAnsweredByQuestionIdAndUsername(questionId, username));
            StatsProjections.CountAggregate userReview = reviewSessionItemRepository == null
                    ? new StatsProjections.CountAggregate(0L, 0L)
                    : zeroIfNull(reviewSessionItemRepository.countAnsweredByQuestionIdAndUsername(questionId, username));

            userAnswered = userFree.answered() + userMock.answered() + userReview.answered();
            userCorrect = userFree.correct() + userMock.correct() + userReview.correct();
        }
        long userIncorrect = userAnswered - userCorrect;
        QuestionStatsResponse.ScopeStats user = new QuestionStatsResponse.ScopeStats(
                userAnswered,
                userCorrect,
                userIncorrect,
                pct(userCorrect, userAnswered)
        );

        return new QuestionStatsResponse(questionId, platform, user);
    }

    // --- Desglose por categoría ----------------------------------------------

    private List<String> myBankCategories(String username) {
        if (accessControlService.hasGlobalBankAccess(username)) {
            return nullToEmpty(questionRepository.findDistinctCategories());
        }
        Set<String> allowed = accessControlService.allowedBankCodes(username);
        if (allowed == null || allowed.isEmpty()) {
            return List.of();
        }
        return nullToEmpty(questionRepository.findDistinctCategoriesByExamTypeCodeIn(allowed));
    }

    private static List<StatsOverviewResponse.CategoryStats> byCategory(
            List<StatsProjections.CategoryAggregate> freeByCat,
            List<StatsProjections.CategoryAggregate> mockByCat,
            List<StatsProjections.CategoryAggregate> reviewByCat,
            List<String> baseCategories) {

        Map<String, CategoryAcc> acc = new LinkedHashMap<>();
        for (String category : baseCategories) {
            acc.computeIfAbsent(categoryKey(category), k -> new CategoryAcc(categoryDisplay(category)));
        }
        addAllCategories(acc, freeByCat);
        addAllCategories(acc, mockByCat);
        addAllCategories(acc, reviewByCat);

        return acc.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> {
                    CategoryAcc c = entry.getValue();
                    return new StatsOverviewResponse.CategoryStats(
                            c.display,
                            c.answered,
                            c.correct,
                            pct(c.correct, c.answered));
                })
                .toList();
    }

    private static void addAllCategories(Map<String, CategoryAcc> acc,
                                         List<StatsProjections.CategoryAggregate> rows) {
        for (StatsProjections.CategoryAggregate row : rows) {
            if (row == null || row.answered() <= 0) {
                continue;
            }
            acc.computeIfAbsent(categoryKey(row.category()), k -> new CategoryAcc(categoryDisplay(row.category())))
                    .add(row.answered(), row.correct());
        }
    }

    private static String categoryKey(String category) {
        String normalized = QuestionTextNormalizer.normalize(category);
        return normalized.isEmpty() ? NO_CATEGORY_KEY : normalized;
    }

    private static String categoryDisplay(String category) {
        return category == null || category.isBlank() ? NO_CATEGORY : category.trim();
    }

    // --- Desglose por usuario (vista global) ---------------------------------

    private static List<StatsOverviewResponse.UserStats> byUser(
            List<StatsProjections.UserAggregate> freeByUser,
            List<StatsProjections.UserAggregate> mockByUser,
            List<StatsProjections.UserAggregate> reviewByUser) {

        Map<String, UserAcc> acc = new LinkedHashMap<>();
        addAllUsers(acc, freeByUser);
        addAllUsers(acc, mockByUser);
        addAllUsers(acc, reviewByUser);

        return acc.values().stream()
                .sorted(Comparator.comparingLong(UserAcc::answered).reversed()
                        .thenComparing(UserAcc::displayName, String.CASE_INSENSITIVE_ORDER))
                .map(user -> new StatsOverviewResponse.UserStats(
                        user.username,
                        user.displayName,
                        user.answered,
                        user.correct,
                        pct(user.correct, user.answered)))
                .toList();
    }

    private static void addAllUsers(Map<String, UserAcc> acc, List<StatsProjections.UserAggregate> rows) {
        for (StatsProjections.UserAggregate row : rows) {
            if (row == null || row.username() == null || row.answered() <= 0) {
                continue;
            }
            acc.computeIfAbsent(row.username(), k -> new UserAcc(row.username(), row.displayName()))
                    .add(row.answered(), row.correct());
        }
    }

    // --- Helpers -------------------------------------------------------------

    private static long sumAnswered(List<StatsProjections.CategoryAggregate> rows) {
        long sum = 0L;
        for (StatsProjections.CategoryAggregate row : rows) {
            if (row != null) {
                sum += row.answered();
            }
        }
        return sum;
    }

    private static long sumCorrect(List<StatsProjections.CategoryAggregate> rows) {
        long sum = 0L;
        for (StatsProjections.CategoryAggregate row : rows) {
            if (row != null) {
                sum += row.correct();
            }
        }
        return sum;
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static StatsProjections.CountAggregate zeroIfNull(StatsProjections.CountAggregate agg) {
        return agg == null ? new StatsProjections.CountAggregate(0L, 0L) : agg;
    }

    private static double pct(long correct, long answered) {
        return answered == 0 ? 0d : Math.round((double) correct * 1000 / answered) / 10d;
    }

    private static final class CategoryAcc {
        private final String display;
        private long answered;
        private long correct;

        private CategoryAcc(String display) {
            this.display = display;
        }

        private void add(long answeredDelta, long correctDelta) {
            this.answered += answeredDelta;
            this.correct += correctDelta;
        }
    }

    private static final class UserAcc {
        private final String username;
        private final String displayName;
        private long answered;
        private long correct;

        private UserAcc(String username, String displayName) {
            this.username = username;
            this.displayName = displayName == null || displayName.isBlank() ? username : displayName;
        }

        private String displayName() {
            return displayName;
        }

        private long answered() {
            return answered;
        }

        private void add(long answeredDelta, long correctDelta) {
            this.answered += answeredDelta;
            this.correct += correctDelta;
        }
    }
}
