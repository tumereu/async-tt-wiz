package arcanum.engine.sets.rna

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** RNA chunk 02, played: riot creatures: hexproof for a player and a creature only during their turn (3 players), an attack pump whose
 * X is fixed as it resolves (last known information if the source left), an ability that needs riot's counter, and riot granted by
 * another permanent as a creature enters (a second instance on one with its own). The plain riot, trample, menace and pump cards are
 * mechanically the same as tested ones. */
class RnaChunk02RiotScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val hexwarden = Cards.invent("Gruul Hexwarden", "{1}{R}{G}", "Creature — Ogre Warrior", """
        Riot (This creature enters with your choice of a +1/+1 counter or haste.)
        Trample
        During your turn, you and this creature have hexproof.
    """, "3/3")
    private val beastcaller = Cards.invent("Gruul Beastcaller", "{3}{G}", "Creature — Human Shaman", """
        Riot (This creature enters with your choice of a +1/+1 counter or haste.)
        Whenever this creature attacks, another target creature you control gets +X/+0 until end of turn, where X is this creature's power.
    """, "2/2")
    private val pyrewing = Cards.invent("Skarrgan Pyrewing", "{3}{R}{R}", "Creature — Dragon", """
        Riot (This creature enters with your choice of a +1/+1 counter or haste.)
        Flying
        {3}{R}: This creature deals 2 damage divided as you choose among one or two targets. Activate only if this creature has a +1/+1 counter on it.
    """, "4/4")
    private val scrapper = Cards.invent("Zhur-Taa Scrapper", "{R}{G}", "Creature — Goblin Berserker",
        "Riot (This creature enters with your choice of a +1/+1 counter or haste.)", "2/2")
    private val rhythm = Cards.invent("Rna02 Riotous Rhythm", "{1}{R}{G}", "Enchantment",
        "Nontoken creatures you control have riot. (They enter with your choice of a +1/+1 counter or haste.)")
    private val bear = Cards.invent("Rna02 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elf = Cards.invent("Rna02 Elf", "{G}", "Creature — Elf", "", "1/1")
    private val shock = Cards.invent("Rna02 Shock", "{R}", "Instant", "Rna02 Shock deals 2 damage to any target.")
    private val bolt = Cards.invent("Rna02 Bolt", "{R}", "Instant", "Rna02 Bolt deals 3 damage to target creature.")
    private val growth = Cards.invent("Rna02 Growth", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")

    /** Answers riot's choice for each instance as it enters, ordering same-kind replacements as offered (CR 616.1). */
    private fun Scenario.riots(vararg choices: String) {
        for (choice in choices) {
            while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
            option(choice)
        }
    }

    // CR 702.11b, 702.11c: during its controller's turn neither the player nor this creature can be the target of an opponent's spell;
    // the other opponent and that opponent's creature can
    @Test
    fun hexwardenAndItsControllerHaveHexproofDuringTheirTurn() = scenario(players = 3) {
        alice.battlefield(hexwarden)
        bob.battlefield("Mountain")
        bob.hand(shock)
        carol.battlefield(bear)
        turn(number = 1, active = alice, priority = bob)
        bob.casts(shock)
        val options = decision<Decision.Targets>().options
        assertFalse(target("alice") in options, "alice: $options")
        assertFalse(target(hexwarden) in options, "hexwarden: $options")
        assertTrue(target("carol") in options, "carol: $options")
        assertTrue(target(bear) in options, "bear: $options")
    }

    // CR 702.11c: on another player's turn the condition fails: an opponent's spell targets the player and the creature
    @Test
    fun hexwardenAndItsControllerCanBeTargetedOnAnotherTurn() = scenario(players = 3) {
        alice.battlefield(hexwarden)
        carol.battlefield("Mountain", "Mountain")
        carol.hand(shock, bolt)
        turn(number = 2, active = bob, priority = carol)
        carol.casts(shock, target = "alice")
        carol.casts(bolt, target = hexwarden)
        resolveAll()
        expect { alice.graveyard has hexwarden }
        assertEquals(18, alice.life)
    }

    // CR 608.2h, 611.2c: X is this creature's power once, as the trigger resolves: a later pump of this creature doesn't change it
    @Test
    fun beastcallerFixesXAsItResolves() = scenario {
        alice.battlefield(beastcaller, counters = listOf(p1p1 to 1))
        alice.battlefield(bear, "Forest")
        alice.hand(growth)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(beastcaller)
        targetsIfAsked(bear)
        resolveAll()
        expect { bear.power shouldBe 5 }
        alice.casts(growth, target = beastcaller)
        resolveAll()
        expect {
            beastcaller.power shouldBe 6
            bear.power shouldBe 5
            bear.toughness shouldBe 2
        }
    }

    // CR 608.2h: the source left the battlefield before the trigger resolved: X is its last known power (2 plus its +1/+1 counter)
    @Test
    fun beastcallerKilledInResponseGivesItsLastKnownPower() = scenario {
        alice.battlefield(beastcaller, counters = listOf(p1p1 to 1))
        alice.battlefield(bear)
        bob.battlefield("Mountain")
        bob.hand(bolt)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(beastcaller)
        targetsIfAsked(bear)
        alice.passes()
        bob.casts(bolt, target = beastcaller)
        resolveAll()
        expect {
            alice.graveyard has beastcaller
            bear.power shouldBe 5
        }
    }

    // CR 702.136a: the +1/+1 counter chosen; CR 602.5b: its ability needs that counter; CR 601.2d, 602.2b: 2 damage divided between a
    // creature of one opponent and another opponent
    @Test
    fun pyrewingWithRiotsCounterDividesItsDamage() = scenario(players = 3) {
        alice.battlefield(*Array(9) { "Mountain" })
        alice.hand(pyrewing)
        bob.battlefield(elf)
        alice.casts(pyrewing)
        allPass()
        option("+1/+1")
        expect { pyrewing.power shouldBe 5 }
        alice.activates(pyrewing, targets = listOf(elf, "carol"))
        answer(Answer.Division(listOf(Share(target(elf), 1), Share(target("carol"), 1))))
        playOut()
        expect { bob.graveyard has elf }
        assertEquals(19, carol.life)
        assertEquals(20, bob.life)
    }

    // CR 702.136a: haste chosen, so no counter: CR 602.5b: the ability can't be activated
    @Test
    fun pyrewingWithRiotsHasteCantActivate() = scenario {
        alice.battlefield(*Array(9) { "Mountain" })
        alice.hand(pyrewing)
        alice.casts(pyrewing)
        allPass()
        option("haste")
        expect { pyrewing hasKeyword Keyword.Haste }
        assertFailsWith<IllegalArgumentException> { alice.activates(pyrewing, target = "bob") }
    }

    // CR 702.136b: its own riot and one granted by another permanent (CR 614.12) each work separately: two +1/+1 counters
    @Test
    fun twoInstancesOfRiotEachGiveACounter() = scenario {
        alice.battlefield(rhythm, "Mountain", "Forest")
        alice.hand(scrapper)
        alice.casts(scrapper)
        allPass()
        riots("+1/+1", "+1/+1")
        expect {
            scrapper.counters(p1p1) shouldBe 2
            scrapper.power shouldBe 4
            scrapper lacksKeyword Keyword.Haste
        }
    }

    // CR 614.12: a creature with no riot of its own entering under the grant has riot as it would exist on the battlefield
    @Test
    fun grantedRiotOnACreatureWithoutItsOwn() = scenario {
        alice.battlefield(rhythm, "Forest", "Forest")
        alice.hand(bear)
        alice.casts(bear)
        allPass()
        riots("haste")
        expect {
            bear hasKeyword Keyword.Haste
            bear.counters(p1p1) shouldBe 0
        }
    }

    // CR 614.12: another player's "creatures you control have riot" isn't one the entering creature would have: only its own riot, asked of
    // its controller (CR 702.136a)
    @Test
    fun anotherPlayersGrantGivesNoSecondRiot() = scenario(players = 3) {
        bob.battlefield(rhythm)
        alice.battlefield("Mountain", "Forest")
        alice.hand(scrapper)
        alice.casts(scrapper)
        allPass()
        riots("+1/+1")
        assertFalse(pending is Decision.ChooseOption, "a second riot choice: $pending")
        expect { scrapper.counters(p1p1) shouldBe 1 }
    }

    // CR 702.136b: one instance gives the counter, the other haste
    @Test
    fun twoInstancesOfRiotCounterAndHaste() = scenario {
        alice.battlefield(rhythm, "Mountain", "Forest")
        alice.hand(scrapper)
        alice.casts(scrapper)
        allPass()
        riots("+1/+1", "haste")
        expect {
            scrapper.counters(p1p1) shouldBe 1
            scrapper hasKeyword Keyword.Haste
        }
    }
}
