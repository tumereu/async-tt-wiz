package org.asyncttwiz.android

import org.asyncttwiz.appui.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals

/** Playtest Q's independent review (2026-11-29), item 3: a special action's card's tag is counted once. */
class ResolutionBeatReviewTest {
    // HIS-112, HIS-031 (review 3): a special action's card's P/T tag that comes board by board (stepChanges) isn't also kept for its
    // landing flash from the transition's sums: it is counted once
    @Test fun aSpecialActionCardsSteppedTagIsCountedOnce() {
        val pt = TableChange(TableChangeKey("morph", TableChangeKind.CORNER), listOf(BigInteger("2"), BigInteger("3")))
        val face = TableChange(TableChangeKey("morph", TableChangeKind.FACE))
        val t = EngineGame.Transition(1, "c", jump = false, changes = listOf(pt, face), shuffled = emptySet(), forward = emptyList(),
            backward = emptyList(), stepChanges = listOf(listOf(pt)))
        assertEquals(listOf(face), heldFlashesOf(t, setOf("morph")), "only what doesn't come board by board")
        val whole = EngineGame.Transition(2, "c", jump = false, changes = listOf(pt, face), shuffled = emptySet(), forward = emptyList(),
            backward = emptyList())
        assertEquals(listOf(pt, face), heldFlashesOf(whole, setOf("morph")), "a take-back's changes all at once, as before")
    }
}
