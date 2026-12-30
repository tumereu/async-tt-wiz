@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.TurnStep
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.GameState
import arcanum.engine.state.GameStatus
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PlayerStatus
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import org.asyncttwiz.android.EngineChanges.CardFacts
import org.asyncttwiz.android.EngineChanges.ChipFacts
import org.asyncttwiz.appui.bigIntegerOf
import org.asyncttwiz.automatum.ComputedCard
import org.asyncttwiz.automatum.ShownCounter
import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.PlayCard
import org.asyncttwiz.protocol.PlayContainer
import org.asyncttwiz.protocol.PlayPlayer
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.TypedCounter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * HIS-284, HIS-285, HIS-286 (owner, 2026-12-14; prod report 6Z2TFD: a Room cast as a door showed no unlock): the change chips between two
 * boards: a card's state word in words, a player become the monarch or taken the initiative, day or night begun, and a counter's
 * delta tag on a card's bubble or corner and on a player's counter chip.
 */
class ChangeChipsTest {
    private val room = "alice.1"
    private fun board(vararg cards: String, poison: Int = 0) = BoardState(
        players = listOf(PlayPlayer("alice"), PlayPlayer("bob", typedCounters = if (poison == 0) emptyList()
            else listOf(TypedCounter("poison", poison, 1)))),
        cards = cards.map { PlayCard(it, "d", "alice", "bf-alice", "f", covered = false) },
        containers = listOf(PlayContainer("bf-alice", PlayZone.BATTLEFIELD, "alice", cards.toList())),
        turn = org.asyncttwiz.protocol.TurnState("alice"))
    private fun card(vararg states: String, counters: Map<String, Int> = emptyMap(), primary: String? = null) =
        CardFacts(states.toList(), counters, primary)
    private fun one(n: Int) = listOf(bigIntegerOf(n.toLong()))

    // HIS-284: a Room cast as a door enters with it unlocked ("Left unlocked", TBL-190): its chip says "Unlocked", in its controller's
    // colour; the second door unlocked later says it again
    @Test fun aRoomEnteringWithADoorUnlockedAndADoorUnlockedLaterSayUnlocked() {
        val entered = EngineChanges.chips(board(), board(room), ChipFacts(), ChipFacts(mapOf(room to card("Left unlocked"))))
        assertEquals(listOf(TableChange(TableChangeKey(room, TableChangeKind.TEXT_MARK), owner = "alice", text = "Unlocked")), entered)
        val second = EngineChanges.chips(board(room), board(room), ChipFacts(mapOf(room to card("Left unlocked"))),
            ChipFacts(mapOf(room to card("Unlocked"))))
        assertEquals(listOf("Unlocked"), second.map { it.text })
        assertEquals("Unlocked", ActiveTableChange(second.single(), 0, 1).tag)
    }

    // HIS-284, TBL-190: a new state word shows in its own words ("Level 3" after "Level 2", "Saddled"); a word gone shows nothing
    @Test fun aNewStateWordShowsAndAGoneOneDoesNot() {
        val leveled = EngineChanges.chips(board(room), board(room), ChipFacts(mapOf(room to card("Level 2"))),
            ChipFacts(mapOf(room to card("Saddled", "Level 3"))))
        assertEquals(listOf("Saddled, Level 3"), leveled.map { it.text })
        assertEquals(emptyList(), EngineChanges.chips(board(room), board(room), ChipFacts(mapOf(room to card("Saddled"))),
            ChipFacts(mapOf(room to card()))))
    }

    // HIS-286: becoming the monarch or taking the initiative, by the player's life square; day or night begun, in the table's centre
    @Test fun theMonarchTheInitiativeAndDayOrNight() {
        val chips = EngineChanges.chips(board(), board(), ChipFacts(designations = mapOf("alice" to setOf("Monarch"))),
            ChipFacts(designations = mapOf("alice" to setOf("Monarch"), "bob" to setOf("Monarch", "Initiative")), dayNight = "Night"))
        assertEquals(listOf(
            TableChange(TableChangeKey("bob", TableChangeKind.PLAYER_STATE, name = "Monarch"), owner = "bob", text = "Monarch"),
            TableChange(TableChangeKey("bob", TableChangeKind.PLAYER_STATE, name = "Initiative"), owner = "bob", text = "Initiative"),
            TableChange(TableChangeKey("table", TableChangeKind.DAY_NIGHT), text = "It became night")), chips)
        assertEquals(listOf("It became day"), EngineChanges.chips(board(), board(), ChipFacts(dayNight = "Night"), ChipFacts(dayNight = "Day"))
            .map { it.text })
    }

    // HIS-284, HIS-286: the facts come from the engine's state: designations among the monarch and the initiative, day or
    // night, the cards' worked-out states and counters (TBL-133, TBL-135, TBL-021)
    @Test fun theFactsComeFromTheEngineState() {
        val state = GameState.of(
            players = listOf(PlayerState(PlayerId("alice"), 20, statuses = listOf(PlayerStatus.Designated(Designation.Monarch),
                PlayerStatus.Designated(Designation.CitysBlessing))),
                PlayerState(PlayerId("bob"), 20, counters = listOf(CounterEntry(CounterKind.Poison, 2, 1)),
                    statuses = listOf(PlayerStatus.Designated(Designation.Initiative)))),
            turn = TurnState(3, PlayerId("alice"), TurnStep.PrecombatMain), statuses = listOf(GameStatus.DayNight(night = false)))
        val walker = ComputedCard(room, null, null, null, null, counters = listOf(ShownCounter(CounterKind.Loyalty, "loyalty", 4),
            ShownCounter(CounterKind.Named("charge"), "charge", 1)), primary = ShownCounter(CounterKind.Loyalty, "loyalty", 4),
            states = listOf("Left unlocked"))
        assertEquals(ChipFacts(mapOf(room to card("Left unlocked", counters = mapOf("loyalty" to 4, "charge" to 1), primary = "loyalty")),
            mapOf("alice" to setOf("Monarch"), "bob" to setOf("Initiative")), "Day"), EngineChanges.facts(listOf(walker), state))
    }

    // HIS-285: a counter changed on a card already on the battlefield: a chip at its bubble, the counter its corner shows (a
    // planeswalker's loyalty) on the corner; none for a card entering with counters
    @Test fun aCardsCountersTagTheirBubbleOrTheCorner() {
        val chips = EngineChanges.chips(board(room), board(room),
            ChipFacts(mapOf(room to card(counters = mapOf("loyalty" to 4), primary = "loyalty"))),
            ChipFacts(mapOf(room to card(counters = mapOf("loyalty" to 3, "charge" to 1), primary = "loyalty"))))
        assertEquals(listOf(
            TableChange(TableChangeKey(room, TableChangeKind.CORNER), one(-1), owner = "alice"),
            TableChange(TableChangeKey(room, TableChangeKind.COUNTER, name = "charge"), one(1), owner = "alice")), chips)
        assertEquals(emptyList(), EngineChanges.chips(board(), board(room), ChipFacts(),
            ChipFacts(mapOf(room to card(counters = mapOf("lore" to 1), primary = "lore")))))
    }

    // HIS-285 (owner, 2026-12-15): a +1/+1 or -1/-1 counter changing a card's P/T shows only the P/T's own tag, none at its bubble;
    // one that leaves the P/T as it was (on a card without P/T) still shows at its bubble
    @Test fun aPowerToughnessCounterShowsOnlyThePowerToughnessTag() {
        val was = ChipFacts(mapOf(room to card(counters = mapOf("+1/+1" to 1, "-1/-1" to 2, "charge" to 1))))
        val now = ChipFacts(mapOf(room to card(counters = mapOf("+1/+1" to 2, "-1/-1" to 1, "charge" to 2))))
        assertEquals(listOf(TableChange(TableChangeKey(room, TableChangeKind.COUNTER, name = "charge"), one(1), owner = "alice")),
            EngineChanges.chips(board(room), board(room), was, now, powerToughness = setOf(room)))
        assertEquals(listOf("+1/+1", "-1/-1", "charge"), EngineChanges.chips(board(room), board(room), was, now).map { it.key.name })
    }

    // HIS-285 (owner, 2026-12-15): a card's last counter of a kind removed (oil 1 to 0) still shows its chip, where its bubble was:
    // it carries the card's bubbles before the change (without the one its corner shows)
    @Test fun aLastCounterRemovedCarriesTheBubblesBefore() {
        val chips = EngineChanges.chips(board(room), board(room),
            ChipFacts(mapOf(room to card(counters = mapOf("loyalty" to 3, "charge" to 2, "oil" to 1), primary = "loyalty"))),
            ChipFacts(mapOf(room to card(counters = mapOf("loyalty" to 3, "charge" to 1), primary = "loyalty"))))
        assertEquals(listOf(
            TableChange(TableChangeKey(room, TableChangeKind.COUNTER, name = "charge"), one(-1), owner = "alice"),
            TableChange(TableChangeKey(room, TableChangeKind.COUNTER, name = "oil"), one(-1), owner = "alice",
                bubblesBefore = listOf("charge" to 2, "oil" to 1))), chips)
    }

    // HIS-285: a player's counter changed (poison), tagged on its chip by the life square, as their life is
    @Test fun aPlayersCounterTagsItsChip() {
        assertEquals(listOf(TableChange(TableChangeKey("bob", TableChangeKind.PLAYER_COUNTER, name = "poison"), one(2), owner = "bob")),
            EngineChanges.chips(board(poison = 1), board(poison = 3), ChipFacts(), ChipFacts()))
        assertEquals(listOf(TableChange(TableChangeKey("bob", TableChangeKind.PLAYER_COUNTER, name = "poison"), one(-1), owner = "bob")),
            EngineChanges.chips(board(poison = 1), board(), ChipFacts(), ChipFacts()))
    }

    // HIS-285 (owner, 2026-12-17): a player's counter fallen to 0 carries where its chip was among their state chips before, so its
    // chip shows 0 there while the tag shows; a counter still above 0, or one whose chip wasn't shown, carries none
    @Test fun aPlayersCounterFallenToZeroCarriesWhereItsChipWas() {
        val before = mapOf("bob" to listOf("Monarch", "Poison 1"))
        assertEquals(listOf(TableChange(TableChangeKey("bob", TableChangeKind.PLAYER_COUNTER, name = "poison"), one(-1), owner = "bob",
            chipBefore = 1)), EngineChanges.chips(board(poison = 1), board(), ChipFacts(), ChipFacts(), playerChips = before))
        assertEquals(listOf(null), EngineChanges.chips(board(poison = 3), board(poison = 1), ChipFacts(), ChipFacts(),
            playerChips = mapOf("bob" to listOf("Poison 3"))).map { it.chipBefore })
        assertEquals(listOf(null), EngineChanges.chips(board(poison = 1), board(), ChipFacts(), ChipFacts(),
            playerChips = mapOf("bob" to listOf("Monarch"))).map { it.chipBefore })
    }

    // HIS-285 (owner, 2026-12-15, 2026-12-17): where a card's last counter's bubble was and a player's fallen counter's chip was cross
    // the engine boundary to the web page whole
    @Test fun whereWhatChangedWasCrossesTheBoundary() {
        val changes = listOf(
            TableChange(TableChangeKey(room, TableChangeKind.COUNTER, name = "oil"), one(-1), owner = "alice",
                bubblesBefore = listOf("charge" to 2, "oil" to 1)),
            TableChange(TableChangeKey("bob", TableChangeKind.PLAYER_COUNTER, name = "poison"), one(-1), owner = "bob", chipBefore = 1))
        val json = kotlinx.serialization.json.Json
        for (change in changes) assertEquals(change, tableChange(json.decodeFromString(
            org.asyncttwiz.automatum.boundary.TableChangeWire.serializer(), json.encodeToString(
                org.asyncttwiz.automatum.boundary.TableChangeWire.serializer(), tableChangeWire(change)))))
    }

    // HIS-284, HIS-286, HIS-131: a take-back shows numbers going back but no chip in words
    @Test fun aTakeBackShowsNoChipInWords() {
        val chips = EngineChanges.chips(board(room), board(room),
            ChipFacts(mapOf(room to card("Level 3", counters = mapOf("charge" to 2)))),
            ChipFacts(mapOf(room to card("Level 2", counters = mapOf("charge" to 1))), mapOf("alice" to setOf("Monarch")), "Day"), words = false)
        assertEquals(listOf(TableChangeKind.COUNTER), chips.map { it.key.kind })
        assertTrue(chips.none { it.text != null })
    }

    // HIS-284, HIS-285, HIS-286: each chip shows as the table draws the step that brings it (TBL-125)
    @Test fun theChipsComeStepByStep() {
        for (kind in listOf(TableChangeKind.TEXT_MARK, TableChangeKind.PLAYER_STATE, TableChangeKind.DAY_NIGHT, TableChangeKind.COUNTER,
                TableChangeKind.PLAYER_COUNTER)) assertTrue(kind in EngineChanges.STEPPED, "$kind")
    }

    // HIS-062, HIS-031, HIS-285, CR 400.7, 701.58e (set frf): creatures exiled in a shuffled face-down pile and cloaked: no "-1/-1", counter,
    // state or flip chip compares a face-down card with the creature it was, which would tell which card it is; each one's own new
    // state still shows. A creature turned face down where it lies is the same object: its P/T's change shows
    @Test fun aCardHiddenAsANewObjectIsntComparedWithWhatItWas() {
        fun table(zoneChanges: Int, covered: Boolean) = TableBoard("g", "p", "n", board().copy(
            cards = listOf(PlayCard(room, "d", "alice", "bf-alice", "f", covered = covered, zoneChanges = zoneChanges)),
            containers = listOf(PlayContainer("bf-alice", PlayZone.BATTLEFIELD, "alice", listOf(room)))), emptyList())
        fun kinds(after: TableBoard) = EngineChanges.between(table(1, false), after, mapOf(room to (3 to 3)), mapOf(room to (2 to 2)), emptyList())
            .map { it.key.kind }
        assertEquals(emptyList(), kinds(table(3, true)))
        assertEquals(listOf(TableChangeKind.CORNER, TableChangeKind.FACE), kinds(table(1, true)))
        val was = ChipFacts(mapOf(room to card("Cloaked", counters = mapOf("charge" to 2))))
        val now = ChipFacts(mapOf(room to card("Cloaked")))
        assertEquals(listOf("Cloaked"), EngineChanges.chips(table(1, false).board, table(3, true).board, was, now).map { it.text })
        assertEquals(listOf(TableChangeKind.COUNTER), EngineChanges.chips(table(1, false).board, table(1, true).board, was, now).map { it.key.kind })
    }
}
