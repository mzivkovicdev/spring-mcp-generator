package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.Objects;

/**
 * Project-level coordinates and naming used by generated output.
 *
 * <p>Values are typically composed from Maven defaults plus optional override config,
 * then propagated into templates (POM metadata, package names, README, etc.).</p>
 *
 * <p>Stable canonical model API.</p>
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
