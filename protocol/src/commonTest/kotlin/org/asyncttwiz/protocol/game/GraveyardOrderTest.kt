package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.setup.DeckCard
import arcanum.engine.setup.Seat
import arcanum.engine.state.CardId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** STK-289, STK-290 (owner, 2026-12-25), CR 404.3: which games ask for the order of cards going to a graveyard together, and Quick's part in it. */
class GraveyardOrderTest {
    private val exhume = Cards.invent("Quiet Exhumation", "{0}", "Instant",
        "Return the top creature card of your graveyard to the battlefield. That creature gains haste until end of turn. Exile it at the beginning of the next end step.")
    private val grind = Cards.invent("Quiet Grinding", "{0}", "Sorcery", "Each player mills two cards.")
    private val geode = Cards.invent("Quiet Geode", "{0}", "Artifact", "{T}: Add {C}.")
    private val fetch = Cards.invent("Quiet Fetching", "{0}", "Sorcery", "You may reveal an instant card you own from outside the game and put it into your hand.")
    private val charm = Cards.invent("Quiet Charm", "{0}", "Instant", "Choose one —\n• You gain 2 life.\n• Return the top creature card of your graveyard to your hand.")
    private val regrowth = Cards.invent("Quiet Regrowth", "{0}", "Sorcery", "Return target creature card from your graveyard to your hand.")

    private fun seat(player: String, deck: List<String>, side: List<String> = emptyList()) = Seat(PlayerId(player),
        deck.mapIndexed { i, n -> DeckCard(CardId("$player.$i"), Cards.definition(n)) }, side.mapIndexed { i, n -> DeckCard(CardId("$player.side.$i"), Cards.definition(n)) })

    // STK-290: told from the card's parsed model wherever it says so, for any player's deck; a card that only takes one from a graveyard isn't one
    @Test
    fun aCardOfAnyMainDeckMakesTheGameAsk() {
        assertTrue(GraveyardOrder.reads(Cards.definition(exhume)))
        assertTrue(GraveyardOrder.reads(Cards.definition(charm)), "in a mode")
        assertFalse(GraveyardOrder.reads(Cards.definition(regrowth)))
        assertEquals(GraveyardOrder.Judged(false, emptyList()), GraveyardOrder.judge(listOf(seat("a", listOf("Mountain", regrowth)), seat("b", listOf(grind)))))
        assertEquals(GraveyardOrder.Judged(true, listOf(exhume)),
            GraveyardOrder.judge(listOf(seat("a", listOf("Mountain")), seat("b", listOf("Mountain")), seat("c", listOf(exhume, exhume)))))
    }

    // STK-290: outside the game it counts only where its owner's main deck brings cards in
    @Test
    fun aSideCardCountsOnlyWithAWishOfItsOwners() {
        assertFalse(GraveyardOrder.judge(listOf(seat("a", listOf("Mountain"), listOf(exhume)), seat("b", listOf(fetch)))).arranged)
        assertTrue(GraveyardOrder.judge(listOf(seat("a", listOf("Mountain", fetch), listOf(exhume)), seat("b", listOf("Mountain")))).arranged)
    }

    /** Alice casts the [grind] and both pass; the server's board then. */
    private fun ground(alice: List<String>, bob: List<String>, wanted: (GameModel) -> Boolean): AsyncServer {
        for (seed in 1L..200L) {
            val server = AsyncServer(EngineGames(seed, alice to bob))
            server.start(server.alice)
            server.keepAndAssumeKeep(server.alice)
            repeat(40) {
                val s = server.state().engine
                if (s.turn.active == server.alice && s.turn.step == TurnStep.PrecombatMain && s.priority.holder == server.alice && s.stack.isEmpty()) return@repeat
                val holder = s.priority.holder!!
                server.act(server.alice, Input.PassPriority(holder), assumed = holder != server.alice).getOrThrow()
            }
            val hand = server.state().engine.player(server.alice).hand
            val card = hand.firstOrNull { name(server.state(), it) == grind } ?: continue
            if (!wanted(server.state())) continue
            server.act(server.alice, Input.Cast(server.alice, card)).getOrThrow()
            if (server.state().engine.priority.holder == server.alice) server.act(server.alice, Input.PassPriority(server.alice)).getOrThrow()
            server.act(server.bob, Input.PassPriority(server.bob)).getOrThrow()
            return server
        }
        error("no seed deals what the test wants")
    }
    private fun name(model: GameModel, id: arcanum.engine.state.ObjectId) = model.engine.obj(id)!!.definition.faces.first().name
    private fun tops(model: GameModel, player: PlayerId) = model.engine.player(player).library.take(2).map { name(model, it) }

    // STK-289, SYS-063, SYS-208, CR 101.4: both are asked though only Alice's deck has such a card, Alice, whose turn it is, first; Quick leaves two different cards
    // to their owner, and answers two alike
    @Test
    fun quickOrdersOnlyCardsAlike() {
        val server = ground(List(20) { grind } + List(20) { exhume }, List(20) { "Mountain" } + List(20) { geode }) { m ->
            tops(m, PlayerId("alice")).toSet().size == 2 && tops(m, PlayerId("bob")).toSet().size == 1 }
        val own = assertIs<Decision.ChooseObjects>(server.pending())
        assertEquals(server.alice to Decision.ChooseObjects.ORDER_INTO_GRAVEYARD, own.player to own.text)
        val judged = WhoActs.quickJudged(server.state(), own)
        assertNull(judged.answer)
        assertTrue("an order of 2 different cards is theirs to choose" in judged.why, judged.why)
        server.act(server.alice, Input.Answer(own.id, Answer.Objects(own.options.reversed()))).getOrThrow()
        val his = assertIs<Decision.ChooseObjects>(server.pending())
        assertEquals(server.bob, his.player)
        assertNotNull(WhoActs.quickAnswer(server.state(), his), WhoActs.quickJudged(server.state(), his).why)
    }

    // STK-290, ZON-030: no such card in either deck: nobody is asked
    @Test
    fun noCardThatCaresNobodyAsked() {
        val server = ground(List(40) { grind }, List(20) { "Mountain" } + List(20) { geode }) { true }
        assertNull(server.pending())
        assertEquals(2, server.state().engine.player(server.bob).graveyard.size)
    }
}
