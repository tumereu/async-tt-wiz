package arcanum.parser

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.CostChange
import arcanum.api.Effect
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Costs that read the spell's targets (CR 601.2f), on invented cards. */
class CostPerTargetWordingsTest {
    private fun self(mechanic: Mechanic) = Ability.Static(listOf(mechanic), affects = Affected.Objects(Objects.Self))
    private val thisSpell = ObjectFilter.Is(Objects.Self)
    private val tapThem = Ability.Spell(arcanum.api.Instructions(
        targets = listOf(TargetSlot("creatures", TargetKind.Objects(ObjectFilter.Type(CardType.Creature)), Value.Fixed(0), Value.Fixed(5))),
        steps = listOf(Step.Do(Effect.Tap(Objects.Target("creatures"))))))
    /** The creatures this spell targets, whatever its slots are named (CR 601.2c). */
    private val creatures = Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature), ObjectFilter.TargetedBy(Objects.Self))))

    // CR 601.2f: "for each target creature"
    @Test
    fun lessForEachTarget() = card(
        name = "Sweeping Hush",
        cost = "{5}",
        type = "Sorcery",
        text = "This spell costs {1} less to cast for each target creature.\nTap up to five target creatures.",
    ) parsesTo abilities(self(Mechanic.CostChange(thisSpell, CostChange.Less(ManaCost.parse("{1}")!!, Value.Count(creatures)))), tapThem)

    // CR 601.2f (strive's template): "for each target beyond the first"
    @Test
    fun moreForEachTargetBeyondTheFirst() = card(
        name = "Striving Hush",
        cost = "{R}",
        type = "Sorcery",
        text = "This spell costs {1}{R} more to cast for each target creature beyond the first.\nTap up to five target creatures.",
    ) parsesTo abilities(self(Mechanic.CostChange(thisSpell, CostChange.More(ManaCost.parse("{1}{R}")!!,
        Value.Max(listOf(Value.Fixed(0), Value.Difference(Value.Count(creatures), Value.Fixed(1))))))), tapThem)

    // CR 601.2f: each creature type among the targets once (CR 205.3m)
    @Test
    fun moreForEachCreatureTypeAmongTargets() = card(
        name = "Typed Hush",
        cost = null,
        type = "Sorcery",
        text = "This spell costs {B}{B} more to cast for each creature type among target creatures.\nTap up to five target creatures.",
    ) parsesTo abilities(self(Mechanic.CostChange(thisSpell, CostChange.More(ManaCost.parse("{B}{B}")!!,
        Value.CountDistinct(creatures, SharedQuality.CreatureType)))), tapThem)

    // CR 601.2f, 115.1: "target creature" is counted among targets that may be something else, in a slot of another name
    @Test
    fun targetCreaturesAmongTargetPermanents() = card(
        name = "Sundering Hush",
        cost = "{5}",
        type = "Sorcery",
        text = "This spell costs {1} less to cast for each target creature.\nDestroy any number of target artifacts and/or creatures.",
    ) parsesTo abilities(
        self(Mechanic.CostChange(thisSpell, CostChange.Less(ManaCost.parse("{1}")!!, Value.Count(creatures)))),
        Ability.Spell(arcanum.api.Instructions(
            targets = listOf(TargetSlot("permanent", TargetKind.Objects(ObjectFilter.Or(listOf(ObjectFilter.Type(CardType.Artifact), ObjectFilter.Type(CardType.Creature)))),
                Value.Fixed(0), null)),
            steps = listOf(Step.Do(Effect.Destroy(Objects.Target("permanent")))))),
    )

    // CR 601.2f: on the other side of the table
    @Test
    fun opponentsSpellsTargetingThisCostMore() = card(
        name = "Warded Hound",
        cost = "{1}",
        type = "Creature — Dog",
        pt = "1/1",
        text = "Spells your opponents cast that target this creature cost {2} more to cast.",
    ) parsesTo abilities(self(Mechanic.CostChange(
        ObjectFilter.And(listOf(ObjectFilter.Category(ObjectCategory.Spell), ObjectFilter.ControlledBy(PlayerFilter.Opponent), ObjectFilter.Targets(objects = Objects.Self))),
        CostChange.More(ManaCost.parse("{2}")!!, Value.Fixed(1)))))

    // CR 601.2f, 115.9b: the same for your own spells, and as a reduction
    @Test
    fun yourSpellsTargetingThisCostLess() = card(
        name = "Harrowby Warhorse",
        cost = "{3}{G}",
        type = "Creature — Horse",
        pt = "4/4",
        text = "Spells you cast that target this creature cost {2} less to cast.\nSpells your opponents cast that target this creature cost {1} less to cast.",
    ) parsesTo abilities(
        self(Mechanic.CostChange(
            ObjectFilter.And(listOf(ObjectFilter.Category(ObjectCategory.Spell), ObjectFilter.ControlledBy(PlayerFilter.You), ObjectFilter.Targets(objects = Objects.Self))),
            CostChange.Less(ManaCost.parse("{2}")!!, Value.Fixed(1)))),
        self(Mechanic.CostChange(
            ObjectFilter.And(listOf(ObjectFilter.Category(ObjectCategory.Spell), ObjectFilter.ControlledBy(PlayerFilter.Opponent), ObjectFilter.Targets(objects = Objects.Self))),
            CostChange.Less(ManaCost.parse("{1}")!!, Value.Fixed(1)))),
    )

    // CR 601.2f, 303.4b: one kind of spell; what this Aura is attached to
    @Test
    fun auraSpellsTargetingTheEnchantedCreatureCostLess() = card(
        name = "Girded Spine",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = "Enchant creature\nAura spells you cast that target enchanted creature cost {3} less to cast.",
    ) parsesTo abilities(
        arcanum.api.Keyword.Enchant(TargetKind.Objects(ObjectFilter.Type(CardType.Creature))),
        self(Mechanic.CostChange(
            ObjectFilter.And(listOf(ObjectFilter.Sub(arcanum.api.Subtype("Aura")), ObjectFilter.Category(ObjectCategory.Spell),
                ObjectFilter.ControlledBy(PlayerFilter.You), ObjectFilter.Targets(objects = Objects.AttachedTo(Objects.Self)))),
            CostChange.Less(ManaCost.parse("{3}")!!, Value.Fixed(1)))),
    )

    // CR 601.2f, 115.9b: a player or any such permanent among the targets
    @Test
    fun opponentsSpellsTargetingYouOrYourPermanentsCostMore() = card(
        name = "Warden of the Causeway",
        cost = "{2}{U}",
        type = "Enchantment",
        text = "Spells your opponents cast that target you or a permanent you control cost {2} more to cast.",
    ) parsesTo abilities(self(Mechanic.CostChange(
        ObjectFilter.And(listOf(ObjectFilter.Category(ObjectCategory.Spell), ObjectFilter.ControlledBy(PlayerFilter.Opponent), ObjectFilter.Targets(
            objects = Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Category(ObjectCategory.Permanent), ObjectFilter.ControlledBy(PlayerFilter.You)))),
            players = arcanum.api.Players.You))),
        CostChange.More(ManaCost.parse("{2}")!!, Value.Fixed(1)))))
}
