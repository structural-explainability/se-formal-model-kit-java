package io.github.structuralexplainability.formalmodelkit.alloy;

import io.github.structuralexplainability.formalmodelkit.ModelKit;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** The {@code alloy} subcommands: fetch, versions, run, and check. */
public final class AlloyCli {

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
    public AlloyCli(PrintStream out, PrintStream err) {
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
    public AlloyCli(PrintStream out, PrintStream err, Map<String, String> env, Path workingDir) {
        this.out = out;
        this.err = err;
        this.env = env;
        this.workingDir = workingDir;
    }

    /** Parsed options shared by the subcommands. */
    record Options(List<String> positional, Path out, Path instances, Path alloyJar, boolean offline) {

        static Options parse(List<String> args, Map<String, String> env) {
            List<String> positional = new ArrayList<>();
            Path outFile = null;
            Path instances = null;
            Path jar = null;
            String offlineEnv = env.getOrDefault("SE_FORMAL_MODEL_KIT_OFFLINE", "");
            boolean offline = offlineEnv.equals("1") || offlineEnv.equalsIgnoreCase("true");
            for (int i = 0; i < args.size(); i++) {
                String a = args.get(i);
                switch (a) {
                    case "--out" -> outFile = Path.of(value(args, ++i, a));
                    case "--instances" -> instances = Path.of(value(args, ++i, a));
                    case "--alloy-jar" -> jar = Path.of(value(args, ++i, a));
                    case "--offline" -> offline = true;
                    default -> {
                        if (a.startsWith("--")) {
                            throw new UsageException("Unknown option: " + a);
                        }
                        positional.add(a);
                    }
                }
            }
            return new Options(List.copyOf(positional), outFile, instances, jar, offline);
        }

        private static String value(List<String> args, int i, String option) {
            if (i >= args.size()) {
                throw new UsageException(option + " needs a value");
            }
            return args.get(i);
        }
    }

    /**
     * Runs an {@code alloy} subcommand.
     *
     * @param args the subcommand and its arguments
     * @return the exit code
     */
    public int run(List<String> args) {
        if (args.isEmpty()) {
            throw new UsageException("alloy needs a subcommand: fetch, versions, run, or check");
        }
        Options opts = Options.parse(args.subList(1, args.size()), env);
        return switch (args.get(0)) {
            case "fetch" -> fetch(opts);
            case "versions" -> versions(opts);
            case "run" -> runModel(opts);
            case "check" -> check(scenarioFiles(opts.positional()), opts, null);
            default -> throw new UsageException("Unknown alloy subcommand: " + args.get(0));
        };
    }

    /**
     * Checks the given Alloy scenario files, as {@code alloy check} does.
     * Used by the tool-independent {@code check} command.
     *
     * @param files      scenario files
     * @param optionArgs Alloy options ({@code --out}, {@code --instances}, {@code --alloy-jar}, {@code --offline})
     * @param results    receives the results document instead of {@code --out}, or null to honor {@code --out}
     * @return the exit code
     */
    public int checkFiles(List<Path> files, List<String> optionArgs, Consumer<Map<String, Object>> results) {
        return check(files, Options.parse(optionArgs, env), results);
    }

    private AlloyDistribution distribution() {
        return new AlloyDistribution(AlloyDistribution.defaultCacheRoot(env), err);
    }

    private int fetch(Options opts) {
        noPositional(opts, "fetch");
        AlloyDistribution.Resolved alloy;
        try {
            alloy = distribution().fetchLatest();
        } catch (IOException e) {
            throw new UsageException("Could not fetch Alloy from " + AlloyDistribution.REPOSITORY + ": " + e.getMessage(), e);
        }
        out.println("Alloy version: " + alloy.describe() + " (" + alloy.source() + ")");
        out.println("Alloy jar: " + alloy.jar());
        out.println("Alloy jar sha256: " + alloy.sha256());
        return ModelKit.EXIT_OK;
    }

    private int versions(Options opts) {
        noPositional(opts, "versions");
        AlloyDistribution.Resolved alloy = distribution().resolve(opts.alloyJar(), opts.offline());
        try (AlloyRunner runner = new AlloyRunner(alloy.jar())) {
            header(alloy, runner.options());
        } catch (IOException e) {
            throw new UsageException("Could not close Alloy: " + e.getMessage(), e);
        }
        return ModelKit.EXIT_OK;
    }

    private int runModel(Options opts) {
        if (opts.positional().size() != 1) {
            throw new UsageException("alloy run needs exactly one model file");
        }
        Path model = workingDir.resolve(opts.positional().get(0)).normalize();
        if (!Files.isRegularFile(model)) {
            throw new UsageException("Model not found: " + model);
        }
        AlloyDistribution.Resolved alloy = distribution().resolve(opts.alloyJar(), opts.offline());
        try (AlloyRunner runner = new AlloyRunner(alloy.jar())) {
            AlloyRunner.Options solver = runner.options();
            header(alloy, solver);
            out.println();
            out.println("model: " + opts.positional().get(0));
            List<AlloyCommandResult> results;
            try {
                results = runner.runAll(model, resolve(opts.instances()));
            } catch (AlloyRunner.AlloyModelException e) {
                err.println("error: " + e.getMessage());
                return ModelKit.EXIT_FAILURE;
            }
            Table table = new Table("#", "command", "kind", "scope", "outcome", "ms");
            for (AlloyCommandResult r : results) {
                table.row(String.valueOf(r.index()), r.label(), r.kind().id(), orDefault(r.scopeText()),
                    r.outcome().id(), String.valueOf(r.millis()));
            }
            out.print(table.render("  "));
            for (AlloyCommandResult r : results) {
                if (r.instanceFile() != null) {
                    out.println("  instance " + r.label() + ": " + r.instanceFile());
                }
            }
            out.println();
            out.println("note: " + AlloyReport.SCOPE_NOTE);
            writeJson(opts.out(), AlloyReport.run(AlloyReport.environment(alloy, solver),
                opts.positional().get(0), results));
            return ModelKit.EXIT_OK;
        } catch (IOException e) {
            throw new UsageException("Could not close Alloy: " + e.getMessage(), e);
        }
    }

    private int check(List<Path> files, Options opts, Consumer<Map<String, Object>> sink) {
        if (files.isEmpty()) {
            throw new UsageException("No scenario files found"
                + (opts.positional().isEmpty() ? " in src/*/models/alloy/scenarios" : " in " + opts.positional()));
        }
        AlloyDistribution.Resolved alloy = distribution().resolve(opts.alloyJar(), opts.offline());
        try (AlloyRunner runner = new AlloyRunner(alloy.jar())) {
            AlloyRunner.Options solver = runner.options();
            header(alloy, solver);
            int failures = 0;
            List<Map<String, Object>> records = new ArrayList<>();
            List<Map<String, Object>> invalid = new ArrayList<>();
            Map<Path, List<AlloyCommandResult>> byModel = new HashMap<>();
            Map<Path, String> modelErrors = new HashMap<>();
            for (Path file : files) {
                out.println();
                AlloyScenario scenario;
                try {
                    scenario = AlloyScenario.load(file);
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
                out.println("  model: " + display(scenario.model()));
                Path model = scenario.model();
                if (!byModel.containsKey(model) && !modelErrors.containsKey(model)) {
                    try {
                        byModel.put(model, runner.runAll(model, resolve(opts.instances())));
                    } catch (AlloyRunner.AlloyModelException e) {
                        modelErrors.put(model, e.getMessage());
                    }
                }
                if (modelErrors.containsKey(model)) {
                    out.println("  FAIL " + modelErrors.get(model));
                    records.add(AlloyReport.scenario(scenario, List.of(), modelErrors.get(model)));
                    failures++;
                    continue;
                }
                List<AlloyScenarioCheck.Row> rows = AlloyScenarioCheck.compare(scenario, byModel.get(model));
                Table table = new Table("command", "kind", "scope", "expected", "observed", "result");
                for (AlloyScenarioCheck.Row row : rows) {
                    table.row(row.label(), row.kind().id(), orDefault(row.scope()),
                        row.expected() == null ? "(unchecked)" : row.expected().id(),
                        row.observed() == null ? "(missing)" : row.observed().outcome().id(),
                        row.status().toString());
                    if (row.status() == AlloyScenarioCheck.Status.FAIL) {
                        failures++;
                    }
                }
                out.print(table.render("  "));
                for (AlloyScenarioCheck.Row row : rows) {
                    for (String reason : row.reasons()) {
                        out.println("  " + row.label() + ": " + reason);
                    }
                }
                out.println("  limitations: " + scenario.limitations());
                records.add(AlloyReport.scenario(scenario, rows, null));
            }
            out.println();
            out.println("note: " + AlloyReport.SCOPE_NOTE);
            out.println("Failures: " + failures);
            Map<String, Object> document =
                AlloyReport.check(AlloyReport.environment(alloy, solver), records, invalid, failures);
            if (sink != null) {
                sink.accept(document);
            } else {
                writeJson(opts.out(), document);
            }
            return failures == 0 ? ModelKit.EXIT_OK : ModelKit.EXIT_FAILURE;
        } catch (IOException e) {
            throw new UsageException("Could not close Alloy: " + e.getMessage(), e);
        }
    }

    private void header(AlloyDistribution.Resolved alloy, AlloyRunner.Options solver) {
        out.println("se-formal-model-kit-java version: " + KitInfo.kitVersion());
        out.println("Java version: " + KitInfo.javaVersion() + " (" + KitInfo.javaVendor() + ")");
        out.println("Alloy version: " + alloy.describe() + " (" + alloy.source() + ")");
        out.println("Alloy jar: " + alloy.jar());
        out.println("Alloy jar sha256: " + alloy.sha256());
        out.println("Solver: " + solver.solver() + ", skolem depth " + solver.skolemDepth()
            + ", symmetry " + solver.symmetry()
            + ", overflow " + (solver.noOverflow() ? "prevented" : "allowed"));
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
            Path src = workingDir.resolve("src");
            if (Files.isDirectory(src)) {
                try (Stream<Path> pkgs = Files.list(src)) {
                    pkgs.map(p -> p.resolve("models").resolve("alloy").resolve("scenarios"))
                        .filter(Files::isDirectory)
                        .forEach(roots::add);
                } catch (IOException e) {
                    throw new UsageException("Cannot list " + src + ": " + e.getMessage(), e);
                }
            }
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

    private Path resolve(Path p) {
        return p == null ? null : workingDir.resolve(p).normalize();
    }

    private String display(Path p) {
        Path abs = p.toAbsolutePath().normalize();
        return abs.startsWith(workingDir) ? workingDir.relativize(abs).toString().replace('\\', '/') : abs.toString();
    }

    private static String orDefault(String scope) {
        return scope.isEmpty() ? "(default)" : scope;
    }

    private static void noPositional(Options opts, String command) {
        if (!opts.positional().isEmpty()) {
            throw new UsageException("alloy " + command + " takes no arguments");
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
