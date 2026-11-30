package bir.app.api.repository;

import bir.app.api.dto.StatsProjections;
import bir.app.api.entity.ReviewSessionItem;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.data.annotation.Query;
import io.micronaut.data.annotation.Repository;
import io.micronaut.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

@Repository
public interface ReviewSessionItemRepository extends JpaRepository<ReviewSessionItem, Long> {

    @Query("SELECT i FROM ReviewSessionItem i " +
           "JOIN FETCH i.question q JOIN FETCH q.examType " +
           "JOIN FETCH i.session s JOIN FETCH s.user " +
           "WHERE s.user.username = :username AND i.answeredAt IS NOT NULL")
    List<ReviewSessionItem> findAnsweredByUsername(String username);

    @Query("SELECT i FROM ReviewSessionItem i " +
           "JOIN FETCH i.question q JOIN FETCH q.examType " +
           "JOIN FETCH i.session s JOIN FETCH s.user " +
           "WHERE i.answeredAt IS NOT NULL")
    List<ReviewSessionItem> findAllAnswered();

    @Query("SELECT i FROM ReviewSessionItem i " +
           "JOIN FETCH i.session s JOIN FETCH s.user " +
           "WHERE i.question.id = :questionId AND i.answeredAt IS NOT NULL")
    List<ReviewSessionItem> findAnsweredByQuestionId(Long questionId);

    // --- Agregaciones SQL directas (GROUP BY / COUNT / SUM) sin hidratar entidades ---

    @Query("""
            SELECT COALESCE(i.category, q.category) AS category,
                   COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM ReviewSessionItem i
            LEFT JOIN i.question q
            JOIN i.session s
            WHERE s.user.username = :username AND i.answeredAt IS NOT NULL
            GROUP BY COALESCE(i.category, q.category)
            """)
    List<StatsProjections.CategoryAggregate> aggregateByCategoryForUsername(String username);

    @Query("""
            SELECT i.category AS category,
                   COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM ReviewSessionItem i
            WHERE i.user.id = :userId AND i.answeredAt IS NOT NULL
            GROUP BY i.category
            """)
    List<StatsProjections.CategoryAggregate> aggregateByCategoryForUserId(Long userId);

    @Query("""
            SELECT i.category AS category,
                   COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM ReviewSessionItem i
            WHERE i.answeredAt IS NOT NULL
            GROUP BY i.category
            """)
    List<StatsProjections.CategoryAggregate> aggregateByCategoryGlobal();

    @Query("""
            SELECT u.username AS username,
                   u.displayName AS displayName,
                   COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM ReviewSessionItem i
            JOIN i.user u
            WHERE i.answeredAt IS NOT NULL
            GROUP BY u.username, u.displayName
            """)
    List<StatsProjections.UserAggregate> aggregateByUserGlobal();

    @Query("""
            SELECT COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM ReviewSessionItem i
            WHERE i.question.id = :questionId AND i.answeredAt IS NOT NULL
            """)
    StatsProjections.CountAggregate countAnsweredByQuestionId(Long questionId);

    @Query("""
            SELECT COUNT(i) AS answered,
                   COALESCE(SUM(CASE WHEN i.isCorrect = true THEN 1L ELSE 0L END), 0L) AS correct
            FROM ReviewSessionItem i
            JOIN i.session s
            WHERE i.question.id = :questionId AND s.user.username = :username AND i.answeredAt IS NOT NULL
            """)
    StatsProjections.CountAggregate countAnsweredByQuestionIdAndUsername(Long questionId, String username);

    @Query("SELECT DISTINCT i.question.id FROM ReviewSessionItem i WHERE i.question.id IN (:questionIds)")
    List<Long> findQuestionIdsIn(Collection<Long> questionIds);

    @Query("UPDATE ReviewSessionItem i SET i.question.id = :keepId WHERE i.question.id = :duplicateId")
    int rePointQuestion(Long duplicateId, Long keepId);

    @Query("UPDATE ReviewSessionItem i SET i.category = :category, i.examType.id = :examTypeId WHERE i.question.id = :questionId")
    int syncQuestionMetadata(Long questionId, @Nullable String category, Long examTypeId);
}
