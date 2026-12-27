package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

class ZnrChunk02LandfallTest {
    private val landfallWord = "Landfall"

    // CR 207.2c (Landfall has no rules meaning), 603.2 (the enters trigger), 613.4c (+2/+2 until end of turn), 509.1b (can't be blocked by)
    @Test
    fun scorchedWhelp() = card(
        name = "Scorched Whelp",
        cost = "{R}{G}",
        type = "Creature — Elemental",
        pt = "1/1",
        text = """
            Haste
            This creature can't be blocked by creatures with power 2 or less.
            Landfall — Whenever a land you control enters, this creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
        triggered(landfall, pump(Objects.Self, 2, 2), abilityWord = landfallWord),
    )

    // CR 613.4c: the pump reaches the creatures you control as the ability resolves (611.2c)
    @Test
    fun duneSkitterer() = card(
        name = "Dune Skitterer",
        cost = "{2}{W}",
        type = "Creature — Mouse",
        pt = "1/2",
        text = "Landfall — Whenever a land you control enters, creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(landfall, pump(Objects.Each(creatureYouControl), 1, 1), abilityWord = landfallWord),
    )

    // CR 702.12a (indestructible), 611.2a
    @Test
    fun gravewurm() = card(
        name = "Gravewurm",
        cost = "{4}{B}",
        type = "Creature — Wurm Horror",
        pt = "5/4",
        text = "Landfall — Whenever a land you control enters, this creature gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)",
    ) parsesTo abilities(
        triggered(landfall, gains(Objects.Self, Keyword.Indestructible), abilityWord = landfallWord),
    )

    // CR 122.1a (+1/+1 counter), 702.9a (flying); "it" is this creature
    @Test
    fun braveHatchling() = card(
        name = "Brave Hatchling",
        cost = "{1}{W}",
        type = "Creature — Griffin",
        pt = "1/1",
        text = "Landfall — Whenever a land you control enters, put a +1/+1 counter on this creature. It gains flying until end of turn.",
    ) parsesTo abilities(
        triggered(landfall, counters(Objects.Self), gains(Objects.Self, Keyword.Flying), abilityWord = landfallWord),
    )

    // CR 712.2 (modal double-faced card), 305.7 (this land enters tapped), 106.1 (mana)
    @Test
    fun hollowMammoth() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Hollow Mammoth",
            cost = "{1}{G}{G}",
            type = "Creature — Elephant",
            pt = "3/3",
            text = "Landfall — Whenever a land you control enters, this creature gets +2/+2 until end of turn.",
        ) to abilities(
            triggered(landfall, pump(Objects.Self, 2, 2), abilityWord = landfallWord),
        ),
        card(
            name = "Hollow Vale",
            cost = null,
            type = "Land",
            text = """
                This land enters tapped.
                {T}: Add {G}.
            """,
        ) to abilities(
            entersTapped,
            activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{G}")!!))),
        ),
    )

    // CR 106.1b: one mana of any one color
    @Test
    fun orchidSnake() = card(
        name = "Orchid Snake",
        cost = "{1}{G}",
        type = "Creature — Snake",
        pt = "2/1",
        text = "Landfall — Whenever a land you control enters, add one mana of any color.",
    ) parsesTo abilities(
        triggered(landfall, add(anyOneColor(1)), abilityWord = landfallWord),
    )

    // CR 701.26a (tap), 115.1 (target creature an opponent controls)
    @Test
    fun plainsOx() = card(
        name = "Plains Ox",
        cost = "{4}{W}",
        type = "Creature — Ox",
        pt = "4/4",
        text = "Landfall — Whenever a land you control enters, tap target creature an opponent controls.",
    ) parsesTo abilities(
        triggered(landfall, tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls)), abilityWord = landfallWord),
    )

    // CR 111.4 (a token), 122.1a, 115.1 (target Plant you control), 205.3m (Plant)
    @Test
    fun sproutWeaver() = card(
        name = "Sprout Weaver",
        cost = "{4}{R}{G}",
        type = "Legendary Creature — Elemental",
        pt = "5/5",
        text = """
            When Sprout Weaver enters, create a 0/1 green Plant creature token for each basic land you control.
            Landfall — Whenever a land you control enters, put four +1/+1 counters on target Plant you control.
        """,
    ) parsesTo abilities(
        whenThisEnters(Step.Do(Effect.CreateToken(creatureToken("Plant", listOf(Color.Green), 0, 1), count(and(basicLand(), you)), Players.You))),
        triggered(landfall, counters(target("Plant"), 4), targets = listOf(slot("Plant", and(sub("Plant"), you))), abilityWord = landfallWord),
    )

    // CR 701.17a (mill), 102.2 (each opponent)
    @Test
    fun ruinedCrab() = card(
        name = "Ruined Crab",
        cost = "{U}",
        type = "Creature — Crab",
        pt = "0/3",
        text = "Landfall — Whenever a land you control enters, each opponent mills three cards. (To mill a card, a player puts the top card of their library into their graveyard.)",
    ) parsesTo abilities(
        triggered(landfall, mill(3, Players.Each(PlayerFilter.Opponent)), abilityWord = landfallWord),
    )

    // CR 614.1a, 707.2 (a token that's a copy), 111.1: the six lands are counted as the ability resolves
    @Test
    fun beetleSwarm() = card(
        name = "Beetle Swarm",
        cost = "{2}{G}",
        type = "Creature — Insect",
        pt = "1/1",
        text = "Landfall — Whenever a land you control enters, create a 1/1 green Insect creature token. If you control six or more lands, create a token that's a copy of this creature instead.",
    ) parsesTo abilities(
        triggered(landfall,
            ifThen(Condition.Exists(and(land, you), atLeast = 6), create(TokenSpec.CopyOf(Objects.Self)),
                otherwise = listOf(create(creatureToken("Insect", listOf(Color.Green), 1, 1)))),
            abilityWord = landfallWord),
    )

    // CR 702.3b (defender), 702.3c? (can attack as though it didn't have defender)
    @Test
    fun cloudSquid() = card(
        name = "Cloud Squid",
        cost = "{1}{U}",
        type = "Creature — Squid",
        pt = "3/2",
        text = """
            Defender
            Landfall — Whenever a land you control enters, this creature can attack this turn as though it didn't have defender.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(landfall, untilEndOfTurn(Objects.Self, Mechanic.CanAttackDespiteDefender), abilityWord = landfallWord),
    )

    // CR 607.2a (cards exiled with this enchantment), 400.7; the two abilities are linked
    @Test
    fun volcanicSurvey() = card(
        name = "Volcanic Survey",
        cost = "{2}{R}",
        type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, exile the top card of your library. You may play that card for as long as it remains exiled.
            At the beginning of your end step, if there are cards exiled with this enchantment, put them into their owner's graveyard, then this enchantment deals that much damage to each opponent.
        """,
    ) parsesTo abilities(
        triggered(landfall,
            Step.Do(Effect.Move(Objects.LibraryCards(Players.You, Value.Fixed(1), fromTop = true), to = Destination(Zone.Exile), postBind = "exiled")),
            Step.Do(Effect.Remember("exiled", Objects.Bound("exiled"))),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(whileExiled()), Duration.Indefinitely)),
            abilityWord = landfallWord),
        Ability.Triggered(
            trigger = stepBegins(TurnStep.End, PlayerFilter.You),
            interveningIf = Condition.ObjectMatches(Objects.Remembered("exiled"), ObjectFilter.InZone(Zone.Exile)),
            instructions = Instructions(steps = listOf(
                Step.Do(Effect.Move(Objects.Remembered("exiled"), to = Destination(Zone.Graveyard), postBind = "moved")),
                Step.Do(Effect.DealDamage(Recipients(players = Players.Each(PlayerFilter.Opponent)),
                    Value.Count(Objects.Bound("moved")), Objects.Self)),
            )),
        ),
    )

    // CR 500.8 (an additional combat phase), 505.1 (main phase), 603.4 (intervening "if"), 603.7 (the delayed trigger of that combat's beginning),
    // 613.4c (the pump counts each declaration as an attacker, 506.3)
    @Test
    fun hordeOfAkoum() = card(
        name = "Horde of Akoum",
        cost = "{4}{R}{R}",
        type = "Legendary Creature — Minotaur Warrior",
        pt = "6/6",
        text = """
            Each creature you control gets +1/+0 for each time it has attacked this turn.
            Landfall — Whenever a land you control enters, if it's your main phase, there's an additional combat phase after this phase. At the beginning of that combat, untap all creatures you control.
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(Value.EventsThisTurn(EventPattern.Attack(ObjectFilter.Is(Objects.Affected)), Measure.Events), n(0)),
            affects = Objects.Each(creatureYouControl)),
        triggered(landfall,
            // CR 500.8, 603.7: the untap waits for the combat this adds ("that combat"), named by the extra combat
            doing(Effect.ExtraCombat(mark = "combat")),
            doing(Effect.CreateDelayedTrigger(on(EventPattern.StepBegins(TurnStep.BeginningOfCombat, PlayerFilter.Any)),
                Instructions(steps = listOf(untapIt(Objects.Each(creatureYouControl)))), duration = Duration.EndOfTurn, inPhase = "combat")),
            interveningIf = Condition.And(listOf(Condition.YourTurn, Condition.Or(listOf(Condition.StepIs(TurnStep.PrecombatMain), Condition.StepIs(TurnStep.PostcombatMain))))),
            abilityWord = landfallWord),
    )

    // CR 306.5b (loyalty counters), 122.1, 205.1b ("it's still a land"), 205.3i, 701.26b (untap), 115.1, 107.1 (number of lands), 110.4 (creature card)
    @Test
    fun wildernessWitch() = card(
        name = "Wilderness Witch",
        cost = "{2}{B}{G}",
        type = "Legendary Planeswalker — Nissa",
        loyalty = "4",
        text = """
            Landfall — Whenever a land you control enters, put a loyalty counter on Wilderness Witch.
            [+1]: Untap target land you control. You may have it become a 3/3 Elemental creature with haste and menace until end of turn. It's still a land.
            [−5]: You may put a creature card with mana value less than or equal to the number of lands you control onto the battlefield from your hand or graveyard with two +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        triggered(landfall, counters(Objects.Self, 1, CounterKind.Loyalty), abilityWord = landfallWord),
        loyalty(1,
            untapIt(target("land")),
            Step.May(listOf(untilEndOfTurn(target("land"),
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                Mechanic.SetPowerToughness(n(3), n(3)),
                has(Keyword.Haste, Keyword.Menace))), player = Players.You),
            targets = listOf(slot("land", and(land, you)))),
        loyalty(-5,
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ManaValue(Comparison.AtMost, count(and(land, you))),
                or(inZone(Zone.Hand), inZone(Zone.Graveyard)), ObjectFilter.OwnedBy(PlayerFilter.You)), min = n(0), max = n(1)), bind = "chosen", chooser = Players.You),
            Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(p1p1, n(2))))))),
    )

    // CR 603.2 (a landfall ability can trigger several times), 608.2h, 106.1 (mana), 120.2 (damage to players and planeswalkers), 102.2 (opponents)
    @Test
    fun locusOfAkoum() = card(
        name = "Locus of Akoum",
        cost = "{R}{G}{W}{U}",
        type = "Legendary Creature — Elemental",
        pt = "4/4",
        text = """
            When Locus of Akoum enters, draw a card.
            Landfall — Whenever a land you control enters, you gain 4 life if this is the first time this ability has resolved this turn. If it's the second time, add {R}{G}{W}{U}. If it's the third time, Locus of Akoum deals 4 damage to each opponent and each planeswalker you don't control.
        """,
    ) parsesTo abilities(
        whenThisEnters(draw(1)),
        triggered(landfall,
            ifThen(Condition.Compare(Value.AbilityUsesThisTurn(resolved = true), Comparison.Equal, n(1)), gainLife(4)),
            ifThen(Condition.Compare(Value.AbilityUsesThisTurn(resolved = true), Comparison.Equal, n(2)),
                add(ManaKind.Fixed(ManaCost.parse("{R}{G}{W}{U}")!!))),
            ifThen(Condition.Compare(Value.AbilityUsesThisTurn(resolved = true), Comparison.Equal, n(3)),
                damage(4, Recipients(players = Players.Each(PlayerFilter.Opponent),
                    objects = Objects.Each(and(ObjectFilter.Type(CardType.Planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))))))),
            abilityWord = landfallWord),
    )
}
