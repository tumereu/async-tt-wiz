package arcanum.engine.sets.jou

import arcanum.api.Color
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.state.GameStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JOU fixes: a step or the turn ends with a player asked what their unspent mana becomes (CR 616.1, 106.4) while an effect that ends with it leaves a daybound permanent
 * with the wrong face up (CR 702.145c): nothing has ended yet while they are asked; then it transforms, once, before the next step begins. */
class JouFixesStepEndsScenariosTest {
    private val grey = Cards.invent("Greywater Font", "{3}", "Artifact", "If you would lose unspent mana, that mana becomes colorless instead.")
    private val red = Cards.invent("Redwater Font", "{3}", "Artifact", "If you would lose unspent mana, that mana becomes red instead.")
    private val wolf = Cards.inventFaces("Transform",
        face("Fontside Warden", "{1}{G}", "Creature — Human Werewolf", "Daybound", "2/2", null, null),
        face("Fontside Ravager", null, "Creature — Werewolf", "Nightbound", "4/4", null, "G"))
    private val curfew = Cards.invent("Fontside Curfew", "{U}", "Instant", "End the turn.")

    private fun Scenario.face() = state.objOrThrow(card(wolf)).face
    private fun Scenario.begins(step: TurnStep) {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(grey, red, wolf, "Forest")
        alice.hand(curfew)
        effect(alice, Mechanic.LoseAbilities(), on = listOf(wolf), duration = Duration.EndOfCombat)
        turn(step = step)
        change(Change.GameStatusChanged(null, GameStatus.DayNight(night = true)))
        alice.activates("Forest")
        assertEquals(0, face())
    }

    /** Alice is asked, nothing having ended; with her answer the step ends, the wolf transforms once, and [next] begins. */
    private fun Scenario.endsWith(next: TurnStep) {
        val step = state.turn.step
        val d = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, d.player)
        assertEquals(listOf<Any>(step, 0, listOf(Color.Green)), listOf(state.turn.step, face(), alice.pool.map { it.color }))
        answer(Answer.Replacement(d.options.first { "becomes red" in it.text.orEmpty() }.index))
        assertEquals(1, face())
        val turned = applied.withIndex().filter { (_, c) -> c is Change.Face && Meaning.Transformed in c.meanings }.map { it.index }
        assertEquals(1, turned.size)
        val emptied = applied.indexOfFirst { it is Change.ManaPool && Meaning.ManaEmptied in it.meanings }
        val began = applied.indexOfFirst { it is Change.Step && it.before.step == step && it.after.step == next }
        assertTrue(emptied in 0 until turned.single() && turned.single() < began, "$emptied, $turned, $began")
    }

    // CR 511.2, 702.145c, 616.1: "until end of combat" ends with the step the question was asked in
    @Test
    fun aDayboundPermanentTransformsOnceTheStepHasEnded() = scenario(players = 3) {
        begins(TurnStep.EndOfCombat)
        while (pending == null && state.turn.step == TurnStep.EndOfCombat) passPriority()
        endsWith(TurnStep.PostcombatMain)
        assertNull(pending)
        assertEquals(TurnStep.PostcombatMain, state.turn.step)
        assertEquals(listOf<Color?>(Color.Red), alice.pool.map { it.color })
    }

    // CR 725.1d, 511.2, 702.145c: and where an effect ends the turn, before the cleanup step begins
    @Test
    fun andOnceAnEffectHasEndedTheTurn() = scenario(players = 3) {
        begins(TurnStep.BeginningOfCombat)
        alice.castsWithoutCosts(curfew)
        allPass()
        endsWith(TurnStep.Cleanup)
    }
}
