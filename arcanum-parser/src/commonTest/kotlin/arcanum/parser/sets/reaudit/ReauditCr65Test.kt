package arcanum.parser.sets.reaudit

import arcanum.api.*
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * Re-audit CR fixes, batch 65: a question about the one card milled is asked of each card when a replacement made it several (CR 701.17d), one about several
 * cards or a card found another way isn't, and a found card's controller is the player told to put it there (CR 110.2a).
 */
class ReauditCr65Test {
    private val milled = Objects.Bound("milled")
    private val land = ObjectFilter.Type(CardType.Land)
    private fun any(filter: ObjectFilter) = Condition.Compare(Value.Count(Objects.Where(milled, filter)), Comparison.AtLeast, Value.Fixed(1))

    private fun steps(text: String): List<Step> =
        (OracleParser.parse(OracleCard("Root Digger C65", "{1}{G}", "Creature — Badger", text)).abilities.single() as? Ability.Triggered ?: fail("Unread: $text")).instructions.steps

    // CR 701.17d
    @Test
    fun aQuestionAboutTheMilledCardIsAskedOfEach() {
        val mill = Step.Do(Effect.Mill(Players.You, Value.Fixed(1), postBind = "milled"))
        assertEquals(listOf(mill, Step.If(any(land), then = listOf(Step.Do(Effect.Move(Objects.Where(milled, land), Destination(Zone.Hand)))))),
            steps("When this creature enters, mill a card. If it's a land card, put it into your hand."))
        assertEquals(listOf(mill, Step.If(any(ObjectFilter.Not(land)), then = listOf(Step.Do(Effect.GainLife(Players.You, Value.Fixed(3)))))),
            steps("When this creature enters, mill a card. If it isn't a land card, you gain 3 life."))
        assertEquals(listOf(mill, Step.Do(Effect.LoseLife(Players.You, Value.Of(NumericProperty.ManaValue, milled, Combine.Total)))),
            steps("Whenever this creature attacks, mill a card. You lose life equal to its mana value."))
    }

    // CR 110.2a
    @Test
    fun theSearcherPutsTheCardUnderTheirControl() {
        val move = steps("When this creature enters, destroy target nonbasic land an opponent controls. Its controller searches their library for a basic land card, " +
            "puts it onto the battlefield tapped with a stun counter on it, then shuffles.").firstNotNullOf { (it as? Step.Do)?.effect as? Effect.Move }
        assertEquals(Players.ControllerOf(Objects.Target("land")), move.to.controller)
    }
}
