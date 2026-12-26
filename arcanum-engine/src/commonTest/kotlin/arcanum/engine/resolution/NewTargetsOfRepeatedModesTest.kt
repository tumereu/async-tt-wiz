package arcanum.engine.resolution

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A modal spell with one mode chosen twice has a target for each time (CR 700.2d): new targets for its copy (CR 707.10c), or for the spell itself
 * (CR 115.7d), are chosen for both.
 */
class NewTargetsOfRepeatedModesTest {
    private val confluence = Cards.invent("Twice Ember Confluence", "{0}", "Sorcery",
        "Choose two. You may choose the same mode more than once.\n• Twice Ember Confluence deals 1 damage to target creature.\n• You gain 2 life.")
    private val echo = Cards.invent("Twice Echo", "{0}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val warp = Cards.invent("Twice Warp", "{0}", "Enchantment",
        "Whenever an opponent casts an instant or sorcery spell, you gain 1 life. You may choose new targets for that spell.")
    private val shield = Cards.invent("Twice Shieldbearer", "{0}", "Creature — Human", "", "0/3")
    private val guard = Cards.invent("Twice Guard", "{0}", "Creature — Human", "", "0/3")
    private val sentry = Cards.invent("Twice Sentry", "{0}", "Creature — Human", "", "0/3")

    private fun Scenario.picks(name: String) {
        val d = decision<Decision.Targets>()
        assertEquals(setOf<TargetRef>(target(shield), target(guard), target(sentry)), d.options.toSet(), "every creature, also one the other time targets (CR 115.3)")
        answer(Answer.Targets(listOf(target(name))))
    }
    private fun Scenario.targetsOfTop() = state.stackItems.getValue(state.stack.last()).targets.values.toList()

    // STK-288, CR 707.10c, 700.2d
    @Test fun aCopysNewTargetsAreAskedForEachTimeOfTheMode() = scenario {
        bob.battlefield(shield, guard, sentry)
        alice.hand(confluence, echo)
        alice.casts(confluence, modes = listOf(0, 0), targets = listOf(shield, guard))
        alice.casts(echo, target = confluence)
        allPass()
        assertEquals("Choose new targets for the copy?", decision<Decision.May>().text)
        answer(Answer.YesNo(true))
        picks(guard)
        picks(sentry)
        assertNull(pending)
        assertEquals(listOf(listOf(target(guard)), listOf(target(sentry))), targetsOfTop())
        allPass()
        expect {
            guard.view.obj!!.damage shouldBe 1
            sentry.view.obj!!.damage shouldBe 1
            shield.view.obj!!.damage shouldBe 0
        }
    }

    // CR 115.7d, 700.2d
    @Test fun aSpellsNewTargetsAreAskedForEachTimeOfTheMode() = scenario {
        alice.battlefield(shield, guard, sentry)
        alice.hand(confluence)
        bob.battlefield(warp)
        alice.casts(confluence, modes = listOf(0, 0), targets = listOf(shield, guard))
        allPass()
        for (name in listOf(guard, sentry)) {
            assertEquals("Choose new targets?", decision<Decision.May>().text)
            answer(Answer.YesNo(true))
            picks(name)
        }
        assertEquals(listOf(listOf(target(guard)), listOf(target(sentry))), targetsOfTop())
    }
}
