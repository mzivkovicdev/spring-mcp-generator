package dev.markozivkovic.springmcpgenerator.core.model;

/**
 * Future policy hook for security enforcement.
 */
public record SecurityPolicy(boolean authenticated) {

    public static SecurityPolicy defaultPolicy() {
        return new SecurityPolicy(false);
    }
}
