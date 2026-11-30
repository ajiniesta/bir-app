package bir.app.api.repository;

import bir.app.api.entity.AnswerProposal;
import bir.app.api.entity.ProposalStatus;
import io.micronaut.data.annotation.Query;
import io.micronaut.data.annotation.Repository;
import io.micronaut.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface AnswerProposalRepository extends JpaRepository<AnswerProposal, Long> {

    /** Propuesta (única) de un usuario para una pregunta. */
    Optional<AnswerProposal> findByQuestionIdAndProposedByUsername(Long questionId, String username);

    /** Propuestas del usuario para un conjunto de preguntas (para pintar el estado). */
    List<AnswerProposal> findByQuestionIdInAndProposedByUsername(Collection<Long> questionIds, String username);

    @Query("SELECT p FROM AnswerProposal p WHERE p.status = :status ORDER BY p.createdAt ASC")
    List<AnswerProposal> findOrderedByStatus(ProposalStatus status);

    @Query("SELECT p FROM AnswerProposal p ORDER BY p.createdAt ASC")
    List<AnswerProposal> findOrdered();

    @Query("""
            SELECT DISTINCT p FROM AnswerProposal p
            LEFT JOIN FETCH p.question q
            LEFT JOIN FETCH q.examType e
            JOIN FETCH p.proposedBy
            LEFT JOIN FETCH p.reviewedBy
            LEFT JOIN FETCH p.appliedBy
            WHERE (:examType = '' OR (e IS NOT NULL AND UPPER(e.code) = :examType))
            ORDER BY p.createdAt ASC
            """)
    List<AnswerProposal> findForReviewAll(String examType);

    @Query("""
            SELECT DISTINCT p FROM AnswerProposal p
            LEFT JOIN FETCH p.question q
            LEFT JOIN FETCH q.examType e
            JOIN FETCH p.proposedBy
            LEFT JOIN FETCH p.reviewedBy
            LEFT JOIN FETCH p.appliedBy
            WHERE p.status = :status
              AND (:examType = '' OR (e IS NOT NULL AND UPPER(e.code) = :examType))
            ORDER BY p.createdAt ASC
            """)
    List<AnswerProposal> findForReviewByStatus(ProposalStatus status, String examType);

    @Query("""
            SELECT p FROM AnswerProposal p
            LEFT JOIN FETCH p.question q
            LEFT JOIN FETCH q.examType
            JOIN FETCH p.proposedBy
            LEFT JOIN FETCH p.reviewedBy
            LEFT JOIN FETCH p.appliedBy
            WHERE p.id = :id
            """)
    Optional<AnswerProposal> findDetailedById(Long id);

    long countByStatus(ProposalStatus status);

    /** Propuestas de un conjunto de preguntas (revisión de duplicados). */
    @Query("SELECT p FROM AnswerProposal p JOIN FETCH p.proposedBy WHERE p.question.id IN (:questionIds)")
    List<AnswerProposal> findByQuestionIdIn(Collection<Long> questionIds);

    /** Ids de las preguntas (de las indicadas) con alguna propuesta. */
    @Query("SELECT DISTINCT p.question.id FROM AnswerProposal p WHERE p.question.id IN (:questionIds)")
    List<Long> findQuestionIdsIn(Collection<Long> questionIds);
}
