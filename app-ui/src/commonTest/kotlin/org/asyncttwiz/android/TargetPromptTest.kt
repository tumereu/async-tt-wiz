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

    // STK-047: without a printed phrase for the slot (a keyword's target), the slot's name as before
    @Test fun withoutAPhraseTheSlotsNameIsUsed() {
        assertEquals("Choose target creature you control", targetTitle(targets("creature you control")))
        assertEquals("Choose any target", targetTitle(targets("any"), " "))
        assertEquals("Choose up to 2 another target", targetTitle(targets("other", 0, 2)))
    }
}
