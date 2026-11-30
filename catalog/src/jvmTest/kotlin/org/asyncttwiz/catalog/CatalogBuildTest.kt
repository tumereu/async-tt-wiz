package org.asyncttwiz.catalog

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.asyncttwiz.protocol.DeckJson
import org.asyncttwiz.protocol.DeckValidation
import org.asyncttwiz.protocol.RandomV1
import org.asyncttwiz.protocol.SetBoosters
import org.asyncttwiz.protocol.SetCardRarity

/** The card catalog built from the invented test cards (tests/fixtures/card-catalog), SYS-081. */
class CatalogBuildTest {
    private val fixtures = File(System.getProperty("catalog.fixture") ?: "../tests/fixtures/card-catalog")
    private val allPrintings = File(fixtures, "AllPrintings.json")

    private fun lines(name: String) = File(fixtures, name).readLines().filter { it.isNotBlank() && !it.startsWith("#") }

    private fun build(cards: Set<String> = lines("supported-cards.txt").toSet()): CatalogBuilder.Built =
        CatalogBuilder(lines("supported-sets.txt").map { it.substringBefore(' ') }.toSet(), cards).build { allPrintings.inputStream() }

    private val catalog by lazy { build().catalog }

    private fun face(name: String) = catalog.faces.single { it.name == name }

    // SYS-081
    @Test fun `the catalog holds every English printing, each face once, the set list and the draftable sets' recipes`() {
        assertEquals("5.3.0+20261031", catalog.header.mtgjsonVersion)
        // E2E and M21: the e2e and server tests' cards (TestCards)
        assertEquals(listOf("BAD", "BON", "DCK", "E2E", "M21", "OFF", "TST", "TWL"), catalog.sets.map { it.code })
        // Test Bear is printed in TST and OFF: one face, two printings; the Japanese printing is left out
        val bear = face("Test Bear")
        assertEquals(setOf("TST", "OFF"), catalog.printings.filter { catalog.faces[it.face] == bear }.map { it.set }.toSet())
        assertEquals(1, catalog.printings.count { catalog.faces[it.face].name == "Plain Bear" })
        assertEquals(listOf("G"), bear.identity)
        assertEquals("Creature — Bear", bear.type)
        assertTrue(bear.legal and (1L shl catalog.header.formats.indexOf("modern")) != 0L)
        assertEquals(0L, bear.legal and (1L shl catalog.header.formats.indexOf("pauper")))
        val knight = catalog.printings.single { catalog.faces[it.face].name == "Test Knight" }
        assertEquals("rare", knight.rarity)
        assertNotNull(knight.scryfall)
        // LOB-125: a card's tokens and a token's makers
        val token = catalog.printings.single { it.token && it.set == "TST" }
        assertEquals(listOf(token.id), catalog.printings.single { catalog.faces[it.face].name == "Test Caller" }.tokens)
        assertEquals(listOf("test caller"), token.makers)
        // DRF-088's kinds of set; only draftable sets keep a recipe
        assertEquals(listOf("BAD", "BON", "OFF", "TST", "TWL"), catalog.sets.filter { it.draftable }.map { it.code })
        assertEquals(listOf("BAD", "BON", "TST", "TWL"), catalog.recipes.map { it.set })
        assertEquals(catalog.header.faces, catalog.faces.size)
        assertEquals(catalog.header.printings, catalog.printings.size)
    }

    // DRF-088, DRF-176: a set record carries MTGJSON's keyruneCode, the Keyrune set symbol the app draws
    @Test fun `a set record carries its Keyrune symbol code`() {
        assertEquals("TST", catalog.set.getValue("TST").keyrune)
        assertEquals("DEFAULT", catalog.set.getValue("OFF").keyrune, "MTGJSON's code, not the set's own")
        assertEquals("", catalog.set.getValue("E2E").keyrune, "none given")
        val line = CardCatalogFormat.encode(catalog.set.getValue("TST"))
        assertTrue("\"keyrune\":\"TST\"" in line, line)
        assertEquals(catalog.set.getValue("TST"), CardCatalogFormat.decode(line))
    }

    // SYS-082, SYS-204: a card is supported when it is in a listed set or on the single-card list, and nothing of it is left to the players
    @Test fun `the support marks follow the lists and what Automatum leaves to the players`() {
        assertTrue(face("Test Bear").automatum, "in a listed set")
        assertTrue(face("Listed Lone").automatum, "on the single-card list")
        assertFalse(face("Plain Bear").automatum, "neither")
        assertFalse(face("Glorp Wizard").automatum, "listed, but its text can't be read")
        assertFalse(catalog.faces.single { it.name == "Elemental" }.automatum, "tokens carry no mark")
        val sets = catalog.set
        assertTrue(sets.getValue("TST").automatum)
        assertTrue(sets.getValue("TWL").automatum, "a meld pair whose result packs never hold")
        assertFalse(sets.getValue("BAD").automatum)
        assertEquals(listOf("Glorp Wizard"), sets.getValue("BAD").unsupported)
        assertEquals(listOf("Plain Bear"), sets.getValue("OFF").unsupported)
        assertFalse(sets.getValue("DCK").automatum, "not a kind of set that is drafted")
        val built = build()
        // Odd Relic: the e2e tests' card Automatum can't play (UnsupportedPodSourceTest)
        assertEquals(listOf("Glorp Wizard", "Odd Relic"), built.listed.filter { it.parts.isNotEmpty() }.map { it.name }.sorted())
        assertEquals(listOf("Nobody Here"), build(setOf("Listed Lone", "Nobody Here")).unknownNames)
    }

    // LOB-150, TBL-138, TBL-197: a printing that gives the card another name (MTGJSON flavorName, faceFlavorName per face) keeps it
    // beside the Oracle name; the card's face, and so what the rules read, stays the Oracle card's
    @Test fun `a printing under another name keeps its printed name, each face's too`() {
        val lance = catalog.printings.single { it.flavorName == "Thunder Lance" }
        val bolt = catalog.printings.single { it.set == "TST" && catalog.faces[it.face].name == "Test Bolt" }
        assertEquals(bolt.face, lance.face, "one face shared with the card's other printings")
        assertEquals("", bolt.flavorName)
        val definition = CatalogCards.definition(catalog, lance)
        assertEquals("Test Bolt", definition.name)
        assertEquals("Test Bolt", definition.faces.single().name)
        assertEquals("Thunder Lance", definition.faces.single().printedName)
        assertEquals("Thunder Lance", definition.shownName)
        assertTrue(DeckValidation.definition(definition))
        assertNull(CatalogCards.definition(catalog, bolt).faces.single().printedName, "an ordinary printing has none")
        assertFalse("printedName" in DeckJson.canonical(CatalogCards.definition(catalog, bolt)), "nor any field for it: digests stay")

        val hiker = catalog.printings.single { it.faceFlavorName == "Morning Hiker" }
        assertEquals("Morning Hiker // Evening Prowler", hiker.flavorName)
        val dfc = CatalogCards.definition(catalog, hiker)
        assertEquals("Dawnward Scout // Duskward Stalker", dfc.name)
        assertEquals(listOf("Dawnward Scout", "Duskward Stalker"), dfc.faces.map { it.name })
        assertEquals(listOf("Morning Hiker", "Evening Prowler"), dfc.faces.map { it.printedName })
        assertEquals("Morning Hiker // Evening Prowler", dfc.shownName)
        assertTrue(DeckValidation.definition(dfc))
        // The record the app keeps carries both names, and the catalog line reads back whole
        val record = CatalogCards.sourceRecord(hiker, catalog.faces[hiker.face])
        assertEquals("Morning Hiker // Evening Prowler", record["flavorName"]?.toString()?.trim('"'))
        assertEquals("Morning Hiker", record["faceFlavorName"]?.toString()?.trim('"'))
        assertEquals(hiker, CardCatalogFormat.decode(CardCatalogFormat.encode(hiker)))
        assertFalse("flavorName" in CardCatalogFormat.encode(bolt), "left out when empty")
    }

    // LOB-150, TBL-138: a card of several faces whose faces print other names only as MTGJSON's facePrintedName, without a
    // faceFlavorName (Through the Omenpaths' double-faced mythics, owner 2026-11-25), keeps them as its printed names
    @Test fun `faces printed under other names only per face keep them as their printed names`() {
        val omenpaths = CatalogBuilder(lines("supported-sets.txt").map { it.substringBefore(' ') }.toSet(), lines("supported-cards.txt").toSet())
            .build { TestOmenpaths.allPrintings(fixtures).inputStream() }.catalog
        val front = omenpaths.printing.getValue(TestOmenpaths.FRONT)
        val back = omenpaths.printing.getValue(TestOmenpaths.BACK)
        assertEquals("Veyra, Thread Weaver", front.faceFlavorName)
        assertEquals("Veyra, Loom Ascendant", back.faceFlavorName)
        assertEquals("Veyra, Thread Weaver // Veyra, Loom Ascendant", front.flavorName)
        assertEquals(front.flavorName, back.flavorName)
        val definition = CatalogCards.definition(omenpaths, front)
        assertEquals("Lena Marsh // Crimson Wisp", definition.name, "the rules read the Oracle names")
        assertEquals(listOf("Veyra, Thread Weaver", "Veyra, Loom Ascendant"), definition.faces.map { it.printedName })
        assertEquals("Veyra, Thread Weaver // Veyra, Loom Ascendant", definition.shownName)
        assertTrue(DeckValidation.definition(definition))
        assertEquals("", omenpaths.printing.getValue(TestOmenpaths.LANTERN).flavorName, "a card printed under its own name has none")
        // A face with a faceFlavorName keeps that one (Morning Hiker), and the other test cards are as before
        assertEquals("Morning Hiker", omenpaths.printings.single { it.faceFlavorName == "Morning Hiker" }.faceFlavorName)
        assertEquals(catalog.printings, omenpaths.printings.filter { it.set != "OMN" })
    }

    // DRF-090 (owner 2026-11-25): a set sold only on Arena (Through the Omenpaths) follows its Arena Booster recipe
    @Test fun `a set with only an Arena Booster follows it`() {
        val omenpaths = CatalogBuilder(lines("supported-sets.txt").map { it.substringBefore(' ') }.toSet(), lines("supported-cards.txt").toSet())
            .build { TestOmenpaths.allPrintings(fixtures).inputStream() }.catalog
        val recipe = omenpaths.recipe.getValue("OMN")
        assertEquals("arena", recipe.name)
        assertEquals(setOf("common", "rareMythic"), recipe.sheets.keys)
        val source = assertNotNull(CatalogSetSources.build(omenpaths, "OMN"))
        assertTrue(CatalogSetSources.validate(source.snapshot).isEmpty())
        val pack = SetBoosters.generate(source.snapshot, 1, RandomV1.encodeSeed(ByteArray(32) { 7 })).single().cards
        val names = source.definitions.associate { it.digest to it.definition.name }
        assertEquals(3, pack.size)
        assertEquals(1, pack.count { names.getValue(it.definition) == "Lena Marsh // Crimson Wisp" }, "its mythic slot: $pack")
    }

    // TBL-209 (owner 2026-11-21, E6: the reminders follow what the shown printing prints): a printing whose printed text (MTGJSON
    // originalText) is its Oracle text without its reminder text keeps it, on its card data and its record; one printed as the
    // Oracle text, or worded otherwise, keeps none
    @Test fun `a printing that leaves out reminder text keeps its printed text`() {
        val gulls = catalog.printings.filter { it.set == "DCK" && catalog.faces[it.face].name == "Test Gull" }.associateBy { it.number }
        assertEquals("Flying\nWard {1}", gulls.getValue("5").printedText)
        assertEquals("", gulls.getValue("4").printedText, "printed as its Oracle text")
        assertEquals("", gulls.getValue("6").printedText, "an old wording: the Oracle text's words stand")
        assertEquals(setOf(gulls.getValue("4").face), gulls.values.map { it.face }.toSet(), "one face for all three")
        val retro = CatalogCards.definition(catalog, gulls.getValue("5"))
        assertEquals("Flying\nWard {1}", retro.faces.single().printedText)
        assertTrue(retro.faces.single().rulesText.startsWith("Flying\nWard {1} (Whenever"), "the rules read the Oracle text")
        assertTrue(DeckValidation.definition(retro))
        assertNull(CatalogCards.definition(catalog, gulls.getValue("4")).faces.single().printedText)
        assertFalse("printedText" in DeckJson.canonical(CatalogCards.definition(catalog, gulls.getValue("4"))), "no field for it: digests stay")
        val record = CatalogCards.sourceRecord(gulls.getValue("5"), catalog.faces[gulls.getValue("5").face])
        assertEquals("Flying\nWard {1}", record["originalText"]?.let { (it as kotlinx.serialization.json.JsonPrimitive).content })
        assertEquals(gulls.getValue("5"), CardCatalogFormat.decode(CardCatalogFormat.encode(gulls.getValue("5"))))
        assertFalse("printedText" in CardCatalogFormat.encode(gulls.getValue("4")), "left out when empty")
    }

    // TBL-209 (playtest 2026-11-30: a borderless showcase printing had no Sneak chip; MTGJSON gives no originalText for the newer
    // sets): a printing in an alternate frame without an originalText counts as leaving out its Oracle text's reminder text, as
    // does one worded otherwise that prints no reminder text; one in the regular frame, or whose originalText gives the reminder,
    // keeps none
    @Test fun `an alternate frame or an old wording without reminder text leaves it out`() {
        val root = com.google.gson.JsonParser.parseString(allPrintings.readText()).asJsonObject
        val cards = root.getAsJsonObject("data").getAsJsonObject("DCK").getAsJsonArray("cards")
        val gull = cards.map { it.asJsonObject }.single { it["name"].asString == "Test Gull" && it["number"].asString == "4" }
        fun variant(number: String, change: com.google.gson.JsonObject.() -> Unit) = cards.add(gull.deepCopy().apply {
            addProperty("uuid", java.util.UUID.nameUUIDFromBytes("gull/$number".encodeToByteArray()).toString())
            addProperty("number", number)
            remove("originalText")
            getAsJsonObject("identifiers").addProperty("scryfallId", java.util.UUID.nameUUIDFromBytes("gull art/$number".encodeToByteArray()).toString())
            change()
        })
        fun effects(vararg names: String) = com.google.gson.JsonArray().apply { names.forEach { add(it) } }
        variant("7") { addProperty("borderColor", "borderless"); add("frameEffects", effects("inverted", "showcase")) }
        variant("8") { add("frameEffects", effects("extendedart")) }
        variant("9") { addProperty("isFullArt", true) }
        variant("10") { add("frameEffects", effects("extendedart")); addProperty("originalText", gull["text"].asString) }
        variant("11") { addProperty("borderColor", "black"); add("frameEffects", effects("legendary")) }
        variant("12") { addProperty("originalText", "Flying\nWard 1") }
        val built = CatalogBuilder(lines("supported-sets.txt").map { it.substringBefore(' ') }.toSet(), lines("supported-cards.txt").toSet())
            .build { root.toString().byteInputStream() }.catalog
        val gulls = built.printings.filter { it.set == "DCK" && built.faces[it.face].name == "Test Gull" }.associate { it.number to it.printedText }
        val left = "Flying\nWard {1}"
        assertEquals(mapOf("4" to "", "5" to left, "6" to "", "7" to left, "8" to left, "9" to left, "10" to "", "11" to "", "12" to left), gulls)
        val showcase = CatalogCards.definition(built, built.printings.single { it.set == "DCK" && it.number == "7" })
        assertEquals(left, showcase.faces.single().printedText)
        assertTrue(showcase.faces.single().rulesText.startsWith("Flying\nWard {1} (Whenever"), "the rules read the Oracle text")
    }

    // SYS-082, SYS-204: a reversible printing (the same card on both sides) counts as the card it shows
    @Test fun `a reversible printing is the card it shows`() {
        val reversible = catalog.faces.filter { it.layout == "reversible_card" }
        assertEquals(2, reversible.size)
        assertTrue(reversible.all { it.automatum }, "Test Bear is supported, and so are its reversible printing's faces")
        // It never makes its set's packs unsupported on its own
        assertTrue(catalog.set.getValue("BON").automatum)
        assertTrue(build().listed.none { it.name == "Test Bear // Test Bear" })
        // In packs it is Test Bear, a card of one face
        val printing = catalog.printings.single { catalog.faces[it.face].layout == "reversible_card" && catalog.faces[it.face].side == "a" }
        val definition = CatalogCards.definition(catalog, printing)
        assertEquals("Test Bear", definition.name)
        assertEquals("normal", definition.layout)
        assertEquals(1, definition.faces.size)
        assertEquals(printing.scryfall, definition.faces.single().scryfallId)
        assertTrue(DeckValidation.definition(definition))
    }

    // SYS-082, SYS-204, DRF-090, DRF-184: packs leave out a sheet from other sets holding an unsupported card, its slots filled from the main sheet
    @Test fun `an unsupported bonus sheet from another set is left out of the packs`() {
        val recipe = catalog.recipe.getValue("BON")
        assertEquals(setOf("common", "reversible"), recipe.sheets.keys, "the special guest (Plain Bear, OFF) is left out")
        assertEquals(listOf(mapOf("common" to 3, "reversible" to 1)), recipe.boosters.map { it.contents })
        assertTrue(catalog.set.getValue("BON").automatum)
        assertEquals(emptyList(), catalog.set.getValue("BON").unsupported)
        val bon = assertNotNull(CatalogSetSources.build(catalog, "BON"))
        assertTrue(bon.definitions.none { it.definition.name == "Plain Bear" })
        assertTrue(CatalogSetSources.validate(bon.snapshot).isEmpty())
        // A sheet of the set's own cards stays even when unsupported: BAD still can't be drafted
        assertEquals(setOf("common"), catalog.recipe.getValue("BAD").sheets.keys)
        assertFalse(catalog.set.getValue("BAD").automatum)
        // A sheet from another set whose cards are all supported stays (Plain Bear put on the single-card list)
        val listed = build(lines("supported-cards.txt").toSet() + "Plain Bear").catalog
        assertEquals(setOf("common", "reversible", "specialGuest"), listed.recipe.getValue("BON").sheets.keys)
    }

    // SYS-081, SYS-203: the version is the checksum of the content, so the same input gives the same file
    @Test fun `the same input gives the same catalog, and it reads back whole`() {
        val first = ByteArrayOutputStream().also { CardCatalogFiles.write(catalog, it) }.toByteArray()
        val again = ByteArrayOutputStream()
        val checksum = CardCatalogFiles.write(build().catalog, again)
        assertTrue(first.contentEquals(again.toByteArray()))
        val (read, readChecksum) = CardCatalogFiles.read(first.inputStream())
        assertEquals(checksum, readChecksum)
        assertEquals(catalog.records().toList(), read.records().toList())
        // A change in what the build extracts is a new version, even from the same file
        assertTrue(checksum != CardCatalogFiles.write(build(emptySet()).catalog, ByteArrayOutputStream()))
    }

    // DRF-169: set packs from the catalog
    @Test fun `a set's source comes from the catalog with its recipe and valid card data`() {
        val tst = assertNotNull(CatalogSetSources.build(catalog, "TST"))
        assertEquals("Test Set", tst.snapshot.setName)
        assertEquals(4, tst.snapshot.cards.size, "the set's cards, never its token")
        assertEquals(SetCardRarity.RARE, tst.snapshot.cards.single { c -> tst.definitions.single { it.digest == c.definition }.definition.name == "Test Knight" }.rarity)
        assertEquals(setOf("common", "uncommon", "rare"), tst.snapshot.recipe!!.sheets.keys)
        assertTrue(tst.definitions.all { DeckValidation.definition(it.definition) && DeckJson.digest(it.definition) == it.digest })
        assertTrue(CatalogSetSources.validate(tst.snapshot).isEmpty())
        // 7ZZC89: the meld result is no card of its own; its fronts are
        val twl = assertNotNull(CatalogSetSources.build(catalog, "TWL"))
        val names = twl.definitions.map { it.definition.name }
        assertTrue("Bramble Twin // Thornwall Colossus" in names)
        assertEquals(22, twl.snapshot.cards.size)
        assertNull(CatalogSetSources.build(catalog, "NOPE"))
    }

    // DRF-090, DRF-185 (owner, 2026-11-11): a set's packs hold its own printings, each card's data that printing's: the recipe's (TST)
    // and, without a recipe (OFF, approximate packs), the set's printings; Test Bear, printed in both, is each set's own
    @Test fun `a set's packs hold its own printings, never another set's`() {
        assertNull(catalog.recipe["OFF"])
        for (code in listOf("TST", "OFF")) {
            val source = assertNotNull(CatalogSetSources.build(catalog, code))
            val definitions = source.definitions.associateBy { it.digest }
            assertTrue(source.snapshot.cards.any { definitions.getValue(it.definition).definition.name == "Test Bear" })
            for (card in source.snapshot.cards) {
                assertEquals(code, catalog.printing.getValue(card.uuid).set, "$code: ${card.uuid}")
                assertEquals(card.uuid, definitions.getValue(card.definition).definition.printingId, "the drawn printing is the card's")
            }
        }
    }

    // DRF-090, DRF-185 (owner, 2026-11-11): in a set without a recipe (OFF) a pack draws each card once, then one of the set's
    // printings of it at random: a double-faced card (listed once, never once per face) and a card printed twice (Listed
    // Lone, both printings drawn) come up about as often as a card of one face and one printing (Test Bear)
    @Test fun `an approximate pack draws each card once, then one of its printings`() {
        val source = assertNotNull(CatalogSetSources.build(catalog, "OFF"))
        assertNull(source.snapshot.recipe)
        val definitions = source.definitions.associate { it.digest to it.definition }
        val pool = source.snapshot.cards.map { definitions.getValue(it.definition).name }
        assertEquals(1, pool.count { it == "Dawnward Scout // Duskward Stalker" }, "pool: $pool")
        assertEquals(2, pool.count { it == "Listed Lone" }, "two printings: $pool")
        assertTrue(source.snapshot.cards.all { it.card == definitions.getValue(it.definition).name }, "each printing names its card")
        val seed = RandomV1.encodeSeed(ByteArray(32) { it.toByte() })
        val copies = SetBoosters.generate(source.snapshot, 400, seed).flatMap { it.cards }
        val drawn = copies.groupingBy { definitions.getValue(it.definition).name }.eachCount()
        val bear = drawn.getValue("Test Bear")
        for (name in listOf("Dawnward Scout // Duskward Stalker", "Listed Lone")) {
            val count = drawn.getValue(name)
            assertTrue(count < bear * 1.25 && bear < count * 1.25, "$name drawn: $drawn")
        }
        val lone = copies.filter { definitions.getValue(it.definition).name == "Listed Lone" }
            .groupingBy { definitions.getValue(it.definition).printingId }.eachCount()
        assertEquals(2, lone.size, "both printings drawn: $lone")
        assertTrue(lone.values.all { it > drawn.getValue("Listed Lone") / 4 }, "each printing about half: $lone")
    }

    // SYS-081: the release builds the catalog from the pinned file only
    @Test fun `the catalog command builds only from the pinned raw file, and move pins a file`() {
        val directory = createTempDirectory("catalog-pin").toFile()
        try {
            val raw = CardCatalogFiles.sha256(allPrintings)
            val checksum = CardCatalogFiles.write(catalog, ByteArrayOutputStream())
            val pin = File(directory, "pin.properties")
            fun run(vararg args: String): Pair<Int, String> {
                val out = ByteArrayOutputStream()
                val code = CatalogCommand(PrintStream(out, true), directory).run(args.toList() + listOf("--pin", pin.path,
                    "--file", allPrintings.path, "--sets", File(fixtures, "supported-sets.txt").path,
                    "--cards", File(fixtures, "supported-cards.txt").path))
                return code to out.toString()
            }
            CatalogPin("5.3.0+20261031", "2026-10-31", raw).write(pin)
            assertEquals(0, run("verify").first)
            val (built, _) = run("build", "--out", File(directory, "out").path)
            assertEquals(0, built)
            assertEquals(checksum, File(directory, "out/current").readText().trim())
            assertTrue(File(directory, "out/$checksum.jsonl.gz").isFile)

            CatalogPin("5.3.0+20261031", "2026-10-31", "1".repeat(64)).write(pin)
            val (other, message) = run("build", "--out", File(directory, "out3").path)
            assertEquals(1, other)
            assertTrue("isn't the pinned MTGJSON file" in message && "scripts/catalog-pin.sh move" in message, message)
            assertFalse(File(directory, "out3").exists(), "nothing built from another file")

            val (moved, _) = run("move")
            assertEquals(0, moved)
            assertEquals(CatalogPin("5.3.0+20261031", "2026-10-31", raw), CatalogPin.read(pin))
            assertFalse("catalog.sha256" in pin.readText(), "the trimmed catalog's checksum isn't pinned")
        } finally {
            directory.deleteRecursively()
        }
    }
}
