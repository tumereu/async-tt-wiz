package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 12: life loss for each opponent, and power/toughness bonuses for a group or while a planeswalker is controlled. */
class M20Chunk12LoseLifeModifyPtTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val multicolored = ObjectFilter.Multicolored
    private fun delayed(trigger: Trigger, vararg steps: Step): Step = Step.Do(Effect.CreateDelayedTrigger(trigger, Instructions(steps = steps.toList())))

    // CR 603.2 (enters trigger), 119.3 (lose life), 102.2 (each opponent)
    @Test
    fun anotherCreatureEntersEachOpponentLosesLife() = card(
        name = "Gravewalk Knight", cost = "{W}{B}", type = "Creature — Zombie Knight", pt = "2/2",
        text = "Whenever another creature you control enters, each opponent loses 1 life.",
    ) parsesTo abilities(triggered(enters(and(another, creature, you)), loseLife(1, Players.Each(PlayerFilter.Opponent))))

    // CR 613.4c, 611.3a (a condition checked continually), 205.3 (planeswalker type)
    @Test
    fun getsBonusWhileYouControlAPlaneswalkerOfAType() = card(
        name = "Soaring Skyspirit", cost = "{2}{U}{U}", type = "Creature — Bird Spirit", pt = "3/2",
        text = """
            Flash (You may cast this card any time you could cast an instant.)
            Flying
            This creature gets +1/+1 as long as you control a Yanling planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.Flash, Keyword.Flying,
        static(pt(1, 1), condition = Condition.Exists(and(sub("Yanling"), planeswalker, you), atLeast = 1)),
    )

    // CR 613.4c, 611.3a, 205.3
    @Test
    fun getsBonusWhileYouControlAPlaneswalkerOfAnotherType() = card(
        name = "Mossback Crocodile", cost = "{2}{G}", type = "Creature — Crocodile Spirit", pt = "3/3",
        text = "This creature gets +1/+1 as long as you control a Vivien planeswalker.",
    ) parsesTo abilities(
        static(pt(1, 1), condition = Condition.Exists(and(sub("Vivien"), planeswalker, you), atLeast = 1)),
    )

    // CR 613.4c: the other creatures of a subtype you control; the activated ability counts them (CR 611.2a, 107.3)
    @Test
    fun otherElementalsGetBonusAndSelfPumpsPerElemental() = card(
        name = "Cinder Trailblazer", cost = "{R}{G}", type = "Creature — Elemental", pt = "2/2",
        text = """
            Other Elementals you control get +1/+0.
            {2}{R}{G}: This creature gets +1/+1 until end of turn for each Elemental you control.
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(and(another, sub("Elemental"), you))),
        activated(cost(mana("{2}{R}{G}")), untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(count(and(sub("Elemental"), you)), count(and(sub("Elemental"), you))))),
    )

    // CR 613.4c, 105.4 (multicolored)
    @Test
    fun otherMulticoloredCreaturesGetBonus() = card(
        name = "Dawnrise Seraph", cost = "{2}{R}{G}{W}", type = "Legendary Creature — Angel", pt = "5/4",
        text = """
            Flying
            Other multicolored creatures you control get +1/+0.
            Whenever another multicolored creature you control dies, return it to its owner's hand at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(pt(1, 0), affects = Objects.Each(and(another, multicolored, creature, you))),
        triggered(on(EventPattern.ZoneChange(and(another, multicolored, creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"),
            delayed(stepBegins(TurnStep.End, PlayerFilter.Any), move(Objects.Bound("sacrificed"), Zone.Hand))),
    )
}
