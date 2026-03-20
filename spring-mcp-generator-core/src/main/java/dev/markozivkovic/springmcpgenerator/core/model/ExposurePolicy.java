package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Effective exposure metadata for a tool.
 *
 * <p>This policy is consumed during generation and exported in governance manifests.
 * It does not by itself implement runtime access control.</p>
 *
 * <p>Stable canonical model API.</p>
 */
public record ExposurePolicy(boolean exposed, String level) {

    public ExposurePolicy {
        level = level == null || level.isBlank() ? "public" : level.trim();
    }

    /**
     * Returns the default exposure policy ({@code exposed=true, level=public}).
     */
    public static ExposurePolicy defaultPolicy() {
        return new ExposurePolicy(true, "public");
    }
}
