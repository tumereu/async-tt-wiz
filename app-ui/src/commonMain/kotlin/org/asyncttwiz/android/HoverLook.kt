package org.asyncttwiz.android

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * WEB-139: how a control or a card the mouse is over shows it can be clicked, beside the hand pointer (WEB-058). Material's
 * own buttons, chips, menu entries and the app's `clickable` controls show it by themselves (Material's hover state layer);
 * these looks are for the app's own controls and cards whose gestures bypass it.
 */
sealed interface HoverLook {
    /** A control (a button, a chip, a toggle): a faint layer of its ink ([ink], else the content colour where it lies) over
     * it, inside [shape], as Material's own controls show hover. */
    data class Tint(val ink: Color? = null, val shape: Shape = RectangleShape) : HoverLook

    /** A card: the light ring around it with its soft glow ([CardRing.Hover]), following its rounded corners ([radius], dp),
     * as the table's cards show it (WEB-140). */
    data class Outline(val shape: Shape = HoverCardShape, val radius: Float = CARD_RING_RADIUS) : HoverLook
}

/**
 * WEB-140 (prod report S2BBU5, owner 2026-11-29: "Hover/click border on cards in desktop is quite ugly. Looks almost like
 * placeholder graphics due to no rounded corners, smoothing etc."): the ring a desktop card shows, just outside its edge and
 * following its rounded corners, antialiased, with a soft glow outside it: light while the mouse is over it ([Hover]),
 * stronger once clicked or chosen ([Strong]). [width] and the glow's [spread] in dp; [ringAlpha] and [glowAlpha] how strongly
 * the ring and the glow's inner edge show of their ink.
 */
sealed class CardRing(val width: Float, val ringAlpha: Float, val glowAlpha: Float, val spread: Float) {
    data object Hover : CardRing(width = 1.5f, ringAlpha = .5f, glowAlpha = .16f, spread = 4f)
    data object Strong : CardRing(width = 2.5f, ringAlpha = .9f, glowAlpha = .3f, spread = 4.5f)
}

/** WEB-140: the ring's ink (choice: the app's dark ink, a glow like a soft shadow, so it shows on light and dark cards and on
 * every battlefield colour; a chosen panel card's in the Automatum violet, as before). */
val CardRingInk = MenuInk

/** WEB-140: the gap between a card's edge and its ring (dp). */
const val CARD_RING_GAP = 1f

/** WEB-140: the corner radius of a choice's or panel's card (dp), which its ring follows ([cardShape]'s). */
const val CARD_RING_RADIUS = 2f

/** How far outside a card's edge its [ring] and glow reach at most (dp, at [scale]). */
fun cardRingReach(ring: CardRing, scale: Float = 1f): Float = (CARD_RING_GAP + ring.width + ring.spread) * scale

/**
 * WEB-140: draws [ring] in [ink] around the card [left], [top], [width] × [height] px whose corners are rounded [radius] px,
 * [density] px a dp; [scale] grows its gap and glow with a larger card (the desktop table's, [TableScene.glowScale]), never its
 * ring's width. The glow is drawn first, fading outward in steps, the ring over it.
 */
fun DrawScope.drawCardRing(left: Float, top: Float, width: Float, height: Float, radius: Float, ring: CardRing, ink: Color,
    density: Float, scale: Float = 1f) {
    val gap = CARD_RING_GAP * scale * density
    val stroke = ring.width * density
    val steps = 4
    val step = ring.spread * scale * density / steps
    // The glow: rings outside the ring, each fainter, the first at the ring's outer edge
    for (n in steps downTo 1) {
        val out = gap + stroke + step * (n - .5f)
        val alpha = ring.glowAlpha * (1f - (n - 1f) / steps) * (1f - (n - 1f) / steps)
        drawRoundRect(ink.copy(alpha = ink.alpha * alpha), Offset(left - out, top - out), Size(width + 2 * out, height + 2 * out),
            CornerRadius(radius + out), style = Stroke(step + .5f))
    }
    val middle = gap + stroke / 2
    drawRoundRect(ink.copy(alpha = ink.alpha * ring.ringAlpha), Offset(left - middle, top - middle),
        Size(width + 2 * middle, height + 2 * middle), CornerRadius(radius + middle), style = Stroke(stroke))
}

/** WEB-139: the hover layer's strength over a control, Material's hovered state layer (8 %); the app's pressed one is 16 %. */
const val HOVER_TINT_ALPHA = .08f

/** A card's shape for its hover look (its ring follows [HoverLook.Outline.radius]). */
val HoverCardShape = RoundedCornerShape(4.dp)

/**
 * WEB-139, WEB-140: while a mouse is over this (and it is [enabled]), [look] is drawn over it; a touch or a pen never shows
 * it, so the phone and touch screens look as before. Nothing else changes: its gestures, semantics and size stay its own.
 */
fun Modifier.hoverLook(look: HoverLook = HoverLook.Tint(), enabled: Boolean = true): Modifier =
    this then HoverLookElement(look, enabled)

private data class HoverLookElement(val look: HoverLook, val enabled: Boolean) : ModifierNodeElement<HoverLookNode>() {
    override fun create() = HoverLookNode(look, enabled)
    override fun update(node: HoverLookNode) {
        if (node.look != look || node.enabled != enabled) {
            node.look = look; node.enabled = enabled
            node.invalidateDraw()
        }
    }
}

private class HoverLookNode(var look: HoverLook, var enabled: Boolean) : Modifier.Node(), PointerInputModifierNode,
    DrawModifierNode, CompositionLocalConsumerModifierNode {
    private var hovered = false

    // Only watches, never consumes. It doesn't share input with the siblings under it either: that would hand a touch on this
    // control to whatever lies beneath it too (a timeline chip's tap reached the strip's other chips, merge gate 2026-11-21)

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Main) return
        if (pointerEvent.changes.none { it.type == PointerType.Mouse }) return
        when (pointerEvent.type) {
            PointerEventType.Enter -> show(true)
            PointerEventType.Exit -> show(false)
        }
    }

    override fun onCancelPointerInput() = show(false)

    override fun onDetach() { hovered = false }

    private fun show(over: Boolean) {
        if (over == hovered) return
        hovered = over
        if (isAttached) invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (!hovered || !enabled) return
        when (val shown = look) {
            is HoverLook.Tint -> {
                val ink = shown.ink ?: currentValueOf(LocalContentColor)
                drawOutline(shown.shape.createOutline(size, layoutDirection, this), ink.copy(alpha = ink.alpha * HOVER_TINT_ALPHA))
            }
            // WEB-140 (prod report S2BBU5): the light ring with its glow, just outside the card's rounded edge
            is HoverLook.Outline -> drawCardRing(0f, 0f, size.width, size.height, shown.radius.dp.toPx(), CardRing.Hover, CardRingInk,
                density)
        }
    }
}
