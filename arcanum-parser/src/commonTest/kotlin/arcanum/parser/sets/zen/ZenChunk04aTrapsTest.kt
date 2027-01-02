package arcanum.parser.sets.zen

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Measure
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The ZEN Traps that ask what opponents did this turn (CR 118.9), with invented names and the real cards' oracle text. */
class ZenChunk04aTrapsTest {
    private val trap = "Instant — Trap"

    // CR 701.23a, b: their own library, whether or not they found anything; 701.17a
    @Test
    fun sealedStacksTrap() = card(
        name = "Sealed Stacks Trap", cost = "{3}{U}{U}", type = trap,
        text = """
            If an opponent searched their library this turn, you may pay {0} rather than pay this spell's mana cost.
            Target opponent mills thirteen cards.
        """,
    ) parsesTo abilities(
        trapCost(happenedThisTurn(EventPattern.Search(PlayerFilter.Opponent, ownLibrary = true)), "{0}"),
        spell(mill(13, Players.Target("opponent")), targets = listOf(targetOpponent)),
    )

    // CR 701.6a, 601.2i: a spell you cast, whoever controlled it since; 401.4 (your library's bottom, in an order you choose)
    @Test
    fun thicketmawTrap() = card(
        name = "Thicketmaw Trap", cost = "{4}{G}{G}", type = trap,
        text = """
            If a creature spell you cast this turn was countered by a spell or ability an opponent controlled, you may pay {0} rather than pay this spell's mana cost.
            Look at the top seven cards of your library. You may put a creature card from among them onto the battlefield. Put the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        trapCost(happenedThisTurn(EventPattern.Countered(and(creature, spellFilter, ObjectFilter.WasCast(null, PlayerFilter.You)), causedBy = opponents)), "{0}"),
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(7), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1),
        ),
    )

    // CR 121.2: each card drawn is one draw, all three by the same opponent
    @Test
    fun emberglyphTrap() = card(
        name = "Emberglyph Trap", cost = "{4}{R}{R}", type = trap,
        text = """
            If an opponent drew three or more cards this turn, you may pay {R} rather than pay this spell's mana cost.
            Emberglyph Trap deals damage to target player equal to the number of cards in that player's hand.
        """,
    ) parsesTo abilities(
        trapCost(oneOpponentDid(3, EventPattern.Draw(oneOpponent), Measure.Events), "{R}"),
        spell(damage(Value.HandSize(Players.Target("player")), Recipients(players = Players.Target("player"))), targets = listOf(targetPlayer)),
    )

    // CR 110.2a (whose control it entered under), 111.2
    @Test
    fun gearfallTrap() = card(
        name = "Gearfall Trap", cost = "{3}{G}{G}", type = trap,
        text = """
            If an opponent had an artifact enter the battlefield under their control this turn, you may pay {1}{G} rather than pay this spell's mana cost.
            Create a 4/4 green Beast creature token.
        """,
    ) parsesTo abilities(
        trapCost(happenedThisTurn(EventPattern.ZoneChange(and(artifact, opponents), to = Zone.Battlefield)), "{1}{G}"),
        spell(create(creatureToken("Beast", listOf(Color.Green), 4, 4))),
    )

    // CR 110.2a, 305.4 (lands put onto the battlefield too), 701.8a, 120.1
    @Test
    fun magmaflowTrap() = card(
        name = "Magmaflow Trap", cost = "{6}{R}{R}", type = trap,
        text = """
            If an opponent had two or more lands enter the battlefield under their control this turn, you may pay {3}{R}{R} rather than pay this spell's mana cost.
            Destroy two target lands. Magmaflow Trap deals 4 damage to each creature.
        """,
    ) parsesTo abilities(
        trapCost(oneOpponentDid(2, EventPattern.ZoneChange(and(land, ObjectFilter.ControlledBy(oneOpponent)), to = Zone.Battlefield)), "{3}{R}{R}"),
        spell(destroy(target("lands")), damage(4, toObjects(Objects.Each(creature))), targets = listOf(slot("lands", land, min = 2, max = 2))),
    )

    // CR 110.2a; creatures entering at once count each
    @Test
    fun riptideCoilTrap() = card(
        name = "Riptide Coil Trap", cost = "{3}{U}{U}", type = trap,
        text = """
            If an opponent had two or more creatures enter the battlefield under their control this turn, you may pay {U} rather than pay this spell's mana cost.
            Return two target creatures to their owners' hands.
        """,
    ) parsesTo abilities(
        trapCost(oneOpponentDid(2, EventPattern.ZoneChange(and(creature, ObjectFilter.ControlledBy(oneOpponent)), to = Zone.Battlefield)), "{U}"),
        spell(move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creature, min = 2, max = 2))),
    )

    // CR 701.8a, 608.2h: a permanent you controlled as it was destroyed, whoever owns it
    @Test
    fun viperpitTrap() = card(
        name = "Viperpit Trap", cost = "{4}{G}{G}", type = trap,
        text = """
            If a noncreature permanent under your control was destroyed this turn by a spell or ability an opponent controlled, you may pay {G} rather than pay this spell's mana cost.
            Create four 1/1 green Snake creature tokens.
        """,
    ) parsesTo abilities(
        trapCost(happenedThisTurn(EventPattern.Destroyed(and(not(creature), permanentFilter, you), causedBy = opponents)), "{G}"),
        spell(create(creatureToken("Snake", listOf(Color.Green), 1, 1), count = n(4))),
    )

    // CR 404.1 (each card goes to its owner's graveyard), 108.2b (tokens aren't cards)
    @Test
    fun gravemawTrap() = card(
        name = "Gravemaw Trap", cost = "{2}{B}{B}", type = trap,
        text = """
            If an opponent had three or more cards put into their graveyard from anywhere this turn, you may pay {0} rather than pay this spell's mana cost.
            Exile target player's graveyard.
        """,
    ) parsesTo abilities(
        trapCost(oneOpponentDid(3, EventPattern.ZoneChange(and(cardFilter, ObjectFilter.OwnedBy(oneOpponent)), to = Zone.Graveyard)), "{0}"),
        spell(move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Exile), targets = listOf(targetPlayer)),
    )
}
