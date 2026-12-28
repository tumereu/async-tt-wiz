package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 10: megamorph (CR 702.37b), part 2. */
class DtkChunk10MegamorphTwoTest {
    /** "When this creature is turned face up, put a +1/+1 counter on each other Dragon creature you control." */
    private val counterOnEachOtherDragon: Ability =
        triggered(turnedFaceUpSelf, counters(Objects.Each(and(another, sub("Dragon"), creature, you))))

    // CR 702.111b, 702.37b; 305.1, 601.2: "play" covers a land and a spell
    @Test
    fun emberbraidOrc() = card(
        name = "Emberbraid Orc",
        cost = "{1}{R}",
        type = "Creature — Orc Shaman",
        pt = "2/1",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            Megamorph {R} $MEGAMORPH_TEXT
            When this creature is turned face up, exile the top card of your library. Until end of turn, you may play that card.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        megamorph("{R}"),
        triggered(turnedFaceUpSelf,
            move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            untilEndOfTurn(Objects.Bound("exiled"), Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You))),
    )

    // CR 702.10b, 702.37b
    @Test
    fun cinderdrumSinger() = card(
        name = "Cinderdrum Singer",
        cost = "{R}",
        type = "Creature — Human Shaman",
        pt = "1/1",
        text = """
            Haste
            Megamorph {R} $MEGAMORPH_TEXT
            When this creature is turned face up, target creature gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        megamorph("{R}"),
        triggered(turnedFaceUpSelf, gains(target("creature"), Keyword.Haste), targets = listOf(slot("creature", creature))),
    )

    // CR 701.19a, 702.37b
    @Test
    fun rivermudSkeleton() = card(
        name = "Rivermud Skeleton",
        cost = "{1}{B}",
        type = "Creature — Skeleton",
        pt = "1/1",
        text = """
            {B}: Regenerate this creature.
            Megamorph {3}{B} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        activated(manaCost("{B}"), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self)))),
        megamorph("{3}{B}"),
    )

    // CR 702.37b
    @Test
    fun fenwallowHulk() = card(
        name = "Fenwallow Hulk",
        cost = "{4}{B}{B}",
        type = "Creature — Zombie Ogre",
        pt = "4/6",
        text = """
            Megamorph {6}{B} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        megamorph("{6}{B}"),
    )

    // CR 702.9b, 702.20b, 702.37b
    @Test
    fun mistmaneKirin() = card(
        name = "Mistmane Kirin",
        cost = "{2}{W}",
        type = "Creature — Kirin",
        pt = "2/1",
        text = """
            Flying, vigilance
            Megamorph {1}{W} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        megamorph("{1}{W}"),
    )

    // CR 702.37b; 115.1: a card in its controller's graveyard that is neither a creature nor a land
    @Test
    fun cloisterArchivist() = card(
        name = "Cloister Archivist",
        cost = "{3}{U}",
        type = "Creature — Djinn Wizard",
        pt = "3/2",
        text = """
            Megamorph {5}{U} $MEGAMORPH_TEXT
            When this creature is turned face up, return target noncreature, nonland card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        megamorph("{5}{U}"),
        triggered(turnedFaceUpSelf, move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(not(creature), nonland)))),
    )

    // CR 702.9b, 702.37b
    @Test
    fun skyreachInterceptor() = card(
        name = "Skyreach Interceptor",
        cost = "{3}{U}",
        type = "Creature — Bird Soldier",
        pt = "3/1",
        text = """
            Flying
            Megamorph {3}{U} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        megamorph("{3}{U}"),
    )

    // CR 603.4, 702.37b: an intervening "if" about the permanent turned up, which gets the counters
    @Test
    fun dustroadAmbushers() = card(
        name = "Dustroad Ambushers",
        cost = "{3}{G}",
        type = "Creature — Dog Warrior",
        pt = "3/3",
        text = """
            Whenever another permanent you control is turned face up, if it's a creature, put two +1/+1 counters on it.
            Megamorph {3}{G}{G} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.TurnedFaceUp(and(another, permanentFilter, you))),
            counters(Objects.EventObject(EventRole.Object), 2),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Object), creature)),
        megamorph("{3}{G}{G}"),
    )

    // CR 702.37b
    @Test
    fun dunewindCharger() = card(
        name = "Dunewind Charger",
        cost = "{4}{W}",
        type = "Creature — Beast",
        pt = "3/4",
        text = """
            Megamorph {4}{W} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        megamorph("{4}{W}"),
    )

    // CR 702.37b
    @Test
    fun ringplateKrotiq() = card(
        name = "Ringplate Krotiq",
        cost = "{5}{G}",
        type = "Creature — Insect",
        pt = "6/5",
        text = """
            Megamorph {6}{G} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        megamorph("{6}{G}"),
    )

    // CR 702.15b, 702.37b
    @Test
    fun aegishideDragon() = card(
        name = "Aegishide Dragon",
        cost = "{5}{W}",
        type = "Creature — Dragon",
        pt = "3/3",
        text = """
            Flying, lifelink
            Megamorph {5}{W}{W} $MEGAMORPH_TEXT
            When this creature is turned face up, put a +1/+1 counter on each other Dragon creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        megamorph("{5}{W}{W}"),
        counterOnEachOtherDragon,
    )

    // CR 702.37b; 118.12: the spell's controller may pay as the ability resolves
    @Test
    fun venomscaleSpellEater() = card(
        name = "Venomscale Spell-Eater",
        cost = "{2}{U}",
        type = "Creature — Snake Wizard",
        pt = "2/3",
        text = """
            Megamorph {4}{U} $MEGAMORPH_TEXT
            When this creature is turned face up, counter target spell unless its controller pays {3}.
        """,
    ) parsesTo abilities(
        megamorph("{4}{U}"),
        triggered(turnedFaceUpSelf,
            Step.Pay(manaCost("{3}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            targets = listOf(slot("spell", spellFilter))),
    )

    // CR 702.19b, 702.37b
    @Test
    fun galecragElemental() = card(
        name = "Galecrag Elemental",
        cost = "{5}{R}",
        type = "Creature — Elemental",
        pt = "5/5",
        text = """
            Trample
            Megamorph {4}{R}{R} $MEGAMORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        megamorph("{4}{R}{R}"),
    )

    // CR 702.7b, 702.37b
    @Test
    fun galewingDragon() = card(
        name = "Galewing Dragon",
        cost = "{5}{R}",
        type = "Creature — Dragon",
        pt = "3/3",
        text = """
            Flying, first strike
            Megamorph {5}{R}{R} $MEGAMORPH_TEXT
            When this creature is turned face up, put a +1/+1 counter on each other Dragon creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.FirstStrike,
        megamorph("{5}{R}{R}"),
        counterOnEachOtherDragon,
    )

    // CR 702.37b, 701.6a
    @Test
    fun cirrusDancer() = card(
        name = "Cirrus Dancer",
        cost = "{1}{U}",
        type = "Creature — Djinn Monk",
        pt = "2/1",
        text = """
            Flying
            Megamorph {1}{U} $MEGAMORPH_TEXT
            When this creature is turned face up, counter target instant or sorcery spell.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        megamorph("{1}{U}"),
        triggered(turnedFaceUpSelf, doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter)))),
    )
}
