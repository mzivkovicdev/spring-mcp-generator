package dev.markozivkovic.springmcpgenerator.core.config;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;

import dev.markozivkovic.springmcpgenerator.core.model.AuditPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ExposurePolicy;
import dev.markozivkovic.springmcpgenerator.core.model.RateLimitPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.SecurityPolicy;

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
        Map<String, ToolOverride> overrides = new LinkedHashMap<>();
        for (ToolOverride override : mcp.tools()) {
            if (override.operationId() == null) {
                continue;
            }
            ToolOverride existing = overrides.putIfAbsent(override.operationId(), override);
            if (existing != null) {
                throw new IllegalArgumentException("Duplicate operationId override selector: " + override.operationId());
            }
        }
        return Map.copyOf(overrides);
    }

    public Map<String, ToolOverride> toolOverridesByToolName() {
        Map<String, ToolOverride> overrides = new LinkedHashMap<>();
        for (ToolOverride override : mcp.tools()) {
            if (override.toolName() == null) {
                continue;
            }
            ToolOverride existing = overrides.putIfAbsent(override.toolName(), override);
            if (existing != null) {
                throw new IllegalArgumentException("Duplicate toolName override selector: " + override.toolName());
            }
        }
        return Map.copyOf(overrides);
    }

    public Optional<ToolOverride> findToolOverride(String operationId) {
        return mcp.tools().stream()
                .filter(t -> t.operationId() != null)
                .filter(t -> t.operationId().equals(operationId))
                .findFirst();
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

    public record McpOverrides(
            McpServerOverrides server,
            ToolDefaults toolDefaults,
            ToolSelection selection,
            List<ToolOverride> tools
    ) {

        public McpOverrides {
            server = server == null ? McpServerOverrides.empty() : server;
            toolDefaults = toolDefaults == null ? ToolDefaults.empty() : toolDefaults;
            selection = selection == null ? ToolSelection.empty() : selection;
            tools = tools == null ? List.of() : List.copyOf(tools);
        }

        public McpOverrides(McpServerOverrides server, List<ToolOverride> tools) {
            this(server, ToolDefaults.empty(), ToolSelection.empty(), tools);
        }

        public static McpOverrides empty() {
            return new McpOverrides(McpServerOverrides.empty(), ToolDefaults.empty(), ToolSelection.empty(), List.of());
        }
    }

    public record McpServerOverrides(String name, String version) {
        public static McpServerOverrides empty() {
            return new McpServerOverrides(null, null);
        }
    }

    public record ToolDefaults(
            Boolean enabled,
            List<String> tags,
            ExposurePolicy exposurePolicy,
            SecurityPolicy securityPolicy,
            AuditPolicy auditPolicy,
            RateLimitPolicy rateLimitPolicy
    ) {
        public ToolDefaults {
            tags = tags == null ? null : List.copyOf(tags);
        }

        public static ToolDefaults empty() {
            return new ToolDefaults(null, null, null, null, null, null);
        }
    }

    public record ToolSelection(
            List<String> includeOperationIds,
            List<String> includeToolNames,
            List<String> excludeOperationIds,
            List<String> excludeToolNames
    ) {
        public ToolSelection {
            includeOperationIds = normalizeSelectorValues(includeOperationIds);
            includeToolNames = normalizeSelectorValues(includeToolNames);
            excludeOperationIds = normalizeSelectorValues(excludeOperationIds);
            excludeToolNames = normalizeSelectorValues(excludeToolNames);
        }

        public static ToolSelection empty() {
            return new ToolSelection(List.of(), List.of(), List.of(), List.of());
        }

        private static List<String> normalizeSelectorValues(List<String> values) {
            if (values == null || values.isEmpty()) {
                return List.of();
            }
            Set<String> seen = new LinkedHashSet<>();
            for (String value : values) {
                if (value == null || value.isBlank()) {
                    continue;
                }
                seen.add(value.trim());
            }
            return List.copyOf(seen);
        }
    }

    public record ToolOverride(
            String operationId,
            String toolName,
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
            operationId = normalizeSelector(operationId);
            toolName = normalizeSelector(toolName);
            if (operationId == null && toolName == null) {
                throw new IllegalArgumentException("Tool override must define operationId or toolName selector");
            }
            tags = tags == null ? null : List.copyOf(tags);
        }

        public ToolOverride(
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
            this(
                    operationId,
                    null,
                    enabled,
                    exposedName,
                    description,
                    tags,
                    exposurePolicy,
                    securityPolicy,
                    auditPolicy,
                    rateLimitPolicy
            );
        }

        public String selectorDescription() {
            if (operationId != null && toolName != null) {
                return "operationId=" + operationId + ", toolName=" + toolName;
            }
            if (operationId != null) {
                return "operationId=" + operationId;
            }
            return "toolName=" + toolName;
        }
    }

    private static String normalizeSelector(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
