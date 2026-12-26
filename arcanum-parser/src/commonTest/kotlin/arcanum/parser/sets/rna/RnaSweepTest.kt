package arcanum.parser.sets.rna

import arcanum.api.Choice
import arcanum.api.Effect
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA sweep: siblings of the set's parser fixes, probed with invented cards. */
class RnaSweepTest {
    private val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))

    // CR 608.2h, 608.2c (chunk 09's Consume, the plain edict): "its" after "Target player sacrifices a creature" is the sacrificed creature as
    // it last existed, not the spell
    @Test
    fun itsPowerAfterAPlainEdictIsTheSacrificedCreature() = card(
        name = "Rnasweep Tithe of Flesh", cost = "{2}{B}", type = "Sorcery",
        text = "Target player sacrifices a creature. You gain life equal to its power.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(creature, theirs), n(1), n(1)), bind = "sacrificed", chooser = Players.Target("player")),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            doing(Effect.GainLife(Players.You, power(Objects.Bound("sacrificed")))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 608.2h: likewise after "Target player exiles a creature they control"
    @Test
    fun itsPowerAfterAnExileOfTheirChoiceIsTheExiledCreature() = card(
        name = "Rnasweep Banishing Tithe", cost = "{2}{W}", type = "Sorcery",
        text = "Target player exiles a creature they control. You gain life equal to its power.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(creature, theirs), n(1), n(1)), bind = "chosen", chooser = Players.Target("player")),
            move(Objects.Bound("chosen"), arcanum.api.Zone.Exile),
            doing(Effect.GainLife(Players.You, power(Objects.Bound("chosen")))),
            targets = listOf(targetPlayer),
        ),
    )
}
