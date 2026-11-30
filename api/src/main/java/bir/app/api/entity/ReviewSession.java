package bir.app.api.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Una sesión del "modo repaso": permite practicar preguntas de un banco
 * filtradas por múltiples categorías y tags sin límite prefijado de preguntas,
 * pudiendo retomarse más adelante hasta que el usuario decida finalizarla.
 */
@Entity
@Table(name = "review_session")
public class ReviewSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_type_id", nullable = false)
    private ExamType examType;

    /** Lista de categorías filtradas serializada con salto de línea (\n), o null si todas. */
    @Column(columnDefinition = "TEXT")
    private String categories;

    /** Lista de tags filtrados serializada con salto de línea (\n), o null si todos. */
    @Column(columnDefinition = "TEXT")
    private String tags;

    /** Si es true, el repaso incluye preguntas en estado DOUBT del usuario. */
    @Column(name = "only_doubt", nullable = false)
    private boolean onlyDoubt;

    /** Si es true, el repaso incluye preguntas en estado FAILED del usuario. */
    @Column(name = "only_failed", nullable = false)
    private boolean onlyFailed;

    @Column(name = "answered_count", nullable = false)
    private int answeredCount;

    @Column(name = "correct_count", nullable = false)
    private int correctCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("position ASC")
    private List<ReviewSessionItem> items = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public void recalculateCounters() {
        if (items == null) {
            this.answeredCount = 0;
            this.correctCount = 0;
            return;
        }
        int answered = 0;
        int correct = 0;
        for (ReviewSessionItem item : items) {
            if (item != null && item.isAnswered()) {
                answered++;
                if (Boolean.TRUE.equals(item.getIsCorrect())) {
                    correct++;
                }
            }
        }
        this.answeredCount = answered;
        this.correctCount = correct;
    }

    public boolean isFinished() {
        return finishedAt != null;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }

    public ExamType getExamType() { return examType; }
    public void setExamType(ExamType examType) { this.examType = examType; }

    public String getCategories() { return categories; }
    public void setCategories(String categories) { this.categories = categories; }

    public String getTags() { return tags; }
    public void setTags(String tags) { this.tags = tags; }

    public boolean isOnlyDoubt() { return onlyDoubt; }
    public void setOnlyDoubt(boolean onlyDoubt) { this.onlyDoubt = onlyDoubt; }

    public boolean isOnlyFailed() { return onlyFailed; }
    public void setOnlyFailed(boolean onlyFailed) { this.onlyFailed = onlyFailed; }

    public int getAnsweredCount() { return answeredCount; }
    public void setAnsweredCount(int answeredCount) { this.answeredCount = answeredCount; }

    public int getCorrectCount() { return correctCount; }
    public void setCorrectCount(int correctCount) { this.correctCount = correctCount; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }

    public List<ReviewSessionItem> getItems() { return items; }
    public void setItems(List<ReviewSessionItem> items) { this.items = items; }
}
