package arcanum.parser.sets.m19

import arcanum.api.ActivationRules
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Timing
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Chunk 08 of M19: moves between zones (graveyard returns, exile, bounce, reanimation under your control). */
class M19Chunk08MoveTest {
    // CR 602.2, 118.3 (an exile cost of seven other cards), 113.6m: an effect returning this card from the graveyard makes the
    // ability work only there (the engine works it out from the move, Functioning.activatedZones; audit false alarm), 110.5b (tapped)
    @Test
    fun boneDragon() = card(
        name = "Ossuary Wyrm", cost = "{3}{B}{B}", type = "Creature — Dragon Skeleton", pt = "5/4",
        text = """
            Flying
            {3}{B}{B}, Exile seven other cards from your graveyard: Return this card from your graveyard to the battlefield tapped.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{3}{B}{B}"), CostPart.Exile(CostObjects.Choose(and(another, cardFilter), n(7)), from = Zone.Graveyard)),
            move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")),
    )

    // CR 701.21a (sacrifice cost), 406.1 (exile the top card), 601.2 + 305.1 (play that card this turn: casting it or playing it as a land)
    @Test
    fun darkDwellerOracle() = card(
        name = "Cinderpit Seer", cost = "{1}{R}", type = "Creature — Goblin Shaman", pt = "2/2",
        text = "{1}, Sacrifice a creature: Exile the top card of your library. You may play that card this turn. (You still pay its costs. You can play a land this way only if you have an available land play remaining.)",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeA(creature)),
            Step.Do(Effect.Move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, arcanum.api.PlayKind.Play, holder = PlayerFilter.You)),
                arcanum.api.Affected.Objects(Objects.Bound("exiled")), arcanum.api.Duration.EndOfTurn))),
    )

    // CR 105.2c (colorless), 406.1 (exile), 608.2h: "its power" is the exiled creature's as it last existed on the battlefield, not
    // the spell's (audit)
    @Test
    fun infernalReckoning() = card(
        name = "Hellfire Tally", cost = "{B}", type = "Instant",
        text = "Exile target colorless creature. You gain life equal to its power.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile, postBind = "exiled"),
            Step.Do(Effect.GainLife(Players.You, Value.Of(NumericProperty.Power, target("creature"), Combine.Single))),
            targets = listOf(slot("creature", and(ObjectFilter.Colorless, creature)))),
    )

    // CR 608.2h: the same rule after a destruction (Chastise's wording): the destroyed creature's power as it last existed, not this
    // spell's (it read Objects.Self before)
    @Test
    fun destroyThenGainLifeEqualToItsPower() = card(
        name = "Repentant Rebuke", cost = "{3}{W}", type = "Instant",
        text = "Destroy target attacking creature. You gain life equal to its power.",
    ) parsesTo abilities(
        spell(Step.Do(Effect.Destroy(target("creature"), postBind = "destroyed")),
            Step.Do(Effect.GainLife(Players.You, Value.Of(NumericProperty.Power, target("creature"), Combine.Single))),
            targets = listOf(slot("creature", and(attacking, creature)))),
    )

    // CR 202.3 (mana value exactly 1), 406.1
    @Test
    fun isolate() = card(
        name = "Sequester Rite", cost = "{W}", type = "Instant",
        text = "Exile target permanent with mana value 1.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", and(permanentFilter, manaValue(Comparison.Equal, 1))))),
    )

    // CR 701.21a (sacrifice this as a cost), 404.1 (a player's graveyard), 115.1 (target player)
    @Test
    fun remorsefulCleric() = card(
        name = "Penitent Acolyte", cost = "{1}{W}", type = "Creature — Spirit Cleric", pt = "2/1",
        text = """
            Flying
            Sacrifice this creature: Exile target player's graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(sacrificeSelf),
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Exile),
            targets = listOf(targetPlayer)),
    )

    // CR 110.2a (under your control), 400.7 (a new object), 611.2e + 205.1b + 105.3: it is a black Zombie as it enters, in addition to
    // its other colors and creature types (SetTypes adds a subtype unless replaceSubtypes; audit false alarm)
    @Test
    fun riseFromTheGrave() = card(
        name = "Raised from Dust", cost = "{4}{B}", type = "Sorcery",
        text = "Put target creature card from a graveyard onto the battlefield under your control. That creature is a black Zombie in addition to its other colors and types.",
    ) parsesTo abilities(
        spell(Step.Do(Effect.Move(target("card"), Destination(Zone.Battlefield, controller = Players.You, entersAs = listOf(
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Black)), add = true),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie")))))))),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 603.6a (enters trigger), 400.3 (to your hand), 115.1
    @Test
    fun trustyPackbeast() = card(
        name = "Loyal Pack Mule", cost = "{2}{W}", type = "Creature — Beast", pt = "2/3",
        text = "When this creature enters, return target artifact card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(artifact)))),
    )

    // CR 702.17 (reach), 113.6m (works in the graveyard), 602.5b (activate only if), 205.3j (Vivien is a planeswalker type)
    @Test
    fun viviensJaguar() = card(
        name = "Vivien's Stalkcat", cost = "{2}{G}", type = "Creature — Cat Spirit", pt = "3/2",
        text = """
            Reach (This creature can block creatures with flying.)
            {2}{G}: Return this card from your graveyard to your hand. Activate only if you control a Vivien planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        activated(cost(mana("{2}{G}")), move(Objects.Self, Zone.Hand),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You,
                condition = Condition.Exists(and(sub("Vivien"), ObjectFilter.Type(CardType.Planeswalker), you), atLeast = 1)),
            functionsIn = listOf(Zone.Graveyard)),
    )
}
