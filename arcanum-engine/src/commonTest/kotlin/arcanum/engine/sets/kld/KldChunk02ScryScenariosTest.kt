package arcanum.engine.sets.kld

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Kaladesh chunk 02 in play: a planeswalker's token copy of a creature that is an artifact in addition to its other types, with haste,
 * exiled at the beginning of the next end step. */
class KldChunk02ScryScenariosTest {
    private val ilsa = Cards.invent("Ilsa Venn", "{1}{U}{R}", "Legendary Planeswalker — Saheeli", """
        [+1]: Scry 1. Ilsa Venn deals 1 damage to each opponent.
        [−2]: Create a token that's a copy of target artifact or creature you control, except it's an artifact in addition to its other types. That token gains haste. Exile it at the beginning of the next end step.
        [−7]: Search your library for up to three artifact cards with different names, put them onto the battlefield, then shuffle.
    """.trimIndent(), loyalty = "3")

    // CR 707.9b, 205.1b: the copy of a creature is an artifact in addition to its types, so still a creature with its power; CR 702.10: it gains
    // haste; CR 603.7b, 111.7: it's exiled at the beginning of the next end step and ceases to exist, the creature it copied staying
    @Test
    fun theCopyOfACreatureIsAnArtifactCreatureWithHasteExiledAtTheNextEndStep() = scenario {
        alice.battlefield(ilsa, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(Plain.bear)
        alice.activates(ilsa, ability = 1, target = Plain.bear)
        resolveAll()
        val copies = tokens(Plain.bear)
        assertEquals(1, copies.size)
        expect {
            val copy = CardRef(copies.single(), "copy")
            copy.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            copy.power shouldBe 2
            copy.toughness shouldBe 2
            copy hasKeyword Keyword.Haste.kind
            Plain.bear.types shouldBe listOf(CardType.Creature)
            ilsa.counters(CounterKind.Loyalty) shouldBe 1
        }
        advanceTo(TurnStep.End)
        resolveAll()
        assertTrue(tokens(Plain.bear).isEmpty(), "the copy is exiled")
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            alice.exile.isEmpty()
        }
    }
}
