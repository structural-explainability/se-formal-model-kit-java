package io.github.structuralexplainability.formalmodelkit.alloy;

import java.util.Optional;

/** The two kinds of Alloy analysis command. */
public enum AlloyCommandKind {

    /** {@code run}: search for an instance. */
    RUN("run"),
    /** {@code check}: search for a counterexample to an assertion. */
    CHECK("check");

    private final String id;

    AlloyCommandKind(String id) {
        this.id = id;
    }

    /**
     * Returns the keyword as written in Alloy and in scenario files.
     *
     * @return {@code run} or {@code check}
     */
    public String id() {
        return id;
    }

    /**
     * Looks up a kind by keyword.
     *
     * @param id {@code run} or {@code check}
     * @return the kind, if any
     */
    public static Optional<AlloyCommandKind> fromId(String id) {
        for (AlloyCommandKind k : values()) {
            if (k.id.equals(id)) {
                return Optional.of(k);
            }
        }
        return Optional.empty();
    }

    @Override
    public String toString() {
        return id;
    }
}
