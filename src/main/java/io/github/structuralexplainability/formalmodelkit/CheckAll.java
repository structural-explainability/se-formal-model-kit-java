package io.github.structuralexplainability.formalmodelkit;

import io.github.structuralexplainability.formalmodelkit.alloy.AlloyCli;
import io.github.structuralexplainability.formalmodelkit.core.Json;
import io.github.structuralexplainability.formalmodelkit.core.UsageException;
import io.github.structuralexplainability.formalmodelkit.refinery.RefineryCli;
import io.github.structuralexplainability.formalmodelkit.refinery.RefineryScenario;

import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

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

/**
 * The tool-independent {@code check} command.
 *
 * <p>Collects scenario files, routes each to its tool by the file's
 * {@code schema}, and runs each tool whose scenarios are present.
 * A file whose schema is not a Refinery schema goes to Alloy, so invalid
 * files are reported as before. When only one tool has scenarios, its output
 * and {@code --out} file are exactly those of that tool's own check command.
 * When both have scenarios, each tool's section is headed by its name and
 * {@code --out} writes one document (schema {@value #COMBINED_SCHEMA}) whose
 * {@code tools} list holds each tool's own check document unchanged.
 */
final class CheckAll {

    private final PrintStream out;
    private final PrintStream err;
    private final Map<String, String> env;
    private final Path workingDir;

    CheckAll(PrintStream out, PrintStream err) {
        this(out, err, System.getenv(), Path.of("").toAbsolutePath());
    }

    CheckAll(PrintStream out, PrintStream err, Map<String, String> env, Path workingDir) {
        this.out = out;
        this.err = err;
        this.env = env;
        this.workingDir = workingDir;
    }

    int run(List<String> args) {
        List<String> positional = new ArrayList<>();
        List<String> shared = new ArrayList<>();
        List<String> alloyOnly = new ArrayList<>();
        String outFile = null;
        for (int i = 0; i < args.size(); i++) {
            String a = args.get(i);
            switch (a) {
                case "--out" -> outFile = value(args, ++i, a);
                case "--instances" -> {
                    shared.add(a);
                    shared.add(value(args, ++i, a));
                }
                case "--alloy-jar" -> {
                    alloyOnly.add(a);
                    alloyOnly.add(value(args, ++i, a));
                }
                case "--offline" -> shared.add(a);
                default -> {
                    if (a.startsWith("--")) {
                        throw new UsageException("Unknown option: " + a);
                    }
                    positional.add(a);
                }
            }
        }
        AlloyCli alloy = new AlloyCli(out, err, env, workingDir);
        RefineryCli refinery = new RefineryCli(out, err, env, workingDir);
        List<Path> alloyFiles = new ArrayList<>();
        List<Path> refineryFiles = new ArrayList<>();
        if (positional.isEmpty()) {
            alloyFiles.addAll(alloy.scenarioFiles(List.of()));
            refineryFiles.addAll(refinery.scenarioFiles(List.of()));
        } else {
            for (Path f : expand(positional)) {
                (isRefinery(f) ? refineryFiles : alloyFiles).add(f);
            }
        }
        if (alloyFiles.isEmpty() && refineryFiles.isEmpty()) {
            throw new UsageException("No scenario files found" + (positional.isEmpty()
                ? " in src/*/models/alloy/scenarios or src/*/models/refinery/scenarios" : " in " + positional));
        }
        boolean both = !alloyFiles.isEmpty() && !refineryFiles.isEmpty();
        List<Map<String, Object>> documents = new ArrayList<>();
        Consumer<Map<String, Object>> sink = both && outFile != null ? documents::add : null;
        int status = ModelKit.EXIT_OK;
        if (!alloyFiles.isEmpty()) {
            if (both) {
                out.println("== Alloy ==");
            }
            List<String> opts = new ArrayList<>(shared);
            opts.addAll(alloyOnly);
            addOut(opts, both ? null : outFile);
            status = Math.max(status, alloy.checkFiles(alloyFiles, opts, sink));
        }
        if (!refineryFiles.isEmpty()) {
            if (both) {
                out.println();
                out.println("== Refinery ==");
            }
            List<String> opts = new ArrayList<>(shared);
            addOut(opts, both ? null : outFile);
            status = Math.max(status, refinery.check(refineryFiles, RefineryCli.Options.parse(opts, env), sink));
        }
        if (sink != null) {
            writeCombined(outFile, documents, status);
        }
        return status;
    }

    /** Schema of the combined document written when more than one tool ran. */
    static final String COMBINED_SCHEMA = "se-formal-model-check-1";

    private void writeCombined(String outFile, List<Map<String, Object>> documents, int status) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schema", COMBINED_SCHEMA);
        m.put("note", "Each entry is one tool's own check document, unchanged; outcomes are not translated "
            + "between tools.");
        m.put("exit_code", status);
        m.put("tools", documents);
        Path target = workingDir.resolve(outFile).normalize();
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.writeString(target, Json.write(m), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UsageException("Cannot write " + target + ": " + e.getMessage(), e);
        }
        Path abs = target.toAbsolutePath();
        out.println("results: " + (abs.startsWith(workingDir)
            ? workingDir.relativize(abs).toString().replace('\\', '/') : abs.toString()));
    }

    private static void addOut(List<String> opts, String outFile) {
        if (outFile != null) {
            opts.add("--out");
            opts.add(outFile);
        }
    }

    private List<Path> expand(List<String> paths) {
        List<Path> files = new ArrayList<>();
        for (String p : paths) {
            Path path = workingDir.resolve(p).normalize();
            if (!Files.exists(path)) {
                throw new UsageException("Path not found: " + p);
            }
            if (Files.isRegularFile(path)) {
                files.add(path);
                continue;
            }
            try (Stream<Path> walk = Files.walk(path)) {
                walk.filter(f -> Files.isRegularFile(f) && f.getFileName().toString().endsWith(".toml"))
                    .forEach(files::add);
            } catch (IOException e) {
                throw new UsageException("Cannot list " + path + ": " + e.getMessage(), e);
            }
        }
        return files.stream().distinct().sorted().toList();
    }

    private static boolean isRefinery(Path file) {
        try {
            TomlParseResult toml = Toml.parse(file);
            return RefineryScenario.SCHEMA.equals(toml.getString("schema"));
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String value(List<String> args, int i, String option) {
        if (i >= args.size()) {
            throw new UsageException(option + " needs a value");
        }
        return args.get(i);
    }
}
