package io.github.structuralexplainability.formalmodelkit.alloy;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Runs Alloy itself. Uses the newest Alloy release already in the user cache
 * and never downloads; skipped when none is cached (run {@code alloy fetch} first).
 */
class AlloyIntegrationTest {

    static final Path EXAMPLES = AlloyScenarioTest.EXAMPLES;
    static Map<String, String> env;

    @TempDir
    Path dir;

    @BeforeAll
    static void requireCachedAlloy() {
        Path root = AlloyDistribution.defaultCacheRoot(System.getenv());
        Optional<Path> jar = new AlloyDistribution(root, System.err).newestCached();
        assumeTrue(jar.isPresent(), "no Alloy release cached in " + root + "; run `se-formal-model-kit-java alloy fetch`");
        env = new HashMap<>(System.getenv());
        env.put("SE_FORMAL_MODEL_KIT_OFFLINE", "1");
    }

    @Test
    void exampleScenarioChecksGreen() {
        Run r = run(EXAMPLES.getParent(), "check", "examples/alloy/scenarios");
        assertEquals(ModelKit.EXIT_OK, r.code, r.out + r.err);
        assertTrue(r.out.contains("Alloy version: "), r.out);
        assertTrue(r.out.contains("Java version: "), r.out);
        assertTrue(r.out.contains("Failures: 0"), r.out);
    }

    @Test
    void topLevelCheckFindsTheDefaultLayout() throws Exception {
        Path scenarios = Files.createDirectories(dir.resolve("src/se_theory_example/models/alloy/scenarios"));
        Files.copy(EXAMPLES.resolve("alloy/shared_identifier.als"), scenarios.getParent().resolve("shared_identifier.als"));
        Files.copy(EXAMPLES.resolve("alloy/scenarios/shared_identifier.toml"), scenarios.resolve("shared_identifier.toml"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        // ModelKit.run uses the process working directory, so call AlloyCli the way `check` does.
        int code = new AlloyCli(new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8), env, dir).run(List.of("check"));
        String text = out.toString(StandardCharsets.UTF_8);
        assertEquals(ModelKit.EXIT_OK, code, text + err.toString(StandardCharsets.UTF_8));
        assertTrue(text.contains("shared-identifier"), text);
        assertTrue(text.contains("Failures: 0"), text);
    }

    @Test
    void wrongExpectationFailsWithExitOne() throws Exception {
        Path model = dir.resolve("m.als");
        Files.writeString(model, "sig A {}\nassert NoA { no A }\ncheck NoA for 2\n");
        Files.writeString(dir.resolve("s.toml"), """
            schema = "se-alloy-scenario-1"
            id = "wrong"
            question = "Is A always empty?"
            lean = []
            model = "m.als"
            limitations = "test"

            [[command]]
            label = "NoA"
            kind = "check"
            scope = "for 2"
            expected = "no-counterexample"
            """);
        Run r = run(dir, "check", "s.toml");
        assertEquals(ModelKit.EXIT_FAILURE, r.code, r.out + r.err);
        assertTrue(r.out.contains("counterexample-found"), r.out);
        assertTrue(r.out.contains("FAIL"), r.out);
        assertTrue(r.out.contains("Failures: 1"), r.out);
    }

    @Test
    void unparsableModelFails() throws Exception {
        Files.writeString(dir.resolve("bad.als"), "sig A {\n");
        Files.writeString(dir.resolve("s.toml"), AlloyScenarioTest.valid().replace("model.als", "bad.als"));
        Run r = run(dir, "check", "s.toml");
        assertEquals(ModelKit.EXIT_FAILURE, r.code, r.out + r.err);
        assertTrue(r.out.contains("could not parse"), r.out);
    }

    @Test
    void runWritesStructuredResults() throws Exception {
        Path out = dir.resolve("results.json");
        Run r = run(EXAMPLES.getParent(), "run", "examples/alloy/shared_identifier.als", "--out", out.toString());
        assertEquals(ModelKit.EXIT_OK, r.code, r.out + r.err);
        String json = Files.readString(out);
        assertTrue(json.contains("\"schema\": \"se-formal-model-alloy-run-1\""), json);
        assertTrue(json.contains("\"sha256\""), json);
        assertTrue(json.contains("\"outcome\": \"counterexample-found\""), json);
    }

    record Run(int code, String out, String err) {
    }

    static Run run(Path cwd, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        PrintStream o = new PrintStream(out, true, StandardCharsets.UTF_8);
        PrintStream e = new PrintStream(err, true, StandardCharsets.UTF_8);
        int code = new AlloyCli(o, e, env, cwd.toAbsolutePath()).run(List.of(args));
        return new Run(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }
}
