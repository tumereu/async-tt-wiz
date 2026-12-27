package arcanum.engine.sets.reaudit

import arcanum.api.Affected
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.setup.GameResult
import arcanum.engine.setup.result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 29 (push 2026-12-22), played: harmonize with another alternative cost (CR 118.9a) and given by an effect (CR
 * 400.7g, 702.180a), a player who loses to an effect leaving at once (CR 104.5, 800.4a), the starting player's first draw step (CR 103.8a),
 * the end of the game during a resolution (CR 104.1) and the order of legend rule choices (CR 101.4). The cards are invented, with real
 * cards' oracle wording.
 */
class ReauditCr29ScenariosTest {
    private val ogre = Cards.invent("Quarry Ogre C29", "{2}{R}", "Creature — Ogre", "", "3/3")

    private fun Scenario.libraries(count: Int = 5) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    // ---- 1. Harmonize and another alternative cost (CR 118.9a)

    private val saga = Cards.invent("Ember Prelude C29", "{1}{U}", "Sorcery",
        "The next instant or sorcery spell you cast this turn can be cast without paying its mana cost.")
    private val harmonized = Cards.invent("Ember Chorale C29", "{2}{R}", "Sorcery",
        "Ember Chorale C29 deals 3 damage to any target.\nHarmonize {5}{R}")
    private val flashed = Cards.invent("Ember Echoes C29", "{2}{R}", "Sorcery",
        "Ember Echoes C29 deals 3 damage to any target.\nFlashback {5}{R}")

    private val bolt = Cards.invent("Ember Dart C29", "{2}{R}", "Sorcery", "Ember Dart C29 deals 3 damage to any target.")

    // CR 118.9a, 702.180a, 702.34a: from the graveyard only for its own cost, never for nothing; from the hand for nothing
    @Test
    fun harmonizeOrFlashbackTakesNoOtherAlternativeCost() = scenario {
        libraries()
        alice.battlefield("Island", "Island")
        alice.hand(saga, bolt)
        alice.graveyard(harmonized, flashed)
        alice.casts(saga)
        playOut()
        val casts = Engine.options(state, alice.id).filterIsInstance<Input.Cast>()
        assertTrue(casts.none { it.card == card(harmonized) || it.card == card(flashed) }, "$casts")
        val free = casts.first { it.card == card(bolt) && it.way.alternative != null }.way
        listOf(harmonized, flashed).forEach { name ->
            assertFailsWith<IllegalArgumentException> { perform(Input.Cast(alice.id, card(name), free)) }
        }
    }

    // ---- 2. Harmonize given by an effect (CR 400.7g, 702.180a)

    private val adept = Cards.invent("Chorus Adept C29", "{1}{U}", "Creature — Human Bard",
        "When this creature enters, target instant or sorcery card in your graveyard gains harmonize until end of turn. Its harmonize cost is " +
            "equal to its mana cost.", "1/1")
    private val study = Cards.invent("Tidal Study C29", "{3}{U}", "Sorcery", "Draw two cards.")

    // CR 702.180a: {3}{U} less the tapped creature's 3 power: one Island pays it
    @Test
    fun harmonizeGivenByAnEffectIsReducedByTheTappedCreature() = scenario {
        libraries()
        alice.battlefield("Island", "Island", "Island", ogre)
        alice.hand(adept)
        alice.graveyard(study)
        alice.casts(adept)
        playOut(study)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(study) }, "it can be cast for {U}")
        alice.casts(study, choosing = listOf(ogre))
        playOut()
        expect {
            ogre.tapped shouldBe true
            alice.exile has study
            alice.hand.size shouldBe 2
        }
        assertTrue(state.effects.values.none { it.grantedAs != null && it.locked.orEmpty().any { id -> state.obj(id) != null } })
    }

    // CR 601.2: a cast taken back leaves nothing of the ability behind, and the card can be cast so again
    @Test
    fun aHarmonizeCastTakenBack() = scenario {
        libraries()
        alice.battlefield("Island", "Island", "Island", ogre)
        alice.hand(adept)
        alice.graveyard(study)
        alice.casts(adept)
        playOut(study)
        val effects = state.effects.keys.toSet()
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().first { it.card == card(study) })
        assertTrue(pending != null)
        perform(Input.Cancel(alice.id))
        assertEquals(effects, state.effects.keys.toSet())
        assertEquals(Zone.Graveyard, state.objOrThrow(card(study)).zone)
        alice.casts(study, choosing = listOf(ogre))
        playOut()
        expect { alice.exile has study }
    }

    // ---- 3. A player who loses to an effect leaves at once (CR 104.5, 800.4a)

    private val bell = Cards.invent("Thirteenth Chime C29", "{B}", "Sorcery",
        "Each player with exactly 13 life loses the game, then each player gains 1 life.")
    private val ban = Cards.invent("Ashen Edict C29", "{1}{R}", "Enchantment", "Players can't gain life.")

    // CR 800.4a: Bob's enchantment is gone before the next instruction, so the others gain life
    @Test
    fun whatALosingPlayerOwnsLeavesBeforeTheNextInstruction() = scenario(players = 3) {
        libraries()
        val carol = players[2]
        alice.battlefield("Swamp")
        alice.hand(bell)
        bob.life = 13
        bob.battlefield(ban)
        alice.casts(bell)
        playOut()
        assertTrue(state.player(bob.id).lost)
        assertEquals(null, state.result)
        assertTrue(state.battlefield.none { state.objOrThrow(it).owner == bob.id })
        expect {
            alice.life shouldBe 21
            carol.life shouldBe 21
            bob.life shouldBe 13
            alice.graveyard has bell
        }
    }

    // CR 104.5, 608.2: the controller of the resolving spell loses: its card leaves the game with them, the rest of it still happens
    @Test
    fun theResolvingSpellsControllerLoses() = scenario(players = 3) {
        libraries()
        val carol = players[2]
        alice.battlefield("Swamp")
        alice.hand(bell)
        alice.life = 13
        alice.casts(bell)
        playOut()
        assertTrue(state.player(alice.id).lost)
        assertTrue(state.stack.isEmpty())
        assertEquals(bob.id, state.priority.holder)
        expect {
            bob.life shouldBe 21
            carol.life shouldBe 21
        }
    }

    // CR 104.4a: all lose at once: a draw
    @Test
    fun allLoseToOneEffect() = scenario(players = 3) {
        libraries()
        alice.battlefield("Swamp")
        alice.hand(bell)
        players.forEach { it.life = 13 }
        alice.casts(bell)
        playOut()
        assertEquals(GameResult.Draw, state.result)
    }

    // ---- 4. The starting player's first draw step (CR 103.8a, 500.11)

    private val insight = Cards.invent("Shared Vision C29", "{1}{U}{U}", "Enchantment",
        "Flash\nAt the beginning of each player's draw step, that player draws an additional card.")

    private fun Scenario.steps(turn: Int) = state.log.map { it.change }.filterIsInstance<Change.Step>().filter { it.after.number == turn && it.after.step != it.before.step }.map { it.after.step }

    // CR 103.8a, 500.11: no draw step on turn 1: nothing triggers in it and nobody has priority there; Bob's turn has one
    @Test
    fun theFirstTurnHasNoDrawStep() = scenario {
        turn(1, step = TurnStep.Upkeep)
        libraries()
        bob.battlefield(insight)
        allPass()
        assertEquals(TurnStep.PrecombatMain, state.turn.step)
        assertEquals(listOf(TurnStep.PrecombatMain), steps(1))
        assertTrue(state.stack.isEmpty())
        expect { alice.hand.size shouldBe 0 }
        advanceTo(TurnStep.Draw, turn = 2)
        playOut()
        expect { bob.hand.size shouldBe 2 }
    }

    // CR 614.10a, 500.11: an effect skipping Alice's next draw step waits for one that exists: her second turn's
    @Test
    fun aSkippedDrawStepIsNotTheFirstTurns() = scenario {
        turn(1, step = TurnStep.Upkeep)
        libraries()
        val skip = effect(alice, Mechanic.SkipStep(TurnStep.Draw), affects = Affected.Players(Players.You), duration = Duration.Indefinitely)
        state._effects[skip] = state.effects.getValue(skip).copy(usesLeft = 1)
        advanceTo(TurnStep.PrecombatMain)
        assertTrue(skip in state.effects)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertTrue(skip !in state.effects)
        expect { alice.hand.size shouldBe 0 }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 500.8, 501.1: an additional beginning phase of the first turn has its draw step
    @Test
    fun anAdditionalBeginningPhaseOfTheFirstTurnHasADrawStep() = scenario {
        turn(1, step = TurnStep.PostcombatMain)
        libraries()
        state._turn = state.turn.copy(extraPhases = listOf(TurnStep.Untap))
        advanceTo(TurnStep.Draw)
        assertEquals(1, state.turn.number)
        expect { alice.hand.size shouldBe 1 }
        allPass()
        assertEquals(TurnStep.End, state.turn.step)
    }

    // CR 103.8c: with three players the first turn has its draw step
    @Test
    fun theFirstTurnOfAMultiplayerGameHasADrawStep() = scenario(players = 3) {
        state._skipFirstDraw = false
        turn(1, step = TurnStep.Upkeep)
        libraries()
        allPass()
        assertEquals(TurnStep.Draw, state.turn.step)
        expect { alice.hand.size shouldBe 1 }
    }

    // ---- 5. The game ends as a player wins, during a resolution (CR 104.1)

    private val maniac = Cards.invent("Archive Fanatic C29", "{2}{U}", "Creature — Human Wizard",
        "If you would draw a card while your library has no cards in it, you win the game instead.", "2/2")
    private val shared = Cards.invent("Shared Study C29", "{U}", "Sorcery", "Each player draws a card.")

    // CR 104.1, 104.2b, 121.2c: Alice's draw comes first and wins; Bob's never happens
    @Test
    fun theFirstToWinWins() = scenario {
        alice.battlefield(maniac, "Island")
        bob.battlefield(maniac)
        alice.hand(shared)
        alice.casts(shared)
        playOut()
        assertEquals(GameResult.Won(alice.id), state.result)
        assertEquals(null, pending)
    }

    // The same with three players, in Bob's turn: Bob is first in turn order (CR 101.4)
    @Test
    fun theFirstToWinWinsWithThreePlayers() = scenario(players = 3) {
        turn(5, active = bob)
        players.forEach { it.battlefield(maniac) }
        bob.battlefield("Island")
        bob.hand(shared)
        bob.casts(shared)
        playOut()
        assertEquals(GameResult.Won(bob.id), state.result)
    }

    private val triumph = Cards.invent("Reckless Triumph C29", "{U}", "Sorcery", "You lose 20 life. You win the game.")

    // CR 104.1: the game has ended before state-based actions could see Alice's 0 life
    @Test
    fun aWinAtNoLife() = scenario {
        libraries()
        alice.battlefield("Island")
        alice.hand(triumph)
        alice.casts(triumph)
        playOut()
        assertEquals(GameResult.Won(alice.id), state.result)
    }

    // ---- 6. Legend rule choices in turn order (CR 101.4, 704.5j)

    private val queen = Cards.invent("Queen of Splinters C29", "{1}{W}", "Legendary Creature — Human Noble", "", "2/2")
    private val warden = Cards.invent("Warden of Cinders C29", "{1}{R}", "Legendary Creature — Human Soldier", "", "2/2")

    @Test
    fun legendRuleChoicesInTurnOrder() = scenario(players = 3) {
        val carol = players[2]
        turn(5, active = bob)
        libraries()
        alice.battlefield(warden, warden)
        carol.battlefield(warden, warden)
        bob.battlefield(queen, queen)
        settle()
        val asked = mutableListOf<arcanum.engine.state.PlayerId>()
        while (pending is Decision.LegendRule) {
            val d = decision<Decision.LegendRule>()
            asked += d.player
            answer(Answer.Keep(d.among.first()))
        }
        assertEquals(listOf(bob.id, carol.id, alice.id), asked)
        assertEquals(3, state.battlefield.size)
    }
}
