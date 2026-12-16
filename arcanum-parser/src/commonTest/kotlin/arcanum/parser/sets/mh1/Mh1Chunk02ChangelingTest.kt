package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 02: changelings (CR 702.73: every creature type), a cost reduced per creature type with a cap, a chosen creature type. Invented names, the real oracle text. */
class Mh1Chunk02ChangelingTest {

    // CR 601.2f, 118.7 (cost reduction), 702.73a (changeling), 702.4 (double strike); the cap limits the reduction to {5}
    @Test
    fun valiantChangeling() = card(
        name = "Stalwart Shapeshifter",
        cost = "{5}{W}{W}",
        type = "Creature — Shapeshifter",
        pt = "3/3",
        text = """
            This spell costs {1} less to cast for each creature type among creatures you control. This effect can't reduce the amount of mana this spell costs by more than {5}.
            Changeling (This card is every creature type.)
            Double strike
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(isSelf, CostChange.Less(ManaCost.parse("{1}")!!,
            Value.Min(listOf(Value.CountDistinct(Objects.Each(and(creature, you)), SharedQuality.CreatureType), n(5)))))),
        Keyword.Changeling,
        Keyword.DoubleStrike,
    )

    // CR 702.73a, 509.1b, 506.4 (can't block / can't be blocked)
    @Test
    fun changelingOutcast() = card(
        name = "Shifting Outcast",
        cost = "{B}",
        type = "Creature — Shapeshifter",
        pt = "1/1",
        text = """
            Changeling (This card is every creature type.)
            This creature can't block and can't be blocked.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        Ability.Static(listOf(Mechanic.CantBlock(attackers = ObjectFilter.Any), Mechanic.CantBeBlocked), affects = Affected.Objects(Objects.Self)),
    )

    // CR 702.73a, 603.6a
    @Test
    fun graveshifter() = card(
        name = "Tombturner",
        cost = "{3}{B}",
        type = "Creature — Shapeshifter",
        pt = "2/2",
        text = """
            Changeling (This card is every creature type.)
            When this creature enters, you may return target creature card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), player = Players.You), targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 702.73a
    @Test
    fun impostor() = card(
        name = "Mimic of the Fifth Rank",
        cost = "{1}{W}",
        type = "Creature — Shapeshifter",
        pt = "3/1",
        text = "Changeling (This card is every creature type.)",
    ) parsesTo abilities(Keyword.Changeling)

    // CR 702.73a, 111.1 (token with changeling)
    @Test
    fun irregularCohort() = card(
        name = "Odd Company",
        cost = "{2}{W}{W}",
        type = "Creature — Shapeshifter",
        pt = "2/2",
        text = """
            Changeling (This card is every creature type.)
            When this creature enters, create a 2/2 colorless Shapeshifter creature token with changeling.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        triggered(entersSelf, create(creatureToken("Shapeshifter", emptyList(), 2, 2, abilities = listOf(Keyword.Changeling)))),
    )

    // CR 702.73a, 614.12 (as it enters), 607.2d (chosen type), 601.2f, 118.7 (colored mana only), 613.4c
    @Test
    fun morophon() = card(
        name = "Boundless Mimic",
        cost = "{7}",
        type = "Legendary Creature — Shapeshifter",
        pt = "6/6",
        text = """
            Changeling (This card is every creature type.)
            As this creature enters, choose a creature type.
            Spells of the chosen type you cast cost {W}{U}{B}{R}{G} less to cast. This effect reduces only the amount of colored mana you pay.
            Other creatures you control of the chosen type get +1/+1.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        Ability.Static(listOf(Mechanic.Replacement(
            event = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You)))),
        )), affects = Affected.Objects(Objects.Self)),
        static(Mechanic.CostChange(and(spellFilter, ObjectFilter.Sub(SubtypeRef.Remembered("type")), you),
            CostChange.Less(ManaCost.parse("{W}{U}{B}{R}{G}")!!, n(1)), coloredOnly = true)),
        static(pt(1, 1), affects = Objects.Each(and(another, creature, you, ObjectFilter.Sub(SubtypeRef.Remembered("type"))))),
    )

    // CR 702.73a, 205.3m (artifact creature with every creature type)
    @Test
    fun universalAutomaton() = card(
        name = "Every-Construct",
        cost = "{1}",
        type = "Artifact Creature — Shapeshifter",
        pt = "1/1",
        text = "Changeling (This card is every creature type.)",
    ) parsesTo abilities(Keyword.Changeling)

    // CR 702.73a, 115.7 (becomes the target), 118.12 (counter unless its controller pays), 603.2
    @Test
    fun unsettledMariner() = card(
        name = "Wary Shifter",
        cost = "{W}{U}",
        type = "Creature — Shapeshifter",
        pt = "2/2",
        text = """
            Changeling (This card is every creature type.)
            Whenever you or a permanent you control becomes the target of a spell or ability an opponent controls, counter that spell or ability unless its controller pays {1}.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        triggered(on(EventPattern.BecomesTarget(and(permanentFilter, you), by = opponents, players = PlayerFilter.You)),
            Step.Pay(Cost(listOf(CostPart.Mana(ManaCost.parse("{1}")!!))), payer = Players.ControllerOf(Objects.EventObject(EventRole.Source)), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(Objects.EventObject(EventRole.Source))))),
    )

    // CR 702.73a, 702.2 (deathtouch)
    @Test
    fun venomousChangeling() = card(
        name = "Toxic Shapeshifter",
        cost = "{2}{B}",
        type = "Creature — Shapeshifter",
        pt = "1/3",
        text = """
            Changeling (This card is every creature type.)
            Deathtouch
        """,
    ) parsesTo abilities(Keyword.Changeling, Keyword.Deathtouch)

    // CR 702.73a, 702.17 (reach), 603.4 (intervening if)
    @Test
    fun webweaverChangeling() = card(
        name = "Spinner of Shapes",
        cost = "{3}{G}{G}",
        type = "Creature — Shapeshifter",
        pt = "3/5",
        text = """
            Changeling (This card is every creature type.)
            Reach
            When this creature enters, if there are three or more creature cards in your graveyard, you gain 5 life.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        Keyword.Reach,
        triggered(entersSelf, gainLife(5), interveningIf = Condition.Exists(inYourGraveyard(creature), atLeast = 3)),
    )
}
