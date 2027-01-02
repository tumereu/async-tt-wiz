package org.asyncttwiz.android

import org.asyncttwiz.automatum.ComputedCard
import org.asyncttwiz.protocol.Automatum
import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.PlayCard
import org.asyncttwiz.protocol.SubmittedDefinition
import org.asyncttwiz.protocol.game.EngineView

/**
 * What the table draws of a game: the render model the engine thread makes of a game on
 * engine state from its [org.asyncttwiz.protocol.game.GameModel] and table state ([EngineGame], with
 * [org.asyncttwiz.automatum.EngineProjection]), immutable plain data:
 *
 * - [board]: the cards, piles, players, turn, combat lanes, Stack entries and records as the viewer sees them, and
 *   [definitions], the card data of every card on it;
 * - [nodeId]: the event of the line the board is at (the shown point);
 * - [engine]: the engine state it shows (full information, never changed) and the table state, which the cast, choice
 *   and combat controllers read directly;
 * - [values]: what the engine thread worked out with it (the computed card values, the viewer's plays, the shared
 *   flow and combat, [EngineBoardValues]).
 */
data class TableBoard(
    val gameId: String,
    val playId: String,
    val nodeId: String,
    val board: BoardState,
    val definitions: List<SubmittedDefinition>,
    val engine: EngineView? = null,
    val values: EngineBoardValues? = null,
    /** HIS-113: a step of a board's motion ([EngineGame.Transition.steps]) right after a combat damage step's damage was
     * dealt (damage marked, life changed), before what follows it (the creatures it destroys still on the battlefield). */
    val damageDealt: Boolean = false,
    /** The values of the tokens gone from the board that [withGone] put on it for a panel, by ATW card id ([values] has those of the cards really there). */
    val gone: Map<String, ComputedCard> = emptyMap(),
) {
    /** A choice of the game is open (a shared flow waits for an answer, D32): on engine state its pending decision. */
    val flowOpen: Boolean get() = engine?.let { it.state.pending != null } ?: Automatum.flowOpen(board)

    /** Whether the player whose table this is, drawn from [viewer]'s side, makes the declaration [choices] awaits: their own, or that of the player whose
     * side they see it from, whose turn or blocks they decide (TRN-172, CMB-108). */
    fun declares(choices: org.asyncttwiz.automatum.CombatChoices, viewer: String?): Boolean =
        choices.declaring != null && choices.declaring == (engine?.actor?.value ?: viewer)
}

/**
 * A token that has left the board, as the table last drew it: its [card], its card data, picture included ([definition]), and the [values] its frame showed. Off the battlefield a token
 * ceases to exist (CR 704.5d), while a macro's steps still name it ([EngineGame.Shown.macroTokens]).
 */
data class GoneToken(val card: PlayCard, val definition: SubmittedDefinition, val values: ComputedCard? = null)

/** This board with those of [tokens] it hasn't any more on it as well, in no zone, for a panel that shows them as cards a hold inspects. */
fun TableBoard.withGone(tokens: Map<String, GoneToken>): TableBoard {
    if (tokens.isEmpty()) return this
    val here = board.cards.mapTo(HashSet()) { it.id }
    val back = tokens.values.filter { it.card.id !in here }
    if (back.isEmpty()) return this
    val known = definitions.mapTo(HashSet()) { it.digest }
    return copy(board = board.copy(cards = board.cards + back.map { it.card }),
        definitions = definitions + back.map { it.definition }.filter { known.add(it.digest) },
        gone = back.mapNotNull { token -> token.values?.let { token.card.id to it } }.toMap())
}
