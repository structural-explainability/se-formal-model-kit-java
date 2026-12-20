package io.github.structuralexplainability.formalmodelkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.structuralexplainability.formalmodelkit.alloy.AlloyDistribution;
import io.github.structuralexplainability.formalmodelkit.refinery.RefineryCli;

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

/**
 * Runs the tool-independent {@code check} over both example directories.
 * Needs a cached Alloy release and the Refinery engine class path from Gradle.
 */
class CheckAllIntegrationTest {

    static final Path EXAMPLES = Path.of(System.getProperty("se.formalmodelkit.examples", "examples"));

    @TempDir
    Path dir;

    @BeforeAll
    static void requireBothTools() {
        Path root = AlloyDistribution.defaultCacheRoot(System.getenv());
        assumeTrue(new AlloyDistribution(root, System.err).newestCached().isPresent(), "no cached Alloy");
        String cp = System.getProperty(RefineryCli.CLASSPATH_PROPERTY);
        assumeTrue(cp != null && !cp.isBlank(), "no Refinery engine class path");
        assumeTrue(Runtime.version().feature() >= 25, "Refinery needs Java 25 or later");
    }

    private record Run(int code, String out) {
    }

    private Run check(Path workingDir, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream ps = new PrintStream(out, true, StandardCharsets.UTF_8);
        int code = new CheckAll(ps, ps, Map.of("SE_FORMAL_MODEL_KIT_OFFLINE", "1"), workingDir).run(List.of(args));
        return new Run(code, out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void bothToolsRunAndOneCombinedDocumentIsWritten() throws Exception {
        Path json = dir.resolve("alloy");
        Run r = check(EXAMPLES.getParent(), "examples", "--out", json.toString());
        assertEquals(ModelKit.EXIT_OK, r.code, r.out);
        assertTrue(r.out.contains("== Alloy =="), r.out);
        assertTrue(r.out.contains("== Refinery =="), r.out);
        String doc = Files.readString(json);
        assertTrue(doc.contains("\"schema\": \"se-formal-model-check-1\""), doc);
        assertTrue(doc.contains("\"schema\": \"se-formal-model-alloy-check-1\""), doc);
        assertTrue(doc.contains("\"schema\": \"se-formal-model-refinery-check-1\""), doc);
        assertTrue(doc.contains("\"exit_code\": 0"), doc);
    }

    @Test
    void onlyAlloyScenariosGiveTheAlloyDocumentUnchanged() throws Exception {
        Path json = dir.resolve("alloy.json");
        Run r = check(EXAMPLES.getParent(), "examples/alloy/scenarios", "--out", json.toString());
        assertEquals(ModelKit.EXIT_OK, r.code, r.out);
        assertTrue(!r.out.contains("== Alloy =="), r.out);
        assertTrue(Files.readString(json).startsWith("{\n  \"schema\": \"se-formal-model-alloy-check-1\""));
    }
}
