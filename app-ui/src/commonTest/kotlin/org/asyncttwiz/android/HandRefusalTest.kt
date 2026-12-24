package org.asyncttwiz.android

import arcanum.api.Zone
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.asyncttwiz.android.EngineScene.Companion.BOB
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * TBL-118, TBL-212 (review 2026-12-24): what a hand card says as it shakes when it was tapped before Automatum had worked out what can be
 * done with it (only its chips know then), and what a greyed chip above it says: the rule in the way, not always the cost.
 */
class HandRefusalTest {
    /** Alice's table showing [scene] as it is now, the plays of its cards not worked out yet. */
    private fun toolkit(scene: () -> TableBoard): TableToolkitController =
        TableToolkitController(ALICE, scene, { true }, { _, _ -> true }).also { it.playerNames = EngineScene.NAMES }

    /** What [card] says as it shakes, tapped on [scene]'s table by Alice. */
    private fun said(scene: EngineScene, card: ObjectId.Card): String? {
        val play = scene.board(ALICE)
        assertNull(AutomatumBoards.cachedCardPlays(play, ALICE), "what can be done with her cards isn't known yet")
        val toolkit = toolkit { play }
        toolkit.hand.tap(card.card.value)
        assertNull(toolkit.hand.raised, "it goes back down")
        assertEquals(card.card.value, toolkit.shaking?.id)
        return toolkit.shaking?.reason
    }

    private fun reported(block: () -> Unit): List<Fault> {
        val faults = mutableListOf<Fault>()
        val sink = Faults.sink
        Faults.sink = { faults += it }
        try { block() } finally { Faults.sink = sink }
        return faults
    }

    // TBL-212, CR 307.1: a free sorcery with a spell on the Stack
    @Test fun aSorceryWithASpellOnTheStackSaysItsTiming() {
        val scene = EngineScene()
        val (musing, spark) = scene.put(ALICE, Zone.Hand, MUSING, SPARK)
        scene.cast(ALICE, spark)
        assertEquals(emptyList(), reported { assertEquals("Only in your main phase while the Stack is empty.", said(scene, musing)) })
    }

    // TBL-212, CR 305.2: a second land this turn costs nothing to play
    @Test fun aSecondLandSaysItsPlayIsUsed() {
        val scene = EngineScene()
        val (first, second) = scene.put(ALICE, Zone.Hand, EngineScene.LAND, EngineScene.LAND)
        scene.perform(Input.PlayLand(PlayerId(ALICE), first))
        assertEquals("Already used as often as allowed this turn.", said(scene, second))
    }

    // TBL-212, CR 117.1a: an instant while Bob holds priority in his turn
    @Test fun aCardWhileTheOtherPlayerHoldsPrioritySaysSo() {
        val scene = EngineScene(active = BOB)
        val (spark) = scene.put(ALICE, Zone.Hand, SPARK)
        assertEquals("Bob holds priority now.", said(scene, spark))
    }

    // TBL-212, CR 601.2c, 601.2g: a spell nothing pays for says so; one without a legal target can't be blamed on its cost
    @Test fun onlyASpellThatCantBePaidBlamesItsCost() {
        val scene = EngineScene()
        val (costly, jolt) = scene.put(ALICE, Zone.Hand, COSTLY, JOLT)
        scene.state
        assertEquals(CANT_PAY, said(scene, costly))
        assertEquals("Ember Jolt can't be cast now.", said(scene, jolt))
    }

    // TBL-212, CR 307.1: a sorcery raised while it could be cast, tapped again once a spell went on the Stack
    @Test fun aRaisedCardGreyedByANewBoardSaysWhy() {
        val scene = EngineScene()
        val (musing, spark) = scene.put(ALICE, Zone.Hand, MUSING, SPARK)
        var play = scene.board(ALICE)
        val toolkit = toolkit { play }
        toolkit.hand.tap(musing.card.value)
        assertEquals(musing.card.value, toolkit.hand.raised)
        scene.cast(ALICE, spark)
        play = scene.board(ALICE)
        toolkit.hand.follow()
        toolkit.hand.tap(musing.card.value)
        assertEquals("Only in your main phase while the Stack is empty.", toolkit.shaking?.reason)
        assertEquals(musing.card.value, toolkit.hand.raised, "it stays raised")
    }

    // TBL-212, ZON-112: a held greyed chip: a land's play already made this turn, an ability without its mana; a spell's still says the mana
    @Test fun aGreyedChipSaysWhy() {
        val scene = EngineScene()
        val (first, flats, costly) = scene.put(ALICE, Zone.Hand, EngineScene.LAND, FLATS, COSTLY)
        scene.perform(Input.PlayLand(PlayerId(ALICE), first))
        val play = scene.board(ALICE)
        fun reasons(card: ObjectId.Card, name: String): List<String> = assertNotNull(HandChips.of(play, ALICE, card.card.value)).chips.map { chip ->
            assertEquals(false, chip.affordable, "${chip.name} is greyed")
            chipReason(chip, name, EngineScene.NAMES, card.card.value)
        }
        assertEquals(emptyList(), reported {
            assertEquals(listOf("Already used as often as allowed this turn.", "Not enough mana."), reasons(flats, "Ash Flats"))
            assertEquals(listOf("Your mana can't pay this now."), reasons(costly, "Ember Costly"))
        })
    }

    private companion object {
        val MUSING = EngineScene.Card("Ember Musing", "{0}", "Sorcery", "Draw two cards.")
        val SPARK = EngineScene.Card("Ember Spark", "{0}", "Instant", "You gain 1 life.")
        val COSTLY = EngineScene.Card("Ember Costly", "{6}{R}", "Sorcery", "Draw two cards.")
        val JOLT = EngineScene.Card("Ember Jolt", "{0}", "Instant", "Destroy target creature.")
        val FLATS = EngineScene.Card("Ash Flats", null, "Land", "{T}: Add {R}.\nCycling {2}")
    }
}
