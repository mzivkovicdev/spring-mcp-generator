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

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }
}
