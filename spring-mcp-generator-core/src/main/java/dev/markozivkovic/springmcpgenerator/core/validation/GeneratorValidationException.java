package dev.markozivkovic.springmcpgenerator.core.validation;

/**
 * Signals invalid or unsupported user input during parse/map/validation/generation steps.
 *
 * <p>This exception type is used for fail-fast behavior across readers, override processing,
 * and generation planning. Message text is intended to be user-facing in Maven goal output.</p>
 */
public class GeneratorValidationException extends RuntimeException {

    /**
     * Creates a validation exception with a user-facing message.
     *
     * @param message validation failure detail
     */
    public GeneratorValidationException(String message) {
        super(message);
    }

    /**
     * Creates a validation exception with an underlying cause.
     *
     * @param message validation failure detail
     * @param cause underlying parsing/io/runtime cause
     */
    public GeneratorValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
