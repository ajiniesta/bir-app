package bir.app.api.service;

import bir.app.api.dto.BankMetadataResponse;
import bir.app.api.dto.CreateQuestionRequest;
import bir.app.api.dto.DashboardStatsResponse;
import bir.app.api.dto.QuestionPageResponse;
import bir.app.api.dto.QuestionResponse;
import bir.app.api.dto.QuestionSummaryResponse;
import bir.app.api.entity.AnswerOption;
import bir.app.api.entity.ExamType;
import bir.app.api.entity.Question;
import bir.app.api.repository.ExamTypeRepository;
import bir.app.api.repository.MockExamRepository;
import bir.app.api.repository.QuestionRepository;
import bir.app.api.repository.ReviewSessionItemRepository;
import bir.app.api.repository.SessionItemRepository;
import bir.app.api.support.QuestionTagSupport;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.data.model.Page;
import io.micronaut.data.model.Pageable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.transaction.Transactional;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

@Singleton
public class QuestionService {

    /** Tamaño de página por defecto del listado de preguntas. */
    public static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    /** Valor de categoría que significa "preguntas sin categoría". */
    public static final String NO_CATEGORY = "__NONE__";

    private final QuestionRepository questionRepository;
    private final ExamTypeRepository examTypeRepository;
    private final MockExamRepository mockExamRepository;
    private final AccessControlService accessControlService;
    private final SessionItemRepository sessionItemRepository;
    private final ReviewSessionItemRepository reviewSessionItemRepository;

    public QuestionService(QuestionRepository questionRepository,
                           ExamTypeRepository examTypeRepository,
                           MockExamRepository mockExamRepository,
                           AccessControlService accessControlService) {
        this(questionRepository, examTypeRepository, mockExamRepository,
                accessControlService, null, null);
    }

    @Inject
    public QuestionService(QuestionRepository questionRepository,
                           ExamTypeRepository examTypeRepository,
                           MockExamRepository mockExamRepository,
                           AccessControlService accessControlService,
                           @Nullable SessionItemRepository sessionItemRepository,
                           @Nullable ReviewSessionItemRepository reviewSessionItemRepository) {
        this.questionRepository = questionRepository;
        this.examTypeRepository = examTypeRepository;
        this.mockExamRepository = mockExamRepository;
        this.accessControlService = accessControlService;
        this.sessionItemRepository = sessionItemRepository;
        this.reviewSessionItemRepository = reviewSessionItemRepository;
    }

    @Transactional
    public List<QuestionResponse> findAll() {
        return questionRepository.findAll()
                .stream().map(QuestionResponse::from)
                .toList();
    }

    @Transactional
    public QuestionResponse findById(Long id) {
        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Question not found: " + id));
        return QuestionResponse.from(question);
    }

    @Transactional
    public QuestionResponse create(CreateQuestionRequest request) {
        ExamType examType = examTypeRepository.findById(request.examTypeId())
                .orElseThrow(() -> new NoSuchElementException("Exam type not found: " + request.examTypeId()));

        if (request.answerOptions() == null || request.answerOptions().isEmpty()) {
            throw new IllegalArgumentException("At least one answer option is required");
        }
        long correctCount = request.answerOptions().stream()
                .filter(CreateQuestionRequest.AnswerOptionRequest::isCorrect)
                .count();
        if (correctCount > 1) {
            throw new IllegalArgumentException("At most one answer can be correct, but found " + correctCount);
        }

        List<String> resolvedTags = validateAndResolveTags(request);

        Question question = new Question();
        question.setText(request.text());
        question.setCategory(request.category());
        question.setTag(QuestionTagSupport.join(resolvedTags));
        question.setExplanation(normalize(request.explanation()));
        question.setExamType(examType);

        List<AnswerOption> options = request.answerOptions().stream().map(opt -> {
            AnswerOption option = new AnswerOption(opt.letter(), opt.text(), opt.isCorrect());
            option.setQuestion(question);
            return option;
        }).toList();

        question.setAnswerOptions(new ArrayList<>(options));
        question.syncDerivedFields();
        return QuestionResponse.from(questionRepository.save(question));
    }

    @Transactional
    public QuestionResponse update(Long id, CreateQuestionRequest request) {
        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Question not found: " + id));

        ExamType examType = examTypeRepository.findById(request.examTypeId())
                .orElseThrow(() -> new NoSuchElementException("Exam type not found: " + request.examTypeId()));

        if (request.answerOptions() == null || request.answerOptions().isEmpty()) {
            throw new IllegalArgumentException("At least one answer option is required");
        }
        long correctCount = request.answerOptions().stream()
                .filter(CreateQuestionRequest.AnswerOptionRequest::isCorrect)
                .count();
        if (correctCount > 1) {
            throw new IllegalArgumentException("At most one answer can be correct, but found " + correctCount);
        }

        List<String> resolvedTags = validateAndResolveTags(request);

        String previousCategory = question.getCategory();
        Long previousExamTypeId = question.getExamType() == null ? null : question.getExamType().getId();

        question.setText(request.text());
        question.setCategory(request.category());
        question.setTag(QuestionTagSupport.join(resolvedTags));
        question.setExplanation(normalize(request.explanation()));
        question.setExamType(examType);

        question.getAnswerOptions().clear();
        questionRepository.flush();
        List<AnswerOption> options = request.answerOptions().stream().map(opt -> {
            AnswerOption option = new AnswerOption(opt.letter(), opt.text(), opt.isCorrect());
            option.setQuestion(question);
            return option;
        }).toList();
        question.getAnswerOptions().addAll(options);
        question.syncDerivedFields();

        Question saved = questionRepository.save(question);

        if (!Objects.equals(previousCategory, saved.getCategory())
                || !Objects.equals(previousExamTypeId, examType.getId())) {
            if (sessionItemRepository != null) {
                sessionItemRepository.syncQuestionMetadata(id, saved.getCategory(), examType.getId());
            }
            if (reviewSessionItemRepository != null) {
                reviewSessionItemRepository.syncQuestionMetadata(id, saved.getCategory(), examType.getId());
            }
        }

        return QuestionResponse.from(saved);
    }

    @Transactional
    public QuestionResponse updateTags(Long id, List<String> tags) {
        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Question not found: " + id));
        List<String> normalized = QuestionTagSupport.parse(null, tags);
        for (String t : normalized) {
            if (t.length() > QuestionTagSupport.MAX_TAG_LENGTH) {
                throw new IllegalArgumentException(
                        "Cada tag no puede superar " + QuestionTagSupport.MAX_TAG_LENGTH + " caracteres");
            }
        }
        question.setTag(QuestionTagSupport.join(normalized));
        return QuestionResponse.from(questionRepository.save(question));
    }

    @Transactional
    public void delete(Long id) {
        if (!questionRepository.existsById(id)) {
            throw new NoSuchElementException("Question not found: " + id);
        }
        if (mockExamRepository.countByQuestionId(id) > 0) {
            throw new IllegalArgumentException(
                    "La pregunta forma parte de un simulacro; quítala del simulacro antes de eliminarla");
        }
        questionRepository.deleteById(id);
    }

    @Transactional
    public List<QuestionResponse> findByExamType(String examTypeCode) {
        return questionRepository.findByExamTypeCode(examTypeCode)
                .stream().map(QuestionResponse::from)
                .toList();
    }

    @Transactional
    public List<String> listCategories() {
        return questionRepository.findDistinctCategories();
    }

    @Transactional
    public List<String> listTags() {
        List<String> rawRows = questionRepository.findDistinctTags();
        List<String> parsed = QuestionTagSupport.parse(null, rawRows);
        List<String> sorted = new ArrayList<>(parsed);
        sorted.sort(String.CASE_INSENSITIVE_ORDER.thenComparing(String::compareTo));
        return List.copyOf(sorted);
    }

    /**
     * Metadatos ligeros de un banco (o de toda la plataforma si {@code examType} es vacío)
     * para poblar chips de categorías y selector de tags en simulacros sin cargar preguntas.
     */
    @Transactional
    public BankMetadataResponse bankMetadata(@Nullable String examType) {
        String code = normalize(examType);
        List<String> rawCategories;
        List<String> rawTags;
        long total;
        if (code == null) {
            rawCategories = questionRepository.findDistinctCategories();
            rawTags = questionRepository.findDistinctTags();
            total = questionRepository.count();
        } else {
            String upper = code.toUpperCase(Locale.ROOT);
            rawCategories = questionRepository.findDistinctCategoriesByExamTypeCode(upper);
            rawTags = questionRepository.findDistinctRawTagsByExamTypeCode(upper);
            total = questionRepository.countAllByExamTypeCode(upper);
        }
        List<String> categories = rawCategories == null ? List.of() : List.copyOf(rawCategories);
        List<String> parsedTags = new ArrayList<>(QuestionTagSupport.parse(null, rawTags == null ? List.of() : rawTags));
        parsedTags.sort(String.CASE_INSENSITIVE_ORDER.thenComparing(String::compareTo));
        return new BankMetadataResponse(categories, List.copyOf(parsedTags), total);
    }

    /**
     * Devuelve únicamente los IDs de preguntas que cumplen los filtros indicados
     * (para añadir todas las de un tag o N al azar en simulacros sin descargar enunciados ni opciones).
     */
    @Transactional
    public List<Long> findMatchingIds(@Nullable String examType,
                                      @Nullable String category,
                                      @Nullable String tag,
                                      @Nullable String q) {
        String examTypeCode = normalize(examType);
        String categoryFilter = normalize(category);
        String tagFilter = normalize(tag);
        String text = normalizeSearch(q);
        String pattern = text.isEmpty() ? "" : "%" + text + "%";
        List<Long> ids = questionRepository.findMatchingIds(
                examTypeCode == null ? "" : examTypeCode.toUpperCase(Locale.ROOT),
                categoryFilter == null ? "" : categoryFilter,
                tagFilter == null ? "" : tagFilter,
                pattern);
        return ids == null ? List.of() : ids;
    }

    private static List<String> validateAndResolveTags(CreateQuestionRequest request) {
        List<String> tags = request.resolvedTags();
        for (String t : tags) {
            if (t.length() > QuestionTagSupport.MAX_TAG_LENGTH) {
                throw new IllegalArgumentException(
                        "Cada tag no puede superar " + QuestionTagSupport.MAX_TAG_LENGTH + " caracteres");
            }
        }
        return tags;
    }

    /**
     * Búsqueda paginada del banco de preguntas. Envía patrón vacío ("") cuando
     * no hay búsqueda textual para cortocircuitar el LIKE en PostgreSQL.
     */
    @Transactional
    public QuestionPageResponse search(Integer page, Integer size, String q,
                                       String examType, String category, String tag) {
        int pageNumber = (page == null || page < 1) ? 1 : page;
        int pageSize = (size == null || size < 1)
                ? DEFAULT_PAGE_SIZE
                : Math.min(size, MAX_PAGE_SIZE);
        String examTypeCode = normalize(examType);
        String categoryFilter = normalize(category);
        String tagFilter = normalize(tag);
        String text = normalizeSearch(q);
        String pattern = text.isEmpty() ? "" : "%" + text + "%";

        Page<Question> result = questionRepository.search(
                examTypeCode == null ? "" : examTypeCode,
                categoryFilter == null ? "" : categoryFilter,
                tagFilter == null ? "" : tagFilter,
                pattern,
                Pageable.from(pageNumber - 1, pageSize));

        if (result.getTotalPages() > 0 && pageNumber > result.getTotalPages()) {
            result = questionRepository.search(
                    examTypeCode == null ? "" : examTypeCode,
                    categoryFilter == null ? "" : categoryFilter,
                    tagFilter == null ? "" : tagFilter,
                    pattern,
                    Pageable.from(result.getTotalPages() - 1, pageSize));
        }

        List<QuestionSummaryResponse> items = result.getContent() == null
                ? List.of()
                : result.getContent().stream().map(QuestionSummaryResponse::from).toList();
        return new QuestionPageResponse(
                items,
                result.getPageNumber() + 1,
                result.getSize(),
                result.getTotalSize(),
                result.getTotalPages());
    }

    @Transactional
    public DashboardStatsResponse dashboardStats() {
        List<DashboardStatsResponse.ExamTypeStats> byExamType = examTypeRepository.countQuestionsByExamType();
        long total = byExamType.stream()
                .mapToLong(DashboardStatsResponse.ExamTypeStats::total)
                .sum();
        return new DashboardStatsResponse(total, byExamType);
    }

    @Transactional
    public DashboardStatsResponse dashboardStatsFor(String username) {
        if (accessControlService.hasGlobalBankAccess(username)) {
            return dashboardStats();
        }
        Set<String> allowed = accessControlService.allowedBankCodes(username);
        List<DashboardStatsResponse.ExamTypeStats> byExamType = examTypeRepository.countQuestionsByExamType().stream()
                .filter(stats -> allowed.contains(stats.code()))
                .toList();
        long total = byExamType.stream()
                .mapToLong(DashboardStatsResponse.ExamTypeStats::total)
                .sum();
        return new DashboardStatsResponse(total, byExamType);
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String normalizeSearch(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }
}
