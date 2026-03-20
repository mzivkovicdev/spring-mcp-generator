package dev.markozivkovic.springmcpgenerator.core.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import dev.markozivkovic.springmcpgenerator.core.model.AuditPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.ExposurePolicy;
import dev.markozivkovic.springmcpgenerator.core.model.RateLimitPolicy;
import dev.markozivkovic.springmcpgenerator.core.model.SecurityPolicy;
import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;

/**
 * Parses {@code mcp-generator.yaml} into typed override structures.
 *
 * <p>The parser applies strict shape validation and fails fast on unknown keys,
 * invalid selector forms, and invalid governance metadata combinations.</p>
 *
 * <p>Public API used by all canonical readers.</p>
 */
public class GeneratorConfigParser {

    private static final Set<String> MCP_KEYS = Set.of(
            "server",
            "tools",
            "toolDefaults",
            "toolOverrides",
            "selection"
    );
    private static final Set<String> LEGACY_TOOL_OVERRIDE_KEYS = Set.of(
            "operationId",
            "enabled",
            "exposedName",
            "description",
            "tags",
            "classification",
            "authRequired",
            "exposure",
            "security",
            "audit",
            "rateLimit"
    );
    private static final Set<String> MODERN_TOOL_OVERRIDE_KEYS = Set.of(
            "enabled",
            "exposedName",
            "description",
            "tags",
            "classification",
            "authRequired",
            "exposure",
            "security",
            "audit",
            "rateLimit"
    );
    private static final Set<String> TOOL_DEFAULT_KEYS = Set.of(
            "enabled",
            "tags",
            "classification",
            "authRequired",
            "exposure",
            "security",
            "audit",
            "rateLimit"
    );
    private static final Set<String> TOOL_OVERRIDES_KEYS = Set.of("byOperationId", "byToolName");
    private static final Set<String> SELECTION_KEYS = Set.of("include", "exclude");
    private static final Set<String> SELECTION_GROUP_KEYS = Set.of("operationIds", "toolNames");
    private static final Set<String> EXPOSURE_KEYS = Set.of("exposed", "level");
    private static final Set<String> SECURITY_KEYS = Set.of("authenticated", "authRequired");
    private static final Set<String> AUDIT_KEYS = Set.of("enabled", "maskFields");
    private static final Set<String> RATE_LIMIT_KEYS = Set.of("requestsPerMinute");

    /**
     * Parses one optional config file.
     *
     * @param configPath path to {@code mcp-generator.yaml}; may be {@code null}
     * @return immutable overrides; {@link GeneratorOverrides#empty()} when no config is provided
     * @throws GeneratorValidationException when the file path is invalid, content is malformed,
     *         or unsupported config keys/values are present
     */
    public GeneratorOverrides parse(final Path configPath) {
        if (configPath == null) {
            return GeneratorOverrides.empty();
        }
        if (!Files.exists(configPath)) {
            throw new GeneratorValidationException("Generator config file does not exist: " + configPath);
        }

        try {
            final String content = Files.readString(configPath);
            if (content.isBlank()) {
                return GeneratorOverrides.empty();
            }
            final Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
            final Object loaded = yaml.load(content);
            if (loaded == null) {
                return GeneratorOverrides.empty();
            }
            if (!(loaded instanceof Map<?, ?> rootMapRaw)) {
                throw new GeneratorValidationException("Generator config root must be a map/object");
            }

            final Map<String, Object> root = asStringObjectMap(rootMapRaw, "root");
            return new GeneratorOverrides(parseGeneratorOverrides(root), parseMcpOverrides(root));
        } catch (IOException e) {
            throw new GeneratorValidationException("Failed to read generator config: " + configPath, e);
        }
    }

    private GeneratorOverrides.GeneratorProjectOverrides parseGeneratorOverrides(final Map<String, Object> root) {
        
        final Map<String, Object> generator = childMap(root, "generator");
        if (generator.isEmpty()) {
            return GeneratorOverrides.GeneratorProjectOverrides.empty();
        }

        return new GeneratorOverrides.GeneratorProjectOverrides(
                asString(generator.get("groupId")),
                asString(generator.get("artifactId")),
                asString(generator.get("version")),
                asString(generator.get("basePackage")),
                asString(generator.get("projectName")),
                asString(generator.get("description"))
        );
    }

    private GeneratorOverrides.McpOverrides parseMcpOverrides(Map<String, Object> root) {
        Map<String, Object> mcp = childMap(root, "mcp");
        if (mcp.isEmpty()) {
            return GeneratorOverrides.McpOverrides.empty();
        }
        validateAllowedKeys(mcp, MCP_KEYS, "mcp");

        GeneratorOverrides.McpServerOverrides server = parseServerOverrides(mcp);
        GeneratorOverrides.ToolDefaults toolDefaults = parseToolDefaults(mcp);
        ParsedLegacyTools legacyTools = parseLegacyToolOverrides(mcp);
        List<GeneratorOverrides.ToolOverride> selectorTools = parseSelectorToolOverrides(mcp);
        List<GeneratorOverrides.ToolOverride> combinedTools = mergeAndValidateToolOverrides(
                legacyTools.tools(),
                selectorTools
        );
        GeneratorOverrides.ToolSelection selection = mergeSelection(
                parseSelection(mcp),
                legacyTools.includeOperationIds()
        );

        return new GeneratorOverrides.McpOverrides(server, toolDefaults, selection, combinedTools);
    }

    private GeneratorOverrides.McpServerOverrides parseServerOverrides(Map<String, Object> mcp) {
        Map<String, Object> server = childMap(mcp, "server");
        return new GeneratorOverrides.McpServerOverrides(
                asString(server.get("name")),
                asString(server.get("version"))
        );
    }

    private GeneratorOverrides.ToolDefaults parseToolDefaults(Map<String, Object> mcp) {
        Map<String, Object> defaults = childMap(mcp, "toolDefaults");
        if (defaults.isEmpty()) {
            return GeneratorOverrides.ToolDefaults.empty();
        }
        validateAllowedKeys(defaults, TOOL_DEFAULT_KEYS, "mcp.toolDefaults");

        List<String> tags = null;
        if (defaults.containsKey("tags") || defaults.containsKey("classification")) {
            tags = parseToolTags(defaults, "mcp.toolDefaults");
        }
        ExposurePolicy exposurePolicy = parseExposurePolicy(
                optionalChildMap(defaults, "exposure"),
                "mcp.toolDefaults.exposure"
        );
        SecurityPolicy securityPolicy = parseSecurityPolicy(
                defaults,
                optionalChildMap(defaults, "security"),
                "mcp.toolDefaults"
        );
        AuditPolicy auditPolicy = parseAuditPolicy(
                optionalChildMap(defaults, "audit"),
                "mcp.toolDefaults.audit"
        );
        RateLimitPolicy rateLimitPolicy = parseRateLimitPolicy(
                optionalChildMap(defaults, "rateLimit"),
                "mcp.toolDefaults.rateLimit"
        );

        return new GeneratorOverrides.ToolDefaults(
                asBoolean(defaults.get("enabled")),
                tags,
                exposurePolicy,
                securityPolicy,
                auditPolicy,
                rateLimitPolicy
        );
    }

    private ParsedLegacyTools parseLegacyToolOverrides(Map<String, Object> mcp) {
        Object toolsValue = mcp.get("tools");
        if (toolsValue == null) {
            return new ParsedLegacyTools(List.of(), List.of());
        }
        if (!(toolsValue instanceof List<?> toolsRaw)) {
            throw new GeneratorValidationException("mcp.tools must be a list");
        }

        List<GeneratorOverrides.ToolOverride> tools = new ArrayList<>();
        Set<String> operationIds = new LinkedHashSet<>();

        for (Object rawTool : toolsRaw) {
            if (!(rawTool instanceof Map<?, ?> rawMap)) {
                throw new GeneratorValidationException("Each mcp.tools item must be a map/object");
            }

            Map<String, Object> tool = asStringObjectMap(rawMap, "mcp.tools item");
            String operationId = asString(tool.get("operationId"));
            if (operationId == null || operationId.isBlank()) {
                throw new GeneratorValidationException("mcp.tools.operationId is required");
            }
            if (!operationIds.add(operationId)) {
                throw new GeneratorValidationException("Duplicate tool override for operationId: " + operationId);
            }
            String context = "mcp.tools[" + operationId + "]";
            validateAllowedKeys(tool, LEGACY_TOOL_OVERRIDE_KEYS, context);
            tools.add(parseToolOverride(tool, operationId, null, context));
        }

        return new ParsedLegacyTools(tools, List.copyOf(operationIds));
    }

    private List<GeneratorOverrides.ToolOverride> parseSelectorToolOverrides(Map<String, Object> mcp) {
        Map<String, Object> toolOverrides = childMap(mcp, "toolOverrides");
        if (toolOverrides.isEmpty()) {
            return List.of();
        }
        validateAllowedKeys(toolOverrides, TOOL_OVERRIDES_KEYS, "mcp.toolOverrides");

        List<GeneratorOverrides.ToolOverride> parsed = new ArrayList<>();
        parsed.addAll(parseSelectorMap(
                optionalChildMap(toolOverrides, "byOperationId"),
                "mcp.toolOverrides.byOperationId",
                true
        ));
        parsed.addAll(parseSelectorMap(
                optionalChildMap(toolOverrides, "byToolName"),
                "mcp.toolOverrides.byToolName",
                false
        ));
        return List.copyOf(parsed);
    }

    private List<GeneratorOverrides.ToolOverride> parseSelectorMap(
            Map<String, Object> selectorMap,
            String context,
            boolean operationIdSelector
    ) {
        if (selectorMap == null || selectorMap.isEmpty()) {
            return List.of();
        }

        List<GeneratorOverrides.ToolOverride> parsed = new ArrayList<>();
        Set<String> selectors = new LinkedHashSet<>();
        for (Map.Entry<String, Object> entry : selectorMap.entrySet()) {
            String selectorValue = asString(entry.getKey());
            if (selectorValue == null) {
                throw new GeneratorValidationException(context + " selector key must not be blank");
            }
            if (!selectors.add(selectorValue)) {
                throw new GeneratorValidationException("Duplicate selector in " + context + ": " + selectorValue);
            }
            if (!(entry.getValue() instanceof Map<?, ?> rawMap)) {
                throw new GeneratorValidationException(context + "[" + selectorValue + "] must be a map/object");
            }
            Map<String, Object> override = asStringObjectMap(rawMap, context + "[" + selectorValue + "]");
            validateAllowedKeys(override, MODERN_TOOL_OVERRIDE_KEYS, context + "[" + selectorValue + "]");
            parsed.add(parseToolOverride(
                    override,
                    operationIdSelector ? selectorValue : null,
                    operationIdSelector ? null : selectorValue,
                    context + "[" + selectorValue + "]"
            ));
        }
        return List.copyOf(parsed);
    }

    private GeneratorOverrides.ToolSelection parseSelection(Map<String, Object> mcp) {
        Map<String, Object> selection = childMap(mcp, "selection");
        if (selection.isEmpty()) {
            return GeneratorOverrides.ToolSelection.empty();
        }
        validateAllowedKeys(selection, SELECTION_KEYS, "mcp.selection");

        Map<String, Object> include = optionalChildMap(selection, "include");
        Map<String, Object> exclude = optionalChildMap(selection, "exclude");
        if (include != null) {
            validateAllowedKeys(include, SELECTION_GROUP_KEYS, "mcp.selection.include");
        }
        if (exclude != null) {
            validateAllowedKeys(exclude, SELECTION_GROUP_KEYS, "mcp.selection.exclude");
        }

        GeneratorOverrides.ToolSelection parsed = new GeneratorOverrides.ToolSelection(
                asStringListStrict(include == null ? null : include.get("operationIds"),
                        "mcp.selection.include.operationIds"),
                asStringListStrict(include == null ? null : include.get("toolNames"),
                        "mcp.selection.include.toolNames"),
                asStringListStrict(exclude == null ? null : exclude.get("operationIds"),
                        "mcp.selection.exclude.operationIds"),
                asStringListStrict(exclude == null ? null : exclude.get("toolNames"),
                        "mcp.selection.exclude.toolNames")
        );
        validateSelectionConflicts(parsed);
        return parsed;
    }

    private GeneratorOverrides.ToolSelection mergeSelection(
            GeneratorOverrides.ToolSelection explicitSelection,
            List<String> legacyIncludeOperationIds
    ) {
        if (legacyIncludeOperationIds == null || legacyIncludeOperationIds.isEmpty()) {
            validateSelectionConflicts(explicitSelection);
            return explicitSelection;
        }

        List<String> includeOperationIds = new ArrayList<>(legacyIncludeOperationIds);
        includeOperationIds.addAll(explicitSelection.includeOperationIds());

        GeneratorOverrides.ToolSelection merged = new GeneratorOverrides.ToolSelection(
                includeOperationIds,
                explicitSelection.includeToolNames(),
                explicitSelection.excludeOperationIds(),
                explicitSelection.excludeToolNames()
        );
        validateSelectionConflicts(merged);
        return merged;
    }

    private List<GeneratorOverrides.ToolOverride> mergeAndValidateToolOverrides(
            List<GeneratorOverrides.ToolOverride> primary,
            List<GeneratorOverrides.ToolOverride> secondary
    ) {
        List<GeneratorOverrides.ToolOverride> merged = new ArrayList<>();
        Set<String> operationIdSelectors = new LinkedHashSet<>();
        Set<String> toolNameSelectors = new LinkedHashSet<>();

        for (GeneratorOverrides.ToolOverride override : concat(primary, secondary)) {
            if (override.operationId() != null && !operationIdSelectors.add(override.operationId())) {
                throw new GeneratorValidationException("Duplicate tool override selector for operationId: "
                        + override.operationId());
            }
            if (override.toolName() != null && !toolNameSelectors.add(override.toolName())) {
                throw new GeneratorValidationException("Duplicate tool override selector for toolName: "
                        + override.toolName());
            }
            merged.add(override);
        }
        return List.copyOf(merged);
    }

    private List<GeneratorOverrides.ToolOverride> concat(
            List<GeneratorOverrides.ToolOverride> first,
            List<GeneratorOverrides.ToolOverride> second
    ) {
        List<GeneratorOverrides.ToolOverride> merged = new ArrayList<>(first);
        merged.addAll(second);
        return merged;
    }

    private GeneratorOverrides.ToolOverride parseToolOverride(
            Map<String, Object> tool,
            String selectorOperationId,
            String selectorToolName,
            String context
    ) {
        List<String> tags = null;
        if (tool.containsKey("tags") || tool.containsKey("classification")) {
            tags = parseToolTags(tool, context);
        }
        ExposurePolicy exposurePolicy = parseExposurePolicy(
                optionalChildMap(tool, "exposure"),
                context + ".exposure"
        );
        SecurityPolicy securityPolicy = parseSecurityPolicy(
                tool,
                optionalChildMap(tool, "security"),
                context
        );
        AuditPolicy auditPolicy = parseAuditPolicy(
                optionalChildMap(tool, "audit"),
                context + ".audit"
        );
        RateLimitPolicy rateLimitPolicy = parseRateLimitPolicy(
                optionalChildMap(tool, "rateLimit"),
                context + ".rateLimit"
        );

        return new GeneratorOverrides.ToolOverride(
                selectorOperationId,
                selectorToolName,
                asBoolean(tool.get("enabled")),
                asString(tool.get("exposedName")),
                asString(tool.get("description")),
                tags,
                exposurePolicy,
                securityPolicy,
                auditPolicy,
                rateLimitPolicy
        );
    }

    private ExposurePolicy parseExposurePolicy(Map<String, Object> exposure, String context) {
        if (exposure == null) {
            return null;
        }
        validateAllowedKeys(exposure, EXPOSURE_KEYS, context);

        Boolean exposed = asBoolean(exposure.get("exposed"));
        String level = asString(exposure.get("level"));
        try {
            return new ExposurePolicy(Boolean.FALSE.equals(exposed) ? false : true, level);
        } catch (IllegalArgumentException e) {
            throw new GeneratorValidationException("Invalid value in " + context + ": " + e.getMessage(), e);
        }
    }

    private SecurityPolicy parseSecurityPolicy(
            Map<String, Object> tool,
            Map<String, Object> security,
            String context
    ) {
        if (security != null) {
            validateAllowedKeys(security, SECURITY_KEYS, context + ".security");
        }

        Boolean topLevelAuthRequired = asBoolean(tool.get("authRequired"));
        Boolean nestedAuthRequired = security == null ? null : asBoolean(security.get("authRequired"));
        Boolean nestedAuthenticated = security == null ? null : asBoolean(security.get("authenticated"));

        Boolean resolved = null;
        resolved = mergeBooleanValue(resolved, topLevelAuthRequired, context + ".authRequired");
        resolved = mergeBooleanValue(resolved, nestedAuthRequired, context + ".security.authRequired");
        resolved = mergeBooleanValue(resolved, nestedAuthenticated, context + ".security.authenticated");

        if (resolved == null) {
            if (security == null && !tool.containsKey("authRequired")) {
                return null;
            }
            return SecurityPolicy.defaultPolicy();
        }
        return new SecurityPolicy(resolved);
    }

    private AuditPolicy parseAuditPolicy(Map<String, Object> audit, String context) {
        if (audit == null) {
            return null;
        }
        validateAllowedKeys(audit, AUDIT_KEYS, context);

        boolean enabled = Boolean.TRUE.equals(asBoolean(audit.get("enabled")));
        List<String> maskFields = asStringListStrict(audit.get("maskFields"), context + ".maskFields");
        try {
            return new AuditPolicy(enabled, maskFields);
        } catch (IllegalArgumentException e) {
            throw new GeneratorValidationException("Invalid value in " + context + ": " + e.getMessage(), e);
        }
    }

    private RateLimitPolicy parseRateLimitPolicy(Map<String, Object> rateLimit, String context) {
        if (rateLimit == null) {
            return null;
        }
        validateAllowedKeys(rateLimit, RATE_LIMIT_KEYS, context);

        Integer rpm = asInteger(rateLimit.get("requestsPerMinute"));
        try {
            return new RateLimitPolicy(rpm);
        } catch (IllegalArgumentException e) {
            throw new GeneratorValidationException("Invalid value in " + context + ": " + e.getMessage(), e);
        }
    }

    private Map<String, Object> asStringObjectMap(Map<?, ?> input, String fieldName) {
        Map<String, Object> output = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : input.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw new GeneratorValidationException(fieldName + " must use string keys");
            }
            output.put(key, entry.getValue());
        }
        return output;
    }

    private Map<String, Object> childMap(Map<String, Object> root, String key) {
        Object value = root.get(key);
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> mapValue)) {
            throw new GeneratorValidationException(key + " must be a map/object");
        }
        return asStringObjectMap(mapValue, key);
    }

    private Map<String, Object> optionalChildMap(Map<String, Object> root, String key) {
        Object value = root.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Map<?, ?> mapValue)) {
            throw new GeneratorValidationException(key + " must be a map/object");
        }
        return asStringObjectMap(mapValue, key);
    }

    private void validateAllowedKeys(Map<String, Object> input, Set<String> allowedKeys, String context) {
        List<String> unknownKeys = input.keySet().stream()
                .filter(key -> !allowedKeys.contains(key))
                .sorted()
                .toList();
        if (!unknownKeys.isEmpty()) {
            throw new GeneratorValidationException("Unsupported key(s) in " + context + ": " + String.join(", ", unknownKeys));
        }
    }

    private Boolean mergeBooleanValue(Boolean current, Boolean candidate, String fieldPath) {
        if (candidate == null) {
            return current;
        }
        if (current != null && !current.equals(candidate)) {
            throw new GeneratorValidationException("Conflicting boolean values for tool auth metadata: "
                    + current + " vs " + candidate + " at " + fieldPath);
        }
        return candidate;
    }

    private void validateSelectionConflicts(GeneratorOverrides.ToolSelection selection) {
        Set<String> includeOperationIds = new LinkedHashSet<>(selection.includeOperationIds());
        includeOperationIds.retainAll(selection.excludeOperationIds());
        if (!includeOperationIds.isEmpty()) {
            throw new GeneratorValidationException("mcp.selection include/exclude conflict for operationIds: "
                    + String.join(", ", includeOperationIds));
        }

        Set<String> includeToolNames = new LinkedHashSet<>(selection.includeToolNames());
        includeToolNames.retainAll(selection.excludeToolNames());
        if (!includeToolNames.isEmpty()) {
            throw new GeneratorValidationException("mcp.selection include/exclude conflict for toolNames: "
                    + String.join(", ", includeToolNames));
        }
    }

    private List<String> parseToolTags(Map<String, Object> tool, String context) {
        List<String> merged = new ArrayList<>();
        merged.addAll(parseTagSource(tool.get("tags"), context + ".tags"));
        merged.addAll(parseTagSource(tool.get("classification"), context + ".classification"));

        Set<String> seen = new LinkedHashSet<>();
        for (String value : merged) {
            if (!seen.add(value)) {
                throw new GeneratorValidationException("Duplicate tag/classification value in " + context + ": " + value);
            }
        }
        return List.copyOf(merged);
    }

    private List<String> parseTagSource(Object rawValue, String fieldName) {
        if (rawValue == null) {
            return List.of();
        }
        if (rawValue instanceof String scalar) {
            String normalized = scalar.trim();
            if (normalized.isEmpty()) {
                throw new GeneratorValidationException(fieldName + " must not contain blank string values");
            }
            return List.of(normalized);
        }
        return asStringListStrict(rawValue, fieldName);
    }

    private String asString(Object value) {
        if (value == null) {
            return null;
        }
        String raw = String.valueOf(value).trim();
        return raw.isEmpty() ? null : raw;
    }

    private Boolean asBoolean(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        String raw = String.valueOf(value).trim();
        if ("true".equalsIgnoreCase(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw)) {
            return false;
        }
        throw new GeneratorValidationException("Expected boolean value but got: " + value);
    }

    private Integer asInteger(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Integer i) {
            return i;
        }
        if (value instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw new GeneratorValidationException("Expected integer value but got: " + value, e);
        }
    }

    private List<String> asStringListStrict(Object value, String fieldName) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new GeneratorValidationException(fieldName + " must be a list of strings");
        }

        List<String> output = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : list) {
            if (!(item instanceof String s)) {
                throw new GeneratorValidationException(fieldName + " must contain string values");
            }
            String normalized = s.trim();
            if (normalized.isEmpty()) {
                throw new GeneratorValidationException(fieldName + " must not contain blank string values");
            }
            if (!seen.add(normalized)) {
                throw new GeneratorValidationException("Duplicate value '" + normalized + "' in " + fieldName);
            }
            output.add(normalized);
        }
        return output;
    }

    private record ParsedLegacyTools(
            List<GeneratorOverrides.ToolOverride> tools,
            List<String> includeOperationIds
    ) {
    }
}
