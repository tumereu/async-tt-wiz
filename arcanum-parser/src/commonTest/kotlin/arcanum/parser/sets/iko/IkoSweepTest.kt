package arcanum.parser.sets.iko

import arcanum.api.Ability
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Status
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO sweep: siblings of the parser fixes found while working the set (Solid Footing's "it" after "As long as enchanted creature …",
 * ELD's "its controller"): "it", "its" and "it's" after an attached subject are the attached object, not the Aura or Equipment. */
class IkoSweepTest {
    private fun aura(name: String, line: String) = card(name = name, cost = "{1}{W}", type = "Enchantment — Aura", text = "Enchant creature\n$line")
    private fun equipment(name: String, line: String) = card(name = name, cost = "{1}", type = "Artifact — Equipment", text = "$line\nEquip {2}")
    private val attachedTo: Objects = Objects.AttachedTo(Objects.Self)
    private val eventObject: Objects = Objects.EventObject(EventRole.Object)
    private fun about(filter: ObjectFilter) = Condition.ObjectMatches(attachedTo, filter)
    private fun withAura(vararg rest: Ability) = abilities(enchant(creature), *rest)
    private fun withEquip(vararg rest: Ability) = abilities(*rest, equip("{2}"))
    private fun attachedSub(name: String) = ObjectFilter.Attached(attachments = sub(name))

    // CR 303.4, 611.3a: "it" after "As long as enchanted creature is tapped" is the enchanted creature, not the Aura
    @Test
    fun asLongAsEnchantedCreatureIsTappedItGets() = aura("Iko Sweep Weary Mantle", "As long as enchanted creature is tapped, it gets +2/+2.") parsesTo
        withAura(static(pt(2, 2), affects = attachedTo, condition = about(tapped)))

    // CR 301.5, 611.3a: the same for an untapped equipped creature
    @Test
    fun asLongAsEquippedCreatureIsUntappedItHas() = equipment("Iko Sweep Watchful Visor", "As long as equipped creature is untapped, it has hexproof.") parsesTo
        withEquip(static(has(Keyword.Hexproof), affects = attachedTo, condition = about(not(tapped))))

    // CR 303.4, 611.3a: "as long as it has a +1/+1 counter on it" after "Enchanted creature gets": the enchanted creature's counters
    @Test
    fun enchantedCreatureGetsAsLongAsItHasACounter() = aura("Iko Sweep Swelling Mantle", "Enchanted creature gets +2/+2 as long as it has a +1/+1 counter on it.") parsesTo
        withAura(static(pt(2, 2), affects = attachedTo, condition = about(ObjectFilter.HasCounter(p1p1, 1))))

    // CR 303.4, 301.5: "as long as it's equipped" is about the enchanted creature (an Aura is never equipped)
    @Test
    fun enchantedCreatureGetsAsLongAsItsEquipped() = aura("Iko Sweep Arming Mantle", "Enchanted creature gets +2/+0 as long as it's equipped.") parsesTo
        withAura(static(pt(2, 0), affects = attachedTo, condition = about(attachedSub("Equipment"))))

    // CR 301.5, 303.4: the same for an equipped creature that's enchanted
    @Test
    fun equippedCreatureGetsAsLongAsItsEnchanted() = equipment("Iko Sweep Warded Gauntlet", "Equipped creature gets +2/+2 as long as it's enchanted.") parsesTo
        withEquip(static(pt(2, 2), affects = attachedTo, condition = about(attachedSub("Aura"))))

    // CR 303.4: regression: "as long as it's untapped" after a restriction on the enchanted creature
    @Test
    fun enchantedCreatureCantBlockAsLongAsItsUntapped() = aura("Iko Sweep Idle Shackle", "Enchanted creature can't block as long as it's untapped.") parsesTo
        withAura(static(Mechanic.CantBlock(ObjectFilter.Any), affects = attachedTo, condition = about(not(tapped))))

    // CR 303.4: regression: a type condition on the enchanted creature, "it" that creature
    @Test
    fun asLongAsEnchantedCreatureIsAWolfOrWerewolf() = aura("Iko Sweep Moonfang Mantle", "As long as enchanted creature is a Wolf or a Werewolf, it gets +2/+2.") parsesTo
        withAura(static(pt(2, 2), affects = attachedTo, condition = about(or(sub("Wolf"), sub("Werewolf")))))

    // CR 303.4: regression: "it's your turn" isn't about any object
    @Test
    fun enchantedCreatureGetsAsLongAsItsYourTurn() = aura("Iko Sweep Eager Mantle", "Enchanted creature gets +1/+1 as long as it's your turn.") parsesTo
        withAura(static(pt(1, 1), affects = attachedTo, condition = Condition.YourTurn))

    // CR 509.1h, 603.2: "each creature blocking it" in a trigger on the equipped creature becoming blocked: blocking that creature (the
    // Equipment blocks nothing)
    @Test
    fun equippedCreatureBecomesBlockedDamagesEachCreatureBlockingIt() = equipment("Iko Sweep Flaring Brand",
        "Whenever equipped creature becomes blocked, it deals 2 damage to each creature blocking it.") parsesTo withEquip(
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(attachedTo), ObjectFilter.Any)),
            damage(2, toObjects(Objects.Each(and(creature, ObjectFilter.Blocking(eventObject)))), source = eventObject)))

    // CR 509.1h: the same in a trigger on any creature you control becoming blocked
    @Test
    fun creatureYouControlBecomesBlockedDamagesEachCreatureBlockingIt() = card(
        name = "Iko Sweep Thornback Captain", cost = "{2}{R}", type = "Creature — Human Warrior", pt = "2/2",
        text = "Whenever a creature you control becomes blocked, it deals 1 damage to each creature blocking it.",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesBlocked(and(creature, you), ObjectFilter.Any)),
            damage(1, toObjects(Objects.Each(and(creature, ObjectFilter.Blocking(eventObject)))), source = eventObject)))

    // CR 608.2c: "it gets +1/+1 … for each other creature you control": other than "it", the equipped creature attacking alone (the
    // Equipment isn't a creature)
    @Test
    fun equippedCreatureAttacksAloneGetsForEachOtherCreature() = equipment("Iko Sweep Lone Banner",
        "Whenever equipped creature attacks alone, it gets +1/+1 until end of turn for each other creature you control.") parsesTo withEquip(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(attachedTo), alone = true)),
            untilEndOfTurn(eventObject, arcanum.api.Mechanic.ModifyPowerToughness(
                count(and(not(ObjectFilter.Is(eventObject)), creature, you)), count(and(not(ObjectFilter.Is(eventObject)), creature, you))))))

    // CR 608.2c: the same with "each other attacking creature"
    @Test
    fun equippedCreatureAttacksGetsForEachOtherAttackingCreature() = equipment("Iko Sweep Rallying Banner",
        "Whenever equipped creature attacks, it gets +1/+0 until end of turn for each other attacking creature.") parsesTo withEquip(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(attachedTo))),
            untilEndOfTurn(eventObject, arcanum.api.Mechanic.ModifyPowerToughness(
                count(and(not(ObjectFilter.Is(eventObject)), ObjectFilter.HasStatus(Status.Attacking), creature)), n(0)))))

    // CR 603.2, 608.2h: regression: "its toughness" in a trigger on the enchanted creature attacking is that creature's
    @Test
    fun enchantedCreatureAttacksGetsItsToughness() = aura("Iko Sweep Bulwark Charge",
        "Whenever enchanted creature attacks, it gets +X/+0 until end of turn, where X is its toughness.") parsesTo withAura(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(attachedTo))),
            untilEndOfTurn(eventObject, arcanum.api.Mechanic.ModifyPowerToughness(toughness(eventObject), n(0)))))

}
