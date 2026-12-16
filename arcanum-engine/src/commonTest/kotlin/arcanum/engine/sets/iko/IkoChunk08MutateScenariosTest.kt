package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import kotlin.test.Test
import kotlin.test.assertTrue

/** IKO chunk 08: mutate, part 2. */
class IkoChunk08MutateScenariosTest {
    private val reminder = "(If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. " +
        "They mutate into the creature on top plus all abilities from under it.)"
    private val wolf = Cards.invent("Mutate Eight Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val spider = Cards.invent("Mossgleam Spider", "{2}{G}", "Creature — Spider", """
        Mutate {3}{G} $reminder
        Reach
        Whenever this creature mutates, put two +1/+1 counters on it.
    """.trimIndent(), "2/3")
    private val phoenix = Cards.invent("Cinderquill Roc", "{2}{R}{R}", "Creature — Phoenix", """
        Mutate {3}{R} $reminder
        Flying
        Whenever this creature mutates, create a red artifact token named Feather with "{1}, Sacrifice this token: Return target Phoenix card from your graveyard to the battlefield tapped."
    """.trimIndent(), "4/4")
    private val fallen = Cards.invent("Mutate Eight Ember", "{R}", "Creature — Phoenix", "", "1/1")

    private fun Scenario.mutates(name: String, onto: String, where: String = Mutate.ON_TOP) {
        alice.casts(name, way = alternativeOf(name, Keyword.Mutate.Kind), target = onto)
        allPass()
        val d = pending
        assertTrue(d is Decision.ChooseOption, "Expected the on top / under choice, not $d")
        answer(Answer.Option(where))
    }

    // CR 702.140d, 122.1: "it" is the merged creature, on top or under, so the counters sit on the one permanent
    @Test
    fun countersGoOnTheMergedCreature() = listOf(Mutate.ON_TOP, Mutate.UNDER).forEach { where ->
        scenario {
            alice.battlefield("Forest", "Forest", "Forest", "Forest", wolf)
            alice.hand(spider)
            mutates(spider, onto = wolf, where = where)
            allPass()
            val top = if (where == Mutate.ON_TOP) spider else wolf
            expect { top.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2 }
        }
    }

    // CR 702.140d, 111.10, 602.2: the Feather token's own ability returns a Phoenix card from its controller's graveyard tapped
    @Test
    fun featherReturnsAPhoenixFromTheGraveyard() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", wolf)
        alice.hand(phoenix)
        alice.graveyard(fallen)
        mutates(phoenix, onto = wolf)
        allPass()
        alice.activates("Feather", target = fallen)
        allPass()
        expect {
            fallen.zone shouldBe Zone.Battlefield
            fallen.tapped shouldBe true
        }
    }
}
