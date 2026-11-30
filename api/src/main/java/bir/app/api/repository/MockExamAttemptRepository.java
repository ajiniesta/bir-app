package bir.app.api.repository;

import bir.app.api.entity.MockExamAttempt;
import io.micronaut.data.annotation.Query;
import io.micronaut.data.annotation.Repository;
import io.micronaut.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MockExamAttemptRepository extends JpaRepository<MockExamAttempt, Long> {

    @Query("SELECT a FROM MockExamAttempt a WHERE a.mockExam.id = :mockExamId " +
           "AND a.user.username = :username ORDER BY a.startedAt DESC")
    List<MockExamAttempt> findSummariesByMockExamAndUser(Long mockExamId, String username);

    @Query("SELECT DISTINCT a FROM MockExamAttempt a LEFT JOIN FETCH a.items WHERE a.mockExam.id = :mockExamId " +
           "AND a.user.username = :username ORDER BY a.startedAt DESC")
    List<MockExamAttempt> findByMockExamAndUser(Long mockExamId, String username);

    @Query("SELECT a FROM MockExamAttempt a WHERE a.id = :id AND a.user.username = :username")
    Optional<MockExamAttempt> findByIdAndUsername(Long id, String username);

    @Query("""
            SELECT DISTINCT a FROM MockExamAttempt a
            JOIN FETCH a.mockExam m
            JOIN FETCH m.examType
            JOIN FETCH a.user
            LEFT JOIN FETCH a.items
            WHERE a.id = :id AND a.user.username = :username
            """)
    Optional<MockExamAttempt> findDetailedByIdAndUsername(Long id, String username);

    @Query("SELECT a FROM MockExamAttempt a " +
           "JOIN FETCH a.mockExam m JOIN FETCH m.examType " +
           "WHERE a.user.username = :username ORDER BY a.startedAt DESC")
    List<MockExamAttempt> findSummariesByUsername(String username);

    @Query("SELECT DISTINCT a FROM MockExamAttempt a " +
           "JOIN FETCH a.mockExam m JOIN FETCH m.examType LEFT JOIN FETCH a.items " +
           "WHERE a.user.username = :username ORDER BY a.startedAt DESC")
    List<MockExamAttempt> findByUsername(String username);

    @Query("SELECT COUNT(a) FROM MockExamAttempt a WHERE a.mockExam.id = :mockExamId")
    long countByMockExam(Long mockExamId);

    @Query("SELECT COUNT(a) FROM MockExamAttempt a " +
           "WHERE a.user.username = :username AND a.finishedAt IS NOT NULL")
    long countFinishedByUsername(String username);

    @Query("SELECT COUNT(a) FROM MockExamAttempt a WHERE a.finishedAt IS NOT NULL")
    long countFinished();
}
