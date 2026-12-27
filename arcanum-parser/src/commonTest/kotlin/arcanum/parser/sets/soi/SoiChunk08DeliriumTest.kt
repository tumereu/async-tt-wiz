package arcanum.parser.sets.soi

import arcanum.api.Ability
import arcanum.api.Condition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 08: more delirium (an ability word, CR 207.2c): "instead … if" after the instruction it replaces (CR 608.2c),
 * "unless" as a condition checked on resolution, statics with a condition, activation conditions (CR 602.5), and each opponent's upkeep with a
 * target (CR 603.4). The search spell with delirium is `InrChunk16MoveSearchTapTest`'s.
 */
class SoiChunk08DeliriumTest {
    private val eachOpponentsUpkeep = stepBegins(TurnStep.Upkeep, PlayerFilter.Opponent)
    /** "target creature that player controls": the player whose upkeep it is (CR 603.2). */
    private val thatPlayersCreature = slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer))))
    private val withDelirium = anyTime.copy(condition = delirium)

    // CR 608.2c: three counters instead of the two, on the first paragraph's target
    @Test
    fun reasonlessVigor() = card(
        name = "Reasonless Vigor",
        cost = "{3}{G}",
        type = "Instant",
        text = """
            Put two +1/+1 counters on target creature.
            Delirium — Put three +1/+1 counters on that creature instead if there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        Ability.Spell(
            Instructions(targets = listOf(slot("creature", creature)), steps = listOf(
                ifThen(delirium, counters(target("creature"), 3), otherwise = listOf(counters(target("creature"), 2))))),
            abilityWord = DELIRIUM,
        ),
    )

    // CR 603.4: "unless" after the effect is no intervening "if": the ability triggers every upkeep and checks as it resolves
    @Test
    fun mindfenFiend() = card(
        name = "Mindfen Fiend",
        cost = "{2}{B}{B}",
        type = "Creature — Demon",
        pt = "4/5",
        text = """
            Flying, trample
            When this creature enters, mill four cards.
            Delirium — At the beginning of your upkeep, you lose 4 life unless there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(entersSelf, mill(4)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), ifThen(Condition.Not(delirium), loseLife(4)), abilityWord = DELIRIUM),
    )

    @Test
    fun rotcapForager() = card(
        name = "Rotcap Forager",
        cost = "{1}{G}",
        type = "Creature — Fungus",
        pt = "0/4",
        text = "Delirium — This creature gets +3/+0 as long as there are four or more card types among cards in your graveyard.",
    ) parsesTo abilities(
        static(pt(3, 0), condition = delirium).copy(abilityWord = DELIRIUM),
    )

    @Test
    fun fenlandWisp() = card(
        name = "Fenland Wisp",
        cost = "{1}{W}",
        type = "Creature — Spirit",
        pt = "2/2",
        text = "Delirium — This creature has flying as long as there are four or more card types among cards in your graveyard.",
    ) parsesTo abilities(
        static(has(Keyword.Flying), condition = delirium).copy(abilityWord = DELIRIUM),
    )

    // CR 603.4, 115.1: any creature, whoever controls it
    @Test
    fun compulsiveTanner() = card(
        name = "Compulsive Tanner",
        cost = "{1}{G}",
        type = "Creature — Human Rogue",
        pt = "1/1",
        text = """
            When this creature enters, put a +1/+1 counter on target creature.
            Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, put a +1/+1 counter on target creature.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creature")), targets = listOf(slot("creature", creature))),
        triggered(eachOpponentsUpkeep, counters(target("creature")), targets = listOf(slot("creature", creature)),
            interveningIf = delirium, abilityWord = DELIRIUM),
    )

    @Test
    fun zealotOfTheParish() = card(
        name = "Zealot of the Parish",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "3/2",
        text = "Delirium — This creature gets +1/+0 and has first strike as long as there are four or more card types among cards in your graveyard.",
    ) parsesTo abilities(
        static(pt(1, 0), has(Keyword.FirstStrike), condition = delirium).copy(abilityWord = DELIRIUM),
    )

    // CR 602.1b, 602.5: the condition belongs to the activation, not to the effect
    @Test
    fun harvesterOfPaleWings() = card(
        name = "Harvester of Pale Wings",
        cost = "{3}{W}{W}",
        type = "Creature — Angel",
        pt = "3/3",
        text = """
            Flying
            Delirium — Sacrifice another creature: This creature gets +2/+1 until end of turn. Activate only if there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(sacrificeA(and(another, creature))), pump(Objects.Self, 2, 1), rules = withDelirium).copy(abilityWord = DELIRIUM),
    )

    @Test
    fun cinderManedLycan() = card(
        name = "Cinder-Maned Lycan",
        cost = "{R}{R}",
        type = "Creature — Wolf Horror",
        pt = "2/2",
        text = """
            First strike
            Delirium — This creature has double strike as long as there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        static(has(Keyword.DoubleStrike), condition = delirium).copy(abilityWord = DELIRIUM),
    )

    // CR 603.4
    @Test
    fun gluttedGrubwurm() = card(
        name = "Glutted Grubwurm",
        cost = "{2}{G}{G}",
        type = "Creature — Wurm",
        pt = "3/3",
        text = """
            Trample
            Delirium — At the beginning of your upkeep, if there are four or more card types among cards in your graveyard, put three +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), counters(Objects.Self, 3), interveningIf = delirium, abilityWord = DELIRIUM),
    )

    // CR 602.1b, 602.5
    @Test
    fun destrierOfTheAshes() = card(
        name = "Destrier of the Ashes",
        cost = "{3}{B}",
        type = "Creature — Nightmare Horse",
        pt = "3/3",
        text = "Delirium — {1}{B}: This creature gets +1/+1 until end of turn. Activate only if there are four or more card types among cards in your graveyard.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}")), pump(Objects.Self, 1, 1), rules = withDelirium).copy(abilityWord = DELIRIUM),
    )

    // CR 603.4, 115.1: "that player" is the opponent whose upkeep it is
    @Test
    fun molarThief() = card(
        name = "Molar Thief",
        cost = "{2}{B}",
        type = "Creature — Human Rogue",
        pt = "3/2",
        text = """
            When this creature enters, target creature an opponent controls gets -1/-1 until end of turn.
            Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, target creature that player controls gets -1/-1 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), -1, -1), targets = listOf(slot("creature", creatureOpponentControls))),
        triggered(eachOpponentsUpkeep, pump(target("creature"), -1, -1), targets = listOf(thatPlayersCreature),
            interveningIf = delirium, abilityWord = DELIRIUM),
    )

    @Test
    fun prankishShade() = card(
        name = "Prankish Shade",
        cost = "{W}",
        type = "Creature — Spirit",
        pt = "1/1",
        text = """
            Flying
            When this creature enters, tap target creature an opponent controls.
            Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, tap target creature that player controls.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
        triggered(eachOpponentsUpkeep, tapIt(target("creature")), targets = listOf(thatPlayersCreature),
            interveningIf = delirium, abilityWord = DELIRIUM),
    )
}
