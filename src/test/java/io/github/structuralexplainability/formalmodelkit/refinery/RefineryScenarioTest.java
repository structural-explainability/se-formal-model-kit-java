package io.github.structuralexplainability.formalmodelkit.refinery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.structuralexplainability.formalmodelkit.core.ScenarioException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

class RefineryScenarioTest {

    static final Path EXAMPLES = Path.of(System.getProperty("se.formalmodelkit.examples", "examples"));

    @TempDir
    Path dir;

    @BeforeEach
    void problem() throws Exception {
        Files.writeString(dir.resolve("p.problem"), "class A.\n");
    }

    private static final String HEAD = """
        schema = "se-refinery-scenario-1"
        id = "t"
        question = "q"
        lean = []
        problem = "p.problem"
        limitations = "test"
        """;

    private RefineryScenario load(String body) throws Exception {
        Path f = dir.resolve("s.toml");
        Files.writeString(f, HEAD + body);
        return RefineryScenario.load(f);
    }

    private String loadError(String text) throws Exception {
        Path f = dir.resolve("bad.toml");
        Files.writeString(f, text);
        return assertThrows(ScenarioException.class, () -> RefineryScenario.load(f)).getMessage();
    }

    @Test
    void loadsTheExample() throws Exception {
        RefineryScenario s = RefineryScenario.load(EXAMPLES.resolve("refinery/scenarios/shared_identifier.toml"));
        assertEquals("shared-identifier-partial", s.id());
        assertEquals(6, s.tasks().size());
        RefineryScenario.Task first = s.tasks().get(0);
        assertEquals(RefineryTaskKind.PROPAGATE, first.kind());
        assertEquals(RefineryOutcome.CONSISTENT, first.expected());
        assertEquals("unknown", first.values().get("sameAs(c1, c2)"));
        assertNull(first.requires());
        RefineryScenario.Task same = s.tasks().get(2);
        assertEquals(List.of("sameAs(c1, c2)."), same.statements());
        assertEquals("completion-exists", same.requires());
        assertEquals(RefineryScenario.DEFAULT_SEED, same.seed());
        assertEquals(RefineryScenario.DEFAULT_TIMEOUT_SECONDS, same.timeoutSeconds());
        assertEquals(5, s.tasks().get(5).solutions());
        assertTrue(Files.isRegularFile(s.problem()));
    }

    @Test
    void generateSettingsAreRead() throws Exception {
        RefineryScenario s = load("""
            [[task]]
            label = "g"
            kind = "generate"
            expected = "timeout"
            seed = 7
            solutions = 3
            timeout_seconds = 2
            """);
        RefineryScenario.Task t = s.tasks().get(0);
        assertEquals(7, t.seed());
        assertEquals(3, t.solutions());
        assertEquals(2, t.timeoutSeconds());
        assertEquals(RefineryOutcome.TIMEOUT, t.expected());
    }

    @Test
    void composeAppendsStatements() throws Exception {
        RefineryScenario s = load("""
            [[task]]
            label = "g"
            kind = "generate"
            statements = ["A(a).", "scope A = 1."]
            expected = "success"
            """);
        String text = s.tasks().get(0).compose("class A.");
        assertTrue(text.startsWith("class A.\n"), text);
        assertTrue(text.contains("A(a).\nscope A = 1.\n"), text);
        assertEquals("class A.", load("""
            [[task]]
            label = "p"
            kind = "propagate"
            expected = "consistent"
            """).tasks().get(0).compose("class A."));
    }

    @Test
    void rejectsTheAlloySchema() throws Exception {
        String m = loadError(HEAD.replace("se-refinery-scenario-1", "se-alloy-scenario-1"));
        assertTrue(m.contains("schema must be \"se-refinery-scenario-1\""), m);
    }

    @Test
    void rejectsUnknownKeys() throws Exception {
        String m = loadError(HEAD + "\nscope = 3\n[[task]]\nlabel = \"p\"\nkind = \"propagate\"\nexpected = \"consistent\"\n");
        assertTrue(m.contains("unknown key scope"), m);
        m = loadError(HEAD + "[[task]]\nlabel = \"p\"\nkind = \"propagate\"\nexpected = \"consistent\"\nfast = true\n");
        assertTrue(m.contains("unknown key task[0].fast"), m);
    }

    @Test
    void requiresATask() throws Exception {
        assertTrue(loadError(HEAD).contains("at least one [[task]]"));
    }

    @Test
    void rejectsAnOutcomeOfTheOtherKind() throws Exception {
        String m = loadError(HEAD + "[[task]]\nlabel = \"p\"\nkind = \"propagate\"\nexpected = \"unsatisfiable\"\n");
        assertTrue(m.contains("does not apply to a propagate task"), m);
    }

    @Test
    void rejectsAlloyOutcomes() throws Exception {
        String m = loadError(HEAD + "[[task]]\nlabel = \"g\"\nkind = \"generate\"\nexpected = \"no-instance\"\n");
        assertTrue(m.contains("expected must be one of"), m);
    }

    @Test
    void rejectsGenerateSettingsOnPropagate() throws Exception {
        String m = loadError(HEAD + "[[task]]\nlabel = \"p\"\nkind = \"propagate\"\nexpected = \"consistent\"\nseed = 2\n");
        assertTrue(m.contains("seed applies only to generate tasks"), m);
    }

    @Test
    void requiresMustNameAnEarlierTask() throws Exception {
        String m = loadError(HEAD + """
            [[task]]
            label = "a"
            kind = "generate"
            requires = "b"
            expected = "success"
            [[task]]
            label = "b"
            kind = "propagate"
            expected = "consistent"
            """);
        assertTrue(m.contains("not an earlier task"), m);
    }

    @Test
    void valuesInAGenerateTaskNeedSuccess() throws Exception {
        String m = loadError(HEAD + """
            [[task]]
            label = "g"
            kind = "generate"
            expected = "unsatisfiable"
            [task.values]
            "A(a)" = "true"
            """);
        assertTrue(m.contains("must expect \"success\""), m);
    }

    @Test
    void valuesMustBeTruthValues() throws Exception {
        String m = loadError(HEAD + """
            [[task]]
            label = "p"
            kind = "propagate"
            expected = "consistent"
            [task.values]
            "A(a)" = "maybe"
            """);
        assertTrue(m.contains("must be \"true\", \"false\", \"unknown\", or \"error\""), m);
    }

    @Test
    void rejectsDuplicateLabels() throws Exception {
        String m = loadError(HEAD + """
            [[task]]
            label = "p"
            kind = "propagate"
            expected = "consistent"
            [[task]]
            label = "p"
            kind = "propagate"
            expected = "consistent"
            """);
        assertTrue(m.contains("appears more than once"), m);
    }

    @Test
    void rejectsAMissingProblem() throws Exception {
        String m = loadError(HEAD.replace("p.problem", "missing.problem")
            + "[[task]]\nlabel = \"p\"\nkind = \"propagate\"\nexpected = \"consistent\"\n");
        assertTrue(m.contains("problem not found"), m);
    }

    @Test
    void solutionCountMustNotExceedSolutions() throws Exception {
        String m = loadError(HEAD + """
            [[task]]
            label = "g"
            kind = "generate"
            expected = "success"
            solutions = 2
            solution_count = 3
            """);
        assertTrue(m.contains("solution_count 3 exceeds solutions 2"), m);
        assertEquals(2, load("""
            [[task]]
            label = "g"
            kind = "generate"
            expected = "success"
            solutions = 5
            solution_count = 2
            """).tasks().get(0).solutionCount());
    }

    @Test
    void rejectsNonPositiveSolutionsAndTimeouts() throws Exception {
        String m = loadError(HEAD + "[[task]]\nlabel = \"g\"\nkind = \"generate\"\nexpected = \"success\"\nsolutions = 0\n");
        assertTrue(m.contains("solutions must be at least 1"), m);
        m = loadError(HEAD + "[[task]]\nlabel = \"g\"\nkind = \"generate\"\nexpected = \"success\"\ntimeout_seconds = 0\n");
        assertTrue(m.contains("timeout_seconds must be at least 1"), m);
    }
}
