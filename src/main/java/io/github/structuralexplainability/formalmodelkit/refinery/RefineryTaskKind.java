package io.github.structuralexplainability.formalmodelkit.refinery;

import java.util.Optional;

/** The two kinds of Refinery analysis the kit runs. */
public enum RefineryTaskKind {

    /**
     * {@code propagate}: build the partial model and run Refinery's propagation
     * and consistency check, without generating a model.
     */
    PROPAGATE("propagate"),
    /**
     * {@code generate}: run Refinery's model generator to refine the partial
     * model into a consistent concrete model within its scopes.
     */
    GENERATE("generate");

    private final String id;

    RefineryTaskKind(String id) {
        this.id = id;
    }

    /**
     * Returns the keyword used in scenario files and reports.
     *
     * @return {@code propagate} or {@code generate}
     */
    public String id() {
        return id;
    }

    /**
     * Looks up a kind by keyword.
     *
     * @param id {@code propagate} or {@code generate}
     * @return the kind, if any
     */
    public static Optional<RefineryTaskKind> fromId(String id) {
        for (RefineryTaskKind k : values()) {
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
