package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Simplified schema field representation for tool input mapping.
 */
public record SchemaField(
        String name,
        String type,
        boolean required,
        String description,
        String source,
        String itemType,
        String schemaRef
) {

    public SchemaField(String name, String type, boolean required, String description, String source) {
        this(name, type, required, description, source, "", "");
    }
}
