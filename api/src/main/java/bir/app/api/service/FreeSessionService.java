package bir.app.api.service;

import bir.app.api.dto.AnswerRequest;
import bir.app.api.dto.CreateFreeSessionRequest;
import bir.app.api.dto.FreeSessionResponse;
import bir.app.api.dto.QuizStatsResponse;
import bir.app.api.dto.StatsProjections;
import bir.app.api.entity.*;
import bir.app.api.exception.ForbiddenException;
import bir.app.api.repository.ExamTypeRepository;
import bir.app.api.repository.FreeSessionRepository;
import bir.app.api.repository.QuestionRepository;
import bir.app.api.repository.SessionItemRepository;
import io.micronaut.core.annotation.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.transaction.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Lógica del "modo libre": selecciona en SQL únicamente los IDs de preguntas
 * jugables (sin cargar todo el banco ni sus opciones), hidrata solo las N elegidas,
 * responde una a una sin N+1 y agrega estadísticas en SQL.
 */
@Singleton
public class FreeSessionService {

    private final FreeSessionRepository freeSessionRepository;
    private final SessionItemRepository sessionItemRepository;
    private final QuestionRepository questionRepository;
    private final ExamTypeRepository examTypeRepository;
    private final AppUserService appUserService;
    private final AccessControlService accessControlService;
    private final UserQuestionStatusService userQuestionStatusService;

    public FreeSessionService(FreeSessionRepository freeSessionRepository,
                              SessionItemRepository sessionItemRepository,
                              QuestionRepository questionRepository,
                              ExamTypeRepository examTypeRepository,
                              AppUserService appUserService,
                              AccessControlService accessControlService) {
        this(freeSessionRepository, sessionItemRepository, questionRepository,
                examTypeRepository, appUserService, accessControlService, null);
    }

    @Inject
    public FreeSessionService(FreeSessionRepository freeSessionRepository,
                              SessionItemRepository sessionItemRepository,
                              QuestionRepository questionRepository,
                              ExamTypeRepository examTypeRepository,
                              AppUserService appUserService,
                              AccessControlService accessControlService,
                              @Nullable UserQuestionStatusService userQuestionStatusService) {
        this.freeSessionRepository = freeSessionRepository;
        this.sessionItemRepository = sessionItemRepository;
        this.questionRepository = questionRepository;
        this.examTypeRepository = examTypeRepository;
        this.appUserService = appUserService;
        this.accessControlService = accessControlService;
        this.userQuestionStatusService = userQuestionStatusService;
    }

    @Transactional
    public FreeSessionResponse create(String username, CreateFreeSessionRequest request) {
        AppUser user = appUserService.requireByUsername(username);
        ExamType examType = resolveExamType(request.examTypeCode());
        String category = normalize(request.category());
        String tag = normalize(request.tag());

        List<Long> candidateIds = new ArrayList<>(loadAllowedPoolIds(username, examType, category, tag));
        Collections.shuffle(candidateIds);
        int count = Math.min(request.count(), candidateIds.size());
        if (count == 0) {
            throw new IllegalArgumentException("No hay preguntas que coincidan con el filtro seleccionado");
        }

        List<Long> selectedIds = candidateIds.subList(0, count);
        Map<Long, Question> byId = new HashMap<>();
        List<Question> fetched = questionRepository.findByIdIn(selectedIds);
        if (fetched != null) {
            for (Question q : fetched) {
                byId.put(q.getId(), q);
            }
        }

        FreeSession session = new FreeSession();
        session.setUser(user);
        session.setExamType(examType);
        session.setCategory(category);
        session.setTag(tag);
        session.setRequestedCount(request.count());

        int position = 1;
        for (Long qId : selectedIds) {
            Question q = byId.get(qId);
            if (q == null) {
                continue;
            }
            SessionItem item = new SessionItem();
            item.setSession(session);
            item.setQuestion(q);
            item.setPosition(position++);
            session.getItems().add(item);
        }
        if (session.getItems().isEmpty()) {
            throw new IllegalArgumentException("No hay preguntas que coincidan con el filtro seleccionado");
        }
        return toResponse(freeSessionRepository.save(session));
    }

    @Transactional
    public FreeSessionResponse get(String username, Long sessionId) {
        return toResponse(requireSession(username, sessionId));
    }

    @Transactional
    public FreeSessionResponse answer(String username, Long sessionId, AnswerRequest request) {
        FreeSession session = requireSession(username, sessionId);
        SessionItem item = session.getItems().stream()
                .filter(i -> i.getPosition().equals(request.position()))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException(
                        "Pregunta no encontrada en la sesión: " + request.position()));

        if (item.isAnswered()) {
            throw new IllegalArgumentException("Esa pregunta ya ha sido respondida");
        }

        String letter = request.letter().trim().toUpperCase();
        List<AnswerOption> options = item.getQuestion().getAnswerOptions();
        boolean validLetter = options.stream().anyMatch(o -> o.getLetter().equalsIgnoreCase(letter));
        if (!validLetter) {
            throw new IllegalArgumentException("Opción no válida: " + letter);
        }

        boolean correct = options.stream()
                .anyMatch(o -> o.getLetter().equalsIgnoreCase(letter) && Boolean.TRUE.equals(o.getIsCorrect()));
        item.setSelectedLetter(letter);
        item.setIsCorrect(correct);
        item.setAnsweredAt(LocalDateTime.now());

        if (userQuestionStatusService != null) {
            userQuestionStatusService.recordAnswer(session.getUser(), item.getQuestion(), correct);
        }

        if (session.getItems().stream().allMatch(SessionItem::isAnswered)) {
            session.setFinishedAt(LocalDateTime.now());
        }
        return toResponse(freeSessionRepository.save(session));
    }

    @Transactional
    public QuizStatsResponse stats(String username) {
        long sessions = freeSessionRepository.countByUserUsername(username);
        List<StatsProjections.ExamTypeAggregate> mineRows =
                nullToEmpty(sessionItemRepository.aggregateByExamTypeForUsername(username));
        long mineAnsweredCount = sumAnswered(mineRows);
        long mineCorrect = sumCorrect(mineRows);
        QuizStatsResponse.Mine mine = new QuizStatsResponse.Mine(
                sessions, mineAnsweredCount, mineCorrect,
                pct(mineCorrect, mineAnsweredCount), toExamTypeAccuracy(mineRows));

        QuizStatsResponse.Global global = null;
        if (accessControlService.hasGlobalBankAccess(username)) {
            long users = freeSessionRepository.countDistinctUsers();
            long globalSessions = freeSessionRepository.count();
            List<StatsProjections.ExamTypeAggregate> globalRows =
                    nullToEmpty(sessionItemRepository.aggregateByExamTypeGlobal());
            long globalAnswered = sumAnswered(globalRows);
            long globalCorrect = sumCorrect(globalRows);
            global = new QuizStatsResponse.Global(
                    users, globalSessions, globalAnswered, globalCorrect,
                    pct(globalCorrect, globalAnswered), toExamTypeAccuracy(globalRows));
        }

        return new QuizStatsResponse(mine, global);
    }

    // --- helpers -------------------------------------------------------------

    private FreeSession requireSession(String username, Long sessionId) {
        FreeSession session = freeSessionRepository.findDetailedById(sessionId)
                .or(() -> freeSessionRepository.findById(sessionId))
                .orElseThrow(() -> new NoSuchElementException("Sesión no encontrada: " + sessionId));
        if (!session.getUser().getUsername().equals(username)) {
            throw new NoSuchElementException("Sesión no encontrada: " + sessionId);
        }
        session.getItems().size();
        return session;
    }

    private ExamType resolveExamType(String examTypeCode) {
        if (examTypeCode == null || examTypeCode.isBlank()) {
            return null;
        }
        return examTypeRepository.findByCode(examTypeCode.trim().toUpperCase())
                .orElseThrow(() -> new NoSuchElementException("Tipo de examen no encontrado: " + examTypeCode));
    }

    private List<Long> loadAllowedPoolIds(String username, ExamType examType, String category, String tag) {
        String categoryLower = category == null ? "" : category.toLowerCase(Locale.ROOT);
        String tagNorm = tag == null ? "" : tag.toLowerCase(Locale.ROOT);

        if (accessControlService.hasGlobalBankAccess(username)) {
            List<Long> ids = examType == null
                    ? questionRepository.findAllPlayableIds(categoryLower, tagNorm)
                    : questionRepository.findPlayableIdsByExamTypeId(examType.getId(), categoryLower, tagNorm);
            return ids == null ? List.of() : ids;
        }

        Set<String> allowed = accessControlService.allowedBankCodes(username);
        if (allowed.isEmpty()) {
            throw new ForbiddenException(
                    "No tienes ningún banco de preguntas asignado. Contacta con un administrador.");
        }
        if (examType == null) {
            List<Long> ids = questionRepository.findPlayableIdsByExamTypeCodeIn(allowed, categoryLower, tagNorm);
            return ids == null ? List.of() : ids;
        }
        if (!allowed.contains(examType.getCode())) {
            throw new ForbiddenException("No tienes acceso al banco de preguntas: " + examType.getCode());
        }
        List<Long> ids = questionRepository.findPlayableIdsByExamTypeId(examType.getId(), categoryLower, tagNorm);
        return ids == null ? List.of() : ids;
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private FreeSessionResponse toResponse(FreeSession session) {
        List<FreeSessionResponse.Item> items = session.getItems().stream().map(this::toItem).toList();
        int answered = (int) session.getItems().stream().filter(SessionItem::isAnswered).count();
        int correct = (int) session.getItems().stream()
                .filter(i -> Boolean.TRUE.equals(i.getIsCorrect())).count();
        return new FreeSessionResponse(
                session.getId(),
                session.getExamType() == null ? null : session.getExamType().getCode(),
                session.getExamType() == null ? null : session.getExamType().getName(),
                session.getCategory(),
                session.getTag(),
                session.getItems().size(),
                answered,
                correct,
                session.isFinished(),
                items);
    }

    private FreeSessionResponse.Item toItem(SessionItem item) {
        Question question = item.getQuestion();
        List<FreeSessionResponse.Option> options = question.getAnswerOptions().stream()
                .map(o -> new FreeSessionResponse.Option(o.getLetter(), o.getText()))
                .toList();
        String correctLetter = null;
        if (item.isAnswered()) {
            correctLetter = question.getCorrectLetter() != null
                    ? question.getCorrectLetter()
                    : question.getAnswerOptions().stream()
                            .filter(o -> Boolean.TRUE.equals(o.getIsCorrect()))
                            .map(AnswerOption::getLetter)
                            .findFirst()
                            .orElse(null);
        }
        return new FreeSessionResponse.Item(
                item.getPosition(),
                question.getId(),
                question.getText(),
                question.getCategory(),
                question.getTag(),
                item.isAnswered() ? question.getExplanation() : null,
                options,
                item.isAnswered(),
                item.getSelectedLetter(),
                item.getIsCorrect(),
                correctLetter);
    }

    private static List<QuizStatsResponse.ExamTypeAccuracy> toExamTypeAccuracy(
            List<StatsProjections.ExamTypeAggregate> rows) {
        return rows.stream()
                .sorted(Comparator.comparing(StatsProjections.ExamTypeAggregate::code))
                .map(r -> new QuizStatsResponse.ExamTypeAccuracy(
                        r.code(), r.name(), r.answered(), r.correct(), pct(r.correct(), r.answered())))
                .toList();
    }

    private static long sumAnswered(List<StatsProjections.ExamTypeAggregate> rows) {
        long sum = 0L;
        for (StatsProjections.ExamTypeAggregate r : rows) {
            if (r != null) {
                sum += r.answered();
            }
        }
        return sum;
    }

    private static long sumCorrect(List<StatsProjections.ExamTypeAggregate> rows) {
        long sum = 0L;
        for (StatsProjections.ExamTypeAggregate r : rows) {
            if (r != null) {
                sum += r.correct();
            }
        }
        return sum;
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static double pct(long correct, long answered) {
        return answered == 0 ? 0d : Math.round((double) correct * 1000 / answered) / 10d;
    }
}
