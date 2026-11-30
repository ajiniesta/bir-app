package bir.app.api.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.micronaut.core.annotation.ReflectiveAccess;
import io.micronaut.serde.annotation.Serdeable;

/**
 * Snapshot inmutable de una opción de respuesta al iniciar un intento de simulacro,
 * almacenada dentro del array JSONB {@code mock_exam_attempt_item.options_json}.
 */
@Serdeable
@ReflectiveAccess
@JsonIgnoreProperties(ignoreUnknown = true)
public class MockExamAttemptItemOption {

    @JsonProperty("letter")
    private String letter;

    @JsonProperty("text")
    private String text;

    @JsonProperty("isCorrect")
    private Boolean isCorrect;

    public MockExamAttemptItemOption() {}

    public MockExamAttemptItemOption(String letter, String text, Boolean isCorrect) {
        this.letter = letter;
        this.text = text;
        this.isCorrect = isCorrect;
    }

    public String getLetter() { return letter; }
    public void setLetter(String letter) { this.letter = letter; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public Boolean getIsCorrect() { return isCorrect; }
    public void setIsCorrect(Boolean isCorrect) { this.isCorrect = isCorrect; }
}
