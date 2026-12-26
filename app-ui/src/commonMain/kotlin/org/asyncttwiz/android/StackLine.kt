package org.asyncttwiz.android

import org.asyncttwiz.protocol.Faults
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.asyncttwiz.automatum.PlayerNames
import org.asyncttwiz.automatum.StackAbilityText
import org.asyncttwiz.protocol.CardVisibility
import org.asyncttwiz.protocol.CombatStackRules
import org.asyncttwiz.protocol.MtgRef
import org.asyncttwiz.protocol.MtgStackItem
import org.asyncttwiz.protocol.MtgStackKind
import org.asyncttwiz.protocol.PlayZone

/**
 * STK-057 (owner playtest 2026-11-07, Fractured Sanity): the line saying what the other player's top Stack entry is while
 * you hold priority over it: "Bob cast Fractured Sanity · each opponent mills 14 cards", "Fractured Sanity's cycling
 * trigger · each opponent mills 4 cards", with its chosen modes, X and targets: each target named where its text names it
 * (owner 2026-11-07: "Bob cast Storm Spark · deals 3 damage to Ember Cub", the name in its controller's colour), else after
 * it ("… → Ember Herald"). Hidden cards are never named (HIS-062: "a card").
 */
object StackLine {
    /** The Stack items whose short text was logged lately: a line is built again for every board. */
    private val shortLogged = ArrayDeque<String>()

    /** STK-130: one `D/stack-text` line per Stack item with its whole and its short text, for the problem report. */
    @org.asyncttwiz.appui.Synchronized private fun noteShort(item: String, full: String?, short: String) {
        if (item in shortLogged) return
        shortLogged.addLast(item)
        if (shortLogged.size > 64) shortLogged.removeFirst()
        AppLog.debug("stack-text", "Short text of $item: '${full?.replace('\n', ' ')}' → '$short'")
    }

    /** The line's words for [viewer] on [play] ([pieces]), or null. */
    fun text(play: TableBoard, viewer: String, names: Map<String, String>): String? = pieces(play, viewer, names)?.plain()

    /** The line for [viewer] on [play] as pieces (target names carry their controllers), or null: nothing on the Stack, the
     * top entry is their own, or they don't hold priority. [names]: the players' names by account id. */
    fun pieces(play: TableBoard, viewer: String, names: Map<String, String>): List<StackTextPiece>? {
        val top = CombatStackRules.stack(play.board).cards.firstOrNull() ?: return null
        val item = play.board.stackEffects.singleOrNull { it.id == top }?.item ?: return null
        if (item.controller == viewer || play.board.priority?.holder != viewer) return null
        return entryPieces(play, top, viewer, names)
    }

    /** STK-057 (owner, 2026-11-09): the line as the band shows it: its main part ("Bob cast Storm Spark") and the rest under
     * it, smaller ("deals 3 damage to Ember Cub", with X and the targets that follow it), empty when there is none. */
    fun split(pieces: List<StackTextPiece>): Pair<List<StackTextPiece>, List<StackTextPiece>> {
        val rest = pieces.drop(1).toMutableList()
        rest.firstOrNull()?.let { first ->
            val text = first.text.removePrefix(" · ").trimStart()
            if (text.isEmpty()) rest.removeAt(0) else rest[0] = first.copy(text = text)
        }
        return pieces.take(1) to rest
    }

    /** The line's words for the Stack entry [top] as [viewer] sees it, whoever controls it and holds priority (HIS-112: a
     * play shown names it so), or null when it isn't an entry Automatum made. */
    fun entryPieces(play: TableBoard, top: String, viewer: String, names: Map<String, String>): List<StackTextPiece>? {
        val effect = play.board.stackEffects.singleOrNull { it.id == top } ?: return null
        val item = effect.item ?: return null
        fun called(player: String) = PlayerNames.of(names, player, "The other player", "StackLine")
        val decoded = StackAbilityText.decoded(item)
        // CR 112.2 (push review 2026-12-24): who cast a spell stays so when another player gains control of it; its "you" and colours are its controller's
        val caster = decoded?.controller?.value ?: item.controller
        val who = if (caster == viewer) "You" else called(caster)
        // STK-212: the viewer's own entry is "Your copy of …", never "You's"
        val whose = if (item.controller == viewer) "Your" else "${called(item.controller)}'s"
        val card = CombatStackRules.inspection(play.board, top)
        val visible = card != null && !effect.faceDown && (effect.frozen != null || CardVisibility.isVisibleFaceUp(play.board, card, viewer))
        val face = if (!visible || card == null) null else play.definitions.firstOrNull { it.digest == card.definition }?.definition?.faces
            ?.let { faces -> faces.firstOrNull { it.faceId == card.faceId } ?: faces.firstOrNull() }
        val name = face?.shownName?.takeIf { it.isNotBlank() }
        val ability = if (visible) StackAbilities.of(play, top, viewer) else null
        val head = when (item.kind) {
            MtgStackKind.Spell -> "$who cast ${name ?: unnamed(visible, "a card", top)}"
            MtgStackKind.SpellCopy -> "$whose copy of ${name ?: unnamed(visible, "a spell", top)}"
            // D7: a copied ability by what it copies ("Copy of Bre of Clan Stoutarm's triggered ability")
            MtgStackKind.Activated, MtgStackKind.Triggered -> ability?.let { if (it.copy) it.name else "${it.source}'s ${it.kind.replaceFirstChar { c -> c.lowercase() }}" }
                ?: unnamed(visible, "$whose ability", top)
        }
        val engine = decoded.takeIf { visible }
        // The effect with its targets in place (owner 2026-11-07); the targets it doesn't name follow it
        val targeted = if (engine != null) StackAbilityText.targetedEffect(engine, face?.rulesText, name) else null
        if (engine != null && targeted != null) noteShort(top, StackAbilityText.text(engine, face?.rulesText), targeted.text { "<target>" })
        val shortEffect: List<StackTextPiece>? = when {
            !visible -> null
            targeted != null -> StackTargetText.pieces(play, item, targeted, viewer, names)
            engine != null -> null
            // A spell without the engine's data (a board made by hand): its first printed line, for an instant or sorcery
            item.kind == MtgStackKind.Spell && face != null && ("Instant" in face.typeLine || "Sorcery" in face.typeLine) ->
                face.rulesText.lines().firstOrNull { it.isNotBlank() }?.let { StackTargetText.controllerWords(item, StackAbilityText.short(it, name), viewer, names) }
            else -> null
        }?.takeIf { it.plain().isNotEmpty() }
        // X shows filled into the effect; where the effect doesn't say it, after it
        val x = item.values.filterKeys { engine == null || it != "X" || !StackAbilityText.mentionsX(engine, face?.rulesText) }
            .map { (n, v) -> "$n = $v" }
        val unplaced = if (targeted != null) StackTargetText.unplaced(item, targeted) else item.targets.values.flatten()
        val pieces = mutableListOf(StackTextPiece(head))
        if (shortEffect != null) { pieces += StackTextPiece(" · "); pieces += shortEffect }
        x.forEach { pieces += StackTextPiece(" · $it") }
        if (unplaced.isNotEmpty()) {
            pieces += StackTextPiece(" → ")
            unplaced.forEachIndexed { i, ref ->
                if (i > 0) pieces += StackTextPiece(", ")
                pieces += StackTextPiece(StackAbilities.targetName(play, ref, viewer, names, you = "you", hidden = "a card"),
                    StackTargetText.controller(play, ref))
            }
        }
        return pieces
    }
}

/**
 * STK-058 (owner playtest 2026-11-07): where the top Stack entry's targets are on the table: [items] the scene items of
 * the targets shown there (a battlefield card, a Graveyard or Exile pile holding one, a player's life square), [stack]
 * when one is another Stack entry; [own] whether the viewer controls it. Lower entries' targets show only in the Stack
 * list (STK-018).
 */
data class StackTargetMarks(val entry: String, val own: Boolean, val items: List<String>, val stack: Boolean, val label: String)

object StackTargets {
    /** The marks of [play]'s top Stack entry on [scene] for [viewer], or null when it has no targets. */
    fun of(play: TableBoard, scene: TableScene, viewer: String, names: Map<String, String>): StackTargetMarks? {
        val top = CombatStackRules.stack(play.board).cards.firstOrNull() ?: return null
        val item: MtgStackItem = play.board.stackEffects.singleOrNull { it.id == top }?.item ?: return null
        val targets = item.targets.values.flatten().distinct().takeIf { it.isNotEmpty() } ?: return null
        val entries = play.board.stackEffects.filter { it.item != null }
        var stack = false
        val items = targets.mapNotNull { ref ->
            if (ref is MtgRef.StackItem || entries.any { it.item?.id == ref }) { stack = true; return@mapNotNull null }
            when (ref) {
                is MtgRef.Player -> scene.items.firstOrNull { it.id == "life/${ref.accountId}" }?.id
                is MtgRef.Card -> scene.items.firstOrNull { it.cardId == ref.cardId && it.zone == PlayZone.BATTLEFIELD && !it.projection &&
                    it.viewport != "combat" && it.kind == TableItemKind.CARD && it.visible.isNotEmpty() }?.id
                    ?: play.board.cards.singleOrNull { it.id == ref.cardId }?.containerId?.let { pile ->
                        scene.items.firstOrNull { it.id == pile && it.kind == TableItemKind.PILE &&
                            (it.zone == PlayZone.GRAVEYARD || it.zone == PlayZone.EXILE) }?.id }
                is MtgRef.StackItem -> null
            }
        }.distinct()
        val label = "Targets of the top Stack entry: " + targets.joinToString(", ") {
            StackAbilities.targetName(play, it, viewer, names, you = "you", hidden = "a card") }
        return StackTargetMarks(top, item.controller == viewer, items, stack, label)
    }
}

/** The point where the line from [this] rectangle's centre towards [toward] leaves it, [gap] beyond its edge. */
fun TableBounds.edgeToward(toward: TablePoint, gap: Float = 0f): TablePoint {
    val c = center
    val dx = toward.x - c.x; val dy = toward.y - c.y
    if (dx == 0f && dy == 0f) return c
    val sx = if (dx == 0f) Float.MAX_VALUE else (width / 2 + gap) / kotlin.math.abs(dx)
    val sy = if (dy == 0f) Float.MAX_VALUE else (height / 2 + gap) / kotlin.math.abs(dy)
    val s = minOf(sx, sy, 1f)
    return TablePoint(c.x + dx * s, c.y + dy * s)
}

/** STK-058, Stack animation step 5: the last arrows drawn of a top entry ([entry]), in dp: each target's bounds and the
 * arrow's ends, the ringed Stack, and their colour; kept so they fade out as the entry resolves. */
private class DrawnArrows(val entry: String, val color: Color) {
    var targets: List<TableBounds> = emptyList()
    var arrows: List<Pair<TablePoint, TablePoint>> = emptyList()
    var ring: TableBounds? = null
}

/**
 * STK-058: the top Stack entry's target arrows, for both players: from the Stack to each target on the table, in the
 * entry's controller's colour, with a soft highlight round each target in the same colour (not the violet of picking
 * targets, STK-047); a target that is another Stack entry rings the Stack itself. Drawn only: taps reach the table.
 * Stack animation (owner spec 2026-11-14): on the live table [animation] grows them (step 4: each from the entry to its
 * target, several [StackSchedule.ARROW_STAGGER_MILLIS] apart, each target's highlight fading in as its arrow arrives; none
 * before the step starts), and when the entry leaves the Stack they fade out as its effect plays (step 5); in timeline mode
 * (no [animation]) they are simply drawn. STK-126 (owner playtest 2026-11-27): while the viewer casts or picks (no [animation]
 * then either: drawn whole, never growing again) a target that is also one of their own legal or picked targets ([picking], ids
 * as the table's violet glow takes them) has its violet frame drawn again over the highlight, the violet on top; [pressed] the
 * item a finger is down on and how far its glow has grown (TBL-117).
 */
@Composable
fun StackTargetArrows(play: TableBoard, scene: TableScene, viewer: String, names: Map<String, String>,
    animation: StackAnimation? = null, multiplier: Float = 1f, picking: Set<String> = emptySet(), picked: Set<String> = emptySet(),
    pressed: () -> Pair<String, Float>? = { null }, bounds: (TableItem) -> TableBounds) {
    val marks = StackTargets.of(play, scene, viewer, names)
    val stack = scene.stackRegion ?: scene.items.firstOrNull { it.zone == PlayZone.STACK && it.kind == TableItemKind.PILE }?.bounds
    // Step 5: the arrows of an entry that left the Stack fade where they were drawn last
    val last = remember { arrayOfNulls<DrawnArrows>(1) }
    val fading = remember { mutableStateOf<DrawnArrows?>(null) }
    val fade = remember { androidx.compose.animation.core.Animatable(1f) }
    val previous = last[0]
    if (animation != null && previous != null && previous.entry != marks?.entry &&
        previous.entry !in CombatStackRules.stack(play.board).cards && fading.value !== previous) {
        last[0] = null
        fading.value = previous
    }
    fading.value?.let { gone -> LaunchedEffect(gone) {
        // A take-back or a board jumped to leaves nothing of them on screen
        if (animation?.takenAsIs == true) { if (fading.value === gone) fading.value = null; return@LaunchedEffect }
        fade.snapTo(1f)
        fade.animateTo(0f, androidx.compose.animation.core.tween(
            (StackSchedule.ARROW_FADE_MILLIS / cardMoveMultiplier(multiplier)).toInt().coerceAtLeast(1)))
        if (fading.value === gone) fading.value = null
    } }
    fading.value?.let { gone ->
        Canvas(Modifier.fillMaxSize()) {
            val d = density
            val a = fade.value
            for (b in gone.targets) highlight(b, gone.color, d, a)
            for ((from, to) in gone.arrows) targetArrow(Offset(from.x * d, from.y * d), Offset(to.x * d, to.y * d), gone.color, d, a)
            gone.ring?.let { highlight(it, gone.color, d, a) }
        }
    }
    if (marks == null || stack == null) return
    val color = if (marks.own) OwnTableColor else OpponentTableColor
    val targets = marks.items.mapNotNull { id -> scene.items.firstOrNull { it.id == id } }
    val drawn = remember(marks.entry, color) { DrawnArrows(marks.entry, color) }
    SideEffect { last[0] = drawn }
    Canvas(Modifier.fillMaxSize().testTag("stack-target-arrows").semantics { contentDescription = marks.label }) {
        val d = density
        // Where each target is drawn now (read while drawing, so a moving card redraws only the canvas); step 4's growth too
        val now = targets.map(bounds)
        val arrows = ArrayList<Pair<TablePoint, TablePoint>>(now.size)
        // STK-126 (owner playtest 2026-11-27): a target the viewer may pick too (while they cast or pick) keeps its violet frame on
        // top, the highlight ringing it just outside, so both show
        fun violet(item: TableItem, ids: Set<String>) = item.cardId in ids || item.sourceId in ids || item.id in ids
        val press = pressed()
        val grownBy = FloatArray(now.size) { i -> animation?.arrowProgress(marks.entry, i) ?: 1f }
        for ((i, b) in now.withIndex()) {
            val from = stack.edgeToward(b.center)
            arrows += from to b.edgeToward(stack.center, 3f)
            if (grownBy[i] <= 0f) continue
            val item = targets[i]
            val chosen = violet(item, picked)
            if (!chosen && !violet(item, picking)) { highlight(b, color, d, grownBy[i]); continue }
            val scale = scene.glowScale(item)
            highlight(b, color, d, grownBy[i], spread = VIOLET_CLEARANCE * scale)
            targetGlowFrame(b, if (item.kind == TableItemKind.CARD) 2f else 0f,
                if (chosen) 1f else press?.takeIf { it.first == item.id }?.second ?: 0f, scale)
        }
        for ((i, arrow) in arrows.withIndex()) {
            val grown = grownBy[i]
            if (grown <= 0f) continue
            val (from, to) = arrow
            val tip = TablePoint(from.x + (to.x - from.x) * grown, from.y + (to.y - from.y) * grown)
            targetArrow(Offset(from.x * d, from.y * d), Offset(tip.x * d, tip.y * d), color, d)
        }
        val ringed = marks.stack && (animation?.arrowProgress(marks.entry, now.size) ?: 1f) > 0f
        if (ringed) highlight(stack, color, d, animation?.arrowProgress(marks.entry, now.size) ?: 1f)
        drawn.targets = now
        drawn.arrows = arrows
        drawn.ring = stack.takeIf { marks.stack }
    }
}

/** STK-126: how far (dp, × the glow's scale) a target's highlight moves out to ring a violet frame drawn over it. */
private const val VIOLET_CLEARANCE = 7f

/** A soft highlight round [b] (dp) in [color]: a wide faint halo and a thin line, [spread] dp further out; [alpha] fades it in or out. */
private fun DrawScope.highlight(b: TableBounds, color: Color, d: Float, alpha: Float = 1f, spread: Float = 0f) {
    val halo = 4f + spread
    val line = 2f + spread
    drawRoundRect(color.copy(alpha = .22f * alpha), Offset((b.x - halo) * d, (b.y - halo) * d),
        Size((b.width + 2 * halo) * d, (b.height + 2 * halo) * d), CornerRadius((6f + spread) * d), style = Stroke(5f * d))
    drawRoundRect(color.copy(alpha = .85f * alpha), Offset((b.x - line) * d, (b.y - line) * d),
        Size((b.width + 2 * line) * d, (b.height + 2 * line) * d), CornerRadius((4f + spread) * d), style = Stroke(1.5f * d))
}

/** An arrow from [start] to [end] (px), its head at [end]: as a block's arrow (CMB-031), a little wider, with a white
 * edge so it reads over cards; [alpha] fades it out. */
private fun DrawScope.targetArrow(start: Offset, end: Offset, color: Color, d: Float, alpha: Float = 1f) {
    val dx = end.x - start.x; val dy = end.y - start.y
    val length = kotlin.math.sqrt(dx * dx + dy * dy).takeIf { it > 1f } ?: return
    val ux = dx / length; val uy = dy / length
    val head = minOf(9f * d, length / 2)
    val base = Offset(end.x - ux * head, end.y - uy * head)
    val tip = Path().apply {
        moveTo(end.x, end.y)
        lineTo(base.x - uy * head * .6f, base.y + ux * head * .6f)
        lineTo(base.x + uy * head * .6f, base.y - ux * head * .6f)
        close()
    }
    drawLine(Color.White.copy(alpha = .8f * alpha), start, base, 4.5f * d, cap = StrokeCap.Round)
    drawPath(tip, Color.White.copy(alpha = .8f * alpha), style = Stroke(2f * d))
    drawLine(color.copy(alpha = .9f * alpha), start, base, 2.5f * d, cap = StrokeCap.Round)
    drawPath(tip, color.copy(alpha = color.alpha * alpha))
}

/** [standIn] for a Stack entry without a name: a hidden one by design, a visible one a fault (reported). */
private fun unnamed(visible: Boolean, standIn: String, entry: String): String =
    if (!visible) standIn else Faults.placeholder("StackLine", "visible entry without a name", standIn, mapOf("entry" to entry))

/**
 * STK-126 (owner playtest 2026-11-27, problem-report logging): logs when the viewer's cast or pick ([casting]) starts or ends
 * over a top Stack entry with targets, whose arrows are drawn whole while they cast and grow or fade as usual again after.
 */
@Composable
fun StackArrowsWhileCastingLog(play: TableBoard, viewer: String, casting: Boolean) {
    val top = CombatStackRules.stack(play.board).cards.firstOrNull()
    val item = top?.let { id -> play.board.stackEffects.singleOrNull { it.id == id }?.item }
    val targets = item?.targets?.values?.flatten().orEmpty()
    val entry = top?.takeIf { targets.isNotEmpty() }
    val last = remember { booleanArrayOf(false) }
    LaunchedEffect(casting, entry) {
        val was = last[0]
        last[0] = casting
        if (entry == null || !casting && !was) return@LaunchedEffect
        val whose = if (item?.controller == viewer) "their own" else "the other player's"
        AppLog.info("stack", if (casting) "Target arrows of the top entry $entry ($whose; targets ${targets.joinToString()}) kept " +
            "drawn whole while ${viewer.take(8)} casts or picks, their own violet glow on top"
            else "${viewer.take(8)}'s cast or pick ended: the top entry $entry's arrows are drawn as usual again")
    }
}

/**
 * TBL-053 (owner playtest 2026-11-27, problem-report logging): logs each battlefield card that leaves its identical stack because
 * an entry on the Stack targets it (naming the entries), and each that rejoins it once none does.
 */
@Composable
fun TargetsApartLog(play: TableBoard, viewer: String) {
    val targeted = BattlefieldLayout.targeted(play.board)
    val shown = remember { arrayOf<Set<String>>(emptySet()) }
    LaunchedEffect(targeted) {
        val cards = if (targeted.isEmpty()) emptyList() else BattlefieldLayout.cards(play.board,
            play.definitions.associate { it.digest to it.definition }, AutomatumBoards.compute(play, viewer))
        val apart = BattlefieldLayout.apart(cards)
        val before = shown[0]
        shown[0] = apart
        for (card in apart - before) {
            val by = play.board.stackEffects.filter { e -> e.item?.targets?.values?.flatten().orEmpty()
                .any { (it as? MtgRef.Card)?.cardId == card } }.joinToString { it.id }
            AppLog.info("table", "Card $card lies apart from its identical stack on ${viewer.take(8)}'s table: targeted by $by")
        }
        for (card in before - apart) AppLog.info("table", "Card $card rejoins its identical stack on ${viewer.take(8)}'s table: " +
            if (card in targeted) "still targeted, but nothing identical lies beside it now" else "no entry on the Stack targets it now")
    }
}
