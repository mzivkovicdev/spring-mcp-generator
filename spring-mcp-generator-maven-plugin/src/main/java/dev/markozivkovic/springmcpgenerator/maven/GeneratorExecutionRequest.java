package dev.markozivkovic.springmcpgenerator.maven;

import java.nio.file.Path;
import java.util.Objects;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;

/**
 * Runtime input for one plugin execution.
 */
public record GeneratorExecutionRequest(
        Path inputSpec,
        Path generatorConfig,
        Path outputDirectory,
        GeneratorProjectSpec defaults
) {

    public GeneratorExecutionRequest {
        inputSpec = Objects.requireNonNull(inputSpec, "inputSpec must not be null");
        outputDirectory = Objects.requireNonNull(outputDirectory, "outputDirectory must not be null");
        defaults = Objects.requireNonNull(defaults, "defaults must not be null");
    }
}
