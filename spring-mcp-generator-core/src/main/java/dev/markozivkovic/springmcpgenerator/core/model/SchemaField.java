package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Canonical representation of one input/output field.
 *
 * <p>Fields preserve normalized source metadata (path/query/header/requestBody/argument)
 * so generated runtime code can build deterministic request mapping logic.</p>
 *
 * <p>Stable canonical model API.</p>
 */
public record SchemaField(
        String name,
        String type,
        boolean required,
        String description,
        String source,
        String itemType,
        String schemaRef,
        String wireName,
        boolean nullable,
        boolean rootValue
) {

    public SchemaField {
        description = description == null ? "" : description;
        itemType = itemType == null ? "" : itemType;
        schemaRef = schemaRef == null ? "" : schemaRef;
        wireName = wireName == null ? "" : wireName.trim();

        if ("header".equals(source) && wireName.isBlank()) {
            wireName = deriveHeaderWireName(name);
        }
    }

    public SchemaField(String name, String type, boolean required, String description, String source) {
        this(name, type, required, description, source, "", "", "", false, false);
    }

    public SchemaField(
            String name,
            String type,
            boolean required,
            String description,
            String source,
            String itemType,
            String schemaRef
    ) {
        this(name, type, required, description, source, itemType, schemaRef, "", false, false);
    }

    public SchemaField(
            String name,
            String type,
            boolean required,
            String description,
            String source,
            String itemType,
            String schemaRef,
            String wireName
    ) {
        this(name, type, required, description, source, itemType, schemaRef, wireName, false, false);
    }

    public SchemaField(
            String name,
            String type,
            boolean required,
            String description,
            String source,
            String itemType,
            String schemaRef,
            String wireName,
            boolean nullable
    ) {
        this(name, type, required, description, source, itemType, schemaRef, wireName, nullable, false);
    }

    private static String deriveHeaderWireName(String canonicalFieldName) {
        if (canonicalFieldName == null) {
            return "";
        }
        String trimmed = canonicalFieldName.trim();
        if (!trimmed.startsWith("header.") || trimmed.length() <= "header.".length()) {
            return "";
        }
        String suffix = trimmed.substring("header.".length());
        return suffix.replace('_', '-');
    }
}
