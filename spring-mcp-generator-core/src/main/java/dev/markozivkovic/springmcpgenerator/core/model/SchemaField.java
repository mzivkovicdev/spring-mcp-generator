package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Simplified schema field representation for tool input mapping.
 */
public record SchemaField(String name, String type, boolean required, String description, String source) {
}
