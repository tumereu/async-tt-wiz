package org.asyncttwiz.storage

import com.google.gson.*
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.util.UUID
import java.util.logging.Logger
import org.asyncttwiz.protocol.CardColors
import org.asyncttwiz.protocol.CardSearchRules

/** Bounded streaming traversal: only a single record is materialized, never a set or full catalog. */
class MtgJsonCatalog(private val recordBytes: Int = 256 * 1024, private val fieldBytes: Int = 64 * 1024) {
    fun metadata(input: InputStream): CatalogMetadata = reader(input).use { reader ->
        val root = value(reader, 0, intArrayOf(0)).asJsonObject
        check(reader.peek() == JsonToken.END_DOCUMENT)
        metadata(root.getAsJsonObject("data"))
    }

    /** The `meta` of an AllPrintings file (its first field), read without the rest of the file. */
    fun peekMetadata(input: InputStream): CatalogMetadata = reader(input).use { reader ->
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() == "meta") return@use metadata(value(reader, 1, intArrayOf(0)).asJsonObject)
            skip(reader, 1)
        }
        error("No meta in the MTGJSON file")
    }

    fun import(input: InputStream, index: MtgJsonCatalogSink, expected: CatalogMetadata,
        progress: (Long) -> Unit = {}): CatalogMetadata {
        var meta: CatalogMetadata? = null
        var sawData = false
        var count = 0L
        var skipped = 0L
        var tokens = 0L
        var alchemy = 0L
        var onlineOnly = 0L
        var printedTexts = 0L
        val languages = sortedMapOf<String, Long>()
        val reasons = sortedMapOf<String, Long>()
        val batch = ArrayList<CatalogPrinting>(100)
        val traits = ArrayList<CatalogPrintingTraits?>(100)
        reader(input).use { reader ->
            fun readSet(set: String) {
                check(set.length in 1..32)
                var sawCards = false
                var releaseDate = ""
                var setName = set
                var setType: String? = null
                var keyrune: String? = null
                objectFields(reader) { field -> when (field) {
                    "code" -> check(reader.nextString() == set)
                    "name" -> setName = reader.nextString().also { check(it.length in 1..256) }
                    "type" -> setType = reader.nextString().also { check(it.length in 1..64) }
                    "keyruneCode" -> keyrune = reader.nextString().also { check(it.length in 1..32) }
                    "releaseDate" -> releaseDate = reader.nextString().also { LocalDate.parse(it) }
                    "cards", "tokens" -> {
                        if (field == "cards") sawCards = true
                        reader.beginArray()
                        while (reader.hasNext()) {
                            check(!Thread.currentThread().isInterrupted)
                            // Consume the complete value even when it exceeds the per-record
                            // budget, so one unsupported record cannot strand the stream.
                            val budget = intArrayOf(0, 0)
                            val element = value(reader, 4, budget)
                            val record = try {
                                require(budget[1] == 0) { "record/field size limit" }
                                printing(element.asJsonObject, set, field == "tokens")
                            } catch (error: IllegalArgumentException) {
                                reasons.merge("unsupported fields", 1L, Long::plus)
                                null
                            } catch (error: IllegalStateException) {
                                reasons.merge("invalid record", 1L, Long::plus)
                                null
                            } catch (error: UnsupportedOperationException) {
                                reasons.merge("unsupported fields", 1L, Long::plus)
                                null
                            }
                            if (record == null) { skipped++; continue }
                            batch += record
                            traits += searchTraits(element.asJsonObject, record.token).also { if (it.printedText.isNotEmpty()) printedTexts++ }
                            count++
                            if (record.token) tokens++
                            if (record.name.startsWith("A-")) alchemy++
                            if (element.asJsonObject.get("isOnlineOnly")?.let { it.isJsonPrimitive && it.asBoolean } == true) onlineOnly++
                            languages.merge(record.language.ifEmpty { "unspecified" }, 1L, Long::plus)
                            if (batch.size == 100) { index.addBatch(batch, traits); batch.clear(); traits.clear(); progress(count) }
                        }
                        reader.endArray()
                    }
                    // Read whole, then parsed apart: a recipe that can't be read never strands the stream.
                    "booster" -> if (!index.readsBoosters || reader.peek() == JsonToken.NULL) skip(reader, 3) else {
                        val booster = JsonParser.parseReader(reader).toString()
                        index.recipes(set, runCatching { MtgJsonBoosters.boosters(booster) })
                    }
                    else -> skip(reader, 3)
                } }
                check(sawCards)
                index.addBatch(batch, traits); batch.clear(); traits.clear()
                index.addSet(set, releaseDate, expected.checksum)
                index.setName(set, setName)
                setType?.let { index.setType(set, it) }
                keyrune?.let { index.setKeyrune(set, it) }
            }
            objectFields(reader) { key -> when (key) {
                "meta" -> meta = metadata(value(reader, 1, intArrayOf(0)).asJsonObject)
                "data" -> {
                    sawData = true
                    objectFields(reader, ::readSet)
                }
                else -> skip(reader, 1)
            } }
            check(reader.peek() == JsonToken.END_DOCUMENT)
        }
        check(sawData && meta != null && meta.version == expected.version && meta.date == expected.date)
        index.addBatch(batch, traits)
        progress(count)
        Logger.getLogger(MtgJsonCatalog::class.java.name).info(
            "MTGJSON records: imported=$count skipped=$skipped reasons=$reasons tokens=$tokens alchemy=$alchemy onlineOnly=$onlineOnly printedTexts=$printedTexts languages=$languages")
        return expected.copy(records = count)
    }

    private fun reader(input: InputStream): JsonReader = JsonReader(BoundedJsonText(InputStreamReader(input,
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)), fieldBytes))
        .apply { strictness = Strictness.STRICT; nestingLimit = 32 }

    private fun metadata(json: JsonObject): CatalogMetadata {
        val date = string(json, "date", true)
        LocalDate.parse(date)
        val version = string(json, "version", true)
        check(Regex("5\\.[0-9]+\\.[0-9]+(?:[+.-][A-Za-z0-9.-]+)?").matches(version))
        return CatalogMetadata(date, version)
    }

    private fun printing(json: JsonObject, set: String, token: Boolean): CatalogPrinting {
        val id = uuid(string(json, "uuid", true))
        val other = json.get("otherFaceIds")?.takeUnless { it.isJsonNull }?.asJsonArray?.map { uuid(it.asString) }.orEmpty()
        check(other.size <= 63 && other.distinct().size == other.size && id !in other)
        val side = string(json, "side")
        check(other.isEmpty() || side.isNotEmpty())
        json.get("setCode")?.takeUnless { it.isJsonNull }?.let { check(it.asString == set) }
        val scryfall = json.get("identifiers")?.takeUnless { it.isJsonNull }?.asJsonObject
            ?.get("scryfallId")?.takeUnless { it.isJsonNull }?.asString?.let(::uuid)
        // These optional fields are consumed by the import/default-printing and artwork paths.
        string(json, "faceName")
        string(json, "flavorName")
        string(json, "faceFlavorName")
        listOf("isOnlineOnly", "isPromo").forEach { key -> json.get(key)?.takeUnless { it.isJsonNull }?.let {
            check(it.isJsonPrimitive && it.asJsonPrimitive.isBoolean)
        } }
        json.get("availability")?.takeUnless { it.isJsonNull }?.asJsonArray?.forEach {
            check(it.isJsonPrimitive && it.asJsonPrimitive.isString)
        }
        json.get("identifiers")?.takeUnless { it.isJsonNull }?.asJsonObject
            ?.get("scryfallOracleId")?.takeUnless { it.isJsonNull }?.let { uuid(it.asString) }
        val raw = retainedRecord(json).toString()
        check(raw.toByteArray(Charsets.UTF_8).size <= recordBytes)
        return CatalogPrinting(id, string(json, "name", true), set, string(json, "number", true),
            string(json, "language"), side, scryfall, token, other, raw)
    }

    /** Search-only provider data kept beside the record, never in it (the record becomes deck data). Lenient:
     * malformed optional fields mean "unknown", never a rejected card. */
    private fun searchTraits(json: JsonObject, token: Boolean): CatalogPrintingTraits = CatalogPrintingTraits(
        rarity = json.get("rarity")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            ?.lowercase()?.takeIf { it.length <= 32 }.orEmpty(),
        identity = json.get("colorIdentity")?.takeIf { it.isJsonArray }?.asJsonArray
            ?.filter { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.map { it.asString }?.let(CardColors::mask),
        legal = json.get("legalities")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.fold(0L) { mask, (format, status) ->
            val bit = CardSearchRules.FORMATS.indexOf(format.lowercase())
            val allowed = status.isJsonPrimitive && status.asJsonPrimitive.isString && status.asString.lowercase() in setOf("legal", "restricted")
            if (bit >= 0 && allowed) mask or (1L shl bit) else mask
        } ?: 0L,
        related = relatedTokens(json, token), printedText = printedText(json), printedFaceName = printedFaceName(json))

    /** LOB-150: MTGJSON's `facePrintedName` where a face of a card of several faces prints another name than its Oracle
     * face name and MTGJSON gives no `faceFlavorName` for it (Through the Omenpaths' double-faced cards, printed under
     * Omenpaths names), else empty. Lenient, like [searchTraits]. */
    private fun printedFaceName(json: JsonObject): String {
        fun field(key: String) = json.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString.orEmpty()
        val face = field("faceName")
        val printed = field("facePrintedName")
        if (face.isEmpty() || printed.isEmpty() || field("faceFlavorName").isNotEmpty()) return ""
        return printed.takeUnless { it.equals(face, ignoreCase = true) || it.length > 256 }.orEmpty()
    }

    /** TBL-209 (owner 2026-11-21, E6: reminders follow what the shown printing prints): the text a printing prints where it
     * leaves out or adds reminder text its Oracle `text` gives, else empty. MTGJSON's `originalText` where it is the Oracle text
     * with reminder text left out or added and nothing else changed (a retro frame's "Disturb {1}{W}" without its reminder);
     * where it is worded otherwise (an old printing's wording, whose rules words the Oracle text names anyway), the Oracle text
     * without its reminder text when it prints none at all, else empty. Without an `originalText` (MTGJSON gives none for the
     * newer sets), a printing in an alternate frame ([alternateFrame]) counts as leaving its reminder text out (playtest
     * 2026-11-30: the borderless showcase Leonardo's Technique prints "Sneak {1}{W}" without the reminder its regular printing
     * and the Oracle text have). Lenient, like [searchTraits]. */
    private fun printedText(json: JsonObject): String {
        fun field(key: String) = json.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString.orEmpty()
        val printed = field("originalText")
        val oracle = field("text")
        if (printed == oracle) return ""
        fun bare(text: String) = text.replace(REMINDER, "").replace(SPACES, " ").trim()
        val reminded = REMINDER.containsMatchIn(oracle)
        return when {
            printed.isNotEmpty() && bare(printed) == bare(oracle) -> printed
            printed.isNotEmpty() -> if (reminded && !REMINDER.containsMatchIn(printed)) withoutReminders(oracle) else ""
            reminded && alternateFrame(json) -> withoutReminders(oracle)
            else -> ""
        }
    }

    /** Whether a printing is in a frame that leaves reminder text out (looked at across the supported sets, 2026-11-30: nearly
     * all of them do where MTGJSON tells): borderless, full art, or a showcase, extended-art or inverted frame. */
    private fun alternateFrame(json: JsonObject): Boolean {
        val effects = json.get("frameEffects")?.takeIf { it.isJsonArray }?.asJsonArray
            ?.mapNotNull { effect -> effect.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString }.orEmpty()
        fun flag(key: String) = json.get(key)?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
        return flag("borderColor")?.takeIf { it.isString }?.asString == "borderless" ||
            flag("isFullArt")?.takeIf { it.isBoolean }?.asBoolean == true || effects.any { it in ALTERNATE_FRAMES }
    }

    /** A card's `relatedCards.tokens` (token printing ids); a token's `relatedCards.reverseRelated` (and the older
     * top-level `reverseRelated`): the names of the cards that make it, lower case. Lenient, like [searchTraits]. */
    private fun relatedTokens(json: JsonObject, token: Boolean): List<String> {
        fun strings(element: JsonElement?) = element?.takeIf { it.isJsonArray }?.asJsonArray
            ?.filter { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.map { it.asString }.orEmpty()
        val related = json.get("relatedCards")?.takeIf { it.isJsonObject }?.asJsonObject
        return if (token) (strings(related?.get("reverseRelated")) + strings(json.get("reverseRelated")))
            .filter { it.length in 1..256 }.map { it.lowercase(java.util.Locale.ROOT) }.distinct().take(2000)
        else strings(related?.get("tokens")).filter { runCatching { UUID.fromString(it).toString() == it }.getOrDefault(false) }
            .distinct().take(64)
    }

    companion object {
        /** Reminder text with the space before it. */
        private val REMINDER = Regex("""\s*\([^)]*\)""")
        private val SPACES = Regex("""\s+""")
        /** MTGJSON `frameEffects` of the frames that leave reminder text out ([alternateFrame]). */
        private val ALTERNATE_FRAMES = setOf("showcase", "extendedart", "inverted")

        /** [text] without its reminder text: each line's, and a line of reminder text only left out. */
        private fun withoutReminders(text: String): String = text.lines().map { it.replace(REMINDER, "").trim() }.filter { it.isNotEmpty() }
            .joinToString("\n")

        // Exhaustive consumers: DeckImportResolver, DeckSavePlan/DeckEditorSource, card inspection,
        // CatalogIndex aliases/token search and ArtworkReference; flavorName and faceFlavorName: the name a printing
        // gives its card where it is printed under another (shown, and found by imports and search; the rules read the
        // Oracle name). Never retain unrelated provider data.
        val retainedFields = setOf("uuid", "name", "setCode", "number", "language", "side", "otherFaceIds",
            "faceName", "flavorName", "faceFlavorName", "layout", "type", "manaCost", "text", "power", "toughness", "loyalty",
            "defense", "colors", "availability", "isOnlineOnly", "isPromo")
        fun retainedRecord(json: JsonObject): JsonObject = JsonObject().apply {
            retainedFields.forEach { key -> json.get(key)?.let { add(key, it) } }
            json.get("identifiers")?.let { ids ->
                if (ids.isJsonNull) add("identifiers", ids)
                else add("identifiers", JsonObject().apply {
                    listOf("scryfallId", "scryfallOracleId").forEach { key -> ids.asJsonObject.get(key)?.let { add(key, it) } }
                })
            }
        }
    }

    private fun uuid(value: String): String { check(UUID.fromString(value).toString() == value); return value }
    private fun string(json: JsonObject, key: String, required: Boolean = false): String {
        val element = json.get(key)
        if (element == null || element.isJsonNull) { check(!required); return "" }
        check(element.isJsonPrimitive && element.asJsonPrimitive.isString)
        return element.asString.also { check(!required || it.isNotEmpty()) }
    }

    private inline fun objectFields(reader: JsonReader, visit: (String) -> Unit) {
        reader.beginObject()
        val keys = HashSet<String>()
        while (reader.hasNext()) {
            val key = reader.nextName()
            check(key.length <= 1024 && keys.size < 100_000 && keys.add(key))
            visit(key)
        }
        reader.endObject()
    }

    private fun value(reader: JsonReader, depth: Int, budget: IntArray): JsonElement {
        check(depth <= 32)
        budget[0] += 8
        if (budget[0] > recordBytes && budget.size > 1) {
            budget[1] = 1
            reader.skipValue()
            return JsonNull.INSTANCE
        }
        check(budget[0] <= recordBytes)
        return when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> JsonObject().apply {
                objectFields(reader) { key ->
                    budget[0] += key.toByteArray(Charsets.UTF_8).size
                    add(key, value(reader, depth + 1, budget))
                }
            }
            JsonToken.BEGIN_ARRAY -> JsonArray().apply {
                reader.beginArray()
                while (reader.hasNext()) add(value(reader, depth + 1, budget))
                reader.endArray()
            }
            JsonToken.STRING, JsonToken.NUMBER -> {
                val number = reader.peek() == JsonToken.NUMBER
                val text = reader.nextString()
                val size = text.toByteArray(Charsets.UTF_8).size
                if (budget.size > 1 && (size > fieldBytes || budget[0] + size > recordBytes)) {
                    budget[1] = 1
                    budget[0] = recordBytes
                    return JsonNull.INSTANCE
                }
                check(size <= fieldBytes)
                budget[0] += size
                check(budget[0] <= recordBytes)
                if (number) JsonParser.parseString(text) else JsonPrimitive(text)
            }
            JsonToken.BOOLEAN -> JsonPrimitive(reader.nextBoolean())
            JsonToken.NULL -> { reader.nextNull(); JsonNull.INSTANCE }
            else -> error("Invalid JSON value")
        }
    }

    private fun skip(reader: JsonReader, depth: Int) {
        check(depth <= 32)
        when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> objectFields(reader) { skip(reader, depth + 1) }
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray(); while (reader.hasNext()) skip(reader, depth + 1); reader.endArray()
            }
            JsonToken.STRING, JsonToken.NUMBER -> check(reader.nextString().toByteArray(Charsets.UTF_8).size <= fieldBytes)
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.NULL -> reader.nextNull()
            else -> error("Invalid JSON value")
        }
    }
}

/** Drain oversized strings without letting Gson allocate them. Keep a prefix guaranteed to exceed
 * the decoded field budget (a JSON escape uses at most six characters), so value() rejects the
 * entire record, never stores truncated data, and can continue at the next record. Validate the
 * discarded tail too: malformed escapes, control characters and unterminated strings remain fatal.
 */
class BoundedJsonText(reader: java.io.Reader, fieldBytes: Int) : java.io.FilterReader(reader) {
    private val maximum = 6L * fieldBytes + 6
    private var quoted = false
    private var escaped = false
    private var unicode = 0
    private var characters = 0L
    private var dropping = false
    override fun read(bytes: CharArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (true) {
            val read = super.read(bytes, offset, length)
            if (read < 0) { check(!quoted) { "Unterminated JSON string" }; return -1 }
            var written = 0
            for (index in offset until offset + read) {
                val char = bytes[index]
                if (!quoted) {
                    if (char == '"') { quoted = true; characters = 0; dropping = false }
                    bytes[offset + written++] = char
                    continue
                }
                val keep = !dropping
                when {
                    unicode > 0 -> { check(char in '0'..'9' || char in 'a'..'f' || char in 'A'..'F'); unicode-- }
                    escaped -> {
                        check(char in "\"\\/bfnrtu") { "Invalid JSON escape" }
                        if (char == 'u') unicode = 4
                        escaped = false
                    }
                    char == '\\' -> escaped = true
                    char == '"' -> {
                        quoted = false
                        bytes[offset + written++] = char
                        continue
                    }
                    else -> check(char >= ' ') { "Invalid JSON control character" }
                }
                if (keep) bytes[offset + written++] = char
                // Never cut an escape in half, or the retained prefix would not be valid JSON.
                if (++characters >= maximum && !escaped && unicode == 0) dropping = true
            }
            if (written > 0) return written
        }
    }
}
