package bir.app.api.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Una resolución concreta de un simulacro por parte de un usuario. Se guardan
 * contadores agregados para poder listar el historial sin cargar los items.
 */
@Entity
@Table(name = "mock_exam_attempt")
public class MockExamAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mock_exam_id", nullable = false)
    private MockExam mockExam;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "started_at", nullable = false, updatable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "total_questions", nullable = false)
    private Integer totalQuestions;

    @Column(name = "valid_questions", nullable = false)
    private Integer validQuestions;

    @Column(name = "answered_count", nullable = false)
    private Integer answeredCount = 0;

    @Column(name = "correct_count", nullable = false)
    private Integer correctCount = 0;

    @OneToMany(mappedBy = "attempt", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("position ASC")
    private List<MockExamAttemptItem> items = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        startedAt = LocalDateTime.now();
        if (validQuestions == null) {
            if (items != null && !items.isEmpty()) {
                validQuestions = (int) items.stream().filter(i -> i.getCorrectLetter() != null).count();
            } else {
                validQuestions = totalQuestions != null ? totalQuestions : 0;
            }
        }
    }

    public boolean isFinished() {
        return finishedAt != null;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public MockExam getMockExam() { return mockExam; }
    public void setMockExam(MockExam mockExam) { this.mockExam = mockExam; }

    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }

    public LocalDateTime getStartedAt() { return startedAt; }

    public LocalDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }

    public Integer getTotalQuestions() { return totalQuestions; }
    public void setTotalQuestions(Integer totalQuestions) { this.totalQuestions = totalQuestions; }

    public Integer getValidQuestions() { return validQuestions; }
    public void setValidQuestions(Integer validQuestions) { this.validQuestions = validQuestions; }

    public Integer getAnsweredCount() { return answeredCount; }
    public void setAnsweredCount(Integer answeredCount) { this.answeredCount = answeredCount; }

    public Integer getCorrectCount() { return correctCount; }
    public void setCorrectCount(Integer correctCount) { this.correctCount = correctCount; }

    public List<MockExamAttemptItem> getItems() { return items; }
    public void setItems(List<MockExamAttemptItem> items) { this.items = items; }
}
