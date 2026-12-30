package arcanum.engine.setup

import arcanum.api.CardDefinition
import arcanum.api.DeckCondition
import arcanum.api.Keyword
import arcanum.engine.casting.Snapshot
import arcanum.engine.query.Evaluator
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId

/**
 * Companion conditions (CR 103.2b, 702.139a, b): which companions a starting deck lets its player reveal, asked by the start of a game
 * ([Setup]) and, before any game, by a host whose players choose their companion then ([met]).
 */
object Companions {
    /** The companion ability of [card], or null when it has none. */
    fun ability(card: CardDefinition): Keyword.CompanionAbility? =
        card.faces.flatMap { it.abilities }.filterIsInstance<Keyword.CompanionAbility>().firstOrNull()

    internal fun ability(o: GameObject?): Keyword.CompanionAbility? = o?.definition?.let(::ability)

    /** Whether [deck] (the starting deck: the main deck alone, CR 103.2) meets [companion]'s condition, also when the engine can't tell
     * ([minimumDeckSize], the format's, not given); false when it has no companion ability. */
    fun met(companion: CardDefinition, deck: List<CardDefinition>, minimumDeckSize: Int?): Boolean {
        if (ability(companion) == null) return false
        val player = PlayerId("deck")
        val cards = deck.mapIndexed { i, card -> DeckCard(CardId("deck/$i"), card) }
        val state = Setup.newGame(listOf(Seat(player, cards, listOf(DeckCard(CardId("companion"), companion)))), 20, skipFirstDraw = false)
        return met(state, player, state.player(player).outside, minimumDeckSize).isNotEmpty()
    }

    /** Those of [companions], cards [player] owns outside the game with a companion ability, whose condition the player's library, still
     * their starting deck, meets; a condition the engine can't read or tell is left to the player. */
    internal fun met(state: GameState, player: PlayerId, companions: List<ObjectId>, minimumDeckSize: Int?): List<ObjectId> {
        val snap = Snapshot(state)
        val deck = state.player(player).library
        return companions.filter { id ->
            val companion = ability(state.obj(id)) ?: return@filter false
            val e = snap.evaluator(player, self = id)
            companion.eachCard?.let { filter -> deck.all { e.matches(filter, it) } } != false &&
                companion.deck?.let { meets(it, deck, e, minimumDeckSize) } != false
        }
    }

    /** Whether [deck] meets a companion condition on the starting deck as a whole (CR 702.139a); null when it can't be told (the
     * format's minimum deck size not given). */
    private fun meets(condition: DeckCondition, deck: List<ObjectId>, e: Evaluator, minimumDeckSize: Int?): Boolean? = when (condition) {
        // CR 100.2a, b
        is DeckCondition.MoreThanMinimumSize -> minimumDeckSize?.let { deck.size >= it + condition.extra }
        // cr 55, CR 201.2a: cards with a name in common have the same name, a split card each half's (CR 709.4a)
        is DeckCondition.DifferentNames -> deck.filter { e.matches(condition.cards, it) }.flatMap { e.namesOf(it).distinct() }
            .let { names -> names.distinct().size == names.size }
        // CR 205.2a: one card type that every one of them has (none or one card: met)
        is DeckCondition.ShareACardType -> deck.filter { e.matches(condition.cards, it) }.map { e.characteristics(it)?.types.orEmpty().toSet() }
            .let { types -> types.isEmpty() || types.reduce { a, b -> a intersect b }.isNotEmpty() }
    }
}
