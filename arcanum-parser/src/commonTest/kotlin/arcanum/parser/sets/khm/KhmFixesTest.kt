package arcanum.parser.sets.khm

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KHM fixes: a supertype or colour beside a creature type in an "or" list describes the same creatures; a number chosen at random. */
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

    // CR 701.6a (counter), 701.17a (mill), 608.2g (cast while it resolves), 608.2h ("its controller", "that spell" as it last existed): the number
    // is chosen at random, nobody chooses it and no die is rolled (CR 706); the cards exiled and not cast go to the bottom in a random order
    @Test
    fun tibaltsTrickery() = card(
        name = "Khmfx Trickster's Ruse", cost = "{1}{R}", type = "Instant",
        text = "Counter target spell. Choose 1, 2, or 3 at random. Its controller mills that many cards, then exiles cards from the top of their library until they exile a nonland card with a different name than that spell. They may cast that card without paying its mana cost. Then they put the exiled cards on the bottom of their library in a random order.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            Step.Choose(Choice.Number(Value.Fixed(1), Value.Fixed(3)), bind = "random", chooser = Players.You, atRandom = true),
            doing(Effect.Mill(Players.ControllerOf(target("spell")), Value.Bound("random"))),
            doing(Effect.RevealUntil(and(nonland, ObjectFilter.Not(ObjectFilter.SameNameAs(target("spell")))), library = Players.ControllerOf(target("spell")),
                count = Value.Fixed(1), reveal = false, into = Zone.Exile, foundBind = "found", restBind = "rest")),
            Step.May(listOf(doing(Effect.Cast(Objects.Bound("found"), PlayKind.Cast, withoutPaying = true, caster = Players.ControllerOf(target("spell"))))),
                Players.ControllerOf(target("spell"))),
            doing(Effect.Move(Objects.Where(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("rest"))), ObjectFilter.InZone(Zone.Exile)),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            targets = listOf(slot("spell", spellFilter)),
        ),
    )
}
