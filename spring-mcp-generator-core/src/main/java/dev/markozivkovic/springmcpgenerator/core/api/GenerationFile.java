package dev.markozivkovic.springmcpgenerator.core.api;

/**
 * One generated output file in a deterministic generation plan.
 *
 * @param relativePath repository-relative path under generation output root
 * @param content full rendered file content
 */
public record GenerationFile(String relativePath, String content) {
}
