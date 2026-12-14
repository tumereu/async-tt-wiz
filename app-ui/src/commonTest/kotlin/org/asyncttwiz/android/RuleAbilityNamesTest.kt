@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.Ability
import arcanum.api.Instructions
import arcanum.api.TurnStep
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.state.CardId
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import arcanum.engine.view.AbilityOrigin
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.EngineView
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.TableState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * STK-022 (owner playtest 2026-12-14, prod 0.3.9: speed's increase shown in the middle of the table as "Ability's ability", no
 * fault reported): an ability the rules give a player, with no source (speed's increase, CR 702.179d; the initiative's, CR 727.2),
 * goes by its rule's name wherever a source's name would, also where its Stack entry isn't on the board drawn; a stand-in for it is
 * reported, never shown silently as for a hidden card.
 */
class RuleAbilityNamesTest {
    private val alice = PlayerId("a")
    private val bob = PlayerId("b")
    private val names = mapOf("a" to "Alice", "b" to "Bob")
    private val speedText = "Whenever one or more opponents lose life during your turn, if your speed is less than 4, your speed increases by 1. " +
        "This ability triggers only once each turn."

    private fun reported(block: () -> Unit): List<Fault> {
        val faults = mutableListOf<Fault>()
        val sink = Faults.sink
        Faults.sink = { faults += it }
        try { block() } finally { Faults.sink = sink }
        return faults
    }

    private fun item(id: String, rule: String?, source: ObjectId? = null, copyOf: ObjectId? = null) = StackItem(ObjectId.StackItem(id),
        StackItemKind.Triggered, alice, source, Ability.Triggered(arcanum.api.Trigger.On(emptyList()), Instructions(), text = speedText),
        rule?.let { AbilityOrigin.Rule(it) }, timestamp = 7, copyOf = copyOf)

    /** The play shown each player gets of [item] put on the Stack ([meaning]: triggered, or copied). */
    private fun shows(item: StackItem, meaning: Meaning = Meaning.Triggered): Map<PlayerId, GameDevice.PlayShow> {
        val event = GameEvent("e1", "root", alice.value, EnginePart(0, listOf(EngineStep(null, listOf(Change.StackItemAdded(item, 0, listOf(meaning)))))))
        return listOf(alice, bob).associateWith { GameDevice.showsIn(event, it).single() }
    }

    /** A board the plays' entries aren't on (the table drew it once they had left the Stack: a jump, a catch-up). */
    private val gone = tableBoard(TableFixture.play())

    // STK-022, HIS-112, CR 702.179d, 603.3: speed's increase shown in the middle of both tables reads "Speed's ability" when its entry
    // has already left the board drawn, with nothing reported; so do the initiative's (CR 727.2) and a copy of speed's (CR 707.10)
    @Test fun aSourcelessRuleAbilityShownWithoutItsEntryIsNamedAfterItsRule() {
        val faults = reported {
            for ((viewer, show) in shows(item("trigger:5", "speed"))) {
                assertEquals(AbilityOrigin.Rule("speed"), show.ability, "the play carries its rule")
                val shown = PlayShows.of(gone, show, viewer.value, names)
                assertEquals("Speed's ability", shown.ability?.name)
                assertEquals("Speed's ability", shown.description)
            }
            for ((viewer, show) in shows(item("trigger:6", "initiative")))
                assertEquals("Initiative's ability", PlayShows.of(gone, show, viewer.value, names).description)
            for ((viewer, show) in shows(item("copy:8", "speed", copyOf = ObjectId.StackItem("trigger:5")), Meaning.Copied))
                assertEquals("Copy of Speed's triggered ability", PlayShows.of(gone, show, viewer.value, names).description)
        }
        assertEquals(emptyList(), faults.map { it.key })
    }

    // STK-022, LOB-090 (owner rule: a stand-in for something visible is a fault): an ability with no source and no rule to name it reads
    // "Ability's ability" and is reported; an ability whose source card the viewer may not see is named no further, silently, as before
    @Test fun aSourcelessAbilityWithoutARuleNameIsReported() {
        val show = GameDevice.PlayShow("e1", alice, ObjectId.StackItem("trigger:9"), GameDevice.PlayKind.Triggered, null)
        val faults = reported { assertEquals("Ability's ability", PlayShows.of(gone, show, bob.value, names).description) }
        assertEquals(listOf("PlayShows: ability without a source or its rule's name"), faults.map { it.key })
        assertEquals("stack:trigger:9", faults.single().details["entry"])
        val unknown = reported { PlayShows.of(gone, show.copy(ability = AbilityOrigin.Rule("no-such-rule")), bob.value, names) }
        assertEquals(listOf("StackAbilityText: rule ability without a glossary name", "PlayShows: ability without a source or its rule's name"),
            unknown.map { it.key })
        val hiddenCard = gone.board.cards.first { it.owner == "a" && it.covered }
        val hidden = show.copy(card = CardId(hiddenCard.id))
        assertEquals(emptyList(), reported { assertEquals("Ability's ability", PlayShows.of(gone, hidden, bob.value, names).description) },
            "a hidden source is no stand-in")
    }

    // TRN-151, STK-022: the wait over speed's increase names it by its rule, never as "your spell"
    @Test fun theWaitOverARuleAbilityNamesIt() {
        val speed = item("trigger:5", "speed")
        val state = GameState.of(players = listOf(PlayerState(alice, 20), PlayerState(bob, 17)), stack = listOf(speed.id),
            stackItems = mapOf(speed.id to speed), turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(bob))
        val play = gone.copy(engine = EngineView(state, TableState(), alice, emptySet()))
        assertEquals(emptyList(), reported {
            assertEquals("Bob may respond to Speed's ability", waitingText(GameDevice.Wait.Respond(speed.id), play, "Bob"))
        })
    }
}
