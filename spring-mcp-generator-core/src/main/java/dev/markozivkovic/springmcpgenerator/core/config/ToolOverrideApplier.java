package dev.markozivkovic.springmcpgenerator.core.config;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import dev.markozivkovic.springmcpgenerator.core.model.AuditPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ExposurePolicy;
import dev.markozivkovic.springmcpgenerator.core.model.RateLimitPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.SecurityPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ToolDefinition;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Shared deterministic override behavior across different input readers.
 */
public final class ToolOverrideApplier {

    private static final Pattern TOOL_NAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");

    public void validateOverrideReferences(Set<String> knownOperationIds, GeneratorOverrides overrides) {
        for (String overrideOperationId : overrides.toolOverridesByOperationId().keySet()) {
            if (!knownOperationIds.contains(overrideOperationId)) {
                throw new GeneratorValidationException("Override references unknown operationId: " + overrideOperationId);
            }
        }
    }

    public List<ToolDefinition> apply(List<ToolDefinition> baseTools, GeneratorOverrides overrides) {
        Map<String, GeneratorOverrides.ToolOverride> overridesByOperationId = overrides.toolOverridesByOperationId();
        List<ToolDefinition> resolved = new ArrayList<>();

        for (ToolDefinition baseTool : baseTools) {
            GeneratorOverrides.ToolOverride override = overridesByOperationId.get(baseTool.operationId());
            if (overrides.hasToolOverrides() && override == null) {
                continue;
            }
            boolean enabled = override == null || override.enabled() == null
                    ? baseTool.enabled()
                    : override.enabled();
            if (!enabled) {
                continue;
            }

            String toolName = resolveToolName(baseTool.operationId(), baseTool.toolName(),
                    override == null ? null : override.exposedName());
            String description = override == null || override.description() == null
                    ? baseTool.description()
                    : override.description();
            List<String> tags = override == null || override.tags() == null
                    ? baseTool.tags()
                    : override.tags();
            ExposurePolicy exposurePolicy = override == null || override.exposurePolicy() == null
                    ? baseTool.exposurePolicy()
                    : override.exposurePolicy();
            SecurityPolicy securityPolicy = override == null || override.securityPolicy() == null
                    ? baseTool.securityPolicy()
                    : override.securityPolicy();
            AuditPolicy auditPolicy = override == null || override.auditPolicy() == null
                    ? baseTool.auditPolicy()
                    : override.auditPolicy();
            RateLimitPolicy rateLimitPolicy = override == null || override.rateLimitPolicy() == null
                    ? baseTool.rateLimitPolicy()
                    : override.rateLimitPolicy();

            ToolDefinition resolvedTool = new ToolDefinition(
                    baseTool.operationId(),
                    toolName,
                    description,
                    baseTool.httpMethod(),
                    baseTool.path(),
                    enabled,
                    tags,
                    baseTool.inputSchema(),
                    baseTool.outputSchema(),
                    exposurePolicy,
                    securityPolicy,
                    auditPolicy,
                    rateLimitPolicy
            );
            validateMaskFieldReferences(resolvedTool);
            resolved.add(resolvedTool);
        }

        if (resolved.isEmpty()) {
            throw new GeneratorValidationException("No operations are eligible for generation after applying overrides.");
        }

        resolved.sort(Comparator.comparing(ToolDefinition::toolName));
        validateDuplicateToolNames(resolved);
        return List.copyOf(resolved);
    }

    private void validateDuplicateToolNames(List<ToolDefinition> tools) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ToolDefinition tool : tools) {
            counts.merge(tool.toolName(), 1, Integer::sum);
        }
        List<String> duplicates = counts.entrySet().stream()
                .filter(entry -> entry.getValue() > 1)
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
        if (!duplicates.isEmpty()) {
            throw new GeneratorValidationException("Duplicate tool names after overrides: " + String.join(", ", duplicates));
        }
    }

    private String resolveToolName(String operationId, String fallbackToolName, String exposedNameOverride) {
        if (exposedNameOverride == null || exposedNameOverride.isBlank()) {
            return fallbackToolName;
        }
        String override = exposedNameOverride.trim().toLowerCase(Locale.ROOT);
        if (!TOOL_NAME_PATTERN.matcher(override).matches()) {
            throw new GeneratorValidationException("Invalid exposedName override '" + exposedNameOverride
                    + "' for operationId " + operationId + ". Tool names must match pattern: "
                    + TOOL_NAME_PATTERN.pattern());
        }
        return override;
    }

    private void validateMaskFieldReferences(ToolDefinition tool) {
        if (tool.auditPolicy().maskFields().isEmpty()) {
            return;
        }

        Set<String> availableFields = new LinkedHashSet<>();
        tool.inputSchema().fields().forEach(field -> availableFields.add(field.name()));

        List<String> unknownMaskFields = new ArrayList<>();
        for (String maskField : tool.auditPolicy().maskFields()) {
            if (!availableFields.contains(maskField)) {
                unknownMaskFields.add(maskField);
            }
        }
        if (!unknownMaskFields.isEmpty()) {
            throw new GeneratorValidationException("Operation " + tool.operationId()
                    + " declares audit.maskFields that are not present in input schema: "
                    + String.join(", ", unknownMaskFields));
        }
    }
}
