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
 * TBL-118, TBL-212, TBL-252 (review and owner, 2026-12-24): what a hand card says as it shakes when it was tapped before Automatum had worked
 * out what can be done with it (only its chips know then), and what a greyed chip above it says: what stops it where that is certain.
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

    // TBL-212, TBL-252, CR 305.2 (owner, 2026-12-24): a second land this turn
    @Test fun aSecondLandSaysALandWasPlayed() {
        val scene = EngineScene()
        val (first, second) = scene.put(ALICE, Zone.Hand, EngineScene.LAND, EngineScene.LAND)
        scene.perform(Input.PlayLand(PlayerId(ALICE), first))
        assertEquals("You've already played a land this turn.", said(scene, second))
    }

    // TBL-252, TBL-128, TBL-212, CR 116.2a (owner, 2026-12-31): a land in her graveyard she may play, with nothing else to do, that can't enter
    @Test fun aLandThatCantEnterSaysSo() {
        val scene = EngineScene()
        val (buried) = scene.put(ALICE, Zone.Graveyard, EngineScene.LAND)
        scene.put(ALICE, Zone.Battlefield, DIGGER)
        scene.put(BOB, Zone.Battlefield, TURNKEY)
        assertEquals(emptyList(), reported { assertEquals("It can't enter the battlefield.", said(scene, buried)) })
    }

    // ZON-129, TBL-252, CR 116.2a (owner, 2026-12-31): the Library menu's row for the top card, a land that can't enter: its Play greyed, with the reason;
    // without such an effect it can be played
    @Test fun aTopLandThatCantEnterIsGreyedInTheLibraryMenu() {
        for (caged in listOf(false, true)) {
            val scene = EngineScene()
            val (top) = scene.put(ALICE, Zone.Library, GROVE)
            scene.put(ALICE, Zone.Battlefield, SEER)
            if (caged) scene.put(BOB, Zone.Battlefield, CAGE)
            val play = scene.board(ALICE)
            val toolkit = toolkit { play }
            AutomatumBoards.cardPlays(play, ALICE)
            val library = play.board.containers.single { it.zone == org.asyncttwiz.protocol.PlayZone.LIBRARY && top.card.value in it.cards }.id
            val row = libraryTopRows(toolkit, play, library, EngineScene.NAMES, enabled = true).single().control
            assertEquals(Triple("Play · Ash Grove", !caged, "It can't enter the battlefield.".takeIf { caged }), Triple(row.name, row.enabled, row.refused))
        }
    }

    // TBL-212, CR 117.1a: an instant while Bob holds priority in his turn
    @Test fun aCardWhileTheOtherPlayerHoldsPrioritySaysSo() {
        val scene = EngineScene(active = BOB)
        val (spark) = scene.put(ALICE, Zone.Hand, SPARK)
        assertEquals("Bob holds priority now.", said(scene, spark))
    }

    // TBL-212, TBL-252, CR 601.2c, 601.2g (owner, 2026-12-24): a spell nothing pays for says so, one with nothing to target too; one missing only one
    // of its two targets says no more than that it can't be cast
    @Test fun aSpellSaysWhatStopsItWhereThatIsCertain() {
        val scene = EngineScene()
        val (costly, jolt, duo) = scene.put(ALICE, Zone.Hand, COSTLY, JOLT, DUO)
        scene.put(BOB, Zone.Battlefield, RELIC)
        assertEquals(emptyList(), reported {
            assertEquals("Not enough mana.", said(scene, costly))
            assertEquals("Nothing it can target now.", said(scene, jolt))
            assertEquals("Ember Duo can't be cast now.", said(scene, duo))
        })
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

    // TBL-212, TBL-252, ZON-112: a greyed chip: a land's play already made this turn, an ability and a spell without their mana
    @Test fun aGreyedChipSaysWhy() {
        val scene = EngineScene()
        val (first, flats, costly) = scene.put(ALICE, Zone.Hand, EngineScene.LAND, FLATS, COSTLY)
        scene.perform(Input.PlayLand(PlayerId(ALICE), first))
        val play = scene.board(ALICE)
        fun reasons(card: ObjectId.Card): List<String> = assertNotNull(HandChips.of(play, ALICE, card.card.value)).chips.map { chip ->
            assertEquals(false, chip.affordable, "${chip.name} is greyed")
            chipReason(chip.refused, play, card.card.value, EngineScene.NAMES)
        }
        assertEquals(emptyList(), reported {
            assertEquals(listOf("You've already played a land this turn.", "Not enough mana."), reasons(flats))
            assertEquals(listOf("Not enough mana."), reasons(costly))
        })
    }

    private companion object {
        val MUSING = EngineScene.Card("Ember Musing", "{0}", "Sorcery", "Draw two cards.")
        val SPARK = EngineScene.Card("Ember Spark", "{0}", "Instant", "You gain 1 life.")
        val COSTLY = EngineScene.Card("Ember Costly", "{6}{R}", "Sorcery", "Draw two cards.")
        val JOLT = EngineScene.Card("Ember Jolt", "{0}", "Instant", "Destroy target creature.")
        val DUO = EngineScene.Card("Ember Duo", "{0}", "Sorcery", "Destroy target creature and target artifact.")
        val RELIC = EngineScene.Card("Ember Relic", "{2}", "Artifact", "")
        val GROVE = EngineScene.Card("Ash Grove", null, "Land Creature — Forest Dryad", "", "1", "1")
        val SEER = EngineScene.Card("Ember Seer", "{2}", "Enchantment",
            "You may look at the top card of your library any time.\nYou may play lands from the top of your library.")
        val CAGE = EngineScene.Card("Ember Cage", "{1}", "Artifact", "Creature cards in graveyards and libraries can't enter the battlefield.")
        val DIGGER = EngineScene.Card("Ember Digger", "{2}", "Enchantment", "You may play lands from your graveyard.")
        val TURNKEY = EngineScene.Card("Ember Turnkey", "{2}", "Artifact", "Permanent cards in graveyards can't enter the battlefield.")
        val FLATS = EngineScene.Card("Ash Flats", null, "Land", "{T}: Add {R}.\nCycling {2}")
    }
}
