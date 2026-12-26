package arcanum.parser.sets.vcube

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 02: graveyard and reanimation. */
class VcubeChunk02ReanimationTest {
    private val returned = Objects.Bound("returned")
    private val whileOnTheBattlefield = Condition.ObjectMatches(Objects.Self, inZone(Zone.Battlefield))
    private val enchantCreaturePutWithThis = enchant(and(creature, ObjectFilter.Is(Objects.Remembered("put onto the battlefield"))))

    /** The Aura becomes something, the creature is put onto the battlefield, the Aura attached to it, and its leaving watched. */
    private fun putAndAttach(becomes: Mechanic, card: Objects): Array<Step> = arrayOf(
        Step.Do(Effect.ApplyMechanics(listOf(becomes, has(enchantCreaturePutWithThis)), Affected.Objects(Objects.Self), Duration.Indefinitely)),
        Step.Do(Effect.Move(card, Destination(Zone.Battlefield, controller = Players.You), postBind = "returned")),
        Step.Do(Effect.Remember("put onto the battlefield", returned)),
        Step.Do(Effect.Attach(Objects.Self, toObjects(returned))),
        Step.Do(Effect.CreateDelayedTrigger(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
            Instructions(steps = listOf(Step.Do(Effect.Sacrifice(returned, by = Players.ControllerOf(returned))))))),
    )

    // CR 303.4a, 603.4, 603.7: an enchant ability for a card in a graveyard, replaced as its trigger resolves
    @Test
    fun rouseTheBones() = card(
        name = "Rouse the Bones",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature card in a graveyard
            When this Aura enters, if it's on the battlefield, it loses "enchant creature card in a graveyard" and gains "enchant creature put onto the battlefield with this Aura." Return enchanted creature card to the battlefield under your control and attach this Aura to it. When this Aura leaves the battlefield, that creature's controller sacrifices it.
            Enchanted creature gets -1/-0.
        """,
    ) parsesTo abilities(
        enchant(and(creature, inZone(Zone.Graveyard))),
        triggered(entersSelf, *putAndAttach(Mechanic.LoseAbilities(Keyword.Enchant.Kind), enchanted), interveningIf = whileOnTheBattlefield).copy(functionsIn = listOf(Zone.Battlefield)),
        static(pt(-1, 0), affects = enchanted),
    )

    // CR 205.1b: it becomes an Aura and stays an enchantment
    @Test
    fun midnightExhumersPact() = card(
        name = "Midnight Exhumer's Pact",
        cost = "{2}{B}",
        type = "Enchantment",
        text = """
            You may cast this spell as though it had flash. If you cast it any time a sorcery couldn't have been cast, the controller of the permanent it becomes sacrifices it at the beginning of the next cleanup step.
            When this enchantment enters, if it's on the battlefield, it becomes an Aura with "enchant creature put onto the battlefield with Midnight Exhumer's Pact." Put target creature card from a graveyard onto the battlefield under your control and attach this enchantment to it. When this enchantment leaves the battlefield, that creature's controller sacrifices it.
        """,
    ) parsesTo abilities(
        static(Mechanic.InstantSpeed),
        static(Mechanic.DelayedTriggerAsEnters(stepBegins(TurnStep.Cleanup, PlayerFilter.Any),
            Instructions(steps = listOf(Step.Do(Effect.Sacrifice(Objects.SelfAfter, by = Players.ControllerOf(Objects.SelfAfter))))),
            condition = Condition.CastOutsideSorceryTiming(Objects.Self))),
        triggered(entersSelf, *putAndAttach(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Aura")))), target("card")),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard)))), interveningIf = whileOnTheBattlefield).copy(functionsIn = listOf(Zone.Battlefield)),
    )

    // CR 101.4: each player chooses in turn order, then all of them are put onto the battlefield at once
    @Test
    fun sharedUnearthing() = card(
        name = "Shared Unearthing",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Each player puts a creature card from their graveyard onto the battlefield.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true, steps = listOf(
            Step.Choose(Choice.Objects(and(creature, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("player")))), n(1), n(1)),
                bind = "chosen", chooser = Players.Bound("player")),
            move(Objects.Bound("chosen"), Zone.Battlefield),
        ))),
    )

    @Test
    fun riteOfTheRecurringDream() = card(
        name = "Rite of the Recurring Dream",
        cost = "{2}{B}",
        type = "Enchantment",
        text = "Sacrifice a creature, Return this enchantment to its owner's hand: Return target creature card from your graveyard to the battlefield. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(sacrificeA(creature), CostPart.ReturnToHand(CostObjects.Self)), move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(creature))), rules = asSorcery),
    )

    // CR 701.9b
    @Test
    fun shatteredReverie() = card(
        name = "Shattered Reverie",
        cost = "{X}{B}",
        type = "Sorcery",
        text = "Target player discards X cards at random.",
    ) parsesTo abilities(
        spell(Step.Do(Effect.Discard(Players.Target("player"), Value.Announced("X"), ObjectFilter.Any, random = true)),
            targets = listOf(targetPlayer), announced = listOf("X")),
    )

    @Test
    fun dirgeForTwo() = card(
        name = "Dirge for Two",
        cost = "{B}{B}",
        type = "Sorcery",
        text = "Target player discards two cards at random.",
    ) parsesTo abilities(
        spell(Step.Do(Effect.Discard(Players.Target("player"), n(2), ObjectFilter.Any, random = true)), targets = listOf(targetPlayer)),
    )
}
