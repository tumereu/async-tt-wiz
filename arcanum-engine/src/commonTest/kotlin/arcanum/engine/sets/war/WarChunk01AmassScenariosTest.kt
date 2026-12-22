package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.hits
import kotlin.test.Test
import kotlin.test.assertTrue

/** War of the Spark chunk 01: amass Zombies in play: "the Army you amassed" dealing damage, X counted as amass is followed, the damage
 * dealt this way, an upkeep amass growing a token to the power a trigger looks for, and which creatures amass can choose. */
class WarChunk01AmassScenariosTest {
    private val amassReminder = "If you don't control an Army, create a 0/0 black Zombie Army creature token first.)"
    private val legion = Cards.invent("Call of the Undying Legion", "{2}{U}{U}{B}", "Sorcery",
        "Call of the Undying Legion deals 4 damage to target creature and you gain life equal to the damage dealt this way. Target player " +
            "mills four cards. Amass Zombies 4. (Put four +1/+1 counters on an Army you control. It's also a Zombie. $amassReminder")
    private val savagery = Cards.invent("Sweeping Savagery", "{1}{B}{R}{R}", "Sorcery",
        "Amass Zombies 2, then the Army you amassed deals damage equal to its power to each non-Army creature. (To amass Zombies 2, put " +
            "two +1/+1 counters on an Army you control. It's also a Zombie. $amassReminder")
    private val lastStand = Cards.invent("Begin the Last Stand", "{4}{U}{U}", "Instant", """
        This spell can't be countered.
        Draw two cards, then amass Zombies X, where X is the number of cards in your hand. (Put X +1/+1 counters on an Army you control. It's also a Zombie. $amassReminder
    """.trimIndent())
    private val incursion = Cards.invent("Gravehorde Incursion", "{1}{B}", "Enchantment", """
        At the beginning of your upkeep, you lose 1 life and amass Zombies 1. (Put a +1/+1 counter on an Army you control. It's also a Zombie. $amassReminder
        Whenever a Zombie token you control with power 6 or greater attacks, it gains lifelink until end of turn.
    """.trimIndent())
    private val overrun = Cards.invent("Overrun the Ward", "{1}{U}{R}", "Sorcery",
        "Amass Zombies X, where X is the number of instant and sorcery cards in your graveyard. (Put X +1/+1 counters on an Army you " +
            "control. It's also a Zombie. $amassReminder")
    private val advance = Cards.invent("Unending Advance", "{3}{U}", "Sorcery",
        "Amass Zombies 3. (Put three +1/+1 counters on an Army you control. It's also a Zombie. $amassReminder")
    private val fiveRanks = Cards.invent("War01 Swelling Ranks", "{2}{B}", "Sorcery", "Amass Zombies 5.")
    private val fourRanks = Cards.invent("War01 Gathering Ranks", "{2}{B}", "Sorcery", "Amass Zombies 4.")
    private val mouse = Cards.invent("War01 Field Mouse", "{W}", "Creature — Mouse", "", "1/1")
    private val bear = Cards.invent("War01 Hill Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("War01 Ridge Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("War01 Stone Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val boneLegion = Cards.invent("War01 Bone Legion", "{2}{B}", "Creature — Zombie Army", "", "0/0")
    private val ashLegion = Cards.invent("War01 Ash Legion", "{2}{B}", "Creature — Zombie Army", "", "0/0")
    private val idol = Cards.invent("War01 Shifting Idol", "{2}", "Kindred Artifact — Shapeshifter", "Changeling (This card is every creature type.)")
    private val visitation = Cards.invent("War01 Heavenly Muster", "{3}{W}{W}", "Enchantment",
        "If one or more creature tokens would be created under your control, that many 4/4 white Angel creature tokens with flying are created instead.")
    private val jolt = Cards.invent("War01 Quick Jolt", "{R}", "Instant", "War01 Quick Jolt deals 1 damage to any target.")
    private val insight = Cards.invent("War01 Brief Insight", "{U}", "Instant", "Draw a card.")
    private val study = Cards.invent("War01 Patient Study", "{1}{U}", "Sorcery", "Draw a card.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val army = "Zombie Army Token"

    /** All 4 damage is dealt to the 2-toughness creature, so Alice gains 4 (CR 120.3e); Bob mills four; the new Army gets 4 counters. */
    // CR 608.2c, 120.3e, 701.17a, 701.47a
    @Test
    fun legionGainsTheDamageDealtThenMillsAndAmasses() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Swamp")
        alice.hand(legion)
        carol.battlefield(bear)
        bob.library("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.casts(legion, targets = listOf(bear, "bob"))
        resolveAll()
        expect {
            carol.graveyard has bear
            alice.life shouldBe 24
            bob.graveyard.size shouldBe 4
            bob.library.size shouldBe 1
            army.counters(p1p1) shouldBe 4
        }
    }

    /** With no Army, a new 0/0 gets two counters and deals 2 damage to each creature that isn't an Army, its controller's own included;
     * an opponent's Army isn't Alice's to choose and isn't dealt damage. */
    // CR 701.47a, 701.47c, 120.3e
    @Test
    fun savageryTheNewArmyDealsItsPowerToEachNonArmyCreature() = scenario(players = 3) {
        alice.battlefield("Swamp", "Mountain", "Mountain", "Mountain", mouse)
        alice.hand(savagery)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        carol.battlefield(boneLegion, counters = listOf(p1p1 to 1))
        alice.casts(savagery)
        resolveAll()
        expect {
            alice.graveyard has mouse
            bob.graveyard has bear
            army.counters(p1p1) shouldBe 2
            card(army).view.obj?.damage shouldBe 0
            ogre.view.obj?.damage shouldBe 2
            boneLegion.counters(p1p1) shouldBe 1
            boneLegion.view.obj?.damage shouldBe 0
        }
    }

    /** With two Armies Alice chooses one: the chosen one gets the counters and deals damage equal to its own power, 5. */
    // CR 701.47a, 701.47c
    @Test
    fun savageryTheChosenArmyDealsTheDamage() = scenario {
        alice.battlefield("Swamp", "Mountain", "Mountain", "Mountain")
        alice.battlefield(boneLegion, counters = listOf(p1p1 to 1))
        alice.battlefield(ashLegion, counters = listOf(p1p1 to 3))
        alice.hand(savagery)
        bob.battlefield(giant)
        alice.casts(savagery)
        resolveAll()
        alice.chooses(ashLegion)
        resolveAll()
        expect {
            ashLegion.counters(p1p1) shouldBe 5
            boneLegion.counters(p1p1) shouldBe 1
            boneLegion.view.obj?.damage shouldBe 0
            bob.graveyard has giant
        }
    }

    /** X is the number of cards in hand after the two draws: two kept plus two drawn (the spell itself is on the Stack). */
    // CR 608.2c, 608.2h, 107.3c
    @Test
    fun lastStandCountsTheHandAfterDrawing() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(lastStand, bear, mouse)
        alice.library("Plains", "Plains", "Plains")
        alice.casts(lastStand)
        resolveAll()
        expect {
            alice.hand.size shouldBe 4
            army.counters(p1p1) shouldBe 4
        }
    }

    /** X counts the instant and sorcery cards in the graveyard as it resolves, not the spell itself, still on the Stack. */
    // CR 608.2h, 608.2n, 107.3c
    @Test
    fun overrunCountsInstantsAndSorceriesButNotItself() = scenario {
        alice.battlefield("Island", "Island", "Mountain")
        alice.graveyard(jolt, insight, study, bear, "Mountain")
        alice.hand(overrun)
        alice.casts(overrun)
        resolveAll()
        expect {
            army.counters(p1p1) shouldBe 3
            alice.graveyard has overrun
        }
    }

    /** Amass on turn 1, then the upkeep trigger: Alice loses 1 life and the Army gets one more counter (CR 503.1a). */
    private fun Scenario.armyGrownAtUpkeep(ranks: String) {
        alice.battlefield("Swamp", "Swamp", "Swamp", incursion)
        alice.hand(ranks)
        alice.library("Swamp", "Swamp")
        bob.library("Plains", "Plains")
        alice.casts(ranks)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
    }

    /** The upkeep trigger makes the 5/5 Army a 6/6; as it attacks it gains lifelink, so Alice gains the 6 it deals. */
    // CR 503.1a, 508.3a, 702.15a, 701.47a
    @Test
    fun incursionGivesLifelinkToAZombieTokenWithPowerSix() = scenario {
        armyGrownAtUpkeep(fiveRanks)
        expect {
            alice.life shouldBe 19
            army.counters(p1p1) shouldBe 6
        }
        hits(army)
        expect {
            bob.life shouldBe 14
            alice.life shouldBe 25
        }
    }

    /** A 5/5 Zombie token attacking doesn't trigger it: no life gained. */
    // CR 508.3a, 603.2
    @Test
    fun incursionIgnoresAZombieTokenWithPowerFive() = scenario {
        armyGrownAtUpkeep(fourRanks)
        hits(army)
        expect {
            bob.life shouldBe 15
            alice.life shouldBe 19
            army lacksKeyword arcanum.api.Keyword.Lifelink.kind
        }
    }

    /** A kindred Army (changeling, CR 702.73a) isn't an Army creature: amass creates a token and puts the counters on it. */
    // CR 701.47a, 702.73a
    @Test
    fun amassChoosesOnlyAnArmyCreature() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", idol)
        alice.hand(advance)
        alice.casts(advance)
        resolveAll()
        expect {
            army.counters(p1p1) shouldBe 3
            idol.counters(p1p1) shouldBe 0
        }
    }

    /** The Army token is created as a 4/4 Angel instead; with no Army creature to choose, no counters are put and it doesn't become a
     * Zombie. */
    // CR 701.47a, 614.1a
    @Test
    fun amassPutsNoCountersWhenTheTokenIsReplaced() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", visitation)
        alice.hand(advance)
        alice.casts(advance)
        resolveAll()
        expect {
            "Angel Token".power shouldBe 4
            "Angel Token".counters(p1p1) shouldBe 0
            assertTrue(Subtype("Zombie") !in "Angel Token".subtypes)
        }
    }
}
