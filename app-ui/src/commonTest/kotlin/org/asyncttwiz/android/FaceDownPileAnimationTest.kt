package org.asyncttwiz.android

import org.asyncttwiz.protocol.PlayZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** HIS-062 (set frf): cards exiled in a shuffled face-down pile and manifested or cloaked: the moves never show which is which. */
class FaceDownPileAnimationTest {
    private val exile = TableItem("exile/b", TableBounds(300f, 10f, 28f, 20f), "Exile", "", owner = "b", zone = PlayZone.EXILE, viewport = "dock")
    private fun card(id: String, x: Float, y: Float, zoneChanges: Int, covered: Boolean, zone: PlayZone = PlayZone.BATTLEFIELD) =
        TableItem("card/$id", TableBounds(x, y, 28f, 40f), "Card", "", owner = "b", zone = zone, kind = TableItemKind.CARD, cardId = id,
            covered = covered, zoneChanges = zoneChanges, viewport = if (zone == PlayZone.BATTLEFIELD) "field" else "cardPanel/grave")
    private fun scene(vararg cards: TableItem) = TableScene(listOf(exile) + cards, emptyList())
    private fun HistorySceneAnimation.at(progress: Float, id: String) = frame(progress).firstOrNull { it.item.cardId == id }

    // HIS-062, TBL-040, CR 701.58e, 701.24a: two creatures and a card in the open Graveyard panel become face-down permanents of a shuffled
    // pile: each face-down card comes out of the exile pile, wherever its card was, and what lay there goes to that pile
    @Test fun aCardOfAShuffledPileIsntFollowedFromItsOldPlace() {
        val animation = HistorySceneAnimation(scene(card("x", 0f, 300f, 1, false), card("y", 40f, 300f, 3, false),
            card("z", 40f, 600f, 2, false, PlayZone.GRAVEYARD)))
        assertTrue(animation.retarget(scene(card("z", 0f, 400f, 4, true), card("x", 40f, 400f, 3, true), card("y", 80f, 400f, 5, true)), 1f))
        for (id in listOf("x", "y", "z")) {
            val first = assertNotNull(animation.at(0f, id))
            assertEquals(exile.bounds, first.bounds, "$id comes out of the pile")
            assertTrue(first.item.covered)
        }
        assertEquals(setOf(0f to 300f, 40f to 300f, 40f to 600f), animation.frame(0f).filter { it.item.cardId?.startsWith("gone/") == true }
            .map { it.bounds.x to it.bounds.y }.toSet())
        assertTrue(animation.frame(1f).filter { it.item.cardId?.startsWith("gone/") == true }.all { it.alpha == 0f && it.bounds == exile.bounds })
        assertEquals(40f, animation.at(1f, "x")!!.bounds.x)
    }

    // HIS-062: a board that comes while they still move doesn't lead what left its place to its face-down card either
    @Test fun anInterruptedMoveDoesntFollowItEither() {
        val animation = HistorySceneAnimation(scene(card("x", 0f, 300f, 1, false), card("y", 40f, 300f, 1, false)))
        val down = arrayOf(card("y", 0f, 400f, 3, true), card("x", 40f, 400f, 3, true))
        animation.retarget(scene(*down), 1f)
        val midway = animation.at(.2f, "gone/x")!!.bounds
        assertTrue(animation.retarget(scene(*down, card("new", 200f, 400f, 1, false)), .2f))
        assertEquals(setOf(midway), listOf(0f, .5f, 1f).mapNotNull { animation.at(it, "gone/x")?.bounds }.toSet(), "fades out where it was")
        assertEquals(0f, animation.at(1f, "gone/x")?.alpha ?: 0f)
    }

    // HIS-062: an undo takes the face-down cards back into the pile, not each to its old place
    @Test fun aTakeBackDoesntShowItEither() {
        val animation = HistorySceneAnimation(scene(card("y", 0f, 400f, 3, true), card("x", 40f, 400f, 3, true)))
        animation.retarget(scene(card("x", 0f, 300f, 1, false), card("y", 40f, 300f, 1, false)), 1f, takenBack = true)
        assertEquals(exile.bounds, animation.at(0f, "x")!!.bounds)
        assertEquals(exile.bounds, animation.at(0f, "y")!!.bounds)
    }

    // TBL-040: a creature turned face down where it lies, one that went through a zone face up, and a card manifested from its
    // open zone's panel straight to the battlefield still move from their places
    @Test fun othersMoveFromTheirPlaces() {
        val animation = HistorySceneAnimation(scene(card("a", 0f, 300f, 1, false), card("b", 40f, 300f, 1, false),
            card("c", 40f, 600f, 1, false, PlayZone.GRAVEYARD)))
        animation.retarget(scene(card("a", 0f, 400f, 1, true), card("b", 40f, 400f, 3, false), card("c", 80f, 400f, 2, true)), 1f)
        assertEquals(TableBounds(0f, 300f, 28f, 40f), animation.at(0f, "a")!!.bounds)
        assertEquals(TableBounds(40f, 300f, 28f, 40f), animation.at(0f, "b")!!.bounds)
        assertEquals(TableBounds(40f, 600f, 28f, 40f), animation.at(0f, "c")!!.bounds)
        assertTrue(animation.frame(.5f).none { it.item.cardId?.startsWith("gone/") == true })
    }
}
