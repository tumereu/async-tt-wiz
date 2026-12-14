package org.asyncttwiz.android

import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.game.EventBuilder
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * SYS-085, SYS-210, TRN-065 (owner, 2026-12-06: a conceded game's table lost Edge to edge and showed the navigation buttons):
 * an open game's screen is the table ([LobbyController.tableShown], which the shell's table theme, insets, Edge to edge and
 * Hide navigation buttons follow) whenever its table is drawn, an ended game's held at the end too; a game's lobby is not.
 */
class EndedTableIsTheTableTest {
    // SYS-085, SYS-210, TRN-065: Bob concedes while Alice is at the table: her table stays (the result over its final board),
    // and it is still the table; once both OKs stand, the lobby is not
    @Test fun anEndedGamesHeldTableIsStillTheTable() = EngineLobbyFixture().use { x ->
        x.connect()
        assertTrue(x.lobby.tableShown(x.lobby.state.detail), "a running game's table")
        val concede = EventBuilder(x.f.codec.decodeModel(x.f.snapshot().state), DeviceRandom.uuid(), x.f.start.id, x.other)
            .run { perform(Input.Concede(PlayerId(x.other))); build() }
        val ended = x.game.copy(lifecycle = GameLifecycle.LOBBY, playId = null, revision = "2",
            resultNotice = ResultNotice(x.me, MatchEnding.Conceded(x.other), unseen = listOf(x.me)))
        x.message(GameRevision(x.game.id, "1", "2", DeviceRandom.uuid(), x.other, GameScope(x.game.id, playId = x.f.base.id), ended,
            engineEvent = x.f.codec.encodeEvent(concede), engine = EngineUpdate(localHeads = mapOf(x.f.a to x.f.start.id, x.f.b to concede.id))))
        x.worker.drain()
        assertEquals(GameLifecycle.LOBBY, x.lobby.state.detail?.lifecycle, "the play ended")
        assertTrue(x.lobby.tableHeldAtEnd(x.lobby.state.detail), "held at the end")
        assertTrue(x.lobby.tableShown(x.lobby.state.detail), "the ended game's table is still the table")
        val done = ended.copy(revision = "3", resultNotice = null)
        x.message(GameRevision(x.game.id, "2", "3", DeviceRandom.uuid(), x.me, GameScope(x.game.id), done))
        x.worker.drain()
        assertFalse(x.lobby.tableShown(x.lobby.state.detail), "both OKs stand: the lobby, not the table")
    }
}
