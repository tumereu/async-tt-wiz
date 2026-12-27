package arcanum.tools

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Lists of single cards that set work handles like a set. Every card here is invented. */
class CardListTest {
    private val dir: File = createTempDirectory("card-list").toFile()

    @AfterTest fun clean() {
        dir.deleteRecursively()
    }

    private fun list(vararg lines: String) = CardList.parse("PLM", lines.toList())

    // ---- names.txt

    @Test fun commentsBlankLinesAndRepeatsDontCount() {
        val list = list("# The first cards", "Ploom Bear", "", "  Ploom Sword  ", "Ploom Bear")
        assertEquals(listOf("Ploom Bear", "Ploom Sword"), list.names)
        assertFalse(list.grouped)
    }

    @Test fun titlesStartGroupsAndARepeatStaysInItsFirst() {
        val list = list("== Bears", "Ploom Bear", "== Tools and halves", "Ploom Up // Ploom Down", "Ploom Bear", "== Nothing yet")
        assertTrue(list.grouped)
        assertEquals(listOf("Bears" to listOf("Ploom Bear"), "Tools and halves" to listOf("Ploom Up // Ploom Down"), "Nothing yet" to emptyList()),
            list.groups.map { it.title to it.names })
    }

    @Test fun aListWithoutNamesIsRefused() {
        assertFailsWith<CardListProblem> { list("# Nothing", "== Empty") }
    }

    // ---- The cards

    private fun card(name: String, uuid: String, text: String = "Draw a card.", side: String? = null, others: List<String> = emptyList(),
        layout: String = "normal", flag: String? = null) = JsonObject().apply {
        addProperty("name", name)
        addProperty("uuid", uuid)
        addProperty("layout", layout)
        addProperty("type", "Sorcery")
        addProperty("text", text)
        side?.let { addProperty("side", it) }
        flag?.let { addProperty(it, true) }
        if (others.isNotEmpty()) add("otherFaceIds", JsonArray().apply { others.forEach(::add) })
        add("identifiers", JsonObject().apply { addProperty("scryfallOracleId", "oracle-$name") })
    }

    private fun printings(vararg sets: Pair<String, List<JsonObject>>): File {
        val data = JsonObject()
        for ((code, cards) in sets) data.add(code, JsonObject().apply { add("cards", JsonArray().apply { cards.forEach(::add) }) })
        val root = JsonObject().apply {
            add("meta", JsonObject().apply { addProperty("version", "9.9.9") })
            add("data", data)
        }
        return File(dir, "AllPrintings.json").apply { writeText(root.toString()) }
    }

    private val file by lazy {
        printings(
            "AAA" to listOf(card("Ploom Bear", "bear-online", "Online.", flag = "isOnlineOnly"), card("Ploom Up // Ploom Up", "up-twice", "Twice.", side = "a", layout = "reversible_card")),
            "BBB" to listOf(card("Ploom Bear", "bear-1", "First."), card("Ploom Bear", "bear-2", "Second."),
                card("Ploom Up // Ploom Down", "down", "Down.", side = "b", others = listOf("up"), layout = "split"),
                card("Ploom Up // Ploom Down", "up", "Up.", side = "a", others = listOf("down"), layout = "split")),
            "CCC" to listOf(card("Ploom Bear", "bear-3", "Third."), card("Ploom Sword", "sword"), card("Ploom Oaf", "oaf"),
                card("Ploom Sword // Ploom Shield", "sword-half", "Half.", side = "a")),
        )
    }

    /** The cards [codes] give, as `name: texts` of their faces by code. */
    private fun read(codes: List<String>, vararg lists: CardList): Map<String, List<String>> {
        val read = LinkedHashMap<String, List<String>>()
        forEachSetOrList(file, codes, lists.toList()) { code, records ->
            read[code] = setCards(records).map { card -> "${card.name}: ${card.faces.joinToString(" / ") { it.get("text").asString }}" }
        }
        return read
    }

    @Test fun eachNameGivesItsFirstPlayablePaperPrintingInTheListsOrder() {
        assertEquals(listOf("Ploom Sword: Draw a card.", "Ploom Bear: First."), read(listOf("PLM"), list("Ploom Sword", "Ploom Bear")).getValue("PLM"))
    }

    @Test fun aCardOfTwoFacesIsNamedWholeOrByItsFront() {
        val both = listOf("Ploom Up // Ploom Down: Up. / Down.")
        assertEquals(both, read(listOf("PLM"), list("Ploom Up")).getValue("PLM"))
        assertEquals(both, read(listOf("PLM"), list("Ploom Up // Ploom Down")).getValue("PLM"))
        assertEquals(both, read(listOf("PLM"), list("Ploom Up", "Ploom Up // Ploom Down")).getValue("PLM"))
    }

    @Test fun everyNameWithoutACardIsListed() {
        val problem = assertFailsWith<CardListProblem> { read(listOf("PLM"), list("Ploom Bear", "Ploom Ghost", "Ploom Down")) }
        assertTrue("Ploom Ghost" in problem.message!! && "Ploom Down" in problem.message!!, problem.message)
        assertFalse("Ploom Bear" in problem.message!!, problem.message)
    }

    @Test fun setsAndListsAreReadInOnePass() {
        val read = read(listOf("PLM", "CCC"), list("Ploom Up"))
        assertEquals(setOf("PLM", "CCC"), read.keys)
        assertEquals(4, read.getValue("CCC").size)
        assertNull(read["BBB"])
    }

    @Test fun aSetsCodeCantBeAList() {
        val problem = assertFailsWith<CardListProblem> { read(listOf("BBB"), CardList.parse("BBB", listOf("Ploom Bear"))) }
        assertTrue("both a set" in problem.message!!, problem.message)
    }

    // ---- Chunks

    private fun planned(name: String, text: String = "Frobnicate the zorble.", repeat: Boolean = false): PlannedCard {
        val face = arcanum.parser.OracleCard(name, "{G}", "Creature — Elf", if (repeat) "" else text, "1", "1")
        return planCard(name, "normal", listOf(face), emptyList(), CoveredShapes(emptyMap()))
    }

    @Test fun eachGroupIsAChunkInTheListsOrder() {
        val list = list("== Tests", "Ploom Miner", "Ploom Oaf", "== Only repeats", "Ploom Plain", "== Unread", "Ploom Up", "Ploom Bear")
        val cards = listOf(planned("Ploom Bear"), planned("Ploom Plain", repeat = true), planned("Ploom Up // Ploom Down"),
            planned("Ploom Miner", "{T}: Add {G}."), planned("Ploom Oaf", repeat = true))
        val chunks = chunksOf(cards, list)
        assertEquals(listOf(Triple(1, "Tests", listOf("Ploom Miner")), Triple(2, "Unread", listOf("Ploom Up // Ploom Down", "Ploom Bear"))),
            chunks.map { Triple(it.number, it.theme, it.cards.map(PlannedCard::name)) })
        assertTrue(chunks[0].mechanical)
        val plan = SetPlanOutput("PLM", cards, RuleIndex(emptyList()), "", list)
        assertEquals(chunks.map { it.theme }, plan.chunks.map { it.theme })
        assertTrue(plan.chunkFile(plan.chunks[1]).startsWith("# Chunk 2: Unread\n2 cards, 2 unread\n"))
    }

    @Test fun aListWithoutGroupsIsChunkedAsASet() {
        val cards = (1..12).map { planned("Ploom $it") }
        val plan = SetPlanOutput("PLM", cards, RuleIndex(emptyList()), "", CardList.parse("PLM", cards.map { it.name }))
        assertEquals(chunksOf(cards, emptySet()).map { it.theme }, plan.chunks.map { it.theme })
    }
}
