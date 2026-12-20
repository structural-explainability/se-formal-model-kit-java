package io.github.structuralexplainability.formalmodelkit.refinery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Compares a scenario's expected outcomes with the observed results of its tasks. */
public final class RefineryScenarioCheck {

    private RefineryScenarioCheck() {
    }

    /** Status of one row of a check. */
    public enum Status {
        /** The observed outcome and values match the expectation. */
        OK("ok"),
        /** The outcome, a value, a precondition, or loading failed. */
        FAIL("FAIL");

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
     * @param task     the task
     * @param observed the observed result
     * @param status   ok or FAIL
     * @param reasons  why the row failed; empty when it passed
     */
    public record Row(RefineryScenario.Task task, RefineryTaskResult observed, Status status, List<String> reasons) {
    }

    /**
     * Compares expectations with observed results, in task order.
     *
     * @param scenario the scenario
     * @param results  observed results, one per task, in task order
     * @return one row per task
     */
    public static List<Row> compare(RefineryScenario scenario, List<RefineryTaskResult> results) {
        if (results.size() != scenario.tasks().size()) {
            throw new IllegalArgumentException("one result per task is required");
        }
        Map<String, RefineryTaskResult> byLabel = new HashMap<>();
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            RefineryScenario.Task task = scenario.tasks().get(i);
            RefineryTaskResult r = results.get(i);
            byLabel.put(task.label(), r);
            List<String> reasons = new ArrayList<>();
            if (r.error() != null) {
                reasons.add("Refinery could not load the problem: " + r.error());
                rows.add(new Row(task, r, Status.FAIL, List.copyOf(reasons)));
                continue;
            }
            if (task.requires() != null) {
                RefineryTaskResult pre = byLabel.get(task.requires());
                if (pre == null || pre.outcome() == null || !pre.outcome().isConsistent()) {
                    reasons.add("requires " + task.requires() + " to observe a consistent model, but it observed "
                        + (pre == null || pre.outcome() == null ? "no outcome" : pre.outcome())
                        + "; this judgment presupposes consistency and is not interpreted");
                }
            }
            if (r.outcome() != task.expected()) {
                reasons.add("observed " + r.outcome() + ", expected " + task.expected());
            }
            if (task.solutionCount() != null && r.solutionCount() != task.solutionCount()) {
                reasons.add("found " + r.solutionCount() + " distinct solutions, expected " + task.solutionCount());
            }
            Map<String, RefineryEngine.AtomValue> observed = new HashMap<>();
            for (RefineryEngine.AtomValue v : r.values()) {
                observed.put(v.atom(), v);
            }
            for (Map.Entry<String, String> e : task.values().entrySet()) {
                RefineryEngine.AtomValue v = observed.get(e.getKey());
                if (v == null) {
                    if (r.outcome() == task.expected()) {
                        reasons.add(e.getKey() + ": not evaluated");
                    }
                } else if (v.error() != null) {
                    reasons.add(e.getKey() + ": " + v.error());
                } else if (!e.getValue().equals(v.value())) {
                    reasons.add(e.getKey() + " is " + v.value() + ", expected " + e.getValue());
                }
            }
            rows.add(new Row(task, r, reasons.isEmpty() ? Status.OK : Status.FAIL, List.copyOf(reasons)));
        }
        return rows;
    }
}
