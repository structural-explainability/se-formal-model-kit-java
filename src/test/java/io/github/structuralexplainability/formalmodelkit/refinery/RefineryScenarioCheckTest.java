package io.github.structuralexplainability.formalmodelkit.refinery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

class RefineryScenarioCheckTest {

    private static RefineryScenario.Task task(String label, RefineryTaskKind kind, String requires,
        RefineryOutcome expected, Map<String, String> values) {
        return new RefineryScenario.Task(label, kind, List.of(), requires, expected, values, 1, 1, null, 60, null);
    }

    private static RefineryTaskResult result(String label, RefineryTaskKind kind, RefineryOutcome outcome,
        List<RefineryEngine.AtomValue> values, String error) {
        return new RefineryTaskResult(label, kind, List.of(), "p", "c", outcome, error, values, List.of(),
            1, 1, outcome == RefineryOutcome.SUCCESS ? 1 : 0, 60_000, 5, List.of());
    }

    private static RefineryScenario scenario(RefineryScenario.Task... tasks) {
        return new RefineryScenario(Path.of("s.toml"), "s", "q", List.of(), Path.of("p.problem"), "l", List.of(tasks));
    }

    @Test
    void matchingOutcomesAndValuesPass() {
        RefineryScenario s = scenario(
            task("p", RefineryTaskKind.PROPAGATE, null, RefineryOutcome.CONSISTENT, Map.of("E(a, b)", "unknown")),
            task("g", RefineryTaskKind.GENERATE, "p", RefineryOutcome.UNSATISFIABLE, Map.of()));
        List<RefineryScenarioCheck.Row> rows = RefineryScenarioCheck.compare(s, List.of(
            result("p", RefineryTaskKind.PROPAGATE, RefineryOutcome.CONSISTENT,
                List.of(new RefineryEngine.AtomValue("E(a, b)", "unknown", null)), null),
            result("g", RefineryTaskKind.GENERATE, RefineryOutcome.UNSATISFIABLE, List.of(), null)));
        assertEquals(RefineryScenarioCheck.Status.OK, rows.get(0).status(), rows.get(0).reasons().toString());
        assertEquals(RefineryScenarioCheck.Status.OK, rows.get(1).status(), rows.get(1).reasons().toString());
    }

    @Test
    void timeoutIsNotUnsatisfiable() {
        RefineryScenario s = scenario(task("g", RefineryTaskKind.GENERATE, null, RefineryOutcome.UNSATISFIABLE, Map.of()));
        RefineryScenarioCheck.Row row = RefineryScenarioCheck.compare(s, List.of(
            result("g", RefineryTaskKind.GENERATE, RefineryOutcome.TIMEOUT, List.of(), null))).get(0);
        assertEquals(RefineryScenarioCheck.Status.FAIL, row.status());
        assertTrue(row.reasons().get(0).contains("observed timeout, expected unsatisfiable"), row.reasons().toString());
    }

    @Test
    void aWrongSolutionCountFails() {
        RefineryScenario.Task t = new RefineryScenario.Task("g", RefineryTaskKind.GENERATE, List.of(), null,
            RefineryOutcome.SUCCESS, Map.of(), 1, 5, 3, 60, null);
        RefineryScenarioCheck.Row row = RefineryScenarioCheck.compare(scenario(t), List.of(
            result("g", RefineryTaskKind.GENERATE, RefineryOutcome.SUCCESS, List.of(), null))).get(0);
        assertEquals(RefineryScenarioCheck.Status.FAIL, row.status());
        assertTrue(row.reasons().contains("found 1 distinct solutions, expected 3"), row.reasons().toString());
    }

    @Test
    void anUnmetRequirementFailsEvenWhenTheOutcomeMatches() {
        RefineryScenario s = scenario(
            task("base", RefineryTaskKind.GENERATE, null, RefineryOutcome.SUCCESS, Map.of()),
            task("forbidden", RefineryTaskKind.GENERATE, "base", RefineryOutcome.UNSATISFIABLE, Map.of()));
        List<RefineryScenarioCheck.Row> rows = RefineryScenarioCheck.compare(s, List.of(
            result("base", RefineryTaskKind.GENERATE, RefineryOutcome.UNSATISFIABLE, List.of(), null),
            result("forbidden", RefineryTaskKind.GENERATE, RefineryOutcome.UNSATISFIABLE, List.of(), null)));
        RefineryScenarioCheck.Row row = rows.get(1);
        assertEquals(RefineryScenarioCheck.Status.FAIL, row.status());
        assertTrue(row.reasons().get(0).contains("presupposes consistency"), row.reasons().toString());
    }

    @Test
    void aWrongTruthValueFails() {
        RefineryScenario s = scenario(task("p", RefineryTaskKind.PROPAGATE, null, RefineryOutcome.CONSISTENT,
            Map.of("E(a, b)", "true")));
        RefineryScenarioCheck.Row row = RefineryScenarioCheck.compare(s, List.of(
            result("p", RefineryTaskKind.PROPAGATE, RefineryOutcome.CONSISTENT,
                List.of(new RefineryEngine.AtomValue("E(a, b)", "unknown", null)), null))).get(0);
        assertEquals(RefineryScenarioCheck.Status.FAIL, row.status());
        assertTrue(row.reasons().contains("E(a, b) is unknown, expected true"), row.reasons().toString());
    }

    @Test
    void anAtomThatCannotBeEvaluatedFails() {
        RefineryScenario s = scenario(task("p", RefineryTaskKind.PROPAGATE, null, RefineryOutcome.CONSISTENT,
            Map.of("F(a)", "true")));
        RefineryScenarioCheck.Row row = RefineryScenarioCheck.compare(s, List.of(
            result("p", RefineryTaskKind.PROPAGATE, RefineryOutcome.CONSISTENT,
                List.of(new RefineryEngine.AtomValue("F(a)", null, "no relation F")), null))).get(0);
        assertEquals(RefineryScenarioCheck.Status.FAIL, row.status());
        assertTrue(row.reasons().contains("F(a): no relation F"), row.reasons().toString());
    }

    @Test
    void aProblemThatDoesNotLoadFails() {
        RefineryScenario s = scenario(task("p", RefineryTaskKind.PROPAGATE, null, RefineryOutcome.CONSISTENT, Map.of()));
        RefineryScenarioCheck.Row row = RefineryScenarioCheck.compare(s, List.of(
            result("p", RefineryTaskKind.PROPAGATE, null, List.of(), "syntax error"))).get(0);
        assertEquals(RefineryScenarioCheck.Status.FAIL, row.status());
        assertTrue(row.reasons().get(0).contains("could not load the problem: syntax error"));
    }

    @Test
    void outcomeConsistencyAndMeanings() {
        assertTrue(RefineryOutcome.CONSISTENT.isConsistent());
        assertTrue(RefineryOutcome.SUCCESS.isConsistent());
        assertFalse(RefineryOutcome.UNSATISFIABLE.isConsistent());
        assertFalse(RefineryOutcome.TIMEOUT.isConsistent());
        assertFalse(RefineryOutcome.INCONSISTENT.isConsistent());
        assertTrue(RefineryOutcome.TIMEOUT.meaning().contains("does not show that none exists"));
        assertTrue(RefineryOutcome.UNSATISFIABLE.meaning().contains("not a proof"));
        assertEquals(RefineryOutcome.TIMEOUT, RefineryOutcome.of(
            new RefineryEngine.Generation("TIMEOUT", 1, 1, 0, 1000, List.of(), List.of(), 1000)));
        assertEquals(RefineryOutcome.PROPAGATION_REJECTED, RefineryOutcome.of(
            new RefineryEngine.Propagation(true, false, List.of(), List.of(), 1)));
        assertEquals(RefineryOutcome.INCONSISTENT, RefineryOutcome.of(
            new RefineryEngine.Propagation(false, false, List.of("E(a, a)"), List.of(), 1)));
    }
}
