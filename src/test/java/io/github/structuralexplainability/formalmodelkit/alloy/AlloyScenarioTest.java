package io.github.structuralexplainability.formalmodelkit.alloy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.structuralexplainability.formalmodelkit.core.ScenarioException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

class AlloyScenarioTest {

    static final Path EXAMPLES = Path.of(System.getProperty("se.formalmodelkit.examples", "examples"));

    @TempDir
    Path dir;

    @Test
    void loadsTheExampleScenario() throws ScenarioException {
        AlloyScenario s = AlloyScenario.load(EXAMPLES.resolve("alloy/scenarios/shared_identifier.toml"));
        assertEquals("shared-identifier", s.id());
        assertEquals(4, s.commands().size());
        assertTrue(s.lean().isEmpty());
        assertTrue(Files.isRegularFile(s.model()));
        AlloyScenario.Expectation first = s.commands().get(0);
        assertEquals("TwoComponentsShareId", first.label());
        assertEquals(AlloyCommandKind.RUN, first.kind());
        assertEquals("for 3", first.scope());
        assertEquals(AlloyOutcome.INSTANCE_FOUND, first.expected());
    }

    @Test
    void scopeIsOptional() throws Exception {
        AlloyScenario s = AlloyScenario.load(write(valid().replace("scope = \"for 3\"\n", "")));
        assertNull(s.commands().get(0).scope());
    }

    @Test
    void rejectsWrongSchema() {
        assertRejected(valid().replace("se-alloy-scenario-1", "se-z3-scenario-1"), "schema");
    }

    @Test
    void rejectsUnknownKeys() {
        assertRejected("seed = 0\n" + valid(), "unknown key seed");
        assertRejected(valid().replace("expected =", "status = \"x\"\nexpected ="), "unknown key command[0].status");
    }

    @Test
    void rejectsOutcomeOfTheOtherKind() {
        assertRejected(valid().replace("\"instance-found\"", "\"no-counterexample\""), "does not apply to a run command");
    }

    @Test
    void rejectsZ3StatusesAsOutcomes() {
        assertRejected(valid().replace("\"instance-found\"", "\"sat\""), "expected must be one of");
    }

    @Test
    void rejectsMissingModel() {
        assertRejected(valid().replace("model.als", "absent.als"), "model not found");
    }

    @Test
    void requiresLeanArray() {
        assertRejected(valid().replace("lean = []\n", ""), "missing required array lean");
    }

    @Test
    void rejectsDuplicateLabels() {
        String twice = valid() + """

            [[command]]
            label = "Show"
            kind = "run"
            expected = "no-instance"
            """;
        assertRejected(twice, "appears more than once");
    }

    @Test
    void requiresACommand() {
        assertRejected(valid().substring(0, valid().indexOf("[[command]]")), "at least one [[command]]");
    }

    private void assertRejected(String toml, String fragment) {
        ScenarioException e = assertThrows(ScenarioException.class, () -> AlloyScenario.load(write(toml)));
        assertTrue(e.getMessage().contains(fragment), () -> "message was: " + e.getMessage());
    }

    private Path write(String toml) throws IOException {
        Files.writeString(dir.resolve("model.als"), "sig A {}\nrun Show {} for 3\n");
        Path p = dir.resolve("scenario.toml");
        Files.writeString(p, toml);
        return p;
    }

    static String valid() {
        return """
            schema = "se-alloy-scenario-1"
            id = "t"
            question = "q"
            lean = []
            model = "model.als"
            limitations = "none"

            [[command]]
            label = "Show"
            kind = "run"
            scope = "for 3"
            expected = "instance-found"
            """;
    }
}
