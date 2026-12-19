package io.github.structuralexplainability.formalmodelkit.alloy;

import io.github.structuralexplainability.formalmodelkit.core.KitInfo;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the structured (JSON-ready) records of Alloy runs and checks.
 *
 * <p>Every record carries the kit, Java, and Alloy versions, the Alloy jar's
 * SHA-256, and the solver options, so that a result can be reproduced.
 */
public final class AlloyReport {

    /** Schema identifier of the results document written by {@code alloy run}. */
    public static final String RUN_SCHEMA = "se-formal-model-alloy-run-1";
    /** Schema identifier of the results document written by {@code alloy check}. */
    public static final String CHECK_SCHEMA = "se-formal-model-alloy-check-1";

    /** Reminder printed with every report, following the SE Alloy guide. */
    public static final String SCOPE_NOTE =
        "Outcomes hold for the model as written and within each command's scope. "
            + "no-counterexample and no-instance are not proofs; Lean remains authoritative.";

    private AlloyReport() {
    }

    /**
     * Returns the environment record: tool versions, jar hash, and solver options.
     *
     * @param alloy   the resolved Alloy jar
     * @param options solver options
     * @return the record
     */
    public static Map<String, Object> environment(AlloyDistribution.Resolved alloy, AlloyRunner.Options options) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kit", Map.of("name", "se-formal-model-kit-java", "version", KitInfo.kitVersion()));
        m.put("java", ordered("version", KitInfo.javaVersion(), "vendor", KitInfo.javaVendor()));
        m.put("alloy", ordered(
            "version", alloy.version(),
            "build", alloy.build(),
            "jar", alloy.jar().toString(),
            "sha256", alloy.sha256(),
            "source", alloy.source()));
        m.put("solver", ordered(
            "solver", options.solver(),
            "skolem_depth", options.skolemDepth(),
            "symmetry", options.symmetry(),
            "no_overflow", options.noOverflow()));
        m.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS).toString());
        return m;
    }

    /**
     * Returns the record of one command result.
     *
     * @param r the result
     * @return the record
     */
    public static Map<String, Object> command(AlloyCommandResult r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("index", r.index());
        m.put("label", r.label());
        m.put("kind", r.kind().id());
        m.put("command", r.command());
        m.put("scope_text", r.scopeText());
        AlloyCommandResult.Scope s = r.scope();
        List<Object> sigs = new ArrayList<>();
        for (AlloyCommandResult.SigScope sig : s.sigs()) {
            sigs.add(ordered("sig", sig.sig(), "exact", sig.exact(), "starting", sig.starting(),
                "ending", sig.ending()));
        }
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put("overall", s.overall());
        scope.put("bitwidth", s.bitwidth());
        scope.put("maxseq", s.maxseq());
        scope.put("min_steps", s.minSteps());
        scope.put("max_steps", s.maxSteps());
        scope.put("max_string", s.maxString());
        scope.put("sigs", sigs);
        scope.put("note", "-1 means not declared on the command; Alloy's default applies");
        m.put("scope", scope);
        AlloyCommandResult.Effective e = r.effective();
        m.put("effective", ordered("bitwidth", e.bitwidth(), "maxseq", e.maxseq(),
            "min_trace", e.minTrace(), "max_trace", e.maxTrace()));
        m.put("alloy_expect", r.expects());
        m.put("outcome", r.outcome().id());
        m.put("meaning", r.outcome().meaning());
        m.put("millis", r.millis());
        m.put("instance_file", r.instanceFile());
        return m;
    }

    /**
     * Returns the results document of {@code alloy run}.
     *
     * @param env     environment record
     * @param model   model path as given
     * @param results command results
     * @return the document
     */
    public static Map<String, Object> run(Map<String, Object> env, String model, List<AlloyCommandResult> results) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schema", RUN_SCHEMA);
        m.putAll(env);
        m.put("note", SCOPE_NOTE);
        m.put("model", model);
        m.put("commands", results.stream().map(AlloyReport::command).toList());
        return m;
    }

    /**
     * Returns the record of one scenario check.
     *
     * @param scenario the scenario
     * @param rows     the compared rows, or empty when the scenario could not run
     * @param error    load or execution error, or null
     * @return the record
     */
    public static Map<String, Object> scenario(AlloyScenario scenario, List<AlloyScenarioCheck.Row> rows,
        String error) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("file", scenario.path().toString());
        m.put("id", scenario.id());
        m.put("question", scenario.question());
        m.put("lean", scenario.lean());
        m.put("model", scenario.model().toString());
        m.put("limitations", scenario.limitations());
        m.put("error", error);
        List<Object> out = new ArrayList<>();
        for (AlloyScenarioCheck.Row row : rows) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("label", row.label());
            r.put("kind", row.kind().id());
            r.put("scope_text", row.scope());
            r.put("expected", row.expected() == null ? null : row.expected().id());
            r.put("observed", row.observed() == null ? null : command(row.observed()));
            r.put("status", switch (row.status()) {
                case OK -> "ok";
                case FAIL -> "fail";
                case UNCHECKED -> "unchecked";
            });
            r.put("reasons", row.reasons());
            out.add(r);
        }
        m.put("commands", out);
        return m;
    }

    /**
     * Returns the results document of {@code alloy check}.
     *
     * @param env       environment record
     * @param scenarios scenario records
     * @param invalid   scenario files that failed to load, with their errors
     * @param failures  number of failures
     * @return the document
     */
    public static Map<String, Object> check(Map<String, Object> env, List<Map<String, Object>> scenarios,
        List<Map<String, Object>> invalid, int failures) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schema", CHECK_SCHEMA);
        m.putAll(env);
        m.put("note", SCOPE_NOTE);
        m.put("scenarios", scenarios);
        m.put("invalid_scenarios", invalid);
        m.put("failures", failures);
        return m;
    }

    private static Map<String, Object> ordered(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }
}
