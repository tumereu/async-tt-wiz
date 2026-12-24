package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.api.Zone
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.GameDevice

/** STK-254: the test tag of a per-object panel's row ([PerObjectRowView]), with its place from 0. */
fun perObjectRowTag(index: Int) = "per-object-row/$index"

/** STK-254: the height of the slot under a chooser's row name: a button's, so the asked row is as tall as the others. */
val PER_OBJECT_ANSWER_HEIGHT = 40.dp

/** STK-254: what a row still to come says. */
const val PER_OBJECT_LATER = "Later"

/** STK-254, STK-255: the instruction of a question asked once per object, whose cards lie on the battlefield or elsewhere (owner,
 * 2026-12-24: exiled cards aren't looked for on the battlefield). WEB-143: the phone taps, the desktop clicks. */
fun perObjectHint(desktop: Boolean, onBattlefield: Boolean = true) =
    "Answer for each card in turn. ${PointerWords.tap(desktop)} a card to find it on the ${if (onBattlefield) "battlefield" else "table"}."

/** Whether the objects [chooser]'s question is asked about lie on the battlefield in [state]; one gone since it was answered doesn't count. */
fun onBattlefield(chooser: PerObjectChooser, state: GameState?): Boolean =
    chooser.rows.flatMap { it.about }.none { id -> state?.obj(id)?.let { it.zone != Zone.Battlefield } == true }

/**
 * STK-254, STK-257 (owner, 2026-12-15): one object's row in a per-object panel: its card (holding inspects it, a tap blinks it on the table,
 * STK-255) beside what the row says ([content]); the row asked now ([current]) on a light violet with a violet edge, one still to come
 * ([later]) dimmed. A tap anywhere on the row blinks its card too. With [answerHeight], what the row says sits right under the name
 * in a slot at least that tall, so a row answered, asked or still to come keeps one height and answering doesn't move the rows.
 */
@Composable
fun PerObjectRowView(cards: List<ChoiceCardData>, index: Int, current: Boolean, later: Boolean, inspector: ChoiceInspector,
    answerHeight: Dp? = null, content: @Composable ColumnScope.() -> Unit) {
    val locate = LocalBoardLocate.current
    fun find() { cards.firstNotNullOfOrNull { it.cardId }?.let { locate?.blink(it, "row ${index + 1} of a per-object panel") } }
    val shape = RoundedCornerShape(6.dp)
    Row((if (current) Modifier.background(AutomatumViolet.copy(alpha = .10f), shape).border(1.5.dp, AutomatumViolet, shape) else Modifier)
        .fillMaxWidth().clickable(onClick = ::find).padding(4.dp).testTag(perObjectRowTag(index))
        .semantics(mergeDescendants = false) { contentDescription = "${cards.joinToString { it.name }}${if (current) ", asked now" else ""}" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (card in cards) ChoiceCardFace(card, (if (later) Modifier.alpha(.55f) else Modifier).choiceCardGestures(card.key, tap = ::find,
            hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (answerHeight == null) 4.dp else 0.dp)) {
            Text(cards.joinToString { it.name }, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xff26343a), maxLines = 1)
            if (answerHeight == null) content()
            else Box(Modifier.heightIn(min = answerHeight), contentAlignment = Alignment.CenterStart) {
                // The buttons without the touch target's margin around them, as tall as the slot
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) { Column(content = content) }
            }
        }
    }
}

/**
 * STK-254 (owner, 2026-12-15, problem report 6QKG9L): a question asked once per object, for its chooser: the yes or no it asks ("Cast
 * Dawnmend Prayer without paying its mana cost?", STK-259; not when it only repeats clauses of the text shown above, STK-181) and the
 * cost (a "you may pay"), then the objects of the step they answer for, one per row ([PerObjectChooser]): those answered with their
 * answer in words, the one asked now highlighted with the question's buttons (STK-256: no Remember), those to come dimmed, "Later".
 * Answered one at a time.
 */
@Composable
fun PerObjectSection(questions: FlowQuestions, play: TableBoard, names: Map<String, String>, decision: Decision, chooser: PerObjectChooser,
    inspector: ChoiceInspector) {
    val viewer = LocalChoiceFrame.current.viewer
    if (decision is Decision.May) {
        // STK-259 (independent review, 2026-12-24: No and Yes stood under no question): above the rows, so no row changes its height
        val asks = !QuestionLine.repeats(decision.text, LocalChoiceFrame.current.shownText)
        LaunchedEffect(decision.id) {
            AppLog.info("decision", "Per-object question ${decision.id.value}: \"${decision.text.take(160)}\"${if (asks) "" else " (in the text shown above: not again)"}")
        }
        if (asks) CardText(decision.text, Modifier.semantics { contentDescription = "Question: ${decision.text}" }, style = TextStyle(fontSize = 12.sp))
        decision.cost?.let { CostLine(it) }
    }
    Column(Modifier.fillMaxWidth().semantics { contentDescription = "Asked for each card, ${chooser.rows.size}" },
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((i, row) in chooser.rows.withIndex()) {
            val cards = row.about.map { choiceCardOf(questions, play, viewer, it) }
            val step = row.step
            PerObjectRowView(cards, i, current = step == PerObjectRow.Step.Current, later = step == PerObjectRow.Step.Later, inspector,
                answerHeight = PER_OBJECT_ANSWER_HEIGHT) {
                when (step) {
                    is PerObjectRow.Step.Answered -> Text(step.words, fontSize = 12.sp, color = AutomatumViolet, fontWeight = FontWeight.Medium)
                    PerObjectRow.Step.Later -> Text(PER_OBJECT_LATER, fontSize = 12.sp, color = Color(0xff4b5a5f))
                    PerObjectRow.Step.Current -> if (decision is Decision.May) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ChoiceButton("No", Icons.Outlined.Close) { questions.answer(Answer.YesNo(false)) }
                            ChoiceButton("Yes", Icons.Outlined.Check, enabled = decision.payable, primary = true) { questions.answer(Answer.YesNo(true)) }
                        }
                        if (!decision.payable) Text("It can't be paid now.", fontSize = 11.sp, color = Color(0xff4b5a5f))
                    } else CompositionLocalProvider(LocalDockSlot provides null) { OpenSection(questions, questions, play, names, decision) }
                }
            }
        }
    }
}

/**
 * STK-257 (owner, 2026-12-15, problem report 6QKG9L): every object's answer to a question asked once per object, for each player who
 * didn't give them all, docked above the hand as a reveal is: "Alice chose · Killing Wave" ([PerObjectReveal]), the source at the right
 * with its whole text, then the objects one per row with their answers, all at once (a tap on a row blinks its card on the table,
 * STK-255). Its OK, the main button, dismisses it as a reveal's does ([dismiss]: local, nobody waits for it, HIS-154).
 */
@Composable
fun PerObjectRevealPanel(play: TableBoard, viewer: String, reveal: GameDevice.Reveal, names: Map<String, String>, dismiss: () -> Unit) {
    val answers = reveal.answers ?: return
    var hidden by remember(reveal.key) { mutableStateOf(false) }
    val inspector = remember(reveal.key) { ChoiceInspector() }
    val source = reveal.source?.let { choiceCard(play, viewer, "reveal-source/${it.value}", it.value, true, reveal.sourceName ?: "") }
    val sourceName = reveal.sourceName ?: source?.name?.takeIf { source.cardId != null }
    val shown = remember(reveal.key, play.engine?.state) {
        PerObjectReveal.of(answers, PlayerId(viewer), names, sourceName, reveal.item, play.engine?.state)
    }
    val text = revealText(play, reveal, source?.shown == true)
    LaunchedEffect(reveal.key) {
        AppLog.info("game", "Per-object answers panel in ${reveal.event} (panel ${reveal.index + 1} of the event): \"${shown.title}\" for viewer " +
            "${viewer.take(8)}: " + answers.rows.zip(shown.rows).joinToString("; ") { (r, s) ->
                "${r.cards.map { it.value }} (${r.decision.player.value.take(8)}${if (r.secret) ", secret" else ""}): ${s.words}" })
    }
    CompositionLocalProvider(LocalChoiceFrame provides ChoiceFrame(viewer)) {
        // TRN-063: its OK is the main button (its own button where there is none)
        val onMain = MainButtonAction(MainAction("OK", Icons.Outlined.Check, tooltip = "Close the panel") { dismiss() })
        // STK-255: while a row's card blinks on the table the panel steps aside (AutomatumDockPanel)
        AutomatumDockPanel("Choices", hidden, { hidden = !hidden }, "choices panel", buttons = {
            if (!onMain) ChoiceButton("OK", Icons.Outlined.Check, Modifier.testTag(REVEAL_OK_TAG), primary = true, onClick = dismiss)
        }) {
            ChoiceHead(shown.title, source, inspector) {
                text?.let { AskedText(it, null, "Ability") }
            }
            Column(Modifier.fillMaxWidth().padding(bottom = 4.dp).semantics { contentDescription = "Answers for each card, ${shown.rows.size}" },
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((i, row) in answers.rows.withIndex()) {
                    val cards = row.cards.mapIndexed { j, card ->
                        choiceCard(play, viewer, "per-object/$i/$j/${card.value}", card.value,
                            play.board.cards.firstOrNull { it.id == card.value }?.covered == false, "A card")
                    }
                    PerObjectRowView(cards, i, current = false, later = false, inspector) {
                        Text(shown.rows[i].words, fontSize = 12.sp, color = AutomatumViolet, fontWeight = FontWeight.Medium)
                    }
                }
            }
            ChoiceInspection(inspector, play, viewer)
        }
    }
}
