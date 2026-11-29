package org.asyncttwiz.android

import arcanum.api.Ability
import arcanum.api.Layout
import arcanum.api.Zone
import arcanum.engine.decision.Answer
import arcanum.engine.decision.ManaUse
import arcanum.engine.state.ArcanumTestSetup
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.LoggedChange
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import arcanum.engine.state.setup
import arcanum.engine.state.start
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * PTJWHZ (prod fault report, 0.3.4, 2026-11-27): a Valiant trigger's scry choice was "about" the triggered ability that targeted
 * its creature (stack:trigger:207), and the choice panel named it "An object". An ability on the Stack, or one that has left
 * it, is named as the app names Stack entries elsewhere (STK-046): by its source, "Rough Pair's ability".
 */
@OptIn(ArcanumTestSetup::class)
class StackItemNameTest {
    private val alice = PlayerId("alice")
    private val pair = arcanum.api.CardDefinition(Layout.Normal, listOf(OracleParser.parse(OracleCard("Rough Pair", "{1}{R}{W}",
        "Creature — Mouse Raccoon", "Whenever this creature attacks, target creature you control gets +1/+1 until end of turn."))))
    private val board = tableBoard(TableStatesFixture.initial)

    private class Questions(override val engine: GameState) : FlowQuestions {
        override fun atwCard(id: ObjectId): String? = null
        override fun answer(answer: Answer): Boolean = false
        override fun listedAnswers(): List<Answer> = emptyList()
        override val mana: List<ManaUse> = emptyList()
        override val paid: Boolean = false
        override fun toggleMana(group: List<ManaUse>) = Unit
    }

    /** A game with Rough Pair on the battlefield and its attack trigger, targeting [target], on the Stack. */
    private fun game(): Pair<GameState, StackItem> {
        val state = GameState.start(listOf(alice, PlayerId("bob")))
        val source = ObjectId.Card(CardId("pair"), 0)
        state.setup.objects[source] = GameObject(id = source, owner = alice, controller = alice, zone = Zone.Battlefield, definition = pair, timestamp = 1)
        state.setup.battlefield += source
        val trigger = ObjectId.StackItem("trigger:207")
        val ability = pair.faces.single().abilities.filterIsInstance<Ability.Triggered>().single()
        val item = StackItem(trigger, StackItemKind.Triggered, alice, source, ability,
            targets = mapOf("target" to listOf(TargetRef.Object(source))), timestamp = 2)
        state.setup.stackItems[trigger] = item
        state.setup.stack += trigger
        return state to item
    }

    // PTJWHZ, STK-046: a triggered ability on the Stack is named by its source
    @Test fun aTriggeredAbilityOnTheStackIsNamedByItsSource() {
        val (state, item) = game()
        assertEquals("Rough Pair's ability", objectName(Questions(state), board, item.id))
        assertEquals("Rough Pair's ability", targetName(Questions(state), board, emptyMap(), TargetRef.Object(item.id)))
    }

    // PTJWHZ: once it has left the Stack, by the engine's record of its removal
    @Test fun anAbilityThatLeftTheStackIsNamedByItsLastKnownRecord() {
        val (state, item) = game()
        state.setup.stackItems.remove(item.id)
        state.setup.stack.remove(item.id)
        state.setup.log += LoggedChange(1, arcanum.engine.change.Change.StackItemRemoved(item, 0))
        assertEquals("Rough Pair's ability", objectName(Questions(state), board, item.id))
    }

    // PTJWHZ, D7: a copy of the ability as a copy
    @Test fun aCopiedAbilityIsNamedAsACopy() {
        val (state, item) = game()
        val copy = item.copy(id = ObjectId.StackItem("copy:208"), copyOf = item.id, timestamp = 3)
        state.setup.stackItems[copy.id] = copy
        state.setup.stack += copy.id
        assertEquals("Copy of Rough Pair's triggered ability", objectName(Questions(state), board, copy.id))
    }
}
