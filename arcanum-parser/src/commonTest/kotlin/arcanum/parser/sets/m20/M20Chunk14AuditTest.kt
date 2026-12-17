package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 14: the audit's doubts on three cards: the bottom of the library, every hand discarded, any one colour. */
class M20Chunk14AuditTest {
    // CR 701.20a, 401.4 (audit unsure: false alarm; the cards put on the bottom stay in the library, the engine asks the player for their order, see the scenario)
    @Test
    fun lookAtThreeKeepOneRestOnTheBottom() = card(
        name = "Foresee Pattern", cost = "{1}{U}", type = "Instant",
        text = "Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(
                objects = Objects.LibraryCards(of = Players.You, count = n(3), fromTop = true),
                players = Players.You,
                bind = "seen",
            )),
            Step.Choose(
                choice = Choice.Objects(filter = ObjectFilter.Any, min = n(1), max = n(1), from = Objects.Bound("seen")),
                bind = "kept",
                chooser = Players.You,
            ),
            doing(Effect.Move(objects = Objects.Bound("kept"), to = Destination(Zone.Hand))),
            doing(Effect.Move(
                objects = Objects.Except(base = Objects.Bound("seen"), minus = Objects.Bound("kept")),
                to = Destination(zone = Zone.Library, libraryPosition = -1),
            )),
        ),
    )

    // CR 701.9a, 121.1 (audit unsure: false alarm; Each(in hand) under each player's discard is every card of every hand, see the 3-player scenario)
    @Test
    fun eachPlayerDiscardsTheirHandThenDrawsSeven() = card(
        name = "Wyrm Savant", cost = "{5}{R}{R}", type = "Creature — Dragon Wizard", pt = "5/5",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, each player discards their hand, then draws seven cards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer,
            Step.Do(Effect.Discard(Players.Each(PlayerFilter.Any), n(1), ObjectFilter.Any, objects = Objects.Each(inZone(Zone.Hand)))),
            draw(7, Players.Each(PlayerFilter.Any))),
    )

    // CR 106.1b, 106.6 (audit unsure: false alarm; ManaKind.Choose(1) is one mana of a colour chosen as it is added, the scenario checks the colours)
    @Test
    fun anyColorMana() = card(
        name = "Prismatic Golem", cost = "{2}", type = "Artifact Creature — Golem", pt = "2/1",
        text = "{2}: Add one mana of any color.",
    ) parsesTo abilities(
        activated(manaCost("{2}"), doing(Effect.AddMana(mana = ManaProduction(ManaKind.Choose(n(1))), players = Players.You))),
    )
}
