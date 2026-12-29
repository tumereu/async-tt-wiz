package arcanum.engine.trigger

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A delayed triggered ability's source is known after it has left, however long ago (CR 603.7d, 608.2h). */
class DelayedTriggerSourceTest {
    private val tally = Cards.invent("Ember Tally", "{0}", "Creature — Elemental",
        "{0}: Draw a card at the beginning of the next turn's upkeep.", "1/3")
    private val snuff = Cards.invent("Ember Snuff", "{0}", "Instant", "Destroy target creature.")
    private val surge = Cards.invent("Ember Surge", "{0}", "Instant", "Put two +1/+1 counters on target creature.")

    /** The spell is kept as it creates the ability, so its trigger and the mana it adds are still known as the spell's two turns later, once
     * a host has dropped the events of the turn it left in. */
    // CR 603.7d, 608.2h, 106.3
    @Test
    fun aSpellsDelayedTriggerKeepsTheSpellAsItWas() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Island", "Island")
        alice.hand("Canopy Visionary", "Mana Siphon")
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        advanceTo(TurnStep.PostcombatMain)
        alice.casts("Canopy Visionary")
        alice.casts("Mana Siphon", target = "Canopy Visionary")
        val spell = state.stack.first { state.obj(it)?.definition?.faces?.first()?.name == "Mana Siphon" }
        allPass()
        assertEquals("Mana Siphon", state.delayedTriggers.values.single().snapshots.single { it.id == spell }.characteristics?.name)
        assertNull(state.obj(spell), "the spell has left")
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertTrue(state.forgetOlderTurns().isNotEmpty())
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        val trigger = state.stackItems.getValue(state.stack.single())
        assertEquals<ObjectId?>(spell, trigger.source)
        val seen = trigger.snapshots.single { it.id == spell }
        assertEquals("Mana Siphon" to Zone.Stack, seen.characteristics?.name to seen.zone)
        allPass()
        assertEquals(List<Color?>(3) { null }, alice.pool.map { it.color })
        assertEquals(List<ObjectId?>(3) { spell }, alice.pool.map { it.source })
        assertEquals(List<String?>(3) { "Mana Siphon" }, alice.pool.map { it.sourceThen?.name })
    }

    /** What is kept as the ability is created never stands for a permanent that is still there, nor for one that has left since: the
     * trigger's source is seen as it is when it triggers, or as it last was. */
    // CR 608.2h, 603.7c
    @Test
    fun aPermanentSourceIsSeenAsItIsOrLastWas() {
        for (dies in listOf(false, true)) scenario {
            alice.battlefield(tally)
            alice.hand(surge, snuff)
            alice.library("Island", "Island")
            bob.library("Island", "Island")
            alice.activates(tally)
            allPass()
            alice.casts(surge, target = tally)
            allPass()
            val source = card(tally)
            if (dies) { alice.casts(snuff, target = tally); allPass() }
            advanceTo(TurnStep.Upkeep, turn = 2)
            val trigger = state.stackItems.getValue(state.stack.single())
            assertEquals(source, trigger.source)
            assertEquals(3, trigger.snapshots.single { it.id == source }.characteristics?.power, "dies: $dies")
        }
    }
}
