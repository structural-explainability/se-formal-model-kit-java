package io.github.structuralexplainability.formalmodelkit.refinery;

import io.github.structuralexplainability.formalmodelkit.core.Hashing;
import io.github.structuralexplainability.formalmodelkit.core.UsageException;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Locates Refinery for the kit: the Refinery libraries the kit was built
 * against, fetched from Maven Central into the user cache, and the kit's
 * Refinery engine, extracted from the kit jar.
 *
 * <p>Refinery is published as Maven libraries rather than as one tool jar, and
 * the kit's engine is compiled against one Refinery release. The kit therefore
 * records the resolved library set (coordinates and SHA-256) when it is built,
 * and fetches exactly that set at run time, verifying every file. No Refinery
 * file is stored in any repository. When Maven Central lists a newer Refinery
 * release, the kit says so and records it; using it needs a kit rebuilt
 * against that release (FMK-D-0008).
 */
public final class RefineryDistribution {

    /** Maven Central repository root. */
    public static final String MAVEN_CENTRAL = "https://repo1.maven.org/maven2/";

    private static final String RESOURCE_DIR = "/META-INF/se-formal-model-kit/";
    private static final String MANIFEST = RESOURCE_DIR + "refinery-dependencies.tsv";
    private static final String PROPERTIES = RESOURCE_DIR + "refinery.properties";
    private static final String ENGINE_JAR = RESOURCE_DIR + "refinery-engine.jar";
    private static final Pattern RELEASE = Pattern.compile("<release>([^<]+)</release>");

    /** Guice system property controlling runtime bytecode generation. */
    static final String GUICE_BYTECODE_OPTION = "guice_bytecode_gen_option";

    /**
     * One Refinery runtime library.
     *
     * @param group      Maven group
     * @param artifact   Maven artifact
     * @param version    version
     * @param classifier classifier, or empty
     * @param extension  file extension
     * @param sha256     expected SHA-256
     * @param platform   {@code any}, or the platform a native library is for
     */
    public record Library(String group, String artifact, String version, String classifier, String extension,
        String sha256, String platform) {

        /**
         * Returns the file name in the Maven repository layout.
         *
         * @return for example {@code refinery-generator-0.3.0.jar}
         */
        public String fileName() {
            return artifact + "-" + version + (classifier.isEmpty() ? "" : "-" + classifier) + "." + extension;
        }

        /**
         * Returns the path of the file below a Maven repository root.
         *
         * @return the relative path
         */
        public String repositoryPath() {
            return group.replace('.', '/') + "/" + artifact + "/" + version + "/" + fileName();
        }

        /**
         * Returns the coordinates.
         *
         * @return {@code group:artifact:version}
         */
        public String coordinates() {
            return group + ":" + artifact + ":" + version + (classifier.isEmpty() ? "" : ":" + classifier);
        }
    }

    /**
     * The Refinery release and libraries the kit was built against.
     *
     * @param refineryVersion Refinery version
     * @param requiredJava    the Java feature release Refinery requires
     * @param libraries       every runtime library, for every platform
     * @param manifestSha256  SHA-256 of the dependency manifest, identifying the library set
     */
    public record BuildRecord(String refineryVersion, int requiredJava, List<Library> libraries,
        String manifestSha256) {

        /**
         * Returns the libraries needed on a platform: every platform-independent
         * library and the native library for that platform, if any.
         *
         * @param platform the platform, for example {@code linux-x86-64}
         * @return the libraries
         */
        public List<Library> librariesFor(String platform) {
            return libraries.stream().filter(l -> l.platform().equals("any") || l.platform().equals(platform)).toList();
        }
    }

    /**
     * A located Refinery.
     *
     * @param build          what the kit was built against
     * @param platform       the current platform
     * @param libraries      the library files in use
     * @param engineJar      the extracted engine jar
     * @param engineSha256   SHA-256 of the engine jar
     * @param source         {@code downloaded}, {@code cached}, {@code cached-offline}, or {@code classpath}
     * @param latestRelease  the latest Refinery release on Maven Central, or empty when not checked
     */
    public record Resolved(BuildRecord build, String platform, List<Path> libraries, Path engineJar,
        String engineSha256, String source, String latestRelease) {
    }

    private final Path cacheRoot;
    private final PrintStream log;

    /**
     * Creates a distribution locator.
     *
     * @param cacheRoot kit cache directory (shared with the Alloy support)
     * @param log       stream for progress and warnings
     */
    public RefineryDistribution(Path cacheRoot, PrintStream log) {
        this.cacheRoot = cacheRoot;
        this.log = log;
    }

    /**
     * Returns the cache directory holding Refinery libraries.
     *
     * @return the directory
     */
    public Path refineryDir() {
        return cacheRoot.resolve("refinery");
    }

    /**
     * Reads the build record from the kit jar.
     *
     * @return the record
     */
    public static BuildRecord buildRecord() {
        Properties props = new Properties();
        try (InputStream in = resource(PROPERTIES)) {
            props.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        byte[] manifest;
        try (InputStream in = resource(MANIFEST)) {
            manifest = in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<Library> libs = new ArrayList<>();
        for (String line : new String(manifest, StandardCharsets.UTF_8).split("\\R")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t", -1);
            if (f.length != 7) {
                throw new IllegalStateException("malformed Refinery manifest line: " + line);
            }
            libs.add(new Library(f[0], f[1], f[2], f[3], f[4], f[5], f[6]));
        }
        return new BuildRecord(props.getProperty("refinery.version", "unknown"),
            Integer.parseInt(props.getProperty("refinery.java", "0")), List.copyOf(libs), sha256(manifest));
    }

    private static InputStream resource(String name) {
        InputStream in = RefineryDistribution.class.getResourceAsStream(name);
        if (in == null) {
            throw new UsageException("This build of the kit does not include Refinery support (" + name
                + " is missing). Use a released se-formal-model-kit-java.jar or run `./gradlew jar`.");
        }
        return in;
    }

    /**
     * Returns the current platform in OR-Tools' naming.
     *
     * @return for example {@code linux-x86-64}, {@code win32-x86-64}, or {@code darwin-aarch64}
     */
    public static String platform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String o = os.contains("win") ? "win32" : os.contains("mac") || os.contains("darwin") ? "darwin" : "linux";
        String a = switch (arch) {
            case "amd64", "x86_64", "x86-64" -> "x86-64";
            case "aarch64", "arm64" -> "aarch64";
            default -> arch;
        };
        return o + "-" + a;
    }

    /**
     * Fails with a usage error when the running Java is older than Refinery needs.
     *
     * @param build the build record
     */
    public static void requireJava(BuildRecord build) {
        int running = Runtime.version().feature();
        if (running < build.requiredJava()) {
            throw new UsageException("Refinery " + build.refineryVersion() + " requires Java "
                + build.requiredJava() + " or later; this is Java " + running
                + ". Alloy commands still run on Java 21 or later.");
        }
    }

    /**
     * Resolves Refinery: the library files in the cache, downloading any that are missing.
     *
     * @param offline whether to avoid contacting Maven Central
     * @return the resolved Refinery
     */
    public Resolved resolve(boolean offline) {
        BuildRecord build = buildRecord();
        requireJava(build);
        String platform = platform();
        List<Library> needed = build.librariesFor(platform);
        if (needed.stream().noneMatch(l -> l.platform().equals(platform))
            && build.libraries().stream().anyMatch(l -> !l.platform().equals("any"))) {
            log.println("warning: no native OR-Tools library is published for " + platform
                + "; Refinery scope reasoning may fail.");
        }
        Path libDir = refineryDir().resolve(build.refineryVersion()).resolve("lib");
        List<Path> files = new ArrayList<>();
        boolean downloaded = false;
        HttpClient client = null;
        for (Library lib : needed) {
            Path file = libDir.resolve(lib.fileName());
            if (Files.isRegularFile(file) && Hashing.sha256(file).equals(lib.sha256())) {
                files.add(file);
                continue;
            }
            if (offline) {
                throw new UsageException("Offline and Refinery " + build.refineryVersion()
                    + " is not fully cached in " + libDir + " (missing " + lib.fileName()
                    + "). Run `se-formal-model-kit-java refinery fetch` while online.");
            }
            if (client == null) {
                client = client();
                log.println("Downloading Refinery " + build.refineryVersion() + " libraries from " + MAVEN_CENTRAL);
            }
            try {
                download(client, lib, file);
            } catch (IOException e) {
                throw new UsageException("Could not fetch " + lib.coordinates() + " from Maven Central: "
                    + e.getMessage(), e);
            }
            files.add(file);
            downloaded = true;
        }
        Path engine = extractEngine();
        String latest = "";
        if (!offline) {
            latest = latestRelease(client == null ? client() : client).orElse("");
            if (!latest.isEmpty() && !latest.equals(build.refineryVersion())) {
                log.println("note: Refinery " + latest + " is available on Maven Central; this kit was built against "
                    + build.refineryVersion() + ". A kit release built against " + latest + " is needed to use it.");
            }
        }
        String source = offline ? "cached-offline" : downloaded ? "downloaded" : "cached";
        return new Resolved(build, platform, List.copyOf(files), engine, Hashing.sha256(engine), source, latest);
    }

    /**
     * Resolves Refinery from an explicit class path, for tests and development.
     *
     * @param classpath the engine classes and Refinery libraries, separated by the path separator
     * @return the resolved Refinery
     */
    public static Resolved fromClasspath(String classpath) {
        List<Path> files = new ArrayList<>();
        for (String p : classpath.split(Pattern.quote(File.pathSeparator))) {
            if (!p.isBlank()) {
                files.add(Path.of(p));
            }
        }
        String version = files.stream().map(f -> f.getFileName().toString())
            .map(n -> {
                Matcher m = Pattern.compile("^refinery-generator-(.+)\\.jar$").matcher(n);
                return m.matches() ? m.group(1) : null;
            })
            .filter(v -> v != null).findFirst().orElse("unknown");
        BuildRecord build = new BuildRecord(version, 0, List.of(), "");
        return new Resolved(build, platform(), List.copyOf(files), null, "", "classpath", "");
    }

    /**
     * Loads the engine from a resolved Refinery in its own class loader.
     *
     * @param resolved the resolved Refinery
     * @return the engine; closing it closes its class loader
     */
    public static RefineryEngine load(Resolved resolved) {
        // WHY: Refinery's Guice uses sun.misc.Unsafe for bytecode generation, which
        // Java 24 and later warn about (and a future JDK will deny). Refinery does not
        // need that generation, so turn it off unless the user has set it.
        if (System.getProperty(GUICE_BYTECODE_OPTION) == null) {
            System.setProperty(GUICE_BYTECODE_OPTION, "DISABLED");
        }
        List<URL> urls = new ArrayList<>();
        try {
            if (resolved.engineJar() != null) {
                urls.add(resolved.engineJar().toUri().toURL());
            }
            for (Path p : resolved.libraries()) {
                urls.add(p.toUri().toURL());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // WHY: The parent is the kit's own loader so that RefineryEngine and its
        // records are shared; the kit bundles no library that Refinery also uses.
        URLClassLoader loader = new URLClassLoader("refinery", urls.toArray(URL[]::new),
            RefineryEngine.class.getClassLoader());
        try {
            Class<?> impl = Class.forName(RefineryEngine.IMPLEMENTATION, true, loader);
            RefineryEngine engine = (RefineryEngine) impl.getConstructor().newInstance();
            return new ClosingEngine(engine, loader);
        } catch (ReflectiveOperationException | LinkageError e) {
            try {
                loader.close();
            } catch (IOException ignored) {
                // Already failing.
            }
            throw new IllegalStateException("Could not load the Refinery engine: " + e, e);
        }
    }

    private Path extractEngine() {
        byte[] bytes;
        try (InputStream in = resource(ENGINE_JAR)) {
            bytes = in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String sha = sha256(bytes);
        Path target = refineryDir().resolve("engine").resolve(sha).resolve("refinery-engine.jar");
        try {
            if (!Files.isRegularFile(target) || !Hashing.sha256(target).equals(sha)) {
                Files.createDirectories(target.getParent());
                Path tmp = Files.createTempFile(target.getParent(), "refinery-engine", ".part");
                Files.write(tmp, bytes);
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (IOException e) {
            throw new UsageException("Cannot write the Refinery engine to " + target + ": " + e.getMessage(), e);
        }
        return target;
    }

    private static HttpClient client() {
        return HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    }

    private void download(HttpClient client, Library lib, Path file) throws IOException {
        URI uri = URI.create(MAVEN_CENTRAL + lib.repositoryPath());
        Files.createDirectories(file.getParent());
        Path tmp = Files.createTempFile(file.getParent(), lib.fileName(), ".part");
        try {
            HttpResponse<InputStream> response = send(client, uri, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode() + " for " + uri);
            }
            try (InputStream in = response.body()) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            String actual = Hashing.sha256(tmp);
            if (!actual.equals(lib.sha256())) {
                throw new IOException("SHA-256 mismatch for " + uri + ": expected " + lib.sha256() + ", got " + actual);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private Optional<String> latestRelease(HttpClient client) {
        URI uri = URI.create(MAVEN_CENTRAL + "tools/refinery/refinery-generator/maven-metadata.xml");
        try {
            HttpResponse<String> response = send(client, uri, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return Optional.empty();
            }
            Matcher m = RELEASE.matcher(response.body());
            return m.find() ? Optional.of(m.group(1).trim()) : Optional.empty();
        } catch (IOException e) {
            log.println("warning: could not check Maven Central for the latest Refinery release (" + e.getMessage() + ").");
            return Optional.empty();
        }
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

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Runs each engine call with the engine's class loader as the thread's
     * context class loader, and closes that loader together with the engine.
     *
     * <p>WHY: Refinery finds parts of its language (such as the built-in
     * {@code exists} relation's library and term interpreters) through
     * {@link java.util.ServiceLoader}, which uses the context class loader.
     */
    private record ClosingEngine(RefineryEngine delegate, URLClassLoader loader) implements RefineryEngine {

        private interface Call<T> {
            T run() throws InvalidProblemException;
        }

        private <T> T within(Call<T> call) throws InvalidProblemException {
            Thread thread = Thread.currentThread();
            ClassLoader previous = thread.getContextClassLoader();
            thread.setContextClassLoader(loader);
            try {
                return call.run();
            } finally {
                thread.setContextClassLoader(previous);
            }
        }

        @Override
        public String refineryVersion() {
            try {
                return within(delegate::refineryVersion);
            } catch (InvalidProblemException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public Propagation propagate(String text, Path path, List<String> atoms) throws InvalidProblemException {
            return within(() -> delegate.propagate(text, path, atoms));
        }

        @Override
        public Generation generate(String text, Path path, long seed, int maxSolutions, long timeoutMillis,
            List<String> atoms, boolean serialize) throws InvalidProblemException {
            return within(() -> delegate.generate(text, path, seed, maxSolutions, timeoutMillis, atoms, serialize));
        }

        @Override
        public void close() {
            delegate.close();
            try {
                loader.close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
