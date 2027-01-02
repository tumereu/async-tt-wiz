package org.asyncttwiz.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Vote
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.GameDevice

/** STK-291: the test tag of a votes panel's row, with its place from 0. */
fun voteRowTag(index: Int) = "vote-row/$index"

/**
 * STK-291 (owner, 2026-12-25): the votes given so far while a vote goes on (CR 701.38a: votes are open), above the hand: over the voter's
 * own pick bar as a slim bar, the votes side by side, so the permanents to vote for stay in view, and on its own for a player waiting for
 * another's vote. Its eye hides it.
 */
@Composable
fun VotesPanel(questions: FlowQuestions, play: TableBoard, votes: List<Vote>, names: Map<String, String>, decision: Decision) {
    val inspector = remember(decision.id) { ChoiceInspector() }
    val viewer = LocalChoiceFrame.current.viewer
    val tally = remember(votes) { VoteTally.of(votes) }
    LaunchedEffect(decision.id) {
        AppLog.info("decision", "Votes panel while ${decision.id.value} asks ${decision.player.value.take(8)}, viewer ${viewer.take(8)}: ${tally.said}")
    }
    if (decision.player.value == viewer) {
        AutomatumDockBar("Votes", eye = true, of = decision.id) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).semantics { contentDescription = "Votes, ${tally.rows.size}" },
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                tally.rows.forEachIndexed { i, row -> VoteRow(row, i, choiceCardOf(questions, play, viewer, row.choice), viewer, names, inspector) }
            }
        }
        ChoiceInspection(inspector, play, viewer)
        return
    }
    var hidden by remember(decision.id) { mutableStateOf(false) }
    AutomatumDockPanel("Votes", hidden, { hidden = !hidden }, "votes") {
        Text("Votes so far", fontSize = 13.sp, fontWeight = FontWeight.Medium)
        VoteRows(tally, viewer, names, inspector) { row, _ -> choiceCardOf(questions, play, viewer, row.choice) }
        ChoiceInspection(inspector, play, viewer)
    }
}

/**
 * STK-291: every vote of a finished vote, for each player but its last voter, docked above the hand as a reveal is: "Votes · Verdict of the
 * Elders", the source at the right with its whole text, then the permanents voted for. Its OK dismisses it as a reveal's does ([dismiss]).
 */
@Composable
fun VoteResultPanel(play: TableBoard, viewer: String, reveal: GameDevice.Reveal, names: Map<String, String>, dismiss: () -> Unit) {
    val votes = reveal.votes ?: return
    var hidden by remember(reveal.key) { mutableStateOf(false) }
    val inspector = remember(reveal.key) { ChoiceInspector() }
    val source = reveal.source?.let { choiceCard(play, viewer, "reveal-source/${it.value}", it.value, true, reveal.sourceName ?: "") }
    val sourceName = reveal.sourceName ?: source?.name?.takeIf { source.cardId != null }
    val tally = remember(reveal.key) { VoteTally.of(votes.votes) }
    val text = revealText(play, reveal, source?.shown == true)
    LaunchedEffect(reveal.key) {
        AppLog.info("game", "Votes panel in ${reveal.event} (panel ${reveal.index + 1} of the event) of $sourceName for viewer ${viewer.take(8)}: ${tally.said}")
    }
    CompositionLocalProvider(LocalChoiceFrame provides ChoiceFrame(viewer)) {
        // TRN-063: its OK is the main button (its own button where there is none)
        val onMain = MainButtonAction(MainAction("OK", Icons.Outlined.Check, tooltip = "Close the panel") { dismiss() })
        AutomatumDockPanel("Votes", hidden, { hidden = !hidden }, "votes", buttons = {
            if (!onMain) ChoiceButton("OK", Icons.Outlined.Check, Modifier.testTag(REVEAL_OK_TAG), primary = true, onClick = dismiss)
        }) {
            ChoiceHead("Votes" + (sourceName?.let { " · $it" } ?: ""), source, inspector) {
                text?.let { AskedText(it, null, "Ability") }
            }
            VoteRows(tally, viewer, names, inspector) { row, i ->
                val card = (row.choice as? ObjectId.Card)?.card
                if (card == null || play.board.cards.none { it.id == card.value }) goneCard(play, "vote/$i/${row.choice}", votes.names[row.choice],
                    own = votes.owners[row.choice]?.let { it.value == viewer } ?: true)
                else choiceCard(play, viewer, "vote/$i/${row.choice}", card.value,
                    play.board.cards.firstOrNull { it.id == card.value }?.covered == false, "A card")
            }
            ChoiceInspection(inspector, play, viewer)
        }
    }
}

/** A permanent a panel shows ([what]: voted for) that the board has no card of any more (a token exiled, CR 111.7), by its [name], with its picture
 * while the game keeps it and its owner's frame ([own]: the viewer's). */
internal fun goneCard(play: TableBoard, key: String, name: String?, own: Boolean = true, what: String = "permanent voted for"): ChoiceCardData {
    val shown = name ?: org.asyncttwiz.protocol.Faults.placeholder("VotesPanel", "$what without a name", "A card", mapOf("row" to key))
    val definition = play.definitions.firstOrNull { d -> d.definition.faces.firstOrNull()?.name == shown }?.definition
    return ChoiceCardData(key, null, shown, definition?.faces?.firstOrNull()?.tableArtwork(0)?.forTable(), true, true, own)
}

/** STK-291: a row for each permanent voted for: its small card (holding inspects it), its name, how many voted for it and who; a tap on the
 * row or its card flashes the permanent on the battlefield (STK-262). */
@Composable
private fun VoteRows(tally: VoteTally, viewer: String, names: Map<String, String>, inspector: ChoiceInspector,
    cardOf: @Composable (VoteTally.Row, Int) -> ChoiceCardData) {
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp).semantics { contentDescription = "Votes, ${tally.rows.size}" }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((i, row) in tally.rows.withIndex()) {
            VoteRow(row, i, cardOf(row, i), viewer, names, inspector, Modifier.fillMaxWidth())
        }
    }
}

/** One row of [VoteRows], or one of the slim bar's votes side by side. */
@Composable
private fun VoteRow(row: VoteTally.Row, index: Int, card: ChoiceCardData, viewer: String, names: Map<String, String>, inspector: ChoiceInspector,
    modifier: Modifier = Modifier) {
    val locate = LocalBoardLocate.current
    val find = { locate.flashOnBattlefield(card.cardId, "row ${index + 1} of the votes panel"); Unit }
    Row(modifier.clickable(onClick = find).padding(4.dp).testTag(voteRowTag(index)), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceCardFace(card, Modifier.choiceCardGestures(card.key, tap = find, hold = { inspector.hold(card, it) },
            keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
        Column {
            Text(card.name, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xff26343a), maxLines = 1)
            Text(row.words(PlayerId(viewer), names), fontSize = 12.sp, color = AutomatumViolet, fontWeight = FontWeight.Medium)
        }
    }
}
