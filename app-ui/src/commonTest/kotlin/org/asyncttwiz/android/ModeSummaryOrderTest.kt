package org.asyncttwiz.android

import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.decision.ManaUse
import arcanum.engine.decision.ModeOption
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals

/** The cast panel's summary line of answered modes reads as the card does, in printed order (CR 700.2d, 608.2c). */
class ModeSummaryOrderTest {
    private object Questions : FlowQuestions {
        override val engine: GameState? = null
        override fun atwCard(id: ObjectId): String? = null
        override fun answer(answer: Answer): Boolean = false
        override fun listedAnswers(): List<Answer> = emptyList()
        override val mana: List<ManaUse> = emptyList()
        override val paid: Boolean = false
        override fun toggleMana(group: List<ManaUse>) = Unit
    }

    private val modes = Decision.Modes(DecisionId("modes"), PlayerId("alice"), null, listOf(
        ModeOption(0, "You gain 3 life."),
        ModeOption(1, "Draw a card."),
        ModeOption(2, "Scry 2."),
    ), min = 2, max = 2)

    // STK-040: modes tapped as [2, 0] are listed mode 0 first, as the engine does them
    @Test
    fun answeredModesAreListedInPrintedOrder() {
        val label = answerLabel(Questions, tableBoard(TableStatesFixture.initial), emptyMap(), modes, Answer.Modes(listOf(2, 0)))
        assertEquals("You gain 3 life. · Scry 2.", label)
    }
}
