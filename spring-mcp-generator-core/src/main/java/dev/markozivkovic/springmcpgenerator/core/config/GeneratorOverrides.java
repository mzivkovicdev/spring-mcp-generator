package dev.markozivkovic.springmcpgenerator.core.config;

import dev.markozivkovic.springmcpgenerator.core.model.AuditPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ExposurePolicy;
import dev.markozivkovic.springmcpgenerator.core.model.RateLimitPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.SecurityPolicy;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Optional config file model (`mcp-generator.yaml`) used to override defaults.
 */
public record GeneratorOverrides(GeneratorProjectOverrides generator, McpOverrides mcp) {

    public GeneratorOverrides {
        generator = generator == null ? GeneratorProjectOverrides.empty() : generator;
        mcp = mcp == null ? McpOverrides.empty() : mcp;
    }

    public static GeneratorOverrides empty() {
        return new GeneratorOverrides(GeneratorProjectOverrides.empty(), McpOverrides.empty());
    }

    public boolean hasToolOverrides() {
        return !mcp.tools().isEmpty();
    }

    public Map<String, ToolOverride> toolOverridesByOperationId() {
        return mcp.tools().stream().collect(Collectors.toMap(ToolOverride::operationId, Function.identity()));
    }

    public Optional<ToolOverride> findToolOverride(String operationId) {
        return mcp.tools().stream().filter(t -> t.operationId().equals(operationId)).findFirst();
    }

    public record GeneratorProjectOverrides(
            String groupId,
            String artifactId,
            String version,
            String basePackage,
            String projectName,
            String description
    ) {
        public static GeneratorProjectOverrides empty() {
            return new GeneratorProjectOverrides(null, null, null, null, null, null);
        }
    }

    public record McpOverrides(McpServerOverrides server, List<ToolOverride> tools) {

        public McpOverrides {
            server = server == null ? McpServerOverrides.empty() : server;
            tools = tools == null ? List.of() : List.copyOf(tools);
        }

        public static McpOverrides empty() {
            return new McpOverrides(McpServerOverrides.empty(), List.of());
        }
    }

    public record McpServerOverrides(String name, String version) {
        public static McpServerOverrides empty() {
            return new McpServerOverrides(null, null);
        }
    }

    public record ToolOverride(
            String operationId,
            Boolean enabled,
            String exposedName,
            String description,
            List<String> tags,
            ExposurePolicy exposurePolicy,
            SecurityPolicy securityPolicy,
            AuditPolicy auditPolicy,
            RateLimitPolicy rateLimitPolicy
    ) {
        public ToolOverride {
            if (operationId == null || operationId.isBlank()) {
                throw new IllegalArgumentException("Tool override operationId must not be blank");
            }
            tags = tags == null ? List.of() : List.copyOf(tags);
            exposurePolicy = exposurePolicy == null ? ExposurePolicy.defaultPolicy() : exposurePolicy;
            securityPolicy = securityPolicy == null ? SecurityPolicy.defaultPolicy() : securityPolicy;
            auditPolicy = auditPolicy == null ? AuditPolicy.defaultPolicy() : auditPolicy;
            rateLimitPolicy = rateLimitPolicy == null ? RateLimitPolicy.defaultPolicy() : rateLimitPolicy;
        }
    }
}
