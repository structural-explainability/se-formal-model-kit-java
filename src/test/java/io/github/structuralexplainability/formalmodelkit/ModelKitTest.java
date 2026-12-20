package io.github.structuralexplainability.formalmodelkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

class ModelKitTest {

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int run(String... args) {
        return ModelKit.run(List.of(args), new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    @Test
    void helpExitsZero() {
        assertEquals(ModelKit.EXIT_OK, run("--help"));
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("alloy check"));
    }

    @Test
    void noArgumentsIsAUsageError() {
        assertEquals(ModelKit.EXIT_USAGE, run());
    }

    @Test
    void unknownToolIsAUsageError() {
        assertEquals(ModelKit.EXIT_USAGE, run("z3"));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("Unknown tool"));
    }

    @Test
    void unknownOptionIsAUsageError() {
        assertEquals(ModelKit.EXIT_USAGE, run("alloy", "check", "--fast"));
    }

    @Test
    void topLevelCheckRejectsUnknownOptions() {
        assertEquals(ModelKit.EXIT_USAGE, run("check", "--fast"));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("Unknown option: --fast"));
        assertTrue(out.toString(StandardCharsets.UTF_8).isEmpty());
    }

    @Test
    void helpListsRefinery() {
        assertEquals(ModelKit.EXIT_OK, run("--help"));
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("refinery check"));
    }

    @Test
    void refineryNeedsASubcommand() {
        assertEquals(ModelKit.EXIT_USAGE, run("refinery"));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("refinery needs a subcommand"));
    }

    @Test
    void unknownRefinerySubcommandIsAUsageError() {
        assertEquals(ModelKit.EXIT_USAGE, run("refinery", "solve"));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("Unknown refinery subcommand"));
    }

    @Test
    void refineryRunRejectsANonIntegerSeed() {
        assertEquals(ModelKit.EXIT_USAGE, run("refinery", "run", "x.problem", "--seed", "one"));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("--seed needs an integer"));
    }
}
