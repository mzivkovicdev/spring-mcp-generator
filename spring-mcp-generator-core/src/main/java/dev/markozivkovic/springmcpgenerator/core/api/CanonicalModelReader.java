package dev.markozivkovic.springmcpgenerator.core.api;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;

import java.nio.file.Path;

/**
 * Maps external inputs (OpenAPI, scanners) into a canonical generator model.
 */
public interface CanonicalModelReader {

    GeneratorSpec read(Path primaryInput, Path optionalConfig, GeneratorProjectSpec defaults);
}
