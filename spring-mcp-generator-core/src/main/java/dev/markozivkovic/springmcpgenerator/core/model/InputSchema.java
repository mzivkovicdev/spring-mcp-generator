package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Canonical input contract for one tool.
 *
 * <p>Field ordering is preserved to keep deterministic generation and stable exports.</p>
 *
 * <p>Stable canonical model API.</p>
 */
public record InputSchema(List<SchemaField> fields) {

    public InputSchema {
        fields = List.copyOf(Objects.requireNonNull(fields, "fields must not be null"));
    }
}
