package org.asyncttwiz.android

import org.asyncttwiz.protocol.PlayZone
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot

data class TableGesturePreview(val pressedId: String? = null, val scope: TableScope? = null,
    val point: TablePoint? = null, val destination: TableDestination? = null)

/** TBL-042: two taps within this long (and 32 dp) are a double tap. */
const val DOUBLE_TAP_MILLIS = 400L
/** ZON-139: how long a flicked fan takes to slow down (its time constant): it carries on the finger's speed times this. */
const val FAN_GLIDE_SECONDS = .12f
/** ZON-139: the finger's moves this recent tell its speed as it lets go of the fan; slower than [MIN_FLICK] dp/s is no flick. */
private const val FLICK_WINDOW_MILLIS = 100L
private const val MIN_FLICK = 150f
/** SYS-212: how many frames the cards have lain still, and no finger is down, before the table's own pan goes on: the steps of one
 * board after another (TBL-202) aren't crept between. */
private const val GLIDE_QUIET_FRAMES = 3

/** The ONLY pointer arbiter on the table, including docks/hands. Scene, preview and gesture distances
 * are dp; hosts convert raw pointer pixels with [pointFromPixels], including pan deltas/centroids. */
class TableGestureCoordinator(
    private val emit: (TableIntent) -> Unit,
    private val slopDp: Float = 8f, private val doubleMillis: Long = DOUBLE_TAP_MILLIS, private val holdMillis: Long = CardPeekHoldMillis,
    private val density: Float = 1f, private val doubleTapEnabled: Boolean = true,
    private val onPeekScroll: (Float) -> Unit = {}, // Incremental content scroll in dp; positive reveals lower text.
    // TBL-104: the held finger dx, dy dp from where the hold began; true when it is the pinned swipe's (no scroll then).
    private val onPeekSwipe: (Float, Float) -> Boolean = { _, _ -> false },
    private val diagnostic: (String) -> Unit = {},
    /** HIS-021, HIS-112, HIS-113: a finger is held still on the table (true), until it lifts or the hold ends (false). A pan
     * or a drag crosses the slop before the hold time and never gets here. */
    private val onHeld: (Boolean) -> Unit = {},
    /** HIS-126 (owner, 2026-11-26): a finger is down on the table and may still become a hold (true), until it lifts, moves on
     * as a pan or a drag, or a second finger joins (false); a hold stays true. Not on the desktop table ([holdInspects] false:
     * there the left button pauses only once held still, WEB-025). */
    private val onTouched: (Boolean) -> Unit = {}
) {
    init { require(density.isFinite() && density > 0f) }
    fun pointFromPixels(x: Float, y: Float) = TablePoint(x / density, y / density)
    private enum class Phase { PRESS, DRAG, SCROLL, HOLD, TRANSFORM, PAN, HAND_PAN, FAN_TURN }
    private data class Capture(val item: TableItem?, val start: TablePoint, val time: Long,
        val scope: TableScope?, val viewport: TableViewport?, var phase: Phase = Phase.PRESS,
        var point: TablePoint = start, var double: Boolean = false, val sources: Map<String, TableMoveSource> = emptyMap(),
        var destination: TableDestination? = null, var replacingLocal: Boolean = false,
        val suppressTapUi: Boolean = false, val camera: TableCamera = TableCamera(), val panRegion: String? = null,
        /** ZON-081: where a hand pan started (its scroll plus the pull past its end shown then). */
        var handStart: Float = 0f,
        /** TBL-104: where the finger was when the hold began. */
        var holdStart: TablePoint? = null,
        /** ZON-139: the finger's last few sideways places while it turns the landscape fan (time, x), for its flick. */
        val turnSamples: ArrayDeque<Pair<Long, Float>> = ArrayDeque())
    private data class Tap(val capture: Capture, val deadline: Long, val shown: Boolean)
    private var capture: Capture? = null
    private var transformRegion: String? = null
    private var transforming = false
    private var pending: Tap? = null
    private var recentTap: Tap? = null // One bounded near-miss observation, even after recognition expires.
    private var pendingCleared: String? = null
    private var sceneSnapshot = TableScene(emptyList(), emptyList())
    private var sceneSource: (() -> TableScene)? = null
    private var lastSample: TableScene? = null
    private var scene: TableScene
        get() {
            val sample = sceneSource?.invoke()
            if (sample != null && sample !== lastSample) { sceneSnapshot = sample; lastSample = sample }
            return sceneSnapshot
        }
        set(value) { sceneSnapshot = value }
    private var writable = false
    private var reviewing = false
    private var navigationCamera: TableCamera? = null // unresisted pointer position, never compounded rubber
    /** D2 (SYS-041): the height (dp) of the open Automatum panel or bar over the table's bottom: the world pans that much
     * further up, so the board can sit above it. */
    var panelInset: () -> Float = { 0f }
    /** CMB-028, CMB-034, CMB-040 (owner playtest 2026-11-10): whether a battlefield card may be dragged into the combat band
     * now (one the viewer stages as an attacker, places as a blocker or places to assume); a drag on any other pans the
     * table, as without a combat. */
    var combatDrag: (TableItem) -> Boolean = { true }
    /** TBL-240 (owner 2026-11-25): the card whose combat chips or badges lie at a point ([CombatChipAreas]): a touch there that
     * no chip takes itself is that card's; null: none there. */
    var chipHit: (TablePoint) -> String? = { null }
    private fun hitAt(point: TablePoint): TableItem? =
        chipHit(point)?.let { id -> scene.items.firstOrNull { it.id == id } } ?: scene.hit(point)
    /** WEB-023 (§5): whether holding a card still inspects it (the phone); on the desktop table a held left button only
     * pauses the view, as Inspect is the finger key's (WEB-024). */
    var holdInspects: Boolean = true
    /** HIS-021: whether a finger (the desktop's left button) is held still on the table now ([onHeld] said true last). */
    var fingerHeld = false
        private set
    private fun held(now: Boolean) { if (now != fingerHeld) { fingerHeld = now; onHeld(now) } }
    /** HIS-126: whether a finger is down on the table now, not (yet) a pan or a drag ([onTouched] said true last). */
    var touching = false
        private set
    private fun touched(now: Boolean) { if (now != touching && (!now || holdInspects)) { touching = now; onTouched(now) } }
    /** The world this gesture navigates in: the scene's, with the open panel's room, holding a camera a closed panel
     * left beyond the usual bounds where it is until the gesture settles (D2). */
    private var gestureWorld: TableWorld? = null
    /** Whether this gesture moved the camera (or caught its spring): only then does its release settle it. */
    private var gestureNavigated = false
    private val world get() = scene.world?.withBottomInset(panelInset())
    private data class SpringReturn(val from: TableCamera, val to: TableCamera, var start: Long? = null)
    private var spring: SpringReturn? = null
    /** SYS-212 (owner, 2026-12-24): the table panning by itself from [from] to [to] over [millis], leaving the camera [end]. It counts
     * its own frames ([glide]): [played] ms so far, [frame] the time of the last, [quiet] frames since it was last held. */
    private class CameraGlide(val from: TableCamera, val to: TableCamera, val end: TableCamera, val millis: Int) {
        var played = 0L
        var frame: Long? = null
        var quiet = GLIDE_QUIET_FRAMES
    }
    private var cameraGlide: CameraGlide? = null
    /** SYS-212: whether the table is panning by itself ([glideTo]). */
    val gliding get() = cameraGlide != null
    /** Where the table is on its way to (its own pan, SYS-212, or the spring back into its bounds, TBL-014); null at rest. */
    val heading: TableCamera? get() = cameraGlide?.to ?: spring?.to
    /** The camera it will leave once it is there: [heading], but for a camera never touched ([CameraGlide.end]). */
    val headingEnd: TableCamera? get() = cameraGlide?.end ?: spring?.to
    /** SYS-212: the camera the table's own pan left last, so its steps are told from the player's moves. */
    var glidedTo: TableCamera? = null; private set
    /** SYS-212: told each time the player moves the table themselves (a pan, a zoom, a fit). */
    var onNavigate: () -> Unit = {}
    /** ZON-081 (I-D50): a hand pulled past its end springs back like the battlefield (TBL-014). */
    private data class HandSpring(val viewport: String, val from: Float, var start: Long? = null)
    private var handSpring: HandSpring? = null
    /** The pull past its end each hand shows now (dp, by viewport id). */
    private val handPull = mutableMapOf<String, Float>()
    /** ZON-139 (owner, 2026-11-25): the landscape fan carrying on after a flick, slowing down onto a whole card ([to]) from
     * [from] (dp of turn), started at [start]; [flick]: the finger's speed (dp/s) as it let go, for the log. */
    private data class FanGlide(val viewport: String, val from: Float, val to: Float, val turning: HandFan.Turning,
        val flick: Float, val began: Float, var start: Long? = null)
    private var fanGlide: FanGlide? = null
    /** ZON-139: the turn the landscape fan shows now while a finger or a glide turns it (dp, by viewport id; none at rest). */
    private val fanTurn = mutableMapOf<String, Float>()
    /** ZON-139: a glide a touch stopped, from where it stopped ([FanGlide.from]): a turn starting with that touch starts there;
     * any other gesture lets the fan settle on a whole card from there as it ends. */
    private var stoppedTurn: FanGlide? = null
    var preview = TableGesturePreview(); private set
    var capturedActions: TableIntent.Actions? = null; private set
    var actionItem: TableItem? = null; private set
    /** Whether the last tap (an [TableIntent.EmptyTap] or [TableIntent.Actions]) was on the hand row or a hand card. */
    var tapOnHand: Boolean = false; private set
    /** Where the last tap was. */
    var tapPoint: TablePoint = TablePoint(0f, 0f); private set
    val busy get() = capture != null || pending != null || spring != null || handSpring != null || fanGlide != null
    // The hand row background previews nothing; its cards have their own items.
    private fun peekId(item: TableItem?) = item?.cardId ?: item?.cards?.firstOrNull()?.takeIf { !item.covered && item.kind != TableItemKind.HAND }
    val peeking get() = holdInspects && capture?.let { it.phase == Phase.HOLD && peekId(it.item) != null } == true
    /** Whether a pointer is down on the table now (WEB-029: the wheel waits for it). */
    val pressed: Boolean get() = capture != null
    fun replacesTap(point: TablePoint, time: Long): Boolean = pending?.let {
        it.shown && time <= it.deadline && hitAt(point)?.id == it.capture.item?.id &&
            distance(point, it.capture.start) <= slopDp * 4
    } == true

    fun update(scene: TableScene, writable: Boolean, sceneSource: (() -> TableScene)? = null,
        reviewing: Boolean = false) {
        this.scene = scene; this.sceneSource = sceneSource; lastSample = null
        this.reviewing = reviewing
        this.writable = writable
        // Removed cards cannot become the card that has slid into their old bounds.
        val c = capture
        if (c?.scope != null && c.phase !in listOf(Phase.PAN, Phase.SCROLL, Phase.TRANSFORM) &&
            c.scope.cardIds.any { id -> scene.items.none { it.cardId == id || id in it.cards } }) {
            if (c.double) diagnostic("nearMiss:targetRemoved")
            if (c.phase == Phase.HOLD && holdInspects) emit(TableIntent.Peek(null))
            held(false)
            touched(false)
            // Invalidate the card operation, not the first-down region. A later second pointer
            // must not acquire the region underneath its new centroid after a remote removal.
            c.phase = Phase.TRANSFORM
            pendingCleared = "targetRemoved"; pending = null; preview = TableGesturePreview()
        }
        val p = pending
        if (p?.capture?.item != null && scene.items.none { it.id == p.capture.item.id }) {
            pendingCleared = "targetRemoved"; pending = null
        }
    }
    fun down(point: TablePoint, time: Long, dismissedRingCard: String? = null) {
        if (capture != null) cancel()
        tick(time)
        // A new gesture interrupts the return at its displayed position, and settles it on release
        gestureNavigated = spring != null
        // D2: a camera a closed panel left past the usual bounds (no spring brings it back) stays put for this gesture
        gestureWorld = if (spring == null) world?.holding(scene.camera) else world
        spring = null
        handSpring = null
        // ZON-139: a finger down stops a gliding fan where it is
        stoppedTurn = fanGlide?.let { g ->
            val at = fanTurn.remove(g.viewport) ?: g.from
            fanLog("stopped by a touch", g.viewport, g.turning, g.began, at, g.flick)
            g.copy(from = at, to = g.turning.settled(at), flick = 0f, began = at, start = null)
        }
        fanGlide = null
        transforming = false; transformRegion = null
        navigationCamera = gestureWorld?.unresist(scene.camera) ?: scene.camera
        val item = hitAt(point)
        val id = item?.cardId ?: if (item?.kind == TableItemKind.PILE && item.zone != PlayZone.STACK) {
            item.cards.firstOrNull() // the displayed real card, not an invented logical top in unordered bins
        } else null
        val scope = id?.let { if (item?.zone == PlayZone.STACK) TableScope(it, listOf(it)) else
            TableScope(it, listOf(it)) }
        val region = scene.panRegion(point)
        val next = Capture(item, point, time, scope, scene.viewports.firstOrNull { it.id == region },
            sources = scene.sources.filterKeys { it in scope?.cardIds.orEmpty() },
            suppressTapUi = dismissedRingCard != null && (item?.cardId == dismissedRingCard || item?.id == dismissedRingCard),
            camera = navigationCamera ?: scene.camera, panRegion = region)
        val old = pending
        val recent = recentTap
        if (recent?.capture?.item?.kind == TableItemKind.CARD && item?.id == recent.capture.item.id &&
            time - (recent.deadline - doubleMillis) in 0..600 &&
            (old == null || distance(point, recent.capture.start) > slopDp * 4 || time > recent.deadline)) {
            diagnostic("nearMiss:" + when {
                distance(point, recent.capture.start) > slopDp * 4 -> "distance"
                time > recent.deadline -> "deadline"
                else -> pendingCleared ?: "pendingCleared"
            })
        }
        if (old != null) {
            if (((item?.zone == PlayZone.STACK && old.capture.item?.zone == PlayZone.STACK) ||
                    (item != null && (item.kind == TableItemKind.CARD || item.zone == PlayZone.LIBRARY || item.publicPile) &&
                        item.id == old.capture.item?.id) ||
                    (item == null && old.capture.item == null && scene.worldInput(point)) ||
                    (item == null && old.capture.item == null && region.isCardPanel && region == old.capture.panRegion)) &&
                distance(point, old.capture.start) <= slopDp * 4 && time <= old.deadline) {
                next.double = true
                next.replacingLocal = old.shown && item != null
                // The first press's stable scope wins even if sync changed between taps.
                capture = next.copy(scope = old.capture.scope, sources = old.capture.sources)
                pending = null
                recentTap = null
            } else { pending = null; if (!old.shown) single(old.capture); capture = next }
        } else capture = next
        preview = TableGesturePreview(pressedId = item?.id)
        // HIS-126 (owner, 2026-11-26): the finger down pauses what the view waits on at once, before it is known to be a hold
        touched(true)
    }
    fun tick(time: Long) {
        spring?.let { s ->
            val start = s.start ?: time.also { s.start = it }
            val seconds = ((time - start).coerceAtLeast(0) / 1000f)
            // Critically damped spring, zero release velocity. No overshoot past the opposite edge.
            val remaining = (1f + 16f * seconds) * exp(-16f * seconds)
            if (seconds >= .65f) { spring = null; publishCamera(s.to) }
            else publishCamera(s.to.copy(x = s.to.x + (s.from.x - s.to.x) * remaining,
                y = s.to.y + (s.from.y - s.to.y) * remaining))
        }
        handSpring?.let { s ->
            val start = s.start ?: time.also { s.start = it }
            val seconds = ((time - start).coerceAtLeast(0) / 1000f)
            if (seconds >= .65f) { handSpring = null; pull(s.viewport, 0f) }
            else pull(s.viewport, s.from * (1f + 16f * seconds) * exp(-16f * seconds))
        }
        fanGlide?.let { g ->
            val start = g.start ?: time.also { g.start = it }
            val seconds = ((time - start).coerceAtLeast(0) / 1000f)
            // It leaves at about the finger's speed and slows down, onto a whole card
            val remaining = exp(-seconds / FAN_GLIDE_SECONDS)
            val at = g.to + (g.from - g.to) * remaining
            if (abs(at - g.to) < .5f || seconds >= 6 * FAN_GLIDE_SECONDS) {
                fanGlide = null
                turnFan(g.viewport, g.to)
                fanTurn.remove(g.viewport)
                fanLog(if (g.flick != 0f) "flicked" else "settled", g.viewport, g.turning, g.began, g.to, g.flick)
            } else turnFan(g.viewport, at)
        }
        val p = pending
        if (p != null && time >= p.deadline) { pending = null; if (!p.shown) single(p.capture) }
        val c = capture ?: return
        if (c.phase == Phase.PRESS && !(c.double && c.item == null) && time - c.time >= holdMillis) {
            if (c.double && c.item?.kind == TableItemKind.CARD) diagnostic("nearMiss:becameHold")
            c.phase = Phase.HOLD
            c.holdStart = c.point
            held(true)
            // Covered pile controls never implicitly View a Library.
            if (holdInspects) peekId(c.item)?.let { emit(TableIntent.Peek(it)) }
            preview = TableGesturePreview()
        }
    }
    fun move(point: TablePoint, time: Long) {
        val c = capture ?: return
        val changed = c.point != point
        val scrollDelta = c.point.y - point.y
        c.point = point
        if (c.phase == Phase.HOLD) {
            val from = c.holdStart ?: c.start
            if (peeking && changed && !onPeekSwipe(point.x - from.x, point.y - from.y) && scrollDelta != 0f) onPeekScroll(scrollDelta)
            return
        }
        if (c.phase == Phase.TRANSFORM) return
        val dx = point.x - c.start.x; val dy = point.y - c.start.y
        if (c.phase == Phase.PRESS && hypot(dx, dy) > slopDp) {
            if (c.double && c.item?.kind == TableItemKind.CARD) diagnostic("nearMiss:becameDrag")
            // Crossing slop wins over hold even when a delayed input frame arrives after its deadline.
            pending = null
            c.phase = when {
                // ZON-139 (owner, 2026-11-25): a sideways drag on your landscape hand's fan (a card's too) turns it; a still
                // fan stays as it is (up or down drags a card, ZON-077)
                c.viewport?.turn != null && abs(dx) > abs(dy) && !c.double -> Phase.FAN_TURN.also {
                    c.handStart = stoppedTurn?.takeIf { it.viewport == c.viewport.id }?.from ?: c.viewport.turn.value
                    stoppedTurn = null
                    c.turnSamples.addLast(time to point.x)
                }
                // ZON-081 (I-D50): with Automatum on a drag on a hand that first moves sideways pans it (a card's too)
                c.viewport?.hand == true && abs(dx) > abs(dy) && !c.double -> Phase.HAND_PAN.also {
                    c.handStart = c.viewport.scroll + (handPull[c.viewport.id] ?: 0f)
                }
                c.double && c.item == null && c.panRegion == WORLD_PAN_REGION -> Phase.PAN
                // Panels pan like the table: a drag on empty panel space (or a double-tap-drag anywhere) scrolls; a
                // one-finger drag on a card drags the card.
                c.panRegion.isCardPanel && (c.double || c.item == null) -> Phase.SCROLL
                c.viewport?.maxScrollY?.let { it > 0 } == true && abs(dy) > abs(dx) && c.item == null -> Phase.SCROLL
                c.viewport?.maxScroll?.let { it > 0 } == true && abs(dx) > abs(dy) &&
                    c.item?.kind != TableItemKind.CARD -> Phase.SCROLL
                // TBL-011 (I-D52): a one-finger drag starting on empty table pans it (there is no selection rectangle)
                c.item?.kind == TableItemKind.HAND || c.item == null ->
                    if (c.panRegion == WORLD_PAN_REGION) Phase.PAN else Phase.HOLD
                // ZON-077 (Arena style): nothing is placed by hand on the battlefield: a drag that starts on a battlefield
                // card pans the table, unless the combat area is there to take it (CMB-028, CMB-034)
                c.item?.battlefieldCard == true && (scene.combatDrops.isEmpty() || !combatDrag(c.item)) ->
                    if (c.panRegion == WORLD_PAN_REGION) Phase.PAN else Phase.HOLD
                c.scope != null && scene.canDrag(c.item) -> Phase.DRAG
                else -> Phase.HOLD // non-draggable control consumes movement, not a release-time click
            }
            // HIS-126: a pan or a drag isn't a hold: what the finger's touch paused goes on
            touched(false)
            if (c.phase == Phase.PAN) panLog("starts", c.camera)
        }
        when (c.phase) {
            Phase.HAND_PAN -> c.viewport?.let { port ->
                val raw = c.handStart - dx
                val scroll = raw.coerceIn(0f, port.maxScroll)
                val over = raw - scroll
                if (port.maxScroll > 0f) emit(TableIntent.Scroll(port.id, scroll))
                pull(port.id, over / (2f + abs(over) / 96f))
            }
            Phase.FAN_TURN -> c.viewport?.turn?.let { turn ->
                // ZON-139: it stops at its ends (never past them, never round)
                if (turn.turns) turnFan(c.viewport.id, (c.handStart - dx).coerceIn(turn.min, turn.max))
                c.turnSamples.addLast(time to point.x)
                while (c.turnSamples.size > 2 && time - c.turnSamples.first().first > FLICK_WINDOW_MILLIS) c.turnSamples.removeFirst()
            }
            Phase.PAN -> navigate(c.camera.copy(x = c.camera.x - dx / c.camera.zoom, y = c.camera.y - dy / c.camera.zoom), elastic = true)
            Phase.SCROLL -> c.viewport?.let { p -> if (p.maxScrollY > 0 && (p.id.startsWith("cardPanel/") || abs(dy) > abs(dx)))
                emit(TableIntent.Scroll(p.id, (p.scrollY - dy).coerceIn(0f, p.maxScrollY), vertical = true))
                else emit(TableIntent.Scroll(p.id, (p.scroll - dx).coerceIn(0f, p.maxScroll))) }
            Phase.DRAG -> {
                if (changed) c.destination = destination(point, c.scope)
                preview = TableGesturePreview(c.item?.id, c.scope, point, destination = c.destination)
            }
            else -> tick(time)
        }
    }
    fun up(point: TablePoint, time: Long) {
        val c = capture ?: return
        move(point, time)
        capture = null
        held(false)
        touched(false)
        transforming = false; transformRegion = null
        if (reviewing && c.double && c.item != null && c.phase == Phase.PRESS) {
            if (c.replacingLocal) emit(TableIntent.DismissTapUi)
            preview = TableGesturePreview()
            return
        }
        if (c.double && c.item?.kind == TableItemKind.CARD && c.item.zone != PlayZone.STACK && c.phase == Phase.PRESS)
            diagnostic("recognized")
        if (c.replacingLocal && c.phase == Phase.PRESS) emit(TableIntent.DismissTapUi)
        when (c.phase) {
            Phase.PRESS -> if (c.double && c.item == null && scene.worldInput(c.start)) {
                scene.world?.fit()?.let(::navigate)
            } else if (c.double && c.item?.publicPile == true) {
                // Graveyard/Exile double-tap: the single tap already opened the search view; the second keeps it open.
                emit(TableIntent.SearchPile(c.item.id))
            } else if (c.double && c.item?.zone == PlayZone.LIBRARY) {
                // I-D52: nothing is drawn by hand; the single tap already opened (or shook) the Library
                Unit
            } else if (c.double && c.item?.viewport == "combat") {
                // CMB-003: a combat copy's double tap does nothing (its taps select it and open its Combat menu, CMB-032)
                Unit
            } else if (c.double && c.item?.zone == PlayZone.STACK) {
                single(c, explicit = true)
            } else if (c.double && c.item?.kind == TableItemKind.CARD && c.item.zone == PlayZone.HAND) {
                val id = c.scope?.contextId
                val item = scene.items.firstOrNull { it.cardId == id && it.zone == PlayZone.HAND }
                val destination = item?.let { handDoubleTapDestination(scene, it) }
                if (writable && id != null && destination != null) {
                    emit(TableIntent.Move(TableScope(id, listOf(id)), destination, c.sources.filterKeys { it == id }, handDoubleTap = true))
                }
            } else if (c.double && c.item?.kind == TableItemKind.CARD) {
                // TBL-043: the second tap of a card's double tap does nothing more than its first did (TBL-122); nothing is
                // turned by hand
                Unit
            } else if (doubleTapEnabled && (c.item?.kind == TableItemKind.CARD ||
                c.item?.zone in listOf(PlayZone.LIBRARY, PlayZone.STACK) || c.item?.publicPile == true)) {
                // Opening personal UI never waits for double-tap recognition. The second gesture
                // dismisses that UI before drawing/rotating/entering explicit Stack actions.
                single(c)
                pending = Tap(c, time + doubleMillis, true)
                recentTap = pending; pendingCleared = null
            } else {
                single(c)
                // Empty taps remain immediate; retain only recognition metadata for navigation.
                if (doubleTapEnabled && c.item == null && (scene.worldInput(c.start) || c.panRegion.isCardPanel))
                    pending = Tap(c, time + doubleMillis, true)
            }
            Phase.DRAG -> {
                if (writable && c.scope != null && targetsExist(c.scope) && c.item?.let(scene::canDrag) == true)
                    c.destination?.let { d -> emit(TableIntent.Move(c.scope, d, c.sources, drag = true, fromHandRow = c.item.handZone != null)) }
            }
            Phase.HOLD -> if (holdInspects && peekId(c.item) != null) emit(TableIntent.Peek(null, released = true))
            Phase.FAN_TURN -> c.viewport?.turn?.takeIf { it.turns }?.let { turn -> glideFan(c, turn, time) }
            else -> Unit
        }
        // ZON-139: a fan a touch stopped mid-glide settles on a whole card once that touch, not a turn, ends
        stoppedTurn?.let { if (it.to != it.from) fanGlide = it }
        stoppedTurn = null
        settleCamera()
        preview = TableGesturePreview()
    }
    /** A second pointer cancels the single-pointer operation; lifting one never resumes a drag. */
    fun transform(pan: TablePoint, scale: Float, centroid: TablePoint) {
        if (!scale.isFinite() || scale <= 0f) return
        if (capture?.double == true && capture?.item?.kind == TableItemKind.CARD) diagnostic("nearMiss:secondPointer")
        pendingCleared = "secondPointer"; pending = null
        if (capture?.phase == Phase.HOLD && holdInspects) emit(TableIntent.Peek(null))
        held(false)
        touched(false)
        capture?.let(::restFan)
        capture?.phase = Phase.TRANSFORM
        preview = TableGesturePreview()
        if (!transforming) {
            transformRegion = if (capture != null) capture?.panRegion else scene.panRegion(centroid)
            transforming = true
        }
        val region = transformRegion
        if (region != WORLD_PAN_REGION) {
            val port = scene.viewports.firstOrNull { it.id == region } ?: return
            // Pinching a scroll viewport must never zoom the battlefield, even at its scroll limit.
            val vertical = port.maxScrollY > 0 && (port.maxScroll == 0f || abs(pan.y) > abs(pan.x))
            val next = if (vertical) (port.scrollY - pan.y).coerceIn(0f, port.maxScrollY)
                else (port.scroll - pan.x).coerceIn(0f, port.maxScroll)
            scene = scene.copy(viewports = scene.viewports.map { if (it.id != port.id) it
                else if (vertical) it.copy(scrollY = next) else it.copy(scroll = next) })
            if (port.maxScroll > 0 || port.maxScrollY > 0) emit(TableIntent.Scroll(port.id, next, vertical))
            return
        }
        val old = navigationCamera ?: scene.camera
        if (world == null) return
        val zoom = (old.zoom * scale).coerceIn(requireNotNull(world).minZoom, TablePresentation.MAX_ZOOM)
        val center = requireNotNull(world).viewport.center
        val anchorX = centroid.x - center.x
        val anchorY = centroid.y - center.y
        // centroid is the CURRENT centroid; keep the previous centroid's world point under it.
        val next = TableCamera(old.x + (anchorX - pan.x) / old.zoom - anchorX / zoom,
            old.y + (anchorY - pan.y) / old.zoom - anchorY / zoom, zoom)
        navigate(next, elastic = true)
    }
    /** TBL-012, WEB-031: zooms the table to fit, as a double tap on the empty battlefield does. */
    fun fit() { scene.world?.fit()?.let { navigate(it) } }
    fun panBy(x: Float, y: Float) = navigate(scene.camera.copy(x = scene.camera.x + x, y = scene.camera.y + y))
    /** WEB-029: pans the table by [dx], [dy] dp on the screen (the wheel sideways, the middle button), within its bounds. */
    fun panScreen(dx: Float, dy: Float) {
        val camera = scene.camera
        navigate(camera.copy(x = camera.x + dx / camera.zoom, y = camera.y + dy / camera.zoom))
    }
    /** WEB-029: zooms the battlefields by [factor] around [at] (dp on the table), within 0.65–2×, as a pinch there would. */
    fun zoomAt(at: TablePoint, factor: Float) {
        transform(TablePoint(0f, 0f), factor, at)
        cancel()
    }
    /** SYS-212: pans the table by itself from [from], where it is, to [to] over [millis], leaving the camera [end] (in place of a pan
     * of its own still under way, and of a spring back). */
    fun glideTo(from: TableCamera, to: TableCamera, end: TableCamera, millis: Int) {
        spring = null
        cameraGlide = CameraGlide(from, to, end, millis.coerceAtLeast(1))
    }
    /** SYS-212: a frame at [time] (ms) of the table's own pan, easing out as cards do (TBL-038). It stands still while a finger is down
     * (a tap lets it go on, the player's own move ends it) and while [held] (cards are flying), going on once that has been over
     * for a few frames. */
    fun glide(time: Long, held: Boolean = false) {
        val g = cameraGlide ?: return
        if (held || capture != null) { g.frame = null; g.quiet = 0; return }
        if (g.quiet < GLIDE_QUIET_FRAMES) { g.quiet++; return }
        val last = g.frame
        g.frame = time
        if (last == null) return
        g.played += (time - last).coerceAtLeast(0)
        val t = g.played.toFloat() / g.millis
        if (t >= 1f) return finishGlide()
        val eased = 1f - (1f - t) * (1f - t)
        fun mix(a: Float, b: Float) = a + (b - a) * eased
        TableCamera(mix(g.from.x, g.to.x), mix(g.from.y, g.to.y), mix(g.from.zoom, g.to.zoom)).let { glideCamera(it, it) }
    }
    /** SYS-212: the table's own pan is where it goes at once (it has played, or the table is made anew). */
    fun finishGlide() {
        val g = cameraGlide ?: return
        cameraGlide = null
        glideCamera(g.to, g.end)
    }
    /** Shows [camera], the table's layout keeping [left] (the same but for a camera never touched, TBL-121). */
    private fun glideCamera(camera: TableCamera, left: TableCamera) {
        glidedTo = left
        scene = scene.copy(camera = camera)
        emit(TableIntent.Camera(left))
    }
    private fun navigate(camera: TableCamera, elastic: Boolean = false) {
        spring = null
        cameraGlide = null
        onNavigate()
        gestureNavigated = true
        navigationCamera = camera.takeIf { elastic }
        val bounded = gestureWorld ?: world
        val next = if (elastic) bounded?.resist(camera) else bounded?.clamp(camera)
        publishCamera(next ?: camera)
    }
    private fun publishCamera(camera: TableCamera) {
        scene = scene.copy(camera = camera) // coalesce rapid pointer frames without losing personal navigation deltas
        emit(TableIntent.Camera(camera))
    }
    /** ZON-139: shows the landscape fan [viewport] turned [value] dp. */
    private fun turnFan(viewport: String, value: Float) {
        fanTurn[viewport] = value
        emit(TableIntent.Scroll(viewport, value))
    }
    /** ZON-139: the fan let go: a flick carries it on a little, slowing down; it always comes to rest on a whole card. */
    private fun glideFan(c: Capture, turn: HandFan.Turning, time: Long) {
        val port = c.viewport ?: return
        val from = fanTurn[port.id] ?: turn.value
        val first = c.turnSamples.firstOrNull()
        val last = c.turnSamples.lastOrNull()
        // dp/s the finger moved sideways over its last moments (0 when it rested before letting go)
        val flick = if (first == null || last == null || last.first - first.first <= 0 || time - last.first > FLICK_WINDOW_MILLIS) 0f
            else (last.second - first.second) / ((last.first - first.first) / 1000f)
        val carried = if (abs(flick) < MIN_FLICK) 0f else -flick * FAN_GLIDE_SECONDS
        val to = turn.settled(from + carried)
        if (abs(to - from) < .5f) {
            turnFan(port.id, to); fanTurn.remove(port.id)
            fanLog("turned", port.id, turn, c.handStart, to, 0f)
            return
        }
        fanGlide = FanGlide(port.id, from, to, turn, if (carried == 0f) 0f else flick, c.handStart)
    }
    /** ZON-139: a turn ended without letting go (a second finger, a cancel): the fan rests on the nearest whole card. */
    private fun restFan(c: Capture) {
        if (c.phase != Phase.FAN_TURN) return
        val turn = c.viewport?.turn ?: return
        val at = fanTurn.remove(c.viewport.id) ?: return
        val to = turn.settled(at)
        turnFan(c.viewport.id, to); fanTurn.remove(c.viewport.id)
        fanLog("turned (interrupted)", c.viewport.id, turn, c.handStart, to, 0f)
    }
    /** ZON-139 (logging rule): one line for each turn of the fan once it rests: from where to where, and what is turned away. */
    private fun fanLog(how: String, viewport: String, turn: HandFan.Turning, from: Float, to: Float, flick: Float) {
        val (left, right) = turn.hidden(to)
        AppLog.info("table", "Hand fan $how ($viewport): first card in view ${turn.first(from)} -> ${turn.first(to)} of " +
            "${turn.cards.size} (${turn.slots} in view" + (if (flick != 0f) ", flick ${flick.toInt()} dp/s" else "") + "); " +
            "turned away left ${left.size} $left, right ${right.size} $right")
    }
    private fun pull(viewport: String, offset: Float) {
        if (offset == 0f) handPull.remove(viewport) else handPull[viewport] = offset
        emit(TableIntent.Overscroll(viewport, offset))
    }
    /** ZON-081: a hand pulled past its end springs back on release. */
    private fun settleHand() {
        val (viewport, from) = handPull.entries.firstOrNull { it.value != 0f }?.toPair() ?: return
        if (handSpring == null) handSpring = HandSpring(viewport, from)
    }
    private fun settleCamera() {
        settleHand()
        gestureWorld = null
        // D2: a tap leaves the camera where it is (past the usual bounds, after a panel closed, until the next pan)
        val navigated = gestureNavigated
        gestureNavigated = false
        if (navigationCamera == null) return
        navigationCamera = null
        if (!navigated) return
        val target = world?.clamp(scene.camera) ?: return
        panLog("ends", scene.camera, target)
        if (target != scene.camera) spring = SpringReturn(scene.camera, target)
    }
    /** SYS-150 (logging rule, owner-reported 2026-12-15): a pan's start and end with an Automatum panel open over the table's
     * bottom: the panel's room, how far up the table may pan with it and without it, and where the pan settles. Once a pan each,
     * never for its frames; nothing without a panel. */
    private fun panLog(what: String, camera: TableCamera, settles: TableCamera? = null) {
        val inset = panelInset()
        if (inset <= 0f) return
        val base = scene.world ?: return
        val far = camera.copy(y = Float.MAX_VALUE / 4)
        AppLog.info("table", "Pan $what with a panel open over the table's bottom: its room $inset dp; the camera at " +
            "${camera.y} (zoom ${camera.zoom}), up to ${base.withBottomInset(inset).clamp(far).y} with the panel " +
            "(${base.clamp(far).y} without)" + (settles?.let { " settles at ${it.y}" } ?: ""))
    }
    fun cancel() {
        if (capture?.phase == Phase.HOLD && holdInspects) emit(TableIntent.Peek(null))
        capture?.let(::restFan)
        stoppedTurn?.let { if (it.to != it.from) fanGlide = it }
        stoppedTurn = null
        held(false)
        touched(false)
        if (capture?.double == true && capture?.item?.kind == TableItemKind.CARD) diagnostic("nearMiss:cancelled")
        capture = null; pendingCleared = "cancelled"; pending = null; preview = TableGesturePreview()
        transforming = false; transformRegion = null
        settleCamera()
    }
    fun actions(item: TableItem) {
        val id = item.cardId ?: item.cards.firstOrNull().takeIf { item.zone == PlayZone.LIBRARY }
        val scope = id?.let { TableScope(it, listOf(it)) }
        single(Capture(item, item.bounds.center, 0, scope, null,
            sources = scene.sources.filterKeys { it in scope?.cardIds.orEmpty() }), explicit = true)
    }
    private fun targetsExist(scope: TableScope) = scope.cardIds.all { id -> scene.items.any { it.cardId == id || id in it.cards } }
    private fun single(c: Capture, explicit: Boolean = false) {
        val item = c.item
        if (item != null && scene.items.none { it.id == item.id }) return
        if (!explicit && c.suppressTapUi) {
            // Closing this card's ring is the single-tap action, but still seeds a normal double tap.
            return
        }
        tapOnHand = item?.kind == TableItemKind.HAND || item?.zone == PlayZone.HAND
        tapPoint = c.start
        if (item == null || item.kind == TableItemKind.HAND) {
            emit(TableIntent.EmptyTap)
        } else if (c.scope == null || targetsExist(c.scope)) {
            val event = TableIntent.Actions(item.id, if (item.kind == TableItemKind.CARD) c.scope else null)
            // Private binding for the Actions host. The personal event need not disclose Library order/IDs.
             capturedActions = event.copy(sources = c.sources,
                 topId = if (item.zone == PlayZone.LIBRARY) c.scope?.contextId else null)
             actionItem = item
            emit(event)
        }
    }
    private fun destination(p: TablePoint, scope: TableScope?): TableDestination? {
        val destination = rawDestination(p, scope) ?: return null
        return scope?.let { scene.ownerMoveDestination(it.contextId, destination) } ?: destination
    }
    private fun rawDestination(p: TablePoint, scope: TableScope?): TableDestination? {
        if (scene.cardPanels.any { it.bounds.contains(p) }) return null
        scene.items.firstOrNull { it.kind == TableItemKind.HAND && it.bounds.contains(p) }?.let { hand ->
            val cards = scene.items.filter { it.kind == TableItemKind.CARD && it.zone == PlayZone.HAND && it.viewport == hand.id && it.cardId !in scope?.cardIds.orEmpty() }
                .sortedBy { it.bounds.x }
            val index = cards.indexOfFirst { p.x < it.bounds.center.x }.let { if (it < 0) cards.size else it }
            return TableDestination.Container(hand.id, PlayZone.HAND, handGap = org.asyncttwiz.protocol.IdentityGap(
                cards.getOrNull(index - 1)?.cardId, cards.getOrNull(index)?.cardId))
        }
        // Stack drawings are faces of the container, not battlefield pile targets. Resolve the
        // entire visible pile before its top card (and independently of the count badge routing).
        scene.items.firstOrNull { it.zone == PlayZone.STACK && it.kind == TableItemKind.PILE &&
            (it.stackBadge.contains(p) || it.visible.any { bounds -> bounds.contains(p) }) }?.let {
            if (scope?.cardIds?.any { id -> scene.items.any { card -> card.cardId == id && card.zone == PlayZone.STACK } } == true) return null
            if (scope == null) return null
            // ZON-022: of library cards, only a library's own top card dragged alone goes onto the Stack (as the panels' Stack action).
            val fromLibrary = scope.cardIds.filter { id -> scene.sources[id]?.containerId.let { source ->
                scene.items.any { item -> item.id == source && item.zone == PlayZone.LIBRARY } } }
            val libraryTop = scope.cardIds.singleOrNull()?.let { id -> scene.sources[id]?.takeIf { source -> source.libraryTop &&
                scene.items.any { item -> item.id == source.containerId && item.zone == PlayZone.LIBRARY && !item.temp } } } != null
            if (fromLibrary.isNotEmpty() && !libraryTop) return null
            return TableDestination.Container(it.id, PlayZone.STACK)
        }
        if (scene.worldInput(p)) scene.combatDestination(p)?.let { return TableDestination.Combat(it) }
        // CMB-007: the rest of the combat panel (its headers, its margins) takes no drop
        if (scene.worldInput(p) && scene.combatPanel?.contains(p) == true) return null
        // ZON-077: a battlefield card dropped anywhere on the battlefields stays where the layout puts it (no move)
        if (scope != null && scope.cardIds.all { id -> scene.items.any { it.cardId == id && it.battlefieldCard } } &&
            scene.worldInput(p) && scene.fields.any { it.bounds.contains(p) }) return null
        val hit = scene.items.asReversed().firstOrNull { i -> i.cardId !in (scope?.cardIds ?: emptyList()) && i.visible.any { it.contains(p) } }
        if (hit != null) {
            // A face inside a Hand is still a drop onto that Hand, not an ordinary battlefield pile.
            if (hit.kind == TableItemKind.CARD && hit.zone == PlayZone.HAND)
                return TableDestination.Container(hit.viewport, PlayZone.HAND)
            if (hit.kind == TableItemKind.PILE || hit.kind == TableItemKind.HAND)
                return hit.zone?.let { TableDestination.Container(hit.id, it) }
            if (hit.kind == TableItemKind.CARD && hit.zone == PlayZone.BATTLEFIELD && !hit.projection)
                return TableDestination.CardPile(requireNotNull(hit.cardId), scene.sources[hit.cardId])
            if (hit.kind != TableItemKind.CARD) return null
        }
        if (!scene.worldInput(p)) return null
        val f = scene.fields.firstOrNull { it.bounds.contains(p) } ?: return null
        val x = p.x - f.originX
        val y = if (f == scene.fields.last()) f.gridBounds.bottom - p.y else p.y - f.gridBounds.y
        // The battlefield feels infinite: drags may land left of column 0. Rows stay non-negative.
        return TableDestination.Grid(f.containerId, floor(x / scene.columnPitch).toInt(), floor(y / f.rowHeight).toInt().coerceAtLeast(0))
    }
    private fun distance(a: TablePoint, b: TablePoint) = hypot(a.x - b.x, a.y - b.y)
}

private val String?.isCardPanel get() = this?.startsWith("cardPanel/") == true
/** A real card on a battlefield (not a combat copy, a Stack drawing or a panel card). */
val TableItem.battlefieldCard get() = kind == TableItemKind.CARD && zone == PlayZone.BATTLEFIELD && !projection &&
    viewport != "combat" && !viewport.startsWith("cardPanel/")
/** A Graveyard or Exile pile control (not a card inside a panel). */
val TableItem.publicPile get() = kind == TableItemKind.PILE && zone in PublicPiles.zones
/** The same semantic destination and Move intent as a drag; no special mutation/animation path. */
fun handDoubleTapDestination(scene: TableScene, item: TableItem): TableDestination? {
    if (item.zone != PlayZone.HAND) return null
    if ("Land" !in StackContexts.types(item.frontTypeLine)) return scene.items.firstOrNull { it.zone == PlayZone.STACK && it.kind == TableItemKind.PILE }
        ?.let { TableDestination.Container(it.id, PlayZone.STACK) }
    val field = scene.fields.firstOrNull { it.owner == item.owner } ?: return null
    val occupied = scene.sources.values.filter { it.containerId == field.containerId }.mapNotNull { it.placement }
        .filter { it.row == 0f }.map { it.column.toInt() }.toSet()
    val column = generateSequence(0) { it + 1 }.first { it !in occupied }
    return TableDestination.Grid(field.containerId, column, 0)
}
