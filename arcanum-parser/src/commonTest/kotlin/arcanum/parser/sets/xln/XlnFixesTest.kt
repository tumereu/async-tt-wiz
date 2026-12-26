package arcanum.parser.sets.xln

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.EventPattern
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN fixes: "you cast it" names the player who cast it (CR 601.2a) and "your hand" a hand that player owns (CR 400.3), in a
 * condition, a creature that entered and a cast trigger. */
class XlnFixesTest {
    // CR 614.1c, 601.2a, 400.3: the counter only when you cast it from a hand you own
    @Test
    fun hallowedHearthKami() = card(
        name = "Hallowed Hearth Kami",
        cost = "{2}{W}",
        type = "Creature — Spirit",
        pt = "2/2",
        text = "This creature enters with a divinity counter on it if you cast it from your hand.",
    ) parsesTo abilities(
        Ability.Static(
            mechanics = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(CounterKind.Named("divinity"), Value.Fixed(1))))),
            affects = Affected.Objects(Objects.Self),
            condition = Condition.CastFrom(Zone.Hand, Objects.Self, by = PlayerFilter.You, owner = PlayerFilter.You),
        ),
    )

    // CR 603.4, 601.2a: "if you cast it" about this creature: you cast it, from anywhere
    @Test
    fun ifYouCastItIsTheCaster() = card(
        name = "Tidecaller Herald",
        cost = "{2}{U}",
        type = "Creature — Merfolk",
        pt = "2/2",
        text = "When this creature enters, if you cast it, draw a card.",
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), interveningIf = Condition.CastFrom(null, Objects.Self, by = PlayerFilter.You)),
    )

    // CR 603.2, 601.2a: a creature you control that you cast from a graveyard (any graveyard), not one an opponent cast
    @Test
    fun gravecallWarden() = card(
        name = "Gravecall Warden",
        cost = "{2}{B}",
        type = "Creature — Zombie Cleric",
        pt = "2/2",
        text = "Whenever this creature or another creature you control enters, if that creature entered from a graveyard or you cast it from a graveyard, draw a card.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(creatureYouControl, from = Zone.Graveyard, to = Zone.Battlefield),
            EventPattern.ZoneChange(and(creature, you, ObjectFilter.WasCast(from = Zone.Graveyard, by = PlayerFilter.You)), to = Zone.Battlefield),
        )), draw(1)),
    )

    // CR 601.2a, 400.3: "from your hand" is a card you own, so not one cast from an opponent's hand
    @Test
    fun whenYouCastASpellFromYourHand() = card(
        name = "Sunbound Herald",
        cost = "{3}{R}",
        type = "Enchantment",
        text = "Whenever you cast a spell from your hand, you gain 1 life.",
    ) parsesTo abilities(
        triggered(Trigger.On(EventPattern.Cast(ObjectFilter.OwnedBy(PlayerFilter.You), PlayerFilter.You, from = Zone.Hand)), gainLife(1)),
    )
}
