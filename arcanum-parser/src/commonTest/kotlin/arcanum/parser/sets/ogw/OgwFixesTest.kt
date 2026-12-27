package arcanum.parser.sets.ogw

import arcanum.api.Condition
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/* OGW's fixes: "that creature" after a spell with a single target is that target. */
class OgwFixesTest {
    // CR 115.9c, 601.2c, 608.2c: "that creature" is what the spell targets, and "it" after it too; the spell itself would be "that spell"
    @Test
    fun loki() {
        val thatCreature = Objects.EventObject(EventRole.Targeted)
        card(
            name = "Sly Usurper",
            cost = "{1}{R}{R}",
            type = "Legendary Creature — God",
            pt = "3/3",
            text = "Whenever you cast a spell that targets only a single creature, gain control of that creature until end of turn. " +
                "If it's your turn, untap that creature and it gains haste until end of turn.",
        ) parsesTo abilities(
            triggered(youCast(and(spellFilter, ObjectFilter.SingleTarget(creature, distinct = true))),
                untilEndOfTurn(thatCreature, Mechanic.ControlledBy(Players.You)),
                ifThen(Condition.YourTurn, untapIt(thatCreature), gains(thatCreature, Keyword.Haste))),
        )
    }
}
