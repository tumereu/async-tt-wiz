package arcanum.parser.sets.m13

import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 chunk 01: the Auras (enchant, CR 303.4, 702.5) and the Equipment (equip, CR 301.5, 702.6). */
class M13Chunk01EnchantEquipTest {
    private fun aura(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Enchantment — Aura", text = text)
    private fun equipment(name: String, text: String) = card(name = name, cost = "{2}", type = "Artifact — Equipment", text = text)

    /** "At the beginning of your upkeep, put a +1/+1 counter on equipped creature if it's <quality>." The "if" at the end isn't an intervening one
     * (CR 603.4): it triggers each upkeep and asks about the creature, never the Equipment, as it resolves (CR 608.2c). */
    private fun upkeepCounterIf(quality: ObjectFilter) = triggered(yourUpkeep, ifThen(Condition.ObjectMatches(equipped, quality), counters(equipped)))

    // ---- Auras

    // CR 702.14a, 702.14c, 613.1f, 613.4c
    @Test
    fun moltenVigorMark() = aura("Molten Vigor Mark", "{1}{R}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has mountainwalk. (It can't be blocked as long as defending player controls a Mountain.)
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Landwalk(sub("Mountain"), "Mountainwalk")), affects = enchanted),
    )

    // CR 509.1b, 613.4c
    @Test
    fun witheringCanker() = aura("Withering Canker", "{B}", """
        Enchant creature
        Enchanted creature gets -1/-1 and can't block.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(-1, -1), Mechanic.CantBlock(attackers = ObjectFilter.Any), affects = enchanted),
    )

    // CR 603.6a, 119.3
    @Test
    fun murkpactBoon() = aura("Murkpact Boon", "{1}{B}", """
        Enchant creature
        When this Aura enters, you lose 1 life.
        Enchanted creature gets +3/+1.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, loseLife(1)),
        static(pt(3, 1), affects = enchanted),
    )

    // CR 603.6a, 119.3
    @Test
    fun dawnlitBoon() = aura("Dawnlit Boon", "{1}{W}", """
        Enchant creature
        When this Aura enters, you gain 3 life.
        Enchanted creature gets +1/+3.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, gainLife(3)),
        static(pt(1, 3), affects = enchanted),
    )

    // CR 502.3; 602.5, 605.1a: mana abilities are activated abilities too, and no exception is made for them
    @Test
    fun barnacleShackles() = aura("Barnacle Shackles", "{1}{U}{U}", """
        Enchant artifact or creature
        Enchanted permanent doesn't untap during its controller's untap step and its activated abilities can't be activated.
    """) parsesTo abilities(
        enchant(or(artifact, creature)),
        static(Mechanic.DoesntUntap, Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
    )

    // CR 702.15b
    @Test
    fun bloodkinBrand() = aura("Bloodkin Brand", "{3}{B}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has lifelink. (Damage dealt by the creature also causes its controller to gain that much life.)
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Lifelink), affects = enchanted),
    )

    // CR 508.1c, 509.1b
    @Test
    fun quietResolve() = aura("Quiet Resolve", "{1}{W}", """
        Enchant creature
        Enchanted creature can't attack or block.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(attackers = ObjectFilter.Any), affects = enchanted),
    )

    // CR 702.19b; 400.7e, 603.6c: the card it became in the graveyard is what returns
    @Test
    fun feralGrudge() = aura("Feral Grudge", "{G}", """
        Enchant creature
        Enchanted creature gets +2/+0 and has trample.
        When this Aura is put into a graveyard from the battlefield, return it to its owner's hand.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 0), has(Keyword.Trample), affects = enchanted),
        triggered(diesSelf, move(Objects.EventObject(EventRole.After), Zone.Hand)),
    )

    // CR 509.1b
    @Test
    fun cutpursesLesson() = aura("Cutpurse's Lesson", "{3}{U}", """
        Enchant creature
        Enchanted creature gets +2/+0 and can't be blocked.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 0), Mechanic.CantBeBlocked, affects = enchanted),
    )

    // ---- Equipment

    // CR 702.11b, 611.2c
    @Test
    fun bandOfTidewaterIsle() = equipment("Band of Tidewater Isle", """
        {2}: Equipped creature gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)
        At the beginning of your upkeep, put a +1/+1 counter on equipped creature if it's blue.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(
        activated(manaCost("{2}"), gains(equipped, Keyword.Hexproof)),
        upkeepCounterIf(ObjectFilter.OfColor(Color.Blue)),
        equip("{1}"),
    )

    @Test
    fun bandOfMosswild() = equipment("Band of Mosswild", """
        Equipped creature has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        At the beginning of your upkeep, put a +1/+1 counter on equipped creature if it's green.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(
        static(has(Keyword.Trample), affects = equipped),
        upkeepCounterIf(ObjectFilter.OfColor(Color.Green)),
        equip("{1}"),
    )

    @Test
    fun bandOfSunfield() = equipment("Band of Sunfield", """
        Equipped creature has vigilance. (Attacking doesn't cause it to tap.)
        At the beginning of your upkeep, put a +1/+1 counter on equipped creature if it's white.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(
        static(has(Keyword.Vigilance), affects = equipped),
        upkeepCounterIf(ObjectFilter.OfColor(Color.White)),
        equip("{1}"),
    )

    @Test
    fun bandOfCinderpeak() = equipment("Band of Cinderpeak", """
        Equipped creature has haste. (It can attack and {T} no matter when it came under your control.)
        At the beginning of your upkeep, put a +1/+1 counter on equipped creature if it's red.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(
        static(has(Keyword.Haste), affects = equipped),
        upkeepCounterIf(ObjectFilter.OfColor(Color.Red)),
        equip("{1}"),
    )

    // CR 701.19a
    @Test
    fun bandOfGravemoor() = equipment("Band of Gravemoor", """
        {2}: Regenerate equipped creature. (The next time that creature would be destroyed this turn, instead tap it, remove it from combat, and heal all damage on it.)
        At the beginning of your upkeep, put a +1/+1 counter on equipped creature if it's black.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(
        activated(manaCost("{2}"), doing(Effect.Action(KeywordAction.Regenerate(equipped)))),
        upkeepCounterIf(ObjectFilter.OfColor(Color.Black)),
        equip("{1}"),
    )

    // Audit (unsure), a false alarm: the sorcery timing and "target creature you control" are equip's own meaning (CR 702.6a)
    @Test
    fun gliderHarness() = equipment("Glider Harness", """
        Equipped creature gets +1/+0 and has flying.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Flying), affects = equipped),
        equip("{2}"),
    )

    // ---- "it" and "its" after "equipped creature" or "enchanted creature": that creature, not the Equipment or Aura (CR 608.2c)

    @Test
    fun regalWhetstone() = equipment("Regal Whetstone", """
        At the beginning of your upkeep, put a +1/+1 counter on equipped creature if it's legendary.
        Equip {1}
    """) parsesTo abilities(upkeepCounterIf(legendary), equip("{1}"))

    @Test
    fun looseThreads() = aura("Loose Threads", "{1}{U}", """
        Enchant creature
        When this Aura enters, tap enchanted creature if its power is 3 or less.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, ifThen(Condition.ObjectMatches(enchanted, power(Comparison.AtMost, 3)), tapIt(enchanted))),
    )
}
