package org.asyncttwiz.protocol.game

import arcanum.engine.setup.Companions
import org.asyncttwiz.protocol.CardDefinition
import org.asyncttwiz.protocol.CompanionChoice
import org.asyncttwiz.protocol.GameSummary
import org.asyncttwiz.protocol.LobbyPreparation
import org.asyncttwiz.protocol.PreparedDeck
import org.asyncttwiz.protocol.SavedDeckSection
import org.asyncttwiz.protocol.SubmittedDefinition

/**
 * The companion a player chooses with their Ready (owner, 2026-12-29): the cards of their deck they choose among, and whether the main deck
 * meets one's condition (CR 103.2b, 702.139a), asked alike by the device's dialog, the server and the engine that starts the game.
 */
object CompanionChoices {
    /** CR 100.2b: limited play's minimum deck size, a pod game's (TRN-170). */
    const val LIMITED_MINIMUM_DECK = 40
    /** CR 100.2a: constructed play's minimum deck size. */
    const val CONSTRUCTED_MINIMUM_DECK = 60

    private val LINE = Regex("^Companion\\b", RegexOption.MULTILINE)

    /** Whether [card] has companion, by its text (no parse). */
    fun isCompanion(card: CardDefinition): Boolean =
        card.faces.any { face -> LINE.containsMatchIn(face.rulesText) || face.parts.any { LINE.containsMatchIn(it.rulesText) } }

    /** The cards with companion in [deck]'s Side and Maybe (outside the game, LOB-141), each once, by name. */
    fun cards(preparation: LobbyPreparation, deck: PreparedDeck?): List<SubmittedDefinition> {
        val outside = deck?.entries.orEmpty().filter { it.section != SavedDeckSection.MAINBOARD && it.quantity > 0 }.mapTo(HashSet()) { it.definition }
        return preparation.definitions.filter { it.digest in outside && isCompanion(it.definition) }.sortedBy { it.definition.shownName }
    }

    /** [companion]'s condition as its card prints it; null when it has none that can be read. */
    fun condition(companion: CardDefinition): String? = GameCards.parse(companion).definition?.let(Companions::ability)?.requirement

    /** Whether [deck]'s Main meets each of [companions]' conditions (each one of [cards]), in order, as far as the engine can tell. */
    fun met(preparation: LobbyPreparation, deck: PreparedDeck, companions: List<CardDefinition>): List<Boolean> {
        val cards = preparation.definitions.associate { it.digest to it.definition }
        val main = deck.entries.filter { it.section == SavedDeckSection.MAINBOARD }.flatMap { entry ->
            val card = cards[entry.definition]?.let { GameCards.parse(it).definition }
            if (card == null) emptyList() else List(entry.quantity) { card }
        }
        val minimum = if (preparation.podRules != null) LIMITED_MINIMUM_DECK else CONSTRUCTED_MINIMUM_DECK
        return companions.map { companion -> GameCards.parse(companion).definition?.let { Companions.met(it, main, minimum) } == true }
    }

    /** What the dialog has selected as it opens, [valid] being the companions whose condition is met (digests): [last] (the choice for the match's
     * last game) while it still can be chosen, else the only valid one; null: nothing, the player picks. */
    fun preselected(valid: List<String>, last: CompanionChoice?): CompanionChoice? =
        last?.takeIf { it.definition == null || it.definition in valid } ?: valid.singleOrNull()?.let(::CompanionChoice)

    /** What [deck]'s player chose for the last game of the match [game] goes on with (a pod's best-of, DRF-342); null in its first game, once it
     * is decided, and outside a match of several games. */
    fun last(game: GameSummary, deck: PreparedDeck): CompanionChoice? =
        deck.companion.takeIf { game.podMatch?.let { it.bestOf > 1 && it.games.isNotEmpty() && !it.score.decided } == true }
}
