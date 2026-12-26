package arcanum.parser.sets.vcube

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 09: the top creature card of a graveyard. */
class VcubeChunk09GraveyardOrderTest {
    // CR 404.2: the topmost creature card, not the top card if it's a creature card; CR 400.7, 603.7c: the creature it becomes gains haste and is
    // exiled at the next end step, any player's
    private val returnsTheTop = Objects.Bound("returned").let { returned ->
        spell(
            doing(Effect.Move(Objects.TopOfGraveyard(Players.You, creature), Destination(Zone.Battlefield), postBind = "returned")),
            gains(returned, Keyword.Haste),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(move(returned, Zone.Exile, postBind = "exiled"))))),
        )
    }

    // CR 404.2
    @Test
    fun hastyExhumation() = card(
        name = "Hasty Exhumation",
        cost = "{1}{B}",
        type = "Instant",
        text = "Return the top creature card of your graveyard to the battlefield. That creature gains haste until end of turn. " +
            "Exile it at the beginning of the next end step.",
    ) parsesTo abilities(returnsTheTop)

    // CR 702.27a
    @Test
    fun danseOfTheInterred() = card(
        name = "Danse of the Interred",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            Buyback {2} (You may pay an additional {2} as you cast this spell. If you do, put this card into your hand as it resolves.)
            Return the top creature card of your graveyard to the battlefield. That creature gains haste until end of turn. Exile it at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Buyback(manaCost("{2}")),
        returnsTheTop,
    )
}
