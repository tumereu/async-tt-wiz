@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.CardDefinition
import arcanum.api.Layout
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import org.asyncttwiz.protocol.game.EventBuilder
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.GameModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * HIS-062, CR 101.4, 101.4a: when each player chooses a card in their hand and all of it then happens at once, a later chooser knows that the earlier
 * ones chose, not which card: neither the texts nor what they can see tell them before the last choice.
 */
class HiddenChoicesTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val carol = PlayerId("carol")
    private val names = mapOf("alice" to "Alice", "bob" to "Bob", "carol" to "Carol")

    private fun define(name: String, type: String, text: String = "", power: String? = null) =
        CardDefinition(Layout.Normal, listOf(OracleParser.parse(OracleCard(name = name, manaCost = if (type == "Land") null else "{0}", typeLine = type, text = text,
            power = power, toughness = power))))
    private val unveil = define("Ember Unveiling", "Sorcery", "Each player may put an artifact, creature, enchantment, or land card from their hand onto the battlefield.")
    private val scales = define("Ember Scales", "Sorcery", "Each player chooses a number of lands they control equal to the number of lands controlled by the player who controls " +
        "the fewest, then sacrifices the rest. Players discard cards and sacrifice creatures the same way.")
    private fun cub(name: String) = define(name, "Creature — Bear", power = "2")

    /** Every player with these cards in hand, Alice in her main phase. */
    private inner class Table(vararg hands: Pair<PlayerId, List<CardDefinition>>) {
        private val ids = hands.associate { (p, cards) -> p to List(cards.size) { ObjectId.Card(CardId("${p.value}.$it"), 0) } }
        val model = GameModel(GameState.of(
            players = hands.map { (p, _) -> PlayerState(p, 20, hand = ids.getValue(p)) },
            objects = hands.flatMap { (p, cards) -> cards.mapIndexed { i, d -> ids.getValue(p)[i].let { it to GameObject(it, p, p, Zone.Hand, d, timestamp = 1) } } }.toMap(),
            turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(alice)))
        val events = mutableListOf<GameEvent>()
        val state get() = model.engine
        fun card(p: PlayerId, name: String) = state.player(p).hand.first { state.obj(it)!!.definition!!.faces.first().name == name }
        fun event(by: PlayerId, vararg inputs: Input): GameEvent {
            val builder = EventBuilder(model, "e${events.size + 1}", events.lastOrNull()?.id ?: "root", by.value)
            inputs.forEach { builder.perform(it) }
            return builder.build().also { events += it }
        }
        fun casts(name: String) {
            event(alice, Input.Cast(alice, card(alice, name)))
            for (p in listOf(alice, bob, carol)) event(p, Input.PassPriority(p))
        }
        fun chooser() = assertIs<Decision.ChooseObjects>(state.pending?.decision).player
        fun chooses(p: PlayerId, name: String): GameEvent {
            assertEquals(p, chooser())
            return event(p, Input.Answer(state.pending!!.decision.id, Answer.Objects(listOf(card(p, name)))))
        }
        /** What [viewer] reads of [event], now and with everything that has happened since. */
        fun read(event: GameEvent, viewer: PlayerId) = EngineEventText.of(event, state, viewer.value, names, Departed.of(events))
        /** Nothing [viewer] can see or read of what happened tells a card in [hidden] (a player to a card of their hand). */
        fun assertHidden(viewer: PlayerId, vararg hidden: Pair<PlayerId, String>) {
            val visible = Host.visible(state, viewer)
            for ((p, name) in hidden) {
                val id = card(p, name)
                assertTrue(id !in visible, "$name to ${viewer.value}")
                assertTrue(events.flatMap { it.engine?.changes.orEmpty() }.filterIsInstance<Change.Shown>().none { id in it.ids && it.to != p }, "$name shown")
                for (e in events) {
                    val texts = listOf(read(e, viewer)) + EngineConsequences.of(e, state, viewer.value, names, Departed.of(events)).map { it.text } +
                        EngineEventText.marks(e, state, viewer.value, names, Departed.of(events)).map { it.toString() }
                    assertTrue(texts.none { name in it }, "$name in $texts")
                }
            }
        }
    }

    // HIS-062, CR 101.4a: Show and Tell
    @Test fun aCardToPutOntoTheBattlefieldIsNamedOnlyOnceAllHaveChosen() {
        val table = Table(alice to listOf(unveil, cub("Ember Cub"), cub("Ember Pup")), bob to listOf(cub("Glimmer Fox"), cub("Glimmer Owl")),
            carol to listOf(cub("Tide Crab"), cub("Tide Eel")))
        table.casts("Ember Unveiling")
        val first = table.chooses(alice, "Ember Cub")
        assertEquals("Alice chose a card in Alice's hand", table.read(first, bob))
        assertEquals("You chose Ember Cub in your hand", table.read(first, alice))
        for (viewer in listOf(bob, carol)) table.assertHidden(viewer, alice to "Ember Cub", alice to "Ember Pup")
        val second = table.chooses(bob, "Glimmer Fox")
        assertEquals("Bob chose a card in Bob's hand", table.read(second, carol))
        for (viewer in listOf(alice, carol)) table.assertHidden(viewer, bob to "Glimmer Fox", bob to "Glimmer Owl")
        table.assertHidden(carol, alice to "Ember Cub")
        table.chooses(carol, "Tide Crab")
        assertNull(table.state.pending)
        assertEquals(3, table.state.battlefield.size)
        // What stayed in the hands is still nobody else's to know
        table.assertHidden(carol, alice to "Ember Pup", bob to "Glimmer Owl")
    }

    // HIS-062, CR 101.4a: Balance: the cards kept stay hidden, also after the others are discarded
    @Test fun theCardsAPlayerKeepsAreNeverNamed() {
        val table = Table(alice to listOf(scales, cub("Ember Cub"), cub("Ember Pup")), bob to listOf(cub("Glimmer Fox"), cub("Glimmer Owl")), carol to listOf(cub("Tide Crab")))
        table.casts("Ember Scales")
        val first = table.chooses(alice, "Ember Cub")
        assertEquals("Alice chose a card in Alice's hand", table.read(first, bob))
        for (viewer in listOf(bob, carol)) table.assertHidden(viewer, alice to "Ember Cub", alice to "Ember Pup")
        table.chooses(bob, "Glimmer Owl")
        assertNull(table.state.pending)
        assertEquals(listOf(1, 1, 1), listOf(alice, bob, carol).map { table.state.player(it).hand.size })
        for (viewer in listOf(bob, carol)) table.assertHidden(viewer, alice to "Ember Cub")
        for (viewer in listOf(alice, carol)) table.assertHidden(viewer, bob to "Glimmer Owl")
    }
}
