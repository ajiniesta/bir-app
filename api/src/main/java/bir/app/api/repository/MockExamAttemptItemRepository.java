package bir.app.api.repository;

import bir.app.api.dto.StatsProjections;
import bir.app.api.entity.MockExamAttemptItem;
import io.micronaut.data.annotation.Query;
import io.micronaut.data.annotation.Repository;
import io.micronaut.data.jpa.repository.JpaRepository;

import java.util.List;

@Repository
public interface MockExamAttemptItemRepository extends JpaRepository<MockExamAttemptItem, Long> {

    @Query("SELECT i FROM MockExamAttemptItem i " +
           "JOIN FETCH i.attempt a JOIN FETCH a.user u " +
           "WHERE u.username = :username AND a.finishedAt IS NOT NULL AND i.answeredAt IS NOT NULL AND i.correctLetter IS NOT NULL")
    List<MockExamAttemptItem> findAnsweredFinishedByUsername(String username);

    @Query("SELECT i FROM MockExamAttemptItem i " +
           "JOIN FETCH i.attempt a JOIN FETCH a.user " +
           "WHERE a.finishedAt IS NOT NULL AND i.answeredAt IS NOT NULL AND i.correctLetter IS NOT NULL")
    List<MockExamAttemptItem> findAllAnsweredFinished();

    @Query("SELECT i FROM MockExamAttemptItem i " +
           "JOIN FETCH i.attempt a JOIN FETCH a.user " +
           "WHERE i.question.id = :questionId AND a.finishedAt IS NOT NULL AND i.answeredAt IS NOT NULL AND i.correctLetter IS NOT NULL")
    List<MockExamAttemptItem> findAnsweredFinishedByQuestionId(Long questionId);

    // --- Agregaciones SQL directas sobre simulacros entregados (0 hidratación de TEXT) ---

    @Query("""
            SELECT i.category AS category,
                   COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM MockExamAttemptItem i
            JOIN i.attempt a
            WHERE a.user.username = :username
              AND a.finishedAt IS NOT NULL
              AND i.answeredAt IS NOT NULL
              AND i.correctLetter IS NOT NULL
            GROUP BY i.category
            """)
    List<StatsProjections.CategoryAggregate> aggregateFinishedByCategoryForUsername(String username);

    @Query("""
            SELECT i.category AS category,
                   COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM MockExamAttemptItem i
            JOIN i.attempt a
            WHERE i.user.id = :userId
              AND a.finishedAt IS NOT NULL
              AND i.answeredAt IS NOT NULL
              AND i.correctLetter IS NOT NULL
            GROUP BY i.category
            """)
    List<StatsProjections.CategoryAggregate> aggregateFinishedByCategoryForUserId(Long userId);

    @Query("""
            SELECT i.category AS category,
                   COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM MockExamAttemptItem i
            JOIN i.attempt a
            WHERE a.finishedAt IS NOT NULL
              AND i.answeredAt IS NOT NULL
              AND i.correctLetter IS NOT NULL
            GROUP BY i.category
            """)
    List<StatsProjections.CategoryAggregate> aggregateFinishedByCategoryGlobal();

    @Query("""
            SELECT u.username AS username,
                   u.displayName AS displayName,
                   COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM MockExamAttemptItem i
            JOIN i.attempt a
            JOIN a.user u
            WHERE a.finishedAt IS NOT NULL
              AND i.answeredAt IS NOT NULL
              AND i.correctLetter IS NOT NULL
            GROUP BY u.username, u.displayName
            """)
    List<StatsProjections.UserAggregate> aggregateFinishedByUserGlobal();

    @Query("""
            SELECT COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM MockExamAttemptItem i
            JOIN i.attempt a
            WHERE i.question.id = :questionId
              AND a.finishedAt IS NOT NULL
              AND i.answeredAt IS NOT NULL
              AND i.correctLetter IS NOT NULL
            """)
    StatsProjections.CountAggregate countFinishedAnsweredByQuestionId(Long questionId);

    @Query("""
            SELECT COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM MockExamAttemptItem i
            JOIN i.attempt a
            WHERE i.question.id = :questionId
              AND a.user.username = :username
              AND a.finishedAt IS NOT NULL
              AND i.answeredAt IS NOT NULL
              AND i.correctLetter IS NOT NULL
            """)
    StatsProjections.CountAggregate countFinishedAnsweredByQuestionIdAndUsername(Long questionId, String username);
}
