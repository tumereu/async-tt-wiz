package arcanum.parser.sets.ktk

import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 06: the rest of the creatures with morph for mana (CR 702.37a). */
class KtkChunk06MorphTwoTest {
    @Test
    fun fenriderKinslayer() = card(
        name = "Fenrider Kinslayer",
        cost = "{3}{B}{B}",
        type = "Creature — Orc Warrior",
        pt = "5/3",
        text = "Morph {4}{B} $MORPH_TEXT",
    ) parsesTo abilities(
        morph("{4}{B}"),
    )

    // CR 611.2c: the creatures you control as it resolves, this one included
    @Test
    fun pearlhandAdept() = card(
        name = "Pearlhand Adept",
        cost = "{1}{W}",
        type = "Creature — Human Monk",
        pt = "2/2",
        text = """
            Morph {3}{W}{W} $MORPH_TEXT
            When this creature is turned face up, creatures you control get +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        morph("{3}{W}{W}"),
        triggered(turnedFaceUpSelf, pump(Objects.Each(creatureYouControl), 2, 2)),
    )

    // CR 115.1: "target creature you control" may be this creature itself
    @Test
    fun cloudveilWeaver() = card(
        name = "Cloudveil Weaver",
        cost = "{3}{U}",
        type = "Creature — Djinn Wizard",
        pt = "3/1",
        text = """
            Flying
            Morph {2}{U} $MORPH_TEXT
            When this creature is turned face up, target creature you control gains hexproof until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        morph("{2}{U}"),
        triggered(turnedFaceUpSelf, gains(target("creature"), Keyword.Hexproof), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 702.3, 702.9
    @Test
    fun cloisterFlock() = card(
        name = "Cloister Flock",
        cost = "{2}{U}",
        type = "Creature — Bird",
        pt = "0/5",
        text = """
            Defender, flying
            Morph {U} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        Keyword.Flying,
        morph("{U}"),
    )

    // CR 509.1b
    @Test
    fun mysticOfTheVeiledPath() = card(
        name = "Mystic of the Veiled Path",
        cost = "{4}{U}",
        type = "Creature — Human Monk",
        pt = "3/2",
        text = """
            This creature can't be blocked.
            Morph {2}{U} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked),
        morph("{2}{U}"),
    )

    // CR 603.2, 608.2c: "that creature" is the one turned face up
    @Test
    fun barkstrideWalker() = card(
        name = "Barkstride Walker",
        cost = "{3}{G}{G}",
        type = "Creature — Elemental",
        pt = "5/5",
        text = """
            Morph {4}{G} $MORPH_TEXT
            Whenever this creature or another creature you control is turned face up, untap that creature.
        """,
    ) parsesTo abilities(
        morph("{4}{G}"),
        triggered(on(EventPattern.TurnedFaceUp(or(ObjectFilter.Is(Objects.Self), and(another, creature, you)))),
            untapIt(Objects.EventObject(EventRole.Object))),
    )

    // CR 603.2: one ability with two events; CR 111.4
    @Test
    fun saddlebackRabble() = card(
        name = "Saddleback Rabble",
        cost = "{3}{R}{W}{B}",
        type = "Creature — Goblin Warrior",
        pt = "2/2",
        text = """
            When this creature enters or is turned face up, create three 1/1 red Goblin creature tokens.
            Morph {2}{R}{W}{B} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        triggered(entersOrTurnedFaceUpSelf, create(creatureToken("Goblin", listOf(Color.Red), 1, 1), n(3))),
        morph("{2}{R}{W}{B}"),
    )

    // CR 106.1: one mana of one of three colours; the trigger adds one of each
    @Test
    fun thornclawMystic() = card(
        name = "Thornclaw Mystic",
        cost = "{1}{G}",
        type = "Creature — Human Shaman",
        pt = "2/1",
        text = """
            {T}: Add {G}, {U}, or {R}.
            Morph {2} $MORPH_TEXT
            When this creature is turned face up, add {G}{U}{R}.
        """,
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1),
            colors = listOf(Color.Green, Color.Blue, Color.Red).map { ColorRef.Literal(it) })), Players.You))),
        morph("{2}"),
        triggered(turnedFaceUpSelf, doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}{U}{R}")!!)), Players.You))),
    )

    @Test
    fun keenEyedHarrier() = card(
        name = "Keen-Eyed Harrier",
        cost = "{4}{W}",
        type = "Creature — Bird Warrior",
        pt = "1/5",
        text = """
            Flying
            Morph {3}{W} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        morph("{3}{W}"),
    )

    @Test
    fun marshscaleArcher() = card(
        name = "Marshscale Archer",
        cost = "{4}{G}",
        type = "Creature — Snake Archer",
        pt = "2/5",
        text = """
            Reach (This creature can block creatures with flying.)
            Morph {4}{G} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        morph("{4}{G}"),
    )

    @Test
    fun marshlandMauler() = card(
        name = "Marshland Mauler",
        cost = "{4}{G}{U}",
        type = "Creature — Beast",
        pt = "6/6",
        text = """
            Trample, hexproof
            Morph {3}{G}{U} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Hexproof,
        morph("{3}{G}{U}"),
    )

    @Test
    fun necromancersMongrel() = card(
        name = "Necromancer's Mongrel",
        cost = "{3}{B}",
        type = "Creature — Zombie Ape",
        pt = "1/4",
        text = """
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            Morph {1}{B} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        morph("{1}{B}"),
    )

    @Test
    fun frosthornRider() = card(
        name = "Frosthorn Rider",
        cost = "{3}{G}{U}{R}",
        type = "Creature — Human Warrior",
        pt = "5/5",
        text = """
            Trample
            Morph {2}{G}{U}{R} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        morph("{2}{G}{U}{R}"),
    )

    // CR 108.3, 400.3: every player's tapped creatures but this one, each to its owner's hand
    @Test
    fun hundredfoldGales() = card(
        name = "Hundredfold Gales",
        cost = "{4}{U}{U}",
        type = "Creature — Elemental",
        pt = "5/6",
        text = """
            Flying
            Morph {5}{U}{U} $MORPH_TEXT
            When this creature is turned face up, return all other tapped creatures to their owners' hands.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        morph("{5}{U}{U}"),
        triggered(turnedFaceUpSelf, move(Objects.Each(and(another, tapped, creature)), Zone.Hand)),
    )

    @Test
    fun bulwarkBehemoth() = card(
        name = "Bulwark Behemoth",
        cost = "{5}{W}",
        type = "Creature — Beast",
        pt = "3/6",
        text = "Morph {4}{W} $MORPH_TEXT",
    ) parsesTo abilities(
        morph("{4}{W}"),
    )

    // CR 107.4b: a morph cost of generic mana only
    @Test
    fun watcherOfForgottenAges() = card(
        name = "Watcher of Forgotten Ages",
        cost = "{6}",
        type = "Artifact Creature — Golem",
        pt = "4/4",
        text = "Morph {5} $MORPH_TEXT",
    ) parsesTo abilities(
        morph("{5}"),
    )

    @Test
    fun bristlecoatLoxodon() = card(
        name = "Bristlecoat Loxodon",
        cost = "{5}{G}{G}",
        type = "Creature — Elephant Warrior",
        pt = "6/7",
        text = "Morph {5}{G} $MORPH_TEXT",
    ) parsesTo abilities(
        morph("{5}{G}"),
    )
}
