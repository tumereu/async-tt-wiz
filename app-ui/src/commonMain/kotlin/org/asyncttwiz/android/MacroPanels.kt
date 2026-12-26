package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.Macro
import org.asyncttwiz.protocol.game.MacroAsk
import org.asyncttwiz.protocol.game.MacroCause
import org.asyncttwiz.protocol.game.MacroCommand
import org.asyncttwiz.protocol.game.MacroDraft
import org.asyncttwiz.protocol.game.MacroLine
import org.asyncttwiz.protocol.game.MacroPick
import org.asyncttwiz.protocol.game.MacroPlayback
import org.asyncttwiz.protocol.game.MacroSlot
import org.asyncttwiz.protocol.game.MacroStep
import org.asyncttwiz.protocol.game.Macros

/** Macros (owner, 2026-12-06, 2026-12-23): the words of the table's macro bars and panels, the same on every platform (tests
 * read them); what a qualifier, a stop or a notice is called is [Macros]'. */
object MacroWords {
    /** How long a macro is: "1 step", "6 steps". */
    fun stepCount(count: Int): String = if (count == 1) "1 step" else "$count steps"

    /** STK-271: the recording bar. */
    fun recording(steps: Int): String = if (steps == 0) "Recording" else "Recording · ${stepCount(steps)}"

    /** STK-271, STK-246: how many of [steps] the bar counts while recording: what the player did and chose, no pass. */
    fun counted(steps: List<MacroStep>): Int = steps.count { it.input !is arcanum.engine.input.Input.PassPriority }

    /** STK-271: under it, what came last, as the review lists it, or that the round holds more than a macro may. */
    fun latest(steps: List<MacroStep>, tooLong: Boolean, name: (PlayerId) -> String): String = when {
        tooLong -> "Too long: a macro holds at most ${Macros.MAX_STEPS} steps"
        steps.isEmpty() -> "Play one round: each thing you do is a step"
        else -> when (val line = Macros.lines(steps).last()) {
            is MacroLine.Step -> if (counted(steps) == 0) Macros.passed(listOf(line.step)) else step(line.number, line.step, name)
            is MacroLine.Passes -> line.text
        }
    }

    /** STK-249: a step as the review lists it: its [number], what it does and what it chose, a player by [name]. */
    fun step(number: Int, step: MacroStep, name: (PlayerId) -> String): String = "$number · ${Macros.words(step, name)}"

    /** STK-247 (owner 2026-12-23): what the player is asked of a choice that can be meant in several ways, of [objects] objects. */
    fun question(objects: Int): String = if (objects == 1) "Which one each round?" else "Which $objects each round?"

    /** STK-247: under the question, the step it is about and how many there were to choose from. */
    fun about(number: Int, step: MacroStep, pick: MacroPick, name: (PlayerId) -> String): String {
        val chosen = pick.slots.size
        val among = when {
            pick.copies > chosen -> "There were ${pick.copies} to choose from."
            chosen == 1 -> "It was the only one this time."
            else -> "They were the only ones this time."
        }
        return "Step $number: ${Macros.words(step, name)}. $among"
    }

    /** HIS-279: the other player's repeat, by [name]. */
    fun playback(name: String, steps: Int, rounds: Int): String = "$name repeats ${Macros.sized(steps)} ×$rounds"

    /** HIS-279, STK-252: where a repeat is. */
    fun round(round: Int, rounds: Int): String = "Round $round of $rounds"

    /** HIS-279, HIS-293: under the other player's repeat: where the viewer is in it, and what a skip still waits for. */
    fun place(p: MacroPlayback): String = round(p.round, p.rounds) + when {
        p.skipping -> " · skipping on as the next rounds come"
        !p.more -> " · the next rounds are still to come"
        else -> ""
    }

    /** HIS-279 (owner 2026-12-23): the notice's skip of [rounds] rounds. */
    fun skip(rounds: Int): String = "Skip $rounds ${if (rounds == 1) "round" else "rounds"}"
    const val SKIP_TO_END = "Skip to end"
    /** HIS-279: the rounds a skip offers until another number is set. */
    const val SKIP_ROUNDS = 10

    /** STK-252: the player's own repeat going on. */
    fun running(steps: Int, rounds: Int): String = "Repeating ${Macros.sized(steps)} ×$rounds"

    /** STK-249: the review's repeat button. */
    fun repeat(rounds: Int): String = "Repeat ×$rounds"

    /** STK-252 (owner, 2026-12-24): the rounds left of the player's repeat after another player responded in it. */
    fun rest(rounds: Int): String = "Repeat $rounds more"

    /** STK-249, STK-250: a macro whose choices aren't all said to be meant yet. */
    fun toSay(questions: Int): String = if (questions == 1) "1 choice still to say what you mean by" else "$questions choices still to say what you mean by"
}

/** Macros on [routes]' game: [command] made where its device is, logged. */
fun macroCommand(routes: EngineTableRoutes, command: MacroCommand) {
    val game = routes.engine ?: return
    AppLog.info("macro", "Macro command from the table: $command")
    game.macro(command)
    routes.pump()
}

/** What a macro slot's card is drawn as: the card [slot] names on [play]'s board (a token gone since as it was last drawn, [withGone]), else one named so there (a token gone before
 * the app was opened), else a card named so. */
private fun macroCard(play: TableBoard, viewer: String, key: String, slot: MacroSlot): ChoiceCardData {
    val onBoard = slot.card?.takeIf { id -> play.board.cards.any { it.id == id } }
        ?: play.board.cards.firstOrNull { card ->
            play.definitions.firstOrNull { it.digest == card.definition }?.definition?.faces?.any { it.name == slot.name } == true
        }?.id
    return choiceCard(play, viewer, key, onBoard, true, slot.name)
}

private val MacroInk = Color(0xff26343a)
private val MacroQuiet = Color(0xff4b5a5f)
private val MacroRecording = Color(0xffb3261e)

/** [slot]'s card, small, a hold inspecting it. [flashes]: a tap flashes it on the battlefield while it is there (STK-262). */
@Composable
private fun SlotCard(play: TableBoard, viewer: String, key: String, slot: MacroSlot, inspector: ChoiceInspector, flashes: Boolean = false) {
    val card = macroCard(play, viewer, key, slot)
    val locate = LocalBoardLocate.current
    ChoiceCardFace(card, Modifier.choiceCardGestures(card.key, tap = { if (flashes) locate.flashOnBattlefield(card.cardId, "the card of a recorded choice") },
        hold = { inspector.hold(card, it) },
        keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
}

/**
 * STK-266: a chip saying how a later round makes a choice: [label] in a rounded box, a tap opening its [choices] (in words), the one
 * chosen checked. [describe]: which choice it is, for accessibility.
 */
@Composable
fun MacroChip(label: String, choices: List<String>, describe: String, onChoose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.testTag("macro-chip").semantics(mergeDescendants = true) { contentDescription = "$describe: $label" }
            .heightIn(min = 40.dp).background(Color(0xfff6f3fb), RoundedCornerShape(10.dp))
            .border(1.dp, AutomatumViolet.copy(alpha = .35f), RoundedCornerShape(10.dp))
            .clickable(onClickLabel = "Change it") { open = true }.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.widthIn(max = 200.dp), fontSize = 12.sp, lineHeight = 14.sp, color = AutomatumViolet, fontWeight = FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(20.dp), tint = AutomatumViolet)
        }
        DropdownMenu(open, { open = false }) {
            for ((i, choice) in choices.withIndex()) DropdownMenuItem(text = { Text(choice, fontSize = 14.sp) }, onClick = { open = false; onChoose(i) },
                trailingIcon = { if (choice == label) Icon(Icons.Outlined.Check, "Chosen", Modifier.size(18.dp)) })
        }
    }
}

/** What the macros' panels call a player: "you" the viewer, others by their name on the table. */
@Composable
private fun playerNamer(viewer: String): (PlayerId) -> String {
    val names = LocalPlayerNames.current.orEmpty()
    return { if (it.value == viewer) "you" else org.asyncttwiz.automatum.PlayerNames.of(names, it.value, "The other player", "MacroPanels") }
}

/** Whether [step] holds a choice a chip can change. */
private fun changeable(step: MacroStep): Boolean = step.picks.isNotEmpty() || step.answerChoices.size > 1

/** The choices of the step at [index] of [steps] with their chips (STK-266): what it chose drawn as cards, beside them the chip saying how a later round
 * chooses, and the chip of a payment. [skip]: the choice asked about now, drawn with its question instead. */
@Composable
private fun StepChoices(routes: EngineTableRoutes, play: TableBoard, viewer: String, steps: List<MacroStep>, index: Int, inspector: ChoiceInspector,
    skip: MacroAsk? = null) {
    val step = steps[index]
    val number = Macros.number(steps, index)
    for (pick in step.picks) if (skip == null || skip.step != index || skip.slots != pick.slots)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (j in pick.slots.take(4)) SlotCard(play, viewer, "macro/$index/$j", step.slots[j], inspector)
            MacroChip(Macros.label(pick.slots.map { step.slots[it].qualifier }, steps), pick.readings.map { Macros.label(it, steps) }, "Step $number ${pick.name}") {
                macroCommand(routes, MacroCommand.SetQualifier(index, pick.slots, pick.readings[it]))
            }
        }
    step.answer?.takeIf { step.answerChoices.size > 1 }?.let { answer ->
        MacroChip(Macros.answerLabel(step, answer), step.answerChoices.map { Macros.answerLabel(step, it) }, "Step $number answer") {
            macroCommand(routes, MacroCommand.SetQualifier(index, emptyList(), listOf(step.answerChoices[it])))
        }
    }
}

/**
 * STK-247 (owner 2026-12-23): the question what a choice of the recorded round means in later rounds, asked as it is made: what was
 * chosen, and each way it can be meant as a button, the likeliest first and filled; one tap answers.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeaningQuestion(routes: EngineTableRoutes, play: TableBoard, viewer: String, steps: List<MacroStep>, index: Int, pick: MacroPick,
    inspector: ChoiceInspector, numbered: Boolean) {
    val step = steps[index]
    val about = MacroWords.about(Macros.number(steps, index), step, pick, playerNamer(viewer))
    LaunchedEffect(index, pick.slots, step.input) {
        AppLog.info("macro", "Asked at the table: ${MacroWords.question(pick.slots.size)} ${pick.name}, $about " +
            "Ways: ${pick.readings.joinToString(" | ") { Macros.label(it, steps) }}")
    }
    RecordShown("${MacroWords.question(pick.slots.size)} ${pick.name}")
    ChoiceHead(MacroWords.question(pick.slots.size), null, inspector,
        // STK-262: above the hand, where the panel steps aside for it; in the review it isn't numbered
        trailing = { for (j in pick.slots.take(4)) SlotCard(play, viewer, "macro/ask/$index/$j", step.slots[j], inspector, flashes = numbered) }) {
        if (pick.name.isNotEmpty()) ChoiceSourceName(pick.name)
        Text(about, fontSize = 12.sp, lineHeight = 15.sp, color = MacroQuiet)
    }
    fun answer(i: Int) = macroCommand(routes, MacroCommand.SetQualifier(index, pick.slots, pick.readings[i]))
    if (numbered) NumberedOptions(pick.readings.indices.map { i -> { answer(i) } })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((i, reading) in pick.readings.withIndex()) ChoiceButton(Macros.label(reading, steps), Icons.Outlined.RadioButtonUnchecked, primary = i == 0) { answer(i) }
    }
}

/** STK-271: "Stop recording", in the recording's bar and beside its question. */
@Composable
private fun StopRecording(routes: EngineTableRoutes) =
    ChoiceButton("Stop recording", Icons.Outlined.StopCircle) { macroCommand(routes, MacroCommand.StopRecording) }

/** STK-271: the recording's bar: how many steps it holds, the last of them in words, Stop recording, and under them the choices made so
 * far with their chips, scrolled to the newest. */
@Composable
private fun RecordingBar(routes: EngineTableRoutes, play: TableBoard, viewer: String, d: MacroDraft) {
    val inspector = remember { ChoiceInspector() }
    val chosen = d.steps.withIndex().filter { (_, s) -> changeable(s) }
    val words = MacroWords.recording(MacroWords.counted(d.steps))
    val latest = MacroWords.latest(d.steps, d.tooLong, playerNamer(viewer))
    RecordShown("$words: $latest")
    AutomatumDockBar(words) {
        Column(Modifier.weight(1f).padding(top = 4.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.FiberManualRecord, null, Modifier.size(18.dp), tint = MacroRecording)
                Column(Modifier.weight(1f)) {
                    Text(words, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, color = MacroInk)
                    Text(latest, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (d.tooLong) MaterialTheme.colorScheme.error else MacroQuiet)
                }
                StopRecording(routes)
            }
            if (chosen.isNotEmpty()) {
                val scroll = rememberScrollState()
                LaunchedEffect(chosen.size, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
                Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    for ((i, _) in chosen) {
                        Text("${Macros.number(d.steps, i)}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MacroQuiet)
                        StepChoices(routes, play, viewer, d.steps, i, inspector)
                    }
                }
            }
        }
    }
    ChoiceInspection(inspector, play, viewer)
}

/** STK-247: the question asked while recording, a panel above the hand; Stop recording stays at hand. */
@Composable
private fun QuestionPanel(routes: EngineTableRoutes, play: TableBoard, viewer: String, d: MacroDraft, ask: MacroAsk) {
    val step = d.steps.getOrNull(ask.step) ?: return
    val pick = step.picks.firstOrNull { it.slots == ask.slots } ?: return
    val inspector = remember(ask.step, ask.slots) { ChoiceInspector() }
    var hidden by remember(ask.step, ask.slots) { mutableStateOf(false) }
    AutomatumDockPanel("Macro question", hidden, { hidden = !hidden }, "macro question", buttons = { StopRecording(routes) }) {
        MeaningQuestion(routes, play, viewer, d.steps, ask.step, pick, inspector, numbered = !hidden)
    }
    ChoiceInspection(inspector, play, viewer)
}

/**
 * HIS-279 (owner 2026-12-23): the other player's repeat, told above the main button from its first point on: who repeats what how
 * many times, the round the viewer is at, and the skips: N rounds on (N set with − and + or typed, kept for this repeat) and to its end. Resolve on the
 * main button goes on as in normal play.
 */
@Composable
private fun RepeatNotice(routes: EngineTableRoutes, name: String, p: MacroPlayback) {
    val words = MacroWords.playback(name, p.steps, p.rounds)
    var hidden by remember(words) { mutableStateOf(false) }
    val asked = routes.skipRounds?.takeIf { it.first == p.run }?.second ?: MacroWords.SKIP_ROUNDS
    val most = (p.rounds - p.round).coerceAtLeast(1)
    val rounds = asked.coerceIn(1, most)
    LaunchedEffect(words) { AppLog.info("macro", "Notice above the main button: $words, ${MacroWords.place(p)}") }
    RecordShown(words)
    fun skip(n: Int?) {
        // As the main button's own skip: what plays on the table ends at once, the board it comes to shows as it is
        routes.skipView("the macro notice's ${n?.let(MacroWords::skip) ?: MacroWords.SKIP_TO_END}")
        macroCommand(routes, MacroCommand.Skip(n))
    }
    AutomatumDockPanel(words, hidden, { hidden = !hidden }, "macro notice", resizable = false, buttons = {
        ChoiceButton(MacroWords.SKIP_TO_END, Icons.Outlined.SkipNext, enabled = p.more) { skip(null) }
        ChoiceButton(MacroWords.skip(rounds), Icons.Outlined.FastForward, enabled = p.more, primary = true) { skip(rounds) }
    }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(words, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, color = MacroInk)
                Text(MacroWords.place(p), fontSize = 12.sp, lineHeight = 15.sp, color = MacroQuiet)
            }
            Stepper(rounds, 1, most) { routes.skipRounds = p.run to it }
        }
    }
}

/** A one-line macro bar above the hand: [text], [detail] small under it, and its button (or two). */
@Composable
private fun MacroBar(text: String, detail: String?, button: @Composable () -> Unit) {
    RecordShown(text)
    AutomatumDockBar(text) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(text, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, color = MacroInk)
            if (detail != null) Text(detail, fontSize = 12.sp, lineHeight = 14.sp, color = MacroQuiet)
        }
        Row(Modifier.padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { button() }
    }
}

/**
 * Macros over the table (owner, 2026-12-06, 2026-12-23), docked above the hand while no other panel is open there
 * ([DockedPanels.occupied]; the game's next choice waits for the recording's question, [EngineTableRoutes.askingMeaning]): the other
 * player's repeat as the viewer goes through it ([RepeatNotice], HIS-279), else the viewer's own recording (its question first,
 * STK-271, STK-247), else what they are told of their macros (STK-275, STK-269), else their own repeat going on or how it ended
 * (STK-252). The review is a panel over the table (STK-249).
 */
@Composable
fun MacroBandsHost(routes: EngineTableRoutes, play: TableBoard, scene: TableScene, names: Map<String, String>) {
    val macros by remember(routes) { derivedStateOf { routes.engine?.observedShown?.macros } }
    val gone by remember(routes) { derivedStateOf { routes.engine?.observedShown?.macroTokens.orEmpty() } }
    val shown = macros ?: return
    val drawn = remember(play, gone) { play.withGone(gone) }
    val viewer = routes.viewer
    fun name(id: String) = org.asyncttwiz.automatum.PlayerNames.of(names, id, "The other player", "MacroPanels")
    val hand = handRow(scene, viewer)
    // No go-on of another panel's in these ([DesktopPrompt])
    if (LocalDockedPanels.current?.occupied != true) CompositionLocalProvider(LocalMainSlot provides null) {
        val playback = shown.playback
        val recording = shown.recording?.takeIf { !it.reviewing }
        val run = shown.run
        val notice = shown.notice
        when {
            playback != null -> AboveHand(hand, PromptPlace.MainButton, givesWay = true) { RepeatNotice(routes, name(playback.author), playback) }
            recording != null -> recording.ask.let { ask ->
                AboveHand(hand, givesWay = true) {
                    if (ask != null) QuestionPanel(routes, drawn, viewer, recording, ask) else RecordingBar(routes, drawn, viewer, recording)
                }
            }
            notice != null -> AboveHand(hand, givesWay = true) { MacroBar(Macros.said(notice, PlayerId(viewer)) { name(it.value) }, null) { CloseBar(routes) } }
            run != null -> AboveHand(hand, givesWay = true) {
                val ended = Macros.ended(run, PlayerId(viewer)) { name(it.value) }
                val rest = run.rest
                if (ended != null) MacroBar(ended, null) {
                    if (rest != null) ChoiceButton(MacroWords.rest(rest), Icons.Outlined.Repeat, primary = true) { macroCommand(routes, MacroCommand.RepeatRest) }
                    CloseBar(routes)
                }
                else MacroBar(MacroWords.running(run.steps, run.rounds), MacroWords.round(run.round, run.rounds)) {
                    ChoiceButton("Stop", Icons.Outlined.StopCircle) { macroCommand(routes, MacroCommand.StopRun) }
                }
            }
        }
    }
    shown.recording?.takeIf { it.reviewing }?.let { MacroReviewPanel(routes, drawn, viewer, it, names) }
}

/** The Close of a macro bar that only tells something. */
@Composable
private fun CloseBar(routes: EngineTableRoutes) = ChoiceButton("Close", Icons.Outlined.Close) { macroCommand(routes, MacroCommand.StopRun) }

/** STK-249, STK-250, STK-253: the number of rounds (1 to [Macros.MAX_ROUNDS]), with − and + or typed. */
@Composable
private fun Rounds(rounds: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Rounds", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MacroInk)
        Stepper(rounds, 1, Macros.MAX_ROUNDS, set = onChange)
    }
}

/**
 * STK-249, STK-269, STK-270 (owner 2026-12-06, 2026-12-23, 2026-12-24): a macro under review, just recorded or a saved one: each step in words with what it chose
 * drawn as cards and the chips saying how a later round chooses, still changeable (a choice not yet said to be meant asks for it at
 * its step), the passes between two steps a thin line; always in sight under them the rounds, Repeat ×N and Close, which keeps the macro in Table actions → Macros. Why its
 * next round can't be made here now is told there and at its step, without a press.
 */
@Composable
fun MacroReviewPanel(routes: EngineTableRoutes, play: TableBoard, viewer: String, d: MacroDraft, names: Map<String, String>) {
    val inspector = remember { ChoiceInspector() }
    var rounds by remember(d.saved, d.rounds) { mutableIntStateOf(d.rounds ?: 10) }
    val close = { macroCommand(routes, MacroCommand.CloseReview) }
    fun why(cause: MacroCause, step: Boolean) = Macros.why(cause, PlayerId(viewer), step) {
        org.asyncttwiz.automatum.PlayerNames.of(names, it.value, "The other player", "MacroPanels") }
    LaunchedEffect(d.saved) { AppLog.info("macro", "Review opened${if (d.saved != null) " (a saved macro)" else ""}: ${Macros.describe(Macro(d.saved ?: "review", d.steps))}".take(1200)) }
    val refused = d.refused
    val ask = d.ask
    val told = when {
        ask != null -> "First say what you mean in step ${Macros.number(d.steps, ask.step)}."
        refused != null -> "Can't repeat it now: ${why(refused, true)}"
        else -> null
    }
    LaunchedEffect(told) { if (told != null) AppLog.info("macro", "Review: $told") }
    TableMenuPanel(close, width = 520.dp, title = "Macro · ${MacroWords.stepCount(Macros.count(d.steps))}", gap = 6.dp, footer = {
        if (told != null) {
            RecordShown(told)
            Text(told, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
                color = if (ask == null) MaterialTheme.colorScheme.error else MacroInk)
        }
        Rounds(rounds) { rounds = it }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MenuButton("Close", Modifier.weight(1f)) { close() }
            MenuButton(MacroWords.repeat(rounds), Modifier.weight(1f), enabled = told == null, fill = AutomatumViolet, refused = told) {
                macroCommand(routes, MacroCommand.Repeat(rounds))
            }
        }
    }) {
        Text("Every round makes these steps again. A chip says how a later round chooses; tap it to change it.", fontSize = 12.sp, lineHeight = 15.sp,
            color = MacroQuiet)
        for (line in Macros.lines(d.steps)) when (line) {
            is MacroLine.Step -> ReviewStep(routes, play, viewer, d.steps, line, inspector, ask?.takeIf { it.step == line.index },
                refused?.takeIf { it.step == line.number - 1 }?.let { why(it, false) })
            is MacroLine.Passes -> PassLine(line.text)
        }
    }
    ChoiceInspection(inspector, play, viewer)
}

/** STK-246: the passes between two steps of the review, one thin line saying what they let happen ([text]). */
@Composable
private fun PassLine(text: String) = Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.size(2.dp, 14.dp).background(MacroQuiet.copy(alpha = .35f), RoundedCornerShape(1.dp)))
    Text(text, fontSize = 12.sp, lineHeight = 14.sp, color = MacroQuiet)
}

/** One step of the review ([at] its place among [steps]): in words, its choices with their chips; [ask]: its question open; [problem]: why the round can't be made
 * there. Either is scrolled into view. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ReviewStep(routes: EngineTableRoutes, play: TableBoard, viewer: String, steps: List<MacroStep>, at: MacroLine.Step, inspector: ChoiceInspector,
    ask: MacroAsk?, problem: String?) {
    val step = at.step
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(ask, problem) { if (ask != null || problem != null) view.bringIntoView() }
    val open = ask?.let { a -> step.picks.firstOrNull { it.slots == a.slots } }
    val marked = open != null || problem != null
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(view)
        .background(if (problem != null) Color(0xfffdf1f0) else if (open != null) Color(0xfff6f3fb) else Color(0xfff8f8f8), RoundedCornerShape(8.dp))
        .then(if (marked) Modifier.border(1.dp, if (problem != null) MacroRecording else AutomatumViolet, RoundedCornerShape(8.dp)) else Modifier)
        .padding(horizontal = 8.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(MacroWords.step(at.number, step, playerNamer(viewer)), fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, color = MacroInk)
        if (problem != null) Text(problem.replaceFirstChar { it.uppercase() }, fontSize = 12.sp, lineHeight = 15.sp, color = MacroRecording)
        if (changeable(step)) FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StepChoices(routes, play, viewer, steps, at.index, inspector, skip = ask)
        }
        if (open != null) MeaningQuestion(routes, play, viewer, steps, at.index, open, inspector, numbered = false)
    }
}

/**
 * STK-250: Table actions → Macros: the macros saved in this game, the newest first, each drawn with its steps' cards, to repeat again with a
 * number of rounds, review (its steps and what their choices mean) or delete. [gone]: the tokens they name that have left the board.
 */
@Composable
fun MacrosPanel(board: TableBoard, viewer: String, macros: List<Macro>, gone: Map<String, GoneToken>, onRepeat: (Macro, Int) -> Unit, onReview: (Macro) -> Unit,
    onDelete: (Macro) -> Unit, onDismiss: () -> Unit) {
    val inspector = remember { ChoiceInspector() }
    val play = remember(board, gone) { board.withGone(gone) }
    val name = playerNamer(viewer)
    LaunchedEffect(Unit) { AppLog.info("macro", "Macros opened: ${macros.size} saved" + macros.joinToString("") { "; ${it.id.take(8)} ${Macros.count(it.steps)} steps" }) }
    TableMenuPanel(onDismiss, width = 520.dp, title = "Macros (experimental)", gap = 8.dp) {
        if (macros.isEmpty()) Text("No macros in this game yet. Table actions → Record macro (experimental) records one round of your own actions to repeat.",
            fontSize = 12.sp, lineHeight = 15.sp, color = MacroQuiet)
        for ((m, macro) in macros.withIndex().reversed()) key(macro.id) {
            var rounds by remember { mutableIntStateOf(10) }
            Column(Modifier.fillMaxWidth().background(Color(0xfff6f3fb), RoundedCornerShape(8.dp)).border(1.dp, Color(0x22000000), RoundedCornerShape(8.dp))
                .padding(8.dp).semantics(mergeDescendants = false) { contentDescription = "Macro of ${MacroWords.stepCount(Macros.count(macro.steps))}" },
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${MacroWords.stepCount(Macros.count(macro.steps))}: " + Macros.lines(macro.steps).filterIsInstance<MacroLine.Step>().joinToString(" · ") { Macros.words(it.step, name) },
                    fontSize = 12.sp, lineHeight = 15.sp, color = MacroInk, maxLines = 3, overflow = TextOverflow.Ellipsis)
                // Its Repeat opens the review at them first
                if (macro.open.isNotEmpty()) Text(MacroWords.toSay(macro.open.size), fontSize = 12.sp, lineHeight = 15.sp, color = AutomatumViolet, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val shown = macro.steps.flatMap { it.slots }.distinctBy { it.card ?: it.name }.take(8)
                    for ((j, slot) in shown.withIndex()) SlotCard(play, viewer, "macros/$m/$j", slot, inspector)
                }
                Rounds(rounds) { rounds = it }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MenuButton(MacroWords.repeat(rounds), Modifier.weight(1f), fill = AutomatumViolet) { onRepeat(macro, rounds) }
                    MenuButton("Review", Modifier.weight(1f)) { onReview(macro) }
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
 * one, [review] one, [delete] one. [gone]: the tokens the saved ones name that have left the board ([EngineGame.Shown.macroTokens]).
 */
class MacroAccess(val viewer: String, val saved: List<Macro>, val gone: Map<String, GoneToken>, val recordable: Boolean, val notRecordable: String?,
    val record: () -> Unit, val repeat: (Macro, Int) -> Unit, val review: (Macro) -> Unit, val delete: (Macro) -> Unit)

/** [MacroAccess] of [routes]' game (null: no game on engine state here), made again only when what it reads changes. */
@Composable
fun rememberMacroAccess(routes: EngineTableRoutes?): MacroAccess? {
    val saved by remember(routes) { derivedStateOf { routes?.engine?.observedShown?.settings?.macros } }
    val gone by remember(routes) { derivedStateOf { routes?.engine?.observedShown?.macroTokens.orEmpty() } }
    val busy by remember(routes) { derivedStateOf { routes?.engine?.observedShown?.let { s ->
        when {
            s.macros?.recording?.reviewing == false -> "A recording goes on."
            s.macros?.run?.let { it.ended == null } == true -> "A repeat goes on."
            s.behind -> "Catch up first: a recording starts where the game is."
            s.drafting -> "Finish what you are doing first."
            else -> null
        }
    } } }
    return remember(routes, saved, gone, busy) {
        routes?.takeIf { saved != null }?.let { r -> MacroAccess(r.viewer, saved.orEmpty(), gone, busy == null, busy,
            record = { macroCommand(r, MacroCommand.Record) },
            repeat = { m, n -> macroCommand(r, MacroCommand.RepeatSaved(m.id, n)) },
            review = { m -> macroCommand(r, MacroCommand.Review(m.id)) },
            delete = { m -> macroCommand(r, MacroCommand.Delete(m.id)) }) }
    }
}
