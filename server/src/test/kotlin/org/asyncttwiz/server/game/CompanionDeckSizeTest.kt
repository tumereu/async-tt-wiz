package org.asyncttwiz.server.game

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.setup.DeckCard
import arcanum.engine.setup.Seat
import arcanum.engine.state.CardId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.EventBuilder
import org.asyncttwiz.protocol.game.GameModel
import org.asyncttwiz.protocol.game.LineRandom
import org.asyncttwiz.protocol.game.TableState
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

/**
 * TRN-170 (owner, 2026-12-17): a game starts with its format's minimum deck size, which a companion's condition counts from (CR 702.139a):
 * a pod game's limited deck from 40 (CR 100.2b), any other game's from 60 (CR 100.2a). Alice's companion has Yorion's condition.
 */
class CompanionDeckSizeTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val leviathan = Cards.invent("Roaming Leviathan", "{3}{W/U}{W/U}", "Legendary Creature — Bird Serpent",
        "Companion — Your starting deck contains at least twenty cards more than the minimum deck size. (If this card is your chosen " +
            "companion, you may put it into your hand from outside the game for {3} as a sorcery.)", "4/5")

    /** Whether the server's start lets Alice reveal her companion with a deck of [size] Islands in a [limited] game (CR 103.2b). */
    private fun offered(size: Int, limited: Boolean): Boolean {
        fun deck(player: String, n: Int) = List(n) { DeckCard(CardId("$player-$it"), Cards.definition("Island")) }
        val seats = listOf(Seat(alice, deck("a", size), listOf(DeckCard(CardId("a-companion"), Cards.definition(leviathan)))), Seat(bob, deck("b", 40)))
        val model = GameModel(Engine.newGame(seats), TableState(secret = LineRandom.secret(ByteArray(32) { it.toByte() })))
        val builder = EventBuilder(model, "start", "root", alice.value)
        builder.perform(Input.StartGame(startOptions(alice, limited)))
        builder.answerRandoms()
        return (model.engine.pending?.decision as? Decision.ChooseObjects)?.takeIf { it.player == alice }?.options?.isNotEmpty() == true
    }

    // TRN-170, CR 702.139a, 100.2b: in a pod game twenty more than 40: 59 cards aren't enough, 60 are
    @Test fun `a pod game counts from limited play's 40`() {
        assertFalse(offered(40, limited = true))
        assertFalse(offered(59, limited = true))
        assertTrue(offered(60, limited = true))
    }

    // TRN-170, CR 702.139a, 100.2a: in any other game twenty more than 60: 79 cards aren't enough, 80 are
    @Test fun `any other game counts from constructed play's 60`() {
        assertFalse(offered(60, limited = false))
        assertFalse(offered(79, limited = false))
        assertTrue(offered(80, limited = false))
    }
}
