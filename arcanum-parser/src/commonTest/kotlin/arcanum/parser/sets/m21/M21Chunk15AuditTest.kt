package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 15: two audit doubts, both false alarms, shown by a test. The invented names carry the oracle text of the real cards. */
class M21Chunk15AuditTest {
    // CR 701.23, 608.2c: the search's land is bound "land" by the put-onto-the-battlefield step, so the untap hits the fetched land
    @Test
    fun vaultedPassage() = card(name = "Vaulted Passage", cost = null, type = "Land",
        text = "{T}, Sacrifice this land: Search your library for a basic land card, put it onto the battlefield tapped, then shuffle. Then if you control four or more lands, untap that land.") parsesTo abilities(
        Ability.Activated(
            Cost(listOf(CostPart.TapSelf, CostPart.Sacrifice(CostObjects.Self))),
            Instructions(steps = listOf(
                Step.Do(Effect.Search(Players.You, basicLand(), max = n(1), zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
                Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, tapped = true), postBind = "land")),
                Step.Do(Effect.Shuffle(Players.You)),
                Step.If(Condition.Exists(and(land, you), atLeast = 4), then = listOf(Step.Do(Effect.Untap(Objects.Bound("land"))))),
            )),
            anyTime,
        ),
    )

    // CR 603.6a (enters), 613.4c, 110.2 and 603.10a: "that player" is the controller of the creature as it died (the event's player)
    @Test
    fun grimWurm() = card(name = "Grim Wurm", cost = "{3}{B}{B}{B}", type = "Creature — Phyrexian Wurm", pt = "6/5", text = """
        When this creature enters, creatures your opponents control get -2/-2 until end of turn.
        Whenever a creature an opponent controls dies, that player loses 2 life.
    """) parsesTo abilities(
        triggered(entersSelf, pump(Objects.Each(creatureOpponentControls), -2, -2)),
        triggered(on(EventPattern.ZoneChange(creatureOpponentControls, from = Zone.Battlefield, to = Zone.Graveyard)), loseLife(2, Players.EventPlayer)),
    )
}
