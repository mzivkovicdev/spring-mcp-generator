package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Governance and security metadata attached to a single canonical tool.
 */
public record ToolGovernanceMetadata(
        boolean enabled,
        List<String> tags,
        ExposurePolicy exposurePolicy,
        SecurityPolicy securityPolicy,
        AuditPolicy auditPolicy,
        RateLimitPolicy rateLimitPolicy
) {

    public ToolGovernanceMetadata {
        tags = tags == null ? List.of() : List.copyOf(tags);
        exposurePolicy = Objects.requireNonNullElse(exposurePolicy, ExposurePolicy.defaultPolicy());
        securityPolicy = Objects.requireNonNullElse(securityPolicy, SecurityPolicy.defaultPolicy());
        auditPolicy = Objects.requireNonNullElse(auditPolicy, AuditPolicy.defaultPolicy());
        rateLimitPolicy = Objects.requireNonNullElse(rateLimitPolicy, RateLimitPolicy.defaultPolicy());
    }

    public static ToolGovernanceMetadata defaultMetadata() {
        return new ToolGovernanceMetadata(
                true,
                List.of(),
                ExposurePolicy.defaultPolicy(),
                SecurityPolicy.defaultPolicy(),
                AuditPolicy.defaultPolicy(),
                RateLimitPolicy.defaultPolicy()
        );
    }
}
