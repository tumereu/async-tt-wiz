package arcanum.engine.sets.m12

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Magic 2012 chunk 02 in play: bloodthirst (CR 702.54) gained by a spell (Bloodlord of Vaasgoth) and what counts as an opponent dealt damage.
 * Plain bloodthirst is in AutomatedKeywordsTest, copies and entering under another player in Reaudit3CrFixes18ScenariosTest.
 */
class M12Chunk02BloodthirstScenariosTest {
    private val sovereign = Cards.invent("Crimson Court Sovereign", "{3}{B}{B}", "Creature — Vampire Warrior", """
        Bloodthirst 3 (If an opponent was dealt damage this turn, this creature enters with three +1/+1 counters on it.)
        Flying
        Whenever you cast a Vampire creature spell, it gains bloodthirst 3.
    """, "3/3")
    private val pair = Cards.invent("Gutterblood Pair", "{2}{B}{B}", "Creature — Vampire", """
        Bloodthirst 2 (If an opponent was dealt damage this turn, this creature enters with two +1/+1 counters on it.)
        Lifelink (Damage dealt by this creature also causes you to gain that much life.)
    """, "2/2")
    private val berserker = Cards.invent("Warcry Berserker of Kell", "{1}{R}", "Creature — Human Berserker", """
        Bloodthirst 2 (If an opponent was dealt damage this turn, this creature enters with two +1/+1 counters on it.)
        Menace (This creature can't be blocked except by two or more creatures.)
    """, "1/1")
    private val stray = Cards.invent("Hollowvein Stray", "{1}{B}", "Creature — Vampire", "", "2/1")
    private val bearer = Cards.invent("Votive Lamp-Bearer", "{W}", "Creature — Human Cleric", "", "1/1")
    private val drinker = Cards.invent("Ambush Vein-Drinker", "{1}{B}", "Creature — Vampire", """
        Flash
        Bloodthirst 1
    """, "1/1")
    private val ox = Cards.invent("Meadow Ox of Brull", "{2}{G}", "Creature — Ox", "", "3/3")
    private val ember = Cards.invent("Prickling Ember", "{R}", "Instant", "Prickling Ember deals 1 damage to any target.")
    private val tithe = Cards.invent("Withering Tithe", "{B}", "Instant", "Target player loses 2 life.")
    private val sentence = Cards.invent("Final Sentence of Ash", "{1}{B}", "Instant", "Destroy target creature.")

    /** Resolves the Stack, applying replacements that could apply in either order as offered (CR 616.1). */
    private fun Scenario.settleAll() {
        playOut()
        while (pending is Decision.ChooseReplacement) {
            answer(Answer.Replacement(0))
            playOut()
        }
        assertEquals(null, pending)
    }
    private fun Scenario.embers(target: String) {
        alice.castsWithoutCosts(ember, target = target)
        settleAll()
    }

    // ---- Crimson Court Sovereign (Bloodlord of Vaasgoth)

    // CR 702.54a, 603.2, 400.7a: the Vampire spell gains bloodthirst and the permanent enters with it; a Human spell gains nothing. Carol, one of
    // two opponents, was dealt damage
    @Test
    fun sovereignGivesAVampireSpellBloodthirst() = scenario(players = 3) {
        alice.battlefield(sovereign)
        alice.hand(ember, stray, bearer)
        embers("carol")
        alice.castsWithoutCosts(stray)
        settleAll()
        alice.castsWithoutCosts(bearer)
        settleAll()
        expect {
            stray.power shouldBe 5
            bearer.power shouldBe 1
        }
    }

    // CR 702.54a: with no opponent dealt damage the gained ability does nothing; damage to you isn't damage to an opponent
    @Test
    fun theGainedBloodthirstNeedsAnOpponentDealtDamage() = scenario(players = 3) {
        alice.battlefield(sovereign)
        alice.hand(ember, stray)
        embers("alice")
        alice.castsWithoutCosts(stray)
        settleAll()
        expect { stray.power shouldBe 2 }
    }

    // CR 702.54c: its own bloodthirst 2 and the gained bloodthirst 3 each put counters on it
    @Test
    fun itsOwnAndTheGainedBloodthirstBothApply() = scenario {
        alice.battlefield(sovereign)
        alice.hand(ember, pair)
        embers("bob")
        alice.castsWithoutCosts(pair)
        settleAll()
        expect { pair.power shouldBe 7 }
    }

    // CR 113.6: cast with none on the battlefield it has only its own; CR 702.54c: the second has its own and the one the first gives, both
    // bloodthirst 3
    @Test
    fun aSecondSovereignHasTwoInstances() = scenario {
        alice.hand(ember, sovereign, sovereign)
        embers("bob")
        alice.castsWithoutCosts(sovereign)
        settleAll()
        alice.castsWithoutCosts(sovereign)
        settleAll()
        assertEquals(listOf(6, 9), state.battlefield.map { view()[it]!!.power }.sortedBy { it })
    }

    // CR 614.12: judged as the creature enters, so damage dealt after the trigger resolved counts; CR 611.2a, 113.7a: the Sovereign gone by then
    // changes nothing
    @Test
    fun damageWhileTheVampireSpellWaitsCounts() = scenario {
        alice.battlefield(sovereign)
        alice.hand(ember, sentence, stray)
        alice.castsWithoutCosts(stray)
        alice.castsWithoutCosts(sentence, target = sovereign)
        allPass()
        expect { alice.graveyard has sovereign }
        allPass()
        embers("bob")
        expect { stray.power shouldBe 5 }
    }

    // ---- What counts (Stormblood Berserker and others)

    // CR 120.2a, 702.54a: combat damage to one of two opponents, then cast after combat
    @Test
    fun combatDamageBeforeTheSecondMainPhaseCounts() = scenario(players = 3) {
        alice.battlefield(ox, "Mountain", "Mountain")
        alice.hand(berserker)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox, defender = "carol")
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(berserker)
        settleAll()
        expect {
            carol.life shouldBe 17
            berserker.power shouldBe 3
        }
    }

    // CR 702.54a, 119.3: life lost isn't damage, and damage to an opponent's creature isn't dealt to the opponent
    @Test
    fun lostLifeAndDamageToACreatureDontCount() = scenario {
        alice.hand(ember, tithe, berserker)
        bob.battlefield(ox)
        embers(ox)
        alice.castsWithoutCosts(tithe, target = "bob")
        settleAll()
        alice.castsWithoutCosts(berserker)
        settleAll()
        expect {
            bob.life shouldBe 18
            berserker.power shouldBe 1
        }
    }

    // CR 702.54a: "this turn"
    @Test
    fun damageInAnEarlierTurnDoesntCount() = scenario {
        listOf(alice, bob).forEach { it.library("Plains", "Plains", "Plains") }
        alice.hand(ember, berserker)
        embers("bob")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.castsWithoutCosts(berserker)
        settleAll()
        expect { berserker.power shouldBe 1 }
    }

    // CR 702.54a names no source: Bob dealt the damage, to Carol, in his own turn
    @Test
    fun damageOneOpponentDealtAnotherCounts() = scenario(players = 3) {
        alice.hand(drinker)
        bob.hand(ember)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(ember, target = "carol")
        settleAll()
        alice.castsWithoutCosts(drinker)
        settleAll()
        expect { drinker.power shouldBe 2 }
    }
}
