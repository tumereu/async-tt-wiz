package arcanum.parser.sets.khm

import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Supertype
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * KHM sweep: siblings of KHM's parser misreads, read before a card meets them. "Card named X or an Equipment card" read the kind as a
 * name (khm chunk 07): other kinds after the name. "Other than this creature that shares ..." dropped the clause (khm chunk 17): another
 * clause after "other than this creature". "And have no cards in hand" after a control condition was dropped (khm chunk 17): another
 * condition after "you control".
 */
class KhmSweepTest {
    // CR 201.2, 205.4a, 701.23a: the card named so, or any basic land card
    @Test
    fun aNameOrABasicLandCard() = card(
        name = "Khmsw Totem Seeker", cost = "{1}{G}", type = "Sorcery",
        text = "Search your library for a card named Skarn Totem or a basic land card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(or(ObjectFilter.Named("Skarn Totem"), and(ObjectFilter.Super(Supertype.Basic), land)), reveal = true),
            move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 201.2, 202.3: the card named so, or an artifact card with mana value 2 or less (the "or" inside the second kind stays there)
    @Test
    fun aNameOrAnArtifactCardWithManaValue() = card(
        name = "Khmsw Forge Seeker", cost = "{1}{R}", type = "Sorcery",
        text = "Search your library for a card named Skarn Totem or an artifact card with mana value 2 or less, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(or(ObjectFilter.Named("Skarn Totem"), and(artifact, manaValue(Comparison.AtMost, 2))), reveal = true),
            move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 109.1, 208.1: "other than this creature with power 2 or less": both the exception and the power clause
    @Test
    fun otherThanThisCreatureWithPower() = card(
        name = "Khmsw Thane Mentor", cost = "{2}{W}", type = "Creature — Dwarf", pt = "2/2",
        text = "When this creature enters, put a +1/+1 counter on each creature you control other than this creature with power 2 or less.",
    ) parsesTo abilities(
        triggered(entersSelf, counters(Objects.Each(and(creature, you, not(ObjectFilter.Is(Objects.Self)), power(Comparison.AtMost, 2))), n(1))),
    )

    // CR 611.3a, 119: both conditions: another Giant, and 10 or less life
    @Test
    fun controlAnotherAndHaveLife() = card(
        name = "Khmsw Desperate Jotun", cost = "{3}{R}", type = "Creature — Giant", pt = "4/4",
        text = "As long as you control another Giant and have 10 or less life, this creature gets +2/+2.",
    ) parsesTo abilities(
        static(pt(2, 2), condition = Condition.And(listOf(
            Condition.Exists(and(not(ObjectFilter.Is(Objects.Self)), sub("Giant"), you), atLeast = 1),
            Condition.Compare(Value.LifeOf(arcanum.api.Players.You), Comparison.AtMost, n(10))))),
    )
}
