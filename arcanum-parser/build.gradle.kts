import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Generic MTG rules library (docs/specs/arcanum-automatum.md). Must not depend on any ATW module.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

// The parity of the JVM's and Kotlin/Wasm's parse of the supported cards (:arcanum-tools:parseParity, which writes the inputs
// first and compares the results): ParseParityTest alone, on each platform (jvmParityTest, wasmJsNodeParityTest), with the
// folder in ARCANUM_PARSE_PARITY; in the ordinary test runs it has no folder and does nothing.
val parseParityFolder = rootProject.layout.buildDirectory.dir("arcanum/parse-parity")
fun AbstractTestTask.parseParity() {
    filter.includeTestsMatching("arcanum.parser.ParseParityTest")
    val platform = if (this is Test) "jvm" else "wasm"
    when (this) {
        is Test -> environment("ARCANUM_PARSE_PARITY", parseParityFolder.get().asFile.path)
        is org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest -> environment["ARCANUM_PARSE_PARITY"] = parseParityFolder.get().asFile.path
    }
    inputs.files(parseParityFolder.map { it.file("inputs.jsonl") }).withPropertyName("parityInputs").withPathSensitivity(PathSensitivity.NONE)
    outputs.file(parseParityFolder.map { it.file("$platform.tsv") })
    mustRunAfter(":arcanum-tools:parseParityInputs")
}

kotlin {
    jvmToolchain(21)
    jvm {
        compilerOptions.jvmTarget.set(JvmTarget.JVM_21)
        testRuns["test"].executionTask.configure { useJUnitPlatform() }
        testRuns.create("parity") { executionTask.configure { useJUnitPlatform(); parseParity() } }
    }
    android {
        namespace = "arcanum.parser"
        compileSdk = 37
        minSdk = 29
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }
    // Kotlin/Wasm for the web client: common tests also run on Node (wasmJsNodeTest).
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser { testTask { enabled = false } }
        nodejs()
        testRuns.create("parity")
    }
    sourceSets {
        commonMain.dependencies { api(project(":arcanum-api")) }
        commonTest.dependencies { implementation(libs.kotlin.test) }
        jvmTest.dependencies {
            implementation(libs.kotlin.test.junit5)
            implementation(libs.kotlin.reflect) // lists the sealed Keyword types for the completeness test
            implementation(project.dependencies.platform(libs.junit.bom))
            runtimeOnly(libs.junit.jupiter)
            runtimeOnly(libs.junit.launcher)
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest>().configureEach {
    when (name) {
        "wasmJsNodeParityTest" -> parseParity()
        "wasmJsBrowserParityTest" -> enabled = false
    }
}

// The JVM tests run in three JVMs at once, as the engine's do: they take less memory than compiling them did.
tasks.named<Test>("jvmTest") { maxParallelForks = 3 }

// The module's tests once more, noting which abilities they cover (:arcanum-tools:coveredShapes reads the file); jvmTest records nothing.
// A failing test just covers nothing, so it doesn't stop the run.
tasks.register<Test>("recordCoveredAbilities") {
    val jvmTest = tasks.named<Test>("jvmTest").get()
    testClassesDirs = jvmTest.testClassesDirs
    classpath = jvmTest.classpath
    useJUnitPlatform()
    ignoreFailures = true
    val output = layout.buildDirectory.file("arcanum/covered-abilities.tsv").get().asFile
    systemProperty("arcanum.coveredAbilities", output.path)
    outputs.upToDateWhen { false }
    doFirst { output.parentFile.mkdirs(); output.delete() }
}
