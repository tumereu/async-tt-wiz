package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** TRN-172 – TRN-176 (CR 724): a player controls the other player's next turn: the whole turn is played on their phone, from the other seat. */
class ControlledTurnTest : E2e() {
    private fun goOn(player: E2ePlayer) = player.once {
        if (player.status == GameDevice.Status.YourMove || player.status is GameDevice.Status.Stopped)
            player.stepArrow()?.takeIf { it in listOf("Pass", "Next", "Resolve") }?.let(player::tap)
    }

    /** Taps [owner]'s hand card [name] in the hand row at the bottom of [on]'s screen, twice: raised, then played. */
    private fun playTheirs(on: E2ePlayer, owner: E2ePlayer, name: String) {
        fun row() = on.nodes(hasContentDescription("$name, owner ${owner.name}, ", substring = true))
        // The leftmost of them both times: a raised card keeps its place in the row
        val bottom = { row().fetchSemanticsNodes().filter { it.boundsInRoot.center.y > on.battlefieldBounds(owner).bottom }.minByOrNull { it.boundsInRoot.center.x } }
        repeat(2) {
            waitUntil("$name of ${owner.name}'s in ${on.name}'s hand row: ${on.screen()}") { on.settled(this) && bottom() != null }
            val id = requireNotNull(bottom()).id
            on.node(androidx.compose.ui.test.SemanticsMatcher("node #$id") { it.id == id }).performClick()
            run(skip = java.time.Duration.ofMillis(400))
        }
    }

    // CR 724.1, 724.5: Alice casts Ember Sway and ends her turn: Bob's turn is hers to play. She plays his Ash Pup from his hand and ends the turn; he
    // waits meanwhile, is then shown what she did, and has his own next turn
    @Test fun theTurnIsPlayedByTheController() {
        startGame(TestDeck("Sways", listOf(TestCards.mountain to 20, TestCards.sway to 20)),
            TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20)),
            deal = { a, b -> "Ember Sway" in hand(a) && "Ash Pup" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Sway", this)
        waitUntil("the Sway's target bar: ${alice.screen()}") { alice.shows(hasText("Choose target opponent") and isHeading()) }
        alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
        waitUntil("the Sway resolved: ${alice.screen()}", along = listOf(bob)) {
            goOn(bob); goOn(alice)
            alice.state.turn.controlNext.isNotEmpty() && alice.inOwnMain()
        }
        alice.hold(requireNotNull(alice.stepArrow()))
        waitUntil("Alice playing Bob's Main 1: ${alice.screen()} / ${bob.screen()}") {
            alice.status == GameDevice.Status.YourMove && alice.state.turn.active == bob.me && alice.state.turn.step == TurnStep.PrecombatMain
        }
        waitUntil("the band: ${alice.screen()}") { alice.showsText("You control ${bob.name}'s turn") }
        waitUntil("Bob waits: ${bob.screen()}") { bob.showsText("${alice.name} controls your turn") }
        playTheirs(alice, bob, "Ash Pup")
        waitUntil("Bob's Pup on his battlefield: ${alice.screen()}") { alice.field("Ash Pup", bob.me).isNotEmpty() && alice.status == GameDevice.Status.YourMove }
        assertTrue(bob.field("Ash Pup").isEmpty(), "Bob sees the turn only once it is over")
        alice.hold(requireNotNull(alice.stepArrow()))
        waitUntil("Alice's own turn again: ${alice.screen()}", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number == 3 }
        assertFalse(alice.showsText("You control ${bob.name}'s turn"), "the control is over")
        waitUntil("Bob was shown the turn: ${bob.screen()}") {
            if (bob.showsWatch()) bob.tapToWatch()
            bob.field("Ash Pup").isNotEmpty() && bob.state.turn.number == 3
        }
        assertFalse(bob.showsText("${alice.name} controls your turn"), "his wait is over")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    // TRN-172, TRN-174, CR 724.5, CR 514.1: Bob has eight cards at the cleanup of his controlled turn: Alice chooses the one he discards, and the
    // game goes on (before, his phone had the panel and she, whom the game waited for, had none: nobody could go on)
    @Test fun theControllerChoosesTheirDiscard() {
        startGame(TestDeck("Sways", listOf(TestCards.mountain to 20, TestCards.sway to 20)),
            TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20)),
            deal = { a, b -> "Ember Sway" in hand(a) && "Ash Pup" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Sway", this)
        waitUntil("the Sway's target bar: ${alice.screen()}") { alice.shows(hasText("Choose target opponent") and isHeading()) }
        alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
        waitUntil("the Sway resolved: ${alice.screen()}", along = listOf(bob)) {
            goOn(bob); goOn(alice)
            alice.state.turn.controlNext.isNotEmpty() && alice.inOwnMain()
        }
        alice.hold(requireNotNull(alice.stepArrow()))
        waitUntil("Alice playing Bob's Main 1: ${alice.screen()}") {
            alice.status == GameDevice.Status.YourMove && alice.state.turn.active == bob.me && alice.state.turn.step == TurnStep.PrecombatMain
        }
        alice.hold(requireNotNull(alice.stepArrow()))
        waitUntil("Bob's cleanup discard asked") { alice.state.pending?.decision is arcanum.engine.decision.Decision.ChooseObjects }
        waitUntil("the discard panel on Alice's phone: ${alice.screen()} / Bob: ${bob.screen()}") { alice.showsText("Hand · 8") && alice.showsText("Discard · 0") }
        assertFalse(bob.showsText("Discard · 0"), "not Bob's to choose: ${bob.screen()}")
        alice.nodes(hasContentDescription("Ash Pup", substring = true) and hasAnyAncestor(hasContentDescription("Hand area")))[0].performClick()
        waitUntil("the Pup in Discard") { alice.showsText("Discard · 1") }
        alice.tap("OK")
        waitUntil("Alice's own turn: ${alice.screen()}", along = listOf(bob)) { alice.inOwnMain() && alice.state.turn.number == 3 }
        assertTrue(alice.state.player(bob.me).graveyard.map { cardName(alice.state, it).toString() } == listOf("Ash Pup"), "the card she chose")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }
}
