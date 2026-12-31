package arcanum.parser.sets.bng

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.OracleCard
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 06: Auras on creatures (CR 303.4, 702.5a). */
class BngChunk06EnchantTest {
    private fun aura(name: String, cost: String, text: String): OracleCard = card(name = name, cost = cost, type = "Enchantment — Aura", text = text)

    /** "Enchant creature" before [others]. */
    private fun enchantsCreature(vararg others: Ability): List<Ability> = abilities(enchant(creature), *others)

    private val entersDraw: Ability = triggered(entersSelf, draw(1))
    private val targetsPlayer: Players = Players.Target("player")

    // CR 613.1f, 602.1a
    @Test
    fun tollOfTheQuietGod() = aura("Toll of the Quiet God", "{1}{B}", """
        Enchant creature
        Enchanted creature has "{1}{B}, {T}: Target player loses 2 life."
    """) parsesTo enchantsCreature(
        enchantedCreature(has(activated(cost(mana("{1}{B}"), tap), loseLife(2, targetsPlayer), targets = listOf(targetPlayer)))),
    )

    // CR 122.1, 603.6a, 608.2d
    @Test
    fun polisBornInsight() = aura("Polis-Born Insight", "{1}{W}{U}", """
        Enchant creature
        When this Aura enters, put a +1/+1 counter on enchanted creature.
        Enchanted creature has flying.
        Whenever a creature you control enters, you may return this Aura to its owner's hand.
    """) parsesTo enchantsCreature(
        triggered(entersSelf, counters(enchanted, 1)),
        enchantedCreature(has(Keyword.Flying)),
        triggered(enters(creatureYouControl), Step.May(listOf(move(Objects.Self, Zone.Hand)), Players.You)),
    )

    @Test
    fun radianceOfThePolis() = aura("Radiance of the Polis", "{W}", """
        Enchant creature
        Enchanted creature has "{1}{W}, {T}: You gain 3 life."
    """) parsesTo enchantsCreature(enchantedCreature(has(activated(cost(mana("{1}{W}"), tap), gainLife(3)))))

    @Test
    fun tempestOfNotions() = aura("Tempest of Notions", "{R}", """
        Enchant creature
        Enchanted creature has "{R}, {T}, Discard a card: Draw a card."
    """) parsesTo enchantsCreature(enchantedCreature(has(activated(cost(mana("{R}"), tap, discardACard), draw(1)))))

    // CR 502.3
    @Test
    fun snareOfEndlessHours() = aura("Snare of Endless Hours", "{5}{U}", """
        Enchant creature
        When this Aura enters, draw a card.
        Enchanted creature doesn't untap during its controller's untap step.
    """) parsesTo enchantsCreature(entersDraw, enchantedCreature(Mechanic.DoesntUntap))

    // CR 701.17a
    @Test
    fun fadingIntellect() = aura("Fading Intellect", "{U}", """
        Enchant creature
        Enchanted creature has "{1}{U}, {T}: Target player mills three cards."
    """) parsesTo enchantsCreature(
        enchantedCreature(has(activated(cost(mana("{1}{U}"), tap), mill(3, targetsPlayer), targets = listOf(targetPlayer)))),
    )

    // CR 509.1b: "this creature" is the one with the ability, the only one the target can't block
    @Test
    fun dauntingTemper() = aura("Daunting Temper", "{2}{R}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has "{2}{R}: Target creature can't block this creature this turn."
    """) parsesTo enchantsCreature(
        enchantedCreature(pt(2, 2), has(activated(manaCost("{2}{R}"),
            untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Is(Objects.Self))), targets = listOf(slot("creature", creature))))),
    )

    // CR 702.13b
    @Test
    fun ghastlyRemaking() = aura("Ghastly Remaking", "{2}{B}", """
        Enchant creature
        When this Aura enters, draw a card.
        Enchanted creature has intimidate. (It can't be blocked except by artifact creatures and/or creatures that share a color with it.)
    """) parsesTo enchantsCreature(entersDraw, enchantedCreature(has(Keyword.Intimidate)))

    // CR 605.1a
    @Test
    fun favorOfTheHarvest() = aura("Favor of the Harvest", "{1}{G}", """
        Enchant creature
        When this Aura enters, draw a card.
        Enchanted creature has "{T}: Add one mana of any color."
    """) parsesTo enchantsCreature(
        entersDraw,
        enchantedCreature(has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))))),
    )

    // CR 701.22a
    @Test
    fun seersForesight() = aura("Seer's Foresight", "{3}{U}", """
        Enchant creature
        Enchanted creature has "{T}: Scry 1, then draw a card." (To scry 1, look at the top card of your library, then you may put that card on the bottom.)
    """) parsesTo enchantsCreature(enchantedCreature(has(activated(cost(tap), scry(1), draw(1)))))

    // CR 109.5: the Wolves of the Aura's controller
    @Test
    fun rearedByThePack() = aura("Reared by the Pack", "{3}{G}{G}", """
        Enchant creature
        When this Aura enters, create two 2/2 green Wolf creature tokens.
        Enchanted creature gets +1/+1 for each Wolf you control.
    """) parsesTo enchantsCreature(
        triggered(entersSelf, create(creatureToken("Wolf", listOf(Color.Green), 2, 2), n(2))),
        count(and(sub("Wolf"), you)).let { wolves -> enchantedCreature(Mechanic.ModifyPowerToughness(wolves, wolves)) },
    )

    // CR 509.1b
    @Test
    fun nimbusStride() = aura("Nimbus Stride", "{1}{U}", """
        Enchant creature
        When this Aura enters, draw a card.
        Enchanted creature has flying. (It can't be blocked except by creatures with flying or reach.)
        Enchanted creature can block only creatures with flying.
    """) parsesTo enchantsCreature(
        entersDraw,
        enchantedCreature(has(Keyword.Flying)),
        enchantedCreature(Mechanic.CanBlockOnly(and(creature, kw(Keyword.Flying.kind)))),
    )

    // CR 119.9
    @Test
    fun bondOfDaybreak() = aura("Bond of Daybreak", "{3}{W}", """
        Enchant creature
        Enchanted creature has "Whenever you gain life, put that many +1/+1 counters on this creature."
    """) parsesTo enchantsCreature(
        enchantedCreature(has(triggered(on(EventPattern.GainLife(PlayerFilter.You)), counters(Objects.Self, Value.EventAmount)))),
    )

    // CR 700.5, 508.3a
    @Test
    fun mightOfTheThunderhead() = aura("Might of the Thunderhead", "{1}{R}", """
        Enchant creature
        Whenever enchanted creature attacks, it gets +X/+0 until end of turn, where X is your devotion to red. (Each {R} in the mana costs of permanents you control counts toward your devotion to red.)
    """) parsesTo enchantsCreature(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(enchanted))), untilEndOfTurn(Objects.EventObject(EventRole.Object),
            Mechanic.ModifyPowerToughness(Value.Devotion(listOf(Color.Red), Players.You), n(0)))),
    )

    @Test
    fun burdenOfTheRiverbed() = aura("Burden of the Riverbed", "{3}{B}", """
        Enchant creature
        Enchanted creature gets -3/-2.
    """) parsesTo enchantsCreature(enchantedCreature(pt(-3, -2)))
}
