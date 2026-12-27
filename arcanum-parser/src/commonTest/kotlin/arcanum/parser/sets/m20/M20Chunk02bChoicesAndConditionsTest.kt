package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 02b: a revealed card with the chosen name, "if you return N or more ... this way", graveyard play for a turn, "until your next
 * turn" planeswalker, "the color or colors of your choice", a mass copy of a chosen artifact, two target players, and a returned attacker. */
class M20Chunk02bChoicesAndConditionsTest {
    private val yourGraveyardCard = listOf(ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))

    // CR 201.2 (a card's name), 701.20a (reveal), 602.5d (activate only as a sorcery)
    @Test
    fun seersStrongbox() = card(
        name = "Seer's Strongbox", cost = "{4}", type = "Artifact",
        text = """
            {1}, {T}: Choose a card name, then reveal the top card of your library. If that card has the chosen name, sacrifice this artifact and draw three cards. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap),
            Step.Choose(Choice.CardName(ObjectFilter.Any), bind = "name", chooser = Players.You),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), ObjectFilter.ChosenName("name")),
                doing(Effect.Sacrifice(Objects.Self, by = Players.You)), draw(3)),
            rules = asSorcery),
    )

    // CR 608.2h (the returned permanents as they last existed: tokens and other players' permanents don't count), 110.2
    @Test
    fun delugeOfRecall() = card(
        name = "Deluge of Recall", cost = "{4}{U}{U}", type = "Sorcery",
        text = """
            Return all nonland permanents to their owners' hands. If you return four or more nontoken permanents you control this way, you may put a permanent card from your hand onto the battlefield.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(Objects.Each(and(nonland, permanentFilter)), Destination(Zone.Hand), preBind = "returned", arrivedOnly = true)),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("returned"), and(not(token), permanentFilter, you))), Comparison.AtLeast, n(4)),
                Step.Choose(Choice.Objects(and(permanentCard, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)),
                    bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Battlefield))),
    )

    // CR 611.2c (the legendary cards in the graveyard as it resolves), 113.6f (the granted ability works there), 305.1 (a land is played)
    @Test
    fun kessaTheVeiledHand() = card(
        name = "Kessa, the Veiled Hand", cost = "{W}{B}{G}", type = "Legendary Creature — Elf Advisor", pt = "3/4",
        text = """
            Legendary spells you cast cost {1} less to cast.
            Exile two legendary cards from your graveyard: Until end of turn, each legendary card in your graveyard gains "You may play this card from your graveyard."
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(legendary, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        activated(cost(CostPart.Exile(CostObjects.Choose(legendary, count = n(2)), from = Zone.Graveyard)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Ability.Static(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Play,
                holder = PlayerFilter.You)), affects = Affected.Objects(Objects.Self))))),
                Affected.Objects(Objects.Each(ObjectFilter.And(listOf(legendary) + yourGraveyardCard))), Duration.EndOfTurn))),
    )

    // CR 611.2b ("until your next turn"), 115.6 (up to one target)
    @Test
    fun linYaroCloudDancer() = card(
        name = "Lin Yaro, Cloud Dancer", cost = "{1}{U}{U}", type = "Legendary Planeswalker — Yanling", loyalty = "2",
        text = """
            [+2]: Until your next turn, up to one target creature gets -2/-0 and loses flying.
            [−3]: Create a 4/4 blue Elemental Bird creature token with flying.
            [−8]: You get an emblem with "Islands you control have '{T}: Draw a card.'"
        """,
    ) parsesTo abilities(
        loyalty(2, doing(Effect.ApplyMechanics(listOf(pt(-2, 0), Mechanic.LoseAbilities(Keyword.Flying)), Affected.Objects(target("creature")),
            Duration.UntilYourNextTurn)), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-3, create(creatureToken("Elemental Bird", listOf(Color.Blue), 4, 4, listOf(Keyword.Flying)))),
        loyalty(-8, doing(Effect.CreateEmblem(listOf(static(has(activated(cost(tap), draw(1))), affects = Objects.Each(and(sub("Island"), you)))),
            Players.You))),
    )

    // CR 105.1 (one or more colours), 105.3, 613.1e (layer 5)
    @Test
    fun rattlehusk() = card(
        name = "Rattlehusk", cost = "{3}", type = "Artifact Creature — Scarecrow", pt = "2/2",
        text = """
            {T}: Add one mana of any color.
            {T}: Target creature becomes the color or colors of your choice until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.Choose(amount = n(1)))),
        activated(cost(tap),
            Step.Choose(Choice.Colors(count = 5, min = 1), bind = "color", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.SetColors(listOf(ColorRef.Chosen("color")))), Affected.Objects(target("creature")),
                Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 707.2, 611.2c (the other artifacts you control as it resolves), 115.3 ("each other": not the chosen target)
    @Test
    fun mirrorworkMastery() = card(
        name = "Mirrorwork Mastery", cost = "{5}{U}", type = "Instant",
        text = """
            Choose one —
            • Create two 3/3 colorless Golem artifact creature tokens.
            • Choose target artifact you control. Each other artifact you control becomes a copy of that artifact until end of turn.
        """,
    ) parsesTo abilities(
        modal(
            mode(create(creatureToken("Golem", emptyList(), 3, 3, types = listOf(CardType.Artifact, CardType.Creature)), n(2))),
            mode(doing(Effect.ApplyMechanics(listOf(Mechanic.CopyOf(target("artifact"), emptyList())),
                Affected.Objects(Objects.Each(and(not(ObjectFilter.Is(target("artifact"))), artifact, you))), Duration.EndOfTurn)),
                targets = listOf(slot("artifact", and(artifact, you))))),
    )

    // CR 115.3 (two different target players), 701.23 (each searches their own library), 701.24, 401.1, 101.4 (in turn order)
    @Test
    fun plottingParity() = card(
        name = "Plotting Parity", cost = "{B}", type = "Sorcery",
        text = """
            Choose two target players. Each of them searches their library for a card, then shuffles and puts that card on top.
        """,
    ) parsesTo abilities(
        spell(
            Step.ForEach(Each.Players(Players.Target("players")), "player", listOf(
                doing(Effect.Search(Players.Bound("player"), cardFilter, bind = "found", max = n(1), zones = listOf(Zone.Library), searcher = Players.Bound("player"))),
                doing(Effect.Shuffle(Players.Bound("player"), except = Objects.Bound("found"))),
                move(Objects.Bound("found"), Zone.Library, position = 0)), together = true),
            targets = listOf(TargetSlot("players", TargetKind.Players(PlayerFilter.Any), min = n(2), max = n(2)))),
    )

    // CR 508.4 (put onto the battlefield attacking: its controller chooses what it attacks), 608.2h (this creature's toughness as it
    // resolves), 603.7 (the delayed sacrifice), 400.7 (the returned permanent is a new object)
    @Test
    fun stormkinRouser() = card(
        name = "Stormkin Rouser", cost = "{1}{R}", type = "Creature — Elemental Shaman", pt = "1/2",
        text = """
            Haste
            Whenever this creature attacks, choose target Elemental creature card in your graveyard with toughness less than this creature's toughness. Return that card to the battlefield tapped and attacking. Sacrifice it at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(attacksSelf,
            doing(Effect.Move(target("card"), Destination(Zone.Battlefield, tapped = true, attacking = AttackTarget.Chosen), postBind = "returned")),
            doing(Effect.CreateDelayedTrigger(on(EventPattern.StepBegins(TurnStep.End, PlayerFilter.Any)),
                Instructions(steps = listOf(doing(Effect.Sacrifice(Objects.Bound("returned"), by = Players.You)))))),
            targets = listOf(slot("card", ObjectFilter.And(listOf(sub("Elemental"), creature) + yourGraveyardCard +
                ObjectFilter.Toughness(Comparison.Less, toughness(Objects.Self)))))),
    )
}
