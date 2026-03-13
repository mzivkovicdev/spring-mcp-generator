package dev.markozivkovic.generated.orders.config;

import java.util.List;

public record ToolRegistration(
        String name,
        String description,
        String httpMethod,
        String path,
        List<String> tags,
        boolean requiresAuthentication,
        boolean auditEnabled,
        Integer requestsPerMinute
) {
}
