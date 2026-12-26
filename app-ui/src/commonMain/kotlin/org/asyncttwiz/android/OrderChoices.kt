package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ReplacementOption
import arcanum.engine.decision.TriggerOption
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.Faults

/** [list] with the item at [from] moved to [to]. */
fun <T> List<T>.moved(from: Int, to: Int): List<T> =
    if (from == to || from !in indices || to !in indices) this else toMutableList().also { it.add(to, it.removeAt(from)) }

/**
 * STK-030 (owner gallery review, 2026-11-06): the order of triggers shown top to bottom as they resolve, the top first: the
 * engine's suggested order ([Decision.OrderTriggers.triggers], put on the Stack in that order, CR 603.3b) reversed. The
 * answer is the order they go on the Stack ([triggerAnswer]).
 */
fun suggestedTriggerOrder(decision: Decision.OrderTriggers): List<Int> = decision.triggers.map { it.index }.reversed()

/** The order [shown] (top first: resolves first) as the engine takes it: the first goes on the Stack first (CR 603.3b). */
fun triggerAnswer(shown: List<Int>): Answer.Order = Answer.Order(shown.reversed())

/**
 * A drag-to-reorder list (STK-030, owner gallery review 2026-11-06): one row per key in [keys]' order, each with a handle at
 * its left; dragging a handle up or down moves its row past the others ([move] from, to), the dragged row following the
 * finger. Each row offers "Move up" and "Move down" to accessibility services too. [row] draws a row's content after its
 * handle.
 */
@Composable
fun DragOrderList(keys: List<String>, move: (Int, Int) -> Unit, describe: (String) -> String,
    row: @Composable RowScope.(key: String, index: Int) -> Unit) {
    val heights = remember { mutableStateMapOf<String, Int>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val gap = with(LocalDensity.current) { 6.dp.toPx() }
    val current by rememberUpdatedState(keys)
    val moveNow by rememberUpdatedState(move)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.forEachIndexed { index, key ->
            // Owner, 2026-11-11 (30 triggers and more): each row keeps its composition as it moves, so a move doesn't compose
            // every row again and the dragged row's gesture goes on
            androidx.compose.runtime.key(key) {
                val lifted = dragging == key
                val actions = listOfNotNull(
                    CustomAccessibilityAction("Move up") { moveNow(index, index - 1); true }.takeIf { index > 0 },
                    CustomAccessibilityAction("Move down") { moveNow(index, index + 1); true }.takeIf { index < keys.lastIndex })
                Row(Modifier.fillMaxWidth().zIndex(if (lifted) 1f else 0f)
                    .onSizeChanged { heights[key] = it.height }
                    .graphicsLayer { translationY = if (lifted) offset else 0f; shadowElevation = if (lifted) 8f else 0f }
                    .background(if (lifted) Color(0xfff6f3fb) else Color.White, RoundedCornerShape(8.dp))
                    .border(1.dp, if (lifted) AutomatumViolet else Color(0x22000000), RoundedCornerShape(8.dp))
                    .semantics { contentDescription = describe(key); customActions = actions }
                    .padding(end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(width = 36.dp, height = 44.dp).pointerInput(key) {
                        detectVerticalDragGestures(onDragStart = { dragging = key; offset = 0f },
                            onDragEnd = { dragging = null; offset = 0f }, onDragCancel = { dragging = null; offset = 0f }) { change, dy ->
                            change.consume()
                            offset += dy
                            val at = current.indexOf(key)
                            if (offset > 0 && at < current.lastIndex) {
                                val next = (heights[current[at + 1]] ?: 0) + gap
                                if (offset > next / 2) { moveNow(at, at + 1); offset -= next }
                            } else if (offset < 0 && at > 0) {
                                val previous = (heights[current[at - 1]] ?: 0) + gap
                                if (-offset > previous / 2) { moveNow(at, at - 1); offset += previous }
                            }
                        }
                    }.semantics { contentDescription = "Drag to reorder" }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.DragHandle, null, Modifier.size(22.dp), tint = Color(0xff78909c))
                    }
                    // Its place: 1 is the first (resolves or applies first)
                    Box(Modifier.size(20.dp).background(AutomatumViolet, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", color = Color.White, fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    row(key, index)
                }
            }
        }
    }
}

/** A row's card and its whole line (a trigger's, a replacement effect's): holding the card inspects it, a tap on it flashes it on the
 * battlefield while it is there (STK-262, [why] saying which row); [about] (STK-183): what the row is about besides, at its right. */
@Composable
private fun RowScope.OrderRowContent(card: ChoiceCardData, line: String, inspector: ChoiceInspector, why: String,
    about: (@Composable RowScope.() -> Unit)? = null) {
    val locate = LocalBoardLocate.current
    ChoiceCardFace(card, Modifier.choiceCardGestures(card.key, tap = { locate.flashOnBattlefield(card.cardId, why) },
        hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved))
    CardText(line, Modifier.weight(1f), color = Color(0xff26343a),
        style = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 14.sp))
    about?.invoke(this)
}

/**
 * STK-183 (owner, 2026-12-23): what a trigger to order is about besides its source and line, where one ability of one source triggered more
 * than once on different objects, players or amounts (CR 603.3b, [arcanum.engine.decision.TriggerOption.event]): the [objects] (drawn as
 * small cards), the [players] (named) or the [amount]. Only what differs among that ability's triggers, so their rows tell apart.
 */
data class TriggerAbout(val objects: List<ObjectId> = emptyList(), val players: List<PlayerId> = emptyList(), val amount: Int? = null) {
    val empty: Boolean get() = objects.isEmpty() && players.isEmpty() && amount == null
}

/** STK-183: [TriggerAbout] of each of [triggers] by its index, for those of one ability of one source triggered more than once whose events
 * differ: the event's objects in the roles that differ among them, its players and its amount (or X) where those differ. HIS-062: only
 * the objects that may be [drawn] ([drawnBeside]): the cards an opponent drew are left out, and their rows then say nothing of them. */
fun triggerAbouts(triggers: List<TriggerOption>, drawn: (ObjectId) -> Boolean = { true }): Map<Int, TriggerAbout> {
    val out = HashMap<Int, TriggerAbout>()
    val groups = triggers.mapNotNull { t -> t.event?.let { t to it } }.groupBy { (t, _) -> Triple(t.source, t.origin, t.text) }.values
        .filter { it.size > 1 }
    for (group in groups) {
        val events = group.map { it.second }
        fun ids(event: arcanum.engine.state.TriggerEvent, role: arcanum.api.EventRole) = event.objects.filter { it.role == role }.flatMap { it.ids }
        val roles = events.flatMap { e -> e.objects.map { it.role } }.distinct().filter { role -> events.map { ids(it, role) }.distinct().size > 1 }
        val players = events.map { it.players }.distinct().size > 1
        val amounts = events.map { it.amount ?: it.x }.distinct().size > 1
        for ((trigger, e) in group) {
            val about = TriggerAbout(roles.flatMap { ids(e, it) }.distinct().filter(drawn), if (players) e.players.distinct() else emptyList(),
                if (amounts) e.amount ?: e.x else null)
            if (!about.empty) out[trigger.index] = about
        }
    }
    return out
}

/** STK-183: a trigger row's [about] at its right: its objects as small cards (holding one inspects it, a tap flashes it on the battlefield,
 * STK-262), its players by name, its amount; [row] is the row's place, for the log. */
@Composable
private fun TriggerAboutView(about: TriggerAbout, cards: List<ChoiceCardData>, names: Map<String, String>, inspector: ChoiceInspector,
    row: Int) {
    val locate = LocalBoardLocate.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (card in cards) ChoiceCardFace(card, Modifier.choiceCardGestures(card.key,
            tap = { locate.flashOnBattlefield(card.cardId, "what row ${row + 1} of the trigger order is about") },
            hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
        for (player in about.players) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Person, null, Modifier.size(16.dp), tint = MenuInk)
            Text(org.asyncttwiz.automatum.PlayerNames.of(names, player.value, "A player", "TriggerAboutView"), fontSize = 11.sp, maxLines = 1)
        }
        about.amount?.let { amount ->
            Box(Modifier.border(1.dp, AutomatumViolet, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                Text("$amount", color = AutomatumViolet, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** STK-183: [about] in words, for a row's description and the log: "about Hillside Cub", "about Bob", "about 3". */
fun triggerAboutWords(about: TriggerAbout, cards: List<ChoiceCardData>, names: Map<String, String>): String =
    "about " + (cards.map { it.name } + about.players.map { org.asyncttwiz.automatum.PlayerNames.of(names, it.value, "A player", "TriggerAboutView") } +
        listOfNotNull(about.amount?.toString())).joinToString(", ")

/** STK-022 (fault 2YMNXT: the speed rule's trigger read "Trigger 1"): the card of [trigger] when the rules give it a player with no
 * source: an ability card named after the rule ("Speed"), as its Stack entry is; null for any other trigger. */
fun ruleTriggerCard(trigger: arcanum.engine.decision.TriggerOption): ChoiceCardData? {
    val rule = org.asyncttwiz.automatum.StackAbilityText.ruleName(trigger.source, trigger.origin) ?: return null
    return ChoiceCardData("trigger/${trigger.index}", null, rule, null, shown = true,
        ability = StackAbilityShown(triggered = true, source = rule, text = trigger.text.orEmpty().trim()))
}

/**
 * STK-030, CR 603.3b (owner gallery review, 2026-11-06): triggers to order as a drag-to-reorder list, each its source's
 * card with its own line, opening in the suggested order with the one that resolves first at the top; OK puts them on.
 */
@Composable
fun OrderTriggersSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, decision: Decision.OrderTriggers,
    names: Map<String, String>) {
    val viewer = LocalChoiceFrame.current.viewer
    val inspector = remember(decision.id) { ChoiceInspector() }
    // STK-176: saved, so hiding the panel with the eye keeps the order arranged
    var order by androidx.compose.runtime.saveable.rememberSaveable(decision.id.toString(), key = "triggers/${decision.id.value}") { mutableStateOf(suggestedTriggerOrder(decision)) }
    KeptInput("trigger order of ${decision.id.value} (top resolves first)", order)
    val triggers = decision.triggers.associateBy { it.index }
    // STK-183 (owner, 2026-12-23): what each of one ability's triggers is about, where they differ
    val abouts = remember(decision.id, IdentityKey(play)) { triggerAbouts(decision.triggers) { drawnBeside(flow, it) } }
    val aboutCards = remember(decision.id, IdentityKey(play)) {
        abouts.mapValues { (index, about) -> about.objects.map { choiceCardOf(flow, play, viewer, it).copy(key = "trigger/$index/about/$it") } }
    }
    // 3UE2NW: what each row is made of, so a report of the panel explains itself
    LaunchedEffect(decision.id) {
        AppLog.info("decision", "Order triggers ${decision.id.value}: " + decision.triggers.joinToString("; ") { trigger ->
            val source = trigger.source
            "#${trigger.index} source ${source ?: "none"}, origin ${trigger.origin ?: "none"}" +
                (source?.let { " (${objectName(flow, play, it)}, shown ${flow.shown(it)})" } ?: "") + ", text ${trigger.text ?: "none"}" +
                (trigger.event?.let { e -> ", event objects ${e.objects.joinToString { "${it.role}=${it.ids}" }} players ${e.players} amount ${e.amount} x ${e.x}" } ?: "") +
                (abouts[trigger.index]?.let { ", shown " + triggerAboutWords(it, aboutCards[trigger.index].orEmpty(), names) } ?: "")
        })
    }
    fun lineOf(index: Int): String {
        val trigger = triggers[index] ?: return Faults.placeholder("OrderTriggersSection", "trigger row without its trigger",
            "Trigger ${index + 1}", mapOf("decision" to decision.id.value, "index" to "$index"))
        val source = trigger.source
        // The ability's own text (public as it goes on the Stack); a keyword's trigger ("Offspring") reads as the keyword's
        // printed line on its source, when the source may be shown
        trigger.text?.let { text ->
            val rules = source?.takeIf(flow::shown)?.let { rulesTextOf(play, flow.atwCard(it)) }
            return org.asyncttwiz.automatum.StackAbilityText.keywordLine(text, rules) ?: text
        }
        return Faults.placeholder("OrderTriggersSection", "trigger without its text",
            source?.let { "${objectName(flow, play, it)}'s triggered ability" } ?: "Trigger ${index + 1}",
            mapOf("decision" to decision.id.value, "index" to "$index", "source" to source.toString()))
    }
    fun cardOf(index: Int): ChoiceCardData {
        val source = triggers[index]?.source
        triggers[index]?.let(::ruleTriggerCard)?.let { return it }
        return (source?.let { choiceCardOf(flow, play, viewer, it) } ?: ChoiceCardData("trigger/$index", null,
            Faults.placeholder("OrderTriggersSection", "trigger without a source", "Trigger ${index + 1}",
                mapOf("decision" to decision.id.value, "index" to "$index")), null, shown = true))
            .copy(key = "trigger/$index")
    }
    // Owner, 2026-11-11 (30 triggers and more): each row's card and line worked out once, not again at every move
    val lines = remember(decision.id, IdentityKey(play)) { HashMap<Int, String>() }
    val cards = remember(decision.id, IdentityKey(play)) { HashMap<Int, ChoiceCardData>() }
    fun line(index: Int): String = lines.getOrPut(index) { lineOf(index) }
    fun card(index: Int): ChoiceCardData = cards.getOrPut(index) { cardOf(index) }
    Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
        DragOrderList(order.map { "$it" }, { from, to -> order = order.moved(from, to) },
            describe = { key -> "Trigger: ${line(key.toInt())}" + (abouts[key.toInt()]?.let { about ->
                " (" + triggerAboutWords(about, aboutCards[key.toInt()].orEmpty(), names) + ")" } ?: "") }) { key, place ->
            val index = key.toInt()
            val about = abouts[index]
            OrderRowContent(card(index), line(index), inspector, "the source of row ${place + 1} of the trigger order",
                about?.let { { TriggerAboutView(it, aboutCards[index].orEmpty(), names, inspector, place) } })
        }
        // Autoplay (owner 2026-12-06): Remember keeps these triggers as a group in this order ("I don't care", the order locked)
        val keep = rememberChoice(flow, decision)
        keep?.let { RememberSwitch(it, "Put these triggers on in this order for the rest of this game") }
        OkRow(decision, true) { if (cast.answer(triggerAnswer(order))) keep?.answered(triggerAnswer(order)) }
    }
    ChoiceInspection(inspector, play, viewer)
}

/**
 * STK-030, CR 616.1 (owner gallery review, 2026-11-06): which replacement effects apply first as a drag-to-reorder
 * preference list, each its source's card with its whole text, in the engine's order at first; OK applies them in this
 * order, skipping those no longer applicable, and asks again only when a new one appears ([FlowQuestions.answerReplacements]).
 */
@Composable
fun ReplacementOrderSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, decision: Decision.ChooseReplacement) {
    val viewer = LocalChoiceFrame.current.viewer
    val inspector = remember(decision.id) { ChoiceInspector() }
    // STK-176: saved, so hiding the panel with the eye keeps the order arranged
    var order by androidx.compose.runtime.saveable.rememberSaveable(decision.id.toString(), key = "replacements/${decision.id.value}") { mutableStateOf(decision.options.map { it.index }) }
    KeptInput("replacement order of ${decision.id.value}", order)
    val options = decision.options.associateBy { it.index }
    // A replacement without a source may be the game rules' own; one with neither a source nor a text can't be described
    fun name(option: ReplacementOption) = option.source?.let { objectName(flow, play, it) }
        ?: if (option.text != null) "Replacement ${option.index + 1}"
        else Faults.placeholder("ReplacementOrderSection", "replacement without a source or text", "Replacement ${option.index + 1}",
            mapOf("decision" to decision.id.value, "index" to "${option.index}"))
    fun card(option: ReplacementOption): ChoiceCardData =
        (option.source?.let { choiceCardOf(flow, play, viewer, it) } ?: ChoiceCardData("replacement/${option.index}", null, name(option), null,
            shown = true)).copy(key = "replacement/${option.index}")
    Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
        DragOrderList(order.map { "$it" }, { from, to -> order = order.moved(from, to) },
            describe = { key -> options.getValue(key.toInt()).let { "Replacement: ${it.text ?: name(it)}" } }) { key, place ->
            val option = options.getValue(key.toInt())
            OrderRowContent(card(option), option.text ?: name(option), inspector, "the source of row ${place + 1} of the replacement order")
        }
        OkRow(decision, true) { cast.answerReplacements(decision, order.map(options::getValue)) }
    }
    ChoiceInspection(inspector, play, viewer)
}

/**
 * STK-054, CR 608.2g, 707.10d (owner, 2026-12-25): several spells to cast one after another, or copies to put on the Stack, in order: the
 * list triggers are ordered in, a row for each with its card and the card's text, 1 at the top. OK answers them from the top down: the
 * first is cast, or goes on the Stack, first. STK-289, CR 404.3 (owner, 2026-12-25): the cards going to the chooser's graveyard at the same
 * time too, the top row the top of the graveyard; the cards of a merged creature each as itself ([mergedFaces]).
 */
@Composable
fun OrderCardsSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, decision: Decision.ChooseObjects, shape: ObjectsShape) {
    val viewer = LocalChoiceFrame.current.viewer
    val inspector = remember(decision.id) { ChoiceInspector() }
    // STK-176, STK-055: saved, so hiding the panel with the eye keeps the order arranged, and asked again on a new board it is kept
    val asked = cast.asked(decision)
    var kept by androidx.compose.runtime.saveable.rememberSaveable(asked.value, key = "rows/${asked.value}") {
        mutableStateOf(decision.options.map { it.toString() }) }
    val ids = decision.options.associateBy { it.toString() }
    val order = kept.filter { it in ids }.let { it + (ids.keys - it.toSet()) }
    KeptInput("order of ${decision.id.value} (the first at the top)", order)
    val faces = remember(decision.id) { mergedFaces(flow.engine, decision.options) }
    val cards = remember(decision.id, IdentityKey(play)) { ids.mapValues { (_, id) -> choiceCardOf(flow, play, viewer, id, face = faces[id] ?: id) } }
    // A card without words of its own reads as its name
    val lines = remember(decision.id, IdentityKey(play)) { ids.mapValues { (key, id) ->
        if (!flow.shown(id)) cards.getValue(key).name else spellText(rulesTextOf(play, flow.atwCard(faces[id] ?: id))) ?: cards.getValue(key).name } }
    LaunchedEffect(decision.id) {
        AppLog.info("decision", "${shape.title} ${decision.id.value}: " + decision.options.joinToString("; ") { "$it ${cards.getValue(it.toString()).name}" })
    }
    Section(shape.title, shape.instruction) {
        DragOrderList(order, { from, to -> kept = order.moved(from, to) },
            describe = { key -> "${cards.getValue(key).name}: ${lines.getValue(key)}" }) { key, place ->
            OrderRowContent(cards.getValue(key), lines.getValue(key), inspector, "row ${place + 1} of ${shape.title}")
        }
        OkRow(decision, true) { cast.answerWith(Answer.Objects(order.map(ids::getValue)), emptyList()) }
    }
    ChoiceInspection(inspector, play, viewer)
}
