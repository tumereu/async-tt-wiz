package arcanum.parser.sets.frf

import arcanum.api.Affected
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 10h: creatures that must block, and a player other than their controller choosing how. */
class FrfChunk10hChosenBlocksTest {
    private fun mustBlock(creatures: ObjectFilter): Step =
        Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MustBlock(ObjectFilter.Any)), Affected.Objects(Objects.Each(creatures)), Duration.EndOfTurn))

    // CR 509.1c (the requirement, on every creature an opponent controls while the turn lasts, 611.2c) and 509.1a (who chooses the blocks); 508.5, 603.2c
    @Test
    fun mercilessBlockmaster() = card(
        name = "Merciless Blockmaster",
        cost = "{3}{B}",
        type = "Creature — Orc Warrior",
        pt = "3/3",
        text = """
            Whenever a creature you control attacks, defending player loses 1 life and you gain 1 life.
            {3}{R/W}{R/W}: Creatures your opponents control block this turn if able, and you choose how those creatures block.
        """.trimIndent(),
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(creatureYouControl)), loseLife(1, Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object))), gainLife(1)),
        activated(cost(mana("{3}{R/W}{R/W}")),
            mustBlock(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Opponent))),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.YouChooseTheirBlocks), Affected.Players(Players.Each(PlayerFilter.Opponent)), Duration.EndOfTurn))),
    )

    // CR 509.1c: the requirement alone, their controllers choosing how
    @Test
    fun callToTheShieldwall() = card(
        name = "Call to the Shieldwall",
        cost = "{1}{R}",
        type = "Sorcery",
        text = "Creatures with flying block this turn if able.",
    ) parsesTo abilities(
        spell(mustBlock(and(creature, ObjectFilter.HasKeyword(arcanum.api.Keyword.Flying)))),
    )
}
