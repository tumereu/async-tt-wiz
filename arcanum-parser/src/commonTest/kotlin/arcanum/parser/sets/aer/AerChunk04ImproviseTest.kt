package arcanum.parser.sets.aer

import arcanum.api.CardType
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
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

/** AER chunk 04: improvise (CR 702.126a), alone and beside the abilities the set's improvise cards have, two of them with {X} in the cost. */
class AerChunk04ImproviseTest {
    private val improvise = "Improvise (Your artifacts can help cast this spell. Each artifact you tap after you're done activating mana abilities pays for {1}.)"
    private val x = Value.Announced("X")
    private val artifactCreature: List<CardType> = listOf(CardType.Artifact, CardType.Creature)

    // CR 508.1d
    @Test
    fun bulwarkFlattener() = card(
        name = "Bulwark Flattener",
        cost = "{7}",
        type = "Artifact Creature — Juggernaut",
        text = """
            $improvise
            This creature attacks each combat if able.
        """,
        pt = "7/5",
    ) parsesTo abilities(
        Keyword.Improvise,
        static(Mechanic.MustAttack()),
    )

    @Test
    fun ironhideTinker() = card(
        name = "Ironhide Tinker",
        cost = "{5}{U}",
        type = "Creature — Vedalken Artificer",
        text = """
            $improvise
            Hexproof (This creature can't be the target of spells or abilities your opponents control.)
        """,
        pt = "4/4",
    ) parsesTo abilities(
        Keyword.Improvise,
        Keyword.Hexproof,
    )

    // CR 107.3a: the X of the mana cost in both sentences
    @Test
    fun clashOnTheCauseway() = card(
        name = "Clash on the Causeway",
        cost = "{X}{B}",
        type = "Sorcery",
        text = """
            $improvise
            Target creature gets -X/-X until end of turn. You gain X life.
        """,
    ) parsesTo abilities(
        Keyword.Improvise,
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(x, -1), Value.Times(x, -1))),
            doing(Effect.GainLife(Players.You, x)),
            targets = listOf(slot("creature", creature)),
            announced = listOf("X"),
        ),
    )

    @Test
    fun furiousColossus() = card(
        name = "Furious Colossus",
        cost = "{5}{R}",
        type = "Creature — Giant",
        text = """
            $improvise
            Trample, haste
        """,
        pt = "4/4",
    ) parsesTo abilities(
        Keyword.Improvise,
        Keyword.Trample,
        Keyword.Haste,
    )

    // CR 509.1b
    @Test
    fun mireLugger() = card(
        name = "Mire Lugger",
        cost = "{6}{B}",
        type = "Creature — Insect",
        text = """
            $improvise
            This creature can't be blocked by artifact creatures.
        """,
        pt = "5/5",
    ) parsesTo abilities(
        Keyword.Improvise,
        static(Mechanic.CantBeBlockedBy(and(artifact, creature))),
    )

    @Test
    fun millhouseConstructor() = card(
        name = "Millhouse Constructor",
        cost = "{5}",
        type = "Artifact Creature — Assembly-Worker",
        text = improvise,
        pt = "3/3",
    ) parsesTo abilities(
        Keyword.Improvise,
    )

    @Test
    fun skyclawSovereign() = card(
        name = "Skyclaw Sovereign",
        cost = "{4}{R}{R}",
        type = "Creature — Cat Dragon",
        text = """
            $improvise
            Flying
            {1}{R}: This creature gets +2/+0 until end of turn.
        """,
        pt = "4/4",
    ) parsesTo abilities(
        Keyword.Improvise,
        Keyword.Flying,
        activated(manaCost("{1}{R}"), pump(Objects.Self, 2, 0)),
    )

    // CR 602.1a: an audit was unsure whether the cost's second span should cover "Sacrifice" too; it is the objects' phrase, "an artifact"
    // (Cost.spans), and the model is right
    @Test
    fun harbingerOfTorment() = card(
        name = "Harbinger of Torment",
        cost = "{5}{B}{B}",
        type = "Creature — Demon",
        text = """
            $improvise
            Flying
            At the beginning of your end step, each opponent discards a card.
            {1}{B}, Sacrifice an artifact: Target creature gets -2/-2 until end of turn.
        """,
        pt = "5/5",
    ) parsesTo abilities(
        Keyword.Improvise,
        Keyword.Flying,
        triggered(yourEndStep, discard(1, Players.Each(PlayerFilter.Opponent))),
        activated(cost(mana("{1}{B}"), sacrificeA(artifact)), pump(target("creature"), -2, -2), targets = listOf(slot("creature", creature))),
    )

    @Test
    fun rogueThopterwright() = card(
        name = "Rogue Thopterwright",
        cost = "{3}{U}{R}",
        type = "Creature — Human Artificer",
        text = """
            $improvise
            When this creature enters, create two 1/1 colorless Thopter artifact creature tokens with flying.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        Keyword.Improvise,
        triggered(entersSelf, create(creatureToken("Thopter", emptyList(), 1, 1, listOf(Keyword.Flying), types = artifactCreature), count = n(2))),
    )

    // CR 118.12a
    @Test
    fun scathingClang() = card(
        name = "Scathing Clang",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            $improvise
            Counter target spell unless its controller pays {3}.
        """,
    ) parsesTo abilities(
        Keyword.Improvise,
        spell(
            Step.Pay(manaCost("{3}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            targets = listOf(slot("spell", spellFilter)),
        ),
    )

    @Test
    fun dismantleAndLearn() = card(
        name = "Dismantle and Learn",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = """
            $improvise
            Draw three cards.
        """,
    ) parsesTo abilities(
        Keyword.Improvise,
        spell(draw(3)),
    )

    // CR 700.4
    @Test
    fun craftyQuartermaster() = card(
        name = "Crafty Quartermaster",
        cost = "{4}{B}",
        type = "Creature — Human Artificer",
        text = """
            $improvise
            Whenever a nontoken artifact you control is put into a graveyard from the battlefield, create a 1/1 colorless Servo artifact creature token.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        Keyword.Improvise,
        triggered(dies(and(not(token), artifact, you)), create(creatureToken("Servo", emptyList(), 1, 1, types = artifactCreature))),
    )

    @Test
    fun gearshopBruiser() = card(
        name = "Gearshop Bruiser",
        cost = "{3}{R}",
        type = "Creature — Human Artificer",
        text = """
            $improvise
            Menace
        """,
        pt = "3/3",
    ) parsesTo abilities(
        Keyword.Improvise,
        Keyword.Menace,
    )

    // CR 701.23a, 107.3a
    @Test
    fun whirlOfIngenuity() = card(
        name = "Whirl of Ingenuity",
        cost = "{X}{U}{U}{U}",
        type = "Instant",
        text = """
            $improvise
            Search your library for an artifact card with mana value X or less, put it onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Improvise,
        spell(
            search(and(artifact, ObjectFilter.ManaValue(Comparison.AtMost, x))),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle,
            announced = listOf("X"),
        ),
    )

    @Test
    fun galewindMarauders() = card(
        name = "Galewind Marauders",
        cost = "{4}{U}{U}",
        type = "Creature — Human Artificer",
        text = """
            $improvise
            Flying
        """,
        pt = "4/3",
    ) parsesTo abilities(
        Keyword.Improvise,
        Keyword.Flying,
    )
}
