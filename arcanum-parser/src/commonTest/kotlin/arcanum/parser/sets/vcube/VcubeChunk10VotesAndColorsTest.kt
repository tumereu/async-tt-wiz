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
}
