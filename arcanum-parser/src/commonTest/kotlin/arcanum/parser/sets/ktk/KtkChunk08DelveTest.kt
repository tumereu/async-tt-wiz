package arcanum.parser.sets.ktk

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 08: delve (CR 702.66) on instants, sorceries and creatures, with and without {X} in the cost. */
class KtkChunk08DelveTest {
    private val delveText = "Delve (Each card you exile from your graveyard while casting this spell pays for {1}.)"
    private val x = Value.Announced("X")

    // CR 702.66a, 613.4c
    @Test
    fun swellingMight() = card(
        name = "Swelling Might",
        cost = "{5}{G}",
        type = "Instant",
        text = """
            $delveText
            Target creature gets +6/+6 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(pump(target("creature"), 6, 6), targets = listOf(slot("creature", creature))),
    )

    // CR 701.21a: the target player chooses among the creatures they control
    @Test
    fun harrowingTithe() = card(
        name = "Harrowing Tithe",
        cost = "{9}{B}",
        type = "Sorcery",
        text = """
            $delveText
            Target player sacrifices two creatures of their choice.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(2), n(2)),
                bind = "sacrificed", chooser = Players.Target("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 401.4: the owner orders the cards that go to the bottom together, so the model needs no choice of its own
    @Test
    fun siftTheAges() = card(
        name = "Sift the Ages",
        cost = "{6}{U}{U}",
        type = "Instant",
        text = """
            $delveText
            Look at the top seven cards of your library. Put two of them into your hand and the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(7), fromTop = true), bind = "seen", players = Players.You)),
            Step.Choose(Choice.Objects(ObjectFilter.Any, min = n(2), max = n(2), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Library, position = -1),
        ),
    )

    // CR 107.3a (X is announced), 111.4, 110.5b (tapped as they are created)
    @Test
    fun emptiedBarrows() = card(
        name = "Emptied Barrows",
        cost = "{X}{X}{B}{B}{B}{B}",
        type = "Instant",
        text = """
            $delveText
            Create X tapped 2/2 black Zombie creature tokens.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(doing(Effect.CreateToken(creatureToken("Zombie", listOf(Color.Black), 2, 2), x, Players.You, tapped = true)), announced = listOf("X")),
    )

    @Test
    fun whoopingBaboons() = card(
        name = "Whooping Baboons",
        cost = "{5}{G}",
        type = "Creature — Ape",
        pt = "4/4",
        text = """
            $delveText
            Trample
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        Keyword.Trample,
    )

    // CR 701.8a
    @Test
    fun lethalIncision() = card(
        name = "Lethal Incision",
        cost = "{4}{B}",
        type = "Instant",
        text = """
            $delveText
            Destroy target creature.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(destroy(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 107.3a, 602.2b: one X for the mana, the exiled cards and the effect; an exile cost takes cards of the payer's own graveyard
    @Test
    fun charnelSpireFiend() = card(
        name = "Charnel Spire Fiend",
        cost = "{7}{B}{B}",
        type = "Creature — Demon",
        pt = "4/5",
        text = """
            $delveText
            Flying
            {X}, {T}, Exile X cards from your graveyard: Target creature gets -X/-X until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        Keyword.Flying,
        activated(cost(mana("{X}"), tap, CostPart.Exile(CostObjects.Choose(cardFilter, count = x), from = Zone.Graveyard)),
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(x, -1), Value.Times(x, -1))),
            targets = listOf(slot("creature", creature)))
            .let { it.copy(instructions = it.instructions.copy(announced = listOf("X"))) },
    )

    // CR 400.3: a library's cards are its owner's, so the move needs no player
    @Test
    fun castToTheCurrents() = card(
        name = "Cast to the Currents",
        cost = "{5}{U}",
        type = "Sorcery",
        text = """
            $delveText
            Put target nonland permanent on top of its owner's library.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(doing(Effect.Move(target("permanent"), Destination(Zone.Library, libraryPosition = 0))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    @Test
    fun lurchingRetinue() = card(
        name = "Lurching Retinue",
        cost = "{7}{B}",
        type = "Creature — Zombie",
        pt = "3/5",
        text = """
            $delveText
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        Keyword.Deathtouch,
    )

    @Test
    fun marshCarrionBird() = card(
        name = "Marsh Carrion-Bird",
        cost = "{5}{B}",
        type = "Creature — Bird Warrior",
        pt = "3/3",
        text = """
            $delveText
            Flying
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        Keyword.Flying,
    )

    @Test
    fun riverboatPlunder() = card(
        name = "Riverboat Plunder",
        cost = "{7}{U}",
        type = "Sorcery",
        text = """
            $delveText
            Draw three cards.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(draw(3)),
    )
}
