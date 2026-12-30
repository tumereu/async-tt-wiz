package arcanum.parser.sets.frf

import arcanum.api.Ability
import arcanum.api.AbilityKind
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.CardType
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 08: mana for attackers, costs and cast restrictions, countering, damage, and destroying. */
class FrfChunk08ManaDamageDestroyTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val dragon: ObjectFilter = sub("Dragon")
    private val creatureSlot = slot("creature", creature)

    // CR 106.4, 608.2h (the attackers counted as it resolves), 611.2c: the creatures attacking then keep the ability until end of turn
    @Test
    fun wyrmfury() = card(
        name = "Wyrmfury",
        cost = "{2}{R}",
        type = "Instant",
        text = "Add {R} for each attacking creature you control. Until end of turn, attacking creatures you control gain \"{R}: This creature gets +1/+0 until end of turn.\"",
    ) parsesTo abilities(
        spell(
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}")!!, times = count(and(attacking, creature, you)))), Players.You)),
            gains(Objects.Each(and(attacking, creature, you)), activated(manaCost("{R}"), pump(Objects.Self, 1, 0))),
        ),
    )

    // CR 106.6 (restricted mana), 701.23a
    @Test
    fun storiedBowsmith() = card(
        name = "Storied Bowsmith",
        cost = "{1}{U}",
        type = "Creature — Human Artificer",
        pt = "1/3",
        text = """
            {T}: Add {C}{C}. Spend this mana only to cast artifact spells or activate abilities of artifacts.
            {U}, {T}: Search your library for a card named Lung-Piercer Bow or Vial of Wyrmfire, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}{C}")!!),
            restriction = or(and(spellFilter, artifact), ObjectFilter.AbilityOf(kind = AbilityKind.Activated, source = and(artifact, permanentFilter)))), Players.You))),
        activated(cost(mana("{U}"), tap),
            search(or(ObjectFilter.Named("Lung-Piercer Bow"), ObjectFilter.Named("Vial of Wyrmfire")), reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle),
    )

    // CR 118.8, 601.2b; 701.21a: only a creature you control can be sacrificed, so the cost needn't say so (an audit's doubt, a false alarm: played in
    // FrfChunk08CostsAndLoyaltyScenariosTest)
    @Test
    fun toleratedLosses() = card(
        name = "Tolerated Losses",
        cost = "{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Tolerated Losses deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        spell(damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 509.1b, 601.3 (a permission that holds while the condition does), 113.6
    @Test
    fun mirewaterProwler() = card(
        name = "Mirewater Prowler",
        cost = "{2}{U}",
        type = "Creature — Human Rogue",
        pt = "2/1",
        text = """
            This creature can't block and can't be blocked.
            You may cast this card from your graveyard as long as you control a black or green permanent.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(attackers = ObjectFilter.Any), Mechanic.CantBeBlocked),
        static(Mechanic.MayPlay(Zone.Graveyard, how = PlayKind.Cast, holder = PlayerFilter.You),
            condition = Condition.Exists(and(or(ObjectFilter.OfColor(Color.Black), ObjectFilter.OfColor(Color.Green)), permanentFilter, you), atLeast = 1)),
    )

    // CR 601.3: another spell you cast this turn, whatever became of it (CR 608.2i)
    @Test
    fun chiseledStoneSentries() = card(
        name = "Chiseled Stone Sentries",
        cost = "{3}",
        type = "Artifact Creature — Golem",
        pt = "4/4",
        text = "Cast this spell only if you've cast another spell this turn.",
    ) parsesTo abilities(
        static(Mechanic.CastRestriction(condition = Condition.HappenedThisTurn(
            EventPattern.Cast(not(ObjectFilter.Is(Objects.Self)), PlayerFilter.You), atLeast = 1, measure = Measure.Events))),
    )

    // CR 105.2b (multicolored: two or more colors), 701.6a
    @Test
    fun nullwaveBlast() = card(
        name = "Nullwave Blast",
        cost = "{1}{U}",
        type = "Instant",
        text = "Counter target multicolored spell.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(ObjectFilter.Multicolored, spellFilter)))),
    )

    // CR 601.2c (two targets), 608.2c
    @Test
    fun craftyBlow() = card(
        name = "Crafty Blow",
        cost = "{3}{U}{R}",
        type = "Instant",
        text = """
            Crafty Blow deals 2 damage to target creature and 2 damage to target player or planeswalker.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            atOnce(damage(2, toObjects(target("creature"))), damage(2, Recipients(target = "player or planeswalker"))),
            draw(1),
            targets = listOf(creatureSlot, TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1))),
        ),
    )

    // CR 107.3c, 608.2h: X is counted once, for the damage and the life
    @Test
    fun bitterSustenance() = card(
        name = "Bitter Sustenance",
        cost = "{1}{W}{B}",
        type = "Instant",
        text = "Bitter Sustenance deals X damage to any target and you gain X life, where X is the number of creatures you control.",
    ) parsesTo abilities(
        spell(
            Step.BindValue(count(creatureYouControl), "X"),
            damage(Value.Bound("X"), toAny), doing(Effect.GainLife(Players.You, Value.Bound("X"))),
            targets = listOf(anyTarget),
        ),
    )

    // CR 601.2d, 115.4 ("any number of targets": creatures, players, planeswalkers and battles)
    @Test
    fun skyrocketDisplay() = card(
        name = "Skyrocket Display",
        cost = "{4}{R}",
        type = "Sorcery",
        text = "Skyrocket Display deals 4 damage divided as you choose among any number of targets.",
    ) parsesTo abilities(
        spell(damage(Value.DividedShare, toAny), targets = listOf(anyTarget.copy(min = n(0), max = null, divided = n(4)))),
    )

    // CR 510.2, 608.2h: each creature the damaged player controls as it resolves
    @Test
    fun sparkmawDragon() = card(
        name = "Sparkmaw Dragon",
        cost = "{4}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, it deals 1 damage to each creature that player controls.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer,
            damage(1, toObjects(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer))))))),
    )

    // CR 700.4, 603.10a: "you" is the player who last controlled it
    @Test
    fun ashenEfreet() = card(
        name = "Ashen Efreet",
        cost = "{1}{R}",
        type = "Creature — Efreet Monk",
        pt = "2/2",
        text = "When this creature dies, it deals 2 damage to you.",
    ) parsesTo abilities(
        triggered(diesSelf, damage(2, Recipients(players = Players.You))),
    )

    // CR 606.4, 107.3 (X of a loyalty cost), 105.2 (one or more colors: not colorless), 110.4a (permanent cards)
    @Test
    fun urgothTheGhostWyrm() = card(
        name = "Urgoth, the Ghost Wyrm",
        cost = "{8}",
        type = "Legendary Planeswalker — Ugin",
        loyalty = "7",
        text = """
            [+2]: Urgoth deals 3 damage to any target.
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

    // CR 700.2, 701.8a
    @Test
    fun vergeOfDoom() = card(
        name = "Verge of Doom",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = """
            Choose one —
            • Destroy all Dragon creatures.
            • Destroy all non-Dragon creatures.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(destroy(Objects.Each(and(dragon, creature)))),
            mode(destroy(Objects.Each(and(not(dragon), creature)))),
        ))),
    )

    // CR 700.4, 603.3d
    @Test
    fun wreckscaleDragon() = card(
        name = "Wreckscale Dragon",
        cost = "{4}{G}{G}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            When this creature dies, destroy target noncreature permanent.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf, destroy(target("permanent")), targets = listOf(slot("permanent", and(not(creature), permanentFilter)))),
    )

    // CR 603.5: the target is chosen as it goes on the Stack, whether to destroy it as it resolves
    @Test
    fun pestilentDragon() = card(
        name = "Pestilent Dragon",
        cost = "{4}{B}{B}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            When this creature dies, you may destroy target creature with mana value 3 or less.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf, Step.May(listOf(destroy(target("creature"))), Players.You),
            targets = listOf(slot("creature", and(creature, manaValue(Comparison.AtMost, 3))))),
    )

    // CR 105.2: one or more colors is not colorless (the slot's name is only a label: its filter asks for a creature)
    @Test
    fun graspOfGloom() = card(
        name = "Grasp of Gloom",
        cost = "{4}{B}",
        type = "Instant",
        text = "Destroy target creature that's one or more colors.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", and(creature, not(ObjectFilter.Colorless))))),
    )
}
