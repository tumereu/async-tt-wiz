package org.asyncttwiz.android

import org.asyncttwiz.protocol.Faults
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.ObjectId
import arcanum.engine.state.status

/**
 * Who looks at a choice and how it is framed (I-D47, I-D48): [viewer] for the cards' outlines and Inspect; [headed]: the
 * panel's own title already says what the choice is ("Scry 2 · Carrot Cake") with its instruction, so its section
 * shows neither again; [shownText]: the ability text the panel's head shows above the choice (STK-226), whose own clauses
 * its question doesn't repeat ([QuestionLine]).
 */
data class ChoiceFrame(val viewer: String = "", val headed: Boolean = false, val shownText: String? = null)

/**
 * STK-181 (owner 2026-11-22, F1): a choice's question line shows only when it says something the ability text shown above it
 * doesn't. It repeats that text when its words are a clause or a run of whole clauses of it, compared ignoring case,
 * punctuation and spacing: "You may forage. If you do, put two +1/+1 counters on it." under "When this creature enters, you
 * may forage. If you do, put two +1/+1 counters on it." does; a copy's "Choose new targets for the copy?" doesn't.
 */
object QuestionLine {
    /** Whether [question] only repeats clauses of [shown] (the ability text above it; none: it repeats nothing). */
    fun repeats(question: String, shown: String?): Boolean {
        if (shown == null) return false
        val asked = clauses(question).trim('|', ' ')
        if (asked.isEmpty()) return false
        return "| ${clauses(shown).trim('|', ' ')} |".contains("| $asked |")
    }

    /** [text] as lower-case words with "|" at each clause break (. , ; : ! ? brackets and dashes), single-spaced. */
    private fun clauses(text: String): String {
        val out = StringBuilder()
        var word = StringBuilder()
        fun token(t: String) {
            if (t == "|" && out.endsWith("|")) return
            if (out.isNotEmpty()) out.append(' ')
            out.append(t)
        }
        fun endWord() { if (word.isNotEmpty()) { token(word.toString()); word = StringBuilder() } }
        for (c in text.lowercase()) when {
            c.isLetterOrDigit() -> word.append(c)
            c in CLAUSE_BREAKS -> { endWord(); token("|") }
            else -> endWord()
        }
        endWord()
        return out.toString()
    }

    private const val CLAUSE_BREAKS = ".,;:!?()[]—–"
}

val LocalChoiceFrame = compositionLocalOf { ChoiceFrame() }

/**
 * What a choice of cards ([Decision.ChooseObjects]) is, from the engine's sentence for it (I-D47, I-D48): a choice between
 * two places ([Shape.Places]: scry, surveil, piles, discarding, a mulligan's bottom), putting cards in order
 * ([Shape.Order]) or picking some ([Shape.Pick]).
 */
data class ObjectsShape(
    val shape: Shape,
    /** What the choice is: "Scry 2", "Surveil 1", "Discard 1", "Sacrifice". */
    val title: String,
    /** A short instruction. */
    val instruction: String,
    val first: String,
    val second: String? = null,
    /** The answer is the cards in the first area (piles) rather than those in the second. */
    val chosenFirst: Boolean = false,
    /** The order of the first or second area answers the engine's next question about them (CR 701.22, 701.25). */
    val orderFirst: Boolean = false,
    val orderSecond: Boolean = false,
    /** A search (STK-056): the searched zones' other cards show in an unselectable "Other cards" section. */
    val search: Boolean = false,
    /** An order of spells to cast or copies (STK-054): a top-down list of rows dragged by their handles, as triggers are ordered. */
    val rows: Boolean = false,
) {
    enum class Shape { Places, Order, Pick }

    companion object {
        /** [arranges]: the game asks its players for the order of cards going to their graveyard together (STK-289), so an area that goes there is
         * put in order too ([arcanum.engine.state.GameState.arrangesGraveyards]). */
        fun of(d: Decision.ChooseObjects, desktop: Boolean = PointerWords.desktop, arranges: Boolean = false): ObjectsShape {
            val tap = PointerWords.tap(desktop)
            val text = plainText(d.text)
            val n = d.options.size
            val count = countText(d.min, d.max, n)
            return when {
                text == "Put on the bottom" -> ObjectsShape(Shape.Places, "Scry $n",
                    "$tap a card to move it between Top and Bottom; drag to order them (1 is nearest the top).",
                    "Top", "Bottom", orderFirst = true, orderSecond = true)
                text == "Put into your graveyard" -> ObjectsShape(Shape.Places, "Surveil $n",
                    if (arranges) "$tap a card to move it between Top and Graveyard; drag to order them (1 on top)."
                    else "$tap a card to move it between Top and Graveyard; drag to order the top (1 on top).",
                    "Top", "Graveyard", orderFirst = true, orderSecond = arranges)
                text == "First pile" || text == "Face-up pile" -> {
                    val faceUp = text == "Face-up pile"
                    ObjectsShape(Shape.Places, "Separate into piles", "$tap a card to move it to the other pile.",
                        if (faceUp) "Face-up pile" else "Pile 1", if (faceUp) "Face-down pile" else "Pile 2", chosenFirst = true)
                }
                // STK-296: both its questions are one split into three ([PilesSection])
                text == "First of three piles" || text == "Second of three piles" -> ObjectsShape(Shape.Places, "Separate into piles",
                    "$tap a card to move it to the next pile, or drag it to a pile. A pile can be empty.", "Pile 1", "Pile 2", chosenFirst = true)
                text.startsWith("Discard") -> ObjectsShape(Shape.Places,
                    if (text.startsWith("Discard down")) text else if (d.min == d.max) "Discard ${d.min}" else "Discard",
                    "$tap the cards to discard ($count)" + if (arranges && d.max != 1) "; drag to order them (1 on top of your graveyard)." else ".",
                    "Hand", "Discard", orderSecond = arranges)
                text.startsWith("Put ") && text.endsWith("on the bottom of your library") -> ObjectsShape(Shape.Places, "Mulligan",
                    "$tap the cards to put on the bottom ($count).", "Keep", "Bottom")
                text.startsWith("Order") -> {
                    // Where the first of them goes, as the engine's question says: on top, nearest the top of those put on the bottom
                    // (CR 401.4), or first of several cast or copied one after another (CR 608.2g, 707.10d: the lowest on the Stack)
                    // (owner, 2026-12-24: those keep 1 as the first, the title and the hint saying what comes of it)
                    val (title, area, one) = when {
                        "on the bottom" in text -> Triple("Order", "Bottom", "is nearest the top")
                        "cast first" in text -> Triple("Order to cast", "Order", "is cast first, so it resolves last")
                        "on the Stack first" in text -> Triple("Order the copies", "Order", "goes on the Stack first, so it resolves last")
                        // CR 702.47b: cards spliced onto a spell
                        text == Decision.ChooseObjects.ORDER_SPLICED -> Triple("Order the spliced cards", "Order", "happens first")
                        text == Decision.ChooseObjects.ORDER_INTO_GRAVEYARD -> Triple("Order graveyard", "Graveyard", "goes on top")
                        // STK-292 (owner, 2026-12-25): the cards a search found, a list from the top of the library down
                        text == Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY -> Triple("Order library", "Order", "is on top of your library")
                        else -> Triple("Order", "Top", "goes on top")
                    }
                    // Owner, 2026-12-25 (gallery 1112, 1113): casts and copies are rows, as triggers to order are; owner, 2026-12-27: the
                    // graveyard's cards are ordered as cards put into a library are (STK-289)
                    val rows = title != "Order" && area != "Graveyard"
                    ObjectsShape(Shape.Order, title, if (rows) "Drag them by their handles into order, then OK: 1 $one."
                        else "Drag the cards into order, or ${tap.lowercase()} them in order: 1 $one.", area, rows = rows)
                }
                // STK-056: a search is titled by what is searched, up to the sentence's first comma ("Search your
                // library for a basic land card"), an activated ability's cost left out
                SEARCH.find(text) != null -> ObjectsShape(Shape.Pick,
                    SEARCH.find(text)?.groupValues?.get(1)?.trim().orEmpty().replaceFirstChar { it.uppercase() },
                    "$tap ${pickCount(d.min, d.max, n)}, then OK.", "Cards", search = true)
                else -> ObjectsShape(Shape.Pick, pickTitle(text), "$tap ${d.total?.let(::reaching) ?: pickCount(d.min, d.max, n)}, then OK.", "Cards")
            }
        }

        /** A search instruction in the engine's sentence: "Search …" up to its first comma or full stop, at the start, after
         * an activated ability's cost ("{T}, Sacrifice this land: Search your library for …"), or inside a sentence ("When
         * this creature enters, you may search your library for …", report STK-056 2026-11-12: such a search was taken for
         * a plain choice and showed no other cards). */
        private val SEARCH = Regex("""(?:^|:\s+|\b)([Ss]earch\b[^,.;]*)""")

        /** The engine's sentence without its rules references: "Discard down to 7 cards (CR 514.1)" → "Discard down to 7 cards". */
        fun plainText(text: String) = text.replace(Regex("""\s*\(CR [^)]*\)"""), "").trim()

        private fun pickTitle(text: String) = when {
            text.startsWith("Choose to ") -> text.removePrefix("Choose to ").replaceFirstChar { it.uppercase() }
            text.endsWith("?") -> text.removeSuffix("?")
            // STK-291: a vote, its sentence being in the text shown
            text.startsWith("Vote for ") -> "Vote"
            else -> text
        }.let { if (it.length > 40) "Choose cards" else it }

        private fun countText(min: Int, max: Int?, n: Int): String = when {
            max != null && min == max -> "exactly $min"
            min == 0 && (max == null || max >= n) -> "any number"
            min == 0 -> "up to $max"
            max == null || max >= n -> "at least $min"
            else -> "$min to $max"
        }

        /** "+1/+1 counters", or "counters" of any kinds. */
        private fun countersOf(property: arcanum.api.NumericProperty.Counters): String = property.kind
            ?.let { org.asyncttwiz.automatum.ComputedBoard.counterName(it).removeSuffix(" counter") + " counters" }
            ?: "counters"

        /** A choice up to a total says the total: "at least 1" would read as if one card were enough (CR 701.59a, 702.122a). */
        private fun reaching(total: arcanum.api.Total): String? {
            val amount = (total.atLeast as? arcanum.api.Value.Fixed)?.value ?: return null
            val what = when (total.property) {
                arcanum.api.NumericProperty.ManaValue -> "mana value"
                // Crew and saddle count power by their own rule (CR 702.122a, 702.171a)
                arcanum.api.NumericProperty.Power, is arcanum.api.NumericProperty.PowerFor -> "power"
                arcanum.api.NumericProperty.Toughness -> "toughness"
                // "Remove two +1/+1 counters from among creatures you control" (CR 118.3): the counters together, not the cards
                is arcanum.api.NumericProperty.Counters -> return "cards with $amount or more ${countersOf(total.property as arcanum.api.NumericProperty.Counters)} among them"
                else -> return null
            }
            return "cards with total $what $amount or more"
        }

        private fun pickCount(min: Int, max: Int?, n: Int): String = when {
            max != null && min == max -> if (min == 1) "one card" else "$min cards"
            min == 0 && max == 1 -> "one card or none"
            else -> "${countText(min, max, n)} of the cards"
        }
    }
}

/** STK-260 (owner, 2026-12-17): [d]'s question as players read it, the card's words kept and the player its "they" means named in
 * brackets after it ("Choose a creature from among the nonland permanents they (Bob) control."), as STK-220 names a spell's "you". */
fun questionText(d: Decision.ChooseObjects, names: Map<String, String>): String =
    d.named { org.asyncttwiz.automatum.PlayerNames.of(names, it.value, "the other player", "ChoiceScreens") }

/** STK-260 (owner, 2026-12-17): a choice's title ([choiceWhat]), except that a question naming another player ("… they (Bob) control.")
 * is the title whole, however long: who the permanents are chosen for is said nowhere else. STK-285: a yes or no asked by the ability of a
 * [keyword] is titled by it. */
fun choiceTitle(decision: Decision, names: Map<String, String>, keyword: String? = null): String =
    (decision as? Decision.May)?.let { MayTitles.of(it, keyword) } ?: (decision as? Decision.ChooseObjects)?.takeIf { it.they.isNotEmpty() }?.let { questionText(it, names) } ?: choiceWhat(decision)

/** What an open decision is, in a few words, for a choice's title (I-D47): "Scry 2", "Choose a colour", "Divide 3". */
fun choiceWhat(decision: Decision): String = when (decision) {
    is Decision.Targets -> "Choose targets"
    is Decision.Modes -> when {
        decision.max == 1 -> "Choose one"
        decision.min == decision.max -> "Choose ${decision.min}"
        // CR 702.42a: entwine, the number the card says or all of them
        decision.fewerThanAll != null -> "Choose ${if (decision.min == decision.fewerThanAll) "${decision.min}" else "${decision.min}–${decision.fewerThanAll}"} or all ${decision.max}"
        else -> "Choose ${decision.min}–${decision.max}"
    }
    is Decision.Announce -> "Choose ${decision.name}"
    is Decision.ManaPayment -> "Pay ${org.asyncttwiz.automatum.ManaWays.costText(decision)}"
    // STK-285: "Cast it?", "Pay {2}?", a keyword's name
    is Decision.May -> MayTitles.of(decision)
    is Decision.ChooseObjects -> ObjectsShape.of(decision).title
    // I-D52: the engine's own question says what it is about (the loop choice: Continue / Draw)
    is Decision.ChooseOption -> if (decision.options == listOf(arcanum.engine.decision.LoopStop.CONTINUE, arcanum.engine.decision.LoopStop.DRAW)) "Loop"
        // STK-229
        else if (decision.piles != null) "Choose a pile"
        else "Choose one"
    // STK-287 (owner, 2026-12-27), CR 106.1b: colourless is no colour but a type of mana
    is Decision.ChooseColor -> if (decision.colorless) "Choose a type of mana" else "Choose a colour"
    // STK-263: "Choose two colours", "Choose one or more colours"
    is Decision.ChooseColors -> "Choose ${colorsCount(decision)} colours"
    is Decision.ChooseSubtype -> if (decision.among == null) "Choose a creature type" else "Choose a type"
    is Decision.ChooseCardType -> "Choose a card type"
    is Decision.ChooseCardName -> "Name a card"
    is Decision.ChooseNumber -> "Choose a number"
    is Decision.ChoosePlayer -> "Choose a player"
    // STK-295 (owner, 2026-12-31): what a prevention shield prevents, the only division with a question of its own (CR 615.7)
    is Decision.Divide -> "Divide ${decision.amount}" + if (decision.prompt != null) " prevented damage" else ""
    is Decision.OrderTriggers -> "Order triggers"
    is Decision.ChooseReplacement -> "Which applies first"
    is Decision.LegendRule -> "Legend rule"
    is Decision.Manual -> "Skipped"
    is Decision.Random, is Decision.NamedCard -> "Choice"
}

/** STK-263: how many colours [d] asks, in words: "two", "one or more" (up to all it offers), "one to three". */
private fun colorsCount(d: Decision.ChooseColors): String {
    fun word(n: Int) = listOf("no", "one", "two", "three", "four", "five").getOrNull(n) ?: "$n"
    return when {
        d.min == d.max -> word(d.min)
        d.max >= d.among.size -> "${word(d.min)} or more"
        else -> "${word(d.min)} to ${word(d.max)}"
    }
}

/** A short instruction for an open decision (I-D47); null when its own sentence says it all. [arranges]: as [ObjectsShape.of] takes it. */
fun choiceHint(decision: Decision, desktop: Boolean = PointerWords.desktop, arranges: Boolean = false): String? = when (decision) {
    is Decision.Modes -> if (decision.max == 1) "${PointerWords.tap(desktop)} a mode." else "${PointerWords.tap(desktop)} the modes, then OK."
    is Decision.Announce -> "Set the value, then OK."
    is Decision.ManaPayment -> "${PointerWords.tap(desktop)} the sources to pay with, then Pay."
    is Decision.ChooseObjects -> ObjectsShape.of(decision, desktop, arranges).instruction
    // STK-229: each pile has its own Choose button
    is Decision.ChooseOption -> decision.text ?: if (decision.piles != null) null else "${PointerWords.tap(desktop)} one."
    is Decision.ChooseColor, is Decision.ChoosePlayer, is Decision.ChooseCardType -> "${PointerWords.tap(desktop)} one."
    // STK-263: "Tap two different colours, then OK.", "Tap one or more colours, then OK."
    is Decision.ChooseColors -> "${PointerWords.tap(desktop)} ${colorsCount(decision)}${if (decision.min == decision.max) " different" else ""} colours, then OK."
    is Decision.ChooseSubtype -> if (decision.among == null) "Find a type and ${PointerWords.tap(desktop, lower = true)} it." else "${PointerWords.tap(desktop)} one."
    is Decision.ChooseCardName -> "Find the card and ${PointerWords.tap(desktop, lower = true)} its name, then OK."
    is Decision.ChooseNumber -> "Set the number, then OK."
    is Decision.Divide -> decision.prompt ?: "Give each its share; all ${decision.amount} must be divided."
    is Decision.OrderTriggers -> "Drag them by their handles into the order they resolve, the top one first, then OK."
    is Decision.ChooseReplacement -> "Drag them by their handles into the order they apply, the top one first, then OK."
    is Decision.LegendRule -> "${PointerWords.tap(desktop)} the ${decision.name} to keep; the others go to the graveyard."
    is Decision.Manual -> "Automatum can't do this part yet: it is skipped."
    is Decision.Targets, is Decision.May, is Decision.Random, is Decision.NamedCard -> null
}

/**
 * STK-181 (owner gallery review 2026-11-25: every choice shows its ability's whole text for context): a spell's whole printed
 * [text] under a choice's title, its lines kept; null without text. A spell's choices (a pile to choose, an X, a "you may",
 * a search) show it all, never only the sentence they ask about.
 */
fun spellText(text: String?): String? =
    text?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }?.joinToString("\n")?.takeIf { it.isNotEmpty() }

/**
 * STK-181: the whole text of the ability of a permanent's or card's printed [text] an open [decision] of it asks about when
 * no Stack item is its source (an "As this enters, choose a colour", a cost to attack): its abilities (one per line) naming
 * what is chosen ("target", the X announced, a colour, a number, a player, …), else the whole text; null without text.
 */
fun askedAbilities(text: String?, decision: Decision): String? {
    val lines = text?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() } ?: return null
    val words: List<String> = when (decision) {
        is Decision.Targets -> listOf("target")
        is Decision.Announce -> listOf(decision.name)
        is Decision.Divide -> listOf("divide", "distribute")
        is Decision.ChooseNumber -> listOf("number")
        // STK-287: a choice that offers colourless is of a type of mana ("one mana of any type that land produced")
        is Decision.ChooseColor -> if (decision.colorless) listOf("type") else listOf("color", "colour")
        is Decision.ChooseColors -> listOf("color", "colour")
        is Decision.ChooseSubtype -> listOf("type")
        is Decision.ChooseCardType -> listOf("card type")
        is Decision.ChooseCardName -> listOf("name")
        is Decision.ChoosePlayer -> listOf("player", "opponent")
        is Decision.ManaPayment -> listOf("pay")
        is Decision.May -> listOf("may")
        is Decision.ChooseObjects -> if (ObjectsShape.of(decision).search) listOf("search") else listOf("choose")
        else -> listOf("choose")
    }
    val asked = lines.filter { line -> words.any { Regex("""\b${Regex.escape(it)}""", RegexOption.IGNORE_CASE).containsMatchIn(line) } }
    return asked.ifEmpty { lines }.joinToString("\n")
}

/** A cost in a few words with its mana and tap symbols ("{2}", "{T}", "Forage", "2 life"), for a question that asks to
 * pay it (STK-030); [CardText] draws the symbols. */
fun costText(cost: arcanum.api.Cost): String = cost.parts.joinToString(", ") { part ->
    when (part) {
        arcanum.api.CostPart.TapSelf -> "{T}"
        arcanum.api.CostPart.UntapSelf -> "{Q}"
        else -> org.asyncttwiz.automatum.CombatFlow.costLabel(arcanum.api.Cost(listOf(part)))
    }
}

/** The icon of a choice area by its label. */
fun areaIcon(label: String): ImageVector = when (label) {
    "Top" -> Icons.Outlined.VerticalAlignTop
    "Bottom" -> Icons.Outlined.VerticalAlignBottom
    "Graveyard", "Discard" -> Icons.Outlined.Inventory2
    "Hand", "Keep" -> HandCardsIcon
    "Face-down pile" -> Icons.Outlined.Flip
    else -> Icons.Outlined.Layers
}

/**
 * HIS-062, CR 402.3 (push review 2026-12-24): whether a question may draw [id], which only comes with it (an object of a trigger's event),
 * as a card of its own: one the viewer may see, or one lying covered where everyone sees it lie (a face-down creature: a card back). A card
 * of a hand or a library they may not see is left out: even its back would tell what the trigger is about.
 */
fun drawnBeside(flow: FlowQuestions, id: ObjectId): Boolean {
    if (flow.shown(id)) return true
    val state = flow.engine ?: return false
    val zone = state.obj(id)?.zone ?: arcanum.engine.Inspect.lastKnown(state, id)?.zone
    return zone != null && zone !in HIDDEN_ZONES
}
private val HIDDEN_ZONES = setOf(arcanum.api.Zone.Hand, arcanum.api.Zone.Library, arcanum.api.Zone.Outside)

/** The card of engine object [id] in a choice, as the viewer may see it: drawn and inspected as the table's card of [face] (its own, or
 * for a card of a merged creature the one that carries its picture there, [mergedFaces]). */
fun choiceCardOf(flow: FlowQuestions, play: TableBoard, viewer: String, id: ObjectId, tapped: Boolean = false, face: ObjectId = id): ChoiceCardData =
    choiceCard(play, viewer, id.toString(), flow.atwCard(face), flow.shown(id), objectName(flow, play, id), tapped)

/**
 * SYS-074, STK-054 (CR 731.3a; push review 2026-12-24): of [options], the cards of one merged creature whose pictures are swapped on the
 * table, each with the other one: the creature's own card and its topmost other one, so that the card in front shows the creature
 * ([org.asyncttwiz.automatum.EngineProjection]). Offered side by side, as their owner orders them into a library, each is drawn as itself;
 * a merged creature offered as one shows as it does on the table.
 */
fun mergedFaces(state: arcanum.engine.state.GameState?, options: List<ObjectId>): Map<ObjectId, ObjectId> = buildMap {
    for (id in options) {
        val top = state?.obj(id)?.statuses?.status<arcanum.engine.state.ObjectStatus.Merged>()?.above?.firstOrNull()?.id ?: continue
        if (top in options) { put(id, top); put(top, id) }
    }
}

/**
 * Choosing cards ([Decision.ChooseObjects], I-D48): the cards drawn like battlefield cards. A choice between two places is
 * the two-area screen ([TwoAreaChoice]); its OK also answers the orders the engine asks next of the same cards
 * ([FlowQuestions.answerWith]). Putting cards in order is one area; picking taps cards to choose them.
 */
@Composable
fun ObjectsSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, decision: Decision.ChooseObjects, names: Map<String, String>) {
    // STK-296: a pile of several, all made on one screen
    flow.engine?.pending?.takeIf { it.decision.id == decision.id }?.separating?.let { return PilesSection(cast, flow, play, decision, it, names) }
    val desktop = desktopLayout()
    val arranges = flow.engine?.arrangesGraveyards == true
    val shape = remember(decision, desktop, arranges) { ObjectsShape.of(decision, desktop, arranges) }
    if (shape.rows) { OrderCardsSection(cast, flow, play, decision, shape); return }
    val viewer = LocalChoiceFrame.current.viewer
    val faces = remember(decision.id) { mergedFaces(flow.engine, decision.options) }
    val cards = decision.options.associate { it.toString() to choiceCardOf(flow, play, viewer, it, face = faces[it] ?: it) }
    val ids = decision.options.associateBy { it.toString() }
    val inspector = remember(decision.id) { ChoiceInspector() }
    // STK-224: a choice from among cards revealed, looked at or exiled shows the group's cards it can't choose beside it
    val among = remember(decision.id) { amongOthers(flow, decision) }
    LaunchedEffect(decision.id) { noteOffered(flow, decision, cards) }
    Section(shape.title, shape.instruction) {
        when (shape.shape) {
            ObjectsShape.Shape.Places, ObjectsShape.Shape.Order -> {
                // STK-176: saved, so hiding the panel with the eye keeps where the cards were put; STK-055: asked again on a new board, those it
                // still offers stay there (a cost's discard)
                val asked = cast.asked(decision)
                val keys = decision.options.map { it.toString() }
                val kept = androidx.compose.runtime.saveable.rememberSaveable(asked.value, saver = TwoAreas.Saver, key = "areas/${asked.value}") { TwoAreas(keys) }
                val state = remember(kept, keys) { kept.also { it.fit(keys) } }
                KeptInput("cards placed of ${decision.id.value}", "${state.first} | ${state.second}")
                val places = shape.shape == ObjectsShape.Shape.Places
                TwoAreaChoice(state, cards, ChoiceArea(shape.first, areaIcon(shape.first), ordered = !places || shape.orderFirst),
                    shape.second?.takeIf { places }?.let { ChoiceArea(it, areaIcon(it), ordered = shape.orderSecond) }, inspector,
                    // STK-231: exactly one card asked for ("discard a card"): a tap on another takes it instead
                    one = !shape.chosenFirst && decision.min == 1 && decision.max == 1)
                if (among.isNotEmpty()) OtherCards(among.map { choiceCardOf(flow, play, viewer, it) }.sortedBy { it.name }, inspector)
                val chosen = (if (!places || shape.chosenFirst) state.first else state.second).let { objectsOf(ids, it) }
                val fits = chosen.size >= decision.min && decision.max.let { it == null || chosen.size <= it }
                OkRow(decision, fits) {
                    val then = listOfNotNull(state.first.takeIf { places && shape.orderFirst && it.size > 1 },
                        state.second.takeIf { places && shape.orderSecond && it.size > 1 })
                        .map { area -> Answer.Objects(area.let { objectsOf(ids, it) }) }
                    AppLog.info("decision", "${shape.title} ${decision.id.value}: orders sent with it ${then.map { it.chosen }}" +
                        if (arranges) " (graveyards are ordered in this game)" else "")
                    cast.answerWith(Answer.Objects(chosen), then)
                }
            }
            ObjectsShape.Shape.Pick -> {
                // Saved, so the picks survive hiding the panel with the eye and showing it again (STK-044, STK-056)
                val asked = cast.asked(decision)
                var picks by androidx.compose.runtime.saveable.rememberSaveable(asked.value, key = "picks/${asked.value}") { mutableStateOf(listOf<String>()) }
                // STK-055: a card a new board no longer offers is no longer picked
                fun chosenNow() = picks.filter { it in ids }
                val chosen = chosenNow()
                KeptInput("cards picked of ${decision.id.value}", chosen)
                // Castability §3: in a cast or activation only what can be paid with the picks so far is offered
                var selection by remember(decision.id) { mutableStateOf<arcanum.engine.Selection?>(null) }
                androidx.compose.runtime.LaunchedEffect(decision.id, chosen) { cast.selectionOf(chosen.let { objectsOf(ids, it) }) { selection = it } }
                // What a report needs of a pick gone missing: the panel left the table with it
                androidx.compose.runtime.DisposableEffect(decision.id) {
                    onDispose { if (picks.isNotEmpty()) AppLog.info("decision", "Choice ${decision.id.value}'s panel left the table with $picks picked") }
                }
                // STK-231 (owner playtest 2026-11-29, Postmortem Professor's "Exile an instant or sorcery card from your graveyard"):
                // what the choice offered before any pick stays shown beside the picks, unpicked, so a pick is seen among the others
                // and can be changed; picks only ever add what can be paid with them (castability §3)
                var unpicked by remember(decision.id) { mutableStateOf<List<ObjectId>?>(null) }
                androidx.compose.runtime.LaunchedEffect(decision.id) {
                    cast.selectionOf(emptyList()) { s -> unpicked = s?.candidates?.mapNotNull { (it as? arcanum.engine.state.TargetRef.Object)?.id } }
                }
                val offered = (selection?.candidates?.mapNotNull { (it as? arcanum.engine.state.TargetRef.Object)?.id } ?: decision.options) +
                    (unpicked ?: decision.options) + objectsOf(ids, chosen)
                val shownCards = decision.options.filter { it in offered }
                androidx.compose.runtime.LaunchedEffect(decision.id, shownCards.size) {
                    AppLog.info("decision", "Choice ${decision.id.value} shows ${shownCards.size} of ${decision.options.size} cards, $chosen picked")
                }
                val engine = flow.engine
                val others = remember(decision.id, engine) {
                    ((if (shape.search) engine?.let { searchedOthers(it, decision) }.orEmpty() else emptyList()) + among).distinct()
                }
                val otherCards = others.map { it to choiceCardOf(flow, play, viewer, it) }.sortedBy { it.second.name }
                // STK-286: cards of several zones under a heading per zone, those that can't be chosen dimmed after the others there
                val parts = zoneParts(shownCards, otherCards.map { it.first }) { id -> engine?.obj(id)?.let { ZonePlace.of(it.zone, it.owner.value) } }
                androidx.compose.runtime.LaunchedEffect(decision.id, parts) {
                    AppLog.info("decision", "Choice ${decision.id.value} by zone: ${zonePartsLog(parts) { cards[it.toString()]?.name ?: "$it" }}")
                }
                fun toggle(key: String) {
                    val before = chosenNow()
                    picks = when {
                        key in before -> before - key
                        decision.max == 1 -> listOf(key)
                        else -> before + key
                    }
                    // Report DH3QX6: each tap on a card of a choice
                    AppLog.info("decision", "Card tapped in ${decision.id.value}: ${cards[key]?.name} ($key); chosen now $picks of ${decision.min}..${decision.max}")
                }
                if (parts != null) {
                    val dimmed = otherCards.toMap()
                    ZonePartRows(parts, viewer) { id, other ->
                        if (other) dimmed[id]?.let { OtherCard(it, inspector) } else cards[id.toString()]?.let { PickCard(it, chosen, inspector, ::toggle) }
                    }
                } else {
                    CardPicks(shownCards.mapNotNull { cards[it.toString()] }, chosen, inspector, ::toggle)
                    if (otherCards.isNotEmpty()) OtherCards(otherCards.map { it.second }, inspector)
                }
                OkRow(decision, chosen.size >= decision.min && decision.max.let { it == null || chosen.size <= it } && selection?.done != false) {
                    cast.answer(Answer.Objects(objectsOf(ids, chosenNow())))
                }
            }
        }
    }
    ChoiceInspection(inspector, play, viewer)
}

/** STK-299: logs the cards [decision] offers from outside the game, and reports any card it offers that the table has no card for, which would
 * show by its name only, without art or a hold's Inspect. */
private fun noteOffered(flow: FlowQuestions, decision: Decision.ChooseObjects, cards: Map<String, ChoiceCardData>) {
    val offered = decision.options.filterIsInstance<ObjectId.Card>().mapNotNull { id -> flow.engine?.obj(id)?.let { it to (cards[id.toString()] ?: return@mapNotNull null) } }
    val outside = offered.filter { (obj) -> obj.zone == arcanum.api.Zone.Outside }
    if (outside.isNotEmpty()) AppLog.info("decision", "Choice ${decision.id.value} offers from outside the game: " +
        outside.joinToString { (obj, card) -> "${card.name} ${obj.id} (${if (card.art == null) "no picture" else "picture"}${if (card.cardId == null) ", no card on the table" else ""})" })
    val nameless = offered.filter { (_, card) -> card.cardId == null }
    if (nameless.isNotEmpty()) Faults.report("ChoiceScreens", "choice card not on the table", mapOf("decision" to decision.id.value,
        "cards" to nameless.joinToString { (obj, card) -> "${card.name} ${obj.id} in ${obj.zone}" }))
}

/** STK-229: a pile choice's two areas: its answer ("first", "second"), its label, its cards and whether they lie face down. */
data class PileArea(val option: String, val label: String, val cards: List<ObjectId>, val faceDown: Boolean)

/** STK-229: [piles]' areas, as the separating screen names them (STK-043): "Face-up pile" and "Face-down pile" when one lies
 * face down, else "Pile 1" and "Pile 2". */
fun pileAreas(piles: Decision.Piles): List<PileArea> = if (piles.secondFaceDown)
    listOf(PileArea("first", "Face-up pile", piles.first, false), PileArea("second", "Face-down pile", piles.second, true))
    else listOf(PileArea("first", "Pile 1", piles.first, false), PileArea("second", "Pile 2", piles.second, false))

/**
 * STK-229 (owner 2026-11-25): choosing one of two separated piles ([Decision.ChooseOption.piles]): two areas as on the
 * separating screen (STK-043), each with its Choose button: a face-up pile's cards drawn as cards (holding one inspects it), a
 * face-down pile's as card backs, so only how many it holds shows. What was shown is logged.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PileChoiceSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, decision: Decision.ChooseOption, piles: Decision.Piles) {
    val viewer = LocalChoiceFrame.current.viewer
    val inspector = remember(decision.id) { ChoiceInspector() }
    val locate = LocalBoardLocate.current
    val areas = remember(decision.id) { pileAreas(piles) }
    fun cardsOf(area: PileArea) = area.cards.map { id ->
        // A face-down pile's cards stay hidden, whoever looks (only the one who separated them has seen them)
        if (area.faceDown) choiceCard(play, viewer, id.toString(), flow.atwCard(id), shown = false, "Hidden card")
        else choiceCardOf(flow, play, viewer, id)
    }
    LaunchedEffect(decision.id) {
        AppLog.info("decision", "Pile choice ${decision.id.value} shown: " + areas.joinToString(" | ") { area ->
            val cards = cardsOf(area)
            "${area.label} (${area.option}) ${cards.size} cards " + if (area.faceDown) "face down ${area.cards.map { flow.atwCard(it) ?: it }}"
                else cards.joinToString(prefix = "[", postfix = "]") { (if (it.shown) it.name else "hidden") + " ${it.cardId ?: it.key}" }
        })
    }
    Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
        NumberedOptions(areas.map { area -> { cast.answer(Answer.Option(area.option)) } })
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (area in areas) {
                val cards = cardsOf(area)
                Column(Modifier.fillMaxWidth().border(1.dp, AutomatumViolet.copy(alpha = .35f), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                    .padding(6.dp).semantics { contentDescription = "${area.label} area" }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(areaIcon(area.label), null, Modifier.size(16.dp), tint = AutomatumViolet)
                        Text("${area.label} · ${cards.size}", Modifier.weight(1f).padding(start = 4.dp), fontSize = 12.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = AutomatumViolet)
                        ChoiceButton("Choose", Icons.Outlined.Check, Modifier.testTag("pile-choose-${area.option}")) {
                            AppLog.info("decision", "Pile choice ${decision.id.value}: ${area.label} (${area.option}) chosen")
                            cast.answer(Answer.Option(area.option))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // STK-262: a permanent of a pile (piles of permanents) flashes on the battlefield at a tap
                        for (card in cards) ChoiceCardFace(card, Modifier.choiceCardGestures(card.key,
                            tap = { if (!area.faceDown) locate.flashOnBattlefield(card.cardId, "a card of the pile ${area.label}") },
                            hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved))
                        if (cards.isEmpty()) Text("No cards", fontSize = 11.sp, color = Color(0xff4b5a5f))
                    }
                }
            }
        }
    }
    ChoiceInspection(inspector, play, viewer)
}

/** STK-056: the cards of the zones a search looks through (the options' zones) that it can't find: the rest of [decision]'s
 * searched library (and any other searched zone). */
fun searchedOthers(state: arcanum.engine.state.GameState, decision: Decision.ChooseObjects): List<ObjectId> {
    val zones = decision.options.mapNotNull { id -> state.obj(id)?.let { it.zone to it.owner } }.distinct()
    return zones.flatMap { (zone, owner) -> state.zone(zone, owner) }.distinct() - decision.options.toSet()
}

/**
 * STK-224 (owner 2026-11-21): the cards of the group a choice is made from ("from among them": cards revealed, looked at or
 * exiled just before) that it can't choose ([Decision.ChooseObjects.others]), as far as the viewer may see them: shown under
 * "Other cards" as a search's are (STK-190), so the choice's panel shows the whole group and no reveal panel of the chooser's
 * comes before it (HIS-155). Logged once per choice, with any left out as hidden.
 */
fun amongOthers(flow: FlowQuestions, decision: Decision.ChooseObjects): List<ObjectId> {
    if (decision.others.isEmpty()) return emptyList()
    val (shown, hidden) = decision.others.partition(flow::shown)
    AppLog.info("decision", "Choice ${decision.id.value} from among a group: ${decision.options.size} to choose, beside them " +
        shown.joinToString(prefix = "[", postfix = "]") { "${flow.atwCard(it) ?: it}" } +
        if (hidden.isEmpty()) "" else ", left out as hidden from this viewer ${hidden.map { flow.atwCard(it) ?: it }}")
    return shown
}

/** STK-056: a search's "Other cards": the searched zone's cards it can't find, drawn as cards, dimmed and not selectable
 * (a tap only flashes one that is on the battlefield, STK-262); holding one inspects it. The same for a choice from among a group's cards
 * (STK-224). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OtherCards(cards: List<ChoiceCardData>, inspector: ChoiceInspector) {
    WishPanelCards(cards.size, choiceCardSize().first, 6.dp)
    Text("Other cards", Modifier.semantics { heading() }, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        color = Color(0xff4b5a5f))
    FlowRow(Modifier.semantics { contentDescription = "Other cards, ${cards.size}" }, horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (card in cards) OtherCard(card, inspector)
    }
}

/** A card a choice shows but can't choose (STK-190, STK-224): dimmed. */
@Composable
private fun OtherCard(card: ChoiceCardData, inspector: ChoiceInspector) {
    val locate = LocalBoardLocate.current
    ChoiceCardFace(card, Modifier.alpha(.55f).choiceCardGestures(card.key,
        tap = { locate.flashOnBattlefield(card.cardId, "one of the other cards") },
        hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved))
}

/** A card to pick of [CardPicks], numbered in the order picked when several are [chosen]. */
@Composable
private fun PickCard(card: ChoiceCardData, chosen: List<String>, inspector: ChoiceInspector, toggle: (String) -> Unit) {
    val locate = LocalBoardLocate.current
    ChoiceCardFace(card, Modifier.choiceCardGestures(card.key,
        tap = { toggle(card.key); locate.flashOnBattlefield(card.cardId, "a card to pick") },
        hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), selected = card.key in chosen,
        badge = chosen.indexOf(card.key).takeIf { it >= 0 && chosen.size > 1 }?.let { "${it + 1}" })
}

/** The legend rule (CR 704.5j) as cards: tap the one to keep, then Keep. */
@Composable
fun LegendRuleSection(cast: FlowQuestions, flow: FlowQuestions, play: TableBoard, decision: Decision.LegendRule) {
    val viewer = LocalChoiceFrame.current.viewer
    val inspector = remember(decision.id) { ChoiceInspector() }
    // STK-176: saved, so hiding the panel with the eye keeps it
    var kept by androidx.compose.runtime.saveable.rememberSaveable(decision.id.toString(), key = "legend/${decision.id.value}") { mutableStateOf<String?>(null) }
    KeptInput("legend kept of ${decision.id.value}", kept)
    val ids = decision.among.associateBy { it.toString() }
    Section(choiceWhat(decision), choiceHint(decision, desktopLayout())) {
        CardPicks(decision.among.map { choiceCardOf(flow, play, viewer, it) }, listOfNotNull(kept), inspector) { kept = it }
        // TRN-063 (owner playtest 2026-11-09): Keep is the main button
        OkRow(decision, kept != null, label = "Keep") { kept?.let { ids[it] }?.let { cast.answer(Answer.Keep(it)) } }
    }
    ChoiceInspection(inspector, play, viewer)
}

/** Cards to pick from (I-D48): a tap chooses or unchooses one ([toggle]), the chosen ones ringed, and flashes a card on the battlefield
 * there (STK-262: the legend rule's); holding inspects. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardPicks(cards: List<ChoiceCardData>, chosen: List<String>, inspector: ChoiceInspector, toggle: (String) -> Unit) {
    // WEB-082 (prod report YFJWGG): on the desktop table the overlay widens for all of them in a row
    WishPanelCards(cards.size, choiceCardSize().first, 6.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (card in cards) PickCard(card, chosen, inspector, toggle)
    }
}

/** A row of a choice about a card (a trigger, a replacement effect, a share of a division): its card, small, then
 * [content]; holding the card inspects it, a tap flashes it on the battlefield while it is there (STK-262). */
@Composable
fun CardRow(card: ChoiceCardData?, inspector: ChoiceInspector, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val locate = LocalBoardLocate.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (card != null) ChoiceCardFace(card, Modifier.choiceCardGestures(card.key, tap = { locate.flashOnBattlefield(card.cardId, "a choice's row") },
            hold = { inspector.hold(card, it) }, keyHold = { inspector.keyHold(card, it) }, moved = inspector::moved), small = true)
        content()
    }
}

/** A colour's swatch for "Choose a colour". */
fun colorSwatch(symbol: Char): Color = when (symbol) {
    'W' -> Color(0xfff3edd2); 'U' -> Color(0xff2f6fb3); 'B' -> Color(0xff3a3335); 'R' -> Color(0xffc7412f)
    'G' -> Color(0xff2f7d4a); else -> Color(0xffa8a39a)
}

/** The hint under a section's title, when the panel's own title doesn't carry it ([ChoiceFrame.headed]). */
@Composable
fun ChoiceHintText(text: String) {
    CardText(text, Modifier.semantics { contentDescription = text }, color = Color(0xff4b5a5f),
        style = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 14.sp))
}

/** [keys]' objects among [ids] (a choice's cards by key); a key that isn't one is left out and reported. */
private fun objectsOf(ids: Map<String, ObjectId>, keys: List<String>): List<ObjectId> = keys.mapNotNull { key ->
    ids[key] ?: null.also { Faults.report("ChoiceScreens", "chosen card not among the options", mapOf("key" to key, "options" to ids.keys.joinToString())) }
}
