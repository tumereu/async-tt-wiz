package arcanum.parser.sets.avr

import arcanum.api.Affected
import arcanum.api.Combine
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Avacyn Restored chunk 04a: damage and its prevention. Invented names, with the oracle text of Moonlight Geist, Terrifying Presence, Malignus, Aggravate,
 * Falkenrath Exterminator, Tibalt, the Fiend-Blooded and Divine Deflection.
 */
class AvrChunk04aDamageAndPreventionTest {
    private val anyone = RecipientFilter(objects = ObjectFilter.Any, players = PlayerFilter.Any)

    // CR 615.1a, 510.2: two preventions, until end of turn
    @Test
    fun moonlightGeist() = card(
        name = "Duskveil Haunt",
        cost = "{2}{W}",
        type = "Creature — Spirit",
        pt = "2/1",
        text = """
            Flying
            {3}{W}: Prevent all combat damage that would be dealt to and dealt by this creature this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{3}{W}"), doing(Effect.ApplyMechanics(listOf(
            Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), combat = true)),
            Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(Objects.Self), anyone, combat = true))), null, Duration.EndOfTurn))),
    )

    // CR 615.1a, 609.7b, 611.2c: every creature's but the target's, one that comes later too
    @Test
    fun terrifyingPresence() = card(
        name = "Looming Visage",
        cost = "{1}{G}",
        type = "Instant",
        text = "Prevent all combat damage that would be dealt by creatures other than target creature this turn.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(
            EventPattern.Damage(and(creature, not(ObjectFilter.Is(target("creature")))), RecipientFilter(), combat = true))), null, Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 604.3, 107.1a; 615.12: all of its damage, not only combat damage
    @Test
    fun malignus() {
        val half = Value.Half(Value.GreatestFor(Players.Each(PlayerFilter.Opponent), Value.LifeOf(Players.Tested)), roundUp = true)
        card(
            name = "Vexmalor",
            cost = "{3}{R}{R}",
            type = "Creature — Elemental Spirit",
            pt = "*/*",
            text = """
                Vexmalor's power and toughness are each equal to half the highest life total among your opponents, rounded up.
                Damage that would be dealt by this creature can't be prevented.
            """,
        ) parsesTo abilities(
            static(Mechanic.SetPowerToughness(half, half), characteristicDefining = true),
            static(Mechanic.DamageCantBePrevented(EventPattern.Damage(ObjectFilter.Is(Objects.Self), anyone))),
        )
    }

    // CR 120.1, 508.1d: only the creatures the damage was dealt to
    @Test
    fun aggravate() = card(
        name = "Stoke the Pack",
        cost = "{3}{R}{R}",
        type = "Instant",
        text = "Stoke the Pack deals 1 damage to each creature target player controls. Each creature dealt damage this way attacks this turn if able.",
    ) parsesTo abilities(
        spell(doing(Effect.DealDamage(toObjects(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))))), n(1),
            source = Objects.Self, postBind = "damaged")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MustAttack()), Affected.Objects(Objects.Where(Objects.Bound("damaged"), creature)), Duration.EndOfTurn)),
            targets = listOf(targetPlayer)),
    )

    // CR 608.2h: the counters as it resolves
    @Test
    fun falkenrathExterminator() = card(
        name = "Bloodhall Sharpshot",
        cost = "{1}{R}",
        type = "Creature — Vampire Archer",
        pt = "1/1",
        text = """
            Whenever this creature deals combat damage to a player, put a +1/+1 counter on it.
            {2}{R}: This creature deals damage to target creature equal to the number of +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer, counters(Objects.Self)),
        activated(manaCost("{2}{R}"), damage(Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single), toObjects(target("creature"))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2h: the cards in that player's hand as it resolves; 701.9b (discarded at random), 611.2c (the creatures there then)
    @Test
    fun tibaltTheFiendBlooded() = card(
        name = "Tavrik, the Hellmarked",
        cost = "{R}{R}",
        type = "Legendary Planeswalker — Tavrik",
        loyalty = "2",
        text = """
            [+1]: Draw a card, then discard a card at random.
            [−4]: Tavrik deals damage equal to the number of cards in target player's hand to that player.
            [−6]: Gain control of all creatures until end of turn. Untap them. They gain haste until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1), Step.Do(Effect.Discard(Players.You, n(1), ObjectFilter.Any, random = true))),
        loyalty(-4, damage(Value.HandSize(Players.Target("player")), Recipients(players = Players.Target("player"))),
            targets = listOf(targetPlayer)),
        loyalty(-6,
            Step.Bind(Objects.Each(creature), "them"),
            untilEndOfTurn(Objects.Bound("them"), Mechanic.ControlledBy(Players.You)),
            untapIt(Objects.Bound("them")),
            gains(Objects.Bound("them"), Keyword.Haste)),
    )

    // CR 615.5, 615.7, 611.2c: one shield for you and whatever permanents you control then; 107.3a (X), 601.2c (the target chosen as it's cast)
    @Test
    fun divineDeflection() = card(
        name = "Radiant Rebuff",
        cost = "{X}{W}",
        type = "Instant",
        text = "Prevent the next X damage that would be dealt to you and/or permanents you control this turn. " +
            "If damage is prevented this way, Radiant Rebuff deals that much damage to any target.",
    ) parsesTo abilities(
        spell(doing(Effect.PreventDamage(Recipients(), Value.Announced("X"), from = ObjectFilter.Any, duration = Duration.EndOfTurn,
            additional = Instructions(steps = listOf(damage(Value.Bound("prevented"), toAny))), bind = "prevented",
            covers = RecipientFilter(objects = and(permanentFilter, you), players = PlayerFilter.You))),
            targets = listOf(anyTarget), announced = listOf("X")),
    )
}
