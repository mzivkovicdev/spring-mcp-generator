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

    /**
     * Derives a wire name for a header field from the given canonical field name.
     * The derived wire name is the suffix of the canonical field name, with all underscores replaced with dashes.
     * If the canonical field name does not start with "header.", or has a length less than or equal to "header.", an empty string is returned.
     * 
     * @param canonicalFieldName the canonical field name to derive the wire name from
     * @return the derived wire name, or an empty string if the canonical field name is invalid
     */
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
