package org.asyncttwiz.android

import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.appui.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.automatum.CastFlow
import org.asyncttwiz.automatum.ManaPicks
import org.asyncttwiz.automatum.ManaWays
import org.asyncttwiz.protocol.*

/**
 * The cast panel (integration spec I-D6, §3 I2, I-D47): shown only while a cast has a real choice (modes, X, optional or
 * alternative costs, targets; with Autotap off also the mana). It spans the table's width docked exactly above the
 * viewer's hand (in landscape at most [LANDSCAPE_WIDTH] from its left edge, as every Automatum panel, STK-135), with the card small at its right as in every Automatum panel (STK-044; hold: Inspect) and its
 * sections in the rules order (CR 601.2b–h). Targets are chosen on the table: the panel shrinks to a slim bar while legal
 * targets glow. The eye (I-D10) stays where it is: the rest of the panel fades away around it and comes back. Back and
 * Undo drop the whole cast (STK-025); there is no Cancel.
 */
@Composable
fun CastPanelHost(toolkit: TableToolkitController, play: TableBoard, scene: TableScene?, names: Map<String, String>) {
    val cast = toolkit.cast
    // Targets are chosen: a pile opened to pick them from closes again once they are (i12review #14)
    LaunchedEffect(cast.targeting || toolkit.flows.targeting) { if (!cast.targeting && !toolkit.flows.targeting) toolkit.targetingEnded() }
    val flow = cast.flow ?: return
    // The board the player acts on (never one reviewed in the timeline, i12review #10) may have moved on
    LaunchedEffect(IdentityKey(play.board)) { cast.follow() }
    BackHandler { cast.cancel() }
    val stack = scene?.stackRegion ?: scene?.items?.firstOrNull { it.zone == PlayZone.STACK && it.kind == TableItemKind.PILE }?.bounds
    // The slim bar sits over the own hand row (hand cards are never targets), so the battlefield stays free to tap
    // STK-044 (owner 2026-11-26): in landscape the hand's part in the bottom bar, the panel standing on the bar
    val handRow = handRow(scene, toolkit.viewer)
    // STK-044: the card cast (an ability as its token) at the right of the panel and of its target bar
    val source = castSource(play, toolkit.viewer, flow, cast.abilityText)
    if (cast.targeting) {
        // The target bar stays while a target is picked from the Stack's list (STK-048)
        AboveHand(handRow) { TargetBar(cast, flow, play, source, toolkit.viewer, names) }
        return
    }
    // I-D48: the choices' cards know who looks at them (outlines, Inspect)
    // WEB-019: on the desktop table paying with permanents needs the board (a strip); ways, extras, X and modes don't (an overlay)
    // STK-135, STK-044 (owner, 2026-11-27): placed as every other Automatum panel, in landscape at most 420 dp from the left edge
    // WEB-144 (owner, 2026-12-24, 2026-12-27): what can pay the payment it shows stays bright and clickable under the overlay; what lies out of view glows
    AboveHand(handRow, if (flow.pending is Decision.ManaPayment) PromptPlace.Board else PromptPlace.Choice, lit = cast::payableSources,
        picks = { toolkit.choicePicks(play) }) {
        CompositionLocalProvider(LocalChoiceFrame provides ChoiceFrame(toolkit.viewer)) {
            CastPanel(cast, flow, play, names, source)
        }
    }
}

/** The source of a cast (STK-044): the card cast, or for an activation ([abilityText] its text) the ability as its
 * Stack token would show it (STK-046), the source's art with the marker. */
fun castSource(play: TableBoard, viewer: String, flow: CastShown, abilityText: String?): ChoiceCardData {
    val card = choiceCard(play, viewer, "source/${flow.cardId}", flow.cardId, shown = true, fallback = CastController.cardName(play, flow.cardId))
    return if (abilityText == null) card else card.copy(ability = StackAbilityShown(triggered = false, source = card.name, text = abilityText))
}

/**
 * What the panel sections need of an open flow, private (a cast, [CastController]) or shared (resolution and triggers,
 * [SharedFlowController]): the engine's state for names, answering, the engine's listed answers, the mana picked for a
 * payment, and whether the viewer may be shown an object (I-D27: hidden cards stay hidden, also to a player choosing
 * for the other one).
 */
interface FlowQuestions {
    /** The open flow's state; null (reported) when none is open, as for a panel drawn after its flow closed. */
    val engine: GameState?
    fun atwCard(id: ObjectId): String?
    fun answer(answer: Answer): Boolean
    /** Answers with [answer] and, in the same step, the orders the engine asks next of the same cards ([then], I-D48: a
     * two-area choice's order); where that isn't possible, only [answer] (the orders are then asked as usual). */
    fun answerWith(answer: Answer, then: List<Answer.Objects>): Boolean = answer(answer)
    fun listedAnswers(): List<Answer>
    /** CR 616.1 (STK-030): answers which replacement applies first with the player's preference list [preference] (all of
     * [decision]'s options, the first applying first; [org.asyncttwiz.automatum.ReplacementPreference]); where later
     * questions can't be answered with it in the same step, only the first. */
    fun answerReplacements(decision: Decision.ChooseReplacement, preference: List<arcanum.engine.decision.ReplacementOption>): Boolean =
        answer(Answer.Replacement(preference.first().index))
    /** STK-049: the payment a "you may pay {mana}" question [decision] goes on to, asked in one panel with "Don't pay"; null
     * when it has none (or isn't such a question). */
    fun paymentAfter(decision: Decision): Decision.ManaPayment? = null
    /** Castability §3: what may be picked in the open choice of cards in a panel with [chosen] picked, given to [done] (null: anything
     * the decision offers), worked out off the main thread. */
    fun selectionOf(chosen: List<ObjectId>, done: (arcanum.engine.Selection?) -> Unit) = done(null)
    /** Pays the open payment (or says yes to the open "you may pay" and pays its [paymentAfter]) with [mana]. */
    fun payMana(): Boolean = answer(Answer.ManaPayment(mana))
    val mana: List<ManaUse>
    val paid: Boolean
    fun toggleMana(group: List<ManaUse>)
    fun shown(id: ObjectId): Boolean = true
    /** The most a number asked ([Decision.Announce], [Decision.ChooseNumber]) may be: the decision's own most, or (an X
     * of a cast, STK-023) the most the cast can still be paid with, below its least when even that can't be paid; null
     * when there is no most. */
    fun most(decision: Decision): Int? = when (decision) {
        is Decision.Announce -> decision.max
        is Decision.ChooseNumber -> decision.max
        else -> null
    }
    /** STK-024 (owner 2026-11-14): [value] is being set for the number [decision] asks (a cast's X): the table outlines what
     * would pay with it. Nothing is answered. */
    fun preview(decision: Decision, value: Int) {}
    /** STK-052, STK-138: why [value] of the number [decision] asks can't be answered, as the panel says it, or null: a value of a
     * cast's X known not to be payable (a gap a reduction leaves), to leave nothing to target ("target permanent with mana value
     * X") or to be forbidden by a rule, where another may do. So an earlier choice is never a dead end. */
    fun refused(decision: Decision, value: Int): String? = null
    /** STK-055: the id what the player enters for [decision] in its panel is kept under: its own, or for a cast worked out again on a new
     * board the one it had when first asked, so the same question asked again there keeps what was entered. */
    fun asked(decision: Decision): arcanum.engine.decision.DecisionId = decision.id
}

/**
 * STK-023 (owner playtest 2026-11-05 evening): in the cast panel a choice built up in place (X, several modes, a
 * division) has no OK of its own: the panel's Cast answers it and goes on ([ChoiceOk]). [answer] answers the open
 * decision [decision], null while the choice isn't complete.
 */
class CastOk(
    /** The panel's main button ("Cast", "Activate", "Play"), named in the choices' hints instead of OK. */
    val label: String = "Cast",
) {
    var decision by mutableStateOf<arcanum.engine.decision.DecisionId?>(null); private set
    var answer by mutableStateOf<(() -> Unit)?>(null); private set
    /** Why the choice isn't complete, in its own words ("At most 3.", STK-139); null: [CHOICE_INCOMPLETE]. */
    var refusal by mutableStateOf<String?>(null); private set
    fun set(decision: arcanum.engine.decision.DecisionId, answer: (() -> Unit)?, refusal: String? = null) {
        this.decision = decision; this.answer = answer; this.refusal = refusal
    }
    fun clear(decision: arcanum.engine.decision.DecisionId) { if (this.decision == decision) { this.decision = null; answer = null; refusal = null } }
}

/** TRN-063: why a choice's OK on the main button is greyed. */
const val CHOICE_INCOMPLETE = "Finish the choice first."

/** The cast panel the composed choice sits in ([CastOk]), null elsewhere. */
val LocalCastOk = compositionLocalOf<CastOk?> { null }

/**
 * A choice's OK: on the table the main button (TRN-063, owner playtest 2026-11-09: [MainButtonAction], greyed with why while not
 * [enabled]), elsewhere its own button, answering with [answer]; in the cast panel ([LocalCastOk]) no button: the panel's Cast
 * answers it (STK-023). [label]: what it says ("OK", "Keep"). [refusal]: why it isn't [enabled], null for [CHOICE_INCOMPLETE].
 */
@Composable
fun ChoiceOk(decision: Decision, enabled: Boolean, label: String = "OK", refusal: String? = null, answer: () -> Unit) {
    val ok = LocalCastOk.current
    if (ok == null) {
        val main = MainButtonAction(MainAction(label, Icons.Outlined.Check, refusal = (refusal ?: CHOICE_INCOMPLETE).takeIf { !enabled },
            tooltip = "$label: answer ${choiceWhat(decision).replaceFirstChar { it.lowercase() }}") {
            AppLog.info("decision", "$label on the main button for ${decision.id.value} (${decision.kind})")
            answer()
        })
        if (!main) ChoiceButton(label, Icons.Outlined.Check, enabled = enabled, primary = true, onClick = answer)
        return
    }
    SideEffect { ok.set(decision.id, answer.takeIf { enabled }, refusal) }
    DisposableEffect(ok, decision.id) { onDispose { ok.clear(decision.id) } }
}

/** Left of the Stack (or of the table's right edge), centred on it vertically (or on [middle], dp), inside the table.
 * [dock] (the viewer's hand row, finalreview-combat #2): in portrait the content docks just above it instead, across
 * the table's middle, clear of the combat area's panel and its preview. */
@Composable
fun CastPanelPlacement(stack: TableBounds?, middle: Float?, dock: TableBounds? = null, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val margin = 8.dp.roundToPx()
        val docked = dock != null && constraints.maxHeight > constraints.maxWidth
        val width = minOf((if (docked) 420 else 300).dp.roundToPx(), constraints.maxWidth - 2 * margin).coerceAtLeast(0)
        val placeable = measurables.firstOrNull()?.measure(Constraints(maxWidth = width,
            maxHeight = (constraints.maxHeight * .78f).toInt().coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable ?: return@layout
            if (docked && dock != null) {
                val above = dock.y.dp.roundToPx() - margin
                placeable.place(((constraints.maxWidth - placeable.width) / 2).coerceAtLeast(margin),
                    (above - placeable.height).coerceIn(margin, (constraints.maxHeight - placeable.height - margin).coerceAtLeast(margin)))
                return@layout
            }
            val stackX = stack?.x?.dp?.roundToPx() ?: constraints.maxWidth
            val centerY = (middle ?: stack?.center?.y)?.dp?.roundToPx() ?: (constraints.maxHeight / 2)
            val x = (stackX - placeable.width - margin).coerceIn(margin, (constraints.maxWidth - placeable.width - margin).coerceAtLeast(margin))
            val y = (centerY - placeable.height / 2).coerceIn(margin, (constraints.maxHeight - placeable.height - margin).coerceAtLeast(margin))
            placeable.place(x, y)
        }
    }
}

@Composable
private fun TargetBar(cast: CastController, flow: CastShown, play: TableBoard, source: ChoiceCardData, viewer: String, names: Map<String, String>) {
    val pick = cast.pick ?: return
    // (owner 2026-11-11, which pick is which): the whole text, the phrase picked now shining and earlier picks named in it
    val pieces = cast.pickText(play)?.let { StackTargetText.pickPieces(play, it, flow::ref, viewer, names) }
    CompositionLocalProvider(LocalChoiceFrame provides ChoiceFrame(viewer)) {
        // STK-142, STK-181: the whole text of the spell or ability
        TablePickBar(pick, cast.abilityText ?: spellText(rulesTextOf(play, flow.cardId)), pieces, cast.picked.size,
            cast.pickDone, cast::confirmTargets, source, play, "cast")
    }
}

/**
 * STK-047, STK-044, WEB-019: the slim bar of a pick on the table, one for every such pick: a cast's or activation's targets and
 * costs ([TargetBar]) and a shared flow's (a trigger's targets, a choice of permanents while resolving), on the phone above the
 * hand and on the desktop table as its strip ([AboveHand]): the title over the sentence it asks about ([line], or as picks name
 * it, [pieces], the phrase picked now shining), how many are [picked], Done or None on the main button ([confirm], greyed until
 * [done]), and the [source] at its right, named in words under the title (STK-178, E12; [copy]: as the copy the pick is for).
 * Its words are logged under [log].
 */
@Composable
fun TablePickBar(pick: TablePick, line: String?, pieces: List<PickPiece>?, picked: Int, done: Boolean, confirm: () -> Unit,
    source: ChoiceCardData?, play: TableBoard, log: String, copy: Boolean = false) {
    val decision = pick.decision
    val inspector = remember(decision.id) { ChoiceInspector() }
    val now = pieces?.firstOrNull { it.now }?.text
    // STK-047 (owner rule, 2026-12-04): the title in the card's own words for the phrase picked now; STK-260: a question naming another
    // player whole ("… they (Bob) control.")
    val names = LocalPlayerNames.current.orEmpty()
    val named = (decision as? Decision.ChooseObjects)?.takeIf { it.they.isNotEmpty() }?.let { questionText(it, names) }
    val title = named ?: pick.title(now)
    // STK-230 (problem report PKSNR3: the other player's modal spell asked with nothing highlighted): with no phrase picked now,
    // the clause the question asks shines in the whole text (a chosen mode's line)
    val asked = if (pieces.isNullOrEmpty()) line?.let { AskedPart.clauses(it, askedWords(decision)) } else null
    // STK-047 (owner, prod 0.2.0: a spell's phrase wasn't highlighted): what the bar shows, so a report of it explains itself
    LaunchedEffect(decision.id, picked, now, pieces.isNullOrEmpty()) {
        AppLog.info(log, "Pick bar \"${title}\" for ${decision.id.value}: ${if (pieces.isNullOrEmpty()) "plain sentence (${line?.take(80)}), " +
            askedLog(line, askedWords(decision), asked) else "phrase now ${now?.let { "\"$it\"" } ?: "none"}, ${pieces.size} pieces"}, $picked picked")
    }
    // TRN-063 (owner playtest 2026-11-09): Done (None) is the main button; STK-176, STK-145 (independent review, 2026-12-24): beside the
    // bar, so it stays there while the eye hides the bar to pick on the board
    val none = picked == 0
    val goOn = if (pick.max == 1 && pick.min != 0) null else MainAction(if (none) "None" else "Done",
        if (none) Icons.Outlined.Block else Icons.Outlined.Check, refusal = PICK_INCOMPLETE.takeIf { !done }, tooltip = title) {
        AppLog.info(log, "${if (none) "None" else "Done"} on the main button: $picked picked for ${title} (${decision.id.value})")
        confirm()
    }
    val onMain = goOn != null && MainButtonAction(goOn)
    // UI review #4, #9: docked above the hand like every Automatum panel, never over it; STK-044: the title says only the
    // choice, the card it is for sits at the right. D1: a cost of battlefield permanents (a sacrifice) is picked the same way
    AutomatumDockBar(pick.description, eye = true, of = decision) {
        // STK-047 (owner playtest 2026-11-06): the sentence the targets are for, under the title
        TargetBarTitle(title, line, pickCount(pick, picked), pieces, ChoiceSourceWords.of(source, copy)?.name, asked, whole = named != null)
        if (goOn != null && !onMain) BarButton(goOn.label, goOn.icon, enabled = done, onClick = confirm)
        if (source != null) ChoiceSource(source, inspector, Modifier.padding(start = 4.dp, end = 6.dp, top = 2.dp, bottom = 2.dp))
        ChoiceInspection(inspector, play, LocalChoiceFrame.current.viewer)
    }
}

/** TRN-063: why Done on the main button is greyed while targets or permanents are picked. */
const val PICK_INCOMPLETE = "Pick on the table first: what is picked can't be finished yet."

/** STK-047 (owner playtest 2026-11-09): how many are picked of how many the bar asks ("1 of 2", "2 picked", "1 of up to 3"); null for a
 * single pick that a tap answers. */
fun pickCount(pick: TablePick, picked: Int): String? = when {
    pick.max == 1 && pick.min <= 1 -> null
    pick.max == null -> if (pick.min > 0) "$picked picked, at least ${pick.min}" else "$picked picked"
    pick.min == pick.max -> "$picked of ${pick.max}"
    else -> "$picked of up to ${pick.max}"
}

/** I-D48: a button's icon beside its words. */
@Composable
fun IconText(icon: ImageVector, text: String) {
    Icon(icon, null, Modifier.size(18.dp))
    Spacer(Modifier.width(4.dp))
    Text(text)
}

/**
 * The panel docked above the hand (I-D47): its title saying what is done with which card ([castTitle]; an ability's text
 * under it) with the card at the right as in every Automatum panel ([source], STK-044), the sections, then a bottom row
 * with the eye at its left and Cancel and Cast at its right. The eye never moves: hiding fades the panel (its
 * background, sections and buttons) away around it, leaving only the eye.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CastPanel(cast: CastController, flow: CastShown, play: TableBoard, names: Map<String, String>, source: ChoiceCardData) {
    val inspector = remember { ChoiceInspector() }
    // STK-136, STK-181 (owner 2026-11-25: every choice shows its ability's whole text): an ability's text; for a spell its
    // whole text while a choice is open (an X, a division, a colour, a "you may"), never for its modes (they are the chips)
    // or the payment
    val text = cast.abilityText ?: flow.pending?.takeIf { it !is Decision.Modes && it !is Decision.ManaPayment }
        ?.let { spellText(rulesTextOf(play, flow.cardId)) }
    LaunchedEffect(flow.cardId, flow.pending?.id) {
        AppLog.info("cast", "Cast panel of ${flow.cardId} (${flow.pending?.kind ?: "nothing open"}): text ${text?.let { "\"${it.take(160)}\"" } ?: "none"}")
    }
    // STK-023: a choice built up in place is answered by Cast (no OK of its own)
    val ok = remember(flow.activation, flow.begin is Input.PlayLand) { CastOk(actionLabel(flow)) }
    // STK-262: stepping aside too while a card a tap in it asked for blinks on the battlefield, as its eye hides it, its content kept
    val hidden = cast.hidden || LocalBoardLocate.current?.peeking == true
    TellPanelHidden(hidden)
    val shown by animateFloatAsState(if (hidden) 0f else 1f, tween(180), label = "Cast panel")
    val aside = asideShown("Cast panel aside")
    // WEB-019: hidden, a centred overlay's dimming goes with it
    val dim = LocalPromptDim.current
    if (dim != null) SideEffect { dim.shown = shown }
    // STK-023, STK-052 (owner playtest 2026-11-05 evening): no Cancel (Undo and Back drop the cast); Cast also answers a choice built
    // up in place (X) and goes on. TRN-063 (owner playtest 2026-11-09): it is the main button, the panel has no button of its own
    val answering = ok.answer.takeIf { ok.decision != null && ok.decision == flow.pending?.id }
    // STK-139: a number already chosen above, its input open again: what is written there is what is cast
    val texts = rememberNumberTexts("chosen in the cast of ${flow.cardId}")
    val numbers = flow.steps.mapIndexedNotNull { index, (decision, answer) -> answeredNumber(cast, index, decision, answer) }
    val written = numbers.mapNotNull { n -> texts.number(n.key, n.value, n.min, n.max).takeIf { it != n.value }?.let { n to it } }
    // STK-024 (owner 2026-11-07): greyed while the chosen mana doesn't pay (the payment line says why)
    val refusal = when {
        cast.busy -> CAST_WORKING
        else -> numbers.firstNotNullOfOrNull { texts.problem(it.key, it.min, it.max) } ?: when {
            !cast.paid -> CAST_UNPAID
            answering != null || flow.complete || flow.pending is Decision.ManaPayment || (cast.choosing && cast.pick != null) -> null
            else -> ok.refusal?.takeIf { ok.decision == flow.pending?.id } ?: CHOICE_INCOMPLETE
        }
    }
    val label = actionLabel(flow)
    // A land is played, never cast: its panel says so throughout
    val panel = panelName(flow)
    val go = {
        AppLog.info("cast", "$label pressed in the cast panel of ${flow.cardId}: ${when {
            written.isNotEmpty() -> "takes ${written.joinToString { (n, to) -> "${n.key} written $to (was ${n.value})" }} first"
            answering != null -> "answers ${flow.pending?.kind}"
            else -> "casts"
        }}")
        when {
            written.isNotEmpty() -> {
                written.forEach { (n, _) -> texts[n.key] = null }
                cast.castWith(written.map { (n, to) -> n.index to Answer.Number(to) })
            }
            else -> cast.press(answering)
        }
        Unit
    }
    val onMain = MainButtonAction(MainAction(label, if (flow.activation) Icons.Outlined.Bolt else Icons.Outlined.AutoAwesome, refusal,
        "$label ${source.name}", run = go))
    Column(Modifier.fillMaxWidth()
        .then(if (hidden) Modifier else Modifier.pointerInput(Unit) {}.semantics { contentDescription = panel.replaceFirstChar { it.uppercase() } })
        .drawBehind {
            drawRect(Color.White.copy(alpha = shown))
            drawLine(AutomatumViolet.copy(alpha = shown), Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx())
        }) {
        // STK-176: hidden with the eye, what was chosen in it so far stays (an X, a division, modes)
        EyeHiddenContent(cast.hidden, "cast panel") {
            Box(Modifier.steppedAside(aside)) {
                // STK-222, STK-223: at most the shared panel size high, with its drag handle
                ResizablePanelContent(360.dp, "cast panel", Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp),
                    arrangement = Arrangement.spacedBy(6.dp)) {
                    // A long name wraps onto a second line, then is cut with …
                    ChoiceHead(castTitle(flow, source.name), source, inspector, titleLines = 2) {
                        // STK-023 (owner playtest 2026-11-06), STK-181: the text above
                        text?.let {
                            CardText(it, Modifier.semantics { contentDescription = "Question: $it" }, color = Color(0xff4b5a5f),
                                style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp))
                        }
                    }
                    ChoiceInspection(inspector, play, LocalChoiceFrame.current.viewer)
                    // ZON-080, ZON-082 (owner 2026-11-07): a hand card's ways and extras, as chips (its way filled violet)
                    cast.hand?.let { hand ->
                        // WEB-032: 1–9 choose a way, unless an open choice below has options of its own
                        if (hand.ways.size > 1) NumberedOptions(hand.ways.indices.map { index -> { cast.handWay(index) } })
                        if (hand.ways.size > 1) Section(if (hand.ways.all { it.input is Input.PlayLand }) "Play as" else "Cast as") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                hand.ways.forEachIndexed { index, chip -> WayChip(chip, index == hand.way, { cast.handWay(index) }, {}) }
                            }
                        }
                        if (hand.extras.isNotEmpty()) Section("Extras") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                hand.extras.forEachIndexed { index, chip ->
                                    ExtraChip(chip, hand.times.getOrElse(index) { 0 }, { cast.handExtra(index) }, { cast.handLess(index) }, {})
                                }
                            }
                        }
                    }
                    if (cast.hand == null && cast.ways.size > 1) NumberedOptions(cast.ways.map { way -> { if (way != flow.begin) cast.way(way) } })
                    if (cast.hand == null && cast.ways.size > 1) Section(if (cast.ways.all { it is Input.PlayLand }) "Play as" else "Cast as") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (way in cast.ways) FilterChip(way == flow.begin, { if (way != flow.begin) cast.way(way) },
                                label = { CardText(wayLabel(play, flow, way), style = TextStyle(fontSize = 12.sp)) })
                        }
                    }
                    flow.steps.forEachIndexed { index, (decision, answer) -> AnsweredSection(cast, play, names, index, decision, answer, texts) }
                    when (val open = flow.pending) {
                        null -> Text(readyText(flow), fontSize = 12.sp)
                        // STK-024 (owner 2026-11-07): the payment is the line below
                        is Decision.ManaPayment -> Unit
                        // A hand card's panel still choosing its way: Cast goes on to the targets (D1: or the permanents a cost picks)
                        else -> cast.pick?.let { CardText("Then ${it.prompt(cast.pickText(play)?.now)} on the table.", style = TextStyle(fontSize = 12.sp)) }
                            ?: CompositionLocalProvider(LocalCastOk provides ok,
                                // F1: an ability's text shows above its choice
                                LocalChoiceFrame provides LocalChoiceFrame.current.copy(shownText = text)) { OpenSection(cast, cast, play, names, open) }
                    }
                    // STK-211 (owner 2026-11-19): the cards a mana ability's cost uses, chosen by the payer
                    cast.costPick?.let { pick -> CostPickSection(cast, play, names, pick) }
                    PaymentLine(cast, play)
                    // UI review round 2 #4 (I-D46 b): why the last step was refused, inside the panel rather than over the table
                    cast.notice?.let { CardText(it, color = Color(0xffb3261e), style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)) }
                }
            }
        }
        // A fixed height: the eye stays exactly where it is whether the buttons beside it show or not
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = Color.White, border = BorderStroke(2.dp,
                AutomatumViolet.copy(alpha = 1f - shown)), shadowElevation = if (hidden) 6.dp else 0.dp) {
                HoldTip(if (hidden) "Show the $panel" else "Hide the $panel") { EyeButton(hidden = hidden, cast::toggleHidden, panel) }
            }
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(!hidden, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!onMain) Button(go, enabled = refusal == null, colors = ButtonDefaults.buttonColors(containerColor = AutomatumViolet)) {
                        IconText(if (flow.activation) Icons.Outlined.Bolt else Icons.Outlined.AutoAwesome, actionLabel(flow))
                    }
                }
            }
        }
    }
}

/** TRN-063: why Cast on the main button is greyed: Automatum works the last step out. */
const val CAST_WORKING = "Automatum is working this out."
/** TRN-063, STK-024: why Cast on the main button is greyed: the mana chosen doesn't pay. */
const val CAST_UNPAID = "The cost isn't paid yet: produce the mana on the board."

/** STK-052: why a number or a "yes" can't be answered: its cost can't be paid. */
const val NOT_PAYABLE_NOW = "It can't be paid now."

/** I-D48: an icon-only control without a hold action of its own says what it does on hold. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoldTip(description: String, content: @Composable () -> Unit) {
    TooltipBox(positionProvider = rememberHoldTipPosition(),
        tooltip = { PlainTooltip { CardText(description) } }, state = rememberTooltipState()) { content() }
}

/** A section of a choice: what it is ([title]) and a short instruction ([hint], I-D47); in a panel whose own title says
 * both already ([ChoiceFrame.headed]) only its content. */
@Composable
fun Section(title: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val headed = LocalChoiceFrame.current.headed
    Column(verticalArrangement = Arrangement.spacedBy(if (headed) 6.dp else 2.dp)) {
        if (!headed) {
            HorizontalDivider(color = AutomatumViolet.copy(alpha = .25f))
            CardText(title, color = AutomatumViolet, style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
            (LocalCastOk.current?.let { ok -> hint?.replace("then OK.", "then ${ok.label}.") } ?: hint)?.let { ChoiceHintText(it) }
        }
        content()
    }
}

/** A number already chosen in the cast panel (an X, a number of the ability's), changed in place: the step it answers, and its range now. */
private class AnsweredNumber(val index: Int, decision: Decision, val value: Int, val min: Int, val max: Int?) { val key = decision.id.value }

private fun answeredNumber(cast: CastController, index: Int, decision: Decision, answer: Answer): AnsweredNumber? {
    val value = (answer as? Answer.Number)?.value ?: return null
    return when (decision) {
        is Decision.Announce -> AnsweredNumber(index, decision, value, decision.min, cast.most(decision)?.coerceAtLeast(value))
        is Decision.ChooseNumber -> AnsweredNumber(index, decision, value, decision.min, cast.most(decision))
        else -> null
    }
}

/** A choice already made: changed in place (a toggle, a stepper, what is written in it kept in [texts]), or opened again
 * ("Change") when it is made on the table. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnsweredSection(cast: CastController, play: TableBoard, names: Map<String, String>,
    index: Int, decision: Decision, answer: Answer, texts: NumberTexts) {
    val number = answeredNumber(cast, index, decision, answer)
    when {
        decision is Decision.May && answer is Answer.YesNo -> Section(mayTitle(decision)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CardText(decision.text, style = TextStyle(fontSize = 12.sp))
                    decision.cost?.let { CostLine(it) }
                }
                Switch(answer.yes, { cast.change(index, Answer.YesNo(it)) }, Modifier.semantics { contentDescription = decision.text })
            }
        }
        number != null -> Section((decision as? Decision.Announce)?.name ?: "Number") {
            // STK-138: each step is answered at once, so a value that can't be is passed
            Stepper(number.value, number.min, number.max, texts, number.key, skips = { cast.refused(decision, it) != null }) { cast.change(index, Answer.Number(it)) }
        }
        decision is Decision.Modes && answer is Answer.Modes && decision.max == 1 -> Section("Mode") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (mode in decision.options) FilterChip(mode.index in answer.chosen, { cast.change(index, Answer.Modes(listOf(mode.index))) },
                    enabled = mode.available, label = { CardText(modeText(mode), style = TextStyle(fontSize = 12.sp)) })
            }
        }
        else -> Section(sectionTitle(decision)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // TBL-159 (9HBW6Y): an answer holding a cost ("Pay {3}{B}") in mana symbols
                CardText(answerLabel(cast, play, names, decision, answer), Modifier.weight(1f), style = TextStyle(fontSize = 12.sp))
                TextButton({ cast.back(index) }) { IconText(Icons.Outlined.Edit, "Change") }
            }
        }
    }
}

/** The open question (but targets, chosen on the table, and mana, [ManaSection]) of a cast or a shared flow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, names: Map<String, String>, decision: Decision) {
    // I-D47, I-D48: each section says what the choice is with a short instruction; cards are drawn as cards, buttons
    // carry icons
    val viewer = LocalChoiceFrame.current.viewer
    val inspector = remember(decision.id) { ChoiceInspector() }
    fun card(id: ObjectId?) = id?.let { choiceCardOf(flow, play, viewer, it) }
    when (decision) {
        is Decision.May -> Section(mayTitle(decision)) {
            // STK-030 (owner playtest 2026-11-06): the sentence asked about and the cost, without holding anything; STK-181 (owner
            // 2026-11-22, F1): not when it only repeats clauses of the ability text shown above it
            if (!QuestionLine.repeats(decision.text, LocalChoiceFrame.current.shownText))
                CardText(decision.text, Modifier.semantics { contentDescription = "Question: ${decision.text}" }, style = TextStyle(fontSize = 12.sp))
            decision.cost?.let { CostLine(it) }
            // Autoplay (owner 2026-12-06): Remember keeps the yes or no for this ability for the rest of the game
            val keep = rememberChoice(flow, decision)
            keep?.let { RememberSwitch(it, "Answer it the same way for the rest of this game") }
            DockButtons {
                // The answer first, then (no event) what Remember keeps of it
                ChoiceButton("No", Icons.Outlined.Close) { if (cast.answer(Answer.YesNo(false))) keep?.answered(Answer.YesNo(false)) }
                ChoiceButton("Yes", Icons.Outlined.Check, enabled = decision.payable, primary = true) {
                    if (cast.answer(Answer.YesNo(true))) keep?.answered(Answer.YesNo(true)) }
            }
            if (!decision.payable) Text(NOT_PAYABLE_NOW, fontSize = 11.sp, color = Color(0xff4b5a5f))
        }
        is Decision.Announce, is Decision.ChooseNumber -> {
            val min = (decision as? Decision.Announce)?.min ?: (decision as Decision.ChooseNumber).min
            // STK-023 (owner playtest 2026-11-05 evening): − / + stop at the least and the most Automatum allows (an X:
            // the most the cast can be paid with)
            val max = cast.most(decision)
            // STK-176: saved, so hiding the panel with the eye keeps it
            val asked = cast.asked(decision)
            var value by androidx.compose.runtime.saveable.rememberSaveable(asked.value, key = "number/${asked.value}") { mutableStateOf(min) }
            // STK-139, STK-186: OK (Cast) takes the number as written in the numeric input, its check pressed or not
            val texts = rememberNumberTexts(asked.value)
            val most = max?.coerceAtLeast(min)
            val number = texts.number(NUMBER, value, min, most)
            val problem = texts.problem(NUMBER, min, most)
            val name = "${(decision as? Decision.Announce)?.name ?: "number"} of ${decision.id.value}"
            KeptInput(name, texts[NUMBER]?.let { "$value, \"$it\" being written" } ?: value)
            // STK-052: a value in a gap of what can be paid or targeted greys Cast too
            val refused = if (number < min || max != null && number > max) NOT_PAYABLE_NOW else cast.refused(decision, number)
            Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
                Stepper(value, min, most, texts, NUMBER, writing = { cast.preview(decision, it) }) { value = it; cast.preview(decision, it) }
                refused?.let { Text(it, fontSize = 11.sp, color = Color(0xff4b5a5f)) }
                OkRow(decision, refused == null && problem == null, refusal = problem) {
                    texts[NUMBER]?.let { AppLog.info("decision", "The $name is taken as written: $number (set to $value)") }
                    cast.answer(Answer.Number(number))
                }
            }
        }
        is Decision.Modes -> ModesSection(cast, decision)
        // STK-229: a pile choice shows both piles
        is Decision.ChooseOption -> { val piles = decision.piles
            if (piles != null) PileChoiceSection(cast, flow, play, decision, piles)
            else Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
            // 9HBW6Y: what the buttons show (an option's cost drawn in mana symbols, TBL-159), so a report of them explains itself
            LaunchedEffect(decision.id) {
                AppLog.info("decision", "Option choice ${decision.id.value} shown: ${decision.options.joinToString(" | ") { option ->
                    optionPlayer(flow, option)?.let { "$it as ${optionText(flow, names, option)}" }
                        ?: (option + if (parseCardText(option).any { it is CardTextPart.Symbol }) " (in symbols)" else "") }.take(400)}" +
                    if (decision.unpayable.isEmpty()) "" else "; can't be paid now: ${decision.unpayable.joinToString(" | ").take(400)}")
            }
            // STK-284: a way to pay that can't be paid now is greyed with the reason, as STK-258's Yes is, and its number key does nothing
            NumberedOptions(decision.options.map { option -> { if (option !in decision.unpayable) cast.answer(Answer.Option(option)) } })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (option in decision.options) {
                    // STK-186: a player among the options (assist, CR 702.132a: "you may choose another player") as any player to choose
                    val player = optionPlayer(flow, option)
                    if (player != null) PlayerChoiceButton(player, optionText(flow, names, option)) { cast.answer(Answer.Option(option)) }
                    else Column {
                        // STK-182: a way to pay says all it takes ("Tap an untapped artifact you control")
                        ChoiceButton(option.replaceFirstChar { it.uppercase() }, Icons.Outlined.RadioButtonUnchecked,
                            enabled = option !in decision.unpayable, whole = true) { cast.answer(Answer.Option(option)) }
                        if (option in decision.unpayable) Text("It can't be paid now.", fontSize = 11.sp, color = Color(0xff4b5a5f))
                    }
                }
            }
        } }
        is Decision.ChooseColor -> Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
            NumberedOptions(decision.among.map<arcanum.api.Color, () -> Unit> { color -> { cast.answer(Answer.ColorChoice(color)) } } +
                (if (decision.colorless) listOf<() -> Unit>({ cast.answer(Answer.Colorless) }) else emptyList()))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (color in decision.among) OutlinedButton({ cast.answer(Answer.ColorChoice(color)) },
                    contentPadding = PaddingValues(start = 10.dp, end = 14.dp)) {
                    Canvas(Modifier.size(16.dp)) {
                        drawCircle(colorSwatch(color.symbol))
                        drawCircle(Color(0x66000000), style = Stroke(1f * density))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(colorName(color.symbol))
                }
                // STK-287 (owner, 2026-12-23), CR 106.7: "any type … could produce" with colourless among the types: {C} after the colours
                if (decision.colorless) OutlinedButton({ cast.answer(Answer.Colorless) }, contentPadding = PaddingValues(start = 10.dp, end = 14.dp)) {
                    Box(Modifier.size(16.dp)) { CardSymbol("C") }
                    Spacer(Modifier.width(6.dp))
                    Text(colorName('C'))
                }
            }
        }
        is Decision.ChooseColors -> ColorsSection(cast, decision)
        is Decision.ChooseObjects -> ObjectsSection(cast, flow, play, decision, names)
        is Decision.Divide -> {
            // Pre-filled with the engine's suggestion when it has one (combat damage: lethal to each in turn, I-D29)
            val suggested = decision.suggested.associate { it.target to it.amount }
            // STK-176: each target's share in [Decision.Divide.among]'s order, saved, so hiding the panel with the eye keeps them
            val asked = cast.asked(decision)
            var amounts by androidx.compose.runtime.saveable.rememberSaveable(asked.value, key = "divide/${asked.value}") {
                mutableStateOf(decision.among.map { suggested[it] ?: decision.minEach }) }
            val shares = decision.among.zip(amounts).toMap()
            // STK-139: OK divides as written in the shares' numeric inputs, their checks pressed or not
            val texts = rememberNumberTexts(asked.value)
            fun key(target: TargetRef) = "${decision.among.indexOf(target)}"
            val division = shares.mapValues { (target, share) -> texts.number(key(target), share, decision.minEach, decision.most(target)) }
            val problem = decision.among.firstNotNullOfOrNull { texts.problem(key(it), decision.minEach, decision.most(it)) }
            KeptInput("division of ${decision.id.value}", if (decision.among.all { texts[key(it)] == null }) shares
                else "$shares, being written ${decision.among.mapNotNull { t -> texts[key(t)]?.let { "$t \"$it\"" } }}")
            val lethal = decision.lethal.associate { it.target to it.amount }
            Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
                for (target in decision.among) CardRow(card((target as? TargetRef.Object)?.id), inspector) {
                    if (target is TargetRef.Player) Icon(Icons.Outlined.Person, null, Modifier.size(24.dp), tint = MenuInk)
                    Text(targetName(flow, play, names, target) + (lethal[target]?.let { " (lethal $it)" } ?: ""),
                        Modifier.weight(1f), fontSize = 12.sp)
                    Stepper(shares[target] ?: decision.minEach, decision.minEach, decision.most(target), texts, key(target)) {
                        amounts = decision.among.map { t -> if (t == target) it else shares[t] ?: decision.minEach } }
                }
                OkRow(decision, problem == null && division.values.sum() == decision.amount, refusal = problem) {
                    if (division != shares) AppLog.info("decision", "The division of ${decision.id.value} is taken as written: $division (set to $shares)")
                    cast.answer(Answer.Division(division.map { arcanum.engine.decision.Share(it.key, it.value) }))
                }
            }
        }
        is Decision.Manual -> Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
            CardText(decision.text, style = TextStyle(fontSize = 12.sp))
            // UI review round 2 #1: in a dock panel the step arrow's "Done" answers it (TRN-063); elsewhere its own button
            if (LocalDockSlot.current == null) ChoiceButton("Done", Icons.Outlined.Check, primary = true) { cast.answer(Answer.Done) }
        }
        // STK-030 (owner gallery review, 2026-11-06): drag-to-reorder lists in a suggested order, then OK
        is Decision.OrderTriggers -> OrderTriggersSection(cast, flow, play, decision, names)
        is Decision.LegendRule -> LegendRuleSection(cast, flow, play, decision)
        is Decision.ChooseReplacement -> ReplacementOrderSection(cast, flow, play, decision)
        // Owner gallery review (2026-11-06, bug): each player as their avatar beside their name, as on their life square
        is Decision.ChoosePlayer -> Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
            NumberedOptions(decision.options.map { player -> { cast.answer(Answer.Player(player)) } })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (player in decision.options) PlayerChoiceButton(player.value, org.asyncttwiz.automatum.PlayerNames.of(names, player.value, "A player", "CastPanel")) {
                    cast.answer(Answer.Player(player))
                }
            }
        }
        // I-D27 (final cast review #1): any card name, suggested from the device's card catalog, and every creature type,
        // never the game's own cards
        is Decision.ChooseCardName -> CardNameSection(cast, decision)
        is Decision.ChooseSubtype -> if (decision.among == null) CreatureTypeSection(cast, decision)
            else ListedSection(cast, flow, play, names, decision)
        else -> ListedSection(cast, flow, play, names, decision)
    }
    ChoiceInspection(inspector, play, viewer)
}

/** The one number of a choice, in its [NumberTexts]. */
private const val NUMBER = "number"

/** A choice's OK alone ([ChoiceOk]): in a row of buttons of its own, or in the cast panel none (its Cast answers it). */
@Composable
fun OkRow(decision: Decision, enabled: Boolean, label: String = "OK", refusal: String? = null, answer: () -> Unit) {
    if (LocalCastOk.current != null || LocalMainSlot.current != null) ChoiceOk(decision, enabled, label, refusal, answer)
    else DockButtons { ChoiceOk(decision, enabled, label, refusal, answer) }
}

/** Choices the panel has no control of its own for: the engine's listed answers (a card type, a basic land type). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListedSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, names: Map<String, String>, decision: Decision) {
    Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
        NumberedOptions(flow.listedAnswers().map { answer -> { cast.answer(answer) } })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (answer in flow.listedAnswers()) ChoiceButton(answerLabel(flow, play, names, decision, answer), Icons.Outlined.RadioButtonUnchecked) {
                cast.answer(answer)
            }
        }
    }
}

/**
 * Choosing modes (CR 700.2): one taps to answer when one is chosen; otherwise taps choose and unchoose, and OK sends the
 * choice. A mode that may be chosen more than once (CR 700.2d, a Season's pawprint modes, CR 700.2i) is added again by
 * each tap, shows how often it is chosen and is taken back one at a time with "−"; "Clear" takes back all. Pawprint
 * costs are on each mode, and OK waits while the pawprints chosen are over the limit (final cast review #5).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModesSection(cast: FlowQuestions, decision: Decision.Modes) {
    // STK-176: saved, so hiding the panel with the eye keeps them
    val asked = cast.asked(decision)
    var tapped by androidx.compose.runtime.saveable.rememberSaveable(asked.value, key = "modes/${asked.value}") { mutableStateOf(listOf<Int>()) }
    // STK-055: a mode a new board no longer allows is no longer chosen
    val open = decision.options.filter { it.available }.map { it.index }
    fun chosenNow() = tapped.filter { it in open }
    val chosen = chosenNow()
    fun toggle(mode: Int) { chosenNow().let { now -> tapped = if (mode in now) now - mode else now + mode } }
    fun add(mode: Int) { chosenNow().let { now -> if (now.size < decision.max) tapped = now + mode } }
    KeptInput("modes chosen of ${decision.id.value}", chosen)
    val pawprints = chosen.sumOf { i -> decision.options.firstOrNull { it.index == i }?.pawprints ?: 0 }
    val overLimit = decision.pawprintLimit?.let { pawprints > it } == true
    // I-D48: every mode chip carries a mark (chosen or not), "−" is an icon with its tooltip on hold
    // WEB-032: 1–9 tap the Nth mode, as a tap on its chip does
    NumberedOptions(decision.options.map { mode -> {
        if (!mode.available) Unit
        else if (decision.repeatable) add(mode.index)
        else if (decision.max == 1) cast.answer(Answer.Modes(listOf(mode.index)))
        else toggle(mode.index)
    } })
    Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
        if (decision.repeatable) {
            for (mode in decision.options) {
                val count = chosen.count { it == mode.index }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(count > 0, { add(mode.index) },
                        modifier = Modifier.weight(1f), enabled = mode.available, leadingIcon = { ModeMark(count > 0) },
                        label = { ModeLabel(mode, count) })
                    if (count > 0) TipIconButton(Icons.Outlined.Remove, "Choose one fewer: ${modeText(mode)}") {
                        tapped = chosenNow().toMutableList().also { now -> now.lastIndexOf(mode.index).let { if (it >= 0) now.removeAt(it) } }
                    }
                }
            }
        } else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (mode in decision.options) FilterChip(mode.index in chosen, {
                if (decision.max == 1) cast.answer(Answer.Modes(listOf(mode.index))) else toggle(mode.index)
            }, enabled = mode.available, leadingIcon = { ModeMark(mode.index in chosen) }, label = { ModeLabel(mode, 0) })
        }
        decision.pawprintLimit?.let { limit ->
            Text("Pawprints: $pawprints of $limit", fontSize = 11.sp, color = if (overLimit) Color(0xffb3261e) else Color(0xff4b5a5f))
        }
        if (decision.max != 1) {
            val fits = decision.allows(chosen.size) && !overLimit
            if (decision.repeatable) DockButtons {
                ChoiceButton("Clear", Icons.Outlined.ClearAll, enabled = chosen.isNotEmpty()) { tapped = emptyList() }
                ChoiceOk(decision, fits) { cast.answer(Answer.Modes(chosenNow())) }
            } else OkRow(decision, fits) { cast.answer(Answer.Modes(chosenNow())) }
        }
    }
}

/**
 * STK-263 (owner, 2026-12-23): several different colours chosen at once ("two mana of different colors", "the color or colors of your
 * choice"): a chip with its swatch for each colour, a tap (or its number key, WEB-032) turning it on or off, then OK once as many are
 * on as the choice asks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorsSection(cast: FlowQuestions, decision: Decision.ChooseColors) {
    // STK-176: their places in [Decision.ChooseColors.among], saved, so hiding the panel with the eye keeps them
    val asked = cast.asked(decision)
    var picked by androidx.compose.runtime.saveable.rememberSaveable(asked.value, key = "colors/${asked.value}") { mutableStateOf(listOf<Int>()) }
    fun chosenNow() = picked.mapNotNull { decision.among.getOrNull(it) }
    val chosen = chosenNow()
    fun said() = chosenNow().joinToString { it.symbol.toString() }
    KeptInput("colours chosen of ${decision.id.value}", "[${said()}]")
    fun toggle(color: arcanum.api.Color) {
        val place = decision.among.indexOf(color)
        picked = if (place in picked) picked - place else picked + place
        AppLog.info("decision", "Colours of ${decision.id.value} (${decision.min} to ${decision.max}): ${said()}")
    }
    NumberedOptions(decision.among.map { color -> { toggle(color) } })
    Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (color in decision.among) FilterChip(color in chosen, { toggle(color) }, leadingIcon = {
                Canvas(Modifier.size(16.dp)) {
                    drawCircle(colorSwatch(color.symbol))
                    drawCircle(Color(0x66000000), style = Stroke(1f * density))
                }
            }, trailingIcon = { ModeMark(color in chosen) }, label = { Text(colorName(color.symbol)) })
        }
        OkRow(decision, chosen.size in decision.min..decision.max) { cast.answer(Answer.Colors(chosenNow())) }
    }
}

/** A mode's text with its pawprint cost in front ("{P}{P}") unless the text says it already, and how often it is chosen
 * when more than once. */
@Composable
private fun ModeLabel(mode: arcanum.engine.decision.ModeOption, count: Int) {
    val text = modeText(mode)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (mode.pawprints > 0 && !text.startsWith("{P}")) Text("{P}".repeat(mode.pawprints), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        CardText(text, Modifier.weight(1f, fill = false), style = TextStyle(fontSize = 12.sp))
        if (count > 1) Text("×$count", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

private fun modeText(mode: arcanum.engine.decision.ModeOption) = mode.text
    ?: Faults.placeholder("CastPanel", "mode without its text", "Mode ${mode.index + 1}", mapOf("mode" to "${mode.index}"))

/** The mana section: the engine's suggested tapping shown tapped, the other sources untapped; a tap toggles one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManaSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, decision: Decision.ManaPayment) {
    Section("Mana · ${org.asyncttwiz.automatum.ManaWays.costText(decision)}", choiceHint(decision, desktopLayout())) {
        // STK-024 (owner 2026-11-14): never a chip naming the cards a source's cost uses
        val groups = ManaPicks.groups(decision).filterNot { ManaPicks.usesObjects(it.first()) }
        val viewer = LocalChoiceFrame.current.viewer
        val inspector = remember(decision.id) { ChoiceInspector() }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (group in groups) {
                val used = cast.mana.firstOrNull { it in group }
                val use = used ?: group.first()
                // STK-228, STK-049 (owner problem report 2026-11-22): a pool mana is its symbol in its colour on a small card, as the
                // sources are
                if (use is ManaUse.Pool) PoolManaTile(poolManaLook(flow, play, decision.player, viewer, use), used != null, { cast.toggleMana(group) })
                else {
                    val label = manaLabel(flow, play, use, group)
                    // I-D48: a mana ability's source is drawn as its card, turned sideways while it is tapped for the payment
                    val source = (group.first() as? ManaUse.Ability)?.source
                    if (source != null) {
                        val card = choiceCardOf(flow, play, viewer, source, tapped = used != null)
                        // STK-160: a way paid with life is too long for the card's corner: its words are under it
                        val life = ManaWays.lifeOf(use) > 0
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            ChoiceCardFace(card, Modifier.choiceCardGestures(card.key, tap = { cast.toggleMana(group) }, hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved)
                                .semantics { contentDescription = "Mana source $label${if (used != null) ", tapped" else ""}" },
                                badge = label.substringAfterLast(' ').takeIf { !life })
                            if (life) CardText(ManaWays.label(use), style = TextStyle(fontSize = 10.sp))
                        }
                    } else FilterChip(used != null, { cast.toggleMana(group) },
                        modifier = Modifier.semantics { contentDescription = "Mana source $label${if (used != null) ", tapped" else ""}" },
                        label = { CardText(label, style = TextStyle(fontSize = 12.sp)) },
                        leadingIcon = { TapGlyph(used != null) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AutomatumViolet.copy(alpha = .18f)))
                }
            }
        }
        Text(if (cast.paid) "Paid" else "Not paid yet", fontSize = 11.sp,
            color = if (cast.paid) Color(0xff237d68) else Color(0xffb3261e))
        ChoiceInspection(inspector, play, viewer)
    }
}

/**
 * STK-024 (owner 2026-11-07, gallery review 2026-11-09): what pays the open cast reads from the table, its sources outlined
 * there (Autotap's suggestion, until the player taps sources there); this section, compact, says only that and how to change
 * it, or in red what is still owed (Cast is greyed then); no source is named (owner notes 2026-11-14: the eye and panning show
 * them); pool mana, life and other ways the table can't tap are chips here. The names stay in the section's description for screen readers.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaymentLine(cast: CastController, play: TableBoard) {
    val payment = cast.payment ?: return
    val due = org.asyncttwiz.automatum.ManaWays.costText(payment)
    if (due.isEmpty()) return
    val viewer = LocalChoiceFrame.current.viewer
    val payer = payment.player
    // STK-228 (owner problem report 2026-11-22): pool mana is named by its colour ("Red mana from your pool")
    val names = cast.mana.map { useName(cast, play, it, payer, viewer) }
    // STK-024 (owner 2026-11-14): never a card named as a choice: what is still owed, produced on the board
    val reason = when {
        cast.paid -> null
        names.isEmpty() -> "Still owed $due: produce the mana on the board."
        else -> "Not enough to pay $due: produce more mana on the board."
    }
    val onTable = cast.mana.filter { cast.tableSource(it) != null }
    Section("Mana · $due") {
        val line = if (names.isEmpty()) "Nothing chosen yet." else "Paid with ${names.joinToString()}"
        Column(Modifier.semantics { contentDescription = "Payment: $line" }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (reason != null) CardText(reason, Modifier.semantics { contentDescription = "Not paid: $reason" }, color = Color(0xffb3261e),
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium))
            else Text(if (onTable.isEmpty()) "${PointerWords.tap(desktopLayout())} a source on the table to change it." else "Outlined sources pay. ${PointerWords.tap(desktopLayout())} sources on the table to change them.",
                fontSize = 11.sp, color = Color(0xff4b5a5f))
        }
        // STK-211 (owner 2026-11-19): a source paying with cards off the battlefield (collecting evidence, a discard): its cards are the
        // payer's to choose, with Change
        val choosable = cast.mana.filter { cast.costChoiceOf(it) != null }
        if (choosable.isNotEmpty() && cast.costPick == null) for (use in choosable) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardText(useName(cast, play, use, payer, viewer), Modifier.weight(1f), style = TextStyle(fontSize = 12.sp))
                TextButton({ cast.openCostPick(use) }, Modifier.semantics { contentDescription = "Change the cards ${useName(cast, play, use, payer, viewer)} uses" }) {
                    Text("Change", fontSize = 12.sp)
                }
            }
        }
        // STK-024 (owner 2026-11-14): a source whose cost uses other cards (tapping two creatures, sacrificing one) is never a chip
        // naming them: it is tapped on the table like any other source
        val others = ManaPicks.groups(payment).filter { group -> cast.tableSource(group.first()) == null && !ManaPicks.usesObjects(group.first()) }
        if (others.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (group in others) {
                val used = cast.mana.firstOrNull { it in group }
                val use = used ?: group.first()
                // STK-228 (owner problem report 2026-11-22): a pool mana is its symbol in its colour on a small card, as the sources are
                if (use is ManaUse.Pool) PoolManaTile(poolManaLook(cast, play, payer, viewer, use), used != null, { cast.toggleMana(group) })
                else {
                    val label = useName(cast, play, use, payer, viewer)
                    FilterChip(used != null, { cast.toggleMana(group) },
                        modifier = Modifier.semantics { contentDescription = "Mana source $label${if (used != null) ", chosen" else ""}" },
                        label = { CardText(label, style = TextStyle(fontSize = 12.sp)) }, leadingIcon = { TapGlyph(used != null) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AutomatumViolet.copy(alpha = .18f)))
                }
            }
        }
    }
}

/**
 * STK-211 (owner 2026-11-19, CR 601.2h, 701.59a): the payer's choice of the cards a mana ability's cost uses (collecting evidence,
 * discarding, exiling from a graveyard), in the rows a choice of cards takes in the cast panel (STK-191: "Tap cards with total
 * mana value 3 or more, then OK.", OK greyed until they reach it), with Cancel: its OK pays with those cards.
 */
@Composable
private fun CostPickSection(cast: CastController, play: TableBoard, names: Map<String, String>, pick: CastController.CostPick) {
    val c = pick.choice
    val payer = cast.payment?.player ?: return
    val decision = remember(pick) {
        Decision.ChooseObjects(arcanum.engine.decision.DecisionId("mana-cost/${c.source}/${c.index}"), payer, c.source, c.options, c.min, c.max,
            c.text.ifEmpty { "Choose" }, c.total)
    }
    val questions = remember(pick) { CostPickQuestions(cast, c) }
    Column(Modifier.semantics { contentDescription = "Cards for ${objectName(cast, play, c.source)}'s cost" }) {
        // Its OK is its own button: the main button stays the cast's
        CompositionLocalProvider(LocalMainSlot provides null, LocalCastOk provides null) { OpenSection(questions, cast, play, names, decision) }
        TextButton({ cast.cancelCostPick() }, Modifier.testTag("cost-pick-cancel")) { Text("Cancel", fontSize = 12.sp) }
    }
}

/** STK-211: the cast panel's questions for [CostPickSection]: its OK pays with the cards chosen ([CastController.pickCostObjects]);
 * with a total (collecting evidence) OK waits for the cards to reach it. */
private class CostPickQuestions(private val cast: CastController, private val choice: arcanum.engine.decision.ManaCostChoice) : FlowQuestions by cast {
    override fun answer(answer: Answer): Boolean = (answer as? Answer.Objects)?.let { cast.pickCostObjects(it.chosen) } ?: false
    override fun answerWith(answer: Answer, then: List<Answer.Objects>): Boolean = answer(answer)
    override fun listedAnswers(): List<Answer> = emptyList()
    override fun selectionOf(chosen: List<ObjectId>, done: (arcanum.engine.Selection?) -> Unit) {
        val total = choice.total ?: return done(null)
        val state = cast.engine ?: return done(null)
        val need = (total.atLeast as? arcanum.api.Value.Fixed)?.value ?: return done(null)
        val view = arcanum.engine.Engine.view(state)
        val sum = chosen.sumOf { id ->
            val c = view[id]?.characteristics
            when (total.property) {
                arcanum.api.NumericProperty.ManaValue -> c?.manaValue() ?: 0
                arcanum.api.NumericProperty.Power -> c?.power ?: 0
                arcanum.api.NumericProperty.Toughness -> c?.toughness ?: 0
                else -> return done(null)
            }.coerceAtLeast(0)
        }
        done(arcanum.engine.Selection(choice.options.map { TargetRef.Object(it) }, if (total.exactly) sum == need else sum >= need))
    }
}

/** A payment's use as the payment line names it: its source card, a pool mana by its colour ("Red mana from your pool", the
 * payment [payer]'s pool, [viewer] looking), "2 life"; a source paid partly with life says so ([ManaWays.named]). */
private fun useName(flow: FlowQuestions, play: TableBoard, use: ManaUse, payer: PlayerId?, viewer: String): String = when (use) {
    is ManaUse.Ability -> ManaWays.named(objectName(flow, play, use.source) + usedWith(flow, play, use), use)
    is ManaUse.Pool -> poolManaLook(flow, play, payer, viewer, use).words
    is ManaUse.Life -> "2 life"
    is ManaUse.Special -> use.objects.joinToString { objectName(flow, play, it) }
}

/** What a source's cost uses besides itself, as the panel names it ("Blood Altar: Bear", CR 605.3a). */
private fun usedWith(flow: FlowQuestions, play: TableBoard, use: ManaUse.Ability): String {
    val objects = use.answers.filterIsInstance<Answer.Objects>().flatMap { it.chosen }
    return if (objects.isEmpty()) "" else ": " + objects.joinToString { objectName(flow, play, it) }
}

@Composable
private fun ModeMark(chosen: Boolean) =
    Icon(if (chosen) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, Modifier.size(16.dp))

/** A card turned sideways when tapped, upright when not. */
@Composable
private fun TapGlyph(tapped: Boolean) {
    Canvas(Modifier.size(16.dp)) {
        val w = size.minDimension * .5f; val h = size.minDimension * .72f
        val (cw, ch) = if (tapped) h to w else w to h
        drawRoundRect(if (tapped) AutomatumViolet else Color(0xff4b5a5f), Offset((size.width - cw) / 2, (size.height - ch) / 2), Size(cw, ch),
            androidx.compose.ui.geometry.CornerRadius(2f), style = Stroke(1.6f * density))
    }
}

/** The eye (I-D10): hides the panel to look at the board, and shows it again. */
@Composable
fun EyeButton(hidden: Boolean, toggle: () -> Unit, what: String = "cast panel", placeLogged: Boolean = true) {
    // STK-176 (owner-reported 2026-11-26, the eye moved): where the eye is drawn reaches the log each time it moves ([placeLogged]:
    // not for one that moves with the table, the damage preview's), and each tap
    val placed = remember { arrayOfNulls<androidx.compose.ui.geometry.Offset>(1) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    IconButton({
        AppLog.info("panels", "Eye of the $what tapped: ${if (hidden) "shown again" else "hidden"}, the eye at ${placed[0]} dp")
        toggle()
    }, Modifier.size(40.dp).semantics { contentDescription = if (hidden) "Show $what" else "Hide $what" }
        .onGloballyPositioned { c ->
            val at = c.positionInRoot().let { androidx.compose.ui.geometry.Offset(it.x / density, it.y / density) }
            if (placeLogged && placed[0] != at) {
                AppLog.info("panels", "Eye of the $what ${if (placed[0] == null) "at" else "moved from ${placed[0]} to"} $at dp " +
                    "(${if (hidden) "hidden" else "shown"})")
                placed[0] = at
            }
        }) {
        Canvas(Modifier.size(22.dp)) {
            val stroke = Stroke(1.8f * density)
            drawOval(AutomatumViolet, Offset(1f, size.height * .25f), Size(size.width - 2f, size.height * .5f), style = stroke)
            drawCircle(AutomatumViolet, size.minDimension * .14f, center)
            if (hidden) drawLine(AutomatumViolet, Offset(2f, size.height - 2f), Offset(size.width - 2f, 2f), 1.8f * density)
        }
    }
}

// ---- Words

/** The cast panel's title (STK-023, STK-044): what is done and the card it is done with, [name] ("Cast Storm Spark",
 * "Play Mountain", "Activate Ember Herald": an ability by its source's name), the card also at the panel's right. */
fun castTitle(flow: CastShown, name: String) = when {
    flow.begin is Input.PlayLand -> "Play $name"
    flow.activation -> "Activate $name"
    else -> "Cast $name"
}

/** What the panel is called on its eye and to a screen reader. */
fun panelName(flow: CastShown) = if (flow.begin is Input.PlayLand) "play panel" else "cast panel"

/** What the panel says with nothing left to choose or pay. */
fun readyText(flow: CastShown) = when {
    flow.begin is Input.PlayLand -> "Ready to play."
    flow.activation -> "Ready."
    else -> "Ready to cast."
}

/** The panel's main button: Play for a land, Activate for an ability or special action (§3 I4), else Cast. */
private fun actionLabel(flow: CastShown) = when {
    flow.begin is Input.PlayLand -> "Play"
    flow.activation -> "Activate"
    else -> "Cast"
}

fun cardText(play: TableBoard, cardId: String): String? {
    val card = play.board.cards.singleOrNull { it.id == cardId } ?: return null
    val faces = play.definitions.singleOrNull { it.digest == card.definition }?.definition?.faces ?: return null
    return faces.joinToString("\n") { it.rulesText }.trim().ifEmpty { null }
}

private fun wayLabel(play: TableBoard, flow: CastShown, way: Input): String = when (way) {
    is Input.Cast -> CastFlow.wayLabel(flow.state.objects.values.firstOrNull { (it.id as? ObjectId.Card)?.card ==
        (way.card as ObjectId.Card).card }?.definition, way,
        // The card as it was before the cast, which moves it to the Stack: there it has what an effect gave it (problem report JNS5SC)
        org.asyncttwiz.automatum.GrantedAbilities.of(play.engine?.state ?: flow.state, way.card)) ?: "Cast"
    // ZON-108: a land's other face by its name ("Play Ember Crag")
    is Input.PlayLand -> org.asyncttwiz.automatum.HandCasts.wayName(flow.state.objects.values.firstOrNull { (it.id as? ObjectId.Card)?.card ==
        (way.card as? ObjectId.Card)?.card }?.definition, way)
    else -> "Cast"
}

/** A target bar's title (STK-044, STK-047): only the choice, in the card's own words ([targetPrompt]): "Choose any target",
 * "Choose another target player", "Choose up to two target creatures". */
fun targetTitle(d: Decision.Targets, phrase: String? = null, changeTo: String? = null): String =
    targetPrompt(d, phrase, changeTo).replaceFirstChar { it.uppercase() }

/**
 * STK-047 (owner rule, 2026-12-04: card-derived prompts use the card's own wording): what a pick of targets asks, "choose" and
 * the card's own [phrase] for the slot (the parser's span of it in the text: "another target player", "target creature you
 * don't control"); only where the text has no phrase for it (a keyword's target, "Equip") from the slot's name, which is logged.
 * STK-264 (owner, 2026-12-23): which target "change a target of target spell or ability to this creature" changes says what it
 * changes to, [changeTo] (the card doing it): "choose the target to change to Lure Mite".
 */
fun targetPrompt(d: Decision.Targets, phrase: String? = null, changeTo: String? = null): String {
    if (d.slot == Decision.Targets.CHANGED_TARGET) return "choose the target to change to " + (changeTo
        ?: Faults.placeholder("CastPanel", "changed target without what it changes to", "this creature", mapOf("decision" to d.id.value)))
    // STK-047, CR 115.7f: other targets for a divided amount: which gets which goes by the order they are picked in
    if (d.amounts.isNotEmpty()) return targetPrompt(d.copy(amounts = emptyList()), phrase, changeTo) + ", first the one for " + d.amounts.joinToString(", then for ")
    phrase?.trim()?.takeIf { it.isNotEmpty() }?.let { return "choose ${it.replaceFirstChar { c -> c.lowercase() }}" }
    if (loggedSlotPrompts.add(d.id.value)) AppLog.info("cast", "Target prompt of ${d.id.value} from its slot \"${d.slot}\": no printed phrase")
    val slot = d.slot.substringBefore(':').substringBefore('@')
    // D5 (MDLPM7): "another target" is the slot "other", never "target other"
    val what = when {
        slot == "any" || slot.isEmpty() -> "any target"
        slot == "other" -> "another target"
        slot.startsWith("other ") -> "another target ${slot.removePrefix("other ")}"
        else -> "target $slot"
    }
    return when {
        d.max == null -> "choose any number of targets ($what)"
        d.min == 0 -> "choose up to ${d.max} $what"
        (d.max ?: 1) > 1 -> "choose ${d.max} $what"
        else -> "choose $what"
    }
}

/** The decisions whose slot-name prompt was logged ([targetPrompt]), so a recomposing bar logs it once. */
private val loggedSlotPrompts = mutableSetOf<String>()

private fun mayTitle(d: Decision.May) = choiceWhat(d)

/** STK-030: "Cost" and the cost a question asks to pay, as a chip with its symbols ("{2}", "Forage"). */
@Composable
fun CostLine(cost: arcanum.api.Cost) {
    val text = costText(cost)
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "Cost: $text" }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Cost", fontSize = 11.sp, color = Color(0xff4b5a5f))
        // TBL-132 (owner gallery review 2026-11-06): holding a cost naming a keyword action ("Forage") explains it
        RuleTip(text) {
            Surface(shape = RoundedCornerShape(10.dp), color = Color(0xfffff4e0), border = BorderStroke(1.dp, Color(0xffd08a1e))) {
                CardText(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium))
            }
        }
    }
}

private fun sectionTitle(d: Decision): String = when (d) {
    is Decision.Targets -> "Target"
    is Decision.Modes -> "Modes"
    is Decision.ChooseObjects -> d.text
    is Decision.ChooseOption -> "Choice"
    is Decision.ChooseColor -> "Colour"
    is Decision.ChooseColors -> "Colours"
    is Decision.Divide -> "Division"
    is Decision.Manual -> "Skipped"
    is Decision.ManaPayment -> "Payment"
    else -> "Choice"
}

internal fun answerLabel(flow: FlowQuestions, play: TableBoard, names: Map<String, String>, decision: Decision, answer: Answer): String = when (answer) {
    is Answer.Targets -> answer.chosen.joinToString { targetName(flow, play, names, it) }.ifEmpty { "None" }
    is Answer.Objects -> answer.chosen.joinToString { objectName(flow, play, it) }.ifEmpty { "None" }
    // STK-040: the summary lists the chosen modes in printed order, as the engine does them (CR 700.2d, 608.2c)
    is Answer.Modes -> answer.chosen.sorted().joinToString(" · ") { i -> (decision as? Decision.Modes)?.options?.firstOrNull { it.index == i }?.text
        ?: Faults.placeholder("CastPanel", "chosen mode without its text", "Mode ${i + 1}", mapOf("decision" to decision.id.value, "mode" to "$i")) }
    is Answer.Number -> answer.value.toString()
    is Answer.YesNo -> if (answer.yes) "Yes" else "No"
    is Answer.Option -> optionText(flow, names, answer.chosen)
    is Answer.ColorChoice -> colorName(answer.color.symbol)
    is Answer.Colorless -> colorName('C')
    is Answer.Colors -> answer.chosen.joinToString { colorName(it.symbol) }
    is Answer.Player -> org.asyncttwiz.automatum.PlayerNames.of(names, answer.player.value, "A player", "CastPanel")
    is Answer.Division -> answer.shares.joinToString { "${it.amount} to ${targetName(flow, play, names, it.target)}" }
    is Answer.Keep -> objectName(flow, play, answer.kept)
    is Answer.SubtypeChoice -> answer.subtype.name
    is Answer.CardTypeChoice -> answer.cardType.toString()
    is Answer.CardName -> answer.name
    is Answer.Replacement -> (decision as? Decision.ChooseReplacement)?.options?.firstOrNull { it.index == answer.index }?.text
        ?: Faults.placeholder("CastPanel", "chosen replacement without its text", "Replacement ${answer.index + 1}",
            mapOf("decision" to decision.id.value, "index" to "${answer.index}"))
    Answer.Done -> "Done"
    // Problem report G9GAL7: a finished cast that can't go out yet (offline, the timeline reviewed) lists its payment too
    is Answer.ManaPayment -> answer.uses.joinToString { org.asyncttwiz.automatum.ManaWays.label(it) }.ifEmpty { "No mana" }
    else -> Faults.placeholder("CastPanel", "answer without a label", answer::class.simpleName ?: "Answer",
        mapOf("decision" to decision.id.value, "answer" to answer.toString().take(200)))
}

/** The player [option] stands for, by account id: an option may be one (assist's, CR 702.132a); null for any other option. */
private fun optionPlayer(flow: FlowQuestions, option: String): String? = flow.engine?.players?.firstOrNull { it.id.value == option }?.id?.value

/** An option's words: a player by their name (STK-186), never their account id; else the option itself. */
private fun optionText(flow: FlowQuestions, names: Map<String, String>, option: String): String =
    optionPlayer(flow, option)?.let { org.asyncttwiz.automatum.PlayerNames.of(names, it, "A player", "CastPanel") } ?: option

fun targetName(flow: FlowQuestions, play: TableBoard, names: Map<String, String>, target: TargetRef): String = when (target) {
    is TargetRef.Player -> org.asyncttwiz.automatum.PlayerNames.of(names, target.id.value, "A player", "CastPanel")
    is TargetRef.Object -> objectName(flow, play, target.id)
}

/** An object's name, or "A hidden card" when the viewer mustn't see it (I-D27). */
fun objectName(flow: FlowQuestions, play: TableBoard, id: ObjectId): String =
    if (!flow.shown(id)) "A hidden card"
    // D8 (owner 2026-11-19): a permanent that became a copy is named as the copied card its board card shows (CR 707.2)
    else copiedName(flow, play, id) ?: flow.engine?.obj(id)?.shownFace?.name
        ?: flow.engine?.let { stackItemName(flow, play, it, id) }
        ?: flow.engine?.let { arcanum.engine.Inspect.lastKnown(it, id) }?.characteristics?.name
        ?: flow.atwCard(id)?.let { CastController.cardName(play, it) }
        ?: Faults.placeholder("CastPanel", "object without a name", "An object", mapOf("object" to id.toString(),
            "kind" to (id as? ObjectId.StackItem)?.let { flow.engine?.stackItems?.get(it)?.kind?.let { kind -> kind::class.simpleName } }.orEmpty()))

/**
 * PTJWHZ (prod fault report, 2026-11-27: a Valiant trigger's choice "about" Roughshod Duo's triggered ability read "An
 * object"): a Stack item [id] named as the app names Stack entries elsewhere (STK-046, the history's texts): an ability by its
 * source ("Roughshod Duo's ability"), a copy as a copy; also once it has left the Stack, by the engine's record of its removal.
 * Null for anything else.
 */
private fun stackItemName(flow: FlowQuestions, play: TableBoard, state: arcanum.engine.state.GameState, id: ObjectId): String? {
    val stackId = id as? ObjectId.StackItem ?: return null
    val item = state.stackItems[stackId] ?: arcanum.engine.Inspect.events(state).asReversed().firstNotNullOfOrNull { logged ->
        (logged.change as? arcanum.engine.change.Change.StackItemRemoved)?.item?.takeIf { it.id == stackId }
    }
    if (item == null) {
        AppLog.warn("cast-panel", "Stack item $id to name is neither on the Stack nor in the engine's record of removed items")
        return null
    }
    // Its source as the viewer may see it: a hidden source stays hidden (I-D27)
    val name = org.asyncttwiz.automatum.ShownNames.of(state, item) { source ->
        source?.let { if (!flow.shown(it)) "a hidden card" else state.obj(it)?.shownFace?.name
            ?: arcanum.engine.Inspect.lastKnown(state, it)?.characteristics?.name ?: flow.atwCard(it)?.let { card -> CastController.cardName(play, card) } }
    } ?: return null
    if (state.stackItems[stackId] == null) AppLog.info("cast-panel", "Named $id by its last known record: $name")
    return name.replaceFirstChar { it.uppercase() }
}

/** D8: the name of [id]'s board card when the board shows it as another card than its printed one (a copy, CR 707.2); null
 * otherwise (its card shows itself: a split card's halves are its own names too). */
private fun copiedName(flow: FlowQuestions, play: TableBoard, id: ObjectId): String? {
    val obj = flow.engine?.obj(id)?.takeIf { !it.token && it.zone == arcanum.api.Zone.Battlefield } ?: return null
    val card = play.board.cards.firstOrNull { it.id == flow.atwCard(id) } ?: return null
    val face = play.definitions.firstOrNull { it.digest == card.definition }?.definition?.faces
        ?.let { faces -> faces.firstOrNull { it.faceId == card.faceId } ?: faces.firstOrNull() } ?: return null
    val printed = obj.definition.faces.map { it.name }
    return face.name.takeIf { face.name !in printed && face.parts.none { it.name in printed } }
}

private fun manaLabel(flow: FlowQuestions, play: TableBoard, use: ManaUse, group: List<ManaUse>): String = when (use) {
    is ManaUse.Ability -> if (ManaWays.lifeOf(use) > 0) useName(flow, play, use, null, "")
        else objectName(flow, play, use.source) + usedWith(flow, play, use) + " " + group.filterIsInstance<ManaUse.Ability>()
        .map { it.color?.symbol ?: 'C' }.distinct().joinToString("/")
    // Drawn as its own tile (PoolManaTile), never by this label
    is ManaUse.Pool -> Faults.placeholder("CastPanel", "pool mana labelled without its colour", "Pool mana", mapOf("index" to "${use.index}"))
    is ManaUse.Life -> "2 life"
    is ManaUse.Special -> use.objects.joinToString { objectName(flow, play, it) }
}

private fun colorName(symbol: Char) = when (symbol) {
    'W' -> "White"; 'U' -> "Blue"; 'B' -> "Black"; 'R' -> "Red"; 'G' -> "Green"; else -> "Colorless"
}
