package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Fully resolved canonical specification consumed by planning and generation.
 *
 * <p>This type is the hand-off between input readers and output generators.
 * All defaults and overrides are expected to be applied before an instance is created.</p>
 *
 * <p>Stable canonical model API.</p>
 */
public record GeneratorSpec(
        GeneratorProjectSpec projectSpec,
        McpServerSpec mcpServerSpec,
        String sourceType
) {

    private static final Set<String> SUPPORTED_SOURCE_TYPES = Set.of("openapi", "controller", "service", "unknown");

    public GeneratorSpec {
        projectSpec = Objects.requireNonNull(projectSpec, "projectSpec must not be null");
        mcpServerSpec = Objects.requireNonNull(mcpServerSpec, "mcpServerSpec must not be null");
        sourceType = normalizeSourceType(sourceType);
    }

    /**
     * Backward-compatible constructor that defaults source type to {@code unknown}.
     */
    public GeneratorSpec(
            GeneratorProjectSpec projectSpec,
            McpServerSpec mcpServerSpec
    ) {
        this(projectSpec, mcpServerSpec, "unknown");
    }

    private static String normalizeSourceType(String sourceType) {
        if (sourceType == null || sourceType.isBlank()) {
            return "unknown";
        }
        String normalized = sourceType.trim().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_SOURCE_TYPES.contains(normalized)) {
            throw new IllegalArgumentException("Unsupported sourceType: " + sourceType);
        }
        return normalized;
    }
}
