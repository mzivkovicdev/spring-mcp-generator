package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Canonical MCP tool definition derived from one API operation.
 */
public record ToolDefinition(
        String operationId,
        String toolName,
        String description,
        String httpMethod,
        String path,
        boolean enabled,
        List<String> tags,
        InputSchema inputSchema,
        OutputSchema outputSchema,
        ExposurePolicy exposurePolicy,
        SecurityPolicy securityPolicy,
        AuditPolicy auditPolicy,
        RateLimitPolicy rateLimitPolicy
) {

    public ToolDefinition {
        operationId = requireNonBlank(operationId, "operationId");
        toolName = requireNonBlank(toolName, "toolName");
        httpMethod = requireNonBlank(httpMethod, "httpMethod");
        path = requireNonBlank(path, "path");
        description = description == null ? "" : description.trim();
        tags = tags == null ? List.of() : List.copyOf(tags);
        inputSchema = Objects.requireNonNull(inputSchema, "inputSchema must not be null");
        outputSchema = Objects.requireNonNull(outputSchema, "outputSchema must not be null");
        exposurePolicy = Objects.requireNonNullElse(exposurePolicy, ExposurePolicy.defaultPolicy());
        securityPolicy = Objects.requireNonNullElse(securityPolicy, SecurityPolicy.defaultPolicy());
        auditPolicy = Objects.requireNonNullElse(auditPolicy, AuditPolicy.defaultPolicy());
        rateLimitPolicy = Objects.requireNonNullElse(rateLimitPolicy, RateLimitPolicy.defaultPolicy());
    }

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }
}
