package io.github.structuralexplainability.formalmodelkit.refinery.engine;

import io.github.structuralexplainability.formalmodelkit.refinery.RefineryEngine;

import org.eclipse.emf.common.util.URI;
import org.eclipse.xtext.serializer.ISerializer;

import tools.refinery.generator.ConsistencyCheckResult;
import tools.refinery.generator.GeneratorResult;
import tools.refinery.generator.ModelFacade;
import tools.refinery.generator.ModelGenerator;
import tools.refinery.generator.ModelSemantics;
import tools.refinery.generator.standalone.StandaloneRefinery;
import tools.refinery.language.model.problem.Problem;
import tools.refinery.store.reasoning.representation.PartialRelation;
import tools.refinery.store.tuple.Tuple;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.jar.JarFile;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Drives Refinery through its standalone Java API.
 *
 * <p>Propagation uses {@code ModelSemanticsFactory}; generation uses
 * {@code ModelGeneratorFactory} with {@code tryGenerateWithTimeout}.
 * Results are reported in Refinery's own terms. The factories' settings are
 * Refinery's defaults except for the seed, solution count, and time limit,
 * which the caller supplies and the kit records.
 */
public final class StandaloneRefineryEngine implements RefineryEngine {

    private static final Pattern ATOM = Pattern.compile("\\s*([^\\s(]+)\\s*\\((.*)\\)\\s*");

    /** Creates the engine. Refinery's injector is created on first use. */
    public StandaloneRefineryEngine() {
    }

    @Override
    public String refineryVersion() {
        // WHY: Refinery's jars record their version as the OSGi Bundle-Version,
        // not as Implementation-Version.
        try {
            var source = ModelGenerator.class.getProtectionDomain().getCodeSource();
            if (source == null) {
                return "unknown";
            }
            Path jar = Path.of(source.getLocation().toURI());
            try (JarFile jf = new JarFile(jar.toFile())) {
                var manifest = jf.getManifest();
                String v = manifest == null ? null : manifest.getMainAttributes().getValue("Bundle-Version");
                return v == null ? "unknown" : v;
            }
        } catch (IOException | URISyntaxException | RuntimeException e) {
            return "unknown";
        }
    }

    @Override
    public Propagation propagate(String text, Path path, List<String> atoms) throws InvalidProblemException {
        Problem problem = load(text, path);
        long start = System.nanoTime();
        try (ModelSemantics semantics = StandaloneRefinery.getSemanticsFactory().tryCreateSemantics(problem)) {
            boolean rejected = semantics.getInitializationResult().isPropagationRejected();
            ConsistencyCheckResult check = semantics.checkConsistency();
            List<String> inconsistencies = new ArrayList<>();
            if (!check.isConsistent()) {
                for (ConsistencyCheckResult.AnyError e : check.inconsistencies()) {
                    inconsistencies.add(describe(semantics, e));
                }
            }
            List<AtomValue> values = values(semantics, atoms);
            long millis = (System.nanoTime() - start) / 1_000_000;
            return new Propagation(rejected, check.isConsistent(), List.copyOf(inconsistencies), values, millis);
        } catch (RuntimeException e) {
            throw invalid(e);
        }
    }

    @Override
    public Generation generate(String text, Path path, long seed, int maxSolutions, long timeoutMillis,
        List<String> atoms, boolean serialize) throws InvalidProblemException {
        Problem problem = load(text, path);
        long start = System.nanoTime();
        ModelGenerator generator;
        try {
            generator = StandaloneRefinery.getGeneratorFactory().tryCreateGenerator(problem);
        } catch (RuntimeException e) {
            throw invalid(e);
        }
        try (generator) {
            if (generator.getInitializationResult().isRejected()) {
                long millis = (System.nanoTime() - start) / 1_000_000;
                return new Generation("INITIALIZATION_REJECTED", seed, maxSolutions, 0, timeoutMillis,
                    List.of(), List.of(), millis);
            }
            generator.setRandomSeed(seed);
            generator.setMaxNumberOfSolutions(maxSolutions);
            GeneratorResult result = generator.tryGenerateWithTimeout(timeoutMillis, TimeUnit.MILLISECONDS);
            long millis = (System.nanoTime() - start) / 1_000_000;
            int count = result == GeneratorResult.SUCCESS ? generator.getSolutionCount() : 0;
            List<AtomValue> values = List.of();
            List<String> solutions = new ArrayList<>();
            if (count > 0) {
                generator.loadSolution(0);
                values = values(generator, atoms);
                if (serialize) {
                    ISerializer serializer = StandaloneRefinery.getInstance(ISerializer.class);
                    for (int i = 0; i < count; i++) {
                        generator.loadSolution(i);
                        solutions.add(serializer.serialize(generator.serialize()));
                    }
                }
            }
            return new Generation(result.name(), seed, maxSolutions, count, timeoutMillis, values,
                List.copyOf(solutions), millis);
        }
    }

    private static Problem load(String text, Path path) throws InvalidProblemException {
        try {
            Path absolute = path.toAbsolutePath();
            URI uri = URI.createFileURI(absolute.toString());
            // WHY: Modules imported by the problem (`import name.`) are found on
            // Refinery's library path; add the problem's own directory to it.
            return StandaloneRefinery.getProblemLoader().extraPath(absolute.getParent()).loadString(text, uri);
        } catch (IOException e) {
            throw new InvalidProblemException("cannot read " + path + ": " + e.getMessage());
        } catch (RuntimeException e) {
            throw invalid(e);
        }
    }

    private static InvalidProblemException invalid(RuntimeException e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return new InvalidProblemException(message.strip());
    }

    private static List<AtomValue> values(ModelFacade facade, List<String> atoms) {
        List<AtomValue> out = new ArrayList<>();
        for (String atom : atoms) {
            out.add(value(facade, atom));
        }
        return List.copyOf(out);
    }

    private static AtomValue value(ModelFacade facade, String atom) {
        Matcher m = ATOM.matcher(atom);
        if (!m.matches()) {
            return new AtomValue(atom, null, "not an atom of the form relation(node, ...)");
        }
        String relationName = m.group(1);
        String args = m.group(2).trim();
        List<String> nodes = args.isEmpty() ? List.of() : List.of(args.split("\\s*,\\s*"));
        try {
            PartialRelation relation = facade.getProblemTrace().getPartialRelation(relationName);
            if (relation.arity() != nodes.size()) {
                return new AtomValue(atom, null,
                    relationName + " has arity " + relation.arity() + ", not " + nodes.size());
            }
            int[] ids = new int[nodes.size()];
            for (int i = 0; i < ids.length; i++) {
                ids[i] = facade.getProblemTrace().getNodeId(nodes.get(i));
            }
            Object value = facade.getPartialInterpretation(relation).get(Tuple.of(ids));
            return new AtomValue(atom, String.valueOf(value), null);
        } catch (RuntimeException e) {
            return new AtomValue(atom, null, e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private static String describe(ModelFacade facade, ConsistencyCheckResult.AnyError e) {
        Tuple t = e.tuple();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < t.getSize(); i++) {
            names.add(facade.getNodesMetadata().getSimpleName(t.get(i)));
        }
        return e.partialSymbol().name() + "(" + String.join(", ", names) + ")";
    }

    @Override
    public void close() {
        // The standalone injector is a process-wide singleton; nothing to release.
    }
}
