package arcanum.parser.sets.avr

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Avacyn Restored chunk 02: the spells with miracle (CR 702.94). Invented names, with the oracle text of Revenge of the Hunted, Terminus, Banishing
 * Stroke, Blessings of Nature, Bonfire of the Damned, Devastation Tide, Entreat the Angels, Thunderous Wrath and Vanishment. Reforge the Soul's and
 * Temporal Mastery's whole texts are read in InrChunk12DisturbInvestigateMiracleMorbidTrainingTest.
 */
class AvrChunk02MiracleTest {
    private val miracleLine = "(You may cast this card for its miracle cost when you draw it if it's the first card you drew this turn.)"

    // CR 613.4c, 702.19a, 509.1c: one target; the requirement on every creature able to block it is a continuous effect of its own (CR 611.2c)
    @Test
    fun revengeOfTheHunted() = card(
        name = "Hunt Without End",
        cost = "{4}{G}{G}",
        type = "Sorcery",
        text = """
            Until end of turn, target creature gets +6/+6 and gains trample, and all creatures able to block it this turn do so.
            Miracle {G} $miracleLine
        """,
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 6, 6, has(Keyword.Trample)),
            untilEndOfTurn(Objects.Each(creature), Mechanic.MustBlock(ObjectFilter.Is(target("creature")))),
            targets = listOf(slot("creature", creature)),
        ),
        Keyword.Miracle(manaCost("{G}")),
    )

    // CR 115.10: no target; CR 401.4: each on the bottom of its owner's library
    @Test
    fun terminus() = card(
        name = "Last Vesper",
        cost = "{4}{W}{W}",
        type = "Sorcery",
        text = """
            Put all creatures on the bottom of their owners' libraries.
            Miracle {W} $miracleLine
        """,
    ) parsesTo abilities(
        spell(move(Objects.Each(creature), Zone.Library, position = -1)),
        Keyword.Miracle(manaCost("{W}")),
    )

    @Test
    fun banishingStroke() = card(
        name = "Exiling Stroke",
        cost = "{5}{W}",
        type = "Instant",
        text = """
            Put target artifact, creature, or enchantment on the bottom of its owner's library.
            Miracle {W} $miracleLine
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Library, position = -1), targets = listOf(slot("permanent", or(artifact, creature, enchantment)))),
        Keyword.Miracle(manaCost("{W}")),
    )

    // CR 601.2d: the four counters are divided as it is cast; "any number" of targets may be none
    @Test
    fun blessingsOfNature() = card(
        name = "Gift of the Thaw",
        cost = "{4}{G}",
        type = "Sorcery",
        text = """
            Distribute four +1/+1 counters among any number of target creatures.
            Miracle {G} $miracleLine
        """,
    ) parsesTo abilities(
        spell(counters(target("creatures"), Value.DividedShare),
            targets = listOf(slot("creatures", creature, min = 0, max = null).copy(divided = n(4)))),
        Keyword.Miracle(manaCost("{G}")),
    )

    // CR 107.3a: {X} once in the miracle cost, twice in the mana cost; CR 115.10a: the creatures aren't targets
    @Test
    fun bonfireOfTheDamned() = card(
        name = "Pyre of the Accursed",
        cost = "{X}{X}{R}",
        type = "Sorcery",
        text = """
            Pyre of the Accursed deals X damage to target player or planeswalker and each creature that player or that planeswalker's controller controls.
            Miracle {X}{R} $miracleLine
        """,
    ) parsesTo abilities(
        spell(
            damage(Value.Announced("X"), Recipients(target = "player or planeswalker", objects = Objects.Each(and(creature, ObjectFilter.ControlledBy(
                PlayerFilter.Or(listOf(PlayerFilter.Is(Players.Target("player or planeswalker")),
                    PlayerFilter.Is(Players.ControllerOf(target("player or planeswalker")))))))))),
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any), min = n(1), max = n(1))),
            announced = listOf("X"),
        ),
        Keyword.Miracle(manaCost("{X}{R}")),
    )

    @Test
    fun devastationTide() = card(
        name = "Drowning Spring Tide",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = """
            Return all nonland permanents to their owners' hands.
            Miracle {1}{U} $miracleLine
        """,
    ) parsesTo abilities(
        spell(move(Objects.Each(and(nonland, permanentFilter)), Zone.Hand)),
        Keyword.Miracle(manaCost("{1}{U}")),
    )

    @Test
    fun entreatTheAngels() = card(
        name = "Summons of the Seraphs",
        cost = "{X}{X}{W}{W}{W}",
        type = "Sorcery",
        text = """
            Create X 4/4 white Angel creature tokens with flying.
            Miracle {X}{W}{W} $miracleLine
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Angel", listOf(Color.White), 4, 4, abilities = listOf(Keyword.Flying)), count = Value.Announced("X")), announced = listOf("X")),
        Keyword.Miracle(manaCost("{X}{W}{W}")),
    )

    @Test
    fun thunderousWrath() = card(
        name = "Skyfire Verdict",
        cost = "{4}{R}{R}",
        type = "Instant",
        text = """
            Skyfire Verdict deals 5 damage to any target.
            Miracle {R} $miracleLine
        """,
    ) parsesTo abilities(
        spell(damage(5, toAny), targets = listOf(anyTarget)),
        Keyword.Miracle(manaCost("{R}")),
    )

    @Test
    fun vanishment() = card(
        name = "Fleeting Erasure",
        cost = "{4}{U}",
        type = "Instant",
        text = """
            Put target nonland permanent on top of its owner's library.
            Miracle {U} $miracleLine
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Library, position = 0), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        Keyword.Miracle(manaCost("{U}")),
    )
}
