package io.github.structuralexplainability.formalmodelkit.alloy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.structuralexplainability.formalmodelkit.core.UsageException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

class AlloyDistributionTest {

    @TempDir
    Path cache;

    @Test
    void readsVersionFromReleaseTagUrl() {
        assertEquals(Optional.of("6.2.0"), AlloyDistribution.versionFromTagUrl(
            "https://github.com/AlloyTools/org.alloytools.alloy/releases/tag/v6.2.0"));
        assertEquals(Optional.of("7.0.0"), AlloyDistribution.versionFromTagUrl("/releases/tag/7.0.0"));
        assertTrue(AlloyDistribution.versionFromTagUrl("https://github.com/AlloyTools/org.alloytools.alloy/releases")
            .isEmpty());
    }

    @Test
    void comparesVersionsNumerically() {
        assertTrue(AlloyDistribution.compareVersions("6.10.0", "6.2.0") > 0);
        assertTrue(AlloyDistribution.compareVersions("6.2", "6.2.0") == 0);
        assertTrue(AlloyDistribution.compareVersions("5.1.0", "6.0.0") < 0);
    }

    @Test
    void cacheRootPrefersExplicitThenXdgThenHome() {
        assertEquals(Path.of("/x"), AlloyDistribution.defaultCacheRoot(Map.of("SE_FORMAL_MODEL_KIT_CACHE", "/x",
            "XDG_CACHE_HOME", "/y")));
        assertEquals(Path.of("/y", "se-formal-model-kit"), AlloyDistribution.defaultCacheRoot(Map.of("XDG_CACHE_HOME", "/y")));
        assertEquals(Path.of(System.getProperty("user.home"), ".cache", "se-formal-model-kit"),
            AlloyDistribution.defaultCacheRoot(Map.of()));
    }

    @Test
    void findsTheNewestCachedRelease() throws Exception {
        for (String v : new String[] {"6.2.0", "6.10.0", "5.1.0"}) {
            Path d = Files.createDirectories(cache.resolve("alloy").resolve(v));
            Files.writeString(d.resolve(AlloyDistribution.JAR_NAME), "");
        }
        Files.createDirectories(cache.resolve("alloy").resolve("9.9.9"));
        AlloyDistribution dist = new AlloyDistribution(cache, quiet());
        assertEquals(cache.resolve("alloy/6.10.0").resolve(AlloyDistribution.JAR_NAME), dist.newestCached().orElseThrow());
    }

    @Test
    void offlineWithoutCacheIsAUsageError() {
        AlloyDistribution dist = new AlloyDistribution(cache, quiet());
        UsageException e = assertThrows(UsageException.class, () -> dist.resolve(null, true));
        assertTrue(e.getMessage().contains("alloy fetch"));
    }

    @Test
    void explicitJarMustExist() {
        AlloyDistribution dist = new AlloyDistribution(cache, quiet());
        assertThrows(UsageException.class, () -> dist.resolve(cache.resolve("missing.jar"), false));
    }

    private static PrintStream quiet() {
        return new PrintStream(new ByteArrayOutputStream());
    }
}
