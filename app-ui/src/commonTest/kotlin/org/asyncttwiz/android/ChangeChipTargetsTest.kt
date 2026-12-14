package org.asyncttwiz.android

import arcanum.api.CounterKind
import org.asyncttwiz.appui.BigInteger
import org.asyncttwiz.automatum.ShownCounter
import org.asyncttwiz.automatum.StateChip
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * HIS-284, HIS-285, HIS-286 (owner, 2026-12-14): where the table draws the change chips: a counter's tag on its bubble, a player's
 * counter or state on its round chip by the life square, and the chips' words adding up as the tags do.
 */
class ChangeChipTargetsTest {
    private fun chip(label: String, x: Float) = PlacedStateChip(label, TableBounds(x, 10f, 20f, 20f), StateChip(label, null))
    private val life = TableItem("life/bob", TableBounds(0f, 0f, 40f, 40f), "Life", "20", "bob", kind = TableItemKind.LIFE,
        stateChips = listOf(chip("Monarch", 50f), chip("Poison 3", 72f),
            PlacedStateChip("+2", TableBounds(94f, 10f, 20f, 20f), hidden = listOf(StateChip("Initiative", null), StateChip("Energy 1", null)))))

    // HIS-285, HIS-286: a player's counter and state show on the chip that says it, a state the "+N" chip stands for on that chip;
    // a counter gone to 0 (no chip) on the life square itself
    @Test fun aPlayersChipsLieOnTheirStateChips() {
        assertEquals(TableBounds(72f, 10f, 20f, 20f), tableChangeChip(TableChangeKey("bob", TableChangeKind.PLAYER_COUNTER, name = "poison"), life))
        assertEquals(TableBounds(50f, 10f, 20f, 20f), tableChangeChip(TableChangeKey("bob", TableChangeKind.PLAYER_STATE, name = "Monarch"), life))
        assertEquals(TableBounds(94f, 10f, 20f, 20f), tableChangeChip(TableChangeKey("bob", TableChangeKind.PLAYER_STATE, name = "Initiative"), life))
        assertEquals(TableBounds(94f, 10f, 20f, 20f), tableChangeChip(TableChangeKey("bob", TableChangeKind.PLAYER_COUNTER, name = "energy"), life))
        assertNull(tableChangeChip(TableChangeKey("bob", TableChangeKind.PLAYER_COUNTER, name = "rad"), life))
        val items = mapOf(life.id to life)
        for (kind in listOf(TableChangeKind.PLAYER_COUNTER, TableChangeKind.PLAYER_STATE))
            assertEquals(life, tableChangeTarget(TableChangeKey("bob", kind, name = "x"), items::get), "$kind")
        assertNull(tableChangeTarget(TableChangeKey("table", TableChangeKind.DAY_NIGHT), items::get))
    }

    // HIS-285, TBL-135: a counter's tag stands on its own bubble, where the table draws it (left to right along the art's bottom)
    @Test fun aCountersTagStandsOnItsBubble() {
        val card = TableItem("card/c", TableBounds(0f, 0f, 28f, 40f), "C", "", kind = TableItemKind.CARD, cardId = "c",
            counterBubbles = listOf(ShownCounter(CounterKind.PowerToughness(1, 1), "+1/+1", 2), ShownCounter(CounterKind.Named("charge"), "charge", 12)))
        val width = { text: String -> text.length * 4f }
        val slots = CounterBubbles.slots(card.counterBubbles, 1f, 40f - 10f, width)
        assertEquals(slots[1], tableChangeBubble(card, "charge", 1f, width))
        assertEquals(slots[0], tableChangeBubble(card, "+1/+1", 1f, width))
        assertEquals(1.5f, slots[0].x)
        assertEquals(slots[0].right + .75f, slots[1].x)
        assertNull(tableChangeBubble(card, "lore", 1f, width))
    }

    // HIS-284: a chip in words shows its words, the newest replacing the earlier within the window; a counter's tag adds up
    @Test fun wordsReplaceAndCountersAddUp() {
        val changes = TableChanges { 0L }
        val key = TableChangeKey("room", TableChangeKind.TEXT_MARK)
        changes.add(listOf(TableChange(key, text = "Level 2")))
        changes.add(listOf(TableChange(key, text = "Level 3")))
        assertEquals("Level 3", changes.active.getValue(key).tag)
        val counter = TableChangeKey("room", TableChangeKind.COUNTER, name = "lore")
        repeat(2) { changes.add(listOf(TableChange(counter, listOf(BigInteger("1"))))) }
        assertEquals("+2", changes.active.getValue(counter).tag)
    }
}
