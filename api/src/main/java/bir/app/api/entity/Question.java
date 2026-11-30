package bir.app.api.entity;

import bir.app.api.support.QuestionTagSupport;
import jakarta.persistence.*;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "question")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String text;

    @Column(name = "text_norm", columnDefinition = "TEXT", insertable = false, updatable = false)
    private String textNorm;

    @Column(length = 100)
    private String category;

    /** Etiquetas opcionales para agrupar preguntas (por ejemplo, por tema), separadas por coma. */
    @Column(columnDefinition = "TEXT")
    private String tag;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "tags_norm", columnDefinition = "text[]", insertable = false, updatable = false)
    private String[] tagsNorm;

    /** Explicación opcional: el porqué de la respuesta correcta. */
    @Column(columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "has_correct_option", nullable = false)
    private boolean hasCorrectOption;

    @Column(name = "correct_letter", length = 1)
    private String correctLetter;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_type_id", nullable = false)
    private ExamType examType;

    @OneToMany(mappedBy = "question", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("letter ASC")
    @BatchSize(size = 250)
    private List<AnswerOption> answerOptions = new ArrayList<>();

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
        syncDerivedFields();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
        syncDerivedFields();
    }

    /** Sincroniza los indicadores desnormalizados de opción correcta a partir de answerOptions. */
    public void syncDerivedFields() {
        if (answerOptions == null || answerOptions.isEmpty()) {
            this.hasCorrectOption = false;
            this.correctLetter = null;
            return;
        }
        String found = null;
        for (AnswerOption opt : answerOptions) {
            if (opt != null && Boolean.TRUE.equals(opt.getIsCorrect()) && opt.getLetter() != null) {
                found = opt.getLetter();
                break;
            }
        }
        this.correctLetter = found;
        this.hasCorrectOption = (found != null);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public String getTextNorm() { return textNorm; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getTag() { return tag; }
    public void setTag(String tag) { this.tag = tag; }

    public String[] getTagsNorm() { return tagsNorm; }

    public List<String> getTags() { return QuestionTagSupport.parse(this.tag); }
    public void setTags(List<String> tags) { this.tag = QuestionTagSupport.join(tags); }

    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }

    public boolean isHasCorrectOption() { return hasCorrectOption; }
    public void setHasCorrectOption(boolean hasCorrectOption) { this.hasCorrectOption = hasCorrectOption; }

    public String getCorrectLetter() { return correctLetter; }
    public void setCorrectLetter(String correctLetter) { this.correctLetter = correctLetter; }

    public ExamType getExamType() { return examType; }
    public void setExamType(ExamType examType) { this.examType = examType; }

    public List<AnswerOption> getAnswerOptions() { return answerOptions; }
    public void setAnswerOptions(List<AnswerOption> answerOptions) {
        this.answerOptions = answerOptions;
        syncDerivedFields();
    }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
