package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Effective security policy metadata for a tool.
 *
 * <p>This flag is consumed by generated governance runtime hooks and exported as part of
 * the effective governance state.</p>
 *
 * <p>Stable canonical model API.</p>
 */
public record SecurityPolicy(boolean authRequired) {

    /**
     * Backward-compatible accessor for previous naming.
     */
    public boolean authenticated() {
        return authRequired;
    }

    /**
     * Returns the default security policy ({@code authRequired=false}).
     */
    public static SecurityPolicy defaultPolicy() {
        return new SecurityPolicy(false);
    }
}
