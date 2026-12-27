package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 01: megamorph (CR 702.37b), part 1. */
class DtkChunk01MegamorphTest {
    private fun returned(faceDown: Boolean): Step =
        doing(Effect.Move(Objects.Self, Destination(Zone.Battlefield, faceDown = faceDown), postBind = "returned"))

    /** "When this creature is turned face up, put a +1/+1 counter on each other Dragon creature you control." */
    private val counterOnEachOtherDragon: Ability =
        triggered(turnedFaceUpSelf, counters(Objects.Each(and(another, sub("Dragon"), creature, you))))

    // CR 702.37b, 603.6: a trigger that works in the graveyard; 608.2d: face up or face down is chosen as it resolves
    @Test
    fun fogscaleHunter() = card(
        name = "Fogscale Hunter",
        cost = "{1}{G}{G}",
        type = "Creature — Dinosaur Beast",
        pt = "3/3",
        text = """
            Deathtouch
            Whenever a permanent you control is turned face up, you may return this card from your graveyard to the battlefield face up or face down.
            Megamorph {4}{G} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(on(EventPattern.TurnedFaceUp(and(permanentFilter, you))),
            Step.May(listOf(
                Step.Choose(Choice.Option(listOf("face up", "face down")), bind = "face", chooser = Players.You),
                ifThen(Condition.Chose("face", "face up"), returned(faceDown = false), otherwise = listOf(returned(faceDown = true))),
            ), player = Players.You),
            functionsIn = listOf(Zone.Graveyard)),
        megamorph("{4}{G}"),
    )

    // CR 708.2a, 708.3: returned face down; 400.7: the card exiled, under its owner's control
    @Test
    fun tidebreakShifter() = card(
        name = "Tidebreak Shifter",
        cost = "{U}{U}{U}",
        type = "Creature — Elemental",
        pt = "3/3",
        text = """
            {U}: Exile this creature, then return it to the battlefield face down under its owner's control.
            {1}: This creature gets +1/-1 or -1/+1 until end of turn.
            Megamorph {4}{U} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        activated(manaCost("{U}"),
            move(Objects.Self, Zone.Exile, postBind = "exiled"),
            doing(Effect.Move(Objects.Bound("exiled"),
                Destination(Zone.Battlefield, faceDown = true, controller = Players.OwnerOf(Objects.Bound("exiled")))))),
        activated(manaCost("{1}"),
            Step.Choose(Choice.Option(listOf("+1/-1", "-1/+1")), bind = "pt", chooser = Players.You),
            ifThen(Condition.Chose("pt", "+1/-1"), pump(Objects.Self, 1, -1), otherwise = listOf(pump(Objects.Self, -1, 1)))),
        megamorph("{4}{U}"),
    )

    // CR 509.1b: a restriction on blockers with greater power
    @Test
    fun coilfangAssassin() = card(
        name = "Coilfang Assassin",
        cost = "{1}{B}",
        type = "Creature — Human Assassin",
        pt = "2/1",
        text = """
            Creatures with power greater than this creature's power can't block it.
            Megamorph {2}{B} $MEGAMORPH_TEXT
            When this creature is turned face up, destroy target creature with power 3 or less an opponent controls.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, ObjectFilter.Power(Comparison.Greater, power(Objects.Self))))),
        megamorph("{2}{B}"),
        triggered(turnedFaceUpSelf, destroy(target("creature")),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 3), opponents)))),
    )

    // CR 702.37b, 122.1
    @Test
    fun mirewingDragon() = card(
        name = "Mirewing Dragon",
        cost = "{5}{B}",
        type = "Creature — Dragon",
        pt = "3/3",
        text = """
            Flying, deathtouch
            Megamorph {5}{B}{B} $MEGAMORPH_TEXT
            When this creature is turned face up, put a +1/+1 counter on each other Dragon creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Deathtouch,
        megamorph("{5}{B}{B}"),
        counterOnEachOtherDragon,
    )

    // CR 702.17b, 702.37b
    @Test
    fun canopyBowhound() = card(
        name = "Canopy Bowhound",
        cost = "{2}{G}{G}",
        type = "Creature — Dog Archer",
        pt = "3/4",
        text = """
            Reach (This creature can block creatures with flying.)
            Megamorph {5}{G} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        megamorph("{5}{G}"),
    )

    // CR 702.37b, 701.8a
    @Test
    fun tundraSurvivalist() = card(
        name = "Tundra Survivalist",
        cost = "{1}{G}",
        type = "Creature — Dog Shaman",
        pt = "2/1",
        text = """
            Megamorph {1}{G} $MEGAMORPH_TEXT
            When this creature is turned face up, destroy target artifact or enchantment an opponent controls.
        """,
    ) parsesTo abilities(
        megamorph("{1}{G}"),
        triggered(turnedFaceUpSelf, destroy(target("permanent")),
            targets = listOf(slot("permanent", and(or(artifact, enchantment), opponents)))),
    )

    // CR 115.4: any target
    @Test
    fun cinderIfrit() = card(
        name = "Cinder Ifrit",
        cost = "{3}{R}",
        type = "Creature — Efreet Shaman",
        pt = "5/1",
        text = """
            Megamorph {2}{R} $MEGAMORPH_TEXT
            When this creature is turned face up, it deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        megamorph("{2}{R}"),
        triggered(turnedFaceUpSelf, damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 702.4b, 702.37b
    @Test
    fun skyglintStriker() = card(
        name = "Skyglint Striker",
        cost = "{1}{W}{W}",
        type = "Creature — Bird Warrior",
        pt = "1/1",
        text = """
            Flying
            Double strike (This creature deals both first-strike and regular combat damage.)
            Megamorph {4}{W} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.DoubleStrike,
        megamorph("{4}{W}"),
    )

    // CR 702.11b, 702.37b
    @Test
    fun chimewingDragon() = card(
        name = "Chimewing Dragon",
        cost = "{5}{U}",
        type = "Creature — Dragon",
        pt = "3/3",
        text = """
            Flying, hexproof
            Megamorph {5}{U}{U} $MEGAMORPH_TEXT
            When this creature is turned face up, put a +1/+1 counter on each other Dragon creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Hexproof,
        megamorph("{5}{U}{U}"),
        counterOnEachOtherDragon,
    )

    // CR 509.1b; 404.2: any card of your graveyard
    @Test
    fun trailWarden() = card(
        name = "Trail Warden",
        cost = "{1}{G}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            Creatures with power less than this creature's power can't block it.
            Megamorph {1}{G} $MEGAMORPH_TEXT
            When this creature is turned face up, return target card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, ObjectFilter.Power(Comparison.Less, power(Objects.Self))))),
        megamorph("{1}{G}"),
        triggered(turnedFaceUpSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(cardFilter)))),
    )

    // CR 702.3b, 702.37b
    @Test
    fun fathomNemesis() = card(
        name = "Fathom Nemesis",
        cost = "{5}{U}",
        type = "Creature — Serpent",
        pt = "6/5",
        text = """
            Defender
            Megamorph {6}{U} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        megamorph("{6}{U}"),
    )

    // CR 702.37b; 115.1: another target creature
    @Test
    fun aegisPackmate() = card(
        name = "Aegis Packmate",
        cost = "{1}{G}",
        type = "Creature — Human Soldier",
        pt = "2/1",
        text = """
            Megamorph {3}{G} $MEGAMORPH_TEXT
            When this creature is turned face up, put a +1/+1 counter on another target creature you control.
        """,
    ) parsesTo abilities(
        megamorph("{3}{G}"),
        triggered(turnedFaceUpSelf, counters(target("creature")),
            targets = listOf(slot("creature", and(another, creatureYouControl)))),
    )

    // CR 509.1b, 702.37b
    @Test
    fun sewerNewt() = card(
        name = "Sewer Newt",
        cost = "{U}",
        type = "Creature — Salamander",
        pt = "1/1",
        text = """
            This creature can't be blocked.
            Megamorph {U} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked),
        megamorph("{U}"),
    )

    // CR 702.19b, 702.37b
    @Test
    fun thornwingDragon() = card(
        name = "Thornwing Dragon",
        cost = "{5}{G}",
        type = "Creature — Dragon",
        pt = "3/3",
        text = """
            Flying, trample
            Megamorph {5}{G}{G} $MEGAMORPH_TEXT
            When this creature is turned face up, put a +1/+1 counter on each other Dragon creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        megamorph("{5}{G}{G}"),
        counterOnEachOtherDragon,
    )

    // CR 702.15b, 702.37b
    @Test
    fun maskedWyrmbane() = card(
        name = "Masked Wyrmbane",
        cost = "{1}{W}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            Lifelink
            Megamorph {2}{W} $MEGAMORPH_TEXT
            When this creature is turned face up, destroy target creature with power 4 or greater an opponent controls.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        megamorph("{2}{W}"),
        triggered(turnedFaceUpSelf, destroy(target("creature")),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4), opponents)))),
    )
}
