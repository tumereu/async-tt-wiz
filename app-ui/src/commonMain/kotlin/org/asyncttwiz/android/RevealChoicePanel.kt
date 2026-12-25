package org.asyncttwiz.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.state.ObjectId
import org.asyncttwiz.protocol.game.GameDevice

/** STK-245 (owner, 2026-12-06): the border of a card picked at random, its own colour beside a choice's violet. Amber, the candidate
 * built until the owner settles the colour in the gallery (the other candidates: [RANDOM_PICK_CANDIDATES]). */
val RandomPickColor = Color(0xffe39b17)

/** STK-245: the random pick's border colour in this part of the UI: [RandomPickColor], other candidates only in the gallery's tests. */
val LocalRandomPickColor = androidx.compose.runtime.staticCompositionLocalOf { RandomPickColor }

/** STK-245: the colours the gallery shows the owner for a random pick's border, the built one ([RandomPickColor]) first. */
val RANDOM_PICK_CANDIDATES: List<Pair<String, Color>> = listOf("amber" to RandomPickColor, "teal" to Color(0xff1b9e8c), "rose" to Color(0xffd6457a))

/** STK-245: what screen readers hear after a card picked at random. */
const val RANDOM_WORD = "picked at random"

/** STK-242: the line of a choice's panel when no card of the group could be chosen. */
const val NOTHING_CHOSEN = "No card could be chosen"

/**
 * STK-242, STK-244 (owner, 2026-12-06): the title of a choice's panel ([GameDevice.Reveal.choice]) for [viewer]: its chooser's is the
 * choice's own, as asked ("Choose cards" for a long sentence, as the asked panel's, STK-030); another player's that of the reveal it
 * stands in place of (HIS-150, HIS-233, ZON-127; [name] who revealed, "You" for the viewer), else "<chooser> chose · <source>", "is
 * choosing" until the answer is made.
 */
fun choicePanelTitle(viewer: String, reveal: GameDevice.Reveal, name: String, ownerName: String, chooserName: String, cardNames: List<String>,
    sourceName: String?): String {
    val choice = reveal.choice ?: return revealTitle(viewer, reveal, name, ownerName, cardNames, sourceName)
    if (choice.chooser.value == viewer) return ObjectsShape.of(asDecision(choice)).title
    if (choice.merged) return revealTitle(viewer, reveal, name, ownerName, cardNames, sourceName)
    return "$chooserName ${if (choice.chosen == null) "is choosing" else "chose"}" + (sourceName?.let { " · $it" } ?: "")
}

/** [choice] as the decision it was or would have been, for the asked panel's title ([ObjectsShape]). */
private fun asDecision(choice: GameDevice.GroupChoice) = Decision.ChooseObjects(DecisionId(choice.decision ?: "shown"), choice.chooser, null,
    choice.options.map { ObjectId.Card(it, 0) }, choice.min, choice.max, choice.text, among = true)

/**
 * STK-242..STK-245 (owner, 2026-12-06, prod report 5HZ5J7): a choice from among a group of cards as a panel docked above the hand, for its
 * chooser when they weren't asked it and for every other player who may see the cards: the title ([choicePanelTitle]), the source at the
 * right with its whole text, the choice's sentence highlighted (STK-230), the cards that could be chosen, then the group's other cards
 * dimmed under "Other cards" (STK-224) or, when none could be chosen, "No card could be chosen" above them all. The answer shows its
 * cards with the violet border of a tapped pick; a card picked at random right after with a border of its own ([LocalRandomPickColor]). OK, the
 * main button, only acknowledges it ([dismiss]: local, the other player never waits, STK-243).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoiceRevealPanel(play: TableBoard, viewer: String, reveal: GameDevice.Reveal, name: String, ownerName: String, chooserName: String,
    dismiss: () -> Unit) {
    val randomColor = LocalRandomPickColor.current
    val choice = reveal.choice ?: return
    var hidden by remember(reveal.key) { mutableStateOf(false) }
    val inspector = remember(reveal.key) { ChoiceInspector() }
    val locate = LocalBoardLocate.current
    val source = reveal.source?.let { choiceCard(play, viewer, "reveal-source/${it.value}", it.value, true, reveal.sourceName ?: "") }
    val sourceName = reveal.sourceName ?: source?.name?.takeIf { source.cardId != null }
    val cards = reveal.cards.mapIndexed { i, card -> card to choiceCard(play, viewer, "choice/$i/${card.value}", card.value, true, "A card") }
    val options = cards.filter { it.first in choice.options }
    val others = cards.filter { it.first !in choice.options }.sortedBy { it.second.name }
    val chosen = choice.chosen.orEmpty().toSet()
    // STK-285: cards of several zones under a heading per zone, by where they lay as the choice was made
    val placed = choice.places.associate { it.card to ZonePlace.of(it.zone, it.owner.value) }
    val parts = zoneParts(options, others) { placed[it.first] }
    val title = choicePanelTitle(viewer, reveal, name, ownerName, chooserName, cards.map { it.second.name }, sourceName)
    // STK-181, STK-230: the source's whole text, the clause the choice asks highlighted
    val text = revealText(play, reveal, source?.shown == true)
    val asked = text?.let { AskedPart.clauses(it, choice.text) }
    LaunchedEffect(reveal) {
        AppLog.info("game", "Choice panel in ${reveal.event} (panel ${reveal.index + 1} of the event): \"$title\" for viewer ${viewer.take(8)} " +
            "(${if (choice.chooser.value == viewer) "the chooser" else "another player who may see the cards"}), chooser ${choice.chooser.value.take(8)}, " +
            "${choice.how}; could be chosen ${options.map { "${it.second.name} ${it.first.value}" }}, other cards ${others.map { "${it.second.name} ${it.first.value}" }}, " +
            "bordered as chosen ${choice.chosen?.map { it.value } ?: "nothing yet"}" +
            (if (reveal.random.isEmpty()) "" else ", bordered as picked at random ${reveal.random.map { it.value }}") +
            (if (choice.options.isEmpty()) ", \"$NOTHING_CHOSEN\"" else "") +
            ", by zone: ${zonePartsLog(parts) { it.second.name }}" +
            ", text ${text?.let { "\"${it.take(160)}\"" } ?: "none"}, ${askedLog(text, choice.text, asked)}")
    }
    @Composable
    fun Card(card: Pair<arcanum.engine.state.CardId, ChoiceCardData>, dimmed: Boolean) {
        val random = card.first in reveal.random
        val picked = card.first in chosen
        val face = card.second
        // STK-262: one on the battlefield flashes there at a tap
        ChoiceCardFace(face, (if (dimmed && !random) Modifier.alpha(.55f) else Modifier).choiceCardGestures(face.key,
            tap = { locate.flashOnBattlefield(face.cardId, "a card of the other player's choice panel") },
            hold = { inspector.hold(face, it) }, keyHold = { inspector.keyHold(face, it) }, moved = inspector::moved),
            selected = picked || random, ring = if (picked) AutomatumViolet else randomColor, ringWord = if (picked) "chosen" else RANDOM_WORD)
    }
    CompositionLocalProvider(LocalChoiceFrame provides ChoiceFrame(viewer)) {
        // TRN-063: its OK is the main button (its own button where there is none); it only acknowledges the panel
        val onMain = MainButtonAction(MainAction("OK", Icons.Outlined.Check, tooltip = "Close the panel") { dismiss() })
        AutomatumDockPanel("Choice", hidden, { hidden = !hidden }, "choice panel", buttons = {
            if (!onMain) ChoiceButton("OK", Icons.Outlined.Check, Modifier.testTag(REVEAL_OK_TAG), primary = true, onClick = dismiss)
        }) {
            ChoiceHead(title, source, inspector) {
                text?.let { AskedText(it, asked, "Ability") }
            }
            if (parts != null) {
                if (options.isEmpty()) Text(NOTHING_CHOSEN, Modifier.padding(vertical = 2.dp), fontSize = 12.sp, color = Color(0xff4b5a5f))
                ZonePartRows(parts, viewer) { card, dimmed -> Card(card, dimmed) }
            } else if (options.isNotEmpty()) {
                WishPanelCards(options.size, choiceCardSize().first, 6.dp)
                FlowRow(Modifier.fillMaxWidth().semantics { contentDescription = "Cards that could be chosen, ${options.size}" },
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (card in options) Card(card, dimmed = false)
                }
            } else Text(NOTHING_CHOSEN, Modifier.padding(vertical = 2.dp), fontSize = 12.sp, color = Color(0xff4b5a5f))
            if (parts == null && others.isNotEmpty()) {
                WishPanelCards(others.size, choiceCardSize().first, 6.dp)
                Text("Other cards", Modifier.semantics { heading() }, fontSize = 12.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, color = Color(0xff4b5a5f))
                FlowRow(Modifier.fillMaxWidth().padding(bottom = 4.dp).semantics { contentDescription = "Other cards, ${others.size}" },
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (card in others) Card(card, dimmed = true)
                }
            }
            ChoiceInspection(inspector, play, viewer)
        }
    }
}
