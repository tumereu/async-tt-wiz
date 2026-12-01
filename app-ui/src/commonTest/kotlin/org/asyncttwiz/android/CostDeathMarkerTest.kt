package org.asyncttwiz.android

import org.asyncttwiz.protocol.PlayZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Owner, 2026-12-01: a permanent you sacrifice as a cost of your own ability showed its death's marker on the other player's
 * table but not on yours. Your action's board brings the ability's entry onto the Stack together with the death, and the
 * entry's arrival took its source off the table at once (as a spell's card leaves its hand to become its entry), so the
 * marker had no card to sit on.
 */
class CostDeathMarkerTest {
    private val field = TableBounds(100f, 300f, 28f, 40f)
    private val ghoul = TableItem("card/g", field, "Ember Ghoul", "", owner = "a", zone = PlayZone.BATTLEFIELD,
        kind = TableItemKind.CARD, cardId = "g")
    private val grave = TableItem("grave/a", TableBounds(20f, 700f, 28f, 40f), "Graveyard", "0", owner = "a", zone = PlayZone.GRAVEYARD)
    private val stack = TableItem("stack", TableBounds(360f, 400f, 28f, 40f), "Stack", "0", zone = PlayZone.STACK)

    /** The board after: [source]'s entry [entry] on the Stack ([spell]: the card itself, else an ability that vanishes as it leaves). */
    private fun withEntry(entry: String, source: String, spell: Boolean, rest: List<TableItem>): TableScene {
        val drawing = TableItem("stackDrawing/$entry", stack.bounds, "Entry", "", zone = PlayZone.STACK, kind = TableItemKind.CARD,
            cardId = entry, sourceId = source, projection = true, vanishes = !spell)
        return TableScene(rest + stack.copy(cards = listOf(entry)) + drawing, emptyList(), stackProjections = listOf(drawing))
    }

    // TBL-125, TBL-150 (owner, 2026-12-01): "Sacrifice this creature: You gain 1 life.": the ability's entry flies to the Stack and
    // the Ghoul, where it was, shows its death's marker before it flies to the graveyard
    @Test fun aSourceSacrificedForItsOwnAbilityShowsItsDeathMarker() {
        val animation = HistorySceneAnimation(TableScene(listOf(ghoul, grave, stack), emptyList()))
        assertTrue(animation.retarget(withEntry("entry:1", "g", spell = false, listOf(grave.copy(cards = listOf("g")))), 1f,
            dying = setOf("g")))
        val marked = assertNotNull(animation.frame(.01f).firstOrNull { it.item.cardId == "g" }, "the Ghoul still drawn as the move starts")
        assertEquals(PlayZone.BATTLEFIELD, marked.item.zone)
        assertTrue(marked.item.dying > 0f, "the Ghoul shows its death's marker where it was")
        assertNotNull(animation.frame(.01f).firstOrNull { it.item.cardId == "entry:1" }, "the ability's entry flies to the Stack")
    }

    // TBL-125, STK-045: a spell cast from the hand still takes off as its entry: its card isn't left fading out in the hand
    @Test fun aSpellsCardStillBecomesItsEntry() {
        val inHand = ghoul.copy(bounds = TableBounds(60f, 820f, 28f, 40f), zone = PlayZone.HAND)
        val animation = HistorySceneAnimation(TableScene(listOf(inHand, grave, stack), emptyList()))
        assertTrue(animation.retarget(withEntry("entry:g", "g", spell = true, listOf(grave)), 1f))
        assertTrue(animation.frame(.01f).none { it.item.animationId == "card/g" && it.item.zone == PlayZone.HAND },
            "the spell's card leaves the hand as its entry")
    }
}
