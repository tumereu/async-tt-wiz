package arcanum.parser.sets.hou

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Hour of Devastation chunk 11: a granted keyword, gaining life, a choice between losing life and giving something up, lands played from the
 * graveyard, an Equipment that grants afflict, a creature that grows with Deserts, and cards exiled from or returned out of graveyards. */
class HouChunk11LifeLandsAndGraveyardExileTest {
    private val graveyardCard = and(cardFilter, inZone(Zone.Graveyard))
    private val opponentsGraveyardCard = and(graveyardCard, ObjectFilter.OwnedBy(PlayerFilter.Opponent))
    private val theOpponent = PlayerFilter.Is(Players.Target("opponent"))
    private val exileTheCard = move(target("card"), Zone.Exile)

    // CR 702.12b (indestructible), 603.4 (intervening "if"), 513.1 (each player's end step)
    @Test
    fun crestedSunmare() = card(
        name = "Hallowed Broodmare",
        cost = "{3}{W}{W}",
        type = "Creature — Horse",
        pt = "5/5",
        text = """
            Other Horses you control have indestructible.
            At the beginning of each end step, if you gained life this turn, create a 5/5 white Horse creature token.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Indestructible), affects = Objects.Each(and(another, sub("Horse"), you))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), create(creatureToken("Horse", listOf(Color.White), 5, 5)),
            interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
    )

    // CR 603.6a, 106.1b, 605.1a (both are mana abilities)
    @Test
    fun cryptOfTheEternals() = card(
        name = "Tomb of the Undying Kings",
        cost = null,
        type = "Land",
        text = """
            When this land enters, you gain 1 life.
            {T}: Add {C}.
            {1}, {T}: Add {U}, {B}, or {R}.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(1)),
        tapForColorless,
        activated(cost(mana("{1}"), tap),
            add(ManaKind.Choose(n(1), colors = listOf(Color.Blue, Color.Black, Color.Red).map { ColorRef.Literal(it) }))),
    )

    // CR 118.3, 602.1a: tapping the Desert is a cost
    @Test
    fun duneDiviner() = card(
        name = "Sandwell Seer",
        cost = "{2}{G}",
        type = "Creature — Snake Cleric",
        pt = "2/3",
        text = "{1}, Tap an untapped Desert you control: You gain 1 life.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), CostPart.TapObjects(CostObjects.Choose(sub("Desert"), count = n(1)))), gainLife(1)),
    )

    // CR 603.2, 105.2 (a spell of any of the three colors)
    @Test
    fun godPharaohsFaithful() = card(
        name = "Devout of the God-King",
        cost = "{W}",
        type = "Creature — Human Wizard",
        pt = "0/4",
        text = "Whenever you cast a blue, black, or red spell, you gain 1 life.",
    ) parsesTo abilities(
        triggered(youCast(or(*listOf(Color.Blue, Color.Black, Color.Red).map { ObjectFilter.OfColor(ColorRef.Literal(it)) }.toTypedArray())), gainLife(1)),
    )

    // CR 608.2c: in the order written
    @Test
    fun riverHoopoe() = card(
        name = "Marsh Hoopbill",
        cost = "{G}{U}",
        type = "Creature — Bird",
        pt = "1/3",
        text = """
            Flying
            {3}{G}{U}: You gain 2 life and draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{3}{G}{U}")), gainLife(2), draw(1)),
    )

    // CR 118.12a ("unless": each opponent may pay either way), 101.4, 606.4, 120.3a
    @Test
    fun nicolBolasTheDeceiver() = card(
        name = "Nicodar, the Betrayer",
        cost = "{5}{U}{B}{R}",
        type = "Legendary Planeswalker — Bolas",
        loyalty = "5",
        text = """
            [+3]: Each opponent loses 3 life unless that player sacrifices a nonland permanent of their choice or discards a card.
            [−3]: Destroy target creature. Draw a card.
            [−11]: Nicodar deals 7 damage to each opponent. You draw seven cards.
        """,
    ) parsesTo abilities(
        loyalty(3, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
            Step.Pay(
                cost(CostPart.OneOf(listOf(cost(sacrificeA(and(nonland, permanentFilter))), cost(discardACard)))),
                payer = Players.Bound("opponent"),
                bind = "paid",
            ),
            ifThen(Condition.Not(Condition.Did("paid")), loseLife(3, Players.Bound("opponent"))),
        ), together = true)),
        loyalty(-3, destroy(target("creature")), draw(1), targets = listOf(slot("creature", creature))),
        loyalty(-11, damage(7, eachOpponent), draw(7)),
    )

    // CR 305.1, 601.3: lands only, each a normal land play
    @Test
    fun ramunapExcavator() = card(
        name = "Reliquary Unearther",
        cost = "{2}{G}",
        type = "Creature — Snake Cleric",
        pt = "2/3",
        text = "You may play lands from your graveyard.",
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Land, holder = PlayerFilter.You)),
            affects = Affected.Objects(Objects.Each(inYourGraveyard()))),
    )

    // CR 301.5, 702.130a (the equipped creature has afflict, not the Equipment), 702.6a
    @Test
    fun daggerOfTheWorthy() = card(
        name = "Kris of the Deserving",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0 and has afflict 1. (Whenever it becomes blocked, defending player loses 1 life.)
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 0), has(Keyword.Afflict(1)), affects = equippedCreature),
        equip("{2}"),
    )

    // CR 611.3a, 613.4c: two separate bonuses
    @Test
    fun ramunapHydra() = card(
        name = "Sunken Dune Hydra",
        cost = "{3}{G}",
        type = "Creature — Snake Hydra",
        pt = "3/3",
        text = """
            Reach, vigilance, trample
            This creature gets +1/+1 as long as you control a Desert.
            This creature gets +1/+1 as long as there is a Desert card in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Vigilance,
        Keyword.Trample,
        static(pt(1, 1), condition = Condition.Exists(and(sub("Desert"), you), atLeast = 1)),
        static(pt(1, 1), condition = Condition.Exists(inYourGraveyard(sub("Desert")), atLeast = 1)),
    )

    // CR 115.1 (any player's graveyard), 602.1a: exiling itself is a cost, and the second ability has no {T}
    @Test
    fun crookOfCondemnation() = card(
        name = "Staff of Censure",
        cost = "{2}",
        type = "Artifact",
        text = """
            {1}, {T}: Exile target card from a graveyard.
            {1}, Exile this artifact: Exile all graveyards.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", graveyardCard))),
        activated(cost(mana("{1}"), CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)), move(Objects.Each(inZone(Zone.Graveyard)), Zone.Exile)),
    )

    // CR 603.6a, 115.1
    @Test
    fun disposalMummy() = card(
        name = "Refuse Mummy",
        cost = "{2}{W}",
        type = "Creature — Zombie Jackal",
        pt = "2/3",
        text = "When this creature enters, exile target card from an opponent's graveyard.",
    ) parsesTo abilities(
        triggered(entersSelf, exileTheCard, targets = listOf(slot("card", opponentsGraveyardCard))),
    )

    // CR 700.2a; the opponent chooses the creature (it isn't targeted), you choose the card, CR 701.20a
    @Test
    fun doomfall() = card(
        name = "Doomstroke",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Choose one —
            • Target opponent exiles a creature they control.
            • Target opponent reveals their hand. You choose a nonland card from it. Exile that card.
        """,
    ) parsesTo abilities(
        modal(
            mode(
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(theOpponent)), min = n(1), max = n(1)), bind = "chosen",
                    chooser = Players.Target("opponent")),
                move(Objects.Bound("chosen"), Zone.Exile),
                targets = listOf(targetOpponent),
            ),
            mode(
                doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(theOpponent))), bind = "revealed")),
                Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
                targets = listOf(targetOpponent),
            ),
        ),
    )

    // CR 508.5: the graveyard of the player this creature attacks, not of any opponent
    @Test
    fun gravenAbomination() = card(
        name = "Etched Horror",
        cost = "{3}",
        type = "Artifact Creature — Horror",
        pt = "3/1",
        text = "Whenever this creature attacks, exile target card from defending player's graveyard.",
    ) parsesTo abilities(
        triggered(attacksSelf, exileTheCard,
            targets = listOf(slot("card", and(graveyardCard, ObjectFilter.OwnedBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
    )

    // CR 603.5 (may, as it resolves), 110.5b (untapped)
    @Test
    fun quarryBeetle() = card(
        name = "Quarry Scarab",
        cost = "{4}{G}",
        type = "Creature — Insect",
        pt = "4/5",
        text = "When this creature enters, you may return target land card from your graveyard to the battlefield.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Battlefield)), player = Players.You),
            targets = listOf(slot("card", inYourGraveyard(land)))),
    )

    // CR 700.4, 603.6c
    @Test
    fun ruinRat() = card(
        name = "Rubble Rat",
        cost = "{1}{B}",
        type = "Creature — Rat",
        pt = "1/1",
        text = """
            Deathtouch
            When this creature dies, exile target card from an opponent's graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(diesSelf, exileTheCard, targets = listOf(slot("card", opponentsGraveyardCard))),
    )
}
