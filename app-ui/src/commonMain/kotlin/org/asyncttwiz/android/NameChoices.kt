package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.api.CardTypeRef
import arcanum.api.FaceDefinition
import arcanum.api.ObjectFilter
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.view.SubtypeKind
import arcanum.engine.view.Subtypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.asyncttwiz.automatum.PrintedCards
import org.asyncttwiz.protocol.CardSearchRules
import arcanum.parser.OracleParser
import org.asyncttwiz.storage.CatalogCard
import org.asyncttwiz.storage.CatalogCardSearch
import org.asyncttwiz.appui.ioDispatcher

/**
 * Card names for "choose a card name" (CR 201.4, final cast review #1): every name of a card that contains what the player
 * typed and passes the effect's restriction ([filter]), by name. Blocking: called off the main thread.
 */
fun interface CardNameSuggestions {
    fun names(text: String, filter: ObjectFilter): List<String>
}

/** The device's card catalog: names containing [text], by name. Nothing while the catalog isn't installed. */
class CatalogCardNames(private val services: AppServices) : CardNameSuggestions {
    override fun names(text: String, filter: ObjectFilter): List<String> = searchedNames(text, filter) { query ->
        (services.catalogRepository().searchCards(query, limit = SUGGESTIONS, budget = 20_000) as? CatalogCardSearch.Page)?.cards.orEmpty()
    }
}

/**
 * "Create a copy of the card with the chosen name" (CR 707.12): the card named so in the device's card records ([repository]), built
 * as a deck's cards are (the printing's card data, then the parser, [namedCardDefinition]). Blocking: the device's engine thread
 * asks it. Nothing while the records aren't installed.
 */
class CatalogNamedCards(private val repository: () -> org.asyncttwiz.storage.CardCatalog) : org.asyncttwiz.protocol.game.NamedCards {
    override fun definition(name: String): arcanum.api.CardDefinition? {
        val quoted = "\"" + name.replace("\"", "") + "\""
        val page = repository().searchCards("!$quoted", limit = NAMED_CARDS, budget = 20_000) as? CatalogCardSearch.Page ?: return null
        return namedCardDefinition(page.cards, page.metadata, name)
    }
}

/** The engine definition of the card named [name] among [cards] (a card search's, with the records' [metadata]): the first
 * card that isn't a token whose name, or one of whose names, is [name], built as a deck's card is; null when there is none or
 * its card data can't be read. */
fun namedCardDefinition(cards: List<CatalogCard>, metadata: org.asyncttwiz.storage.CatalogMetadata?, name: String): arcanum.api.CardDefinition? {
    val folded = CardSearchRules.foldName(name)
    val card = cards.filterNot { it.printing.token }.firstOrNull { card ->
        CardSearchRules.foldName(card.name) == folded || card.namedParts().any { CardSearchRules.foldName(it.name) == folded }
    } ?: return null
    val definition = org.asyncttwiz.protocol.PhysicalCardFaces.normalize(
        org.asyncttwiz.storage.ResolvedDeckEntry(org.asyncttwiz.storage.DeckSection.MAINBOARD, 1, card.faces, emptyList()).definition(metadata))
    // D9 (MDLPM7): its faces name its printing, so its copy is drawn with its picture on every device
    return org.asyncttwiz.protocol.game.GameCards.parse(definition).definition?.let { org.asyncttwiz.protocol.game.GameCards.byPrinting(it, definition) }
}

/** The cards a named card's search brings: the card, its printings' variants. */
private const val NAMED_CARDS = 10

/** The names for [text] by [search], the card search: the cards with exactly that name too, as any number of cards before them by
 * name may contain it ("Fire" among the cards with "fire" in their names), and [catalogNames] puts their names first. */
fun searchedNames(text: String, filter: ObjectFilter, search: (String) -> List<CatalogCard>): List<String> {
    val quoted = "\"" + text.replace("\"", "") + "\""
    return catalogNames(search("!$quoted") + search(quoted), text, filter)
}

/**
 * The names [cards] offer: each name of a card apart (CR 709.4a, 201.4b-f: a split card's halves, not both; a double-faced
 * card's sides; flip, Adventure, Omen and prepare names), those containing [text], or all of a card whose whole name does when
 * no one name has it ("Fire //"), the restriction judged by that part's own characteristics; a name that is [text] first, then
 * by name. Accents don't count, as in the search (CR 201.4). The search can't take the restriction: it judges a whole card. No
 * token's name.
 */
fun catalogNames(cards: List<CatalogCard>, text: String, filter: ObjectFilter): List<String> {
    val typed = CardSearchRules.foldName(text)
    return cards.asSequence().filterNot { it.printing.token }.flatMap { card ->
        val parts = card.namedParts()
        parts.filter { typed in CardSearchRules.foldName(it.name) }
            .ifEmpty { if (typed in CardSearchRules.foldName(card.name)) parts else emptyList() }
    }.filter { CardNameFilter.allows(filter, PrintedCards.named(it.name, it.typeLine)) }.map { it.name }.distinct()
        .sortedWith(compareBy({ CardSearchRules.foldName(it) != typed }, { it })).toList()
}

/** Where the panel's card-name field takes its suggestions from; null: the device's card catalog. */
val LocalCardNameSuggestions = staticCompositionLocalOf<CardNameSuggestions?> { null }

/** Cards the search brings; each may give several names, and the restriction leaves out some. */
private const val SUGGESTIONS = 40

/**
 * The restriction of a card name to choose ("a nonland card name", CR 201.4) on cards themselves: by their printed card
 * types, supertypes and subtypes. A part of it that isn't about these (it can't be judged on a card) lets every card pass.
 */
object CardNameFilter {
    /** Whether [face] passes [filter]. */
    fun allows(filter: ObjectFilter, face: FaceDefinition): Boolean = when (filter) {
        ObjectFilter.Any -> true
        is ObjectFilter.And -> filter.all.all { allows(it, face) }
        is ObjectFilter.Or -> filter.any.any { allows(it, face) }
        is ObjectFilter.Not -> !judged(filter.filter) || !allows(filter.filter, face)
        is ObjectFilter.Type -> (filter.cardType as? CardTypeRef.Literal)?.let { it.cardType in face.types } ?: true
        is ObjectFilter.Super -> filter.supertype in face.supertypes
        is ObjectFilter.Sub -> (filter.subtype as? SubtypeRef.Literal)?.let { it.subtype in face.subtypes } ?: true
        else -> true
    }

    /** Whether [filter] says anything that can be judged on a card itself. */
    private fun judged(filter: ObjectFilter): Boolean = when (filter) {
        is ObjectFilter.And -> filter.all.any(::judged)
        is ObjectFilter.Or -> filter.any.isNotEmpty() && filter.any.all(::judged)
        is ObjectFilter.Not -> judged(filter.filter)
        is ObjectFilter.Type -> filter.cardType is CardTypeRef.Literal
        is ObjectFilter.Super -> true
        is ObjectFilter.Sub -> filter.subtype is SubtypeRef.Literal
        else -> false
    }
}

/** Where a suggested name comes from (STK-041): the viewer's own library, the cards seen this game, or every card. */
sealed interface NameSource {
    data object Library : NameSource
    data object Seen : NameSource
    data object Catalog : NameSource
}

/** A name to choose with where it comes from. */
data class NameSuggestion(val name: String, val source: NameSource)

/**
 * STK-041 (owner gallery review, 2026-11-06): the game's names offered first for "choose a card name", those passing
 * [decision]'s restriction and containing [typed]: the cards of [viewer]'s own library as their device knows them, then
 * the cards [viewer] may see now (public zones, their own hand: [arcanum.engine.Host.visible]), each name once, by
 * name in each group. Each name of a card is apart, the restriction judged by its own part (CR 709.4a, 201.4b-f). Nothing of
 * the other player's hidden cards (I-D27), whoever is deciding.
 */
fun gameNames(state: GameState, viewer: String, decision: Decision.ChooseCardName, typed: String): List<NameSuggestion> {
    fun faces(id: ObjectId) = state.obj(id)?.takeIf { !it.token }?.definition?.faces.orEmpty()
    val folded = CardSearchRules.foldName(typed)
    fun names(ids: Collection<ObjectId>) = ids.flatMap(::faces)
        .filter { folded in CardSearchRules.foldName(it.name) && CardNameFilter.allows(decision.filter, it) }
        .map { it.name }.distinct().sorted()
    val me = state.players.firstOrNull { it.id.value == viewer } ?: return emptyList()
    val own = me.library.toSet()
    val library = names(own)
    // (CR 731.2e: a card face down under a creature merged on top of it only to who may look at it)
    val visible = arcanum.engine.Host.visible(state, me.id)
    val seen = names(visible.filter { it !in own && state.obj(it)?.ownCardSeen(visible) == true }) - library.toSet()
    return library.map { NameSuggestion(it, NameSource.Library) } + seen.map { NameSuggestion(it, NameSource.Seen) }
}

/** A finished search of the card records for [typed]: it gave its names, or [failure]. */
private class NameSearch(val typed: String, val failure: Throwable?)

/**
 * "Name a card" (STK-041, CR 201.4; owner gallery review, 2026-11-06): a search field autocompleting card names, never
 * free text: the names of your own library first (a card-stack icon), then of cards seen this game (an eye icon), then
 * every card of the device's card records, each passing the effect's restriction ("a nonland card name"). A tap on a name
 * chooses it (written in the field); OK names it. That no card's name has what is written is said only once the records were searched
 * for it; records that couldn't be searched say so, with Retry (independent review, 2026-12-24).
 */
@Composable
fun CardNameSection(cast: FlowQuestions, decision: Decision.ChooseCardName) {
    val services = AppServices.current
    val viewer = LocalChoiceFrame.current.viewer
    val source = LocalCardNameSuggestions.current ?: remember(services) { CatalogCardNames(services) }
    // STK-176: saved, so hiding the panel with the eye keeps what was written and chosen
    val asked = cast.asked(decision).value
    var text by androidx.compose.runtime.saveable.rememberSaveable(asked, key = "name/$asked") { mutableStateOf("") }
    var chosen by androidx.compose.runtime.saveable.rememberSaveable(asked, key = "name-chosen/$asked") { mutableStateOf<String?>(null) }
    KeptInput("card name of ${decision.id.value}", "\"$text\", chosen $chosen")
    var catalog by remember(decision.id) { mutableStateOf(emptyList<String>()) }
    val typed = text.trim()
    val game = remember(decision.id, typed) {
        runCatching { cast.engine?.let { gameNames(it, viewer, decision, typed) }.orEmpty() }.getOrDefault(emptyList())
    }
    var searched by remember(decision.id) { mutableStateOf<NameSearch?>(null) }
    var tries by remember(decision.id) { mutableIntStateOf(0) }
    LaunchedEffect(decision.id, typed, tries) {
        searched = null
        if (typed.length < 2) { catalog = emptyList(); return@LaunchedEffect }
        val found = withContext(ioDispatcher) { runCatching { source.names(typed, decision.filter) } }
        catalog = found.getOrDefault(emptyList())
        searched = NameSearch(typed, found.exceptionOrNull())
        found.exceptionOrNull()?.let { AppLog.warn("decision", "Naming a card: the card records couldn't be searched for \"$typed\" (try ${tries + 1}): $it") }
    }
    val result = searched?.takeIf { it.typed == typed }
    val known = game.map { it.name.lowercase() }.toSet()
    val suggestions = game + catalog.filter { it.lowercase() !in known }.distinct().map { NameSuggestion(it, NameSource.Catalog) }
    // What is written names a card when it is one of the names offered
    val named = chosen ?: suggestions.firstOrNull { CardSearchRules.foldName(it.name) == CardSearchRules.foldName(typed) }?.name
    val focus = LocalFocusManager.current
    Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
        OutlinedTextField(text, { text = it; chosen = null }, Modifier.fillMaxWidth().semantics { contentDescription = "Card name" },
            singleLine = true, leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
            placeholder = { Text("Find a card", fontSize = 12.sp) }, textStyle = LocalTextStyle.current.copy(fontSize = 13.sp))
        if (suggestions.isEmpty() && result?.failure == null) Text(when {
            typed.length < 2 -> "Write at least two letters of its name."
            // Still searching: nothing is said yet, its line kept so the panel doesn't jump
            result == null -> ""
            else -> "No card's name has that in it."
        }, fontSize = 11.sp, color = Color(0xff4b5a5f))
        if (suggestions.isNotEmpty()) Column(Modifier.heightIn(max = 176.dp).verticalScroll(rememberScrollState())) {
            for (suggestion in suggestions.take(40)) NameRow(suggestion, suggestion.name == named) {
                // The choice is made: the keyboard goes, leaving the panel's OK in sight (and no cursor left inside the name)
                chosen = suggestion.name; text = suggestion.name; focus.clearFocus()
            }
        }
        result?.failure?.let { failure ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(cardRecordsFailure(failure), Modifier.weight(1f), fontSize = 11.sp, color = Color(0xff4b5a5f))
                ChoiceButton("Retry", Icons.Outlined.Refresh) { tries++ }
            }
        }
        OkRow(decision, named != null) { named?.let { cast.answer(Answer.CardName(it)) } }
    }
}

/** A suggested name: its source's icon (your library: a card stack; seen: an eye), the name; chosen: violet. */
@Composable
private fun NameRow(suggestion: NameSuggestion, chosen: Boolean, choose: () -> Unit) {
    val where = when (suggestion.source) {
        NameSource.Library -> "in your library"
        NameSource.Seen -> "seen this game"
        NameSource.Catalog -> "a card"
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp)
        .background(if (chosen) AutomatumViolet.copy(alpha = .12f) else Color.Transparent, RoundedCornerShape(6.dp))
        .clickable(onClickLabel = "Name it") { choose() }
        .semantics(mergeDescendants = true) { contentDescription = "${suggestion.name}, $where" + if (chosen) ", chosen" else "" }
        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val icon = when (suggestion.source) {
            NameSource.Library -> Icons.Outlined.Layers
            NameSource.Seen -> Icons.Outlined.Visibility
            NameSource.Catalog -> null
        }
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = if (chosen) AutomatumViolet else Color(0xff4b5a5f))
        }
        Text(suggestion.name, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal, color = if (chosen) AutomatumViolet else Color(0xff26343a))
        if (chosen) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = AutomatumViolet)
    }
}

/** Every creature type of the pinned rules (CR 205.3m), by name. */
val creatureTypes: List<Subtype> by lazy {
    OracleParser.subtypes.map(::Subtype).filter { Subtypes.kindOf(it) == SubtypeKind.Creature }.sortedBy { it.name }
}

/**
 * "Choose a creature type" with no given list (CR 205.3m): every creature type, narrowed by what the player types; a tap
 * chooses one. Never only the types in the game, which would hint at the other player's hidden cards (I-D27).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreatureTypeSection(cast: FlowQuestions, decision: Decision.ChooseSubtype) {
    // STK-176: saved, so hiding the panel with the eye keeps it
    val asked = cast.asked(decision).value
    var filter by androidx.compose.runtime.saveable.rememberSaveable(asked, key = "type-filter/$asked") { mutableStateOf("") }
    Section("Choose a creature type", "Find a type and ${PointerWords.tap(desktopLayout(), lower = true)} it.") {
        OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Find a type", fontSize = 12.sp) }, textStyle = LocalTextStyle.current.copy(fontSize = 13.sp))
        val shown = creatureTypes.filter { it.name.contains(filter.trim(), ignoreCase = true) }
        FlowRow(Modifier.heightIn(max = 168.dp).verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (type in shown) SuggestionChip({ cast.answer(Answer.SubtypeChoice(type)) }, label = { Text(type.name, fontSize = 12.sp) },
                icon = { Icon(Icons.Outlined.Label, null, Modifier.size(16.dp)) })
        }
        if (shown.isEmpty()) Text("No creature type has that in its name.", fontSize = 11.sp)
    }
}
