package io.github.structuralexplainability.formalmodelkit.alloy;

import java.util.List;

/**
 * The observed result of one Alloy command.
 *
 * @param index        zero-based position of the command in the model
 * @param label        the command label (Alloy names anonymous commands, for example {@code run$1})
 * @param kind         run or check
 * @param command      the command as Alloy prints it, including its scope
 * @param scope        the scope declared on the command
 * @param effective    the bounds the solver actually used
 * @param expects      Alloy's own {@code expect} value: -1 when absent, otherwise 0 or 1
 * @param outcome      the outcome in Alloy's terms
 * @param millis       solving time in milliseconds
 * @param instanceFile path of the written instance or counterexample XML, or null
 */
public record AlloyCommandResult(
    int index,
    String label,
    AlloyCommandKind kind,
    String command,
    Scope scope,
    Effective effective,
    int expects,
    AlloyOutcome outcome,
    long millis,
    String instanceFile) {

    /**
     * The scope as declared on the command. A value of -1 means not declared,
     * so Alloy's default applies.
     *
     * @param overall   overall scope ({@code for N})
     * @param bitwidth  integer bitwidth
     * @param maxseq    maximum sequence length
     * @param minSteps  minimum trace length for temporal models
     * @param maxSteps  maximum trace length for temporal models
     * @param maxString maximum number of string atoms
     * @param sigs      per-signature scopes
     */
    public record Scope(
        int overall, int bitwidth, int maxseq, int minSteps, int maxSteps, int maxString,
        List<SigScope> sigs) {
    }

    /**
     * A per-signature scope.
     *
     * @param sig      signature label
     * @param exact    whether the scope is exact
     * @param starting starting scope
     * @param ending   ending scope (equal to starting unless growing)
     */
    public record SigScope(String sig, boolean exact, int starting, int ending) {
    }

    /**
     * Bounds the solver used, as reported by the solution.
     *
     * @param bitwidth integer bitwidth
     * @param maxseq   maximum sequence length
     * @param minTrace minimum trace length
     * @param maxTrace maximum trace length
     */
    public record Effective(int bitwidth, int maxseq, int minTrace, int maxTrace) {
    }

    /**
     * Returns the scope part of the command text, for example {@code for 4 but exactly 3 Node}.
     *
     * @return the scope text, or an empty string when the command declares no scope
     */
    public String scopeText() {
        int at = command.indexOf(" for ");
        String scope = at < 0 ? "" : command.substring(at + 1).trim();
        // The expect clause is an expectation, not part of the scope.
        return scope.replaceFirst("\\s*\\bexpect\\s+-?\\d+\\s*$", "").trim();
    }
}
