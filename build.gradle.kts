// build.gradle.kts
// Build for se-formal-model-kit-java: shared formal model infrastructure for
// Structural Explainability research repositories.
//
// Dependencies resolve to their latest stable release (no pins): the "+"
// dynamic version plus the pre-release rejection rule below.
// Resolved versions are shown by `./gradlew dependencies` and the
// tool versions used at run time are printed on every run.

plugins {
    application
}

group = "io.github.structural-explainability"
version = "0.1.0"

val mainClassName = "io.github.structuralexplainability.formalmodelkit.ModelKit"

repositories {
    mavenCentral()
}

// WHY: Dynamic versions ("+") also match milestones and release candidates
// published to Maven Central. Reject them so builds use the latest stable release.
val preRelease = Regex("(?i).*[.-](alpha|beta|rc|cr|m|ea|preview|snapshot)[.-]?\\d*$")
configurations.configureEach {
    resolutionStrategy.componentSelection.all {
        if (preRelease.matches(candidate.version)) {
            reject("pre-release version")
        }
    }
}

dependencies {
    implementation("org.tomlj:tomlj:+")

    testImplementation(platform("org.junit:junit-bom:+"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    // WHY: Baseline is Java 21 LTS; any newer JDK can build and run the kit.
    options.release = 21
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

application {
    mainClass = mainClassName
    applicationName = "se-formal-model-kit-java"
}

tasks.jar {
    // WHY: Release a single self-contained jar run with `java -jar se-formal-model-kit-java.jar`.
    archiveFileName = "se-formal-model-kit-java.jar"
    manifest {
        attributes(
            "Main-Class" to mainClassName,
            "Implementation-Title" to "se-formal-model-kit-java",
            "Implementation-Version" to project.version,
        )
    }
    dependsOn(configurations.runtimeClasspath)
    from(configurations.runtimeClasspath.map { files -> files.map { if (it.isDirectory) it else zipTree(it) } })
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class")
}

tasks.test {
    useJUnitPlatform()
    systemProperty("se.formalmodelkit.examples", layout.projectDirectory.dir("examples").asFile.absolutePath)
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = false
    }
}

// Check the bundled example scenarios with the built jar.
// Fetches the latest Alloy release into the user cache when needed.
tasks.register<JavaExec>("checkExamples") {
    group = "verification"
    description = "Checks the example Alloy scenarios against their expected outcomes."
    dependsOn(tasks.jar)
    classpath = files(tasks.jar.flatMap { it.archiveFile })
    mainClass = mainClassName
    args("check", "examples/alloy/scenarios")
}
