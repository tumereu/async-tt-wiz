package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.engine.input.Input
import org.asyncttwiz.automatum.CastChip
import org.asyncttwiz.automatum.CastExtraChip
import org.asyncttwiz.automatum.CastWayChip
import org.asyncttwiz.automatum.HandCastChips
import org.asyncttwiz.automatum.HandCasts
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.appui.simpleClassName

/**
 * The viewer's hand with Automatum on (integration spec I-D50, ZON-079, ZON-080, owner 2026-11-07): a tap raises a hand
 * card and shows its chips, one per complete way to cast it (up to [HandCasts.MAX_CHIPS], else one "Cast…" chip); a chip's
 * tap casts it that way at once; a tap on the raised card casts a card without any choice and otherwise opens the cast
 * panel ([CastController.startFromHand]), the chips flashing as a hint that they cast directly. Holding a chip outlines the
 * sources Autotap would tap for it. A card Automatum doesn't let the player cast or play now isn't raised: it only shakes
 * (I-D46 (b); Inspect says why). The raised card is personal UI ([TableLayoutState.raised]); its chips are worked out on
 * [work] (the Automatum worker in the app) for the board the player acts on ([current]).
 */
class HandController(
    private val viewer: String,
    private val current: () -> TableBoard?,
    private val layout: MutableState<TableLayoutState>,
    private val work: AutomatumWork,
    /** Casts [cardId] the complete way [chip] says ([CastController.start]); false when it can't be begun. */
    private val cast: (cardId: String, chip: CastChip) -> Boolean,
    /** Casts [cardId] through the cast panel, or at once when it has no choice ([CastController.startFromHand]); [known]:
     * its chips when worked out. */
    private val panel: (cardId: String, known: HandCastChips?) -> Boolean,
    /** Shakes a card, saying why (TBL-118). */
    private val shake: (String, String?) -> Unit,
    /** Whether [cardId] is known to have no cast or play Automatum allows now (null: not worked out yet). */
    private val unplayable: (TableBoard, String) -> Boolean?,
    /** TBL-118: why [cardId] can't be used now, in the card menu's words, by its chips when they are worked out; null when it
     * shakes not at all (ZON-137). */
    private val refusal: (TableBoard, String, HandCastChips?) -> String? = { _, _, _ -> REFUSAL_STAND_IN },
    /** The game played, whose device in the browser's engine worker works the chips out there. */
    private val game: () -> EngineGame? = { null },
) {
    /** The raised card, null when none. */
    val raised: String? get() = raisedState.value
    /** [raised] as composition reads it: not changed by a pan or zoom step (the layout's camera, web frame rate 2026-11-15). */
    private val raisedState = derivedStateOf(structuralEqualityPolicy()) { layout.value.raised }
    /** The raised card's chips on the board acted on, null while worked out or when it has none. */
    var chips by mutableStateOf<HandCastChips?>(null); private set
    /** The chip held (its details shown, its sources outlined): an index of [HandCastChips.chips], or [MORE]. */
    var held by mutableStateOf<Int?>(null)
    /** WEB-027: the hand card the mouse hovers on the desktop table (not raised), whose chips show faded; null when none. */
    var hovered by mutableStateOf<String?>(null); private set
    /** WEB-027: the hovered card's chips once worked out, null meanwhile or when it has none. */
    var hoverChips by mutableStateOf<HandCastChips?>(null); private set
    /** WEB-027: the hovered card's chip the mouse is on (solid, its sources outlined): an index, or [MORE]. */
    var hoverChip by mutableStateOf<Int?>(null)
    private var hoverGeneration = 0
    /** Bumped when a tap on the raised card opens the cast panel while its chips show: they flash (ZON-080). */
    var flash by mutableIntStateOf(0); private set
    private var generation = 0
    /** The tap that raised the card still waits for its chips: none castable lowers it again with a shake. */
    private var answering = false
    private var board: Any? = null

    /** A tap on [cardId] in a hand (ZON-079): the viewer's own card is raised, or cast (or its cast panel opened) when it
     * is the raised one; a card in the other player's hand does nothing. */
    fun tap(cardId: String): Boolean {
        val play = current() ?: return false
        if (CastController.inHandRow(play, cardId, viewer) != true) { lower(); return true }
        if (raised == cardId) return castRaised()
        // I-D50, I-D46 (b): a card Automatum doesn't allow now only shakes: no raise, no chips (Inspect says why)
        val unusable = unplayable(play, cardId)
        // ZON-079: a tap on a hand row card from another zone, logged with what Automatum knows of it
        val off = offZone(play, cardId)
        off?.let { AppLog.info("automatum", "Hand row tap on $cardId ${it.place}: " +
            if (unusable == true && !it.companion) "nothing usable now, shakes" else "raised (usable now: ${unusable?.not() ?: "not known yet"})") }
        // Owner, 2026-12-29: a companion is raised also while it can't be put into the hand: its chip greyed, the reason said ([compute])
        if (unusable == true && off?.companion != true) { lower(); refuse(play, cardId); return true }
        raise(play, cardId)
        return true
    }

    /** TBL-118, TBL-212: shakes [card], which can't be used now, saying why: by its chips [known], else by what Automatum offers for it. */
    private fun refuse(play: TableBoard?, card: String, known: HandCastChips? = null) {
        if (play == null) shake(card, null) else refusal(play, card, known)?.let { shake(card, it) }
    }

    /** ZON-079: [cardId] when it is a card of the viewer's hand row from another zone (or their companion), else null. */
    private fun offZone(play: TableBoard, cardId: String): HandRowCard? =
        if (CastController.ownHand(play, cardId, viewer)) null else HandRow.cards(play, viewer).firstOrNull { it.cardId == cardId }

    private fun raise(play: TableBoard, cardId: String) {
        // ZON-079, WEB-015 (owner 2026-11-16: a raised card wasn't shown on the desktop hand): what is raised, and what it replaced
        AppLog.info("automatum", "Hand card $cardId raised" + (layout.value.raised?.let { " (lowering $it)" } ?: "") +
            (hovered?.let { " with the mouse on $it" } ?: ""))
        layout.value = layout.value.copy(raised = cardId)
        chips = null; held = null; answering = true
        compute(play)
    }

    /** Lowers the raised card (a tap elsewhere, a cast). */
    fun lower() {
        layout.value.raised?.let { AppLog.info("automatum", "Hand card $it lowered") }
        if (layout.value.raised != null) layout.value = layout.value.copy(raised = null)
        generation++
        chips = null; held = null; board = null
    }

    /** The board acted on changed: the raised card's chips are worked out again, or it is lowered when it left the
     * viewer's hand or the hand isn't Automatum's any more. */
    fun follow() {
        val card = raised ?: return
        val play = current()
        // ZON-079: a card from another zone stays raised while the new board's plays are still worked out
        if (play == null || CastController.inHandRow(play, card, viewer) == false ||
            card in castSpellSources(play.board)) { lower(); return }
        if (board !== play.board) compute(play)
    }

    /** A tap on chip [index] (ZON-080): casts the raised card that complete way at once (Autotap pays; targets, X and
     * modes are asked as needed). A chip the player can't pay for now does nothing. */
    fun chip(index: Int): Boolean {
        val card = raised ?: return false
        val chip = chips?.takeIf { it.cardId == card }?.chips?.getOrNull(index) ?: return false
        if (!chip.affordable) return false
        lower()
        return cast(card, chip)
    }

    /** A tap on the "Cast…" chip (more complete ways than chips): the cast panel with every choice. */
    fun more(): Boolean {
        val card = raised ?: return false
        val known = chips?.takeIf { it.cardId == card && it.more } ?: return false
        if (!known.affordable) return false
        lower()
        return panel(card, known)
    }

    /** The raised card's chips when worked out, for a cast of [cardId] begun by a double-tap or a drag (ZON-004, ZON-077). */
    fun known(cardId: String): HandCastChips? = chips?.takeIf { it.cardId == cardId && cardId == raised }

    /** A tap on the raised card (ZON-079): a card without any choice is cast; otherwise the cast panel opens (it never
     * picks a chip), the chips flashing as a hint that they cast directly. */
    private fun castRaised(): Boolean {
        val card = raised ?: return false
        // TBL-118: a card the player can't pay for (or that Automatum doesn't allow now) shakes and stays raised
        val known = chips?.takeIf { it.cardId == card }
        val play = current()
        if (known?.affordable == false) { refuse(play, card, known); return false }
        if (known == null && play != null && unplayable(play, card) == true) { refuse(play, card); return false }
        if (known != null && !known.choice) {
            val chip = known.chips.first()
            lower()
            return cast(card, chip)
        }
        if (known != null && !known.more) flash++
        lower()
        return panel(card, known)
    }

    /**
     * WEB-027 (owner): the mouse hovers [cardId] in the viewer's hand row on the desktop table (null: no card): a card
     * Automatum lets them use now shows its chips faded, worked out as a raised card's are; the raised card keeps its own.
     */
    fun hover(cardId: String?) {
        if (cardId == hovered) return
        val run = ++hoverGeneration
        hovered = cardId; hoverChips = null; hoverChip = null
        if (cardId == null || cardId == raised) return
        val play = current() ?: return
        if (CastController.inHandRow(play, cardId, viewer) != true || unplayable(play, cardId) == true && offZone(play, cardId)?.companion != true) return
        chipsOf(play, cardId) { result ->
            if (run != hoverGeneration || hovered != cardId) return@chipsOf
            AppLog.info("automatum", "Hover chips of $cardId: " + (result?.let { r -> r.chips.joinToString { "${it.name} ${it.cost ?: ""}" +
                if (it.affordable) "" else " (greyed)" }.ifEmpty { "${r.count} ways, one Cast… chip" } } ?: "none"))
            hoverChips = result
        }
    }

    /** WEB-027: a click on the hovered card's chip [index] ([MORE]: its "Cast…" chip) casts it that way at once, as a raised
     * card's chip does (ZON-080); one the player can't pay for does nothing. */
    fun hoverChipTap(index: Int): Boolean {
        val card = hovered ?: return false
        val known = hoverChips?.takeIf { it.cardId == card } ?: return false
        if (index == MORE) {
            if (!known.more || !known.affordable) return false
            hover(null); lower()
            return panel(card, known)
        }
        val chip = known.chips.getOrNull(index)?.takeIf { it.affordable } ?: return false
        AppLog.info("automatum", "Hover chip $index of $card clicked: ${chip.name}")
        hover(null); lower()
        return cast(card, chip)
    }

    /** ZON-079: the sources Autotap would tap for the raised card on [play] (outlined on the table): for the held chip
     * while one is held, else for the regular way. WEB-027: with no card raised, the hovered card's (its chip the mouse is
     * on, else the regular way). */
    fun sources(play: TableBoard): Set<String> {
        val raisedChips = chips?.takeIf { it.cardId == raised }
        val o = raisedChips ?: hoverChips?.takeIf { it.cardId == hovered && raised == null } ?: return emptySet()
        val index = if (raisedChips != null) held else hoverChip
        val sources = index?.let { o.chips.getOrNull(it)?.sources } ?: o.sources
        // TBL-130 (owner playtest 2026-11-07): in a stack of identical sources the topmost ones, as Autotap takes them
        return TopmostSources.cards(sources, BattlefieldLayout.groups(play, viewer)) { id -> play.board.cards.firstOrNull { it.id == id }?.tapped == true }
    }

    private fun compute(play: TableBoard) {
        val card = raised ?: return
        val run = ++generation
        board = play.board
        val done: (HandCastChips?) -> Unit = done@{ result ->
            if (run != generation || raised != card) return@done
            // A card raised before Automatum knew it can't be cast or paid for now goes back down with a shake
            val tapped = answering
            answering = false
            val off = current()?.let { offZone(it, card) }
            off?.let { AppLog.info("automatum", "Hand row chips of $card ${it.place}: " +
                (result?.let { r -> r.chips.joinToString { "${it.name} ${it.cost ?: ""}${if (it.affordable) "" else " (greyed)"}" }
                    .ifEmpty { "${r.count} ways, one Cast… chip" } } ?: "none")) }
            if (tapped && off?.companion == true && result != null) {
                chips = result
                if (!result.affordable) refuse(current(), card, result)
                return@done
            }
            if (tapped && (result == null || !result.affordable)) {
                lower()
                refuse(current(), card, result)
                return@done
            }
            chips = result
        }
        chipsOf(play, card, done)
    }

    private fun chipsOf(play: TableBoard, card: String, done: (HandCastChips?) -> Unit) {
        // The chips are worked out on the game's own engine state, where the engine is (the browser's
        // engine worker when the game's device is there)
        val remote = game()?.takeIf { it.inWorker && play.values?.workerBoard == true }
        if (remote != null) remote.handChips(play, card, done)
        else work.run({ HandChips.of(play, viewer, card) }, done)
    }

    companion object {
        /** [held] of the "Cast…" chip. */
        const val MORE = -1
    }
}

/**
 * ZON-079 (owner, 2026-11-12): a card of the viewer's hand row from another zone, at the row's right end after a thin
 * divider with a badge of its [zone] (its pile still holds it). It behaves as a hand card: it glows when Automatum lets the
 * viewer use it now (TBL-117: cast or play it, or use an ability or special action of it from there, as unearth), a tap
 * raising it with its chips (ZON-080), and is dull and shakes otherwise (TBL-128). [zone] is null for a card in no zone, outside the
 * game: one a permission lets them play from there (ZON-149, owner 2027-01-01), or their revealed [companion] (owner, 2026-12-29), each
 * with a badge of its own.
 */
data class HandRowCard(val cardId: String, val zone: PlayZone?, val companion: Boolean = false) {
    /** Whether it is a card outside the game that isn't the viewer's revealed companion. */
    val outside: Boolean get() = zone == null && !companion
    /** Where it is, as it is read aloud after its name ("from graveyard", "from outside the game", "your companion"). */
    val place: String get() = if (companion) "your companion" else zone?.let { "from ${HandRow.zoneWord(it).lowercase()}" } ?: "from outside the game"
}

/** ZON-079: the cards of the viewer's hand row from other zones. */
object HandRow {
    /**
     * The cards outside [viewer]'s hand on [play] they may use from their pile (a permission lets them cast or play it, or an
     * ability or special action of it works there), usable now or not, that they may see
     * ([org.asyncttwiz.automatum.ComputedBoard.handRow], worked out with the board), and any other the engine lets them use now
     * ([org.asyncttwiz.automatum.HandPlays.offZone], once worked out), each with its pile's zone; none
     * elsewhere than in a Graveyard, Exile or Library pile but those outside the game (ZON-149), their revealed companion the last of the row, nor one whose spell is on the Stack. Empty without Automatum's values for
     * [viewer].
     */
    fun cards(play: TableBoard, viewer: String): List<HandRowCard> {
        // CMB-108: nor anything while another player only chooses [viewer]'s blocks from their side
        if (play.board.containers.any { it.zone == PlayZone.HAND && it.accountId == viewer && it.unseen }) return emptyList()
        val computed = AutomatumBoards.cached(play, viewer) ?: return emptyList()
        val plays = AutomatumBoards.cachedHandPlays(play, viewer)?.offZone.orEmpty()
        val ids = if (plays.all { it in computed.handRow }) computed.handRow else (computed.handRow + plays).distinct()
        if (ids.isEmpty()) return emptyList()
        val cast = castSpellSources(play.board)
        return ids.mapNotNull { id ->
            if (id in cast) return@mapNotNull null
            val card = play.board.cards.singleOrNull { it.id == id } ?: return@mapNotNull null
            val zone = play.board.containers.singleOrNull { it.id == card.containerId }?.zone
            if (zone == PlayZone.GRAVEYARD || zone == PlayZone.EXILE || zone == PlayZone.LIBRARY) HandRowCard(id, zone)
            else play.engine?.state?.let { state ->
                if (org.asyncttwiz.automatum.OffZoneCards.companion(state, id)) HandRowCard(id, null, companion = true)
                else if (org.asyncttwiz.automatum.OffZoneCards.outside(state, id)) HandRowCard(id, null) else null
            }
        }.sortedBy { it.companion }
    }

    /** The word a card of the hand row from [zone] is read aloud with ("…, from graveyard", ZON-079). */
    fun zoneWord(zone: PlayZone): String = when (zone) {
        PlayZone.GRAVEYARD -> "Graveyard"
        PlayZone.EXILE -> "Exile"
        PlayZone.LIBRARY -> "Library"
        else -> zone.name.lowercase().replaceFirstChar { it.uppercase() }
    }
}

/**
 * ZON-080 (I-D50, owner 2026-11-07): the raised hand card's chips in a row just above it, the held chip's details above
 * them: one per complete way to cast it (white with a violet outline, its name and whole cost), or a single "Cast…" chip
 * with the cheapest cost when it has more than [HandCasts.MAX_CHIPS]; a chip the player can't pay for is greyed. Mana costs
 * are drawn as mana symbols ([CardText]). When a tap on the raised card opens the cast panel the chips flash once over it
 * before they go ([HandController.flash]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RaisedCardChips(toolkit: TableToolkitController, play: TableBoard, scene: TableScene?) {
    val hand = toolkit.hand
    LaunchedEffect(IdentityKey(play.board)) { hand.follow() }
    // Owner playtest 2026-11-04 #9: the chips come and go with a short fade and rise, as long as the card's own rise at
    // the card move speed (HIS-028); the last ones shown stay drawn while they go
    val raised = hand.raised
    val card = raised?.let { id -> scene?.items?.firstOrNull { it.cardId == id && it.zone == PlayZone.HAND && it.raised } }
    val options = hand.chips?.takeIf { it.cardId == raised }
    val current = if (raised != null && card != null && options != null && !toolkit.cast.open) Triple(raised, card, options) else null
    val last = remember { arrayOfNulls<Triple<String, TableItem, HandCastChips>>(1) }
    if (current != null) last[0] = current
    // ZON-080: a tap on the raised card that opens the cast panel flashes the chips once (they stay over the panel meanwhile)
    val flash = remember { androidx.compose.animation.core.Animatable(0f) }
    var flashing by remember { mutableStateOf(false) }
    val flashes = hand.flash
    LaunchedEffect(flashes) {
        if (flashes == 0) return@LaunchedEffect
        flashing = true
        flash.snapTo(0f)
        flash.animateTo(1f, androidx.compose.animation.core.tween(CHIP_FLASH_MILLIS))
        flashing = false
    }
    val (shownCard, shownItem, shownOptions) = last[0] ?: return
    val multiplier by rememberCardMovePreferences(toolkit.account).multiplierState()
    val millis = (HAND_REFLOW_DURATION_MILLIS / cardMoveMultiplier(multiplier)).toInt().coerceAtLeast(1)
    val rise = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.roundToPx() }
    val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(millis)
    androidx.compose.animation.AnimatedVisibility(current != null || flashing, Modifier.fillMaxSize(),
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(millis)) +
            androidx.compose.animation.slideInVertically(spec) { rise },
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(millis)) +
            androidx.compose.animation.slideOutVertically(spec) { rise }) {
        // One bright pulse: up and back down over the flash
        val level = if (flashing) kotlin.math.sin(flash.value * kotlin.math.PI).toFloat() else 0f
        RaisedChipsRow(hand, play, shownCard, shownItem, shownOptions, level, toolkit.playerNames)
    }
}

/** How long the chips' flash lasts (ZON-080). */
const val CHIP_FLASH_MILLIS = 450

/** WEB-027: how opaque hover chips are while the mouse isn't on them. */
const val HOVER_CHIP_ALPHA = .55f

/** The test tag of a hovered card's chips (WEB-027). */
const val HOVER_CHIPS_TAG = "hover-chips"

/**
 * WEB-027 (owner): on the desktop table the hand card the mouse hovers ([HandController.hovered]) shows its chips faded
 * in a row just above it, as a raised card's (ZON-080), while the table outlines in amber what Autotap would tap for its
 * regular way; the chip the mouse is on turns solid and its own sources are outlined. A click on a chip casts that way at
 * once; a click on the card raises it as a tap does (its chips then the raised card's). Only in the desktop layout.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HoveredCardChips(toolkit: TableToolkitController, play: TableBoard, scene: TableScene?) {
    val hover = LocalDesktopHover.current ?: return
    val hand = toolkit.hand
    val id = hand.hovered ?: return
    val options = hand.hoverChips?.takeIf { it.cardId == id } ?: return
    if (hand.raised != null || toolkit.cast.open) return
    val card = scene?.items?.firstOrNull { it.cardId == id && it.zone == PlayZone.HAND && it.kind == TableItemKind.CARD } ?: return
    val on = hand.hoverChip
    @Composable fun faded(index: Int, chip: @Composable () -> Unit) {
        Box(Modifier.alpha(if (on == index) 1f else HOVER_CHIP_ALPHA)
            .mouseHover(index) { over -> if (over) hand.hoverChip = index else if (hand.hoverChip == index) hand.hoverChip = null }) { chip() }
    }
    Layout(content = {
        FlowRow(Modifier.testTag(HOVER_CHIPS_TAG).mouseHover(id) { over -> hover.chips(over) },
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (options.more) faded(HandController.MORE) {
                MoreChip(options.cheapest, options.affordable, { hand.hoverChipTap(HandController.MORE) }, {}, 0f,
                    { chipReason(options.refused, play, id, toolkit.playerNames) })
            } else options.chips.forEachIndexed { index, chip ->
                faded(index) {
                    WayChip(CastWayChip(chip.input, chip.name, chip.shownCost, chip.text, chip.affordable), false,
                        { hand.hoverChipTap(index) }, {}, refusal = { chipReason(chip.refused, play, id, toolkit.playerNames) })
                }
            }
        }
    }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val margin = 8.dp.roundToPx()
        val placeable = measurables.first().measure(Constraints(maxWidth = (constraints.maxWidth - 2 * margin).coerceAtLeast(0),
            maxHeight = constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (card.bounds.center.x.dp.roundToPx() - placeable.width / 2)
                .coerceIn(margin, (constraints.maxWidth - placeable.width - margin).coerceAtLeast(margin))
            val y = (card.bounds.y.dp.roundToPx() - 6.dp.roundToPx() - placeable.height).coerceAtLeast(0)
            placeable.place(x, y)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RaisedChipsRow(hand: HandController, play: TableBoard, raised: String, card: TableItem, options: HandCastChips, flash: Float,
    names: Map<String, String>) {
    val held = hand.held
    Layout(content = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            held?.let { ChipDetails(play, raised, options, it, names) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (options.more) {
                    MoreChip(options.cheapest, options.affordable, { hand.more() }, { hold -> hand.held = if (hold) HandController.MORE else null }, flash,
                        { chipReason(options.refused, play, raised, names) })
                } else options.chips.forEachIndexed { index, chip ->
                    WayChip(CastWayChip(chip.input, chip.name, chip.shownCost, chip.text, chip.affordable), false,
                        { hand.chip(index) }, { hold -> hand.held = if (hold) index else null }, flash) { chipReason(chip.refused, play, raised, names) }
                }
            }
        }
    }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val margin = 8.dp.roundToPx()
        val placeable = measurables.first().measure(Constraints(maxWidth = (constraints.maxWidth - 2 * margin).coerceAtLeast(0),
            maxHeight = constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (card.bounds.center.x.dp.roundToPx() - placeable.width / 2)
                .coerceIn(margin, (constraints.maxWidth - placeable.width - margin).coerceAtLeast(margin))
            val y = (card.bounds.y.dp.roundToPx() - 6.dp.roundToPx() - placeable.height).coerceAtLeast(0)
            placeable.place(x, y)
        }
    }
}

/** The way, extra and ability chips' shape (ZON-080, TBL-124), which their hover look (WEB-139) follows. */
val ChipShape = RoundedCornerShape(14.dp)

/** A chip's tap and hold: [hold] true while it is held (its details shown), false on release. */
fun Modifier.chipGestures(tap: () -> Unit, hold: (Boolean) -> Unit) = pointerInput(tap, hold) {
    detectTapGestures(onTap = { tap() }, onLongPress = { hold(true) }, onPress = {
        tryAwaitRelease()
        hold(false)
    })
}

/**
 * ZON-112 (owner, 2026-12-24): what a chip above a hand card does when tapped, with its modifier: [tap], or, [greyed], only a shake with
 * [refusal] rising from it, as a greyed ability chip's (TBL-124); without a [refusal] (the cast panel's chips) always [tap]. With one it stays
 * the same function whatever the board brings: another one starts the chip's gestures again, and a chip held then misses its release.
 */
@Composable
private fun chipPress(greyed: Boolean, tap: () -> Unit, refusal: (() -> String)?): Pair<Modifier, () -> Unit> {
    if (refusal == null) return Modifier to tap
    var shakes by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf<String?>(null) }
    val why by rememberUpdatedState(refusal.takeIf { greyed })
    val press: () -> Unit = remember(tap) {
        {
            val reason = why
            if (reason == null) tap() else { said = reason(); shakes++ }
        }
    }
    return Modifier.shaken(shakes, said, "hand chip") to press
}

/** A way chip (ZON-080): its name and cost, violet-outlined (filled when [chosen], the cast panel's way), greyed when it
 * can't be paid now; [flash] (0-1) tints it violet for the raised card's flash; [refusal] as [chipPress] has it. */
@Composable
fun WayChip(chip: CastWayChip, chosen: Boolean, tap: () -> Unit, hold: (Boolean) -> Unit, flash: Float = 0f, refusal: (() -> String)? = null) {
    val (shaken, press) = chipPress(!chip.affordable, tap, refusal)
    val ink = if (chosen) Color.White else AutomatumViolet
    Surface(shape = RoundedCornerShape(14.dp), color = if (chosen) AutomatumViolet else
            androidx.compose.ui.graphics.lerp(Color.White, Color(0xffd9ccff), flash.coerceIn(0f, 1f)),
        border = BorderStroke(1.5.dp, if (chip.affordable || chosen) AutomatumViolet else Color(0xffb7bcbf)), shadowElevation = 2.dp,
        modifier = shaken.alpha(if (chip.affordable) 1f else .45f).semantics {
            contentDescription = "Way ${chip.name}${chip.cost?.let { " $it" }.orEmpty()}"
            stateDescription = listOfNotNull("chosen".takeIf { chosen }, "can't be paid now".takeIf { !chip.affordable }).joinToString()
            role = Role.Button
            onClick { press(); true }
            onLongClick { hold(true); true }
        }.hoverLook(HoverLook.Tint(AutomatumViolet, ChipShape)).chipGestures(press, hold)) {
        // Owner playtest 2026-11-05 evening: a long name wraps onto more rows instead of being cut
        Row(Modifier.heightIn(min = 32.dp).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val text = chip.text
            // A plain "cost: effect" ability from the hand reads as on the card, cost first (owner playtest 2026-11-06)
            if (chip.input is arcanum.engine.input.Input.Activate && chip.name == "Activate" && text != null && ": " in text) {
                val (effect, cost) = abilityParts(text)
                AbilityChipText(effect, cost, if (chip.affordable || chosen) ink else Color(0xff59656a))
            } else {
                CardText(chip.name, Modifier.weight(1f, fill = false).widthIn(max = CHIP_TEXT_WIDTH), color = if (chip.affordable || chosen) ink else Color(0xff59656a),
                    style = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold))
                chip.cost?.let { Spacer(Modifier.width(4.dp)); CardText(it, Modifier.widthIn(max = CHIP_COST_WIDTH), style = TextStyle(fontSize = 13.sp, lineHeight = 16.sp)) }
            }
        }
    }
}

/** The "Cast…" chip (ZON-080): a card with more complete ways than chips; its cheapest [cost]; a tap opens the cast panel ([refusal]: [chipPress]). */
@Composable
private fun MoreChip(cost: String?, affordable: Boolean, tap: () -> Unit, hold: (Boolean) -> Unit, flash: Float, refusal: () -> String) {
    val (shaken, press) = chipPress(!affordable, tap, refusal)
    Surface(shape = RoundedCornerShape(14.dp), color = androidx.compose.ui.graphics.lerp(Color.White, Color(0xffd9ccff), flash.coerceIn(0f, 1f)),
        border = BorderStroke(1.5.dp, if (affordable) AutomatumViolet else Color(0xffb7bcbf)), shadowElevation = 2.dp,
        modifier = shaken.alpha(if (affordable) 1f else .45f).semantics {
            contentDescription = "Way $MORE_NAME${cost?.let { " $it" }.orEmpty()}"
            if (!affordable) stateDescription = "can't be paid now"
            role = Role.Button
            onClick { press(); true }
            onLongClick { hold(true); true }
        }.hoverLook(HoverLook.Tint(AutomatumViolet, ChipShape)).chipGestures(press, hold)) {
        Row(Modifier.heightIn(min = 32.dp).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(MORE_NAME, color = if (affordable) AutomatumViolet else Color(0xff59656a), fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold)
            cost?.let { Spacer(Modifier.width(4.dp)); CardText(it, Modifier.widthIn(max = CHIP_COST_WIDTH), style = TextStyle(fontSize = 13.sp, lineHeight = 16.sp)) }
        }
    }
}

/** How wide a granted extra's whole line may be in the cast panel (ZON-108). */
private val FULL_EXTRA_WIDTH = 320.dp

/** The "Cast…" chip's name (ZON-080). */
const val MORE_NAME = "Cast…"

/** An extra chip of the cast panel (ZON-082): amber-outlined, "+" and a check box; a repeatable one counts "×N" with "−". One
 * another permanent gives the spell says its whole line with that permanent ([CastExtraChip.full], ZON-108). */
@Composable
fun ExtraChip(chip: CastExtraChip, times: Int, tap: () -> Unit, less: () -> Unit, hold: (Boolean) -> Unit) {
    val on = times > 0
    val ink = if (chip.affordable || on) Color(0xff7a4a00) else Color(0xff59656a)
    Surface(shape = RoundedCornerShape(14.dp), color = if (on) Color(0xfffff3dc) else Color.White,
        border = BorderStroke(1.5.dp, if (chip.affordable || on) AutotapAmber else Color(0xffb7bcbf)), shadowElevation = 2.dp,
        modifier = Modifier.alpha(if (chip.affordable || on) 1f else .45f).semantics {
            contentDescription = "Extra ${chip.name}${chip.cost?.let { " $it" }.orEmpty()}"
            stateDescription = listOfNotNull(if (on) (if (chip.repeatable) "×$times" else "on") else "off",
                "can't be paid now".takeIf { !chip.affordable }).joinToString()
            role = Role.Checkbox
            onClick { tap(); true }
            onLongClick { hold(true); true }
        }.hoverLook(HoverLook.Tint(ink, ChipShape)).chipGestures(tap, hold)) {
        Row(Modifier.heightIn(min = 32.dp).padding(start = 6.dp, end = if (chip.repeatable && on) 2.dp else 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(if (on) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null, Modifier.size(16.dp),
                tint = if (chip.affordable || on) AutotapAmber else Color(0xff8a9296))
            Spacer(Modifier.width(3.dp))
            // ZON-108 (owner 2026-11-29): a granted extra's whole line, as wide as the panel lets it be
            CardText("+ ${chip.full ?: chip.name}", Modifier.weight(1f, fill = false).widthIn(max = if (chip.full != null) FULL_EXTRA_WIDTH else CHIP_TEXT_WIDTH),
                color = ink, style = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold))
            chip.cost?.let { Spacer(Modifier.width(4.dp)); CardText(it, Modifier.widthIn(max = CHIP_COST_WIDTH), style = TextStyle(fontSize = 13.sp, lineHeight = 16.sp)) }
            if (chip.repeatable && on) {
                Spacer(Modifier.width(4.dp))
                Text("×$times", color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Surface(shape = CircleShape, color = Color.White, border = BorderStroke(1.dp, AutotapAmber),
                    modifier = Modifier.padding(start = 4.dp).size(24.dp).semantics {
                        contentDescription = "One ${chip.name} fewer"; role = Role.Button; onClick { less(); true }
                    }.hoverLook(HoverLook.Tint(ink, CircleShape)).pointerInput(less) { detectTapGestures(onTap = { less() }) }) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Remove, null, Modifier.size(14.dp), tint = ink) }
                }
            }
        }
    }
}

/** The held chip's details, card-like (ZON-080): its name and whole cost, its printed text (the card's, then its
 * alternative cost's and extras' lines); the "Cast…" chip says how many ways there are; a greyed chip says why
 * ([chipReason]). */
@Composable
private fun ChipDetails(play: TableBoard, cardId: String, options: HandCastChips, held: Int, names: Map<String, String>) {
    val chip = options.chips.getOrNull(held)
    if (chip == null && held != HandController.MORE) return
    val title = chip?.let { "${it.name}${it.cost?.let { c -> " $c" }.orEmpty()}" } ?: "$MORE_NAME${options.cheapest?.let { " $it" }.orEmpty()}"
    val text = if (chip == null) "${options.count} ways to cast it: ${PointerWords.tap(desktopLayout(), lower = true)} to choose in the cast panel."
        else companionLine(play, cardId, chip) ?: listOfNotNull(wayText(play, cardId, CastWayChip(chip.input, chip.name, chip.shownCost, null, chip.affordable)), chip.text)
            .distinct().joinToString("\n").ifEmpty { null }
    val affordable = chip?.affordable ?: options.affordable
    // Problem-report rule (owner, 2027-01-01: a companion's popup read "Flash"): what the popup says
    LaunchedEffect(cardId, title, text) { AppLog.info("automatum", "Chip of $cardId held: \"$title\"${if (affordable) "" else " (greyed)"}, its text: ${text?.take(300)}") }
    Surface(shape = RoundedCornerShape(6.dp), color = Color.White, shadowElevation = 6.dp,
        border = BorderStroke(1.dp, AutomatumViolet),
        modifier = Modifier.widthIn(max = 300.dp).semantics { contentDescription = "Details $title" }) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CardText(title, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold))
            text?.let { CardText(it, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)) }
            if (!affordable) Text(remember(options, chip, names) { chipReason(if (chip != null) chip.refused else options.refused, play, cardId, names) },
                fontSize = 12.sp, color = Color(0xffb3261e))
        }
    }
}

/** Why a greyed chip above the hand card [cardId] can't be used now, in the card menu's words (TBL-123): [refused], its way's
 * ([CastChip.refused]) or, for the "Cast…" chip, the card's ([HandCastChips.refused]). */
internal fun chipReason(refused: org.asyncttwiz.automatum.CardPlay?, play: TableBoard, cardId: String, names: Map<String, String>): String {
    val name = CastController.cardName(play, cardId)
    val refusal = refused?.refusal ?: return refusalReason(null, "greyed chip of $name ($cardId)")
    return when (refused.kind) {
        org.asyncttwiz.automatum.CardPlay.Kind.Cast, org.asyncttwiz.automatum.CardPlay.Kind.Play ->
            engineRefusal(refusal, refused.kind, name, names, cardId, refused.text)
        else -> chipRefusal(refusal, refused.kind, name, names, cardId, refused.text)
    }
}

/** ZON-147 (owner, 2027-01-01): what the popup of a companion's chip says: the card's own companion line with its reminder, none of its other text
 * (its "Flash" read as if the action had it); null for any other chip. */
private fun companionLine(play: TableBoard, cardId: String, chip: org.asyncttwiz.automatum.CastChip): String? {
    val input = chip.input as? Input.Activate ?: return null
    if (!org.asyncttwiz.automatum.CastFlow.companionAction(play.engine?.state?.obj(input.source)?.definition, input.ability)) return null
    return printedLine(play, cardId, org.asyncttwiz.automatum.CastFlow.COMPANION)
}

/** The line of [cardId]'s printed rules text that begins with the keyword [name] ("Kicker {4} (You may pay …)"). */
private fun printedLine(play: TableBoard, cardId: String, name: String): String? = cardText(play, cardId)?.lines()
    ?.firstOrNull { it.trim().startsWith(name, ignoreCase = true) }?.trim()

/** A way's printed text: its alternative cost's (its printed line when there is one), the face's it casts, or the card's
 * own. */
private fun wayText(play: TableBoard, cardId: String, way: CastWayChip): String? {
    way.text?.let { return printedLine(play, cardId, way.name) ?: it }
    val face = (way.input as? Input.Cast)?.way?.takeIf { !it.fused }?.face ?: (way.input as? Input.PlayLand)?.face ?: 0
    val card = play.board.cards.singleOrNull { it.id == cardId } ?: return null
    val faces = play.definitions.singleOrNull { it.digest == card.definition }?.definition?.faces ?: return null
    return if (face == 0 && (way.input as? Input.Cast)?.way?.fused != true) cardText(play, cardId)
        else faces.getOrNull(face)?.rulesText?.trim()?.ifEmpty { null }
}
