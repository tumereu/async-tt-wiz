package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

class M21Chunk03aEffectsTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val eot = Duration.EndOfTurn
    private fun diedThisTurn(filter: ObjectFilter) =
        Value.EventsThisTurn(EventPattern.ZoneChange(filter, from = Zone.Battlefield, to = Zone.Graveyard), Measure.Objects)

    // CR 508.1c (can't attack unless), 700.4 (died: put into a graveyard from the battlefield), 111.10a (Treasure), 603.10a (a token
    // judged as it last existed on the battlefield)
    @Test
    fun vorrakTheAshHoarder() = card(
        name = "Vorrak, the Ash Hoarder",
        cost = "{2}{R}",
        type = "Legendary Creature — Dragon",
        pt = "5/4",
        text = """
            Flying
            Vorrak can't attack unless you control four or more artifacts.
            At the beginning of your end step, create a Treasure token for each nontoken creature that died this turn. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(and(artifact, you), atLeast = 4))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), createTreasure(diedThisTurn(and(not(token), creature)))),
    )

    // CR 106.1 (mana for each), 115.4 (target player or planeswalker), 120.3 (damage equal to its power as the ability resolves, 608.2h)
    @Test
    fun mossboundRavager() = card(
        name = "Mossbound Ravager",
        cost = "{2}{R}{G}",
        type = "Creature — Elemental Druid",
        pt = "4/3",
        text = """
            {T}: Add {G} for each creature with power 4 or greater you control.
            {7}{R}: This creature deals damage equal to its power to target player or planeswalker.
        """,
    ) parsesTo abilities(
        activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}")!!,
            times = count(and(creature, power(Comparison.AtLeast, 4), you)))), Players.You))),
        activated(cost(mana("{7}{R}")), damage(Value.Of(NumericProperty.Power, Objects.Self, Combine.Single), Recipients(target = "player or planeswalker")),
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1)))),
    )

    // CR 107.1a (rounded up each time), 608.2c (in order: the life after the draw), 121.1
    @Test
    fun gazeIntoTheHollowDeep() = card(
        name = "Gaze into the Hollow Deep",
        cost = "{4}{B}{B}{B}",
        type = "Sorcery",
        text = "Target player draws cards equal to half the number of cards in their library and loses half their life. Round up each time.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Draw(Players.Target("player"), Value.Half(Value.Count(Objects.Each(and(inZone(Zone.Library),
                ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))))), roundUp = true))),
            doing(Effect.LoseLife(Players.Target("player"), Value.Half(Value.LifeOf(Players.Target("player")), roundUp = true))),
            targets = listOf(targetPlayer)),
    )

    // CR 606.3 (loyalty abilities), 107.3 (X of a loyalty cost), 105.2c (one or more colors: not colorless), 406.2, 701.23 (no search here)
    @Test
    fun ulgrathThePaleWyrm() = card(
        name = "Ulgrath, the Pale Wyrm",
        cost = "{8}",
        type = "Legendary Planeswalker — Ugin",
        loyalty = "7",
        text = """
            [+2]: Ulgrath deals 3 damage to any target.
            [−X]: Exile each permanent with mana value X or less that's one or more colors.
            [−10]: You gain 7 life, draw seven cards, then put up to seven permanent cards from your hand onto the battlefield.
        """,
    ) parsesTo abilities(
        loyalty(2, damage(3, toAny), targets = listOf(anyTarget)),
        Ability.Activated(cost(CostPart.Loyalty(Value.Times(Value.Announced("X"), -1))), Instructions(
            steps = listOf(move(Objects.Each(and(permanentFilter, ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced("X")), not(ObjectFilter.Colorless))),
                Zone.Exile)),
            announced = listOf("X")), anyTime),
        loyalty(-10, gainLife(7), draw(7),
            Step.Choose(Choice.Objects(and(permanentCard, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(7)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield)),
    )

    // CR 509.1c (must be blocked if able), 700.4 (each creature that died this turn, this one included), 603.10a
    @Test
    fun boughProwler() = card(
        name = "Bough Prowler",
        cost = "{3}{G}",
        type = "Creature — Cat",
        pt = "4/2",
        text = """
            This creature must be blocked if able.
            When this creature dies, you gain 1 life for each creature that died this turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.MustBeBlocked),
        triggered(diesSelf, doing(Effect.GainLife(Players.You, diedThisTurn(creature)))),
    )

    // CR 702.16 (protection from a color), 608.2c ("it" is the target the counter was put on)
    @Test
    fun standOfResilience() = card(
        name = "Stand of Resilience",
        cost = "{1}{W}",
        type = "Instant",
        text = "Put a +1/+1 counter on target creature you control. It gains protection from the color of your choice until end of turn. (It can't be blocked, targeted, dealt damage, enchanted, or equipped by anything of that color.)",
    ) parsesTo abilities(
        spell(
            counters(target("creature")),
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))))),
                Affected.Objects(target("creature")), eot)),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 614.12, 607.2d (the name chosen as it entered), 702.16k (a player with protection)
    @Test
    fun etchedWardCircle() = card(
        name = "Etched Ward Circle",
        cost = "{W}{W}",
        type = "Enchantment",
        text = """
            As this enchantment enters, choose a card name.
            You have protection from the chosen card name. (You can't be targeted, dealt damage, or enchanted by anything with that name.)
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.CardName(ObjectFilter.Any), bind = "name", chooser = Players.You, remember = true),
        ))))),
        Ability.Static(listOf(Mechanic.GainAbilities(listOf(Keyword.Protection(ObjectFilter.RememberedName("name"))))), affects = Affected.Players(Players.You)),
    )

    // CR 509.3d (becomes blocked by a creature: once per blocker), 608.2h (its controller as it last existed if it left)
    @Test
    fun murkTiller() = card(
        name = "Murk Tiller",
        cost = "{5}{B}{B}",
        type = "Creature — Horror",
        pt = "8/6",
        text = "Whenever this creature becomes blocked by a creature, that creature's controller loses 2 life and you gain 2 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), creature, perBlocker = true)),
            doing(Effect.LoseLife(Players.ControllerOf(Objects.EventObject(EventRole.OtherCombatant)), n(2))), gainLife(2)),
    )
}
