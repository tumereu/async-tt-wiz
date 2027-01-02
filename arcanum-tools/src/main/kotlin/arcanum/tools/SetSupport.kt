package arcanum.tools

import arcanum.engine.CardSupport
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import com.google.gson.JsonObject
import kotlin.system.exitProcess

/**
 * Checks that the parser and engine play every card of each supported set (`supported-sets.txt` beside this class)
 * fully by the rules: each card's faces are read from the pinned MTGJSON AllPrintings file ([PinnedMtgJson]) as a host's
 * card data gives them ([OracleParser.layout], [OracleParser.parseCard]) and [CardSupport.manualParts] must find nothing left
 * to the players, the check a host makes to say "this card is supported". Un-cards, online-only and rebalanced printings
 * are skipped, except the online-only cards of a set that has nothing else (Through the Omenpaths, an Arena set of
 * paper cards under other names, listed on purpose); reprints of one card (one oracle id) are checked once. Prints every unsupported card with the parts left
 * to the players and exits with 1 when there is any. Also checks that every rules word the cards print has its rules reminder
 * ([glossaryGaps]), listing the gaps and exiting with 1 when there is any. Args: [set codes, comma-separated, supported
 * sets or [CardList]s; default every supported set].
 */
fun main(args: Array<String>) {
    val supported = supportedSets()
    val wanted = args.getOrNull(0)?.split(',')?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }.orEmpty()
    val unknown = wanted.filter { it !in supported && !CardList.file(it).isFile }
    require(unknown.isEmpty()) { "Not in supported-sets.txt and no card list: ${unknown.joinToString()}" }
    val codes = wanted.ifEmpty { supported.keys.toList() }
    val results = HashMap<String, Pair<Int, List<Pair<String, List<String>>>>>()
    val glossary = LinkedHashMap<String, List<String>>()
    val wordless = LinkedHashMap<String, List<String>>()
    val version = forEachPinnedSet(codes) { code, records ->
        val cards = setCards(records, keepOnline = onlineSet(records))
        results[code] = cards.size to cards.mapNotNull { card -> card.handParts().takeIf { it.isNotEmpty() }?.let { card.name to it } }
        cards.forEach { card -> glossaryGaps(card.faces, card.keywordsRead()).takeIf { it.isNotEmpty() }?.let { glossary.putIfAbsent(card.name, it) } }
        cards.forEach { card -> card.wordless().takeIf { it.isNotEmpty() }?.let { wordless.putIfAbsent(card.name, it) } }
    }
    var failed = 0
    var total = 0
    for (code in codes) {
        val (count, unsupported) = results.getValue(code)
        total += count
        failed += unsupported.size
        println("$code ${supported[code] ?: "(card list)"}: $count cards, ${unsupported.size} unsupported")
        unsupported.forEach { (name, parts) -> println("  $name\n" + parts.joinToString("\n") { "    - $it" }) }
    }
    println("$total cards in ${codes.size} sets, $failed unsupported (MTGJSON $version)")
    // The rules reminders: every rules word these cards print has its plain-words explanation (glossaryGaps)
    println("Rules glossary: ${glossary.size} cards print rules words without an explanation or out of its reach")
    glossary.forEach { (name, gaps) -> println("  $name\n" + gaps.joinToString("\n") { "    - $it" }) }
    // The words of abilities inside abilities (an Equipment's quoted grant, a token's): none shows a stand-in (wordlessAbilities)
    println("Ability words: ${wordless.size} cards have an ability inside an ability without its words")
    wordless.forEach { (name, gaps) -> println("  $name\n" + gaps.joinToString("\n") { "    - $it" }) }
    if (failed > 0 || glossary.isNotEmpty() || wordless.isNotEmpty()) exitProcess(1)
}

/** The supported sets in file order: code → name. */
internal fun supportedSets(): Map<String, String> {
    val text = checkNotNull(object {}.javaClass.getResource("/arcanum/tools/supported-sets.txt")) { "supported-sets.txt missing" }.readText()
    return text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        .associate { it.substringBefore(' ') to it.substringAfter(' ', "").trim() }
}

/** The cards supported one by one (`supported-cards.txt` beside this class), by name: a whole name or a front face's. */
internal fun supportedCards(): Set<String> = supportedCardLists().keys

/** The names of [supportedCards], each with the comment of the list it's on. */
internal fun supportedCardLists(): Map<String, String> {
    val text = checkNotNull(object {}.javaClass.getResource("/arcanum/tools/supported-cards.txt")) { "supported-cards.txt missing" }.readText()
    return supportedCardLists(text.lines())
}

/** Each card name in [lines] with the comment lines just above its list, as one text; a blank line ends a comment. A name on
 * two lists keeps the first one's. */
internal fun supportedCardLists(lines: List<String>): Map<String, String> {
    val names = LinkedHashMap<String, String>()
    val comment = ArrayList<String>()
    var open = false // whether the comment goes on with the next comment line
    for (line in lines.map { it.trim() }) when {
        line.startsWith("#") -> {
            if (!open) comment.clear()
            comment += line.removePrefix("#").trim()
            open = true
        }
        else -> {
            open = false
            if (line.isNotEmpty()) names.putIfAbsent(line, comment.joinToString(" "))
        }
    }
    return names
}

/** One card of a set: its card-data layout and its faces' records in printed order. */
internal class SetCard(val name: String, val layout: String, val faces: List<JsonObject>) {
    /** The parts of the card the engine leaves to the players, as a host reads its card data (empty: supported). */
    fun handParts(): List<String> {
        val printed = faces.map(::oracleCard)
        val layout = OracleParser.layout(layout, printed) ?: return listOf("unreadable: faces of layout $layout")
        val definition = try {
            OracleParser.parseCard(layout, printed)
        } catch (e: RuntimeException) {
            return listOf("unreadable: ${e.message ?: e::class.simpleName}") // printed values the parser can't read
        }
        return CardSupport.manualParts(definition)
    }

    /** The abilities inside the card's abilities without words of their own ([wordlessAbilities]); none when it can't read it. */
    fun wordless(): List<String> {
        val printed = faces.map(::oracleCard)
        val layout = OracleParser.layout(layout, printed) ?: return emptyList()
        val definition = try { OracleParser.parseCard(layout, printed) } catch (e: RuntimeException) { return emptyList() }
        return wordlessAbilities(definition)
    }

    /** The keywords the parser reads on the card ([keywordsRead]); none when it can't read it (handParts says so). */
    fun keywordsRead(): Set<String> {
        val printed = faces.map(::oracleCard)
        val layout = OracleParser.layout(layout, printed) ?: return emptySet()
        val definition = try { OracleParser.parseCard(layout, printed) } catch (e: RuntimeException) { return emptySet() }
        return keywordsRead(definition)
    }
}

/** A face's printed values as a host's card data gives them to the parser. */
internal fun oracleCard(record: JsonObject): OracleCard {
    fun field(key: String) = record.get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    return OracleCard(
        name = field("faceName").ifBlank { field("name") },
        manaCost = field("manaCost").ifBlank { null },
        typeLine = field("type"),
        text = field("text"),
        power = field("power").ifBlank { null },
        toughness = field("toughness").ifBlank { null },
        loyalty = field("loyalty").ifBlank { null },
        defense = field("defense").ifBlank { null },
        colorIndicator = colorIndicator(record),
    )
}

/** A face's colour indicator (CR 204): its colours, when it has no mana cost. */
private fun colorIndicator(record: JsonObject): String? {
    if (record.get("manaCost")?.takeIf { it.isJsonPrimitive }?.asString?.isNotBlank() == true) return null
    return record.getAsJsonArray("colors")?.map { it.asString }?.filter { it.length == 1 && it in "WUBRG" }?.distinct()
        ?.sortedBy { "WUBRG".indexOf(it) }?.joinToString("")?.takeIf { it.isNotEmpty() }
}

/** The set's cards (its card records [cards]), once per oracle id (the first printing), skipping Un-cards, online-only
 * (unless [keepOnline]) and rebalanced printings. */
internal fun setCards(cards: List<JsonObject>, keepOnline: Boolean = false): List<SetCard> {
    val records = playableRecords(cards, keepOnline)
    val byId = records.associateBy { it.get("uuid").asString }
    val seen = HashSet<String>()
    return frontRecords(records).mapNotNull { card ->
        if (!seen.add(oracleId(card))) return@mapNotNull null
        SetCard(card.get("name").asString, card.get("layout")?.asString ?: "normal", printedFaces(card, byId))
    }
}

/** A set's card records without Un-cards, online-only (unless [keepOnline]) and rebalanced printings. */
internal fun playableRecords(cards: List<JsonObject>, keepOnline: Boolean = false): List<JsonObject> {
    val skipped = if (keepOnline) listOf("isFunny", "isRebalanced") else listOf("isFunny", "isOnlineOnly", "isRebalanced")
    return cards.filterNot { card -> skipped.any { card.get(it)?.asBoolean == true } }
}

/** Whether a set's card records [cards] are all online-only (a set only on Arena or MTGO, as Through the Omenpaths). */
internal fun onlineSet(cards: List<JsonObject>): Boolean = cards.isNotEmpty() && cards.all { it.get("isOnlineOnly")?.asBoolean == true }

/** The records that start a card: one-faced cards and front faces. */
internal fun frontRecords(records: List<JsonObject>): List<JsonObject> = records.filter { (it.get("side")?.asString ?: "") in setOf("", "a") }

/** What identifies a card across its printings. */
internal fun oracleId(card: JsonObject): String = card.getAsJsonObject("identifiers")?.get("scryfallOracleId")?.asString ?: card.get("name").asString

/** The records of [card]'s faces in printed order, from its set's records [byId]. */
internal fun printedFaces(card: JsonObject, byId: Map<String, JsonObject>): List<JsonObject> {
    val others = card.getAsJsonArray("otherFaceIds")?.mapNotNull { byId[it.asString] }.orEmpty()
    return (others + card).distinctBy { it.get("uuid").asString }
        .sortedWith(compareBy<JsonObject> { it.get("side")?.asString ?: "" }.thenBy { it.get("uuid").asString })
}
