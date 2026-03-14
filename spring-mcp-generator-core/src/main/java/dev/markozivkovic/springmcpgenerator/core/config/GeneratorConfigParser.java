package dev.markozivkovic.springmcpgenerator.core.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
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
 * Parses optional mcp-generator.yaml overrides.
 */
public class GeneratorConfigParser {

    private static final Set<String> TOOL_OVERRIDE_KEYS = Set.of(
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
    private static final Set<String> EXPOSURE_KEYS = Set.of("exposed", "level");
    private static final Set<String> SECURITY_KEYS = Set.of("authenticated", "authRequired");
    private static final Set<String> AUDIT_KEYS = Set.of("enabled", "maskFields");
    private static final Set<String> RATE_LIMIT_KEYS = Set.of("requestsPerMinute");

    /**
     * Parses optional mcp-generator.yaml overrides.
     *
     * @param configPath optional generator config file
     * @return empty overrides if the file does not exist or is blank
     * @throws GeneratorValidationException if the file does not exist, is invalid or cannot be read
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

    /**
     * Parses generator overrides from the root map.
     *
     * @param root root map containing generator overrides
     * @return empty overrides if the generator map is empty, otherwise a
     *         parsed {@link GeneratorOverrides.GeneratorProjectOverrides}
     */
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

        GeneratorOverrides.McpServerOverrides server = parseServerOverrides(mcp);
        List<GeneratorOverrides.ToolOverride> tools = parseToolOverrides(mcp);
        return new GeneratorOverrides.McpOverrides(server, tools);
    }

    private GeneratorOverrides.McpServerOverrides parseServerOverrides(Map<String, Object> mcp) {
        Map<String, Object> server = childMap(mcp, "server");
        return new GeneratorOverrides.McpServerOverrides(
                asString(server.get("name")),
                asString(server.get("version"))
        );
    }

    private List<GeneratorOverrides.ToolOverride> parseToolOverrides(Map<String, Object> mcp) {
        Object toolsValue = mcp.get("tools");
        if (toolsValue == null) {
            return List.of();
        }
        if (!(toolsValue instanceof List<?> toolsRaw)) {
            throw new GeneratorValidationException("mcp.tools must be a list");
        }

        List<GeneratorOverrides.ToolOverride> tools = new ArrayList<>();
        Set<String> operationIds = new HashSet<>();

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
            validateAllowedKeys(tool, TOOL_OVERRIDE_KEYS, context);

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

            tools.add(new GeneratorOverrides.ToolOverride(
                    operationId,
                    asBoolean(tool.get("enabled")),
                    asString(tool.get("exposedName")),
                    asString(tool.get("description")),
                    tags,
                    exposurePolicy,
                    securityPolicy,
                    auditPolicy,
                    rateLimitPolicy
            ));
        }

        return tools;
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
}
