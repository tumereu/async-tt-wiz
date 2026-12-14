package org.asyncttwiz.android

import androidx.compose.ui.graphics.Color
import org.asyncttwiz.appui.Synchronized
import org.asyncttwiz.automatum.ControllerWords
import org.asyncttwiz.automatum.PlayerNames
import org.asyncttwiz.automatum.TargetedText
import org.asyncttwiz.protocol.CombatStackRules
import org.asyncttwiz.protocol.MtgRef
import org.asyncttwiz.protocol.MtgStackItem

/**
 * A piece of a Stack entry's text as shown (owner 2026-11-07): [text], and for a target's name the account id of the
 * target's controller ([controller]; a player is their own controller), which colours it.
 */
data class StackTextPiece(val text: String, val controller: String? = null)

/** The pieces' words, as one plain string (semantics, tests). */
fun List<StackTextPiece>.plain(): String = joinToString("") { it.text }

/** The pieces for [CardText], each target name in its controller's colour as [viewer] sees it: theirs green, the other
 * player's red (OwnTableColor, OpponentTableColor). */
fun List<StackTextPiece>.tinted(viewer: String): List<Pair<String, Color?>> =
    map { it.text to it.controller?.let { c -> if (c == viewer) OwnTableColor else OpponentTableColor } }

/** [tinted] on the dark wait band (STK-057): the same green and red, lightened to read on it. */
fun List<StackTextPiece>.tintedOnDark(viewer: String): List<Pair<String, Color?>> =
    map { it.text to it.controller?.let { c -> if (c == viewer) Color(0xff8ae6cf) else Color(0xffffa8b0) } }

/**
 * STK-057, STK-018, STK-050 (owner 2026-11-07: "Lightning Bolt deals 3 damage to Llanowar Elves"): a Stack entry's text
 * with its chosen targets named where the text names them, each coloured by its controller.
 */
object StackTargetText {
    /**
     * [text] of [item] as pieces for [viewer]: each target phrase as the names of the targets chosen for it ("Ember Cub",
     * "Ember Cub and Ash Pup"), as far as [viewer] may see them ([StackAbilities.targetName]: [hidden] for a card they can't
     * see, HIS-062); a phrase whose targets are all players keeps its words with their names in brackets ([players]).
     */
    fun pieces(play: TableBoard, item: MtgStackItem, text: TargetedText, viewer: String, names: Map<String, String>,
        you: String = "you", hidden: String = "a card"): List<StackTextPiece> {
        var named = false
        return text.parts.flatMap { part ->
        when (part) {
            // STK-220: the other player's own "you" and "your" with their name in brackets after the first of them
            is TargetedText.Part.Plain -> (if (named) listOf(StackTextPiece(part.text)) else controllerWords(item, part.text, viewer, names))
                .also { named = named || ControllerWords.names(part.text) }
            is TargetedText.Part.Targets -> {
                val refs = part.keys.flatMap { item.targets[it].orEmpty() }.distinct()
                players(part.phrase, refs, names) ?: named(play, refs, viewer, names, you, hidden)
            }
        }
        }
    }

    /**
     * STK-131, STK-143 (owner 2026-12-01: a card's player words stay as printed): [phrase] ("target player", "any target") with
     * the players chosen for it named in brackets after it, each in their own colour, the same for every viewer: "Target player
     * (Bob)", "any target (Alice)"; null when [refs] aren't all players or the phrase isn't known (named in its place then).
     */
    fun players(phrase: String, refs: List<MtgRef>, names: Map<String, String>): List<StackTextPiece>? {
        if (phrase.isBlank() || refs.isEmpty() || refs.any { it !is MtgRef.Player }) return null
        return listOf(StackTextPiece("$phrase (")) + refs.flatMapIndexed { index, ref ->
            val id = (ref as MtgRef.Player).accountId
            listOfNotNull(StackTextPiece(", ").takeIf { index > 0 }, StackTextPiece(playerName(names, id), id))
        } + StackTextPiece(")")
    }

    /** [id]'s name, or [standIn] (reported as a stand-in). */
    private fun playerName(names: Map<String, String>, id: String, standIn: String = "a player") = PlayerNames.of(names, id, standIn, "StackTargetText")

    /**
     * STK-220 (owner 2026-12-01): [text] of [item] as [viewer] reads it: the other player's own "you", "your" and "yours" as
     * printed with their name in brackets after the first of them ([ControllerWords]), the name coloured as a named player is;
     * [viewer]'s own entries as printed. Each new rewrite is logged (problem-report logging rule).
     */
    fun controllerWords(item: MtgStackItem, text: String, viewer: String, names: Map<String, String>): List<StackTextPiece> {
        if (item.controller == viewer || !ControllerWords.names(text)) return listOf(StackTextPiece(text))
        val name = playerName(names, item.controller, "the other player")
        val pieces = ControllerWords.parts(text, name).map { part ->
            when (part) {
                is ControllerWords.Part.Plain -> StackTextPiece(part.text)
                is ControllerWords.Part.Name -> StackTextPiece(part.text, item.controller)
            }
        }
        logged(item, text, pieces.plain())
        return pieces
    }

    /** The rewrites logged lately, so a line built again for every board says it once. */
    private val recent = ArrayDeque<String>()

    @Synchronized private fun logged(item: MtgStackItem, text: String, shown: String) {
        val key = "$text|$shown"
        if (key in recent) return
        recent.addLast(key)
        if (recent.size > 64) recent.removeFirst()
        AppLog.debug("stack-text", "Controller's words of ${item.kind} ${item.id} by ${item.controller.take(8)}: \"$text\" -> \"$shown\"")
    }

    /** The targets of [item] [text] doesn't name, in the order they were chosen. */
    fun unplaced(item: MtgStackItem, text: TargetedText): List<MtgRef> {
        val placed = text.parts.filterIsInstance<TargetedText.Part.Targets>().flatMap { it.keys }.toSet()
        return item.targets.filterKeys { it !in placed }.values.flatten().distinct()
    }

    /** [refs] named and coloured, joined as a sentence lists them: "A", "A and B", "A, B, and C". */
    fun named(play: TableBoard, refs: List<MtgRef>, viewer: String, names: Map<String, String>, you: String = "you",
        hidden: String = "a card"): List<StackTextPiece> = refs.flatMapIndexed { index, ref ->
        val separator = when {
            index == 0 -> null
            refs.size == 2 -> " and "
            index == refs.size - 1 -> ", and "
            else -> ", "
        }
        listOfNotNull(separator?.let { StackTextPiece(it) },
            StackTextPiece(StackAbilities.targetName(play, ref, viewer, names, you = you, hidden = hidden), controller(play, ref)))
    }

    /**
     * STK-047 (owner 2026-11-11, which pick is which): [text] as a target bar's pieces for [viewer]: the phrase picked now as
     * printed, marked; a phrase already chosen as the names chosen for it in their controllers' colours ("Ash Pup and Ember
     * Cub"; [PickText.Part.Chosen.none] when nothing was: "no creature"); names for a choice with no phrase in brackets after
     * the words before them. [ref] gives a pick's table reference.
     */
    fun pickPieces(play: TableBoard, text: org.asyncttwiz.automatum.PickText, ref: (arcanum.engine.state.TargetRef) -> MtgRef,
        viewer: String, names: Map<String, String>, you: String = "you", hidden: String = "a card"): List<PickPiece> {
        return text.parts.flatMap { part ->
            when (part) {
                is org.asyncttwiz.automatum.PickText.Part.Plain -> listOf(PickPiece(part.text))
                is org.asyncttwiz.automatum.PickText.Part.Now -> listOf(PickPiece(part.text, now = true))
                is org.asyncttwiz.automatum.PickText.Part.Chosen -> if (part.chosen.isEmpty()) listOf(PickPiece(part.none)) else {
                    val refs = part.chosen.map(ref).distinct()
                    // A phrase of players keeps its words, their names in brackets ("Target player (Bob)")
                    (players(part.phrase, refs, names) ?: named(play, refs, viewer, names, you, hidden)).map { PickPiece(it.text, it.controller) }
                }
                is org.asyncttwiz.automatum.PickText.Part.After ->
                    listOf(PickPiece(" (")) + named(play, part.chosen.map(ref).distinct(), viewer, names, you, hidden)
                        .map { PickPiece(it.text, it.controller) } + PickPiece(")")
            }
        }
    }

    /** Who controls [ref]: a player themselves, a card the player whose zone holds it (its owner without one), a Stack entry
     * its controller. */
    fun controller(play: TableBoard, ref: MtgRef): String? = when (ref) {
        is MtgRef.Player -> ref.accountId
        is MtgRef.Card -> play.board.cards.firstOrNull { it.id == ref.cardId }?.let { card ->
            play.board.containers.firstOrNull { it.id == card.containerId }?.accountId ?: card.owner
        }
        is MtgRef.StackItem -> play.board.stackEffects.firstOrNull { it.id == ref.id || it.item?.id == ref }?.controller
            ?: CombatStackRules.controller(play.board, ref.id)
    }
}
