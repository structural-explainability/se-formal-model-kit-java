package io.github.structuralexplainability.formalmodelkit.refinery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.structuralexplainability.formalmodelkit.ModelKit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Runs Refinery itself, loading the engine from the build outputs and
 * Gradle's resolved Refinery libraries (system property
 * {@value RefineryCli#CLASSPATH_PROPERTY}), so no network access is needed.
 * Skipped when that property is absent or the JVM is older than Refinery requires.
 */
class RefineryIntegrationTest {

    static final Path EXAMPLES = RefineryScenarioTest.EXAMPLES;

    @TempDir
    Path dir;

    @BeforeAll
    static void requireEngine() {
        String cp = System.getProperty(RefineryCli.CLASSPATH_PROPERTY);
        assumeTrue(cp != null && !cp.isBlank(), "no Refinery engine class path; run through Gradle");
        assumeTrue(Runtime.version().feature() >= 25, "Refinery needs Java 25 or later");
    }

    record Run(int code, String out, String err) {
    }

    private Run run(Path workingDir, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = new RefineryCli(new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8), Map.of(), workingDir).run(List.of(args));
        return new Run(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    @Test
    void exampleScenarioChecksGreenAndRecordsProvenance() throws Exception {
        Path json = dir.resolve("check.json");
        Path instances = dir.resolve("models");
        Run r = run(EXAMPLES.getParent(), "check", "examples/refinery/scenarios",
            "--out", json.toString(), "--instances", instances.toString());
        assertEquals(ModelKit.EXIT_OK, r.code, r.out + r.err);
        assertTrue(r.out.contains("Refinery version: "), r.out);
        assertTrue(r.out.contains("engine reports 0."), r.out);
        assertTrue(r.out.contains("Failures: 0"), r.out);
        assertEquals("DISABLED", System.getProperty(RefineryDistribution.GUICE_BYTECODE_OPTION));
        String doc = Files.readString(json);
        assertTrue(doc.contains("\"schema\": \"se-formal-model-refinery-check-1\""), doc);
        assertTrue(doc.contains("\"composed_sha256\""), doc);
        assertTrue(doc.contains("\"problem_sha256\""), doc);
        assertTrue(doc.contains("\"outcome\": \"unsatisfiable\""), doc);
        // Exactly two completions exist: c1 and c2 identified or not; c3 is forced apart.
        assertTrue(doc.contains("\"max_solutions\": 5"), doc);
        assertTrue(doc.contains("\"solution_count\": 2"), doc);
        try (Stream<Path> files = Files.list(instances)) {
            long n = files.filter(f -> f.getFileName().toString().startsWith("shared_identifier-alternatives-")).count();
            assertEquals(2, n, "both distinct completions written");
        }
    }

    @Test
    void wrongExpectationFailsWithExitOne() throws Exception {
        Files.writeString(dir.resolve("p.problem"), "class A.\nA(a).\n!exists(A::new).\n");
        Files.writeString(dir.resolve("s.toml"), """
            schema = "se-refinery-scenario-1"
            id = "wrong"
            question = "Can a model exist?"
            lean = []
            problem = "p.problem"
            limitations = "test"

            [[task]]
            label = "g"
            kind = "generate"
            expected = "unsatisfiable"
            """);
        Run r = run(dir, "check", "s.toml");
        assertEquals(ModelKit.EXIT_FAILURE, r.code, r.out + r.err);
        assertTrue(r.out.contains("observed success, expected unsatisfiable"), r.out);
    }

    @Test
    void contradictionsAreErrorValuesAndUnmetRequirementsAreNotInterpreted() throws Exception {
        Files.writeString(dir.resolve("p.problem"), """
            class A.
            pred same(A x, A y).
            propagation rule symmetric(A x, A y) <-> must same(x, y) ==> same(y, x).
            A(a). A(b).
            !exists(A::new).
            same(a, b).
            !same(b, a).
            """);
        Files.writeString(dir.resolve("s.toml"), """
            schema = "se-refinery-scenario-1"
            id = "contradiction"
            question = "Is a contradiction reported as an error value?"
            lean = []
            problem = "p.problem"
            limitations = "test"

            [[task]]
            label = "p"
            kind = "propagate"
            expected = "inconsistent"
            [task.values]
            "same(b, a)" = "error"

            [[task]]
            label = "g"
            kind = "generate"
            requires = "p"
            expected = "unsatisfiable"
            """);
        // Refinery 0.3.0's generator reports UNSATISFIABLE for a partial model that
        // already holds an error value. The outcome matches, but g requires p to be
        // consistent, so the judgment is not interpreted and the row fails.
        Run r = run(dir, "check", "s.toml");
        assertEquals(ModelKit.EXIT_FAILURE, r.code, r.out + r.err);
        assertTrue(r.out.matches("(?s).*\\n  p +propagate +- +inconsistent +inconsistent .* ok\\r?\\n.*"), r.out);
        assertTrue(r.out.contains("g: requires p to observe a consistent model"), r.out);
        assertTrue(!r.out.contains("g: observed"), r.out);
        assertTrue(r.out.contains("Failures: 1"), r.out);
    }

    @Test
    void anInvalidProblemFailsTheScenario() throws Exception {
        Files.writeString(dir.resolve("p.problem"), "class A.\nB(b).\n");
        Files.writeString(dir.resolve("s.toml"), """
            schema = "se-refinery-scenario-1"
            id = "invalid"
            question = "q"
            lean = []
            problem = "p.problem"
            limitations = "test"

            [[task]]
            label = "p"
            kind = "propagate"
            expected = "consistent"
            """);
        Run r = run(dir, "check", "s.toml");
        assertEquals(ModelKit.EXIT_FAILURE, r.code, r.out + r.err);
        assertTrue(r.out.contains("could not load the problem"), r.out);
    }

    @Test
    void importsResolveAgainstTheProblemDirectory() throws Exception {
        Files.writeString(dir.resolve("shared.refinery"),
            "module shared.\nclass State.\npred E(State x, State y).\n");
        Files.writeString(dir.resolve("p.problem"),
            "problem p.\nimport shared.\nState(a).\n!exists(State::new).\nE(a, a).\n");
        Files.writeString(dir.resolve("s.toml"), """
            schema = "se-refinery-scenario-1"
            id = "import"
            question = "Does an imported module resolve?"
            lean = []
            problem = "p.problem"
            limitations = "test"

            [[task]]
            label = "p"
            kind = "propagate"
            expected = "consistent"
            [task.values]
            "E(a, a)" = "true"
            """);
        Run r = run(dir, "check", "s.toml");
        assertEquals(ModelKit.EXIT_OK, r.code, r.out + r.err);
    }

    @Test
    void defaultLayoutIsFound() throws Exception {
        Path scenarios = Files.createDirectories(dir.resolve("src/se_theory_example/models/refinery/scenarios"));
        Files.copy(EXAMPLES.resolve("refinery/shared_identifier.problem"),
            scenarios.getParent().resolve("shared_identifier.problem"));
        Files.copy(EXAMPLES.resolve("refinery/scenarios/shared_identifier.toml"),
            scenarios.resolve("shared_identifier.toml"));
        Run r = run(dir, "check");
        assertEquals(ModelKit.EXIT_OK, r.code, r.out + r.err);
        assertTrue(r.out.contains("shared-identifier-partial"), r.out);
    }

    @Test
    void runReportsBothTasks() {
        Run r = run(EXAMPLES.getParent(), "run", "examples/refinery/shared_identifier.problem",
            "--atom", "sameAs(c1, c3)", "--seed", "3");
        assertEquals(ModelKit.EXIT_OK, r.code, r.out + r.err);
        assertTrue(r.out.contains("propagate  -     -          -        consistent"), r.out);
        assertTrue(r.out.contains("success"), r.out);
        assertTrue(r.out.contains("generate sameAs(c1, c3) = false"), r.out);
    }
}
