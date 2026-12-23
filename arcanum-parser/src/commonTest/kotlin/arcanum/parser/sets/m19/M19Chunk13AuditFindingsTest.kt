package arcanum.parser.sets.m19

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals

/** Chunk 13 of M19: the audit's doubts on four cards read before, each a false alarm its model answers: a delayed trigger copying
 * only the next instant or sorcery, a return from the graveyard, a Fog's empty recipient filter and the span of a counted sacrifice. */
class M19Chunk13AuditFindingsTest {
    /** The audit's doubt: no "once" marker beside the duration. A delayed trigger without `repeats` triggers only the next time its
     * event happens and its duration only ends it unused ([Effect.CreateDelayedTrigger]): "When you next cast ... this turn". */
    // CR 603.7b (the next time only), 707.10, 707.10c (the copy keeps the targets unless new ones are chosen)
    @Test
    fun doublecast() = card(
        name = "Reflected Casting",
        cost = "{R}{R}",
        type = "Sorcery",
        text = "When you next cast an instant or sorcery spell this turn, copy that spell. You may choose new targets for the copy.",
    ) parsesTo abilities(
        spell(doing(Effect.CreateDelayedTrigger(
            trigger = youCast(and(or(instant, sorcery), spellFilter)),
            instructions = Instructions(steps = listOf(
                doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true)),
            )),
            duration = Duration.EndOfTurn,
            repeats = false,
        ))),
    )

    /** The audit's "incorrect": no graveyard zone stated. The engine works it out from the move of this card onto the battlefield
     * (`Functioning`, as for unearth): the ability works only in the graveyard, played in M19Chunk13AuditFindingsScenariosTest. */
    // CR 113.6m ("Return this card from your graveyard": only from the graveyard), 400.7 (the returned card is a new object)
    @Test
    fun reassemblingSkeleton() = card(
        name = "Rattlebone Revenant",
        cost = "{1}{B}",
        type = "Creature — Skeleton Warrior",
        pt = "1/1",
        text = "{1}{B}: Return this card from your graveyard to the battlefield tapped.",
    ) parsesTo abilities(
        activated(manaCost("{1}{B}"), move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")),
    )

    /** The audit's doubt: the empty recipient filter. A [RecipientFilter] with neither objects nor players is any recipient, so the
     * combat damage to players, creatures and planeswalkers is all prevented (played in M19Chunk13AuditFindingsScenariosTest). */
    // CR 615.1a, 510.2 (all combat damage), 120.1a (to a battle, creature or planeswalker), 514.2 (prevention ends with the turn)
    @Test
    fun rootSnare() = card(
        name = "Tangleroot Hush",
        cost = "{1}{G}",
        type = "Instant",
        text = "Prevent all combat damage that would be dealt this turn.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(
            mechanics = listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(), combat = true))),
            affects = null,
            duration = Duration.EndOfTurn,
        ))),
    )

    /** The audit's doubt: the sacrifice's span covers "two artifacts", not "Sacrifice two artifacts". A cost part that chooses objects
     * spans the objects' phrase (`Cost.spans`: "a creature" in "Sacrifice a creature"), so the short span is the intended one. */
    // CR 603.2, 601.2i (a cast trigger), 111.1 (a token); CR 602.2b, 601.2h (two artifacts sacrificed as the cost)
    @Test
    fun saiMasterThopterist() {
        val printed = card(
            name = "Mira, Thopter Tinker",
            cost = "{2}{U}",
            type = "Legendary Creature — Human Artificer",
            pt = "1/4",
            text = """
                Whenever you cast an artifact spell, create a 1/1 colorless Thopter artifact creature token with flying.
                {1}{U}, Sacrifice two artifacts: Draw a card.
            """,
        )
        printed parsesTo abilities(
            triggered(youCast(artifact), create(creatureToken("Thopter", emptyList(), 1, 1, abilities = listOf(Keyword.Flying),
                types = listOf(CardType.Artifact, CardType.Creature)))),
            activated(cost(mana("{1}{U}"), CostPart.Sacrifice(CostObjects.Choose(artifact, count = n(2)))), draw(1)),
        )
        val draw = arcanum.parser.OracleParser.parse(printed).abilities[1] as Ability.Activated
        assertEquals(listOf("{1}{U}", "two artifacts"), draw.cost.spans.map { it.of(draw.text!!) })
    }
}
