// build.gradle.kts
// Build for se-formal-model-kit-java: shared formal model infrastructure for
// Structural Explainability research repositories.
//
// Dependencies resolve to their latest stable release (no pins): the "+"
// dynamic version plus the pre-release rejection rule below.
// Resolved versions are shown by `./gradlew dependencies` and the
// tool versions used at run time are printed on every run.

import java.security.MessageDigest

plugins {
    application
}

group = "io.github.structural-explainability"
version = "0.2.0"

val mainClassName = "io.github.structuralexplainability.formalmodelkit.ModelKit"

// WHY: Refinery's published libraries require this Java release or later
// (Gradle refuses them for an older target). Only the Refinery engine is
// compiled for it; the rest of the kit keeps the Java 21 baseline (FMK-D-0008).
val refineryJava = 25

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

// === Refinery engine source set ===
// The engine is the only code that calls the Refinery API. It is compiled for
// Java 25, packed into the kit jar as a nested jar, and loaded at run time in
// its own class loader together with Refinery's libraries, which are fetched
// from Maven Central into the user cache (FMK-D-0008).
val refineryEngine: SourceSet = sourceSets.create("refineryEngine") {
    compileClasspath += sourceSets.main.get().output.classesDirs
}

configurations[refineryEngine.compileClasspathConfigurationName].attributes {
    attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, refineryJava)
}
configurations[refineryEngine.runtimeClasspathConfigurationName].attributes {
    attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, refineryJava)
}

dependencies {
    implementation("org.tomlj:tomlj:+")

    // WHY: refinery-language is optional in refinery-generator's POM
    // but is needed to load problems from text.
    "refineryEngineImplementation"("tools.refinery:refinery-generator:+")
    "refineryEngineImplementation"("tools.refinery:refinery-language:+")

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

tasks.named<JavaCompile>(refineryEngine.compileJavaTaskName) {
    options.release = refineryJava
    // WHY: Refinery's jars carry annotations whose classes are not on the
    // classpath; -Xlint:all would turn those warnings into errors.
    options.compilerArgs.setAll(listOf("-Xlint:all,-classfile,-processing", "-Werror"))
}

fun <T> MutableList<T>.setAll(items: List<T>) {
    clear()
    addAll(items)
}

// === Refinery engine jar and dependency manifest ===

val refineryEngineJar = tasks.register<Jar>("refineryEngineJar") {
    group = "build"
    description = "Packs the Refinery engine classes into the jar nested inside the kit jar."
    archiveFileName = "refinery-engine.jar"
    destinationDirectory = layout.buildDirectory.dir("refinery-engine")
    from(refineryEngine.output)
}

// Records each Refinery runtime library as group:artifact:version with its
// SHA-256, so the kit can fetch exactly the resolved set from Maven Central
// and verify each file. Native OR-Tools libraries are tagged with their
// platform so that only the current platform's library is fetched.
val refineryManifest = tasks.register("refineryManifest") {
    group = "build"
    description = "Writes the Refinery dependency manifest read by the kit at run time."
    val runtime = configurations[refineryEngine.runtimeClasspathConfigurationName]
    val outDir = layout.buildDirectory.dir("generated/refinery-resources")
    inputs.files(runtime)
    outputs.dir(outDir)
    doLast {
        val platformPattern = Regex("^ortools-(linux-x86-64|linux-aarch64|darwin-x86-64|darwin-aarch64|win32-x86-64)$")
        val lines = mutableListOf<String>()
        var refineryVersion = ""
        runtime.resolvedConfiguration.resolvedArtifacts
            .sortedWith(compareBy({ it.moduleVersion.id.group }, { it.name }, { it.classifier ?: "" }))
            .forEach { a ->
                val id = a.moduleVersion.id
                if (id.group == "tools.refinery" && id.name == "refinery-generator") {
                    refineryVersion = id.version
                }
                val digest = MessageDigest.getInstance("SHA-256").digest(a.file.readBytes())
                val sha = digest.joinToString("") { "%02x".format(it) }
                val platform = platformPattern.find(id.name)?.groupValues?.get(1) ?: "any"
                val classifier = a.classifier ?: ""
                lines += listOf(id.group, id.name, id.version, classifier, a.extension, sha, platform).joinToString("\t")
            }
        check(refineryVersion.isNotEmpty()) { "refinery-generator not found in the engine runtime classpath" }
        val dir = outDir.get().asFile.resolve("META-INF/se-formal-model-kit")
        dir.mkdirs()
        dir.resolve("refinery-dependencies.tsv").writeText(
            "# group\tartifact\tversion\tclassifier\textension\tsha256\tplatform\n" + lines.joinToString("\n") + "\n")
        dir.resolve("refinery.properties").writeText(
            "refinery.version=$refineryVersion\nrefinery.java=$refineryJava\n")
    }
}

application {
    mainClass = mainClassName
    applicationName = "se-formal-model-kit-java"
}

tasks.jar {
    // WHY: Release a single self-contained jar run with `java -jar se-formal-model-kit-java.jar`.
    // Refinery's libraries are not bundled; see refineryManifest.
    archiveFileName = "se-formal-model-kit-java.jar"
    manifest {
        attributes(
            "Main-Class" to mainClassName,
            "Implementation-Title" to "se-formal-model-kit-java",
            "Implementation-Version" to project.version,
        )
    }
    from(refineryManifest)
    from(refineryEngineJar) { into("META-INF/se-formal-model-kit") }
    dependsOn(configurations.runtimeClasspath)
    from(configurations.runtimeClasspath.map { files -> files.map { if (it.isDirectory) it else zipTree(it) } })
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class")
}

tasks.test {
    useJUnitPlatform()
    systemProperty("se.formalmodelkit.examples", layout.projectDirectory.dir("examples").asFile.absolutePath)
    // WHY: Refinery integration tests load the engine from the build outputs
    // and Gradle's resolved libraries, so they need no network access.
    val engineClasspath = refineryEngine.output.classesDirs +
        configurations[refineryEngine.runtimeClasspathConfigurationName]
    dependsOn(refineryEngine.classesTaskName)
    inputs.files(engineClasspath)
    jvmArgumentProviders += CommandLineArgumentProvider {
        listOf("-Dse.formalmodelkit.refinery.classpath=" + engineClasspath.files.joinToString(File.pathSeparator))
    }
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = false
    }
}

// Check the bundled example scenarios with the built jar.
// Fetches the latest Alloy release, and the Refinery libraries the kit was
// built against, into the user cache when needed.
tasks.register<JavaExec>("checkExamples") {
    group = "verification"
    description = "Checks the example Alloy and Refinery scenarios against their expected outcomes."
    dependsOn(tasks.jar)
    classpath = files(tasks.jar.flatMap { it.archiveFile })
    mainClass = mainClassName
    args("check", "examples/alloy/scenarios", "examples/refinery/scenarios")
}
