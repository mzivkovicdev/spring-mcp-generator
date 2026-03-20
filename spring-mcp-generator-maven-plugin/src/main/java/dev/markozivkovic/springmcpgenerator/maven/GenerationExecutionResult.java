package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Objects;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;

/**
 * Result of one plugin generation/preview execution.
 *
 * @param spec effective canonical spec used for planning/writing
 * @param report deterministic incremental regeneration report
 */
public record GenerationExecutionResult(
        GeneratorSpec spec,
        IncrementalGenerationReport report
) {

    public GenerationExecutionResult {
        spec = Objects.requireNonNull(spec, "spec must not be null");
        report = Objects.requireNonNull(report, "report must not be null");
    }
}
