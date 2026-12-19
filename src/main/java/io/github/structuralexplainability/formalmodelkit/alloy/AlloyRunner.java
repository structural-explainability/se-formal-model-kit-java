package io.github.structuralexplainability.formalmodelkit.alloy;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Runs the commands of an Alloy model with a given Alloy distribution jar.
 *
 * <p>The jar is loaded into its own class loader and driven through the
 * Alloy API ({@code CompUtil}, {@code TranslateAlloyToKodkod}, {@code A4Solution})
 * by reflection. The kit therefore has no compile-time dependency on Alloy,
 * and the release resolved at run time is the release that runs.
 *
 * <p>Solver options are Alloy's defaults and are recorded with the results.
 */
public final class AlloyRunner implements AutoCloseable {

    /**
     * Solver options in effect, recorded for reproducibility.
     *
     * @param solver      SAT solver identifier
     * @param skolemDepth skolemization depth
     * @param symmetry    symmetry-breaking budget
     * @param noOverflow  whether integer overflow is prevented
     */
    public record Options(String solver, int skolemDepth, int symmetry, boolean noOverflow) {
    }

    /** Raised when a model cannot be parsed or a command cannot be executed. */
    public static final class AlloyModelException extends Exception {
        private static final long serialVersionUID = 1L;

        AlloyModelException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final String LOG_LEVEL = "org.slf4j.simpleLogger.defaultLogLevel";

    private final URLClassLoader loader;
    private final Object reporter;
    private final Method parse;
    private final Method execute;
    private final Class<?> optionsClass;

    /**
     * Loads Alloy from a distribution jar.
     *
     * @param alloyJar path to {@code org.alloytools.alloy.dist.jar}
     */
    public AlloyRunner(Path alloyJar) {
        // WHY: Alloy's bundled SLF4J simple logger prints Kodkod progress at INFO,
        // mixing it into result tables. Keep warnings only unless the user set a level.
        if (System.getProperty(LOG_LEVEL) == null) {
            System.setProperty(LOG_LEVEL, "warn");
        }
        try {
            URL url = alloyJar.toUri().toURL();
            this.loader = new URLClassLoader("alloy", new URL[] {url}, ClassLoader.getPlatformClassLoader());
            Class<?> reporterClass = load("edu.mit.csail.sdg.alloy4.A4Reporter");
            this.reporter = reporterClass.getField("NOP").get(null);
            Class<?> compUtil = load("edu.mit.csail.sdg.parser.CompUtil");
            this.parse = compUtil.getMethod("parseEverything_fromFile", reporterClass, java.util.Map.class, String.class);
            Class<?> command = load("edu.mit.csail.sdg.ast.Command");
            this.optionsClass = load("edu.mit.csail.sdg.translator.A4Options");
            Class<?> translator = load("edu.mit.csail.sdg.translator.TranslateAlloyToKodkod");
            this.execute = translator.getMethod("execute_command", reporterClass, Iterable.class, command, optionsClass);
        } catch (ReflectiveOperationException | IOException e) {
            throw new IllegalStateException(
                "The Alloy jar " + alloyJar + " does not offer the expected Alloy API: " + e, e);
        }
    }

    private Class<?> load(String name) throws ClassNotFoundException {
        return Class.forName(name, true, loader);
    }

    /**
     * Returns the solver options that runs use.
     *
     * @return the options
     */
    public Options options() {
        try {
            return describe(newOptions());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private Object newOptions() throws ReflectiveOperationException {
        return optionsClass.getConstructor().newInstance();
    }

    private Options describe(Object opts) {
        Object solver = get(opts, "solver");
        String solverId = String.valueOf(solver);
        if (solver != null) {
            try {
                solverId = String.valueOf(solver.getClass().getMethod("id").invoke(solver));
            } catch (ReflectiveOperationException ignored) {
                // Older releases describe the solver by toString only.
            }
        }
        return new Options(solverId, intField(opts, "skolemDepth", -1), intField(opts, "symmetry", -1),
            Boolean.TRUE.equals(get(opts, "noOverflow")));
    }

    /**
     * Parses a model and runs every command in order.
     *
     * @param model        path to the {@code .als} file
     * @param instancesDir directory for instance XML files, or null to skip writing them
     * @return one result per command
     * @throws AlloyModelException if the model does not parse or a command fails to execute
     */
    public List<AlloyCommandResult> runAll(Path model, Path instancesDir) throws AlloyModelException {
        Object module;
        try {
            module = parse.invoke(null, reporter, new HashMap<String, String>(), model.toAbsolutePath().toString());
        } catch (InvocationTargetException e) {
            throw new AlloyModelException("Alloy could not parse " + model + ": " + e.getCause(), e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        List<?> commands = (List<?>) call(module, "getAllCommands");
        Object sigs = call(module, "getAllReachableSigs");
        Object funcs = call(module, "getAllFunc");
        List<AlloyCommandResult> results = new ArrayList<>();
        for (int i = 0; i < commands.size(); i++) {
            results.add(runOne(model, i, commands.get(i), sigs, funcs, instancesDir));
        }
        return results;
    }

    private AlloyCommandResult runOne(Path model, int index, Object command, Object sigs, Object funcs,
        Path instancesDir)
        throws AlloyModelException {
        String label = (String) get(command, "label");
        boolean check = (Boolean) get(command, "check");
        AlloyCommandKind kind = check ? AlloyCommandKind.CHECK : AlloyCommandKind.RUN;
        Object solution;
        long start = System.nanoTime();
        try {
            Object opts = newOptions();
            optionsClass.getField("originalFilename").set(opts, model.toAbsolutePath().toString());
            solution = execute.invoke(null, reporter, sigs, command, opts);
        } catch (InvocationTargetException e) {
            throw new AlloyModelException("Alloy could not execute command " + label + ": " + e.getCause(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        long millis = (System.nanoTime() - start) / 1_000_000;
        boolean satisfiable = (Boolean) call(solution, "satisfiable");
        String instanceFile = null;
        if (satisfiable && instancesDir != null) {
            instanceFile = writeInstance(solution, funcs, model, index, label, instancesDir);
        }
        return new AlloyCommandResult(
            index, label, kind, String.valueOf(command), scope(command),
            new AlloyCommandResult.Effective(
                (Integer) call(solution, "getBitwidth"), (Integer) call(solution, "getMaxSeq"),
                optionalInt(solution, "getMinTrace"), optionalInt(solution, "getMaxTrace")),
            intField(command, "expects", -1),
            AlloyOutcome.of(kind, satisfiable), millis, instanceFile);
    }

    private String writeInstance(Object solution, Object funcs, Path model, int index, String label, Path dir)
        throws AlloyModelException {
        String stem = model.getFileName().toString().replaceFirst("\\.als$", "");
        String safe = label.replaceAll("[^A-Za-z0-9_.-]", "_");
        Path out = dir.resolve(String.format("%s-%02d-%s.xml", stem, index, safe));
        try {
            Files.createDirectories(dir);
            // WHY: writeXML(String) fails in Alloy 6.2.0 (null extra Skolem list);
            // passing the model's functions also records them in the instance.
            solution.getClass().getMethod("writeXML", String.class, Iterable.class)
                .invoke(solution, out.toString(), funcs);
        } catch (InvocationTargetException e) {
            throw new AlloyModelException("Alloy could not write " + out + ": " + e.getCause(), e.getCause());
        } catch (ReflectiveOperationException | IOException e) {
            throw new AlloyModelException("Could not write " + out + ": " + e, e);
        }
        return out.toString();
    }

    private AlloyCommandResult.Scope scope(Object command) {
        List<AlloyCommandResult.SigScope> sigs = new ArrayList<>();
        Object scopes = get(command, "scope");
        if (scopes instanceof Iterable<?> it) {
            for (Object s : it) {
                Object sig = get(s, "sig");
                String sigLabel = String.valueOf(get(sig, "label")).replaceFirst("^this/", "");
                sigs.add(new AlloyCommandResult.SigScope(sigLabel, (Boolean) get(s, "isExact"),
                    intField(s, "startingScope", -1), intField(s, "endingScope", -1)));
            }
        }
        return new AlloyCommandResult.Scope(
            intField(command, "overall", -1), intField(command, "bitwidth", -1), intField(command, "maxseq", -1),
            intField(command, "minprefix", -1), intField(command, "maxprefix", -1),
            intField(command, "maxstring", -1), List.copyOf(sigs));
    }

    private static Object get(Object target, String field) {
        try {
            Field f = target.getClass().getField(field);
            return f.get(target);
        } catch (NoSuchFieldException e) {
            return null;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int intField(Object target, String field, int absent) {
        Object v = get(target, field);
        return v instanceof Integer i ? i : absent;
    }

    private static Object call(Object target, String method) {
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Alloy API call " + method + " failed: " + e, e);
        }
    }

    private static int optionalInt(Object target, String method) {
        try {
            return (Integer) target.getClass().getMethod(method).invoke(target);
        } catch (ReflectiveOperationException e) {
            return -1;
        }
    }

    @Override
    public void close() throws IOException {
        loader.close();
    }
}
