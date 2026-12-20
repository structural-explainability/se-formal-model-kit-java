package io.github.structuralexplainability.formalmodelkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.structuralexplainability.formalmodelkit.core.UsageException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

class CheckAllTest {

    @TempDir
    Path dir;

    private CheckAll checkAll() {
        PrintStream sink = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        return new CheckAll(sink, sink, Map.of(), dir);
    }

    @Test
    void combinedSchemaIsToolIndependent() {
        assertEquals("se-formal-model-check-1", CheckAll.COMBINED_SCHEMA);
    }

    @Test
    void noScenariosNamesBothDefaultLocations() {
        UsageException e = assertThrows(UsageException.class, () -> checkAll().run(List.of()));
        assertTrue(e.getMessage().contains("src/*/models/alloy/scenarios"), e.getMessage());
        assertTrue(e.getMessage().contains("src/*/models/refinery/scenarios"), e.getMessage());
    }

    @Test
    void unknownOptionsAreRejected() {
        UsageException e = assertThrows(UsageException.class, () -> checkAll().run(List.of("--seed", "2")));
        assertTrue(e.getMessage().contains("Unknown option: --seed"), e.getMessage());
    }

    @Test
    void missingPathsAreRejected() {
        UsageException e = assertThrows(UsageException.class, () -> checkAll().run(List.of("nowhere")));
        assertTrue(e.getMessage().contains("Path not found"), e.getMessage());
    }
}
