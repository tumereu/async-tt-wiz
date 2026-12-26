package arcanum.parser.sets.rix

import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Rivals of Ixalan (RIX) chunk 08: losing life, milling, power and toughness, and moving cards. The invented names carry the oracle
 * text of Fathom Fleet Boarder, Gruesome Fate, Vraska's Conquistador, Vraska's Scorn, World Shaper, Angrath's Ambusher, Dire Fleet
 * Neckbreaker, Grasping Scoundrel, Hardy Veteran, Legion Lieutenant, Merfolk Mistbinder, Baffling End, Dire Fleet Daredevil, Flood
 * of Recollection, Reaver Ambush and Recover.
 */
class RixChunk08LifeMillPowerMovesTest {
    /** "you control a <subtype> planeswalker" */
    private fun youControlWalker(subtype: String): Condition = Condition.Exists(and(sub(subtype), planeswalker, you), atLeast = 1)
    private val instantOrSorcery = or(instant, sorcery)

    // CR 603.6a, 608.2c: "unless" is checked as the ability resolves
    @Test
    fun bilgeFleetBoarder() = card(
        name = "Bilge Fleet Boarder",
        cost = "{2}{B}",
        type = "Creature — Orc Pirate",
        pt = "3/3",
        text = "When this creature enters, you lose 2 life unless you control another Pirate.",
    ) parsesTo abilities(
        triggered(entersSelf, ifThen(Condition.Not(Condition.Exists(and(another, sub("Pirate"), you), atLeast = 1)), loseLife(2))),
    )

    // CR 119.3, 608.2h
    @Test
    fun ghastlyToll() = card(
        name = "Ghastly Toll",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Each opponent loses 1 life for each creature you control.",
    ) parsesTo abilities(
        spell(doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), count(creatureYouControl)))),
    )

    // CR 508.1m, 509.1i, 603.4 (an intervening "if"), 205.3j
    @Test
    fun morwensConquistador() = card(
        name = "Morwen's Conquistador",
        cost = "{1}{B}",
        type = "Creature — Vampire Soldier",
        pt = "2/1",
        text = "Whenever this creature attacks or blocks, if you control a Vraska planeswalker, target opponent loses 2 life and you gain 2 life.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)), EventPattern.Block(ObjectFilter.Is(Objects.Self), ObjectFilter.Any))),
            loseLife(2, Players.Target("opponent")), gainLife(2),
            targets = listOf(targetOpponent), interveningIf = youControlWalker("Vraska")),
    )

    // CR 119.3, 701.23a (the library is shuffled only if it was searched)
    @Test
    fun morwensScorn() = card(
        name = "Morwen's Scorn",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = "Target opponent loses 4 life. You may search your library and/or graveyard for a card named Morwen, Plotting Gorgon, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            loseLife(4, Players.Target("opponent")),
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Morwen, Plotting Gorgon"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle),
            ), player = Players.You),
            targets = listOf(targetOpponent)),
    )

    // CR 508.1m, 701.17a (mill), 700.4, 110.5b (they enter tapped)
    @Test
    fun landMolder() = card(
        name = "Land Molder",
        cost = "{3}{G}",
        type = "Creature — Merfolk Shaman",
        pt = "3/3",
        text = """
            Whenever this creature attacks, you may mill three cards.
            When this creature dies, return all land cards from your graveyard to the battlefield tapped.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, Step.May(listOf(mill(3)), Players.You)),
        triggered(diesSelf, move(Objects.Each(inYourGraveyard(land)), Zone.Battlefield, tapped = true)),
    )

    // CR 611.3a, 613.4c, 205.3j
    @Test
    fun varkassAmbusher() = card(
        name = "Varkas's Ambusher",
        cost = "{2}{B}",
        type = "Creature — Orc Pirate",
        pt = "2/3",
        text = "This creature gets +2/+0 as long as you control an Angrath planeswalker.",
    ) parsesTo abilities(
        static(pt(2, 0), condition = youControlWalker("Angrath")),
    )

    // CR 611.3a, 613.4c, 508.1k: itself included
    @Test
    fun dreadFleetThroatcutter() = card(
        name = "Dread Fleet Throatcutter",
        cost = "{2}{B}{R}",
        type = "Creature — Orc Pirate",
        pt = "3/2",
        text = "Attacking Pirates you control get +2/+0.",
    ) parsesTo abilities(
        static(pt(2, 0), affects = Objects.Each(and(attacking, sub("Pirate"), you))),
    )

    // CR 611.3a, 613.4c, 508.1k
    @Test
    fun clutchingScoundrel() = card(
        name = "Clutching Scoundrel",
        cost = "{B}",
        type = "Creature — Human Pirate",
        pt = "1/1",
        text = "This creature gets +1/+0 as long as it's attacking.",
    ) parsesTo abilities(
        static(pt(1, 0), condition = Condition.ObjectMatches(Objects.Self, attacking)),
    )

    // CR 611.3a, 613.4c
    @Test
    fun stalwartVeteran() = card(
        name = "Stalwart Veteran",
        cost = "{1}{G}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "During your turn, this creature gets +0/+2.",
    ) parsesTo abilities(
        static(pt(0, 2), condition = Condition.YourTurn),
    )

    // CR 611.3a, 613.4c
    @Test
    fun bloodlineLieutenant() = card(
        name = "Bloodline Lieutenant",
        cost = "{W}{B}",
        type = "Creature — Vampire Knight",
        pt = "2/2",
        text = "Other Vampires you control get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Vampire"), you))),
    )

    // CR 611.3a, 613.4c
    @Test
    fun tidalMistbinder() = card(
        name = "Tidal Mistbinder",
        cost = "{G}{U}",
        type = "Creature — Merfolk Shaman",
        pt = "2/2",
        text = "Other Merfolk you control get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Merfolk"), you))),
    )

    // CR 603.6a, 603.6c, 406.2 (exiled for good: the second ability returns nothing), 111.2 (the opponent creates the token)
    @Test
    fun perplexingEnd() = card(
        name = "Perplexing End",
        cost = "{1}{W}",
        type = "Enchantment",
        text = """
            When this enchantment enters, exile target creature an opponent controls with mana value 3 or less.
            When this enchantment leaves the battlefield, target opponent creates a 3/3 green Dinosaur creature token with trample.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(target("creature"), Zone.Exile),
            targets = listOf(slot("creature", and(creature, opponents, manaValue(Comparison.AtMost, 3))))),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
            doing(Effect.CreateToken(creatureToken("Dinosaur", listOf(Color.Green), 3, 3, abilities = listOf(Keyword.Trample)), n(1), Players.Target("opponent"))),
            targets = listOf(targetOpponent)),
    )

    // CR 601.2a, 118.14 (MayPlay.manaAsAnyColor is mana of any type, so {C} is paid too), 614.1a (exiled instead of any graveyard)
    @Test
    fun dreadFleetDaredevil() = card(
        name = "Dread Fleet Daredevil",
        cost = "{1}{R}",
        type = "Creature — Human Pirate",
        pt = "2/1",
        text = """
            First strike
            When this creature enters, exile target instant or sorcery card from an opponent's graveyard. You may cast it this turn, and mana of any type can be spent to cast that spell. If that spell would be put into a graveyard, exile it instead.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(entersSelf,
            move(target("card"), Zone.Exile, postBind = "exiled"),
            untilEndOfTurn(Objects.Bound("exiled"), Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, manaAsAnyColor = true, holder = PlayerFilter.You,
                then = Destination(Zone.Exile), thenInsteadOf = Zone.Graveyard)),
            targets = listOf(slot("card", and(instantOrSorcery, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))))),
    )

    // CR 400.3, 608.2n (it exiles itself as it resolves, so it is not put into the graveyard)
    @Test
    fun tideOfRecollection() = card(
        name = "Tide of Recollection",
        cost = "{U}{U}",
        type = "Sorcery",
        text = "Return target instant or sorcery card from your graveyard to your hand. Exile Tide of Recollection.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Hand), move(Objects.Self, Zone.Exile),
            targets = listOf(slot("card", inYourGraveyard(instantOrSorcery)))),
    )

    // CR 115.1, 406.2
    @Test
    fun corsairAmbush() = card(
        name = "Corsair Ambush",
        cost = "{2}{B}",
        type = "Instant",
        text = "Exile target creature with power 3 or less.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 3))))),
    )

    // CR 400.3, 121.1, 608.2c
    @Test
    fun regatherStrength() = card(
        name = "Regather Strength",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Return target creature card from your graveyard to your hand.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Hand), draw(1), targets = listOf(slot("card", inYourGraveyard(creature)))),
    )
}
