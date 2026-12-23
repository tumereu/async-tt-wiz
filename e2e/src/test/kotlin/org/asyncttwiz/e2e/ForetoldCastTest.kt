package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Collections
import kotlin.test.assertEquals

/**
 * Problem reports GNSKNT, 8BQ8T5: casting a foretold card from exile (Saw It Coming, Struggle for Skemfar) reported "CastFlow: own
 * permission ability without its text": the rules' permission to cast it (CR 702.143a) was taken for an ability of the card's,
 * whose text was looked for.
 */
class ForetoldCastTest : E2e() {
    private val faults = Collections.synchronizedList(mutableListOf<Fault>())
    private var sink: ((Fault) -> Unit)? = null
    @Before fun watchFaults() { sink = Faults.sink; Faults.sink = { faults += it; sink?.invoke(it) } }
    @After fun stopWatching() { Faults.sink = sink }

    // ZON-105, ZON-107, ZON-108, CR 702.143a: Alice foretells her Ember Forewarning with her Ember Strongbox's {C}{C}; on her next turn it is
    // in her hand row from exile, and raised it shows its way as a plain "Cast {2}" (its foretell cost); that chip casts it, she
    // gains 3 life, and nothing of the cast's naming is reported
    @Test fun aForetoldCardIsCastFromExileByItsCastChip() {
        startGame(TestDeck("Forewarnings", listOf(TestCards.strongbox to 20, TestCards.forewarning to 20)), TestDeck.glimmers(), deal = { a, b ->
            "Ember Strongbox" in hand(a) && "Ember Forewarning" in hand(a) && "Mountain" in hand(b)
        })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Strongbox", this)
        waitUntil("the Strongbox on the battlefield", along = listOf(bob)) { alice.field("Ember Strongbox").size == 1 && alice.inOwnMain() }
        waitUntil("Alice's game settled") { alice.settled(this) }
        alice.handCard("Ember Forewarning").performClick()
        waitUntil("the Forewarning's chips: ${alice.screen()}") { alice.shows(hasContentDescription("Way Foretell {2}")) }
        alice.node(hasContentDescription("Way Foretell {2}")).performClick()
        waitUntil("the Forewarning foretold, on the server", along = listOf(bob)) {
            alice.state.exile.any { cardName(alice.state, it) == "Ember Forewarning" } && alice.inOwnMain() &&
                alice.engine { device.session.pending.isEmpty() }
        }
        // Bob plays his Mountain through his turn (playing along), so his cleanup asks him nothing
        alice.hold("To combat")
        waitUntil("Alice's next Main 1", along = listOf(bob)) {
            if (alice.status is GameDevice.Status.Stopped) alice.once { alice.stepArrow()?.let(alice::tap) }
            alice.inOwnMain() && alice.state.turn.number >= 3
        }
        val inRow = "from exile"
        waitUntil("the Forewarning in her hand row from exile: ${alice.screen()}") {
            alice.settled(this) && alice.shows(hasContentDescription(inRow, substring = true))
        }
        alice.node(hasContentDescription(inRow, substring = true)).performClick()
        waitUntil("the foretold Forewarning's chips: ${alice.screen()}") { alice.shows(hasContentDescription("Way Cast {2}")) }
        alice.node(hasContentDescription("Way Cast {2}")).performClick()
        waitUntil("the Forewarning resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.state.player(alice.me).graveyard.any { cardName(alice.state, it) == "Ember Forewarning" } && alice.state.stack.isEmpty() &&
                alice.inOwnMain()
        }
        assertEquals(23, alice.state.player(alice.me).life, "the Forewarning resolved")
        assertEquals(emptyList(), faults.filter { it.area == "CastFlow" }.map { it.line() }, "nothing of the cast's naming reported")
    }
}
