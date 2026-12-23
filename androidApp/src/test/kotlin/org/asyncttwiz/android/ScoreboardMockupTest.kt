package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.AccountIdentity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Mockups only (owner, 2026-12-23): the match score at the top of a pod game's lobby (LOB-284, "Match (best of 3): You 1–1
 * riley" today) made prettier, "like a hockey scoreboard". Three clearly different styles, each in light and dark colours, on the
 * phone-size top of the game's lobby, for the owner to choose from in the gallery. They live in this test only: nothing of it
 * ships, and the app keeps its score line until one is chosen. (The app has no dark colours today: the dark pictures show the same
 * screen top in dark colours.)
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h400dp-port-xhdpi")
class ScoreboardMockupTest {
    @get:Rule val compose = createComposeRule()

    /** What every option shows: [you] and [them] at [yours]–[theirs] in a best of [bestOf], game [game] next. */
    private class Match(val you: AccountIdentity, val them: AccountIdentity, val yours: Int, val theirs: Int, val bestOf: Int,
        val game: Int) {
        /** The games a player needs to win the match (2 of a best of 3). */
        val needed get() = bestOf / 2 + 1
        val words get() = "Match, best of $bestOf: You $yours, ${them.username} $theirs, game $game next"
    }

    /** A best of 3 at 1–1 after two games, the deciding third game next. */
    private val match = Match(AccountIdentity("alex", "alex"), AccountIdentity("riley", "riley"), 1, 1, 3, 3)

    // ---- Option A: a two-row scoreboard with lit digits

    // LOB-284 (mockup, owner 2026-12-23): option A, light
    @Test fun optionALight() = shot(dark = false, "a-light",
        "Option A: a two-row scoreboard, light (a mockup only, the app unchanged): at the top of a pod game's lobby, under its status line, a white board with a row for You and one for riley, each a coloured dot and the name beside the games won as big amber lit digits on a black tile, 1 and 1, and at its right end \"Game\" over a lit 3 and \"Best of 3\" under it.") { BoardA(it) }

    // LOB-284 (mockup, owner 2026-12-23): option A, dark
    @Test fun optionADark() = shot(dark = true, "a-dark",
        "Option A: the two-row scoreboard, dark (a mockup only): the same top of the lobby in dark colours, the board black with a thin grey edge, You and riley each beside their 1 in big amber lit digits, and \"Game\" 3 \"Best of 3\" at its right end, as an arena's scoreboard.") { BoardA(it) }

    // ---- Option B: one bar with the score in the middle

    // LOB-284 (mockup, owner 2026-12-23): option B, light
    @Test fun optionBLight() = shot(dark = false, "b-light",
        "Option B: one score bar, light (a mockup only, the app unchanged): under the lobby's status line a rounded bar with your avatar and \"You\" at its left end and riley's avatar and name at its right end, each end edged in that player's colour, the score \"1 – 1\" in big white digits on a teal box in its middle, and \"Game 3 · Best of 3\" on a small tab under the box.") { BarB(it) }

    // LOB-284 (mockup, owner 2026-12-23): option B, dark
    @Test fun optionBDark() = shot(dark = true, "b-dark",
        "Option B: the score bar, dark (a mockup only): the same bar in dark colours, \"You\" and riley at its ends edged in their colours, \"1 – 1\" in big white digits on a black box with a teal edge in its middle, and \"Game 3 · Best of 3\" on the tab under it.") { BarB(it) }

    // ---- Option C: a compact pill with a dot for each game won

    // LOB-284 (mockup, owner 2026-12-23): option C, light
    @Test fun optionCLight() = shot(dark = false, "c-light",
        "Option C: a compact pill, light (a mockup only, the app unchanged): under the lobby's status line a small pale teal pill, your avatar, \"You\" and two dots, one filled in your colour for the game you won and one hollow, then riley's two dots, one filled in riley's colour, riley's name and avatar, with \"Game 3 · Best of 3\" in small grey words beside it: no digits, a dot for each game a player needs.") { PillC(it) }

    // LOB-284 (mockup, owner 2026-12-23): option C, dark
    @Test fun optionCDark() = shot(dark = true, "c-dark",
        "Option C: the compact pill, dark (a mockup only): the same pill in dark teal on the dark lobby, You's and riley's dots each one filled in the player's colour and one hollow, and \"Game 3 · Best of 3\" beside it in small grey words.") { PillC(it) }

    /** The top of the game's lobby with [board] in the score line's place, in light or [dark] colours, captured as [name]. */
    private fun shot(dark: Boolean, name: String, caption: String, board: @Composable (Boolean) -> Unit) {
        compose.setContent { MockTheme(dark) { NoRipples { GameTop { board(dark) } } } }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/scoreboard-options/$name.png", caption)
    }

    /** The app's light screen colours ([ScreenTheme]), or ([dark]) the same type and shapes in dark colours. */
    @Composable
    private fun MockTheme(dark: Boolean, content: @Composable () -> Unit) = ScreenTheme {
        if (!dark) content()
        else MaterialTheme(colorScheme = DarkScreen, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content)
    }

    private val DarkScreen = darkColorScheme(primary = Color(0xff5fc9bf), onPrimary = Color(0xff00332f),
        primaryContainer = Color(0xff1b3633), onPrimaryContainer = Color(0xffc4ece6), secondaryContainer = Color(0xff1b3633),
        background = Color(0xff0f1619), surface = Color(0xff172125), surfaceContainer = Color(0xff172125),
        surfaceContainerLow = Color(0xff172125), surfaceVariant = Color(0xff0f1619), onSurface = Color(0xffe2ebee),
        onBackground = Color(0xffe2ebee), onSurfaceVariant = Color(0xff9aaeb6), outline = Color(0xff4b5e64),
        outlineVariant = Color(0xff2a383d), error = Color(0xffff8a80))

    /** The lobby's top as a phone shows it: the header with the game's name, the Lobby and History tabs, the status line, then
     * [board] where the score line is, and the top of the first player's card. */
    @Composable
    private fun GameTop(board: @Composable () -> Unit) {
        // A surface, so text without a colour of its own takes the screen's (as the app's screens draw it)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Column {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column {
                    ScreenHeader("Cube night #2", navigation = {}, navigationDot = null) {
                        IconButton({}, Modifier.size(48.dp)) { EntryIcon("Game chat", "chat") }
                    }
                    TabRow(0, containerColor = MaterialTheme.colorScheme.surface) {
                        Tab(true, {}, text = { Text("Lobby") })
                        Tab(false, {}, text = { Text("History") })
                    }
                }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Preparing · Created 20 Dec 2026", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                board()
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Avatar(match.you)
                        Text(match.you.username, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Icon(screenIcon("pending"), null, Modifier.size(18.dp), tint = Color(0xffa16f26))
                        Text("Not ready", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } }
    }

    /** The amber of lit digits and their unlit segments' dim glow. */
    private val Lit = Color(0xffffb21a)
    private val Unlit = Color(0xff3a2a0c)

    /** Option A: a board with a row for each player, the games won in lit digits on black tiles, the game and match length at its
     * right end. */
    @Composable
    private fun BoardA(dark: Boolean) {
        val board = if (dark) Color(0xff05090b) else Color.White
        val edge = if (dark) Color(0xff33434a) else ScreenBorder
        val label = if (dark) Color(0xffc9d6db) else MaterialTheme.colorScheme.onSurface
        val small = if (dark) Color(0xff8fa3ab) else MaterialTheme.colorScheme.onSurfaceVariant
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(10.dp)).background(board)
            .border(1.dp, edge, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics { contentDescription = match.words }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((who, won) in listOf(match.you to match.yours, match.them to match.theirs)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(avatarColor(who.accountId)))
                        Spacer(Modifier.width(10.dp))
                        Text(if (who == match.you) "YOU" else who.username.uppercase(), Modifier.weight(1f),
                            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp, color = label), maxLines = 1)
                        LitTile(won, Modifier.size(46.dp, 52.dp))
                    }
                }
            }
            Box(Modifier.padding(horizontal = 14.dp).width(1.dp).fillMaxHeight().background(edge))
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("GAME", style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = small))
                LitTile(match.game, Modifier.size(38.dp, 44.dp))
                Text("BEST OF ${match.bestOf}", style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = small))
            }
        }
    }

    /** One number as lit seven-segment digits on a black tile. */
    @Composable
    private fun LitTile(number: Int, modifier: Modifier) {
        Box(modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xff0b0d0e)).border(1.dp, Color(0xff23292c), RoundedCornerShape(6.dp))
            .padding(horizontal = 9.dp, vertical = 8.dp)) {
            val digits = number.toString()
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (digit in digits) Canvas(Modifier.weight(1f).fillMaxHeight()) { segmentDigit(digit.digitToInt(), Lit, Unlit) }
            }
        }
    }

    /** A digit's seven segments (a top, b top right, c bottom right, d bottom, e bottom left, f top left, g middle). */
    private val segments = listOf("abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcdfg")

    /** [digit] in seven segments filling this canvas: its lit ones in [on], the others in [off]. */
    private fun DrawScope.segmentDigit(digit: Int, on: Color, off: Color) {
        val w = size.width
        val h = size.height
        val t = w * .22f
        val g = t * .18f
        fun horizontal(y: Float) = Path().apply {
            moveTo(g + t * .5f, y); lineTo(g + t, y - t / 2); lineTo(w - g - t, y - t / 2); lineTo(w - g - t * .5f, y)
            lineTo(w - g - t, y + t / 2); lineTo(g + t, y + t / 2); close()
        }
        fun vertical(x: Float, top: Float, bottom: Float) = Path().apply {
            moveTo(x, top + g); lineTo(x + t / 2, top + g + t / 2); lineTo(x + t / 2, bottom - g - t / 2); lineTo(x, bottom - g)
            lineTo(x - t / 2, bottom - g - t / 2); lineTo(x - t / 2, top + g + t / 2); close()
        }
        val paths = mapOf('a' to horizontal(t / 2), 'g' to horizontal(h / 2), 'd' to horizontal(h - t / 2),
            'f' to vertical(t / 2, t / 2, h / 2), 'b' to vertical(w - t / 2, t / 2, h / 2),
            'e' to vertical(t / 2, h / 2, h - t / 2), 'c' to vertical(w - t / 2, h / 2, h - t / 2))
        val lit = segments[digit]
        for ((segment, path) in paths) drawPath(path, if (segment in lit) on else off)
    }

    /** Option B: one bar, the players at its ends edged in their colours, the score in big digits in its middle, the game and
     * match length on a tab under it. */
    @Composable
    private fun BarB(dark: Boolean) {
        val bar = if (dark) Color(0xff1d292d) else MaterialTheme.colorScheme.surface
        val edge = if (dark) Color(0xff33434a) else ScreenBorder
        val box = if (dark) Color(0xff05090b) else MaterialTheme.colorScheme.primary
        val boxEdge = MaterialTheme.colorScheme.primary
        Box(Modifier.fillMaxWidth().semantics { contentDescription = match.words }, contentAlignment = Alignment.TopCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(bar)
                    .border(1.dp, edge, RoundedCornerShape(12.dp)), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(6.dp).fillMaxHeight().background(avatarColor(match.you.accountId)))
                    Row(Modifier.weight(1f).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(match.you, size = 30.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("You", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    }
                    Box(Modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).background(box).border(1.5.dp, boxEdge, RoundedCornerShape(8.dp))
                        .padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                        Text("${match.yours} – ${match.theirs}", style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Black,
                            color = Color.White, fontFeatureSettings = "tnum"))
                    }
                    Row(Modifier.weight(1f).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End) {
                        Text(match.them.username, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Spacer(Modifier.width(8.dp))
                        Avatar(match.them, size = 30.dp)
                    }
                    Box(Modifier.width(6.dp).fillMaxHeight().background(avatarColor(match.them.accountId)))
                }
                Surface(Modifier.offset(y = (-1).dp), shape = RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp),
                    color = bar, border = BorderStroke(1.dp, edge)) {
                    Text("Game ${match.game} · Best of ${match.bestOf}", Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    /** Option C: a small pill, each player's name with a dot for each game they need, filled in their colour for each won, the
     * game and match length in small words beside it. */
    @Composable
    private fun PillC(dark: Boolean) {
        val hollow = if (dark) Color(0xff6f8a88) else Color(0xff8fb3ad)
        Row(Modifier.fillMaxWidth().semantics { contentDescription = match.words }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.height(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Avatar(match.you, size = 22.dp)
                Text("You", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Dots(match.yours, match.needed, avatarColor(match.you.accountId), hollow, wonFirst = true)
                Box(Modifier.padding(horizontal = 2.dp).size(width = 1.dp, height = 16.dp).background(hollow))
                Dots(match.theirs, match.needed, avatarColor(match.them.accountId), hollow, wonFirst = false)
                Text(match.them.username, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Avatar(match.them, size = 22.dp)
            }
            Text("Game ${match.game} · Best of ${match.bestOf}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    /** [needed] dots, [won] of them filled in [color] nearest the player's name (first, [wonFirst], for the left player's), the rest
     * hollow. */
    @Composable
    private fun Dots(won: Int, needed: Int, color: Color, hollow: Color, wonFirst: Boolean) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val filled = List(needed) { it < won }.let { if (wonFirst) it else it.reversed() }
            for (on in filled) Box(Modifier.size(11.dp).clip(CircleShape).then(
                if (on) Modifier.background(color) else Modifier.border(1.5.dp, hollow, CircleShape)))
        }
    }
}
