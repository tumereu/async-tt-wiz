package arcanum.parser.sets.war

import arcanum.api.CardType
import arcanum.api.CopyException
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.TokenSpec
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * WAR chunk 14: a planeswalker making an artifact a temporary copy that stays an artifact (an audit doubt), and a planeswalker whose
 * spells and abilities ignore the hexproof of opponents and their permanents. The cards are invented, with the real cards' oracle text
 * and the names replaced.
 */
class WarChunk14CopyAndHexproofTest {

    private val servo: TokenSpec = creatureToken("Servo", emptyList(), 1, 1, types = listOf(CardType.Artifact, CardType.Creature))

    // CR 707.2, 707.9b: the exception adds artifact to the copied card types and keeps them, it never replaces them (a copy of a creature
    // is an artifact creature; audit "unsure" a false alarm: CopyException.Types adds unless replaceTypes); CR 115.3: "another target" is a
    // different object; CR 611.2a, 514.2: until end of turn; CR 603.2: the Servo trigger on casting a noncreature spell
    @Test
    fun vessaSublimeTinkerer() = card(
        name = "Vessa, Sublime Tinkerer",
        cost = "{1}{U/R}{U/R}",
        type = "Legendary Planeswalker — Saheeli",
        text = """
            Whenever you cast a noncreature spell, create a 1/1 colorless Servo artifact creature token.
            [−2]: Target artifact you control becomes a copy of another target artifact or creature you control until end of turn, except it's an artifact in addition to its other types.
        """,
        loyalty = "5",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell), create(servo)),
        loyalty(
            -2,
            untilEndOfTurn(
                target("artifact"),
                Mechanic.CopyOf(target("permanent"), except = listOf(CopyException.Types(add = listOf(CardType.Artifact)))),
            ),
            targets = listOf(
                slot("artifact", and(artifact, you)),
                slot("permanent", and(or(artifact, creature), you)).copy(distinctFrom = listOf("artifact")),
            ),
        ),
    )

    // CR 702.11b-c: a permanent's and a player's hexproof; only spells and abilities this planeswalker's controller controls ignore it, a
    // static ability on each opponent and one on each permanent an opponent controls with hexproof (CR 702.11e: hexproof from a quality
    // too; shroud stays, CR 702.18a); CR 406.1: exile
    @Test
    fun morwenBaneOfTheHollow() = card(
        name = "Morwen, Bane of the Hollow",
        cost = "{3}{W/B}{W/B}{W/B}",
        type = "Legendary Planeswalker — Kaya",
        text = """
            Your opponents and permanents your opponents control with hexproof can be the targets of spells and abilities you control as though they didn't have hexproof.
            [−3]: Exile target creature.
        """,
        loyalty = "7",
    ) parsesTo abilities(
        playerStatic(Mechanic.TargetableDespiteHexproof(by = you), players = Players.Each(PlayerFilter.Opponent)),
        static(Mechanic.TargetableDespiteHexproof(by = you), affects = Objects.Each(and(permanentFilter, opponents, kw(Keyword.Hexproof)))),
        loyalty(-3, move(target("creature"), Zone.Exile), targets = listOf(slot("creature", creature))),
    )
}
