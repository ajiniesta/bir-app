package bir.app.api.repository;

import bir.app.api.entity.Question;
import io.micronaut.data.annotation.Query;
import io.micronaut.data.annotation.Repository;
import io.micronaut.data.jpa.annotation.EntityGraph;
import io.micronaut.data.jpa.repository.JpaRepository;
import io.micronaut.data.model.Page;
import io.micronaut.data.model.Pageable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface QuestionRepository extends JpaRepository<Question, Long> {

    @EntityGraph(attributePaths = {"examType", "answerOptions"})
    @Override
    List<Question> findAll();

    @EntityGraph(attributePaths = {"examType", "answerOptions"})
    @Override
    Optional<Question> findById(Long id);

    @EntityGraph(attributePaths = {"examType", "answerOptions"})
    List<Question> findByExamTypeCode(String examTypeCode);

    @EntityGraph(attributePaths = {"examType", "answerOptions"})
    List<Question> findByExamTypeCodeIn(Collection<String> examTypeCodes);

    List<Question> findByCategoryIgnoreCase(String category);

    @EntityGraph(attributePaths = {"examType", "answerOptions"})
    List<Question> findByIdIn(Collection<Long> ids);

    @Query("SELECT q.text FROM Question q WHERE q.examType.id = :examTypeId AND q.text IS NOT NULL")
    List<String> findTextsByExamTypeId(Long examTypeId);

    @Query("SELECT q FROM Question q WHERE q.examType.id = :examTypeId AND q.text IS NOT NULL")
    List<Question> findByExamTypeId(Long examTypeId);

    @Query("SELECT DISTINCT q FROM Question q JOIN FETCH q.examType e " +
           "LEFT JOIN FETCH q.answerOptions " +
           "WHERE (:examType = '' OR e.code = :examType) ORDER BY q.id")
    List<Question> findAllWithOptions(String examType);

    @Query("SELECT DISTINCT q.category FROM Question q WHERE q.category IS NOT NULL AND q.category <> '' ORDER BY q.category")
    List<String> findDistinctCategories();

    @Query("SELECT DISTINCT q.category FROM Question q " +
           "WHERE q.category IS NOT NULL AND q.category <> '' AND q.examType.code IN (:examTypeCodes) " +
           "ORDER BY q.category")
    List<String> findDistinctCategoriesByExamTypeCodeIn(Collection<String> examTypeCodes);

    @Query("SELECT DISTINCT q.tag FROM Question q WHERE q.tag IS NOT NULL AND q.tag <> '' ORDER BY q.tag")
    List<String> findDistinctTags();

    @Query("SELECT COUNT(q) FROM Question q WHERE q.examType.code = :examTypeCode")
    long countAllByExamTypeCode(String examTypeCode);

    @Query("SELECT DISTINCT q.category FROM Question q " +
           "WHERE q.examType.code = :examTypeCode AND q.category IS NOT NULL AND q.category <> '' ORDER BY q.category")
    List<String> findDistinctCategoriesByExamTypeCode(String examTypeCode);

    @Query("SELECT DISTINCT q.tag FROM Question q " +
           "WHERE q.examType.code = :examTypeCode AND q.tag IS NOT NULL AND q.tag <> ''")
    List<String> findDistinctRawTagsByExamTypeCode(String examTypeCode);

    @Query("""
            SELECT q.id FROM Question q JOIN q.examType e
            WHERE (:examType = '' OR e.code = :examType)
              AND (:category = ''
                   OR (:category = '__NONE__' AND (q.category IS NULL OR q.category = ''))
                   OR q.category = :category)
              AND (:tag = ''
                   OR (:tag = '__NONE__' AND (q.tag IS NULL OR q.tag = ''))
                   OR FUNCTION('bir_question_has_tag', q.tagsNorm, :tag) = true)
              AND (:text = '' OR q.textNorm LIKE :text)
            ORDER BY q.id ASC
            """)
    List<Long> findMatchingIds(String examType, String category, String tag, String text);

    // --- Consultas ligeras de filtros y pools jugables (0 JOIN con answer_option) ---

    @Query("SELECT DISTINCT q.category FROM Question q " +
           "WHERE q.hasCorrectOption = true AND q.category IS NOT NULL AND q.category <> '' ORDER BY q.category")
    List<String> findPlayableDistinctCategories();

    @Query("SELECT DISTINCT q.category FROM Question q " +
           "WHERE q.examType.id = :examTypeId AND q.hasCorrectOption = true " +
           "AND q.category IS NOT NULL AND q.category <> '' ORDER BY q.category")
    List<String> findPlayableDistinctCategoriesByExamTypeId(Long examTypeId);

    @Query("SELECT DISTINCT q.category FROM Question q " +
           "WHERE q.examType.code IN (:examTypeCodes) AND q.hasCorrectOption = true " +
           "AND q.category IS NOT NULL AND q.category <> '' ORDER BY q.category")
    List<String> findPlayableDistinctCategoriesByExamTypeCodeIn(Collection<String> examTypeCodes);

    @Query("SELECT DISTINCT q.tag FROM Question q " +
           "WHERE q.hasCorrectOption = true AND q.tag IS NOT NULL AND q.tag <> ''")
    List<String> findPlayableDistinctRawTags();

    @Query("SELECT DISTINCT q.tag FROM Question q " +
           "WHERE q.examType.id = :examTypeId AND q.hasCorrectOption = true " +
           "AND q.tag IS NOT NULL AND q.tag <> ''")
    List<String> findPlayableDistinctRawTagsByExamTypeId(Long examTypeId);

    @Query("SELECT DISTINCT q.tag FROM Question q " +
           "WHERE q.examType.code IN (:examTypeCodes) AND q.hasCorrectOption = true " +
           "AND q.tag IS NOT NULL AND q.tag <> ''")
    List<String> findPlayableDistinctRawTagsByExamTypeCodeIn(Collection<String> examTypeCodes);

    @Query("""
            SELECT q.id FROM Question q
            WHERE q.hasCorrectOption = true
              AND (:categoryLower = '' OR LOWER(q.category) = :categoryLower)
              AND (:tagNorm = '' OR FUNCTION('bir_question_has_tag', q.tagsNorm, :tagNorm) = true)
            """)
    List<Long> findAllPlayableIds(String categoryLower, String tagNorm);

    @Query("""
            SELECT q.id FROM Question q
            WHERE q.examType.id = :examTypeId
              AND q.hasCorrectOption = true
              AND (:categoryLower = '' OR LOWER(q.category) = :categoryLower)
              AND (:tagNorm = '' OR FUNCTION('bir_question_has_tag', q.tagsNorm, :tagNorm) = true)
            """)
    List<Long> findPlayableIdsByExamTypeId(Long examTypeId, String categoryLower, String tagNorm);

    @Query("""
            SELECT q.id FROM Question q
            WHERE q.examType.code IN (:examTypeCodes)
              AND q.hasCorrectOption = true
              AND (:categoryLower = '' OR LOWER(q.category) = :categoryLower)
              AND (:tagNorm = '' OR FUNCTION('bir_question_has_tag', q.tagsNorm, :tagNorm) = true)
            """)
    List<Long> findPlayableIdsByExamTypeCodeIn(Collection<String> examTypeCodes, String categoryLower, String tagNorm);

    @Query("""
            SELECT q.id FROM Question q
            WHERE q.examType.id = :examTypeId
              AND q.hasCorrectOption = true
              AND (:filterCategories = false OR LOWER(TRIM(q.category)) IN (:categoriesLower))
              AND (:tagsDelimited = '' OR FUNCTION('bir_question_overlaps_tags', q.tagsNorm, :tagsDelimited) = true)
            """)
    List<Long> findPlayableIdsForReview(Long examTypeId,
                                        boolean filterCategories,
                                        Collection<String> categoriesLower,
                                        String tagsDelimited);

    /**
     * Búsqueda paginada optimizada sobre índices GIN (text_norm gin_trgm_ops y tags_norm).
     * Cortocircuita cuando pattern es vacío ("") para no evaluar LIKE ni descomprimir TEXT.
     */
    @Query(value = """
            SELECT q FROM Question q JOIN FETCH q.examType e
            WHERE (:examType = '' OR e.code = :examType)
              AND (:category = ''
                   OR (:category = '__NONE__' AND (q.category IS NULL OR q.category = ''))
                   OR q.category = :category)
              AND (:tag = ''
                   OR (:tag = '__NONE__' AND (q.tag IS NULL OR q.tag = ''))
                   OR FUNCTION('bir_question_has_tag', q.tagsNorm, :tag) = true)
              AND (:text = '' OR q.textNorm LIKE :text)
            ORDER BY q.id DESC
            """,
            countQuery = """
            SELECT COUNT(q) FROM Question q JOIN q.examType e
            WHERE (:examType = '' OR e.code = :examType)
              AND (:category = ''
                   OR (:category = '__NONE__' AND (q.category IS NULL OR q.category = ''))
                   OR q.category = :category)
              AND (:tag = ''
                   OR (:tag = '__NONE__' AND (q.tag IS NULL OR q.tag = ''))
                   OR FUNCTION('bir_question_has_tag', q.tagsNorm, :tag) = true)
              AND (:text = '' OR q.textNorm LIKE :text)
            """)
    Page<Question> search(String examType, String category, String tag, String text, Pageable pageable);
}
