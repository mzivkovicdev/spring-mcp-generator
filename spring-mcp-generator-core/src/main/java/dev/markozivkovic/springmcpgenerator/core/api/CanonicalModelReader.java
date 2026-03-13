package dev.markozivkovic.springmcpgenerator.core.api;

import java.nio.file.Path;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;

/**
 * Maps external inputs (OpenAPI, scanners) into a canonical generator model.
 */
public interface CanonicalModelReader {

    GeneratorSpec read(Path primaryInput, Path optionalConfig, GeneratorProjectSpec defaults);
}
