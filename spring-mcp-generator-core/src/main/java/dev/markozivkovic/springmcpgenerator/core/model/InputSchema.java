package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Canonical input schema consumed by generated tool handlers.
 */
public record InputSchema(List<SchemaField> fields) {

    public InputSchema {
        fields = List.copyOf(Objects.requireNonNull(fields, "fields must not be null"));
    }
}
