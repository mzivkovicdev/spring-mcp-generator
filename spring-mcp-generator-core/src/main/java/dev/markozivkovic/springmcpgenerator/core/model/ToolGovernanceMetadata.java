package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Effective governance/security metadata attached to a canonical tool.
 *
 * <p>This structure is the single source for enablement, exposure, auth, audit, and
 * rate-limit metadata after config defaults and overrides are applied.</p>
 *
 * <p>Stable canonical model API.</p>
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

    /**
     * Returns default governance metadata used when no explicit metadata is provided.
     */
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
