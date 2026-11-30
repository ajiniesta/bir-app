package bir.app.api.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "user_question_status",
    uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "question_id"})
)
public class UserQuestionStatus {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_type_id")
    private ExamType examType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private QuestionLearningStatus status;

    @Column(name = "consecutive_correct", nullable = false)
    private int consecutiveCorrect;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public UserQuestionStatus() {
    }

    public UserQuestionStatus(AppUser user, Question question, QuestionLearningStatus status, int consecutiveCorrect) {
        this.user = user;
        this.question = question;
        this.examType = question == null ? null : question.getExamType();
        this.status = status;
        this.consecutiveCorrect = consecutiveCorrect;
        this.updatedAt = LocalDateTime.now();
    }

    @PrePersist
    @PreUpdate
    protected void onSave() {
        if (updatedAt == null) {
            updatedAt = LocalDateTime.now();
        }
        if (question != null && question.getExamType() != null) {
            this.examType = question.getExamType();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }

    public Question getQuestion() { return question; }
    public void setQuestion(Question question) {
        this.question = question;
        if (question != null) {
            this.examType = question.getExamType();
        }
    }

    public ExamType getExamType() { return examType; }
    public void setExamType(ExamType examType) { this.examType = examType; }

    public QuestionLearningStatus getStatus() { return status; }
    public void setStatus(QuestionLearningStatus status) { this.status = status; }

    public int getConsecutiveCorrect() { return consecutiveCorrect; }
    public void setConsecutiveCorrect(int consecutiveCorrect) { this.consecutiveCorrect = consecutiveCorrect; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
