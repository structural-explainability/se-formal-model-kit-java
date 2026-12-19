package io.github.structuralexplainability.formalmodelkit.alloy;

import io.github.structuralexplainability.formalmodelkit.core.Hashing;
import io.github.structuralexplainability.formalmodelkit.core.UsageException;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Locates the Alloy distribution jar: fetches the latest release from GitHub
 * into the user cache, falls back to the newest cached release when offline,
 * or uses an explicit jar. The jar is never stored in a repository.
 */
public final class AlloyDistribution {

    /** GitHub repository of the Alloy Analyzer. */
    public static final String REPOSITORY = "https://github.com/AlloyTools/org.alloytools.alloy";
    /** Release asset name of the Alloy distribution jar. */
    public static final String JAR_NAME = "org.alloytools.alloy.dist.jar";

    private static final Pattern TAG = Pattern.compile("/releases/tag/v?([0-9][^/?#]*)$");
    private static final Pattern VERSION = Pattern.compile("[0-9]+(\\.[0-9]+)*([.-][0-9A-Za-z.-]+)?");

    /**
     * A resolved Alloy jar.
     *
     * @param version Alloy version, for example {@code 6.2.0}
     * @param build   build identifier from the jar manifest, or empty
     * @param jar     path to the jar
     * @param sha256  SHA-256 of the jar
     * @param source  how it was obtained: {@code downloaded}, {@code cached}, {@code cached-offline}, or {@code explicit}
     */
    public record Resolved(String version, String build, Path jar, String sha256, String source) {

        /**
         * Returns the version with its build identifier.
         *
         * @return for example {@code 6.2.0 (build 202501090817)}
         */
        public String describe() {
            return build.isEmpty() ? version : version + " (build " + build + ")";
        }
    }

    private final Path cacheRoot;
    private final PrintStream log;

    /**
     * Creates a distribution locator.
     *
     * @param cacheRoot kit cache directory
     * @param log       stream for progress and warnings
     */
    public AlloyDistribution(Path cacheRoot, PrintStream log) {
        this.cacheRoot = cacheRoot;
        this.log = log;
    }

    /**
     * Returns the kit cache directory: {@code SE_FORMAL_MODEL_KIT_CACHE}, else
     * {@code $XDG_CACHE_HOME/se-formal-model-kit}, else {@code ~/.cache/se-formal-model-kit}.
     *
     * @param env environment variables
     * @return the cache directory
     */
    public static Path defaultCacheRoot(Map<String, String> env) {
        String explicit = env.get("SE_FORMAL_MODEL_KIT_CACHE");
        if (explicit != null && !explicit.isBlank()) {
            return Path.of(explicit);
        }
        String xdg = env.get("XDG_CACHE_HOME");
        if (xdg != null && !xdg.isBlank()) {
            return Path.of(xdg, "se-formal-model-kit");
        }
        return Path.of(System.getProperty("user.home"), ".cache", "se-formal-model-kit");
    }

    /**
     * Returns the cache directory holding Alloy releases.
     *
     * @return the directory
     */
    public Path alloyDir() {
        return cacheRoot.resolve("alloy");
    }

    /**
     * Resolves the Alloy jar to use.
     *
     * @param explicitJar a jar given by the user, or null
     * @param offline     whether to avoid contacting GitHub
     * @return the resolved jar
     */
    public Resolved resolve(Path explicitJar, boolean offline) {
        if (explicitJar != null) {
            if (!Files.isRegularFile(explicitJar)) {
                throw new UsageException("Alloy jar not found: " + explicitJar);
            }
            return describeJar(explicitJar, null, "explicit");
        }
        if (offline) {
            return newestCached().map(p -> describeJar(p, p.getParent().getFileName().toString(), "cached-offline"))
                .orElseThrow(() -> new UsageException(
                    "Offline and no Alloy release is cached in " + alloyDir()
                        + ". Run `se-formal-model-kit-java alloy fetch` while online."));
        }
        try {
            return fetchLatest();
        } catch (IOException e) {
            Optional<Path> cached = newestCached();
            if (cached.isPresent()) {
                Path p = cached.get();
                log.println("warning: could not check for the latest Alloy release (" + e.getMessage()
                    + "); using the newest cached release.");
                return describeJar(p, p.getParent().getFileName().toString(), "cached-offline");
            }
            throw new UsageException("Could not fetch Alloy from " + REPOSITORY + ": " + e.getMessage(), e);
        }
    }

    /**
     * Ensures the latest Alloy release is in the cache, downloading it when absent.
     *
     * @return the resolved jar
     * @throws IOException if GitHub cannot be reached or the download fails
     */
    public Resolved fetchLatest() throws IOException {
        HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        String version = latestVersion(client);
        Path jar = alloyDir().resolve(version).resolve(JAR_NAME);
        if (Files.isRegularFile(jar)) {
            return describeJar(jar, version, "cached");
        }
        URI uri = URI.create(REPOSITORY + "/releases/download/v" + version + "/" + JAR_NAME);
        log.println("Downloading Alloy " + version + " from " + uri);
        Files.createDirectories(jar.getParent());
        Path tmp = Files.createTempFile(jar.getParent(), JAR_NAME, ".part");
        try {
            HttpClient follower = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
            HttpResponse<InputStream> response = send(follower, uri, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode() + " for " + uri);
            }
            try (InputStream in = response.body()) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
        return describeJar(jar, version, "downloaded");
    }

    private static String latestVersion(HttpClient client) throws IOException {
        URI uri = URI.create(REPOSITORY + "/releases/latest");
        HttpResponse<Void> response = send(client, uri, HttpResponse.BodyHandlers.discarding());
        String location = response.headers().firstValue("location")
            .orElseThrow(() -> new IOException("no redirect from " + uri + " (HTTP " + response.statusCode() + ")"));
        return versionFromTagUrl(location)
            .orElseThrow(() -> new IOException("unexpected release location: " + location));
    }

    private static <T> HttpResponse<T> send(HttpClient client, URI uri, HttpResponse.BodyHandler<T> handler)
        throws IOException {
        HttpRequest request = HttpRequest.newBuilder(uri)
            .timeout(Duration.ofMinutes(5))
            .header("User-Agent", "se-formal-model-kit-java")
            .GET()
            .build();
        try {
            return client.send(request, handler);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    /**
     * Extracts the version from a GitHub release tag URL.
     *
     * @param location for example {@code .../releases/tag/v6.2.0}
     * @return the version, for example {@code 6.2.0}
     */
    static Optional<String> versionFromTagUrl(String location) {
        Matcher m = TAG.matcher(location);
        if (!m.find()) {
            return Optional.empty();
        }
        String v = m.group(1);
        return VERSION.matcher(v).matches() ? Optional.of(v) : Optional.empty();
    }

    /**
     * Returns the cached jar of the newest version, if any.
     *
     * @return the jar path
     */
    public Optional<Path> newestCached() {
        Path dir = alloyDir();
        if (!Files.isDirectory(dir)) {
            return Optional.empty();
        }
        try (Stream<Path> versions = Files.list(dir)) {
            List<Path> jars = versions
                .filter(p -> Files.isRegularFile(p.resolve(JAR_NAME)))
                .sorted(Comparator.comparing((Path p) -> p.getFileName().toString(), AlloyDistribution::compareVersions))
                .map(p -> p.resolve(JAR_NAME))
                .toList();
            return jars.isEmpty() ? Optional.empty() : Optional.of(jars.get(jars.size() - 1));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /**
     * Compares dotted version strings numerically where possible.
     *
     * @param a first version
     * @param b second version
     * @return negative, zero, or positive
     */
    static int compareVersions(String a, String b) {
        String[] x = a.split("[.-]");
        String[] y = b.split("[.-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            String p = i < x.length ? x[i] : "0";
            String q = i < y.length ? y[i] : "0";
            int c;
            if (p.matches("\\d+") && q.matches("\\d+")) {
                c = Long.compare(Long.parseLong(p), Long.parseLong(q));
            } else {
                c = p.compareTo(q);
            }
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }

    private static Resolved describeJar(Path jar, String knownVersion, String source) {
        String version = knownVersion;
        String build = "";
        try (JarFile jf = new JarFile(jar.toFile())) {
            var attrs = jf.getManifest() == null ? null : jf.getManifest().getMainAttributes();
            String bundle = attrs == null ? null : attrs.getValue("Bundle-Version");
            if (bundle != null) {
                // Bundle-Version is major.minor.micro.qualifier, for example 6.2.0.202501090817.
                String[] parts = bundle.split("\\.", 4);
                if (parts.length >= 3 && version == null) {
                    version = parts[0] + "." + parts[1] + "." + parts[2];
                }
                if (parts.length == 4) {
                    build = parts[3];
                }
            }
        } catch (IOException e) {
            throw new UsageException("Cannot read Alloy jar " + jar + ": " + e.getMessage(), e);
        }
        return new Resolved(version == null ? "unknown" : version, build, jar.toAbsolutePath(),
            Hashing.sha256(jar), source);
    }
}
