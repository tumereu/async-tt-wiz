package arcanum.engine.sets.ktk

import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Mechanic
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** KTK sweep: siblings of the set's fixes: which of several effects applies to one event (CR 616.1), and what waits for the next turn (CR 603.7b, 614.10a). */
class KtkSweepScenariosTest {
    private val locket = Cards.invent("Thawing Locket", "{0}", "Artifact", "{T}, Sacrifice this artifact: Draw a card at the beginning of the next turn's upkeep.")
    private val dawnless = Cards.invent("Dawnless Edict", "{1}{W}", "Enchantment", "Skip your upkeep step.")
    private val boar = Cards.invent("Tuskward Boar", "{3}{G}", "Creature — Boar", "", "4/4")
    private val aegis = Cards.invent("Tuskward Aegis", "{W}", "Instant", "Prevent the next 3 damage that would be dealt to target creature this turn.")
    private val hush = Cards.invent("Tuskward Hush", "{W}", "Instant", "Prevent all damage that would be dealt to target creature this turn.")
    private val dart = Cards.invent("Tuskward Dart", "{R}", "Instant", "Tuskward Dart deals 3 damage to target creature.")
    private val musing = Cards.invent("Tuskward Musing", "{1}{U}", "Sorcery", "Draw two cards.")
    private val ambush = Cards.invent("Tuskward Ambush", "{3}{R}", "Enchantment", "{0}: Reveal the top card of your library. If it isn't a creature card, " +
        "put it into your graveyard. Otherwise, put that card onto the battlefield. That creature gains haste. Sacrifice it at the beginning of the next end step.")
    private val terrain = Cards.invent("Tuskward Terrain", "{G}", "Sorcery", "Reveal cards from the top of your library until you reveal two land cards. Put those land cards " +
        "onto the battlefield and the rest on the bottom of your library in a random order. Sacrifice those lands at the beginning of the next end step.")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    private fun Scenario.play(player: ScenarioPlayer, spell: String, target: String) {
        player.castsWithoutCosts(spell, target = target)
        resolveAll()
    }

    private fun Scenario.goTo(turn: Int, step: TurnStep) {
        var guard = 200
        while (pending == null && (state.turn.number != turn || state.turn.step != step) && guard-- > 0)
            if (state.priority.holder == null) declareNone() else passPriority()
        assertTrue(guard > 0, "never reached $step of turn $turn")
    }

    // ---- What is scheduled for the next turn

    // CR 603.7b, 614.10a: the next turn has no upkeep, so what was scheduled for it never happens, not in a later turn's
    @Test
    fun nextTurnsUpkeepSkippedDrawsNothingLater() = scenario(players = 3) {
        libraries()
        alice.battlefield(locket)
        bob.battlefield(dawnless)
        alice.activates(locket)
        resolveAll()
        val before = alice.hand.size
        goTo(3, TurnStep.PrecombatMain)
        assertEquals(before, alice.hand.size)
    }

    // CR 603.7b, 500.8: another upkeep of the same turn isn't the next turn's; that one draws, once
    @Test
    fun anotherUpkeepOfThisTurnIsntTheNextTurns() = scenario {
        turn(1, step = TurnStep.PostcombatMain)
        libraries()
        state._turn = state.turn.copy(extraPhases = listOf(TurnStep.Untap))
        alice.battlefield(locket)
        alice.activates(locket)
        resolveAll()
        goTo(1, TurnStep.Upkeep)
        assertTrue(state.stack.isEmpty(), "Not in this turn's additional upkeep")
        val before = alice.hand.size
        goTo(2, TurnStep.Draw)
        assertEquals(before + 2, alice.hand.size, "One in the additional phase's draw step, one from the locket")
    }

    // ---- Which prevention applies (CR 616.1, 616.1e)

    private fun Scenario.shielded(spell: String) {
        bob.battlefield(boar, counters = listOf(CounterKind.Shield to 1))
        bob.hand(spell)
        alice.hand(dart)
        play(bob, spell, boar)
        alice.castsWithoutCosts(dart, target = boar)
        resolveAll()
    }

    // CR 616.1e, 122.1c, 615.7: either would prevent all of it and be used up: the creature's controller chooses which
    @Test
    fun itsControllerChoosesBetweenAShieldCounterAndAShield() = listOf(true, false).forEach { counterFirst ->
        scenario(players = 3) {
            shielded(aegis)
            val d = decision<Decision.ChooseReplacement>()
            assertEquals(bob.id, d.player)
            assertEquals(setOf("Prevent that damage and remove a shield counter", "Prevent the next 3 damage"), d.options.map { it.text }.toSet())
            answer(Answer.Replacement(d.options.first { (it.source == card(boar)) == counterFirst }.index))
            resolveAll()
            assertNull(pending)
            val o = state.objOrThrow(card(boar))
            assertEquals(0, o.damage)
            assertEquals(if (counterFirst) 0 else 1, o.counters(CounterKind.Shield))
            assertEquals(if (counterFirst) 1 else 0, state.effects.values.count { it.amountLeft == 3 })
        }
    }

    // CR 616.1: an effect that prevents it all and isn't used up leaves nothing for the shield counter to prevent: nothing is asked or lost
    @Test
    fun aShieldCounterIsKeptWhileAllDamageIsPrevented() = scenario {
        shielded(hush)
        assertNull(pending)
        val o = state.objOrThrow(card(boar))
        assertEquals(0, o.damage)
        assertEquals(1, o.counters(CounterKind.Shield))
    }

    // ---- What a card put onto the battlefield became

    // CR 400.7j, 608.2c, 603.7c: "that creature" and "it" are the permanent the revealed card became
    @Test
    fun aRevealedCardPutOntoTheBattlefieldIsTheCreatureThatGainsHasteAndIsSacrificed() = scenario {
        libraries()
        alice.library(boar)
        alice.battlefield(ambush)
        alice.activates(ambush)
        resolveAll()
        assertTrue(view()[card(boar)]!!.characteristics!!.hasKeyword(arcanum.api.Keyword.Haste))
        goTo(2, TurnStep.Upkeep)
        expect { alice.graveyard has boar }
    }

    // CR 400.7j, 603.7c: the lands found and put onto the battlefield are those sacrificed
    @Test
    fun landsPutOntoTheBattlefieldAreSacrificedLater() = scenario {
        alice.library(boar, "Forest", "Mountain", "Island", "Island")
        bob.library("Island", "Island")
        alice.hand(terrain)
        alice.castsWithoutCosts(terrain)
        resolveAll()
        assertEquals(2, state.battlefield.size)
        goTo(2, TurnStep.Upkeep)
        assertEquals(0, state.battlefield.size)
    }

    // ---- A draw from an empty library (CR 614.11)

    private fun mayGainInstead(life: Int) = Mechanic.Replacement(EventPattern.Draw(PlayerFilter.You),
        instead = Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.Fixed(life))))), optional = true)

    // CR 616.1f: a replacement declined leaves the others to apply, with no card left to draw too
    @Test
    fun decliningOneReplacementOfAnEmptyDrawStillOffersTheOther() = scenario {
        effect(alice, mayGainInstead(2))
        effect(alice, mayGainInstead(5))
        alice.hand(musing)
        alice.castsWithoutCosts(musing)
        var declined = 0
        var guard = 20
        while (guard-- > 0 && (pending != null || state.stack.isNotEmpty())) when (val d = pending) {
            null -> passPriority()
            is Decision.ChooseReplacement -> answer(Answer.Replacement(d.options.first().index))
            is Decision.May -> answer(Answer.YesNo(declined++ % 2 == 1))
            else -> error("$d")
        }
        assertEquals(4, declined, "Both are offered for each draw")
        assertTrue(!state.player(alice.id).lost, "Neither card was drawn (CR 704.5b)")
    }
}
