package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals

/** STK-296: what a tap, a drop and "All to …" do to the cards being separated into three piles. */
class PilesMadeTest {
    private fun three(vararg cards: String) = PilesMade(listOf(cards.toList(), emptyList(), emptyList()))

    // STK-296: a tap moves a card to the end of the next pile, from the last back to the first
    @Test fun aTapGoesOnToTheNextPile() {
        val state = three("A", "B", "C")
        state.tap("A"); state.tap("B"); state.tap("A")
        assertEquals(listOf(listOf("C"), listOf("B"), listOf("A")), state.piles)
        state.tap("A")
        assertEquals(listOf(listOf("C", "A"), listOf("B"), emptyList()), state.piles)
    }

    // STK-296: a dropped card lies where it was dropped, in any pile, its own too
    @Test fun aDropPutsTheCardInAnyPile() {
        val state = three("A", "B", "C")
        state.place("A", 2, 0); state.place("B", 2, 1); state.place("C", 2, 1)
        assertEquals(listOf(emptyList(), emptyList(), listOf("A", "C", "B")), state.piles)
        state.place("B", 2, 0)
        assertEquals(listOf("B", "A", "C"), state.piles[2])
        state.allTo(1)
        assertEquals(listOf(emptyList(), listOf("B", "A", "C"), emptyList()), state.piles)
    }

    // STK-296, STK-055, STK-176: a new board's cards wait in the first pile, those gone leave theirs; the eye keeps the piles
    @Test fun aNewBoardAndTheEyeKeepThePiles() {
        val state = three("A", "B", "C").also { it.tap("B"); it.tap("C") }
        state.fit(listOf("A", "C", "D"))
        assertEquals(listOf(listOf("A", "D"), listOf("C"), emptyList()), state.piles)
        val saved = with(PilesMade.Saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(state) }!!
        assertEquals(state.piles, PilesMade.Saver.restore(saved)!!.piles)
    }
}
