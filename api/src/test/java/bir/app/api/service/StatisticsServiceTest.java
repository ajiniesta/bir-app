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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("StatisticsService")
class StatisticsServiceTest {

    @Mock
    FreeSessionRepository freeSessionRepository;
    @Mock
    SessionItemRepository sessionItemRepository;
    @Mock
    MockExamAttemptRepository mockExamAttemptRepository;
    @Mock
    MockExamAttemptItemRepository mockExamAttemptItemRepository;
    @Mock
    ReviewSessionItemRepository reviewSessionItemRepository;
    @Mock
    QuestionRepository questionRepository;
    @Mock
    AccessControlService accessControlService;

    StatisticsService service;

    @BeforeEach
    void setUp() {
        service = new StatisticsService(freeSessionRepository, sessionItemRepository,
                mockExamAttemptRepository, mockExamAttemptItemRepository,
                questionRepository, accessControlService);
    }

    @Test
    @DisplayName("combina modo libre y simulacros entregados y añade categorías sin respuestas")
    void combinesFreeAndMockByCategory() {
        when(freeSessionRepository.countByUserUsername("demo")).thenReturn(2L);
        when(mockExamAttemptRepository.countFinishedByUsername("demo")).thenReturn(1L);
        when(sessionItemRepository.aggregateByCategoryForUsername("demo")).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 1L),
                new StatsProjections.CategoryAggregate("anatomía", 1L, 0L),
                new StatsProjections.CategoryAggregate("Fisiología", 1L, 1L)));
        when(mockExamAttemptItemRepository.aggregateFinishedByCategoryForUsername("demo")).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Biología", 1L, 1L),
                new StatsProjections.CategoryAggregate(null, 1L, 0L)));
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(false);
        when(accessControlService.allowedBankCodes("demo")).thenReturn(Set.of("MIR"));
        when(questionRepository.findDistinctCategoriesByExamTypeCodeIn(anySet())).thenReturn(
                List.of("Anatomía", "Bioquímica", "Fisiología"));

        StatsOverviewResponse response = service.overview("demo");

        assertThat(response.global()).isNull();
        StatsOverviewResponse.Summary mine = response.mine();
        assertThat(mine.freeSessions()).isEqualTo(2);
        assertThat(mine.mockAttempts()).isEqualTo(1);
        assertThat(mine.answered()).isEqualTo(5);
        assertThat(mine.correct()).isEqualTo(3);
        assertThat(mine.accuracy()).isEqualTo(60d);

        assertThat(mine.byCategory())
                .extracting(StatsOverviewResponse.CategoryStats::category)
                .containsExactly("Anatomía", "Biología", "Bioquímica", "Fisiología", "Sin categoría");
        assertThat(mine.byCategory())
                .filteredOn(c -> c.category().equals("Anatomía"))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.answered()).isEqualTo(2);
                    assertThat(c.correct()).isEqualTo(1);
                    assertThat(c.accuracy()).isEqualTo(50d);
                });
        assertThat(mine.byCategory())
                .filteredOn(c -> c.category().equals("Bioquímica"))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.answered()).isZero();
                    assertThat(c.accuracy()).isZero();
                });
    }

    @Test
    @DisplayName("ADMIN y CREATOR reciben los totales globales y el desglose por usuario")
    void adminReceivesGlobalStats() {
        when(sessionItemRepository.aggregateByCategoryForUsername("admin")).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 1L)));
        when(mockExamAttemptItemRepository.aggregateFinishedByCategoryForUsername("admin")).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 0L)));

        when(sessionItemRepository.aggregateByCategoryGlobal()).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 1L),
                new StatsProjections.CategoryAggregate("Fisiología", 2L, 1L)));
        when(mockExamAttemptItemRepository.aggregateFinishedByCategoryGlobal()).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 1L)));

        when(sessionItemRepository.aggregateByUserGlobal()).thenReturn(List.of(
                new StatsProjections.UserAggregate("admin", "admin", 1L, 1L),
                new StatsProjections.UserAggregate("demo", "demo", 2L, 1L)));
        when(mockExamAttemptItemRepository.aggregateFinishedByUserGlobal()).thenReturn(List.of(
                new StatsProjections.UserAggregate("demo", "demo", 1L, 1L)));

        when(freeSessionRepository.count()).thenReturn(4L);
        when(mockExamAttemptRepository.countFinished()).thenReturn(2L);
        when(accessControlService.hasGlobalBankAccess("admin")).thenReturn(true);
        when(questionRepository.findDistinctCategories()).thenReturn(List.of("Anatomía", "Fisiología"));

        StatsOverviewResponse response = service.overview("admin");

        assertThat(response.global()).isNotNull();
        StatsOverviewResponse.Global global = response.global();
        assertThat(global.users()).isEqualTo(2);
        assertThat(global.freeSessions()).isEqualTo(4);
        assertThat(global.mockAttempts()).isEqualTo(2);
        assertThat(global.answered()).isEqualTo(4);
        assertThat(global.correct()).isEqualTo(3);
        assertThat(global.accuracy()).isEqualTo(75d);
        assertThat(global.byCategory())
                .extracting(StatsOverviewResponse.CategoryStats::category)
                .containsExactly("Anatomía", "Fisiología");
        assertThat(global.byUser())
                .extracting(StatsOverviewResponse.UserStats::username)
                .containsExactly("demo", "admin");
        assertThat(global.byUser())
                .filteredOn(u -> u.username().equals("demo"))
                .singleElement()
                .satisfies(u -> {
                    assertThat(u.answered()).isEqualTo(3);
                    assertThat(u.correct()).isEqualTo(2);
                    assertThat(u.accuracy()).isEqualTo(66.7d);
                });
    }

    @Test
    @DisplayName("un USER sin bancos asignados sigue viendo sus categorías históricas")
    void userWithoutBanksKeepsHistoricalCategories() {
        when(sessionItemRepository.aggregateByCategoryForUsername("demo")).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 1L)));
        when(mockExamAttemptItemRepository.aggregateFinishedByCategoryForUsername("demo")).thenReturn(List.of());
        when(accessControlService.hasGlobalBankAccess("demo")).thenReturn(false);
        when(accessControlService.allowedBankCodes("demo")).thenReturn(Set.of());

        StatsOverviewResponse response = service.overview("demo");

        assertThat(response.global()).isNull();
        assertThat(response.mine().byCategory())
                .extracting(StatsOverviewResponse.CategoryStats::category)
                .containsExactly("Anatomía");
        verify(questionRepository, never()).findDistinctCategoriesByExamTypeCodeIn(anySet());
    }

    @Test
    @DisplayName("questionStats calcula veces respondida y porcentaje de acierto en toda la plataforma y del usuario autenticado")
    void questionStatsCalculatesPlatformAndUserTotalsAndAccuracy() {
        when(questionRepository.existsById(42L)).thenReturn(true);
        when(sessionItemRepository.countAnsweredByQuestionId(42L))
                .thenReturn(new StatsProjections.CountAggregate(4L, 3L));
        when(mockExamAttemptItemRepository.countFinishedAnsweredByQuestionId(42L))
                .thenReturn(new StatsProjections.CountAggregate(2L, 1L));
        when(sessionItemRepository.countAnsweredByQuestionIdAndUsername(42L, "demo"))
                .thenReturn(new StatsProjections.CountAggregate(2L, 1L));
        when(mockExamAttemptItemRepository.countFinishedAnsweredByQuestionIdAndUsername(42L, "demo"))
                .thenReturn(new StatsProjections.CountAggregate(1L, 1L));

        QuestionStatsResponse stats = service.questionStats(42L, "demo");

        assertThat(stats.questionId()).isEqualTo(42L);
        assertThat(stats.platform().answered()).isEqualTo(6L);
        assertThat(stats.platform().correct()).isEqualTo(4L);
        assertThat(stats.platform().incorrect()).isEqualTo(2L);
        assertThat(stats.platform().accuracy()).isEqualTo(66.7d);

        assertThat(stats.user().answered()).isEqualTo(3L);
        assertThat(stats.user().correct()).isEqualTo(2L);
        assertThat(stats.user().incorrect()).isEqualTo(1L);
        assertThat(stats.user().accuracy()).isEqualTo(66.7d);
    }

    @Test
    @DisplayName("questionStats devuelve contadores a cero cuando la pregunta aún no se ha respondido")
    void questionStatsReturnsZerosWhenNeverAnswered() {
        when(questionRepository.existsById(42L)).thenReturn(true);
        when(sessionItemRepository.countAnsweredByQuestionId(42L))
                .thenReturn(new StatsProjections.CountAggregate(0L, 0L));
        when(mockExamAttemptItemRepository.countFinishedAnsweredByQuestionId(42L))
                .thenReturn(new StatsProjections.CountAggregate(0L, 0L));
        when(sessionItemRepository.countAnsweredByQuestionIdAndUsername(42L, "demo"))
                .thenReturn(new StatsProjections.CountAggregate(0L, 0L));
        when(mockExamAttemptItemRepository.countFinishedAnsweredByQuestionIdAndUsername(42L, "demo"))
                .thenReturn(new StatsProjections.CountAggregate(0L, 0L));

        QuestionStatsResponse stats = service.questionStats(42L, "demo");

        assertThat(stats.questionId()).isEqualTo(42L);
        assertThat(stats.platform().answered()).isZero();
        assertThat(stats.platform().correct()).isZero();
        assertThat(stats.platform().incorrect()).isZero();
        assertThat(stats.platform().accuracy()).isZero();
        assertThat(stats.user().answered()).isZero();
        assertThat(stats.user().correct()).isZero();
        assertThat(stats.user().incorrect()).isZero();
        assertThat(stats.user().accuracy()).isZero();
    }

    @Test
    @DisplayName("questionStats lanza NoSuchElementException si la pregunta no existe")
    void questionStatsThrowsWhenQuestionDoesNotExist() {
        when(questionRepository.existsById(999L)).thenReturn(false);

        assertThatThrownBy(() -> service.questionStats(999L, "demo"))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("999");
    }

    @Test
    @DisplayName("suma las respuestas del modo repaso en overview (totales, byCategory y global) y en questionStats")
    void includesReviewSessionItemsInOverviewAndQuestionStats() {
        StatisticsService serviceWithReviews = new StatisticsService(
                freeSessionRepository,
                sessionItemRepository,
                mockExamAttemptRepository,
                mockExamAttemptItemRepository,
                reviewSessionItemRepository,
                questionRepository,
                accessControlService);

        when(freeSessionRepository.countByUserUsername("admin")).thenReturn(1L);
        when(mockExamAttemptRepository.countFinishedByUsername("admin")).thenReturn(1L);
        when(sessionItemRepository.aggregateByCategoryForUsername("admin")).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 1L)));
        when(mockExamAttemptItemRepository.aggregateFinishedByCategoryForUsername("admin")).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 0L)));
        when(reviewSessionItemRepository.aggregateByCategoryForUsername("admin")).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 1L),
                new StatsProjections.CategoryAggregate("Genética", 1L, 0L)));

        when(sessionItemRepository.aggregateByCategoryGlobal()).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 1L)));
        when(mockExamAttemptItemRepository.aggregateFinishedByCategoryGlobal()).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 0L)));
        when(reviewSessionItemRepository.aggregateByCategoryGlobal()).thenReturn(List.of(
                new StatsProjections.CategoryAggregate("Anatomía", 1L, 1L),
                new StatsProjections.CategoryAggregate("Genética", 1L, 1L)));

        when(sessionItemRepository.aggregateByUserGlobal()).thenReturn(List.of(
                new StatsProjections.UserAggregate("admin", "admin", 1L, 1L)));
        when(mockExamAttemptItemRepository.aggregateFinishedByUserGlobal()).thenReturn(List.of(
                new StatsProjections.UserAggregate("admin", "admin", 1L, 0L)));
        when(reviewSessionItemRepository.aggregateByUserGlobal()).thenReturn(List.of(
                new StatsProjections.UserAggregate("admin", "admin", 1L, 1L),
                new StatsProjections.UserAggregate("demo", "demo", 1L, 1L)));

        when(freeSessionRepository.count()).thenReturn(1L);
        when(mockExamAttemptRepository.countFinished()).thenReturn(1L);
        when(accessControlService.hasGlobalBankAccess("admin")).thenReturn(true);
        when(questionRepository.findDistinctCategories()).thenReturn(List.of("Anatomía", "Genética"));

        StatsOverviewResponse overview = serviceWithReviews.overview("admin");

        assertThat(overview.mine().answered()).isEqualTo(4L);
        assertThat(overview.mine().correct()).isEqualTo(2L);
        assertThat(overview.mine().accuracy()).isEqualTo(50d);
        assertThat(overview.mine().byCategory())
                .filteredOn(c -> c.category().equals("Anatomía"))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.answered()).isEqualTo(3L);
                    assertThat(c.correct()).isEqualTo(2L);
                });
        assertThat(overview.mine().byCategory())
                .filteredOn(c -> c.category().equals("Genética"))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.answered()).isEqualTo(1L);
                    assertThat(c.correct()).isZero();
                });

        assertThat(overview.global()).isNotNull();
        assertThat(overview.global().users()).isEqualTo(2L);
        assertThat(overview.global().answered()).isEqualTo(4L);
        assertThat(overview.global().correct()).isEqualTo(3L);
        assertThat(overview.global().accuracy()).isEqualTo(75d);
        assertThat(overview.global().byUser())
                .extracting(StatsOverviewResponse.UserStats::username)
                .containsExactly("admin", "demo");

        // questionStats con ReviewSessionItem
        when(questionRepository.existsById(42L)).thenReturn(true);
        when(sessionItemRepository.countAnsweredByQuestionId(42L))
                .thenReturn(new StatsProjections.CountAggregate(1L, 1L));
        when(mockExamAttemptItemRepository.countFinishedAnsweredByQuestionId(42L))
                .thenReturn(new StatsProjections.CountAggregate(0L, 0L));
        when(reviewSessionItemRepository.countAnsweredByQuestionId(42L))
                .thenReturn(new StatsProjections.CountAggregate(2L, 1L));

        when(sessionItemRepository.countAnsweredByQuestionIdAndUsername(42L, "admin"))
                .thenReturn(new StatsProjections.CountAggregate(1L, 1L));
        when(mockExamAttemptItemRepository.countFinishedAnsweredByQuestionIdAndUsername(42L, "admin"))
                .thenReturn(new StatsProjections.CountAggregate(0L, 0L));
        when(reviewSessionItemRepository.countAnsweredByQuestionIdAndUsername(42L, "admin"))
                .thenReturn(new StatsProjections.CountAggregate(1L, 0L));

        QuestionStatsResponse qStats = serviceWithReviews.questionStats(42L, "admin");

        assertThat(qStats.platform().answered()).isEqualTo(3L);
        assertThat(qStats.platform().correct()).isEqualTo(2L);
        assertThat(qStats.platform().incorrect()).isEqualTo(1L);
        assertThat(qStats.user().answered()).isEqualTo(2L);
        assertThat(qStats.user().correct()).isEqualTo(1L);
        assertThat(qStats.user().incorrect()).isEqualTo(1L);
        assertThat(qStats.user().accuracy()).isEqualTo(50d);
    }
}
