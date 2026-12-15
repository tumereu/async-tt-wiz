package arcanum.engine.sets.m21

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test

/** Chunk 4b of M21: an enters trigger needing two nonland, nontoken permanents with the same name, a trigger on loyalty abilities of one
 * planeswalker type, and an attack trigger needing two or more attackers with flying. */
class M21Chunk04bTriggersScenariosTest {
    private val duplicator = Cards.invent("Gleaming Duplicator", "{5}", "Artifact Creature — Construct",
        "When this creature enters, if you control two or more nonland, nontoken permanents with the same name as one another, create a 4/4 " +
            "colorless Construct artifact creature token.", "4/4")
    private val disciples = Cards.invent("Ridgekeep Disciples", "{2}{R}{R}", "Creature — Human Monk",
        "Whenever you activate a loyalty ability of a Chandra planeswalker, this creature deals 1 damage to each opponent.", "4/3")
    private val chandra = Cards.invent("Chandra, Ember Tutor", "{2}{R}{R}", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.")
    private val ajani = Cards.invent("Ajani, Mane Tutor", "{2}{W}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.")
    private val skimmer = Cards.invent("Surfline Skimmer", "{3}{U}", "Creature — Drake", """
        Flying
        Whenever you attack with two or more creatures with flying, draw a card.
    """.trimIndent(), "2/3")

    // CR 603.4, 201.2: two Steppe Idols share a name: the intervening "if" holds as it triggers and as it resolves
    @Test
    fun duplicatorCreatesATokenWithTwoPermanentsOfOneName() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", Plain.idol, Plain.idol)
        alice.hand(duplicator)
        alice.casts(duplicator)
        allPass()
        resolveAll()
        expect { alice.battlefield has "Construct Token" }
    }

    // CR 201.2a, 111.1: the lands sharing a name don't count, and a permanent doesn't share its name with itself: no token
    @Test
    fun duplicatorNeedsTwoNonlandPermanentsOfOneName() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", Plain.idol, Plain.golem)
        alice.hand(duplicator)
        alice.casts(duplicator)
        allPass()
        resolveAll()
        expect { alice.battlefield lacks "Construct Token" }
    }

    // CR 606.3, 602.2, 205.3j: a loyalty ability of a Chandra deals 1 damage to each opponent; one of another planeswalker type doesn't
    @Test
    fun disciplesPunishEachOpponentForAChandraAbility() = scenario(players = 3) {
        alice.battlefield(disciples)
        alice.battlefield(chandra, ajani, counters = listOf(CounterKind.Loyalty to 3))
        libraries()
        alice.activates(ajani)
        allPass()
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
        alice.activates(chandra)
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 22
        }
    }

    // CR 508.1, 603.2c: one attack with two creatures with flying draws a card
    @Test
    fun skimmerDrawsWhenTwoFlyersAttack() = scenario {
        alice.battlefield(skimmer, Plain.flyer)
        libraries()
        advanceTo(TurnStep.DeclareAttackers)
        val before = alice.hand.size
        alice.attacks(skimmer, Plain.flyer)
        resolveAll()
        expect { alice.hand.size shouldBe before + 1 }
    }

    // CR 603.2c: a declaration with only one creature with flying (and one without) doesn't trigger
    @Test
    fun skimmerNeedsTwoFlyers() = scenario {
        alice.battlefield(skimmer, Plain.bear)
        libraries()
        advanceTo(TurnStep.DeclareAttackers)
        val before = alice.hand.size
        alice.attacks(skimmer, Plain.bear)
        resolveAll()
        expect { alice.hand.size shouldBe before }
    }
}
