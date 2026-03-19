package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.Objects;

/**
 * Project-level settings for the generated MCP server project.
 */
public record GeneratorProjectSpec(
        String groupId,
        String artifactId,
        String version,
        String basePackage,
        String projectName,
        String description
) {

    public GeneratorProjectSpec {
        groupId = requireNonBlank(groupId, "groupId");
        artifactId = requireNonBlank(artifactId, "artifactId");
        version = requireNonBlank(version, "version");
        basePackage = requireNonBlank(basePackage, "basePackage");
        projectName = requireNonBlank(projectName, "projectName");
        description = Objects.requireNonNullElse(description, "Generated MCP server project").trim();
    }

    /**
     * Ensures that the given value is not null or blank by throwing an IllegalArgumentException if either condition is true.
     * The given field name is used in the exception message.
     * 
     * @param value the value to be checked
     * @param field the field name used in the exception message
     * @return the trimmed value if it is not null or blank
     * @throws IllegalArgumentException if the value is null or blank
     */
    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }
}
