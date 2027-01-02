package arcanum.parser.sets.pcube

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Timing
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.sets.afr.result
import arcanum.parser.sets.afr.results
import arcanum.parser.sets.afr.roll
import arcanum.parser.sets.m12.activated
import arcanum.parser.sets.m12.and
import arcanum.parser.sets.m12.another
import arcanum.parser.sets.m12.attacking
import arcanum.parser.sets.m12.cost
import arcanum.parser.sets.m12.counters
import arcanum.parser.sets.m12.creature
import arcanum.parser.sets.m12.creatureOpponentControls
import arcanum.parser.sets.m12.creatureYouControl
import arcanum.parser.sets.m12.damage
import arcanum.parser.sets.m12.destroy
import arcanum.parser.sets.m12.dies
import arcanum.parser.sets.m12.doing
import arcanum.parser.sets.m12.entersSelf
import arcanum.parser.sets.m12.gains
import arcanum.parser.sets.m12.has
import arcanum.parser.sets.m12.ifThen
import arcanum.parser.sets.m12.mana
import arcanum.parser.sets.m12.mode
import arcanum.parser.sets.m12.modes
import arcanum.parser.sets.m12.move
import arcanum.parser.sets.m12.n
import arcanum.parser.sets.m12.nonland
import arcanum.parser.sets.m12.not
import arcanum.parser.sets.m12.opponents
import arcanum.parser.sets.m12.permanentFilter
import arcanum.parser.sets.m12.pump
import arcanum.parser.sets.m12.slot
import arcanum.parser.sets.m12.spell
import arcanum.parser.sets.m12.spellFilter
import arcanum.parser.sets.m12.static
import arcanum.parser.sets.m12.sub
import arcanum.parser.sets.m12.tap
import arcanum.parser.sets.m12.tapIt
import arcanum.parser.sets.m12.target
import arcanum.parser.sets.m12.targetPlayer
import arcanum.parser.sets.m12.triggered
import arcanum.parser.sets.m12.untapIt
import arcanum.parser.sets.m12.untilEndOfTurn
import arcanum.parser.sets.m12.you
import kotlin.test.Test

/** Peasant Cube chunk 05: enters triggers and spells. */
class PcubeChunk05EntersTriggersAndSpellsTest {
    /** "each opponent sacrifices a creature of their choice" */
    private val eachOpponentSacrificesACreature = Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
        Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
            bind = "sacrificed", chooser = Players.Bound("opponent")),
        doing(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)

    // CR 115.1, 611.2c: only the player is a target; the creatures they control as it resolves
    @Test
    fun graspOfTheDrownedStar() = card(
        name = "Grasp of the Drowned Star",
        cost = "{3}{B}",
        type = "Sorcery",
        text = "Creatures target player controls get -2/-2 until end of turn.",
    ) parsesTo abilities(
        spell(
            pump(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))), -2, -2),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 201.2a, 400.3: the target and every other permanent with its name (lands too) in one move, each to its owner's hand
    @Test
    fun resoundingDenial() = card(
        name = "Resounding Denial",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target nonland permanent and all other permanents with the same name as that permanent to their owners' hands.",
    ) parsesTo abilities(
        spell(
            move(Objects.Union(listOf(
                target("permanent"),
                Objects.Each(and(not(ObjectFilter.Is(target("permanent"))), permanentFilter, ObjectFilter.SameNameAs(target("permanent")))),
            )), Zone.Hand),
            targets = listOf(slot("permanent", and(nonland, permanentFilter))),
        ),
    )

    // CR 207.2d: a flavor word; CR 102.3: "you don't control", not "your opponents control"
    @Test
    fun stillmindAdept() = card(
        name = "Stillmind Adept",
        cost = "{4}{W}",
        type = "Creature — Gith Monk",
        pt = "3/2",
        text = """
            Flash
            Flying
            Psychic Defense — When this creature enters, tap all creatures you don't control.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        triggered(entersSelf, tapIt(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))))), abilityWord = "Psychic Defense"),
    )

    // CR 608.2c: the second sentence replaces the first for a Demon; "that creature" is the target, not the one entering
    @Test
    fun argentVowParagon() = card(
        name = "Argent Vow Paragon",
        cost = "{4}{W}",
        type = "Creature — Astartes Knight",
        pt = "4/4",
        text = """
            Flash
            Rites of Banishment — When this creature enters, destroy target attacking creature. If that creature is a Demon, exile it instead.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            ifThen(Condition.ObjectMatches(target("creature"), sub("Demon")),
                move(target("creature"), Zone.Exile, postBind = "exiled"),
                otherwise = listOf(destroy(target("creature")))),
            targets = listOf(slot("creature", and(attacking, creature))),
            abilityWord = "Rites of Banishment"),
    )

    // CR 706.3a: one result of the table; CR 611.2c
    @Test
    fun wildsOnTheMarch() = card(
        name = "Wilds on the March",
        cost = "{3}{G}{G}",
        type = "Sorcery",
        text = """
            Creatures you control gain vigilance and trample until end of turn. Roll a d20.
            1—9 | Creatures you control get +2/+2 until end of turn.
            10—19 | Put two +1/+1 counters on each creature you control.
            20 | Put four +1/+1 counters on each creature you control.
        """,
    ) parsesTo abilities(
        spell(
            gains(Objects.Each(creatureYouControl), Keyword.Vigilance, Keyword.Trample),
            roll,
            results(1, 9, pump(Objects.Each(creatureYouControl), 2, 2)),
            results(10, 19, counters(Objects.Each(creatureYouControl), 2)),
            result(20, counters(Objects.Each(creatureYouControl), 4)),
        ),
    )

    // CR 608.2d: tap or untap is chosen as it resolves; any permanent
    @Test
    fun gnatwingMeddler() = card(
        name = "Gnatwing Meddler",
        cost = "{2}{U}",
        type = "Creature — Faerie Rogue",
        pt = "2/1",
        text = """
            Flash
            Flying
            When this creature enters, you may tap or untap target permanent.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        triggered(entersSelf,
            Step.May(listOf(Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                ifThen(Condition.Chose("tapOrUntap", "tap"), tapIt(target("permanent")), otherwise = listOf(untapIt(target("permanent"))))), Players.You),
            targets = listOf(slot("permanent", permanentFilter))),
    )

    // CR 608.2d, 115.10: an opponent of your choice as it resolves, not a target; CR 608.2h: the difference as it resolves
    @Test
    fun basaltRiddler() = card(
        name = "Basalt Riddler",
        cost = "{7}",
        type = "Artifact Creature — Sphinx",
        pt = "4/4",
        text = """
            Flying
            When this creature enters, choose an opponent. If that player has more cards in hand than you, draw cards equal to the difference.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            ifThen(Condition.Compare(Value.HandSize(Players.Bound("opponent")), Comparison.Greater, Value.HandSize(Players.You)),
                doing(Effect.Draw(Players.You, Value.Difference(Value.HandSize(Players.Bound("opponent")), Value.HandSize(Players.You)))))),
    )

    // CR 602.5b
    @Test
    fun starflightTrooper() = card(
        name = "Starflight Trooper",
        cost = "{1}{U}",
        type = "Creature — Shi'ar Soldier",
        pt = "1/3",
        text = """
            Flying
            {U}, {T}: Return another target permanent you control to its owner's hand. Activate only during your turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{U}"), tap), move(target("permanent"), Zone.Hand),
            targets = listOf(slot("permanent", and(another, permanentFilter, you))),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = Condition.YourTurn)),
    )

    // CR 601.2c: up to one target for each opponent; CR 701.15a goad until your next turn; CR 509.1b can't block this turn
    @Test
    fun drillmasterOfTheNinth() = card(
        name = "Drillmaster of the Ninth",
        cost = "{4}{R}",
        type = "Creature — Alien Soldier",
        pt = "5/5",
        text = """
            Trample, haste
            Battalion — Whenever this creature and at least two other creatures attack, for each opponent, goad up to one target creature that player controls. Those creatures can't block this turn. (Until your next turn, they attack each combat if able and attack a player other than you if able.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        triggered(Trigger.On(EventPattern.Attack(ObjectFilter.Is(Objects.Self), withOthers = 2)),
            doing(Effect.Action(KeywordAction.Goad(target("creature")))),
            untilEndOfTurn(target("creature"), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
            targets = listOf(TargetSlot("creature", TargetKind.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.SlotPlayer)))),
                min = n(0), max = n(1), perPlayer = PlayerFilter.Opponent)),
            abilityWord = "Battalion"),
    )

    // CR 611.3a, 702.7b; CR 700.4: another creature, whoever controls it
    @Test
    fun cindertailPrankster() = card(
        name = "Cindertail Prankster",
        cost = "{2}{R}",
        type = "Creature — Devil",
        pt = "3/2",
        text = """
            During your turn, this creature has first strike.
            Whenever another creature dies, this creature deals 1 damage to target player or planeswalker.
        """,
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), condition = Condition.YourTurn),
        triggered(dies(and(another, creature)), damage(1, Recipients(target = "player or planeswalker")),
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(arcanum.api.CardType.Planeswalker), PlayerFilter.Any),
                min = n(1), max = n(1)))),
    )

    // CR 207.2d: the modes' names; CR 611.2a, 601.2f: the tax until your next turn; CR 701.35a detain
    @Test
    fun tollHouseBailiff() = card(
        name = "Toll-House Bailiff",
        cost = "{1}{W}",
        type = "Creature — Human Advisor",
        pt = "2/2",
        text = """
            When this creature enters, choose one —
            • Tax — Until your next turn, spells your opponents cast cost {1} more to cast.
            • Arrest — Detain target creature an opponent controls. (Until your next turn, that creature can't attack or block and its activated abilities can't be activated.)
        """,
    ) parsesTo abilities(
        Ability.Triggered(entersSelf, Instructions(modes = modes(
            mode(doing(Effect.ApplyMechanics(listOf(Mechanic.CostChange(and(spellFilter, opponents), CostChange.More(ManaCost.parse("{1}")!!, n(1)))),
                null, Duration.UntilYourNextTurn))),
            mode(doing(Effect.Action(KeywordAction.Detain(target("creature")))), targets = listOf(slot("creature", creatureOpponentControls)))))),
    )

    // CR 701.21a, 608.2e: each opponent chooses, then all are sacrificed at once; CR 113.6, 602.2b: discarding it is a cost paid from the hand
    @Test
    fun ruinarchLastEngine() = card(
        name = "Ruinarch, Last Engine",
        cost = "{4}{B}{B}",
        type = "Legendary Artifact Creature — Robot Villain",
        pt = "6/5",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            When Ruinarch enters, each opponent sacrifices a creature of their choice.
            {2}{B}, Discard this card: Each opponent sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf, eachOpponentSacrificesACreature),
        activated(cost(mana("{2}{B}"), CostPart.Discard(CostObjects.Self)), eachOpponentSacrificesACreature),
    )
}
