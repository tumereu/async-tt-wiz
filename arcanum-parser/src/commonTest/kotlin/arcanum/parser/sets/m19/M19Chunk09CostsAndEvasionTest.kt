package arcanum.parser.sets.m19

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Chunk 09 of M19: mana abilities, additional costs, defender, evasion, uncounterable spells, cost reductions and a counterspell. */
class M19Chunk09CostsAndEvasionTest {
    private fun colored(color: Color) = ObjectFilter.OfColor(ColorRef.Literal(color))

    // CR 605.1a (a mana ability), 701.21a (sacrifice this as its cost)
    @Test
    fun kindlecoreElemental() = card(
        name = "Kindlecore Elemental", cost = "{2}{R}", type = "Creature — Elemental", pt = "2/2",
        text = "Sacrifice this creature: Add {R}{R}.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), add(ManaKind.Fixed(ManaCost.parse("{R}{R}")!!))),
    )

    // CR 605.1a, 106.1 (one mana of any color); 111.1 (a 5/5 red Dragon token with flying)
    @Test
    fun wyrmcallAcolyte() = card(
        name = "Wyrmcall Acolyte", cost = "{1}{R}{G}", type = "Creature — Human Shaman", pt = "2/2",
        text = """
            {T}: Add one mana of any color.
            {7}, {T}, Sacrifice this creature: Create a 5/5 red Dragon creature token with flying.
        """,
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.Choose(n(1)))),
        activated(cost(mana("{7}"), tap, sacrificeSelf), create(creatureToken("Dragon", listOf(Color.Red), 5, 5, listOf(Keyword.Flying)))),
    )

    // CR 601.2b, 118.8 (sacrificing a creature as an additional cost)
    @Test
    fun crimsonAugury() = card(
        name = "Crimson Augury", cost = "{3}{B}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Draw three cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        spell(draw(3)),
    )

    // CR 601.2b, 118.8; 702.9a (flying), 702.19a (trample)
    @Test
    fun fiendOfRuinfall() = card(
        name = "Fiend of Ruinfall", cost = "{2}{B}{B}", type = "Creature — Demon", pt = "6/6",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Flying, trample
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        Keyword.Flying,
        Keyword.Trample,
    )

    // CR 118.8, 608.2h (the sacrificed creature's power as it last existed), 115.4 (any target)
    @Test
    fun hurledBulk() = card(
        name = "Hurled Bulk", cost = "{R}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Hurled Bulk deals damage equal to the sacrificed creature's power to any target.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
        spell(damage(power(Objects.Bound("sacrificed")), toAny), targets = listOf(anyTarget)),
    )

    // CR 118.8, 701.9a (discarding a card as an additional cost)
    @Test
    fun restlessWhisper() = card(
        name = "Restless Whisper", cost = "{1}{R}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2)),
    )

    // CR 702.3b (defender), 303.4b (enchanted: an Aura attached), 301.5a (equipped: an Equipment attached)
    @Test
    fun untestedSquire() = card(
        name = "Untested Squire", cost = "{W}", type = "Creature — Human Knight", pt = "2/3",
        text = """
            Defender (This creature can't attack.)
            As long as this creature is enchanted or equipped, it can attack as though it didn't have defender.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        static(Mechanic.CanAttackDespiteDefender, condition = Condition.ObjectMatches(Objects.Self,
            or(ObjectFilter.Attached(attachments = sub("Aura")), ObjectFilter.Attached(attachments = sub("Equipment"))))),
    )

    // CR 509.1b (an unblockable attacker)
    @Test
    fun fogveiledCourier() = card(
        name = "Fogveiled Courier", cost = "{U}", type = "Creature — Merfolk Warrior", pt = "1/1",
        text = "This creature can't be blocked.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked),
    )

    // CR 509.1b (can't be blocked by white creatures), 611.2c (the -1/-1 affects only creatures there as it resolves)
    @Test
    fun blightSteed() = card(
        name = "Blight Steed", cost = "{1}{B}{B}", type = "Creature — Nightmare Horse", pt = "2/2",
        text = """
            This creature can't be blocked by white creatures.
            When this creature enters, creatures your opponents control get -1/-1 until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(colored(Color.White), creature))),
        triggered(entersSelf, untilEndOfTurn(Objects.Each(creatureOpponentControls), pt(-1, -1))),
    )

    // CR 509.1b; 603.2 + 115.1 (one trigger for entering or becoming the target of an opponent's spell or ability)
    @Test
    fun aegisSteed() = card(
        name = "Aegis Steed", cost = "{1}{W}{W}", type = "Creature — Horse", pt = "2/3",
        text = """
            This creature can't be blocked by red creatures.
            When this creature enters or becomes the target of a spell or ability an opponent controls, you gain 3 life.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(colored(Color.Red), creature))),
        Ability.Triggered(arcanum.api.Trigger.On(listOf(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = arcanum.api.Zone.Battlefield),
            EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), opponents),
        )), Instructions(steps = listOf(gainLife(3)))),
    )

    // CR 509.1b; 120.3 (any damage to an opponent, not only combat damage), 608.2c (if you do)
    @Test
    fun tidecrestSteed() = card(
        name = "Tidecrest Steed", cost = "{U}{U}", type = "Creature — Horse Fish", pt = "0/5",
        text = """
            This creature can't be blocked by green creatures.
            Whenever this creature deals damage to an opponent, you may draw a card. If you do, discard a card.
            {1}{U}: This creature gets +2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(colored(Color.Green), creature))),
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = arcanum.api.PlayerFilter.Opponent))),
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
        activated(cost(mana("{1}{U}")), pump(Objects.Self, 2, -2)),
    )

    // CR 702.11a (hexproof), 509.1b
    @Test
    fun brambleSteed() = card(
        name = "Bramble Steed", cost = "{2}{G}{G}", type = "Creature — Elemental Horse", pt = "5/3",
        text = """
            Hexproof (This creature can't be the target of spells or abilities your opponents control.)
            This creature can't be blocked by black creatures.
        """,
    ) parsesTo abilities(
        Keyword.Hexproof,
        static(Mechanic.CantBeBlockedBy(and(colored(Color.Black), creature))),
    )

    // CR 101.2 + 701.6a (can't be countered), 509.1b, 602.1
    @Test
    fun thunderboltSteed() = card(
        name = "Thunderbolt Steed", cost = "{R}{R}", type = "Creature — Elemental Horse", pt = "3/1",
        text = """
            This spell can't be countered.
            This creature can't be blocked by blue creatures.
            {1}{R}: This creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        static(Mechanic.CantBeBlockedBy(and(colored(Color.Blue), creature))),
        activated(cost(mana("{1}{R}")), pump(Objects.Self, 1, 0)),
    )

    // CR 601.2f (a reduction for creature spells with power 4 or greater), 611.2c (the attack trigger's creatures fixed as it resolves),
    // 201.5 (the legendary name's first word is this object)
    @Test
    fun gorehide() = card(
        name = "Gorehide, Terror of Kesk Valley", cost = "{3}{G}", type = "Legendary Creature — Bear", pt = "4/3",
        text = """
            Creature spells you cast with power 4 or greater cost {2} less to cast.
            Whenever Gorehide attacks, each creature you control with power 4 or greater gets +1/+1 and gains trample until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(creature, spellFilter, you, power(Comparison.AtLeast, 4)), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
        triggered(attacksSelf, untilEndOfTurn(Objects.Each(and(creature, you, power(Comparison.AtLeast, 4))), pt(1, 1),
            Mechanic.GainAbilities(listOf(Keyword.Trample)))),
    )

    // CR 701.6a (counter a creature spell), 121.1 (then draw); the two lines are one spell ability
    @Test
    fun marrowToDust() = card(
        name = "Marrow to Dust", cost = "{2}{U}{U}", type = "Instant",
        text = """
            Counter target creature spell.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), draw(1), targets = listOf(slot("spell", and(creature, spellFilter)))),
    )
}
