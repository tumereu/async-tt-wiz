package arcanum.parser.sets.bng

import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.NumericProperty
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods sweep: "cards exiled with this creature": the engine reads only those still in exile ([Objects.Remembered]). */
class BngSweepTest {
    private val exilesTopCard = move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled")

    // CR 607.2a: the cards the other ability exiled; that they must still be in exile is in the engine's BngSweepScenariosTest
    @Test
    fun relicHoarder() = card(
        name = "BngSweep Relic Hoarder",
        cost = "{G}{G}",
        type = "Creature — Raccoon Scout",
        pt = "3/3",
        text = """
            As long as there are four or more card types among cards exiled with this creature, it gets +4/+4 and has trample.
            {1}: Exile target card from a graveyard.
        """,
    ) parsesTo abilities(
        static(pt(4, 4), has(Keyword.Trample), condition = Condition.Compare(
            Value.CountDistinct(Objects.Remembered("exiled"), SharedQuality.CardType), Comparison.AtLeast, n(4))),
        activated(cost(mana("{1}")),
            move(target("card"), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
    )

    // "its" after the exiled card was put somewhere is that card's, not the creature's that died (CR 608.2c); were several exiled, their sum (CR 607.3)
    @Test
    fun debtCollector() = card(
        name = "BngFix Debt Collector",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = """
            When this creature enters, exile the top card of your library.
            When this creature dies, put the exiled card into its owner's hand. You lose life equal to its mana value.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, exilesTopCard, doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
        triggered(diesSelf, move(Objects.Remembered("exiled"), Zone.Hand),
            doing(Effect.LoseLife(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Remembered("exiled"), Combine.Total)))),
    )

    // CR 608.2c: and so is "it" in "if it's a creature card" (a card, CR 109.2: not the creature that died)
    @Test
    fun toothCollector() = card(
        name = "BngFix Tooth Collector",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = """
            When this creature enters, exile the top card of your library.
            When this creature dies, put the exiled card into its owner's hand. If it's a creature card, you gain 3 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, exilesTopCard, doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
        triggered(diesSelf, move(Objects.Remembered("exiled"), Zone.Hand),
            ifThen(Condition.ObjectMatches(Objects.Remembered("exiled"), creature), gainLife(3))),
    )
}
