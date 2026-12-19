/**
 * Planned Refinery support.
 *
 * <p>Refinery (https://refinery.tools/) is a graph-solver-based partial modeling
 * tool. Support will follow the Alloy package's structure:
 * a distribution locator that fetches the latest release into the user cache,
 * a runner that records results in structured form, a scenario schema
 * ({@code se-refinery-scenario-1}) with expected outcomes in Refinery's own terms,
 * and a {@code refinery check} subcommand that prints a results table and exits 1
 * on any failure. Shared reporting conventions live in the {@code core} package.
 *
 * <p>Refinery's result meanings must be kept distinct from Alloy's and from Z3's.
 */
package io.github.structuralexplainability.formalmodelkit.refinery;
