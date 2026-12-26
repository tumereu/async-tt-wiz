package arcanum.parser.sets.ogw

import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Objects
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/* Siblings of the misreads OGW's cards found: what "it" and "that creature" name after a spell that targets something. */
class OgwSweepTest {
    private fun soldier(name: String, text: String) = card(name = name, cost = "{1}{W}", type = "Creature — Human Soldier", pt = "1/1", text = text)
    private val targetsThis = youCast(ObjectFilter.Targets(Objects.Self))

    // CR 601.2c, 608.2c: heroic: "it" is this creature, the spell would be "that spell"
    @Test
    fun itIsThisCreatureAfterASpellThatTargetsIt() {
        soldier("Hero of Letters", "Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on it.") parsesTo abilities(
            triggered(targetsThis, counters(Objects.Self, Value.Fixed(1))).copy(abilityWord = "Heroic"),
        )
        soldier("Hero of Signs", "Heroic — Whenever you cast a spell that targets this creature, it gains flying until end of turn.") parsesTo abilities(
            triggered(targetsThis, gains(Objects.Self, Keyword.Flying)).copy(abilityWord = "Heroic"),
        )
        soldier("Hero of Runes", "Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on this creature. It gains haste until end of turn.") parsesTo abilities(
            triggered(targetsThis, counters(Objects.Self, Value.Fixed(1)), gains(Objects.Self, Keyword.Haste)).copy(abilityWord = "Heroic"),
        )
    }

    // CR 601.2c, 608.2c: "that creature" is the target the trigger is about
    @Test
    fun thatCreatureIsTheTargetTheTriggerIsAbout() {
        soldier("Mentor of Letters", "Whenever you cast a spell that targets a creature you control, put a +1/+1 counter on that creature.") parsesTo abilities(
            triggered(youCast(ObjectFilter.Targets(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.You))))), counters(Objects.EventObject(EventRole.Targeted), Value.Fixed(1))),
        )
    }
}
