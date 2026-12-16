package arcanum.parser.sets.iko

import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO fixes 2: an Equipment's trigger on the equipped creature dealing damage ("Kusari-Gama"): "each other creature" isn't about the
 * Equipment, and "defending player" is the player the equipped creature attacks. */
class IkoFixes2Test {
    private fun equipment(name: String, line: String) = card(name = name, cost = "{3}", type = "Artifact — Equipment", text = "$line\nEquip {3}")
    private val attachedTo: Objects = Objects.AttachedTo(Objects.Self)
    private fun defendingOf(objects: Objects) = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(objects)))

    // CR 608.2c, 508.5: "each other creature" is other than the blocking creature dealt damage (the Equipment isn't a creature); "defending
    // player" is the player the equipped creature, the damage's source, attacks
    @Test
    fun equipmentDealsThatMuchToEachOtherCreatureDefendingPlayerControls() = equipment("Iko Fix Chain Sickle",
        "Whenever equipped creature deals damage to a blocking creature, this Equipment deals that much damage to each other creature defending player controls.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Is(attachedTo), RecipientFilter(objects = and(ObjectFilter.HasStatus(Status.Blocking), creature)))),
            damage(Value.EventAmount, toObjects(Objects.Each(and(not(ObjectFilter.Is(Objects.EventObject(EventRole.Object))), creature,
                defendingOf(Objects.EventObject(EventRole.Source)))))),
        ),
        equip("{3}"),
    )

    // CR 508.5: an attack trigger whose effect names the Equipment (as Heart-Piercer Bow): "defending player" is the equipped creature's,
    // not one the Equipment would attack
    @Test
    fun equipmentNamedInAnAttackTriggerDamagesTargetCreatureDefendingPlayerControls() = equipment("Iko Fix Spark Flail",
        "Whenever equipped creature attacks, this Equipment deals 1 damage to target creature defending player controls.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(attachedTo))), damage(1, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature, defendingOf(Objects.EventObject(EventRole.Object)))))),
        equip("{3}"),
    )
}
