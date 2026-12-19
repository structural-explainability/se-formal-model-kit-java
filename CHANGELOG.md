# Changelog

<!-- markdownlint-disable MD024 -->

All notable changes to this project will be documented in this file.

The format is based on **[Keep a Changelog](https://keepachangelog.com/en/1.1.0/)**
and this project adheres to **[Semantic Versioning](https://semver.org/spec/v2.0.0.html)**.

---

## [Unreleased]

---

## [0.1.0] - 2026-12-19

### Added

- Initial repository: shared formal model infrastructure for
  Structural Explainability research repositories.
- Alloy support:
  - `alloy fetch` fetches the latest Alloy release from GitHub into the user cache.
  - `alloy versions` prints the kit, Java, and Alloy versions and solver options.
  - `alloy run` runs every command in a model and records results as JSON
    (schema `se-formal-model-alloy-run-1`), optionally writing instances as Alloy XML.
  - `alloy check` checks scenario files (schema `se-alloy-scenario-1`)
    against expected outcomes, prints a results table, and exits 1 on any failure
    (results schema `se-formal-model-alloy-check-1`).
- `check` checks scenarios for every supported tool (today: Alloy);
  theory repositories run `java -jar se-formal-model-kit-java.jar check`.
- Outcomes in Alloy's own terms: `instance-found`, `no-instance`,
  `counterexample-found`, `no-counterexample`, always reported with scope.
- Reproducibility record on every run: kit, Java, and Alloy versions,
  Alloy jar SHA-256, and solver options.
- Example model and scenario in `examples/alloy/`.
- Reserved `refinery` package and command for planned Refinery support.
- Gradle build producing a single release jar, `se-formal-model-kit-java.jar`; Java 21 baseline.
- Release workflow (`release-jar.yml`, `pre-release.yml`): on a version tag,
  builds, tests, and checks the example, then attaches `se-formal-model-kit-java.jar`
  and its SHA-256 to a GitHub Release.
- CI workflow (`ci-java.yml`) for Java + Gradle repositories: on pushes and
  pull requests to `main`, runs prek, validates the Gradle wrapper, builds,
  runs all tests including Alloy integration tests, and checks the example.
- `CITATION.cff` and `prek.toml` (common hooks; no Python hooks).
- `SE_MANIFEST.toml` (class `engine`, kind `formal-model-kit`).
- `.vscode/` with the shared ALL-REPOS baseline (no language-specific tools).

---

## Notes on versioning and releases

We use **SemVer**:

- **MAJOR** - Breaking changes.
- **MINOR** - Backward-compatible additions.
- **PATCH** - Fixes, documentation, and tooling.

## Release Procedure (Required)

Follow these steps exactly when creating a new release.

### Task 0. Install Machine JDK

A machine JDK is needed to use Gradle.
For example, in Windows PowerShell:

```pwsh
winget install EclipseAdoptium.Temurin.25.JDK
```

The Gradle wrapper uses `JAVA_HOME` when it is set, and fails if it points
to a JDK that is no longer installed.
Point the user `JAVA_HOME` at the newest Temurin JDK, then open a new terminal:

```pwsh
$jdk = (Get-ChildItem "C:\Program Files\Eclipse Adoptium" -Directory -Filter "jdk-*" | Sort-Object Name | Select-Object -Last 1).FullName
[Environment]::SetEnvironmentVariable("JAVA_HOME", $jdk, "User")
```

Verify in the new terminal:

```pwsh
$env:JAVA_HOME
$env:PATH
java -version
```

### Task 1. Update release metadata (manual edits)

If available, update:

1.1. `CITATION.cff` - update `version` and `date-released`

1.2. `build.gradle.kts` - update `version`; the release workflow fails if it does not match the tag

### Task 2. Set Up & Validate

Required. Update GitHub Actions and
pin all action references to specific vx.y.z SHAs.
Then audit the resulting GitHub configuration
for security findings.
Informational/ignored and some suppressed are fine.

```shell
uvx gha-tools@latest autoupdate --pin=all -s specific --write .github/workflows
uvx zizmor@latest .github/
```

Get situated for release.
Some are optional and require additional tooling.

```shell
uvx prek install --force
uvx prek update
git add .
uvx prek run --all-files
git add .
uvx prek run --all-files

uvx cffconvert --validate
uvx se-manifest-schema validate-manifest --strict

npx markdownlint-cli2 --fix
```

Update Gradle wrapper, build, fetch the latest Alloy, test, and check the example.
These commands work in both PowerShell and Git Bash:

```shell
./gradlew wrapper --gradle-version latest
git update-index --chmod=+x gradlew

./gradlew jar
java -jar build/libs/se-formal-model-kit-java.jar alloy fetch
./gradlew build
java -jar build/libs/se-formal-model-kit-java.jar check examples/alloy/scenarios
```

The integration tests run Alloy from the user cache and never download,
so `alloy fetch` comes before `build`.
Without a cached Alloy release they are reported as SKIPPED, not failed.

Dependencies use dynamic versions (`+`) and resolve to their latest stable release.
Show the resolved versions with:

```shell
./gradlew dependencies --configuration runtimeClasspath
```

### Task 3. Commit, push, tag

```shell
git add -A
git commit -m "Prepare X.Y.Z"
git push -u origin main
```

Verify actions run on GitHub. After success:

```shell
git tag vX.Y.Z -m "X.Y.Z"
git push origin vX.Y.Z
```

## Only As Needed (delete a tag)

```shell
git tag -d vX.Z.Y
git push origin :refs/tags/vX.Z.Y
```

## Links

[Unreleased]: https://github.com/structural-explainability/se-formal-model-kit-java/compare/v0.1.0...HEAD
[0.1.0]: https://github.com/structural-explainability/se-formal-model-kit-java/releases/tag/v0.1.0

<!-- markdownlint-enable MD024 -->
