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
 * Applies deterministic tool selection/defaults/overrides to canonical tools.
 *
 * <p>This component is shared by OpenAPI, controller, and service readers so
 * override semantics remain identical across input flows.</p>
 *
 * <p>Public API used by canonical readers.</p>
 */
public final class ToolOverrideApplier {

    private static final Pattern TOOL_NAME_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");

    /**
     * Validates operationId selectors against discovered operation identities.
     *
     * @param knownOperationIds operationIds discovered by the active reader
     * @param overrides parsed user overrides
     * @throws GeneratorValidationException when include/exclude or override selectors reference unknown operationIds
     */
    public void validateOperationSelectors(Set<String> knownOperationIds, GeneratorOverrides overrides) {
        for (String overrideOperationId : overrides.toolOverridesByOperationId().keySet()) {
            if (!knownOperationIds.contains(overrideOperationId)) {
                throw new GeneratorValidationException("Override references unknown operationId: " + overrideOperationId);
            }
        }
        for (String includeOperationId : overrides.mcp().selection().includeOperationIds()) {
            if (!knownOperationIds.contains(includeOperationId)) {
                throw new GeneratorValidationException("Selection include references unknown operationId: "
                        + includeOperationId);
            }
        }
        for (String excludeOperationId : overrides.mcp().selection().excludeOperationIds()) {
            if (!knownOperationIds.contains(excludeOperationId)) {
                throw new GeneratorValidationException("Selection exclude references unknown operationId: "
                        + excludeOperationId);
            }
        }
    }

    /**
     * Validates override references when only operationId selectors are relevant.
     */
    public void validateOverrideReferences(Set<String> knownOperationIds, GeneratorOverrides overrides) {
        validateOverrideReferences(knownOperationIds, Set.of(), overrides);
    }

    /**
     * Validates operationId and toolName selectors against discovered tool identities.
     *
     * @param knownOperationIds operationIds discovered by the active reader
     * @param knownToolNames tool names discovered by the active reader
     * @param overrides parsed user overrides
     * @throws GeneratorValidationException when any selector references unknown operations/tools
     */
    public void validateOverrideReferences(
            Set<String> knownOperationIds,
            Set<String> knownToolNames,
            GeneratorOverrides overrides
    ) {
        validateOperationSelectors(knownOperationIds, overrides);
        for (String overrideToolName : overrides.toolOverridesByToolName().keySet()) {
            if (!knownToolNames.contains(overrideToolName)) {
                throw new GeneratorValidationException("Override references unknown toolName: " + overrideToolName);
            }
        }
        for (String includeToolName : overrides.mcp().selection().includeToolNames()) {
            if (!knownToolNames.contains(includeToolName)) {
                throw new GeneratorValidationException("Selection include references unknown toolName: "
                        + includeToolName);
            }
        }
        for (String excludeToolName : overrides.mcp().selection().excludeToolNames()) {
            if (!knownToolNames.contains(excludeToolName)) {
                throw new GeneratorValidationException("Selection exclude references unknown toolName: "
                        + excludeToolName);
            }
        }
    }

    /**
     * Applies defaults, include/exclude selection, and per-tool overrides.
     *
     * <p>The result is filtered to enabled tools only, sorted deterministically by tool name,
     * and validated for duplicate effective names and invalid audit mask references.</p>
     *
     * @param baseTools discovered canonical tools before override application
     * @param overrides parsed user overrides
     * @return immutable list of effective tools ready for generation
     * @throws GeneratorValidationException when resulting configuration is invalid
     */
    public List<ToolDefinition> apply(List<ToolDefinition> baseTools, GeneratorOverrides overrides) {
        Set<String> knownOperationIds = baseTools.stream()
                .map(ToolDefinition::operationId)
                .collect(java.util.stream.Collectors.toSet());
        Set<String> knownToolNames = baseTools.stream()
                .map(ToolDefinition::toolName)
                .collect(java.util.stream.Collectors.toSet());
        validateOverrideReferences(knownOperationIds, knownToolNames, overrides);

        Map<String, GeneratorOverrides.ToolOverride> overridesByOperationId = overrides.toolOverridesByOperationId();
        Map<String, GeneratorOverrides.ToolOverride> overridesByToolName = overrides.toolOverridesByToolName();
        GeneratorOverrides.ToolDefaults toolDefaults = overrides.mcp().toolDefaults();
        GeneratorOverrides.ToolSelection selection = overrides.mcp().selection();
        List<ToolDefinition> resolved = new ArrayList<>();

        for (ToolDefinition baseTool : baseTools) {
            if (!isSelected(baseTool, selection)) {
                continue;
            }

            ToolDefinition resolvedTool = applySingleOverride(baseTool, toolDefaults);
            resolvedTool = applySingleOverride(
                    resolvedTool,
                    baseTool.operationId(),
                    overridesByToolName.get(baseTool.toolName())
            );
            resolvedTool = applySingleOverride(
                    resolvedTool,
                    baseTool.operationId(),
                    overridesByOperationId.get(baseTool.operationId())
            );

            if (!resolvedTool.enabled()) {
                continue;
            }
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

    private ToolDefinition applySingleOverride(
            ToolDefinition baseTool,
            GeneratorOverrides.ToolDefaults defaults
    ) {
        if (defaults == null) {
            return baseTool;
        }

        return new ToolDefinition(
                baseTool.operationId(),
                baseTool.toolName(),
                baseTool.description(),
                baseTool.httpMethod(),
                baseTool.path(),
                defaults.enabled() == null ? baseTool.enabled() : defaults.enabled(),
                defaults.tags() == null ? baseTool.tags() : defaults.tags(),
                baseTool.inputSchema(),
                baseTool.outputSchema(),
                defaults.exposurePolicy() == null ? baseTool.exposurePolicy() : defaults.exposurePolicy(),
                defaults.securityPolicy() == null ? baseTool.securityPolicy() : defaults.securityPolicy(),
                defaults.auditPolicy() == null ? baseTool.auditPolicy() : defaults.auditPolicy(),
                defaults.rateLimitPolicy() == null ? baseTool.rateLimitPolicy() : defaults.rateLimitPolicy()
        );
    }

    private ToolDefinition applySingleOverride(
            ToolDefinition baseTool,
            String operationId,
            GeneratorOverrides.ToolOverride override
    ) {
        if (override == null) {
            return baseTool;
        }

        String toolName = resolveToolName(operationId, baseTool.toolName(), override.exposedName());
        String description = override.description() == null ? baseTool.description() : override.description();
        boolean enabled = override.enabled() == null ? baseTool.enabled() : override.enabled();
        List<String> tags = override.tags() == null ? baseTool.tags() : override.tags();
        ExposurePolicy exposurePolicy = override.exposurePolicy() == null
                ? baseTool.exposurePolicy()
                : override.exposurePolicy();
        SecurityPolicy securityPolicy = override.securityPolicy() == null
                ? baseTool.securityPolicy()
                : override.securityPolicy();
        AuditPolicy auditPolicy = override.auditPolicy() == null
                ? baseTool.auditPolicy()
                : override.auditPolicy();
        RateLimitPolicy rateLimitPolicy = override.rateLimitPolicy() == null
                ? baseTool.rateLimitPolicy()
                : override.rateLimitPolicy();

        return new ToolDefinition(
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
    }

    private boolean isSelected(ToolDefinition tool, GeneratorOverrides.ToolSelection selection) {
        boolean hasIncludes = !selection.includeOperationIds().isEmpty() || !selection.includeToolNames().isEmpty();
        if (hasIncludes) {
            boolean matchesInclude = selection.includeOperationIds().contains(tool.operationId())
                    || selection.includeToolNames().contains(tool.toolName());
            if (!matchesInclude) {
                return false;
            }
        }
        boolean matchesExclude = selection.excludeOperationIds().contains(tool.operationId())
                || selection.excludeToolNames().contains(tool.toolName());
        return !matchesExclude;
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
