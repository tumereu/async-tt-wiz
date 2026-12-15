package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The M21 cards that draw cards (chunk 07). The invented names carry the oracle text of the real cards. */
class M21Chunk07DrawTest {
    // CR 121.1, 701.9 (discard), 119.3 (life loss), 608.2c
    @Test
    fun rawBargain() = card(name = "Raw Bargain", cost = "{4}{B}{B}", type = "Sorcery",
        text = "You draw two cards and each opponent discards two cards. Each player loses 2 life.") parsesTo abilities(
        spell(draw(2), discard(2, Players.Each(PlayerFilter.Opponent)), loseLife(2, Players.Each(PlayerFilter.Any))),
    )

    // CR 118.12 (a cost chosen on resolution), 603.12-style "if you do", 701.9 (discard)
    @Test
    fun pitSkulker() = card(name = "Pit Skulker", cost = "{3}{B}", type = "Creature — Horror", pt = "3/4",
        text = "When this creature enters, you may sacrifice a creature or discard a creature card. If you do, draw a card.") parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(Cost(listOf(CostPart.OneOf(listOf(
                Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(creature, count = n(1))))),
                Cost(listOf(CostPart.Discard(CostObjects.Choose(creature, count = n(1))))))))),
                payer = Players.You, mandatory = false, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(draw(1)))),
    )

    // CR 121.1, 201.2 (a card's name)
    @Test
    fun hastyTally() = card(name = "Hasty Tally", cost = "{1}{U}", type = "Instant",
        text = "Draw a card, then draw cards equal to the number of cards named Hasty Tally in your graveyard.") parsesTo abilities(
        spell(draw(1), doing(Effect.Draw(Players.You, count(inYourGraveyard(ObjectFilter.Named("Hasty Tally")))))),
    )

    // CR 603.4: the intervening "if" is checked on trigger and on resolution; CR 208.1: power
    @Test
    fun thornwakeSurge() = card(name = "Thornwake Surge", cost = "{2}{G}", type = "Enchantment",
        text = """
            When this enchantment enters, if you control a creature with power 4 or greater, draw a card.
            Creatures you control have trample. (Each of those creatures can deal excess combat damage to the player or planeswalker it's attacking.)
            Whenever a creature you control with power 4 or greater enters, draw a card.
        """) parsesTo abilities(
        triggered(entersSelf, draw(1), interveningIf = Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), 1)),
        static(has(Keyword.Trample), affects = Objects.Each(creatureYouControl)),
        triggered(enters(and(creature, you, power(Comparison.AtLeast, 4))), draw(1)),
    )

    // CR 603.4: an intervening "if" on an attack trigger
    @Test
    fun zhalfirScholar() = card(name = "Zhalfir Scholar", cost = "{2}{U}{U}", type = "Creature — Human Wizard", pt = "3/3",
        text = "Whenever this creature attacks, if you control a Teferi planeswalker, draw a card.") parsesTo abilities(
        triggered(attacksSelf, draw(1), interveningIf = Condition.Exists(and(sub("Teferi"), ObjectFilter.Type(CardType.Planeswalker), you), 1)),
    )

    // CR 602.1 (activated abilities), 701.9, 603.6 (return from graveyard to the battlefield)
    @Test
    fun patchworkWeaver() = card(name = "Patchwork Weaver", cost = "{1}{U}{B}", type = "Creature — Human Wizard", pt = "0/3",
        text = """
            {T}: Draw a card, then discard a card.
            {2}{U}{B}, {T}, Sacrifice this creature: Return target creature card from your graveyard to the battlefield.
        """) parsesTo abilities(
        activated(cost(tap), draw(1), discard(1)),
        activated(cost(mana("{2}{U}{B}"), tap, sacrificeSelf),
            move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 702.3 (defender), 602.1, 701.17 (sacrifice)
    @Test
    fun mossGateVine() = card(name = "Moss Gate Vine", cost = "{G}", type = "Creature — Plant Wall", pt = "0/3",
        text = """
            Defender (This creature can't attack.)
            {2}, {T}, Sacrifice a creature with defender: Draw a card.
        """) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{2}"), tap, sacrificeA(and(creature, kw(Keyword.Defender)))), draw(1)),
    )

    // CR 700.2 (modal spells), 121.1
    @Test
    fun surgeOfTides() = card(name = "Surge of Tides", cost = "{5}{U}", type = "Sorcery",
        text = """
            Choose one —
            • Draw three cards.
            • Return up to two target creatures to their owners' hands.
        """) parsesTo abilities(
        modal(
            mode(draw(3)),
            mode(move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        ),
    )

    // CR 603.2, 121.1, 107.3 (X from a count), 603.12
    @Test
    fun stillWaterShrine() = card(name = "Still Water Shrine", cost = "{3}{U}", type = "Legendary Enchantment — Shrine",
        text = "At the beginning of your first main phase, you may draw X cards, where X is the number of Shrines you control. If you do, discard a card.") parsesTo abilities(
        triggered(stepBegins(TurnStep.PrecombatMain, PlayerFilter.You),
            Step.Pay(null, listOf(doing(Effect.Draw(Players.You, count(and(sub("Shrine"), you))))), Players.You, mandatory = false, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(discard(1)))),
    )

    // CR 603.4: the intervening "if" is checked at the beginning of the end step; CR 700.4 (dies)
    @Test
    fun duskStalkers() = card(name = "Dusk Stalkers", cost = "{3}{B}{G}", type = "Creature — Elf Assassin", pt = "5/4",
        text = "At the beginning of your end step, if a creature died this turn, draw a card.") parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), draw(1),
            interveningIf = Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)),
    )

    // CR 603.2, 115.1 (targets), 702.20 (vigilance)
    @Test
    fun groveWarden() = card(name = "Grove Warden", cost = "{4}{G}{G}", type = "Creature — Treefolk", pt = "5/7",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            Whenever this creature becomes the target of a spell or ability an opponent controls, you may draw two cards.
        """) parsesTo abilities(
        Keyword.Vigilance,
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), opponents)), Step.May(listOf(draw(2)), Players.You)),
    )
}
