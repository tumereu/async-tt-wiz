package arcanum.parser.sets.vcube

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 10: votes, a library and graveyard searched together, a colour added to every card. */
class VcubeChunk10VotesAndColorsTest {
    // CR 701.38a: each player votes in turn order; CR 101.4: everything with the most votes is exiled at once
    @Test
    fun verdictOfTheElders() = card(
        name = "Verdict of the Elders",
        cost = "{1}{W}{W}",
        type = "Sorcery",
        text = "Will of the council — Starting with you, each player votes for a nonland permanent you don't control. " +
            "Exile each permanent with the most votes or tied for most votes.",
    ) parsesTo abilities(
        spell(
            Step.Vote(
                ObjectFilter.And(listOf(ObjectFilter.Not(ObjectFilter.Type(CardType.Land)), ObjectFilter.Category(ObjectCategory.Permanent),
                    ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))),
                bind = "votes",
            ),
            move(Objects.MostVotes("votes"), Zone.Exile),
        ).copy(abilityWord = "Will of the council"),
    )

    // CR 701.23d: a number of cards and no quality, so as many as there are must be found; CR 107.1a
    @Test
    fun winnowToFive() = card(
        name = "Winnow to Five",
        cost = "{B}{B}{B}",
        type = "Sorcery",
        text = "Search your library and graveyard for five cards and exile the rest. Put the chosen cards on top of your library in any order. " +
            "You lose half your life, rounded up.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Search(Players.You, ObjectFilter.Any, max = Value.Fixed(5), zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
                searcher = Players.You)),
            Step.Do(Effect.Move(
                Objects.Except(
                    Objects.Each(ObjectFilter.And(listOf(
                        ObjectFilter.Or(listOf(ObjectFilter.InZone(Zone.Library), ObjectFilter.InZone(Zone.Graveyard))), ObjectFilter.OwnedBy(PlayerFilter.You)))),
                    Objects.Bound("found")),
                Destination(Zone.Exile))),
            Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Library, libraryPosition = 0))),
            Step.Do(Effect.LoseLife(Players.You, Value.Half(Value.LifeOf(Players.You), roundUp = true))),
        ),
    )
}
