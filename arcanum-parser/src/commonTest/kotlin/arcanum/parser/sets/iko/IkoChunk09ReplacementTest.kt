package arcanum.parser.sets.iko

import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 09: replacement: creatures that enter with counters, and the ten gain lands. Invented names, the real cards' oracle text. */
class IkoChunk09ReplacementTest {
    // CR 614.1c, 122.6, 702.36 (flash)
    @Test
    fun adaptiveShimmerer() = card(
        name = "Adaptive Glimmerer", cost = "{5}", type = "Creature — Insect", pt = "0/0",
        text = """
            Flash
            This creature enters with three +1/+1 counters on it.
        """,
    ) parsesTo abilities(Keyword.Flash, entersWith(p1p1, n(3)))

    // CR 614.1c, 107.3 (X as the permanent enters is the X of the spell)
    @Test
    fun ivyElemental() = card(
        name = "Briar Elemental", cost = "{X}{G}", type = "Creature — Elemental", pt = "0/0",
        text = "This creature enters with X +1/+1 counters on it.",
    ) parsesTo abilities(entersWith(p1p1, Value.CastX(of = arcanum.api.Objects.Self)))

    // CR 614.1c, 602.1, 701.23 (target player searches their own library)
    @Test
    fun fertilid() = card(
        name = "Fertile Sprite", cost = "{2}{G}", type = "Creature — Elemental", pt = "0/0",
        text = """
            This creature enters with two +1/+1 counters on it.
            {1}{G}, Remove a +1/+1 counter from this creature: Target player searches their library for a basic land card, puts it onto the battlefield tapped, then shuffles.
        """,
    ) parsesTo abilities(
        entersWith(p1p1, n(2)),
        activated(cost(mana("{1}{G}"), CostPart.RemoveCounters(p1p1, n(1), from = CostObjects.Self)),
            Step.ForEach(arcanum.api.Each.Players(Players.Target("player")), "player", listOf(
                Step.Do(Effect.Search(Players.Bound("player"), basicLand(), max = n(1), zones = listOf(Zone.Library), bind = "found", searcher = Players.Bound("player"))),
                move(arcanum.api.Objects.Bound("found"), Zone.Battlefield, tapped = true),
                Step.Do(Effect.Shuffle(Players.Bound("player")))), together = true),
            targets = listOf(targetPlayer)),
    )

    // CR 305.1, 614.1c (enters tapped), 603.6a, 119.1, 605.1a
    @Test
    fun gainLands() {
        listOf("B" to "R", "G" to "W", "U" to "B", "B" to "G", "R" to "G", "W" to "B", "U" to "R", "G" to "U", "W" to "U", "R" to "W").forEachIndexed { i, (a, b) ->
            card(
                name = "Gainland Version $i", cost = null, type = "Land",
                text = """
                    This land enters tapped.
                    When this land enters, you gain 1 life.
                    {T}: Add {$a} or {$b}.
                """,
            ) parsesTo abilities(entersTapped, triggered(entersSelf, gainLife(1)), addEither(a, b))
        }
    }
}
