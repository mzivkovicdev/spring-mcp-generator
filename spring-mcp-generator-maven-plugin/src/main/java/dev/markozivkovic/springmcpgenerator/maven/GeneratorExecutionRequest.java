package dev.markozivkovic.springmcpgenerator.maven;

import java.nio.file.Path;
import java.util.Objects;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;

/**
 * Immutable input bundle for one plugin execution.
 *
 * @param inputSpec primary input path (OpenAPI file or scan root)
 * @param generatorConfig optional override config path
 * @param outputDirectory generation target directory
 * @param defaults project defaults before config overrides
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
