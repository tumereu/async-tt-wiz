package org.asyncttwiz.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PersonAddAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.automatum.CombatFlow
import org.asyncttwiz.automatum.CombatShown
import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.appui.drawCentredText

val ArrowColor = Color(0xff5f7a87)
val FightsColor = Color(0xffe8890c)
val PreviewRed = Color(0xffb3261e)
/** Life gained (CMB-029's preview, CMB-050's lifelink). */
val LifeGainGreen = Color(0xff237d68)

/**
 * What the combat area shows over the table's drawing (I-D32): the arrow of every block (CMB-031, both modes); with
 * Automatum on also the active target lane of the attacker's staging (CMB-028, its headers tappable), the selection and
 * what it fights (CMB-032), the attackers a picked blocker may block (CMB-034), the damage preview with the eye (CMB-029),
 * keyword badges and the chips of real cards in combat (CMB-035), the attacker's choices and the costs of combat on the
 * staged attackers and drafted blockers (CMB-036–CMB-038). Drawn only: taps reach the table beneath, except the headers
 * while staging, the attacking player's own staging chips, held chips and the eye.
 */
@Composable
fun CombatAreaOverlay(combat: CombatController?, play: TableBoard, scene: TableScene, viewer: String, writable: Boolean,
    /** The players' names by account (CMB-102: the "Choice" chip's hold tip names whose choice it is). */
    names: Map<String, String> = emptyMap(),
    /** TBL-117, CMB-034 (owner playtest 2026-11-06): the item a finger is down on and how far its glow has grown (0–1). */
    pressed: () -> Pair<String, Float>? = { null },
    /** CMB-028, CMB-034: the card (or combat copy) a finger is dragging now. */
    dragged: () -> String? = { null },
    /** CMB-001 (owner playtest 2026-11-11): what sat on a band that just closed ([scene] and [play] from before it closed),
     * drawn where it was while it fades out: nothing on it takes a touch. */
    leaving: Boolean = false,
    /** CMB-001 (owner playtest 2026-11-11): how far the battlefield above the band is drawn from its place now (dp, while the
     * band opens or closes): the chips on the band's upper edge go with it. */
    bandShift: () -> Float = { 0f },
    /** TBL-240 (owner 2026-11-25): where each card's chips and badges lie, so a touch on one that takes none of its own is the
     * card's; null: not kept (a closing band's, which takes no touch). */
    chipAreas: CombatChipAreas? = null, bounds: (TableItem) -> TableBounds) {
    val area = play.board.combat
    val port = scene.viewports.firstOrNull { it.id == "combat" }?.bounds
    val shown = if (combat != null) combat.readyOrLast(play) ?: CombatShown.NONE else CombatShown.NONE
    val choices = shown.choices
    val copies = scene.items.filter { it.viewport == "combat" && it.kind == TableItemKind.CARD && it.visible.isNotEmpty() }
    val byOccurrence = copies.associateBy { it.cardId }
    val blocks = CombatStackRules.blocks(area)
    val selected = combat?.selected
    val fights = selected?.let { s ->
        blocks.filter { it.first.sourceId == s }.map { it.second.sourceId } + blocks.filter { it.second.sourceId == s }.map { it.first.sourceId }
    }.orEmpty().toSet()
    val blocking = choices.declaring != null && !choices.attackers
    val staging = choices.declaring != null && choices.attackers
    val glowing = if (blocking && selected != null) choices.blocks[selected].orEmpty().toSet() else emptySet()
    val preview = shown.preview?.takeUnless { combat?.numbersHidden == true }
    // The creatures that deal the next combat damage, when the combat has first-strike damage (I-D31)
    val dealers = shown.preview?.dealt?.takeIf { d -> d.any { it.firstStrike } || AutomatumBoards.hadFirstStrikeStep(play.board) }
        ?.let { d -> d.filter { it.firstStrike == d.first().firstStrike }.map { it.source }.toSet() }.orEmpty()
    val active = if (staging && combat != null) combat.activeTarget(play) else null
    val activeLane = if (staging && scene.combatPanel != null) scene.combatLabels.firstOrNull { it.cardId == active } else null
    // CMB-036–CMB-038: the attacker's choices with the staged attackers, which only the attacking player changes
    val staged = area?.pairs.orEmpty().flatMap { it.attackers }.map { it.sourceId }.toSet()
    val attackChoices = if (staging) CombatFlow.attackChoices(play.board).filterKeys { it in staged } else emptyMap()
    val choosing = staging && writable && combat != null && viewer == choices.declaring
    val picking = if (choosing) combat?.picked else null
    val bands = attackChoices.values.mapNotNull { c -> c.band?.let { it to c.cardId } }.groupBy({ it.first }, { it.second })
        .filterValues { it.size >= 2 }
    val enlistedBy = attackChoices.values.flatMap { c -> c.enlisted.filter { it !in staged }.map { it to c.cardId } }.toMap()
    val enlistable = if (picking is CombatController.Picking.Enlist) choices.enlistable.filter { it !in staged }.toSet() else emptySet()
    // CMB-034, CMB-040: the viewer places blockers: their own, or the defender's to assume them
    val routes = LocalEngineRoutes.current
    val placing = blocking && writable && area != null &&
        (routes?.assuming() != null || (viewer == choices.declaring && routes?.mayAct() != false))
    if (area != null && port != null) Canvas(Modifier.fillMaxSize()) {
        val d = density
        fun Offset(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * d, y * d)
        clipRect(port.x * d, port.y * d, port.right * d, port.bottom * d) {
            // CMB-028: the active target's lane, framed in violet under its chip
            if (activeLane != null) drawRoundRect(AutomatumViolet.copy(alpha = .7f), Offset(activeLane.bounds.x + 2f, port.y + 1f),
                Size((activeLane.bounds.width - 4f) * d, (port.height - 2f) * d), CornerRadius(6 * d), style = Stroke(1.5f * d))
            for ((blocker, attacker) in blocks) {
                val from = byOccurrence[blocker.id]?.let(bounds) ?: continue
                val to = byOccurrence[attacker.id]?.let(bounds) ?: continue
                val down = from.center.y < to.center.y
                val hot = selected != null && (blocker.sourceId == selected || attacker.sourceId == selected)
                arrow(Offset(from.center.x, if (down) from.bottom + 1f else from.y - 1f),
                    Offset(to.center.x, if (down) to.y - 1f else to.bottom + 1f), if (hot) FightsColor else ArrowColor, d)
            }
            for (item in copies) {
                val card = item.sourceId ?: continue
                val b = bounds(item)
                fun frame(color: Color, width: Float, out: Float) = drawRoundRect(color, Offset(b.x - out, b.y - out),
                    Size((b.width + 2 * out) * d, (b.height + 2 * out) * d), CornerRadius(3 * d), style = Stroke(width * d))
                if (card in dealers) frame(PreviewRed.copy(alpha = .8f), 1.5f, 1f)
                if (card in glowing && item.cardId?.let { id -> area.pairs.any { p -> p.attackers.any { it.id == id } } } == true) {
                    // TBL-117 (owner playtest 2026-11-06): under a finger the glow grows a little and brightens
                    val press = pressed()?.takeIf { it.first == item.id }?.second ?: 0f
                    frame(AutomatumViolet.copy(alpha = .25f + .25f * press), 6f + 3f * press, 3f + 1.5f * press)
                    frame(AutomatumViolet, 1.5f, 1.5f)
                }
                if (card in fights) frame(FightsColor, 2.5f, 1.5f)
                if (card == selected) frame(AutomatumViolet, 3f, 2f)
            }
            // CMB-038: a band's copies joined by a violet bar on their arrows' side, with a tick to each member
            for (members in bands.values) {
                val boxes = copies.filter { it.sourceId in members }.map(bounds).sortedBy { it.x }
                if (boxes.size < 2) continue
                val down = port.center.y > boxes.first().center.y
                val y = if (down) boxes.maxOf { it.bottom } + 4f else boxes.minOf { it.y } - 4f
                drawLine(AutomatumViolet, Offset(boxes.first().center.x, y), Offset(boxes.last().center.x, y), 3f * d,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round)
                for (box in boxes) drawLine(AutomatumViolet, Offset(box.center.x, y), Offset(box.center.x, if (down) box.bottom else box.y), 3f * d)
            }
        }
        // CMB-036: while the viewer picks what a staged attacker enlists, the creatures it may enlist glow violet
        if (enlistable.isNotEmpty()) for (item in scene.items) {
            if (item.kind != TableItemKind.CARD || item.viewport == "combat" || item.zone != PlayZone.BATTLEFIELD || item.projection) continue
            if (item.sourceId !in enlistable || item.visible.isEmpty()) continue
            val b = bounds(item)
            val press = pressed()?.takeIf { it.first == item.id }?.second ?: 0f
            val out = 3f + 1.5f * press
            drawRoundRect(AutomatumViolet.copy(alpha = .25f + .25f * press), Offset(b.x - out, b.y - out),
                Size((b.width + 2 * out) * d, (b.height + 2 * out) * d), CornerRadius(4 * d), style = Stroke((6f + 3f * press) * d))
            drawRoundRect(AutomatumViolet, Offset(b.x - 1.5f, b.y - 1.5f), Size((b.width + 3f) * d, (b.height + 3f) * d),
                CornerRadius(3 * d), style = Stroke(1.5f * d))
        }
    }
    if (area != null && port != null && (placing || (choosing && scene.combatPanel != null))) {
        val movingCard by remember(scene.sources) { androidx.compose.runtime.derivedStateOf { dragged()?.let { scene.sources[it]?.sourceId ?: it } } }
        CombatSlots(scene, port, area, play, if (placing) CombatRole.BLOCKER else CombatRole.ATTACKER, active) { slot ->
            if (placing) {
                val mover = movingCard ?: selected
                val attackers = area.pairs.firstOrNull { it.id == slot.pairId }?.attackers.orEmpty()
                mover != null && attackers.isNotEmpty() && attackers.all { it.sourceId in choices.blocks[mover].orEmpty() }
            } else movingCard?.let { slot.attackTarget in choices.attacks[it].orEmpty() } == true
        }
        if (placing && blocks.isEmpty()) ChooseBlockersLabel(scene)
    }
    // CMB-050 (owner notes 2026-11-14 evening): after combat damage, until the combat ends (the damage's hold included), each
    // creature it was dealt to carries the preview's badge with what it was dealt: the splash, or the skull while it lies dying
    val result = scene.combatDealt?.takeIf { area != null && preview == null }
    val damage = preview?.damage ?: result?.creatures.orEmpty()
    val dies = (preview?.dies ?: result?.dying.orEmpty()).toSet()
    val inCombat = copies.mapNotNull { it.sourceId }.toSet()
    val computed = LocalComputedBoard.current
    // CMB-064, CMB-104 (owner, 2026-12-23): the viewer's keyword badge settings, outside combat and in it (from the declaration
    // of attackers until the combat ends, whoever attacks)
    val outsideCombat = scene.appearance.badgesOutsideCombat
    val inCombatStyle = scene.appearance.badgesInCombat
    val combatNow = KeywordBadges.inCombat(play.board.turn)
    for (item in scene.items) {
        if (item.kind != TableItemKind.CARD || item.visible.isEmpty()) continue
        val card = item.sourceId ?: continue
        val copy = item.viewport == "combat"
        val real = !copy && item.zone == PlayZone.BATTLEFIELD && !item.projection
        if (!copy && !real) continue
        val chips = mutableListOf<Triple<String, Color, String>>()
        val actions = mutableListOf<StagingChip>()
        val attackerCopy = copy && area?.pairs?.any { p -> p.attackers.any { it.id == item.cardId } } == true
        if (attackerCopy && staging) actions += stagingChips(play, combat, choices, attackChoices, bands, picking, card, choosing, computed)
        // CMB-037: the costs it must pay to attack or block as drafted
        if (copy && choices.declaring != null) shown.costs[card]?.forEach { cost ->
            actions += StagingChip(cost.label, null, on = false, picking = false, cost = true,
                hold = cost.text ?: "Paid as it is declared", description = "Pays ${cost.label}")
        }
        // CMB-064, CMB-104 (owner, 2026-12-23): every creature on both battlefields, tapped ones too, shows the same badges on its
        // battlefield card in combat in the "In combat" style, outside it in the "Outside combat" one (none with Off); a closed
        // group's on its top card only. Not on a closing band's fading copy of the table, which would draw them twice
        val fieldStyle = if (!real || leaving) null else KeywordBadges.onBattlefield(outsideCombat, inCombatStyle, combatNow,
            computed.cards[card]?.cardTypes?.any { it.equals("Creature", ignoreCase = true) } == true,
            scene.groupOf(card)?.takeIf { it.key != scene.expandedGroup && it.members.size > 1 }?.let { it.top == card } != false)
        // CMB-103: the keywords Automatum works out for it now; CMB-105: as word badges (icon and words), or as a row of icons,
        // an attacker's copy in the "In combat" style
        val badges = if (attackerCopy || fieldStyle != null) KeywordBadges.of(computed.cards[card]) else emptyList()
        val iconBadges = (if (attackerCopy) inCombatStyle else fieldStyle) == BadgeStyle.Icons
        // CMB-035 (owner notes 2026-11-14): no chip saying whom it attacks or deals damage to: its lane shows it
        // CMB-036: a creature a staged attacker enlists
        if (real) enlistedBy[card]?.let { by -> chips += Triple("enlisted", AutomatumViolet, "Enlisted by ${combatName(play, by)}") }
        if (real && card in inCombat) {
            // [inCombat] is the copies' sources, each in a pair of [area]; a copy missing from them shows no combat chip
            val occurrence = CombatStackRules.occurrences(area).firstOrNull { it.sourceId == card }
            val pair = occurrence?.let { o -> area?.pairs?.firstOrNull { p -> (p.attackers + p.blockers).any { it.id == o.id } } }
            if (occurrence == null || pair == null) Faults.report("CombatAreaOverlay", "combat copy without its pair",
                mapOf("card" to card, "occurrence" to occurrence?.id.toString(), "pairs" to area?.pairs?.size.toString()))
            val attacker = occurrence != null && pair != null && pair.attackers.any { it.id == occurrence.id }
            // CMB-035 (owner playtest 2026-11-07): a staged attacker carries no chip, its lane already names its target.
            // Owner notes 2026-11-14: on any card, however small: its text scales down with the card (CombatChip)
            if (pair != null && !(staging && attacker))
                (if (attacker) "attacking" else "blocking").let { chips += Triple(it, ArrowColor, it) }
        }
        val dealt = if (copy || card !in inCombat) damage[card] else null
        val dying = (copy || card !in inCombat) && card in dies
        if (chips.isEmpty() && badges.isEmpty() && actions.isEmpty() && dealt == null && !dying) continue
        // Read only for a card that shows something here: where each card is drawn changes every frame of a play or a pan, and
        // reading it for every card recomposed this overlay with each (web frame rate, 2026-11-15)
        val b = bounds(item)
        // An attacker's badges sit on its side away from the arrows (below it in the attacker's view, above it mirrored),
        // stacked one per line no wider than the card, so neighbours' chips never run into each other (combat review #2)
        val below = attackerCopy && port != null && b.center.y > port.center.y
        // CMB-065 (owner, 2026-12-15): keyword badges sized by the card's own (untapped) width, the same on a tapped card lying
        // sideways; from its laid-out size, so a tap's turn doesn't change them on the way either. Owner, 2026-12-17: the
        // "attacking", "blocking" and "enlisted" chips too
        val own = KeywordBadgeSize.cardWidth(item.bounds.width, item.bounds.height)
        Box(Modifier.offset { IntOffset(b.x.dp.roundToPx(), b.y.dp.roundToPx()) }.size(b.width.dp, b.height.dp)) {
            if (chips.isNotEmpty() || badges.isNotEmpty() || actions.isNotEmpty()) Box(Modifier.align(if (below) Alignment.BottomCenter else Alignment.TopCenter).fillMaxWidth().height(0.dp)) {
                // TBL-240: the chips' room on the table (3 dp over the card's edge), for the touches that fall through them to the card
                if (chipAreas != null) DisposableEffect(chipAreas, item.id) { onDispose { chipAreas.remove(item.id) } }
                val local = LocalDensity.current.density
                Column(Modifier.fillMaxWidth().wrapContentHeight(if (below) Alignment.Top else Alignment.Bottom, unbounded = true)
                    .offset(y = if (below) (-3).dp else 3.dp)
                    .let { m -> if (chipAreas == null) m else m.onGloballyPositioned { c ->
                        val h = c.size.height / local
                        chipAreas.put(item.id, TableBounds(b.x, if (below) b.bottom - 3f else b.y + 3f - h, b.width, h))
                    } }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    // CMB-036–CMB-038: the staging's own chips nearest the card, then the badges
                    if (below) for (chip in actions) StagingChipView(chip, b.width)
                    // CMB-105, CMB-106: the keyword badges nearest the card: word badges one per line (the first nearest the card),
                    // or icon badges in a row (or more). TBL-240 (owner 2026-11-25): a keyword badge takes no touch: a tap or a hold
                    // on it is the card's (holding inspects it)
                    if (below) KeywordBadgesView(badges, iconBadges, b.width, own, nearestFirst = true)
                    for ((text, color, description) in (if (below) chips else chips.asReversed())) CombatChip(text, color, own, description)
                    if (!below) KeywordBadgesView(badges, iconBadges, b.width, own, nearestFirst = false)
                    if (!below) for (chip in actions.asReversed()) StagingChipView(chip, b.width)
                }
            }
            // CMB-029 (owner playtest 2026-11-06): one badge over the card's middle, clear of its name (combat review #12), sized
            // to the card so it fits at any zoom
            if (dealt != null || dying) {
                val side = (b.width * .6f).coerceIn(12f, 26f)
                // TBL-240: wider than a narrow card, the part of it past the card's edge is the card's too
                if (chipAreas != null) {
                    DisposableEffect(chipAreas, item.id) { onDispose { chipAreas.remove(item.id, CombatChipAreas.DAMAGE) } }
                    SideEffect { chipAreas.put(item.id, TableBounds(b.center.x - side / 2, b.center.y - side / 2, side, side), CombatChipAreas.DAMAGE) }
                }
                DamageBadge(dealt, dying, side, Modifier.align(Alignment.Center).wrapContentSize(unbounded = true),
                    description = if (result == null) null else if (dying) "Took $dealt combat damage and dies" else "Took $dealt combat damage")
            }
        }
    }
    for ((player, change) in preview?.life.orEmpty()) {
        if (change == 0) continue
        val item = scene.items.firstOrNull { it.id == "life/$player" } ?: continue
        val b = bounds(item)
        Box(Modifier.offset { IntOffset(b.x.dp.roundToPx(), b.y.dp.roundToPx()) }.size(b.width.dp, b.height.dp)) {
            PreviewChip(if (change < 0) "−${-change}" else "+$change", if (change < 0) PreviewRed else LifeGainGreen,
                Modifier.align(Alignment.BottomEnd).offset(x = 10.dp, y = 6.dp), "Life would change by $change")
        }
    }
    // CMB-050 (owner playtest 2026-11-10, 2026-11-11): what the combat's damage did stays on the band until the combat ends:
    // each target's net total on its chip (a red splash, or the life-gain heart for a gain), the attacking player's life
    // gained with it as the heart on the band's edge facing their battlefield and as a green +N on their life square
    val dealt = scene.combatDealt?.takeIf { area != null }
    val attacking = CombatStackRules.attackingPlayer(play.board)
    if (dealt != null && !leaving) LaunchedEffect(dealt) {
        AppLog.info("combat", "Combat damage shown: targets ${dealt.targets.entries.joinToString { (lane, n) -> "${lane ?: "player"} $n" }}; " +
            "gained ${dealt.gained}; attacking ${attacking?.take(8)}, gain on the band's edge at ${scene.combatGainEdge}; creatures " +
            "${dealt.creatures.entries.joinToString { (card, n) -> "${card.take(8)} $n" }}, dying ${dealt.dying.map { it.take(8) }}" +
            if (preview != null) " (the preview's badges shown instead)" else "")
    }
    dealt?.gained?.get(attacking)?.takeIf { it > 0 }?.let { gain ->
        scene.items.firstOrNull { it.id == "life/$attacking" }?.let { item ->
            val b = bounds(item)
            Box(Modifier.offset { IntOffset(b.x.dp.roundToPx(), b.y.dp.roundToPx()) }.size(b.width.dp, b.height.dp)) {
                PreviewChip("+$gain", LifeGainGreen, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp),
                    "Gained $gain life with the combat damage", filled = true)
            }
        }
    }
    // CMB-001, CMB-013, CMB-028 (owner playtest 2026-11-06, 2026-11-16): the target chips fade in (once per combat);
    // while the viewer declares attackers a tap on one makes its target the active one; holding one shows its full name
    // and highlights the target's card or the player's life square
    // CMB-013, CMB-029 (owner gallery review 2026-11-06): each chip shows its target's value, and with the damage preview
    // what it would become ("20 → 17")
    val changes = scene.combatLabels.associate { lane ->
        lane.cardId to if (preview == null || lane.value.toIntOrNull() == null) 0 else if (lane.cardId == null)
            CombatStackRules.defendingPlayer(play.board)?.let { preview.life[it] } ?: 0 else -(damage[lane.cardId] ?: 0)
    }
    TargetChips(scene, play, viewer, active, chooser = if (staging && writable && combat != null && viewer == choices.declaring)
        ({ target -> combat.chooseTarget(play, target) }) else null, bounds, changes, dealt?.targets.orEmpty(),
        gain = dealt?.gained?.get(attacking)?.takeIf { it > 0 }, leaving = leaving, shift = bandShift)
    if (area == null || port == null || scene.combatLabels.isEmpty()) return
    // Just right of the lanes' top-right corner: the eye hiding and showing the preview's numbers (CMB-029)
    val panel = scene.combatPanel ?: return
    val eyeY = panel.y
    // CMB-102 (finalreview-combat #4, problem report EZZ6PF): the way to the damage needs a choice, which the preview took as
    // suggested: a chip inside the band just left of the eye, holding it names the choice and the answer taken
    if (preview?.assumed == true) Box(Modifier.offset { IntOffset((panel.right - 2f).dp.roundToPx(), (eyeY + 2f).dp.roundToPx()) }
        .layout { measurable, constraints -> val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(p.width, p.height) { p.place(-p.width, 0) } }) {
        HoldTip(dependsTip(preview.assumedChoices, viewer, names)) {
            PreviewChip("Choice", PreviewRed, Modifier.testTag(DEPENDS_CHIP_TAG), "The preview assumes the suggested answer to a choice on the way")
        }
    }
    if (shown.preview != null && combat != null) {
        Box(Modifier.offset { IntOffset((panel.right + 3f).dp.roundToPx(), eyeY.dp.roundToPx()) }) {
            HoldTip(if (combat.numbersHidden) "Show the damage preview" else "Hide the damage preview") {
                Box(Modifier.size(30.dp).background(Color.White, CircleShape).border(1.dp, AutomatumViolet, CircleShape),
                    contentAlignment = Alignment.Center) {
                    EyeButton(hidden = combat.numbersHidden, combat::toggleNumbers, "damage preview", placeLogged = false)
                }
            }
        }
    }
}

/** The test tag of the damage preview's "Choice" chip (CMB-102). */
const val DEPENDS_CHIP_TAG = "depends-on-a-choice"

/**
 * CMB-102: the hold tip of the "Choice" chip: each choice the preview assumed with the answer it took, "Assumes
 * Bob's Ember Raider trigger: targets → Ember Cub" (the viewer's own as "your"), one per line.
 */
fun dependsTip(choices: List<org.asyncttwiz.automatum.AssumedChoice>, viewer: String, names: Map<String, String>): String {
    if (choices.isEmpty()) return "The preview assumes the suggested answer to a choice on the way"
    return choices.joinToString("\n") { c ->
        val whose = if (c.player == viewer) "your" else "${org.asyncttwiz.automatum.PlayerNames.of(names, c.player, "the other player", "CombatAreaOverlay")}'s"
        val what = listOfNotNull(c.source, c.ability).joinToString(" ").ifEmpty { "choice" }
        val answer = c.answer.split(", ").joinToString { if (it == viewer) "you" else names[it] ?: it }
        "Assumes $whose $what: ${c.question} → $answer"
    }
}

/** The test tag of a combat slot (CMB-028, CMB-034). */
const val COMBAT_SLOT_TAG = "combat-slot"

/**
 * CMB-028, CMB-034, CMB-040 (owner, 2026-11-08): the dashed places for the next [role]: over each attacker no blocker sits on,
 * or at the end of the [active] target's lane, each [bright] when the creature selected or dragged may go there. The lanes'
 * drop regions under them take the drops. Drawn only: touches reach the table beneath.
 */
@Composable
private fun CombatSlots(scene: TableScene, port: TableBounds, area: CombatArea, play: TableBoard, role: CombatRole, active: String?,
    bright: (CombatSlot) -> Boolean) {
    val scale = scene.combatCardWidth / 28f
    val names = area.pairs.associate { pair -> pair.id to pair.attackers.joinToString(" and ") { combatName(play, it.sourceId) } }
    Box(Modifier.offset { IntOffset(port.x.dp.roundToPx(), port.y.dp.roundToPx()) }.size(port.width.dp, port.height.dp).clipToBounds()) {
        for (slot in scene.combatSlots) {
            if (slot.role != role || (role == CombatRole.ATTACKER && slot.attackTarget != active)) continue
            val on = bright(slot)
            val b = slot.bounds
            Box(Modifier.offset { IntOffset((b.x - port.x).dp.roundToPx(), (b.y - port.y).dp.roundToPx()) }.size(b.width.dp, b.height.dp)
                .testTag(COMBAT_SLOT_TAG)
                .semantics {
                    contentDescription = if (role == CombatRole.BLOCKER) "Blocker slot, ${names[slot.pairId].orEmpty()}" else "Attacker slot"
                    stateDescription = if (on) "may go here" else "free"
                }
                .drawBehind { combatSlot(on, scale) })
        }
    }
}

/** A combat slot: a dashed outline a card's size in the creatures' red-orange, brighter and faintly filled when [bright]. */
private fun DrawScope.combatSlot(bright: Boolean, scale: Float) {
    val corner = CornerRadius(3f * scale * density)
    if (bright) drawRoundRect(AttackOrange.copy(alpha = .16f), cornerRadius = corner)
    val dash = 5f * scale * density
    drawRoundRect(AttackOrange.copy(alpha = if (bright) 1f else .5f), cornerRadius = corner, style = Stroke((if (bright) 2f else 1.25f) * scale * density,
        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(dash, dash * .7f))))
}

/** CMB-034: the words on the band until the first block, in the gap between the card rows, where the arrows come. Drawn only. */
@Composable
private fun ChooseBlockersLabel(scene: TableScene) {
    val gap = scene.combatArrowGap ?: return
    val shown = scene.world?.visibleViewport?.let { gap.intersection(it) } ?: return
    val size = minOf(12f * scene.combatCardWidth / 28f, shown.height * .7f).coerceAtLeast(8f)
    Box(Modifier.offset { IntOffset(shown.x.dp.roundToPx(), shown.y.dp.roundToPx()) }.size(shown.width.dp, shown.height.dp),
        contentAlignment = Alignment.Center) {
        Text(CHOOSE_BLOCKERS, color = CombatValueInk, fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

/** CMB-034: the band's words until the first block. */
const val CHOOSE_BLOCKERS = "Choose blockers"

/** The colour of the creatures that may attack (CMB-028, owner 2026-11-05) or block (CMB-034, owner 2026-11-08). */
val AttackOrange = Color(0xffe8590c)
/** CMB-007 (owner playtest 2026-11-06): the combat band's colour, the old combat area's cream. */
val CombatBandColor = Color(0xfff5f1df)
/** The ink of a target's value on its chip (CMB-013). */
private val CombatValueInk = Color(0xff4a4636)

/** What a target chip shows after the name (CMB-013, CMB-029): the target's value, or "20 → 17" when the damage preview
 * would change it by [change]; empty for a target without one. */
fun chipValue(lane: CombatLaneLabel, change: Int): String {
    val now = lane.value.toIntOrNull()
    return if (change == 0 || now == null) lane.value else "$now → ${signedValue(now + change)}"
}

private fun signedValue(n: Int) = if (n < 0) "−${-n}" else "$n"

/**
 * The target chips of the combat band ([TableScene.combatLabels], CMB-013), clipped to the table: each fades in, the
 * [active] target's filled violet; with [chooser] (the viewer declaring attackers) each glows softly as something to tap,
 * more while a finger is down on it (TBL-117), and a tap makes its target the active one (CMB-028). Holding one shows its
 * full name over it and highlights its target: the card on the battlefield, or the player's life square.
 */
@Composable
private fun TargetChips(scene: TableScene, play: TableBoard, viewer: String, active: String?, chooser: ((String?) -> Unit)?,
    bounds: (TableItem) -> TableBounds, changes: Map<String?, Int>,
    /** CMB-050: the net combat damage each target took in this combat so far, by lane (null: the defending player). */
    dealt: Map<String?, Int> = emptyMap(),
    /** CMB-050 (owner playtest 2026-11-11): the life the attacking player gained with the combat damage, shown on the band's
     * edge facing their battlefield ([TableScene.combatGainEdge]) under the defending player's chip's total. */
    gain: Int? = null,
    /** CMB-001 (owner playtest 2026-11-11): the chips of a band that just closed, fading out where they were: shown at once,
     * nothing to tap or hold. */
    leaving: Boolean = false,
    /** CMB-001: how far the battlefield above the band is drawn from its place now; chips on the band's upper edge go with it. */
    shift: () -> Float = { 0f }) {
    val lanes = scene.combatLabels
    // The table, short of the Stack where it lies over the chips (portrait: at the table's right edge), which keeps its taps
    val table = scene.world?.visibleViewport?.let { t ->
        val stack = scene.stackRegion
        val row = lanes.firstOrNull()?.chip
        if (stack != null && row != null && stack.y < row.bottom && stack.bottom > row.y && stack.x > t.x && stack.x < t.right)
            t.copy(width = stack.x - t.x) else t
    } ?: return
    // CMB-001 (owner playtest 2026-11-16): the chips fade in once, when they first show in a combat (the viewer's declaration,
    // or the attackers shown), and never again in it: not as the steps go on to the blocks and the damage
    val key = if (lanes.isEmpty()) null else combatBandKey(play.board)
    val appear = remember(key) { androidx.compose.animation.core.Animatable(if (leaving) 1f else 0f) }
    LaunchedEffect(key) {
        if (key == null || appear.value >= 1f) return@LaunchedEffect
        AppLog.info("combat", "Combat chips fade in for ${viewer.take(8)} at ${play.nodeId.take(8)} (combat $key, ${lanes.size} chips)")
        TableProbes.chipsFadeIn?.invoke(viewer, key)
        appear.animateTo(1f, androidx.compose.animation.core.tween(CHIP_FADE_MILLIS))
    }
    if (lanes.isEmpty()) return
    var held by remember(key) { mutableStateOf<CombatLaneLabel?>(null) }
    // HIS-113: a finger held on a chip is a finger held on the table
    val pause = LocalEngineRoutes.current?.viewPause
    val desktop = LocalAppLayout.current == AppLayout.Desktop
    // The target of the held chip, highlighted where it is on the table
    held?.let { lane ->
        val item = if (lane.cardId == null) scene.items.firstOrNull { it.id == "life/${lane.accountId}" }
            else scene.items.firstOrNull { it.cardId == lane.cardId && it.zone == PlayZone.BATTLEFIELD && !it.projection && it.viewport != "combat" }
        item?.takeIf { it.visible.isNotEmpty() }?.let(bounds)?.let { b ->
            Canvas(Modifier.fillMaxSize()) {
                val d = density
                for (ring in 3 downTo 1) drawRoundRect(AutomatumViolet.copy(alpha = .22f), Offset((b.x - 2f - ring * 1.5f) * d, (b.y - 2f - ring * 1.5f) * d),
                    Size((b.width + 4f + ring * 3f) * d, (b.height + 4f + ring * 3f) * d), CornerRadius((4f + ring) * d), style = Stroke(2.5f * d))
                drawRoundRect(AutomatumViolet, Offset((b.x - 2f) * d, (b.y - 2f) * d), Size((b.width + 4f) * d, (b.height + 4f) * d),
                    CornerRadius(4f * d), style = Stroke(2.5f * d))
            }
        }
    }
    // CMB-001 (owner playtest 2026-11-11): chips on the band's upper edge (the attacker's view, and the collapsed band) go
    // with the battlefield above it while the band opens or closes; mirrored, they lie by the viewer's own, which stays
    val upper = scene.combatPanel?.let { lanes.first().chip.center.y < it.center.y } ?: true
    val chipShift = { if (upper) shift() else 0f }
    Box(Modifier.offset { IntOffset(table.x.dp.roundToPx(), table.y.dp.roundToPx()) }.size(table.width.dp, table.height.dp)
        .clipToBounds().graphicsLayer { alpha = appear.value }) {
        for (lane in lanes) key(lane.cardId) {
            val change = changes[lane.cardId] ?: 0
            // The preview's "20 → 17" widens the chip about its centre, within the room its lane keeps for it (a rarer,
            // wider result squeezes the name instead), so nothing moves (CMB-013)
            val width = minOf(CombatStackPresentation.chipWidth(lane.label, chipValue(lane, change)) *
                (lane.chip.height / CombatStackPresentation.CHIP_HEIGHT), lane.bounds.width - 2 * lane.inset)
            val x = lane.chip.center.x - width / 2
            TargetChip(lane, change, width, viewer, lane.cardId == active && chooser != null, chooser?.let { choose -> { choose(lane.cardId) } },
                held = { heldNow -> held = if (heldNow) lane else held?.takeIf { h -> h.cardId != lane.cardId }; pause?.finger = heldNow },
                Modifier.offset { IntOffset((x - table.x).dp.roundToPx(), (lane.chip.y - table.y + chipShift()).dp.roundToPx()) }, interactive = !leaving,
                // HIS-126 (owner, 2026-11-26): a finger down on it pauses at once (not on the desktop table, WEB-025)
                touched = { down -> if (!desktop) pause?.touch = down })
            // CMB-050 (owner playtest 2026-11-10, 2026-11-11): the net combat damage it took, a red splash just right of the chip
            // (owner playtest 2026-11-16: not over its end); a net gain (a defender's lifelink blocker) the life-gain heart with "+N"
            val net = dealt[lane.cardId]
            val size = lane.chip.height * TARGET_SPLASH
            val badgeX = x + width + lane.chip.height * TARGET_SPLASH_GAP
            if (net != null) {
                val at = Modifier.offset { IntOffset((badgeX - table.x).dp.roundToPx(), (lane.chip.center.y - size / 2 - table.y + chipShift()).dp.roundToPx()) }
                if (net < 0) LifeGainBadge(-net, size, at, "${lane.label} gained ${-net} life with the combat damage")
                else DamageBadge(net, false, size, at, description = "${lane.label} took $net combat damage")
            }
            // CMB-050 (owner playtest 2026-11-11): the attacking player's gain, mirroring the defending player's total on the
            // band's other edge (they are never dealt combat damage, CR 510.1)
            val edge = scene.combatGainEdge
            if (gain != null && edge != null && lane.cardId == null && lane === lanes.first { it.cardId == null }) LifeGainBadge(gain, size,
                Modifier.offset { IntOffset((badgeX - table.x).dp.roundToPx(), (edge - size / 2 - table.y).dp.roundToPx()) },
                "Gained $gain life with the combat damage, on the band")
        }
    }
    held?.let { lane ->
        // The full name, just above the chip
        val c = lane.chip
        // Centred over the chip, its bottom 6 dp above it
        val width = CombatStackPresentation.laneTextWidth(lane.label, 12f) + 16f
        Box(Modifier.offset { IntOffset((c.center.x - width / 2).dp.roundToPx(), (c.y - 29f).dp.roundToPx()) }
            .size(width.dp, 23.dp).semantics { contentDescription = "Target: ${lane.label}" }
            .background(Color(0xe6263238), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
            Text(lane.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp,
                maxLines = 1, softWrap = false)
        }
    }
}

/** CMB-050: a target chip's damage splash, as a share of the chip's height. */
private const val TARGET_SPLASH = 1.25f
/** CMB-050 (owner playtest 2026-11-16): the gap between a target chip's right end and its damage splash, as a share of the
 * chip's height. */
private const val TARGET_SPLASH_GAP = .08f

/** How long the target chips take to fade in (CMB-001). */
const val CHIP_FADE_MILLIS = 300

/** One target chip at its place in the band, [width] wide: crossed swords, the round avatar, the name cut to the chip's
 * letters, then the target's value, or what the damage preview would make of it ([change], CMB-029). */
@Composable
private fun TargetChip(lane: CombatLaneLabel, change: Int, width: Float, viewer: String, active: Boolean, onTap: (() -> Unit)?,
    held: (Boolean) -> Unit, modifier: Modifier, interactive: Boolean = true, touched: (Boolean) -> Unit = {}) {
    val c = lane.chip
    val zoom = c.height / CombatStackPresentation.CHIP_HEIGHT
    var down by remember { mutableStateOf(false) }
    // TBL-117 (owner playtest 2026-11-06): under a finger the glow grows a little and brightens
    val press by androidx.compose.animation.core.animateFloatAsState(if (down) 1f else 0f,
        androidx.compose.animation.core.tween(PRESS_GLOW_MILLIS), label = "Chip press")
    val tint = if (lane.side == viewer) OwnTableColor else OpponentTableColor
    val shape = RoundedCornerShape(50)
    val fill = if (active) AutomatumViolet else Color.White
    val ink = if (active) Color.White else Color(0xff2b3437)
    val currentTap by androidx.compose.runtime.rememberUpdatedState(onTap)
    val currentHeld by androidx.compose.runtime.rememberUpdatedState(held)
    val currentTouched by androidx.compose.runtime.rememberUpdatedState(touched)
    Row(modifier.size(width.dp, c.height.dp)
        .testTag("combat-target-chip")
        .semantics {
            contentDescription = if (onTap != null) "Attack ${lane.label}" else lane.label
            if (active) stateDescription = "active"
            if (onTap != null) onClick { onTap(); true }
        }
        .drawBehind {
            if (onTap == null) return@drawBehind
            val r = size.height / 2
            for (ring in 4 downTo 1) {
                val spread = ring * (1f + .6f * press) * zoom * density
                drawRoundRect(AutomatumViolet.copy(alpha = .12f + .1f * press), Offset(-spread, -spread),
                    Size(size.width + 2 * spread, size.height + 2 * spread), CornerRadius(r + spread))
            }
        }
        .background(fill, shape).border((if (active) 1.5f else 1.2f).dp * zoom, if (active) AutomatumViolet else tint.copy(alpha = .75f), shape)
        .hoverLook(HoverLook.Tint(ink, shape), enabled = interactive && onTap != null)
        // A leaving chip (CMB-001) takes no touches: they reach the table beneath
        .then(if (!interactive) Modifier else Modifier.pointerInput(lane.cardId) {
            detectTapGestures(
                onPress = { down = true; currentTouched(true); try { tryAwaitRelease() } finally { currentTouched(false) }; down = false; currentHeld(false) },
                onLongPress = { currentHeld(true) },
                onTap = { currentTap?.invoke() })
        }),
        verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width((CombatStackPresentation.CHIP_SIDE * zoom).dp))
        Icon(AppPlatform.current.swordsOutlined(), null,
            Modifier.size((CombatStackPresentation.CHIP_ICON * zoom).dp), tint = if (active) Color.White else tint)
        Spacer(Modifier.width((CombatStackPresentation.CHIP_GAP * zoom).dp))
        val avatar = (CombatStackPresentation.CHIP_AVATAR * zoom).dp
        Box(Modifier.size(avatar).clip(CircleShape).background(if (lane.accountId != null) avatarColor(lane.accountId) else Color(0xff9e9a8c))
            .border(1.dp * zoom, Color.White.copy(alpha = .8f), CircleShape), contentAlignment = Alignment.Center) {
            val initial = if (lane.hidden) "?" else avatarInitial(lane.label)
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
                if (lane.artwork != null) CardArtwork(lane.artwork, initial, 64, 64, Modifier.fillMaxSize(), crop = true)
                else Text(initial, color = Color.White, fontSize = (9f * zoom).sp, fontWeight = FontWeight.Bold, lineHeight = (10f * zoom).sp)
            }
        }
        Spacer(Modifier.width((CombatStackPresentation.CHIP_GAP * zoom).dp))
        Text(lane.chipText, Modifier.weight(1f), color = ink, fontSize = lane.fontSize.sp, fontWeight = FontWeight.Bold,
            lineHeight = (lane.fontSize * 1.15f).sp, maxLines = 1, softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        // CMB-013, CMB-029 (owner gallery review 2026-11-06): the target's life, loyalty or defense on the chip, and what
        // the damage preview would make of it in red
        if (lane.value.isNotEmpty()) {
            val now = lane.value.toIntOrNull()
            val text = chipValue(lane, change)
            Spacer(Modifier.width((CombatStackPresentation.CHIP_VALUE_GAP * zoom).dp))
            Text(text, Modifier.semantics { contentDescription = if (change == 0 || now == null) "${lane.label}: ${lane.value}" else
                    "${lane.label} would go from $now to ${now + change}" },
                color = when { change != 0 -> if (active) Color.White else PreviewRed; active -> Color.White; else -> CombatValueInk },
                fontSize = lane.fontSize.sp, fontWeight = FontWeight.Bold, lineHeight = (lane.fontSize * 1.15f).sp, letterSpacing = 0.sp,
                maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.width((CombatStackPresentation.CHIP_SIDE * zoom).dp))
    }
}

/** How fast a pressed glow grows and shrinks back (TBL-117, owner playtest 2026-11-06). */
const val PRESS_GLOW_MILLIS = 90

/** A chip of a staged attacker or drafted blocker (CMB-036–CMB-038): [onTap] null when the viewer can't change it (the
 * other player sees the choices); [cost] an amber cost to pay (CMB-037). Holding a toggle the viewer changes says [hold]; a chip
 * without [onTap] takes no touch (TBL-240). */
class StagingChip(val text: String, val icon: androidx.compose.ui.graphics.vector.ImageVector?, val on: Boolean, val picking: Boolean,
    val hold: String, val description: String, val cost: Boolean = false, val onTap: (() -> Unit)? = null)

/** The chips of the staged attacker [card] (CMB-036–CMB-038): the optional costs to attack chosen for it in the costs panel
 * as amber cost chips ("Exert", CMB-037), "Enlist" with what it enlists, "Band" with banding; changeable only when [choosing]. */
private fun stagingChips(play: TableBoard, combat: CombatController?, choices: org.asyncttwiz.automatum.CombatChoices,
    given: Map<String, org.asyncttwiz.automatum.AttackChoice>, bands: Map<Int, List<String>>, picking: CombatController.Picking?,
    card: String, choosing: Boolean, computed: org.asyncttwiz.automatum.ComputedBoard): List<StagingChip> = buildList {
    val choice = given[card]
    fun tap(action: CombatController.() -> Unit): (() -> Unit)? = if (choosing && combat != null) ({ combat.action() }) else null
    // CMB-037 (owner, 2026-11-25): an optional cost to attack is chosen in the costs panel (CMB-098), never on the band; one
    // chosen shows as an amber cost chip, on both tables, as a cost it must pay does (CMB-044)
    for (cost in choices.optional[card].orEmpty()) {
        if (choice?.paying?.contains(cost.key) != true) continue
        add(StagingChip(cost.label, null, on = false, picking = false, hold = cost.text ?: "${cost.label} as it attacks",
            description = "Pays ${cost.label}", cost = true))
    }
    val enlists = choices.enlist[card]
    if (enlists != null) {
        val enlisted = choice?.enlisted.orEmpty()
        val power = enlisted.sumOf { computed.cards[it]?.power ?: 0 }
        val on = enlisted.isNotEmpty()
        val pickingThis = picking == CombatController.Picking.Enlist(card)
        if (choosing || on) add(StagingChip(if (on) "+$power" else "Enlist", Icons.Outlined.PersonAddAlt, on, pickingThis,
            "Enlist: as it attacks, tap a creature of yours that isn't attacking and has no summoning sickness; its power is added until end of turn." +
                if (on) " Enlists ${enlisted.joinToString(" and ") { combatName(play, it) }}." else "",
            if (on) "Enlists ${enlisted.joinToString(" and ") { combatName(play, it) }}" else "Enlist",
            onTap = tap { if (on && !pickingThis) clearEnlisted(card) else pickEnlisted(card) }))
    }
    val band = choice?.band?.takeIf { it in bands }
    if (card in choices.banding || band != null) {
        val pickingThis = picking == CombatController.Picking.Band(card)
        if (choosing && card in choices.banding || band != null) add(StagingChip("Band", Icons.Outlined.Link,
            band != null, pickingThis,
            "Banding: ${PointerWords.tap(lower = true)} Band, then the other attackers to band with it; a creature blocking one of a band blocks them all.",
            if (band != null) "In a band" else "Band", onTap = if (card in choices.banding) tap { pickBand(card) } else null))
    }
}

@Composable
private fun StagingChipView(chip: StagingChip, width: Float) {
    val color = if (chip.cost) AutotapAmber else AutomatumViolet
    // CMB-035 (owner notes 2026-11-14): readable at any zoom: below a full-size card everything scales with the card, the text
    // shrinking further (then clipped) only when it still doesn't fit
    val z = chipScale(width)
    val shape = RoundedCornerShape((6f * z).dp)
    val room = (width - (if (chip.icon != null) 18f else 6f) * z).coerceAtLeast(1f)
    val natural = CombatStackPresentation.laneTextWidth(chip.text, 10f)
    val size = if (chip.cost) 13f * z else if (natural * z <= room) 10f * z else maxOf(MIN_CHIP_TEXT, 10f * room / natural)
    // TBL-132 (owner gallery review 2026-11-06): holding a toggle naming a keyword explains it too, unless what holding it says
    // explains it already ("Enlist: …"). TBL-240 (owner 2026-11-25): a chip that only shows (the other player's choices, one that
    // can't be changed now) takes no touch: holding it inspects the card; a toggle the viewer changes (CMB-036–CMB-038) keeps
    // its own. CMB-037, CMB-044 (owner 2026-11-26): an amber cost chip ("Exert", "{2}") takes none either: Inspect lists its cost
    val passive = chip.onTap == null
    RuleTip(if (passive || chip.hold.startsWith("${chip.text}:")) "" else chip.text, lead = chip.hold.takeUnless { passive }) {
        Row(Modifier.width(width.dp).heightIn(min = (22f * z).dp).background(if (chip.on) color else Color.White, shape)
            .border(((if (chip.picking) 2.5f else 1.5f) * z).dp, color, shape)
            .semantics {
                contentDescription = chip.description
                if (chip.onTap != null) stateDescription = listOfNotNull(if (chip.on) "on" else "off", "picking".takeIf { chip.picking }).joinToString()
            }
            .let { if (chip.onTap != null) it.clickable(onClick = chip.onTap) else it }
            .padding(horizontal = (2f * z).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            chip.icon?.let { Icon(it, null, Modifier.size((12f * z).dp), tint = if (chip.on) Color.White else color); Spacer(Modifier.width((2f * z).dp)) }
            if (chip.cost) CardText(chip.text, style = androidx.compose.ui.text.TextStyle(fontSize = size.sp, fontWeight = FontWeight.Bold,
                color = Color(0xff7a4a00), lineHeight = (size + 2f).sp), maxLines = 1)
            else Text(chip.text, color = if (chip.on) Color.White else color, fontSize = size.sp, fontWeight = FontWeight.Bold,
                lineHeight = (size + 2f).sp, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Clip)
        }
    }
}

/** A tag of a combatant (CMB-029, CMB-035): one line, no wider than its card's own width ([width] dp, untapped: the same size on
 * a tapped card lying sideways, CMB-065, owner 2026-12-17), its text made smaller to fit. Drawn only, so taps reach the card beneath. */
@Composable
private fun CombatChip(text: String, color: Color, width: Float, description: String) {
    // CMB-035 (owner notes 2026-11-14): readable at any zoom: below a full-size card the chip scales with the card, its text
    // shrinking further (then clipped) only when it still doesn't fit; never left out
    val z = chipScale(width)
    val size = combatChipText(text, width)
    val shape = RoundedCornerShape((6f * z).dp)
    Box(Modifier.widthIn(max = width.dp).semantics { contentDescription = description }
        .background(color, shape).border((1.5f * z).dp, color, shape)) {
        // CMB-103: a ward badge's mana cost as symbols ("ward {2}", TBL-159)
        if ('{' in text) CardText(text, Modifier.padding(horizontal = (3f * z).dp), style = androidx.compose.ui.text.TextStyle(
            color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Bold, lineHeight = (size + 2f).sp), maxLines = 1)
        else Text(text, Modifier.padding(horizontal = (3f * z).dp), color = Color.White, fontSize = size.sp,
            fontWeight = FontWeight.Bold, lineHeight = (size + 2f).sp, maxLines = 1, softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Clip)
    }
}

/** CMB-035, CMB-065: the text size (sp) of a combatant's chip saying [text] on a card [width] dp wide (its own width, untapped):
 * scaled with the card, smaller still where it doesn't fit, never below [MIN_CHIP_TEXT] (then clipped); its line is 2 sp taller. */
fun combatChipText(text: String, width: Float): Float {
    val z = chipScale(width)
    val room = (width - 8f * z).coerceAtLeast(1f)
    val natural = CombatStackPresentation.laneTextWidth(text, 9f)
    return if (natural * z <= room) 9f * z else maxOf(MIN_CHIP_TEXT, 9f * room / natural)
}

/** CMB-035 (owner notes 2026-11-14): the card width (dp) from which a combatant's chips show at their full size. */
private const val FULL_CHIP_CARD = 44f

/** CMB-035: the smallest text (sp) a combatant's chip shrinks to before it is clipped. */
private const val MIN_CHIP_TEXT = 3f

/** CMB-035: how much a combatant's chips scale on a card [width] dp wide: 1 on a full-size card, smaller with the card. */
private fun chipScale(width: Float): Float = (width / FULL_CHIP_CARD).coerceIn(.25f, 1f)

/** An arrow from [start] to [end] (px) with its head at [end]. */
private fun DrawScope.arrow(start: Offset, end: Offset, color: Color, d: Float) {
    val dx = end.x - start.x; val dy = end.y - start.y
    val length = kotlin.math.sqrt(dx * dx + dy * dy).takeIf { it > 1f } ?: return
    val ux = dx / length; val uy = dy / length
    val head = minOf(7f * d, length / 2)
    val base = Offset(end.x - ux * head, end.y - uy * head)
    drawLine(color, start, base, 2f * d)
    drawPath(Path().apply {
        moveTo(end.x, end.y)
        lineTo(base.x - uy * head * .55f, base.y + ux * head * .55f)
        lineTo(base.x + uy * head * .55f, base.y - ux * head * .55f)
        close()
    }, color)
}

@Composable
fun PreviewChip(text: String, color: Color, modifier: Modifier, description: String, filled: Boolean = false) {
    // Wider than a small card when it has to be: one line, never wrapped. Drawn only, so taps reach the card beneath.
    Box(modifier.wrapContentSize(unbounded = true).semantics { contentDescription = description }
        .background(if (filled) color else Color.White, RoundedCornerShape(6.dp))
        .border(1.5.dp, color, RoundedCornerShape(6.dp))) {
        Text(text, Modifier.padding(horizontal = 3.dp), color = if (filled) Color.White else color, fontSize = 9.sp,
            fontWeight = FontWeight.Bold, lineHeight = 11.sp, maxLines = 1, softWrap = false)
    }
}

/**
 * CMB-029 (owner playtest 2026-11-06): what combat damage would do to a creature, as one badge [size] dp square: a red
 * splash with the damage ("3", no minus) when it survives, a black skull with the damage inside when it dies (without a
 * number when it dies without damage). The badge keeps its size whatever the number; a longer number is drawn smaller
 * to fit, its outline centred where the eye expects it: the splash's middle, or the skull's cranium above the jaw (owner
 * gallery review 2026-11-07).
 */
@Composable
fun DamageBadge(dealt: Int?, dying: Boolean, size: Float, modifier: Modifier = Modifier,
    /** What the badge says instead of the preview's words (CMB-050: damage dealt, not damage that would be). */
    description: String? = null, text: String = dealt?.toString().orEmpty()) {
    val said = description ?: when {
        dying && dealt != null -> "Would take $dealt damage and die"
        dying -> "Would die"
        else -> "Would take $dealt damage"
    }
    Canvas(modifier.size(size.dp).semantics { contentDescription = said }) {
        if (dying) {
            skull()
            if (text.isNotEmpty()) drawCentredText(text, Offset(this.size.width * SkullNumberCentre.x, this.size.height * SkullNumberCentre.y),
                this.size.height * .4f, Color.White, 900, maxWidth = this.size.width * SkullNumberWidth)
        } else damageSplash(Offset.Zero, this.size, text)
    }
}

/** CMB-029, CMB-050: the red splash with [text] in it (the damage, no minus), filling [size] at [topLeft] (px). */
fun DrawScope.damageSplash(topLeft: Offset, size: Size, text: String) {
    splash(topLeft, size)
    if (text.isNotEmpty()) drawCentredText(text, Offset(topLeft.x + size.width * SplashNumberCentre.x, topLeft.y + size.height * SplashNumberCentre.y),
        size.height * .44f, Color.White, 900, maxWidth = size.width * SplashNumberWidth)
}

/**
 * CMB-050 (owner playtest 2026-11-11): life gained with combat damage on the combat band, as one badge [size] dp square: its
 * own icon, a green heart with a thin white edge and "+N" in white, drawn smaller for a longer number to fit (never the
 * damage splash recoloured).
 */
@Composable
fun LifeGainBadge(gained: Int, size: Float, modifier: Modifier = Modifier, description: String) {
    Canvas(modifier.size(size.dp).semantics { contentDescription = description }) {
        val heart = lifeGainHeart(this.size)
        drawPath(heart, LifeGainGreen)
        drawPath(heart, Color.White, style = Stroke(this.size.minDimension * .05f))
        drawCentredText("+$gained", Offset(this.size.width * HeartNumberCentre.x, this.size.height * HeartNumberCentre.y),
            this.size.height * .36f, Color.White, 900, maxWidth = this.size.width * HeartNumberWidth)
    }
}

/** A heart filling [size]: two round lobes over a point, wide enough at the lobes' line for "+N". */
private fun lifeGainHeart(size: Size): Path {
    val w = size.width
    val h = size.height
    return Path().apply {
        moveTo(w * .5f, h * .96f)
        cubicTo(w * .18f, h * .74f, w * .02f, h * .56f, w * .03f, h * .36f)
        cubicTo(w * .04f, h * .16f, w * .2f, h * .05f, w * .32f, h * .06f)
        cubicTo(w * .42f, h * .07f, w * .48f, h * .14f, w * .5f, h * .22f)
        cubicTo(w * .52f, h * .14f, w * .58f, h * .07f, w * .68f, h * .06f)
        cubicTo(w * .8f, h * .05f, w * .96f, h * .16f, w * .97f, h * .36f)
        cubicTo(w * .98f, h * .56f, w * .82f, h * .74f, w * .5f, h * .96f)
        close()
    }
}

/** Where a life-gain heart's number is centred and how wide it may be, as shares of the badge: across the lobes, above the point. */
val HeartNumberCentre = Offset(.5f, .44f)
const val HeartNumberWidth = .66f

/** The widest a damage badge's number is drawn, as a share of the badge: inside the splash's core and the cranium, so
 * one or two digits keep their full size and three are drawn smaller. */
const val SplashNumberWidth = .54f
const val SkullNumberWidth = .6f
/** Where a splash's number is centred, as shares of the badge: the middle of the splash's area (its spikes are uneven). */
val SplashNumberCentre = Offset(.499f, .498f)
/** Where a skull's number is centred, as shares of the badge: the middle of the round cranium above the jaw. */
val SkullNumberCentre = Offset(.5f, .37f)

/** A red splash filling [size] at [topLeft] (px): a ragged star with a thin white edge. */
private fun DrawScope.splash(topLeft: Offset, size: Size) {
    val points = 11
    val c = Offset(topLeft.x + size.width / 2f, topLeft.y + size.height / 2f)
    val rx = size.width / 2f
    val ry = size.height / 2f
    val path = Path()
    for (i in 0 until points * 2) {
        val angle = kotlin.math.PI * i / points - kotlin.math.PI / 2
        // Uneven spikes read as a splash, not a star
        val r = if (i % 2 == 0) (if (i % 4 == 0) .98f else .86f) else .66f
        val x = c.x + (rx * r * kotlin.math.cos(angle)).toFloat()
        val y = c.y + (ry * r * kotlin.math.sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, PreviewRed)
    drawPath(path, Color.White, style = Stroke(size.minDimension * .05f))
}

/** A black skull filling the canvas: a round cranium over a narrower jaw with teeth gaps, a thin white edge. */
private fun DrawScope.skull() {
    val w = size.width
    val h = size.height
    val ink = Color(0xff1d2326)
    val edge = Stroke(size.minDimension * .05f)
    val cranium = Path().apply {
        addOval(androidx.compose.ui.geometry.Rect(w * .04f, h * .02f, w * .96f, h * .78f))
    }
    val jaw = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(w * .24f, h * .6f, w * .76f, h * .98f, CornerRadius(w * .08f)))
    }
    drawPath(cranium, Color.White, style = edge)
    drawPath(jaw, Color.White, style = edge)
    drawPath(cranium, ink)
    drawPath(jaw, ink)
    // Teeth gaps
    for (x in listOf(.42f, .58f)) drawLine(Color.White.copy(alpha = .7f), Offset(w * x, h * .82f), Offset(w * x, h * .97f), w * .035f)
}

