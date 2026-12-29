package arcanum.parser.sets.m15

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2015 chunk 05: characteristics changed until end of turn or for as long as something holds. The cards are invented, with the real cards' oracle
 * text. */
class M15Chunk05ApplyTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val exileThisFromGraveyard = CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)
    private fun ofColor(color: Color): ObjectFilter = ObjectFilter.OfColor(color)

    // CR 611.2b (for as long as), 702.12b
    @Test
    fun bastionSeraph() = card(
        name = "Bastion Seraph",
        cost = "{4}{W}{W}",
        type = "Creature — Angel",
        pt = "5/5",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            When this creature enters, another target permanent gains indestructible for as long as you control this creature. (Effects that say "destroy" don't destroy it. A creature with indestructible can't be destroyed by damage.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Indestructible)), Affected.Objects(target("permanent")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("permanent", and(another, permanentFilter)))),
    )

    // CR 606.4, 115.6 (up to one); 122.1; 114.1 (an emblem), 615.1a: all but 1 of each source's damage
    @Test
    fun orvethPrideOfDawn() = card(
        name = "Orveth, Pride of Dawn",
        cost = "{3}{W}",
        type = "Legendary Planeswalker — Ajani",
        loyalty = "4",
        text = """
            [+1]: Until end of turn, up to one target creature gets +1/+1 and gains first strike, vigilance, and lifelink.
            [−2]: Put a +1/+1 counter on each creature you control and a loyalty counter on each other planeswalker you control.
            [−7]: You get an emblem with "If a source would deal damage to you or a planeswalker you control, prevent all but 1 of that damage."
        """,
    ) parsesTo abilities(
        loyalty(1, pump(target("creature"), 1, 1, has(Keyword.FirstStrike, Keyword.Vigilance, Keyword.Lifelink)),
            targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-2, Step.Simultaneously(listOf(
            counters(Objects.Each(creatureYouControl)),
            counters(Objects.Each(and(another, planeswalker, you)), kind = CounterKind.Loyalty),
        ))),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(
            static(Mechanic.Prevention(
                EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You, objects = and(planeswalker, you))),
                each = Value.Difference(Value.EventAmount, n(1)))),
        ), Players.You))),
    )

    // CR 700.4 (dies), 702.7, 702.10
    @Test
    fun carnageDrinker() = card(
        name = "Carnage Drinker",
        cost = "{1}{R}",
        type = "Creature — Human Berserker",
        pt = "2/1",
        text = "Whenever a creature an opponent controls dies, this creature gets +2/+0 and gains first strike and haste until end of turn. (It deals combat damage before creatures without first strike, and it can attack and {T} as soon as it comes under your control.)",
    ) parsesTo abilities(
        triggered(dies(creatureOpponentControls), pump(Objects.Self, 2, 0, has(Keyword.FirstStrike, Keyword.Haste))),
    )

    // CR 105.2: whoever controls them, the creatures that aren't black
    @Test
    fun sallowGloom() = card(
        name = "Sallow Gloom",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Nonblack creatures get -1/-1 until end of turn.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(and(not(ofColor(Color.Black)), creature)), -1, -1)),
    )

    // CR 602.1, 702.19
    @Test
    fun slagheapTerror() = card(
        name = "Slagheap Terror",
        cost = "{4}{R}{R}",
        type = "Creature — Elemental",
        pt = "6/3",
        text = "{2}{R}: This creature gets +1/+0 and gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        activated(manaCost("{2}{R}"), pump(Objects.Self, 1, 0, has(Keyword.Trample))),
    )

    // CR 702.11b
    @Test
    fun woodwalkersTrick() = card(
        name = "Woodwalker's Trick",
        cost = "{G}",
        type = "Instant",
        text = "Target creature you control gets +1/+1 and gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 1, has(Keyword.Hexproof)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 602.1, 613.4c
    @Test
    fun hallowedWeaponRack() = card(
        name = "Hallowed Weapon Rack",
        cost = "{2}",
        type = "Artifact",
        text = "{2}: Target creature gets +1/+0 until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{2}"), pump(target("creature"), 1, 0), targets = listOf(slot("creature", creature))),
    )

    // CR 611.2c, 105.2: all your creatures, then the white ones among them as well
    @Test
    fun righteousOnrush() = card(
        name = "Righteous Onrush",
        cost = "{4}{W}",
        type = "Instant",
        text = "Creatures you control get +2/+1 until end of turn. White creatures you control also gain first strike until end of turn. (They deal combat damage before creatures without first strike.)",
    ) parsesTo abilities(
        spell(
            pump(Objects.Each(creatureYouControl), 2, 1),
            gains(Objects.Each(and(ofColor(Color.White), creature, you)), Keyword.FirstStrike),
        ),
    )

    // CR 602.2b: the sacrifice is a cost
    @Test
    fun unselfishAcolyte() = card(
        name = "Unselfish Acolyte",
        cost = "{W}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = "{1}{W}, Sacrifice this creature: Creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{W}"), sacrificeSelf), pump(Objects.Each(creatureYouControl), 1, 1)),
    )

    // CR 119.4 (paying life), 702.9
    @Test
    fun duskmantleBloodlord() = card(
        name = "Duskmantle Bloodlord",
        cost = "{4}{B}",
        type = "Creature — Vampire",
        pt = "4/3",
        text = "Pay 2 life: This creature gains flying until end of turn. (It can't be blocked except by creatures with flying or reach.)",
    ) parsesTo abilities(
        activated(cost(CostPart.PayLife(n(2))), gains(Objects.Self, Keyword.Flying)),
    )

    // CR 113.6m: the second ability works from the graveyard, where its cost can be paid; 702.12b. The audit's "incorrect" on the exile cost was a false
    // alarm: the cost says "from your graveyard"
    @Test
    fun avatarOfTheGildedHive() = card(
        name = "Avatar of the Gilded Hive",
        cost = "{6}",
        type = "Artifact Creature — Phyrexian Avatar",
        pt = "6/6",
        text = """
            Trample
            {5}: Permanents you control gain indestructible until end of turn.
            {5}, Exile this card from your graveyard: Permanents you control gain indestructible until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        activated(manaCost("{5}"), gains(Objects.Each(and(permanentFilter, you)), Keyword.Indestructible)),
        activated(cost(mana("{5}"), exileThisFromGraveyard), gains(Objects.Each(and(permanentFilter, you)), Keyword.Indestructible)),
    )

    // CR 113.6m, 702.7, 702.15; the same false alarm of the audit
    @Test
    fun avatarOfTheSunlitPantheon() = card(
        name = "Avatar of the Sunlit Pantheon",
        cost = "{4}{W}{W}",
        type = "Creature — Avatar",
        pt = "6/6",
        text = """
            Vigilance
            {4}{W}{W}: Creatures you control get +2/+2 and gain first strike and lifelink until end of turn.
            {4}{W}{W}, Exile this card from your graveyard: Creatures you control get +2/+2 and gain first strike and lifelink until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        activated(manaCost("{4}{W}{W}"), pump(Objects.Each(creatureYouControl), 2, 2, has(Keyword.FirstStrike, Keyword.Lifelink))),
        activated(cost(mana("{4}{W}{W}"), exileThisFromGraveyard),
            pump(Objects.Each(creatureYouControl), 2, 2, has(Keyword.FirstStrike, Keyword.Lifelink))),
    )

    // CR 608.2c, 119.3
    @Test
    fun festeringBargain() = card(
        name = "Festering Bargain",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gets -3/-3 until end of turn. You lose 3 life.",
    ) parsesTo abilities(
        spell(pump(target("creature"), -3, -3), loseLife(3), targets = listOf(slot("creature", creature))),
    )

    // CR 509.3b (once for each creature it blocks), 502.3
    @Test
    fun rimeglassRampart() = card(
        name = "Rimeglass Rampart",
        cost = "{1}{U}{U}",
        type = "Creature — Wall",
        pt = "0/7",
        text = """
            Defender
            Whenever this creature blocks a creature, that creature doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(on(EventPattern.Block(ObjectFilter.Is(Objects.Self), creature, perAttacker = true)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.EventObject(EventRole.OtherCombatant)),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.EventObject(EventRole.OtherCombatant)))))),
    )

    // CR 613.1f: hexproof lost and two keywords gained in layer 6, until end of turn
    @Test
    fun veiledThroatcutter() = card(
        name = "Veiled Throatcutter",
        cost = "{2}{B}",
        type = "Creature — Human Assassin",
        pt = "2/1",
        text = """
            Hexproof (This creature can't be the target of spells or abilities your opponents control.)
            {3}{B}: Until end of turn, this creature loses hexproof and gains first strike and deathtouch. (It deals combat damage before creatures without first strike. Any amount of damage it deals to a creature is enough to destroy it.)
        """,
    ) parsesTo abilities(
        Keyword.Hexproof,
        activated(manaCost("{3}{B}"),
            untilEndOfTurn(Objects.Self, Mechanic.LoseAbilities(Keyword.Hexproof.kind), has(Keyword.FirstStrike, Keyword.Deathtouch))),
    )
}
