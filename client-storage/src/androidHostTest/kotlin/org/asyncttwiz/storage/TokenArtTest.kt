package org.asyncttwiz.storage

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.asyncttwiz.protocol.DefinitionFace
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

/** Automatum's token pictures (integration spec §4.6, SYS-072): the best catalog token printing for a token an
 * effect makes. Every card and token here is invented. */
class TokenArtTest {
    @TempDir lateinit var temporary: Path
    private val repository by lazy {
        CatalogRepository(temporary.resolve("catalog").toFile()) { JdbcSqliteDriver("jdbc:sqlite:${it.absolutePath}") }
    }
    private fun id(n: Int) = "00000000-0000-4000-8000-${n.toString().padStart(12, '0')}"
    private fun art(n: Int) = "00000000-0000-4000-9000-${n.toString().padStart(12, '0')}"

    private fun strings(values: List<String>) = JsonArray().apply { values.forEach(::add) }
    private fun card(n: Int, set: String, name: String, tokens: List<Int> = emptyList()) = JsonObject().apply {
        addProperty("uuid", id(n)); addProperty("name", name); addProperty("setCode", set); addProperty("number", "$n")
        addProperty("language", "English"); addProperty("layout", "normal"); addProperty("type", "Artifact — Food")
        addProperty("manaCost", "{1}{W}"); add("colors", strings(listOf("W")))
        addProperty("text", "When this artifact enters, create a 1/1 white Hare creature token.")
        add("identifiers", JsonObject().apply { addProperty("scryfallId", art(n)) })
        if (tokens.isNotEmpty()) add("relatedCards", JsonObject().apply { add("tokens", strings(tokens.map(::id))) })
    }
    private fun token(n: Int, set: String, name: String = "Hare", type: String = "Token Creature — Hare",
        colors: List<String> = listOf("W"), power: String? = "1", toughness: String? = "1", text: String? = null,
        madeBy: List<String> = emptyList(), picture: Boolean = true, side: String? = null) = JsonObject().apply {
        addProperty("uuid", id(n)); addProperty("name", name); addProperty("setCode", set); addProperty("number", "T$n")
        addProperty("language", "English"); addProperty("layout", "token"); addProperty("type", type)
        add("colors", strings(colors)); power?.let { addProperty("power", it) }; toughness?.let { addProperty("toughness", it) }
        text?.let { addProperty("text", it) }
        side?.let { addProperty("side", it) }
        if (picture) add("identifiers", JsonObject().apply { addProperty("scryfallId", art(n)) })
        if (madeBy.isNotEmpty()) add("relatedCards", JsonObject().apply { add("reverseRelated", strings(madeBy)) })
    }

    /** Installs one invented catalog of [sets] (code to release date, cards, tokens). */
    private fun install(vararg sets: Triple<String, String, List<JsonObject>>) {
        val data = JsonObject()
        for ((code, date, records) in sets) data.add(code, JsonObject().apply {
            addProperty("code", code); addProperty("name", "Invented $code"); addProperty("type", "expansion")
            addProperty("releaseDate", date)
            // Tokens are numbered "T…" ([token]): a token printing's layout may be another than "token" (a flip-layout pair of Roles)
            add("cards", JsonArray().apply { records.filter { !it.get("number").asString.startsWith("T") }.forEach(::add) })
            add("tokens", JsonArray().apply { records.filter { it.get("number").asString.startsWith("T") }.forEach(::add) })
        })
        val root = JsonObject().apply {
            add("meta", JsonObject().apply { addProperty("date", "2026-11-01"); addProperty("version", "5.3.0") })
            add("data", data)
        }
        repository.stage { index -> MtgJsonCatalog().import(root.toString().byteInputStream(), index, CatalogMetadata("2026-11-01", "5.3.0")) }
    }

    /** A token as Automatum's card data shows it (AtwTokens): a 1/1 white Hare unless said otherwise. */
    private fun hare(name: String = "Hare", typeLine: String = "Token Creature — Hare", colors: String? = "W",
        power: String = "1", toughness: String = "1", text: String = "") =
        DefinitionFace("face", name, typeLine = typeLine, rulesText = text, power = power, toughness = toughness, colorIndicator = colors)

    private fun found(face: DefinitionFace, sourceName: String? = null, sourcePrinting: Int? = null) =
        repository.tokenArt(face, sourceName, sourcePrinting?.let(::id))?.id

    @Test fun aSourceWithOneRelatedTokenShowsThatTokenOverNewerLookalikes() {
        install(Triple("AAA", "2024-01-01", listOf(card(1, "AAA", "Carrot Tart", tokens = listOf(2)), token(2, "AAA"))),
            Triple("NEW", "2026-01-01", listOf(token(3, "NEW"))))
        assertEquals(id(2), found(hare(), "Carrot Tart", 1))
        // A card's own links are by its printing; without it only tokens naming the card relate to it (next test)
        assertEquals(id(3), found(hare(), "Carrot Tart"), "without the source's printing, the newest lookalike")
    }

    @Test fun severalRelatedTokensPreferTheMatchingOneThenTheSourcesSetThenTheNewest() {
        val maker = listOf("Warren Caller")
        install(Triple("OLD", "2020-01-01", listOf(token(10, "OLD", madeBy = maker))),
            Triple("AAA", "2024-01-01", listOf(card(20, "AAA", "Warren Caller"), token(21, "AAA", madeBy = maker),
                token(22, "AAA", name = "Food", type = "Token Artifact — Food", colors = emptyList(), power = null, toughness = null,
                    text = "{2}, {T}, Sacrifice this token: You gain 3 life.", madeBy = maker))),
            Triple("BBB", "2025-01-01", listOf(token(30, "BBB", madeBy = maker))),
            Triple("NEW", "2026-01-01", listOf(token(40, "NEW", colors = listOf("G"), power = "2", toughness = "2", madeBy = maker),
                token(41, "NEW", madeBy = maker, picture = false), token(42, "NEW", madeBy = maker, side = "b"))))
        assertEquals(id(21), found(hare(), "Warren Caller", 20), "the source's set")
        assertEquals(id(30), found(hare(), "Warren Caller"), "the newest with a picture of its front")
        assertEquals(id(40), found(hare(colors = "G", power = "2", toughness = "2"), "Warren Caller", 20), "the matching one")
        assertEquals(id(22), found(hare("Food", "Token Artifact — Food", null, "", "",
            "{2}, {T}, Sacrifice this token: You gain 3 life."), "Warren Caller", 20))
    }

    @Test fun withoutRelatedTokensEveryCharacteristicMustMatch() {
        install(Triple("OLD", "2020-01-01", listOf(card(1, "OLD", "Burrow Herald"), token(2, "OLD"))),
            Triple("AAA", "2024-01-01", listOf(token(3, "AAA"), token(4, "AAA", text = "Vigilance"))),
            Triple("NEW", "2026-01-01", listOf(token(5, "NEW", power = "2"), token(6, "NEW", colors = listOf("W", "G")),
                token(7, "NEW", type = "Token Artifact Creature — Hare"), token(8, "NEW", picture = false))))
        assertEquals(id(3), found(hare(), "Burrow Herald"), "the newest with every characteristic and a picture")
        assertEquals(id(2), found(hare(), "Burrow Herald", 1), "ties go to the source's set")
        assertEquals(id(4), found(hare(text = "Vigilance (Attacking doesn't cause this creature to tap.)")))
        assertEquals(id(6), found(hare(colors = "GW")))
        assertEquals(id(7), found(hare(typeLine = "Token Artifact Creature — Hare")))
        // CR 111.4: the engine's token is named "Hare Token"; the catalog's printing "Hare"
        assertEquals(id(3), found(hare("Hare Token")))
    }

    @Test fun noMatchKeepsThePlainFrame() {
        install(Triple("AAA", "2024-01-01", listOf(card(1, "AAA", "Carrot Tart", tokens = listOf(2)), token(2, "AAA"))))
        assertNull(found(hare("Squirrel", "Token Creature — Squirrel", "G"), "Carrot Tart", 1))
        assertNull(found(hare(colors = "B")), "a lookalike in name only")
        assertNull(CatalogRepository(temporary.resolve("empty").toFile()) { JdbcSqliteDriver("jdbc:sqlite:${it.absolutePath}") }
            .tokenArt(hare(), "Carrot Tart", id(1)), "no card records")
    }

    // SYS-072 (prod report: a Pest token drawn with the plain frame, a fault): without its maker, a printing whose rules text names
    // the token for itself in other words ("this token" for "this creature") is drawn over the plain frame; one saying it as the
    // token does still comes first
    @Test fun aTokenSayingItselfInOtherWordsStillFindsItsPicture() {
        fun pest(n: Int, set: String, self: String) = token(n, set, name = "Pest", type = "Token Creature — Pest", colors = listOf("B", "G"),
            power = "0", toughness = "1", text = "When $self dies, you gain 1 life.")
        val face = hare("Pest", "Token Creature — Pest", "BG", "0", "1", "When this creature dies, you gain 1 life.")
        install(Triple("NEW", "2026-01-01", listOf(pest(2, "NEW", "this token"))))
        assertEquals(id(2), found(face), "the token's own words for itself aside")
        install(Triple("OLD", "2021-01-01", listOf(pest(1, "OLD", "this creature"))), Triple("NEW", "2026-01-01", listOf(pest(2, "NEW", "this token"))))
        assertEquals(id(1), found(face), "the same words first")
        assertNull(found(hare("Pest", "Token Creature — Pest", "BG", "0", "1", "When this creature dies, you lose 1 life.")),
            "other rules text keeps the plain frame")
    }

    @Test fun keywordListsAndReminderTextReadAlike() {
        val a = TokenArtMatch.traits(hare(text = "Flying, haste"))
        val b = TokenArtMatch.traits(hare(text = "Flying\nHaste (This creature can attack and {T} as soon as it comes under your control.)"))
        assertEquals(4, a.agreement(b))
    }
    // SYS-072 (problem reports U93P7L, YVXYVD): a double-faced token printing's front is found by its face's name, and its other side
    // by that face's name, with its picture, its side "b"; a face of another name or a printing of one face has none
    @Test fun theOtherSideOfADoubleFacedTokenPrintingIsFoundByName() {
        fun side(n: Int, face: String, side: String, other: Int, type: String) = token(n, "MOM", name = "Incubator // Phyrexian", type = type,
            colors = emptyList(), power = null, toughness = null, side = side).apply {
            addProperty("faceName", face); add("otherFaceIds", strings(listOf(id(other))))
            addProperty("layout", "token")
        }
        install(Triple("MOM", "2023-04-21", listOf(side(50, "Incubator", "a", 51, "Token Artifact — Incubator"),
            side(51, "Phyrexian", "b", 50, "Token Artifact Creature — Phyrexian"), token(52, "MOM"))))
        val phyrexian = DefinitionFace("back", "Phyrexian", typeLine = "Token Artifact Creature — Phyrexian", power = "0", toughness = "0")
        val back = requireNotNull(repository.tokenOtherSide(id(50), phyrexian))
        assertEquals(id(51), back.id)
        assertEquals("b", back.side)
        assertEquals(art(51), back.scryfallId)
        assertNull(repository.tokenOtherSide(id(50), hare()), "no side of another name")
        assertNull(repository.tokenOtherSide(id(52), phyrexian), "a printing of one face")
        // The front is found by its face's name, though the printing's name is the whole card's
        val incubator = DefinitionFace("front", "Incubator Token", typeLine = "Token Artifact — Incubator")
        assertEquals(id(50), found(incubator))
    }

    // SYS-072 (problem reports YGBZ39, X9232L, Z88YNY, G7ME9B: a Young Hero Role drawn with the plain frame, a fault): a token printed
    // only as the later side of a token printing (a token of two Roles, one at each end) is drawn with that side, its side "b", found
    // among its maker's tokens or by its name alone; the printing's front stays its own face's. For none, what was looked at and what
    // kept each out is told for the log
    @Test fun aTokenPrintedOnlyAsALaterSideIsDrawnWithThatSide() {
        val gallant = "Enchant creature\nEnchanted creature gets +1/+1."
        val fledgling = "Enchant creature\nEnchanted creature has \"Whenever this creature attacks, put a +1/+1 counter on it.\""
        fun role(n: Int, face: String, side: String, other: Int, text: String) = token(n, "ROL", name = "Gallant // Fledgling",
            type = "Token Enchantment — Aura Role", colors = emptyList(), power = null, toughness = null, text = text,
            madeBy = listOf("Lantern Squire"), side = side).apply {
            addProperty("faceName", face); add("otherFaceIds", strings(listOf(id(other))))
        }
        install(Triple("ROL", "2023-09-08", listOf(card(60, "ROL", "Lantern Squire"), role(61, "Gallant", "a", 62, gallant),
            role(62, "Fledgling", "b", 61, fledgling))))
        fun face(name: String, text: String) = DefinitionFace("face", name, typeLine = "Token Enchantment — Aura Role", rulesText = text)
        val related = requireNotNull(repository.tokenArt(face("Fledgling", fledgling), "Lantern Squire", id(60)))
        assertEquals(id(62), related.id, "among its maker's tokens")
        assertEquals("b", related.side)
        assertEquals(art(62), related.scryfallId)
        assertEquals(id(62), found(face("Fledgling", fledgling)), "by its name alone")
        // SYS-086: a Role Automatum makes doesn't read its enchant keyword in its rules text; its printing prints it
        assertEquals(id(62), found(face("Fledgling", fledgling.substringAfter("\n"))), "by its name alone, its rules text without the enchant line")
        assertEquals(id(61), found(face("Gallant", gallant)), "the front, its own face's")
        var why: String? = null
        assertNull(repository.tokenArt(face("Fledgling", "Enchant creature\nEnchanted creature gets +2/+2."), null, null) { why = it })
        assertTrue(why.orEmpty().contains("Gallant // Fledgling of ROL T62 side b: differs in rules text"), "$why")
        assertTrue(why.orEmpty().contains("Gallant // Fledgling of ROL T61 side a: its face is gallant"), "$why")
    }

    // SYS-072 (problem report YGBZ39, owner 2026-12-23): a token printing of two Roles, one at each end, is a flip-layout printing whose
    // picture is the whole card: its second half is upside down in it, so a token drawn with that half is turned 180°; its first
    // half, and a double-faced token's back (a picture of its own), are not
    @Test fun theSecondHalfOfAFlipLayoutTokenPrintingIsUpsideDown() {
        val text = "Enchant creature\nEnchanted creature gets +1/+1."
        fun role(n: Int, face: String, side: String, other: Int) = token(n, "ROL", name = "Gallant // Fledgling",
            type = "Token Enchantment — Aura Role", colors = emptyList(), power = null, toughness = null, text = text, side = side).apply {
            addProperty("faceName", face); add("otherFaceIds", strings(listOf(id(other)))); addProperty("layout", "flip")
        }
        fun incubator(n: Int, face: String, side: String, other: Int) = token(n, "MOM", name = "Incubator // Phyrexian",
            type = "Token Artifact — Incubator", colors = emptyList(), power = null, toughness = null, side = side).apply {
            addProperty("faceName", face); add("otherFaceIds", strings(listOf(id(other)))); addProperty("layout", "token")
        }
        install(Triple("ROL", "2023-09-08", listOf(role(71, "Gallant", "a", 72), role(72, "Fledgling", "b", 71))),
            Triple("MOM", "2023-04-21", listOf(incubator(73, "Incubator", "a", 74), incubator(74, "Phyrexian", "b", 73))))
        fun face(name: String) = DefinitionFace("face", name, typeLine = "Token Enchantment — Aura Role", rulesText = text)
        val second = requireNotNull(repository.tokenArt(face("Fledgling"), null, null))
        assertEquals("b", second.side)
        assertTrue(second.upsideDownHalf(), "the second half, upside down in the picture")
        assertFalse(requireNotNull(repository.tokenArt(face("Gallant"), null, null)).upsideDownHalf(), "the first half")
        val phyrexian = DefinitionFace("back", "Phyrexian", typeLine = "Token Artifact — Incubator")
        assertFalse(requireNotNull(repository.tokenOtherSide(id(73), phyrexian)).upsideDownHalf(), "a double-faced token's back")
    }
}
