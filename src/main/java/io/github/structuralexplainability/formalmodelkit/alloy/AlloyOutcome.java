package io.github.structuralexplainability.formalmodelkit.alloy;

import java.util.Arrays;
import java.util.Optional;

/**
 * The outcome of one Alloy command, in Alloy's own terms.
 *
 * <p>These outcomes are not Z3 statuses and are not proof results.
 * Each holds only for the model as written and within the command's scope:
 * a missing counterexample within scope N does not establish the assertion
 * in general, and a larger scope may reveal one.
 */
public enum AlloyOutcome {

    /** A {@code run} command found an instance within scope. */
    INSTANCE_FOUND("instance-found", AlloyCommandKind.RUN,
        "an instance exists within the stated scope"),
    /** A {@code run} command found no instance within scope. */
    NO_INSTANCE("no-instance", AlloyCommandKind.RUN,
        "no instance within the stated scope; a larger scope may admit one"),
    /** A {@code check} command found a counterexample within scope. */
    COUNTEREXAMPLE_FOUND("counterexample-found", AlloyCommandKind.CHECK,
        "the assertion fails in the model within the stated scope"),
    /** A {@code check} command found no counterexample within scope. */
    NO_COUNTEREXAMPLE("no-counterexample", AlloyCommandKind.CHECK,
        "no counterexample within the stated scope; this is not a proof");

    private final String id;
    private final AlloyCommandKind kind;
    private final String meaning;

    AlloyOutcome(String id, AlloyCommandKind kind, String meaning) {
        this.id = id;
        this.kind = kind;
        this.meaning = meaning;
    }

    /**
     * Returns the identifier used in scenario files and reports.
     *
     * @return the identifier, for example {@code no-counterexample}
     */
    public String id() {
        return id;
    }

    /**
     * Returns the command kind this outcome belongs to.
     *
     * @return run or check
     */
    public AlloyCommandKind kind() {
        return kind;
    }

    /**
     * Returns a plain-language meaning, including its scope qualification.
     *
     * @return the meaning
     */
    public String meaning() {
        return meaning;
    }

    /**
     * Maps a solver result to an outcome.
     *
     * @param kind        the command kind
     * @param satisfiable whether the solver found a solution
     * @return the outcome
     */
    public static AlloyOutcome of(AlloyCommandKind kind, boolean satisfiable) {
        return switch (kind) {
            case RUN -> satisfiable ? INSTANCE_FOUND : NO_INSTANCE;
            case CHECK -> satisfiable ? COUNTEREXAMPLE_FOUND : NO_COUNTEREXAMPLE;
        };
    }

    /**
     * Looks up an outcome by identifier.
     *
     * @param id the identifier
     * @return the outcome, if any
     */
    public static Optional<AlloyOutcome> fromId(String id) {
        return Arrays.stream(values()).filter(o -> o.id.equals(id)).findFirst();
    }

    @Override
    public String toString() {
        return id;
    }
}
