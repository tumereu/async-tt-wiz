package org.asyncttwiz.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import org.asyncttwiz.storage.ArtworkReference
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A card a choice shows (I-D48): drawn like a card on the battlefield (its name, its art, the owner's outline), or as
 * a covered card when the viewer may not see it (I-D27). [key] names it in the choice; [cardId] is the ATW card, for
 * Inspect.
 */
data class ChoiceCardData(val key: String, val cardId: String?, val name: String, val art: ArtworkReference?,
    val shown: Boolean, val token: Boolean = false, val own: Boolean = true, val tapped: Boolean = false,
    /** The battlefield's type glyph, shown while the art is missing. */
    val typeIcon: String = "",
    /** STK-046: a Stack entry that is an ability ([key] is the entry): drawn as its ability token, inspected with its text. */
    val ability: StackAbilityShown? = null,
    /** TBL-239, TBL-245, TBL-246 (owner, 2026-11-29): what Automatum works out for its frame ([CardFaceValues]); null without. */
    val values: CardFaceValues? = null)

/**
 * TBL-239, TBL-245, TBL-246 (owner, 2026-11-29): what a small card's frame shows of the values Automatum works out: its [tint],
 * its card types as icons ([cardTypes]) and its [corner] (P/T, loyalty, defense; [cornerColor]: a changed P/T's colour) on its
 * bottom row, and its [manaCost] as symbols.
 */
data class CardFaceValues(val tint: org.asyncttwiz.automatum.FrameTint?, val cardTypes: List<String>, val corner: String,
    val cornerColor: Int?, val manaCost: String?) {
    /** The bottom row as its semantics say it ("Creature, 2/1"); empty without one. */
    val words: String get() = (cardTypes + listOfNotNull(corner.ifEmpty { null })).joinToString(", ")

    companion object {
        /** The values [play]'s board has for card [cardId] as the battlefield or (off it) its bottom row shows them, or a token gone from it last had ([TableBoard.gone]); null without. */
        fun of(play: TableBoard, cardId: String): CardFaceValues? {
            val card = play.values?.computed?.let { it.cards[cardId] ?: it.offBattlefield[cardId] } ?: play.gone[cardId] ?: return null
            return CardFaceValues(card.frame, card.cardTypes, card.corner.orEmpty(),
                card.corner?.let { computedCornerColor(card.trend) }, card.manaCost)
        }

        /** ZON-145: the values [face] of [definition] prints: a face-down card's front, whose own values on the table are its back's. */
        fun printed(definition: org.asyncttwiz.protocol.CardDefinition, face: org.asyncttwiz.protocol.DefinitionFace): CardFaceValues {
            val read = org.asyncttwiz.automatum.PrintedCards.definition(definition).faces
                .let { faces -> faces.firstOrNull { it.name == face.name } ?: faces.firstOrNull() }
            val chars = arcanum.engine.view.Characteristics(face.name, read?.manaCost, types = read?.types.orEmpty(),
                colors = arcanum.api.Color.all.filter { it.symbol in face.manaCost || it in read?.colorIndicator.orEmpty() })
            val corner = if (face.power.isEmpty() && face.toughness.isEmpty()) face.loyalty.ifEmpty { face.defense } else "${face.power}/${face.toughness}"
            return CardFaceValues(org.asyncttwiz.automatum.CardFrames.tint(chars), chars.types.map { it.toString() }, corner, null,
                org.asyncttwiz.automatum.CardFrames.manaCost(chars))
        }
    }
}

/** TBL-239 (owner, 2026-11-29): a small card's bottom row as it reads ([CardFaceValues.words]), for tests. */
val ChoiceCardValues = SemanticsPropertyKey<String>("ChoiceCardValues")

/** TBL-246 (owner, 2026-11-29): the mana cost a card shows as symbols ("{1}{R}"), while they show (TBL-247), for tests. */
val CardManaCost = SemanticsPropertyKey<String>("CardManaCost")

/** TBL-246 (fixed 2026-12-04): on a panel or picker card, how far (dp) its mana cost symbols' centre sits from the middle of its
 * name's capitals, as laid out, for tests. */
val CardManaPipMiss = SemanticsPropertyKey<Float>("CardManaPipMiss")

/** The [ChoiceCardData] of ATW card [cardId] on [play]'s board as [viewer] may see it ([shown]); [fallback] names an
 * object that is no card. [printed]: a face-down card shows the values its front prints (ZON-145). */
fun choiceCard(play: TableBoard, viewer: String, key: String, cardId: String?, shown: Boolean, fallback: String,
    tapped: Boolean = false, printed: Boolean = false): ChoiceCardData {
    val card = cardId?.let { id -> play.board.cards.firstOrNull { it.id == id } }
        ?: return ChoiceCardData(key, null, if (shown) fallback else "Hidden card", null, shown, tapped = tapped)
    val definition = play.definitions.firstOrNull { it.digest == card.definition }?.definition
    val face = definition?.faces?.firstOrNull { it.faceId == card.faceId } ?: definition?.faces?.firstOrNull()
    val art = if (shown && definition != null && face != null) face.tableArtwork(definition.faces.indexOf(face))?.forTable() else null
    return ChoiceCardData(key, card.id, if (shown) face?.shownName ?: fallback else "Hidden card", art, shown, card.token,
        card.owner == viewer, tapped, if (shown) TablePresentation.cardTypeIcon(face?.typeLine.orEmpty()) else "",
        values = if (!shown) null else if (printed && card.isFaceDown && definition != null && face != null) CardFaceValues.printed(definition, face)
            else CardFaceValues.of(play, card.id))
}

/** STK-044 (owner playtest 2026-11-06): the width and height of a choice's card: the 28 × 40 dp base the hand, piles and
 * Stack use, scaled by the Panels card size ([area]: another area's size, as the reveal panel's cards use the Hand's,
 * HIS-110). */
@Composable
fun choiceCardSize(area: CardArea = CardArea.PANELS): Pair<androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp> {
    val scale = rememberCardAppearance().size(area)
    return 28.dp * scale to 40.dp * scale
}

/** A choice's card face, as the battlefield draws it: the name on top, the art below, the owner's outline; covered
 * when hidden. [badge]: a small number in its corner (its place in an order); [selected]: a violet ring. [small] (a
 * panel's source, the cards a choice is about) draws its name smaller; every panel card has the same size, the Panels
 * card size, except the reveal panel's revealed cards, [area] Hand (HIS-110). */
@Composable
fun ChoiceCardFace(card: ChoiceCardData, modifier: Modifier = Modifier, selected: Boolean = false, badge: String? = null,
    small: Boolean = false, area: CardArea = CardArea.PANELS, ring: Color = AutomatumViolet, ringWord: String = "chosen") {
    val (width, height) = choiceCardSize(area)
    val owner = if (card.own) OwnTableColor else OpponentTableColor
    val values = card.values?.takeIf { card.shown && card.ability == null }
    // TBL-246, TBL-247: its mana cost as symbols, while the layout's Settings show them
    val appearance = rememberCardAppearance()
    val manaCost = values?.manaCost?.takeIf { appearance.manaCosts }
    val desktop = desktopLayout()
    var pipMiss by remember { mutableStateOf<Float?>(null) }
    // A tapped card lies sideways, taking its sideways room
    Box(modifier.size(if (card.tapped) height else width, if (card.tapped) width else height)
        .semantics {
            contentDescription = card.name + if (selected) ", $ringWord" else ""
            values?.words?.takeIf { it.isNotEmpty() }?.let { this[ChoiceCardValues] = it }
            manaCost?.let { this[CardManaCost] = it }
            pipMiss?.takeIf { manaCost != null }?.let { this[CardManaPipMiss] = it }
        }, contentAlignment = Alignment.Center) {
        val ability = card.ability
        if (ability != null && card.shown) AbilityTokenFace(ability, card.art, card.own, Modifier.requiredSize(width, height),
            card.typeIcon)
        else Box(Modifier.requiredSize(width, height).then(if (card.tapped) Modifier.rotate(90f) else Modifier)
            // TBL-245 (owner, 2026-11-29): its frame in its colours' faint tint
            .cardFrame(card.token, owner, background = CardTints.brush(values?.tint, Float.POSITIVE_INFINITY))
            .then(if (card.shown) Modifier else Modifier.background(Color(0xff506b61)))) {
            // The battlefield card's proportions at any Panels size: the name a quarter of the width high
            val name = (width.value * if (small) .24f else .26f).sp
            // TBL-239 (owner, 2026-11-29): the battlefield's bottom row, its type icons and its P/T, where it has values
            val bottomRow = values != null && (values.cardTypes.isNotEmpty() || values.corner.isNotEmpty())
            if (card.shown) Column(Modifier.fillMaxSize().padding(horizontal = width * .07f, vertical = height * .04f)) {
                // TBL-246 (owner, 2026-11-30): the mana cost at the name row's right end, the name clipped at it (no ellipsis on
                // a small card's name: "no wasting space with triple dots")
                var baseline by remember { mutableStateOf<Float?>(null) }
                var nameTop by remember { mutableStateOf(0f) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(card.name, Modifier.weight(1f).onGloballyPositioned { nameTop = it.positionInRoot().y }, fontSize = name, lineHeight = name * 1.15f, fontWeight = FontWeight.Bold,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, color = MenuInk, onTextLayout = { baseline = it.firstBaseline })
                    if (manaCost != null) {
                        // The symbols exactly the name text's height (owner, 2026-11-30), in at most [MANA_TITLE_ROOM_SHARE] of the row,
                        // (fixed 2026-12-04) their centre on the middle of the name's capitals
                        val density = LocalDensity.current
                        val pip = with(density) { name.toDp() }.value
                        val pipPx = with(density) { name.toPx() }
                        val top = baseline?.let { it - manaPipCentreAboveBaseline(pipPx) - pipPx / 2 } ?: 0f
                        val pips = manaPipsWidth(manaCost, room = width.value * .86f * MANA_TITLE_ROOM_SHARE, pip = pip)
                        Canvas(Modifier.padding(start = (pip * .15f).dp).offset { IntOffset(0, top.roundToInt()) }.size(pips.dp, pip.dp)
                            .onGloballyPositioned { box -> baseline?.let { line ->
                                // TBL-246: how far the symbols' centre is from the name's capitals' middle, measured, for tests
                                pipMiss = (box.positionInRoot().y + box.size.height / 2f - (nameTop + line - manaPipCentreAboveBaseline(pipPx))) / density.density
                            } }.clearAndSetSemantics {}) {
                            drawManaPips(manaCost, right = size.width, top = 0f, room = size.width, pip = size.height)
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f).padding(top = height * .04f, bottom = height * if (bottomRow) .02f else .04f)) {
                    // As on the battlefield: the type glyph while there is no art
                    CardArtwork(card.art, "", 192, 140, Modifier.fillMaxSize(), crop = true, placeholder = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(card.typeIcon, fontSize = (width.value * .45f).sp, color = MenuInk)
                        }
                    })
                }
                if (values != null && bottomRow) CardBottomRow(values, width, height * .17f)
                else Spacer(Modifier.height(height * .12f))
            }
        }
        // WEB-140 (prod report S2BBU5, owner 2026-11-29): on the desktop layout a chosen card shows the strong ring with its glow
        // around its rounded corners (in the Automatum violet); the phone's keeps its violet border
        if (selected) Box(Modifier.fillMaxSize().then(if (desktop) Modifier.drawBehind {
            drawCardRing(0f, 0f, size.width, size.height, CARD_RING_RADIUS.dp.toPx(), CardRing.Strong, ring, density)
        } else Modifier.border(3.dp, ring, RoundedCornerShape(4.dp))))
        if (badge != null) Surface(Modifier.align(Alignment.BottomStart).padding(1.dp), shape = CircleShape,
            color = AutomatumViolet, contentColor = Color.White) {
            Text(badge, Modifier.padding(horizontal = 4.dp), fontSize = 8.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** TBL-239 (owner, 2026-11-29): a small card's bottom row as the battlefield draws it: its type icons ([CardTypeIcons]) at the
 * left and its corner (P/T, loyalty, defense) at the right, [height] tall on a card [width] wide. */
@Composable
private fun CardBottomRow(values: CardFaceValues, width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp) {
    val corner = (width.value * .25f).sp
    Row(Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).fillMaxHeight().clearAndSetSemantics {}) {
            val icon = minOf(size.height * .8f, width.toPx() * TYPE_ICON_SIZE / 28f)
            val gap = icon * .16f
            var at = 0f
            for (type in CardTypeIcons.fit(values.cardTypes, size.width + gap, icon + gap)) {
                CardTypeIcons.path(type, icon)?.let { path -> translate(at, (size.height - icon) / 2) { drawPath(path, CardTypeIcons.Ink) } }
                at += icon + gap
            }
        }
        if (values.corner.isNotEmpty()) Text(values.corner, Modifier.clearAndSetSemantics {}, fontSize = corner, lineHeight = corner,
            fontWeight = FontWeight.Bold, maxLines = 1, color = values.cornerColor?.let { Color(it) } ?: MenuInk)
    }
}

/** TBL-246 (owner, 2026-11-29): mana cost [cost] as a row of small round symbols ([drawCardSymbol]) ending at [right] from [top]
 * (px), each [pip] across, smaller where they don't all fit [room]; each on a thin white ring. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawManaPips(cost: String, right: Float, top: Float, room: Float, pip: Float) {
    val tokens = manaCostTokens(cost)
    if (tokens.isEmpty() || room <= 0f) return
    val gap = pip * .08f
    val each = manaPipSize(tokens.size, room, pip)
    var at = right - tokens.size * (each + gap) + gap
    for (token in tokens) {
        val center = Offset(at + each / 2, top + each / 2)
        drawCircle(Color.White, each / 2 * 1.12f, center)
        drawCardSymbol(token, center, each / 2)
        at += each + gap
    }
}

/** TBL-246: how wide [drawManaPips] draws mana cost [cost] in [room] with symbols [pip] across (0 without symbols). */
fun manaPipsWidth(cost: String, room: Float, pip: Float): Float {
    val count = manaCostTokens(cost).size
    if (count == 0 || room <= 0f) return 0f
    return count * (manaPipSize(count, room, pip) + pip * .08f) - pip * .08f
}

/** TBL-246: one symbol's size when [count] of them, [pip] across at most, share [room]. */
internal fun manaPipSize(count: Int, room: Float, pip: Float): Float = minOf(pip, (room + pip * .08f) / count - pip * .08f)

/** TBL-246 (fixed 2026-12-04): how far above a name's baseline its mana cost symbols' centre sits, for a name [fontSize] tall (any
 * unit): the middle of its capital letters (the card font's cap height is about 0.711 em), so the symbols sit on the name's
 * line at every title size. */
fun manaPipCentreAboveBaseline(fontSize: Float): Float = .355f * fontSize

/** TBL-246: a table card's mana cost symbols' top in face units ([titleScale] its Title size, [tz] the face unit's scale, [each]
 * a symbol's size): their centre on the middle of the name's capitals, the name's baseline being where the card draws it. */
fun tableManaPipTop(titleScale: Float, tz: Float, each: Float): Float =
    tableTitleBaseline(titleScale, tz) - manaPipCentreAboveBaseline(7f * titleScale * tz) - each / 2

/** A table card's name's baseline below the card's top, in face units (its text 7 × [titleScale] × [tz] tall). */
fun tableTitleBaseline(titleScale: Float, tz: Float): Float = (1 + 7 * titleScale) * tz

/** TBL-246 (owner, 2026-11-30): the most of the name row its mana cost symbols, each the name text's height, take (choice: about
 * two thirds, so a cost of two symbols always shows at that height; a longer one shrinks to fit), the name clipped at them. */
const val MANA_TITLE_ROOM_SHARE = .67f

/**
 * Holding a choice's card inspects it (I-D48), as on the table: the large card shows while held. Only cards the viewer
 * may see ([ChoiceCardData.shown]) open; a covered one doesn't.
 */
class ChoiceInspector {
    var held by mutableStateOf<ChoiceCardData?>(null); private set
    /** TBL-127: the held card's Inspect scrolls with the holding finger. */
    val scroll = ScrollState(0)
    /** TBL-104: a drag to the left pins the held card's Inspect. */
    val swipe = InspectSwipe()
    /** The screen height in px the finger's movement is measured against ([holdPreviewScroll]). */
    var screenHeight = 0f

    init { swipe.onClose = { held = null } }

    fun hold(card: ChoiceCardData, holding: Boolean) {
        if (holding) {
            if (!card.shown || card.cardId == null) return
            held = card
            scroll.dispatchRawDelta(-scroll.value.toFloat())
            swipe.begin()
        } else if (held?.key == card.key && !swipe.released()) held = null
    }

    /** WEB-024 (prod report YFJWGG): the desktop's finger key held over [card] ([holding]) inspects it as the table's Alt
     * Inspect does (the pictures with their changes beside them, no close button) until it is let go. */
    fun keyHold(card: ChoiceCardData, holding: Boolean) {
        if (holding) {
            if (!card.shown || card.cardId == null) {
                AppLog.info("keys", "Finger key over ${card.key.take(40)}: not inspected (${if (card.shown) "no card" else "covered"})")
                return
            }
            held = card
            scroll.dispatchRawDelta(-scroll.value.toFloat())
            swipe.holdByKey()
        } else if (held?.key == card.key) close()
    }

    /** The holding finger is [dx], [dy] dp from where the hold began and moved [step] px up or down just now (positive
     * reveals lower content): the pinned swipe's, or else the scroll's (TBL-127). */
    fun moved(dx: Float, dy: Float, step: Float) {
        if (held == null) return
        if (!swipe.moved(dx, dy)) scroll.holdPreviewScroll(step, screenHeight)
    }

    /** Closes the Inspect, pinned or not. */
    fun close() {
        swipe.begin()
        held = null
    }
}

/**
 * Where an in-game panel's Inspect shows (TBL-104): the table screen's host draws it, outside the panel's own layout, so
 * opening it never moves anything in the panel (owner playtest 2026-11-06: holding a revealed card made the panel jump).
 */
@Stable
class InspectHost {
    var shown by mutableStateOf<HostedInspection?>(null); private set
    fun show(inspection: HostedInspection) { shown = inspection }
    fun hide(inspection: HostedInspection) { if (shown == inspection) shown = null }
}

/** One panel's Inspect for [InspectHost]. */
data class HostedInspection(val play: TableBoard, val viewer: String, val inspection: ManualInspection,
    val inspector: ChoiceInspector)

/** The table screen's [InspectHost]; null outside it (a panel then draws its Inspect itself). */
val LocalInspectHost = staticCompositionLocalOf<InspectHost?> { null }

/**
 * The players' names by account (STK-220: "you (Bob)") a panel's Inspect says, provided around the table screen
 * ([TableToolkitScreen]) and around a linked card's Inspect (TBL-241); null where nothing provides them (a fault).
 */
val LocalPlayerNames = staticCompositionLocalOf<Map<String, String>?> { null }

/** Draws what [host] shows, naming the players by [names] (STK-220, fault NWYSEB). */
@Composable
fun HostedInspectionView(host: InspectHost, names: Map<String, String>) {
    val shown = host.shown ?: return
    GameplayCardInspection(shown.play, shown.viewer, shown.inspection, shown.inspector::close, names,
        scroll = shown.inspector.scroll, swipe = shown.inspector.swipe)
}

@Composable
fun ChoiceInspection(inspector: ChoiceInspector, play: TableBoard, viewer: String) {
    val screenHeight = holdPreviewScreenHeight()
    SideEffect { inspector.screenHeight = screenHeight }
    val card = inspector.held
    val played = card?.cardId?.let { id -> play.board.cards.firstOrNull { it.id == id } }
    val inspection = if (card == null || played == null) null else remember(play.playId, played.id, card.key) {
        val faces = play.definitions.firstOrNull { it.digest == played.definition }?.definition?.faces.orEmpty()
        ManualInspection(play.gameId, play.playId, played.id, faces.map { it.faceId }, explicit = true, snapshot = played,
            stackEntryId = card.key.takeIf { card.ability != null })
    }
    val host = LocalInspectHost.current
    if (host != null) {
        // Drawn by the host: nothing of it is laid out here
        val hosted = inspection?.let { HostedInspection(play, viewer, it, inspector) }
        DisposableEffect(host, hosted) {
            if (hosted != null) host.show(hosted)
            onDispose { if (hosted != null) host.hide(hosted) }
        }
        return
    }
    if (inspection != null) GameplayCardInspection(play, viewer, inspection, inspector::close, playerNames(), scroll = inspector.scroll,
        swipe = inspector.swipe)
}

/** [LocalPlayerNames], or none with a fault (STK-220, fault NWYSEB: a panel's Inspect said "you (the other player)"). */
@Composable
private fun playerNames(): Map<String, String> = LocalPlayerNames.current
    ?: remember { org.asyncttwiz.protocol.Faults.report("ChoiceInspection", "inspect without player names"); emptyMap() }

/**
 * A choice's card's gestures (I-D48): tap, hold (Inspect while held), and drag (positions in the root's coordinates).
 * Hold wins after [CardPeekHoldMillis] without moving; moving past the touch slop first drags. While held, the finger's
 * movement goes to [moved] (TBL-127's scroll, the pinned swipe: [ChoiceInspector.moved]). [touched]: HIS-126, a finger is down on it
 * (true from the down, false once it lifts or the gesture ends), before it is known to be a hold. [keyHold]: WEB-024, on the
 * desktop layout the finger key held over it opens it this way until let go ([ChoiceInspector.keyHold], [fingerTarget]).
 */
fun Modifier.choiceCardGestures(key: Any, tap: () -> Unit, hold: (Boolean) -> Unit,
    drag: ((DragPhase, Offset) -> Unit)? = null,
    moved: ((dx: Float, dy: Float, step: Float) -> Unit)? = null, touched: ((Boolean) -> Unit)? = null,
    keyHold: ((Boolean) -> Unit)? = null): Modifier = composed {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentTap by rememberUpdatedState(tap)
    val currentHold by rememberUpdatedState(hold)
    val currentDrag by rememberUpdatedState(drag)
    val currentMoved by rememberUpdatedState(moved)
    val currentTouched by rememberUpdatedState(touched)
    val density = LocalDensity.current.density
    (if (keyHold != null) fingerTarget(key.toString(), keyHold) else this)
        .onGloballyPositioned { coordinates = it }.hoverLook(HoverLook.Outline()).pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown()
            currentTouched?.invoke(true)
            try {
            fun root(p: Offset) = coordinates?.takeIf { it.isAttached }?.localToRoot(p) ?: p
            // Hold unless released (a tap), dragged past the slop or cancelled before the hold time
            var outcome = Gesture.Hold
            withTimeoutOrNull(CardPeekHoldMillis) {
                while (outcome == Gesture.Hold) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                    when {
                        change == null || change.isConsumed -> outcome = Gesture.Cancel
                        !change.pressed -> { change.consume(); outcome = Gesture.Tap }
                        currentDrag != null && (change.position - down.position).getDistance() > viewConfiguration.touchSlop -> {
                            change.consume(); outcome = Gesture.Drag
                        }
                    }
                }
            }
            when (outcome) {
                Gesture.Cancel -> Unit
                Gesture.Tap -> currentTap()
                Gesture.Drag -> {
                    val dragging = currentDrag ?: return@awaitEachGesture
                    dragging(DragPhase.Start, root(down.position))
                    var last = down.position
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChange() != Offset.Zero) { last = change.position; dragging(DragPhase.Move, root(last)) }
                            change.consume()
                        }
                        dragging(DragPhase.End, root(last))
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        dragging(DragPhase.Cancel, root(last)); throw cancelled
                    }
                }
                Gesture.Hold -> {
                    currentHold(true)
                    var start: Offset? = null
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull { it.id == down.id }?.takeIf { it.pressed }?.let { change ->
                                val from = start ?: change.previousPosition.also { start = it }
                                val step = -change.positionChange().y
                                if (change.positionChange() != Offset.Zero) currentMoved?.invoke((change.position.x - from.x) / density,
                                    (change.position.y - from.y) / density, step)
                            }
                            event.changes.forEach { it.consume() }
                            if (event.changes.none { it.pressed }) break
                        }
                    } finally { currentHold(false) }
                }
            }
            } finally { currentTouched?.invoke(false) }
        }
    }.semantics { onClick { currentTap(); true } }
}

enum class DragPhase { Start, Move, End, Cancel }

private enum class Gesture { Hold, Tap, Drag, Cancel }

/** TBL-038's quadratic ease-out: a moving card starts at once and slows into place. */
private val EaseOutQuadratic = Easing { 1f - (1f - it) * (1f - it) }

/** One area of a choice between two places (I-D48): its [label], its [icon] (on "All to …"), and whether the order
 * of its cards matters ([ordered]: a number on each card, first = top). */
data class ChoiceArea(val label: String, val icon: ImageVector, val ordered: Boolean = false)

/**
 * The cards of a choice between two places (I-D48), by key: they start in the first area; [tap] moves a card at once to
 * the end of the other area (and back), [place] puts it at a position. With one area only (an order, STK-054) taps put the
 * cards in order from its start, one after another: [inOrder] is how many of them stand there now, those not yet tapped after them.
 */
@Stable
class TwoAreas(first: List<String>, second: List<String> = emptyList(), inOrder: Int = 0) {
    var first by mutableStateOf(first); private set
    var second by mutableStateOf(second); private set
    var inOrder by mutableStateOf(inOrder); private set

    fun inSecond(key: String) = key in second

    companion object {
        /** STK-176: kept in a panel's saved state, so hiding it with the eye keeps where the cards were put. */
        val Saver = androidx.compose.runtime.saveable.listSaver<TwoAreas, ArrayList<String>>(
            save = { listOf(ArrayList(it.first), ArrayList(it.second), ArrayList(it.first.take(it.inOrder))) },
            restore = { TwoAreas(it[0], it[1], it[2].size) })
    }

    /** A tap on [key]. [single]: there is one area, an order: the card takes the next place after those in order, or, in order already,
     * goes back among the rest. [one]: the second area takes one card (STK-231): it goes there instead of the one there. */
    fun tap(key: String, single: Boolean = false, one: Boolean = false) {
        when {
            single -> {
                val at = first.indexOf(key)
                if (at < 0) return
                val ordered = at < inOrder
                if (ordered) inOrder--
                first = (first - key).toMutableList().apply { add(inOrder, key) }
                if (!ordered) inOrder++
            }
            key in first -> {
                val back = if (one) second else emptyList()
                first = first - key + back; second = second - back.toSet() + key
            }
            key in second -> { second = second - key; first = first + key }
        }
    }

    /** Puts [key] into the second area ([toSecond]) or the first at [index] (among the others there); in an order, dropped among or
     * right after those in order it is in order too. */
    fun place(key: String, toSecond: Boolean, index: Int) {
        if (first.indexOf(key) in 0 until inOrder) inOrder--
        val a = first - key
        val b = second - key
        if (toSecond) { first = a; second = b.toMutableList().apply { add(index.coerceIn(0, size), key) } }
        else {
            second = b; first = a.toMutableList().apply { add(index.coerceIn(0, size), key) }
            if (index <= inOrder) inOrder++
        }
    }

    fun allTo(toSecond: Boolean) {
        if (toSecond) { second = second + first; first = emptyList() } else { first = first + second; second = emptyList() }
    }

    /** STK-055: what a new board offers is [keys]: a card no longer among them is gone, a new one waits at the end of the first area. */
    fun fit(keys: List<String>) {
        val waiting = first.filter { it in keys } + keys.filter { it !in first && it !in second }
        val put = second.filter { it in keys }
        if (waiting != first) first = waiting
        if (put != second) second = put
    }
}

/**
 * A choice between two places (I-D48; [second] null: one place, putting cards in order): two labelled areas of cards
 * drawn like battlefield cards. A tap moves a card to the end of the other area, a drag places it where it is dropped
 * (in either area), holding inspects it; "All to …" (icon, tooltip on hold) moves every card. [one]: the second area takes
 * one card, a tap on another swaps them (STK-231). Reused for every choice of this shape: scry, surveil, piles, discarding,
 * a mulligan's bottom.
 */
@Composable
fun TwoAreaChoice(state: TwoAreas, cards: Map<String, ChoiceCardData>, first: ChoiceArea, second: ChoiceArea?,
    inspector: ChoiceInspector, modifier: Modifier = Modifier, one: Boolean = false) =
    AreasChoice(listOfNotNull(first, second), { if (it == 0) state.first else state.second }, cards, inspector, modifier,
        tap = { state.tap(it, single = second == null, one = one) }, place = { key, area, index -> state.place(key, area == 1, index) },
        allTo = { state.allTo(it == 1) }, note = { if (second == null) ", ${state.inOrder} in order" else "" })

/**
 * [TwoAreaChoice]'s screen for any number of [areas] (STK-296: three piles), [cardsIn] each its cards' keys: [tap] and [place] move a card,
 * [allTo] every card into one area. [note]: what the log adds after a tap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AreasChoice(areas: List<ChoiceArea>, cardsIn: (Int) -> List<String>, cards: Map<String, ChoiceCardData>, inspector: ChoiceInspector,
    modifier: Modifier = Modifier, tap: (String) -> Unit, place: (key: String, area: Int, index: Int) -> Unit, allTo: (Int) -> Unit, note: () -> String = { "" }) {
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    val areaBounds = remember { mutableStateMapOf<Int, Rect>() }
    fun placesSaid() = areas.indices.joinToString(" | ") { a -> "${cardsIn(a).map { cards[it]?.name }}" }
    val labels = areas.joinToString(" / ") { it.label }
    var dragged by remember { mutableStateOf<String?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val (width, height) = choiceCardSize()
    // WEB-082 (prod report YFJWGG): on the desktop table the overlay widens for all its cards in a row
    WishPanelCards(cards.size, width, 6.dp)
    val half = with(LocalDensity.current) { height.toPx() / 2 }
    // STK-044 (owner playtest 2026-11-06): a card that moves (a tap, a drop, "All to …") slides from where it was to its
    // new place and the others slide to close the gap, at the card move speed (TBL-038)
    val density = LocalDensity.current.density
    val multiplier by rememberCardMovePreferences(LocalChoiceFrame.current.viewer).multiplierState()
    val scope = rememberCoroutineScope()
    val slides = remember { mutableStateMapOf<String, Animatable<Offset, AnimationVector2D>>() }
    val placed = remember { HashMap<String, Offset>() }
    var box by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun placedAt(key: String, at: Offset) {
        val before = placed.put(key, at) ?: return
        if (before == at) return
        val slide = slides.getOrPut(key) { Animatable(Offset.Zero, Offset.VectorConverter) }
        val from = before + slide.value - at
        val millis = cardMoveDurationMillis(from.getDistance() / density, DEFAULT_CARD_MOVE_SPEED * multiplier)
        scope.launch { slide.snapTo(from); slide.animateTo(Offset.Zero, tween(millis, easing = EaseOutQuadratic)) }
    }
    fun drop(key: String, at: Offset) {
        // The dropped card slides from under the finger
        placed[key] = at - origin - Offset(width.value * density / 2, height.value * density / 2)
        slides[key]?.let { scope.launch { it.snapTo(Offset.Zero) } }
        // The area it is dropped in, else the nearest
        val to = areas.indices.lastOrNull { areaBounds[it]?.contains(at) == true }
            ?: areas.indices.minBy { a -> areaBounds[a]?.let { abs(it.center.y - at.y) } ?: Float.MAX_VALUE }
        val others = cardsIn(to) - key
        val index = others.count { other ->
            val b = bounds[other] ?: return@count false
            b.center.y < at.y - half || abs(b.center.y - at.y) <= half && b.center.x < at.x
        }
        place(key, to, index)
        AppLog.info("decision", "Card dropped in $labels: ${cards[key]?.name} ($key); now ${placesSaid()}")
    }
    Box(modifier.onGloballyPositioned { origin = it.boundsInRoot().topLeft; box = it }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((at, area) in areas.withIndex()) {
                val keys = cardsIn(at)
                Column(Modifier.fillMaxWidth().border(1.dp, AutomatumViolet.copy(alpha = .35f), RoundedCornerShape(6.dp))
                    .background(AutomatumViolet.copy(alpha = .05f), RoundedCornerShape(6.dp))
                    .onGloballyPositioned { areaBounds[at] = it.boundsInRoot() }
                    .padding(6.dp).semantics { contentDescription = "${area.label} area" }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(area.icon, null, Modifier.size(16.dp), tint = AutomatumViolet)
                        Text("${area.label} · ${keys.size}", Modifier.weight(1f).padding(start = 4.dp), fontSize = 12.sp,
                            fontWeight = FontWeight.Bold, color = AutomatumViolet)
                        if (areas.size > 1) TipIconButton(area.icon, "All to ${area.label}", enabled = areas.indices.any { it != at && cardsIn(it).isNotEmpty() },
                            modifier = Modifier.size(32.dp)) { allTo(at) }
                    }
                    FlowRow(Modifier.fillMaxWidth().heightIn(min = height + 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        keys.forEachIndexed { index, key ->
                            val card = cards[key] ?: return@forEachIndexed
                            key(key) {
                            ChoiceCardFace(card, Modifier
                                .onGloballyPositioned { c ->
                                    bounds[key] = c.boundsInRoot()
                                    box?.takeIf { it.isAttached && c.isAttached }?.let { placedAt(key, it.localPositionOf(c, Offset.Zero)) }
                                }
                                .graphicsLayer { slides[key]?.value?.let { translationX = it.x; translationY = it.y } }
                                .zIndex(if (slides[key]?.isRunning == true) 1f else 0f)
                                .alpha(if (dragged == key) .3f else 1f)
                                .choiceCardGestures(key, tap = {
                                        tap(key)
                                        AppLog.info("decision", "Card tapped in $labels: ${card.name} ($key); now ${placesSaid()}${note()}")
                                    },
                                    hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved, drag = { phase, point ->
                                        when (phase) {
                                            DragPhase.Start -> { dragged = key; pointer = point }
                                            DragPhase.Move -> pointer = point
                                            DragPhase.End -> { drop(key, point); dragged = null }
                                            DragPhase.Cancel -> dragged = null
                                        }
                                    }),
                                badge = if (area.ordered && keys.size > 1) "${index + 1}" else null)
                        } }
                        if (keys.isEmpty()) Text(when (areas.size) { 1 -> ""; 2 -> "${PointerWords.tap(desktopLayout())} a card to move it here"; else -> "Drag a card here" }, Modifier.align(Alignment.CenterVertically),
                            fontSize = 11.sp, color = Color(0xff4b5a5f))
                    }
                }
            }
        }
        // The dragged card follows the finger above both areas
        dragged?.let { cards[it] }?.let { card ->
            val density = LocalDensity.current
            val offset = pointer - origin
            ChoiceCardFace(card, Modifier.zIndex(2f).offset {
                with(density) { IntOffset((offset.x - width.toPx() / 2).roundToInt(), (offset.y - height.toPx() / 2).roundToInt()) }
            }.alpha(.9f))
        }
    }
}

/** An icon-only button (I-D48): holding it shows what it does in a tooltip. */
@Composable
fun TipIconButton(icon: ImageVector, tip: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    tint: Color = AutomatumViolet, onClick: () -> Unit) {
    var tooltip by remember { mutableStateOf(false) }
    val click by rememberUpdatedState(onClick)
    Box(modifier.sizeIn(minWidth = 36.dp, minHeight = 36.dp).semantics {
        contentDescription = tip; role = Role.Button
        if (!enabled) disabled()
        onClick(tip) { if (enabled) { click(); true } else false }
    }.hoverLook(HoverLook.Tint(tint, CircleShape), enabled).pointerInput(enabled) {
        detectTapGestures(onPress = { tryAwaitRelease(); tooltip = false }, onTap = { if (enabled) click() },
            onLongPress = { tooltip = true })
    }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint.copy(alpha = if (enabled) 1f else .38f))
        if (tooltip) HoldTooltip(tip)
    }
}

/** A light button with an icon and its text (I-D48), for slim bars and secondary actions. */
@Composable
fun BarButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick, modifier, enabled = enabled, contentPadding = PaddingValues(horizontal = 8.dp)) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, maxLines = 1)
    }
}

/** A choice's button with an icon and its text (I-D48); [primary]: filled violet; [whole]: on as many lines as the text needs (STK-182), else cut
 * to one. */
@Composable
fun ChoiceButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, enabled: Boolean = true,
    primary: Boolean = false, whole: Boolean = false, onClick: () -> Unit) {
    val content: @Composable RowScope.() -> Unit = {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        // TBL-159 (problem report 9HBW6Y): an option holding a cost ("Pay {3}{B}") shows it in mana symbols
        CardText(text, maxLines = if (whole) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
    }
    // Room above and below more than one line; the button's least height holds one with it
    val padding = if (whole) PaddingValues(start = 12.dp, top = 6.dp, end = 16.dp, bottom = 6.dp) else PaddingValues(start = 12.dp, end = 16.dp)
    if (primary) Button(onClick, modifier, enabled = enabled, contentPadding = padding,
        colors = ButtonDefaults.buttonColors(containerColor = AutomatumViolet), content = content)
    else OutlinedButton(onClick, modifier, enabled = enabled, contentPadding = padding,
        border = BorderStroke(1.dp, if (enabled) AutomatumViolet.copy(alpha = .6f) else Color(0x1f000000)), content = content)
}

/** The players of the game shown, by account id, for their avatars in Automatum's panels (a player choice). */
val LocalPlayerAccounts = staticCompositionLocalOf<Map<String, org.asyncttwiz.protocol.AccountIdentity>> { emptyMap() }

/** A player to choose: their round avatar (their initial on their colour without one) and their [name]. */
@Composable
fun PlayerChoiceButton(accountId: String, name: String, onClick: () -> Unit) {
    val account = LocalPlayerAccounts.current[accountId] ?: org.asyncttwiz.protocol.AccountIdentity(accountId, name)
    OutlinedButton(onClick, Modifier.heightIn(min = 44.dp),
        contentPadding = PaddingValues(start = 6.dp, end = 16.dp),
        border = BorderStroke(1.dp, AutomatumViolet.copy(alpha = .6f))) {
        Avatar(account.copy(username = name), size = 30.dp)
        Spacer(Modifier.width(8.dp))
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
