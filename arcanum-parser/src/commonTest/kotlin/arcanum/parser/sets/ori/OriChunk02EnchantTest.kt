package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 02: Auras (CR 303.4, 702.5), and three spells of other sets whose wordings chunk 01 made readable. */
class OriChunk02EnchantTest {
    private fun aura(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Enchantment — Aura", text = text)

    // CR 509.1b: a blocking restriction on the enchanted creature; 603.6a
    @Test
    fun cloudstepGait() = aura("Cloudstep Gait", "{1}{U}", """
        Enchant creature
        When this Aura enters, draw a card.
        Enchanted creature has flying. (It can't be blocked except by creatures with flying or reach.)
        Enchanted creature can block only creatures with flying.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, draw(1)),
        static(has(Keyword.Flying), affects = enchanted),
        static(Mechanic.CanBlockOnly(and(creature, kw(Keyword.Flying.kind))), affects = enchanted),
    )

    // CR 509.1b: beside other rules of a group of creatures
    @Test
    fun loftyWardens() = card(
        name = "Lofty Wardens",
        cost = "{2}{W}",
        type = "Enchantment",
        text = "Creatures you control have flying and can block only creatures with flying.",
    ) parsesTo abilities(
        static(has(Keyword.Flying), Mechanic.CanBlockOnly(and(creature, kw(Keyword.Flying.kind))), affects = Objects.Each(creatureYouControl)),
    )

    // CR 603.4 (an intervening "if"), 701.21a
    @Test
    fun moonmadFervor() = aura("Moonmad Fervor", "{1}{R}", """
        Enchant creature
        Enchanted creature gets +3/+2 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        At the beginning of each upkeep, if a player cast two or more spells last turn, sacrifice this Aura.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(3, 2), has(Keyword.Trample), affects = enchanted),
        triggered(eachUpkeep, sacrificeIt, interveningIf = aPlayerCastTwoLastTurn),
    )

    // CR 502.3
    @Test
    fun smotheringDread() = aura("Smothering Dread", "{1}{U}{U}", """
        Enchant creature
        When this Aura enters, tap enchanted creature.
        Enchanted creature doesn't untap during its controller's untap step.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 613.1f: the granted ability is the creature's own, so "other" is other than that creature; 701.19a
    @Test
    fun bloodboundSanctity() = aura("Bloodbound Sanctity", "{2}{B}{B}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has flying and "Sacrifice two other creatures: Regenerate this creature." (The next time the creature would be destroyed this turn, instead tap it, remove it from combat, and heal all damage on it.)
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Flying, activated(
            cost(CostPart.Sacrifice(CostObjects.Choose(and(another, creature), count = n(2)))),
            doing(Effect.Action(KeywordAction.Regenerate(Objects.Self))),
        )), affects = enchanted),
    )

    // CR 508.5: the player the creature is attacking; 613.1f
    @Test
    fun hierarchsClutch() = aura("Hierarch's Clutch", "{1}{W}", """
        Enchant creature
        Enchanted creature gets +1/+1 and has "Whenever this creature attacks, tap target creature defending player controls."
    """) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(triggered(attacksSelf, tapIt(target("creature")),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self)))))))), affects = enchanted),
    )

    // CR 508.1d, 702.10a, 701.23a; the Aura's own name (CR 201.5)
    @Test
    fun rampantBloodfever() = aura("Rampant Bloodfever", "{1}{R}", """
        Enchant creature
        Enchanted creature gets +2/+1, has haste, and attacks each combat if able.
        When enchanted creature dies, you may search your library for a card named Rampant Bloodfever, reveal it, put it into your hand, then shuffle.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 1), has(Keyword.Haste), Mechanic.MustAttack(), affects = enchanted),
        triggered(enchantedDies, Step.May(listOf(search(ObjectFilter.Named("Rampant Bloodfever"), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
            player = Players.You)),
    )

    // CR 613.1f, 603.10a
    @Test
    fun hellmarkScars() = aura("Hellmark Scars", "{1}{B}", """
        Enchant creature
        Enchanted creature gets +2/+0 and has "When this creature dies, draw a card."
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 0), has(triggered(diesSelf, draw(1))), affects = enchanted),
    )

    // CR 603.6a, 111.1, 702.20a
    @Test
    fun oathOfTheLance() = aura("Oath of the Lance", "{4}{W}", """
        Enchant creature
        When this Aura enters, create a 2/2 white Knight creature token with vigilance. (Attacking doesn't cause it to tap.)
        Enchanted creature gets +2/+2 and has vigilance.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, create(creatureToken("Knight", listOf(Color.White), 2, 2, listOf(Keyword.Vigilance)))),
        static(pt(2, 2), has(Keyword.Vigilance), affects = enchanted),
    )

    // CR 613.4c, 702.17a
    @Test
    fun silkweaveMantle() = aura("Silkweave Mantle", "{1}{G}", """
        Enchant creature
        Enchanted creature gets +1/+3 and has reach. (It can block creatures with flying.)
    """) parsesTo abilities(
        enchant(creature),
        static(pt(1, 3), has(Keyword.Reach), affects = enchanted),
    )

    // CR 603.10a: "its power" is the creature's as it last existed on the battlefield
    @Test
    fun coronersInquiry() = aura("Coroner's Inquiry", "{1}{W}", """
        Enchant creature you control
        When enchanted creature dies, create X 1/1 white Soldier creature tokens, where X is its power.
    """) parsesTo abilities(
        enchant(creatureYouControl),
        triggered(enchantedDies, create(soldier, power(Objects.EventObject(EventRole.Before)))),
    )

    // CR 508.1c, 509.1b, 602.5: mana abilities included
    @Test
    fun fettersOfSilence() = aura("Fetters of Silence", "{3}{W}", """
        Enchant nonland permanent
        Enchanted permanent can't attack or block, and its activated abilities can't be activated.
    """) parsesTo abilities(
        enchant(and(nonland, permanentFilter)),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
    )

    // CR 613.4c
    @Test
    fun burdenOfTheDepths() = aura("Burden of the Depths", "{3}{B}", """
        Enchant creature
        Enchanted creature gets -3/-2.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(-3, -2), affects = enchanted),
    )

    // ---- Spells of other sets, read since chunk 01's rules

    // CR 107.3a (X), 502.3, 608.2c; the ability word has no rules meaning (207.2c)
    @Test
    fun numbingGale() = card(
        name = "Numbing Gale",
        cost = "{X}{U}",
        type = "Instant",
        text = """
            Tap X target creatures.
            Ferocious — If you control a creature with power 4 or greater, those creatures don't untap during their controllers' next untap steps.
        """,
    ) parsesTo abilities(
        spell(
            tapIt(target("creature")),
            ifThen(Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), atLeast = 1),
                doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                    Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature")))))),
            targets = listOf(TargetSlot("creature", TargetKind.Objects(creature), min = Value.Announced("X"), max = Value.Announced("X"))),
            announced = listOf("X"),
        ),
    )

    // CR 701.23a, 701.24a, 701.22a
    @Test
    fun wayfarersTrek() = card(
        name = "Wayfarer's Trek",
        cost = "{3}{G}",
        type = "Sorcery",
        text = "Search your library for up to two basic land cards, reveal those cards, and put one onto the battlefield tapped and the other into your hand. " +
            "Shuffle, then scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(
            search(basicLand(), max = 2, reveal = true),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("found")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, tapped = true),
            move(Objects.Except(Objects.Bound("found"), Objects.Bound("chosen")), Zone.Hand),
            shuffle,
            scry(1),
        ),
    )

    // CR 614.1c (it enters with the counter), 608.2c
    @Test
    fun verdantExhumation() = card(
        name = "Verdant Exhumation",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = "Return target creature card from your graveyard to the battlefield. " +
            "If {G} was spent to cast this spell, that creature enters with an additional +1/+1 counter on it.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.Compare(Value.ManaSpent(color = Color.Green, of = Objects.Self), Comparison.AtLeast, n(1)),
                doing(Effect.Move(target("card"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(p1p1, n(1)))))),
                otherwise = listOf(move(target("card"), Zone.Battlefield))),
            targets = listOf(slot("card", inYourGraveyard(creature))),
        ),
    )
}
