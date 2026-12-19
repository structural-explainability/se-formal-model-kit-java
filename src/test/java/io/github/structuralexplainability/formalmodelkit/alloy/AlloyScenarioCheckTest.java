package io.github.structuralexplainability.formalmodelkit.alloy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.structuralexplainability.formalmodelkit.alloy.AlloyScenarioCheck.Row;
import io.github.structuralexplainability.formalmodelkit.alloy.AlloyScenarioCheck.Status;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

class AlloyScenarioCheckTest {

    @Test
    void passesWhenOutcomeKindAndScopeMatch() {
        List<Row> rows = compare(expect("A", AlloyCommandKind.CHECK, "for 4", AlloyOutcome.NO_COUNTEREXAMPLE),
            observed("A", AlloyCommandKind.CHECK, "Check A for 4", AlloyOutcome.NO_COUNTEREXAMPLE, -1));
        assertEquals(Status.OK, rows.get(0).status());
        assertTrue(rows.get(0).reasons().isEmpty());
    }

    @Test
    void failsOnOutcomeMismatch() {
        Row row = compare(expect("A", AlloyCommandKind.CHECK, null, AlloyOutcome.NO_COUNTEREXAMPLE),
            observed("A", AlloyCommandKind.CHECK, "Check A for 3", AlloyOutcome.COUNTEREXAMPLE_FOUND, -1)).get(0);
        assertEquals(Status.FAIL, row.status());
        assertTrue(row.reasons().get(0).contains("observed counterexample-found, expected no-counterexample"));
    }

    @Test
    void failsWhenTheModelScopeChanged() {
        Row row = compare(expect("A", AlloyCommandKind.CHECK, "for 4", AlloyOutcome.NO_COUNTEREXAMPLE),
            observed("A", AlloyCommandKind.CHECK, "Check A for 3", AlloyOutcome.NO_COUNTEREXAMPLE, -1)).get(0);
        assertEquals(Status.FAIL, row.status());
        assertTrue(row.reasons().get(0).contains("scope is \"for 3\""));
    }

    @Test
    void failsWhenTheCommandIsMissing() {
        Row row = compare(expect("Gone", AlloyCommandKind.RUN, null, AlloyOutcome.INSTANCE_FOUND)).get(0);
        assertEquals(Status.FAIL, row.status());
        assertNull(row.observed());
        assertTrue(row.reasons().get(0).contains("not found"));
    }

    @Test
    void failsOnKindMismatch() {
        Row row = compare(expect("A", AlloyCommandKind.RUN, null, AlloyOutcome.INSTANCE_FOUND),
            observed("A", AlloyCommandKind.CHECK, "Check A for 3", AlloyOutcome.COUNTEREXAMPLE_FOUND, -1)).get(0);
        assertEquals(Status.FAIL, row.status());
        assertTrue(row.reasons().get(0).contains("model declares check"));
    }

    @Test
    void failsWhenTheModelsOwnExpectDisagrees() {
        Row row = compare(expect("A", AlloyCommandKind.RUN, null, AlloyOutcome.NO_INSTANCE),
            observed("A", AlloyCommandKind.RUN, "Run A for 3 expect 1", AlloyOutcome.NO_INSTANCE, 1)).get(0);
        assertEquals(Status.FAIL, row.status());
        assertTrue(row.reasons().get(0).contains("expect 1"));
    }

    @Test
    void listsUncheckedCommandsWithoutFailing() {
        List<Row> rows = compare(expect("A", AlloyCommandKind.RUN, null, AlloyOutcome.INSTANCE_FOUND),
            observed("A", AlloyCommandKind.RUN, "Run A for 3", AlloyOutcome.INSTANCE_FOUND, -1),
            observed("B", AlloyCommandKind.RUN, "Run B for 3", AlloyOutcome.NO_INSTANCE, -1));
        assertEquals(2, rows.size());
        assertEquals(Status.OK, rows.get(0).status());
        assertEquals(Status.UNCHECKED, rows.get(1).status());
        assertEquals("B", rows.get(1).label());
    }

    private static List<Row> compare(AlloyScenario.Expectation e, AlloyCommandResult... results) {
        AlloyScenario s = new AlloyScenario(Path.of("s.toml"), "s", "q", List.of(), Path.of("m.als"), "none",
            List.of(e));
        return AlloyScenarioCheck.compare(s, List.of(results));
    }

    private static AlloyScenario.Expectation expect(String label, AlloyCommandKind kind, String scope,
        AlloyOutcome outcome) {
        return new AlloyScenario.Expectation(label, kind, scope, outcome, null);
    }

    private static AlloyCommandResult observed(String label, AlloyCommandKind kind, String command,
        AlloyOutcome outcome, int expects) {
        return new AlloyCommandResult(0, label, kind, command,
            new AlloyCommandResult.Scope(-1, -1, -1, -1, -1, -1, List.of()),
            new AlloyCommandResult.Effective(4, 3, -1, -1), expects, outcome, 1, null);
    }
}
