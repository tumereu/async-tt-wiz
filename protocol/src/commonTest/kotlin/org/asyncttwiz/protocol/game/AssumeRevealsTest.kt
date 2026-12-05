@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.setup
import org.asyncttwiz.protocol.AssumeReveals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * LOB-135, LOB-152, LOB-153 (owner 2026-11-07): the game's assume reveal settings relax the information rule (TRN-067, TRN-071): with
 * "Allow assumes that reveal the opponent's library" (on by default) the other player's library cards don't hold back an
 * assumption, with "Allow assumes that reveal hands" (off by default) their hand cards don't either; face-down cards are
 * held back regardless, random results (coins, dice, random choices) only while "Reshuffle libraries on branch" is off
 * (owner 2026-12-05). The device and the server's check honour the same settings (the server checks cards only).
 */
class AssumeRevealsTest {
    private val augury = Cards.invent("Prying Augury", "{0}", "Sorcery", "Target player reveals the top two cards of their library.")
    private val exposure = Cards.invent("Prying Exposure", "{0}", "Sorcery", "Target player reveals their hand.")
    private val gamble = Cards.invent("Prying Gamble", "{0}", "Sorcery", "Target opponent loses 1 life, then reveals a card at random from their hand.")
    private val toss = Cards.invent("Review Toss", "{U}", "Instant", "Flip a coin. If you win the flip, you gain 6 life.")
    private val roll = Cards.invent("Review Roll", "{U}", "Instant", "Roll a d20.\n1—9 | You gain 2 life.\n10—20 | You gain 4 life.")
    private val peek = Cards.invent("Review Peek", "{U}", "Sorcery", "Flip a coin. If you win the flip, look at target player's hand.")
    private val wager = Cards.invent("Review Wager", "{U}", "Sorcery", "Flip a coin. If you win the flip, target opponent discards a card at random.")

    private fun hand(model: GameModel, player: PlayerId, name: String): ObjectId =
        model.engine.player(player).hand.first { model.engine.obj(it)?.definition?.faces?.first()?.name == name }

    private fun decks(spell: String) = List(40) { "Forest" } to (List(20) { "Island" } + List(20) { spell })

    /** Bob starts and keeps, Alice keeps and is away (his device assumes her passes up to his main phase, "Always"),
     * the game's settings [reveals]; Bob plays an Island and casts [spell] at Alice. */
    private fun bobCasts(spell: String, reveals: AssumeReveals, seed: Long = 3, outcomeCap: Int? = null): DeviceSim {
        val sim = DeviceSim(EngineGames(seed, decks(spell)))
        sim.reveals = reveals
        val bob = sim.bob
        sim.start(bob)
        sim.keepWhileAway(bob)
        val bobs = sim.device(bob)
        outcomeCap?.let { bobs.outcomeCap = it }
        assertEquals(GameDevice.Status.YourMove, bobs.status)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PlayLand(bob, hand(bobs.model, bob, "Island"))))
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, hand(bobs.model, bob, spell))) { m ->
            val d = m.engine.pending?.decision
            if (d == null || d is Decision.Random || d.player != bob) null
            else Engine.options(m.engine, bob, org.asyncttwiz.protocol.game.EnginePreferences.of(m.engine)).filterIsInstance<Input.Answer>().let { answers ->
                if (d is Decision.Targets) answers.first { (it.answer as Answer.Targets).chosen == listOf(TargetRef.Player(sim.alice)) } else answers.first()
            }
        })
        sim.settle()
        return sim
    }

    /** Whether Bob's device assumed Alice's pass over his spell, which resolved, with nothing shown beyond the settings. */
    private fun assumedThrough(sim: DeviceSim): Boolean {
        val bob = sim.bob
        assertTrue(sim.leaks.isEmpty(), "${sim.leaks}")
        return sim.server.state().engine.stack.isEmpty() &&
            sim.server.line().any { it.assumed?.assumedBy == bob && sim.server.stateAt(it.parentId).engine.stack.isNotEmpty() }
    }

    /** Whether Bob's device waits for Alice's real pass, the information rule holding back [held] (TRN-160: the texts say which). */
    private fun waitsForHiddenCards(sim: DeviceSim, held: GameDevice.Held = GameDevice.Held.Cards): Boolean =
        sim.device(sim.bob).status == GameDevice.Status.Waiting(GameDevice.Wait.HeldBack(held)) && sim.server.state().engine.stack.isNotEmpty()

    // LOB-135, LOB-152, TRN-067, TRN-071: with the library setting on (the game's default) Bob's device assumes Alice's pass over
    // his spell that reveals her library's top cards; with it off that assumption waits, as going on would show them
    @Test
    fun anOpponentsLibraryRevealIsAssumedOnlyWithTheLibrarySetting() {
        assertTrue(assumedThrough(bobCasts(augury, AssumeReveals())))
        assertTrue(waitsForHiddenCards(bobCasts(augury, AssumeReveals(library = false))))
    }

    // LOB-152, HIS-042 (owner 2026-11-26): with "Reshuffle libraries on branch" off a branch keeps the libraries' order, so a card
    // of hers seen on a line that may be discarded would stay where it was seen: the library setting then lets nothing through
    // and the assumption waits (an undo needs her approval past a reveal anyway, HIS-087: "on undo" changes nothing here)
    @Test
    fun anOpponentsLibraryRevealWaitsWhileBranchesKeepTheLibraries() {
        assertTrue(waitsForHiddenCards(bobCasts(augury, AssumeReveals(reshuffleOnBranch = false))))
        assertTrue(assumedThrough(bobCasts(augury, AssumeReveals(reshuffleOnUndo = false))))
    }

    // LOB-135, LOB-153, LOB-154, TRN-067, TRN-071: a reveal of her hand waits by default (hands off) and is assumed with the hands setting on,
    // also when the host turns it on during that wait (the change counts at once, outside undo)
    @Test
    fun anOpponentsHandRevealIsAssumedOnlyWithTheHandsSetting() {
        val waiting = bobCasts(exposure, AssumeReveals())
        assertTrue(waitsForHiddenCards(waiting))
        waiting.reveals = AssumeReveals(hands = true)
        waiting.settle()
        assertTrue(assumedThrough(waiting))
        assertTrue(assumedThrough(bobCasts(exposure, AssumeReveals(hands = true))))
    }

    // LOB-135, LOB-153: a card of her hand shown at random (a random pick among her hand) counts as her hand's, not as a random
    // result: it waits by default and is assumed with the hands setting on
    @Test
    fun aRandomCardOfHerHandFollowsTheHandsSetting() {
        assertTrue(waitsForHiddenCards(bobCasts(gamble, AssumeReveals())))
        assertTrue(assumedThrough(bobCasts(gamble, AssumeReveals(hands = true))))
    }

    // TRN-067, LOB-152, HIS-192 (owner report 2026-12-05, Mana Crypt): a coin flip or a die roll is assumed past while "Reshuffle
    // libraries on branch" is on (a branch works it out again), whatever "on undo" and the reveal settings say; with it off a branch
    // would give the same result, and the assumption waits as for a card of her library
    @Test
    fun aRandomResultIsAssumedPastWhileBranchesWorkItOutAgain() {
        assertTrue(assumedThrough(bobCasts(toss, AssumeReveals())))
        assertTrue(assumedThrough(bobCasts(toss, AssumeReveals(library = false, hands = true, reshuffleOnUndo = false))))
        assertTrue(assumedThrough(bobCasts(roll, AssumeReveals())))
        assertTrue(waitsForHiddenCards(bobCasts(toss, AssumeReveals(reshuffleOnBranch = false)), GameDevice.Held.Random))
        assertTrue(waitsForHiddenCards(bobCasts(roll, AssumeReveals(reshuffleOnBranch = false)), GameDevice.Held.Random))
    }

    // TRN-067, TRN-154 (owner 2026-12-05; abreview #9): a flip deciding a look at her hand waits whichever way the coin would land,
    // so the greyed Assume never tells the flip before it is made (a free undo of the cast would then roll it again): in games whose
    // flips come out both ways it waits in each
    @Test
    fun aFlipDecidingALookWaitsWhateverTheFlip() {
        val flips = mutableSetOf<Boolean>()
        for (seed in 3L..10L) {
            val sim = bobCasts(peek, AssumeReveals(), seed)
            assertTrue(waitsForHiddenCards(sim), "seed $seed")
            // The flip the line would make (the next coin of Bob's stream there)
            flips += sim.server.state().table.line.let { line ->
                (LineRandom.answer(sim.server.state().table.secret, line.stream, sim.bob, line.drawn(sim.bob), arcanum.engine.decision.RandomKind.CoinFlip)
                    as Answer.CoinFlip).won
            }
        }
        assertEquals(setOf(true, false), flips, "the games' flips come out both ways")
    }

    // TRN-067, TRN-154 (review of fix/coin-flip-assume): a flip deciding a random discard from her hand (hands setting off) waits
    // whichever way the coin would land: the other outcome is followed as far as the one made (its random pick answered too)
    @Test
    fun aFlipDecidingARandomDiscardWaitsWhateverTheFlip() {
        val flips = mutableSetOf<Boolean>()
        for (seed in 3L..10L) {
            val sim = bobCasts(wager, AssumeReveals(), seed)
            assertTrue(waitsForHiddenCards(sim), "seed $seed: ${sim.device(sim.bob).status}")
            flips += sim.server.state().table.line.let { line ->
                (LineRandom.answer(sim.server.state().table.secret, line.stream, sim.bob, line.drawn(sim.bob), arcanum.engine.decision.RandomKind.CoinFlip)
                    as Answer.CoinFlip).won
            }
        }
        assertEquals(setOf(true, false), flips, "the games' flips come out both ways")
    }

    // TRN-160, TRN-067 (review of fix/coin-flip-assume): more outcomes than the rule tries (a d20 with the cap at 4) hold back as a
    // random result, with "Reshuffle libraries on branch" on too: never "hidden cards" where there are none
    @Test
    fun tooManyOutcomesHoldBackAsARandomResult() {
        assertTrue(waitsForHiddenCards(bobCasts(roll, AssumeReveals(), outcomeCap = 4), GameDevice.Held.Random))
        assertTrue(assumedThrough(bobCasts(roll, AssumeReveals(), outcomeCap = 20)))
    }

    // TRN-067 (review of fix/coin-flip-assume): a random result's outcomes are followed once per event being made, however often
    // the growing event is checked again (a d20 early in a long End turn)
    @Test
    fun aRandomResultsOutcomesAreFollowedOnce() {
        val sim = bobCasts(roll, AssumeReveals())
        val rolled = sim.server.line().first { e -> e.engine?.steps.orEmpty().any { (it.input as? Input.Answer)?.answer is Answer.DieRolls } }
        val before = InformationRule.Before(sim.server.stateAt(rolled.parentId).engine.deepCopy(), null)
        val steps = rolled.engine!!.steps
        val start = InformationRule.outcomesFollowed
        assertEquals(InformationRule.Outcomes.Nothing, InformationRule.otherOutcomes(before, steps, sim.bob, AssumeReveals()))
        val once = InformationRule.outcomesFollowed - start
        assertEquals(20L, once, "every roll followed")
        assertEquals(InformationRule.Outcomes.Nothing, InformationRule.otherOutcomes(before, steps, sim.bob, AssumeReveals()))
        assertEquals(once, InformationRule.outcomesFollowed - start, "not again")
    }

    // TRN-160, TRN-067 (owner 2026-12-05): with "Reshuffle libraries on branch" off the same flip deciding a look waits for both a
    // hidden card and a random result, whichever way the coin would land: the words never tell the flip either
    @Test
    fun aFlipDecidingALookSaysBothWhateverTheFlipWhileBranchesKeepResults() {
        for (seed in 3L..10L)
            assertTrue(waitsForHiddenCards(bobCasts(peek, AssumeReveals(reshuffleOnBranch = false), seed), GameDevice.Held.Both), "seed $seed")
    }

    // TRN-159, TRN-160: what is held back maps to its refusal and back
    @Test
    fun aHoldBacksRefusalSaysWhatItHeldBack() {
        for (held in listOf(GameDevice.Held.Cards, GameDevice.Held.Random, GameDevice.Held.Both))
            assertEquals(held, GameDevice.heldOf(GameDevice.refusalOf(held)))
        assertEquals(GameDevice.REVEALS_HIDDEN, GameDevice.refusalOf(GameDevice.Held.Cards))
        assertEquals(null, GameDevice.heldOf("stale"))
        assertEquals(GameDevice.Held.Both, GameDevice.Held.of(cards = true, random = true))
        assertEquals(null, GameDevice.Held.of(cards = false, random = false))
    }

    // LOB-135, LOB-153, TRN-067: a face-down card is held back whatever the settings; the other player's library and hand cards
    // follow them, and the viewer's own library is never held back
    @Test
    fun faceDownCardsAreHeldBackWhateverTheSettings() {
        val games = EngineGames(3, decks(augury))
        val state = games.model().engine
        val alice = games.alice; val bob = games.bob
        val library = state.player(alice).library.first()
        val own = state.player(bob).library.first()
        val handCard = state.player(alice).library[1]
        val faceDown = state.player(alice).library[2]
        state.setup.objects[handCard] = state.obj(handCard)!!.copy(zone = Zone.Hand)
        state.setup.objects[faceDown] = state.obj(faceDown)!!.copy(zone = Zone.Exile, faceDown = true)
        fun cardOf(id: ObjectId) = state.obj(id)!!.card
        fun shown(allowed: AssumeReveals) =
            InformationRule.revealing(state, listOf(Change.Shown(bob, listOf(library, own, handCard, faceDown))), bob, allowed)
        assertEquals(setOf(cardOf(library), cardOf(handCard), cardOf(faceDown)), shown(AssumeReveals.NONE))
        assertEquals(setOf(cardOf(handCard), cardOf(faceDown)), shown(AssumeReveals()))
        assertEquals(setOf(cardOf(faceDown)), shown(AssumeReveals(library = true, hands = true)))
    }

    // LOB-135, LOB-152, LOB-154, TRN-067, TRN-159: the server checks the same: an assumed pass whose outcome reveals her library's top cards is
    // refused with the library setting off and taken with it on
    @Test
    fun theServersCheckHonoursTheSettings() {
        for (library in listOf(false, true)) {
            val server = AsyncServer(EngineGames(3, decks(augury)))
            server.reveals = AssumeReveals(library = library)
            val alice = server.alice; val bob = server.bob
            server.start(bob)
            server.keepAndAssumeKeep(bob)
            repeat(40) {
                val s = server.state().engine
                if (s.turn.active == bob && s.turn.step == TurnStep.PrecombatMain && s.priority.holder == bob && s.stack.isEmpty()) return@repeat
                val holder = s.priority.holder!!
                server.act(bob, Input.PassPriority(holder), assumed = holder != bob).getOrThrow()
            }
            server.act(bob, Input.Cast(bob, hand(server.state(), bob, augury)), follow = server.flow(bob) { d, answers ->
                if (d is Decision.Targets) answers.first { (it.answer as Answer.Targets).chosen == listOf(TargetRef.Player(alice)) } else answers.first()
            }).getOrThrow()
            if (server.state().engine.priority.holder == bob) server.act(bob, Input.PassPriority(bob)).getOrThrow()
            val assumed = server.act(bob, Input.PassPriority(alice), assumed = true)
            if (library) assertTrue(assumed.isSuccess, "taken with the library setting on: ${assumed.exceptionOrNull()?.message}")
            else assertEquals(Authority.REVEALS_HIDDEN, assumed.exceptionOrNull()?.message)
        }
    }

    private val seeker = Cards.invent("Trailhead Seeker", "{W}", "Creature — Human Scout",
        "When this creature enters, look at the top five cards of your library. You may reveal a Mount creature card or a Plains card " +
            "from among them and put it into your hand. Put the rest on the bottom of your library in a random order.", "2/1")

    // TRN-067 (problem report KZBKLR): the random order of the cards put on the bottom of your own library is hidden, as a
    // shuffle's is: on a tentative line the answer to "You may reveal … Put the rest on the bottom in a random order" is sent,
    // the card picked or none (it was refused, "Wait for the other player to catch up", and the OK did nothing)
    @Test
    fun theRandomOrderOfTheRestPutOnTheBottomOfYourLibraryHoldsNothingBack() {
        for (pick in listOf(true, false)) {
            val sim = DeviceSim(EngineGames(3, List(40) { "Forest" } to (List(20) { "Plains" } + List(20) { seeker })))
            val bob = sim.bob
            sim.start(bob)
            sim.keepWhileAway(bob)
            val bobs = sim.device(bob)
            assertEquals(GameDevice.Status.YourMove, bobs.status)
            assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PlayLand(bob, hand(bobs.model, bob, "Plains"))))
            assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, hand(bobs.model, bob, seeker))) { m ->
                val d = m.engine.pending?.decision
                if (d == null || d is Decision.Random || d.player != bob || d is Decision.ChooseObjects) null
                else Engine.options(m.engine, bob, org.asyncttwiz.protocol.game.EnginePreferences.of(m.engine)).filterIsInstance<Input.Answer>().first()
            })
            sim.settle()
            val choice = assertIs<Decision.ChooseObjects>(bobs.model.engine.pending?.decision, "the seeker's choice is open")
            assertTrue(bobs.model.engine.turn.number == 1 && sim.server.line().any { it.assumed?.assumedBy == bob }, "Bob's line rests on his assumption")
            val chosen = if (pick) listOf(choice.options.first()) else emptyList()
            val acted = bobs.act(Input.Answer(choice.id, Answer.Objects(chosen)))
            assertIs<GameDevice.Acted.Sent>(acted, "picking ${chosen.size}: $acted")
            sim.settle()
            assertTrue(sim.leaks.isEmpty(), "${sim.leaks}")
            assertEquals(null, sim.server.state().engine.pending?.decision?.takeIf { it.id == choice.id }, "the server took the answer")
        }
    }
}
