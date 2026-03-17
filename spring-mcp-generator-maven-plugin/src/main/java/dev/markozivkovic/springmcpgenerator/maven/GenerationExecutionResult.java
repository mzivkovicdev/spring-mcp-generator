package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Objects;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;

/**
 * One generation execution with canonical spec and file-level regeneration report.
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
