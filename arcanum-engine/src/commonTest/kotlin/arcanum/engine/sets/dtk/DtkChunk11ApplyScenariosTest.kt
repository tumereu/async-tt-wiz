package arcanum.engine.sets.dtk

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** DTK chunk 11: a two-mode command, damage dealt by the Dragon that entered, control kept while its source is controlled, toughness
 * looked at once. */
class DtkChunk11ApplyScenariosTest {
    private val command = Cards.invent("Atarna's Command", "{R}{G}", "Instant", """
        Choose two —
        • Your opponents can't gain life this turn.
        • Atarna's Command deals 3 damage to each opponent.
        • You may put a land card from your hand onto the battlefield.
        • Creatures you control get +1/+1 and gain reach until end of turn.
    """)
    private val tempest = Cards.invent("Wyrm Tempest", "{1}{R}", "Enchantment", """
        Whenever a creature you control with flying enters, it gains haste until end of turn.
        Whenever a Dragon you control enters, it deals X damage to any target, where X is the number of Dragons you control.
    """)
    private val silumvar = Cards.invent("Dragonlord Silumvar", "{4}{U}{B}", "Legendary Creature — Elder Dragon", """
        Flying, deathtouch
        When Dragonlord Silumvar enters, gain control of target creature or planeswalker for as long as you control Dragonlord Silumvar.
    """, "3/5")
    private val gaze = Cards.invent("Gaze of the Scalekings", "{4}{G}", "Enchantment",
        "At the beginning of combat on your turn, creatures you control with toughness 4 or greater get +2/+2 and gain vigilance until end of turn.")
    private val salve = Cards.invent("Dtk11 Salve", "{W}", "Instant", "You gain 4 life.")
    private val slay = Cards.invent("Dtk11 Slaying", "{B}", "Instant", "Destroy target creature.")
    private val harden = Cards.invent("Dtk11 Hardening", "{G}", "Instant", "Target creature gets +0/+3 until end of turn.")
    private val bear = Cards.invent("Dtk11 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dtk11 Ox", "{3}{W}", "Creature — Ox", "", "2/4")
    private val oldDragon = Cards.invent("Dtk11 Old Dragon", "{5}{R}", "Creature — Dragon", "", "4/4")
    private val youngDragon = Cards.invent("Dtk11 Young Dragon", "{R}", "Creature — Dragon", "Flying, lifelink", "1/1")
    private val walker = Cards.invent("Dtk11 Wanderer", "{3}", "Legendary Planeswalker — Wanderer", "[+1]: You gain 1 life.", loyalty = "4")

    // CR 119.7, 102.3: with three players, neither opponent gains life; the caster still does
    @Test
    fun opponentsLoseThreeAndCantGainLife() = scenario(players = 3) {
        alice.battlefield("Mountain", "Forest", "Plains")
        alice.hand(command, salve)
        bob.battlefield("Plains")
        bob.hand(salve)
        carol.battlefield("Plains")
        carol.hand(salve)
        alice.casts(command, modes = listOf(0, 1))
        playOut()
        alice.casts(salve)
        playOut()
        alice.passes()
        bob.casts(salve)
        playOut()
        alice.passes()
        bob.passes()
        carol.casts(salve)
        playOut()
        expect {
            alice.life shouldBe 24
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // CR 700.2d, 608.2c: the other two modes
    @Test
    fun aLandIsPutInAndCreaturesGrow() = scenario {
        alice.battlefield("Mountain", "Forest", bear)
        alice.hand(command, "Island")
        bob.battlefield(ox)
        alice.casts(command, modes = listOf(2, 3))
        playOut("Island")
        expect {
            alice.battlefield has "Island"
            bear.power shouldBe 3
            bear.toughness shouldBe 3
            bear hasKeyword Keyword.Reach
            ox.power shouldBe 2
            bob.life shouldBe 20
        }
    }

    // CR 603.6a, 120.3f: two triggers; the Dragon that entered deals the damage (its lifelink counts) and is counted itself
    @Test
    fun theEnteringDragonGetsHasteAndDealsTheDamage() = scenario {
        alice.battlefield("Mountain", tempest, oldDragon)
        alice.hand(youngDragon)
        bob.battlefield(oldDragon)
        alice.casts(youngDragon)
        playOut("bob")
        expect {
            youngDragon hasKeyword Keyword.Haste
            bob.life shouldBe 18
            alice.life shouldBe 22
        }
    }

    // CR 608.2h: the Dragon is gone when the trigger resolves: it still deals the damage as it last existed, and isn't counted
    @Test
    fun aDragonKilledInResponseStillDealsDamageForTheOthers() = scenario {
        alice.battlefield("Mountain", tempest, oldDragon)
        alice.hand(youngDragon)
        bob.battlefield("Swamp")
        bob.hand(slay)
        alice.casts(youngDragon)
        allPass()
        if (pending is Decision.OrderTriggers) answer(Answer.Order(decision<Decision.OrderTriggers>().triggers.map { it.index }))
        answer(Answer.Targets(listOf(target("bob"))))
        assertEquals(2, state.stack.size)
        alice.passes()
        bob.casts(slay, target = youngDragon)
        playOut("bob")
        expect {
            alice.graveyard has youngDragon
            bob.life shouldBe 19
            alice.life shouldBe 21
        }
    }

    // CR 611.2b: the planeswalker is alice's until she no longer controls the Dragonlord
    @Test
    fun aPlaneswalkerIsControlledWhileTheDragonlordIs() = scenario(players = 3) {
        alice.battlefield(*Array(6) { if (it < 3) "Island" else "Swamp" })
        alice.hand(silumvar)
        carol.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield("Swamp")
        bob.hand(slay)
        alice.casts(silumvar)
        playOut(walker)
        expect { walker.controller shouldBe alice.id }
        alice.passes()
        bob.casts(slay, target = silumvar)
        playOut()
        expect {
            walker.controller shouldBe carol.id
            walker.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    // CR 611.2c: the creatures are those with toughness 4 or greater as the trigger resolves
    @Test
    fun toughnessIsLookedAtOnce() = scenario {
        alice.battlefield("Forest", gaze, bear, ox)
        alice.hand(harden)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut()
        expect {
            ox.power shouldBe 4
            ox.toughness shouldBe 6
            ox hasKeyword Keyword.Vigilance
            bear.power shouldBe 2
        }
        alice.casts(harden, target = bear)
        playOut()
        expect {
            bear.power shouldBe 2
            bear.toughness shouldBe 5
            bear lacksKeyword Keyword.Vigilance
        }
        assertEquals(TurnStep.BeginningOfCombat, state.turn.step)
    }
}
