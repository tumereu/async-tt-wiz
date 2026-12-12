package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * SYS-208 (owner, 2026-12-12): cards are alike, so that a choice among them counts as one answer Quick gives, only when they are
 * identical in everything the rules can tell apart. Alice's "each player sacrifices a creature" with two Quiet Hearthpups: Quick
 * picks for her only when nothing tells the two apart; one that entered this turn, wears an Aura, got a pump until end of turn, is
 * attacking, is the target of a spell on the Stack or has used its once-each-turn ability leaves the pick to her.
 */
class AlikeCardsTest {
    private val pup = Cards.invent("Quiet Hearthpup", "{0}", "Creature — Dog", "Vigilance\n{0}: You gain 1 life. Activate only once each turn.", "1/1")
    private val toll = Cards.invent("Quiet Toll", "{0}", "Instant", "Each player sacrifices a creature of their choice.")
    private val collar = Cards.invent("Quiet Collar", "{0}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val lift = Cards.invent("Quiet Lift", "{0}", "Instant", "Target creature gets +1/+1 until end of turn.")

    private val tithe = Cards.invent("Quiet Tithe", "{0}", "Creature — Spirit", "When this creature enters, you may pay {1}. If you do, draw a card.", "1/1")

    /** A game of Alice's [deck] on the first seed dealing her [wanted] (by default two Hearthpups and one of each other card), Alice in
     * her first main phase. */
    private fun game(deck: List<String> = List(10) { pup } + List(10) { toll } + List(10) { collar } + List(10) { lift },
        wanted: (List<String>) -> Boolean = { hand -> hand.count { it == pup } >= 2 && listOf(toll, collar, lift).all { it in hand } }): AsyncServer {
        for (seed in 1L..300L) {
            val server = AsyncServer(EngineGames(seed, deck to List(40) { "Island" }))
            server.start(server.alice)
            server.keepAndAssumeKeep(server.alice)
            server.advance { it.turn.active == server.alice && it.turn.step == TurnStep.PrecombatMain && it.priority.holder == server.alice }
            val hand = server.state().engine.let { s -> s.player(server.alice).hand.map { s.obj(it)!!.definition.faces.first().name } }
            if (wanted(hand)) return server
        }
        error("no seed deals what the test wants")
    }

    private fun AsyncServer.toAlicesMain(turn: Int) =
        advance { it.turn.number == turn && it.turn.step == TurnStep.PrecombatMain && it.priority.holder == alice && it.stack.isEmpty() }

    /** Plays on, answering every decision with its first listed answer, passing priority and declaring no attacks or blocks,
     * until [done]. */
    private fun AsyncServer.advance(done: (GameState) -> Boolean) {
        repeat(600) {
            val s = state().engine
            if (done(s)) return
            val d = s.pending?.decision
            val (who, input) = when {
                d != null -> d.player to Engine.options(s, d.player, EnginePreferences.of(s)).filterIsInstance<Input.Answer>().first { it.decision == d.id }
                s.priority.holder != null -> s.priority.holder!! to Input.PassPriority(s.priority.holder!!)
                s.turn.step == TurnStep.DeclareAttackers -> s.turn.active to Input.DeclareAttackers(s.turn.active, emptyList())
                else -> s.opponents(s.turn.active).first().let { it to Input.DeclareBlockers(it, emptyList()) }
            }
            act(who, input).getOrThrow()
        }
        error("never reached")
    }

    private fun AsyncServer.inHand(name: String): ObjectId =
        state().engine.let { s -> s.player(alice).hand.first { s.obj(it)!!.definition.faces.first().name == name } }

    private fun AsyncServer.pups(): List<ObjectId> =
        state().engine.let { s -> s.battlefield.filter { s.obj(it)!!.definition.faces.first().name == pup } }

    /** Alice casts [name] (at [target] when it targets) and, unless [hold], both pass until it has resolved. */
    private fun AsyncServer.cast(name: String, target: ObjectId? = null, hold: Boolean = false) {
        act(alice, Input.Cast(alice, inHand(name)), follow = { m ->
            val d = m.engine.pending?.decision
            if (d !is Decision.Targets || d.player != alice) null else Input.Answer(d.id, Answer.Targets(listOf(TargetRef.Object(target!!))))
        }).getOrThrow()
        if (!hold) resolveAll()
    }

    /** Both pass until the Stack is empty or Alice is asked something. */
    private fun AsyncServer.resolveAll() = advance { s -> (s.stack.isEmpty() && s.priority.holder == alice) || s.pending?.decision?.player == alice }

    /** Alice casts the Toll; its resolution asks her which creature to sacrifice. */
    private fun AsyncServer.tollsChoice(): Decision.ChooseObjects {
        cast(toll, hold = true)
        advance { s -> s.pending?.decision?.player == alice }
        val d = assertIs<Decision.ChooseObjects>(pending(), "her sacrifice")
        assertEquals(2, d.options.size, "her two Hearthpups")
        return d
    }

    private fun AsyncServer.twoPups() {
        cast(pup)
        cast(pup)
        assertEquals(2, pups().size)
    }

    private fun AsyncServer.asked(what: String) {
        val choice = tollsChoice()
        val judged = WhoActs.quickJudged(state(), choice)
        assertNull(judged.answer, "$what: Quick leaves it to her (${judged.why})")
        assertTrue("not alike" in judged.why, "the record says why they aren't alike: ${judged.why}")
    }

    // SYS-208: two Hearthpups cast the same turn, nothing else told apart: one answer, which Quick gives
    @Test
    fun twoIdenticalCardsAreOneAnswer() {
        val server = game()
        server.twoPups()
        val choice = server.tollsChoice()
        val judged = WhoActs.quickJudged(server.state(), choice)
        assertNotNull(judged.answer, judged.why)
    }

    // SYS-208, CR 302.6: one Hearthpup has been hers since her first turn, the other entered this turn (summoning sick)
    @Test
    fun oneThatEnteredThisTurnIsNotAlike() {
        val server = game()
        server.cast(pup)
        server.advance { it.turn.number == 3 && it.turn.step == TurnStep.PrecombatMain && it.priority.holder == server.alice }
        server.cast(pup)
        server.asked("one summoning sick")
    }

    // SYS-208, CR 303.4: an Aura attached to one of them
    @Test
    fun oneWearingAnAuraIsNotAlike() {
        val server = game()
        server.twoPups()
        server.cast(collar, target = server.pups().first())
        server.asked("one enchanted")
    }

    // SYS-208, CR 611.2: one got +1/+1 until end of turn
    @Test
    fun oneWithAPumpUntilEndOfTurnIsNotAlike() {
        val server = game()
        server.twoPups()
        server.cast(lift, target = server.pups().first())
        server.asked("one pumped")
    }

    // SYS-208, CR 506.4: one of them is attacking (vigilance: both untapped)
    @Test
    fun oneAttackingIsNotAlike() {
        val server = game()
        server.twoPups()
        server.advance { it.turn.number == 3 && it.turn.step == TurnStep.PrecombatMain && it.priority.holder == server.alice }
        server.advance { it.turn.step == TurnStep.DeclareAttackers && it.priority.holder == null && it.pending == null }
        val attacker = server.pups().first()
        server.act(server.alice, Input.DeclareAttackers(server.alice, listOf(Attack(attacker, TargetRef.Player(server.bob))))).getOrThrow()
        server.advance { it.priority.holder == server.alice }
        assertTrue(server.state().engine.combat!!.attackers.any { it.id == attacker }, "attacking")
        server.asked("one attacking")
    }

    // SYS-208, CR 115.1: one is the target of a spell still on the Stack (the Lift, under the Toll)
    @Test
    fun oneTargetedOnTheStackIsNotAlike() {
        val server = game()
        server.twoPups()
        server.cast(lift, target = server.pups().first(), hold = true)
        server.asked("one targeted")
    }

    // SYS-208, CR 602.5b: one has used its "activate only once each turn" ability this turn
    @Test
    fun oneThatUsedItsOncePerTurnAbilityIsNotAlike() {
        val server = game()
        server.twoPups()
        val used = server.pups().first()
        val s = server.state().engine
        val activate = Engine.options(s, server.alice, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == used }
        server.act(server.alice, activate).getOrThrow()
        server.resolveAll()
        server.asked("one has used its ability")
    }

    // SYS-208, CR 302.6 (owner review, 2026-12-12): Hearthpups hers since her first and her second turn are both not summoning sick on
    // her third: the turns themselves tell nothing the rules read, so they are alike and Quick picks
    @Test
    fun creaturesControlledSinceDifferentEarlierTurnsAreAlike() {
        val server = game()
        server.cast(pup)
        server.toAlicesMain(3)
        server.cast(pup)
        server.toAlicesMain(5)
        val choice = server.tollsChoice()
        val judged = WhoActs.quickJudged(server.state(), choice)
        assertNotNull(judged.answer, judged.why)
    }

    // SYS-208, SYS-209, CR 302.6 (owner review, 2026-12-12): Mountains played on her first and second turns are one way to pay {1}
    // on her third, Autotap off: Quick pays it
    @Test
    fun landsPlayedOnDifferentEarlierTurnsAreOneWayToPay() {
        val server = game(List(20) { "Mountain" } + List(20) { tithe }) { hand -> hand.count { it == "Mountain" } >= 3 && tithe in hand }
        fun play() = server.act(server.alice, Input.PlayLand(server.alice, server.inHand("Mountain"))).getOrThrow()
        play()
        server.toAlicesMain(3)
        play()
        server.toAlicesMain(5)
        server.cast(tithe, hold = true)
        server.advance { s -> s.pending?.decision?.player == server.alice }
        val may = assertIs<Decision.May>(server.pending(), "the Tithe's question")
        server.act(server.alice, Input.Answer(may.id, Answer.YesNo(true))).getOrThrow()
        val payment = assertIs<Decision.ManaPayment>(server.pending(), "her payment")
        assertEquals(2, payment.options.size, "her two Mountains")
        val judged = WhoActs.quickJudged(server.state(), payment)
        assertNotNull(judged.answer, judged.why)
    }

    // SYS-208, SYS-209 (owner review, 2026-12-12): a Mountain played this turn beside one played earlier: not alike (it came under her
    // control this turn), so the payment is hers
    @Test
    fun aLandPlayedThisTurnIsNotAlikeAnOlderOne() {
        val server = game(List(20) { "Mountain" } + List(20) { tithe }) { hand -> hand.count { it == "Mountain" } >= 3 && tithe in hand }
        fun play() = server.act(server.alice, Input.PlayLand(server.alice, server.inHand("Mountain"))).getOrThrow()
        play()
        server.toAlicesMain(3)
        play()
        server.cast(tithe, hold = true)
        server.advance { s -> s.pending?.decision?.player == server.alice }
        val may = assertIs<Decision.May>(server.pending(), "the Tithe's question")
        server.act(server.alice, Input.Answer(may.id, Answer.YesNo(true))).getOrThrow()
        val payment = assertIs<Decision.ManaPayment>(server.pending(), "her payment")
        val judged = WhoActs.quickJudged(server.state(), payment)
        assertNull(judged.answer, judged.why)
        assertTrue("not alike" in judged.why, judged.why)
    }
}
