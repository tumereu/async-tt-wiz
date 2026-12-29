package arcanum.parser.sets.m15

import arcanum.api.AbilityKind
import arcanum.api.CardType
import arcanum.api.CostChange
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2015 chunk 02: Auras (enchant, CR 702.5, 303.4), a protection that doesn't remove Auras (702.16n), a tax on the enchanted
 * creature's abilities; and the two cards of chunk 12 (a library position, any color of mana). */
class M15Chunk02EnchantTest {
    private fun aura(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Enchantment — Aura", text = text)

    // CR 508.1h, 509.1d (costs to attack and block); 602.2b, 601.2f (every activated ability of the creature, mana abilities included)
    @Test
    fun oppressiveRays() = aura("Tariff of Despair", "{W}", """
        Enchant creature
        Enchanted creature can't attack or block unless its controller pays {3}.
        Activated abilities of enchanted creature cost {3} more to activate.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.AttackCost(manaCost("{3}")), Mechanic.BlockCost(manaCost("{3}")), affects = enchanted),
        static(Mechanic.CostChange(ObjectFilter.AbilityOf(kind = AbilityKind.Activated, source = ObjectFilter.Is(enchanted)),
            CostChange.More(ManaCost.parse("{3}")!!, n(1)))),
    )

    // CR 702.16h (from each color: from what has a color), 702.16n (Auras stay)
    @Test
    fun spectraWard() = aura("Prismatic Aegis Ward", "{3}{W}{W}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has protection from each color. This effect doesn't remove Auras. (It can't be blocked, targeted, or dealt damage by anything that's white, blue, black, red, or green.)
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Protection(not(ObjectFilter.Colorless), sparing = sub("Aura"))), affects = enchanted),
    )

    // CR 702.16c: without the second sentence the protection removes Auras too
    @Test
    fun protectionFromEachColorAlone() = card(
        name = "Sunlit Verdancer", cost = "{2}{W}", type = "Creature — Human Cleric", pt = "2/2",
        text = "Protection from each color",
    ) parsesTo abilities(Keyword.Protection(not(ObjectFilter.Colorless)))

    @Test
    fun battleMastery() = aura("Twinned Blademastery", "{2}{W}", """
        Enchant creature
        Enchanted creature has double strike. (It deals both first-strike and regular combat damage.)
    """) parsesTo abilities(enchant(creature), static(has(Keyword.DoubleStrike), affects = enchanted))

    @Test
    fun burningAnger() = aura("Smoldering Grudge", "{4}{R}", """
        Enchant creature
        Enchanted creature has "{T}: This creature deals damage equal to its power to any target."
    """) parsesTo abilities(
        enchant(creature),
        static(has(activated(cost(tap), damage(power(Objects.Self), toAny), targets = listOf(anyTarget))), affects = enchanted),
    )

    @Test
    fun causticTar() = aura("Seeping Bile", "{4}{B}{B}", """
        Enchant land
        Enchanted land has "{T}: Target player loses 3 life."
    """) parsesTo abilities(
        enchant(land),
        static(has(activated(cost(tap), loseLife(3, Players.Target("player")), targets = listOf(targetPlayer))), affects = enchanted),
    )

    @Test
    fun cripplingBlight() = aura("Withering Palsy", "{B}", """
        Enchant creature
        Enchanted creature gets -1/-1 and can't block.
    """) parsesTo abilities(enchant(creature), static(pt(-1, -1), Mechanic.CantBlock(attackers = ObjectFilter.Any), affects = enchanted))

    @Test
    fun divineFavor() = aura("Blessing of Dawnlight", "{1}{W}", """
        Enchant creature
        When this Aura enters, you gain 3 life.
        Enchanted creature gets +1/+3.
    """) parsesTo abilities(enchant(creature), triggered(entersSelf, gainLife(3)), static(pt(1, 3), affects = enchanted))

    // CR 502.3, 602.5, 605.1a (its mana abilities can't be activated either)
    @Test
    fun encrust() = aura("Barnacle Shell", "{1}{U}{U}", """
        Enchant artifact or creature
        Enchanted permanent doesn't untap during its controller's untap step and its activated abilities can't be activated.
    """) parsesTo abilities(
        enchant(or(artifact, creature)),
        static(Mechanic.DoesntUntap, Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
    )

    // CR 613.1d, 613.4b
    @Test
    fun ensoulArtifact() = aura("Animate the Relic", "{1}{U}", """
        Enchant artifact
        Enchanted artifact is a creature with base power and toughness 5/5 in addition to its other types.
    """) parsesTo abilities(
        enchant(artifact),
        static(Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.SetPowerToughness(n(5), n(5)), affects = enchanted),
    )

    @Test
    fun eternalThirst() = aura("Unending Hunger", "{1}{B}", """
        Enchant creature
        Enchanted creature has lifelink and "Whenever a creature an opponent controls dies, put a +1/+1 counter on this creature." (Damage dealt by a creature with lifelink also causes its controller to gain that much life.)
    """) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.Lifelink, triggered(dies(creatureOpponentControls), counters(Objects.Self))), affects = enchanted),
    )

    @Test
    fun hammerhand() = aura("Emberfist Rush", "{R}", """
        Enchant creature
        When this Aura enters, target creature can't block this turn.
        Enchanted creature gets +1/+1 and has haste.
    """) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, untilEndOfTurn(target("creature"), Mechanic.CantBlock(attackers = ObjectFilter.Any)), targets = listOf(slot("creature", creature))),
        static(pt(1, 1), has(Keyword.Haste), affects = enchanted),
    )

    @Test
    fun infernoFist() = aura("Fist of the Forge", "{1}{R}", """
        Enchant creature you control
        Enchanted creature gets +2/+0.
        {R}, Sacrifice this Aura: This Aura deals 2 damage to any target.
    """) parsesTo abilities(
        enchant(creatureYouControl),
        static(pt(2, 0), affects = enchanted),
        activated(cost(mana("{R}"), sacrificeSelf), damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 509.1b
    @Test
    fun invisibility() = aura("Veil from Sight", "{U}{U}", """
        Enchant creature
        Enchanted creature can't be blocked except by Walls.
    """) parsesTo abilities(enchant(creature), static(Mechanic.CanBeBlockedOnlyBy(sub("Wall")), affects = enchanted))

    @Test
    fun markedByHonor() = aura("Honorbound Mark", "{3}{W}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has vigilance. (Attacking doesn't cause it to tap.)
    """) parsesTo abilities(enchant(creature), static(pt(2, 2), has(Keyword.Vigilance), affects = enchanted))

    @Test
    fun stabWound() = aura("Weeping Gash", "{2}{B}", """
        Enchant creature
        Enchanted creature gets -2/-2.
        At the beginning of the upkeep of enchanted creature's controller, that player loses 2 life.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(-2, -2), affects = enchanted),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Is(Players.ControllerOf(enchanted))), loseLife(2, Players.EventPlayer)),
    )

    // CR 605.1b, 106.1a: one of the five colors, never colorless (audit: false alarm)
    @Test
    fun verdantHaven() = aura("Sylvan Refuge", "{2}{G}", """
        Enchant land
        When this Aura enters, you gain 2 life.
        Whenever enchanted land is tapped for mana, its controller adds an additional one mana of any color.
    """) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, gainLife(2)),
        triggered(on(EventPattern.Tap(ObjectFilter.Is(enchanted), forMana = true)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.ControllerOf(Objects.EventObject(EventRole.Object))))),
    )

    // CR 113.6m: the last ability works in the graveyard
    @Test
    fun vineweft() = aura("Creeping Vinegrowth", "{G}", """
        Enchant creature
        Enchanted creature gets +1/+1.
        {4}{G}: Return this card from your graveyard to your hand.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), affects = enchanted),
        activated(cost(mana("{4}{G}")), move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard)),
    )

    // ---- Chunk 12

    // CR 401.7: positions count from 0 at the top, so 1 is second from the top (audit: false alarm)
    @Test
    fun chronostutter() = card(
        name = "Timeslip Banishment", cost = "{5}{U}", type = "Instant",
        text = "Put target creature into its owner's library second from the top.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Library, position = 1), targets = listOf(slot("creature", creature))),
    )

    // CR 106.1a: one of the five colors, never colorless (audit: false alarm)
    @Test
    fun meteorite() = card(
        name = "Fallen Star Shard", cost = "{5}", type = "Artifact",
        text = """
            When this artifact enters, it deals 2 damage to any target.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(2, toAny), targets = listOf(anyTarget)),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
    )
}
