package arcanum.engine.casting

import arcanum.api.Ability
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Why a cast or an activation isn't offered, in the engine's words, for a host to grey it out with ([CastScreen.refusal] at once,
 * [CastScreen.leftOut] once begun on a copy): the specific reason, never a list of what might stop it (prod faults 2VLVQG,
 * NNJWE3, S2AJML, 8M35M6, WCT9GA, HMZSXN, T3CN7C, 2026-11-26).
 */
class RefusalReasonsTest {
    private val druid = Cards.invent("Reason Druid", "{1}{G}", "Creature — Elf Druid", "{T}: Add {G}.", "2/2")
    private val spinner = Cards.invent("Reason Spinner", "{3}{G}", "Creature — Spider",
        "{2}{G}: Put a +1/+1 counter on target creature you control. Activate only as a sorcery.", "2/4")
    private val snare = Cards.invent("Reason Snare", "{2}", "Artifact", "{T}: Tap target creature an opponent controls.")
    private val blade = Cards.invent("Reason Blade", "{1}{R}", "Artifact — Equipment",
        "Equipped creature gets +3/+0.\nDisguise {2}{R}\nEquip {1}{R}")
    private val trove = Cards.invent("Reason Trove", "{2}", "Artifact", "")
    private val smite = Cards.invent("Reason Smite", "{0}", "Sorcery", "Destroy target creature.")
    private val duo = Cards.invent("Reason Duo", "{0}", "Sorcery", "Destroy target creature and target artifact.")
    private val pair = Cards.invent("Reason Pair", "{0}", "Sorcery", "Destroy two target creatures.")
    private val titan = Cards.invent("Reason Titan", "{4}", "Creature — Avatar", "You can't spend mana to cast this spell.\nConvoke", "5/5")

    private fun Scenario.ability(name: String, special: Boolean = false): Input.Activate {
        val id = card(name)
        val instance = Engine.view(state)[id]!!.characteristics!!.abilities.first {
            if (special) it.ability is Ability.SpecialAction else it.ability is Ability.Activated
        }
        return Input.Activate(alice.id, id, instance.origin)
    }

    private fun Scenario.cast(name: String) = Input.Cast(alice.id, card(name))

    private fun Scenario.listed(input: Input) = input in Engine.options(state, alice.id)

    // CR 107.5: a tapped permanent's {T} ability says it is tapped
    @Test fun aTappedPermanentsTapAbilitySaysItIsTapped() = scenario {
        alice.battlefield(druid, tapped = true)
        val reason = CastScreen.refusal(state, ability(druid))
        assertTrue(reason != null && "it's tapped (CR 107.5)" in reason, "$reason")
    }

    // CR 302.6, 602.5a: a creature that came under its controller's control this turn says summoning sickness
    @Test fun aSummoningSickCreaturesTapAbilitySaysSo() = scenario {
        alice.battlefield(druid, sick = true)
        val reason = CastScreen.refusal(state, ability(druid))
        assertTrue(reason != null && "summoning sickness" in reason && "CR 302.6" in reason, "$reason")
    }

    // CR 601.2g, 601.2h, 602.2b: an ability that can be begun but whose mana cost no payment may meet is left out for want of
    // mana; with the mana it is listed and nothing is said
    @Test fun anAbilityWithoutTheManaForItSaysNotEnoughMana() = scenario {
        alice.battlefield(spinner, "Forest", "Forest")
        alice.battlefield("Forest", tapped = true)
        val input = ability(spinner)
        assertNull(CastScreen.refusal(state, input), "it may be begun")
        assertEquals(false, listed(input))
        assertEquals(CastScreen.MANA_UNPAYABLE, CastScreen.leftOut(state, input))
        assertTrue(CastScreen.leftOut(state, input)!!.startsWith("Not enough mana"))
    }

    @Test fun anAbilityWithTheManaForItIsListedAndLeftOutSaysNothing() = scenario {
        alice.battlefield(spinner, "Forest", "Forest", "Forest")
        val input = ability(spinner)
        assertEquals(true, listed(input))
        assertNull(CastScreen.leftOut(state, input))
    }

    // CR 601.2c, 602.2b: without a legal target, the ability says so
    @Test fun anAbilityWithoutALegalTargetSaysSo() = scenario {
        alice.battlefield(snare)
        val input = ability(snare)
        assertEquals(false, listed(input))
        val reason = CastScreen.leftOut(state, input)
        assertTrue(reason != null && reason.startsWith("Not enough legal targets"), "$reason")
    }

    // CR 601.2c: that nothing is a legal target is said only when nothing is: not for one of two targets, nor one creature for "two target creatures"
    @Test fun nothingToTargetIsSaidOnlyWhenNothingIs() {
        fun Scenario.reason(name: String): String {
            alice.hand(name)
            val reason = CastScreen.leftOut(state, cast(name))
            assertTrue(reason != null && reason.startsWith("Not enough legal targets"), "$reason")
            return reason
        }
        scenario { alice.battlefield(trove); reason(smite).let { assertTrue(it.endsWith(CastScreen.NOTHING_TO_TARGET), it) } }
        scenario { alice.battlefield(trove); reason(duo).let { assertFalse(it.endsWith(CastScreen.NOTHING_TO_TARGET), it) } }
        scenario { alice.battlefield(druid); reason(pair).let { assertFalse(it.endsWith(CastScreen.NOTHING_TO_TARGET), it) } }
    }

    // CR 601.2g, 601.2h: a spell no mana may be spent on isn't short of mana, however many lands there are
    @Test fun aSpellNoManaMayPayForIsNotShortOfMana() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(titan)
        assertEquals(CastScreen.MANA_BARRED, CastScreen.leftOut(state, cast(titan)))
    }

    // The option search hands out why it leaves out each cast and activation it tried, in the same words
    @Test fun theOptionSearchSaysWhyItLeavesOut() = scenario {
        alice.battlefield(spinner, "Forest", "Forest")
        bob.battlefield(trove)
        alice.hand(blade, duo, pair)
        val why = mutableMapOf<Input, String>()
        val listed = Engine.options(state, alice.id, view = null, leftOut = why)
        assertEquals(Engine.options(state, alice.id), listed)
        assertEquals(setOf(ability(spinner), cast(blade), cast(pair)), why.keys.filterNot { it is Input.Cast && it.way != cast(blade).way }.toSet())
        for ((input, words) in why) assertEquals(CastScreen.leftOut(state, input), words, "$input")
    }

    // CR 601.2g: a cast begun says why it can't be finished with its smallest cost, and nothing when it can
    @Test fun aCastBegunSaysWhyItCantBeFinished() {
        for ((forests, refusal) in listOf(1 to CastScreen.MANA_UNPAYABLE, 2 to null)) scenario {
            repeat(forests) { alice.battlefield("Forest") }
            alice.hand(trove)
            perform(cast(trove))
            val costs = CastScreen.castCosts(state)
            assertEquals(refusal == null, costs.castable)
            assertEquals(refusal, costs.refusal, "with $forests")
        }
    }

    // CR 702.168d: only a face-down permanent is turned face up; a face-up one's disguise action says it isn't face down
    @Test fun aFaceUpPermanentsTurnFaceUpSaysItIsNotFaceDown() = scenario {
        alice.battlefield(blade, "Mountain", "Mountain", "Mountain")
        val input = ability(blade, special = true)
        val reason = CastScreen.refusal(state, input)
        assertTrue(reason != null && "it isn't face down" in reason, "$reason")
    }

    // Any other input has no such reason
    @Test fun onlyCastsAndActivationsHaveOne() = scenario {
        alice.battlefield(druid)
        assertNull(CastScreen.leftOut(state, Input.PassPriority(alice.id)))
        assertNull(CastScreen.leftOut(state, ability(druid)), "a usable mana ability")
    }
}
