package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import arcanum.engine.decision.ManaUse
import org.asyncttwiz.automatum.ManaWays

/** The test tag of a paying source's corner chip (STK-024). */
const val PAY_CHIP_TAG = "pay-chip"

/** The amber of a payment's outlined sources and their corner chips (STK-024). */
val PayAmber = Color(0xffd08a1e)

/**
 * STK-024 (owner playtest 2026-11-09): each source paying the open payment on the table (a cast's, or one made while something
 * resolves, STK-049) carries a small amber chip at its top right corner with the mana it pays ("{U}", "Convoke"); when the source
 * can pay in more than one way (two colours, several mana abilities, a mana ability and convoke) a tap on the chip opens its ways
 * beside it, and a tap on one pays that way from then on. A source with one way has a chip that takes no touch of its own: a tap or a
 * hold on it is the card's (TBL-240, [chipAreas]). [bounds]: where each item is drawn now (moving cards included).
 */
@Composable
fun PaymentCornerChips(toolkit: TableToolkitController, scene: TableScene, chipAreas: CombatChipAreas? = null,
    /** WEB-144: told where each chip lies, bright with its card under a desktop overlay's dimming; null elsewhere. */
    openings: PromptOpenings? = null, bounds: (TableItem) -> TableBounds) {
    if (!toolkit.paying) return
    var open by remember { mutableStateOf<String?>(null) }
    val paying = toolkit.paySources()
    if (open != null && open !in paying) open = null
    // STK-024 (owner notes 2026-11-14): a closed pile of several paying sources shows one chip with all the mana it produces
    val piles = scene.battlefieldGroups.filter { group -> group.kind == BattlefieldGroup.Kind.Stack && group.members.size > 1 &&
        group.key != scene.expandedGroup && group.members.all { it in paying } }
    val piled = piles.flatMapTo(HashSet()) { it.members }
    PileChips(toolkit, scene, piles, chipAreas, openings, bounds)
    val chips = paying.filterNot { it in piled }.mapNotNull { card ->
        val item = scene.items.firstOrNull { it.cardId == card && it.battlefieldCard } ?: return@mapNotNull null
        val shown = bounds(item)
        val field = scene.viewports.firstOrNull { it.id == item.viewport }?.bounds
        if (field != null && !field.contains(shown.center)) return@mapNotNull null
        val use = toolkit.paidWith(card) ?: return@mapNotNull null
        PayChip(card, item.id, item.label, shown, use, toolkit.waysOf(card))
    }
    for (chip in chips) key(chip.card) {
        val card = chip.card
        val use = chip.use
        val ways = chip.ways
        val label = ManaWays.label(use)
        val several = ways.size > 1
        // TBL-240 (owner, 2026-11-26): a chip with one way is drawn only; where it sticks out past the card a touch is the card's
        val passive = chipAreas.takeIf { !several }
        if (passive != null) DisposableEffect(passive, chip.item) { onDispose { passive.remove(chip.item, CombatChipAreas.PAYS) } }
        if (openings != null) DisposableEffect(openings, chip.item) { onDispose { openings.chip(chip.item, null) } }
        CornerPlaced(chip.bounds, { at -> passive?.put(chip.item, at, CombatChipAreas.PAYS); openings?.chip(chip.item, at) }) {
            Surface(shape = RoundedCornerShape(8.dp), color = Color.White, border = BorderStroke(1.5.dp, PayAmber), shadowElevation = 2.dp,
                modifier = Modifier.testTag(PAY_CHIP_TAG).semantics {
                    contentDescription = "Pays $label: ${chip.name}${if (several) ", tap for its ways" else ""}"
                    if (several) role = Role.Button
                }.then(if (several) Modifier.clickable {
                    AppLog.info("cast", "Corner chip of $card tapped: ways ${ways.joinToString { ManaWays.label(it) }}")
                    open = if (open == card) null else card
                } else Modifier)) {
                Row(Modifier.chipPadding(label), verticalAlignment = Alignment.CenterVertically) {
                    CardText(chipLines(label), style = CHIP_TEXT)
                    if (several) Text(" ▾", fontSize = 9.sp, color = PayAmber)
                }
            }
            if (open == card) WaysPopup(ways, use, chip.bounds.height, { open = null }) { way -> open = null; toolkit.chooseWay(card, way) }
        }
    }
}

/**
 * STK-024 (owner notes 2026-11-14): a closed pile of several sources paying the open payment carries one amber chip at its top right
 * corner with all the mana the pile produces ("{R}{R}{R}"; ways that spend no mana by name and count, "Convoke ×2"), in place of a
 * chip per card. Drawn only: a tap on it (or a hold) is the pile's, which takes its last added source out, as before (TBL-130, TBL-240).
 */
@Composable
private fun PileChips(toolkit: TableToolkitController, scene: TableScene, piles: List<BattlefieldGroup>, chipAreas: CombatChipAreas?,
    openings: PromptOpenings?, bounds: (TableItem) -> TableBounds) {
    val chips = piles.mapNotNull { pile ->
        val items = pile.members.mapNotNull { card -> scene.items.firstOrNull { it.cardId == card && it.battlefieldCard } }
        if (items.isEmpty()) return@mapNotNull null
        val shown = items.map(bounds)
        val field = scene.viewports.firstOrNull { it.id == items.first().viewport }?.bounds
        val left = shown.minOf { it.x }
        val top = shown.minOf { it.y }
        val whole = TableBounds(left, top, shown.maxOf { it.right } - left, shown.maxOf { it.bottom } - top)
        if (field != null && !field.contains(whole.center)) return@mapNotNull null
        Triple(pile, whole, Triple(pileLabel(pile.members.mapNotNull(toolkit::paidWith)), items.first().label.substringBefore(", owner"),
            items.first().id))
    }
    for ((pile, whole, words) in chips) key(pile.key) {
        val (label, name, item) = words
        if (chipAreas != null) DisposableEffect(chipAreas, item) { onDispose { chipAreas.remove(item, CombatChipAreas.PAYS) } }
        if (openings != null) DisposableEffect(openings, item) { onDispose { openings.chip(item, null) } }
        CornerPlaced(whole, { at -> chipAreas?.put(item, at, CombatChipAreas.PAYS); openings?.chip(item, at) }) {
            Surface(shape = RoundedCornerShape(8.dp), color = Color.White, border = BorderStroke(1.5.dp, PayAmber), shadowElevation = 2.dp,
                modifier = Modifier.testTag(PAY_CHIP_TAG).semantics { contentDescription = "Pays $label: $name ×${pile.members.size}" }) {
                CardText(chipLines(label), Modifier.chipPadding(label), style = CHIP_TEXT)
            }
        }
    }
}

private val CHIP_TEXT = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)

/** STK-160: a corner chip's [label] on lines of its own for the cost and the effect of a way paid with life ("Pay 2 life:" over
 * "Add {G}{G}"), so the chip stays narrow and off the chips of the cards beside it. */
private fun chipLines(label: String): String = label.replace(" · ", "\n").replace(" life: ", " life:\n")

/** A corner chip's padding: with a line of its own for the cost the symbols need room above the chip's edge. */
private fun Modifier.chipPadding(label: String): Modifier = padding(horizontal = 4.dp, vertical = if ('\n' in chipLines(label)) 2.dp else 0.dp)

/** STK-024: the mana a pile of paying sources produces, as its chip says it: the mana symbols in order of colour (W, U, B, R, G,
 * then colourless and the rest), then each way that spends no mana with its count ("{R}{R} Convoke ×2"), then what its sources paid
 * partly with life come to together, their life and all their mana ("{G} · Pay 4 life: Add {G}{G}{G}{G}"). */
fun pileLabel(uses: List<ManaUse>): String {
    val (withLife, plain) = uses.filterIsInstance<ManaUse.Ability>().filter { ManaWays.lifeOf(it) > 0 }.let { it to uses - it.toSet() }
    val life = if (withLife.isEmpty()) "" else
        ManaWays.withLife(withLife.sumOf(ManaWays::lifeOf), inColorOrder(withLife.map(ManaWays::manaOf)))
    val labels = plain.map(ManaWays::label)
    val (mana, ways) = labels.partition { it.startsWith("{") }
    val named = ways.groupingBy { it }.eachCount().entries.joinToString(" ") { (way, n) -> if (n == 1) way else "$way ×$n" }
    val rest = listOf(inColorOrder(mana), named).filter { it.isNotEmpty() }.joinToString(" ")
    return listOf(rest, life).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** The mana symbols of [labels] in order of colour (W, U, B, R, G, then colourless and the rest). */
private fun inColorOrder(labels: List<String>): String {
    val order = "WUBRGC"
    return labels.flatMap { label -> label.split('}').filter { it.isNotEmpty() }.map { "$it}" } }
        .sortedBy { symbol -> order.indexOf(symbol.trim('{', '}').firstOrNull() ?: 'Z').let { if (it < 0) order.length else it } }.joinToString("")
}

/** The test tag of a picked card's role chip (STK-047). */
const val ROLE_CHIP_TAG = "role-chip"

/**
 * STK-047 (owner 2026-11-11, which pick is which): each card on the table picked so far in the open cast or trigger (the one
 * picked now included) carries a small violet chip just above its top left corner saying what it is for: "Target", "Sacrificed",
 * "Tapped", or a keyword's target by its keyword ("Equip"). Drawn only: a tap or a hold on it is the card's (TBL-240, [chipAreas]).
 * [bounds]: where each item is drawn now.
 */
@Composable
fun PickRoleChips(toolkit: TableToolkitController, play: TableBoard, scene: TableScene, chipAreas: CombatChipAreas? = null,
    bounds: (TableItem) -> TableBounds) {
    val roles = toolkit.cast.pickRoles(play) + toolkit.flows.pickRoles(play)
    if (roles.isEmpty()) return
    val chips = roles.mapNotNull { (card, role) ->
        val item = scene.items.firstOrNull { it.cardId == card && it.battlefieldCard } ?: return@mapNotNull null
        val shown = bounds(item)
        val field = scene.viewports.firstOrNull { it.id == item.viewport }?.bounds
        if (field != null && !field.contains(shown.center)) null else RoleChip(card, item.id, role, item.label.substringBefore(", owner"), shown)
    }
    for (chip in chips) key(chip.card) {
        // TBL-240 (owner, 2026-11-26): above the card's corner, a touch on it is the card's
        if (chipAreas != null) DisposableEffect(chipAreas, chip.item) { onDispose { chipAreas.remove(chip.item, CombatChipAreas.ROLE) } }
        LeftCornerPlaced(chip.bounds, chipAreas?.let { areas -> { at: TableBounds -> areas.put(chip.item, at, CombatChipAreas.ROLE) } }) {
            Surface(shape = RoundedCornerShape(8.dp), color = AutomatumViolet, shadowElevation = 2.dp,
                modifier = Modifier.testTag(ROLE_CHIP_TAG).semantics { contentDescription = "${chip.role}: ${chip.name}" }) {
                Text(chip.role, Modifier.padding(horizontal = 5.dp), fontSize = 10.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1)
            }
        }
    }
}

/** A picked card's role chip: its table card, what it is for, its name, where it is drawn. */
private class RoleChip(val card: String, val item: String, val role: String, val name: String, val bounds: TableBounds)

/** [content] near [card]'s top left corner, kept on the table; [placed]: where it lies (table dp). */
@Composable
private fun LeftCornerPlaced(card: TableBounds, placed: ((TableBounds) -> Unit)? = null, content: @Composable () -> Unit) {
    Layout(content = { Box { content() } }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val placeable = measurables.first().measure(Constraints())
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Just above the top edge from the left corner, leaving the card's name in view
            val x = card.x.dp.roundToPx() - placeable.width / 4
            val y = card.y.dp.roundToPx() - placeable.height + 2.dp.roundToPx()
            place(placeable, x, y, constraints, density, placed)
        }
    }
}

/** One paying source's corner chip: its table card, name, where it is drawn, the way it pays and all its ways. */
private class PayChip(val card: String, val item: String, val name: String, val bounds: TableBounds, val use: ManaUse, val ways: List<ManaUse>)

/** [content] centred on [card]'s top right corner; [placed]: where it lies (table dp). */
@Composable
private fun CornerPlaced(card: TableBounds, placed: ((TableBounds) -> Unit)? = null, content: @Composable () -> Unit) {
    Layout(content = { Box { content() } }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val placeable = measurables.first().measure(Constraints())
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Straddling the corner, so most of the card stays in view
            val x = card.right.dp.roundToPx() - placeable.width / 2
            val y = card.y.dp.roundToPx() - placeable.height / 2
            place(placeable, x, y, constraints, density, placed)
        }
    }
}

/** Places [placeable] at [x], [y] (px) kept inside [constraints], telling [placed] where it lies (table dp). */
private fun androidx.compose.ui.layout.Placeable.PlacementScope.place(placeable: androidx.compose.ui.layout.Placeable, x: Int, y: Int,
    constraints: Constraints, density: Float, placed: ((TableBounds) -> Unit)?) {
    val left = x.coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
    val top = y.coerceIn(0, (constraints.maxHeight - placeable.height).coerceAtLeast(0))
    placeable.place(left, top)
    placed?.invoke(TableBounds(left / density, top / density, placeable.width / density, placeable.height / density))
}

/** A source's ways as chips under its card, the way it pays now marked; a tap on one chooses it, a tap elsewhere closes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaysPopup(ways: List<ManaUse>, now: ManaUse, cardHeight: Float, dismiss: () -> Unit, choose: (ManaUse) -> Unit) {
    // Below the card, so the card stays in view
    val below = with(androidx.compose.ui.platform.LocalDensity.current) { (cardHeight + 12).dp.roundToPx() }
    Popup(alignment = Alignment.TopEnd, offset = androidx.compose.ui.unit.IntOffset(0, below), onDismissRequest = dismiss,
        properties = PopupProperties(focusable = true)) {
        Surface(shape = RoundedCornerShape(10.dp), color = Color.White, border = BorderStroke(1.5.dp, PayAmber), shadowElevation = 6.dp,
            modifier = Modifier.semantics { contentDescription = "Ways to pay" }) {
            // STK-161: more ways than fit beside each other (those paid with life are long) go on below
            FlowRow(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (way in ways) {
                    val label = ManaWays.label(way)
                    val chosen = way == now
                    Surface(shape = RoundedCornerShape(8.dp), color = if (chosen) PayAmber.copy(alpha = .18f) else Color.White,
                        border = BorderStroke(1.dp, if (chosen) PayAmber else Color(0xff9aa7a3)),
                        modifier = Modifier.semantics { contentDescription = "Pay with $label${if (chosen) ", paying" else ""}"; role = Role.Button }
                            .clickable { choose(way) }) {
                        CardText(label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = TextStyle(fontSize = 13.sp))
                    }
                }
            }
        }
    }
}
