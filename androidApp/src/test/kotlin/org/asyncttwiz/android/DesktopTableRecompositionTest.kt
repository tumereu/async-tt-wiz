package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performMouseInput
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What the desktop table composes again for what the mouse does (WEB-068's "what was worked out again"): Alice's table of
 * an engine game drawn as the desktop layout draws it at 1440 × 900.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1440dp-h900dp-land-mdpi")
class DesktopTableRecompositionTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() {
        TableProbes.composed = null
        AutomatumBoards.reset()
    }

    private fun render(kit: EngineTableKit) {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalAppLayout provides AppLayout.Desktop, LocalEngineRoutes provides kit.routes,
                        LocalDesktopFrame provides DesktopFrame(true)) {
                        val play = kit.alice.play()
                        Column(Modifier.fillMaxSize().background(Color(0xfff3f5f5))) {
                            DesktopTopRow(kit.f.game, play, kit.f.a, kit.toolkit, reviewing = false, navigation = {}, returnCurrent = null,
                                changes = null, dockOpen = true, toggleDock = {}, chat = null, chatUnread = 0)
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                TableSurface(kit.f.game, play, kit.f.a, true, Modifier.fillMaxSize(), connected = true,
                                    onIntent = kit.toolkit::handle, toolkit = kit.toolkit,
                                    runtime = TableRuntimeHooks(navigation = {}, undo = { kit.routes.undo() }, controlsConnected = true,
                                        waitingLine = kit.routes.waitingLine(play)))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun settle(millis: Long) {
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    // WEB-068 (prod report S2BBU5, owner 2026-11-29: "it feels like the rendering here lags again"): a click on the empty table
    // with nothing to close, raise or lower composes none of the table again
    @Test fun anEmptyClickComposesNoTableAgain() {
        val kit = EngineTableKit()
        kit.toReadyCub()
        val composed = mutableListOf<String>()
        render(kit)
        settle(3_000)
        TableProbes.composed = { composed += it }
        val scene = TablePresentation.scene(kit.f.game, kit.alice.play(), kit.f.a, 1440f, 900f - DesktopTable.topRow(1440f), true,
            kit.toolkit.layoutState.value, appearance = DesktopCardAppearance, landscapeHome = true,
            handRow = HandRow.cards(kit.alice.play(), kit.f.a), desktop = DesktopFrame())
        val field = scene.fields.first().gridBounds
        val at = Offset(1440f - DesktopTable.DOCK - 60f, field.y + field.height / 2 + DesktopTable.topRow(1440f))
        assertTrue(scene.items.none { it.kind == TableItemKind.CARD && it.bounds.contains(TablePoint(at.x, at.y - DesktopTable.topRow(1440f))) },
            "nothing under the click: $at")
        compose.onAllNodes(isRoot()).onFirst().performMouseInput { moveTo(at); press(); release() }
        settle(DOUBLE_TAP_MILLIS + 200)
        settle(1_000)
        assertEquals(emptyList(), composed, "the table composed again for an empty click")
    }
}
