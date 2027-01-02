package arcanum.parser.sets.cubes4

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Cubes4 chunk 02: shadow, provoke, fading, damage prevented (by a counter, both ways, from a colour), protection, ninjutsu, an upkeep cost. */
class Cubes4Chunk02ShadowProvokePreventionTest {
    private val itself = ObjectFilter.Is(Objects.Self)
    /** "If damage would be dealt to this creature, prevent that damage. Remove a +1/+1 counter from this creature." (CR 615.5) */
    private val shieldOfCounters = static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = itself)),
        additional = Instructions(steps = listOf(doing(Effect.RemoveCounters(Objects.Self, p1p1, n(1)))))))

    // CR 702.28b, 508.1d
    @Test
    fun umbralStalker() = card(
        name = "Umbral Stalker", cost = "{B}{B}", type = "Creature — Dauthi Soldier", pt = "2/2",
        text = """
            Shadow (This creature can block or be blocked by only creatures with shadow.)
            This creature attacks each combat if able.
        """,
    ) parsesTo abilities(Keyword.Shadow, static(Mechanic.MustAttack()))

    // CR 702.28b, 509.1b
    @Test
    fun umbralTerror() = card(
        name = "Umbral Terror", cost = "{1}{B}", type = "Creature — Dauthi Horror", pt = "2/1",
        text = """
            Shadow (This creature can block or be blocked by only creatures with shadow.)
            This creature can't be blocked by white creatures.
        """,
    ) parsesTo abilities(Keyword.Shadow, static(Mechanic.CantBeBlockedBy(and(ObjectFilter.OfColor(Color.White), creature))))

    // CR 120.3 (any damage, not only combat damage), 608.2c
    @Test
    fun riftbankProwler() = card(
        name = "Riftbank Prowler", cost = "{1}{U}", type = "Creature — Kor Rogue", pt = "1/1",
        text = """
            Shadow (This creature can block or be blocked by only creatures with shadow.)
            Whenever this creature deals damage to an opponent, draw a card, then discard a card.
        """,
    ) parsesTo abilities(
        Keyword.Shadow,
        triggered(on(EventPattern.Damage(itself, RecipientFilter(players = PlayerFilter.Opponent))), draw(1), discard(1)),
    )

    // CR 702.39a, 615.1a (two preventions), 615.3
    @Test
    fun tauntingFencer() = card(
        name = "Taunting Fencer", cost = "{W}", type = "Creature — Human Soldier", pt = "1/1",
        text = """
            Provoke (Whenever this creature attacks, you may have target creature defending player controls untap and block it if able.)
            {1}{W}: Prevent all combat damage that would be dealt to and dealt by this creature this turn.
        """,
    ) parsesTo abilities(
        Keyword.Provoke,
        activated(manaCost("{1}{W}"), doing(Effect.ApplyMechanics(listOf(
            Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = itself), combat = true)),
            Mechanic.Prevention(EventPattern.Damage(itself, RecipientFilter(objects = ObjectFilter.Any, players = PlayerFilter.Any), combat = true)),
        ), null, Duration.EndOfTurn))),
    )

    // CR 702.18a, 702.32a
    @Test
    fun jellyhideBrute() = card(
        name = "Jellyhide Brute", cost = "{2}{G}{G}", type = "Creature — Beast", pt = "5/5",
        text = """
            Shroud (This creature can't be the target of spells or abilities.)
            Fading 3 (This creature enters with three fade counters on it. At the beginning of your upkeep, remove a fade counter from it. If you can't, sacrifice it.)
        """,
    ) parsesTo abilities(Keyword.Shroud, Keyword.Fading(3))

    // CR 614.1c, 615.5
    @Test
    fun phantomWayfarer() = card(
        name = "Phantom Wayfarer", cost = "{1}{W}", type = "Creature — Spirit Nomad", pt = "0/0",
        text = """
            This creature enters with two +1/+1 counters on it.
            If damage would be dealt to this creature, prevent that damage. Remove a +1/+1 counter from this creature.
        """,
    ) parsesTo abilities(entersWith(2, p1p1), shieldOfCounters)

    // CR 614.1c, 615.5
    @Test
    fun phantomPanther() = card(
        name = "Phantom Panther", cost = "{2}{G}", type = "Creature — Cat Spirit", pt = "1/0",
        text = """
            This creature enters with two +1/+1 counters on it.
            If damage would be dealt to this creature, prevent that damage. Remove a +1/+1 counter from this creature.
        """,
    ) parsesTo abilities(entersWith(2, p1p1), shieldOfCounters)

    // CR 702.16a, 105.2a (monocolored: exactly one colour)
    @Test
    fun keeperOfTheConcord() = card(
        name = "Keeper of the Concord", cost = "{3}{W}", type = "Creature — Spirit", pt = "2/3",
        text = "Protection from monocolored",
    ) parsesTo abilities(Keyword.Protection(ObjectFilter.Monocolored))

    // CR 608.2d (the colour is chosen as it resolves), 609.7b, 615.1a (damage to anyone); 702.34a, 118.3
    @Test
    fun spectralVeils() = card(
        name = "Spectral Veils", cost = "{2}{W}", type = "Instant",
        text = """
            Prevent all damage that sources of the color of your choice would deal this turn.
            Flashback—Tap an untapped white creature you control. (You may cast this card from your graveyard for its flashback cost. Then exile it.)
        """,
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.OfColor(ColorRef.Chosen("color")), RecipientFilter()))),
                null, Duration.EndOfTurn)),
        ),
        Keyword.Flashback(cost(CostPart.TapObjects(CostObjects.Choose(and(ObjectFilter.OfColor(Color.White), creature), n(1))))),
    )

    // CR 615.1a: the same words about combat damage only
    @Test
    fun spectralLull() = card(
        name = "Spectral Lull", cost = "{1}{W}", type = "Instant",
        text = "Prevent all combat damage that sources of the color of your choice would deal this turn.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.OfColor(ColorRef.Chosen("color")), RecipientFilter(),
                combat = true))), null, Duration.EndOfTurn)),
        ),
    )

    // CR 702.49a, 510.2, 701.9a
    @Test
    fun gutterGangNinja() = card(
        name = "Gutter-Gang Ninja", cost = "{3}{B}{B}", type = "Creature — Rat Ninja", pt = "3/2",
        text = """
            Ninjutsu {3}{B} ({3}{B}, Return an unblocked attacker you control to hand: Put this card onto the battlefield from your hand tapped and attacking.)
            Whenever this creature deals combat damage to a player, that player discards two cards.
        """,
    ) parsesTo abilities(
        Keyword.Ninjutsu(manaCost("{3}{B}")),
        triggered(combatDamageToAPlayer, discard(2, Players.EventPlayer)),
    )

    // CR 118.12a ("unless"), 119.4 (paying life)
    @Test
    fun raveningGravegnawer() = card(
        name = "Ravening Gravegnawer", cost = "{B}", type = "Creature — Zombie", pt = "2/2",
        text = "At the beginning of your upkeep, tap this creature unless you pay 1 life.",
    ) parsesTo abilities(
        triggered(yourUpkeep,
            Step.Pay(cost(CostPart.PayLife(n(1))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), tapIt(Objects.Self))),
    )
}
