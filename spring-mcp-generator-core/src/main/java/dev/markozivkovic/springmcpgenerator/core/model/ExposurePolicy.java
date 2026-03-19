package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Metadata-only exposure policy for generated tools.
 */
public record ExposurePolicy(boolean exposed, String level) {

    public ExposurePolicy {
        level = level == null || level.isBlank() ? "public" : level.trim();
    }

    /**
     * Default exposure policy: enabled with level "public".
     */
    public static ExposurePolicy defaultPolicy() {
        return new ExposurePolicy(true, "public");
    }
}
