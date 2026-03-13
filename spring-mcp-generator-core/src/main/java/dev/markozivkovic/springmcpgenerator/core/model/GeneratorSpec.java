package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.Objects;

/**
 * Canonical spec used as input for code generation.
 */
public record GeneratorSpec(GeneratorProjectSpec projectSpec, McpServerSpec mcpServerSpec) {

    public GeneratorSpec {
        projectSpec = Objects.requireNonNull(projectSpec, "projectSpec must not be null");
        mcpServerSpec = Objects.requireNonNull(mcpServerSpec, "mcpServerSpec must not be null");
    }
}
