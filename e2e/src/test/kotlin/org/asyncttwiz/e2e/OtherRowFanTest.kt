package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import org.asyncttwiz.android.TableItemKind
import org.asyncttwiz.android.TablePresentation
import org.asyncttwiz.protocol.PlayZone
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-11-29: the other player's ▶ chip (cards they may play from other zones) pushed their hand's small fan over
 * their exile pile in their row. On a 320 dp phone, Bob's table with Alice's Ember Flare in her graveyard (flashback).
 */
@Config(qualifiers = "w320dp-h640dp-port-mdpi")
class OtherRowFanTest : E2e() {
    // ZON-125, ZON-136, TRN-126 (owner playtest 2026-11-29): Alice's ▶ chip shows in her row on Bob's table, and her hand's fan lies
    // after her piles, clear of her exile pile, which shows whole
    @Test fun theOtherPlayersPlayableChipLeavesTheirHandOffTheirExilePile() {
        startGame(TestDeck("Flashback", listOf(TestCards.mountain to 20, TestCards.flare to 20)), TestDeck.glimmers(), deal = { a, _ ->
            "Ember Flare" in hand(a) && "Mountain" in hand(a)
        })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = listOf(bob)) { alice.field("Mountain").size == 1 && alice.inOwnMain() }
        alice.playFromHand("Ember Flare", this)
        val chip = hasContentDescription("${alice.name} may play 1 card from other zones")
        waitUntil("Alice's playable chip on Bob's table, his table settled", along = listOf(bob)) {
            bob.shows(chip) && !bob.shown.behind && bob.shown.show == null && bob.settled(this)
        }
        run(skip = java.time.Duration.ofMillis(500))
        val exile = bob.nodes(hasContentDescription("${alice.name} exile,", substring = true)).fetchSemanticsNodes()
        assertTrue(exile.size == 1, "Alice's exile pile shown on Bob's table: ${bob.screen()}")
        assertTrue(exile.single().boundsInRoot.width > 20f, "her exile pile whole on his screen, not scrolled out: ${exile.single().boundsInRoot}")
        // Where his table lays her row out (the fan's cards are drawn, not read aloud): the scene of the board his table shows
        val board = bob.shown.board
        val scene = TablePresentation.scene(game, board, bob.id, 320f, 640f, false, computed = board.values!!.computed)
        val pile = scene.items.single { it.zone == PlayZone.EXILE && it.kind == TableItemKind.PILE && it.label.startsWith("${alice.name} exile") }
        val fan = scene.items.single { it.kind == TableItemKind.HAND && it.handFan && it.owner == alice.id }
        val dock = scene.viewports.single { it.id == "dock/${alice.id}" }
        assertTrue(fan.bounds.x >= pile.bounds.right, "her hand's fan ${fan.bounds} clear of her exile pile ${pile.bounds}")
        assertTrue(pile.bounds.right <= dock.bounds.right, "her exile pile ${pile.bounds} whole in her row's piles ${dock.bounds}")
        val playable = scene.items.single { it.id == "life/${alice.id}" }.stateChips.single { it.playable.isNotEmpty() }
        assertTrue(playable.bounds.x >= fan.bounds.right, "her ▶ chip ${playable.bounds} after her fan ${fan.bounds}")
    }
}
