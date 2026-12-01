package arcanum.tools

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.File
import kotlin.system.exitProcess

/**
 * The parity of the JVM's and Kotlin/Wasm's parse of the supported cards (the browser parses card text on the device on
 * Kotlin/Wasm, Android on the JVM): `inputs <folder>` writes every card of the supported sets (as [setCards] gives them to
 * setSupport) and of `supported-cards.txt` from the pinned MTGJSON file to `<folder>/inputs.jsonl` (`inputs <folder> <codes>`:
 * also the cards of these sets, comma-separated, as a set in progress); arcanum-parser's
 * ParseParityTest parses them on each platform into `jvm.tsv` and `wasm.tsv`; `compare <folder>` lists every card whose
 * result differs and exits with 1 when there is any. The files stay in the build folder, never committed.
 */
fun main(args: Array<String>) {
    val folder = File(args.getOrElse(1) { "build/arcanum/parse-parity" })
    when (args.getOrNull(0)) {
        "inputs" -> {
            val also = args.getOrNull(2)?.split(',')?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }.orEmpty()
            val (version, cards) = parityCards(also.toSet())
            folder.mkdirs()
            writeParityInputs(cards, File(folder, "inputs.jsonl"))
            val with = if (also.isEmpty()) "" else " and of ${also.joinToString()}"
            println("Wrote ${cards.size} cards of the supported sets and cards$with (MTGJSON $version) to $folder/inputs.jsonl")
        }
        "compare" -> {
            val inputs = File(folder, "inputs.jsonl").readLines().filter { it.isNotBlank() }
                .map { com.google.gson.JsonParser.parseString(it).asJsonObject.get("id").asString }
            val result = compareParity(inputs, readParityResults(File(folder, "jvm.tsv")), readParityResults(File(folder, "wasm.tsv")))
            println(result.report())
            if (result.differing.isNotEmpty()) exitProcess(1)
        }
        else -> {
            System.err.println("Usage: ParseParity inputs|compare <folder>")
            exitProcess(2)
        }
    }
}

/** The supported cards from one pass over the pinned file: the [setCards] of each supported set and of the sets [also],
 * and the cards of `supported-cards.txt` (their first printing), once per name, sorted by name; and the file's MTGJSON
 * version. Stops when a set isn't in the file. */
internal fun parityCards(also: Set<String> = emptySet()): Pair<String, List<SetCard>> {
    val sets = supportedSets().keys + also
    val wanted = supportedCards()
    val cards = LinkedHashMap<String, SetCard>()
    val seen = HashSet<String>()
    val file = PinnedMtgJson.file()
    val version = forEachSet(file) { set ->
        seen += set.code
        if (set.code in sets) {
            setCards(set.cards, keepOnline = onlineSet(set.cards)).forEach { cards.putIfAbsent(it.name, it) }
        } else {
            val records = playableRecords(set.cards)
            val byId = records.associateBy { it.get("uuid").asString }
            for (record in frontRecords(records)) {
                val name = record.get("name").asString
                if ((name in wanted || name.substringBefore(" // ") in wanted) && name !in cards)
                    cards[name] = SetCard(name, record.get("layout")?.asString ?: "normal", printedFaces(record, byId))
            }
        }
    }
    check(seen.containsAll(sets)) { "Sets not in the pinned MTGJSON file $file: ${(sets - seen).sorted().joinToString()}" }
    return version to cards.values.sortedBy { it.name }
}

/** One line of JSON per card: `id` (its name), `layout` and `faces` (each face's printed values, [oracleCard]). */
internal fun writeParityInputs(cards: List<SetCard>, file: File) {
    file.bufferedWriter(Charsets.UTF_8).use { out ->
        for (card in cards) {
            val faces = JsonArray()
            for (face in card.faces.map(::oracleCard)) faces.add(JsonObject().apply {
                addProperty("name", face.name)
                addProperty("manaCost", face.manaCost)
                addProperty("typeLine", face.typeLine)
                addProperty("text", face.text)
                addProperty("power", face.power)
                addProperty("toughness", face.toughness)
                addProperty("loyalty", face.loyalty)
                addProperty("defense", face.defense)
                addProperty("colorIndicator", face.colorIndicator)
            })
            val line = JsonObject().apply { addProperty("id", card.name); addProperty("layout", card.layout); add("faces", faces) }
            out.write(line.toString())
            out.write("\n")
        }
    }
}

/** One platform's results: each card's model by id, and how long the parsing took (the file's `#took` line). */
internal class ParityResults(val models: Map<String, String>, val tookMs: Long?)

internal fun readParityResults(file: File): ParityResults {
    check(file.isFile) { "No $file: run ./scripts/gradle.sh :arcanum-tools:parseParity" }
    val models = LinkedHashMap<String, String>()
    var took: Long? = null
    file.forEachLine(Charsets.UTF_8) { line ->
        when {
            line.isBlank() -> Unit
            line.startsWith("#took\t") -> took = line.substringAfter('\t').toLong()
            else -> models[line.substringBefore('\t')] = line.substringAfter('\t')
        }
    }
    return ParityResults(models, took)
}

/** A card whose result differs between the platforms (a missing result is null). */
internal class ParityDifference(val id: String, val jvm: String?, val wasm: String?) {
    /** Where the two results first differ, with a little context around it. */
    fun firstDifference(): String {
        if (jvm == null || wasm == null) return "jvm: ${jvm?.let { "a result" } ?: "no result"}, wasm: ${wasm?.let { "a result" } ?: "no result"}"
        val at = jvm.commonPrefixWith(wasm).length
        fun around(text: String) = text.substring(maxOf(0, at - 80), minOf(text.length, at + 120))
        return "at $at\n    jvm:  ${around(jvm)}\n    wasm: ${around(wasm)}"
    }
}

internal class ParityResult(val cards: Int, val differing: List<ParityDifference>, val jvmMs: Long?, val wasmMs: Long?) {
    fun report(): String = buildString {
        differing.forEach { appendLine("  ${it.id} ${it.firstDifference()}") }
        append("Parse parity: $cards cards, ${differing.size} parse differently on Kotlin/Wasm than on the JVM ")
        append("(parsing took ${seconds(jvmMs)} on the JVM, ${seconds(wasmMs)} on Kotlin/Wasm)")
    }

    private fun seconds(ms: Long?) = ms?.let { "%.1f s".format(java.util.Locale.ROOT, it / 1000.0) } ?: "?"
}

/** Compares the platforms' results for the cards [ids]: a card differs when its models differ or either has none. */
internal fun compareParity(ids: List<String>, jvm: ParityResults, wasm: ParityResults): ParityResult {
    val differing = ids.mapNotNull { id ->
        val a = jvm.models[id]
        val b = wasm.models[id]
        if (a != null && a == b) null else ParityDifference(id, a, b)
    }
    return ParityResult(ids.size, differing, jvm.tookMs, wasm.tookMs)
}
