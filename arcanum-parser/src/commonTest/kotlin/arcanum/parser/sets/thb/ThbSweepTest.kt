package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** THB sweep: siblings of the parser fixes found while working the set: what "that creature" names in a delayed trigger that waits for a
 * step, a Saga chapter's lone choice kept for a later chapter, and "blocked by this creature". The names are invented. */
class ThbSweepTest {
    private fun atEndOfCombat(vararg steps: Step): Step = doing(Effect.CreateDelayedTrigger(
        Trigger.On(EventPattern.StepBegins(TurnStep.EndOfCombat, PlayerFilter.Any)), Instructions(steps = steps.toList())))
    private fun atNextEndStep(vararg steps: Step): Step = doing(Effect.CreateDelayedTrigger(
        Trigger.On(EventPattern.StepBegins(TurnStep.End, PlayerFilter.Any)), Instructions(steps = steps.toList())))

    // CR 603.7c, 509.3c, 509.3d: the delayed trigger's own event (end of combat beginning) names no creature: "that creature", the other
    // combatant of the block trigger, is fixed as the block trigger resolves
    @Test
    fun gazingBasilisk() = card(
        name = "Gazing Sweep Basilisk", cost = "{3}{G}", type = "Creature — Basilisk", pt = "1/4",
        text = "Whenever this creature blocks or becomes blocked by a non-Wall creature, destroy that creature at end of combat.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(
            EventPattern.Block(ObjectFilter.Is(Objects.Self), and(not(sub("Wall")), creature), perAttacker = true),
            EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), and(not(sub("Wall")), creature), perBlocker = true))),
            Step.Bind(Objects.EventObject(EventRole.OtherCombatant), "event other-combatant"),
            Step.Bind(Objects.EventObject(EventRole.Object), "event object"),
            atEndOfCombat(destroy(Objects.Bound("event other-combatant")))),
    )

    // CR 603.7c, 510.3a: the creature dealt combat damage, fixed as the damage trigger resolves
    @Test
    fun staringLizard() = card(
        name = "Staring Sweep Lizard", cost = "{2}{G}", type = "Creature — Lizard", pt = "1/4",
        text = "Whenever this creature deals combat damage to a creature, destroy that creature at end of combat.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(objects = creature), combat = true)),
            Step.Bind(Objects.EventObject(EventRole.Object), "event object"),
            atEndOfCombat(destroy(Objects.Bound("event object")))),
    )

    // CR 603.7c, 608.2c: an upkeep trigger's event names no creature: "that creature" is the target named before
    @Test
    fun tollingBell() = card(
        name = "Tolling Sweep Bell", cost = "{4}", type = "Artifact",
        text = "At the beginning of your upkeep, tap target creature. Sacrifice that creature at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            tapIt(target("creature")),
            atNextEndStep(Step.Do(Effect.Sacrifice(target("creature"), by = Players.You))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 714.2, 607.2d: a chapter that only chooses a creature type keeps it on the Saga for chapter II's "the chosen type" (as a chapter
    // that only chooses a card name does)
    @Test
    fun tribalChronicle() = card(
        name = "Chronicle of Sweep Kin", cost = "{2}{G}", type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Choose a creature type.
            II — Creatures you control of the chosen type get +2/+2 until end of turn.
            III — Draw a card.
        """,
    ) parsesTo abilities(
        chapter(1, Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You)),
        chapter(2, untilEndOfTurn(Objects.Each(and(creature, you, ObjectFilter.Sub(SubtypeRef.Remembered("type")))), pt(2, 2))),
        chapter(3, draw(1)),
    )

    // CR 509.1h, 608.2h: the creatures it blocked, as it last existed after being sacrificed
    @Test
    fun shieldMartyr() = card(
        name = "Sweep Shield Martyr", cost = "{1}{W}", type = "Creature — Human Soldier", pt = "0/3",
        text = "Sacrifice this creature: Each creature blocked by this creature gets -2/-2 until end of turn.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), pump(Objects.Each(and(creature, ObjectFilter.BlockedBy(Objects.Self))), -2, -2)),
    )
}
