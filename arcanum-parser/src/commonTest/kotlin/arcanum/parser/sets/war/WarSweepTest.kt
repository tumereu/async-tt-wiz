package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.DefinitionChecks
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * WAR sweep: siblings of the set's parser and definition fixes. Chunk 03 found the definition check reading a replacement's "instead"
 * instructions against the event of the trigger that gave it, not the event they replace; the other parts that run with the replaced or
 * prevented event are checked here the same way. Chunk 08 kept "any other target" off an earlier target; "another target creature that player
 * controls" read as the whole text is checked here too.
 */
class WarSweepTest {
    private val cast = Trigger.On(EventPattern.Cast(ObjectFilter.Type(CardType.Instant), PlayerFilter.You))
    private val resolvingToGraveyard = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Affected), from = Zone.Stack, to = Zone.Graveyard, resolving = true)

    /** A cast trigger giving the spell it saw cast [mechanic] (as Feather's "exile it instead … as it resolves"). */
    private fun givenOnCast(mechanic: Mechanic) = CardDefinition(Layout.Normal, listOf(FaceDefinition("Wsw Echo Warden", abilities = listOf(
        Ability.Triggered(cast, Instructions(steps = listOf(Step.Do(Effect.SpellGets(Objects.EventObject(EventRole.Object), listOf(mechanic))))))))))

    private fun exile(role: EventRole) = Instructions(steps = listOf(Step.Do(Effect.Move(Objects.EventObject(role), Destination(Zone.Exile)))))

    // CR 115.3, 601.2c: "another target creature that player controls" as the whole text (Mutiny; the same sentence read only with another
    // after it): a creature of the first target's controller, not the first target (it read "that player" as an event's player)
    @Test
    fun anotherTargetCreatureThatPlayerControlsAsTheWholeText() = card(
        name = "Wsw Turncoat Order",
        cost = "{R}",
        type = "Sorcery",
        text = "Target creature an opponent controls deals damage equal to its power to another target creature that player controls.",
    ) parsesTo abilities(
        spell(damage(Value.Of(arcanum.api.NumericProperty.Power, target("creature"), arcanum.api.Combine.Single), toObjects(target("second creature")),
            source = target("creature")),
            targets = listOf(slot("creature", creatureOpponentControls),
                TargetSlot("second creature", TargetKind.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(arcanum.api.Players.ControllerOf(target("creature")))))),
                    min = n(1), max = n(1), distinctFrom = listOf("creature")))),
    )

    // CR 603.11, 614.1a: a replacement's linked "when … this way" trigger reads the event it replaced (the zone change's card, "before"), not
    // the cast event of the trigger that created the replacement; a role neither event has is still a problem
    @Test
    fun aReplacementsLinkedTriggerReadsTheReplacedEvent() {
        assertEquals(emptyList(), DefinitionChecks.problems(givenOnCast(Mechanic.Replacement(resolvingToGraveyard, instead = exile(EventRole.Before),
            whenApplied = exile(EventRole.Before)))))
        assertEquals(1, DefinitionChecks.problems(givenOnCast(Mechanic.Replacement(resolvingToGraveyard, instead = exile(EventRole.Before),
            whenApplied = exile(EventRole.Defender)))).size)
    }

    // CR 614.1a: a replacement's condition is checked as the event would happen, with that event as the trigger event
    @Test
    fun aReplacementsConditionReadsTheReplacedEvent() {
        assertEquals(emptyList(), DefinitionChecks.problems(givenOnCast(Mechanic.Replacement(resolvingToGraveyard, instead = exile(EventRole.Before),
            condition = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), ObjectFilter.Type(CardType.Instant))))))
    }

    // CR 615.5: a prevention's additional instructions run with the damage it prevented: its source is that event's source
    @Test
    fun aPreventionsAdditionalInstructionsReadThePreventedDamage() {
        val prevention = Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(Objects.Affected), RecipientFilter(players = PlayerFilter.Any)),
            additional = exile(EventRole.Source))
        assertEquals(emptyList(), DefinitionChecks.problems(givenOnCast(prevention)))
    }
}
