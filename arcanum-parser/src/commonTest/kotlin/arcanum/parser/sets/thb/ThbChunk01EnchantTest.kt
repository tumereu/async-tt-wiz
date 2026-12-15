package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The THB Auras (chunk 01). The invented names carry the oracle text of the real cards. */
class ThbChunk01EnchantTest {
    private val enchantYours = enchant(and(creature, you))
    private val escapeTwo = { cost: String ->
        Keyword.Escape(Cost(listOf(mana(cost), CostPart.Exile(CostObjects.Choose(and(another, cardFilter), count = n(2)), from = Zone.Graveyard))))
    }

    // CR 702.5a, 303.4, 121.1 (counters as it enters), 614.1c
    @Test
    fun pallOfTheStarved() = card(
        name = "Pall of the Starved",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            This Aura enters with four task counters on it.
            Enchanted creature can't attack or block. It loses all abilities and has "{T}: Remove a task counter from Pall of the Starved. Then if it has no task counters on it, destroy Pall of the Starved."
        """,
    ) parsesTo abilities(
        enchant(creature),
        entersWith(CounterKind.Named("task"), n(4)),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
        static(
            Mechanic.LoseAbilities(),
            has(activated(cost(tap),
                Step.Do(Effect.RemoveCounters(Objects.Granter, CounterKind.Named("task"), n(1))),
                ifThen(Condition.Not(Condition.ObjectMatches(Objects.Granter, ObjectFilter.HasCounter(CounterKind.Named("task"), atLeast = 1))),
                    destroy(Objects.Granter)))),
            affects = enchanted,
        ),
    )

    // CR 702.5a, 121.1, 122.5 (doubling counters), 603.2
    @Test
    fun grovesOfGrowth() = card(
        name = "Groves of Growth",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, put a +1/+1 counter on enchanted creature.
            At the beginning of your upkeep, double the number of +1/+1 counters on enchanted creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, counters(enchanted, 1)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), doing(Effect.Action(KeywordAction.Double(Doubled.Counters(enchanted, p1p1))))),
    )

    // CR 702.5a, 613.1d (card types), 205.1a
    @Test
    fun hallowedOfTheDeep() = card(
        name = "Hallowed of the Deep",
        cost = "{3}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature or enchantment
            Enchanted permanent is an enchantment and loses all other card types. (It still has its abilities, but it's no longer a creature.)
        """,
    ) parsesTo abilities(
        enchant(or(creature, enchantment)),
        static(Mechanic.SetTypes(add = listOf(CardType.Enchantment), replaceTypes = true), affects = enchanted),
    )

    // CR 702.5a, 303.4, 701.8 (discard), 702.15 (lifelink)
    @Test
    fun spiteOfTheLamprey() = card(
        name = "Spite of the Lamprey",
        cost = "{3}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature you control
            When this Aura enters, target opponent discards two cards.
            Enchanted creature has lifelink.
        """,
    ) parsesTo abilities(
        enchantYours,
        triggered(entersSelf, discard(2, Players.Target("opponent")), targets = listOf(targetOpponent)),
        static(has(Keyword.Lifelink), affects = enchanted),
    )

    // CR 702.8a (flash), 702.7a (first strike), 613.4c
    @Test
    fun aspectOfTheSphinx() = card(
        name = "Aspect of the Sphinx",
        cost = "{2}{R}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            When this Aura enters, enchanted creature gains first strike until end of turn.
            Enchanted creature gets +2/+0.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        triggered(entersSelf, gains(enchanted, Keyword.FirstStrike)),
        static(pt(2, 0), affects = enchanted),
    )

    // CR 613.4c, 702.7a, 510.3a, 111.1
    @Test
    fun presenceOfTheOnlooker() = card(
        name = "Presence of the Onlooker",
        cost = "{3}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 and has first strike and "Whenever this creature deals combat damage to a player, create a 1/1 white Human Soldier creature token."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.FirstStrike, triggered(combatDamageToAPlayer, create(creatureToken("Human Soldier", listOf(Color.White), 1, 1)))),
            affects = enchanted),
    )

    // CR 702.5a, 508.1 (can't attack), 509.1 (can't block), 602.1 (activated ability), 406.1 (exile)
    @Test
    fun dreadOfTheIdle() = card(
        name = "Dread of the Idle",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
            {2}{W}: Exile enchanted creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
        activated(cost(mana("{2}{W}")), move(enchanted, Zone.Exile)),
    )

    // CR 702.138a (escape), 702.10a (haste), 613.4c
    @Test
    fun hastenedByEscape() = card(
        name = "Hastened by Escape",
        cost = "{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+0 and has haste.
            Escape—{1}{R}, Exile two other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 0), has(Keyword.Haste), affects = enchanted),
        escapeTwo("{1}{R}"),
    )

    // CR 613.1d, 613.1e, 613.4b (base power and toughness), 613.1f, 205.1a
    @Test
    fun morphToMinnow() = card(
        name = "Morph to Minnow",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature loses all abilities and is a blue Fish with base power and toughness 0/1.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(
            Mechanic.LoseAbilities(),
            Mechanic.SetColors(listOf(ColorRef.Literal(Color.Blue))),
            Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Fish"))), replaceSubtypes = true),
            Mechanic.SetPowerToughness(n(0), n(1)),
            affects = enchanted,
        ),
    )

    // CR 613.4c, 508.1d (attacks each combat if able), 700.4 (dies), 120.3 (damage to a player)
    @Test
    fun dirgeOfDoom() = card(
        name = "Dirge of Doom",
        cost = "{2}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +3/+3 and attacks each combat if able.
            When enchanted creature dies, this Aura deals 3 damage to that creature's controller.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(3, 3), Mechanic.MustAttack(), affects = enchanted),
        triggered(
            on(EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield, to = Zone.Graveyard)),
            damage(3, Recipients(players = Players.ControllerOf(Objects.EventObject(EventRole.Before)))),
        ),
    )

    // CR 702.8a, 613.4c
    @Test
    fun stubbornResolve() = card(
        name = "Stubborn Resolve",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature
            Enchanted creature gets +1/+2.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(pt(1, 2), affects = enchanted),
    )

    // CR 613.1f, 603.2 (the granted trigger), 701.21 (sacrifice)
    @Test
    fun endlessToll() = card(
        name = "Endless Toll",
        cost = "{2}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has "At the beginning of your upkeep, sacrifice a creature."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(
            has(triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                Step.Choose(Choice.Objects(creatureYouControl, min = n(1), max = n(1)), bind = "sacrificed", chooser = Players.You),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))))),
            affects = enchanted,
        ),
    )

    // CR 303.4, 120.3, 613.4c
    @Test
    fun blessingOfTheSunlord() = card(
        name = "Blessing of the Sunlord",
        cost = "{3}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature you control
            When this Aura enters, it deals 4 damage to target creature or planeswalker an opponent controls.
            Enchanted creature gets +1/+1.
        """,
    ) parsesTo abilities(
        enchantYours,
        triggered(entersSelf, damage(4, toObjects(target("permanent"))),
            targets = listOf(slot("permanent", and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents)))),
        static(pt(1, 1), affects = enchanted),
    )

    // CR 613.4c, 700.4 (a permanent put into a graveyard from the battlefield), 111.1
    @Test
    fun cloakOfTheHowl() = card(
        name = "Cloak of the Howl",
        cost = "{3}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +4/+4.
            When this Aura is put into a graveyard from the battlefield, create two 2/2 green Wolf creature tokens.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(4, 4), affects = enchanted),
        triggered(diesSelf, create(creatureToken("Wolf", listOf(Color.Green), 2, 2), count = n(2))),
    )

    // CR 702.8a, 603.10a (leaves-the-battlefield look back), 400.7
    @Test
    fun servantsReturn() = card(
        name = "Servant's Return",
        cost = "{2}{B}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            When enchanted creature dies, return that card to the battlefield under your control.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        triggered(
            on(EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield, to = Zone.Graveyard)),
            move(Objects.EventObject(EventRole.After), Zone.Battlefield, controller = Players.You),
        ),
    )

    // CR 613.4c
    @Test
    fun clutchOfTheDrowned() = card(
        name = "Clutch of the Drowned",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -3/-3.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(-3, -3), affects = enchanted),
    )

    // CR 702.138a, 613.4c
    @Test
    fun scornOfTheMinotaur() = card(
        name = "Scorn of the Minotaur",
        cost = "{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/-1.
            Escape—{2}{B}, Exile two other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, -1), affects = enchanted),
        escapeTwo("{2}{B}"),
    )

    // CR 702.138a, 702.20a (vigilance), 613.4c
    @Test
    fun watchfulEyes() = card(
        name = "Watchful Eyes",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 and has vigilance.
            Escape—{W}, Exile two other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(Keyword.Vigilance), affects = enchanted),
        escapeTwo("{W}"),
    )

    // CR 303.4, 121.1 (draw), 702.19a (trample), 613.4c
    @Test
    fun trainingInTheWilds() = card(
        name = "Training in the Wilds",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature you control
            When this Aura enters, draw a card.
            Enchanted creature gets +1/+0 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        enchantYours,
        triggered(entersSelf, draw(1)),
        static(pt(1, 0), has(Keyword.Trample), affects = enchanted),
    )

    // CR 613.4c, 702.15a, 510.3a, 121.1
    @Test
    fun gazeOfWisdom() = card(
        name = "Gaze of Wisdom",
        cost = "{W}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 and has lifelink and "Whenever this creature deals combat damage to a player, draw a card."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(Keyword.Lifelink, triggered(combatDamageToAPlayer, draw(1))), affects = enchanted),
    )

    // CR 702.8a, 702.11a (hexproof), 613.4c
    @Test
    fun veilOfStarlight() = card(
        name = "Veil of Starlight",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature you control
            When this Aura enters, enchanted creature gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)
            Enchanted creature gets +1/+1.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchantYours,
        triggered(entersSelf, gains(enchanted, Keyword.Hexproof)),
        static(pt(1, 1), affects = enchanted),
    )

    // CR 701.14 (fight), 303.4, 613.4c
    @Test
    fun briarOfTheBrawl() = card(
        name = "Briar of the Brawl",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature you control
            When this Aura enters, enchanted creature fights up to one target creature you don't control. (Each deals damage equal to its power to the other.)
            Enchanted creature gets +0/+2.
        """,
    ) parsesTo abilities(
        enchantYours,
        triggered(entersSelf, Step.Do(Effect.Fight(enchanted, target("creature"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))), min = 0))),
        static(pt(0, 2), affects = enchanted),
    )

    // CR 106.12a (additional mana from a tapped permanent), 605.1b, 602.5d, 701.21a (sacrifice), 111.1
    @Test
    fun havenOfTheWillow() = card(
        name = "Haven of the Willow",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            Whenever enchanted land is tapped for mana, its controller adds an additional {G}.
            {4}{G}, Sacrifice this Aura: Create a 2/2 green Wolf creature token. Activate only during your turn.
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(on(EventPattern.Tap(ObjectFilter.Is(enchanted), forMana = true)),
            Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}")!!)), Players.ControllerOf(Objects.EventObject(EventRole.Object))))),
        Ability.Activated(cost(mana("{4}{G}"), sacrificeSelf),
            Instructions(steps = listOf(create(creatureToken("Wolf", listOf(Color.Green), 2, 2)))),
            ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = Condition.YourTurn)),
    )
}
