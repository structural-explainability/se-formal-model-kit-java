package io.github.structuralexplainability.formalmodelkit.refinery;

import java.nio.file.Path;
import java.util.List;

/**
 * The boundary between the kit and the Refinery API.
 *
 * <p>The kit's own code targets Java 21 and never touches Refinery classes.
 * The implementation lives in the {@code refineryEngine} source set, is
 * compiled for the Java release Refinery requires, and is loaded at run time
 * in its own class loader together with Refinery's libraries
 * (see {@link RefineryDistribution}). Only JDK types and the records below
 * cross this boundary.
 */
public interface RefineryEngine extends AutoCloseable {

    /** Fully qualified name of the implementation class in the engine jar. */
    String IMPLEMENTATION = "io.github.structuralexplainability.formalmodelkit.refinery.engine.StandaloneRefineryEngine";

    /**
     * Raised when Refinery cannot load the problem text: a syntax error,
     * an unresolved reference, or another diagnostic reported by Refinery.
     */
    final class InvalidProblemException extends Exception {
        private static final long serialVersionUID = 1L;

        /**
         * Creates the exception.
         *
         * @param message Refinery's diagnostic message
         */
        public InvalidProblemException(String message) {
            super(message);
        }
    }

    /**
     * The truth value of one ground atom, as Refinery reports it.
     *
     * @param atom  the atom as written, for example {@code E(a, d)}
     * @param value {@code true}, {@code false}, {@code unknown}, or {@code error};
     *              or null when the atom could not be evaluated
     * @param error why the atom could not be evaluated, or null
     */
    record AtomValue(String atom, String value, String error) {
    }

    /**
     * The result of building the partial model and running propagation, without generation.
     *
     * @param propagationRejected whether Refinery rejected the model during propagation
     * @param consistent          whether Refinery's consistency check found no error values
     * @param inconsistencies     Refinery's description of each error value found; empty when consistent
     * @param values              the requested atoms' truth values after propagation
     * @param millis              elapsed time in milliseconds
     */
    record Propagation(
        boolean propagationRejected,
        boolean consistent,
        List<String> inconsistencies,
        List<AtomValue> values,
        long millis) {
    }

    /**
     * The result of one generation run.
     *
     * @param result        Refinery's {@code GeneratorResult}: {@code SUCCESS}, {@code UNSATISFIABLE}, or {@code TIMEOUT};
     *                      or {@code INITIALIZATION_REJECTED} when the generator could not be created
     *                      because the initial partial model was rejected
     * @param seed          random seed used
     * @param maxSolutions  maximum number of solutions requested
     * @param solutionCount number of distinct solutions found
     * @param timeoutMillis time limit in milliseconds
     * @param values        the requested atoms' truth values in the first solution; empty when none was found
     * @param solutions     each solution serialized as Refinery problem text; empty unless requested
     * @param millis        elapsed time in milliseconds
     */
    record Generation(
        String result,
        long seed,
        int maxSolutions,
        int solutionCount,
        long timeoutMillis,
        List<AtomValue> values,
        List<String> solutions,
        long millis) {
    }

    /**
     * Returns the Refinery version the engine was compiled against.
     *
     * @return for example {@code 0.3.0}
     */
    String refineryVersion();

    /**
     * Loads a problem and runs propagation only.
     *
     * @param text    problem text
     * @param path    the problem file the text came from, used to resolve imports
     * @param atoms   ground atoms whose truth values to report
     * @return the propagation result
     * @throws InvalidProblemException if Refinery cannot load the problem
     */
    Propagation propagate(String text, Path path, List<String> atoms) throws InvalidProblemException;

    /**
     * Loads a problem and runs Refinery's model generator.
     *
     * @param text          problem text
     * @param path          the problem file the text came from, used to resolve imports
     * @param seed          random seed
     * @param maxSolutions  maximum number of distinct solutions to search for
     * @param timeoutMillis time limit in milliseconds
     * @param atoms         ground atoms whose truth values to report in the first solution
     * @param serialize     whether to serialize each solution as problem text
     * @return the generation result
     * @throws InvalidProblemException if Refinery cannot load the problem
     */
    Generation generate(String text, Path path, long seed, int maxSolutions, long timeoutMillis,
        List<String> atoms, boolean serialize) throws InvalidProblemException;

    @Override
    void close();
}
