package arcanum.parser.sets.rna

import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.RecipientFilter
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 16: the audit's doubts on two cards read before, a becomes-blocked trigger and all combat damage prevented. */
class RnaChunk16AuditFindingsTest {
    /** The audit's doubt: once per combat or once per blocker. "Becomes blocked" with no "by a creature" is once per combat
     * (`perBlocker = false`), and the one resolution shrinks each blocker once (played in RnaChunk16AuditFindingsScenariosTest). */
    // CR 509.3c (becomes blocked: once per combat), 509.3d (only "by a creature" triggers per blocker), 611.2c (the blockers then)
    @Test
    fun plagueWight() = card(
        name = "Gravecrawl Wight",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "2/1",
        text = "Whenever this creature becomes blocked, each creature blocking it gets -1/-1 until end of turn.",
    ) parsesTo abilities(
        triggered(
            on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), ObjectFilter.Any, perBlocker = false)),
            pump(Objects.Each(and(creature, ObjectFilter.Blocking(Objects.Self))), -1, -1),
        ),
    )

    /** The audit's doubt: the empty recipient filter. A [RecipientFilter] with neither objects nor players is any recipient, so
     * the combat damage to players, creatures and planeswalkers is all prevented (played in RnaChunk16AuditFindingsScenariosTest). */
    // CR 615.1a, 510.2 (all combat damage), 514.2 (the prevention ends with the turn)
    @Test
    fun rootSnare() = card(
        name = "Bramblebind Snare",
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
}
