package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Collections
import kotlin.test.assertEquals

/**
 * Problem report JNS5SC (owner, 2027-01-01): casting a card an effect gave flashback ("gains flashback until end of turn") reported "CastFlow:
 * own permission ability without its text": its text was looked for on the card, which doesn't have the ability printed.
 */
class GrantedFlashbackCastTest : E2e() {
    private val faults = Collections.synchronizedList(mutableListOf<Fault>())
    private var sink: ((Fault) -> Unit)? = null
    @Before fun watchFaults() { sink = Faults.sink; Faults.sink = { faults += it; sink?.invoke(it) } }
    @After fun stopWatching() { Faults.sink = sink }

    // ZON-105, ZON-107, ZON-108, CR 702.34a, CR 613.1f: Alice's Idle Glimmer is in her graveyard; her Ember Recaller gives it flashback: it is in
    // her hand row from her graveyard, and raised its way reads "Flashback" (free: no cost beside it); that chip casts it and it is exiled, nothing of its naming reported
    @Test fun aCardGivenFlashbackIsCastByItsFlashbackChip() {
        startGame(TestDeck("Recallers", listOf(TestCards.glimmer to 20, TestCards.recaller to 20)), TestDeck.glimmers(), deal = { a, _ ->
            "Idle Glimmer" in hand(a) && "Ember Recaller" in hand(a)
        })
        bothOpen()
        bothKeep(bobAway = false)
        fun inGraveyard() = alice.state.player(alice.me).graveyard.any { cardName(alice.state, it) == "Idle Glimmer" }
        alice.playFromHand("Idle Glimmer", this)
        waitUntil("the Glimmer in her graveyard", along = listOf(bob)) { inGraveyard() && alice.inOwnMain() }
        alice.playFromHand("Ember Recaller", this)
        val inRow = "from graveyard"
        waitUntil("the Glimmer in her hand row from her graveyard: ${alice.screen()}", along = listOf(bob)) {
            alice.inOwnMain() && alice.settled(this) && alice.shows(hasContentDescription(inRow, substring = true))
        }
        alice.node(hasContentDescription(inRow, substring = true)).performClick()
        waitUntil("the Glimmer's chips") { alice.shows(hasContentDescription("Way ", substring = true)) }
        assertEquals(true, alice.shows(hasContentDescription("Way Flashback")), "named by its flashback: ${alice.screen()}")
        alice.node(hasContentDescription("Way Flashback")).performClick()
        waitUntil("the Glimmer cast and exiled", along = listOf(bob)) {
            alice.state.exile.any { cardName(alice.state, it) == "Idle Glimmer" } && alice.inOwnMain()
        }
        assertEquals(emptyList(), faults.filter { it.area == "CastFlow" }.map { it.line() }, "nothing of the cast's naming reported")
    }
}
