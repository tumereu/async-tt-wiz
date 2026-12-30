package org.asyncttwiz.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import org.asyncttwiz.protocol.*
import kotlinx.collections.immutable.toPersistentMap
import org.asyncttwiz.appui.toRadians

enum class HistoryMode { LIVE, PLAYBACK }
/** What the timeline transport is doing, for the table's centre text and corner flash. */
enum class TimelinePlaybackStatus { PLAYING, PAUSED, REWINDING }
data class HistoryPosition(val cursorId: String, val mode: HistoryMode = HistoryMode.LIVE,
    val playing: Boolean = false, val displayVersion: String)




data class HistoryAnimatedItem(val item: TableItem, val bounds: TableBounds, val alpha: Float)

/** Upright face dimensions never depend on the rotating footprint. */
data class TableCardTransform(val width: Float, val height: Float, val rotation: Float) {
    fun bounds(center: TablePoint): TableBounds {
        val radians = toRadians(rotation.toDouble())
        val c = kotlin.math.abs(kotlin.math.cos(radians)).toFloat()
        val s = kotlin.math.abs(kotlin.math.sin(radians)).toFloat()
        val w = width * c + height * s
        val h = height * c + width * s
        return TableBounds(center.x - w / 2, center.y - h / 2, w, h)
    }
    /** A rigid rotating face can be wider than either endpoint. Keep its entire AABB in the cell. */
    fun boundsInside(center: TablePoint, footprint: TableBounds): TableBounds {
        val b = bounds(center)
        return b.copy(x = b.x.coerceIn(footprint.x, footprint.right - b.width),
            y = b.y.coerceIn(footprint.y, footprint.bottom - b.height))
    }
}

fun TableItem.faceTransform(bounds: TableBounds = this.bounds) = cardTransform ?: TableCardTransform(
    if (tapped) bounds.height else bounds.width, if (tapped) bounds.width else bounds.height,
    if (tapped) 90f else 0f)

/** Receipts, count labels, ownership and disclosure metadata are not motion targets. A dock pile's members are:
 * they have no drawing of their own, so a move between two piles changes nothing else in the scene. */
// ZON-079: a card of the hand row from another zone animates as itself, apart from its pile's or panel's drawing
val TableItem.animationId get() = if (kind == TableItemKind.CARD && !fromElsewhere) "card/$cardId" else id
val TableScene.animationTargets get() = (items + stackProjections).associate { it.animationId to
    listOf(it.bounds, it.tapped, it.covered, it.faceId, it.cards.takeIf { _ -> it.dockPile }) }
private val TableItem.dockPile get() = kind == TableItemKind.PILE && zone in DOCK_PILE_ZONES

const val CARD_ROTATION_DURATION_MILLIS = 90
const val CARD_FLIP_DURATION_MILLIS = 350
const val CARD_FADE_DURATION_MILLIS = 350
const val LIBRARY_SHUFFLE_DURATION_MILLIS = 280
const val HAND_REFLOW_DURATION_MILLIS = 220
/** STK-006 (owner playtest 2026-11-15): how long a Stack entry that goes nowhere takes to rise and fade out as it leaves the
 * Stack, at Card move speed 1× (scaled by it, TBL-038). */
const val STACK_VANISH_MILLIS = 300
/** STK-006: how far it rises meanwhile, as a share of its height. */
const val STACK_VANISH_RISE = .3f
/** TBL-038 (playtest Q, owner 2026-11-29: "deaths read as deaths"): how long a card that died shows its death's marker where it
 * was before it flies to the graveyard, at Card move speed 1× (scaled by it). */
const val DEATH_MARK_MILLIS = 250
/** TBL-038: how much smaller the card grows meanwhile (8%). */
const val DEATH_MARK_SHRINK = .08f
/** TBL-038: the share of the marker over which its red wash rises to full. */
const val DEATH_MARK_RISE = .4f
/** TBL-038: the death's marker's red (the attack's red-orange family, darker). */
val DeathMarkRed = androidx.compose.ui.graphics.Color(0xffd32f2f)
private val DOCK_PILE_ZONES = setOf(PlayZone.LIBRARY, PlayZone.GRAVEYARD, PlayZone.EXILE)

/** The scene consumer samples these bounds for drawing AND hit testing/accessibility. No mutation waypoint queue. */
class HistorySceneAnimation(initial: TableScene) {
    var cardMoveSpeedDpPerMs: Float = DEFAULT_CARD_MOVE_SPEED
    private var sceneMoveSpeed = DEFAULT_CARD_MOVE_SPEED
    private var destination = initial
    private var start = initial.items.associate { it.animationId to HistoryAnimatedItem(it, it.bounds, 1f) }
    private var end = start
    /** CMB-001 (owner playtest 2026-11-11): the battlefields where they were when the scene was retargeted and where they go,
     * by owner: they move with their cards, so the combat band between them opens and closes with the cards' motion. */
    private var startFields = initial.fields.associate { it.owner to it.gridBounds }
    private var endFields = startFields
    var durationMillis: Int = MAX_CARD_MOVE_DURATION_MILLIS; private set
    fun remainingDurationMillis(progress: Float) =
        (durationMillis * (1f - progress.coerceIn(0f, 1f))).toInt().coerceAtLeast(1)
    var rotatingCardIds: Set<String> = emptySet(); private set
    private var flippingCardIds: Set<String> = emptySet()
    private var stackFlightIds: Set<String> = emptySet()
    /** STK-006: the Stack entries rising and fading out as they leave the Stack (or, taken back, falling and fading in). */
    private var vanishingIds: Set<String> = emptySet()
    /** TBL-038 (playtest Q): the cards that died, showing their death's marker before they fly to the graveyard. */
    private var dyingIds: Set<String> = emptySet()
    /** TBL-038: how long the death's marker shows at the scene's card move speed. */
    private fun deathMarkDuration() = kotlin.math.round(DEATH_MARK_MILLIS * DEFAULT_CARD_MOVE_SPEED / sceneMoveSpeed).toInt().coerceAtLeast(1)
    /** TBL-038: [a] at [scale] of its size about its centre, with its death's marker shown [mark] (0–1) far. */
    private fun marked(a: HistoryAnimatedItem, scale: Float, mark: Float): HistoryAnimatedItem {
        val b = a.bounds
        return HistoryAnimatedItem(a.item.copy(dying = mark, cardTransform = a.item.cardTransform?.let {
            it.copy(width = it.width * scale, height = it.height * scale) }),
            TableBounds(b.center.x - b.width * scale / 2, b.center.y - b.height * scale / 2, b.width * scale, b.height * scale), a.alpha)
    }
    /** STK-006: how long [vanishingIds] take at the scene's card move speed (TBL-038). */
    private fun vanishDuration() = kotlin.math.round(STACK_VANISH_MILLIS * DEFAULT_CARD_MOVE_SPEED / sceneMoveSpeed).toInt().coerceAtLeast(1)
    private var shufflingPileIds: Set<String> = emptySet()
    private var lastShuffleCursor: String? = null
    private var latestScene = initial
    private var latestItems = initial.items.associateBy { it.animationId }
    private fun rotationOnly(a: HistoryAnimatedItem, b: HistoryAnimatedItem): Boolean =
        a.item.kind == TableItemKind.CARD && a.item.faceTransform(a.bounds).rotation != b.item.faceTransform(b.bounds).rotation &&
            a.item.viewport == b.item.viewport && (a.item.footprint == b.item.footprint ||
            a.bounds.center == b.bounds.center || a.item.zone == PlayZone.HAND && b.item.zone == PlayZone.HAND &&
            a.item.footprint.x == b.item.footprint.x && a.item.footprint.center.y == b.item.footprint.center.y) &&
            a.item.faceTransform(a.bounds).let { from -> b.item.faceTransform(b.bounds).let { to -> from.width == to.width && from.height == to.height } }
    private fun flipping(a: HistoryAnimatedItem, b: HistoryAnimatedItem) = b.item.cardId in flippingCardIds ||
        a.item.covered != b.item.covered && a.item.viewport.startsWith("cardPanel/") && b.item.viewport == a.item.viewport
    // Retargeted flights already carry destination metadata, but have not joined the hand yet.
    private fun handReflow(a: HistoryAnimatedItem, b: HistoryAnimatedItem) =
        a.item.kind == TableItemKind.CARD && b.item.kind == TableItemKind.CARD &&
            !a.item.inTransit &&
            a.item.zone == PlayZone.HAND && b.item.zone == PlayZone.HAND && a.item.viewport == b.item.viewport
    private fun handReflowDuration() = kotlin.math.round(HAND_REFLOW_DURATION_MILLIS * DEFAULT_CARD_MOVE_SPEED / sceneMoveSpeed)
        .toInt().coerceAtLeast(1)
    private fun moveDuration(a: HistoryAnimatedItem, b: HistoryAnimatedItem): Int = when {
        a.bounds == b.bounds -> 0
        rotationOnly(a, b) -> CARD_ROTATION_DURATION_MILLIS
        handReflow(a, b) -> handReflowDuration()
        b.item.kind != TableItemKind.CARD -> MAX_CARD_MOVE_DURATION_MILLIS
        a.bounds.center == b.bounds.center -> MAX_CARD_MOVE_DURATION_MILLIS
        else -> cardMoveDurationMillis(kotlin.math.hypot(b.bounds.center.x - a.bounds.center.x,
            b.bounds.center.y - a.bounds.center.y), sceneMoveSpeed)
    }
    fun updateMetadata(target: TableScene) {
        if (target.animationTargets == destination.animationTargets) destination = target
    }
    /**
     * CMB-001, CMB-007 (owner playtest 2026-11-11): [presentation]'s battlefields at [progress]: each slides from where it was
     * to its place as its cards do (the same move curve over the same distance), so the combat band between them opens and
     * closes with them instead of jumping.
     */
    fun fields(progress: Float, presentation: TableScene = destination): List<TableField> {
        if (progress >= 1f) return presentation.fields
        val elapsed = progress.coerceIn(0f, 1f) * durationMillis
        val sceneProgress = (elapsed / MAX_CARD_MOVE_DURATION_MILLIS).coerceIn(0f, 1f)
        // TBL-238: cut to where the battlefields are seen, as the scene's own fields are
        val viewport = presentation.world?.visibleViewport
        return presentation.fields.map { field ->
            val to = field.gridBounds
            // Only its vertical place moves (its x and width follow the camera and the cards, which jump)
            val from = startFields[field.owner]?.let { to.copy(y = it.y) } ?: return@map field
            if (from.y == to.y) return@map field
            val t = cardMoveProgress(from, to, sceneProgress, MAX_CARD_MOVE_DURATION_MILLIS, sceneMoveSpeed)
            val grid = to.copy(y = from.y + (to.y - from.y) * t)
            field.copy(gridBounds = grid, bounds = viewport?.let { grid.intersection(it) ?: grid.copy(width = 0f, height = 0f) } ?: grid)
        }
    }
    fun frame(progress: Float, presentation: TableScene = destination): List<HistoryAnimatedItem> {
        val sceneProgress = progress.coerceIn(0f, 1f)
        val elapsed = sceneProgress * durationMillis
        if (presentation !== latestScene) {
            latestScene = presentation
            latestItems = presentation.items.associateBy { it.animationId }
        }
        return (end.keys + start.keys).map { id ->
            val from = start[id] ?: end.getValue(id).copy(alpha = 0f)
            val b = end[id] ?: start.getValue(id).copy(alpha = 0f)
            // TBL-038 (playtest Q): a card that died shows its death's marker where it was (a red wash, shrinking a little), then
            // flies to the graveyard from there
            val mark = if (id in dyingIds) deathMarkDuration() else 0
            if (mark > 0 && elapsed < mark) {
                val m = elapsed / mark
                return@map marked(from, 1f - DEATH_MARK_SHRINK * (1f - (1f - m) * (1f - m)), m)
            }
            val a = if (mark > 0) marked(from, 1f - DEATH_MARK_SHRINK, 1f) else from
            val local = elapsed - mark
            fun channel(duration: Int) = (local / duration).coerceIn(0f, 1f)
            // Most of a large board is stationary during a tap. Reuse its immutable drawings
            // instead of allocating transforms and copied items for every card on every frame.
            // STK-006 (owner playtest 2026-11-15): a Stack entry that goes nowhere rises a little and fades out where it is (taken
            // back, it falls back into place fading in), at the card move speed
            if (id in vanishingIds) {
                val v = channel(vanishDuration())
                val e = 1f - (1f - v) * (1f - v)
                return@map HistoryAnimatedItem((latestItems[id] ?: a.item).copy(inTransit = v < 1f),
                    a.bounds.copy(y = a.bounds.y + (b.bounds.y - a.bounds.y) * e), a.alpha + (b.alpha - a.alpha) * v)
            }
            if (a.bounds == b.bounds && a.alpha == b.alpha && a.item.tapped == b.item.tapped &&
                id !in shufflingPileIds && a.item.cardId !in flippingCardIds && a.item.covered == b.item.covered && a.item.faceTransform(a.bounds) == b.item.faceTransform(b.bounds)) {
                val shown = latestItems[id] ?: b.item
                return@map if (shown === b.item) b else HistoryAnimatedItem(shown, b.bounds, b.alpha)
            }
            val rotationProgress = channel(CARD_ROTATION_DURATION_MILLIS)
            val flipProgress = channel(CARD_FLIP_DURATION_MILLIS)
            val reflow = handReflow(a, b)
            val t = if (rotationOnly(a, b)) rotationProgress else if (reflow) {
                val t = channel(handReflowDuration())
                1f - (1f - t) * (1f - t)
            } else if (b.item.kind == TableItemKind.CARD)
                cardMoveProgress(a.bounds, b.bounds, channel(MAX_CARD_MOVE_DURATION_MILLIS), MAX_CARD_MOVE_DURATION_MILLIS, sceneMoveSpeed)
                else channel(MAX_CARD_MOVE_DURATION_MILLIS)
            fun mix(x: Float, y: Float) = x + (y - x) * t
            val flipping = flipping(a, b)
            val metadata = if (flipping && flipProgress < .5f) a.item else latestItems[id] ?: b.item
            // Real spells share the destination card's identity. While flying they still leave
            // the screen-fixed Stack, not the clipped Battlefield viewport they are entering.
            val shown = if (id in stackFlightIds && t < 1f) metadata.copy(zone = PlayZone.STACK, viewport = a.item.viewport)
                else metadata
            // A flying face cannot expose a Library top, including at the exact departure frame.
            val item = if (t < 1f && shown.kind == TableItemKind.CARD && a.bounds != b.bounds &&
                listOf(a.item, b.item).any { it.zone == PlayZone.LIBRARY && !it.viewport.startsWith("cardPanel/") })
                shown.copy(covered = true, artwork = null, value = "", corner = "",
                    typeIcon = "", label = "Covered card") else shown
            val face = if (item.kind == TableItemKind.CARD) {
                val from = a.item.faceTransform(a.bounds); val to = b.item.faceTransform(b.bounds)
                // ZON-001: a card of a fanned hand turns with the hand's reflow, as it slides
                TableCardTransform(mix(from.width, to.width), mix(from.height, to.height),
                    from.rotation + (to.rotation - from.rotation) * if (reflow) t else rotationProgress)
            } else null
            val bounds = when {
                t == 0f -> a.bounds
                t == 1f && (face == null || face.rotation == b.item.faceTransform(b.bounds).rotation) -> b.bounds
                face != null -> {
                    val center = TablePoint(mix(a.bounds.center.x, b.bounds.center.x), mix(a.bounds.center.y, b.bounds.center.y))
                    if (a.item.zone == PlayZone.BATTLEFIELD && b.item.zone == PlayZone.BATTLEFIELD &&
                        !item.projection && a.item.footprint == b.item.footprint &&
                        a.item.faceTransform(a.bounds).rotation != b.item.faceTransform(b.bounds).rotation &&
                        a.bounds.intersection(item.footprint) == a.bounds && b.bounds.intersection(item.footprint) == b.bounds &&
                        face.bounds(center).let { it.width <= item.footprint.width && it.height <= item.footprint.height })
                        face.boundsInside(center, item.footprint)
                    else face.bounds(center)
                }
                else -> TableBounds(mix(a.bounds.x, b.bounds.x), mix(a.bounds.y, b.bounds.y),
                    mix(a.bounds.width, b.bounds.width), mix(a.bounds.height, b.bounds.height))
            }
            val alphaProgress = channel(CARD_FADE_DURATION_MILLIS)
            val shuffle = channel(LIBRARY_SHUFFLE_DURATION_MILLIS)
            val shuffledBounds = if (id in shufflingPileIds) bounds.copy(x = bounds.x +
                (kotlin.math.sin(shuffle * 6f * kotlin.math.PI) * 6f * (1f - shuffle)).toFloat()) else bounds
            // CMB-001 (owner playtest 2026-11-11): a combat copy gone from the band fades out where it was, over whatever
            // moves beneath it as the band closes
            val leaving = end[id] == null && item.viewport == "combat"
            // TBL-125 (playtest Q review): the marker ends with the flight (a dead card landing in an open Graveyard panel isn't left red)
            HistoryAnimatedItem(item.copy(cardTransform = face, leaving = leaving, dying = if (mark > 0 && t < 1f) 1f else item.dying,
                flipScale = if (flipping) kotlin.math.abs(1f - 2f * flipProgress).coerceAtLeast(.02f) else 1f,
                inTransit = item.kind == TableItemKind.CARD && (t < 1f && a.bounds != b.bounds && !reflow ||
                    !reflow && rotationProgress < 1f && a.item.faceTransform(a.bounds).rotation != b.item.faceTransform(b.bounds).rotation)), shuffledBounds,
                a.alpha + (b.alpha - a.alpha) * alphaProgress)
        }.sortedBy { it.item.inTransit }
    }
    /** False means confirmation/metadata only: the caller must leave the running clock alone. */
    fun retarget(target: TableScene, currentProgress: Float, faceChanges: Set<String> = emptySet(),
        shuffles: Set<String> = emptySet(), shuffleCursor: String? = null,
        /** HIS-112: Stack entries whose play shown flew into their place: arriving, they appear there. */
        landed: Set<String> = emptySet(),
        /** STK-006: the board is a take-back's (an undo, a rewind): what left the Stack comes back the way it went. */
        takenBack: Boolean = false,
        /** TBL-038 (playtest Q): the cards (ids) that died: leaving the battlefield, each shows its death's marker first. */
        dying: Set<String> = emptySet()): Boolean {
        val freshShuffle = shuffles.isNotEmpty() && shuffleCursor != null && shuffleCursor != lastShuffleCursor
        if (target.animationTargets == destination.animationTargets && !freshShuffle) {
            if (shuffleCursor != null) lastShuffleCursor = shuffleCursor
            destination = target
            return false
        }
        startFields = fields(currentProgress).associate { it.owner to it.gridBounds }
        endFields = target.fields.associate { it.owner to it.gridBounds }
        start = frame(currentProgress).filter { it.alpha > 0f }.associateBy { it.item.animationId }
        // A preference update applies to the next scene, not to an already-sized running clock.
        sceneMoveSpeed = cardMoveSpeedDpPerMs
        shufflingPileIds = if (freshShuffle) target.items.filter { it.id in shuffles && it.zone == PlayZone.LIBRARY && it.kind == TableItemKind.PILE }
            .map { it.animationId }.toSet() else emptySet()
        if (shuffleCursor != null) lastShuffleCursor = shuffleCursor
        end = target.items.associate { it.animationId to HistoryAnimatedItem(it, it.bounds, 1f) }
        flippingCardIds = faceChanges.filter { id ->
            val a = start["card/$id"]?.item; val b = end["card/$id"]?.item
            a != null && b != null && (a.covered != b.covered || a.faceId != b.faceId)
        }.toSet()
        for (projection in destination.stackProjections) if (!target.stackContains(projection.cardId) && projection.animationId !in start) {
            start = start + (projection.animationId to HistoryAnimatedItem(projection, projection.bounds, 1f))
        }
        for (projection in target.stackProjections) if (!destination.stackContains(projection.cardId) && projection.animationId !in end) {
            end = end + (projection.animationId to HistoryAnimatedItem(projection, projection.bounds, 0f))
        }
        // HIS-062, CR 701.24a, 701.40e, 701.58e (set frf): a card that went through another zone on the way and lies hidden now (or did
        // before, on a take-back) isn't followed from its old place: of a shuffled face-down pile manifested or cloaked, and of cards
        // shuffled into the other player's library and drawn again, nobody is shown which card is which ([cameUnseen]). What lay there
        // goes to that pile of its owner's, the hidden card comes out of it.
        val shuffled = target.items.filter { it.id in shuffles && it.zone == PlayZone.LIBRARY && it.kind == TableItemKind.PILE }.mapTo(HashSet()) { it.owner }
        fun unseenPile(from: TableItem, to: TableItem): Pair<PlayZone, TableItem?>? = cameUnseen(from, to, shuffled)?.let { zone ->
            zone to (target.items + destination.items).firstOrNull { it.kind == TableItemKind.PILE && it.zone == zone && it.owner == to.owner } }
        val unfollowed = end.values.mapNotNull { to -> start[to.item.animationId]?.let { from -> unseenPile(from.item, to.item) }?.let { to to it.second } }
        for ((to, pile) in unfollowed) {
            val key = to.item.animationId
            val from = start.getValue(key)
            // Its old drawing is its own item from here on, of no card, so that no later move finds it either
            val gone = from.item.copy(cardId = "gone/${from.item.cardId}", sourceId = null, group = null)
            start = start + (gone.animationId to HistoryAnimatedItem(gone, from.bounds, from.alpha)) +
                (key to if (pile == null) to.copy(alpha = 0f) else to.copy(bounds = pile.bounds,
                    item = to.item.copy(zone = pile.zone, viewport = pile.viewport)))
            end = end + (gone.animationId to if (pile == null) HistoryAnimatedItem(gone, from.bounds, 0f) else HistoryAnimatedItem(
                gone.copy(zone = pile.zone, viewport = pile.viewport, cardTransform = null), pile.bounds, 0f))
        }
        if (unfollowed.isNotEmpty()) AppLog.info("game", "Not followed at ${shuffleCursor?.take(8)} (through another zone, hidden): " +
            unfollowed.joinToString { (to, pile) -> "${to.item.cardId?.take(8)} to ${to.item.zone} out of ${pile?.zone ?: "nowhere drawn"}" })
        // Hidden library instances have no individual scene item. Seed every newly drawn card
        // from its former pile, using stable instance identity (also covers multi-card draws).
        val arrivals = end.values.filter { it.item.kind == TableItemKind.CARD && it.item.animationId !in start }
        val vanishing = HashSet<String>()
        for (arrival in arrivals) {
            val item = arrival.item
            if (takenBack && item.zone == org.asyncttwiz.protocol.PlayZone.STACK && item.projection && item.vanishes &&
                !destination.stackContains(item.cardId)) {
                // STK-006: taken back, an entry that vanished as it left comes back the way it went: falling into its place, fading in
                start = start + (item.animationId to arrival.copy(bounds = arrival.bounds.copy(y = arrival.bounds.y -
                    arrival.bounds.height * STACK_VANISH_RISE), alpha = 0f))
                vanishing += item.animationId
                continue
            }
            if (item.zone == org.asyncttwiz.protocol.PlayZone.STACK && item.cardId in landed) {
                // HIS-112 (owner playtest 2026-11-14): a play shown landed here: its entry takes the flying card's place, with
                // no move or fade of its own
                start = start + (item.animationId to arrival.copy(alpha = 1f))
                // HIS-134 (problem report SW4863; owner, 2026-12-29: "they land on top"): the entry it lands on is covered at once; it faded
                // out over the landed one, which looked as if that one had gone under it
                if (arrival.alpha == 1f) start = start.filterValues { s -> !(s.item.zone == PlayZone.STACK && s.item.projection &&
                    s.item.kind == TableItemKind.CARD && s.item.cardId != item.cardId && s.item.animationId !in end && target.stackContains(s.item.cardId)) }
                continue
            }
            if (item.zone == org.asyncttwiz.protocol.PlayZone.STACK && item.projection &&
                !destination.stackContains(item.cardId)) {
                destination.realCardBounds(item.sourceId)?.let { bounds ->
                    start = start + (item.animationId to arrival.copy(bounds = bounds, alpha = 1f))
                }
                // STK-006, STK-045 (owner playtest 2026-11-04): a spell's card no longer drawn where it was cast from (its
                // hand) takes off as its entry; it isn't also left fading out there
                val real = "card/${item.sourceId}"
                if (real !in end && start[real]?.item?.projection == false) {
                    // TBL-125 (owner, 2026-12-01: your own sacrifice as a cost showed no death marker on your table): only a spell is
                    // its card; an ability's source that left with its cost (sacrificed, exiled, returned, discarded) goes its own
                    // way from where it was (a death's marker first when it died), as on the other player's table
                    if (!item.vanishes) start = start - real
                    else AppLog.info("game", "Ability entry ${item.cardId?.take(24)} arrives at ${shuffleCursor?.take(8)}: its source " +
                        "${item.sourceId?.take(8)} left ${start[real]?.item?.zone} with its cost and moves on its own" +
                        if (item.sourceId in dying) " (died: its death's marker first)" else "")
                }
                continue
            }
            // HIS-062: likewise one of a closed graveyard or exile pile that went through another zone unseen
            val pile = destination.pileCards[arrival.item.cardId.orEmpty()]?.let { was -> unseenPile(was, arrival.item)?.second }
                ?.also { AppLog.info("game", "Not followed at ${shuffleCursor?.take(8)}: ${arrival.item.cardId?.take(8)} to ${arrival.item.zone} comes out of ${it.zone}") }
                ?: destination.items.firstOrNull { it.kind == TableItemKind.PILE && arrival.item.cardId in it.cards } ?: continue
            val bounds = pile.bounds
            start = start + (arrival.item.animationId to arrival.copy(bounds = bounds,
                item = arrival.item.copy(zone = pile.zone, viewport = pile.viewport)))
        }
        // TBL-040 (owner playtest 2026-11-04): a token made as an entry leaves the Stack (the ability or spell that made
        // it resolving) flies out of that entry to its place
        val resolving = start.values.firstOrNull { it.item.kind == TableItemKind.CARD && it.item.projection &&
            it.item.zone == org.asyncttwiz.protocol.PlayZone.STACK && !target.stackContains(it.item.cardId) && it.item.animationId !in end }
        val madeTokens = if (resolving == null) emptyList() else end.values.filter { it.item.kind == TableItemKind.CARD &&
            it.item.token && !it.item.projection && it.item.zone == org.asyncttwiz.protocol.PlayZone.BATTLEFIELD &&
            it.item.animationId !in start && destination.items.none { old -> old.kind == TableItemKind.CARD && old.cardId == it.item.cardId } }
        if (resolving != null) {
            for (token in madeTokens) start = start + (token.item.animationId to token.copy(bounds = resolving.bounds,
                item = token.item.copy(viewport = resolving.item.viewport)))
            if (madeTokens.isNotEmpty()) start = start - resolving.item.animationId
        }
        // A removed occurrence flies home independently of the real card, which stays drawn in place.
        // Membership (not the top-three drawings) distinguishes removal from a newly covered peek.
        for (departure in start.values.filter { it.item.kind == TableItemKind.CARD && it.item.projection &&
            it.item.zone == org.asyncttwiz.protocol.PlayZone.STACK && !target.stackContains(it.item.cardId) &&
            it.item.animationId !in end }) {
            if (departure.item.vanishes) {
                // STK-006 (owner playtest 2026-11-15): an ability, a trigger or a copy leaving the Stack (resolved, countered or
                // removed) goes nowhere: it rises a little and fades out, as from a pile, instead of flying back to its source
                end = end + (departure.item.animationId to departure.copy(bounds = departure.bounds.copy(y = departure.bounds.y -
                    departure.bounds.height * STACK_VANISH_RISE), alpha = 0f))
                vanishing += departure.item.animationId
                continue
            }
            val source = departure.item.sourceId
            if (destination.sources[source] != target.sources[source]) continue
            target.realCardBounds(source)?.let { bounds ->
                // It lands at the real card's size (a landscape pile is smaller than a card, TBL-009), not the face it
                // had mid-flight
                end = end + (departure.item.animationId to departure.copy(bounds = bounds, alpha = 0f,
                    item = departure.item.copy(cardTransform = null)))
            }
        }
        // Hidden pile arrivals have no individual destination drawing; fly back to the pile.
        for (departure in start.values.filter { it.item.kind == TableItemKind.CARD && !it.item.projection && it.item.animationId !in end }) {
            target.realCardBounds(departure.item.cardId)?.let { bounds ->
                val pile = target.items.firstOrNull { it.kind == TableItemKind.PILE && departure.item.cardId in it.cards }
                end = end + (departure.item.animationId to departure.copy(bounds = bounds, alpha = 0f,
                    item = departure.item.copy(zone = pile?.zone ?: departure.item.zone,
                        viewport = pile?.viewport ?: departure.item.viewport)))
            }
        }
        // Dock pile members (Library, Graveyard, Exile, Temp piles) have no drawing of their own, so a card moving
        // from one pile to another flies from pile to pile: with the face its pile shows (Graveyard/Exile), else
        // face down. A Library endpoint keeps the flight covered (see frame), exactly like draws.
        val formerPiles = destination.pileMembers()
        for ((cardId, to) in target.pileMembers()) {
            val from = formerPiles[cardId] ?: continue
            val key = "card/$cardId"
            if (from.id == to.id || key in start || key in end) continue
            fun drawing(scene: TableScene, pile: TableItem) = scene.pileCards[cardId]?.copy(bounds = pile.bounds,
                footprint = pile.bounds, viewport = pile.viewport) ?: TableItem(key, pile.bounds, "Covered card", "",
                pile.owner, pile.zone, kind = TableItemKind.CARD, viewport = pile.viewport, cardId = cardId,
                covered = true, footprint = pile.bounds)
            start = start + (key to HistoryAnimatedItem(drawing(destination, from), from.bounds, 1f))
            end = end + (key to HistoryAnimatedItem(drawing(target, to), to.bounds, 0f))
        }
        val flights = stackRemovalFlights(destination, target)
        val realFlights = HashSet<String>()
        for (flight in flights) {
            val entry = flight.entry
            val departure = start[entry.animationId] ?: HistoryAnimatedItem(entry, entry.bounds, 1f)
            start = start + (entry.animationId to departure)
            if (entry.projection) {
                // The real card is already at its accepted destination; do not also fly it from
                // Hand/Battlefield while its Stack projection is resolving to that same place.
                val realId = "card/${entry.sourceId}"
                val real = end[realId]
                if (real != null && realId !in start) {
                    // STK-006 (owner playtest 2026-11-04): a spell's card that wasn't drawn while its entry was on the Stack
                    // (STK-045) flies itself from the entry's place to where it goes; the entry is gone with it
                    start = start - entry.animationId + (realId to real.copy(bounds = departure.bounds, alpha = 1f,
                        item = real.item.copy(viewport = departure.item.viewport)))
                    end = end - entry.animationId
                    realFlights += realId
                    continue
                }
                real?.let { start = start + (realId to it) }
                end = end + (entry.animationId to departure.copy(bounds = flight.destination.bounds, alpha = 0f))
            }
        }
        stackFlightIds = flights.map { it.entry.animationId }.toSet() + realFlights + madeTokens.map { it.item.animationId }
        vanishingIds = vanishing
        // TBL-038 (playtest Q): the battlefield cards that died and leave it now (destroyed, sacrificed, a token too)
        dyingIds = if (takenBack || dying.isEmpty()) emptySet() else start.values.filter { s ->
            val item = s.item
            item.kind == TableItemKind.CARD && !item.projection && item.viewport != "combat" && item.zone == PlayZone.BATTLEFIELD &&
                item.cardId in dying && end[item.animationId].let { it == null || it.item.zone != PlayZone.BATTLEFIELD }
        }.mapTo(HashSet()) { it.item.animationId }
        if (dyingIds.isNotEmpty()) AppLog.info("game", "Death marker at ${shuffleCursor?.take(8)}: " +
            "${dyingIds.joinToString { it.removePrefix("card/").take(8) }} for ${deathMarkDuration()} ms before flying to the graveyard")
        // TBL-125 (owner, 2026-12-01: a sacrifice paid as a cost showed no marker on its player's table): a death told that shows no
        // marker says where its card was at the move's start and end
        // TBL-125: every battlefield card that leaves it in this move, with whether it was told as a death (the log of a missing marker)
        val leaving = start.values.filter { it.item.kind == TableItemKind.CARD && !it.item.projection && it.item.viewport != "combat" &&
            it.item.zone == PlayZone.BATTLEFIELD && end[it.item.animationId].let { e -> e == null || e.item.zone != PlayZone.BATTLEFIELD } }
        if (leaving.isNotEmpty() && !takenBack) AppLog.info("game", "Leaving the battlefield at ${shuffleCursor?.take(8)}: " + leaving.joinToString {
            "${it.item.cardId?.take(8)} (${if (it.item.cardId in dying) "died, marked" else "no death told"})" })
        val marked = dyingIds.mapNotNullTo(HashSet()) { start[it]?.item?.cardId }
        // (a death still told on a later board, its card drawn only off the battlefield by then, e.g. a graveyard card in the hand
        // row, ZON-079, is no missing marker)
        val unmarked = dying.filter { id -> id !in marked && start.values.none { it.item.cardId == id && it.item.zone != PlayZone.BATTLEFIELD } }
        fun at(items: Map<String, HistoryAnimatedItem>, id: String) = items.values.filter { it.item.cardId == id }
            .joinToString("+") { "${it.item.zone}${if (it.item.projection) " projection" else ""}${if (it.item.viewport == "combat") " combat" else ""}" }
            .ifEmpty { "nowhere drawn" }
        if (unmarked.isNotEmpty() && !takenBack) AppLog.info("game", "Death without a marker at ${shuffleCursor?.take(8)}: " + unmarked.joinToString { id ->
            "${id.take(8)} (from ${at(start, id)} to ${at(end, id)})" })
        // Rotation changes its endpoint AABB/anchor too; that alone is not a move. Any other
        // transition (including a move alongside a tap) keeps the longer scene duration.
        rotatingCardIds = end.values.mapNotNull { b ->
            val a = start[b.item.animationId] ?: return@mapNotNull null
            b.item.cardId?.takeIf { b.item.kind == TableItemKind.CARD &&
                a.item.faceTransform(a.bounds).rotation != b.item.faceTransform(b.bounds).rotation }
        }.toSet()
        durationMillis = (start.keys + end.keys - vanishing).maxOfOrNull { id ->
            val a = start[id] ?: end.getValue(id).copy(alpha = 0f)
            val b = end[id] ?: start.getValue(id).copy(alpha = 0f)
            maxOf(moveDuration(a, b),
                if (a.item.faceTransform(a.bounds).rotation != b.item.faceTransform(b.bounds).rotation) CARD_ROTATION_DURATION_MILLIS else 0,
                if (flipping(a, b)) CARD_FLIP_DURATION_MILLIS else 0,
                if (a.alpha != b.alpha) CARD_FADE_DURATION_MILLIS else 0) + if (id in dyingIds) deathMarkDuration() else 0
        }?.coerceAtLeast(if (shufflingPileIds.isEmpty()) 1 else LIBRARY_SHUFFLE_DURATION_MILLIS) ?: 1
        if (vanishing.isNotEmpty()) durationMillis = maxOf(durationMillis, vanishDuration())
        // CMB-001: a battlefield moving (the band opening or closing) takes as long as a card moving as far
        val fieldMoves = endFields.mapNotNull { (owner, to) -> startFields[owner]?.takeIf { it.y != to.y }?.let { from ->
            cardMoveDurationMillis(kotlin.math.abs(to.y - from.y), sceneMoveSpeed)
        } }
        durationMillis = maxOf(durationMillis, fieldMoves.maxOrNull() ?: 0)
        destination = target
        return true
    }
    /**
     * HIS-062: the zone the card drawn as [a] and then as [b] was in between, when nobody is shown which card it was there; null when it may be shown
     * going from one place to the other. It went through another zone and lies hidden in one of them: in the other player's hand after its
     * owner's library was [shuffled] (without that everyone saw it go there), or face down on the battlefield: out of that library, else
     * out of a face-down pile in exile.
     */
    private fun cameUnseen(a: TableItem, b: TableItem, shuffled: Set<String?>): PlayZone? {
        if (a.kind != TableItemKind.CARD || a.projection || b.projection || kotlin.math.abs(b.zoneChanges - a.zoneChanges) < 2) return null
        val hidden = listOf(b, a).firstOrNull { it.covered && (it.zone == PlayZone.BATTLEFIELD || it.zone == PlayZone.HAND) } ?: return null
        return if (hidden.owner in shuffled) PlayZone.LIBRARY else PlayZone.EXILE.takeIf { hidden.zone == PlayZone.BATTLEFIELD }
    }

    fun hitTest(x: Float, y: Float, progress: Float): TableItem? = frame(progress).asReversed().firstOrNull {
        it.alpha > 0f && x >= it.bounds.x && x <= it.bounds.x + it.bounds.width &&
            y >= it.bounds.y && y <= it.bounds.y + it.bounds.height
    }?.item

    /** Card ID -> the dock pile (Library, Graveyard, Exile or Temp pile) holding it. */
    private fun TableScene.pileMembers(): Map<String, TableItem> = buildMap {
        for (item in items) if (item.dockPile) for (id in item.cards) put(id, item)
    }
    private fun TableScene.stackContains(id: String?) = items.any {
        it.zone == org.asyncttwiz.protocol.PlayZone.STACK && it.kind == TableItemKind.PILE && id in it.cards
    }
    private fun TableScene.realCardBounds(source: String?): TableBounds? {
        items.firstOrNull { it.kind == TableItemKind.CARD && !it.projection && it.cardId == source }?.let { return it.bounds }
        val pile = items.firstOrNull { (it.kind == TableItemKind.PILE || it.copies > 1) && source in it.cards } ?: return null
        return pile.bounds
    }
}


