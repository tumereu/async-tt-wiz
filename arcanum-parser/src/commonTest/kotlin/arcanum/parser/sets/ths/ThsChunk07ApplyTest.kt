package arcanum.parser.sets.ths

import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordActionKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.RecipientFilter
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 07: power, toughness and keywords until end of turn, an extra block, a creature that must be blocked, prevented combat damage. */
class ThsChunk07ApplyTest {
    private val upToTwoCreatures = listOf(slot("creatures", creature, min = 0, max = 2))

    // CR 508.1m (it triggers once it attacks), 611.2d (X is worked out as the ability resolves): this creature counts itself, no "other"
    @Test
    fun phalanxRunner() = card(
        name = "Phalanx Runner",
        cost = "{R}{W}",
        type = "Creature — Human Soldier",
        pt = "1/2",
        text = "Whenever this creature attacks, it gets +X/+0 until end of turn, where X is the number of attacking creatures you control.",
    ) parsesTo abilities(
        triggered(attacksSelf, untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(count(and(attacking, creature, you)), n(0)))),
    )

    // CR 205.3m (Human is a creature type), 611.2c: no targets, each Human attacking as it resolves
    @Test
    fun skybridlePegasus() = card(
        name = "Skybridle Pegasus",
        cost = "{1}{W}",
        type = "Creature — Pegasus",
        pt = "1/1",
        text = """
            Flying
            Whenever this creature attacks, each attacking Human gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, gains(Objects.Each(and(attacking, sub("Human"))), Keyword.Flying)),
    )

    // CR 509.1a: one more creature than it could block, for this turn
    @Test
    fun saltcliffChimera() = card(
        name = "Saltcliff Chimera",
        cost = "{3}{U}",
        type = "Creature — Chimera",
        pt = "1/5",
        text = """
            Flying
            {1}{W}: This creature can block an additional creature this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{1}{W}")), untilEndOfTurn(Objects.Self, Mechanic.CanBlockAdditional(1))),
    )

    // CR 115.6: "up to two" allows no target at all
    @Test
    fun pairedThrust() = card(
        name = "Paired Thrust",
        cost = "{R}",
        type = "Instant",
        text = "Up to two target creatures each get +1/+0 and gain first strike until end of turn. (They deal combat damage before creatures without first strike.)",
    ) parsesTo abilities(
        spell(pump(target("creatures"), 1, 0, has(Keyword.FirstStrike)), targets = upToTwoCreatures),
    )

    // CR 115.6, 702.15
    @Test
    fun backalleyGambit() = card(
        name = "Backalley Gambit",
        cost = "{3}{B}",
        type = "Instant",
        text = "Up to two target creatures each get +1/+1 and gain lifelink until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creatures"), 1, 1, has(Keyword.Lifelink)), targets = upToTwoCreatures),
    )

    // CR 115.6: any two creatures, not only yours
    @Test
    fun fearlessSally() = card(
        name = "Fearless Sally",
        cost = "{2}{W}",
        type = "Instant",
        text = "Up to two target creatures each get +2/+2 until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creatures"), 2, 2), targets = upToTwoCreatures),
    )

    // CR 615.1a, 510.2: combat damage only, from any source, to every player and to no permanent
    @Test
    fun guardTheHomestead() = card(
        name = "Guard the Homestead",
        cost = "{1}{G}",
        type = "Instant",
        text = "Prevent all combat damage that would be dealt to players this turn.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.Any),
            combat = true))), null, Duration.EndOfTurn))),
    )

    // CR 701.22d: once for each scry, however many cards it looks at
    @Test
    fun emberspeechAdept() = card(
        name = "Emberspeech Adept",
        cost = "{2}{R}",
        type = "Creature — Human Shaman",
        pt = "2/3",
        text = "Whenever you scry, this creature gets +2/+0 and gains first strike until end of turn.",
    ) parsesTo abilities(
        triggered(on(EventPattern.KeywordActionDone(KeywordActionKind.Scry, PlayerFilter.You)), pump(Objects.Self, 2, 0, has(Keyword.FirstStrike))),
    )

    // CR 509.1c ("if able" belongs to the requirement), 700.4 (dies), 603.3d
    @Test
    fun fetidCatoblepas() = card(
        name = "Fetid Catoblepas",
        cost = "{5}{B}",
        type = "Creature — Beast",
        pt = "3/3",
        text = """
            {2}{G}: This creature must be blocked this turn if able.
            When this creature dies, target creature an opponent controls gets -3/-3 until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{2}{G}")), untilEndOfTurn(Objects.Self, Mechanic.MustBeBlocked)),
        triggered(diesSelf, pump(target("creature"), -3, -3), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 603.6a: "it" is the creature that entered
    @Test
    fun hornedSkullsplitter() = card(
        name = "Horned Skullsplitter",
        cost = "{2}{R}",
        type = "Creature — Minotaur Berserker",
        pt = "2/2",
        text = """
            Haste
            When this creature enters, it gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(entersSelf, pump(Objects.EventObject(EventRole.After), 2, 0)),
    )
}
