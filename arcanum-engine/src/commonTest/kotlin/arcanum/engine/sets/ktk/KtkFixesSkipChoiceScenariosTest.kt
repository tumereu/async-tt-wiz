package arcanum.engine.sets.ktk

import arcanum.api.Affected
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerControl
import arcanum.engine.state.PlayerId
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** KTK fixes: two effects that would skip the same turn or step (CR 614.10, 614.10a, 616.1, 616.1e, f): the player whose turn or step it is chooses
 * which one does, and a skip of their next one that isn't chosen waits for a later one. */
class KtkFixesSkipChoiceScenariosTest {
    private val sundial = Cards.invent("Sundial of Stolen Noons", "{5}", "Legendary Artifact",
        "If a player would begin an extra turn, that player skips that turn instead.")
    private val drowse = Cards.invent("Noonday Drowse", "{U}", "Sorcery",
        "Flip two coins. Target opponent skips their next X turns, where X is the number of coins that came up heads.")
    private val gift = Cards.invent("Noonday Gift", "{U}", "Sorcery", "Target player takes two extra turns after this one.")
    private val fast = Cards.invent("Noonday Fast", "{1}{B}", "Enchantment", "Skip your draw step.")
    private val stupor = Cards.invent("Noonday Stupor", "{1}{B}", "Enchantment", "Skip your untap step.")
    private val lapse = Cards.invent("Noonday Lapse", "{B}", "Sorcery", "Target player skips their next draw step.")
    private val torpor = Cards.invent("Noonday Torpor", "{B}", "Sorcery", "Target player skips their next untap step.")
    private val vigil = Cards.invent("Noonday Vigil", "{W}", "Enchantment", "At the beginning of your upkeep, you gain 1 life.")
    private val undoing = Cards.invent("Noonday Undoing", "{B}", "Instant", "Destroy target permanent.")

    private val everyExtra = "If a player would begin an extra turn, that player skips that turn instead."

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    /** [player] casts [spell] now, and everything resolves. */
    private fun Scenario.play(player: ScenarioPlayer, spell: String, target: String? = null) {
        player.castsWithoutCosts(spell, target = target)
        resolveAll()
    }

    /** Players pass until [turn] has begun or a question is open. */
    private fun Scenario.goTo(turn: Int, step: TurnStep = TurnStep.Upkeep) {
        var guard = 200
        while (pending == null && (state.turn.number != turn || state.turn.step != step) && guard-- > 0)
            if (state.priority.holder == null) declareNone() else passPriority()
        assertTrue(guard > 0, "never reached $step of turn $turn")
    }

    /** The open question is [player]'s, between the effects with these [texts]. */
    private fun Scenario.asked(player: ScenarioPlayer, vararg texts: String) {
        val d = decision<Decision.ChooseReplacement>()
        assertEquals(player.id, d.player)
        assertEquals(texts.toList(), d.options.map { it.text })
    }

    /** [player] has the effect saying [text] applied. */
    private fun Scenario.applies(text: String) =
        answer(Answer.Replacement(decision<Decision.ChooseReplacement>().options.first { it.text == text }.index))

    private fun Scenario.active(turn: Int): PlayerId {
        goTo(turn)
        assertNull(pending)
        return state.turn.active
    }

    /** Three players on turn 1, Alice's, with the Sundial out; Bob is to skip [turns] turns and to take two extra ones. */
    private fun Scenario.bobSkipsAndGetsTurns(turns: Int) {
        libraries()
        alice.battlefield(sundial)
        alice.hand(drowse, gift)
        random(Answer.CoinFlip(true), Answer.CoinFlip(turns == 2))
        play(alice, drowse, "bob")
        play(alice, gift, "bob")
        assertEquals(List(turns) { bob.id }, state.turn.skippedTurns)
        assertEquals(List(2) { bob.id }, state.turn.extraTurns)
    }

    // ---- Turns

    // CR 616.1, 616.1e: Bob, whose turn it would be, chooses, though the turn that ended and the effects are Alice's. CR 614.10a: his "next turn" skip
    // satisfied by the first extra turn, nothing is left for his own next turn: he takes it
    @Test
    fun theSkipOfTheNextTurnIsUsedByAnExtraTurn() = scenario(players = 3) {
        bobSkipsAndGetsTurns(1)
        goTo(2)
        assertEquals(1, state.turn.number, "asked before the turn begins")
        asked(bob, everyExtra, "Skip your next turn")
        assertEquals(card(sundial), decision<Decision.ChooseReplacement>().options[0].source)
        assertTrue(decision<Decision.ChooseReplacement>().options[1].source != null, "the spell that said it")
        applies("Skip your next turn")
        assertNull(pending, "the second extra turn is skipped by the Sundial, the only effect left")
        assertEquals(listOf(bob.id, carol.id, alice.id), listOf(2, 3, 4).map { active(it) })
        assertEquals(emptyList(), state.turn.skippedTurns)
        assertEquals(emptyList(), state.turn.extraTurns)
    }

    // CR 614.10a: the Sundial skips both extra turns (asked once: keeping the other for the second one gives the same), so the skip of Bob's next turn
    // waits for his own, and the one after that is taken
    @Test
    fun theSkipOfTheNextTurnWaitsForALaterTurn() = scenario(players = 3) {
        bobSkipsAndGetsTurns(1)
        goTo(2)
        applies(everyExtra)
        assertNull(pending)
        assertEquals(listOf(carol.id, alice.id, bob.id), listOf(2, 3, 4).map { active(it) })
    }

    // CR 616.1f: two skips and two extra turns: chosen for each; one used, one kept for Bob's own next turn
    @Test
    fun eachSkippedTurnIsChosenFor() = scenario(players = 3) {
        bobSkipsAndGetsTurns(2)
        goTo(2)
        asked(bob, everyExtra, "Skip your next 2 turns")
        applies("Skip your next 2 turns")
        asked(bob, everyExtra, "Skip your next turn")
        applies(everyExtra)
        assertEquals(listOf(carol.id, alice.id, bob.id), listOf(2, 3, 4).map { active(it) })
    }

    // CR 616.1: each player about their own extra turn, as it comes (CR 500.7); Alice, with nothing else to skip hers, isn't asked
    @Test
    fun eachPlayerChoosesForTheirOwnTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(sundial)
        state._turn = state.turn.copy(extraTurns = listOf(carol.id, alice.id, bob.id), skippedTurns = listOf(bob.id, carol.id))
        goTo(2)
        asked(carol, everyExtra, "Skip your next turn")
        applies(everyExtra)
        asked(bob, everyExtra, "Skip your next turn")
        applies("Skip your next turn")
        assertEquals(listOf(carol.id), state.turn.skippedTurns)
        assertEquals(listOf(bob.id, alice.id, bob.id, carol.id), listOf(2, 3, 4, 5).map { active(it) })
    }

    // CR 616.1: effects with one outcome aren't asked about: two skips of the next turn without the Sundial, and two Sundials without a skip
    @Test
    fun oneOutcomeIsNotAsked() {
        scenario(players = 3) {
            libraries()
            state._turn = state.turn.copy(extraTurns = listOf(bob.id), skippedTurns = listOf(bob.id, bob.id))
            assertEquals(listOf(carol.id, alice.id, bob.id), listOf(2, 3, 4).map { active(it) })
        }
        scenario(players = 3) {
            libraries()
            alice.battlefield(sundial)
            bob.battlefield(sundial)
            state._turn = state.turn.copy(extraTurns = listOf(bob.id))
            assertEquals(listOf(bob.id, carol.id), listOf(2, 3).map { active(it) })
        }
    }

    // CR 724.1: a player controlled during their turn is until the next turn begins, so their controller chooses for them
    @Test
    fun aControlledPlayersControllerChooses() = scenario(players = 3) {
        libraries()
        alice.battlefield(sundial)
        state._turn = state.turn.copy(controlNext = listOf(PlayerControl(bob.id, carol.id)))
        goTo(2)
        change(Changes.step(state, state.turn.copy(extraTurns = listOf(bob.id), skippedTurns = listOf(bob.id))))
        goTo(3)
        asked(bob, everyExtra, "Skip your next turn")
        assertEquals(carol.id, Host.decider(state, bob.id))
        applies(everyExtra)
        assertEquals(carol.id, active(3))
        assertEquals(bob.id, Host.decider(state, bob.id))
    }

    // The question can be taken back and answered the other way, and a game kept with it open goes on the same (D56-D59)
    @Test
    fun theChoiceIsRevertedAndTakenAgain() = scenario(players = 3) {
        bobSkipsAndGetsTurns(1)
        advanceTo(TurnStep.End)
        var before = state.deepCopy()
        var outcome = passPriority()
        while (pending == null) { before = state.deepCopy(); outcome = passPriority() }
        val asking = state.deepCopy()
        val open = decision<Decision.ChooseReplacement>()
        val restored = Json.decodeFromString(GameState.serializer(), Json.encodeToString(GameState.serializer(), asking))
        assertEquals(asking, restored)
        val results = open.options.map { option ->
            val game = restored.deepCopy()
            val answered = Engine.perform(game, Input.Answer(open.id, Answer.Replacement(option.index)))
            answered.changes.forEach { game.apply(it) }
            val turns = game.turn.active to game.turn.skippedTurns
            answered.changes.asReversed().forEach { game.revert(it) }
            game._timestampCounter = asking.timestampCounter
            assertEquals(asking, game)
            turns
        }
        // The Sundial for both extra turns: the other skips Bob's own turn, next in order, and Carol's begins; else Bob's own begins
        assertEquals(listOf(carol.id to emptyList(), bob.id to emptyList<PlayerId>()), results)
        val back = asking.deepCopy()
        outcome.changes.asReversed().forEach { back.revert(it) }
        assertEquals(before.turn, back.turn)
        assertNull(back.pending)
    }

    // CR 800.4a: the player asked leaves the game: they take no turn, and nobody chooses for them
    @Test
    fun thePlayerAskedLeaves() = scenario(players = 3) {
        bobSkipsAndGetsTurns(1)
        goTo(2)
        perform(Input.Concede(bob.id))
        assertNull(pending)
        assertEquals(listOf(carol.id, alice.id), listOf(2, 3).map { active(it) })
    }

    // CR 800.4a: the Sundial leaves with its owner: only the skip of Bob's next turn is left, used by the first extra turn; he takes the second
    @Test
    fun theOwnerOfOneEffectLeaves() = scenario(players = 3) {
        bobSkipsAndGetsTurns(1)
        goTo(2)
        perform(Input.Concede(alice.id))
        assertNull(pending)
        assertEquals(listOf(bob.id, bob.id, carol.id), listOf(2, 3, 4).map { active(it) })
        assertEquals(emptyList(), state.turn.skippedTurns)
    }

    // ---- Steps

    // CR 616.1, 614.10a: the enchantment skips this draw step and the other effect waits; with the enchantment gone it skips the next one, and the one
    // after that is taken
    @Test
    fun aSkipOfTheNextDrawStepWaits() = scenario(players = 3) {
        libraries()
        bob.battlefield(fast)
        alice.hand(lapse, undoing)
        play(alice, lapse, "bob")
        goTo(2, TurnStep.PrecombatMain)
        assertEquals(TurnStep.Upkeep, state.turn.step)
        asked(bob, "Skip your draw step.", "Skip your next draw step")
        assertEquals(card(fast), decision<Decision.ChooseReplacement>().options[0].source)
        applies("Skip your draw step.")
        assertEquals(TurnStep.PrecombatMain, state.turn.step)
        assertEquals(bob.id, state.priority.holder)
        goTo(4, TurnStep.PrecombatMain)
        play(alice, undoing, fast)
        goTo(5, TurnStep.PrecombatMain)
        expect { bob.hand.size shouldBe 0 }
        assertNull(pending)
        goTo(8, TurnStep.PrecombatMain)
        expect { bob.hand.size shouldBe 1 }
    }

    // CR 614.10a: chosen, the effect is satisfied: with the enchantment gone the next draw step is taken
    @Test
    fun aSkipOfTheNextDrawStepIsUsed() = scenario(players = 3) {
        libraries()
        bob.battlefield(fast)
        alice.hand(lapse, undoing)
        play(alice, lapse, "bob")
        goTo(2, TurnStep.PrecombatMain)
        applies("Skip your next draw step")
        assertTrue(state.effects.isEmpty())
        goTo(4, TurnStep.PrecombatMain)
        play(alice, undoing, fast)
        goTo(5, TurnStep.PrecombatMain)
        expect { bob.hand.size shouldBe 1 }
    }

    // CR 502.1, 614.10: the first step of a turn: Bob chooses as his turn has begun without it; then his upkeep goes on as ever (its trigger, priority)
    @Test
    fun theUntapStepOfANewTurn() = scenario(players = 3) {
        libraries()
        bob.battlefield(stupor, vigil)
        bob.battlefield("Forest", tapped = true)
        alice.hand(torpor)
        play(alice, torpor, "bob")
        goTo(2)
        asked(bob, "Skip your untap step.", "Skip your next untap step")
        assertEquals(bob.id, state.turn.active)
        applies("Skip your untap step.")
        assertEquals(TurnStep.Upkeep, state.turn.step)
        assertEquals(1, state.stack.size)
        resolveAll()
        expect {
            "Forest".tapped shouldBe true
            bob.life shouldBe 21
        }
        assertEquals(1, state.effects.size)
        goTo(5)
        asked(bob, "Skip your untap step.", "Skip your next untap step")
        applies("Skip your next untap step")
        assertTrue(state.effects.isEmpty())
        goTo(8)
        assertNull(pending)
    }

    // CR 724.1: the player controlling Bob during the turn that begins chooses for him
    @Test
    fun theUntapStepOfAControlledTurn() = scenario(players = 3) {
        libraries()
        bob.battlefield(stupor)
        alice.hand(torpor)
        play(alice, torpor, "bob")
        change(Changes.step(state, state.turn.copy(controlNext = listOf(PlayerControl(bob.id, carol.id)))))
        goTo(2)
        asked(bob, "Skip your untap step.", "Skip your next untap step")
        assertEquals(carol.id, Host.decider(state, bob.id))
        applies("Skip your untap step.")
        assertNull(pending)
    }

    // CR 616.1: a turn's choice and then its first step's: Bob's own turn after the extra ones begins without its untap step
    @Test
    fun aTurnThenItsUntapStep() = scenario(players = 3) {
        bob.battlefield(stupor)
        alice.hand(torpor)
        bobSkipsAndGetsTurns(1)
        play(alice, torpor, "bob")
        goTo(2)
        applies("Skip your next turn")
        asked(bob, "Skip your untap step.", "Skip your next untap step")
        applies("Skip your untap step.")
        assertEquals(bob.id, active(2))
        assertEquals(1, state.effects.size)
    }

    // CR 614.10a, 616.1: two skips of the next draw step give the same whichever is used: without another effect no question, and both draw steps
    // are skipped
    @Test
    fun alikeSkipsAreNotAskedAbout() = scenario(players = 3) {
        libraries()
        alice.hand(lapse, lapse)
        play(alice, lapse, "bob")
        play(alice, lapse, "bob")
        goTo(2, TurnStep.PrecombatMain)
        assertEquals(1, state.effects.size)
        goTo(5, TurnStep.PrecombatMain)
        assertNull(pending)
        assertTrue(state.effects.isEmpty())
        expect { bob.hand.size shouldBe 0 }
        goTo(8, TurnStep.PrecombatMain)
        expect { bob.hand.size shouldBe 1 }
    }

    // CR 616.1: beside an effect skipping each draw step, and another like it, they are one of two options
    @Test
    fun alikeSkipsAreOneOption() = scenario(players = 3) {
        libraries()
        bob.battlefield(fast)
        effect(bob, Mechanic.SkipStep(TurnStep.Draw), affects = Affected.Players(Players.You), duration = Duration.Indefinitely)
        alice.hand(lapse, lapse)
        play(alice, lapse, "bob")
        play(alice, lapse, "bob")
        goTo(2, TurnStep.PrecombatMain)
        assertEquals(2, decision<Decision.ChooseReplacement>().options.size)
        assertEquals("Skip your next 2 draw steps", decision<Decision.ChooseReplacement>().options[1].text)
        answer(Answer.Replacement(1))
        assertEquals(2, state.effects.size)
        goTo(5, TurnStep.PrecombatMain)
        assertEquals("Skip your next draw step", decision<Decision.ChooseReplacement>().options[1].text)
    }

    // CR 616.1: skips of the next draw step that last differently leave different ones, so Bob chooses: the one kept only until his turn ends is gone
    // after it, the other skips the draw step after that
    @Test
    fun skipsThatLastDifferentlyAreChosenBetween() = scenario(players = 3) {
        libraries()
        listOf(Duration.Indefinitely, Duration.UntilEndOfYourNextTurn).forEach { d ->
            val id = effect(bob, Mechanic.SkipStep(TurnStep.Draw), affects = Affected.Players(Players.You), duration = d)
            state._effects[id] = state.effects.getValue(id).copy(usesLeft = 1)
        }
        goTo(2, TurnStep.PrecombatMain)
        assertEquals(2, decision<Decision.ChooseReplacement>().options.size)
        answer(Answer.Replacement(1))
        assertEquals(listOf<Duration>(Duration.Indefinitely), state.effects.values.map { it.duration })
        goTo(5, TurnStep.PrecombatMain)
        assertNull(pending)
        expect { bob.hand.size shouldBe 0 }
        assertTrue(state.effects.isEmpty())
    }

    // CR 500.9, 616.1f: the draw step and an additional one skipped one after the other: used for one, or kept for both and asked once
    @Test
    fun additionalStepsAreSkippedToo() {
        fun skipped(first: String, left: Int) = scenario(players = 3) {
            libraries()
            bob.battlefield(fast)
            alice.hand(lapse)
            play(alice, lapse, "bob")
            goTo(2)
            change(Changes.step(state, state.turn.copy(extraSteps = listOf(TurnStep.Draw))))
            goTo(2, TurnStep.PrecombatMain)
            applies(first)
            assertNull(pending)
            assertEquals(TurnStep.PrecombatMain, state.turn.step)
            assertEquals(left, state.effects.size)
            expect { bob.hand.size shouldBe 0 }
        }
        skipped("Skip your draw step.", left = 1)
        skipped("Skip your next draw step", left = 0)
    }
}
