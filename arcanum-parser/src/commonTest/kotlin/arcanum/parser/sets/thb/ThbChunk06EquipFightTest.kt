package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The THB Equip and Fight cards (chunk 06a). The invented names carry the oracle text of the real cards. */
class ThbChunk06EquipFightTest {
    private val creatureYouDontControl = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))

    private val deathtouchCreature = and(creature, kw(Keyword.Deathtouch.kind))

    // CR 702.6a (equip), 702.11a (hexproof), 509.3b, 509.3d: once for each deathtouch creature that blocks it or that it blocks; "that
    // creature" is the deathtouch creature, the subject of the trigger (the event's object); "this creature" in the granted ability is the
    // equipped creature (CR 113.6)
    @Test
    fun gorgonGlassBuckler() = card(
        name = "Gorgon-Glass Buckler",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +0/+2 and has hexproof and "Whenever a creature with deathtouch blocks or becomes blocked by this creature, destroy that creature."
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(0, 2), has(Keyword.Hexproof, triggered(Trigger.On(listOf(
            EventPattern.Block(deathtouchCreature, ObjectFilter.Is(Objects.Self), perAttacker = true),
            EventPattern.BecomesBlocked(deathtouchCreature, ObjectFilter.Is(Objects.Self), perBlocker = true))),
            destroy(Objects.EventObject(EventRole.Object)))), affects = equippedCreature),
        equip("{2}"),
    )

    // CR 702.6a; CR 509.1b (can't be blocked); CR 603.7c: "it" in the delayed trigger is the creature that was equipped as the ability was
    // activated (last known information after the Equipment is sacrificed, CR 608.2h)
    @Test
    fun pinionsOfFolly() = card(
        name = "Pinions of Folly",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has flying.
            Sacrifice this Equipment: Equipped creature can't be blocked this turn. Sacrifice it at the beginning of the next end step.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(has(Keyword.Flying), affects = equippedCreature),
        activated(cost(sacrificeSelf),
            Step.Bind(equippedCreature, "equipped"),
            untilEndOfTurn(Objects.Bound("equipped"), Mechanic.CantBeBlocked),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                Instructions(steps = listOf(doing(Effect.Sacrifice(Objects.Bound("equipped"), by = Players.You))))))),
        equip("{1}"),
    )

    // CR 702.6a, 613.4c (+2/+0)
    @Test
    fun giltGladius() = card(
        name = "Gilt Gladius",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 0), affects = equippedCreature),
        equip("{3}"),
    )

    // CR 702.19b (trample), 702.15a (lifelink), 613.1f (losing hexproof and indestructible), 611.2c (the permanents fixed as it resolves)
    @Test
    fun spearOfTheUnderking() = card(
        name = "Spear of the Underking",
        cost = "{1}",
        type = "Legendary Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1 and has trample and lifelink.
            {1}: Permanents your opponents control lose hexproof and indestructible until end of turn.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Trample, Keyword.Lifelink), affects = equippedCreature),
        activated(cost(mana("{1}")), untilEndOfTurn(Objects.Each(and(permanentFilter, opponents)), Mechanic.LoseAbilities(Keyword.Hexproof),
            Mechanic.LoseAbilities(Keyword.Indestructible))),
        equip("{2}"),
    )

    // CR 701.14a (fight), 115.1 (becomes the target of an ability, CR 603.2: an ability of a land you control with that name), 603.5 (you may)
    @Test
    fun labyrinthWardenTaurus() = card(
        name = "Labyrinth-Warden Taurus",
        cost = "{3}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "3/4",
        text = """
            {1}: This creature gets +1/-1 until end of turn.
            Whenever another creature becomes the target of an ability of a land you control named Maze of Skophos, you may have this creature fight that creature. (Each deals damage equal to its power to the other.)
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}")), pump(Objects.Self, 1, -1)),
        triggered(on(EventPattern.BecomesTarget(and(another, creature),
            by = ObjectFilter.AbilityOf(source = and(land, you, ObjectFilter.Named("Maze of Skophos"))))),
            Step.May(listOf(doing(Effect.Fight(Objects.Self, Objects.EventObject(EventRole.Object)))), player = Players.You)),
    )

    // CR 701.14a (fight), 115.4 (up to one target), 603.3d
    @Test
    fun brawlerOfTheHoofBand() = card(
        name = "Brawler of the Hoof-Band",
        cost = "{4}{G}{G}",
        type = "Creature — Centaur Warrior",
        pt = "4/4",
        text = "When this creature enters, it fights up to one target creature you don't control. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Fight(Objects.Self, target("creature"))),
            targets = listOf(slot("creature", creatureYouDontControl, min = 0))),
    )

    // CR 714.2 (chapters), 122.1 (lore counters, counted as the chapter resolves, CR 608.2h), 701.14a (fight)
    @Test
    fun theConquestOfKalliax() = card(
        name = "The Conquest of Kalliax",
        cost = "{2}{R}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after IV.)
            I, II, III — Until end of turn, target creature gains trample and gets +X/+0, where X is the number of lore counters on this Saga.
            IV — Target creature you control fights up to one target creature you don't control. (Each deals damage equal to its power to the other.)
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2, 3), untilEndOfTurn(target("creature"),
            has(Keyword.Trample), Mechanic.ModifyPowerToughness(Value.Of(NumericProperty.Counters(CounterKind.Lore), Objects.Self, Combine.Single), n(0))),
            targets = listOf(slot("creature", creature))),
        chapter(4, doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", creatureYouDontControl, min = 0))),
    )

    // CR 615.1a, 615.5 (prevented, then the counter as part of the same effect), 510.2 (only a creature's combat damage)
    @Test
    fun brassplateHydra() = card(
        name = "Brassplate Hydra",
        cost = "{3}{G}{G}",
        type = "Creature — Hydra",
        pt = "5/5",
        text = "If a creature would deal combat damage to this creature, prevent that damage and put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        static(Mechanic.Prevention(EventPattern.Damage(creature, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), combat = true),
            additional = Instructions(steps = listOf(counters(Objects.Self, 1))), perSource = true)),
    )

    // CR 614.1a, 700.4 (dies), 120.1 (dealt damage by this creature this turn)
    @Test
    fun cinderbrandSeer() = card(
        name = "Cinderbrand Seer",
        cost = "{1}{R}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            {1}{R}: This creature gets +1/+0 until end of turn.
            If a creature dealt damage by this creature this turn would die, exile it instead.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{R}")), pump(Objects.Self, 1, 0)),
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(and(creature,
            ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object)),
            from = Zone.Battlefield, to = Zone.Graveyard), modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
            affects = Affected.Objects(Objects.Self)),
    )

    // CR 603.5, 608.2c ("If you do": the card was put there), 202.3 (its mana value, as it last existed in the graveyard, CR 608.2h)
    @Test
    fun lorekeeperOfTheHoofBand() = card(
        name = "Lorekeeper of the Hoof-Band",
        cost = "{3}{W}",
        type = "Creature — Centaur Advisor",
        pt = "3/4",
        text = "When this creature enters, you may put target enchantment card from your graveyard on top of your library. If you do, you gain life equal to its mana value.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.Pay(steps = listOf(move(target("card"), Zone.Library, position = 0)), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.ManaValue, target("card"), Combine.Single)))),
            targets = listOf(slot("card", inYourGraveyard(enchantment)))),
    )
}
