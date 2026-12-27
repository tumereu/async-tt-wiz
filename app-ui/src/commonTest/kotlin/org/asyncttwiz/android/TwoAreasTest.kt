package org.asyncttwiz.android

import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** STK-043, STK-054, STK-231: what a tap and a drop do to the cards of a choice between two places, and of an order (one place). */
class TwoAreasTest {
    private fun TwoAreas.order(vararg keys: String): List<String> { keys.forEach { tap(it, single = true) }; return first }

    // STK-054 (independent review, 2026-12-24: a tap sent the card to the end, so one tap made it the last): "tap them in order: 1 goes on
    // top": the first card tapped is 1, the next 2; those not tapped yet follow as they were
    @Test fun tapsPutTheCardsInOrderFromOne() {
        val state = TwoAreas(listOf("A", "B", "C"))
        assertEquals(listOf("C", "A", "B"), state.order("C"))
        assertEquals(listOf("C", "B", "A"), state.order("B"))
        assertEquals(listOf("C", "B", "A"), state.order("A"), "all three tapped in the order wanted")
    }

    // STK-054: a card tapped by mistake goes back among those not tapped with another tap, the next tap taking its number
    @Test fun aSecondTapTakesACardOutOfTheOrder() {
        val state = TwoAreas(listOf("A", "B", "C", "D"))
        state.order("D", "B")
        assertEquals(listOf("B", "D", "A", "C"), state.order("D"), "B is 1 now")
        assertEquals(listOf("B", "C", "D", "A"), state.order("C"), "C is 2")
    }

    // STK-054: a card dropped among those in order, or right after them, is in order too: the next tap goes after it
    @Test fun aDroppedCardCountsInTheOrder() {
        val state = TwoAreas(listOf("A", "B", "C", "D"))
        state.place("D", toSecond = false, index = 0)
        assertEquals(listOf("D", "A", "B", "C"), state.first)
        assertEquals(listOf("D", "C", "A", "B"), state.order("C"))
        // Dragged out of the order again, to the end
        state.place("D", toSecond = false, index = 3)
        assertEquals(listOf("C", "A", "B", "D"), state.first)
        assertEquals(listOf("C", "B", "A", "D"), state.order("B"))
    }

    // STK-176, STK-054: hidden with the eye and shown again, the order goes on where it was
    @Test fun theOrderGoesOnAfterTheEye() {
        val state = TwoAreas(listOf("A", "B", "C")).also { it.order("C") }
        val saved = with(TwoAreas.Saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(state) }!!
        assertEquals(listOf("C", "B", "A"), TwoAreas.Saver.restore(saved)!!.order("B"))
    }

    // STK-231 (independent review, 2026-12-24: the first card stayed, OK then greyed with two of one): with exactly one card asked for
    // ("discard a card"), a tap on another takes it instead, the first going back
    @Test fun withOneAskedForATapOnAnotherSwapsThem() {
        val state = TwoAreas(listOf("A", "B", "C"))
        state.tap("A", one = true)
        assertEquals(listOf("A"), state.second)
        state.tap("C", one = true)
        assertEquals(listOf("C"), state.second)
        assertEquals(listOf("B", "A"), state.first)
        state.tap("C", one = true)
        assertEquals(emptyList(), state.second, "a tap on it takes it back")
    }

    // STK-043: with more asked for, taps add
    @Test fun withMoreAskedForTapsAdd() {
        val state = TwoAreas(listOf("A", "B", "C"))
        state.tap("A"); state.tap("C")
        assertEquals(listOf("A", "C"), state.second)
    }

    // STK-054, CR 401.4, 608.2g, 707.10d (independent review, 2026-12-24: an order on the bottom said "1 goes on top" of an area "Top"): the
    // order says where the first of its cards goes, and its area where they lie
    @Test fun anOrderSaysWhereItsFirstCardGoes() {
        fun shape(text: String) = (1..3).map { ObjectId.Card(CardId("c$it"), 0) }.let {
            ObjectsShape.of(Decision.ChooseObjects(DecisionId("o"), PlayerId("a"), null, it, 3, 3, text), desktop = false) }
        fun words(one: String) = "Drag the cards into order, or tap them in order: 1 $one."
        shape("Order on the bottom, first on top").let { assertEquals("Bottom" to words("is nearest the top"), it.first to it.instruction) }
        for (text in listOf("Order, first on top", "Order on top, first on top"))
            shape(text).let { assertEquals("Top" to words("goes on top"), it.first to it.instruction) }
    }

    // STK-054, CR 608.2g, 707.10d (owner, 2026-12-24): spells cast and copies made one after another keep 1 as the first of them; the title
    // says what is put in order and the hint what comes of being first
    @Test fun anOrderOfCastsOrCopiesSaysWhatResolvesLast() {
        fun shape(text: String) = (1..3).map { ObjectId.Card(CardId("c$it"), 0) }.let {
            ObjectsShape.of(Decision.ChooseObjects(DecisionId("o"), PlayerId("a"), null, it, 3, 3, text), desktop = false) }
        val casts = shape("Order to cast, first cast first")
        assertEquals("Order to cast", casts.title)
        assertEquals("Drag them by their handles into order, then OK: 1 is cast first, so it resolves last.", casts.instruction)
        assertTrue(casts.rows, "a list as triggers are ordered in (owner, 2026-12-25)")
        val copies = shape("Order the copies: the first one chosen goes on the Stack first")
        assertEquals("Order the copies", copies.title)
        assertEquals("Drag them by their handles into order, then OK: 1 goes on the Stack first, so it resolves last.", copies.instruction)
        assertTrue(copies.rows)
        // CR 702.47b: the effects of the cards spliced onto a spell
        val spliced = shape(Decision.ChooseObjects.ORDER_SPLICED)
        assertEquals("Order the spliced cards", spliced.title)
        assertEquals("Drag them by their handles into order, then OK: 1 happens first.", spliced.instruction)
        assertTrue(spliced.rows)
        shape("Order, first on top").let { assertEquals("Order" to false, it.title to it.rows, "cards put back") }
    }

    // STK-289, STK-054, CR 404.3 (owner, 2026-12-27): the cards going to your graveyard at the same time are ordered as cards put into a library are: one area;
    // asked by no one card (creatures dying together) it is named "Graveyard", never a fault
    @Test fun anOrderOfAGraveyardIsAsALibrarys() {
        val cards = (1..3).map { ObjectId.Card(CardId("c$it"), 0) }
        val asked = Decision.ChooseObjects(DecisionId("o"), PlayerId("a"), null, cards, 3, 3, Decision.ChooseObjects.ORDER_INTO_GRAVEYARD)
        val shape = ObjectsShape.of(asked, desktop = false)
        assertEquals("Order graveyard", shape.title)
        assertEquals("Graveyard" to "Drag the cards into order, or tap them in order: 1 goes on top.", shape.first to shape.instruction)
        assertEquals(ObjectsShape.Shape.Order to false, shape.shape to shape.rows)
        assertEquals("Graveyard", sourcelessName(asked))
    }

    // STK-289, STK-290, STK-054 (owner, 2026-12-27): where the game asks for the order of graveyards, surveil's Graveyard and a discard's Discard are ordered
    // in the panel, and its hint says so; in any other game, or with one card to discard, nothing changes
    @Test fun theAreaThatGoesToTheGraveyardIsOrderedInItsPanel() {
        fun shape(text: String, min: Int, max: Int, arranges: Boolean) = (1..3).map { ObjectId.Card(CardId("c$it"), 0) }.let {
            ObjectsShape.of(Decision.ChooseObjects(DecisionId("o"), PlayerId("a"), null, it, min, max, text), desktop = false, arranges = arranges) }
        val surveil = shape("Put into your graveyard", 0, 3, true)
        assertTrue(surveil.orderFirst && surveil.orderSecond)
        assertEquals("Tap a card to move it between Top and Graveyard; drag to order them (1 on top).", surveil.instruction)
        val discard = shape("Discard", 2, 2, true)
        assertEquals(false to true, discard.orderFirst to discard.orderSecond)
        assertEquals("Tap the cards to discard (exactly 2); drag to order them (1 on top of your graveyard).", discard.instruction)
        assertEquals("Tap the cards to discard (exactly 1).", shape("Discard", 1, 1, true).instruction)
        for ((text, count) in listOf("Put into your graveyard" to 0, "Discard" to 2)) shape(text, count, 3, false).let {
            assertEquals(false, it.orderSecond, text)
            assertTrue("your graveyard" !in it.instruction && "order them" !in it.instruction, it.instruction)
        }
    }

    // STK-292, CR 401.4 (owner, 2026-12-25): the cards a search of a library and a graveyard found go on top of the library in the order of the same
    // list, its top row the top of the library
    @Test fun anOrderOfFoundCardsIsAListFromTheTopOfTheLibrary() {
        val cards = (1..5).map { ObjectId.Card(CardId("c$it"), 0) }
        val shape = ObjectsShape.of(Decision.ChooseObjects(DecisionId("o"), PlayerId("a"), null, cards, 5, 5,
            Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY), desktop = false)
        assertEquals("Order library", shape.title)
        assertEquals("Drag them by their handles into order, then OK: 1 is on top of your library.", shape.instruction)
        assertTrue(shape.rows)
    }
}
