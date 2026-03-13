package ${basePackage}.config;

import java.util.List;

public record ToolRegistration(
        String name,
        String description,
        String httpMethod,
        String path,
        boolean enabled,
        boolean exposed,
        String exposureLevel,
        List<String> tags,
        boolean requiresAuthentication,
        boolean auditEnabled,
        List<String> auditMaskFields,
        Integer requestsPerMinute
) {
}
