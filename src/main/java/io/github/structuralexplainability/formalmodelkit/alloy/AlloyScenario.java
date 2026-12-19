package io.github.structuralexplainability.formalmodelkit.alloy;

import io.github.structuralexplainability.formalmodelkit.core.ScenarioException;

import org.tomlj.Toml;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * An Alloy scenario file (schema {@code se-alloy-scenario-1}).
 *
 * <p>A scenario names one Alloy model and records, for each command checked,
 * the expected outcome in Alloy's own terms. It also records the research
 * question, the Lean declarations it corresponds to, and its limitations,
 * following the reproducibility conventions of the Structural Explainability
 * Alloy guide.
 *
 * @param path        the scenario file
 * @param id          scenario identifier
 * @param question    research question
 * @param lean        Lean declaration names the scenario corresponds to
 * @param model       path to the {@code .als} model, resolved against the scenario file
 * @param limitations interpretation limits of the scenario
 * @param commands    expected outcomes, one per checked command
 */
public record AlloyScenario(
    Path path,
    String id,
    String question,
    List<String> lean,
    Path model,
    String limitations,
    List<Expectation> commands) {

    /** Schema identifier for Alloy scenario files. */
    public static final String SCHEMA = "se-alloy-scenario-1";

    private static final Set<String> TOP_KEYS =
        Set.of("schema", "id", "question", "lean", "model", "limitations", "command");
    private static final Set<String> COMMAND_KEYS = Set.of("label", "kind", "scope", "expected", "note");

    /**
     * The expected outcome of one command.
     *
     * @param label    the command label in the model
     * @param kind     run or check; must match the model
     * @param scope    expected scope text such as {@code for 4}, or null to accept the model's scope
     * @param expected the expected outcome
     * @param note     optional explanation
     */
    public record Expectation(String label, AlloyCommandKind kind, String scope, AlloyOutcome expected, String note) {
    }

    /**
     * Loads and validates a scenario file.
     *
     * @param path the scenario file
     * @return the scenario
     * @throws ScenarioException if the file is not a valid scenario
     */
    public static AlloyScenario load(Path path) throws ScenarioException {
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
        String modelText = requireString(path, toml, "model", "");
        Path model = path.toAbsolutePath().getParent().resolve(modelText).normalize();
        if (!Files.isRegularFile(model)) {
            throw new ScenarioException(path, "model not found: " + modelText + " (resolved to " + model + ")");
        }
        List<String> lean = stringList(path, toml, "lean");
        String limitations = requireString(path, toml, "limitations", "");

        TomlArray commandArray = toml.getArray("command");
        if (commandArray == null || commandArray.isEmpty()) {
            throw new ScenarioException(path, "at least one [[command]] table is required");
        }
        List<Expectation> commands = new ArrayList<>();
        for (int i = 0; i < commandArray.size(); i++) {
            String where = "command[" + i + "].";
            if (!(commandArray.get(i) instanceof TomlTable t)) {
                throw new ScenarioException(path, "command entries must be tables ([[command]])");
            }
            unknownKeys(path, t, COMMAND_KEYS, where);
            String label = requireString(path, t, "label", where);
            String kindText = requireString(path, t, "kind", where);
            AlloyCommandKind kind = AlloyCommandKind.fromId(kindText).orElseThrow(() ->
                new ScenarioException(path, where + "kind must be \"run\" or \"check\", found " + quote(kindText)));
            String expectedText = requireString(path, t, "expected", where);
            AlloyOutcome expected = AlloyOutcome.fromId(expectedText).orElseThrow(() ->
                new ScenarioException(path, where + "expected must be one of " + allowed(kind)
                    + ", found " + quote(expectedText)));
            if (expected.kind() != kind) {
                throw new ScenarioException(path, where + "expected outcome " + quote(expectedText)
                    + " does not apply to a " + kind + " command; use one of " + allowed(kind));
            }
            commands.add(new Expectation(label, kind, optionalString(path, t, "scope", where), expected,
                optionalString(path, t, "note", where)));
        }
        Set<String> seen = new java.util.HashSet<>();
        for (Expectation e : commands) {
            if (!seen.add(e.label())) {
                throw new ScenarioException(path, "command label " + quote(e.label()) + " appears more than once");
            }
        }
        return new AlloyScenario(path, id, question, lean, model, limitations, List.copyOf(commands));
    }

    private static String allowed(AlloyCommandKind kind) {
        return java.util.Arrays.stream(AlloyOutcome.values())
            .filter(o -> o.kind() == kind)
            .map(o -> "\"" + o.id() + "\"")
            .collect(Collectors.joining(" or "));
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

    private static List<String> stringList(Path path, TomlTable t, String key) throws ScenarioException {
        if (!t.contains(key)) {
            throw new ScenarioException(path, "missing required array " + key + " (use [] when none apply)");
        }
        TomlArray a = t.getArray(key);
        if (a == null) {
            throw new ScenarioException(path, key + " must be an array of strings");
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.size(); i++) {
            if (!(a.get(i) instanceof String s)) {
                throw new ScenarioException(path, key + " must be an array of strings");
            }
            out.add(s);
        }
        return List.copyOf(out);
    }

    private static String quote(String s) {
        return s == null ? "nothing" : "\"" + s + "\"";
    }
}
