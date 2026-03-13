package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Server-level MCP metadata and generated tool definitions.
 */
public record McpServerSpec(String name, String version, List<ToolDefinition> tools) {

    public McpServerSpec {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("version must not be blank");
        }
        tools = List.copyOf(Objects.requireNonNull(tools, "tools must not be null"));
    }
}
