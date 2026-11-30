package bir.app.api.dto;

import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * Metadatos ligeros de un banco de preguntas (categorías, tags y total) para
 * construir los selectores de filtros en creación/edición de simulacros sin
 * descargar las preguntas completas.
 */
@Serdeable
public record BankMetadataResponse(
        List<String> categories,
        List<String> tags,
        long totalQuestions
) {}
