package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class StxChunk16AuditRepeatsTest {
    // CR 701.9a (discard), 603.12 / 608.2c ("if you do" after an optional payment), 121.1
    @Test
    fun conspiracyTheorist() = card(
        name = "Whisper Plotter", cost = "{1}{R}", type = "Creature — Human Shaman", pt = "2/2",
        text = """
            Whenever this creature attacks, you may pay {1} and discard a card. If you do, draw a card.
            Whenever you discard one or more nonland cards, you may exile one of them from your graveyard. If you do, you may cast it this turn.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Pay(cost(mana("{1}"), discardACard), payer = Players.You, mandatory = false, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(draw(1)))),
        // "one of them" = the nonland cards just discarded (the event's cards), exiled from the graveyard
        triggered(Trigger.On(EventPattern.Discard(nonland, players = PlayerFilter.You), oneOrMore = true),
            Step.Pay(cost(CostPart.Exile(CostObjects.Choose(ObjectFilter.Is(Objects.EventObject(EventRole.After)), count = Value.Fixed(1)),
                from = Zone.Graveyard, postBind = "exiled")), payer = Players.You, mandatory = false, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(doing(Effect.ApplyMechanics(
                listOf(Mechanic.MayPlay(from = Zone.Exile, how = PlayKind.Cast, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))))),
    )

    // CR 113.6m (a graveyard-exile cost works from the graveyard), 702.110 (menace), 121.1, 119.3
    @Test
    fun unwillingIngredient() = card(
        name = "Reluctant Brew", cost = "{B}", type = "Creature — Frog", pt = "1/1",
        text = """
            Menace
            {2}{B}, Exile this card from your graveyard: You draw a card and you lose 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        activated(cost(mana("{2}{B}"), CostPart.Exile(what = CostObjects.Self, from = Zone.Graveyard)), draw(1), doing(Effect.LoseLife(Players.You, n(1)))),
    )
}
