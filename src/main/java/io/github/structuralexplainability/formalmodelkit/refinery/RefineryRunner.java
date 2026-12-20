package io.github.structuralexplainability.formalmodelkit.refinery;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/** Runs Refinery tasks through a {@link RefineryEngine} and records their results. */
public final class RefineryRunner {

    private final RefineryEngine engine;

    /**
     * Creates a runner.
     *
     * @param engine the engine
     */
    public RefineryRunner(RefineryEngine engine) {
        this.engine = engine;
    }

    /**
     * Runs one task against a problem file.
     *
     * @param problem      the problem file
     * @param base         the problem file's text
     * @param task         the task
     * @param instancesDir directory for generated models, or null to skip writing them
     * @return the result
     */
    public RefineryTaskResult run(Path problem, String base, RefineryScenario.Task task, Path instancesDir) {
        String text = task.compose(base);
        String problemSha = sha256(base);
        String composedSha = sha256(text);
        List<String> atoms = List.copyOf(task.values().keySet());
        long start = System.nanoTime();
        try {
            if (task.kind() == RefineryTaskKind.PROPAGATE) {
                RefineryEngine.Propagation p = engine.propagate(text, problem, atoms);
                return new RefineryTaskResult(task.label(), task.kind(), task.statements(), problemSha, composedSha,
                    RefineryOutcome.of(p), null, p.values(), p.inconsistencies(), 0, 0, 0, 0, p.millis(), List.of());
            }
            RefineryEngine.Generation g = engine.generate(text, problem, task.seed(), task.solutions(),
                task.timeoutSeconds() * 1000, atoms, instancesDir != null);
            List<String> files = writeSolutions(problem, task.label(), g.solutions(), instancesDir);
            return new RefineryTaskResult(task.label(), task.kind(), task.statements(), problemSha, composedSha,
                RefineryOutcome.of(g), null, g.values(), List.of(), g.seed(), g.maxSolutions(), g.solutionCount(),
                g.timeoutMillis(), g.millis(), files);
        } catch (RefineryEngine.InvalidProblemException e) {
            long millis = (System.nanoTime() - start) / 1_000_000;
            return new RefineryTaskResult(task.label(), task.kind(), task.statements(), problemSha, composedSha,
                null, e.getMessage(), List.of(), List.of(), task.seed(), task.solutions(), 0,
                task.timeoutSeconds() * 1000, millis, List.of());
        }
    }

    private static List<String> writeSolutions(Path problem, String label, List<String> solutions, Path dir) {
        if (dir == null || solutions.isEmpty()) {
            return List.of();
        }
        String stem = problem.getFileName().toString().replaceFirst("\\.problem$", "");
        String safe = label.replaceAll("[^A-Za-z0-9_.-]", "_");
        List<String> files = new ArrayList<>();
        try {
            Files.createDirectories(dir);
            for (int i = 0; i < solutions.size(); i++) {
                Path out = dir.resolve(String.format("%s-%s-%02d.problem", stem, safe, i));
                Files.writeString(out, solutions.get(i), StandardCharsets.UTF_8);
                files.add(out.toString());
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Cannot write generated model to " + dir, e);
        }
        return List.copyOf(files);
    }

    /**
     * Returns the SHA-256 of text encoded as UTF-8.
     *
     * @param text the text
     * @return lowercase hex digest
     */
    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
