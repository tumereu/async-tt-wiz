package arcanum.parser.sets.reaudit2

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Re-audit fixes, lane 2 batch 05 (push 2026-12-22): a sibling of a fixed misread that no card test covered. The others' card tests are in
 * their sets' chunk tests; the misreads are played in Reaudit2Fixes05ScenariosTest. The card is invented: a new name, the real card's oracle
 * text.
 */
class Reaudit2Fixes05Test {
    // Chainer, Dementia Master (a sibling of Infernal Vessel): "That creature is black and is a Nightmare in addition to its other creature
    // types" of the instruction putting it onto the battlefield applies as it enters, not after (CR 611.2e); "is black" sets its colour (CR 105.3)
    @Test
    fun blackNightmareAsItEnters() = card(
        name = "Dread Warden R05", cost = "{3}{B}{B}{B}", type = "Legendary Creature — Human Minion", pt = "3/3",
        text = "{B}{B}{B}, Pay 3 life: Put target creature card from a graveyard onto the battlefield under your control. That creature is black " +
            "and is a Nightmare in addition to its other creature types.",
    ) parsesTo abilities(
        activated(cost(mana("{B}{B}{B}"), CostPart.PayLife(Value.Fixed(3))),
            Step.Do(Effect.Move(target("card"), Destination(Zone.Battlefield, controller = Players.You, entersAs = listOf(
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Black))),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Nightmare")))),
            )), postBind = "returned")),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )
}
