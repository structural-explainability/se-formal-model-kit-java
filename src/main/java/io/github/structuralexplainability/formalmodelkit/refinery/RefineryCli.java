package io.github.structuralexplainability.formalmodelkit.refinery;

import io.github.structuralexplainability.formalmodelkit.ModelKit;
import io.github.structuralexplainability.formalmodelkit.alloy.AlloyDistribution;
import io.github.structuralexplainability.formalmodelkit.core.Json;
import io.github.structuralexplainability.formalmodelkit.core.KitInfo;
import io.github.structuralexplainability.formalmodelkit.core.ScenarioException;
import io.github.structuralexplainability.formalmodelkit.core.Table;
import io.github.structuralexplainability.formalmodelkit.core.UsageException;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** The {@code refinery} subcommands: fetch, versions, run, and check. */
public final class RefineryCli {

    /** System property naming an explicit engine class path (tests and development). */
    public static final String CLASSPATH_PROPERTY = "se.formalmodelkit.refinery.classpath";

    private final PrintStream out;
    private final PrintStream err;
    private final Map<String, String> env;
    private final Path workingDir;

    /**
     * Creates the subcommand runner using the process environment and working directory.
     *
     * @param out standard output
     * @param err standard error
     */
    public RefineryCli(PrintStream out, PrintStream err) {
        this(out, err, System.getenv(), Path.of("").toAbsolutePath());
    }

    /**
     * Creates the subcommand runner.
     *
     * @param out        standard output
     * @param err        standard error
     * @param env        environment variables
     * @param workingDir directory against which default paths are resolved
     */
    public RefineryCli(PrintStream out, PrintStream err, Map<String, String> env, Path workingDir) {
        this.out = out;
        this.err = err;
        this.env = env;
        this.workingDir = workingDir;
    }

    /**
     * Parsed options shared by the subcommands.
     *
     * @param positional positional arguments
     * @param out        JSON results file, or null
     * @param instances  directory for generated models, or null
     * @param offline    whether to avoid the network
     * @param seed       random seed for {@code run}
     * @param solutions  number of solutions for {@code run}
     * @param timeout    time limit in seconds for {@code run}
     * @param atoms      atoms to report for {@code run}
     */
    public record Options(List<String> positional, Path out, Path instances, boolean offline,
        long seed, int solutions, long timeout, List<String> atoms) {

        /**
         * Parses options.
         *
         * @param args arguments after the subcommand
         * @param env  environment variables
         * @return the options
         */
        public static Options parse(List<String> args, Map<String, String> env) {
            List<String> positional = new ArrayList<>();
            List<String> atoms = new ArrayList<>();
            Path outFile = null;
            Path instances = null;
            String offlineEnv = env.getOrDefault("SE_FORMAL_MODEL_KIT_OFFLINE", "");
            boolean offline = offlineEnv.equals("1") || offlineEnv.equalsIgnoreCase("true");
            long seed = RefineryScenario.DEFAULT_SEED;
            int solutions = RefineryScenario.DEFAULT_SOLUTIONS;
            long timeout = RefineryScenario.DEFAULT_TIMEOUT_SECONDS;
            for (int i = 0; i < args.size(); i++) {
                String a = args.get(i);
                switch (a) {
                    case "--out" -> outFile = Path.of(value(args, ++i, a));
                    case "--instances" -> instances = Path.of(value(args, ++i, a));
                    case "--offline" -> offline = true;
                    case "--seed" -> seed = number(value(args, ++i, a), a, Long.MIN_VALUE);
                    case "--solutions" -> solutions = (int) number(value(args, ++i, a), a, 1);
                    case "--timeout" -> timeout = number(value(args, ++i, a), a, 1);
                    case "--atom" -> atoms.add(value(args, ++i, a));
                    default -> {
                        if (a.startsWith("--")) {
                            throw new UsageException("Unknown option: " + a);
                        }
                        positional.add(a);
                    }
                }
            }
            return new Options(List.copyOf(positional), outFile, instances, offline, seed, solutions, timeout,
                List.copyOf(atoms));
        }

        private static String value(List<String> args, int i, String option) {
            if (i >= args.size()) {
                throw new UsageException(option + " needs a value");
            }
            return args.get(i);
        }

        private static long number(String text, String option, long min) {
            long v;
            try {
                v = Long.parseLong(text);
            } catch (NumberFormatException e) {
                throw new UsageException(option + " needs an integer, found " + text);
            }
            if (v < min || v > Integer.MAX_VALUE && option.equals("--solutions")) {
                throw new UsageException(option + " is out of range: " + text);
            }
            return v;
        }
    }

    /**
     * Runs a {@code refinery} subcommand.
     *
     * @param args the subcommand and its arguments
     * @return the exit code
     */
    public int run(List<String> args) {
        if (args.isEmpty()) {
            throw new UsageException("refinery needs a subcommand: fetch, versions, run, or check");
        }
        Options opts = Options.parse(args.subList(1, args.size()), env);
        return switch (args.get(0)) {
            case "fetch" -> fetch(opts);
            case "versions" -> versions(opts);
            case "run" -> runProblem(opts);
            case "check" -> check(scenarioFiles(opts.positional()), opts, null);
            default -> throw new UsageException("Unknown refinery subcommand: " + args.get(0));
        };
    }

    private RefineryDistribution.Resolved resolve(boolean offline) {
        String classpath = System.getProperty(CLASSPATH_PROPERTY);
        if (classpath != null && !classpath.isBlank()) {
            return RefineryDistribution.fromClasspath(classpath);
        }
        return new RefineryDistribution(AlloyDistribution.defaultCacheRoot(env), err).resolve(offline);
    }

    private int fetch(Options opts) {
        noPositional(opts, "fetch");
        RefineryDistribution.Resolved r = resolve(false);
        out.println("Refinery version: " + r.build().refineryVersion() + " (" + r.source() + ")");
        out.println("Refinery libraries: " + r.libraries().size() + " for " + r.platform());
        out.println("Refinery library set sha256: " + r.build().manifestSha256());
        return ModelKit.EXIT_OK;
    }

    private int versions(Options opts) {
        noPositional(opts, "versions");
        RefineryDistribution.Resolved r = resolve(opts.offline());
        try (RefineryEngine engine = RefineryDistribution.load(r)) {
            header(r, engine);
        }
        return ModelKit.EXIT_OK;
    }

    private int runProblem(Options opts) {
        if (opts.positional().size() != 1) {
            throw new UsageException("refinery run needs exactly one problem file");
        }
        Path problem = workingDir.resolve(opts.positional().get(0)).normalize();
        if (!Files.isRegularFile(problem)) {
            throw new UsageException("Problem not found: " + problem);
        }
        String base = read(problem);
        RefineryDistribution.Resolved r = resolve(opts.offline());
        try (RefineryEngine engine = RefineryDistribution.load(r)) {
            header(r, engine);
            out.println();
            out.println("problem: " + opts.positional().get(0));
            Map<String, String> atoms = new LinkedHashMap<>();
            for (String a : opts.atoms()) {
                atoms.put(a, "unknown");
            }
            RefineryRunner runner = new RefineryRunner(engine);
            List<RefineryTaskResult> results = List.of(
                runner.run(problem, base, new RefineryScenario.Task("propagate", RefineryTaskKind.PROPAGATE,
                    List.of(), null, RefineryOutcome.CONSISTENT, atoms, 0, 0, null, 0, null), null),
                runner.run(problem, base, new RefineryScenario.Task("generate", RefineryTaskKind.GENERATE,
                    List.of(), null, RefineryOutcome.SUCCESS, atoms, opts.seed(), opts.solutions(), null, opts.timeout(),
                    null), resolve(opts.instances())));
            Table table = new Table("task", "seed", "solutions", "timeout", "outcome", "ms");
            for (RefineryTaskResult t : results) {
                boolean gen = t.kind() == RefineryTaskKind.GENERATE;
                table.row(t.label(), gen ? String.valueOf(t.seed()) : "-",
                    gen ? t.solutionCount() + "/" + t.maxSolutions() : "-",
                    gen ? (t.timeoutMillis() / 1000) + "s" : "-",
                    t.outcome() == null ? "(error)" : t.outcome().id(), String.valueOf(t.millis()));
            }
            out.print(table.render("  "));
            int status = ModelKit.EXIT_OK;
            for (RefineryTaskResult t : results) {
                if (t.error() != null) {
                    err.println("error: Refinery could not load " + opts.positional().get(0) + ": " + t.error());
                    status = ModelKit.EXIT_FAILURE;
                }
                printDetails("  " + t.label() + " ", t);
            }
            out.println();
            out.println("note: " + RefineryReport.SCOPE_NOTE);
            writeJson(opts.out(), RefineryReport.run(RefineryReport.environment(r, engine), opts.positional().get(0),
                results));
            return status;
        }
    }

    /**
     * Checks Refinery scenario files and prints a results table.
     *
     * @param files   scenario files
     * @param opts    options ({@code --out}, {@code --instances}, {@code --offline})
     * @param sink    receives the results document instead of {@code --out}, or null to honor {@code --out}
     * @return the exit code
     */
    public int check(List<Path> files, Options opts, Consumer<Map<String, Object>> sink) {
        if (files.isEmpty()) {
            throw new UsageException("No scenario files found"
                + (opts.positional().isEmpty() ? " in src/*/models/refinery/scenarios" : " in " + opts.positional()));
        }
        RefineryDistribution.Resolved r = resolve(opts.offline());
        try (RefineryEngine engine = RefineryDistribution.load(r)) {
            header(r, engine);
            RefineryRunner runner = new RefineryRunner(engine);
            int failures = 0;
            List<Map<String, Object>> records = new ArrayList<>();
            List<Map<String, Object>> invalid = new ArrayList<>();
            for (Path file : files) {
                out.println();
                RefineryScenario scenario;
                try {
                    scenario = RefineryScenario.load(file);
                } catch (ScenarioException e) {
                    out.println(display(file));
                    out.println("  FAIL invalid scenario: " + e.getMessage());
                    Map<String, Object> bad = new LinkedHashMap<>();
                    bad.put("file", file.toString());
                    bad.put("error", e.getMessage());
                    invalid.add(bad);
                    failures++;
                    continue;
                }
                out.println(scenario.id());
                out.println("  question: " + scenario.question());
                out.println("  Lean declarations: "
                    + (scenario.lean().isEmpty() ? "(none)" : String.join(", ", scenario.lean())));
                out.println("  problem: " + display(scenario.problem()));
                String base = read(scenario.problem());
                List<RefineryTaskResult> results = new ArrayList<>();
                for (RefineryScenario.Task task : scenario.tasks()) {
                    results.add(runner.run(scenario.problem(), base, task, resolve(opts.instances())));
                }
                List<RefineryScenarioCheck.Row> rows = RefineryScenarioCheck.compare(scenario, results);
                Table table = new Table("task", "kind", "requires", "expected", "observed", "values", "models",
                    "ms", "result");
                for (RefineryScenarioCheck.Row row : rows) {
                    RefineryTaskResult o = row.observed();
                    table.row(row.task().label(), row.task().kind().id(),
                        row.task().requires() == null ? "-" : row.task().requires(),
                        row.task().expected().id(), o.outcome() == null ? "(error)" : o.outcome().id(),
                        row.task().values().isEmpty() ? "-" : String.valueOf(row.task().values().size()),
                        o.kind() == RefineryTaskKind.GENERATE ? o.solutionCount() + "/" + o.maxSolutions() : "-",
                        String.valueOf(o.millis()), row.status().toString());
                    if (row.status() == RefineryScenarioCheck.Status.FAIL) {
                        failures++;
                    }
                }
                out.print(table.render("  "));
                for (RefineryScenarioCheck.Row row : rows) {
                    for (String reason : row.reasons()) {
                        out.println("  " + row.task().label() + ": " + reason);
                    }
                    for (String f : row.observed().instanceFiles()) {
                        out.println("  model " + row.task().label() + ": " + display(Path.of(f)));
                    }
                }
                out.println("  limitations: " + scenario.limitations());
                records.add(RefineryReport.scenario(scenario, rows, null));
            }
            out.println();
            out.println("note: " + RefineryReport.SCOPE_NOTE);
            out.println("Failures: " + failures);
            Map<String, Object> document =
                RefineryReport.check(RefineryReport.environment(r, engine), records, invalid, failures);
            if (sink != null) {
                sink.accept(document);
            } else {
                writeJson(opts.out(), document);
            }
            return failures == 0 ? ModelKit.EXIT_OK : ModelKit.EXIT_FAILURE;
        }
    }

    private void printDetails(String prefix, RefineryTaskResult t) {
        for (RefineryEngine.AtomValue v : t.values()) {
            out.println(prefix + v.atom() + " = " + (v.error() == null ? v.value() : "(" + v.error() + ")"));
        }
        for (String i : t.inconsistencies()) {
            out.println(prefix + "error value: " + i);
        }
        for (String f : t.instanceFiles()) {
            out.println(prefix + "model: " + display(Path.of(f)));
        }
    }

    private void header(RefineryDistribution.Resolved r, RefineryEngine engine) {
        out.println("se-formal-model-kit-java version: " + KitInfo.kitVersion());
        out.println("Java version: " + KitInfo.javaVersion() + " (" + KitInfo.javaVendor() + ")");
        out.println("Refinery version: " + r.build().refineryVersion() + " (" + r.source() + "; engine reports "
            + engine.refineryVersion() + ")");
        out.println("Refinery libraries: " + r.libraries().size() + " for " + r.platform()
            + (r.build().manifestSha256().isEmpty() ? "" : ", set sha256 " + r.build().manifestSha256()));
        if (!r.engineSha256().isEmpty()) {
            out.println("Refinery engine sha256: " + r.engineSha256());
        }
        out.println("Generator: StandaloneRefinery defaults; seed, solutions, and time limit per task");
    }

    /**
     * Collects scenario files from paths, or from the default theory-repository layout.
     *
     * @param paths files or directories; empty for the default
     * @return scenario files, sorted
     */
    public List<Path> scenarioFiles(List<String> paths) {
        List<Path> roots = new ArrayList<>();
        if (paths.isEmpty()) {
            roots.addAll(defaultScenarioDirs(workingDir));
        } else {
            for (String p : paths) {
                Path path = workingDir.resolve(p).normalize();
                if (!Files.exists(path)) {
                    throw new UsageException("Path not found: " + p);
                }
                roots.add(path);
            }
        }
        List<Path> files = new ArrayList<>();
        for (Path root : roots) {
            if (Files.isRegularFile(root)) {
                files.add(root);
                continue;
            }
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(f -> Files.isRegularFile(f) && f.getFileName().toString().endsWith(".toml"))
                    .forEach(files::add);
            } catch (IOException e) {
                throw new UsageException("Cannot list " + root + ": " + e.getMessage(), e);
            }
        }
        return files.stream().distinct().sorted().toList();
    }

    /**
     * Returns the existing {@code src/<package>/models/refinery/scenarios} directories.
     *
     * @param workingDir the repository root
     * @return the directories
     */
    public static List<Path> defaultScenarioDirs(Path workingDir) {
        List<Path> roots = new ArrayList<>();
        Path src = workingDir.resolve("src");
        if (Files.isDirectory(src)) {
            try (Stream<Path> pkgs = Files.list(src)) {
                pkgs.map(p -> p.resolve("models").resolve("refinery").resolve("scenarios"))
                    .filter(Files::isDirectory)
                    .sorted()
                    .forEach(roots::add);
            } catch (IOException e) {
                throw new UsageException("Cannot list " + src + ": " + e.getMessage(), e);
            }
        }
        return roots;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UsageException("Cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    private Path resolve(Path p) {
        return p == null ? null : workingDir.resolve(p).normalize();
    }

    private String display(Path p) {
        Path abs = p.toAbsolutePath().normalize();
        return abs.startsWith(workingDir) ? workingDir.relativize(abs).toString().replace('\\', '/') : abs.toString();
    }

    private static void noPositional(Options opts, String command) {
        if (!opts.positional().isEmpty()) {
            throw new UsageException("refinery " + command + " takes no arguments");
        }
    }

    private void writeJson(Path file, Map<String, Object> document) {
        if (file == null) {
            return;
        }
        Path target = resolve(file);
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.writeString(target, Json.write(document), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UsageException("Cannot write " + target + ": " + e.getMessage(), e);
        }
        out.println("results: " + display(target));
    }
}
