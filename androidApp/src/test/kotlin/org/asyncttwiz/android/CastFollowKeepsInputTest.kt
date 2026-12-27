package org.asyncttwiz.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.EngineScene.Card
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STK-055 (push review 2026-12-24): what the player has set in the cast panel but not yet confirmed (an X, several modes, the cards a cost
 * discards) is still there when the cast is worked out again on a new board, also when the game has had another input since; what no longer
 * fits is dropped or greys Cast.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class CastFollowKeepsInputTest {
    @get:Rule val compose = createComposeRule()

    private val burst = Card("Ember Burst", "{X}{R}", "Sorcery", "You gain X life.")
    private val pact = Card("Ember Pact", "{R}", "Sorcery", "Choose two —\n• You gain 2 life.\n• Draw a card.\n• Destroy target artifact.")
    private val mountain = Card("Mountain", null, "Basic Land — Mountain")
    private val idol = Card("Clay Idol", "{2}", "Artifact")
    private val tithe = Card("Ember Tithe", "{R}", "Sorcery", "As an additional cost to cast this spell, discard two cards.\nDraw three cards.")
    private val scout = Card("Bog Scout", "{1}{G}", "Creature — Elf Scout", "", "2", "2")
    private val pup = Card("Ash Pup", "{R}", "Creature — Elemental Dog", "", "1", "1")
    private lateinit var play: TableBoard
    private lateinit var cast: CastController
    private val ok = CastOk()

    /** Alice's Main 1 with [card] and [hand] in her hand and [lands] Mountains, and with [idol] an artifact, after [inputs] more inputs of the game. */
    private fun board(card: Card, lands: Int, idol: Boolean = false, inputs: Int = 0, hand: List<Card> = emptyList()): Pair<TableBoard, String> {
        val scene = EngineScene()
        val (id) = scene.put(ALICE, Zone.Hand, card)
        repeat(lands) { scene.put(ALICE, Zone.Battlefield, mountain) }
        if (idol) scene.put(ALICE, Zone.Battlefield, this.idol)
        hand.forEach { scene.put(ALICE, Zone.Hand, it) }
        repeat(inputs) { scene.state.apply(Change.InputCounted(it, it + 1)) }
        return scene.board(ALICE) to id.card.value
    }

    /** The open question of Alice's cast of [card], in the cast panel. */
    private fun show(on: Pair<TableBoard, String>) {
        play = on.first
        cast = CastController(ALICE, { play }, { }, engineSend = { null })
        assertTrue(cast.start(on.second))
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalChoiceFrame provides ChoiceFrame(ALICE), LocalCastOk provides ok) {
                    cast.flow?.pending?.let { OpenSection(cast, cast, cast.flow!!.play, EngineScene.NAMES, it) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun changes(to: TableBoard) {
        val before = cast.flow?.pending?.id
        compose.runOnIdle { play = to; cast.follow() }
        compose.waitForIdle()
        assertTrue(before != cast.flow?.pending?.id, "the question under a new name")
    }

    // STK-055, STK-023, STK-052: X set to 2 with three Mountains stays 2 on the new board; with a Mountain fewer it still reads 2, and Cast can't
    // answer it
    @Test fun anXBeingSetStaysOnANewBoard() {
        show(board(burst, lands = 3))
        assertIs<Decision.Announce>(cast.flow?.pending)
        repeat(2) { compose.onNodeWithContentDescription("One more").performClick(); compose.waitForIdle() }
        compose.onNodeWithContentDescription("Value 2").assertExists()
        changes(board(burst, lands = 3, inputs = 1).first)
        compose.onNodeWithContentDescription("Value 2").assertExists()
        assertNotNull(ok.answer, "Cast answers it")
        assertEquals(cast.flow?.pending?.id, ok.decision)
        changes(board(burst, lands = 2, inputs = 2).first)
        compose.onNodeWithContentDescription("Value 2").assertExists()
        compose.onNodeWithText("It can't be paid now.").assertExists()
        assertNull(ok.answer, "Cast is greyed")
        compose.onNodeWithContentDescription("One less").performClick()
        compose.waitForIdle()
        assertNotNull(ok.answer, "1 can be paid")
    }

    // STK-055, CR 700.2: the first of two modes chosen stays chosen on the new board; one that has no target there any more doesn't
    @Test fun theModesChosenSoFarStayOnANewBoard() {
        show(board(pact, lands = 1, idol = true))
        assertIs<Decision.Modes>(cast.flow?.pending)
        fun mode(text: String) = compose.onNode(hasText(text, substring = true) and hasClickAction())
        mode("You gain 2 life.").performClick()
        mode("Destroy target artifact.").performClick()
        compose.waitForIdle()
        assertNotNull(ok.answer, "two of two")
        changes(board(pact, lands = 1, idol = true, inputs = 1).first)
        mode("You gain 2 life.").assertIsSelected()
        mode("Destroy target artifact.").assertIsSelected()
        assertNotNull(ok.answer, "both still chosen")
        changes(board(pact, lands = 1, inputs = 2).first)
        mode("You gain 2 life.").assertIsSelected()
        mode("Destroy target artifact.").assertIsNotSelected()
        assertNull(ok.answer, "one of two")
        mode("Draw a card.").performClick()
        compose.waitForIdle()
        assertNotNull(ok.answer)
    }

    // STK-055, STK-043, CR 601.2b: the first of two cards put into Discard for the cost is still there on the new board; one that has left the
    // hand is gone from it, the others stay
    @Test fun theCardsPutIntoDiscardStayOnANewBoard() {
        val hand = listOf(scout, pup, mountain, idol)
        fun areas(hand: Int, discard: Int) {
            compose.onNodeWithText("Hand · $hand").assertExists()
            compose.onNodeWithText("Discard · $discard").assertExists()
        }
        show(board(tithe, lands = 1, hand = hand))
        assertIs<Decision.ChooseObjects>(cast.flow?.pending)
        areas(4, 0)
        compose.onNodeWithContentDescription("Clay Idol").performClick()
        compose.waitForIdle()
        areas(3, 1)
        changes(board(tithe, lands = 1, hand = hand, inputs = 1).first)
        areas(3, 1)
        assertNull(ok.answer, "one of two")
        compose.onNodeWithContentDescription("Bog Scout").performClick()
        compose.waitForIdle()
        areas(2, 2)
        assertNotNull(ok.answer, "two of two")
        changes(board(tithe, lands = 1, hand = hand - idol, inputs = 2).first)
        areas(2, 1)
        assertNull(ok.answer, "the Idol is gone: one of two")
    }
}
