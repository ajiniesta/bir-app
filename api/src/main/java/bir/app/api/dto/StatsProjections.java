package bir.app.api.dto;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;

/**
 * Proyecciones ligeras de agregación SQL (GROUP BY / COUNT / SUM) compatibles
 * con Micronaut Data y GraalVM Native Image para evitar hidratar entidades en RAM.
 */
public final class StatsProjections {

    private StatsProjections() {
    }

    @Serdeable
    public record CategoryAggregate(
            @Nullable String category,
            long answered,
            long correct
    ) {}

    @Serdeable
    public record UserAggregate(
            String username,
            @Nullable String displayName,
            long answered,
            long correct
    ) {}

    @Serdeable
    public record ExamTypeAggregate(
            String code,
            String name,
            long answered,
            long correct
    ) {}

    @Serdeable
    public record CountAggregate(
            long answered,
            long correct
    ) {}
}
