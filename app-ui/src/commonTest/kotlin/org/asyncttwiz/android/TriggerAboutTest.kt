package org.asyncttwiz.android

import arcanum.api.EventRole
import arcanum.engine.decision.TriggerOption
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.RoleObjects
import arcanum.engine.state.TriggerEvent
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * STK-183 (owner, 2026-12-23): a row of the trigger order shows what its trigger is about where one ability of one source triggered more
 * than once about different things (CR 603.3b): only what tells that ability's rows apart.
 */
class TriggerAboutTest {
    private fun card(name: String) = ObjectId.Card(CardId(name), 0)
    private val gale = card("alice.gale")
    private val bob = PlayerId("bob")
    private val alice = PlayerId("alice")
    private val printed = AbilityOrigin.Printed(0, 0)
    private fun trigger(index: Int, event: TriggerEvent?, source: ObjectId = gale, text: String = "Whenever a creature attacks, it gets -1/-0 until end of turn.") =
        TriggerOption(index, source, text, printed, event)

    // STK-183: three attackers' "-1/-0" from one Gale: each row is about its attacker; the defending player, the same for all, isn't shown
    @Test fun rowsOfOneAbilityShowTheObjectEachIsAbout() {
        val attackers = listOf(card("alice.cub1"), card("alice.cub2"), card("alice.cub3"))
        val triggers = attackers.mapIndexed { i, id -> trigger(i, TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(id))), listOf(bob))) }
        assertEquals(attackers.mapIndexed { i, id -> i to TriggerAbout(objects = listOf(id)) }.toMap(), triggerAbouts(triggers))
    }

    // STK-183: the same object and different amounts ("Whenever you gain life"): each row shows its amount; different players, the player
    @Test fun rowsShowTheAmountOrThePlayerWhenThatIsWhatDiffers() {
        val amounts = listOf(trigger(0, TriggerEvent(players = listOf(alice), amount = 2)), trigger(1, TriggerEvent(players = listOf(alice), amount = 3)))
        assertEquals(mapOf(0 to TriggerAbout(amount = 2), 1 to TriggerAbout(amount = 3)), triggerAbouts(amounts))
        val players = listOf(trigger(0, TriggerEvent(players = listOf(alice))), trigger(1, TriggerEvent(players = listOf(bob))))
        assertEquals(mapOf(0 to TriggerAbout(players = listOf(alice)), 1 to TriggerAbout(players = listOf(bob))), triggerAbouts(players))
    }

    // STK-183: a trigger of another ability, or of another source, has nothing more to show: its card and line tell it apart
    @Test fun otherTriggersShowNothingMore() {
        val other = card("alice.other")
        val triggers = listOf(trigger(0, null, text = "When this creature enters, draw a card."),
            trigger(1, TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(card("x"))))), source = other),
            trigger(2, TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(card("y")))))))
        assertEquals(emptyMap(), triggerAbouts(triggers))
    }
}
