package arcanum.parser

import arcanum.api.CardDefinition
import kotlin.test.Test
import kotlin.time.TimeSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The folder of `:arcanum-tools:parseParity` (environment variable `ARCANUM_PARSE_PARITY`); null outside its runs. */
internal expect fun parseParityFolder(): String?

/** This platform's name in the parity's file names: `jvm`, `wasm`. */
internal expect val parseParityPlatform: String

internal expect fun readParityText(path: String): String

/** Writes [text] to [path], replacing it when [append] is false. */
internal expect fun writeParityText(path: String, text: String, append: Boolean)

/**
 * The parity of the JVM's and Kotlin/Wasm's parse of real cards: `:arcanum-tools:parseParity` runs this on both platforms
 * (`jvmParityTest`, `wasmJsNodeParityTest`); other test runs have no folder, and it does nothing. Each card of the folder's `inputs.jsonl` (one JSON object per
 * line: `id`, `layout`, `faces` with [OracleCard]'s fields) is parsed as a host's card data is ([OracleParser.layout],
 * [OracleParser.parseCard]) and its model (the definition's JSON, or what stopped it) is written as `id<TAB>model` to
 * `<platform>.tsv`, ending with `#took<TAB><milliseconds the parsing took>`; the tool compares the two files. Card data comes
 * from the local MTGJSON file and is never committed.
 */
class ParseParityTest {
    @Test
    fun parseEveryInputCard() {
        val folder = parseParityFolder() ?: return // an ordinary test run
        val lines = readParityText("$folder/inputs.jsonl").lines().filter { it.isNotBlank() }
        val output = "$folder/$parseParityPlatform.tsv"
        writeParityText(output, "", append = false)
        val start = TimeSource.Monotonic.markNow()
        val batch = StringBuilder()
        for (line in lines) {
            val card = Json.parseToJsonElement(line).jsonObject
            val id = card.getValue("id").jsonPrimitive.content
            val faces = card.getValue("faces").jsonArray.map { oracleCard(it.jsonObject) }
            batch.append(id).append('\t').append(parityModel(card.getValue("layout").jsonPrimitive.content, faces)).append('\n')
            if (batch.length > 1 shl 20) { writeParityText(output, batch.toString(), append = true); batch.clear() }
        }
        val took = start.elapsedNow().inWholeMilliseconds
        writeParityText(output, batch.append("#took\t").append(took).append('\n').toString(), append = true)
        println("parseParity: $parseParityPlatform parsed ${lines.size} cards in $took ms")
    }
}

/** A card's model: the JSON of its definition; `unknown layout` or the exception's class and message when there's none. */
internal fun parityModel(layout: String, faces: List<OracleCard>): String = try {
    val known = OracleParser.layout(layout, faces)
    if (known == null) "unknown layout $layout" else Json.encodeToString(CardDefinition.serializer(), OracleParser.parseCard(known, faces))
} catch (e: Throwable) { // a stack overflow too: on one platform only, it is a difference
    "error ${e::class.simpleName}: ${e.message}".replace('\n', ' ').replace('\t', ' ')
}

private fun oracleCard(face: JsonObject): OracleCard {
    fun field(key: String) = (face[key] as? JsonPrimitive)?.contentOrNull
    return OracleCard(
        name = field("name").orEmpty(),
        manaCost = field("manaCost"),
        typeLine = field("typeLine").orEmpty(),
        text = field("text").orEmpty(),
        power = field("power"),
        toughness = field("toughness"),
        loyalty = field("loyalty"),
        defense = field("defense"),
        colorIndicator = field("colorIndicator"),
    )
}
