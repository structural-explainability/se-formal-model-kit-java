package io.github.structuralexplainability.formalmodelkit;

import io.github.structuralexplainability.formalmodelkit.alloy.AlloyCli;
import io.github.structuralexplainability.formalmodelkit.core.KitInfo;
import io.github.structuralexplainability.formalmodelkit.core.UsageException;

import java.io.PrintStream;
import java.util.Arrays;
import java.util.List;

/**
 * Command-line entry point for se-formal-model-kit-java.
 *
 * <p>Commands are grouped by formal modeling tool. Each tool keeps its own
 * semantics and result vocabulary; the kit standardizes only the scientific
 * metadata and reporting conventions around them.
 *
 * <p>Exit codes: 0 when every check passes, 1 when any check fails,
 * 2 for usage or configuration errors.
 */
public final class ModelKit {

    /** Exit code when every check passes. */
    public static final int EXIT_OK = 0;
    /** Exit code when any check fails. */
    public static final int EXIT_FAILURE = 1;
    /** Exit code for usage or configuration errors. */
    public static final int EXIT_USAGE = 2;

    private ModelKit() {
    }

    /**
     * Runs the command line and exits with its exit code.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        System.exit(run(Arrays.asList(args), System.out, System.err));
    }

    /**
     * Runs the command line without exiting the JVM.
     *
     * @param args command-line arguments
     * @param out  standard output
     * @param err  standard error
     * @return the exit code
     */
    public static int run(List<String> args, PrintStream out, PrintStream err) {
        if (args.isEmpty() || isHelp(args.get(0))) {
            out.print(usage());
            return args.isEmpty() ? EXIT_USAGE : EXIT_OK;
        }
        String tool = args.get(0);
        List<String> rest = args.subList(1, args.size());
        try {
            return switch (tool) {
                // Checks every supported tool; Alloy is the only one today.
                // When Refinery is added, run each tool whose scenarios are present
                // and combine the exit codes.
                case "check" -> new AlloyCli(out, err).run(prepend("check", rest));
                case "alloy" -> new AlloyCli(out, err).run(rest);
                case "refinery" -> {
                    err.println("Refinery support is planned and not yet implemented.");
                    yield EXIT_USAGE;
                }
                case "version", "--version" -> {
                    out.println(KitInfo.describe());
                    yield EXIT_OK;
                }
                default -> throw new UsageException("Unknown tool: " + tool);
            };
        } catch (UsageException e) {
            err.println("error: " + e.getMessage());
            err.println("Run `se-formal-model-kit-java --help` for usage.");
            return EXIT_USAGE;
        }
    }

    private static List<String> prepend(String first, List<String> rest) {
        List<String> all = new java.util.ArrayList<>(rest.size() + 1);
        all.add(first);
        all.addAll(rest);
        return all;
    }

    static boolean isHelp(String arg) {
        return arg.equals("-h") || arg.equals("--help") || arg.equals("help");
    }

    static String usage() {
        return """
            se-formal-model-kit-java: shared formal model infrastructure for Structural Explainability.

            Usage:
              se-formal-model-kit-java check [paths...] [options]        Check scenarios for every supported tool (today: Alloy).
              se-formal-model-kit-java alloy fetch                      Fetch the latest Alloy release into the user cache.
              se-formal-model-kit-java alloy versions                    Print the kit, Java, and Alloy versions.
              se-formal-model-kit-java alloy run <model.als> [options]   Run every command in a model and report results.
              se-formal-model-kit-java alloy check [paths...] [options]  Check scenario files against expected outcomes.
              se-formal-model-kit-java version                           Print the kit version.

            Options (alloy):
              --out <file.json>      Write structured results as JSON.
              --instances <dir>      Write each instance or counterexample found as Alloy XML.
              --alloy-jar <path>     Use this Alloy jar instead of the cached latest release.
              --offline              Do not contact GitHub; use the newest cached Alloy release.

            check paths may be scenario files or directories; the default is
            src/*/models/alloy/scenarios relative to the current directory.
            `check` accepts the alloy options.

            Environment:
              SE_FORMAL_MODEL_KIT_CACHE     Cache directory (default: ~/.cache/se-formal-model-kit).
              SE_FORMAL_MODEL_KIT_OFFLINE   When set to 1 or true, behave as --offline.

            Exit codes: 0 all checks pass, 1 any check fails, 2 usage or configuration error.
            """;
    }
}
