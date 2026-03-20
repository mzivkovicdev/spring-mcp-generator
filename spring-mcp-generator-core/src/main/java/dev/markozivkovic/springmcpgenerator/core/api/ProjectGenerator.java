package dev.markozivkovic.springmcpgenerator.core.api;

import java.nio.file.Path;
import java.util.List;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;

/**
 * Generates inspectable project files from a canonical {@link GeneratorSpec}.
 *
 * <p>Implementations should keep output deterministic for identical input and fail fast
 * when a canonical spec requests unsupported runtime behavior.</p>
 *
 * <p>Public SPI: intended for pluggable generation backends.</p>
 */
public interface ProjectGenerator {

    /**
     * Produces a deterministic in-memory generation plan.
     *
     * @param spec canonical input for generation
     * @return ordered/generated file definitions
     */
    List<GenerationFile> plan(final GeneratorSpec spec);

    /**
     * Writes generated files to disk.
     *
     * @param spec canonical input for generation
     * @param outputDirectory target directory root for generated content
     */
    void generate(final GeneratorSpec spec, final Path outputDirectory);
}
