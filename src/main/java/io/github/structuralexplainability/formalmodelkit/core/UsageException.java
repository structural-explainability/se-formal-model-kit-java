package io.github.structuralexplainability.formalmodelkit.core;

/** A usage or configuration error, reported with exit code 2. */
public final class UsageException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message explanation shown to the user
     */
    public UsageException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a cause.
     *
     * @param message explanation shown to the user
     * @param cause   underlying cause
     */
    public UsageException(String message, Throwable cause) {
        super(message, cause);
    }
}
