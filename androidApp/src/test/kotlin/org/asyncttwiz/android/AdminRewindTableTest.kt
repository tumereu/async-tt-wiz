package org.asyncttwiz.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.engine.Engine
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.EngineSnapshot
import org.asyncttwiz.protocol.GameHead
import org.asyncttwiz.protocol.game.EnginePreferences
import org.asyncttwiz.protocol.game.EventBuilder
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.TableChange
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The server admin's rewind on a returning player's table (SYS-215, HIS-298, HIS-299; owner, 2026-12-25). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class AdminRewindTableTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() = AutomatumBoards.reset()

    private fun drain(f: EngineLobbyFixture) {
        repeat(4) { compose.runOnIdle { f.worker.drain() }; compose.waitForIdle() }
    }

    // HIS-298, HIS-299, HIS-158: Alice had played a land and left; the admin took the game back to before it. Her table waits as she left it, the centre text
    // saying what waits; her tap takes the land back, and her game log ends with where the game was rewound to
    @Test fun aReturningPlayerIsToldAndTheLogSaysWhereTo() {
        val fixture = EngineLobbyFixture()
        val f = fixture.f
        val alice = EngineGame(f.game.id, f.a, f.base, f.snapshot(otherKept = true))
        alice.tick(1_000); alice.keep(); alice.tick(2_000)
        val state = alice.device.model.engine
        val land = Engine.options(state, PlayerId(f.a), EnginePreferences.of(state)).filterIsInstance<Input.PlayLand>().first()
        val stays = alice.device.session.pending.toList()
        assertIs<GameDevice.Acted.Sent>(alice.send(listOf(land)))
        val gone = alice.device.session.pending.drop(stays.size)
        val target = stays.last().id
        val model = f.kept.also { m -> stays.forEach(m::apply) }
        val rewind = EventBuilder(model, DeviceRandom.uuid(), target, TableChange.AdminRewind.AUTHOR).run {
            startLine(1, true)
            table(TableChange.AdminRewind(gone.last().id, model.engine.turn.number, model.engine.turn.step, "stuck on a bug"))
            build()
        }
        val snapshot = EngineSnapshot(f.codec.encodeDefinitions(), f.snapshot().rootId, rewind.id, f.codec.encodeModel(model),
            localHeads = mapOf(f.a to target, f.b to rewind.id), baseId = f.keep.id, base = f.codec.encodeModel(f.kept),
            events = (stays + rewind).map(f.codec::encodeEvent), takenBack = gone.map(f.codec::encodeEvent), lines = 1,
            undoneBy = TableChange.AdminRewind.AUTHOR, settings = f.snapshot().settings)
        try {
            fixture.connect(GameHead(fixture.game.id, "1", fixture.game.copy(revision = "1"), play = f.base, engine = snapshot))
            compose.setContent { MaterialTheme { NoRipples { TableScreen(fixture.lobby, fixture.me, {}, false) } } }
            drain(fixture)
            fun mountains() = compose.runOnIdle { fixture.lobby.engineGame()!!.shown!!.engine.battlefield.size }
            compose.onNodeWithContentDescription("The game was rewound · Tap to watch").assertExists()
            assertEquals(1, mountains(), "her table as she left it")
            captureShot("$SCREENSHOTS/history/admin-rewound.png",
                "Alice comes back to a game the server's admin rewound to before the Mountain she had played: her table still shows the Mountain, as she left it, and the text in the middle of the board says the game was rewound; nothing moves until she taps it.")
            compose.onNodeWithTag("centre-action").performClick()
            drain(fixture)
            compose.runOnIdle { fixture.lobby.engineGame()!!.playToStop() }
            drain(fixture)
            assertEquals(0, mountains(), "her land taken back")
            compose.onNodeWithContentDescription("Table actions").performClick()
            compose.onNodeWithText("Game log").performClick()
            drain(fixture)
            compose.onNode(hasTestTag("game-log-line") and hasContentDescription("The game was rewound to T1 · Main 1 by the admin")).assertIsDisplayed()
            captureShot("$SCREENSHOTS/history/admin-rewound-log.png",
                "Alice then opened Table actions → Game log: its last line, in nobody's colour, says the game was rewound to her first main phase by the admin.")
        } finally { fixture.close() }
    }
}
