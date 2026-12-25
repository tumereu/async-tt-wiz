package org.asyncttwiz.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.asyncttwiz.protocol.CardDefinition
import org.asyncttwiz.protocol.DeckJson
import org.asyncttwiz.protocol.DefinitionFace
import org.asyncttwiz.protocol.SubmittedDefinition
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * SYS-072 (push review 2026-12-24): a token printing of two halves, as two-Role tokens are: the upper half's art and, upside down, the lower
 * half's. The provider's one art crop of it is the upper half's, so a token on the lower half was drawn small with the other one's art,
 * upside down. The printed card here is invented: the upper half's art red, the lower half's blue, each pale above and dark below with an
 * arrow pointing up.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class TokenHalvesTest {
    @get:Rule val compose = createComposeRule()

    private val printing = placeholderPrinting("Ember Crown // Frost Crown")

    private fun half(name: String, side: String) = CardDefinition(name, listOf(DefinitionFace(side, name, typeLine = "Token Enchantment — Aura",
        scryfallId = printing, sourceData = """{"name":"Ember Crown // Frost Crown","faceName":"$name","layout":"flip","side":"$side"""" +
            (if (side == "b") ""","turned":true}""" else "}"))), token = true).let { SubmittedDefinition(DeckJson.digest(it), it) }

    private fun art(canvas: Canvas, box: RectF, sky: Long, ground: Long) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = sky.toInt()
        canvas.drawRect(box, paint)
        paint.color = ground.toInt()
        canvas.drawRect(box.left, box.centerY(), box.right, box.bottom, paint)
        paint.color = 0xffffffff.toInt()
        val wide = box.height() * .13f
        canvas.drawPath(Path().apply {
            moveTo(box.centerX(), box.top + box.height() * .25f)
            lineTo(box.centerX() + wide, box.top + box.height() * .45f)
            lineTo(box.centerX() - wide, box.top + box.height() * .45f)
            close()
        }, paint)
        canvas.drawRect(box.centerX() - wide * .4f, box.top + box.height() * .45f, box.centerX() + wide * .4f, box.top + box.height() * .75f, paint)
    }

    private fun upper(canvas: Canvas, box: RectF) = art(canvas, box, 0xfff2b8a4, 0xff6b2411)

    private val crop: Bitmap by lazy { Bitmap.createBitmap(626, 457, Bitmap.Config.ARGB_8888).also { upper(Canvas(it), RectF(0f, 0f, 626f, 457f)) } }

    private val printed: Bitmap by lazy { Bitmap.createBitmap(488, 680, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xffd9d3c5.toInt())
        upper(canvas, RectF(28f, 107f, 185f, 325f))
        val lower = assertNotNull(assertNotNull(half("Frost Crown", "b").definition.faces.single().tableArtwork(0)).smallPart)
            .let { RectF(it.left * 488, it.top * 680, it.right * 488, it.bottom * 680) }
        canvas.rotate(180f, lower.centerX(), lower.centerY())
        art(canvas, lower, 0xffa9cdf4, 0xff153a68)
    } }

    // SYS-072: each half's token shows its own art, upright, on the table and as a panel's card
    @Test fun eachHalfOfATokenPrintingShowsItsOwnArtUpright() {
        PlaceholderArtwork.install(ApplicationProvider.getApplicationContext()) { if (it.size == "art_crop") crop else printed }
        val halves = listOf(half("Ember Crown", "a"), half("Frost Crown", "b"))
        val initial = TableFixture.play(board = 2)
        val play = tableBoard(initial.copy(definitions = initial.definitions + halves, board = initial.board.copy(cards = initial.board.cards.map { card ->
            if (!card.containerId.endsWith("BATTLEFIELD")) card
            else halves[card.id.substringAfterLast('/').toInt()].let { card.copy(definition = it.digest, faceId = it.definition.faces.single().faceId, token = true) }
        })))
        compose.setContent { MaterialTheme { Column {
            Box(Modifier.size(412.dp, 740.dp)) { TableSurface(TableFixture.game, play, "a", false, Modifier.fillMaxSize(), connected = true) }
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (n in 0..1) ChoiceCardFace(choiceCard(play, "a", "panel/$n", "a/BATTLEFIELD/$n", true, "?"), Modifier.testTag("panel $n"))
            }
        } } }
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        fun check(what: String, bounds: Rect, red: Boolean) {
            fun at(height: Float) = Color(image.getPixel((bounds.left + bounds.width * .22f).roundToInt(), (bounds.top + bounds.height * height).roundToInt()))
            val sky = at(.4f)
            val ground = at(.64f)
            assertTrue(listOf(sky, ground).all { if (red) it.red > it.blue + .1f else it.blue > it.red + .1f }, "$what shows its own half's art: $sky above $ground")
            assertTrue(sky.luminance() > ground.luminance() + .2f, "$what's art is upright: $sky above $ground")
        }
        for ((n, submitted) in halves.withIndex()) {
            val name = submitted.definition.name
            val onTable = compose.onNode(hasContentDescription("$name, owner Alice", substring = true)).fetchSemanticsNode().boundsInRoot
            check("$name on the table", onTable, red = n == 0)
            check("$name on a panel's card", compose.onNodeWithTag("panel $n").fetchSemanticsNode().boundsInRoot, red = n == 0)
        }
        compose.onRoot().captureShot("$SCREENSHOTS/battlefield/token-halves.png",
            "Two tokens printed on the two halves of one card, the second one upside down on its lower half, on both battlefields and (bottom left) " +
                "as a panel's cards: Ember Crown shows the upper half's red art, Frost Crown the lower half's blue art, both upright.")
    }
}
