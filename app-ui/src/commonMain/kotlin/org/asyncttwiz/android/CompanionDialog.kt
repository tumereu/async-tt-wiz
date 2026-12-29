package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import arcanum.engine.setup.Companions
import arcanum.engine.state.ObjectId
import org.asyncttwiz.protocol.CompanionChoice
import org.asyncttwiz.protocol.LobbyPreparation
import org.asyncttwiz.protocol.PreparedDeck
import org.asyncttwiz.protocol.SubmittedDefinition
import org.asyncttwiz.protocol.game.CompanionChoices

/** The test tags of the companion dialog's options and OK. */
const val COMPANION_OPTION_TAG = "companion-option"
const val COMPANION_OK_TAG = "companion-ok"

/** One companion the dialog offers: its card, its condition in the card's words and whether the main deck meets it. */
private data class CompanionOption(val card: SubmittedDefinition, val condition: String?, val met: Boolean)

/**
 * Owner, 2026-12-29: Ready with a deck whose Side or Maybe holds cards with companion asks which one is its companion (CR 103.2b), before the
 * player is ready: a row per companion, its small card (holding it inspects it), its name and its condition as the card prints it, greyed
 * when [deck]'s Main doesn't meet it; and "No companion". Selected as it opens: [CompanionChoices.preselected], [last] being the match's last
 * game's choice. OK ([choose]) is greyed until something is selected.
 */
@Composable
fun CompanionDialog(preparation: LobbyPreparation, deck: PreparedDeck, last: CompanionChoice?, dismiss: () -> Unit, choose: (CompanionChoice) -> Unit) {
    val cards = remember(preparation.definitions, deck) { CompanionChoices.cards(preparation, deck) }
    // The conditions are the engine's to check, over the parsed main deck: off the main thread, the options greyed for that moment
    var options by remember(cards) { mutableStateOf<List<CompanionOption>?>(null) }
    LaunchedEffect(cards) {
        val found = withContext(Dispatchers.Default) {
            val met = CompanionChoices.met(preparation, deck, cards.map { it.definition })
            cards.mapIndexed { i, card -> CompanionOption(card, CompanionChoices.condition(card.definition), met[i]) }
        }
        options = found
    }
    CompanionOptionsDialog("Ready", cards, options, last, dismiss, choose)
}

/**
 * LOB-297: the same dialog on the table, for the player of a deck dealt at random as the game started (LOB-250), who had none to choose for
 * at Ready: their companions, those whose condition the engine found met to be chosen, the others greyed. It is the first question of their own
 * opening, which the other player's doesn't wait for, so there is no Cancel.
 */
@Composable
fun GameCompanionHost(toolkit: TableToolkitController, play: TableBoard) {
    val viewer = toolkit.viewer
    val question = AutomatumOpening.companionOwed(play, viewer)?.takeIf { AutomatumDrags.opening(play.board, viewer) } ?: return
    val state = play.engine?.state ?: return
    // The other player's companion shown to this one comes first (HIS-301)
    if (toolkit.engine?.revealing() == true) return
    // Each card once, though the deck holds several copies: any of them is the same choice
    val found = remember(question) {
        (question.options + question.others).mapNotNull { id ->
            val card = state.obj(id)?.definition ?: return@mapNotNull null
            val name = card.faces.first().name
            val data = play.definitions.firstOrNull { d -> CompanionChoices.isCompanion(d.definition) && d.definition.faces.first().name == name }
            if (data == null) AppLog.error("opening", "No card data for the companion $name ($id)")
            data?.let { (id as? ObjectId.Card)?.card?.value to CompanionOption(it, Companions.ability(card)?.requirement, id in question.options) }
        }.distinctBy { it.second.card.digest }.sortedBy { it.second.card.definition.shownName }
    }
    CompanionOptionsDialog("the game's start", found.map { it.second.card }, found.map { it.second }, null, null) { choice ->
        toolkit.chooseCompanion(found.firstOrNull { it.second.card.digest == choice.definition }?.first)
    }
}

/** The dialog of both: [cards], greyed until their [options] are known; without [cancel] it can't be left but by choosing. */
@Composable
private fun CompanionOptionsDialog(where: String, cards: List<SubmittedDefinition>, options: List<CompanionOption>?, last: CompanionChoice?,
    cancel: (() -> Unit)?, choose: (CompanionChoice) -> Unit) {
    val offered = cards.map { it.digest }
    var selected by remember(offered) { mutableStateOf<CompanionChoice?>(null) }
    LaunchedEffect(offered, options != null) {
        val found = options ?: return@LaunchedEffect
        if (selected == null) selected = CompanionChoices.preselected(found.filter { it.met }.map { it.card.digest }, last)
        AppLog.info("lobby", "Companion dialog at $where: ${found.joinToString { "${it.card.definition.name} ${if (it.met) "can be chosen" else "greyed (${it.condition})"}" }}; " +
            "last game's choice ${last?.let { it.definition ?: "none" } ?: "-"}, selected ${selected?.let { it.definition ?: "none" } ?: "nothing"}")
    }
    var held by remember { mutableStateOf<SubmittedDefinition?>(null) }
    val scroll = rememberScrollState()
    ScreenDialog(cancel ?: {}, Modifier.testTag("companion-dialog"), title = "Choose your companion", actions = {
        if (cancel != null) DialogCancelButton("Cancel", cancel)
        DialogMainButton("OK", {
            selected?.let { choice ->
                AppLog.info("lobby", "Companion chosen at $where: ${cards.find { it.digest == choice.definition }?.definition?.name ?: "none"}")
                choose(choice)
            }
        }, Modifier.testTag(COMPANION_OK_TAG), enabled = selected != null)
    }) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (card in cards) {
                val option = options?.find { it.card.digest == card.digest }
                val name = card.definition.shownName
                CompanionRow(name, option?.condition.orEmpty(), option?.met == true, selected?.definition == card.digest,
                    { selected = CompanionChoice(card.digest) }) { CompanionCard(card, { open -> held = card.takeIf { open } }, { scroll.dispatchRawDelta(it) }) {
                        if (option?.met == true) selected = CompanionChoice(card.digest) } }
            }
            CompanionRow("No companion", null, true, selected?.let { it.definition == null } == true, { selected = CompanionChoice() }, null)
        }
        // Inside the dialog: from outside, its window would lie behind the dialog's
        held?.let { card ->
            PodCardArtPreview(remember(card.digest) { card.definition.takeIf { it.faces.isNotEmpty() }?.let { InspectedCard.retained(it) } }, card.definition.shownName, scroll)
        }
    }
}

/** An option of the dialog: [card] at the left, its [name] and under it its [condition]; greyed when it can't be chosen. */
@Composable
private fun CompanionRow(name: String, condition: String?, enabled: Boolean, selected: Boolean, select: () -> Unit, card: (@Composable () -> Unit)?) {
    Surface(Modifier.fillMaxWidth().testTag("$COMPANION_OPTION_TAG-$name").selectable(selected, enabled, Role.RadioButton, onClick = select),
        shape = MaterialTheme.shapes.small, color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(8.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            card?.invoke()
            Column(Modifier.weight(1f).alpha(if (enabled) 1f else .5f)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                if (!condition.isNullOrEmpty()) Text(condition, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected, onClick = null, enabled = enabled)
        }
    }
}

/** The option's small card: a tap selects it as the row does, a hold inspects it, also while its option is greyed. */
@Composable
private fun CompanionCard(card: SubmittedDefinition, hold: (Boolean) -> Unit, holdScroll: (Float) -> Unit, tap: () -> Unit) {
    val currentTap by rememberUpdatedState(tap)
    val currentHold by rememberUpdatedState(hold)
    val currentScroll by rememberUpdatedState(holdScroll)
    val name = card.definition.shownName
    BoxWithConstraints(Modifier.width(56.dp).testTag("companion-card-$name").fingerTarget("companion/${card.digest}") { currentHold(it) }
        .pointerInput(card.digest) { podPickGestures(onTap = { currentTap() }, onInspect = { currentHold(it) }, onInspectScroll = { currentScroll(it) }) }
        .semantics { contentDescription = name }) {
        val width = with(LocalDensity.current) { maxWidth.roundToPx() }
        CardArtwork(remember(card.digest) { podTileArtwork(card.definition) }, name, width, (width * 1.4f).toInt(),
            Modifier.fillMaxWidth().aspectRatio(1f / 1.4f), placeholder = { PodCardPlaceholder(name) })
    }
}
