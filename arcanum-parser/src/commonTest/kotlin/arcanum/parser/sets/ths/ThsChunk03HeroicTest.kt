package arcanum.parser.sets.ths

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 03: heroic (an ability word, CR 207.2c). The invented names carry the oracle text of the real cards. */
class ThsChunk03HeroicTest {
    /** "Heroic — Whenever you cast a spell that targets this creature, [steps]" (CR 603.2, 601.2c) */
    private fun heroic(vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        triggered(youCast(ObjectFilter.Targets(Objects.Self)), *steps, targets = targets, abilityWord = "Heroic")
    private val anOpponentsCreature = listOf(slot("creature", creatureOpponentControls))

    // CR 205.1b ("still lands": every earlier type and subtype is kept), 601.2c, 603.3d (up to three targets), 613.1d, 613.4b
    @Test
    fun kallistaSetessasShield() = card(
        name = "Kallista, Setessa's Shield",
        cost = "{3}{G}{G}",
        type = "Legendary Creature — Human Warrior",
        pt = "4/5",
        text = "Heroic — Whenever you cast a spell that targets Kallista, up to three target lands you control each become 2/2 Warrior creatures until end of turn. They're still lands.",
    ) parsesTo abilities(
        heroic(
            untilEndOfTurn(target("lands"),
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Warrior")))),
                Mechanic.SetPowerToughness(n(2), n(2))),
            targets = listOf(slot("lands", and(land, you), min = 0, max = 3)),
        ),
    )

    // CR 701.21a, 608.2d: each opponent chooses one of their own creatures, then all are sacrificed at once (CR 101.4)
    @Test
    fun nyxbladeAgent() = card(
        name = "Nyxblade Agent",
        cost = "{1}{B}{B}",
        type = "Creature — Human Assassin",
        pt = "3/2",
        text = """
            Deathtouch
            Heroic — Whenever you cast a spell that targets this creature, each opponent sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        heroic(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Bound("opponent")),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed"))),
        ))),
    )

    // CR 111.4
    @Test
    fun oreskosTorchbearer() = card(
        name = "Oreskos Torchbearer",
        cost = "{R}",
        type = "Creature — Human Soldier",
        pt = "1/1",
        text = "Heroic — Whenever you cast a spell that targets this creature, create a 1/1 red Soldier creature token with haste. (It can attack and {T} as soon as it comes under your control.)",
    ) parsesTo abilities(heroic(create(creatureToken("Soldier", listOf(Color.Red), 1, 1, listOf(Keyword.Haste)))))

    // CR 201.5: a name with "and" in it is one object's; CR 611.2c
    @Test
    fun theronAndKyros() = card(
        name = "Theron and Kyros",
        cost = "{1}{R}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "3/2",
        text = """
            First strike, vigilance
            Heroic — Whenever you cast a spell that targets Theron and Kyros, creatures you control get +1/+1 and gain trample until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.Vigilance,
        heroic(pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Trample))),
    )

    // CR 509.1b
    @Test
    fun pitGamesAthlete() = card(
        name = "Pit Games Athlete",
        cost = "{1}{R}",
        type = "Creature — Human",
        pt = "2/1",
        text = "Heroic — Whenever you cast a spell that targets this creature, target creature an opponent controls can't block this turn.",
    ) parsesTo abilities(heroic(untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), targets = anOpponentsCreature))

    // CR 707.2, 707.9a (the exception keeps this ability), 611.2a (no duration: it doesn't end); "target creature" may be this one
    @Test
    fun shaperOfLikenesses() = card(
        name = "Shaper of Likenesses",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "1/1",
        text = "Heroic — Whenever you cast a spell that targets this creature, you may have this creature become a copy of target creature, except it has this ability.",
    ) parsesTo abilities(
        heroic(
            Step.May(listOf(doing(Effect.ApplyMechanics(listOf(Mechanic.CopyOf(target("creature"), listOf(CopyException.ThisAbility))),
                Affected.Objects(Objects.Self), Duration.Indefinitely))), player = Players.You),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 701.22a
    @Test
    fun polisTactician() = card(
        name = "Polis Tactician",
        cost = "{W}{U}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = "Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on this creature, then scry 1. (To scry 1, look at the top card of your library, then you may put that card on the bottom.)",
    ) parsesTo abilities(heroic(counters(Objects.Self), scry(1)))

    @Test
    fun centaurWarbringer() = card(
        name = "Centaur Warbringer",
        cost = "{3}{G}{G}",
        type = "Creature — Centaur Warrior",
        pt = "3/3",
        text = "Heroic — Whenever you cast a spell that targets this creature, put three +1/+1 counters on this creature.",
    ) parsesTo abilities(heroic(counters(Objects.Self, 3)))

    // CR 608.2c: "it" is this creature, not the spell
    @Test
    fun storiedChampion() = card(
        name = "Storied Champion",
        cost = "{1}{W}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            Double strike
            Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on it.
        """,
    ) parsesTo abilities(Keyword.DoubleStrike, heroic(counters(Objects.Self)))

    // CR 115.4
    @Test
    fun minotaurSlayerChampion() = card(
        name = "Minotaur-Slayer Champion",
        cost = "{3}{R}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "Heroic — Whenever you cast a spell that targets this creature, this creature deals 2 damage to any target.",
    ) parsesTo abilities(heroic(damage(2, toAny), targets = listOf(anyTarget)))

    @Test
    fun shieldwallCaptain() = card(
        name = "Shieldwall Captain",
        cost = "{W}{W}",
        type = "Creature — Human Soldier",
        pt = "1/1",
        text = "Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on each creature you control.",
    ) parsesTo abilities(heroic(counters(Objects.Each(creatureYouControl))))

    @Test
    fun priestOfTheWarHymn() = card(
        name = "Priest of the War Hymn",
        cost = "{1}{W}",
        type = "Creature — Human Cleric",
        pt = "1/3",
        text = "Heroic — Whenever you cast a spell that targets this creature, you gain 2 life.",
    ) parsesTo abilities(heroic(gainLife(2)))

    @Test
    fun oakHeartedWarrior() = card(
        name = "Oak-Hearted Warrior",
        cost = "{3}{G}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "Heroic — Whenever you cast a spell that targets this creature, put two +1/+1 counters on this creature.",
    ) parsesTo abilities(heroic(counters(Objects.Self, 2)))

    // CR 614.1d, 119.3, 608.2c: the life all opponents lost
    @Test
    fun wretchedChampion() = card(
        name = "Wretched Champion",
        cost = "{B}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            This creature enters tapped.
            Heroic — Whenever you cast a spell that targets this creature, each opponent loses 1 life. You gain life equal to the life lost this way.
        """,
    ) parsesTo abilities(
        entersTapped,
        heroic(doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(1), bind = "lost")), doing(Effect.GainLife(Players.You, Value.Bound("lost")))),
    )

    // CR 502.3, 611.2: the untap step of whoever controls it then
    @Test
    fun undertowTriton() = card(
        name = "Undertow Triton",
        cost = "{2}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "1/4",
        text = "Heroic — Whenever you cast a spell that targets this creature, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.",
    ) parsesTo abilities(
        heroic(
            tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = anOpponentsCreature,
        ),
    )
}
