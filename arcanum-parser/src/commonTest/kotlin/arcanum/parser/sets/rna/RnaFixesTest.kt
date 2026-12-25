package arcanum.parser.sets.rna

import arcanum.api.Condition
import arcanum.api.Keyword
import arcanum.api.Objects
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA fix step: wordings the set's chunks left unread. */
class RnaFixesTest {
    // CR 702.35a-b, 601.2b: madness casts the card by its own trigger's effect for its madness cost, the alternative cost it was cast for;
    // CR 603.4: an intervening if
    @Test
    fun itsMadnessCostWasPaid() = card(
        name = "Rnafix Crypt Scrounger", cost = "{4}{B}", type = "Creature — Zombie", pt = "3/3",
        text = """
            Madness {1}{B} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
            When this creature enters, if its madness cost was paid, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Madness(manaCost("{1}{B}")),
        triggered(entersSelf, draw(1), interveningIf = Condition.Paid(Keyword.Madness.Kind, times = 1, of = Objects.Self)),
    )

    // CR 702.94a, 601.2b: miracle casts it for its miracle cost likewise
    @Test
    fun itsMiracleCostWasPaid() = card(
        name = "Rnafix Dawnstruck Colossus", cost = "{6}{W}", type = "Creature — Giant", pt = "5/5",
        text = """
            Miracle {2}{W} (You may cast this card for its miracle cost when you draw it if it's the first card you drew this turn.)
            When this creature enters, if its miracle cost was paid, you gain 3 life.
        """,
    ) parsesTo abilities(
        Keyword.Miracle(manaCost("{2}{W}")),
        triggered(entersSelf, gainLife(3), interveningIf = Condition.Paid(Keyword.Miracle.Kind, times = 1, of = Objects.Self)),
    )
}
