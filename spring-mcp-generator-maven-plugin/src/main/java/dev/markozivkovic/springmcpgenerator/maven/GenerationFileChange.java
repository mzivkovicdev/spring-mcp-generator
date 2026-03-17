package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Objects;

/**
 * One generated file and its regeneration status.
 */
public record GenerationFileChange(
        String relativePath,
        GenerationFileChangeStatus status
) {

    public GenerationFileChange {
        relativePath = Objects.requireNonNull(relativePath, "relativePath must not be null");
        status = Objects.requireNonNull(status, "status must not be null");
    }
}
