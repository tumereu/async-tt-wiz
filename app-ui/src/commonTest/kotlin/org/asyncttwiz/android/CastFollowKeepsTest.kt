package org.asyncttwiz.android

import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.android.EngineScene.Card
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.asyncttwiz.android.EngineScene.Companion.BOB
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * STK-055 (push review 2026-12-24): a cast being built stays as it was when the board changes under it: the targets picked so far and the X
 * being set are still there on the new board as far as they fit, the X's payment worked out again. Before, the picks were emptied on every
 * new board, and an X, modes or shares fell back to their start once the game had had another input.
 */
class CastFollowKeepsTest {
    private val volley = Card("Ember Volley", "{R}", "Sorcery", "Destroy two target creatures.")
    private val burst = Card("Ember Burst", "{X}{R}", "Sorcery", "You gain X life.")
    private val mountain = Card("Mountain", null, "Basic Land — Mountain")
    private val scout = Card("Bog Scout", "{1}{G}", "Creature — Elf Scout", "", "2", "2")
    private val sent = mutableListOf<List<Input>>()
    private lateinit var play: TableBoard

    /** Alice's Main 1 with [lands] Mountains and [card] in her hand, Bob with [scouts] creatures: the board, her card and his creatures. */
    private fun board(card: Card, lands: Int, scouts: Int = 0, inputs: Int = 0): Triple<TableBoard, String, List<ObjectId.Card>> {
        val scene = EngineScene()
        val (id) = scene.put(ALICE, Zone.Hand, card)
        val theirs = List(scouts) { scene.put(BOB, Zone.Battlefield, scout).single() }
        repeat(lands) { scene.put(ALICE, Zone.Battlefield, mountain) }
        repeat(inputs) { scene.state.apply(Change.InputCounted(it, it + 1)) }
        return Triple(scene.board(ALICE), id.card.value, theirs)
    }

    /** Alice's cast of [card] begun on the board now shown. */
    private fun cast(card: String) = CastController(ALICE, { play }, { }, engineSend = { sent += it; null }).also { assertTrue(it.start(card)) }

    private fun CastController.tap(creature: ObjectId.Card) = tapTarget(TableItem("card/${creature.card.value}", TableBounds(0f, 0f, 10f, 10f), "Bog Scout", "",
        owner = BOB, cardId = creature.card.value, kind = TableItemKind.CARD))
    private fun CastController.on(board: TableBoard) { play = board; follow() }

    // STK-055, STK-047: one of two targets picked, then a new board of the same game (an undo asked for): the pick is still there, and the
    // second target sends the cast at both
    @Test fun theTargetsPickedSoFarStay() {
        val (first, card, scouts) = board(volley, lands = 1, scouts = 3)
        play = first
        val cast = cast(card)
        assertTrue(cast.tap(scouts[0]))
        assertEquals(listOf<TargetRef>(TargetRef.Object(scouts[0])), cast.picked)
        cast.on(board(volley, lands = 1, scouts = 3).first)
        assertEquals(listOf<TargetRef>(TargetRef.Object(scouts[0])), cast.picked, "still picked on the new board")
        assertFalse(cast.pickDone, "one of two")
        assertTrue(sent.isEmpty())
        assertTrue(cast.tap(scouts[1]))
        val targets = sent.single().filterIsInstance<Input.Answer>().map { it.answer }.filterIsInstance<Answer.Targets>().single()
        assertEquals(listOf<TargetRef>(TargetRef.Object(scouts[0]), TargetRef.Object(scouts[1])), targets.chosen)
    }

    // STK-055, CR 601.2c: a target that left the battlefield is no longer picked, the others stay
    @Test fun aTargetThatIsGoneIsNoLongerPicked() {
        val (first, card, scouts) = board(volley, lands = 1, scouts = 3)
        play = first
        val cast = cast(card)
        assertTrue(cast.tap(scouts[2]))
        cast.on(board(volley, lands = 1, scouts = 2).first)
        assertTrue(cast.targeting)
        assertEquals(emptyList(), cast.picked)
        assertTrue(cast.tap(scouts[0]))
        assertTrue(cast.tap(scouts[1]))
        assertEquals(1, sent.size)
    }

    // STK-055, STK-024, STK-138: X set to 2 of three Mountains; the game has another input on the new board, so the engine names the question
    // anew: what the panel keeps for it is still found, and all three Mountains still pay. With a Mountain fewer 2 is more than can be paid
    @Test fun theXBeingSetStaysWithItsPayment() {
        val (first, card, _) = board(burst, lands = 3)
        play = first
        val cast = cast(card)
        val asked = assertIs<Decision.Announce>(cast.flow?.pending)
        cast.preview(asked, 2)
        assertEquals(3, cast.mana.size, "X = 2 and {R}")
        cast.on(board(burst, lands = 3, inputs = 1).first)
        val again = assertIs<Decision.Announce>(cast.flow?.pending)
        assertNotEquals(asked.id, again.id, "the question as the engine names it now")
        assertEquals(asked.id, cast.asked(again), "what was entered for it is kept under its first name")
        assertEquals(3, cast.mana.size, "the payment for X = 2 again")
        assertTrue(cast.paid)
        cast.on(board(burst, lands = 2, inputs = 2).first)
        val fewer = assertIs<Decision.Announce>(cast.flow?.pending)
        assertEquals(asked.id, cast.asked(fewer))
        assertEquals(1, cast.most(fewer))
        assertFalse(cast.paid, "two Mountains don't pay X = 2")
        assertTrue(cast.answer(Answer.Number(1)))
        assertEquals(1, sent.size)
    }

    // STK-055: another question is a new one: nothing entered for the last is kept for it
    @Test fun anAnsweredQuestionKeepsNothingForTheNext() {
        val (first, card, _) = board(burst, lands = 3)
        play = first
        val cast = CastController(ALICE, { play }, { }, engineSend = { sent += it; null }).also { it.autotap = false; assertTrue(it.start(card)) }
        val asked = assertIs<Decision.Announce>(cast.flow?.pending)
        cast.on(board(burst, lands = 3, inputs = 1).first)
        assertTrue(cast.answer(Answer.Number(2)))
        val payment = assertIs<Decision.ManaPayment>(cast.flow?.pending)
        assertNotEquals(asked.id, cast.asked(payment))
    }
}
