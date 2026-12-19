package io.github.structuralexplainability.formalmodelkit.core;

import java.nio.file.Path;

/** A scenario file that cannot be loaded or is invalid; counted as a failure. */
public final class ScenarioException extends Exception {

    private static final long serialVersionUID = 1L;

    /** The scenario file. */
    private final transient Path path;

    /**
     * Creates the exception.
     *
     * @param path    the scenario file
     * @param message what is wrong
     */
    public ScenarioException(Path path, String message) {
        super(path + ": " + message);
        this.path = path;
    }

    /**
     * Returns the scenario file.
     *
     * @return the path
     */
    public Path path() {
        return path;
    }
}
