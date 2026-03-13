package dev.markozivkovic.springmcpgenerator.core.api;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;

import java.nio.file.Path;
import java.util.List;

/**
 * Generates inspectable project files from the canonical model.
 */
public interface ProjectGenerator {

    List<GenerationFile> plan(GeneratorSpec spec);

    void generate(GeneratorSpec spec, Path outputDirectory);
}
