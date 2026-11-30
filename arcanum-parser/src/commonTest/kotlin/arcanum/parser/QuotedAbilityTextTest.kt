package arcanum.parser

import arcanum.api.FaceDefinition
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An ability quoted inside another (a token's: 'create a … token with "…"'; one a card grants: 'creatures you control have
 * "…"') keeps its printed words as its text, as a card's own line does, so a player reads what the token or permanent can
 * do (CR 113.1a, 111.4; owner fault 2PTQG5).
 */
class QuotedAbilityTextTest {
    /** The texts of the abilities inside [face]'s own abilities (not its own lines), in the order they are written. */
    private fun quotedTexts(face: FaceDefinition): List<String?> {
        val found = mutableListOf<String?>()
        fun walk(element: JsonElement, top: Boolean) {
            when (element) {
                is JsonObject -> {
                    val type = (element["type"] as? JsonPrimitive)?.content
                    val ability = type in setOf("triggered", "activated", "static") && ("instructions" in element || "mechanics" in element)
                    if (ability && !top) found += element["text"]?.jsonPrimitive?.content
                    element.values.forEach { walk(it, false) }
                }
                is JsonArray -> element.forEach { walk(it, false) }
                else -> Unit
            }
        }
        face.abilities.forEach { walk(Json.encodeToJsonElement(arcanum.api.Ability.serializer(), it), true) }
        return found
    }

    // CR 111.4: a token's quoted ability keeps its words
    @Test
    fun aTokensQuotedAbilityKeepsItsText() {
        val face = OracleParser.parse(OracleCard("Kiln Tinker", "{2}{W}", "Creature — Dwarf Artificer",
            "Whenever you cast an artifact spell, you may pay {2}. If you do, create a 0/0 colorless Construct artifact creature token with " +
                "\"This token gets +1/+1 for each artifact you control.\"", power = "3", toughness = "3"))
        assertEquals(listOf("This token gets +1/+1 for each artifact you control."), quotedTexts(face))
    }

    // CR 113.1a: an ability a permanent grants in quotes keeps its words
    @Test
    fun aGrantedQuotedAbilityKeepsItsText() {
        val face = OracleParser.parse(OracleCard("Forge Captain", "{3}{U}", "Creature — Human Artificer",
            "Artifact creatures you control have \"Whenever this creature deals combat damage to a player, you may pay {1}. If you do, " +
                "create a 1/1 colorless Servo artifact creature token.\"", power = "2", toughness = "4"))
        assertEquals(listOf("Whenever this creature deals combat damage to a player, you may pay {1}. If you do, create a 1/1 colorless Servo " +
            "artifact creature token."), quotedTexts(face))
    }

    // CR 113.1a (prod faults 8FKFT6, B3KMCU: 'target creature you control gains "When this creature dies, …"' read as the
    // placeholder "Triggered ability" on the board): an ability an effect grants in quotes until end of turn keeps its words
    @Test
    fun anAbilityGainedUntilEndOfTurnKeepsItsText() {
        val face = OracleParser.parse(OracleCard("Grave Encore", "{B}", "Instant",
            "Until end of turn, target creature you control gains \"When this creature dies, return it to the battlefield tapped under its " +
                "owner's control, then create a Wicked Role token attached to it.\" (Enchanted creature gets +1/+1. When this token is put " +
                "into a graveyard, each opponent loses 1 life.)"))
        assertEquals(listOf("When this creature dies, return it to the battlefield tapped under its owner's control, then create a Wicked " +
            "Role token attached to it."), quotedTexts(face))
    }

    // CR 113.1a (owner playtest 2026-11-29: a creature equipped with The Masamune showed it gains "Ability"): the replacement an
    // Equipment grants in quotes keeps its words
    @Test
    fun anEquipmentsGrantedTriggerDoublerKeepsItsText() {
        val face = OracleParser.parse(OracleCard("Mourning Edge", "{3}", "Legendary Artifact — Equipment",
            "Equipped creature has \"If a creature dying causes a triggered ability of this creature or an emblem you own to trigger, that " +
                "ability triggers an additional time.\"\nEquip {2}"))
        assertEquals(listOf("If a creature dying causes a triggered ability of this creature or an emblem you own to trigger, that ability " +
            "triggers an additional time."), quotedTexts(face))
    }

    // CR 113.1a: a restriction permanents are granted in quotes keeps its words
    @Test
    fun aGrantedAttackLimitKeepsItsText() {
        val face = OracleParser.parse(OracleCard("Ledger Warden", "{1}{W}", "Legendary Creature — Human Advisor",
            "Planeswalkers you control have \"No more than one creature can attack this planeswalker each combat.\"", power = "2", toughness = "1"))
        assertEquals(listOf("No more than one creature can attack this planeswalker each combat."), quotedTexts(face))
    }

    // CR 113.1a, 106.6: a mana ability lands are granted in quotes keeps its words
    @Test
    fun aGrantedRestrictedManaAbilityKeepsItsText() {
        val face = OracleParser.parse(OracleCard("Humming Zither", "{2}{U}{R}", "Artifact",
            "Lands you control have \"{T}: Add two mana of any one color. Spend this mana only to cast instant and sorcery spells.\""))
        assertEquals(listOf("{T}: Add two mana of any one color. Spend this mana only to cast instant and sorcery spells."), quotedTexts(face))
    }

    // CR 113.1a, 611.2b: the mana ability a trigger's lasting effect gives a land in quotes keeps its words
    @Test
    fun aLandsGrantedColorlessAbilityKeepsItsText() {
        val face = OracleParser.parse(OracleCard("Hollow Tyrant", "{5}", "Legendary Creature — God",
            "Whenever Hollow Tyrant attacks, put a blight counter on target land. For as long as that land has a blight counter on it, it " +
                "loses all land types and abilities and has \"{T}: Add {C}.\"", power = "4", toughness = "4"))
        assertEquals(listOf("{T}: Add {C}."), quotedTexts(face))
    }

    // CR 113.1a, 707.9b: the ability a copy token has as an exception in quotes keeps its words
    @Test
    fun aCopyTokensQuotedExceptionKeepsItsText() {
        val face = OracleParser.parse(OracleCard("Thorn Rebel", "{2}{R}", "Legendary Creature — Human Rebel Warrior",
            "Whenever a nontoken Equipment you control enters, create a token that's a copy of it, except it has \"This Equipment's equip " +
                "abilities cost {2} less to activate.\" Sacrifice that token at the beginning of the next upkeep.", power = "3", toughness = "3"))
        assertEquals(listOf("This Equipment's equip abilities cost {2} less to activate."), quotedTexts(face))
    }

    // CR 601.2b, 601.2f: the optional cost the spells are given has the line's words (it is printed in no quotes of its own)
    @Test
    fun aSpellsGrantedOptionalCostKeepsTheLinesText() {
        val line = "As an additional cost to cast white permanent spells, you may pay 2 life. Those spells cost {W} less to cast if you paid " +
            "life this way. This effect reduces only the amount of white mana you pay."
        val face = OracleParser.parse(OracleCard("Zealot of Dawn", "{3}{W}{W}", "Creature — Phyrexian Human", line, power = "5", toughness = "5"))
        assertEquals(listOf(line), quotedTexts(face))
    }

    // CR 113.1a, 611.2a: a line of two abilities an effect gives a target in quotes ('It gains "…"') gives each the quoted words
    @Test
    fun abilitiesATargetGainsInOneQuotedLineKeepTheirText() {
        val quoted = "You can't lose the game and your opponents can't win the game."
        val face = OracleParser.parse(OracleCard("Ledger of Dawn", "{W}{W}{W}", "Legendary Artifact — Book",
            "{W}{W}{W}, {T}, Exile Ledger of Dawn: Put an enlightened counter on target Angel. It gains \"$quoted\" Activate only as a sorcery."))
        assertEquals(listOf(quoted, quoted), quotedTexts(face))
    }
}
