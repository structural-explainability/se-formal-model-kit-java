package io.github.structuralexplainability.formalmodelkit.alloy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.util.List;

class AlloyOutcomeTest {

    @Test
    void mapsSolverResultsToAlloyTerms() {
        assertEquals(AlloyOutcome.INSTANCE_FOUND, AlloyOutcome.of(AlloyCommandKind.RUN, true));
        assertEquals(AlloyOutcome.NO_INSTANCE, AlloyOutcome.of(AlloyCommandKind.RUN, false));
        assertEquals(AlloyOutcome.COUNTEREXAMPLE_FOUND, AlloyOutcome.of(AlloyCommandKind.CHECK, true));
        assertEquals(AlloyOutcome.NO_COUNTEREXAMPLE, AlloyOutcome.of(AlloyCommandKind.CHECK, false));
    }

    @Test
    void identifiersRoundTrip() {
        for (AlloyOutcome o : AlloyOutcome.values()) {
            assertEquals(o, AlloyOutcome.fromId(o.id()).orElseThrow());
        }
        assertTrue(AlloyOutcome.fromId("sat").isEmpty(), "Z3 statuses are not Alloy outcomes");
        assertTrue(AlloyOutcome.fromId("unsat").isEmpty(), "Z3 statuses are not Alloy outcomes");
    }

    @Test
    void negativeOutcomesStateTheirScope() {
        for (AlloyOutcome o : List.of(AlloyOutcome.NO_INSTANCE, AlloyOutcome.NO_COUNTEREXAMPLE)) {
            assertTrue(o.meaning().contains("within the stated scope"), o.id());
        }
        assertTrue(AlloyOutcome.NO_COUNTEREXAMPLE.meaning().contains("not a proof"));
    }

    @Test
    void scopeTextOmitsExpectClause() {
        assertEquals("for 3", result("Run Show for 3 expect 1").scopeText());
        assertEquals("for 4 but exactly 2 Node", result("Check A for 4 but exactly 2 Node").scopeText());
        assertEquals("", result("Run show").scopeText());
    }

    static AlloyCommandResult result(String command) {
        return new AlloyCommandResult(0, "x", AlloyCommandKind.RUN, command,
            new AlloyCommandResult.Scope(-1, -1, -1, -1, -1, -1, List.of()),
            new AlloyCommandResult.Effective(4, 3, -1, -1), -1, AlloyOutcome.INSTANCE_FOUND, 0, null);
    }
}
