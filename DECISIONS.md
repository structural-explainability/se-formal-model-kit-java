# DECISIONS

<!-- markdownlint-disable MD024 -->

Architectural decisions for `se-formal-model-kit-java`.

This document records current load-bearing decisions, rationale, and consequences.

---

## FMK-D-0001: The kit owns shared formal model infrastructure

### Date recorded

2026-12-18

### Decision

`se-formal-model-kit-java` owns shared infrastructure for executing and evaluating formal models.
`se-theory-reference-kit` owns theory reference infrastructure.
Theory repositories keep their models, scenarios, assumptions, and expected results
under `src/<package>/models/<tool>/` and contain no runner or fetch code.

### Rationale

Many theory repositories need the same machinery.
Building it once avoids divergent copies.

### Consequences

The kit is built shared from the start.
Formal model support is the repository's lasting responsibility.
The repository name states its implementation ecosystem (see FMK-D-0007).

---

## FMK-D-0002: Alloy first, Refinery planned, Z3 out of scope

### Date recorded

2026-12-18

### Decision

Initial support is Alloy. Refinery support is planned.
Z3 keeps its existing Python implementation inside theory repositories.

### Consequences

A `refinery` package and command name are reserved.

---

## FMK-D-0003: Shared reporting conventions, tool-specific semantics

### Date recorded

2026-12-18

### Decision

Scientific metadata and reporting conventions are standardized across tools:
tool and runtime versions, artifact hashes, solver options, scopes or bounds,
question, Lean names, expected and observed outcomes, and limitations.
Each tool's result vocabulary is kept as that tool defines it.

### Rationale

An Alloy "no counterexample within scope N" is not a Z3 status,
and translating between them would misstate what was established.

### Consequences

Alloy outcomes are `instance-found`, `no-instance`, `counterexample-found`,
and `no-counterexample`, always reported with scope.
Scenario files reject outcomes that do not belong to the command's kind.

---

## FMK-D-0004: Distribution, build, and test entry

### Date recorded

2026-12-18

### Decision

- Distribution: a single jar attached to GitHub releases, run with `java -jar`.
- Build: Gradle (wrapper), Java 21 LTS baseline (`--release 21`).
- Test entry: theory repositories run `alloy check` as its own CI step,
  separate from their Python test suites.

### Consequences

Consumers need only a Java 21 or later runtime.
A missing Java runtime fails the CI step rather than skipping silently.

---

## FMK-D-0005: Latest tool versions, recorded on every run

### Date recorded

2026-12-18

### Decision

Tools and libraries use their latest stable release without version pins.
The versions in effect are recorded in every run's output.
Tool jars are fetched into a user cache, never into a repository.

### Consequences

Each run checks GitHub for the latest Alloy release.
Offline runs use the newest cached release and say so.
The Gradle wrapper necessarily names one Gradle version; it is updated with
`./gradlew wrapper --gradle-version latest`.

---

## FMK-D-0006: Alloy is driven through its API by reflection

### Date recorded

2026-12-18

### Decision

The runner loads the cached Alloy jar into its own class loader and calls
the Alloy API (`CompUtil`, `TranslateAlloyToKodkod`, `A4Solution`) by reflection.

### Rationale

This gives exact structured results (command kind, declared scope, effective
bounds, satisfiability) without parsing text output, and without a compile-time
dependency that would fix the Alloy version at build time.

### Consequences

A future Alloy release that changes these API members fails loudly with
a message naming the missing member.

---

## FMK-D-0007: Implementation identity is separate from scientific record identity

### Date recorded

2026-12-19

### Decision

Names that identify an implementation state its language.
Names that identify scientific records and shared conventions do not.

| Element | Name |
| ------- | ---- |
| Java repository | `se-formal-model-kit-java` |
| Future Python repository | `se-formal-model-kit-py` |
| Java artifact | `se-formal-model-kit-java.jar` |
| Java package | `io.github.structuralexplainability.formalmodelkit` |
| Run results schema | `se-formal-model-alloy-run-1` |
| Check results schema | `se-formal-model-alloy-check-1` |
| Shared tool cache | `~/.cache/se-formal-model-kit` |
| Cache override | `SE_FORMAL_MODEL_KIT_CACHE` |
| Offline mode | `SE_FORMAL_MODEL_KIT_OFFLINE` |

This revises the 2026-12-18 decision to keep the language out of the repository name.

### Rationale

"Model" alone is too broad within Structural Explainability,
which also uses simulation, optimization, data, and conceptual models.
Java and Python tools evolve separately and draw on different contributors,
and a suffix tells a reader which toolchain a repository needs.
The two kits would share conventions, not code,
so results from either kit should read alike and both may share one tool cache.

### Consequences

- Shared conventions are documented in this repository until a Python kit exists.
  No separate conventions repository is created in advance.
- A future Python kit would hold reusable execution infrastructure only.
  Theory-specific Z3 encodings remain in their theory repositories (FMK-D-0002).

---

## FMK-D-0008: Refinery is fetched as a recorded library set and run by an isolated engine

### Date recorded

2026-12-20 (proposed; awaiting maintainer review)

### Decision

- The kit's Refinery engine is the only code that calls the Refinery API.
  It lives in its own source set, compiled for the Java release Refinery requires
  (Java 25 for Refinery 0.3.0), and is packed into the kit jar as a nested jar.
- When the kit is built, the resolved Refinery library set is recorded
  (Maven coordinates and SHA-256 of each file).
  At run time the kit fetches exactly that set from Maven Central into the
  shared user cache, verifies every file, and loads the engine and libraries
  in their own class loader.
- Native OR-Tools libraries are tagged by platform; only the current platform's is fetched.
- Refinery commands check the Java version first and fail with exit code 2 on an older Java.
  Alloy commands keep the Java 21 baseline (FMK-D-0004).
- Each run records the Refinery version, the library-set and engine SHA-256,
  and the latest Refinery release on Maven Central.

### Rationale

- Refinery publishes no standalone tool jar, only Maven libraries
  and desktop installers, so the Alloy approach of fetching one release jar does not apply.
- Bundling the libraries would grow the kit jar from under 1 MB to about 145 MB,
  mostly native OR-Tools libraries for five platforms.
- Refinery 0.3.0 requires Java 25. Raising the whole kit to Java 25 would drop
  Java 21 users of the Alloy support for no Alloy reason.

### Consequences

- FMK-D-0005 (latest version on every run) holds in a weaker form for Refinery:
  the version is the latest stable release when the kit is built, not when it runs.
  A newer release on Maven Central is reported on every online run;
  using it needs a kit rebuilt against it.
- Theory-repository CI already uses Java 25, so the Refinery step needs no change there.
- The first Refinery run downloads about 40 to 60 MB into the cache.
- Before loading the engine, the kit sets the system property
  `guice_bytecode_gen_option=DISABLED` unless the user has set it.
  Refinery's Guice otherwise calls `sun.misc.Unsafe`, which Java 24 and later
  warn about and a future JDK will deny; Refinery does not need that bytecode generation.
