package arcanum.engine.sets.vcube

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Vote
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** VCUBE chunk 10: voting (CR 701.38). */
class VcubeChunk10VotesScenariosTest {
    private val verdict = Cards.invent("Verdict of the Elders", "{1}{W}{W}", "Sorcery", "Will of the council — Starting with you, each player votes " +
        "for a nonland permanent you don't control. Exile each permanent with the most votes or tied for most votes.")
    private val veiled = Cards.invent("Vcube Veiled Heron", "{G}", "Creature — Bird", "Shroud\nProtection from white", "1/1")
    private val badger = Cards.invent("Vcube Plain Badger", "{G}", "Creature — Badger", "", "2/2")
    private val boar = Cards.invent("Vcube Stout Boar", "{G}", "Creature — Boar", "", "3/3")
    private val own = Cards.invent("Vcube Own Rock", "{1}", "Artifact", "")

    private fun Scenario.table() {
        alice.battlefield("Plains", "Plains", "Plains", own)
        bob.battlefield("Forest", badger, veiled)
        carol.battlefield("Island", boar)
        alice.hand(verdict)
        alice.casts(verdict)
        allPass()
    }

    private fun Scenario.asked() = assertIs<Decision.ChooseObjects>(pending)
    private fun Scenario.zoneOf(name: String) = state.objOrThrow(card(name)).zone

    // CR 701.38a: in turn order from the caster, one permanent each, no abstaining; CR 115.10a: not targets, so shroud and protection don't matter
    @Test
    fun eachPlayerVotesInTurnOrder() = scenario(players = 3) {
        table()
        val first = asked()
        assertEquals(alice.id, first.player)
        assertEquals(listOf(badger, veiled, boar).map { card(it) }.toSet(), first.options.toSet())
        assertEquals(1 to 1, first.min to first.max)
        assertEquals("Vote for a nonland permanent you don't control.", first.text)
        assertEquals(listOf(alice.id, bob.id, carol.id), state.pending!!.voting!!.voters)
        assertEquals(emptyList(), state.pending!!.voting!!.votes)
        alice.chooses(veiled)
        // The votes given are open to the next voter; the caster is the "you" of the card, whoever votes
        val second = asked()
        assertEquals(bob.id, second.player)
        assertEquals(first.options, second.options)
        assertEquals("Vote for a nonland permanent they (Alice) don't control.", second.named { "Alice" })
        assertEquals(listOf(Vote(alice.id, card(veiled))), state.pending!!.voting!!.votes)
        bob.chooses(boar)
        assertEquals(carol.id, asked().player)
        assertEquals(listOf(alice.id, bob.id), state.pending!!.voting!!.votes.map { it.voter })
        carol.chooses(veiled)
        assertNull(state.pending)
        assertEquals(Zone.Exile, zoneOf(veiled))
        assertEquals(Zone.Battlefield, zoneOf(boar))
        assertEquals(Zone.Battlefield, zoneOf(badger))
    }

    // CR 701.38, 608.2f: tied for the most: all of them, in one event
    @Test
    fun everyTiedPermanentIsExiledAtOnce() = scenario(players = 3) {
        table()
        alice.chooses(veiled)
        bob.chooses(boar)
        val outcome = carol.chooses(badger)
        listOf(veiled, boar, badger).forEach { assertEquals(Zone.Exile, zoneOf(it)) }
        assertEquals(1, outcome.changes.filterIsInstance<Change.ZoneChange>().count { z -> z.moves.any { it.to == Zone.Exile } })
        assertEquals(listOf(alice.id, bob.id, carol.id), outcome.changes.filterIsInstance<Change.Happened>().map { it.event }.filterIsInstance<GameEvent.Voted>().map { it.vote.voter })
    }

    // CR 701.38a: whoever's turn it is, the first voter is the caster; two votes beat one
    @Test
    fun twoPlayers() = scenario {
        table2()
        alice.chooses(badger)
        bob.chooses(badger)
        assertEquals(Zone.Exile, zoneOf(badger))
        assertEquals(Zone.Battlefield, zoneOf(veiled))
    }

    private fun Scenario.table2() {
        alice.battlefield("Plains", "Plains", "Plains", own)
        bob.battlefield("Forest", badger, veiled)
        alice.hand(verdict)
        alice.casts(verdict)
        allPass()
    }

    // CR 609.3: nothing to vote for: nobody votes and nothing is exiled
    @Test
    fun nothingToVoteFor() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", own)
        bob.battlefield("Forest")
        alice.hand(verdict)
        alice.casts(verdict)
        allPass()
        assertNull(state.pending)
        assertEquals(Zone.Graveyard, zoneOf(verdict))
        assertEquals(Zone.Battlefield, zoneOf(own))
    }

    // CR 609.3: with one permanent to vote for every player's vote is it, without asking
    @Test
    fun theOnlyPermanentGetsEveryVote() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains")
        bob.battlefield(badger)
        alice.hand(verdict)
        alice.casts(verdict)
        allPass()
        assertNull(state.pending)
        assertEquals(Zone.Exile, zoneOf(badger))
    }
}
