import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Developer tools for the Arcanum libraries (not a library, never shipped). Must not depend on any ATW module.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
    compilerOptions.jvmTarget.set(JvmTarget.JVM_21)
}

// A copy of the parser's sources with a regex that counts its matches (RegexProbe), for the rule usage in parserMetrics. It
// sits in front of the real parser on that one task's classpath; nothing else, and nothing shipped, sees it.
val shadowParser = sourceSets.create("shadowParser")
kotlin.sourceSets["shadowParser"].kotlin.srcDir(rootProject.file("arcanum-parser/src/commonMain/kotlin"))

dependencies {
    implementation(project(":arcanum-parser"))
    implementation(project(":arcanum-engine"))
    implementation(libs.gson)
    "shadowParserImplementation"(project(":arcanum-engine")) // for arcanum-api: the sources stand in for the parser
    "shadowParserImplementation"(sourceSets["main"].output)
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test {
    useJUnitPlatform()
    // InventedNamesTest reads the parser's and engine's test sources and, when present, the local list of real card names.
    inputs.dir(rootProject.file("arcanum-parser/src/commonTest")).withPropertyName("parserTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.file("arcanum-engine/src/commonTest")).withPropertyName("engineTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(File(System.getProperty("user.home"), "projects/atw-cache/all-card-names.txt")).withPropertyName("realCardNames")
        .withPathSensitivity(PathSensitivity.NONE)
    // ChunkRecheckTest runs it.
    inputs.file("set-work/bin/chunk-recheck.py").withPropertyName("chunkRecheck").withPathSensitivity(PathSensitivity.NONE)
}


// Local files outside the repository the tools use; each has a default (see ParserToolPaths). The MTGJSON AllPrintings
// file is the host's pinned one (catalog/pin.properties): a tool checks it against the pin and stops without it.
fun JavaExec.parserToolPaths() {
    mapOf("mtgjson" to "arcanum.mtgjson", "cube" to "arcanum.cube", "parserOutputs" to "arcanum.parserOutputs", "setPlans" to "arcanum.setPlans")
        .forEach { (property, key) -> providers.gradleProperty(property).orNull?.let { systemProperty(key, it) } }
    systemProperty("arcanum.parserSources", rootProject.file("arcanum-parser/src/commonMain/kotlin").path)
    systemProperty("arcanum.pin", rootProject.file("catalog/pin.properties").path)
}

// Counts normalised oracle-text patterns in the pinned, never committed MTGJSON file (AllPrintings):
// ./scripts/gradle.sh :arcanum-tools:patternFrequencies
tasks.register<JavaExec>("patternFrequencies") {
    group = "arcanum"
    description = "Writes build/arcanum/pattern-frequencies.tsv from the pinned MTGJSON file."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.PatternFrequenciesKt")
    maxHeapSize = "2g"
    parserToolPaths()
    val output = layout.buildDirectory.file("arcanum/pattern-frequencies.tsv")
    argumentProviders += CommandLineArgumentProvider { listOf(output.get().asFile.absolutePath) }
}

// Checks that every card of each supported set (src/main/resources/arcanum/tools/supported-sets.txt) is fully
// supported, from the pinned MTGJSON file (catalog/pin.properties). -Psets=LTR,BLB checks only those sets.
tasks.register<JavaExec>("setSupport") {
    group = "arcanum"
    description = "Fails listing every card of the supported sets the parser and engine don't fully support."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.SetSupportKt")
    maxHeapSize = "2g"
    parserToolPaths()
    val sets = providers.gradleProperty("sets").orElse("")
    argumentProviders += CommandLineArgumentProvider { listOf(sets.get()) }
}

// Castability over every supported card (castability spec section 6), from the same pinned file: each mana ability pays, each cost
// reducer lowers a cost on a test board; everything listed in build/arcanum/mana-check.tsv. -Psets=LTR,BLB checks only those sets.
tasks.register<JavaExec>("manaCheck") {
    group = "arcanum"
    description = "Fails listing every mana ability of the supported sets that doesn't pay; lists every cost reducer."
    // In the test source set: its boards are built with the engine's test setup (@ArcanumTestSetup), which only tests may use.
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("arcanum.tools.ManaCheckKt")
    maxHeapSize = "2g"
    parserToolPaths()
    val sets = providers.gradleProperty("sets").orElse("")
    val output = layout.buildDirectory.file("arcanum/mana-check.tsv")
    argumentProviders += CommandLineArgumentProvider { listOf(output.get().asFile.absolutePath, sets.get()) }
}

// The viewer key's fuzz over the supported sets (first turn during mulligans, HIS-116), from the same pinned file: twin boards
// that differ only in the opponent's hidden cards; fails where a player's key is equal while what they may see differs.
// -Psets=LTR,BLB checks only those sets; -Pgames=N games per set (default 20).
tasks.register<JavaExec>("viewerKeyFuzz") {
    group = "arcanum"
    description = "Fails where the viewer key of twin boards is equal while what the viewer may see differs."
    // In the test source set: its boards are built with the engine's test setup (@ArcanumTestSetup), which only tests may use.
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("arcanum.tools.ViewerKeyFuzzKt")
    maxHeapSize = "2g"
    parserToolPaths()
    val sets = providers.gradleProperty("sets").orElse("")
    val games = providers.gradleProperty("games").orElse("20")
    argumentProviders += CommandLineArgumentProvider { listOf(sets.get(), games.get()) }
}

// The parser migration's gate: --args=snapshot writes a canonical model of every local card outside the repository, and the
// default (--args=compare) compares one with the current parser. Fails on a change in a supported set or a cube card and on a
// card that stops being read; lists what changes on held-out cards.
tasks.register<JavaExec>("parserDiff") {
    group = "arcanum"
    description = "Snapshots every card's parsed model (--args=snapshot) or compares a snapshot with the current parser."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.ParserDiffKt")
    maxHeapSize = "3g"
    parserToolPaths()
}

// What the parser migration is judged by: perturbation, grids, held-out cards read, regex count, rule usage. --args="--set CODE" is
// instead a cold read of one set.
tasks.register<JavaExec>("parserMetrics") {
    group = "arcanum"
    description = "Prints the parser's perturbation, grids, held-out reads, regex count and rule usage; --args=\"--set CODE\" reads one set cold."
    classpath = shadowParser.output + sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.ParserMetricsKt")
    maxHeapSize = "3g"
    parserToolPaths()
}

// The ability shapes the tests cover (set-plans/covered-shapes.tsv): the parser's and the engine's tests once more, with their recorder on.
tasks.register<JavaExec>("coveredShapes") {
    group = "arcanum"
    description = "Runs the parser and engine tests with their recorder on and writes which ability shapes they cover."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.CoveredShapesKt")
    parserToolPaths()
    dependsOn(":arcanum-parser:recordCoveredAbilities", ":arcanum-engine:recordCoveredAbilities")
    args(listOf("arcanum-parser", "arcanum-engine").map { rootProject.file("$it/build/arcanum/covered-abilities.tsv").path })
}

// Which clause of an oracle text doesn't read and the parser rules nearest it: --args='"<text>"'.
tasks.register<JavaExec>("parserExplain") {
    group = "arcanum"
    description = "Explains which clauses of an oracle text read and the nearest parser rules: --args='\"<text>\"'."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.ParserExplainKt")
    parserToolPaths()
}

// A set's plan for chunk workers (set-plans/CODE/): --args=CODE, from the pinned MTGJSON file.
tasks.register<JavaExec>("setPlan") {
    group = "arcanum"
    description = "Writes a set's plan: verdicts, chunks, digest, difficult cards and audit packets (--args=CODE)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.SetPlanKt")
    maxHeapSize = "2g"
    parserToolPaths()
}

// What moving the Comprehensive Rules pin means for the repository's `CR <number>` citations, from two local rules texts (never
// committed): --args="<older text> [<newer text> [<report.md>]]"; the newer defaults to the pinned version's file in the local data folder.
tasks.register<JavaExec>("crDelta") {
    group = "arcanum"
    description = "Reports each cited rule as unchanged, renumbered, changed or removed between two rules texts, and the new rules."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.CrDeltaKt")
    systemProperty("arcanum.repoRoot", rootProject.projectDir.path)
}

// The parity of the JVM's and Kotlin/Wasm's parse of every supported card (the browser parses on Kotlin/Wasm, Android on the
// JVM), from the pinned MTGJSON file: parseParityInputs writes the cards to build/arcanum/parse-parity (the root build folder),
// arcanum-parser's ParseParityTest parses them on both platforms (jvmParityTest, wasmJsNodeParityTest), and parseParity
// fails listing every card whose parse differs. -PalsoSets=CODE also checks a set not yet supported (set work's fix step).
// About 3 minutes from a built tree: the inputs ~20 s, parsing ~40 s on the JVM and ~70 s on Node.
val parseParityFolder = rootProject.layout.buildDirectory.dir("arcanum/parse-parity")
val parseParityInputs = tasks.register<JavaExec>("parseParityInputs") {
    description = "Writes every card of the supported sets and cards for :arcanum-tools:parseParity."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.ParseParityKt")
    maxHeapSize = "2g"
    parserToolPaths()
    val also = providers.gradleProperty("alsoSets").orElse("")
    argumentProviders += CommandLineArgumentProvider { listOf("inputs", parseParityFolder.get().asFile.path, also.get()) }
    outputs.upToDateWhen { false } // the pinned file is outside the build; writing the inputs takes seconds
}
tasks.register<JavaExec>("parseParity") {
    group = "arcanum"
    description = "Fails listing every supported card that parses differently on Kotlin/Wasm (Node) than on the JVM."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("arcanum.tools.ParseParityKt")
    dependsOn(parseParityInputs, ":arcanum-parser:jvmParityTest", ":arcanum-parser:wasmJsNodeParityTest")
    argumentProviders += CommandLineArgumentProvider { listOf("compare", parseParityFolder.get().asFile.path) }
}
