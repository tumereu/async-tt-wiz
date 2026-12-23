package arcanum.parser.sets.hou

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.KeywordActionKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * HOU chunk 02, exert: the invented names carry the oracle text of Hope Tender, Angel of Condemnation, Fervent Paincaster, Khenra Scrapper,
 * Oasis Ritualist, Oketra's Avenger, Pride Sovereign, Resolute Survivors, Rhonas's Stalwart, Steward of Solidarity and Vizier of the True.
 */
class HouChunk02ExertTest {
    /** "Exert this creature" as a cost (CR 701.43a). */
    private val exert = CostPart.Action(KeywordAction.Exert(Objects.Self))

    /** "You may exert this creature as it attacks.", an optional cost to attack (CR 701.43d, 508.1g), with the steps of its linked "When you
     * do" (CR 607.2h, 603.12). */
    private fun exertAsItAttacks(vararg steps: Step, targets: List<TargetSlot> = emptyList()) = Ability.Static(
        listOf(Mechanic.AsAttacks(cost(exert), if (steps.isEmpty()) null else Instructions(targets = targets, steps = steps.toList()))),
        Affected.Objects(Objects.Self))

    /** "Whenever you exert a creature": exerting any creature, as it attacks or as a cost (CR 701.43a). */
    private val youExertACreature = on(EventPattern.KeywordActionDone(KeywordActionKind.Exert, players = PlayerFilter.You, objects = creature))

    // CR 701.43a: exerting as a cost; CR 115.1, 601.2c: "two target lands" is exactly two different lands, this creature not excluded (no
    // "other")
    @Test
    fun oasisSeedkeeper() = card(
        name = "Oasis Seedkeeper",
        cost = "{1}{G}",
        type = "Creature — Human Druid",
        pt = "2/2",
        text = """
            {1}, {T}: Untap target land.
            {1}, {T}, Exert this creature: Untap two target lands. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), untapIt(target("land")), targets = listOf(slot("land", land))),
        activated(cost(mana("{1}"), tap, exert), untapIt(target("lands")), targets = listOf(slot("lands", land, min = 2, max = 2))),
    )

    // CR 115.10 ("another"); CR 603.7a: the return is a delayed trigger at the next end step, of the card exiled (CR 400.7), under its
    // owner's control; CR 610.3, 610.3c: exiled until this creature leaves the battlefield
    @Test
    fun angelOfSternVerdicts() = card(
        name = "Angel of Stern Verdicts",
        cost = "{2}{W}{W}",
        type = "Creature — Angel",
        pt = "3/3",
        text = """
            Flying, vigilance
            {2}{W}, {T}: Exile another target creature. Return that card to the battlefield under its owner's control at the beginning of the next end step.
            {2}{W}, {T}, Exert this creature: Exile another target creature until this creature leaves the battlefield. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        activated(
            cost(mana("{2}{W}"), tap),
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            Step.Do(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))))))),
            targets = listOf(slot("creature", and(another, creature))),
        ),
        activated(
            cost(mana("{2}{W}"), tap, exert),
            Step.Do(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("creature", and(another, creature))),
        ),
    )

    // CR 120.3 (damage to a player or planeswalker); "It deals" after an exert cost is this creature dealing it (CR 701.43a)
    @Test
    fun zealousPainslinger() = card(
        name = "Zealous Painslinger",
        cost = "{2}{R}",
        type = "Creature — Human Wizard",
        pt = "3/1",
        text = """
            {T}: This creature deals 1 damage to target player or planeswalker.
            {T}, Exert this creature: It deals 1 damage to target creature. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo abilities(
        activated(cost(tap), damage(1, Recipients(target = "player or planeswalker")), targets = listOf(
            TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1)))),
        activated(cost(tap, exert), damage(1, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 702.111b (menace); CR 701.43d, 508.1g: the +2/+0 comes only with the exert ("When you do", CR 603.12)
    @Test
    fun jackalScrapfighter() = card(
        name = "Jackal Scrapfighter",
        cost = "{2}{R}",
        type = "Creature — Jackal Warrior",
        pt = "2/3",
        text = """
            Menace
            You may exert this creature as it attacks. When you do, it gets +2/+0 until end of turn. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        exertAsItAttacks(pump(Objects.Self, 2, 0)),
    )

    // CR 106.1a, 106.3: "two mana of any one color" is one colour chosen for both; CR 605.1a: a mana ability still, with an exert cost; the audit's
    // doubt is a false alarm: ManaKind.Choose without combination is one colour
    @Test
    fun springRitualist() = card(
        name = "Spring Ritualist",
        cost = "{3}{G}",
        type = "Creature — Snake Druid",
        pt = "2/4",
        text = """
            {T}: Add one mana of any color.
            {T}, Exert this creature: Add two mana of any one color. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo abilities(
        activated(cost(tap), add(anyOneColor(1))),
        activated(cost(tap, exert), add(anyOneColor(2))),
    )

    // CR 615.1a: combat damage to it is prevented for the turn, once it is exerted as it attacks (CR 701.43d, 603.12)
    @Test
    fun sunblessedAvenger() = card(
        name = "Sunblessed Avenger",
        cost = "{1}{W}",
        type = "Creature — Human Warrior",
        pt = "3/1",
        text = "You may exert this creature as it attacks. When you do, prevent all combat damage that would be dealt to it this turn. " +
            "(An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertAsItAttacks(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any,
            RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), combat = true))), null, Duration.EndOfTurn))),
    )

    // CR 613.4c: +1/+1 for each other Cat you control, counted continuously; CR 111.1: two Cat tokens with lifelink
    @Test
    fun prideMonarch() = card(
        name = "Pride Monarch",
        cost = "{2}{G}",
        type = "Creature — Cat",
        pt = "2/2",
        text = """
            This creature gets +1/+1 for each other Cat you control.
            {W}, {T}, Exert this creature: Create two 1/1 white Cat creature tokens with lifelink. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo run {
        val otherCats = count(and(another, sub("Cat"), you))
        abilities(
            static(Mechanic.ModifyPowerToughness(otherCats, otherCats)),
            activated(cost(mana("{W}"), tap, exert), create(creatureToken("Cat", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink)),
                count = n(2))),
        )
    }

    // CR 701.43d: the optional cost alone; CR 701.43a: "Whenever you exert a creature" is any creature exerted, by an attack or a cost;
    // CR 120.3: 1 damage to each opponent, 1 life for you once
    @Test
    fun unbowedSurvivors() = card(
        name = "Unbowed Survivors",
        cost = "{1}{R}{W}",
        type = "Creature — Human Warrior",
        pt = "3/3",
        text = """
            You may exert this creature as it attacks. (It won't untap during your next untap step.)
            Whenever you exert a creature, this creature deals 1 damage to each opponent and you gain 1 life.
        """,
    ) parsesTo abilities(
        exertAsItAttacks(),
        triggered(youExertACreature, damage(1, eachOpponent), gainLife(1)),
    )

    // CR 701.43d, 603.12: when exerted, +1/+1 until end of turn and blockers with power 2 or less can't block it this turn (CR 509.1b)
    @Test
    fun stalwartOfTheReeds() = card(
        name = "Stalwart of the Reeds",
        cost = "{1}{G}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "You may exert this creature as it attacks. When you do, it gets +1/+1 until end of turn and can't be blocked by creatures " +
            "with power 2 or less this turn. (An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertAsItAttacks(pump(Objects.Self, 1, 1, Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2))))),
    )

    // CR 701.43a: exerting as a cost; CR 111.1: a 1/1 white Warrior token with vigilance
    @Test
    fun stewardOfKinship() = card(
        name = "Steward of Kinship",
        cost = "{1}{W}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "{T}, Exert this creature: Create a 1/1 white Warrior creature token with vigilance. (An exerted creature won't untap during your " +
            "next untap step.)",
    ) parsesTo abilities(
        activated(cost(tap, exert), create(creatureToken("Warrior", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Vigilance)))),
    )

    // CR 701.43d; CR 701.43a, 603.2c: each creature you exert triggers it; CR 115.1: the target creature an opponent controls
    @Test
    fun vizierOfTheHonest() = card(
        name = "Vizier of the Honest",
        cost = "{3}{W}",
        type = "Creature — Human Cleric",
        pt = "3/2",
        text = """
            You may exert this creature as it attacks. (It won't untap during your next untap step.)
            Whenever you exert a creature, tap target creature an opponent controls.
        """,
    ) parsesTo abilities(
        exertAsItAttacks(),
        triggered(youExertACreature, tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
    )
}
