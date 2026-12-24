package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.TurnPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Macros (owner, 2026-12-23): what a choice's meaning, a repeat's end and a notice are called, each player reading them in their own
 * words. */
class MacroTextTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private fun name(p: PlayerId) = p.value.replaceFirstChar { it.uppercase() }
    private fun id(card: String) = ObjectId.Card(CardId(card), 1)
    private fun why(cause: MacroCause, viewer: PlayerId = alice, step: Boolean = true) = Macros.why(cause, viewer, step, this::name)

    // STK-247, STK-248, STK-266, STK-267: each way a later round may choose, for one object and for several chosen together
    @Test fun theMeaningsOfAChoice() {
        assertEquals("Exactly this one", Macros.label(Qualifier.ThisExact(id("a"))))
        assertEquals("Made this round, by step 2", Macros.label(Qualifier.MadeThisRound(1, 0, "Thopter")))
        assertEquals("Made this round, by step 2 (the 2nd)", Macros.label(Qualifier.MadeThisRound(1, 1, "Thopter")))
        assertEquals(listOf("The newest", "The 2nd newest", "The 3rd newest", "The 4th newest", "The 11th newest", "The 22nd newest"),
            listOf(1, 2, 3, 4, 11, 22).map { Macros.label(Qualifier.Newest(it, "Thopter")) })
        assertEquals("The 3rd oldest", Macros.label(Qualifier.Oldest(3, "Thopter")))
        assertEquals("Any Thopter", Macros.label(Qualifier.Named("Thopter")))
        assertEquals("Anything that fits", Macros.label(Qualifier.AnyFits))
        assertEquals("The same answer", Macros.label(Qualifier.SameAnswer))
        assertEquals("Exactly these 2", Macros.label(listOf(Qualifier.ThisExact(id("a")), Qualifier.ThisExact(id("b")))))
        assertEquals("The 2 newest", Macros.label(listOf(Qualifier.Newest(2, "Thopter"), Qualifier.Newest(1, "Thopter"))))
        assertEquals("The newest and the 3rd newest", Macros.label(listOf(Qualifier.Newest(1, "Thopter"), Qualifier.Newest(3, "Thopter"))))
        assertEquals("Made this round, by steps 2 and 4", Macros.label(listOf(Qualifier.MadeThisRound(1, 0), Qualifier.MadeThisRound(3, 0))))
        assertEquals("Any 2 named Thopter", Macros.label(listOf(Qualifier.Named("Thopter"), Qualifier.Named("Thopter"))))
        assertEquals("Any 2 that fit", Macros.label(listOf(Qualifier.AnyFits, Qualifier.AnyFits)))
        val payment = MacroStep(Input.PassPriority(alice), "ManaPayment", answer = Qualifier.AnyFits)
        assertEquals(listOf("Autotap mana", "The same sources"), payment.answerChoices.map { Macros.answerLabel(payment, it) })
    }

    // STK-252: why a repeat stopped: the step first, counted from 1; what would come after a step said so
    @Test fun whyARepeatStopped() {
        assertEquals("step 3, the Thopter is gone", why(MacroCause.Gone(2, "Thopter")))
        assertEquals("step 3, there is no 2nd newest Thopter to choose", why(MacroCause.NoneToChoose(2, Qualifier.Newest(2, "Thopter"))))
        assertEquals("step 3, there is no Thopter to choose", why(MacroCause.NoneToChoose(2, Qualifier.Oldest(1, "Thopter"))))
        assertEquals("step 3, step 2 made no Thopter to choose this time", why(MacroCause.NoneToChoose(2, Qualifier.MadeThisRound(1, 0, "Thopter"))))
        // A card the other player couldn't see as it was chosen
        assertEquals("step 3, there is no such card to choose", why(MacroCause.NoneToChoose(2, Qualifier.Named(""))))
        assertEquals("step 3, the card is gone", why(MacroCause.Gone(2, "card")))
        assertEquals("step 3, the card can't be cast", why(MacroCause.Unusable(2, "the card", "Cast")))
        assertEquals("step 3, Opal Station's ability can't be activated", why(MacroCause.Unusable(2, "Opal Station", "Activate")))
        assertEquals("step 3, it would choose the same Thopter twice", why(MacroCause.Twice(2, "Thopter")))
        assertEquals("step 3, not enough mana for Opal Crane's ability", why(MacroCause.Unpayable(2, "Opal Crane's ability")))
        assertEquals("step 3, not enough mana", why(MacroCause.Unpayable(2)))
        assertEquals("step 3, the game asks for modes for Opal Charm at this point, which it didn't in the recorded round", why(MacroCause.NewQuestion(2, "modes for Opal Charm")))
        assertEquals("after step 3, the game asks for modes for Opal Charm at this point, which it didn't in the recorded round",
            why(MacroCause.NewQuestion(2, "modes for Opal Charm", after = true)))
        assertEquals("step 3, the game offers other choices for the order of triggers than in the recorded round", why(MacroCause.OtherChoices(2, "the order of triggers")))
        assertEquals("step 3, “Sacrifice a creature” isn't possible", why(MacroCause.NotAllowed(2, "Sacrifice a creature")))
        assertEquals("step 3, the game doesn't ask for “Sacrifice a creature” this time", why(MacroCause.NoQuestion(2, "Sacrifice a creature")))
        // Where the step's words would name a card the other player can't see
        assertEquals("step 3, it isn't possible this time", why(MacroCause.NotAllowed(2, "")))
        assertEquals("step 3, the game doesn't ask for it this time", why(MacroCause.NoQuestion(2, "")))
        assertEquals("a round begins in Precombat main, and this is Declare attackers", why(MacroCause.Elsewhere(TurnPosition.PRECOMBAT_MAIN, TurnPosition.DECLARE_ATTACKERS)))
        assertEquals("after step 3, the game would go on to the next step (End step)", why(MacroCause.WentOn(2, TurnPosition.END_STEP)))
        assertEquals("after step 3, the game would end", why(MacroCause.GameEnds(2)))
        assertEquals("the Thopter is gone", why(MacroCause.Gone(2, "Thopter"), step = false))
    }

    // STK-273, CR 603.3b (owner, 2026-12-23): the triggers there now in the order the recorded ones had, however they are listed; more or fewer alike together
    // where they stood; none where that can't be told
    @Test fun theRecordedOrderOfTriggers() {
        assertEquals(listOf(1, 0), Macros.sameOrder(listOf("persist", "counter"), listOf("counter", "persist")))
        assertEquals(listOf(0, 2, 1), Macros.sameOrder(listOf("b", "a", "b"), listOf("b", "b", "a")))
        assertEquals(listOf(2, 0, 1), Macros.sameOrder(listOf("a", "b"), listOf("b", "b", "a")))
        assertEquals(listOf(0), Macros.sameOrder(listOf("a", "b", "b"), listOf("b")))
        assertNull(Macros.sameOrder(listOf("a"), listOf("a", "c")), "one not among the recorded")
        assertNull(Macros.sameOrder(listOf("b", "a", "b"), listOf("b", "a")), "those alike were apart")
    }

    // STK-276, CR 500.1, CR 505.1a (owner, 2026-12-23): how far a round is behind the recorded one's turn steps: at the same one, before it, past it, or gone
    // another way; an additional main phase stands for the first
    @Test fun howFarARoundIsThroughItsTurnSteps() {
        val way = listOf(TurnStep.PrecombatMain, TurnStep.BeginningOfCombat, TurnStep.DeclareAttackers)
        assertEquals(0, Macros.ahead(way, way))
        assertEquals(1, Macros.ahead(way, listOf(TurnStep.PostcombatMain, TurnStep.BeginningOfCombat)))
        assertEquals(-1, Macros.ahead(way, way + TurnStep.DeclareBlockers))
        assertEquals(0, Macros.ahead(emptyList(), emptyList()))
        assertNull(Macros.ahead(way, listOf(TurnStep.PostcombatMain, TurnStep.End)))
        assertNull(Macros.ahead(way, listOf(TurnStep.BeginningOfCombat)))
        // One with no step yet may begin anywhere on the way
        assertEquals(1, Macros.ahead(way, TurnStep.BeginningOfCombat))
        assertEquals(2, Macros.ahead(way, TurnStep.PostcombatMain))
        assertEquals(0, Macros.ahead(way + TurnStep.PostcombatMain, TurnStep.PrecombatMain))
        assertNull(Macros.ahead(way, TurnStep.CombatDamage))
    }

    // STK-275 (owner, 2026-12-23): the objects a macro names are counted over all its steps, not one by one
    @Test fun howMuchAMacroHolds() {
        fun step(objects: Int) = MacroStep(Input.PassPriority(alice), "Attack", List(objects) { MacroSlot(id("a$it"), Qualifier.AnyFits, "Thopter") })
        assertNull(Macros.problem(Macro("m", listOf(step(500), step(500)))))
        assertNotNull(Macros.problem(Macro("m", List(3) { step(Macros.MAX_SLOTS / 2) })))
        assertNotNull(Macros.problem(Macro("m", List(Macros.MAX_STEPS + 1) { step(0) })))
    }

    // STK-252, HIS-280 (owner 2026-12-23): the same end told to each player from their own side
    @Test fun eachPlayerReadsItFromTheirSide() {
        val choice = MacroCause.TheirChoice(2, bob)
        assertEquals("after step 3, Bob would have a choice to make", why(choice))
        assertEquals("after step 3, you would have a choice to make", why(choice, viewer = bob))
        assertEquals("after step 3, it would be Bob's move", why(MacroCause.TheirMove(2, bob)))
        assertEquals("after step 3, it would be your move", why(MacroCause.TheirMove(2, bob), viewer = bob))
        fun ended(viewer: PlayerId, cause: MacroCause) =
            Macros.ended(MacroMark("run", 6, 100, 12, MacroEnd.Stopped(Macros.plain(cause), cause)), viewer, this::name)
        assertEquals("Stopped after 12 of 100: you stopped it", ended(alice, MacroCause.ByHand(alice)))
        assertEquals("Stopped after 12 of 100: Alice stopped it", ended(bob, MacroCause.ByHand(alice)))
        assertEquals("Stopped after 12 of 100: Alice did something else", ended(bob, MacroCause.Acted(alice)))
        // An end told before each player read their own words
        assertEquals("Stopped after 12 of 100: step 3, the Thopter is gone",
            Macros.ended(MacroMark("run", 6, 100, 12, MacroEnd.Stopped("step 3, the Thopter is gone")), bob, this::name))
        assertFalse("alice" in Macros.plain(MacroCause.ByHand(PlayerId("a-long-account-id"))), "no name in the logs' words")
    }

    // STK-252: the own repeat's bar: done, stopped, the other player's response in a round, nothing while it goes on
    @Test fun howTheOwnRepeatEnded() {
        fun ended(run: MacroRunShown) = Macros.ended(run, alice, this::name)
        assertNull(ended(MacroRunShown(6, 100, 12)))
        assertEquals("Repeated 3 times", ended(MacroRunShown(6, 3, 3, MacroEnd.Done)))
        assertEquals("Repeated 1 time", ended(MacroRunShown(6, 1, 1, MacroEnd.Done)))
        assertEquals("Bob responded in round 4 of 6", ended(MacroRunShown(6, 6, 4, MacroEnd.Done, answeredBy = bob)))
    }

    // STK-275, STK-269: what the player is told outside a repeat
    @Test fun notices() {
        fun said(notice: MacroNotice) = Macros.said(notice, alice, this::name)
        assertEquals("Recording ended: the point it began at was taken back", said(MacroNotice.Dropped))
        assertEquals("Nothing recorded: you did nothing in between", said(MacroNotice.Empty))
        assertEquals("Nothing recorded: the round is too long (a macro holds at most 64 steps)", said(MacroNotice.TooLong))
        assertEquals("Can't record now: there is more of the game to watch first", said(MacroNotice.CantRecord(MacroCause.Behind)))
        assertEquals("Can't repeat it now: step 3, there is no Thopter to choose",
            said(MacroNotice.CantRepeat(MacroCause.NoneToChoose(2, Qualifier.Named("Thopter")))))
    }
}
