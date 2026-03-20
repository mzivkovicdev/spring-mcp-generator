package dev.markozivkovic.springmcpgenerator.core.api;

import java.nio.file.Path;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import dev.markozivkovic.springmcpgenerator.core.model.GeneratorSpec;

/**
 * Maps an external input source into the shared canonical {@link GeneratorSpec}.
 *
 * <p>This is the main boundary between source-specific readers (OpenAPI, controller scan,
 * service scan) and source-agnostic generation logic. Implementations are expected to fail
 * fast when input cannot be mapped safely.</p>
 *
 * <p>Public SPI: intended for custom reader integrations.</p>
 */
public interface CanonicalModelReader {

    /**
     * Reads one input source and returns a fully resolved canonical specification.
     *
     * @param primaryInput main input path (for example OpenAPI file or scan root directory)
     * @param optionalConfig optional path to {@code mcp-generator.yaml}; may be {@code null}
     * @param defaults required project defaults used when config values are missing
     * @return canonical spec ready for planning/generation
     * @throws dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException
     *         when input/config is invalid or unsupported
     */
    GeneratorSpec read(Path primaryInput, Path optionalConfig, GeneratorProjectSpec defaults);
}
