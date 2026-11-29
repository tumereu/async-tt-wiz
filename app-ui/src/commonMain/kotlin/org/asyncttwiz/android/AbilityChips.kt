package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.PlayZone

/**
 * TBL-124 (async play §29.5; owner, 2026-11-09): the chips of a battlefield card with two or more abilities, one of them
 * usable now, in a row just above the card (below it when there is no room above), as a hand card's cost chips (ZON-080):
 * one per ability, its effect and its cost drawn as card text; one not usable now greyed, saying why. A tap activates that
 * ability (a greyed one shakes); holding a chip shows the ability's whole text in a card-like popup. Personal UI
 * ([TableToolkitController.abilityCard]); closed by a tap anywhere else.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermanentAbilityChips(toolkit: TableToolkitController, play: TableBoard, scene: TableScene?, names: Map<String, String> = emptyMap()) {
    val cardId = toolkit.abilityCard ?: return
    // TBL-124 (owner playtest 2026-11-10): never while targets are picked: picking them closes the chips
    if (toolkit.cast.targeting || toolkit.flows.targeting) {
        LaunchedEffect(cardId) { AppLog.info("table", "Ability chips of $cardId closed: targets are picked"); toolkit.closeAbilities() }
        return
    }
    val offered = toolkit.abilities(play, cardId)
    // The board changed under the chips: nothing left to activate, or a single ability, closes them
    if (offered != null && (offered.size < 2 || offered.none { it.legal })) { LaunchedEffect(cardId, offered) { toolkit.closeAbilities() }; return }
    val item = scene?.items?.firstOrNull { it.cardId == cardId && it.zone == PlayZone.BATTLEFIELD && it.viewport != "combat" }
    if (offered == null || item == null || toolkit.cast.open) return
    // TBL-124 (owner 2026-11-12: chips said only "Mana ability"): what each chip reads, for a problem report
    LaunchedEffect(cardId, offered.map { it.text }) {
        // TBL-160 (prod faults 2VLVQG, T3CN7C): each greyed chip with the engine's reason, so a report of a wrong one says it
        AppLog.info("table", "Ability chips of $cardId: ${offered.joinToString(" | ") { "${it.text}${if (it.legal) "" else " (greyed: ${it.refusal})"}" }}")
    }
    val held = toolkit.heldAbility
    val name = CastController.cardName(play, cardId)
    Layout(content = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            held?.let { offered.getOrNull(it) }?.let { AbilityDetails(name, it.text) }
            // TBL-124 (owner gallery review 2026-11-06): the fewest rows, in a stable order close to the card's
            ChipRowsLayout(4.dp) {
                offered.forEachIndexed { index, ability ->
                    AbilityChip(ability.text, { toolkit.activateChip(index) },
                        { hold -> toolkit.heldAbility = if (hold) index else null },
                        refusal = ability.refusal?.takeIf { !ability.legal }?.let { chipRefusal(it, ability.kind, name, names, cardId, ability.text) })
                }
            }
        }
    }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val margin = 8.dp.roundToPx()
        val gap = 6.dp.roundToPx()
        val placeable = measurables.first().measure(Constraints(maxWidth = (constraints.maxWidth - 2 * margin).coerceAtLeast(0),
            maxHeight = constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (item.bounds.center.x.dp.roundToPx() - placeable.width / 2)
                .coerceIn(margin, (constraints.maxWidth - placeable.width - margin).coerceAtLeast(margin))
            val above = item.bounds.y.dp.roundToPx() - gap - placeable.height
            val y = if (above >= margin) above else item.bounds.bottom.dp.roundToPx() + gap
            placeable.place(x, y.coerceIn(0, (constraints.maxHeight - placeable.height).coerceAtLeast(0)))
        }
    }
}

/** An ability's printed text split into what it does and its cost ("{2}{G}, {T}: Draw a card." → "Draw a card", "{2}{G},
 * {T}"); text without a cost (a special action's) is all effect. A chip shows the cost first ([AbilityChipText]). */
/**
 * WEB-106 (owner): on the desktop table the battlefield card the mouse hovers ([TableToolkitController.hoveredAbilities])
 * shows its chips faded where a tap would open them (TBL-124), when one of its abilities is usable now; a card with one usable
 * ability shows that one chip too, so hover tells what a click does (WEB-106). The chip the mouse is on turns solid; a
 * click on it activates that ability at once, a click on the card does what a tap does. Only in the desktop layout.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HoveredAbilityChips(toolkit: TableToolkitController, play: TableBoard, scene: TableScene?, names: Map<String, String> = emptyMap()) {
    val hover = LocalDesktopHover.current ?: return
    val cardId = toolkit.hoveredAbilities ?: return
    if (toolkit.abilityCard != null || toolkit.cast.open || toolkit.cast.targeting || toolkit.flows.targeting) return
    val offered = toolkit.abilities(play, cardId) ?: return
    if (offered.none { it.legal }) return
    val item = scene?.items?.firstOrNull { it.cardId == cardId && it.battlefieldCard } ?: return
    val name = CastController.cardName(play, cardId)
    val on = toolkit.hoveredAbility
    Layout(content = {
        ChipRowsLayout(4.dp, Modifier.testTag(HOVER_CHIPS_TAG).mouseHover(cardId) { over -> hover.chips(over) }) {
            offered.forEachIndexed { index, ability ->
                Box(Modifier.alpha(if (on == index) 1f else HOVER_CHIP_ALPHA).mouseHover(index) { over ->
                    if (over) toolkit.hoveredAbility = index else if (toolkit.hoveredAbility == index) toolkit.hoveredAbility = null
                }) {
                    AbilityChip(ability.text, { toolkit.activateChip(index, cardId) }, {},
                        refusal = ability.refusal?.takeIf { !ability.legal }?.let { chipRefusal(it, ability.kind, name, names, cardId, ability.text) })
                }
            }
        }
    }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val margin = 8.dp.roundToPx()
        val gap = 6.dp.roundToPx()
        val placeable = measurables.first().measure(Constraints(maxWidth = (constraints.maxWidth - 2 * margin).coerceAtLeast(0),
            maxHeight = constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (item.bounds.center.x.dp.roundToPx() - placeable.width / 2)
                .coerceIn(margin, (constraints.maxWidth - placeable.width - margin).coerceAtLeast(margin))
            val above = item.bounds.y.dp.roundToPx() - gap - placeable.height
            val y = if (above >= margin) above else item.bounds.bottom.dp.roundToPx() + gap
            placeable.place(x, y.coerceIn(0, (constraints.maxHeight - placeable.height).coerceAtLeast(0)))
        }
    }
}

fun abilityParts(text: String): Pair<String, String?> {
    val colon = text.indexOf(": ")
    val effect = (if (colon > 0) text.substring(colon + 2) else text).trim().removeSuffix(".")
    return effect to (if (colon > 0) text.substring(0, colon).trim() else null)
}

/** TBL-124: why an ability's chip is greyed: the menu's words (TBL-123), its catch-all shorter on a chip (reported as
 * [catchAllRefusal] says, with [cardId] and the ability's [text]). */
fun chipRefusal(refusal: org.asyncttwiz.automatum.CardPlay.Refusal, kind: org.asyncttwiz.automatum.CardPlay.Kind, name: String,
    names: Map<String, String>, cardId: String? = null, text: String? = null): String =
    // SYS-207 (N24): a prepared spell that can't be cast now says so by its name, as a hand card's cast does
    if (refusal is org.asyncttwiz.automatum.CardPlay.Refusal.Other && kind != org.asyncttwiz.automatum.CardPlay.Kind.Prepared)
        catchAllRefusal("chip", CHIP_CATCH_ALL, refusal, kind, name, cardId, text)
    else engineRefusal(refusal, kind, name, names, cardId, text)

/** TBL-160: the chip's catch-all reason. */
const val CHIP_CATCH_ALL = "Not now: a cost it can't pay, or nothing to target."

/**
 * LOB-090, TBL-123, TBL-160 (owner, 2026-11-17): a catch-all reason ([shown]) is still what the player sees, and it is also an
 * error, logged and reported by itself as placeholder text is ([org.asyncttwiz.protocol.Faults.placeholder]), with what a
 * specific reason needs: the card [name] and [cardId], the ability's [text] and [kind], and the engine's own refusal
 * ([refusal]'s detail, none when the engine would begin it and only its options leave it out). Once per card and ability per
 * run (a repeated tap, or the menu drawn again, reports nothing more; the app sends at most a few such reports a run).
 */
fun catchAllRefusal(where: String, shown: String, refusal: org.asyncttwiz.automatum.CardPlay.Refusal.Other,
    kind: org.asyncttwiz.automatum.CardPlay.Kind, name: String, cardId: String?, text: String?): String =
    org.asyncttwiz.protocol.Faults.placeholder("Refusal", "catch-all reason for $name: ${text.orEmpty()}", shown, mapOf(
        "where" to where, "card" to "$name (${cardId.orEmpty()})", "ability" to text.orEmpty(), "kind" to (kind::class.simpleName ?: "?"),
        "engine" to (refusal.detail ?: "none: the engine would begin it, its options leave it out (a target or a cost it can't have)")))

/**
 * Problem-report rule (prod faults BQHYNK, YNLNTX): each refusal reason a greyed row or chip says, logged with the card, the
 * ability and what the engine gave ([org.asyncttwiz.automatum.CardPlay.Refusal]), once per card, ability and reason per run
 * (the menus are drawn often), so a report about a reason shows where it came from.
 */
internal object RefusalLog {
    private const val KEPT = 500
    private val said = LinkedHashSet<String>()

    fun said(refusal: org.asyncttwiz.automatum.CardPlay.Refusal, kind: org.asyncttwiz.automatum.CardPlay.Kind, name: String,
        cardId: String?, text: String?, words: String) {
        val key = "$cardId|$text|$refusal"
        val new = org.asyncttwiz.appui.synchronized(said) {
            if (key in said) false else { said += key; if (said.size > KEPT) said.remove(said.first()); true }
        }
        if (new) AppLog.debug("table", "Refusal for $name (${cardId.orEmpty()}) ${kind::class.simpleName} \"${text.orEmpty()}\": $refusal -> \"$words\"")
    }
}

/** An ability's chip; with [refusal] greyed, saying why under its words: a tap only shakes it. */
@Composable
fun AbilityChip(text: String, tap: () -> Unit, hold: (Boolean) -> Unit, refusal: String? = null) {
    val (effect, cost) = abilityParts(text)
    var shakes by remember { mutableIntStateOf(0) }
    val press: () -> Unit = { if (refusal != null) shakes++ else tap() }
    val ink = if (refusal != null) MenuInk.copy(alpha = .45f) else AutomatumViolet
    Surface(shape = RoundedCornerShape(14.dp), color = Color.White, border = BorderStroke(1.5.dp, if (refusal != null) MenuBorder else AutomatumViolet),
        shadowElevation = 2.dp, modifier = Modifier.shaken(shakes, refusal, "ability chip").semantics {
            contentDescription = if (refusal != null) "$text ($refusal)" else text
            role = Role.Button
            if (refusal != null) disabled()
            onClick { press(); true }
            onLongClick { hold(true); true }
        }.hoverLook(HoverLook.Tint(AutomatumViolet, ChipShape), enabled = refusal == null).chipGestures(press, hold)) {
        // Owner playtest 2026-11-05 evening: a long effect wraps onto more rows instead of being cut
        if (refusal == null) Row(Modifier.heightIn(min = 32.dp).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            AbilityChipText(effect, cost, ink)
        } else Column(Modifier.heightIn(min = 32.dp).padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { AbilityChipText(effect, cost, ink) }
            Text(refusal, Modifier.widthIn(max = CHIP_TEXT_WIDTH + CHIP_COST_WIDTH), fontSize = 10.sp, lineHeight = 12.sp, color = MenuInk.copy(alpha = .6f))
        }
    }
}

/** An ability chip's words as on a card, cost first, then the effect (owner playtest 2026-11-06): "{2}{G}, {T}:" in
 * symbols and "Draw a card" in [ink] after it, each wrapping onto more rows rather than being cut. */
@Composable
fun RowScope.AbilityChipText(effect: String, cost: String?, ink: Color) {
    cost?.let { CardText("$it:", Modifier.widthIn(max = CHIP_COST_WIDTH), style = TextStyle(fontSize = 13.sp, lineHeight = 16.sp)); Spacer(Modifier.width(4.dp)) }
    CardText(effect, Modifier.weight(1f, fill = false).widthIn(max = CHIP_TEXT_WIDTH),
        style = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, color = ink))
}

/** The most a chip's words take before they wrap (TBL-124, ZON-080), and its cost's. */
val CHIP_TEXT_WIDTH = 170.dp
val CHIP_COST_WIDTH = 120.dp

/** The held ability chip's details, card-like: the card's name and the ability's whole printed text. */
@Composable
private fun AbilityDetails(name: String, text: String) {
    Surface(shape = RoundedCornerShape(6.dp), color = Color.White, shadowElevation = 6.dp,
        border = BorderStroke(1.dp, AutomatumViolet),
        modifier = Modifier.widthIn(max = 300.dp).semantics { contentDescription = "Details $text" }) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CardText(name, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold))
            CardText(text, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
        }
    }
}
