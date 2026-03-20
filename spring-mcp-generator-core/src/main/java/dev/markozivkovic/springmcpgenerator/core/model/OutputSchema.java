package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Canonical output contract for one tool invocation.
 *
 * <p>This is intentionally simplified for current generation/runtime templates while still
 * carrying enough metadata for deterministic code generation and inspection.</p>
 *
 * <p>Stable canonical model API.</p>
 */
public record OutputSchema(
        String contentType,
        String schemaType,
        String description,
        List<SchemaField> fields
) {

    public OutputSchema {
        contentType = contentType == null ? "" : contentType;
        schemaType = schemaType == null ? "" : schemaType;
        description = description == null ? "" : description;
        fields = List.copyOf(Objects.requireNonNullElse(fields, List.of()));
    }

    public OutputSchema(String contentType, String schemaType, String description) {
        this(contentType, schemaType, description, List.of());
    }
}
