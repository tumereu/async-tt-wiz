package arcanum.parser.sets.khm

import arcanum.api.Color
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Supertype
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KHM fixes: a supertype or colour beside a creature type in an "or" list describes the same creatures. */
class KhmFixesTest {
    // CR 205.4a, 205.3m: "snow or Zombie creatures" are creatures that are snow or Zombies, not every snow permanent
    @Test
    fun snowOrZombieCreatures() = card(
        name = "Khmfx Frost Banner", cost = "{2}{U}{B}", type = "Enchantment",
        text = "Snow or Zombie creatures you control get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(or(ObjectFilter.Super(Supertype.Snow), sub("Zombie")), creature, you))),
    )

    // CR 105.2, 205.3m: likewise a colour: white creatures or Zombie creatures, not every white permanent
    @Test
    fun whiteOrZombieCreatures() = card(
        name = "Khmfx Pale Banner", cost = "{2}{W}{B}", type = "Enchantment",
        text = "White or Zombie creatures you control get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(or(ObjectFilter.OfColor(arcanum.api.ColorRef.Literal(Color.White)), sub("Zombie")), creature, you))),
    )
}
