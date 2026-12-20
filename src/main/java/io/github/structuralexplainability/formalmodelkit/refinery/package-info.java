/**
 * Refinery support.
 *
 * <p>Refinery (https://refinery.tools/) is a graph-solver-based partial modeling
 * tool with four-valued logic. This package follows the Alloy package's
 * structure: a distribution locator ({@link
 * io.github.structuralexplainability.formalmodelkit.refinery.RefineryDistribution})
 * that fetches the recorded Refinery libraries into the user cache, a runner
 * that records results in structured form, a scenario schema
 * ({@code se-refinery-scenario-1}) with expected outcomes in Refinery's own
 * terms, and a {@code refinery check} subcommand that prints a results table
 * and exits 1 on any failure.
 *
 * <p>No class in this package touches the Refinery API. That is done only by the
 * engine in the {@code refineryEngine} source set, loaded at run time behind
 * {@link io.github.structuralexplainability.formalmodelkit.refinery.RefineryEngine}.
 *
 * <p>Refinery's result meanings are kept distinct from Alloy's and from Z3's.
 */
package io.github.structuralexplainability.formalmodelkit.refinery;
