package io.github.structuralexplainability.formalmodelkit.refinery;

import java.util.List;

/**
 * The observed result of one Refinery task.
 *
 * @param label           task label
 * @param kind            propagate or generate
 * @param statements      statements appended to the problem
 * @param problemSha256   SHA-256 of the problem file
 * @param composedSha256  SHA-256 of the composed problem text that Refinery loaded
 * @param outcome         the outcome in Refinery's terms, or null when the problem could not be loaded
 * @param error           Refinery's diagnostic when the problem could not be loaded, or null
 * @param values          truth values of the requested atoms
 * @param inconsistencies error values found by propagation (propagate)
 * @param seed            random seed (generate; 0 for propagate)
 * @param maxSolutions    maximum number of solutions requested (generate; 0 for propagate)
 * @param solutionCount   distinct solutions found (generate; 0 for propagate)
 * @param timeoutMillis   time limit in milliseconds (generate; 0 for propagate)
 * @param millis          elapsed time in milliseconds
 * @param instanceFiles   files the generated models were written to
 */
public record RefineryTaskResult(
    String label,
    RefineryTaskKind kind,
    List<String> statements,
    String problemSha256,
    String composedSha256,
    RefineryOutcome outcome,
    String error,
    List<RefineryEngine.AtomValue> values,
    List<String> inconsistencies,
    long seed,
    int maxSolutions,
    int solutionCount,
    long timeoutMillis,
    long millis,
    List<String> instanceFiles) {
}
