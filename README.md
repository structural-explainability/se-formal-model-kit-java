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
| [Refinery](https://refinery.tools/)  | Planned                                                                             |
| [Z3](https://github.com/Z3Prover/z3) | Out of scope: Z3 models keep their Python implementation inside theory repositories |

## Requirements

- Java 21 or later (any distribution; Temurin is used in development).
- Network access on first use, to fetch the latest Alloy release.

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
```

| Command                  | Purpose                                                                         |
| ------------------------ | ------------------------------------------------------------------------------- |
| `check [paths...]`       | Check scenarios for every supported tool (today: Alloy); exit 1 on any failure. |
| `alloy fetch`            | Fetch the latest Alloy release into the user cache, if not already cached.      |
| `alloy versions`         | Print the kit, Java, and Alloy versions and the solver options.                 |
| `alloy run <model.als>`  | Run every command in a model and print a results table.                         |
| `alloy check [paths...]` | Check scenario files against expected outcomes; exit 1 on any failure.          |

`check` and `alloy check` with no paths read every `.toml` file under
`src/*/models/alloy/scenarios/` relative to the current directory.
Paths may be scenario files or directories.
Theory repositories normally run `check`, which will also cover
Refinery scenarios once Refinery is supported.

| Option               | Meaning                                                        |
| -------------------- | -------------------------------------------------------------- |
| `--out <file.json>`  | Write structured results as JSON.                              |
| `--instances <dir>`  | Write each instance or counterexample found as Alloy XML.      |
| `--alloy-jar <path>` | Use a specific Alloy jar instead of the cached latest release. |
| `--offline`          | Do not contact GitHub; use the newest cached release.          |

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

### Tool Versions and the Cache

Each run checks GitHub for the latest Alloy release and uses it,
downloading it once into the cache.
No tool jar is stored in any repository.

| Variable               | Meaning                                                                                        |
| ---------------------- | ---------------------------------------------------------------------------------------------- |
| `SE_FORMAL_MODEL_KIT_CACHE`   | Cache directory. Default: `$XDG_CACHE_HOME/se-formal-model-kit` if set, else `~/.cache/se-formal-model-kit`. |
| `SE_FORMAL_MODEL_KIT_OFFLINE` | When `1` or `true`, behave as `--offline`.                                                     |

When GitHub cannot be reached, the kit warns and uses the newest cached release.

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

## Theory Repository Layout

```text
src/<package>/models/alloy/
  README.md                 interpretation of signatures and relations
  <model>.als               Alloy models
  scenarios/<scenario>.toml expected outcomes, one file per scenario
```

In continuous integration, the check runs as its own step,
separate from the Python test suite:

```yaml
- uses: actions/setup-java@v5
  with:
    distribution: temurin
    java-version: "25" # any Java 21 or later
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

```shell
./gradlew checkExamples
```

### Source Layout

| Package             | Contents                                                                  |
| ------------------- | ------------------------------------------------------------------------- |
| `formalmodelkit`          | Command-line entry point.                                                 |
| `formalmodelkit.core`     | Tool-independent infrastructure: versions, hashing, JSON, tables, errors. |
| `formalmodelkit.alloy`    | Alloy fetch, runner, scenario schema, checker, and reports.               |
| `formalmodelkit.refinery` | Reserved for Refinery support.                                            |

The Alloy runner loads the cached Alloy jar into its own class loader
and calls the Alloy API by reflection,
so the kit has no compile-time dependency on Alloy
and the release resolved at run time is the one that runs.

### Adding Refinery

Refinery support follows the Alloy package's structure:
a distribution locator, a runner with structured results,
a scenario schema (`se-refinery-scenario-1`) with outcomes in Refinery's own terms,
and a `refinery check` subcommand.
Shared reporting conventions live in `formalmodelkit.core`.

## License

[MIT](./LICENSE)
