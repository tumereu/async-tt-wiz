package arcanum.engine.sets.ktk

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** KTK fixes 3: a permanent with several effects that remove a counter from it instead of untapping it (CR 616.1). */
class KtkFixesUntapChoiceScenariosTest {
    private fun instead(kind: String) = "If this creature would untap during your untap step, remove a $kind counter from it instead. If you do, untap it. (Otherwise, it doesn't untap.)"
    private val sleeper = Cards.invent("Dozing Rootkin", "{3}{G}", "Creature — Plant", instead("+1/+1"), "2/2")
    private val spell = Cards.invent("Dozing Charge", "{1}{U}", "Enchantment — Aura", "Enchant creature\nEnchanted creature has \"${instead("charge").substringBefore(" (")}\"")
    private val growth = Cards.invent("Dozing Growth", "{1}{U}", "Enchantment — Aura", "Enchant creature\nEnchanted creature has \"${instead("+1/+1").substringBefore(" (")}\"")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val charge = CounterKind.Named("charge")

    /** Alice's Rootkin, tapped, with [auras] and counters as given, as her next untap step begins. */
    private fun Scenario.untapping(auras: List<String>, plus: Int = 0, charges: Int = 0, stun: Int = 0) {
        players.forEach { it.library(*Array(9) { "Island" }) }
        alice.battlefield(sleeper, tapped = true, counters = listOf(p1p1 to plus, charge to charges, CounterKind.Stun to stun).filter { it.second > 0 })
        auras.forEach { bob.battlefield(it); attach(it, sleeper) }
        advanceTo(TurnStep.End, turn = 3)
        allPass()
    }

    /** Applies the one that removes a counter of [kind] first, asked of Alice. */
    private fun Scenario.first(kind: String) {
        val d = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, d.player)
        answer(Answer.Replacement(d.options.single { "remove a $kind counter" in it.text.orEmpty().lowercase() }.index))
    }

    private fun Scenario.left(): List<Any> = state.objOrThrow(card(sleeper)).let { listOf(it.tapped, it.counters(p1p1), it.counters(charge), it.counters(CounterKind.Stun)) }

    // CR 616.1e, 614.1a: no +1/+1 counter to remove: that one first leaves it tapped with its charge counter, the other first takes the charge counter
    @Test
    fun itsControllerChoosesWhichAppliesFirst() = listOf("+1/+1" to 1, "charge" to 0).forEach { (kind, charges) ->
        scenario(players = 3) {
            untapping(listOf(spell), charges = 1)
            first(kind)
            assertNull(pending)
            assertEquals(listOf<Any>(true, 0, charges, 0), left())
        }
    }

    // CR 616.1f: with a counter of each both apply, one after the other, and it untaps: the order is no choice
    @Test
    fun withACounterOfEachBothAreRemovedUnasked() = scenario(players = 3) {
        untapping(listOf(spell), plus = 2, charges = 2)
        assertNull(pending)
        assertEquals(listOf<Any>(false, 1, 1, 0), left())
    }

    // CR 616.1e: without any it is its controller's choice all the same, and it stays tapped whichever is first
    @Test
    fun withoutCountersItStaysTappedWhicheverIsFirst() = listOf("+1/+1", "charge").forEach { kind ->
        scenario(players = 3) {
            untapping(listOf(spell))
            first(kind)
            assertNull(pending)
            assertEquals(listOf<Any>(true, 0, 0, 0), left())
        }
    }

    // CR 616.1f, 614.5: two alike each apply once, unasked: one counter isn't enough for both
    @Test
    fun twoAlikeEachRemoveACounter() = listOf(2 to false, 1 to true).forEach { (counters, tapped) ->
        scenario(players = 3) {
            untapping(listOf(growth), plus = counters)
            assertNull(pending)
            assertEquals(listOf<Any>(tapped, 0, 0, 0), left())
        }
    }

    // CR 122.1d, 616.1e, f: a stun counter too: chosen again among those left
    @Test
    fun aStunCounterIsOneMoreChoice() = scenario(players = 3) {
        untapping(listOf(spell), plus = 1, charges = 1, stun = 1)
        first("charge")
        first("stun")
        assertNull(pending)
        assertEquals(listOf<Any>(true, 1, 0, 0), left())
    }
}
