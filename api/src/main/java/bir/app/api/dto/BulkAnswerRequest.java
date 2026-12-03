package bir.app.api.dto;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

@Serdeable
public record BulkAnswerRequest(
    @NotNull @Size(max = 210) List<@Valid AnswerRequest> answers,
    @Nullable Boolean replaceExisting
) {}
