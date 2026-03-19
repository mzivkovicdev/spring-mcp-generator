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
        String schemaRef,
        String wireName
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
        this(name, type, required, description, source, "", "", "");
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
        this(name, type, required, description, source, itemType, schemaRef, "");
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
