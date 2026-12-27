@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.TurnStep
import arcanum.engine.state.setup
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.asyncttwiz.protocol.TurnPosition
import org.asyncttwiz.protocol.game.EngineView
import kotlin.test.Test
import kotlin.test.assertEquals

/** TRN-063, TRN-112: where the main button says a pass from the upkeep goes. */
class FirstTurnStepWordsTest {
    /** [scene]'s board as Alice's upkeep of turn [number]. */
    private fun upkeep(number: Int): TableBoard {
        val play = EngineScene().board(ALICE)
        val engine = play.engine!!
        val at = engine.copy().also { it.setup.turn = it.turn.copy(number = number, step = TurnStep.Upkeep) }
        val turn = play.board.turn.copy(number = "$number", phase = TurnPosition.UPKEEP.phase, step = TurnPosition.UPKEEP.step)
        return play.copy(engine = EngineView(at, engine.table, engine.viewer), board = play.board.copy(turn = turn))
    }

    // CR 103.8a: the starting player's first turn has no draw step in a two-player game; every later turn has one
    @Test
    fun theFirstTurnGoesFromTheUpkeepToMain1() {
        assertEquals("To Main 1", stepDestination(upkeep(1)))
        assertEquals("To draw step", stepDestination(upkeep(2)))
        assertEquals("To draw step", stepDestination(upkeep(3)))
    }
}
