package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Future policy hook for security enforcement.
 */
public record SecurityPolicy(boolean authRequired) {

    /**
     * Backward-compatible accessor for previous naming.
     *
     * @return true if authentication is required
     */
    public boolean authenticated() {
        return authRequired;
    }

    /**
     * Default security policy: authentication is not required.
     */
    public static SecurityPolicy defaultPolicy() {
        return new SecurityPolicy(false);
    }
}
