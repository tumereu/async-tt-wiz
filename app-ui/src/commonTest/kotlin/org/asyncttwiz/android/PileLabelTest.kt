package org.asyncttwiz.android

import arcanum.api.Color
import arcanum.api.ManaCost
import arcanum.api.ManaPaymentWay
import arcanum.engine.decision.ManaUse
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** STK-160: the one chip of a closed pile of several paying sources. */
class PileLabelTest {
    private fun source(name: String, color: Color?) = ManaUse.Ability(ObjectId.Card(CardId(name), 0), AbilityOrigin.Printed(0, 0), color)

    /** [name] paying [cost] of its own cost with life for {G}{G}, as the engine sends it (only the engine says what a use adds). */
    private fun withLife(name: String, cost: String): ManaUse {
        val use = Json.encodeToJsonElement(ManaUse.serializer(), source(name, Color.Green).copy(lifeFor = ManaCost.parse(cost))) as JsonObject
        return Json.decodeFromJsonElement(ManaUse.serializer(), JsonObject(use + ("adds" to JsonArray(List(2) { JsonPrimitive("G") }))))
    }

    // STK-160: without life, the symbols in order of colour, then the ways that spend no mana with their count
    @Test fun aPileSaysAllItsManaAndItsOtherWays() {
        assertEquals("{R}{G}{C}", pileLabel(listOf(source("a", null), source("b", Color.Green), source("c", Color.Red))))
        val convoke = ManaUse.Special(ManaPaymentWay.TapCreatures, emptyList())
        assertEquals("{R} Convoke ×2", pileLabel(listOf(convoke, source("a", Color.Red), convoke)))
    }

    // STK-160 (owner, 2026-12-26), CR 107.4f: the sources paid partly with life say their life and mana together, apart from the others'
    @Test fun aPileWithSourcesPaidWithLifeSumsTheirLifeAndMana() {
        assertEquals("Pay 4 life: Add {G}{G}{G}{G}", pileLabel(listOf(withLife("a", "{B}"), withLife("b", "{B}"))))
        assertEquals("{G} · Pay 6 life: Add {G}{G}{G}{G}", pileLabel(listOf(withLife("a", "{B}"), source("c", Color.Green), withLife("b", "{B}{B}"))))
    }
}
