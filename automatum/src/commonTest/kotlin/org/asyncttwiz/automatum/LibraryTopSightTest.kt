package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.PlayZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ZON-143 (problem report 22C24A, CR 401.5): a library's top card a player may look at is on their board as that library's
 * seen top card, the next one once it changes; the other player's board doesn't have it.
 */
class LibraryTopSightTest {
    init {
        Cards.invent("Sight Strider", "{2}{G}", "Creature — Bird",
            "You may look at the top card of your library any time.\nYou may play lands and cast Bird spells from the top of your library.",
            pt = "3/2")
        Cards.invent("Sight Herald", "{1}{R}", "Creature — Human", "Play with the top card of your library revealed.", pt = "2/2")
    }

    private fun EngineTable.seenTop(viewer: String, owner: String, state: arcanum.engine.state.GameState = state()): String? =
        board(state, viewer).containers.single { it.zone == PlayZone.LIBRARY && it.accountId == owner && !it.temp }.seenTop

    // ZON-143, CR 401.5: with the Strider out, Alice's board shows her top card (an instant she can't cast from there: looking
    // is its own permission) and, once that card is gone, the next one; Bob's board never shows it
    @Test fun aLookAtPermissionShowsTheTopCardToItsPlayerOnly() {
        val table = EngineTable()
        table.put(table.alice, Zone.Battlefield, "Sight Strider")
        val (spark) = table.put(table.alice, Zone.Library, "Storm Spark", "Forest")
        assertEquals(spark, table.seenTop(table.alice, table.alice))
        assertNull(table.seenTop(table.bob, table.alice), "hidden from Bob")
        assertNull(table.seenTop(table.alice, table.bob), "Bob's library has no such permission")
        // The Spark drawn: the Forest is the top card now, and shown
        val after = EngineTable()
        after.put(after.alice, Zone.Battlefield, "Sight Strider")
        after.put(after.alice, Zone.Hand, "Storm Spark")
        val (next) = after.put(after.alice, Zone.Library, "Forest")
        assertEquals(next, after.seenTop(after.alice, after.alice))
    }

    // ZON-143, ZON-012: without a permission no library shows its top card
    @Test fun noPermissionNoTopCard() {
        val table = EngineTable()
        table.put(table.alice, Zone.Library, "Storm Spark", "Forest")
        table.put(table.bob, Zone.Library, "Forest")
        for (viewer in listOf(table.alice, table.bob)) for (owner in listOf(table.alice, table.bob))
            assertNull(table.seenTop(viewer, owner), "$owner's library for $viewer")
    }

    // ZON-143, CR 401.5: a top card played revealed shows on both players' boards
    @Test fun aRevealedTopCardShowsToBoth() {
        val table = EngineTable()
        table.put(table.alice, Zone.Battlefield, "Sight Herald")
        val (spark) = table.put(table.alice, Zone.Library, "Storm Spark", "Forest")
        assertEquals(spark, table.seenTop(table.alice, table.alice))
        assertEquals(spark, table.seenTop(table.bob, table.alice))
    }

    // ZON-143 (problem report 22C24A): the app log's line says what each board shows of the top cards and which abilities let
    // someone look
    @Test fun theLogLineSaysWhatIsShownAndWhy() {
        val table = EngineTable()
        table.put(table.alice, Zone.Battlefield, "Sight Strider")
        val (spark) = table.put(table.alice, Zone.Library, "Storm Spark")
        table.put(table.bob, Zone.Library, "Forest")
        val state = table.state()
        val view = Engine.view(state)
        val forAlice = LibraryTopSight.describe(state, view, Host.visible(state, PlayerId(table.alice), view), table.alice)
        assertTrue("alice's top card Storm Spark ($spark) shown face up to alice; look-at abilities: Sight Strider of alice" in forAlice, forAlice)
        assertTrue("bob's top card hidden from alice; no look-at ability in force" in forAlice, forAlice)
        val forBob = LibraryTopSight.describe(state, view, Host.visible(state, PlayerId(table.bob), view), table.bob)
        assertTrue("alice's top card hidden from bob; look-at abilities: Sight Strider of alice" in forBob, forBob)
    }
}
