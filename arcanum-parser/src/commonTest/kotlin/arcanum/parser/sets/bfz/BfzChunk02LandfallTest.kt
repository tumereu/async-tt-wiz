package arcanum.parser.sets.bfz

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Mode
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 02: landfall (an ability word, CR 207.2c): the creatures that do more when the land that entered has a certain basic land type, the
 * modal enchantments, and optional payments (CR 118.12).
 */
class BfzChunk02LandfallTest {
    private val creatureSlot = slot("creature", creature)
    private val otherCreaturesYouControl = Objects.Each(and(another, creature, you))

    private fun onLandfall(vararg steps: Step, targets: List<TargetSlot> = emptyList(), functionsIn: List<Zone>? = null) =
        triggered(landfall, *steps, targets = targets, abilityWord = "Landfall", functionsIn = functionsIn)
    /** "Landfall — Whenever a land you control enters, choose one —" (CR 700.2b) */
    private fun landfallChooseOne(vararg options: Mode) = Ability.Triggered(landfall, Instructions(modes = modes(*options)), abilityWord = "Landfall")
    /** "you may pay [cost]. If you do, …" */
    private fun mayPay(cost: String, vararg then: Step): Array<Step> =
        arrayOf(Step.Pay(cost(mana(cost)), payer = Players.You, mandatory = false, bind = "paid"), ifThen(Condition.Did("paid"), *then))

    // ---- "If that land is a …"

    // CR 608.2c, 608.2h: one amount of damage or the other, by what the land that entered is
    @Test
    fun akoumHellkite() = card(
        name = "Ashpeak Hellkite",
        cost = "{4}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Landfall — Whenever a land you control enters, this creature deals 1 damage to any target. If that land is a Mountain, this creature deals 2 damage instead.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        onLandfall(ifThen(thatLandIs("Mountain"), damage(2, toAny), otherwise = listOf(damage(1, toAny))), targets = listOf(anyTarget)),
    )

    // CR 608.2c-d: with a Plains, "may" replaces the zone only when chosen; declined, the return to hand is still offered
    @Test
    fun emeriaShepherd() {
        val toHand = Step.May(listOf(move(target("card"), Zone.Hand)), Players.You)
        card(
            name = "Dawnfield Shepherd",
            cost = "{5}{W}{W}",
            type = "Creature — Angel",
            pt = "4/4",
            text = """
                Flying
                Landfall — Whenever a land you control enters, you may return target nonland permanent card from your graveyard to your hand. If that land is a Plains, you may return that nonland permanent card to the battlefield instead.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            onLandfall(
                ifThen(thatLandIs("Plains"),
                    Step.Pay(steps = listOf(move(target("card"), Zone.Battlefield)), payer = Players.You, bind = "paid"),
                    ifThen(Condition.Not(Condition.Did("paid")), toHand),
                    otherwise = listOf(toHand)),
                targets = listOf(slot("card", inYourGraveyard(nonland, permanentCard))),
            ),
        )
    }

    // CR 502.3: tapped either way, and it stays tapped only for an Island
    @Test
    fun guardianOfTazeem() = card(
        name = "Sentinel of Tidewrack",
        cost = "{3}{U}{U}",
        type = "Creature — Sphinx",
        pt = "4/5",
        text = """
            Flying
            Landfall — Whenever a land you control enters, tap target creature an opponent controls. If that land is an Island, that creature doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        onLandfall(tapIt(target("creature")), ifThen(thatLandIs("Island"), doesntUntapNext(target("creature"))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 611.2c: the other creatures you control as it resolves, +2/+0 and not both
    @Test
    fun guulDrazOverseer() = card(
        name = "Overseer of the Mire",
        cost = "{4}{B}{B}",
        type = "Creature — Vampire",
        pt = "3/4",
        text = """
            Flying
            Landfall — Whenever a land you control enters, other creatures you control get +1/+0 until end of turn. If that land is a Swamp, those creatures get +2/+0 until end of turn instead.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        onLandfall(ifThen(thatLandIs("Swamp"), pump(otherCreaturesYouControl, 2, 0), otherwise = listOf(pump(otherCreaturesYouControl, 1, 0)))),
    )

    // CR 122.1, 608.2c
    @Test
    fun oranRiefHydra() = card(
        name = "Tanglecliff Hydra",
        cost = "{4}{G}{G}",
        type = "Creature — Hydra",
        pt = "5/5",
        text = """
            Trample
            Landfall — Whenever a land you control enters, put a +1/+1 counter on this creature. If that land is a Forest, put two +1/+1 counters on this creature instead.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        onLandfall(ifThen(thatLandIs("Forest"), counters(Objects.Self, 2), otherwise = listOf(counters(Objects.Self, 1)))),
    )

    // ---- Creatures

    // CR 113.6m: the landfall ability works only from the graveyard
    @Test
    fun akoumFirebird() = card(
        name = "Cragfire Phoenix",
        cost = "{2}{R}{R}",
        type = "Creature — Phoenix",
        pt = "3/3",
        text = """
            Flying, haste
            This creature attacks each combat if able.
            Landfall — Whenever a land you control enters, you may pay {4}{R}{R}. If you do, return this card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        static(Mechanic.MustAttack()),
        onLandfall(*mayPay("{4}{R}{R}", move(Objects.Self, Zone.Battlefield, postBind = "returned")), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 118.12, 603.7: the token is exiled at the beginning of the next end step, whoever's turn it is
    @Test
    fun akoumStonewaker() = card(
        name = "Cairn Wakecaller",
        cost = "{1}{R}",
        type = "Creature — Human Shaman",
        pt = "2/1",
        text = "Landfall — Whenever a land you control enters, you may pay {2}{R}. If you do, create a 3/1 red Elemental creature token with trample and haste. Exile that token at the beginning of the next end step.",
    ) parsesTo abilities(
        onLandfall(*mayPay("{2}{R}",
            create(creatureToken("Elemental", listOf(Color.Red), 3, 1, listOf(Keyword.Trample, Keyword.Haste)), bind = "tokens"),
            delayed(nextEndStep, move(Objects.Bound("tokens"), Zone.Exile)))),
    )

    // CR 702.7a, 611.2a
    @Test
    fun belligerentWhiptail() = card(
        name = "Quarrelsome Whipworm",
        cost = "{3}{R}",
        type = "Creature — Wurm",
        pt = "4/2",
        text = "Landfall — Whenever a land you control enters, this creature gains first strike until end of turn.",
    ) parsesTo abilities(
        onLandfall(gains(Objects.Self, Keyword.FirstStrike)),
    )

    // CR 118.12: the payment is optional
    @Test
    fun murasaRanger() = card(
        name = "Thornbrake Outrider",
        cost = "{3}{G}",
        type = "Creature — Human Warrior Ranger",
        pt = "3/3",
        text = "Landfall — Whenever a land you control enters, you may pay {3}{G}. If you do, put two +1/+1 counters on this creature.",
    ) parsesTo abilities(
        onLandfall(*mayPay("{3}{G}", counters(Objects.Self, 2))),
    )

    // CR 111.4, 603.10a: Omrath itself, or any other Elemental you control
    @Test
    fun omnathLocusOfRage() = card(
        name = "Omrath, Locus of Wrath",
        cost = "{3}{R}{R}{G}{G}",
        type = "Legendary Creature — Elemental",
        pt = "5/5",
        text = """
            Landfall — Whenever a land you control enters, create a 5/5 red and green Elemental creature token.
            Whenever Omrath or another Elemental you control dies, Omrath deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        onLandfall(create(creatureToken("Elemental", listOf(Color.Red, Color.Green), 5, 5))),
        triggered(dies(or(ObjectFilter.Is(Objects.Self), and(another, sub("Elemental"), you))), damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 702.7a, 611.2a
    @Test
    fun onduGreathorn() = card(
        name = "Bluff Greathorn",
        cost = "{3}{W}",
        type = "Creature — Beast",
        pt = "2/3",
        text = """
            First strike
            Landfall — Whenever a land you control enters, this creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        onLandfall(pump(Objects.Self, 2, 2)),
    )

    // CR 615.1a, 615.5, 614.1: prevented and one counter removed, only while it has one
    @Test
    fun undergrowthChampion() = card(
        name = "Bramblewood Champion",
        cost = "{1}{G}{G}",
        type = "Creature — Elemental",
        pt = "2/2",
        text = """
            If damage would be dealt to this creature while it has a +1/+1 counter on it, prevent that damage and remove a +1/+1 counter from this creature.
            Landfall — Whenever a land you control enters, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self))),
            additional = Instructions(steps = listOf(doing(Effect.RemoveCounters(Objects.Self, p1p1, n(1)))))),
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 1))),
        onLandfall(counters(Objects.Self, 1)),
    )

    // ---- Modal enchantments

    // CR 700.2b, 608.2d: tapping or untapping, or neither, is chosen as the ability resolves
    @Test
    fun retreatToCoralhelm() = card(
        name = "Refuge at Coralspire",
        cost = "{2}{U}",
        type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, choose one —
            • You may tap or untap target creature.
            • Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        """,
    ) parsesTo abilities(
        landfallChooseOne(
            mode(Step.May(listOf(
                Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                ifThen(Condition.Chose("tapOrUntap", "tap"), tapIt(target("creature")), otherwise = listOf(untapIt(target("creature"))))), Players.You),
                targets = listOf(creatureSlot)),
            mode(scry(1)),
        ),
    )

    // CR 111.4, 611.2c
    @Test
    fun retreatToEmeria() = card(
        name = "Refuge at Dawnfield",
        cost = "{3}{W}",
        type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, choose one —
            • Create a 1/1 white Kor Ally creature token.
            • Creatures you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        landfallChooseOne(
            mode(create(creatureToken("Kor Ally", listOf(Color.White), 1, 1))),
            mode(pump(Objects.Each(creatureYouControl), 1, 1)),
        ),
    )

    // CR 702.2, 119.3
    @Test
    fun retreatToHagra() = card(
        name = "Refuge at Nightmarsh",
        cost = "{2}{B}",
        type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, choose one —
            • Target creature gets +1/+0 and gains deathtouch until end of turn.
            • Each opponent loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        landfallChooseOne(
            mode(pump(target("creature"), 1, 0, has(Keyword.Deathtouch)), targets = listOf(creatureSlot)),
            mode(loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)),
        ),
    )

    // CR 122.1, 119.3
    @Test
    fun retreatToKazandu() = card(
        name = "Refuge at Tanglewood",
        cost = "{2}{G}",
        type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, choose one —
            • Put a +1/+1 counter on target creature.
            • You gain 2 life.
        """,
    ) parsesTo abilities(
        landfallChooseOne(
            mode(counters(target("creature"), 1), targets = listOf(creatureSlot)),
            mode(gainLife(2)),
        ),
    )

    // CR 509.1b
    @Test
    fun retreatToValakut() = card(
        name = "Refuge at Emberpeak",
        cost = "{2}{R}",
        type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, choose one —
            • Target creature gets +2/+0 until end of turn.
            • Target creature can't block this turn.
        """,
    ) parsesTo abilities(
        landfallChooseOne(
            mode(pump(target("creature"), 2, 0), targets = listOf(creatureSlot)),
            mode(untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(creatureSlot)),
        ),
    )
}
