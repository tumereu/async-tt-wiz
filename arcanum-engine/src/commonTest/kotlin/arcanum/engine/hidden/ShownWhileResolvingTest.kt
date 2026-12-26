package arcanum.engine.hidden

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * What a spell or ability showed a player in its finished steps stays shown to that player while its later steps ask
 * ([Continuation.Resolving.shown], CR 701.20a, 701.20e): a host may draw the card a question is about for the one who looked at it, and
 * for nobody else.
 */
class ShownWhileResolvingTest {
    private val gaze = Cards.invent("Shown01 Searching Gaze", "{0}", "Sorcery",
        "Look at target player's hand. You may choose a nonland card from it. That player discards that card.")
    private val glance = Cards.invent("Shown01 Hopeful Glance", "{0}", "Sorcery",
        "Look at the top card of your library. If it's a creature card, you may reveal it and put it into your hand.")
    private val unveiling = Cards.invent("Shown01 Costly Unveiling", "{0}", "Sorcery",
        "Reveal the top card of your library and put that card into your hand. You may discard a card. If you do, draw a card.")

    /** The hidden cards what is resolving has shown [player] so far. */
    private fun Scenario.shownTo(player: ScenarioPlayer): Set<ObjectId> =
        generateSequence(state.pending?.continuation) { it.then }.filterIsInstance<Continuation.Resolving>()
            .flatMap { it.shown }.filter { it.to == null || it.to == player.id }.flatMap { it.ids }.toSet()

    // CR 701.20e, 701.20a: a hand looked at stays shown to the one who looks while the choice from it is made; to nobody else
    @Test
    fun aHandLookedAtStaysShownToItsLookerAlone() = scenario(players = 3) {
        alice.hand(gaze)
        bob.hand("Elvish Seer", "Forest")
        alice.casts(gaze, target = "bob")
        allPass()
        assertIs<Decision.ChooseObjects>(pending)
        assertEquals(state.player(bob.id).hand.toSet(), shownTo(alice))
        assertEquals(emptySet(), shownTo(carol))
        assertEquals(emptySet(), shownTo(bob), "their own hand isn't shown to them by it")
    }

    // CR 701.20e: a card looked at on top of a library, for the "you may" its next step asks about it
    @Test
    fun aLibraryCardLookedAtStaysShownWhileTheQuestionAboutItWaits() = scenario(players = 3) {
        alice.library("Elvish Seer", "Forest")
        alice.hand(glance)
        val top = state.player(alice.id).library.first()
        alice.casts(glance)
        allPass()
        assertIs<Decision.May>(pending)
        assertEquals(setOf(top), shownTo(alice))
        assertEquals(emptySet(), shownTo(bob))
        assertEquals(emptySet(), shownTo(carol))
    }

    // CR 400.7: a card revealed and then put into its owner's hand is a new object there, which nothing has shown
    @Test
    fun aRevealedCardThatMovedIsNoLongerShown() = scenario(players = 3) {
        alice.library("Elvish Seer", "Forest", "Island")
        alice.hand(unveiling, "Swamp")
        alice.casts(unveiling)
        allPass()
        assertEquals(alice.id, pending?.player, "asked to discard")
        for (player in players) assertEquals(emptySet(), shownTo(player), "to $player")
    }

    // CR 701.20e, 701.22a: a look an instruction makes is marked as one ([Change.Shown.look]) and is its looker's alone; a scry's isn't
    @Test
    fun onlyALookAnInstructionMakesIsMarkedAsOne() = scenario(players = 3) {
        val spy = Cards.invent("Shown01 Spy", "{0}", "Sorcery", "Look at the top card of target player's library.")
        val scrying = Cards.invent("Shown01 Scrying", "{0}", "Sorcery", "Scry 1.")
        alice.hand(spy, scrying)
        alice.library("Elvish Seer", "Forest")
        carol.library("Forest", "Elvish Seer")
        val top = state.player(carol.id).library.first()
        alice.casts(spy, target = "carol")
        allPass()
        fun shown() = applied.filterIsInstance<arcanum.engine.change.Change.Shown>()
        assertEquals(listOf(arcanum.engine.change.Change.Shown(alice.id, listOf(top), look = true)), shown())
        alice.casts(scrying)
        allPass()
        assertEquals(1, shown().count { it.look }, "the scry's isn't one")
    }
}
