package arcanum.parser.sets.vcube

import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE, the sweep: siblings of the set's parser fixes. */
class VcubeSweepTest {
    private val nontokenDies = dies(and(not(token), creatureYouControl))
    private fun echo(name: String, text: String, of: Objects) = card(
        name = name,
        cost = "{2}{U}",
        type = "Enchantment",
        text = text,
    ) parsesTo abilities(triggered(nontokenDies,
        doing(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Exile), postBind = "exiled")),
        doing(Effect.CreateToken(TokenSpec.CopyOf(of), n(1), Players.You))))

    // CR 603.10a, 608.2h, 707.2: after "exile it", "that creature" is still the one that died; "that card" is the exiled card
    @Test
    fun exileItThenACopyOfThatCreature() = echo("Vcube Exiling Echo",
        "Whenever a nontoken creature you control dies, exile it. Create a token that's a copy of that creature.", Objects.EventObject(EventRole.Before))

    @Test
    fun exileItThenACopyOfThatCard() = echo("Vcube Interring Echo",
        "Whenever a nontoken creature you control dies, exile it. Create a token that's a copy of that card.", Objects.Bound("exiled"))

    // CR 602.2b, 608.2h: "that creature" is what the ability targeted, not the ability nor this enchantment
    @Test
    fun anAbilityThatTargetsACreature() = card(
        name = "Vcube Attentive Grove",
        cost = "{G}",
        type = "Enchantment",
        text = "Whenever you activate an ability that targets a creature, put a +1/+1 counter on that creature.",
    ) parsesTo abilities(triggered(
        on(EventPattern.Activate(ObjectFilter.Any, PlayerFilter.You, ability = ObjectFilter.Targets(Objects.Each(creature)))),
        counters(Objects.EventObject(EventRole.Targeted))))
}
