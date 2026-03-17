package dev.markozivkovic.springmcpgenerator.maven;

import java.util.Locale;

/**
 * Supported machine-readable analysis export formats.
 */
enum AnalysisExportFormat {
    JSON("json");

    private final String value;

    AnalysisExportFormat(String value) {
        this.value = value;
    }

    String value() {
        return value;
    }

    static AnalysisExportFormat parse(String rawValue, String contextLabel) {
        if (rawValue == null || rawValue.isBlank()) {
            return JSON;
        }
        String normalized = rawValue.trim().toLowerCase(Locale.ROOT);
        if ("json".equals(normalized)) {
            return JSON;
        }
        throw new IllegalArgumentException("Unsupported " + contextLabel + " export format '" + rawValue
                + "'. Supported values: json.");
    }
}
