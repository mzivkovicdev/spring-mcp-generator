package dev.markozivkovic.springmcpgenerator.core.model;

import java.util.List;

/**
 * Future policy hook for auditing.
 */
public record AuditPolicy(boolean enabled, List<String> maskFields) {

    public AuditPolicy {
        maskFields = maskFields == null ? List.of() : List.copyOf(maskFields);
        if (!enabled && !maskFields.isEmpty()) {
            throw new IllegalArgumentException("audit.maskFields requires audit.enabled=true");
        }
    }

    /**
     * Default audit policy: disabled with no masking fields.
     */
    public static AuditPolicy defaultPolicy() {
        return new AuditPolicy(false, List.of());
    }
}
