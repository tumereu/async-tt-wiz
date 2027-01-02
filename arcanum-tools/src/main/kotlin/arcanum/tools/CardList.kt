package arcanum.tools

import com.google.gson.JsonObject
import java.io.File
import kotlin.system.exitProcess

/** The cards of a [CardList] under one `== Title` line ([title] null: before the first one, or a list without any). */
internal class CardGroup(val title: String?, val names: List<String>)

/**
 * A list of single cards, from any printings, that set work handles like a set: `set-plans/CODE/names.txt` ([file]) makes
 * CODE one. A name is a card's whole name (`A // B`) or its front face's.
 */
internal class CardList(val code: String, val groups: List<CardGroup>) {
    val names: List<String> get() = groups.flatMap { it.names }
    val grouped: Boolean get() = groups.any { it.title != null }

    /** Each name's card among [cards] (found by [namedCards]), in the list's order, once per card; a card of exactly that
     * name goes before one whose front face has it. Throws a [CardListProblem] naming every name without a card. */
    fun resolve(cards: Collection<SetCard>): List<SetCard> {
        val byName = cards.associateBy { it.name }
        val byFront = cards.reversed().associateBy { it.name.frontName() } // the first found wins
        val missing = names.filter { it !in byName && it !in byFront }
        if (missing.isNotEmpty()) throw CardListProblem("Names of the card list $code without a playable paper card in the pinned MTGJSON file:\n" +
            missing.joinToString("\n") { "  $it" })
        return names.map { byName[it] ?: byFront.getValue(it) }.distinctBy { it.name }
    }

    /** The groups with their cards of [cards], each card in the first group naming it; empty groups are left out. */
    fun <T> grouped(cards: List<T>, name: (T) -> String): List<Pair<String, List<T>>> {
        val byName = cards.associateBy(name)
        val byFront = cards.reversed().associateBy { name(it).frontName() }
        val placed = HashSet<String>()
        return groups.map { group ->
            (group.title ?: "cards without a group") to group.names.mapNotNull { byName[it] ?: byFront[it] }.filter { placed.add(name(it)) }
        }.filter { it.second.isNotEmpty() }
    }

    companion object {
        fun file(code: String): File = file(File(ParserToolPaths.setPlans, code))

        /** The names of the list planned in the folder [plan]. */
        fun file(plan: File): File = File(plan, "names.txt")

        /** The card list [code] names, or null when it has none (a set). */
        fun of(code: String): CardList? = file(code).takeIf { it.isFile }?.let { parse(code, it.readLines()) }

        /** One name per line, each once; blank lines and `#` comments don't count, `== Title` starts a group. */
        fun parse(code: String, lines: List<String>): CardList {
            val groups = ArrayList<Pair<String?, MutableList<String>>>()
            val seen = HashSet<String>()
            for (line in lines.map { it.trim() }) when {
                line.isEmpty() || line.startsWith("#") -> Unit
                line.startsWith("==") -> groups += line.removePrefix("==").trim() to ArrayList()
                seen.add(line) -> {
                    if (groups.isEmpty()) groups += null to ArrayList()
                    groups.last().second += line
                }
            }
            if (seen.isEmpty()) throw CardListProblem("The card list $code names no cards.")
            return CardList(code, groups.map { (title, names) -> CardGroup(title, names) })
        }
    }
}

/** Why a card list can't be used; the tools stop with its message ([orStop]). */
internal class CardListProblem(message: String) : IllegalStateException(message)

/** [block], or the tool stopped with one plain message on a [CardListProblem]. */
internal fun <T> orStop(block: () -> T): T = try {
    block()
} catch (e: CardListProblem) {
    System.err.println(e.message)
    exitProcess(2)
}

private fun String.frontName() = substringBefore(" // ")

/** The playable paper cards among one set's records [cards] that [wanted] names, whole or by their front face. */
internal fun namedCards(cards: List<JsonObject>, wanted: Set<String>): List<SetCard> {
    val records = playableRecords(cards)
    val named = frontRecords(records).filter { record -> record.get("name").asString.let { it in wanted || it.frontName() in wanted } }
    if (named.isEmpty()) return emptyList()
    val byId = records.associateBy { it.get("uuid").asString }
    return named.map { SetCard(it.get("name").asString, it.get("layout")?.asString ?: "normal", printedFaces(it, byId)) }
}

/** Collects the first playable paper printing of [lists]' cards from sets given one by one in the pinned file's order. */
internal class CardListReader(private val lists: List<CardList>) {
    private val codes = lists.map { it.code }.toSet()
    private val wanted = lists.flatMap { it.names }.toSet()
    private val found = LinkedHashMap<String, SetCard>()

    fun read(set: SetRecords) {
        if (lists.isEmpty()) return
        if (set.code in codes) throw CardListProblem("${set.code} is both a set in the pinned MTGJSON file and a card list (${CardList.file(set.code)}): rename the list's folder.")
        // Not a printing in a layout with no playable card of its own (a reversible one prints its card twice).
        namedCards(set.cards, wanted).filter { it.layout !in EXCLUDED_LAYOUTS }.forEach { found.putIfAbsent(it.name, it) }
    }

    fun cards(list: CardList): List<SetCard> = list.resolve(found.values)
}
