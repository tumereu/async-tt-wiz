@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.Affected
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.state.Bindings
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.setup
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * TBL-104, TBL-184 (owner, 2026-11-07): Inspect says when each continuous effect ends in concrete words read from the effect's
 * own data (the player, step, source, card or condition it names), never "until a later step" or "for as long as its
 * condition holds".
 */
class DurationTextTest {
    init {
        Cards.invent("Ember Herald", "{1}{R}", "Creature — Human", "", "2/2")
        Cards.invent("Hill Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    }
    private val table = EngineTable()
    private val herald = table.put(table.alice, Zone.Battlefield, "Ember Herald").single()
    private val ogre = table.put(table.bob, Zone.Battlefield, "Hill Ogre").single()
    private val names = mapOf(table.alice to "Alice", table.bob to "Bob")

    /** The Inspect line of an effect giving [card] haste for [duration], made by Alice's Ember Herald, as [viewer] reads it. */
    private fun line(duration: Duration, card: String = ogre, viewer: String = table.alice, controller: String = table.alice,
        bound: Map<String, NamedValue> = emptyMap(), names: Map<String, String> = this.names, change: (GameState) -> Unit = {}): String =
        board(duration, viewer, controller, bound, change, card).effects(listOf(card), viewer, names).getValue(card).single().text

    /** The board with that effect (see [line]). */
    private fun board(duration: Duration, viewer: String = table.alice, controller: String = table.alice,
        bound: Map<String, NamedValue> = emptyMap(), change: (GameState) -> Unit = {}, card: String = ogre): ComputedBoard {
        val state = table.state()
        change(state)
        val id = table.obj(card)
        state.setup.effects[EffectId("e1")] = EffectObject(EffectId("e1"), listOf(Mechanic.GainAbilities(listOf(Keyword.Haste))),
            Affected.Objects(Objects.Bound("affected")), locked = listOf(id), source = table.obj(herald), controller = PlayerId(controller),
            timestamp = 100, createdTurn = state.turn.number, duration = duration, names = Bindings(bound))
        val view = Engine.view(state)
        return ComputedBoard.of(table.board(state, viewer), table.base().definitions, table.definitions, viewer, state, view)
    }

    /** The faults [block] reports. */
    private fun reported(block: () -> Unit): List<org.asyncttwiz.protocol.Fault> {
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try { block() } finally { org.asyncttwiz.protocol.Faults.sink = sink }
        return faults
    }

    @Test fun untilEndOfTurnAndCombat() {
        assertEquals("Haste until end of turn", line(Duration.EndOfTurn))
        assertEquals("Haste until end of combat", line(Duration.EndOfCombat))
    }

    // CR 611.2b: "until your next turn" names the effect's controller
    @Test fun untilAPlayersNextTurnNamesThePlayer() {
        assertEquals("Haste until your next turn", line(Duration.UntilYourNextTurn))
        assertEquals("Haste until Alice's next turn", line(Duration.UntilYourNextTurn, viewer = table.bob))
        assertEquals("Haste until the end of your next turn", line(Duration.UntilEndOfYourNextTurn))
        assertEquals("Haste until the end of Bob's next turn", line(Duration.UntilEndOfYourNextTurn, controller = table.bob))
    }

    // TBL-104, CR 500.7, 611.2a: an effect of an extra turn ("During that turn, …") applies, and shows, only while that extra turn is the
    // current turn
    @Test fun duringANamedExtraTurn() {
        assertEquals("Haste during that extra turn", line(Duration.DuringTurn("that turn"), bound = mapOf("that turn" to NamedValue.Name("extra-1")),
            change = { it.setup.turn = it.turn.copy(extraTurnKey = "extra-1") }))
    }

    // TBL-134, CR 500.8, 611.2a: "Only land creatures can attack during that combat phase" applies, and shows, only during that added combat
    @Test fun duringANamedCombatPhase() {
        assertEquals("Haste during that combat phase", line(Duration.DuringPhase("that combat"), bound = mapOf("that combat" to NamedValue.Name("phase-1")),
            change = { it.setup.turn = it.turn.copy(phaseKey = "phase-1") }))
    }

    // CR 611.2c: "until the end of their next turn", for the player named as the effect was created
    @Test fun untilTheEndOfANamedPlayersNextTurn() {
        assertEquals("Haste until the end of Bob's next turn",
            line(Duration.UntilEndOfNextTurnOf(Players.OwnerOf(Objects.Bound("card"))), bound = mapOf("card" to NamedValue.Objects(listOf(table.obj(ogre))))))
        assertEquals("Haste until the end of your next turn", line(Duration.UntilEndOfNextTurnOf(Players.You)))
    }

    // CR 500.4: an "until" a step names the step and whose it is
    @Test fun untilAStepNamesTheStep() {
        assertEquals("Haste until your next end step", line(Duration.UntilStep(TurnStep.End, PlayerFilter.You)))
        assertEquals("Haste until Alice's next end step", line(Duration.UntilStep(TurnStep.End, PlayerFilter.You), viewer = table.bob))
        assertEquals("Haste until the next postcombat main phase", line(Duration.UntilStep(TurnStep.PostcombatMain, PlayerFilter.Any)))
        assertEquals("Haste until Bob's next upkeep", line(Duration.UntilStep(TurnStep.Upkeep, PlayerFilter.Opponent)))
        assertEquals("Haste until after Bob's next untap step",
            line(Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.Bound("tapped"))),
                bound = mapOf("tapped" to NamedValue.Objects(listOf(table.obj(ogre))))))
    }

    // TBL-104, TBL-134, CR 502.3, 608.2h (AXB2L2): "Whenever equipped creature attacks, it doesn't untap during its controller's next
    // untap step" names the attacker's controller, read from the trigger's event kept in the effect; "that player" of the event too
    @Test fun untilAfterTheNextUntapStepOfTheEventsObjectOrPlayer() {
        val attacker = mapOf(EffectObject.eventObjectsName(EventRole.Object) to NamedValue.Objects(listOf(table.obj(ogre))))
        val its = Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.EventObject(EventRole.Object)))
        assertEquals(emptyList(), reported {
            assertEquals("Haste until after Bob's next untap step", line(its, bound = attacker))
            assertEquals("Haste until after your next untap step", line(its, bound = attacker, viewer = table.bob))
        })
        val player = mapOf(EffectObject.EVENT_PLAYERS to NamedValue.Players(listOf(PlayerId(table.bob))))
        val that = Duration.ThroughNextStep(TurnStep.Untap, Players.EventPlayer)
        assertEquals("Haste until after Bob's next untap step", line(that, bound = player))
        assertEquals("Haste until after your next untap step", line(that, bound = player, viewer = table.bob))
    }

    // CR 702.62a: a creature cast with suspend has haste until you lose control of it
    @Test fun asLongAsYouControlIt() {
        val played = mapOf("played" to NamedValue.Objects(listOf(table.obj(herald))))
        val suspend = Duration.AsLongAs(Condition.ObjectMatches(Objects.Bound("played"), ObjectFilter.ControlledBy(PlayerFilter.You)))
        assertEquals("Haste as long as you control it", line(suspend, card = herald, bound = played))
        assertEquals("Haste as long as Alice controls it", line(suspend, card = herald, bound = played, viewer = table.bob))
    }

    // CR 611.2b: "for as long as you control this Vehicle" names the source; counters and zones read as conditions
    @Test fun asLongAsNamesTheConditionsObject() {
        assertEquals("Haste as long as you control Ember Herald",
            line(Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, ObjectFilter.ControlledBy(PlayerFilter.You)))))
        // CR 702.26f: "for as long as this creature remains on the battlefield"
        assertEquals("Haste as long as Ember Herald remains on the battlefield",
            line(Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Battlefield)))))
        assertEquals("Haste as long as it has a stun counter on it", line(
            Duration.AsLongAs(Condition.ObjectMatches(Objects.Bound("t"), ObjectFilter.HasCounter(CounterKind.Stun, atLeast = 1))),
            bound = mapOf("t" to NamedValue.Objects(listOf(table.obj(ogre))))) { s ->
            s.setup.objects[table.obj(ogre)] = s.objects.getValue(table.obj(ogre)).copy(counters = listOf(CounterEntry(CounterKind.Stun, 1, 1)))
        })
    }

    // a condition these words don't cover names whose condition it is
    @Test fun anUnknownConditionNamesItsSource() {
        assertEquals("Haste as long as Ember Herald's condition holds", line(Duration.AsLongAs(Condition.Not(Condition.IsNight))))
    }

    // CR 610.3: "until ~ leaves the battlefield" names the card
    @Test fun untilItsSourceLeavesNamesTheSource() {
        assertEquals("Haste until Ember Herald leaves the battlefield", line(Duration.UntilLeaves(Objects.Self)))
        assertEquals("Haste until it leaves the battlefield", line(Duration.UntilLeaves(Objects.Self), card = herald))
    }

    // CR 601.2i: "until this card is cast from exile" names the card
    @Test fun untilTheExiledCardIsCastNamesTheCard() {
        val exiled = table.put(table.alice, Zone.Exile, "Hill Ogre").single()
        assertEquals("Haste until Hill Ogre is cast", line(Duration.UntilCast(Objects.Bound("exiled")),
            bound = mapOf("exiled" to NamedValue.Objects(listOf(table.obj(exiled))))))
    }

    // LOB-090 (owner, 2026-11-17: "Report"): generic words standing in for what the effect's data doesn't say are shown and
    // reported as errors, a player without a name too; working out only which cards have effects (the effects marker,
    // TBL-136) reports nothing, as nothing of it is shown
    @Test fun standInWordsAreReported() {
        val unnamed = reported {
            assertEquals("Haste until the end of the opponent's next turn",
                line(Duration.UntilEndOfYourNextTurn, controller = table.bob, names = mapOf(table.alice to "Alice")))
        }
        assertEquals(listOf("DurationText: player without a name"), unnamed.map { it.key })
        assertEquals(table.bob, unnamed.single().details["player"])
        val condition = reported { line(Duration.AsLongAs(Condition.Not(Condition.IsNight))) }
        assertEquals(listOf("DurationText: duration condition without its words"), condition.map { it.key })
        assertEquals("Ember Herald's condition holds", condition.single().details["shown"])
        assertEquals(emptyList(), reported { line(Duration.UntilEndOfYourNextTurn, controller = table.bob) }, "a named player is no stand-in")
        assertEquals(emptyList(), reported { board(Duration.AsLongAs(Condition.Not(Condition.IsNight))).withEffects })
        // AXB2L2: the report names the effect's source card and the duration it couldn't word
        val noPlayer = reported { line(Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.Bound("gone")))) }
        assertEquals(listOf("DurationText: duration without its player"), noPlayer.map { it.key })
        assertEquals("Ember Herald (${table.obj(herald)})", noPlayer.single().details["source"])
        assertEquals(true, noPlayer.single().details["duration"]?.contains("ThroughNextStep"), noPlayer.single().details.toString())
    }
}
