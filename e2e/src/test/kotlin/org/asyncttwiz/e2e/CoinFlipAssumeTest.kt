package org.asyncttwiz.e2e

import arcanum.api.TurnStep
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import org.asyncttwiz.protocol.AssumeReveals
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Owner report 2026-12-05: "game doesnt handle coin flips correctly. you are not allowed to assume them bc "reveals random
 * info" ... we can just rerandomize on branches like library random order. mana crypt is the card". A coin flip on a tentative
 * line is worked out again on every new line (HIS-192, HIS-212), as a library's unknown order is reshuffled (HIS-042), so it
 * holds back neither an assumption nor your own pass (TRN-067, TRN-071). Alice has an Ember Reliquary (Mana Crypt's wording: "At
 * the beginning of your upkeep, flip a coin. If you lose the flip, this artifact deals 3 damage to you.").
 */
class CoinFlipAssumeTest : E2e() {
    private val reliquaries = TestDeck("Reliquaries", listOf(TestCards.mountain to 20, TestCards.reliquary to 20))
    private val pups = TestDeck("Pups", listOf(TestCards.mountain to 20, TestCards.pup to 20))

    /** Alice casts her Reliquary and ends her turn; Bob plays her turn back up to his Main 1 and casts an Ash Pup (seven cards
     * left: his cleanup asks nothing of him). */
    private fun reliquaryOutAndBobsMain() {
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Reliquary", this)
        waitUntil("the Reliquary on Alice's battlefield", along = listOf(bob)) { alice.field("Ember Reliquary").isNotEmpty() && alice.inOwnMain() }
        alice.hold(requireNotNull(alice.stepArrow()))
        waitUntil("Bob's Main 1") {
            val inBobsMain = bob.state.turn.active == bob.me && bob.state.turn.step == TurnStep.PrecombatMain
            when (bob.status) {
                GameDevice.Status.CatchUp -> bob.once { bob.tapToWatch() }
                is GameDevice.Status.Stopped -> if (!inBobsMain) bob.stepArrow()?.takeIf { it != "To combat" }?.let { label -> bob.once { bob.tap(label) } }
                else -> {}
            }
            bob.inOwnMain()
        }
        bob.playFromHand("Ash Pup", this)
        waitUntil("Bob's Pup on his battlefield", along = listOf(alice)) { bob.field("Ash Pup").isNotEmpty() && bob.inOwnMain() }
    }

    /** Whether [player]'s game has gone past Alice's upkeep with the Reliquary's trigger resolved: the flip made. */
    private fun pastAlicesUpkeep(player: E2ePlayer): Boolean = player.state.turn.active == alice.me &&
        player.state.turn.step != TurnStep.Untap && player.state.turn.step != TurnStep.Upkeep && player.state.stack.isEmpty()

    /** What [player]'s device held back for the information rule (TRN-071: its own pass stopping before the flip, or a press of
     * Resolve refused, TRN-159; the wait with a greyed Assume, TRN-160), else null. */
    private fun heldBack(player: E2ePlayer): String? {
        val greyed = (player.status as? GameDevice.Status.Waiting)?.reason is GameDevice.Wait.HeldBack
        val held = player.engine { device.heldBack }
        if (!greyed && held == null) return null
        return "${player.name} held back at turn ${player.state.turn.number} ${player.state.turn.step}, stack ${player.state.stack.size}" +
            (if (greyed) ", waiting with a greyed Assume" else "") + (held?.let { ": the information rule held back $it" } ?: "") +
            " (${player.screen()})"
    }

    /** [player] plays on as a player would up to Alice's turn past her upkeep: watches what came, and where they hold priority
     * before that, presses the main button (Resolve at her upkeep with the Reliquary's trigger on the Stack). Stops at a
     * hold-back: what was held back, or null once past her upkeep. */
    private fun playOnPastAlicesUpkeep(player: E2ePlayer, what: String): String? {
        var held: String? = null
        waitUntil(what) {
            when (player.status) {
                GameDevice.Status.CatchUp -> player.once { player.tapToWatch() }
                GameDevice.Status.YourMove, is GameDevice.Status.Stopped -> if (!pastAlicesUpkeep(player) && player.state.turn.step != TurnStep.PrecombatMain)
                    player.stepArrow()?.let { label -> player.once { player.tap(label) } }
                else -> {}
            }
            held = heldBack(player)
            held != null || pastAlicesUpkeep(player)
        }
        return held
    }

    private fun playsOnPastAlicesUpkeep(player: E2ePlayer, what: String) = assertNull(playOnPastAlicesUpkeep(player, what))

    // TRN-067, TRN-071, TRN-154, TRN-160, HIS-192 (owner report 2026-12-05): Bob's End turn, his phone assuming Alice's passes
    // ("Always assume resolves"), reaches her upkeep and resolves her Reliquary's trigger, its coin flipped on his tentative line,
    // and goes on to her turn's main phase while she is away; never his own pass held back there (or his Resolve refused)
    @Test fun theOtherPlayersEndTurnAssumesPastYourCoinFlip() {
        startGame(reliquaries, pups, bobSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, b -> "Ember Reliquary" in hand(a) && "Ash Pup" in hand(b) })
        reliquaryOutAndBobsMain()
        away(alice, bob)
        bob.hold(requireNotNull(bob.stepArrow()))
        playsOnPastAlicesUpkeep(bob, "Bob's End turn past Alice's upkeep, her Reliquary's flip made")
        assertTrue(bob.engine { device.tentative() }, "Bob's line rests on his assumption: Alice is away")

        // HIS-087, HIS-203, HIS-209 (owner 2026-12-05: a coin flip is like a draw): Undo back past his End turn, past the flip
        // he saw, asks Alice; nothing is taken back without her
        waitUntil("Bob's End turn all on the server") { bob.engine { device.session.pending.isEmpty() } && serverGame()?.headId == bob.engine { device.session.tip } }
        val head = serverGame()?.headId
        bob.tap("Undo")
        waitUntil("Bob's Undo dialog asking Alice") { bob.shows(hasTestTag("undo-scroller")) && bob.showsText("Ask ${alice.name}") }
        assertEquals(head, serverGame()?.headId, "nothing taken back without Alice")
        bob.text("Cancel").performClick()
        run()
    }

    // TRN-067, TRN-071, LOB-282, HIS-192 (owner 2026-12-05): with the game's "Reshuffle libraries on branch" off a branch would
    // give the same flip, so Bob's End turn assuming Alice's passes is held back at her upkeep's flip, as before
    @Test fun withBranchesKeepingTheirResultsTheFlipHoldsBack() {
        startGame(reliquaries, pups, bobSettings = PlaySettings(assume = AssumeResolves.Always),
            gameSettings = AssumeReveals(reshuffleOnBranch = false),
            deal = { a, b -> "Ember Reliquary" in hand(a) && "Ash Pup" in hand(b) })
        reliquaryOutAndBobsMain()
        away(alice, bob)
        bob.hold(requireNotNull(bob.stepArrow()))
        assertNotNull(playOnPastAlicesUpkeep(bob, "Bob's End turn held back at Alice's upkeep flip"), "held back with the switch off")
        assertTrue(bob.state.stack.isNotEmpty() || bob.state.turn.active == bob.me, "the flip not made")
    }

    // TRN-067, TRN-071, HIS-192 (owner report 2026-12-05): in Alice's upkeep her Reliquary's trigger is on the Stack and Bob is
    // away; her phone passes for her (Normal) and assumes his pass ("Always assume resolves"): the coin is flipped on her
    // tentative line and she goes on to her main phase, never held at her upkeep with a greyed Assume
    @Test fun yourOwnCoinFlipIsAssumedPastWhileTheOtherPlayerIsAway() {
        startGame(reliquaries, pups, aliceSettings = PlaySettings(mode = ResponseMode.Normal, assume = AssumeResolves.Always),
            bobSettings = PlaySettings(assume = AssumeResolves.Never),
            deal = { a, b -> "Ember Reliquary" in hand(a) && "Ash Pup" in hand(b) })
        reliquaryOutAndBobsMain()
        bob.hold(requireNotNull(bob.stepArrow()))
        // His End turn waits for Alice where she gets priority ("Never"): all of it on the server before he leaves
        waitUntil("Bob's End turn made and sent", along = listOf(alice)) {
            bob.status is GameDevice.Status.Waiting && bob.engine { device.session.pending.isEmpty() } &&
                (bob.state.turn.active != bob.me || bob.state.turn.step == TurnStep.End)
        }
        away(bob, alice)
        playsOnPastAlicesUpkeep(alice, "Alice past her upkeep, her Reliquary's flip made")
        assertTrue(alice.engine { device.tentative() }, "Alice's line rests on her assumption: Bob is away")
    }
}
