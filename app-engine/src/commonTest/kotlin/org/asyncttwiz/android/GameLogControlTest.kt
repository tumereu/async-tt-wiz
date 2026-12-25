@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.CardDefinition
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.state.CardId
import arcanum.engine.state.ControlSince
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Owner rule 2026-11-09 (logging with problem reports; push review 2026-12-24): the board in the app log lists each permanent on the side of the
 * player who controls it now, not of the one it came in under (CR 613.1b).
 */
class GameLogControlTest {
    @Test fun aPermanentTakenOverIsOnItsControllersSide() {
        val alice = PlayerId("alice")
        val bob = PlayerId("bob")
        val cub = ObjectId.Card(CardId("bob.1"), 0)
        val state = GameState.of(
            players = listOf(PlayerState(alice, 20), PlayerState(bob, 20)),
            objects = mapOf(cub to GameObject(cub, bob, bob, Zone.Battlefield, CardDefinition(Layout.Normal, listOf(FaceDefinition("Ember Cub"))),
                timestamp = 1, controlSince = ControlSince(alice, 3))),
            battlefield = listOf(cub), turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(alice))
        val hers = GameLog("game-1", alice).board(state)
        assertTrue("; battlefield [Ember Cub]" in hers && "; their battlefield []" in hers, hers)
        val his = GameLog("game-1", bob).board(state)
        assertTrue("; battlefield []" in his && "; their battlefield [Ember Cub]" in his, his)
    }
}
