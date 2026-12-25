package arcanum.parser.sets.xln

import arcanum.api.Ability
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals

/** XLN chunk 13: the audit's doubts on three cards read before, each a false alarm its model answers: the role of a creature "dealt
 * damage this turn", the span of a discard cost and the controller of lands another player puts onto the battlefield. */
class XlnChunk13AuditFindingsTest {
    private val dealtDamageThisTurn = ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()), role = EventRole.Object)

    /** The audit's doubt: whether `ThisTurn(Damage(any, to = {}), role = Object)` is the creature dealt the damage or the one dealing
     * it. In a damage event the [EventRole.Object] is what was dealt damage and [EventRole.Source] what dealt it
     * ([ObjectFilter.ThisTurn]), so the model reads "was dealt damage"; the engine scenario shows a creature that only dealt damage
     * isn't a legal target. */
    // CR 603.2 (an enters trigger), 115.1 (a target), 120.1 (dealt damage), 701.8 (destroy)
    @Test
    fun fathomFleetCutthroat() = card(
        name = "Brinewake Cutthroat",
        cost = "{3}{B}",
        type = "Creature — Human Pirate",
        pt = "3/3",
        text = "When this creature enters, destroy target creature an opponent controls that was dealt damage this turn.",
    ) parsesTo abilities(
        triggered(entersSelf, destroy(target("creature")),
            targets = listOf(slot("creature", and(creature, opponents, dealtDamageThisTurn)))),
    )

    /** The audit's doubt: the discard's span covers "a card", not "Discard a card". A cost part that chooses objects spans the objects'
     * phrase (`Cost.spans`: "two cards" in "Discard two cards"), so the short span is the intended one; spans have no rules meaning. */
    // CR 602.2b, 601.2h (the {T} and the discard paid as the cost), 701.9a (discard), 121.1 (draw)
    @Test
    fun rummagingGoblin() {
        val printed = card(
            name = "Rifling Goblin",
            cost = "{2}{R}",
            type = "Creature — Goblin Rogue",
            pt = "1/1",
            text = "{T}, Discard a card: Draw a card.",
        )
        printed parsesTo abilities(
            activated(cost(tap, discardACard), draw(1)),
        )
        val rummage = arcanum.parser.OracleParser.parse(printed).abilities[0] as Ability.Activated
        assertEquals(listOf("{T}", "a card"), rummage.cost.spans.map { it.of(rummage.text!!) })
    }

    /** The audit's doubt: the move of the found cards names no controller. [arcanum.api.Destination.controller] null is the player
     * putting them there (CR 110.2a), and inside the target player's `Step.May` that player searches, puts and shuffles, so the lands
     * enter under the searcher's control, not the caster's; the engine scenario plays it with a third player casting. */
    // CR 406.1 (exile), 608.2h ("that many": the creatures exiled), 701.23a (search), 110.2a (put onto the battlefield by that player)
    @Test
    fun settleTheWreckage() = card(
        name = "Quell the Onslaught",
        cost = "{2}{W}{W}",
        type = "Instant",
        text = "Exile all attacking creatures target player controls. That player may search their library for that many basic land cards, put those cards onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        spell(
            move(Objects.Each(and(creature, attacking, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Exile,
                postBind = "exiled"),
            Step.May(
                listOf(
                    doing(Effect.Search(Players.Target("player"), basicLand(), max = Value.Count(Objects.Bound("exiled")),
                        zones = listOf(Zone.Library), bind = "found", searcher = Players.Target("player"))),
                    move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
                    doing(Effect.Shuffle(Players.Target("player"))),
                ),
                player = Players.Target("player"),
            ),
            targets = listOf(targetPlayer),
        ),
    )
}
