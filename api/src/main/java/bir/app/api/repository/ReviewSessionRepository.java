package bir.app.api.repository;

import bir.app.api.entity.ReviewSession;
import io.micronaut.data.annotation.Query;
import io.micronaut.data.annotation.Repository;
import io.micronaut.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ReviewSessionRepository extends JpaRepository<ReviewSession, Long> {

    @Query("SELECT s FROM ReviewSession s JOIN FETCH s.examType " +
           "WHERE s.user.username = :username AND s.finishedAt IS NULL " +
           "ORDER BY s.createdAt DESC, s.id DESC")
    List<ReviewSession> findActiveByUsername(String username);

    @Query("SELECT s FROM ReviewSession s JOIN FETCH s.examType " +
           "WHERE s.user.id = :userId AND s.finishedAt IS NULL " +
           "ORDER BY s.createdAt DESC, s.id DESC")
    List<ReviewSession> findActiveByUserId(Long userId);

    @Query("""
            SELECT DISTINCT s FROM ReviewSession s
            JOIN FETCH s.user
            JOIN FETCH s.examType
            LEFT JOIN FETCH s.items i
            LEFT JOIN FETCH i.question
            WHERE s.id = :id
            """)
    Optional<ReviewSession> findDetailedById(Long id);

    long countByUserUsername(String username);

    @Query("SELECT COUNT(DISTINCT s.user.id) FROM ReviewSession s")
    long countDistinctUsers();
}
