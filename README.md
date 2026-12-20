# SE Formal Model Kit (Java)

[![Repo](https://img.shields.io/badge/repo-GitHub-black?logo=github)](https://github.com/structural-explainability/se-formal-model-kit-java)
[![License](https://img.shields.io/badge/license-MIT-yellow.svg)](./LICENSE)

[![CI](https://github.com/structural-explainability/se-formal-model-kit-java/actions/workflows/ci-java.yml/badge.svg?branch=main)](https://github.com/structural-explainability/se-formal-model-kit-java/actions/workflows/ci-java.yml)
[![Release](https://github.com/structural-explainability/se-formal-model-kit-java/actions/workflows/release-jar.yml/badge.svg)](https://github.com/structural-explainability/se-formal-model-kit-java/actions/workflows/release-jar.yml)

> Shared infrastructure for executing and evaluating formal models
> in Structural Explainability research repositories.

## Overview

Structural Explainability (SE) theory repositories keep formal models
beside their Lean theories.
This kit provides the shared machinery for running those models
and checking their results against recorded expectations.

The kit owns:

- fetching the latest release of each supported modeling tool into a user cache,
- running models and recording results in structured form,
- checking scenario files against expected outcomes,
- the scientific metadata and reporting conventions shared across tools.

Each theory repository owns its models, scenarios, assumptions,
and expected results, under `src/<package>/models/<tool>/`.
Runner and fetch code does not belong in a theory repository.

Each tool keeps its own semantics.
An Alloy outcome such as "no counterexample within scope 4"
is reported in Alloy's terms and is not translated into another tool's status.

| Tool                                 | Status                                                                              |
| ------------------------------------ | ----------------------------------------------------------------------------------- |
| [Alloy](https://alloytools.org/)     | Supported                                                                           |
| [Refinery](https://refinery.tools/)  | Supported (Java 25 or later)                                                        |
| [Z3](https://github.com/Z3Prover/z3) | Out of scope: Z3 models keep their Python implementation inside theory repositories |

## Requirements

- Java 21 or later for Alloy; Java 25 or later for Refinery
  (Refinery 0.3.0's own requirement). Any distribution; Temurin is used in development.
- Network access on first use, to fetch the latest Alloy release
  and the Refinery libraries (about 40 to 60 MB) into the user cache.

## Usage

The kit is distributed as a single jar attached to each GitHub release.

```shell
curl -fsSL -o se-formal-model-kit-java.jar https://github.com/structural-explainability/se-formal-model-kit-java/releases/latest/download/se-formal-model-kit-java.jar

java -jar se-formal-model-kit-java.jar check

java -jar se-formal-model-kit-java.jar alloy fetch
java -jar se-formal-model-kit-java.jar alloy versions
java -jar se-formal-model-kit-java.jar alloy run path/to/model.als --out results/run.json
java -jar se-formal-model-kit-java.jar alloy check
java -jar se-formal-model-kit-java.jar alloy check src/se_theory_persistence/models/alloy/scenarios --out results/check.json

java -jar se-formal-model-kit-java.jar refinery fetch
java -jar se-formal-model-kit-java.jar refinery run path/to/problem.problem --solutions 3 --instances results/models
java -jar se-formal-model-kit-java.jar refinery check
```

| Command                       | Purpose                                                                            |
| ----------------------------- | ---------------------------------------------------------------------------------- |
| `check [paths...]`            | Check scenarios for every supported tool (Alloy, Refinery); exit 1 on any failure. |
| `alloy fetch`                 | Fetch the latest Alloy release into the user cache, if not already cached.         |
| `alloy versions`              | Print the kit, Java, and Alloy versions and the solver options.                    |
| `alloy run <model.als>`       | Run every command in a model and print a results table.                            |
| `alloy check [paths...]`      | Check Alloy scenario files against expected outcomes; exit 1 on any failure.       |
| `refinery fetch`              | Fetch the Refinery libraries the kit was built against into the user cache.        |
| `refinery versions`           | Print the kit, Java, and Refinery versions and the library-set and engine SHA-256. |
| `refinery run <file.problem>` | Propagate, then generate once, and print a results table.                          |
| `refinery check [paths...]`   | Check Refinery scenario files against expected outcomes; exit 1 on any failure.    |

`check` with no paths reads every `.toml` file under
`src/*/models/alloy/scenarios/` and `src/*/models/refinery/scenarios/`
relative to the current directory, and sends each file to the tool its `schema` names.
`alloy check` and `refinery check` with no paths read only their own directory.
Paths may be scenario files or directories.
Theory repositories normally run `check`.
When only one tool has scenarios, `check` prints exactly that tool's report.
When both do, each report is headed by the tool's name and
`--out <file>` writes one document (schema `se-formal-model-check-1`)
whose `tools` list holds each tool's own check document unchanged,
so an existing `check --out results/alloy` CI step needs no change.

| Option               | Applies to     | Meaning                                                         |
| -------------------- | -------------- | --------------------------------------------------------------- |
| `--out <file.json>`  | all            | Write structured results as JSON.                               |
| `--instances <dir>`  | all            | Write each instance found: Alloy XML, or Refinery problem text. |
| `--offline`          | all            | Do not contact GitHub or Maven Central; use the cache.          |
| `--alloy-jar <path>` | Alloy, `check` | Use a specific Alloy jar instead of the cached latest release.  |
| `--seed <n>`         | `refinery run` | Random seed for generation (default 1).                         |
| `--solutions <n>`    | `refinery run` | Number of distinct models to search for (default 1).            |
| `--timeout <s>`      | `refinery run` | Generation time limit in seconds (default 60).                  |
| `--atom <atom>`      | `refinery run` | Report this ground atom's truth value, for example `E(a, b)`.   |

| Exit code | Meaning                                                                      |
| --------- | ---------------------------------------------------------------------------- |
| 0         | Every check passed.                                                          |
| 1         | At least one check failed, a scenario was invalid, or a model did not parse. |
| 2         | Usage or configuration error.                                                |

### Reproducibility Record

Every run prints, and every JSON result records:

- the kit version,
- the Java version and vendor,
- the Alloy version and build, the jar path, its SHA-256, and how it was obtained,
- the solver and its options (solver, skolem depth, symmetry, overflow handling),
- for each command: its text, declared scope, the bounds the solver used,
  the outcome, and the solving time.

For Refinery, every run and JSON result records instead:

- the Refinery version the kit was built against, the version the engine reports,
  and the latest Refinery release on Maven Central,
- the SHA-256 of the recorded library set and of the engine, the platform,
  and how the libraries were obtained,
- for each task: the SHA-256 of the problem file and of the composed text Refinery loaded,
  the statements added, the seed, solution count, and time limit,
  the outcome, any error values, the requested truth values, and the elapsed time.

### Tool Versions and the Cache

Each run checks GitHub for the latest Alloy release and uses it,
downloading it once into the cache.
No tool jar is stored in any repository.

| Variable                      | Meaning                                                                                                      |
| ----------------------------- | ------------------------------------------------------------------------------------------------------------ |
| `SE_FORMAL_MODEL_KIT_CACHE`   | Cache directory. Default: `$XDG_CACHE_HOME/se-formal-model-kit` if set, else `~/.cache/se-formal-model-kit`. |
| `SE_FORMAL_MODEL_KIT_OFFLINE` | When `1` or `true`, behave as `--offline`.                                                                   |

When GitHub cannot be reached, the kit warns and uses the newest cached release.

Refinery is published as Maven libraries, not as one tool jar,
so the kit handles it differently (FMK-D-0008).
When the kit is built, it records the resolved Refinery libraries
(coordinates and SHA-256 of each file).
On first use it fetches exactly those files from Maven Central into
`<cache>/refinery/<version>/lib/`, verifying each one,
and loads them with the kit's Refinery engine in their own class loader.
Only the current platform's native OR-Tools library is fetched.
The Refinery version is the latest stable release when the kit was built;
each online run reports a newer release if Maven Central has one.

## Alloy Scenarios

A scenario file names one Alloy model and records the expected outcome
of each command checked, in Alloy's own terms.
Scenario files use the schema `se-alloy-scenario-1`.

```toml
schema = "se-alloy-scenario-1"
id = "shared-identifier"
question = "Does sharing an identifier establish that two component occurrences are the same entity?"
lean = []
model = "../shared_identifier.als"
limitations = "no-counterexample holds only within scope 4; it is not a proof."

[[command]]
label = "SameImpliesSharedId"
kind = "check"
scope = "for 4"
expected = "no-counterexample"
note = "Optional explanation."
```

| Key                | Required     | Meaning                                                                                                             |
| ------------------ | ------------ | ------------------------------------------------------------------------------------------------------------------- |
| `schema`           | yes          | Always `se-alloy-scenario-1`.                                                                                       |
| `id`               | yes          | Scenario identifier.                                                                                                |
| `question`         | yes          | The research question.                                                                                              |
| `lean`             | yes          | Lean declaration names the scenario corresponds to; `[]` when none apply.                                           |
| `model`            | yes          | Path to the `.als` model, relative to the scenario file.                                                            |
| `limitations`      | yes          | Interpretation limits, including the scopes checked.                                                                |
| `[[command]]`      | at least one | One table per command checked.                                                                                      |
| `command.label`    | yes          | The command's label in the model.                                                                                   |
| `command.kind`     | yes          | `run` or `check`; must match the model.                                                                             |
| `command.scope`    | no           | Expected scope text, such as `for 4 but exactly 3 Node`. When given, a change to the model's scope fails the check. |
| `command.expected` | yes          | The expected outcome (below).                                                                                       |
| `command.note`     | no           | Explanation.                                                                                                        |

Unknown keys are rejected.
Commands in the model that no scenario lists are shown as unchecked and do not fail.
If a command carries Alloy's own `expect 0` or `expect 1`
and the solver disagrees with it, the check fails.

### Outcomes

| Kind    | Outcome                | Meaning                                                            |
| ------- | ---------------------- | ------------------------------------------------------------------ |
| `run`   | `instance-found`       | An instance exists within the stated scope.                        |
| `run`   | `no-instance`          | No instance within the stated scope; a larger scope may admit one. |
| `check` | `counterexample-found` | The assertion fails in the model within the stated scope.          |
| `check` | `no-counterexample`    | No counterexample within the stated scope; this is not a proof.    |

### Interpretation

Following the SE Alloy guide:

- Outcomes hold for the model as written and within each command's scope.
  Always state the scope with the result.
- `no-counterexample` and `no-instance` are bounded results, not theorems.
- Lean source remains authoritative for SE formal theory.
  Agreement between an Alloy model and a Lean theory on finite scopes
  is evidence, not proof.
- A counterexample calls for investigating both the assertion and its encoding.

## Refinery Scenarios

A Refinery scenario names one problem file (`.problem`) and lists tasks.
Each task may append statements to the problem (assertions or scopes),
then either runs **propagation** on the partial model or runs Refinery's **generator**,
and records the expected outcome in Refinery's own terms.
A propagate task, or a generate task that expects `success`,
may also record expected truth values of ground atoms.
Scenario files use the schema `se-refinery-scenario-1`.

```toml
schema = "se-refinery-scenario-1"
id = "shared-identifier-partial"
question = "Given the recorded identifiers, is sameness of two occurrences that share an identifier decided?"
lean = []
problem = "../shared_identifier.problem"
limitations = "The carrier is closed, so results concern completions of this partial model only."

[[task]]
label = "partial-model"
kind = "propagate"
expected = "consistent"

[task.values]
"sameAs(c1, c2)" = "unknown"

[[task]]
label = "different-ids-same"
kind = "generate"
requires = "partial-model"
statements = ["sameAs(c1, c3)."]
expected = "unsatisfiable"
```

| Key                    | Required     | Meaning                                                                                      |
| ---------------------- | ------------ | -------------------------------------------------------------------------------------------- |
| `schema`               | yes          | Always `se-refinery-scenario-1`.                                                             |
| `id`                   | yes          | Scenario identifier.                                                                         |
| `question`             | yes          | The research question.                                                                       |
| `lean`                 | yes          | Lean declaration names the scenario corresponds to; `[]` when none apply.                    |
| `problem`              | yes          | Path to the `.problem` file, relative to the scenario file.                                  |
| `limitations`          | yes          | Interpretation limits, including scopes and whether the carrier is closed.                   |
| `[[task]]`             | at least one | One table per task, run in order.                                                            |
| `task.label`           | yes          | Task label, unique in the scenario.                                                          |
| `task.kind`            | yes          | `propagate` or `generate`.                                                                   |
| `task.statements`      | no           | Refinery statements appended to the problem for this task only.                              |
| `task.requires`        | no           | An earlier task that must observe a consistent model (`consistent` or `success`).            |
| `task.expected`        | yes          | The expected outcome (below).                                                                |
| `task.values`          | no           | Table of ground atom to expected truth value: `true`, `false`, `unknown`, or `error`.        |
| `task.seed`            | no           | Random seed for generation (default 1).                                                      |
| `task.solutions`       | no           | Number of distinct models to search for (default 1); the number found is recorded.           |
| `task.solution_count`  | no           | Expected number of distinct models found; set `solutions` higher to show the search ran out. |
| `task.timeout_seconds` | no           | Generation time limit (default 60).                                                          |
| `task.note`            | no           | Explanation.                                                                                 |

Unknown keys are rejected. `seed`, `solutions`, `solution_count`, and `timeout_seconds`
apply only to generate tasks.
A problem may import a shared module (`import commitments.`);
the kit adds the problem's own directory to Refinery's library path,
so `commitments.refinery` (declaring `module commitments.`) beside it is found.
A task whose `requires` task did not observe a consistent model fails
even when its own outcome matches:
judgments such as "required" or "forbidden" presuppose consistency
and are not interpreted without it.

### Refinery Outcomes

| Kind        | Outcome                   | Meaning                                                                            |
| ----------- | ------------------------- | ---------------------------------------------------------------------------------- |
| `propagate` | `consistent`              | Propagation derived no error value. A consistent completion may still not exist.   |
| `propagate` | `inconsistent`            | Propagation derived an error value; no consistent model refines the partial model. |
| `propagate` | `propagation-rejected`    | Refinery rejected the partial model during propagation.                            |
| `generate`  | `success`                 | A consistent model refining the partial model exists within its scopes.            |
| `generate`  | `unsatisfiable`           | The generator reported no consistent model within the scopes. Not a proof.         |
| `generate`  | `timeout`                 | No model within the time limit. This says nothing about whether one exists.        |
| `generate`  | `initialization-rejected` | The initial partial model was rejected before search.                              |

Truth values are Refinery's four values:
`true` and `false` are known facts, `unknown` is not yet decided,
and `error` is a contradiction (both true and false).

### Refinery Interpretation

- Propagation is sound but need not be complete.
  A value that propagation leaves `unknown` may still be decided in every completion;
  generation with the atom asserted each way is what tests that.
- `unsatisfiable` is bounded by the problem's scopes.
  With a closed carrier (`!exists(C::new)` for every class) it concerns that carrier only.
- `timeout` is never evidence for or against a model.
- Distinct solutions are distinct under Refinery's own state equivalence;
  the count is a record of what the generator found, not a proof that no others exist.
- Lean source remains authoritative. Agreement on finite carriers is evidence, not proof.

## Theory Repository Layout

```text
src/<package>/models/alloy/
  README.md                 interpretation of signatures and relations
  <model>.als               Alloy models
  scenarios/<scenario>.toml expected outcomes, one file per scenario
src/<package>/models/refinery/
  README.md                 interpretation of classes, relations, and partial models
  <module>.refinery         shared Refinery modules, imported by problems
  <problem>.problem         Refinery problems
  scenarios/<scenario>.toml expected outcomes, one file per scenario
```

In continuous integration, the check runs as its own step,
separate from the Python test suite:

```yaml
- uses: actions/setup-java@v5
  with:
    distribution: temurin
    java-version: "25" # Java 21 or later for Alloy; 25 or later for Refinery
- name: Check formal model scenarios
  run: |
    curl -fsSL -o se-formal-model-kit-java.jar https://github.com/structural-explainability/se-formal-model-kit-java/releases/latest/download/se-formal-model-kit-java.jar
    java -jar se-formal-model-kit-java.jar check
```

## Example

[examples/alloy/](examples/alloy/) holds one small model,
[shared_identifier.als](examples/alloy/shared_identifier.als),
and its scenario,
[scenarios/shared_identifier.toml](examples/alloy/scenarios/shared_identifier.toml).
[examples/refinery/](examples/refinery/) asks the same question of a partial model,
[shared_identifier.problem](examples/refinery/shared_identifier.problem),
in [scenarios/shared_identifier.toml](examples/refinery/scenarios/shared_identifier.toml).

```shell
./gradlew checkExamples
```

### Source Layout

| Package or source set          | Contents                                                                     |
| ------------------------------ | ---------------------------------------------------------------------------- |
| `formalmodelkit`               | Command-line entry point and the tool-independent `check`.                   |
| `formalmodelkit.core`          | Tool-independent infrastructure: versions, hashing, JSON, tables, errors.    |
| `formalmodelkit.alloy`         | Alloy fetch, runner, scenario schema, checker, and reports.                  |
| `formalmodelkit.refinery`      | Refinery fetch, engine boundary, scenario schema, checker, and reports.      |
| `src/refineryEngine` (Java 25) | `formalmodelkit.refinery.engine`: the only code that calls the Refinery API. |

The Alloy runner loads the cached Alloy jar into its own class loader
and calls the Alloy API by reflection,
so the kit has no compile-time dependency on Alloy
and the release resolved at run time is the one that runs.

The Refinery engine is compiled against Refinery in its own source set
and packed into the kit jar as a nested jar.
At run time it is loaded, with the cached Refinery libraries,
in its own class loader behind the `RefineryEngine` interface,
whose methods take and return only JDK types (FMK-D-0008).

## Annotations

[.annotations/annotations.md](.annotations/annotations.md)

## Changelog

[CHANGELOG.md](CHANGELOG.md)

## Citation

[CITATION.cff](CITATION.cff)

## License

[MIT](./LICENSE)

## Manifest

[SE_MANIFEST.toml](SE_MANIFEST.toml)
