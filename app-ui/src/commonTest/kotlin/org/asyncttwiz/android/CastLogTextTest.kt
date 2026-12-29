@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.engine.decision.Answer
import arcanum.engine.state.of
import arcanum.engine.decision.Decision
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * HIS-253, HIS-254, HIS-091 (owner 2026-11-29): the game log says what was chosen while a spell was cast or an ability
 * activated, after its targets, and under its line what paid its mana; a mana ability used on its own says its mana. On
 * real engine events ([CastLogFixture]).
 */
class CastLogTextTest {
    private fun CastLogFixture.blaze() = cast(blaze, TargetRef.Object(cub), sources = listOf(mountain, forest, treasure)) { d ->
        if (d is Decision.ChooseObjects) Answer.Objects(listOf(pup)) else null
    }

    // HIS-253, HIS-254, HIS-243 (owner 2026-11-29: "You cast Fireball (X = 3) targeting Bob's Ember Cub · kicked · sacrificed Ash Pup"):
    // the X after the name, the kicker and the creature sacrificed after the targets; under it what paid, the Treasure by its kind.
    // HIS-246 (owner 2026-11-29: "Drop duplicates for sacrifice, life pay etc"): no "Ash Pup died" under it; the Treasure a mana
    // ability sacrificed isn't on the line, so its line stays
    @Test fun aKickedXSpellSaysItsChoicesAndWhatPaid() {
        val f = CastLogFixture()
        val blaze = f.blaze()
        assertEquals("You cast Ember Blaze (X = 1) targeting Bob's Ember Cub · kicked · sacrificed Ash Pup", f.text(blaze))
        assertEquals("Alice cast Ember Blaze (X = 1) targeting your Ember Cub · kicked · sacrificed Ash Pup", f.text(blaze, f.bob))
        assertEquals(listOf("Paid with Mountain, Forest and a Treasure"), f.under(blaze))
        assertEquals(listOf("Paid with Mountain, Forest and a Treasure"), f.under(blaze, f.bob))
    }

    // HIS-254, HIS-062 (problem report 2R59LS: "Paid with a source, Plains and Mountain"): a Forest that paid and was bounced turns
    // later, after the engine forgot its last known information, is named as it left in the loaded event that bounced it
    @Test fun aSourceThatMovedLongAgoIsStillNamed() {
        val f = CastLogFixture()
        val blaze = f.blaze()
        val forest = f.state.objects.getValue(f.forest)
        val bounce = org.asyncttwiz.protocol.game.GameEvent("bounce", "p", "bob", org.asyncttwiz.protocol.game.EnginePart(0, listOf(
            org.asyncttwiz.protocol.game.EngineStep(null, listOf(arcanum.engine.change.Change.ZoneChange(listOf(arcanum.engine.change.Move(
                forest, forest.copy(id = arcanum.engine.state.ObjectId.Card(f.forest.card, 1), zone = arcanum.api.Zone.Hand, tapped = false),
                f.state.battlefield.indexOf(f.forest), f.state.player(f.alice).hand.size))))))))
        f.state.apply(bounce.engine!!.changes.single())
        // Turns later: the same board without the engine's record of the move
        val s = f.state
        val later = arcanum.engine.state.GameState.of(players = s.players, objects = s.objects, battlefield = s.battlefield, stack = s.stack,
            exile = s.exile, stackItems = s.stackItems, turn = s.turn)
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try {
            assertEquals(listOf("Paid with Mountain, Forest and a Treasure"),
                EngineConsequences.of(blaze, later, "alice", f.names, Departed.of(f.events + bounce)).map { it.text }.take(1))
            assertEquals(emptyList(), faults.map { it.key })
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
    }

    // HIS-246, HIS-248, HIS-254, HIS-062, CR 603.7d, 106.3 (fault reports XHRUM5 "trigger source without a name", 2CYVZ5 "mana source without
    // a name"): a delayed trigger's spell, gone before the events read (Departed.NONE, the engine's last known information dropped), is named
    // in the trigger's line and as the source of its mana, for both players; and by a Stack item's snapshot in the loaded events
    @Test fun aDelayedTriggersSpellGoneBeforeTheLoadedEventsIsNamed() {
        val f = CastLogFixture(prelude = true)
        val spell = f.prelude!!
        f.cast(spell, sources = listOf(f.mountain))
        f.pass(); f.pass()
        assertEquals(21, f.state.player(f.alice).life, "the Prelude resolved")
        f.toMainTwo()
        val triggered = f.events.last { e -> e.engine!!.changes.any { it is arcanum.engine.change.Change.StackItemAdded } }
        f.pass(); f.pass()
        assertEquals(2, f.state.player(f.alice).manaPool.size, "its mana")
        val toll = f.cast(f.toll, sources = listOf(f.forest)) { d -> when (d) {
            is Decision.ChooseObjects -> Answer.Objects(listOf(f.spare))
            is Decision.ManaPayment -> Answer.ManaPayment(listOf(d.options.filterIsInstance<arcanum.engine.decision.ManaUse.Pool>().first(),
                d.options.filterIsInstance<arcanum.engine.decision.ManaUse.Ability>().first { it.source == f.treasure && it.color == arcanum.api.Color.Red }))
            else -> null
        } }
        val s = f.state
        val later = arcanum.engine.state.GameState.of(players = s.players, objects = s.objects, battlefield = s.battlefield,
            exile = s.exile, turn = s.turn)
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try {
            for (viewer in listOf("alice", "bob")) for (departed in listOf(Departed.NONE, Departed.of(listOf(triggered, toll)))) {
                fun under(e: org.asyncttwiz.protocol.game.GameEvent) = EngineConsequences.of(e, later, viewer, f.names, departed).map { it.text }
                assertTrue("Ember Prelude's ability triggered" in under(triggered), "$viewer: ${under(triggered)}")
                assertTrue("Paid with Ember Prelude and a Treasure" in under(toll) || "Paid with Ember Prelude and Treasure" in under(toll), "$viewer: ${under(toll)}")
            }
            assertEquals(emptyList(), faults.map { it.key })
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
    }

    // HIS-246 (owner 2026-11-29): what the costs didn't say stays: the sacrificed Pup's dies trigger, though not "Ash Pup died"
    @Test fun aSacrificedCreaturesTriggerStaysUnderTheLine() {
        val f = CastLogFixture(pupDies = true)
        val blaze = f.blaze()
        assertEquals("You cast Ember Blaze (X = 1) targeting Bob's Ember Cub · kicked · sacrificed Ash Pup", f.text(blaze))
        assertEquals(listOf("Paid with Mountain, Forest and a Treasure", "Ash Pup's ability triggered"), f.under(blaze))
    }

    // HIS-240, HIS-253, HIS-254: the sacrificed Pup and the sources in Alice's colour, for Bob too
    @Test fun theChoicesAndSourcesAreInTheirPlayersColours() {
        val f = CastLogFixture()
        val blaze = f.blaze()
        val pieces = EngineEventText.pieces(f.text(blaze, f.bob), EngineEventText.marks(blaze, f.state, "bob", f.names, Departed.NONE))
        assertTrue(("Ash Pup" to "alice") in pieces, "$pieces")
        assertTrue(("your Ember Cub" to "bob") in pieces, "$pieces")
        val paid = EngineConsequences.of(blaze, f.state, "bob", f.names, Departed.NONE).first().pieces
        assertEquals(listOf("Paid with " to null, "Mountain" to "alice", ", " to null, "Forest" to "alice", " and a " to null, "Treasure" to "alice"), paid)
    }

    // HIS-091 (owner 2026-11-29): a land tapped for mana on its own reads as what was done and its mana, not "activated Forest's ability"
    @Test fun aLoneManaTapSaysItsMana() {
        val f = CastLogFixture()
        val tap = f.activate(f.otherForest)
        assertEquals("You tapped Forest for {G}", f.text(tap))
        assertEquals("Alice tapped Forest for {G}", f.text(tap, f.bob))
        assertEquals(emptyList(), f.under(tap))
    }

    // HIS-253, HIS-254, HIS-246: life paid and a card discarded as additional costs; their lines under it would repeat the line
    // (owner 2026-11-29: "Drop duplicates"), so only what paid the mana is under it
    @Test fun lifeAndADiscardPaidAsCosts() {
        val f = CastLogFixture()
        val toll = f.cast(f.toll, sources = listOf(f.mountain, f.forest)) { d -> if (d is Decision.ChooseObjects) Answer.Objects(listOf(f.spare)) else null }
        assertEquals("You cast Ember Toll · paid 2 life · discarded Ember Spare", f.text(toll))
        assertEquals("Alice cast Ember Toll · paid 2 life · discarded Ember Spare", f.text(toll, f.bob))
        assertEquals(listOf("Paid with Mountain and Forest"), f.under(toll))
        assertEquals(listOf("Paid with Mountain and Forest"), f.under(toll, f.bob))
    }

    // HIS-253, STK-050, STK-220: the chosen mode as the Stack list words it, the other player's "you" with their name in brackets
    @Test fun theChosenModeAsTheStackListWordsIt() {
        val f = CastLogFixture()
        val damage = f.cast(f.charm, TargetRef.Object(f.cub), sources = listOf(f.treasure)) { d -> if (d is Decision.Modes) Answer.Modes(listOf(0)) else null }
        assertEquals("You cast Ember Charm targeting Bob's Ember Cub · Ember Charm deals 2 damage to any target", f.text(damage))
        // HIS-254 (owner 2026-11-29): the Treasure its mana ability sacrificed is in the "Paid with" line only
        assertEquals(listOf("Paid with a Treasure"), f.under(damage))
        val g = CastLogFixture()
        val life = g.cast(g.charm, sources = listOf(g.mountain)) { d -> if (d is Decision.Modes) Answer.Modes(listOf(1)) else null }
        assertEquals("You cast Ember Charm · You gain 3 life", g.text(life))
        assertEquals("Alice cast Ember Charm · You (Alice) gain 3 life", g.text(life, g.bob))
    }

    // ZON-108, HIS-253, HIS-254 (owner 2026-11-29): the Defiler's granted cost paid reads "paid 2 life"; it cost the Kit its {R}, so nothing paid mana;
    // HIS-246: no "You paid 2 life (18)" under it
    @Test fun aGrantedCostPaidReadsAsTheLifePaid() {
        val f = CastLogFixture(defiler = true)
        val kit = f.cast(f.kit) { d -> if (d is Decision.May) Answer.YesNo(true) else null }
        assertEquals("You cast Ember Kit · paid 2 life", f.text(kit))
        assertEquals(emptyList(), f.under(kit))
    }

    // HIS-253 (owner, 2026-12-01: alternative costs named after " · " as the optional costs): an evoked creature, a sorcery cast
    // with its flashback from the graveyard and a spell cast without paying its mana cost
    @Test fun theAlternativeCostItWasCastFor() {
        val f = CastLogFixture()
        val wisp = f.castWay(f.wisp, sources = listOf(f.mountain)) { it.way.alternative != null }
        assertEquals("You cast Ember Wisp · evoked", f.text(wisp))
        assertEquals("Alice cast Ember Wisp · evoked", f.text(wisp, f.bob))
        val h = CastLogFixture()
        val reprise = h.castWay(h.reprise, sources = listOf(h.mountain)) { it.way.permission != null }
        assertEquals("You cast Ember Reprise · with flashback", h.text(reprise))
        val g = CastLogFixture(freeCasts = true)
        val free = g.castWay(g.spare) { it.way.permission != null }
        assertEquals("You cast Ember Spare · without paying its mana cost", g.text(free))
        assertEquals(emptyList(), g.under(free), "nothing paid its mana")
    }

    // HIS-253: the words of each kind of alternative cost
    @Test fun theWordsOfEachAlternativeCost() {
        fun words(keyword: arcanum.api.KeywordKind?, free: Boolean = false) = EngineConsequences.alternativeWords(arcanum.engine.state.CastFacts(
            alternative = arcanum.engine.state.PaidCost(keyword, 1), withoutPayingManaCost = free))
        assertEquals("evoked", words(arcanum.api.Keyword.Evoke.Kind))
        assertEquals("overloaded", words(arcanum.api.Keyword.Overload.Kind))
        assertEquals("face down", words(arcanum.api.Keyword.Morph.Kind))
        assertEquals("with flashback", words(arcanum.api.Keyword.Flashback.Kind))
        assertEquals("for an alternative cost", words(null))
        assertEquals("without paying its mana cost", words(null, free = true))
        assertEquals(null, EngineConsequences.alternativeWords(arcanum.engine.state.CastFacts()))
    }
}
