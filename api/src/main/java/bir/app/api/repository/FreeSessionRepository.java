package bir.app.api.repository;

import bir.app.api.entity.FreeSession;
import io.micronaut.data.annotation.Query;
import io.micronaut.data.annotation.Repository;
import io.micronaut.data.jpa.repository.JpaRepository;

import java.util.Optional;

@Repository
public interface FreeSessionRepository extends JpaRepository<FreeSession, Long> {

    long countByUserUsername(String username);

    long countByUserId(Long userId);

    @Query("SELECT COUNT(DISTINCT s.user.id) FROM FreeSession s")
    long countDistinctUsers();

    @Query("""
            SELECT DISTINCT s FROM FreeSession s
            JOIN FETCH s.user
            LEFT JOIN FETCH s.examType
            LEFT JOIN FETCH s.items i
            LEFT JOIN FETCH i.question
            WHERE s.id = :id
            """)
    Optional<FreeSession> findDetailedById(Long id);
}
