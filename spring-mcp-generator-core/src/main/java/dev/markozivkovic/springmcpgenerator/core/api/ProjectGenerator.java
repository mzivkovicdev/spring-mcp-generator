package dev.markozivkovic.springmcpgenerator.core.api;

import java.nio.file.Path;
import java.util.List;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;

/**
 * Generates inspectable project files from the canonical model.
 */
public interface ProjectGenerator {

    List<GenerationFile> plan(final GeneratorSpec spec);

    void generate(final GeneratorSpec spec, final Path outputDirectory);
}
