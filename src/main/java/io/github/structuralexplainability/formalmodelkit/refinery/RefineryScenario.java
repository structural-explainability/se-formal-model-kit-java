package io.github.structuralexplainability.formalmodelkit.refinery;

import io.github.structuralexplainability.formalmodelkit.core.ScenarioException;

import org.tomlj.Toml;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A Refinery scenario file (schema {@code se-refinery-scenario-1}).
 *
 * <p>A scenario names one Refinery problem and lists tasks. Each task appends
 * optional statements to the problem (assertions, scopes), runs propagation or
 * generation, and records the expected outcome in Refinery's own terms,
 * optionally with expected truth values of ground atoms. A task may name
 * another task it requires: its judgment is interpreted only when that task
 * observed a consistent model.
 *
 * @param path        the scenario file
 * @param id          scenario identifier
 * @param question    research question
 * @param lean        Lean declaration names the scenario corresponds to
 * @param problem     path to the {@code .problem} file, resolved against the scenario file
 * @param limitations interpretation limits of the scenario
 * @param tasks       the tasks, in order
 */
public record RefineryScenario(
    Path path,
    String id,
    String question,
    List<String> lean,
    Path problem,
    String limitations,
    List<Task> tasks) {

    /** Schema identifier for Refinery scenario files. */
    public static final String SCHEMA = "se-refinery-scenario-1";

    /** Default random seed for generation. */
    public static final long DEFAULT_SEED = 1;
    /** Default number of solutions to search for. */
    public static final int DEFAULT_SOLUTIONS = 1;
    /** Default generation time limit in seconds. */
    public static final long DEFAULT_TIMEOUT_SECONDS = 60;

    private static final Set<String> TOP_KEYS =
        Set.of("schema", "id", "question", "lean", "problem", "limitations", "task");
    private static final Set<String> TASK_KEYS = Set.of("label", "kind", "statements", "requires", "expected",
        "values", "seed", "solutions", "solution_count", "timeout_seconds", "note");
    private static final Set<String> GENERATE_ONLY = Set.of("seed", "solutions", "solution_count", "timeout_seconds");
    private static final Set<String> TRUTH_VALUES = Set.of("true", "false", "unknown", "error");

    /**
     * One task.
     *
     * @param label          task label, unique in the scenario
     * @param kind           propagate or generate
     * @param statements     Refinery statements appended to the problem for this task
     * @param requires       label of a task that must observe a consistent model first, or null
     * @param expected       the expected outcome
     * @param values         expected truth values of ground atoms, in file order
     * @param seed           random seed (generate)
     * @param solutions      maximum number of distinct solutions to search for (generate)
     * @param solutionCount  expected number of distinct solutions found, or null when not checked (generate)
     * @param timeoutSeconds time limit in seconds (generate)
     * @param note           optional explanation
     */
    public record Task(
        String label,
        RefineryTaskKind kind,
        List<String> statements,
        String requires,
        RefineryOutcome expected,
        Map<String, String> values,
        long seed,
        int solutions,
        Integer solutionCount,
        long timeoutSeconds,
        String note) {

        /**
         * Returns the problem text for this task: the base text and the appended statements.
         *
         * @param base the problem file's text
         * @return the composed text
         */
        public String compose(String base) {
            if (statements.isEmpty()) {
                return base;
            }
            StringBuilder sb = new StringBuilder(base);
            if (!base.endsWith("\n")) {
                sb.append('\n');
            }
            sb.append("\n% statements added by task ").append(label).append('\n');
            for (String s : statements) {
                sb.append(s).append('\n');
            }
            return sb.toString();
        }
    }

    /**
     * Loads and validates a scenario file.
     *
     * @param path the scenario file
     * @return the scenario
     * @throws ScenarioException if the file is not a valid scenario
     */
    public static RefineryScenario load(Path path) throws ScenarioException {
        TomlParseResult toml;
        try {
            toml = Toml.parse(path);
        } catch (IOException e) {
            throw new ScenarioException(path, "cannot read: " + e.getMessage());
        }
        if (toml.hasErrors()) {
            String errors = toml.errors().stream().map(Object::toString).collect(Collectors.joining("; "));
            throw new ScenarioException(path, "invalid TOML: " + errors);
        }
        String schema = toml.getString("schema");
        if (!SCHEMA.equals(schema)) {
            throw new ScenarioException(path, "schema must be \"" + SCHEMA + "\", found " + quote(schema));
        }
        unknownKeys(path, toml, TOP_KEYS, "");
        String id = requireString(path, toml, "id", "");
        String question = requireString(path, toml, "question", "");
        String problemText = requireString(path, toml, "problem", "");
        Path problem = path.toAbsolutePath().getParent().resolve(problemText).normalize();
        if (!Files.isRegularFile(problem)) {
            throw new ScenarioException(path, "problem not found: " + problemText + " (resolved to " + problem + ")");
        }
        List<String> lean = stringList(path, toml, "lean", "", true);
        String limitations = requireString(path, toml, "limitations", "");

        TomlArray taskArray = toml.getArray("task");
        if (taskArray == null || taskArray.isEmpty()) {
            throw new ScenarioException(path, "at least one [[task]] table is required");
        }
        List<Task> tasks = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < taskArray.size(); i++) {
            String where = "task[" + i + "].";
            if (!(taskArray.get(i) instanceof TomlTable t)) {
                throw new ScenarioException(path, "task entries must be tables ([[task]])");
            }
            unknownKeys(path, t, TASK_KEYS, where);
            String label = requireString(path, t, "label", where);
            if (!seen.add(label)) {
                throw new ScenarioException(path, "task label " + quote(label) + " appears more than once");
            }
            String kindText = requireString(path, t, "kind", where);
            RefineryTaskKind kind = RefineryTaskKind.fromId(kindText).orElseThrow(() ->
                new ScenarioException(path, where + "kind must be \"propagate\" or \"generate\", found "
                    + quote(kindText)));
            String expectedText = requireString(path, t, "expected", where);
            RefineryOutcome expected = RefineryOutcome.fromId(expectedText).orElseThrow(() ->
                new ScenarioException(path, where + "expected must be one of " + allowed(kind)
                    + ", found " + quote(expectedText)));
            if (expected.kind() != kind) {
                throw new ScenarioException(path, where + "expected outcome " + quote(expectedText)
                    + " does not apply to a " + kind + " task; use one of " + allowed(kind));
            }
            if (kind == RefineryTaskKind.PROPAGATE) {
                for (String key : GENERATE_ONLY) {
                    if (t.contains(key)) {
                        throw new ScenarioException(path, where + key + " applies only to generate tasks");
                    }
                }
            }
            String requires = optionalString(path, t, "requires", where);
            if (requires != null && !seen.contains(requires)) {
                throw new ScenarioException(path, where + "requires " + quote(requires)
                    + ", which is not an earlier task in this scenario");
            }
            if (requires != null && requires.equals(label)) {
                throw new ScenarioException(path, where + "a task cannot require itself");
            }
            if (kind == RefineryTaskKind.GENERATE && t.contains("values") && expected != RefineryOutcome.SUCCESS) {
                throw new ScenarioException(path, where + "values can be checked only in a generated model; "
                    + "a generate task with values must expect \"success\"");
            }
            long seed = optionalLong(path, t, "seed", where, DEFAULT_SEED, Long.MIN_VALUE);
            long solutions = optionalLong(path, t, "solutions", where, DEFAULT_SOLUTIONS, 1);
            long timeout = optionalLong(path, t, "timeout_seconds", where, DEFAULT_TIMEOUT_SECONDS, 1);
            if (solutions > Integer.MAX_VALUE) {
                throw new ScenarioException(path, where + "solutions is too large");
            }
            Integer solutionCount = null;
            if (t.contains("solution_count")) {
                long c = optionalLong(path, t, "solution_count", where, 0, 0);
                if (c > solutions) {
                    throw new ScenarioException(path, where + "solution_count " + c
                        + " exceeds solutions " + solutions + "; ask for more solutions than are expected");
                }
                if (expected != RefineryOutcome.SUCCESS && c != 0) {
                    throw new ScenarioException(path, where + "solution_count above 0 needs expected \"success\"");
                }
                solutionCount = (int) c;
            }
            tasks.add(new Task(label, kind, stringList(path, t, "statements", where, false), requires, expected,
                values(path, t, where), seed, (int) solutions, solutionCount, timeout,
                optionalString(path, t, "note", where)));
        }
        return new RefineryScenario(path, id, question, lean, problem, limitations, List.copyOf(tasks));
    }

    private static Map<String, String> values(Path path, TomlTable t, String where) throws ScenarioException {
        if (!t.contains("values")) {
            return Map.of();
        }
        TomlTable table = t.getTable("values");
        if (table == null) {
            throw new ScenarioException(path, where + "values must be a table of atom = truth value");
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String atom : table.keySet()) {
            Object v = table.get(List.of(atom));
            if (!(v instanceof String s) || !TRUTH_VALUES.contains(s)) {
                throw new ScenarioException(path, where + "values." + quote(atom)
                    + " must be \"true\", \"false\", \"unknown\", or \"error\"");
            }
            out.put(atom, s);
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    private static String allowed(RefineryTaskKind kind) {
        return java.util.Arrays.stream(RefineryOutcome.values())
            .filter(o -> o.kind() == kind)
            .map(o -> "\"" + o.id() + "\"")
            .collect(Collectors.joining(", "));
    }

    private static void unknownKeys(Path path, TomlTable table, Set<String> known, String where)
        throws ScenarioException {
        for (String key : table.keySet()) {
            if (!known.contains(key)) {
                throw new ScenarioException(path, "unknown key " + where + key);
            }
        }
    }

    private static String requireString(Path path, TomlTable t, String key, String where) throws ScenarioException {
        String v = optionalString(path, t, key, where);
        if (v == null || v.isBlank()) {
            throw new ScenarioException(path, "missing required string " + where + key);
        }
        return v;
    }

    private static String optionalString(Path path, TomlTable t, String key, String where) throws ScenarioException {
        if (!t.contains(key)) {
            return null;
        }
        if (!t.isString(key)) {
            throw new ScenarioException(path, where + key + " must be a string");
        }
        return t.getString(key);
    }

    private static long optionalLong(Path path, TomlTable t, String key, String where, long absent, long min)
        throws ScenarioException {
        if (!t.contains(key)) {
            return absent;
        }
        if (!t.isLong(key)) {
            throw new ScenarioException(path, where + key + " must be an integer");
        }
        long v = t.getLong(key);
        if (v < min) {
            throw new ScenarioException(path, where + key + " must be at least " + min);
        }
        return v;
    }

    private static List<String> stringList(Path path, TomlTable t, String key, String where, boolean required)
        throws ScenarioException {
        if (!t.contains(key)) {
            if (required) {
                throw new ScenarioException(path, "missing required array " + where + key + " (use [] when none apply)");
            }
            return List.of();
        }
        TomlArray a = t.getArray(key);
        if (a == null) {
            throw new ScenarioException(path, where + key + " must be an array of strings");
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.size(); i++) {
            if (!(a.get(i) instanceof String s)) {
                throw new ScenarioException(path, where + key + " must be an array of strings");
            }
            out.add(s);
        }
        return List.copyOf(out);
    }

    private static String quote(String s) {
        return s == null ? "nothing" : "\"" + s + "\"";
    }
}
