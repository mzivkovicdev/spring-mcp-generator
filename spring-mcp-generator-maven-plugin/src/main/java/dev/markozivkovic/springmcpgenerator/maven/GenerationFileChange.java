package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Objects;

/**
 * One generated file and its regeneration status.
 */
public record GenerationFileChange(
        String relativePath,
        GenerationFileChangeStatus status,
        GenerationFileOwnership ownership,
        String detail
) {

    public GenerationFileChange {
        relativePath = Objects.requireNonNull(relativePath, "relativePath must not be null");
        status = Objects.requireNonNull(status, "status must not be null");
        ownership = Objects.requireNonNull(ownership, "ownership must not be null");
        detail = detail == null ? "" : detail;
    }

    public GenerationFileChange(String relativePath, GenerationFileChangeStatus status) {
        this(relativePath, status, GenerationFileOwnership.MANAGED, "");
    }
}
