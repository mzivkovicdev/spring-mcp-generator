package dev.markozivkovic.springmcpgenerator.core.validation;

/**
 * Raised when user-provided inputs cannot be mapped to a valid canonical model.
 */
public class GeneratorValidationException extends RuntimeException {

    public GeneratorValidationException(String message) {
        super(message);
    }

    public GeneratorValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
