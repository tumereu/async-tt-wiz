package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 11: losing life, power and toughness bonuses, moving cards. */
class OriChunk11LifeModifyMoveTest {
    // ---- Losing life

    // CR 603.6a, 119.3
    @Test
    fun gorgingBloodmoth() = card(
        name = "Gorging Bloodmoth",
        cost = "{4}{B}",
        type = "Creature — Vampire",
        pt = "3/2",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            When this creature enters, each player loses 2 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, loseLife(2, Players.Each(PlayerFilter.Any))),
    )

    // CR 603.6a, 608.2h: Elves of any card type, counted as it resolves
    @Test
    fun shamanOfTheBrambleChoir() = card(
        name = "Shaman of the Bramble Choir",
        cost = "{1}{B}{G}",
        type = "Creature — Elf Shaman",
        pt = "3/2",
        text = "When this creature enters, target opponent loses life equal to the number of Elves you control.",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.LoseLife(Players.Target("opponent"), count(and(sub("Elf"), you)))), targets = listOf(targetOpponent)),
    )

    // ---- Power and toughness

    // CR 611.3a, 613.4c, 702.15a: one condition for both
    @Test
    fun shrinebloodKnight() = card(
        name = "Shrineblood Knight",
        cost = "{1}{W}{B}",
        type = "Creature — Vampire Knight",
        pt = "3/2",
        text = "As long as you control an enchantment, this creature gets +1/+1 and has lifelink. (Damage dealt by this creature also causes you to gain that much life.)",
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Lifelink), condition = Condition.Exists(and(enchantment, you), 1)),
    )

    // CR 613.4c
    @Test
    fun foremanOfTheBrassworks() = card(
        name = "Foreman of the Brassworks",
        cost = "{3}",
        type = "Artifact Creature — Construct",
        pt = "2/3",
        text = "Other artifact creatures you control get +1/+1.",
    ) parsesTo abilities(static(pt(1, 1), affects = Objects.Each(and(another, artifact, creature, you))))

    // CR 613.4c, 508.1m, 608.2h
    @Test
    fun maerwynnGoldboughThane() = card(
        name = "Maerwynn, Goldbough Thane",
        cost = "{2}{G}{G}",
        type = "Legendary Creature — Elf Warrior",
        pt = "3/4",
        text = """
            Reach (This creature can block creatures with flying.)
            Other Elf creatures you control get +1/+1.
            Whenever Maerwynn attacks, you gain 1 life for each attacking Elf you control.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Elf"), creature, you))),
        triggered(attacksSelf, doing(Effect.GainLife(Players.You, count(and(attacking, sub("Elf"), you))))),
    )

    // CR 611.3a, 613.4c, 702.7a
    @Test
    fun bristlebackTusker() = card(
        name = "Bristleback Tusker",
        cost = "{4}{R}",
        type = "Creature — Boar",
        pt = "3/3",
        text = "During your turn, this creature gets +2/+0 and has first strike. (It deals combat damage before creatures without first strike.)",
    ) parsesTo abilities(static(pt(2, 0), has(Keyword.FirstStrike), condition = Condition.YourTurn))

    // CR 702.8a, 613.4c
    @Test
    fun stormclapDrakeling() = card(
        name = "Stormclap Drakeling",
        cost = "{2}{W}{U}",
        type = "Creature — Drake",
        pt = "2/3",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Flying
            Other creatures you control with flying get +1/+1.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        static(pt(1, 1), affects = Objects.Each(and(another, creature, you, kw(Keyword.Flying.kind)))),
    )

    // CR 613.4c, 201.2
    @Test
    fun timberlinePackwolf() = card(
        name = "Timberline Packwolf",
        cost = "{1}{G}",
        type = "Creature — Wolf",
        pt = "2/2",
        text = "This creature gets +1/+1 for each other creature you control named Timberline Packwolf.",
    ) parsesTo abilities(
        count(and(another, creature, you, ObjectFilter.Named("Timberline Packwolf"))).let { static(Mechanic.ModifyPowerToughness(it, it)) },
    )

    // CR 613.4c, 508.1k
    @Test
    fun hornOfTheVanguard() = card(
        name = "Horn of the Vanguard",
        cost = "{3}",
        type = "Artifact",
        text = "Attacking creatures you control get +1/+0.",
    ) parsesTo abilities(static(pt(1, 0), affects = Objects.Each(and(attacking, creature, you))))

    // ---- Moving cards

    // CR 603.6a, 115.1
    @Test
    fun veilmender() = card(
        name = "Veilmender",
        cost = "{2}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "When this creature enters, you may return target enchantment card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), Players.You), targets = listOf(slot("card", inYourGraveyard(enchantment)))),
    )

    // CR 701.24a, 121.1, 725.1: every hand and graveyard, every player's draw; the turn ends only on your own turn
    @Test
    fun unmakingOfDays() = card(
        name = "Unmaking of Days",
        cost = "{2}{U}",
        type = "Sorcery",
        text = """
            Each player shuffles their hand and graveyard into their library, then draws seven cards. If it's your turn, end the turn. (Exile all spells and abilities from the stack, including this card. Discard down to your maximum hand size. Damage wears off, and "this turn" and "until end of turn" effects end.)
        """,
    ) parsesTo abilities(
        spell(
            move(Objects.Each(or(inZone(Zone.Hand), inZone(Zone.Graveyard))), Zone.Library),
            doing(Effect.Shuffle(Players.Each(PlayerFilter.Any))),
            draw(7, Players.Each(PlayerFilter.Any)),
            ifThen(Condition.YourTurn, doing(Effect.EndTurn)),
        ),
    )

    // CR 107.3a, 202.3, 400.3: untargeted, everybody's and your own
    @Test
    fun recedingTide() = card(
        name = "Receding Tide",
        cost = "{X}{U}{U}",
        type = "Sorcery",
        text = "Return all nonland permanents with mana value X or less to their owners' hands.",
    ) parsesTo abilities(
        spell(
            move(Objects.Each(and(nonland, permanentFilter, ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced("X")))), Zone.Hand),
            announced = listOf("X"),
        ),
    )

    // CR 603.4 (checked as it triggers and as it resolves), 610.3: the creature that dealt the damage
    @Test
    fun corvaneOathboundJailer() = card(
        name = "Corvane, Oathbound Jailer",
        cost = "{3}{W}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "4/4",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Whenever a creature deals combat damage to you, if Corvane entered this turn, exile that creature until Corvane leaves the battlefield. (That creature returns under its owner's control.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(on(EventPattern.Damage(creature, RecipientFilter(players = PlayerFilter.You), combat = true)),
            doing(Effect.Move(Objects.EventObject(EventRole.Source), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Battlefield)))),
    )

    // CR 115.6, 400.3
    @Test
    fun castIntoNothing() = card(
        name = "Cast into Nothing",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Return up to two target creatures to their owners' hands.",
    ) parsesTo abilities(spell(move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creature, min = 0, max = 2))))

    // CR 603.6a, 614.1a, 700.4: one target of three card types
    @Test
    fun stitchedRagman() = card(
        name = "Stitched Ragman",
        cost = "{3}{U}{B}",
        type = "Creature — Zombie",
        pt = "3/2",
        text = """
            When this creature enters, return target instant, sorcery, or creature card from your graveyard to your hand.
            If this creature would die, exile it instead.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery, creature))))),
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
    )

    // CR 115.1, 401.1: any card, on top
    @Test
    fun gatherBack() = card(
        name = "Gather Back",
        cost = "{G}",
        type = "Instant",
        text = "Put target card from your graveyard on top of your library.",
    ) parsesTo abilities(spell(move(target("card"), Zone.Library, position = 0), targets = listOf(slot("card", inYourGraveyard(cardFilter)))))
}
