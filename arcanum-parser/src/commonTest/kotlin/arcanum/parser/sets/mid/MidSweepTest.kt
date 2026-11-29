package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisEnters
import kotlin.test.Test

/**
 * MID sweep: siblings of the bugs MID's chunks found, probed before a card finds them. Invented cards with real oracle templates.
 * Here: "that many" / "that much" is the amount an earlier part of the same instructions defined (mid chunk 10's "create twice that many"
 * fix), in every reading rule, not the triggering event's amount, and with neither it isn't read.
 */
class MidSweepTest {
    private val landsYouControl = and(land, you)
    private val sacrificed = Value.Count(Objects.Bound("sacrificed"))
    private fun sacrificeAnyNumber(filter: ObjectFilter): List<Step> = listOf(
        Step.Choose(Choice.Objects(filter, n(0), null), bind = "chosen", chooser = Players.You),
        doing(Effect.Sacrifice(Objects.Bound("chosen"), postBind = "sacrificed")),
    )

    // CR 701.21a, 106.1, 608.2c: "that much" is the number of lands sacrificed; a spell has no triggering event (it was read as the event's
    // amount, nothing at all)
    @Test
    fun addThatMuchAfterSacrificingAnyNumber() = card(
        name = "Seismic Tithe",
        cost = "{1}{R}",
        type = "Sorcery",
        text = "Sacrifice any number of lands, then add that much {C}.",
    ) parsesTo abilities(
        spell(*sacrificeAnyNumber(landsYouControl).toTypedArray(),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!, times = sacrificed)), Players.You))),
    )

    // CR 701.21a, 106.1, 608.2c: "twice that much" after sacrificing any number: twice the number sacrificed
    @Test
    fun addTwiceThatMuchAfterSacrificingAnyNumber() = card(
        name = "Bloodfire Offering",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Sacrifice any number of creatures, then add twice that much {R}.",
    ) parsesTo abilities(
        spell(*sacrificeAnyNumber(creatureYouControl).toTypedArray(),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}")!!, times = Value.Times(sacrificed, 2))), Players.You))),
    )

    // CR 701.13a, 608.2c: in a trigger whose event has no amount (entering), "that many" is the number sacrificed
    @Test
    fun millThatManyAfterSacrificingInAnEntersTrigger() = card(
        name = "Graveborn Tithe",
        cost = "{2}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = "When this creature enters, sacrifice any number of lands. You mill that many cards.",
    ) parsesTo abilities(
        triggered(thisEnters, *sacrificeAnyNumber(landsYouControl).toTypedArray(), mill(sacrificed)),
    )

    private fun mill(count: Value) = doing(Effect.Mill(Players.You, count))
}
