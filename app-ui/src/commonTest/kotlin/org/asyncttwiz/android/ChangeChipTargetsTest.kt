package org.asyncttwiz.android

import arcanum.api.CounterKind
import org.asyncttwiz.appui.BigInteger
import org.asyncttwiz.automatum.ShownCounter
import org.asyncttwiz.automatum.PlayerStates
import org.asyncttwiz.automatum.StateChip
import org.asyncttwiz.automatum.StateGlyph
import org.asyncttwiz.automatum.StateIcon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * HIS-284, HIS-285, HIS-286 (owner, 2026-12-14, 2026-12-15): where the table draws the change chips: beside what changed, a card's
 * on its right (left without room) at the height of what changed, a player's left of their round chip by the life square, never
 * covering each other on one card; and the chips' words adding up as the tags do.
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

    // HIS-285 (owner, 2026-12-17): a player's counter fallen to 0 keeps its chip where it was, showing 0, while its change shows; the
    // chip says the counter, so its tag lies left of it as any counter's (not on the life square's corner)
    @Test fun aCounterFallenToZeroKeepsItsChipAtZero() {
        val now = listOf(StateChip("Monarch", null), StateChip("Energy 2", null))
        val shown = PlayerStates.withFallen(now, listOf(1 to "poison"))
        assertEquals(listOf("Monarch", "Poison 0", "Energy 2"), shown.map { it.label })
        assertEquals(StateGlyph.Icon(StateIcon.Poison, 0), shown[1].glyph)
        assertEquals(PlayerStates.zeroLabel("poison"), shown[1].label)
        assertEquals(now, PlayerStates.withFallen(now, emptyList()))
        // A chip saying it now (the counter back above 0) stands; a place past the end is the end
        assertEquals(listOf("Poison 1"), PlayerStates.withFallen(listOf(StateChip("Poison 1", null)), listOf(0 to "poison")).map { it.label })
        // A counter without an icon of its own keeps letters, clear of another chip's
        assertEquals(StateGlyph.Letters("Sh0"), PlayerStates.withFallen(listOf(StateChip("Strife 2", null, StateGlyph.Letters("S2"))),
            listOf(5 to "shield")).last().glyph)
        val zero = life.copy(stateChips = listOf(chip("Monarch", 50f), chip("Poison 0", 72f)))
        assertEquals(TableBounds(72f, 10f, 20f, 20f), tableChangeChip(TableChangeKey("bob", TableChangeKind.PLAYER_COUNTER, name = "poison"), zero))
    }

    // HIS-285, TBL-135: a counter's chip points at its own bubble, where the table draws it (left to right along the art's bottom);
    // its last counter removed (owner, 2026-12-15), where the bubble was before
    @Test fun aCountersChipFindsItsBubble() {
        val card = TableItem("card/c", TableBounds(0f, 0f, 28f, 40f), "C", "", kind = TableItemKind.CARD, cardId = "c",
            counterBubbles = listOf(ShownCounter(CounterKind.PowerToughness(1, 1), "+1/+1", 2), ShownCounter(CounterKind.Named("charge"), "charge", 12)))
        val width = { text: String -> text.length * 4f }
        val slots = CounterBubbles.slots(card.counterBubbles, 1f, 40f - 10f, width)
        assertEquals(slots[1], tableChangeBubble(card, "charge", 1f, width))
        assertEquals(slots[0], tableChangeBubble(card, "+1/+1", 1f, width))
        assertEquals(1.5f, slots[0].x)
        assertEquals(slots[0].right + .75f, slots[1].x)
        assertNull(tableChangeBubble(card, "lore", 1f, width))
        val before = listOf("+1/+1" to 2, "lore" to 1, "charge" to 12)
        assertEquals(CounterBubbles.slots(before.map { ShownCounter(null, it.first, it.second) }, 1f, 30f, width)[1],
            tableChangeBubble(card, "lore", 1f, width, before))
    }

    private val area = TableBounds(2f, 48f, 408f, 840f)
    private fun ask(target: TableBounds, y: Float, side: ChangeChipSide = ChangeChipSide.Right, wedge: Boolean = true, group: String = "c") =
        ChangeChipAsk(group, target, y, 30f, 17f, side, wedge)

    // HIS-031, HIS-284, HIS-285 (owner, 2026-12-15): a card's chip lies right of the card, its wedge pointing at the asked height; on
    // the left when it would leave the table on the right
    @Test fun aCardsChipLiesRightOfItOrLeftWithoutRoom() {
        val card = TableBounds(100f, 100f, 28f, 40f)
        val right = placeChangeChips(listOf(ask(card, 130f)), area).single()
        assertEquals(TableBounds(card.right + CHANGE_CHIP_GAP + CHANGE_CHIP_WEDGE, 121.5f, 30f, 17f), right.bounds)
        assertEquals(TablePoint(card.right + CHANGE_CHIP_GAP, 130f), right.tip)
        val edge = TableBounds(370f, 100f, 28f, 40f)
        val left = placeChangeChips(listOf(ask(edge, 120f)), area).single()
        assertEquals(edge.x - CHANGE_CHIP_GAP - CHANGE_CHIP_WEDGE - 30f, left.bounds.x)
        assertEquals(TablePoint(edge.x - CHANGE_CHIP_GAP, 120f), left.tip)
    }

    // HIS-284, HIS-285 (owner, 2026-12-15): a side where the chip or its wedge would cover one of the table's floating controls (the
    // Stack) has no room: the chip lies on the card's left; where neither side is free, on its own side as before
    @Test fun aCardsChipKeepsOffTheFloatingControls() {
        val card = TableBounds(300f, 100f, 28f, 40f)
        val stack = TableBounds(345f, 90f, 50f, 70f)
        val place = placeChangeChips(listOf(ask(card, 120f)), area, listOf(stack)).single()
        assertEquals(card.x - CHANGE_CHIP_GAP - CHANGE_CHIP_WEDGE - 30f, place.bounds.x)
        assertEquals(TablePoint(card.x - CHANGE_CHIP_GAP, 120f), place.tip)
        // Only the wedge would reach it
        val near = TableBounds(card.right + 1f, 90f, 3f, 70f)
        assertTrue(placeChangeChips(listOf(ask(card, 120f)), area, listOf(near)).single().bounds.right < card.x)
        // Above or below the chip it is no obstacle
        assertEquals(card.right + CHANGE_CHIP_GAP + CHANGE_CHIP_WEDGE,
            placeChangeChips(listOf(ask(card, 120f)), area, listOf(TableBounds(345f, 140f, 50f, 70f))).single().bounds.x)
        val both = listOf(stack, TableBounds(250f, 90f, 45f, 70f))
        assertEquals(card.right + CHANGE_CHIP_GAP + CHANGE_CHIP_WEDGE, placeChangeChips(listOf(ask(card, 120f)), area, both).single().bounds.x)
    }

    // HIS-285, HIS-286 (owner, 2026-12-15): a player's chip lies left of their state chip, its wedge pointing right at it; on the
    // right only when there is no room on the left
    @Test fun aPlayersChipLiesLeftOfTheirStateChip() {
        val poison = TableBounds(380f, 60f, 20f, 20f)
        val place = placeChangeChips(listOf(ask(poison, 70f, ChangeChipSide.Left)), area).single()
        assertEquals(TableBounds(poison.x - CHANGE_CHIP_GAP - CHANGE_CHIP_WEDGE - 30f, 61.5f, 30f, 17f), place.bounds)
        assertEquals(TablePoint(poison.x - CHANGE_CHIP_GAP, 70f), place.tip)
        val first = TableBounds(10f, 60f, 20f, 20f)
        assertEquals(first.right + CHANGE_CHIP_GAP + CHANGE_CHIP_WEDGE,
            placeChangeChips(listOf(ask(first, 70f, ChangeChipSide.Left)), area).single().bounds.x)
    }

    // HIS-031 (owner, 2026-12-15): P/T's tag lies right of the card without a wedge; a life tag where it is asked, without one
    @Test fun powerToughnessAndLifeTagsHaveNoWedge() {
        val card = TableBounds(100f, 100f, 28f, 40f)
        val pt = placeChangeChips(listOf(ask(card, 135f, wedge = false)), area).single()
        assertEquals(TableBounds(card.right + CHANGE_CHIP_PLAIN_GAP, 126.5f, 30f, 17f), pt.bounds)
        assertNull(pt.tip)
        val life = placeChangeChips(listOf(ask(card, 0f, ChangeChipSide.At(120f, 52f))), area).single()
        assertEquals(ChangeChipPlace(TableBounds(120f, 52f, 30f, 17f), null), life)
    }

    // HIS-031 (owner, 2026-12-15): a card's chips never cover each other: from the top down, each below the one it would cover, its
    // wedge still pointing at its own height as far as the chip reaches; another card's chips are placed by themselves
    @Test fun aCardsChipsStackFromTheTopDown() {
        val card = TableBounds(100f, 100f, 28f, 40f)
        val places = placeChangeChips(listOf(ask(card, 132f), ask(card, 120f), ask(card, 135f, wedge = false),
            ask(card, 125f, group = "d")), area)
        assertEquals(111.5f, places[1].bounds.y)
        assertEquals(places[1].bounds.bottom + 1f, places[0].bounds.y)
        assertEquals(132f, places[0].tip!!.y)
        assertEquals(places[0].bounds.bottom + 1f, places[2].bounds.y)
        assertEquals(116.5f, places[3].bounds.y)
        // At the table's bottom the group moves up together
        val low = TableBounds(100f, 860f, 28f, 28f)
        val bottom = placeChangeChips(listOf(ask(low, 870f), ask(low, 875f)), area)
        assertEquals(area.bottom, bottom[1].bounds.bottom)
        assertEquals(bottom[0].bounds.bottom + 1f, bottom[1].bounds.y)
    }

    private val width = { text: String -> text.length * 4f }
    private val sentinel = TableItem("card/c", TableBounds(100f, 100f, 28f, 40f), "C", "", kind = TableItemKind.CARD, cardId = "c",
        counterBubbles = listOf(ShownCounter(CounterKind.Named("charge"), "charge", 2)))

    // HIS-284, HIS-285, HIS-031 (owner, 2026-12-15): what each change's chip asks for: a state word beside the card at its middle, a
    // counter's at its bubble's height, P/T's at its corner's without a wedge, a last counter removed where its bubble was
    @Test fun aCardsChipsPointAtWhatChanged() {
        val items = mapOf(sentinel.id to sentinel)
        val appearance = CardAppearance()
        fun asked(change: TableChange) = assertNotNull(tableChangeChipAsk(change, appearance, items::get, 30f, 17f, width))
        assertEquals(ChangeChipAsk("card/c", sentinel.bounds, 120f, 30f, 17f, ChangeChipSide.Right),
            asked(TableChange(TableChangeKey("c", TableChangeKind.TEXT_MARK), text = "Monstrous")))
        val scale = appearance.text(CardTextScalePart.VALUES)
        val corner = maxOf(10f, 7f * scale + 3f)
        val bubble = assertNotNull(tableChangeBubble(sentinel, "charge", scale, width))
        assertEquals(100f + bubble.center.y,
            asked(TableChange(TableChangeKey("c", TableChangeKind.COUNTER, name = "charge"), listOf(BigInteger("1")))).y)
        val pt = asked(TableChange(TableChangeKey("c", TableChangeKind.CORNER), listOf(BigInteger("1"), BigInteger("1"))))
        assertEquals(100f + 40f - corner / 2, pt.y)
        assertEquals(false, pt.wedge)
        val gone = TableChange(TableChangeKey("c", TableChangeKind.COUNTER, name = "oil"), listOf(BigInteger("-1")),
            bubblesBefore = listOf("charge" to 2, "oil" to 1))
        val was = CounterBubbles.slots(listOf(ShownCounter(null, "charge", 2), ShownCounter(null, "oil", 1)), scale, 40f - corner, width)[1]
        assertEquals(100f + was.center.y, asked(gone).y)
        assertNull(tableChangeChipAsk(gone.copy(bubblesBefore = null), appearance, items::get, 30f, 17f, width))
        // A tapped card's counter: at the height its turned bubble shows (turned a quarter clockwise about the card's middle)
        val tapped = sentinel.copy(bounds = TableBounds(100f, 100f, 40f, 28f), tapped = true)
        val turned = assertNotNull(tableChangeChipAsk(TableChange(TableChangeKey("c", TableChangeKind.COUNTER, name = "charge"),
            listOf(BigInteger("1"))), appearance, mapOf(tapped.id to tapped)::get, 30f, 17f, width))
        assertEquals(114f + (bubble.center.x - 14f), turned.y, .01f)
    }

    // HIS-285, HIS-286 (owner, 2026-12-15): a player's chip asks for the left of the state chip that says it; a life tag stands on
    // the life square's top right corner as before
    @Test fun aPlayersChipsAskForTheLeftOfTheirStateChip() {
        val items = mapOf(life.id to life)
        val appearance = CardAppearance()
        val poison = assertNotNull(tableChangeChipAsk(TableChange(TableChangeKey("bob", TableChangeKind.PLAYER_COUNTER, name = "poison"),
            listOf(BigInteger("2"))), appearance, items::get, 30f, 17f, width))
        assertEquals(ChangeChipAsk("life/bob", TableBounds(72f, 10f, 20f, 20f), 20f, 30f, 17f, ChangeChipSide.Left), poison)
        val lifeTag = assertNotNull(tableChangeChipAsk(TableChange(TableChangeKey("bob", TableChangeKind.LIFE), listOf(BigInteger("-3"))),
            appearance, items::get, 30f, 17f, width))
        assertEquals(ChangeChipSide.At(25f, -8.5f), lifeTag.side)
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
