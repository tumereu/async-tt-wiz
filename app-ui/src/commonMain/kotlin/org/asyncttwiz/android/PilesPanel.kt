package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.SeparatedPiles
import arcanum.engine.decision.Separating
import arcanum.engine.state.ObjectId
import org.asyncttwiz.protocol.game.GameDevice

/**
 * STK-296: cards being separated into piles (CR 700.3), by key: they start in the first; [tap] moves a card to the end of the next pile (from the
 * last to the first), [place] puts it at a position of any.
 */
@Stable
class PilesMade(piles: List<List<String>>) {
    var piles by mutableStateOf(piles); private set

    fun tap(key: String) {
        val at = piles.indexOfFirst { key in it }
        if (at >= 0) place(key, (at + 1) % piles.size, Int.MAX_VALUE)
    }

    fun place(key: String, pile: Int, index: Int) {
        piles = piles.mapIndexed { i, cards -> (cards - key).let { if (i == pile) it.toMutableList().apply { add(index.coerceIn(0, size), key) } else it } }
    }

    fun allTo(pile: Int) {
        piles = piles.mapIndexed { i, cards -> if (i == pile) cards + piles.filterIndexed { j, _ -> j != pile }.flatten() else emptyList() }
    }

    /** STK-055: what a new board offers is [keys]: a card no longer among them is gone, a new one waits at the end of the first pile. */
    fun fit(keys: List<String>) {
        val fresh = keys - piles.flatten().toSet()
        val fitted = piles.mapIndexed { i, cards -> cards.filter { it in keys } + if (i == 0) fresh else emptyList() }
        if (fitted != piles) piles = fitted
    }

    companion object {
        /** STK-176: kept in a panel's saved state, so hiding it with the eye keeps the piles. */
        val Saver = listSaver<PilesMade, ArrayList<String>>(save = { made -> made.piles.map { ArrayList(it) } }, restore = { PilesMade(it) })
    }
}

/**
 * STK-296: separating permanents into [separating]'s piles: one labelled area a pile as when there are two (STK-043), and under them the piles the
 * players before made. The engine asks a question a pile; one OK answers them all ([FlowQuestions.answerWith]). Where the first piles are made
 * already (an undo to the question after them) they show made and only the others are open.
 */
@Composable
fun PilesSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, decision: Decision.ChooseObjects, separating: Separating, names: Map<String, String>) {
    val viewer = LocalChoiceFrame.current.viewer
    val cards = decision.options.associate { it.toString() to choiceCardOf(flow, play, viewer, it) }
    val ids = decision.options.associateBy { it.toString() }
    val inspector = remember(decision.id) { ChoiceInspector() }
    val done = separating.now.size
    val open = separating.of - done
    fun said(piles: List<List<ObjectId>>) = piles.joinToString(" | ") { pile -> "${pile.map { "${flow.atwCard(it) ?: it}" }}" }
    LaunchedEffect(decision.id) {
        AppLog.info("decision", "Piles screen of ${decision.id.value}: ${cards.size} cards into $open of ${separating.of} piles, made already ${said(separating.now)}; " +
            "by players before " + separating.made.joinToString("; ") { "${it.player.value.take(8)} ${said(it.piles)}" }.ifEmpty { "none" })
    }
    Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
        val asked = cast.asked(decision)
        val keys = decision.options.map { it.toString() }
        val kept = rememberSaveable(asked.value, saver = PilesMade.Saver, key = "piles/${asked.value}") {
            PilesMade(List(open) { if (it == 0) keys else emptyList() })
        }
        val state = remember(kept, keys) { kept.also { it.fit(keys) } }
        KeptInput("piles of ${decision.id.value}", "${state.piles}")
        if (done > 0) MadePiles(separating.now, inspector) { choiceCardOf(flow, play, viewer, it) }
        AreasChoice(List(open) { "Pile ${done + it + 1}".let { label -> ChoiceArea(label, areaIcon(label)) } }, { state.piles[it] }, cards, inspector,
            tap = state::tap, place = state::place, allTo = state::allTo)
        PlayersPiles(separating.made, viewer, names, inspector) { choiceCardOf(flow, play, viewer, it) }
        OkRow(decision, true) {
            val piles = state.piles.map { pile -> pile.mapNotNull(ids::get) }
            AppLog.info("decision", "Piles of ${decision.id.value} made: ${said(separating.now + piles)}")
            // The last pile is what is left: never asked
            val answers = piles.dropLast(1).map { Answer.Objects(it) }
            cast.answerWith(answers.first(), answers.drop(1))
        }
    }
    ChoiceInspection(inspector, play, viewer)
}

/** STK-296: the piles made so far, above the hand of a player waiting for another one's. Its eye hides it. */
@Composable
fun PilesMadePanel(questions: FlowQuestions, play: TableBoard, made: List<SeparatedPiles>, names: Map<String, String>, decision: Decision) {
    val inspector = remember(decision.player) { ChoiceInspector() }
    val viewer = LocalChoiceFrame.current.viewer
    var hidden by remember(decision.player) { mutableStateOf(false) }
    LaunchedEffect(decision.id) {
        AppLog.info("decision", "Piles panel while ${decision.id.value} asks ${decision.player.value.take(8)}, viewer ${viewer.take(8)}: " +
            made.joinToString("; ") { "${it.player.value.take(8)} ${it.piles}" })
    }
    AutomatumDockPanel("Piles", hidden, { hidden = !hidden }, "piles") {
        Text("Piles so far", fontSize = 13.sp, fontWeight = FontWeight.Medium)
        PlayersPiles(made, viewer, names, inspector) { choiceCardOf(questions, play, viewer, it) }
        ChoiceInspection(inspector, play, viewer)
    }
}

/**
 * STK-297: every player's piles and which of them was picked at random, for every player, docked above the hand as a reveal is: "Piles · Ember
 * Caprice", the source at the right with its whole text, then a player after another, the picked pile framed as a card picked at random is
 * (STK-245). Its OK dismisses it as a reveal's does ([dismiss]).
 */
@Composable
fun PilePicksPanel(play: TableBoard, viewer: String, reveal: GameDevice.Reveal, names: Map<String, String>, dismiss: () -> Unit) {
    val piles = reveal.piles ?: return
    var hidden by remember(reveal.key) { mutableStateOf(false) }
    val inspector = remember(reveal.key) { ChoiceInspector() }
    val source = reveal.source?.let { choiceCard(play, viewer, "reveal-source/${it.value}", it.value, true, reveal.sourceName ?: "") }
    val sourceName = reveal.sourceName ?: source?.name?.takeIf { source.cardId != null }
    val text = revealText(play, reveal, source?.shown == true)
    val asked = text?.let { AskedPart.sentence(it, AskedPart.PILE_CHOICE, "the choice of a pile") }
    LaunchedEffect(reveal.key) {
        AppLog.info("game", "Piles panel in ${reveal.event} (panel ${reveal.index + 1} of the event) of $sourceName for viewer ${viewer.take(8)}: ${piles.said}")
    }
    CompositionLocalProvider(LocalChoiceFrame provides ChoiceFrame(viewer)) {
        // TRN-063: its OK is the main button (its own button where there is none)
        val onMain = MainButtonAction(MainAction("OK", Icons.Outlined.Check, tooltip = "Close the panel") { dismiss() })
        AutomatumDockPanel("Piles", hidden, { hidden = !hidden }, "piles", buttons = {
            if (!onMain) ChoiceButton("OK", Icons.Outlined.Check, Modifier.testTag(REVEAL_OK_TAG), primary = true, onClick = dismiss)
        }) {
            ChoiceHead("Piles" + (sourceName?.let { " · $it" } ?: ""), source, inspector) {
                text?.let { AskedText(it, asked, "Ability") }
            }
            for (pick in piles.picks) {
                PilesHeading(PileWords.picked(pick, viewer, names))
                if (pick.separated.piles.any { it.isNotEmpty() }) MadePiles(pick.separated.piles, inspector, pick.picked) { id ->
                    val card = (id as? ObjectId.Card)?.card?.value
                    val key = "pile/${pick.separated.player.value}/$id"
                    val there = play.board.cards.firstOrNull { it.id == card }
                    if (there == null) goneCard(play, key, pick.nameOf(id), own = pick.separated.player.value == viewer, what = "permanent of a pile")
                    else choiceCard(play, viewer, key, card, !there.covered, "A card")
                }
            }
            ChoiceInspection(inspector, play, viewer)
        }
    }
}

/** The picked pile's label, readable on its amber. */
private val PICKED_INK = Color(0xff7a4e00)

@Composable
private fun PilesHeading(text: String) =
    Text(text, Modifier.padding(top = 4.dp).semantics { heading() }, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xff26343a))

/** The piles each of [made]'s players made, under "Bob's piles"; a player who had nothing to separate is left out. */
@Composable
private fun PlayersPiles(made: List<SeparatedPiles>, viewer: String, names: Map<String, String>, inspector: ChoiceInspector, cardOf: (ObjectId) -> ChoiceCardData) {
    for (theirs in made) if (theirs.piles.any { it.isNotEmpty() }) {
        PilesHeading(PileWords.heading(theirs.player, viewer, names))
        MadePiles(theirs.piles, inspector, cardOf = cardOf)
    }
}

/** STK-296, STK-297: a player's finished [piles] side by side, each with its number and count over its cards drawn small (holding one inspects it, a
 * tap flashes it on the battlefield, STK-262); [picked]: the one picked at random, framed and saying so. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MadePiles(piles: List<List<ObjectId>>, inspector: ChoiceInspector, picked: Int? = null, cardOf: (ObjectId) -> ChoiceCardData) {
    val locate = LocalBoardLocate.current
    val shape = RoundedCornerShape(6.dp)
    val random = LocalRandomPickColor.current
    WishPanelCards(piles.sumOf { it.size.coerceAtLeast(1) }, choiceCardSize().first, 8.dp)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((i, pile) in piles.withIndex()) {
            val label = "Pile ${i + 1}"
            Column(Modifier.weight(1f).fillMaxHeight()
                .then(if (i == picked) Modifier.background(random.copy(alpha = .12f), shape).border(2.5.dp, random, shape)
                    else Modifier.border(1.dp, AutomatumViolet.copy(alpha = .35f), shape))
                .padding(6.dp).semantics { contentDescription = "$label area" + if (i == picked) ", picked at random" else "" },
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (i == picked) Icons.Outlined.Casino else areaIcon(label), null, Modifier.size(16.dp), tint = if (i == picked) PICKED_INK else AutomatumViolet)
                    Text("$label · ${pile.size}", Modifier.padding(start = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = if (i == picked) PICKED_INK else AutomatumViolet, maxLines = 1)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (id in pile) {
                        val card = cardOf(id)
                        ChoiceCardFace(card, Modifier.choiceCardGestures(card.key,
                            tap = { locate.flashOnBattlefield(card.cardId, "a card of the finished $label") },
                            hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
                    }
                    if (pile.isEmpty()) Text("No cards", fontSize = 11.sp, color = Color(0xff4b5a5f))
                }
            }
        }
    }
}
