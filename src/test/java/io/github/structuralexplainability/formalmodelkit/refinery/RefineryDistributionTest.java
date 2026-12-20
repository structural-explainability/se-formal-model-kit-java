package io.github.structuralexplainability.formalmodelkit.refinery;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.structuralexplainability.formalmodelkit.core.UsageException;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

class RefineryDistributionTest {

    private static final RefineryDistribution.Library GENERATOR = new RefineryDistribution.Library(
        "tools.refinery", "refinery-generator", "0.3.0", "", "jar", "00", "any");
    private static final RefineryDistribution.Library NATIVE_LINUX = new RefineryDistribution.Library(
        "com.google.ortools", "ortools-linux-x86-64", "9.15.6755", "", "jar", "11", "linux-x86-64");
    private static final RefineryDistribution.Library NATIVE_WINDOWS = new RefineryDistribution.Library(
        "com.google.ortools", "ortools-win32-x86-64", "9.15.6755", "", "jar", "22", "win32-x86-64");

    @Test
    void mavenRepositoryLayout() {
        assertEquals("tools/refinery/refinery-generator/0.3.0/refinery-generator-0.3.0.jar", GENERATOR.repositoryPath());
        assertEquals("tools.refinery:refinery-generator:0.3.0", GENERATOR.coordinates());
        RefineryDistribution.Library classified = new RefineryDistribution.Library(
            "g.h", "a", "1", "tests", "jar", "", "any");
        assertEquals("g/h/a/1/a-1-tests.jar", classified.repositoryPath());
    }

    @Test
    void onlyTheCurrentPlatformsNativeLibraryIsNeeded() {
        RefineryDistribution.BuildRecord b = new RefineryDistribution.BuildRecord(
            "0.3.0", 25, List.of(GENERATOR, NATIVE_LINUX, NATIVE_WINDOWS), "x");
        assertEquals(List.of(GENERATOR, NATIVE_LINUX), b.librariesFor("linux-x86-64"));
        assertEquals(List.of(GENERATOR, NATIVE_WINDOWS), b.librariesFor("win32-x86-64"));
        assertEquals(List.of(GENERATOR), b.librariesFor("linux-riscv64"));
    }

    @Test
    void platformUsesOrToolsNames() {
        String p = RefineryDistribution.platform();
        assertTrue(p.matches("(linux|darwin|win32)-.+"), p);
    }

    @Test
    void anOlderJavaIsAUsageErrorNamingBothRequirements() {
        int running = Runtime.version().feature();
        UsageException e = assertThrows(UsageException.class, () -> RefineryDistribution.requireJava(
            new RefineryDistribution.BuildRecord("9.9.9", running + 1, List.of(), "")));
        assertTrue(e.getMessage().contains("requires Java " + (running + 1)), e.getMessage());
        assertTrue(e.getMessage().contains("Alloy commands still run on Java 21"), e.getMessage());
        assertDoesNotThrow(() -> RefineryDistribution.requireJava(
            new RefineryDistribution.BuildRecord("0.3.0", running, List.of(), "")));
    }

    @Test
    void classpathResolutionReadsTheRefineryVersionFromTheGeneratorJar() {
        String cp = String.join(File.pathSeparator, "/x/engine", "/x/refinery-generator-0.3.0.jar", "/x/guava.jar");
        RefineryDistribution.Resolved r = RefineryDistribution.fromClasspath(cp);
        assertEquals("0.3.0", r.build().refineryVersion());
        assertEquals("classpath", r.source());
        assertEquals(3, r.libraries().size());
    }
}
