/**
 * Alloy support: fetching the Alloy Analyzer, running model commands,
 * and checking scenario files against expected outcomes.
 *
 * <p>Outcomes use Alloy's own vocabulary ({@code instance-found},
 * {@code no-instance}, {@code counterexample-found}, {@code no-counterexample})
 * and always carry the scope they were obtained in.
 */
package io.github.structuralexplainability.formalmodelkit.alloy;
