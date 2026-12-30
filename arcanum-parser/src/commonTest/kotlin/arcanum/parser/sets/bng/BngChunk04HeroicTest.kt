package arcanum.parser.sets.bng

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.CostChange
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 04: heroic, an ability word (CR 207.2c) for "Whenever you cast a spell that targets this creature" (CR 601.2c, 601.2i). */
class BngChunk04HeroicTest {
    // CR 607.2a (linked: only cards this creature's ability exiled, while in exile), 201.2a (a name in common), 602.2b
    @Test
    fun dreamPilferer() = card(
        name = "Dream Pilferer",
        cost = "{U}{U}",
        type = "Creature — Human Wizard",
        pt = "2/1",
        text = """
            Heroic — Whenever you cast a spell that targets this creature, exile the top three cards of target player's library.
            {U}{U}, Sacrifice this creature: Counter target spell with the same name as a card exiled with this creature.
        """,
    ) parsesTo abilities(
        heroic(
            move(Objects.LibraryCards(Players.Target("player"), n(3), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(targetPlayer)),
        activated(cost(mana("{U}{U}"), sacrificeSelf), doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", and(spellFilter,
                ObjectFilter.SameNameAs(Objects.Where(Objects.Remembered("exiled"), inZone(Zone.Exile))))))),
    )

    // CR 608.2c ("that creature" and "it" are the target), 611.2a
    @Test
    fun citadelPersuader() = card(
        name = "Citadel Persuader",
        cost = "{4}{R}",
        type = "Creature — Human Shaman",
        pt = "3/2",
        text = """
            Heroic — Whenever you cast a spell that targets this creature, gain control of another target creature until end of turn. Untap that creature. It gains haste until end of turn.
        """,
    ) parsesTo abilities(
        heroic(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 701.9b
    @Test
    fun adeptOfBleakVisions() = card(
        name = "Adept of Bleak Visions",
        cost = "{2}{B}",
        type = "Creature — Human Wizard",
        pt = "1/3",
        text = """
            Heroic — Whenever you cast a spell that targets this creature, each opponent discards a card.
        """,
    ) parsesTo abilities(
        heroic(discard(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 701.22a
    @Test
    fun choristerOfTheShoals() = card(
        name = "Chorister of the Shoals",
        cost = "{3}{U}",
        type = "Creature — Siren",
        pt = "3/2",
        text = """
            Flying
            Heroic — Whenever you cast a spell that targets this creature, scry 1. (To scry 1, look at the top card of your library, then you may put that card on the bottom.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        heroic(scry(1)),
    )

    // CR 603.5
    @Test
    fun vanguardSkirmisher() = card(
        name = "Vanguard Skirmisher of Meletis",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "3/1",
        text = """
            Heroic — Whenever you cast a spell that targets this creature, you may tap target creature.
        """,
    ) parsesTo abilities(
        heroic(Step.May(listOf(tapIt(target("creature"))), Players.You), targets = listOf(slot("creature", creature))),
    )

    // CR 601.2f, 122.1
    @Test
    fun heroOfTheVotiveThreads() = card(
        name = "Hero of the Votive Threads",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            Aura spells you cast cost {1} less to cast.
            Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(sub("Aura"), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        heroic(counters(Objects.Self)),
    )

    // CR 107.3f (X chosen as it is paid), 118.12 (paying is optional)
    @Test
    fun heroOfTheWatchtowerGate() = card(
        name = "Hero of the Watchtower Gate",
        cost = "{G}",
        type = "Creature — Human Warrior",
        pt = "1/1",
        text = """
            Heroic — Whenever you cast a spell that targets this creature, you may pay {X}. If you do, put X +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        heroic(*mayPay("{X}", counters(Objects.Self, Value.Announced("X")))),
    )

    // CR 608.2c, 701.20a (only the enchantment card is revealed), 401.4
    @Test
    fun stargazerOfTheAcademy() = card(
        name = "Stargazer of the Academy",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "1/3",
        text = """
            Heroic — Whenever you cast a spell that targets this creature, look at the top three cards of your library. You may reveal an enchantment card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        heroic(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(enchantment, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1)),
    )

    // CR 122.1
    @Test
    fun oathswornOfTheGlade() = card(
        name = "Oathsworn of the Glade",
        cost = "{1}{G}{G}",
        type = "Creature — Satyr Warrior",
        pt = "1/1",
        text = """
            Heroic — Whenever you cast a spell that targets this creature, put two +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        heroic(counters(Objects.Self, 2)),
    )

    // CR 111.4
    @Test
    fun vanguardOfTheLionCourt() = card(
        name = "Vanguard of the Lion Court",
        cost = "{W}{W}",
        type = "Creature — Cat Soldier",
        pt = "2/2",
        text = """
            Vigilance
            Heroic — Whenever you cast a spell that targets this creature, create a 1/1 white Cat Soldier creature token with vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        heroic(create(creatureToken("Cat Soldier", listOf(Color.White), 1, 1, listOf(Keyword.Vigilance)))),
    )
}
