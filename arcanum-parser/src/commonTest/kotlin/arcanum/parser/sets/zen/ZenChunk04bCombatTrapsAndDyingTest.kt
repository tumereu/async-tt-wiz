package arcanum.parser.sets.zen

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Recipients
import arcanum.api.Subtype
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ZEN chunk 04b: the Traps that count attackers, and what asks about dying, counters and empty hands; invented names, the real cards' oracle text. */
class ZenChunk04bCombatTrapsAndDyingTest {
    private val trap = "Instant — Trap"
    private val attackers = and(attacking, creature)
    private val blaze = CounterKind.Named("blaze")
    private val destroyed = Objects.Bound("destroyed")

    // CR 118.9, 508.1k: exactly one attacking creature, whoever it attacks; the target is another question (CR 115.1)
    @Test
    fun gapfallTrap() = card(
        name = "Gapfall Trap", cost = "{2}{W}", type = trap,
        text = """
            If exactly one creature is attacking, you may pay {W} rather than pay this spell's mana cost.
            Destroy target attacking creature without flying.
        """,
    ) parsesTo abilities(
        trapCost(Condition.Compare(count(attackers), Comparison.Equal, n(1)), "{W}"),
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(attacking, creature, not(kw(Keyword.Flying.kind)))))),
    )

    // CR 118.9, 508.1k, 601.2d
    @Test
    fun arrowstormHollowTrap() = card(
        name = "Arrowstorm Hollow Trap", cost = "{3}{W}{W}", type = trap,
        text = """
            If four or more creatures are attacking, you may pay {1}{W} rather than pay this spell's mana cost.
            Arrowstorm Hollow Trap deals 5 damage divided as you choose among any number of target attacking creatures.
        """,
    ) parsesTo abilities(
        trapCost(Condition.Exists(attackers, atLeast = 4), "{1}{W}"),
        spell(damage(Value.DividedShare, toObjects(target("creatures"))),
            targets = listOf(slot("creatures", attackers, min = 0, max = null).copy(divided = n(5)))),
    )

    // CR 118.9, 508.1k, 611.2c
    @Test
    fun torporTrap() = card(
        name = "Torpor Trap", cost = "{3}{U}", type = trap,
        text = """
            If three or more creatures are attacking, you may pay {U} rather than pay this spell's mana cost.
            Attacking creatures get -3/-0 until end of turn.
        """,
    ) parsesTo abilities(
        trapCost(Condition.Exists(attackers, atLeast = 3), "{U}"),
        spell(pump(Objects.Each(attackers), -3, 0)),
    )

    // CR 113.10, 611.2b: the land has the ability while it has the counter; CR 109.5: "your" and "you" are the land's controller, "this land" the source
    @Test
    fun cinderwakeColossus() = card(
        name = "Cinderwake Colossus", cost = "{1}{R}{R}{R}", type = "Creature — Elemental", pt = "4/4",
        text = """
            {1}{R}{R}: Put a blaze counter on target land without a blaze counter on it. For as long as that land has a blaze counter on it, it has "At the beginning of your upkeep, this land deals 1 damage to you." (The land continues to burn after this creature has left the battlefield.)
        """,
    ) parsesTo abilities(
        activated(manaCost("{1}{R}{R}"), counters(target("land"), 1, blaze),
            doing(Effect.ApplyMechanics(listOf(has(triggered(yourUpkeep, damage(1, Recipients(players = Players.You))))), Affected.Objects(target("land")),
                Duration.AsLongAs(Condition.ObjectMatches(target("land"), ObjectFilter.HasCounter(blaze, atLeast = 1))))),
            targets = listOf(slot("land", and(land, not(ObjectFilter.HasCounter(blaze, atLeast = 1)))))),
    )

    // CR 700.4, 614.6: only a creature really put into a graveyard died; CR 608.2h: its power and toughness as it last existed; CR 111.3
    @Test
    fun mordantBloodRegent() = card(
        name = "Mordant, Blood Regent", cost = "{5}{B}{B}", type = "Legendary Creature — Vampire Warrior", pt = "5/5",
        text = """
            {B}{B}{B}, {T}: Destroy target creature. If that creature dies this way, create a black Vampire creature token. Its power is equal to that creature's power and its toughness is equal to that creature's toughness.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{B}{B}{B}"), tap), doing(Effect.Destroy(target("creature"), preBind = "destroyed", arrivedOnly = true)),
            ifThen(Condition.Compare(Value.Count(destroyed), Comparison.AtLeast, n(1)),
                create(TokenSpec.Defined(FaceDefinition(name = "Vampire Token", colorIndicator = listOf(Color.Black), types = listOf(CardType.Creature),
                    subtypes = listOf(Subtype("Vampire")), power = PrintedNumber.X, toughness = PrintedNumber.X), power = power(destroyed), toughness = toughness(destroyed)))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 611.3a, 402.1: one opponent's empty hand is enough, yours doesn't count
    @Test
    fun duskmawHaunt() = card(
        name = "Duskmaw Haunt", cost = "{2}{B}{B}", type = "Creature — Specter", pt = "2/2",
        text = """
            Flying
            This creature gets +3/+3 as long as an opponent has no cards in hand.
            Whenever this creature deals combat damage to a player, that player discards a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(pt(3, 3), condition = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent,
            PlayerFilter.Where(Condition.Compare(Value.HandSize(Players.Tested), Comparison.Equal, n(0))))), atLeast = 1)),
        triggered(combatDamageToAPlayer, discard(1, players = Players.EventPlayer)),
    )

    // CR 700.4, 614.1a: from the battlefield only, to the bottom of its owner's library
    @Test
    fun thornbarkChosen() = card(
        name = "Thornbark Chosen", cost = "{G}{G}", type = "Creature — Elf Warrior", pt = "2/3",
        text = "If this creature would die, put it on the bottom of its owner's library instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Library, libraryPosition = -1))))),
    )
}
