package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import arcanum.api.TurnStep
import org.asyncttwiz.android.COIN_CHIP_TAG
import org.asyncttwiz.android.EngineTableProbe
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Problem report FGB6Z9 (owner 2026-12-12): a coin flip's result was shown nowhere: the engine flipped the coin of a Mana
 * Crypt-like card ("At the beginning of your upkeep, flip a coin. If you lose the flip, …") and neither player could tell whether
 * it was won or lost. Alice's Ember Reliquary has that wording; its flips in her upkeeps are told on both tables by a coin chip in
 * her field (TBL-249) and in each game log line (HIS-283).
 */
class CoinFlipShownTest : E2e() {
    private val reliquaries = TestDeck("Reliquaries", listOf(TestCards.mountain to 20, TestCards.reliquary to 20))
    private val mountains = TestDeck("Mountains", listOf(TestCards.mountain to 20, TestCards.pup to 20))
    /** The coin chips each phone showed (its account id to the chip's words), as the table began them and as seen on screen. */
    private val begun = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()
    private val seen = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()

    @After fun stopProbe() { EngineTableProbe.coins = null }

    /** The coin chips [player]'s screen shows now, by their words. */
    private fun chips(player: E2ePlayer): List<String> = player.nodes(hasTestTag(COIN_CHIP_TAG)).fetchSemanticsNodes()
        .mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() }

    /** Whether [player]'s game is past Alice's upkeep of turn [turn], its trigger resolved. */
    private fun pastUpkeep(player: E2ePlayer, turn: Int): Boolean = player.state.turn.number > turn ||
        (player.state.turn.number == turn && player.state.turn.step != TurnStep.Untap && player.state.turn.step != TurnStep.Upkeep &&
            player.state.stack.isEmpty())

    /** Both players play on as players would to past Alice's upkeep of turn [turn] (watching what came, pressing the main button
     * where they hold priority on the way), every coin chip on their screens noted meanwhile, the frames' clock in step with the
     * real one so a chip can't come and go between two looks. */
    private fun bothPastUpkeep(turn: Int) = clockInStep {
        waitUntil("both past Alice's upkeep of turn $turn") {
            noteChips()
            for (p in listOf(alice, bob)) {
                when (p.status) {
                    GameDevice.Status.CatchUp -> p.once { p.tapToWatch() }
                    GameDevice.Status.YourMove, is GameDevice.Status.Stopped -> if (!pastUpkeep(p, turn) && p.state.turn.step != TurnStep.PrecombatMain)
                        p.stepArrow()?.let { label -> p.once { p.tap(label) } }
                    else -> {}
                }
            }
            pastUpkeep(alice, turn) && pastUpkeep(bob, turn) && alice.settled(this) && bob.settled(this)
        }
        // The chips of the flip just shown, still on screen for their time
        repeat(3) { noteChips() }
    }

    /** Notes the coin chips both screens show now. */
    private fun noteChips() { for (p in listOf(alice, bob)) for (chip in chips(p)) if ((p.id to chip) !in seen) seen += p.id to chip }

    /** Alice ends her turn; Bob plays a Mountain in his and ends it (his hand stays at seven). */
    private fun aroundToAlice() {
        alice.hold(requireNotNull(alice.stepArrow()))
        waitUntil("Bob's Main 1") {
            when (bob.status) {
                GameDevice.Status.CatchUp -> bob.once { bob.tapToWatch() }
                is GameDevice.Status.Stopped -> if (!bob.inOwnMain()) bob.stepArrow()?.takeIf { it != "To combat" }?.let { label -> bob.once { bob.tap(label) } }
                else -> {}
            }
            bob.inOwnMain()
        }
        val lands = bob.field("Mountain").size
        bob.playFromHand("Mountain", this)
        waitUntil("Bob's Mountain on his battlefield", along = listOf(alice)) { bob.field("Mountain").size == lands + 1 && bob.inOwnMain() }
        bob.hold(requireNotNull(bob.stepArrow()))
    }

    private fun said(won: Boolean) = if (won) "won" else "lost"

    // TBL-249, HIS-283 (problem report FGB6Z9): Alice's Reliquary flips in her upkeeps of turns 3 and 5, one flip won and one lost:
    // each shows on both tables as a chip in her field ("You won" on hers, "Alice lost" on Bob's), and each game log line of its
    // resolution says it ("· You won the flip", "· Alice lost the flip")
    @Test fun aWonAndALostFlipAreToldOnBothTables() {
        EngineTableProbe.coins = { me, chips -> chips.forEach { begun += me to it } }
        var flips = emptyList<Boolean>()
        startGame(reliquaries, mountains, deal = { a, b ->
            ("Ember Reliquary" in hand(a) && hand(b).count { it == "Mountain" } >= 2 && coinFlips(a, 2).toSet().size == 2)
                .also { if (it) flips = coinFlips(a, 2) }
        })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Reliquary", this)
        waitUntil("the Reliquary on Alice's battlefield", along = listOf(bob)) { alice.field("Ember Reliquary").isNotEmpty() && alice.inOwnMain() }
        waitUntil("Alice's game settled") { alice.settled(this) }

        for ((index, turn) in listOf(3, 5).withIndex()) {
            aroundToAlice()
            bothPastUpkeep(turn)
            val outcome = said(flips[index])
            val life = 20 - 3 * flips.take(index + 1).count { !it }
            assertEquals(life, alice.state.player(alice.me).life, "the flips as the deal says ($flips)")
            // A chip can begin after both are past the upkeep (a board corrected after a lost race shows its flip then): the
            // screens are still looked at while waiting for it
            clockInStep {
                waitUntil("both tables' chips of the turn $turn flip: begun $begun, seen $seen") {
                    noteChips()
                    (alice.id to "You $outcome") in begun && (bob.id to "${alice.name} $outcome") in begun
                }
                repeat(3) { noteChips() }
            }
            assertTrue((alice.id to "You $outcome") in seen && (bob.id to "${alice.name} $outcome") in seen,
                "the turn $turn chip seen on both screens: $seen")
        }
        assertEquals(2, begun.count { it.first == alice.id } , "one chip each flip on Alice's table, never again: $begun")
        assertEquals(2, begun.count { it.first == bob.id } , "one chip each flip on Bob's table, never again: $begun")

        for (p in listOf(alice, bob)) {
            val who = if (p == alice) "You" else alice.name
            p.openGameLog(this)
            waitUntil("both flips in ${p.name}'s log: ${p.gameLogLines()}") {
                val lines = p.gameLogLines()
                lines.any { it.endsWith(" · $who won the flip") } && lines.any { it.endsWith(" · $who lost the flip") }
            }
        }
    }
}
