package io.github.structuralexplainability.formalmodelkit.refinery;

import io.github.structuralexplainability.formalmodelkit.core.KitInfo;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the structured (JSON-ready) records of Refinery runs and checks.
 *
 * <p>Every record carries the kit, Java, and Refinery versions, the SHA-256 of
 * the Refinery library set and of the engine, and for each task the SHA-256 of
 * the problem file and of the composed text Refinery loaded, the seed,
 * solution count, and time limit, so that a result can be reproduced.
 */
public final class RefineryReport {

    /** Schema identifier of the results document written by {@code refinery run}. */
    public static final String RUN_SCHEMA = "se-formal-model-refinery-run-1";
    /** Schema identifier of the results document written by {@code refinery check}. */
    public static final String CHECK_SCHEMA = "se-formal-model-refinery-check-1";

    /** Reminder printed with every report. */
    public static final String SCOPE_NOTE =
        "Outcomes hold for the problem as written and within its scopes. Propagation is sound but may leave "
            + "decided values unknown; unsatisfiable is bounded by the scopes and timeout decides nothing. "
            + "None of these is a proof; Lean remains authoritative.";

    private RefineryReport() {
    }

    /**
     * Returns the environment record.
     *
     * @param refinery the resolved Refinery
     * @param engine   the loaded engine
     * @return the record
     */
    public static Map<String, Object> environment(RefineryDistribution.Resolved refinery, RefineryEngine engine) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kit", Map.of("name", "se-formal-model-kit-java", "version", KitInfo.kitVersion()));
        m.put("java", ordered("version", KitInfo.javaVersion(), "vendor", KitInfo.javaVendor()));
        RefineryDistribution.BuildRecord b = refinery.build();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("version", b.refineryVersion());
        r.put("engine_reports", engine.refineryVersion());
        r.put("required_java", b.requiredJava());
        r.put("platform", refinery.platform());
        r.put("libraries", refinery.libraries().size());
        r.put("library_set_sha256", b.manifestSha256());
        r.put("engine_sha256", refinery.engineSha256());
        r.put("source", refinery.source());
        r.put("latest_release", refinery.latestRelease());
        m.put("refinery", r);
        m.put("generator", ordered(
            "api", "StandaloneRefinery with default factory settings",
            "default_seed", RefineryScenario.DEFAULT_SEED,
            "default_solutions", RefineryScenario.DEFAULT_SOLUTIONS,
            "default_timeout_seconds", RefineryScenario.DEFAULT_TIMEOUT_SECONDS));
        m.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS).toString());
        return m;
    }

    /**
     * Returns the record of one task result.
     *
     * @param r the result
     * @return the record
     */
    public static Map<String, Object> task(RefineryTaskResult r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", r.label());
        m.put("kind", r.kind().id());
        m.put("statements", r.statements());
        m.put("problem_sha256", r.problemSha256());
        m.put("composed_sha256", r.composedSha256());
        m.put("outcome", r.outcome() == null ? null : r.outcome().id());
        m.put("meaning", r.outcome() == null ? null : r.outcome().meaning());
        m.put("error", r.error());
        List<Object> values = new ArrayList<>();
        for (RefineryEngine.AtomValue v : r.values()) {
            values.add(ordered("atom", v.atom(), "value", v.value(), "error", v.error()));
        }
        m.put("values", values);
        if (r.kind() == RefineryTaskKind.PROPAGATE) {
            m.put("inconsistencies", r.inconsistencies());
        } else {
            m.put("seed", r.seed());
            m.put("max_solutions", r.maxSolutions());
            m.put("solution_count", r.solutionCount());
            m.put("timeout_millis", r.timeoutMillis());
            m.put("instance_files", r.instanceFiles());
        }
        m.put("millis", r.millis());
        return m;
    }

    /**
     * Returns the results document of {@code refinery run}.
     *
     * @param env     environment record
     * @param problem problem path as given
     * @param results task results
     * @return the document
     */
    public static Map<String, Object> run(Map<String, Object> env, String problem, List<RefineryTaskResult> results) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schema", RUN_SCHEMA);
        m.putAll(env);
        m.put("note", SCOPE_NOTE);
        m.put("problem", problem);
        m.put("tasks", results.stream().map(RefineryReport::task).toList());
        return m;
    }

    /**
     * Returns the record of one scenario check.
     *
     * @param scenario the scenario
     * @param rows     the compared rows, or empty when the scenario could not run
     * @param error    load error, or null
     * @return the record
     */
    public static Map<String, Object> scenario(RefineryScenario scenario, List<RefineryScenarioCheck.Row> rows,
        String error) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("file", scenario.path().toString());
        m.put("id", scenario.id());
        m.put("question", scenario.question());
        m.put("lean", scenario.lean());
        m.put("problem", scenario.problem().toString());
        m.put("limitations", scenario.limitations());
        m.put("error", error);
        List<Object> out = new ArrayList<>();
        for (RefineryScenarioCheck.Row row : rows) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("label", row.task().label());
            r.put("kind", row.task().kind().id());
            r.put("requires", row.task().requires());
            r.put("expected", row.task().expected().id());
            r.put("expected_values", row.task().values());
            r.put("expected_solution_count", row.task().solutionCount());
            r.put("note", row.task().note());
            r.put("observed", task(row.observed()));
            r.put("status", row.status() == RefineryScenarioCheck.Status.OK ? "ok" : "fail");
            r.put("reasons", row.reasons());
            out.add(r);
        }
        m.put("tasks", out);
        return m;
    }

    /**
     * Returns the results document of {@code refinery check}.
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
