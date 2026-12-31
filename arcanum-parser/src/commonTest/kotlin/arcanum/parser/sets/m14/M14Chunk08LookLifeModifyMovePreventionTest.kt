package arcanum.parser.sets.m14

import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 08: looking at the top card, losing life, the Sliver lords, returning cards, attacking if able and prevention. */
class M14Chunk08LookLifeModifyMovePreventionTest {
    private val topCard = Objects.LibraryCards(Players.You, n(1), fromTop = true)
    private val slivers = Objects.Each(and(sub("Sliver"), creature, you))

    /** Audit (unsure) of the "you may", a false alarm: steps to pay without a cost are optional unless mandatory (played in the engine's test). */
    // CR 503.1a, 608.2d, 701.20e: only you look
    @Test
    fun trailblazeVigil() = card(
        name = "Trailblaze Vigil",
        cost = "{3}{G}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, look at the top card of your library. If it's a land card, you may put it onto the battlefield.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            doing(Effect.LookAt(topCard, players = Players.You, bind = "seen")),
            ifThen(Condition.ObjectMatches(Objects.Bound("seen"), land),
                Step.Pay(cost = null, steps = listOf(move(Objects.Bound("seen"), Zone.Battlefield)), payer = Players.You, mandatory = false, bind = "put"))),
    )

    // CR 602.1a, 119.3
    @Test
    fun marrowGnasher() = card(
        name = "Marrow Gnasher",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "1/3",
        text = "{1}{B}, Sacrifice a creature: Target player loses 1 life and you gain 1 life.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), sacrificeA(creature)), loseLife(1, Players.Target("player")), gainLife(1), targets = listOf(targetPlayer)),
    )

    // CR 401.5 (playing with the top card revealed), 601.3
    @Test
    fun sorrelsStampede() = card(
        name = "Sorrel's Stampede",
        cost = "{5}{G}{G}",
        type = "Creature — Beast",
        pt = "7/7",
        text = """
            Trample
            Play with the top card of your library revealed.
            You may cast creature spells from the top of your library. (Do this only any time you could cast that creature spell. You still pay the spell's costs.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        playerStatic(Mechanic.MayLookAt(topCard, reveal = true)),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You, resultingSpell = creature),
            affects = Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
    )

    // CR 613.4c, 205.3m
    @Test
    fun skirmishSliver() = card(
        name = "Skirmish Sliver",
        cost = "{4}{R}",
        type = "Creature — Sliver",
        pt = "3/3",
        text = "Sliver creatures you control get +2/+0.",
    ) parsesTo abilities(static(pt(2, 0), affects = slivers))

    // CR 613.4c, 205.3m
    @Test
    fun colossusSliver() = card(
        name = "Colossus Sliver",
        cost = "{5}{G}",
        type = "Creature — Sliver",
        pt = "3/3",
        text = "Sliver creatures you control get +3/+3.",
    ) parsesTo abilities(static(pt(3, 3), affects = slivers))

    // CR 613.4c, 205.3m
    @Test
    fun stalkingSliver() = card(
        name = "Stalking Sliver",
        cost = "{1}{G}",
        type = "Creature — Sliver",
        pt = "1/1",
        text = "Sliver creatures you control get +1/+1.",
    ) parsesTo abilities(static(pt(1, 1), affects = slivers))

    // CR 613.4c, 205.3m
    @Test
    fun platebackSliver() = card(
        name = "Plateback Sliver",
        cost = "{2}{W}",
        type = "Creature — Sliver",
        pt = "2/2",
        text = "Sliver creatures you control get +0/+1.",
    ) parsesTo abilities(static(pt(0, 1), affects = slivers))

    // CR 103.4 (starting life total), 508.1, 603.2c: one trigger for the attack; every attacking creature counts, whoever controls it
    @Test
    fun roadOfValiance() = card(
        name = "Road of Valiance",
        cost = "{2}{W}",
        type = "Enchantment",
        text = """
            As long as your life total is greater than or equal to your starting life total, creatures you control get +1/+1.
            Whenever one or more creatures you control attack, you gain life equal to the number of attacking creatures.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(creatureYouControl),
            condition = Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast, Value.StartingLife(Players.You))),
        triggered(Trigger.On(EventPattern.Attack(creatureYouControl), oneOrMore = true),
            doing(Effect.GainLife(Players.You, count(and(attacking, creature))))),
    )

    // CR 611.3a, 613.1f, 613.4c
    @Test
    fun groveboundTitan() = card(
        name = "Grovebound Titan",
        cost = "{3}{G}{G}",
        type = "Creature — Elemental",
        pt = "4/4",
        text = "As long as you control eight or more lands, this creature gets +4/+4 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        static(pt(4, 4), has(Keyword.Trample), condition = Condition.Exists(and(land, you), atLeast = 8)),
    )

    // CR 603.5, 603.3d
    @Test
    fun runeWeaverAdept() = card(
        name = "Rune Weaver Adept",
        cost = "{2}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "When this creature enters, you may return target enchantment card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), Players.You), targets = listOf(slot("card", inYourGraveyard(enchantment)))),
    )

    // CR 602.1a, 601.2c
    @Test
    fun carrionPorter() = card(
        name = "Carrion Porter",
        cost = "{1}{B}",
        type = "Creature — Human Rogue",
        pt = "2/1",
        text = "{2}{B}, Sacrifice this creature: Return target creature card from your graveyard to your hand.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{B}"), sacrificeSelf), move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 118.12, 603.10a, 400.7: "it" is the card in the graveyard; its owner, not its last controller, gets it
    @Test
    fun stubbornRemains() = card(
        name = "Stubborn Remains",
        cost = "{B}",
        type = "Creature — Skeleton Warrior",
        pt = "1/1",
        text = "When this creature dies, you may pay {1}{B}. If you do, return it to the battlefield tapped under its owner's control.",
    ) parsesTo abilities(
        triggered(diesSelf,
            Step.Pay(manaCost("{1}{B}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.Move(Objects.EventObject(EventRole.After),
                Destination(Zone.Battlefield, tapped = true, controller = Players.OwnerOf(Objects.EventObject(EventRole.After))))))),
    )

    // CR 601.2c, 608.2c
    @Test
    fun foulResurgence() = card(
        name = "Foul Resurgence",
        cost = "{B}",
        type = "Instant",
        text = "Exile target creature card from a graveyard. Create a 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Exile, postBind = "exiled"), create(creatureToken("Zombie", listOf(Color.Black), 2, 2)),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 508.1d, 201.4
    @Test
    fun blunderingHornbeast() = card(
        name = "Blundering Hornbeast",
        cost = "{2}{R}{R}",
        type = "Creature — Beast",
        pt = "5/3",
        text = "This creature attacks each combat if able unless you control a creature named Hornbeast Drover.",
    ) parsesTo abilities(
        static(Mechanic.MustAttack(),
            condition = Condition.Not(Condition.Exists(and(creature, ObjectFilter.Named("Hornbeast Drover"), you), atLeast = 1))),
    )

    // CR 615.1a
    @Test
    fun seraphOfTheShieldWall() = card(
        name = "Seraph of the Shield Wall",
        cost = "{3}{W}",
        type = "Creature — Angel",
        pt = "3/3",
        text = """
            Flying
            Prevent all combat damage that would be dealt to this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), combat = true))),
    )
}
