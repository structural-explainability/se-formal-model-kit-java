package io.github.structuralexplainability.formalmodelkit.alloy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Compares a scenario's expected outcomes with the observed results of its model.
 */
public final class AlloyScenarioCheck {

    private AlloyScenarioCheck() {
    }

    /** Status of one row of a check. */
    public enum Status {
        /** The observed outcome matches the expectation. */
        OK("ok"),
        /** The observed outcome, kind, scope, or presence does not match. */
        FAIL("FAIL"),
        /** The model has a command the scenario does not check. */
        UNCHECKED("-");

        private final String text;

        Status(String text) {
            this.text = text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    /**
     * One row of a check.
     *
     * @param label         command label
     * @param kind          command kind, from the scenario or else the model
     * @param scope         observed scope text, or the expected scope when the command is missing
     * @param expected      expected outcome, or null for an unchecked command
     * @param observed      observed result, or null when the command is missing
     * @param status        ok, FAIL, or unchecked
     * @param reasons       why the row failed; empty when it passed
     */
    public record Row(
        String label,
        AlloyCommandKind kind,
        String scope,
        AlloyOutcome expected,
        AlloyCommandResult observed,
        Status status,
        List<String> reasons) {
    }

    /**
     * Compares expectations with observed results.
     *
     * @param scenario the scenario
     * @param results  observed results for the scenario's model
     * @return one row per expectation, then one per unchecked command
     */
    public static List<Row> compare(AlloyScenario scenario, List<AlloyCommandResult> results) {
        Map<String, AlloyCommandResult> byLabel = results.stream()
            .collect(Collectors.toMap(AlloyCommandResult::label, Function.identity(), (a, b) -> a));
        List<Row> rows = new ArrayList<>();
        for (AlloyScenario.Expectation e : scenario.commands()) {
            AlloyCommandResult r = byLabel.remove(e.label());
            List<String> reasons = new ArrayList<>();
            if (r == null) {
                reasons.add("command " + e.label() + " not found in " + scenario.model().getFileName());
                rows.add(new Row(e.label(), e.kind(), e.scope() == null ? "" : e.scope(), e.expected(), null,
                    Status.FAIL, reasons));
                continue;
            }
            if (r.kind() != e.kind()) {
                reasons.add("model declares " + r.kind() + ", scenario expects " + e.kind());
            }
            if (e.scope() != null && !normalize(e.scope()).equals(normalize(r.scopeText()))) {
                reasons.add("scope is \"" + r.scopeText() + "\", scenario expects \"" + e.scope() + "\"");
            }
            if (r.outcome() != e.expected()) {
                reasons.add("observed " + r.outcome() + ", expected " + e.expected());
            }
            String own = ownExpectDisagreement(r);
            if (own != null) {
                reasons.add(own);
            }
            rows.add(new Row(e.label(), e.kind(), r.scopeText(), e.expected(), r,
                reasons.isEmpty() ? Status.OK : Status.FAIL, List.copyOf(reasons)));
        }
        for (AlloyCommandResult r : results) {
            if (byLabel.containsKey(r.label())) {
                rows.add(new Row(r.label(), r.kind(), r.scopeText(), null, r, Status.UNCHECKED, List.of()));
            }
        }
        return rows;
    }

    /**
     * Reports when a command's own Alloy {@code expect} value disagrees with the solver.
     *
     * @param r an observed result
     * @return a reason, or null when there is no {@code expect} value or it agrees
     */
    static String ownExpectDisagreement(AlloyCommandResult r) {
        if (r.expects() < 0) {
            return null;
        }
        boolean satisfiable = r.outcome() == AlloyOutcome.INSTANCE_FOUND
            || r.outcome() == AlloyOutcome.COUNTEREXAMPLE_FOUND;
        boolean expectedSat = r.expects() == 1;
        return satisfiable == expectedSat ? null
            : "the model's own \"expect " + r.expects() + "\" disagrees with the observed " + r.outcome();
    }

    private static String normalize(String scope) {
        return scope.trim().replaceAll("\\s+", " ");
    }
}
