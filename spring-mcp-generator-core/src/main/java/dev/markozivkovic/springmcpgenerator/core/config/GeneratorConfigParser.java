package dev.markozivkovic.springmcpgenerator.core.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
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

            List<String> tags = asStringList(tool.get("tags"), "mcp.tools.tags");
            ExposurePolicy exposurePolicy = parseExposurePolicy(childMap(tool, "exposure"));
            SecurityPolicy securityPolicy = parseSecurityPolicy(childMap(tool, "security"));
            AuditPolicy auditPolicy = parseAuditPolicy(childMap(tool, "audit"));
            RateLimitPolicy rateLimitPolicy = parseRateLimitPolicy(childMap(tool, "rateLimit"));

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

    private ExposurePolicy parseExposurePolicy(Map<String, Object> exposure) {
        if (exposure.isEmpty()) {
            return ExposurePolicy.defaultPolicy();
        }
        Boolean exposed = asBoolean(exposure.get("exposed"));
        String level = asString(exposure.get("level"));
        return new ExposurePolicy(Boolean.FALSE.equals(exposed) ? false : true, level);
    }

    private SecurityPolicy parseSecurityPolicy(Map<String, Object> security) {
        if (security.isEmpty()) {
            return SecurityPolicy.defaultPolicy();
        }
        return new SecurityPolicy(Boolean.TRUE.equals(asBoolean(security.get("authenticated"))));
    }

    private AuditPolicy parseAuditPolicy(Map<String, Object> audit) {
        if (audit.isEmpty()) {
            return AuditPolicy.defaultPolicy();
        }
        boolean enabled = Boolean.TRUE.equals(asBoolean(audit.get("enabled")));
        List<String> maskFields = asStringList(audit.get("maskFields"), "mcp.tools.audit.maskFields");
        return new AuditPolicy(enabled, maskFields);
    }

    private RateLimitPolicy parseRateLimitPolicy(Map<String, Object> rateLimit) {
        if (rateLimit.isEmpty()) {
            return RateLimitPolicy.defaultPolicy();
        }
        Integer rpm = asInteger(rateLimit.get("requestsPerMinute"));
        return new RateLimitPolicy(rpm);
    }

    @SuppressWarnings("unchecked")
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

    private List<String> asStringList(Object value, String fieldName) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new GeneratorValidationException(fieldName + " must be a list of strings");
        }

        List<String> output = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof String s)) {
                throw new GeneratorValidationException(fieldName + " must contain string values");
            }
            if (!s.isBlank()) {
                output.add(s.trim());
            }
        }
        return output;
    }
}
