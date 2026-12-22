package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 03: jump-start (CR 702.133a: cast from your graveyard by discarding a card as an additional cost, then exiled whenever it would
 * leave the stack) on instants and sorceries: a creature you control dealing its power to a target player, a punisher whose target opponent
 * decides, damage counting the instant and sorcery cards you own in exile and in your graveyard, a tap with damage to the creature's
 * controller, pumps, a token copy and draws. The test cards are invented, with the real cards' oracle text. */
class GrnChunk03JumpStartTest {
    private val jumpStart = "Jump-start (You may cast this card from your graveyard by discarding a card in addition to paying its other costs. Then exile this card.)"
    private val creatureSlot = slot("creature", creature)

    // CR 120.3, 608.2h: the creature you control is the source, dealing damage equal to its power as the spell resolves; CR 115.1: two targets,
    // a creature you control and any player; CR 702.133a
    @Test
    fun graviticPunch() = card(
        name = "Gravity Haymaker",
        cost = "{3}{R}",
        type = "Sorcery",
        text = """
            Target creature you control deals damage equal to its power to target player.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(damage(power(target("creature")), Recipients(players = Players.Target("player")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), targetPlayer)),
        Keyword.JumpStart,
    )

    // CR 608.2d: the target opponent, not the caster, chooses whether the spell deals them 4 damage; "If that player doesn't" is that choice
    // declined (CR 608.2c), and only then do you draw three cards; CR 702.133a
    @Test
    fun riskFactor() = card(
        name = "Hazard Wager",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Target opponent may have Hazard Wager deal 4 damage to them. If that player doesn't, you draw three cards.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(
            Step.Pay(steps = listOf(damage(4, Recipients(players = Players.Target("opponent")))), payer = Players.Target("opponent"), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), draw(3)),
            targets = listOf(targetOpponent),
        ),
        Keyword.JumpStart,
    )

    // CR 608.2h: counted as the spell resolves: instant and sorcery cards you own in exile and those in your graveyard (CR 404.1, 406.1: one
    // owner's cards in each); CR 120.3; CR 702.133a
    @Test
    fun beaconBolt() = card(
        name = "Pharos Bolt",
        cost = "{1}{U}{R}",
        type = "Sorcery",
        text = """
            Pharos Bolt deals damage to target creature equal to the total number of instant and sorcery cards you own in exile and in your graveyard.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(damage(count(and(or(instant, sorcery), or(inZone(Zone.Exile), inZone(Zone.Graveyard)), ObjectFilter.OwnedBy(PlayerFilter.You))),
            toObjects(target("creature"))), targets = listOf(creatureSlot)),
        Keyword.JumpStart,
    )

    // CR 121.1; CR 702.133a
    @Test
    fun chemistersInsight() = card(
        name = "Chemist's Hunch",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Draw two cards.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(draw(2)),
        Keyword.JumpStart,
    )

    // CR 115.4: any target; CR 120.3; CR 702.133a (a sorcery cast this way keeps its timing, CR 117.1a)
    @Test
    fun directCurrent() = card(
        name = "Live Wire Jolt",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = """
            Live Wire Jolt deals 2 damage to any target.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(damage(2, toAny), targets = listOf(anyTarget)),
        Keyword.JumpStart,
    )

    // CR 611.2a, 702.9a: +1/+1 and flying until end of turn; CR 702.133a
    @Test
    fun maximizeAltitude() = card(
        name = "Optimize Elevation",
        cost = "{U}",
        type = "Sorcery",
        text = """
            Target creature gets +1/+1 and gains flying until end of turn.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 1, has(Keyword.Flying)), targets = listOf(creatureSlot)),
        Keyword.JumpStart,
    )

    // CR 611.2a, 702.10a: +1/+1 and haste until end of turn; CR 702.133a
    @Test
    fun maximizeVelocity() = card(
        name = "Optimize Momentum",
        cost = "{R}",
        type = "Sorcery",
        text = """
            Target creature gets +1/+1 and gains haste until end of turn.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 1, has(Keyword.Haste)), targets = listOf(creatureSlot)),
        Keyword.JumpStart,
    )

    // CR 707.2, 111.2: a token copy of a creature you control, created under your control; CR 702.133a
    @Test
    fun quasiduplicate() = card(
        name = "Pseudoreplicate",
        cost = "{1}{U}{U}",
        type = "Sorcery",
        text = """
            Create a token that's a copy of target creature you control.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(doing(Effect.CreateToken(TokenSpec.CopyOf(target("creature")), n(1), Players.You)), targets = listOf(slot("creature", creatureYouControl))),
        Keyword.JumpStart,
    )

    // CR 121.1; CR 702.133a
    @Test
    fun radicalIdea() = card(
        name = "Wild Notion",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Draw a card.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(draw(1)),
        Keyword.JumpStart,
    )

    // CR 701.26a; CR 608.2h: "that creature's controller" is the target's controller as the spell resolves, dealt 2 damage (CR 120.3);
    // CR 702.133a
    @Test
    fun sonicAssault() = card(
        name = "Sonic Shove",
        cost = "{1}{U}{R}",
        type = "Instant",
        text = """
            Tap target creature. Sonic Shove deals 2 damage to that creature's controller.
            $jumpStart
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creature")), damage(2, Recipients(players = Players.ControllerOf(target("creature")))), targets = listOf(creatureSlot)),
        Keyword.JumpStart,
    )
}
