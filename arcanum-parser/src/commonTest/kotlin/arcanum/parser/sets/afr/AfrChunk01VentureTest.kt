package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordActionKind
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.abilities
import kotlin.test.Test

/**
 * AFR chunk 01: venture into the dungeon (CR 701.49), part 1. The test cards are invented: new names (the dungeon a card names too), the
 * real cards' exact oracle text with the new names.
 */
class AfrChunk01VentureTest {

    private fun loyalty(n: Int, vararg steps: Step) = Ability.Activated(Cost(listOf(CostPart.Loyalty(n(n)))), Instructions(steps = steps.toList()), anyTime)

    // CR 603.4 (an intervening "if"), CR 201.2 (a dungeon named by name), CR 309.7, 701.49a; CR 101.4, 118.12a: each opponent may
    // sacrifice; for each who doesn't, you create a token
    @Test
    fun vexorakTheDreadLich() = card(
        name = "Vexorak the Dread Lich",
        cost = "{2}{B}",
        type = "Legendary Creature — Zombie Wizard",
        pt = "5/5",
        text = """
            When Vexorak enters, if you haven't completed Crypt of Unmaking, return Vexorak to its owner's hand and venture into the dungeon.
            Whenever Vexorak attacks, for each opponent, you create a 2/2 black Zombie creature token unless that player sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(Objects.Self, Zone.Hand), venture,
            interveningIf = Condition.Not(Condition.Compare(Value.DungeonsCompleted(Players.You, named = "Crypt of Unmaking"), Comparison.AtLeast, n(1)))),
        triggered(attacksSelf, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
            Step.Pay(cost(sacrificeA(creature)), payer = Players.Bound("opponent"), bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), listOf(create(creatureToken("Zombie", listOf(Color.Black), 2, 2)))),
        ), together = true)),
    )

    // CR 701.49a; CR 207.2d: "Displacement" is a flavor word
    @Test
    fun blinkhidePanther() = card(
        name = "Blinkhide Panther",
        cost = "{2}{U}",
        type = "Creature — Cat Beast",
        pt = "3/2",
        text = """
            When this creature enters, venture into the dungeon. (Enter the first room or advance to the next room.)
            Displacement — {3}{U}: Return this creature to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, venture),
        activated(cost(mana("{3}{U}")), move(Objects.Self, Zone.Hand)).copy(abilityWord = "Displacement"),
    )

    // CR 603.4, 309.7; CR 205.1b: "becomes a Bird" replaces its creature types and keeps its other types; layers 4, 6 and 7b (CR 613.1d,
    // 613.1f, 613.4b)
    @Test
    fun quirkyPupil() = card(
        name = "Quirky Pupil",
        cost = "{2}{U}",
        type = "Creature — Tiefling Wizard",
        pt = "2/2",
        text = """
            Flying
            When this creature enters, venture into the dungeon. (Enter the first room or advance to the next room.)
            At the beginning of combat on your turn, if you've completed a dungeon, up to one target creature becomes a Bird with base power and toughness 1/1 and flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, venture),
        triggered(beginningOfCombatOnYourTurn,
            untilEndOfTurn(target("creature"), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Bird"))), replaceSubtypes = true),
                Mechanic.SetPowerToughness(n(1), n(1)), Mechanic.GainAbilities(listOf(Keyword.Flying))),
            targets = listOf(slot("creature", creature, min = 0)), interveningIf = completedADungeon),
    )

    // CR 606 (loyalty abilities), 701.49a; CR 701.20a (reveal); "If it's legendary": the card you put into your hand (none: no life);
    // CR 114 (the emblem), 201.2: each dungeon name counts once
    @Test
    fun pellawynTumblewhistle() = card(
        name = "Pellawyn Tumblewhistle",
        cost = "{2}{G}{G}",
        type = "Legendary Planeswalker — Ellywick",
        loyalty = "4",
        text = """
            [+1]: Venture into the dungeon. (Enter the first room or advance to the next room.)
            [−2]: Look at the top six cards of your library. You may reveal a creature card from among them and put it into your hand. If it's legendary, you gain 3 life. Put the rest on the bottom of your library in a random order.
            [−7]: You get an emblem with "Creatures you control have trample and haste and get +2/+2 for each differently named dungeon you've completed."
        """,
    ) parsesTo abilities(
        loyalty(1, venture),
        loyalty(-2,
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(6), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(arcanum.api.Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            Step.Do(Effect.Reveal(Objects.Bound("chosen"))),
            Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Hand))),
            ifThen(Condition.ObjectMatches(Objects.Bound("chosen"), legendary), gainLife(3)),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        ),
        loyalty(-7, Step.Do(Effect.CreateEmblem(listOf(Ability.Static(listOf(
            Mechanic.GainAbilities(listOf(Keyword.Trample, Keyword.Haste)),
            Mechanic.ModifyPowerToughness(Value.Times(Value.DungeonsCompleted(Players.You, differentlyNamed = true), 2),
                Value.Times(Value.DungeonsCompleted(Players.You, differentlyNamed = true), 2)),
        ), affects = Affected.Objects(Objects.Each(creatureYouControl)))), Players.You))),
    )

    // CR 207.2d (flavor words), CR 509.1b (can't block), CR 502.3 (doesn't untap during its controller's next untap step), CR 602.5d
    // (activate only as a sorcery), 701.49a
    @Test
    fun fortyYardsOfTwine() = card(
        name = "Forty Yards of Twine",
        cost = "{1}",
        type = "Artifact",
        text = """
            Climb Over — {T}: Target Wall can't block this turn.
            Tie Up — {3}, {T}: Target creature doesn't untap during its controller's next untap step.
            Rappel Down — {4}, {T}: Venture into the dungeon. Activate only as a sorcery. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        activated(cost(tap), untilEndOfTurn(target("Wall"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(slot("Wall", sub("Wall"))))
            .copy(abilityWord = "Climb Over"),
        activated(cost(mana("{3}"), tap), doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
            Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))), targets = listOf(slot("creature", creature)))
            .copy(abilityWord = "Tie Up"),
        activated(cost(mana("{4}"), tap), venture, rules = asSorcery).copy(abilityWord = "Rappel Down"),
    )

    // CR 702.11d (a player with hexproof); CR 101.2: once an opponent has ventured this turn, they can't venture again (CR 701.49)
    @Test
    fun sharpEaredLookout() = card(
        name = "Sharp-Eared Lookout",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/1",
        text = """
            You have hexproof. (You can't be the target of spells or abilities your opponents control.)
            Each opponent can't venture into the dungeon more than once each turn.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantBeTargeted(by = ObjectFilter.ControlledBy(PlayerFilter.Opponent), hexproof = true)),
        playerStatic(Mechanic.CantDoKeywordAction(KeywordActionKind.Venture), players = Players.Each(PlayerFilter.Opponent),
            condition = Condition.HappenedThisTurn(EventPattern.KeywordActionDone(KeywordActionKind.Venture, PlayerFilter.Is(Players.Affected)),
                atLeast = 1, measure = Measure.Events)),
    )

    // CR 603.4: checked as the end step begins and as it resolves; a land entering under your control this turn (CR 603.2)
    @Test
    fun roamingBalladeer() = card(
        name = "Roaming Balladeer",
        cost = "{3}{G}",
        type = "Creature — Dragon Bard",
        pt = "4/2",
        text = "At the beginning of your end step, if you had a land enter the battlefield under your control this turn, venture into the dungeon. (Enter the first room or advance to the next room.)",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), venture, interveningIf = Condition.HappenedThisTurn(
            EventPattern.ZoneChange(and(land, you), to = Zone.Battlefield), atLeast = 1, measure = Measure.Events)),
    )

    // CR 701.6a (counter), 701.49a
    @Test
    fun boltThePortcullis() = card(
        name = "Bolt the Portcullis",
        cost = "{2}{U}",
        type = "Instant",
        text = "Counter target creature or planeswalker spell. Venture into the dungeon. (Enter the first room or advance to the next room.)",
    ) parsesTo abilities(
        spell(Step.Do(Effect.Counter(target("spell"))), venture,
            targets = listOf(slot("spell", and(or(creature, ObjectFilter.Type(arcanum.api.CardType.Planeswalker)), ObjectFilter.Category(ObjectCategory.Spell))))),
    )

    // CR 701.49a; CR 309.7 (completed a dungeon, checked as it resolves); "up to one" untargeted card (CR 115.1)
    @Test
    fun harrowinOfClanDurrak() = card(
        name = "Harrowin of Clan Durrak",
        cost = "{2}{W}{B}",
        type = "Legendary Creature — Dwarf Cleric",
        pt = "3/3",
        text = """
            When Harrowin enters, venture into the dungeon. (Enter the first room or advance to the next room.)
            Whenever Harrowin attacks, return up to one creature card with mana value 3 or less from your graveyard to the battlefield if you've completed a dungeon.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, venture),
        triggered(attacksSelf, ifThen(completedADungeon,
            Step.Choose(arcanum.api.Choice.Objects(inYourGraveyard(creature, manaValue(Comparison.AtMost, 3)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield))),
    )

    // CR 700.4 (dies), 701.49a
    @Test
    fun rattlingBones() = card(
        name = "Rattling Bones",
        cost = "{3}{B}",
        type = "Creature — Skeleton",
        pt = "4/3",
        text = "When this creature dies, venture into the dungeon. (Enter the first room or advance to the next room.)",
    ) parsesTo abilities(triggered(diesSelf, venture))

    // CR 701.49a; CR 611.3a: as long as you've completed a dungeon (CR 309.7), layers 6 and 7c
    @Test
    fun abbeyGargoyle() = card(
        name = "Abbey Gargoyle",
        cost = "{2}{W}",
        type = "Artifact Creature — Gargoyle",
        pt = "0/4",
        text = """
            When this creature enters, venture into the dungeon. (Enter the first room or advance to the next room.)
            As long as you've completed a dungeon, this creature gets +3/+0 and has flying.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, venture),
        static(Mechanic.ModifyPowerToughness(n(3), n(0)), Mechanic.GainAbilities(listOf(Keyword.Flying)), condition = completedADungeon),
    )

    // CR 614.1c (enters tapped), 106.1 ({C}); CR 602.2b, 701.26a: the tapped creature is an untapped legendary creature you control (CR
    // 118.3); CR 602.5d
    @Test
    fun dungeonStairwell() = card(
        name = "Dungeon Stairwell",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {C}.
            {4}, {T}, Tap an untapped legendary creature you control: Venture into the dungeon. Activate only as a sorcery. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        entersTapped,
        tapForColorless,
        activated(cost(mana("{4}"), tap, CostPart.TapObjects(CostObjects.Choose(and(legendary, creature), count = n(1)))), venture, rules = asSorcery),
    )

    // CR 106.1, 602.5d, 701.49a
    @Test
    fun dungeonChart() = card(
        name = "Dungeon Chart",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add {C}.
            {3}, {T}: Venture into the dungeon. Activate only as a sorcery. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{3}"), tap), venture, rules = asSorcery),
    )

    // CR 115.1 ("up to one target", CR 601.2c), 701.49a
    @Test
    fun fortunesReversal() = card(
        name = "Fortune's Reversal",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Return up to one target creature card from your graveyard to your hand. Venture into the dungeon. (Enter the first room or advance to the next room.)",
    ) parsesTo abilities(
        spell(move(target("cards"), Zone.Hand), venture, targets = listOf(slot("cards", inYourGraveyard(creature), min = 0))),
    )
}
