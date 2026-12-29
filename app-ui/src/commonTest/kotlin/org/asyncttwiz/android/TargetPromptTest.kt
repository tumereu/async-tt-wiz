package org.asyncttwiz.android

import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals

class TargetPromptTest {
    private fun targets(slot: String, min: Int = 1, max: Int? = 1) =
        Decision.Targets(DecisionId("d-$slot"), PlayerId("alice"), null, slot, emptyList(), min, max)

    // STK-044, STK-047 (owner rule, 2026-12-04: card-derived prompts use the card's own wording): the target bar asks with the card's
    // phrase for the slot, a sentence's capital letter lowered, never by the slot's name ("Choose target second player")
    @Test fun theTargetBarAsksInTheCardsOwnWords() {
        assertEquals("Choose another target player", targetTitle(targets("second player"), "another target player"))
        assertEquals("Choose target player", targetTitle(targets("player"), "Target player"))
        assertEquals("Choose target creature you don't control", targetTitle(targets("creature"), "target creature you don't control"))
        assertEquals("Choose up to two target creatures", targetTitle(targets("creature", 0, 2), "up to two target creatures"))
        assertEquals("choose any target", targetPrompt(targets("any"), "any target"))
    }

    // STK-264 (owner, 2026-12-23): which target "change a target of target spell or ability to this creature" changes asks in the card's
    // words, with what it changes to (the card doing it), never by the choice's slot ("Choose target to change"); a phrase of the spell
    // whose target changes doesn't make it another question
    @Test fun theChoiceOfWhichTargetChangesSaysWhatItChangesTo() {
        val change = targets(Decision.Targets.CHANGED_TARGET)
        assertEquals("Choose the target to change to Lure Mite", targetTitle(change, changeTo = "Lure Mite"))
        assertEquals("Choose the target to change to Lure Mite", targetTitle(change, "two target creatures", "Lure Mite"))
        assertEquals("choose the target to change to Lure Mite", TablePick.Targets(change, changeTo = "Lure Mite").prompt(null))
        assertEquals("Choose the target to change to Lure Mite", TablePick.Targets(change, changeTo = "Lure Mite").title)
    }

    // STK-047 (CR 115.7f): new targets for a divided amount: the title says which amount each gets, in the order they are picked
    @Test fun newTargetsForADividedAmountSayWhichGetsWhich() {
        assertEquals("Choose one or two targets, first the one for 3, then for 1",
            targetTitle(targets("any", 2, 2).copy(amounts = listOf(3, 1)), "one or two targets"))
    }

    // STK-024 (CR 601.2b, 118.13a): a payment says every cost that pays it
    @Test fun aPaymentNamesTheCostsThatPayIt() {
        fun cost(text: String) = arcanum.api.ManaCost.parse(text)!!
        val payment = Decision.ManaPayment(DecisionId("p"), PlayerId("alice"), null, cost("{W/B}"), emptyList(), emptyList(), orCosts = listOf(cost("{U}")))
        assertEquals("Pay {W/B} or {U}", choiceWhat(payment))
        assertEquals("Pay {W/B}", choiceWhat(payment.copy(orCosts = emptyList())))
        assertEquals("Not enough mana to pay {W/B} or {U}.", CastSessions.notPaid(payment))
    }

    // STK-264: without the name of what it changes to, the stand-in is reported as a fault (owner rule 2026-11-11: placeholder text)
    @Test fun aChangedTargetWithoutWhatItChangesToIsAFault() {
        val reported = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { reported += it }
        try {
            assertEquals("Choose the target to change to this creature", targetTitle(targets(Decision.Targets.CHANGED_TARGET)))
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
        assertEquals(listOf("CastPanel: changed target without what it changes to"), reported.map { it.key })
    }

    // STK-047: without a printed phrase for the slot (a keyword's target), the slot's name as before
    @Test fun withoutAPhraseTheSlotsNameIsUsed() {
        assertEquals("Choose target creature you control", targetTitle(targets("creature you control")))
        assertEquals("Choose any target", targetTitle(targets("any"), " "))
        assertEquals("Choose up to 2 another target", targetTitle(targets("other", 0, 2)))
    }
}
