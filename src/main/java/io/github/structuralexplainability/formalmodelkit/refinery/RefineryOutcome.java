package io.github.structuralexplainability.formalmodelkit.refinery;

import java.util.Arrays;
import java.util.Optional;

/**
 * The outcome of one Refinery task, in Refinery's own terms.
 *
 * <p>These outcomes are not Alloy outcomes, not Z3 statuses, and not proof
 * results. Propagation is sound but need not be complete: a value left
 * {@code unknown} by propagation may still be decided in every completion.
 * Generation works within the problem's scopes: {@code unsatisfiable} is the
 * generator's report that no consistent model exists within them, and
 * {@code timeout} says nothing about whether a model exists.
 */
public enum RefineryOutcome {

    /** Propagation finished and the consistency check found no error value. */
    CONSISTENT("consistent", RefineryTaskKind.PROPAGATE,
        "propagation found no error value; the partial model may still have no consistent completion"),
    /** Propagation finished and the consistency check found error values. */
    INCONSISTENT("inconsistent", RefineryTaskKind.PROPAGATE,
        "propagation derived an error value; no consistent model refines this partial model"),
    /** Refinery rejected the partial model during propagation. */
    PROPAGATION_REJECTED("propagation-rejected", RefineryTaskKind.PROPAGATE,
        "Refinery rejected the partial model during propagation"),
    /** The generator found a consistent model. */
    SUCCESS("success", RefineryTaskKind.GENERATE,
        "a consistent model refining the partial model exists within its scopes"),
    /** The generator reported that no consistent model exists. */
    UNSATISFIABLE("unsatisfiable", RefineryTaskKind.GENERATE,
        "the generator reported no consistent model within the scopes; bounded evidence, not a proof"),
    /** The generator stopped at its time limit. */
    TIMEOUT("timeout", RefineryTaskKind.GENERATE,
        "no model was generated within the time limit; this does not show that none exists"),
    /** The generator could not start because the initial partial model was rejected. */
    INITIALIZATION_REJECTED("initialization-rejected", RefineryTaskKind.GENERATE,
        "the initial partial model was rejected before search, so no model refines it");

    private final String id;
    private final RefineryTaskKind kind;
    private final String meaning;

    RefineryOutcome(String id, RefineryTaskKind kind, String meaning) {
        this.id = id;
        this.kind = kind;
        this.meaning = meaning;
    }

    /**
     * Returns the identifier used in scenario files and reports.
     *
     * @return the identifier, for example {@code unsatisfiable}
     */
    public String id() {
        return id;
    }

    /**
     * Returns the task kind this outcome belongs to.
     *
     * @return propagate or generate
     */
    public RefineryTaskKind kind() {
        return kind;
    }

    /**
     * Returns a plain-language meaning with its qualification.
     *
     * @return the meaning
     */
    public String meaning() {
        return meaning;
    }

    /**
     * Returns whether this outcome shows a consistent (partial or generated) model,
     * so that judgments that presuppose consistency may be interpreted.
     *
     * @return true for {@code consistent} and {@code success}
     */
    public boolean isConsistent() {
        return this == CONSISTENT || this == SUCCESS;
    }

    /**
     * Maps a propagation result to an outcome.
     *
     * @param p the propagation result
     * @return the outcome
     */
    public static RefineryOutcome of(RefineryEngine.Propagation p) {
        if (p.propagationRejected()) {
            return PROPAGATION_REJECTED;
        }
        return p.consistent() ? CONSISTENT : INCONSISTENT;
    }

    /**
     * Maps a generation result to an outcome.
     *
     * @param g the generation result
     * @return the outcome
     */
    public static RefineryOutcome of(RefineryEngine.Generation g) {
        return switch (g.result()) {
            case "SUCCESS" -> SUCCESS;
            case "UNSATISFIABLE" -> UNSATISFIABLE;
            case "TIMEOUT" -> TIMEOUT;
            case "INITIALIZATION_REJECTED" -> INITIALIZATION_REJECTED;
            default -> throw new IllegalStateException("unknown Refinery GeneratorResult " + g.result());
        };
    }

    /**
     * Looks up an outcome by identifier.
     *
     * @param id the identifier
     * @return the outcome, if any
     */
    public static Optional<RefineryOutcome> fromId(String id) {
        return Arrays.stream(values()).filter(o -> o.id.equals(id)).findFirst();
    }

    @Override
    public String toString() {
        return id;
    }
}
