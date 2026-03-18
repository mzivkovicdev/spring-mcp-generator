package dev.markozivkovic.springmcpgenerator.maven;

import java.util.List;
import java.util.Objects;

/**
 * Deterministic file-level regeneration summary.
 */
public record IncrementalGenerationReport(List<GenerationFileChange> files) {

    public IncrementalGenerationReport {
        files = List.copyOf(Objects.requireNonNull(files, "files must not be null"));
    }

    public long count(GenerationFileChangeStatus status) {
        return files.stream().filter(file -> file.status() == status).count();
    }

    public long addedCount() {
        return count(GenerationFileChangeStatus.ADDED);
    }

    public long changedCount() {
        return count(GenerationFileChangeStatus.CHANGED);
    }

    public long unchangedCount() {
        return count(GenerationFileChangeStatus.UNCHANGED);
    }

    public long skippedCount() {
        return count(GenerationFileChangeStatus.SKIPPED);
    }

    public long conflictCount() {
        return count(GenerationFileChangeStatus.CONFLICT);
    }

    public long countOwnership(GenerationFileOwnership ownership) {
        return files.stream().filter(file -> file.ownership() == ownership).count();
    }

    public long managedCount() {
        return countOwnership(GenerationFileOwnership.MANAGED);
    }

    public long protectedCount() {
        return countOwnership(GenerationFileOwnership.PROTECTED);
    }

    public List<GenerationFileChange> filesWithStatus(GenerationFileChangeStatus status) {
        return files.stream().filter(file -> file.status() == status).toList();
    }
}
