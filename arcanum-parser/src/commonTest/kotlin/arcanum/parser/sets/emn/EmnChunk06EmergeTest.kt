package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Eldritch Moon chunk 06: emerge (CR 702.119), nearly always with an ability that triggers as the spell is cast (CR 601.2i, 603.2). */
class EmnChunk06EmergeTest {
    private fun emerge(cost: String) = Keyword.Emerge(manaCost(cost))
    private fun whenYouCastThis(vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        triggered(youCast(ObjectFilter.Is(Objects.Self)), *steps, targets = targets)
    private fun youMay(step: Step): Step = Step.May(listOf(step), Players.You)

    // CR 702.119a, 119.3
    @Test
    fun gulpingMaw() = card(
        name = "Gulping Maw",
        cost = "{8}",
        type = "Creature — Eldrazi Leech",
        pt = "6/4",
        text = """
            Emerge {6}{B} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When you cast this spell, target opponent loses 3 life and you gain 3 life.
        """,
    ) parsesTo abilities(
        emerge("{6}{B}"),
        whenYouCastThis(loseLife(3, Players.Target("opponent")), gainLife(3), targets = listOf(targetOpponent)),
    )

    // CR 702.119a, 611.2c (the creatures you control as it resolves), 702.19 (trample), 702.10 (haste)
    @Test
    fun heraldOfTheSunderedFields() = card(
        name = "Herald of the Sundered Fields",
        cost = "{10}",
        type = "Creature — Eldrazi Boar",
        pt = "7/7",
        text = """
            Emerge {6}{G}{G}{G} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When you cast this spell, creatures you control get +2/+2 and gain trample until end of turn.
            Trample, haste
        """,
    ) parsesTo abilities(
        emerge("{6}{G}{G}{G}"),
        whenYouCastThis(pump(Objects.Each(creatureYouControl), 2, 2, has(Keyword.Trample))),
        Keyword.Trample,
        Keyword.Haste,
    )

    // CR 702.119a, 701.20 (reveal), 701.9b (another player chooses): one card of each description, both from the revealed hand
    @Test
    fun skinboundMindthief() = card(
        name = "Skinbound Mindthief",
        cost = "{8}",
        type = "Creature — Eldrazi Insect",
        pt = "5/5",
        text = """
            Emerge {5}{B}{B} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When you cast this spell, target opponent reveals their hand. You choose from it a nonland card with mana value 3 or less and a card with mana value 4 or greater. That player discards those cards.
        """,
    ) parsesTo abilities(
        emerge("{5}{B}{B}"),
        whenYouCastThis(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(and(nonland, manaValue(Comparison.AtMost, 3)), n(1), n(1), from = Objects.Bound("revealed")),
                bind = "chosen", chooser = Players.You),
            Step.Choose(Choice.Objects(and(cardFilter, manaValue(Comparison.AtLeast, 4)), n(1), n(1), from = Objects.Bound("revealed")),
                bind = "chosenSecond", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(2), ObjectFilter.Any,
                objects = Objects.Union(listOf(Objects.Bound("chosen"), Objects.Bound("chosenSecond"))))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 702.8 (flash), 702.119a, 611.3a (hexproof only while the condition holds), 702.11b
    @Test
    fun fenwaterBehemoth() = card(
        name = "Fenwater Behemoth",
        cost = "{9}",
        type = "Creature — Eldrazi Crab",
        pt = "5/7",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Emerge {7}{U} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            This creature has hexproof as long as it entered this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        emerge("{7}{U}"),
        static(has(Keyword.Hexproof), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.ThisTurn(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)))),
    )

    // CR 702.8, 702.119a, 115.6: "up to four" targets may be none
    @Test
    fun depthlessFiend() = card(
        name = "Depthless Fiend",
        cost = "{8}",
        type = "Creature — Eldrazi Octopus",
        pt = "5/6",
        text = """
            Flash
            Emerge {5}{U}{U} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When you cast this spell, tap up to four target permanents.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        emerge("{5}{U}{U}"),
        whenYouCastThis(tapIt(target("permanents")), targets = listOf(slot("permanents", permanentFilter, min = 0, max = 4))),
    )

    // CR 702.119a, 111.1
    @Test
    fun sheOfTheCrawlingBrood() = card(
        name = "She of the Crawling Brood",
        cost = "{8}",
        type = "Creature — Eldrazi Insect",
        pt = "4/4",
        text = """
            Emerge {6}{G} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When you cast this spell, create two 1/1 green Insect creature tokens.
        """,
    ) parsesTo abilities(
        emerge("{6}{G}"),
        whenYouCastThis(create(creatureToken("Insect", listOf(Color.Green), 1, 1), n(2))),
    )

    // CR 702.119a, 603.5 ("may" is chosen as it resolves), 400.3 (its owner's library)
    @Test
    fun mirelashLurker() = card(
        name = "Mirelash Lurker",
        cost = "{8}",
        type = "Creature — Eldrazi Horror",
        pt = "5/4",
        text = """
            Emerge {5}{G}{U} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When you cast this spell, you may put target nonland permanent on top of its owner's library.
        """,
    ) parsesTo abilities(
        emerge("{5}{G}{U}"),
        whenYouCastThis(youMay(move(target("permanent"), Zone.Library, position = 0)),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 702.119a, 603.5, 701.8 (destroy)
    @Test
    fun travestyOfGrowth() = card(
        name = "Travesty of Growth",
        cost = "{9}",
        type = "Creature — Eldrazi Beast",
        pt = "6/5",
        text = """
            Emerge {7}{G} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When you cast this spell, you may destroy target artifact or enchantment.
        """,
    ) parsesTo abilities(
        emerge("{7}{G}"),
        whenYouCastThis(youMay(destroy(target("permanent"))), targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // CR 702.119a, 603.5, 115.2 (a target in a graveyard)
    @Test
    fun riddlingScuttler() = card(
        name = "Riddling Scuttler",
        cost = "{8}",
        type = "Creature — Eldrazi Crab",
        pt = "4/5",
        text = """
            Emerge {6}{U} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When you cast this spell, you may return target instant or sorcery card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        emerge("{6}{U}"),
        whenYouCastThis(youMay(move(target("card"), Zone.Hand)), targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery))))),
    )

    // CR 702.119a, 121.1, 702.9 (flying)
    @Test
    fun soddenGryff() = card(
        name = "Sodden Gryff",
        cost = "{7}",
        type = "Creature — Eldrazi Hippogriff",
        pt = "3/4",
        text = """
            Emerge {5}{U} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When you cast this spell, draw a card.
            Flying
        """,
    ) parsesTo abilities(
        emerge("{5}{U}"),
        whenYouCastThis(draw(1)),
        Keyword.Flying,
    )
}
