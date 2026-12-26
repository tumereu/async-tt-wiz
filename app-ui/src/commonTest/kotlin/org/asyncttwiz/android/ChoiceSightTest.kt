package org.asyncttwiz.android

import arcanum.api.Zone
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.android.EngineScene.Card
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.asyncttwiz.android.EngineScene.Companion.BOB
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * HIS-062, CR 402.3 (push review 2026-12-24): a question shows its player the cards it offers or is about that they may see, never a card
 * of another player's hand that only comes with it (the card an opponent drew, which set off the trigger asking).
 */
class ChoiceSightTest {
    private val dreams = Card("Ember Dreams", type = "Enchantment", text = "Whenever an opponent draws a card, that player loses 1 life.")
    private val listener = Card("Ember Listener", type = "Enchantment", text = "Whenever an opponent draws a card, you may gain 1 life.")
    private val secrets = arrayOf(Card("Hidden Ember"), Card("Hidden Cub"), Card("Hidden Fox"))

    // STK-183, HIS-062, CR 402.3, 603.3b: Bob draws two cards past Alice's two enchantments that see him draw: she orders the four triggers, and
    // no row says which card Bob drew; what the triggers come from still shows
    @Test fun theOrderOfTriggersNeverShowsTheCardsAnOpponentDrew() {
        val scene = EngineScene(active = BOB)
        val enchantments = scene.put(ALICE, Zone.Battlefield, dreams, listener)
        val (learning) = scene.put(BOB, Zone.Hand, Card("Ember Learning", type = "Sorcery", text = "Draw two cards."))
        scene.put(BOB, Zone.Library, *secrets)
        scene.cast(BOB, learning)
        scene.resolve()
        val order = assertIs<Decision.OrderTriggers>(scene.state.pending?.decision)
        assertEquals(PlayerId(ALICE), order.player)
        val drawn = scene.state.player(PlayerId(BOB)).hand
        assertEquals(drawn.toSet(), triggerAbouts(order.triggers).values.flatMap { it.objects }.toSet(), "one ability's triggers differ by the card Bob drew")
        val flows = scene.flows(ALICE)
        for (card in drawn) assertFalse(flows.shown(card), "$card of Bob's hand is hidden from Alice")
        assertEquals(emptyMap(), triggerAbouts(order.triggers) { drawnBeside(flows, it) }, "no row says what it is about")
        for (enchantment in enchantments) assertTrue(flows.shown(enchantment), "$enchantment itself shows")
        // To Bob, whose cards they are, they show as before
        for (card in drawn) assertTrue(scene.flows(BOB).shown(card))
    }

    // STK-030, HIS-062: the same for a "you may" such a trigger asks: its "About:" shows the spell Bob drew with, which everyone saw, and leaves the
    // card out rather than drawing a card back
    @Test fun aYouMayAskedWhenAnOpponentDrawsShowsNoCard() {
        val scene = EngineScene(active = BOB)
        scene.put(ALICE, Zone.Battlefield, listener)
        val (learning) = scene.put(BOB, Zone.Hand, Card("Ember Hint", type = "Sorcery", text = "Draw a card."))
        scene.put(BOB, Zone.Library, *secrets)
        scene.cast(BOB, learning)
        scene.resolve()
        assertIs<Decision.May>(scene.state.pending?.decision)
        val flows = scene.flows(ALICE)
        val flow = assertNotNull(flows.view)
        assertFalse(flows.shown(scene.state.player(PlayerId(BOB)).hand.single()))
        assertEquals(listOf<ObjectId>(learning.next()), aboutObjects(flows, flow, assertNotNull(flow.decision)), "the spell as it was on the Stack")
    }

    // STK-030: one's own card drawn is one the player sees, so the same question about it still shows it, with the spell that drew it
    @Test fun aYouMayAskedWhenYouDrawShowsYourCard() {
        val scene = EngineScene(active = ALICE)
        scene.put(ALICE, Zone.Battlefield, Card("Ember Keeper", type = "Enchantment", text = "Whenever you draw a card, you may gain 1 life."))
        val (learning) = scene.put(ALICE, Zone.Hand, Card("Ember Hint", type = "Sorcery", text = "Draw a card."))
        scene.put(ALICE, Zone.Library, *secrets)
        scene.cast(ALICE, learning)
        scene.resolve()
        assertIs<Decision.May>(scene.state.pending?.decision)
        val flows = scene.flows(ALICE)
        val flow = assertNotNull(flows.view)
        assertEquals(scene.state.player(PlayerId(ALICE)).hand + learning.next(), aboutObjects(flows, flow, assertNotNull(flow.decision)))
    }

    // STK-030, STK-224 (CR 701.20e): the cards of a hand looked at are offered or lie beside those offered: the one choosing sees them all
    @Test fun aChoiceFromAHandLookedAtShowsThatHand() {
        val scene = EngineScene(active = ALICE)
        val (gaze) = scene.put(ALICE, Zone.Hand, Card("Ember Gaze", type = "Sorcery",
            text = "Look at target player's hand. You may choose a nonland card from it. That player discards that card."))
        val hand = scene.put(BOB, Zone.Hand, Card("Hidden Ember"), EngineScene.LAND)
        scene.cast(ALICE, gaze)
        if (scene.state.pending?.decision is Decision.Targets) scene.answer(Answer.Targets(listOf(TargetRef.Player(PlayerId(BOB)))))
        scene.resolve()
        assertEquals(listOf(hand.first()), assertIs<Decision.ChooseObjects>(scene.state.pending?.decision).options)
        val flows = scene.flows(ALICE)
        for (card in hand) assertTrue(flows.shown(card), "$card")
        for (card in scene.state.player(PlayerId(BOB)).library) assertFalse(flows.shown(card), "nothing else of Bob's")
    }

    // STK-030 (CR 701.20e): "Look at the top card of your library. If it's a creature card, you may …": the question shows the card looked at
    @Test fun aYouMayAboutACardLookedAtShowsIt() {
        val scene = EngineScene(active = ALICE)
        val (glance) = scene.put(ALICE, Zone.Hand, Card("Ember Glance", type = "Sorcery",
            text = "Look at the top card of your library. If it's a creature card, you may reveal it and put it into your hand."))
        val library = scene.put(ALICE, Zone.Library, *secrets)
        scene.cast(ALICE, glance)
        scene.resolve()
        assertIs<Decision.May>(scene.state.pending?.decision)
        val flows = scene.flows(ALICE)
        val flow = assertNotNull(flows.view)
        assertTrue(flows.shown(library.first()))
        assertFalse(flows.shown(library[1]), "the card under it stays hidden")
        assertEquals(listOf<ObjectId>(library.first()), aboutObjects(flows, flow, assertNotNull(flow.decision)))
    }
}
