package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.change.Change
import arcanum.engine.change.DamageDealt
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TurnState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Problem report R37TFU (frozen animation): with first strike one event had two combat damage steps (CR 510.4) and two equal
 * combat holds (HIS-113); the table took them for one and never timed the second, so the view held for ever.
 */
class CombatHoldMomentsTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val striker = ObjectId.Card(CardId("alice.1"), 0)
    private val bear = ObjectId.Card(CardId("alice.2"), 0)

    private fun damage(source: ObjectId, amount: Int) = Change.Damage(listOf(DamageDealt(source, TargetRef.Player(bob), amount, combat = true)))

    // HIS-113, problem report R37TFU, CR 510.4: each combat damage step that deals damage holds the view, first strike's and then the
    // regular one, as holds of their own told apart by their place in the event; a step dealing none holds nothing
    @Test fun eachCombatDamageStepOfAnEventIsAHoldOfItsOwn() {
        val blockers = TurnState(3, alice, TurnStep.DeclareBlockers)
        val damageStep = blockers.copy(step = TurnStep.CombatDamage)
        val end = blockers.copy(step = TurnStep.EndOfCombat)
        val event = GameEvent("e-strike", "e-blocks", bob.value, EnginePart(0, listOf(
            EngineStep(Input.PassPriority(bob), listOf(Change.Step(blockers, damageStep), damage(striker, 2))),
            EngineStep(Input.PassPriority(alice), listOf(Change.Step(damageStep, damageStep), damage(bear, 3))),
            EngineStep(Input.PassPriority(alice), listOf(Change.Step(damageStep, end))),
        )))
        val holds = GameDevice.momentsIn(event, alice)
        assertEquals(listOf(GameDevice.CombatHold(event.id, GameDevice.CombatMoment.Damage, 0),
            GameDevice.CombatHold(event.id, GameDevice.CombatMoment.Damage, 1)), holds)
        assertNotEquals(holds[0], holds[1])
        assertEquals(listOf("Damage 1 in e-strike", "Damage 2 in e-strike"), holds.map { (it as GameDevice.CombatHold).label })
        // Only first strike's step dealt damage: one hold
        val alone = event.copy(engine = EnginePart(0, listOf(
            EngineStep(Input.PassPriority(bob), listOf(Change.Step(blockers, damageStep), damage(striker, 2))),
            EngineStep(Input.PassPriority(alice), listOf(Change.Step(damageStep, damageStep), Change.Damage(emptyList()))),
        )))
        assertEquals(listOf(GameDevice.CombatHold(event.id, GameDevice.CombatMoment.Damage, 0)), GameDevice.momentsIn(alone, alice))
    }

    // HIS-113, SYS-134 (push review 2026-12-24): a hold whose event the other player's same event has replaced is still that hold, told in the
    // log by the event it is now of; another event's hold at the same place is another one
    @Test fun aHoldIsTheSameUnderTheOtherPlayersSameEvent() {
        val mine = GameDevice.CombatHold("e-mine", GameDevice.CombatMoment.Damage, 0)
        val theirs = mine.copy(event = "e-theirs")
        assertEquals(mine, theirs)
        assertEquals(mine.hashCode(), theirs.hashCode())
        assertEquals("Damage 1 in e-theirs", theirs.label)
        assertNotEquals(mine, GameDevice.CombatHold("e-theirs", GameDevice.CombatMoment.Damage, 0))
    }
}
