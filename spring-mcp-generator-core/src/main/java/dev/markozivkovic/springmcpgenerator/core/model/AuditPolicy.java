package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;

/**
 * Effective audit policy for a single tool in the canonical model.
 *
 * <p>The generator and runtime templates treat this as post-override state.
 * Validation fails fast when masking is configured while auditing is disabled.</p>
 *
 * <p>Stable canonical model API.</p>
 */
public record AuditPolicy(boolean enabled, List<String> maskFields) {

    public AuditPolicy {
        maskFields = maskFields == null ? List.of() : List.copyOf(maskFields);
        if (!enabled && !maskFields.isEmpty()) {
            throw new IllegalArgumentException("audit.maskFields requires audit.enabled=true");
        }
    }

    /**
     * Returns the default audit policy used when no explicit policy is provided.
     */
    public static AuditPolicy defaultPolicy() {
        return new AuditPolicy(false, List.of());
    }
}
