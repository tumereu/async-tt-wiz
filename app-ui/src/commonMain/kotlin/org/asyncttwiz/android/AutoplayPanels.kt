package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import org.asyncttwiz.protocol.game.Autoplay
import org.asyncttwiz.protocol.game.Autoplays
import org.asyncttwiz.protocol.game.GameModel
import org.asyncttwiz.protocol.game.Remembered

/**
 * Autoplay (owner, 2026-12-06): this game's remembered answers of the viewer ([entries], from their settings for the game) and
 * how they change: [remember] one more (a "Remember" switch on when its question was answered), [clear] one (Table actions →
 * Autoplay). Null where the table has no game on engine state (tests of panels alone): no switch is shown.
 */
class AutoplayAccess(val viewer: String, val entries: List<Remembered>,
    /** Remembers the entry once the open decision with this id is answered ([rememberAutoplayAccess]). */
    val remember: (Remembered, arcanum.engine.decision.DecisionId) -> Unit, val clear: (Remembered) -> Unit)

/** The viewer's autoplay on this table ([AutoplayAccess]), provided by the table's toolkit. */
val LocalAutoplay = compositionLocalOf<AutoplayAccess?> { null }

/** Autoplay on [routes]' game, whose player's remembered answers are [entries] (null: no game shown): each change is sent as
 * their settings for the game (no event, SYS-071), made on the settings as they are then, and logged with what was remembered
 * or cleared. */
fun autoplayAccess(routes: EngineTableRoutes, entries: List<Remembered>?,
    later: (Remembered, arcanum.engine.decision.DecisionId) -> Unit = { entry, _ -> autoplayChange(routes, "remembered ${Autoplays.describe(entry)}",
        org.asyncttwiz.protocol.game.SettingsChange.Remember(entry)) }): AutoplayAccess? {
    if (entries == null) return null
    return AutoplayAccess(routes.viewer, entries, remember = later,
        clear = { entry -> autoplayChange(routes, "cleared ${Autoplays.describe(entry)} from Table actions", org.asyncttwiz.protocol.game.SettingsChange.Forget(entry)) })
}

/** Makes [change] of [routes]' game's autoplay where its device is, on its settings as they are then (no event, SYS-071), logged with [why]. */
private fun autoplayChange(routes: EngineTableRoutes, why: String, change: org.asyncttwiz.protocol.game.SettingsChange) {
    val game = routes.engine ?: return
    AppLog.info("decision", "Autoplay: $why")
    game.change(change)
    routes.pump()
}

/** [autoplayAccess] of the table's game, made again only when its remembered answers change (not at every board shown). */
@Composable
fun rememberAutoplayAccess(routes: EngineTableRoutes?): AutoplayAccess? {
    val entries by remember(routes) { derivedStateOf { routes?.engine?.observedShown?.settings?.autoplay?.remembered } }
    // An entry is remembered once its question's answer is in (the board shows that decision no longer open): remembered
    // before, the device would answer the open question by itself and the player's own answer, still on its way, be refused
    val open by remember(routes) { derivedStateOf { routes?.engine?.observedShown?.engine?.pending?.decision?.id } }
    val waiting = remember(routes) { mutableStateListOf<Pair<Remembered, arcanum.engine.decision.DecisionId>>() }
    LaunchedEffect(open, waiting.size) {
        val due = waiting.filter { it.second != open }
        if (due.isEmpty() || routes == null) return@LaunchedEffect
        waiting.removeAll(due)
        for ((entry, id) in due) autoplayChange(routes, "remembered ${Autoplays.describe(entry)} (Remember on as ${id.value} was answered)",
            org.asyncttwiz.protocol.game.SettingsChange.Remember(entry))
    }
    return remember(routes, entries) { routes?.let { r -> autoplayAccess(r, entries) { entry, id ->
        AppLog.info("decision", "Autoplay: Remember on: ${Autoplays.describe(entry)} remembered once ${id.value} is answered")
        waiting += entry to id
    } } }
}

/**
 * Autoplay's "Remember" switch on a question of the viewer's own whose answer can be remembered ([Autoplays.rememberable]: a
 * "you may" of a resolving spell or ability, the order of their triggers): on, the answer they give is remembered for the
 * rest of the game ([answered]). [switch]: where the switch stands, kept by the panel it is in ([rememberChoice]).
 */
class RememberChoice(private val access: AutoplayAccess, private val model: GameModel, private val decision: Decision, switch: MutableState<Boolean>) {
    var on by switch

    /** The viewer answered [answer]: remembered when the switch is on. */
    fun answered(answer: Answer) {
        if (!on) return
        val entry = Autoplays.entry(model, decision, answer)
        if (entry == null) { AppLog.warn("decision", "Autoplay: Remember on, but ${decision.kind} ${decision.id.value} answered $answer can't be remembered"); return }
        access.remember(entry, decision.id)
    }
}

/** The [RememberChoice] of the open [decision] of [flow], or null when it has no switch (not the viewer's own, nothing to
 * remember it by, or no game on engine state here). */
@Composable
fun rememberChoice(flow: FlowQuestions, decision: Decision): RememberChoice? {
    val access = LocalAutoplay.current ?: return null
    // TRN-176: nothing of a player's they control is remembered
    if (decision.player.value != access.viewer || (decision !is Decision.May && decision !is Decision.OrderTriggers)) return null
    val model = remember(decision.id) {
        flow.engine?.takeIf { it.pending?.decision?.id == decision.id }?.let { GameModel(it) }?.takeIf { Autoplays.rememberable(it, decision) }
    } ?: return null
    // STK-176: saved, so hiding the panel with its eye keeps it on (push review 2026-12-24: it came back off, and nothing was remembered)
    val asked = flow.asked(decision)
    val switch = androidx.compose.runtime.saveable.rememberSaveable(asked.value, key = "remember/${asked.value}") { mutableStateOf(false) }
    KeptInput("Remember of ${decision.id.value}", if (switch.value) "on" else "off")
    return remember(decision.id, access, switch) { RememberChoice(access, model, decision, switch) }
}

/** The "Remember" switch of [choice] ([what]: what it remembers, for accessibility). */
@Composable
fun RememberSwitch(choice: RememberChoice, what: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Switch(choice.on, { choice.on = it }, Modifier.semantics { contentDescription = "Remember"; stateDescription = if (choice.on) "On: $what" else "Off" },
            colors = SwitchDefaults.colors(checkedTrackColor = AutomatumViolet))
        Column {
            Text("Remember", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xff26343a))
            Text(what, fontSize = 10.sp, lineHeight = 12.sp, color = Color(0xff4b5a5f))
        }
    }
}

/** What a remembered entry's card is drawn as: the card [cardId] on [play]'s board, else one named [name] there (a token
 * gone since), else a card named so. */
private fun autoplayCard(play: TableBoard, viewer: String, key: String, cardId: String?, name: String): ChoiceCardData {
    val onBoard = cardId?.takeIf { id -> play.board.cards.any { it.id == id } }
        ?: play.board.cards.firstOrNull { card ->
            play.definitions.firstOrNull { it.digest == card.definition }?.definition?.faces?.any { it.name == name } == true
        }?.id
    return choiceCard(play, viewer, key, onBoard, true, name)
}

/**
 * Table actions → Autoplay (owner, 2026-12-06; TRN-010): this game's remembered answers and trigger groups, each drawn with its
 * card(s) (cards as cards, holding one inspects it) and its answer or order, each with its own clear button.
 */
@Composable
fun AutoplayPanel(play: TableBoard, viewer: String, access: AutoplayAccess, onDismiss: () -> Unit) {
    val inspector = remember { ChoiceInspector() }
    LaunchedEffect(Unit) {
        AppLog.info("decision", "Autoplay opened: ${access.entries.size} remembered" +
            access.entries.joinToString("") { "; ${Autoplays.describe(it)}" }.take(600))
    }
    TableMenuPanel(onDismiss, width = 440.dp, title = "Autoplay", gap = 8.dp) {
        if (access.entries.isEmpty()) Text("Nothing is remembered in this game. Turn on Remember as you answer a \"you may\" " +
            "or the order of your triggers, and it is answered so for you from then on.", fontSize = 12.sp, color = Color(0xff4b5a5f))
        else Text("Answered for you in this game, also by the other player's device while you are away; never in Control.",
            fontSize = 11.sp, color = Color(0xff4b5a5f))
        for ((i, entry) in access.entries.withIndex().reversed()) key(i, entry) {
            Row(Modifier.fillMaxWidth().background(Color(0xfff6f3fb), RoundedCornerShape(8.dp)).border(1.dp, Color(0x22000000), RoundedCornerShape(8.dp))
                .padding(6.dp).semantics(mergeDescendants = false) { contentDescription = "Remembered: ${autoplayWords(entry)}" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (entry) {
                    is Remembered.May -> {
                        val card = autoplayCard(play, viewer, "autoplay/$i", entry.cards.firstOrNull(), entry.ability.name)
                        ChoiceCardFace(card, Modifier.choiceCardGestures(card.key, tap = {}, hold = { inspector.hold(card, it) },
                            keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(if (entry.yes) "Yes" else "No", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AutomatumViolet)
                            CardText(entry.ability.text, style = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 14.sp, color = Color(0xff26343a)))
                        }
                    }
                    is Remembered.Order -> {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("In this order, the top one resolving first", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AutomatumViolet)
                            // Shown as the order panel shows them: the one that resolves first (put on the Stack last) at the top
                            for ((place, k) in entry.abilities.withIndex().reversed().withIndex()) {
                                val (at, ability) = k
                                val card = autoplayCard(play, viewer, "autoplay/$i/$at", entry.cards.getOrNull(at), ability.name)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(Modifier.size(20.dp).background(AutomatumViolet, CircleShape), contentAlignment = Alignment.Center) {
                                        Text("${place + 1}", color = Color.White, fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    ChoiceCardFace(card, Modifier.choiceCardGestures(card.key, tap = {}, hold = { inspector.hold(card, it) },
                                        keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
                                    CardText(ability.text, Modifier.weight(1f), style = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 14.sp,
                                        color = Color(0xff26343a)))
                                }
                            }
                        }
                    }
                }
                ManualActionSquare("Clear answer", "", tooltipName = "Clear: ask this again", bordered = false) { access.clear(entry) }
            }
        }
    }
    ChoiceInspection(inspector, play, viewer)
}

/** An entry in words, for accessibility and tests. */
fun autoplayWords(entry: Remembered): String = when (entry) {
    is Remembered.May -> "${if (entry.yes) "yes" else "no"} to ${entry.ability.name}: ${entry.question}"
    is Remembered.Order -> "the order of " + entry.abilities.reversed().joinToString(", then ") { it.name }
}
