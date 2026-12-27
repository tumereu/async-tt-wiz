package org.asyncttwiz.android

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** TBL-250: a border of the battlefields' window, with [where] what lies past it is, in words. */
sealed interface WindowSide {
    val where: String
    data object Left : WindowSide { override val where get() = "to the left" }
    data object Right : WindowSide { override val where get() = "to the right" }
    data object Top : WindowSide { override val where get() = "above" }
    data object Bottom : WindowSide { override val where get() = "below" }
}

/** TBL-250: a [card] the viewer can pick now and every place it is drawn in on the battlefields (its own, its combat copy), dp. */
data class ChoicePlaces(val card: String, val places: List<TableBounds>) {
    fun moved(dx: Float, dy: Float) = if (dx == 0f && dy == 0f) this
        else copy(places = places.map { it.copy(x = it.x + dx, y = it.y + dy) })
}

/** TBL-250: the cards [picks] (by id) that lie on this scene's battlefields, where it draws them; what lies elsewhere (a player, a
 * pile, the Stack, a hand) is never out of the battlefields' view. */
fun TableScene.choicePlaces(picks: Set<String>): List<ChoicePlaces> {
    if (picks.isEmpty()) return emptyList()
    val places = LinkedHashMap<String, MutableList<TableBounds>>()
    for (item in items) {
        val copy = item.viewport == "combat"
        if (item.leaving || !copy && !item.battlefieldCard) continue
        val card = (if (copy) item.sourceId else item.cardId) ?: continue
        if (card in picks) places.getOrPut(card) { mutableListOf() } += item.bounds
    }
    return places.map { (card, at) -> ChoicePlaces(card, at) }
}

/**
 * TBL-250: the glow at one border of the window: [count] cards to pick lie out of view past it. It runs along [lines] (each a
 * stretch of the border, without width or height across it), its count by the middle of the longest, [badge]. [scale]: how much
 * larger than the phone's it is drawn ([ChoiceWindow]). [around]: the other edges of the panel some of them lie behind.
 */
data class BorderGlow(val side: WindowSide, val count: Int, val lines: List<TableBounds>, val badge: TablePoint, val scale: Float = 1f,
    val around: List<PanelEdge> = emptyList())

/** TBL-250 (owner, 2026-12-25): an edge of a panel cards to pick lie behind, along [line]: the glow leaves it into the table as it would
 * a window border on [side] (a panel's left edge is a right border of what is free beside it). */
data class PanelEdge(val side: WindowSide, val line: TableBounds)

/**
 * TBL-250, SYS-212 (owner, 2026-12-24): the battlefields' window: where on the table (dp) a battlefield card is in view. [bounds]:
 * the battlefields' room; [panel]: the Automatum panel or bar open over it (null while its eye hides it), whose top edge is the
 * window's bottom border where it stands; [covers]: what else always lies over the battlefields (the Stack, on the desktop table
 * the seat headers). [cardHeight]: a battlefield card's height now: a panel narrower than the window with less room than that
 * above it (a tall one in landscape) stands beside the window instead, its right edge the window's left border. [scale]: how much
 * larger than the phone's its glows are drawn (TBL-168: on the desktop table as much as the panels they stand by, WEB-019).
 */
class ChoiceWindow(val bounds: TableBounds, val panel: TableBounds? = null, val covers: List<TableBounds> = emptyList(),
    cardHeight: Float = 0f, private val scale: Float = 1f) {
    /** How deep the glow reaches into the window. */
    private val depth = GLOW_DEPTH * scale
    /** The panel stands at the window's left, not under it. */
    private val beside = panel != null && panel.x <= bounds.x && panel.right < bounds.right && panel.y - bounds.y < cardHeight
    private val left = if (beside && panel != null) panel.right else bounds.x
    /** What is free of the panel and the covers, in pieces that don't overlap. */
    private val free: List<TableBounds> = (listOfNotNull(panel) + covers).fold(listOf(bounds)) { parts, over -> parts.flatMap { it.subtract(over) } }

    /** How much of [b] is in view, 0 to 1. */
    fun share(b: TableBounds): Float = share(b.x, b.y, b.width, b.height)
    private fun share(x: Float, y: Float, width: Float, height: Float): Float {
        if (width <= 0f || height <= 0f) return 0f
        var area = 0f
        for (i in free.indices) {
            val f = free[i]
            val w = minOf(x + width, f.right) - maxOf(x, f.x)
            val h = minOf(y + height, f.bottom) - maxOf(y, f.y)
            if (w > 0f && h > 0f) area += w * h
        }
        return area / (width * height)
    }
    /** How much of [choice] is in view with the table's content moved [dx], [dy] from here, of the place it is drawn in that shows
     * most; [room]: with that much around it. */
    private fun shown(choice: ChoicePlaces, dx: Float, dy: Float, room: Float = 0f): Float {
        var most = 0f
        for (i in choice.places.indices) {
            val b = choice.places[i]
            most = maxOf(most, share(b.x + dx - room, b.y + dy - room, b.width + 2 * room, b.height + 2 * room))
        }
        return most
    }
    /** A card is in view while at least half of it is, in any of the places it is drawn in. */
    fun shows(choice: ChoicePlaces): Boolean = shown(choice, 0f, 0f) >= IN_VIEW

    /** The window's bottom border at [x]: the panel's top edge where it stands. */
    private fun bottomAt(x: Float): Float =
        if (panel != null && !beside && x.coerceIn(bounds.x, bounds.right) in panel.x..panel.right) panel.y else bounds.bottom

    /** WEB-080, TBL-250: the panel floats (a centred overlay on the desktop table), with room for a glow between it and the window's own bottom border. */
    private val floats = panel != null && !beside && bounds.bottom - panel.bottom >= depth
    /** [b] lies further down than the floating panel. */
    private fun belowPanel(b: TableBounds): Boolean = floats && panel != null && b.center.y >= panel.bottom

    /** The border [b] reaches furthest past, and how far (not past any: 0 or less). */
    private fun past(b: TableBounds): Pair<WindowSide, Float> = listOf(WindowSide.Bottom to b.bottom - (if (belowPanel(b)) bounds.bottom else bottomAt(b.center.x)),
        WindowSide.Top to bounds.y - b.y, WindowSide.Left to left - b.x, WindowSide.Right to b.right - bounds.right).maxBy { it.second }

    /** The border [b], a card out of view, lies past: the one it reaches furthest past; under a cover, the one next to that. */
    fun sideOf(b: TableBounds): WindowSide {
        val (side, far) = past(b)
        if (far > 0f) return side
        val over = covers.maxByOrNull { c -> c.intersection(b)?.let { it.width * it.height } ?: 0f } ?: return side
        return listOf(WindowSide.Top to over.y - bounds.y, WindowSide.Bottom to bottomAt(over.center.x) - over.bottom,
            WindowSide.Right to bounds.right - over.right, WindowSide.Left to over.x - left).minBy { it.second }.first
    }

    /** TBL-250: the cards of [choices] out of view, each where it lies nearest to the window, by the border it lies past. */
    fun hidden(choices: List<ChoicePlaces>): Map<WindowSide, List<TableBounds>> =
        choices.filterNot(::shows).map { choice -> choice.places.minBy { past(it).second } }.groupBy(::sideOf)

    /** TBL-250: the glows at the window's borders toward the cards of [choices] out of view, one for each side they lie on; none
     * while a panel leaves the window no room to glow in. */
    fun glows(choices: List<ChoicePlaces>): List<BorderGlow> = hidden(choices).mapNotNull { (side, cards) ->
        // The bottom border is in stretches (the panel's top edge, the window's own beside it): those with cards past them glow
        val stretches = stretches(side)
        fun across(b: TableBounds, line: TableBounds) = line.width > 0f && b.center.x.coerceIn(bounds.x, bounds.right) in line.x..line.right
        val by = cards.groupingBy { b -> stretches.indexOfFirst { across(b, it) && !(belowPanel(b) && ofPanel(side, it)) }.coerceAtLeast(0) }.eachCount()
        val lines = by.keys.sorted().associateWith { clear(side, stretches[it]) }
        val badge = lines.getValue(lines.keys.maxBy { by.getValue(it) }).maxBy { maxOf(it.width, it.height) }.center
        val room = if (side == WindowSide.Top || side == WindowSide.Bottom) (if (floats && badge.y == bounds.bottom) badge.y else bottomAt(badge.x)) - bounds.y else lines.values.flatten().maxOf { it.height }
        if (room < depth) null else BorderGlow(side, cards.size, lines.values.flatten(), badge, scale,
            if (panel != null && lines.keys.any { ofPanel(side, stretches[it]) } && cards.any { it.intersection(panel) != null }) around(panel) else emptyList())
    }

    /** Whether [stretch] of the border on [side] is the panel's own edge. */
    private fun ofPanel(side: WindowSide, stretch: TableBounds): Boolean = panel != null &&
        if (beside) side == WindowSide.Left else side == WindowSide.Bottom && stretch.y == panel.y

    /** TBL-250 (owner, 2026-12-25: "from every side of the panel"): the edges of [panel] besides the one that is the window's border, each
     * where the table shows beside it as deep as the glow reaches, without what a cover lies on. */
    private fun around(panel: TableBounds): List<PanelEdge> {
        val from = maxOf(panel.x, bounds.x); val to = minOf(panel.right, bounds.right)
        val top = maxOf(panel.y, bounds.y); val end = minOf(panel.bottom, bounds.bottom)
        return listOfNotNull(
            PanelEdge(WindowSide.Bottom, TableBounds(from, top, to - from, 0f)).takeIf { beside && panel.y - bounds.y >= depth },
            PanelEdge(WindowSide.Right, TableBounds(from, top, 0f, end - top)).takeIf { !beside && panel.x - bounds.x >= depth },
            PanelEdge(WindowSide.Left, TableBounds(to, top, 0f, end - top)).takeIf { !beside && bounds.right - panel.right >= depth },
            PanelEdge(WindowSide.Top, TableBounds(from, end, to - from, 0f)).takeIf { bounds.bottom - panel.bottom >= depth },
        ).flatMap { edge -> clear(edge.side, edge.line, whole = false).map { edge.copy(line = it) } }
    }

    /** The stretches of the border on [side]. */
    private fun stretches(side: WindowSide): List<TableBounds> = when (side) {
        WindowSide.Left -> listOf(TableBounds(left, bounds.y, 0f, (if (beside) bounds.bottom else bottomAt(left)) - bounds.y))
        WindowSide.Right -> listOf(TableBounds(bounds.right, bounds.y, 0f, bottomAt(bounds.right) - bounds.y))
        WindowSide.Top -> listOf(TableBounds(left, bounds.y, bounds.right - left, 0f))
        WindowSide.Bottom -> if (panel == null || beside) listOf(TableBounds(left, bounds.bottom, bounds.right - left, 0f)) else {
            val from = panel.x.coerceIn(bounds.x, bounds.right); val to = panel.right.coerceIn(bounds.x, bounds.right)
            listOf(TableBounds(bounds.x, bounds.bottom, from - bounds.x, 0f), TableBounds(from, panel.y, to - from, 0f),
                TableBounds(to, bounds.bottom, bounds.right - to, 0f), TableBounds(from, bounds.bottom, if (floats) to - from else 0f, 0f)).filter { it.width > 0f }
        }
    }

    /** [line] of the border on [side] without what a cover lies on; with [whole], whole when they leave nothing of it. */
    private fun clear(side: WindowSide, line: TableBounds, whole: Boolean = true): List<TableBounds> {
        val across = side == WindowSide.Top || side == WindowSide.Bottom
        // As deep as the glow reaches into the window
        val band = when (side) {
            WindowSide.Left -> line.copy(width = depth)
            WindowSide.Right -> line.copy(x = line.x - depth, width = depth)
            WindowSide.Top -> line.copy(height = depth)
            WindowSide.Bottom -> line.copy(y = line.y - depth, height = depth)
        }
        var parts = listOf(line)
        for (cover in covers) {
            val over = cover.intersection(band) ?: continue
            parts = parts.flatMap { part ->
                if (across) listOf(part.copy(width = minOf(part.right, over.x) - part.x),
                    maxOf(part.x, over.right).let { part.copy(x = it, width = part.right - it) })
                else listOf(part.copy(height = minOf(part.bottom, over.y) - part.y),
                    maxOf(part.y, over.bottom).let { part.copy(y = it, height = part.bottom - it) })
            }.filter { it.width > 0f || it.height > 0f }
        }
        return parts.ifEmpty { if (whole) listOf(line) else emptyList() }
    }

    /**
     * SYS-212 (owner, 2026-12-24): where the table pans to by itself from [camera] so that as many of [choices] out of view as can be
     * come into view, with every one in view now staying in view; null when none is out of view or none can be brought in. Of the
     * pans showing as many, those showing the most of them (each whole, [MARGIN] from the border, where it can be), and of these the
     * smallest. [world] bounds it (the usual bounds and an open panel's room, SYS-150); the zoom stays. [choices] lie where
     * [camera] has them.
     */
    fun cameraShowing(choices: List<ChoicePlaces>, world: TableWorld, camera: TableCamera): TableCamera? {
        val (seen, out) = choices.partition(::shows)
        if (out.isEmpty() || free.isEmpty()) return null
        val zoom = camera.zoom
        // How far the table's content may move on the screen, sideways and up or down: the moves that alone leave each one in view now
        // within the window and bring one out of view within it (the rest are left out here, as a large board has thousands)
        fun moves(start: (TableBounds) -> Float, end: (TableBounds) -> Float, bounded: (Float) -> Float): List<Float> {
            val least = free.minOf(start); val most = free.maxOf(end)
            fun within(choice: ChoicePlaces, by: Float) = choice.places.any { b ->
                minOf(end(b) + by, most) - maxOf(start(b) + by, least) >= (end(b) - start(b)) * IN_VIEW }
            return shifts(choices.flatMap { it.places }.map { Pair(start(it), end(it)) }, free.map(start), free.map(end), bounded)
                .filter { by -> seen.all { within(it, by) } && out.any { within(it, by) } }
        }
        val across = moves({ it.x }, { it.right }) { dx -> (camera.x - world.clamp(camera.copy(x = camera.x - dx / zoom)).x) * zoom }
        val along = moves({ it.y }, { it.bottom }) { dy -> (camera.y - world.clamp(camera.copy(y = camera.y - dy / zoom)).y) * zoom }
        val now = seen.map { shown(it, 0f, 0f, MARGIN) }
        val whole = out.size + now.sum()
        class Pan(val dx: Float, val dy: Float, val length: Float, val sum: Float)
        val good = ArrayList<Pan>()
        var brought = 1
        // The length of the smallest pan found that shows every one of them whole: no longer one is better
        var enough = Float.MAX_VALUE
        for (dx in across) {
            if (abs(dx) >= enough) break
            for (dy in along) {
                val length = hypot(dx, dy)
                if (length >= enough) break
                var count = 0
                for (i in out.indices) {
                    if (shown(out[i], dx, dy) >= IN_VIEW) count++
                    if (count + out.size - 1 - i < brought) break
                }
                if (count < brought || seen.any { shown(it, dx, dy) < IN_VIEW }) continue
                var sum = 0f
                for (choice in out) if (shown(choice, dx, dy) >= IN_VIEW) sum += shown(choice, dx, dy, MARGIN)
                // One in view now counts for what it loses, never for more of it showing
                for (i in seen.indices) sum += minOf(now[i], shown(seen[i], dx, dy, MARGIN))
                if (count > brought) { brought = count; good.clear() }
                if (good.none { it.sum >= sum && it.length <= length }) {
                    good.removeAll { it.sum <= sum && it.length >= length }
                    good += Pan(dx, dy, length, sum)
                }
                if (count == out.size && sum >= whole - SAME) enough = length
            }
        }
        val most = good.maxOfOrNull { it.sum } ?: return null
        val pan = good.filter { it.sum >= most - SAME }.minBy { it.length }
        return world.clamp(TableCamera(camera.x - pan.dx / zoom, camera.y - pan.dy / zoom, zoom))
    }

    /**
     * The moves along one axis worth trying (dp, the smallest first): those that put a card's edge ([MARGIN] off) or its middle on a
     * border of what is free, each as far as [bounded] lets it; [spans]: where the cards begin and end, [starts] and [ends]: where
     * the free pieces do. Those a quarter of a dp apart are one.
     */
    private fun shifts(spans: List<Pair<Float, Float>>, starts: List<Float>, ends: List<Float>, bounded: (Float) -> Float): List<Float> {
        val tried = HashMap<Int, Float>()
        fun consider(shift: Float) { val b = bounded(shift); tried.getOrPut((b * 4).roundToInt()) { b } }
        consider(0f)
        for ((from, to) in spans.distinct()) {
            for (edge in starts.distinct()) { consider(edge - from + MARGIN); consider(edge - (from + to) / 2 + HAIR) }
            for (edge in ends.distinct()) { consider(edge - to - MARGIN); consider(edge - (from + to) / 2 - HAIR) }
        }
        return tried.values.sortedBy { abs(it) }
    }

    companion object {
        /** How much of a card shows at least while it is in view: half, but for rounding. */
        private const val IN_VIEW = .499f
        /** How far (dp) past its middle a card is brought in where it can't be shown whole. */
        private const val HAIR = .5f
        /** The room (dp) a card brought into view keeps from the window's border, for its violet frame. */
        const val MARGIN = 6f
        /** Pans whose cards show as much but for this much of one card count alike: the smaller is taken. */
        private const val SAME = .02f
        /** TBL-250: how deep (dp, at the phone's size) the glow reaches into the window from its border. */
        const val GLOW_DEPTH = 26f

        /** The window of [scene] with [open] (where the open panels and bars not hidden with their eye stand) over it; null before
         * the table has a world to pan. */
        fun of(scene: TableScene, open: List<TableBounds>): ChoiceWindow? {
            val world = scene.world ?: return null
            val room = world.visibleViewport; val clear = world.clearOfHands
            // WEB-015: on the desktop table above what floats over the battlefields' bottom
            val bottom = if (scene.desktop) world.viewport.bottom else clear.bottom
            val bounds = TableBounds(room.x, clear.y, room.width, bottom - clear.y)
            val panel = open.minByOrNull { it.y }
            val covers = open.filter { it != panel } + listOfNotNull(scene.stackRegion) + scene.floats.map { it.first }
            return ChoiceWindow(bounds, panel?.takeIf { it.intersection(bounds) != null }, covers.filter { it.intersection(bounds) != null }, scene.cardHeight,
                scale = if (scene.desktop) DesktopTable.UI_SCALE else 1f)
        }
    }
}
