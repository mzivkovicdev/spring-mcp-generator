package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Effective canonical definition of one generated MCP tool.
 *
 * <p>Each instance is expected to represent post-override state and is used for
 * code generation, runtime governance metadata, and governance manifest export.</p>
 *
 * <p>Stable canonical model API.</p>
 */
public record ToolDefinition(
        String operationId,
        String toolName,
        String description,
        String httpMethod,
        String path,
        InputSchema inputSchema,
        OutputSchema outputSchema,
        ToolGovernanceMetadata governanceMetadata
) {

    public ToolDefinition {
        operationId = requireNonBlank(operationId, "operationId");
        toolName = requireNonBlank(toolName, "toolName");
        httpMethod = requireNonBlank(httpMethod, "httpMethod");
        path = requireNonBlank(path, "path");
        description = description == null ? "" : description.trim();
        inputSchema = Objects.requireNonNull(inputSchema, "inputSchema must not be null");
        outputSchema = Objects.requireNonNull(outputSchema, "outputSchema must not be null");
        governanceMetadata = Objects.requireNonNullElse(governanceMetadata, ToolGovernanceMetadata.defaultMetadata());
    }

    /**
     * Backward-compatible constructor that maps legacy governance fields into
     * {@link ToolGovernanceMetadata}.
     */
    public ToolDefinition(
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
        this(
                operationId,
                toolName,
                description,
                httpMethod,
                path,
                inputSchema,
                outputSchema,
                new ToolGovernanceMetadata(
                        enabled,
                        tags,
                        exposurePolicy,
                        securityPolicy,
                        auditPolicy,
                        rateLimitPolicy
                )
        );
    }

    public boolean enabled() {
        return governanceMetadata.enabled();
    }

    public List<String> tags() {
        return governanceMetadata.tags();
    }

    public ExposurePolicy exposurePolicy() {
        return governanceMetadata.exposurePolicy();
    }

    public SecurityPolicy securityPolicy() {
        return governanceMetadata.securityPolicy();
    }

    public AuditPolicy auditPolicy() {
        return governanceMetadata.auditPolicy();
    }

    public RateLimitPolicy rateLimitPolicy() {
        return governanceMetadata.rateLimitPolicy();
    }

    public String exposedName() {
        return toolName;
    }

    public boolean authRequired() {
        return governanceMetadata.securityPolicy().authRequired();
    }

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }
}
