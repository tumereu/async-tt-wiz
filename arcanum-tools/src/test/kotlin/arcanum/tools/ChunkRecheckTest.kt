package arcanum.tools

import arcanum.parser.OracleCard
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `set-work/bin/chunk-recheck.py` on plans as the planner writes them. Every card here is invented. */
class ChunkRecheckTest {
    private val plans = kotlin.io.path.createTempDirectory().toFile()
    private val supported = File(plans, "supported-cards.txt").apply { writeText("# What this is.\n\n# The Ploom Cube.\n") }

    @AfterTest fun clean() { plans.deleteRecursively() }

    /** A plan of cards named [names], as a card list of one group: all in chunk 1 unless [elsewhere] has them; [started]: with a base snapshot. */
    private fun plan(code: String, vararg names: String, started: Boolean = false, elsewhere: Elsewhere = Elsewhere()): File {
        val cards = names.map { name ->
            val text = if (name.endsWith("Riddle")) "Frobnicate the zorble." else "{T}: Add {G}."
            planCard(name, "normal", listOf(OracleCard(name, "{1}{G}", "Creature — Elf", text, "2", "2")), emptyList(), CoveredShapes(emptyMap()), elsewhere)
        }
        val dir = File(plans, code).apply { mkdirs() }
        SetPlanOutput(code, cards, RuleIndex(emptyList()), "", CardList(code, listOf(CardGroup("All", names.toList())))).writeTo(dir)
        if (started) File(dir, "parser-base.snapshot").writeText("")
        return dir
    }

    private fun recheck(code: String, chunk: String = "01"): String {
        val process = ProcessBuilder("python3", "-I", File("set-work/bin/chunk-recheck.py").path, code, chunk, "--plans", plans.path, "--supported", supported.path)
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.waitFor(), output)
        return output
    }

    private fun cards(plan: File) = File(plan, "chunks/01.md").readLines().filter { it.startsWith("## ") }.map { it.removePrefix("## ") }
    private fun row(plan: File, card: String) = File(plan, "plan.tsv").readLines().single { it.startsWith("$card\t") }.split('\t').drop(1).take(2)

    @Test fun nothingChangesWithoutOverlap() {
        val own = plan("AAA", "Ploom Warden", "Ploom Riddle")
        plan("BBB", "Ploom Elder", started = true)
        val before = File(own, "chunks/01.md").readText()
        assertTrue("no card of it" in recheck("AAA"))
        assertEquals(before, File(own, "chunks/01.md").readText())
    }

    @Test fun aCardSupportedSincePlanningLeavesAndSaysWhere() {
        val own = plan("AAA", "Ploom Warden", "Ploom Elder", "Ploom Riddle")
        supported.appendText("Ploom Warden\nPloom Riddle\n")
        val output = recheck("AAA")
        assertTrue("Ploom Warden: SUPPORTED, The Ploom Cube." in output && "2 of 3 cards left out, 1 to do" in output, output)
        assertEquals(listOf("Ploom Elder"), cards(own))
        val chunk = File(own, "chunks/01.md").readText()
        assertTrue("\n1 cards, 0 unread" in chunk && "Ploom Warden: SUPPORTED, The Ploom Cube." in chunk, chunk)
        assertEquals(listOf("SUPPORTED", "The Ploom Cube."), row(own, "Ploom Warden"))
        assertTrue("Ploom Warden" in File(own, "coordinator-log.md").readText())
    }

    @Test fun aListedCardThatDoesNotPlayStays() {
        supported.appendText("Ploom Riddle\n")
        val own = plan("AAA", "Ploom Riddle", elsewhere = Elsewhere(supported = mapOf("Ploom Riddle" to "The Ploom Cube.")))
        recheck("AAA")
        assertEquals(listOf("Ploom Riddle"), cards(own))
    }

    @Test fun theFirstPlanToStartKeepsACard() {
        val first = plan("AAA", "Ploom Warden", "Ploom Elder", started = true)
        val second = plan("BBB", "Ploom Warden", "Ploom Scout")
        recheck("AAA")
        assertEquals(listOf("Ploom Elder", "Ploom Warden"), cards(first).sorted(), "BBB hasn't started")
        File(second, "parser-base.snapshot").writeText("")
        recheck("BBB")
        assertEquals(listOf("Ploom Scout"), cards(second))
        assertEquals(listOf("COMES", "comes with AAA, chunk 01"), row(second, "Ploom Warden"))
        recheck("AAA")
        assertTrue("Ploom Warden" in cards(first), "BBB gave it up, so nobody else has it")
    }

    @Test fun aCardLeavesEveryChunkFileOfThePlan() {
        val own = plan("AAA", "Ploom Warden", "Ploom Elder")
        File(own, "chunks/01.md").copyTo(File(own, "chunks/01a.md"))
        plan("BBB", "Ploom Warden", started = true)
        recheck("AAA", "01a")
        assertEquals(listOf("Ploom Elder"), cards(own), "the whole chunk's file, which its parts came from")
        assertFalse("## Ploom Warden" in File(own, "chunks/01a.md").readText())
    }

    @Test fun aSupportedSetsCardLeaves() {
        val own = plan("AAA", "Ploom Warden", "Ploom Elder", "Ploom Scout", "Ploom Ghost")
        File(plan("BBB", "Ploom Warden"), "DONE").writeText("x")
        printings("CCC Third Set" to "Ploom Elder", "AAA Own Set" to "Ploom Scout").writeTo(plans)
        recheck("AAA")
        assertEquals(listOf("Ploom Scout", "Ploom Ghost"), cards(own), "its own printing doesn't count")
        assertEquals(listOf("SUPPORTED", "done with BBB"), row(own, "Ploom Warden"))
        assertEquals(listOf("SUPPORTED", "printed in CCC Third Set, a supported set"), row(own, "Ploom Elder"))
    }

    @Test fun aSupportedSetsCardThatDoesNotPlayStays() {
        val printings = printings("CCC Third Set" to "Ploom Riddle")
        val own = plan("AAA", "Ploom Riddle", elsewhere = Elsewhere(printings = printings))
        printings.writeTo(plans)
        recheck("AAA")
        assertEquals(listOf("Ploom Riddle"), cards(own))
    }

    /** Supported sets (code and name) with a card each. */
    private fun printings(vararg cards: Pair<String, String>) = SupportedPrintings().apply {
        cards.forEach { (set, card) -> add(set.substringBefore(' '), set.substringAfter(' '), listOf(printedRecord(card))) }
    }
}

/** A card record as MTGJSON has it, as far as the tools read it here. */
internal fun printedRecord(name: String, vararg flags: String) = com.google.gson.JsonObject().apply {
    addProperty("name", name)
    addProperty("uuid", name)
    flags.forEach { addProperty(it, true) }
}
