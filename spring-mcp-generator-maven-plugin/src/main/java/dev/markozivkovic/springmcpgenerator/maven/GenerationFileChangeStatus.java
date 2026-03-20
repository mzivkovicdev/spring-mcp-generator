package dev.markozivkovic.springmcpgenerator.maven;

/**
 * File-level change classification for regeneration planning/writing.
 */
public enum GenerationFileChangeStatus {
    ADDED,
    CHANGED,
    UNCHANGED,
    SKIPPED,
    CONFLICT
}
