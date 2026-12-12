package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.game.Macro
import org.asyncttwiz.protocol.game.MacroCommand
import org.asyncttwiz.protocol.game.MacroShown
import org.asyncttwiz.protocol.game.MacroSlot
import org.asyncttwiz.protocol.game.MacroStep
import org.asyncttwiz.protocol.game.Macros
import org.asyncttwiz.protocol.game.Qualifier

/** Macros (owner, 2026-12-06): the words of the table's macro bands, the same on every platform (tests read them). */
object MacroWords {
    /** STK-246: the recording band. */
    fun recording(steps: Int): String = "Recording · $steps ${if (steps == 1) "step" else "steps"}"

    /** HIS-279: the other player's repeat played back, by [name]. */
    fun playback(name: String, steps: Int, rounds: Int): String = "$name repeats ${Macros.sized(steps)} ×$rounds"

    /** HIS-279, STK-252: where a repeat is. */
    fun round(round: Int, rounds: Int): String = "round $round / $rounds"

    /** STK-252: the player's own repeat going on. */
    fun running(steps: Int, rounds: Int): String = "Repeating ${Macros.sized(steps)} ×$rounds"

    /** STK-249: the review's repeat button. */
    fun repeat(rounds: Int): String = "Repeat ×$rounds"

    /** STK-247: a qualifier as its chip says it. */
    fun label(q: Qualifier): String = Macros.label(q)

    /** The rounds a repeat asks for, from a typed or stepped [value]: 1 to [Macros.MAX_ROUNDS] (STK-253). */
    fun rounds(value: Int): Int = value.coerceIn(1, Macros.MAX_ROUNDS)
}

/** Macros on [routes]' game: [command] made where its device is, logged. */
fun macroCommand(routes: EngineTableRoutes, command: MacroCommand) {
    val game = routes.engine ?: return
    AppLog.info("macro", "Macro command from the table: $command")
    game.macro(command)
    routes.pump()
}

/** What a macro slot's card is drawn as: the card [slot] names on [play]'s board, else one named so there (a token gone since),
 * else a card named so. */
private fun macroCard(play: TableBoard, viewer: String, key: String, slot: MacroSlot): ChoiceCardData {
    val onBoard = slot.card?.takeIf { id -> play.board.cards.any { it.id == id } }
        ?: play.board.cards.firstOrNull { card ->
            play.definitions.firstOrNull { it.digest == card.definition }?.definition?.faces?.any { it.name == slot.name } == true
        }?.id
    return choiceCard(play, viewer, key, onBoard, true, slot.name)
}

/** The colour a chip worth a look is outlined with (STK-249: other qualifiers would choose otherwise). */
private val MacroMarked = Color(0xffd08a00)
private val MacroInk = Color(0xff26343a)

/**
 * STK-247: a qualifier chip: [label] in a small rounded box, a tap opening its [choices]; [marked] outlines it (STK-249).
 */
@Composable
fun MacroChip(label: String, choices: List<Qualifier>, marked: Boolean, describe: String, onChoose: (Qualifier) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Text(label, Modifier.testTag("macro-chip").semantics { contentDescription = "$describe: $label${if (marked) ", worth a look" else ""}" }
            .background(Color(0xfff6f3fb), RoundedCornerShape(10.dp))
            .border(if (marked) 2.dp else 1.dp, if (marked) MacroMarked else Color(0x33000000), RoundedCornerShape(10.dp))
            .clickable(enabled = choices.size > 1) { open = true }.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = 11.sp, lineHeight = 13.sp, color = AutomatumViolet, fontWeight = FontWeight.Medium, maxLines = 1)
        DropdownMenu(open, { open = false }) {
            for (q in choices) DropdownMenuItem(text = { Text(MacroWords.label(q), fontSize = 13.sp) }, onClick = { open = false; onChoose(q) })
        }
    }
}

/** A step's cards with their chips (STK-247): each object it names drawn as a card with its qualifier chip under it, and the
 * chip of its answer when it has one. */
@Composable
private fun StepChips(play: TableBoard, viewer: String, index: Int, step: MacroStep, inspector: ChoiceInspector, routes: EngineTableRoutes?,
    showCards: Boolean = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        val slots = if (step.kind == "ManaPayment") emptyList() else step.slots.withIndex().toList()
        for ((j, slot) in slots) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (showCards) {
                val card = macroCard(play, viewer, "macro/$index/$j", slot)
                ChoiceCardFace(card, Modifier.choiceCardGestures(card.key, tap = {}, hold = { inspector.hold(card, it) },
                    keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
            }
            MacroChip(MacroWords.label(slot.qualifier), slot.choices, slot.differs, "Step ${index + 1} ${slot.name}") { q ->
                routes?.let { macroCommand(it, MacroCommand.SetQualifier(index, j, q)) }
            }
        }
        step.answer?.let { answer ->
            MacroChip(MacroWords.label(answer), step.answerChoices, false, "Step ${index + 1} answer") { q ->
                routes?.let { macroCommand(it, MacroCommand.SetQualifier(index, -1, q)) }
            }
        }
    }
}

/**
 * Macros' bands over the table (owner, 2026-12-06): the recording ("Recording · <n> steps", its chips, Stop; STK-246, STK-247),
 * the player's own repeat ("Repeating …", Stop; once it ended how, with Close; STK-252) and the other player's repeat played
 * back ("<name> repeats a 6-step macro ×100", "round 12 / 100", Skip to end, Skip 10, Stop here; HIS-279). Under the review
 * panel (STK-249) while a stopped recording waits for Repeat or Cancel.
 */
@Composable
fun MacroBands(routes: EngineTableRoutes, play: TableBoard, viewer: String, names: Map<String, String>, macros: MacroShown?,
    modifier: Modifier = Modifier) {
    macros ?: return
    val inspector = remember { ChoiceInspector() }
    Column(modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        macros.playback?.let { p ->
            val name = names[p.author] ?: "The other player"
            MacroBand(MacroWords.playback(name, p.steps, p.rounds), MacroWords.round(p.round, p.rounds) + if (p.stopping) " · stops at your next point" else "") {
                MacroButton("Skip to end") { macroCommand(routes, MacroCommand.Skip(null)) }
                MacroButton("Skip 10") { macroCommand(routes, MacroCommand.Skip(10)) }
                MacroButton("Stop here", enabled = !p.stopping) { macroCommand(routes, MacroCommand.StopHere) }
            }
        }
        macros.run?.let { r ->
            val ended = r.waiting?.takeIf { r.ended }
            if (ended != null) MacroBand(ended, null) { MacroButton("Close") { macroCommand(routes, MacroCommand.StopRun) } }
            else MacroBand(MacroWords.running(r.steps, r.rounds), MacroWords.round(r.round, r.rounds) + (r.waiting?.let { " · $it" } ?: "")) {
                MacroButton("Stop") { macroCommand(routes, MacroCommand.StopRun) }
            }
        }
        macros.recording?.takeIf { !it.reviewing }?.let { d ->
            MacroBand(MacroWords.recording(d.steps.size), null) { MacroButton("Stop recording") { macroCommand(routes, MacroCommand.StopRecording) } }
            // STK-247: the chips of the choices made so far, the newest last
            val chosen = d.steps.withIndex().filter { (_, s) -> s.answer != null || (s.slots.isNotEmpty() && s.kind != "ManaPayment") }
            if (chosen.isNotEmpty()) Row(Modifier.background(Color(0xeeffffff), RoundedCornerShape(8.dp)).horizontalScroll(rememberScrollState())
                .padding(6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((i, s) in chosen.takeLast(6)) StepChips(play, viewer, i, s, inspector, routes, showCards = true)
            }
        }
    }
    macros.recording?.takeIf { it.reviewing }?.let { d -> MacroReviewPanel(routes, play, viewer, d.steps) }
    ChoiceInspection(inspector, play, viewer)
}

/** A macro band's look: dark, rounded, its words and buttons on one line, [detail] small under the words. */
@Composable
private fun MacroBand(text: String, detail: String?, buttons: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .72f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp)
        .semantics(mergeDescendants = false) { contentDescription = text + (detail?.let { " · $it" } ?: "") },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            Text(text, color = Color.White, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
            if (detail != null) Text(detail, color = Color.White.copy(alpha = .85f), fontSize = 11.sp, lineHeight = 13.sp)
        }
        buttons()
    }
}

/** A band's button: an icon with its name (holding it says what it does). */
@Composable
private fun MacroButton(name: String, enabled: Boolean = true, onClick: () -> Unit) {
    ManualActionSquare(name, "", enabled, fill = Color.White, onClick = onClick)
}

/** STK-249, STK-253: the number of rounds, with − and + (1 to [Macros.MAX_ROUNDS]). */
@Composable
private fun RoundsStepper(rounds: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ManualActionSquare("Decrease rounds", "", rounds > 1, bordered = false) { onChange(MacroWords.rounds(rounds - if (rounds > 10) 10 else 1)) }
        Text("×$rounds", Modifier.widthIn(min = 44.dp).semantics { contentDescription = "Rounds $rounds" }, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            color = MacroInk, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        ManualActionSquare("Increase rounds", "", rounds < Macros.MAX_ROUNDS, bordered = false) { onChange(MacroWords.rounds(rounds + if (rounds >= 10) 10 else 1)) }
    }
}

/** A step's line: its place and what it is. */
@Composable
private fun StepLine(index: Int, step: MacroStep) {
    Text("${index + 1} · ${step.text}", fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, color = MacroInk)
}

/**
 * STK-249 (spec point 4): the recorded round under review: each step drawn with its cards and its chips, still changeable, the
 * choices other qualifiers would make otherwise outlined; the rounds and "Repeat ×N", or Cancel (the round stays played).
 */
@Composable
fun MacroReviewPanel(routes: EngineTableRoutes?, play: TableBoard, viewer: String, steps: List<MacroStep>, onRepeat: ((Int) -> Unit)? = null,
    onCancel: (() -> Unit)? = null) {
    val inspector = remember { ChoiceInspector() }
    var rounds by remember { mutableIntStateOf(10) }
    val cancel = onCancel ?: { routes?.let { macroCommand(it, MacroCommand.CancelRecording) }; Unit }
    LaunchedEffect(Unit) { AppLog.info("macro", "Review opened: ${Macros.describe(Macro("review", steps))}".take(1200)) }
    TableMenuPanel(cancel, width = 520.dp, title = "Macro · ${steps.size} steps", gap = 8.dp) {
        val marked = steps.sumOf { s -> s.slots.count { it.differs } }
        Text(if (marked > 0) "Each later round chooses as its chip says. The outlined ones would choose something else another way: worth a look."
            else "Each later round chooses as its chip says; tap one to change it.", fontSize = 11.sp, color = Color(0xff4b5a5f))
        for ((i, step) in steps.withIndex()) Column(Modifier.fillMaxWidth().background(Color(0xfff8f8f8), RoundedCornerShape(8.dp)).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StepLine(i, step)
            if (step.slots.isNotEmpty() || step.answer != null) StepChips(play, viewer, i, step, inspector, routes)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RoundsStepper(rounds) { rounds = it }
            Spacer(Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MenuButton("Cancel", Modifier.weight(1f)) { cancel() }
            MenuButton(MacroWords.repeat(rounds), Modifier.weight(1f), fill = AutomatumViolet) {
                if (onRepeat != null) onRepeat(rounds) else routes?.let { macroCommand(it, MacroCommand.Repeat(rounds)) }
            }
        }
    }
    ChoiceInspection(inspector, play, viewer)
}

/**
 * STK-250 (spec point 5): Table actions → Macros: the macros saved in this game, each drawn with its steps' cards, to repeat
 * again with a new number of rounds or delete.
 */
@Composable
fun MacrosPanel(play: TableBoard, viewer: String, macros: List<Macro>, onRepeat: (Macro, Int) -> Unit, onDelete: (Macro) -> Unit, onDismiss: () -> Unit) {
    val inspector = remember { ChoiceInspector() }
    LaunchedEffect(Unit) { AppLog.info("macro", "Macros opened: ${macros.size} saved" + macros.joinToString("") { "; ${it.id.take(8)} ${it.steps.size} steps" }) }
    TableMenuPanel(onDismiss, width = 520.dp, title = "Macros (experimental)", gap = 8.dp) {
        if (macros.isEmpty()) Text("No macros in this game yet. Table actions → Record macro (experimental) records one round of your own actions to repeat.",
            fontSize = 12.sp, color = Color(0xff4b5a5f))
        for ((m, macro) in macros.withIndex().reversed()) key(macro.id) {
            var rounds by remember { mutableIntStateOf(10) }
            Column(Modifier.fillMaxWidth().background(Color(0xfff6f3fb), RoundedCornerShape(8.dp)).border(1.dp, Color(0x22000000), RoundedCornerShape(8.dp))
                .padding(6.dp).semantics(mergeDescendants = false) { contentDescription = "Macro of ${macro.steps.size} steps" },
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${macro.steps.size} steps: " + macro.steps.joinToString(" · ") { it.text }, fontSize = 12.sp, lineHeight = 15.sp, color = MacroInk, maxLines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val shown = macro.steps.flatMap { it.slots }.distinctBy { it.card ?: it.name }.take(8)
                    for ((j, slot) in shown.withIndex()) {
                        val card = macroCard(play, viewer, "macros/$m/$j", slot)
                        ChoiceCardFace(card, Modifier.choiceCardGestures(card.key, tap = {}, hold = { inspector.hold(card, it) },
                            keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RoundsStepper(rounds) { rounds = it }
                    MenuButton(MacroWords.repeat(rounds), Modifier.weight(1f), fill = AutomatumViolet) { onRepeat(macro, rounds) }
                    ManualActionSquare("Delete macro", "", tooltipName = "Delete this macro", bordered = false) { onDelete(macro) }
                }
            }
        }
    }
    ChoiceInspection(inspector, play, viewer)
}

/**
 * Macros on this table (owner, 2026-12-06): the viewer's saved macros ([saved], from their settings for the game) and what Table
 * actions does with them: [record] a round (while [recordable]; else greyed, holding it says [notRecordable]), [repeat] a saved
 * one, [delete] one.
 */
class MacroAccess(val viewer: String, val saved: List<Macro>, val recordable: Boolean, val notRecordable: String?,
    val record: () -> Unit, val repeat: (Macro, Int) -> Unit, val delete: (Macro) -> Unit)

/** [MacroAccess] of [routes]' game (null: no game on engine state here), made again only when what it reads changes. */
@Composable
fun rememberMacroAccess(routes: EngineTableRoutes?): MacroAccess? {
    val saved by remember(routes) { derivedStateOf { routes?.engine?.observedShown?.settings?.macros } }
    val busy by remember(routes) { derivedStateOf { routes?.engine?.observedShown?.let { s ->
        when {
            s.macros?.recording != null -> "A recording goes on."
            s.macros?.run?.let { !it.ended } == true -> "A repeat goes on."
            s.behind -> "Catch up first: a recording starts where the game is."
            s.drafting -> "Finish what you are doing first."
            else -> null
        }
    } } }
    return remember(routes, saved, busy) {
        routes?.takeIf { saved != null }?.let { r -> MacroAccess(r.viewer, saved.orEmpty(), busy == null, busy,
            record = { macroCommand(r, MacroCommand.Record) },
            repeat = { m, n -> macroCommand(r, MacroCommand.RepeatSaved(m.id, n)) },
            delete = { m -> macroCommand(r, MacroCommand.Delete(m.id)) }) }
    }
}

/** The macro bands over [scene]'s board, at its bottom above the player's hand ([MacroBands]). */
@Composable
fun MacroBandsHost(routes: EngineTableRoutes, play: TableBoard, scene: TableScene, names: Map<String, String>) {
    val macros by remember(routes) { derivedStateOf { routes.engine?.observedShown?.macros } }
    val shown = macros ?: return
    val board = scene.boardArea ?: return
    Box(Modifier.offset(board.x.dp, board.y.dp).size(board.width.dp, board.height.dp), contentAlignment = Alignment.BottomCenter) {
        MacroBands(routes, play, routes.viewer, names, shown, Modifier.widthIn(max = 560.dp))
    }
}
