package arcanum.engine.sets.bfz

import arcanum.api.Keyword
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/*
 * BFZ chunk 04: rally triggers (CR 603.2): the optional look that sorts Allies to the top of the library, a payment, and effects on the whole team.
 */
class BfzChunk04RallyScenariosTest {
    private val oresk = Cards.invent("Oresk, Hedron Vanguard", "{2}{R}{W}", "Legendary Creature — Kor Ally", """
        Haste
        Rally — Whenever Oresk or another Ally you control enters, you may look at the top four cards of your library. If you do, reveal any number of Ally cards from among them, then put those cards on top of your library in any order and the rest on the bottom in any order.
    """, "3/4")
    private val druids = Cards.invent("Verdant Tender Druids", "{2}{G}{W}", "Creature — Elf Druid Ally",
        "Rally — Whenever this creature or another Ally you control enters, you may pay {1}. If you do, create a 1/1 green Plant creature token.", "3/3")
    private val healer = Cards.invent("Duskblood Healer", "{1}{B}", "Creature — Vampire Cleric Ally",
        "Rally — Whenever this creature or another Ally you control enters, each opponent loses 1 life and you gain 1 life.", "1/2")
    private val hookspinner = Cards.invent("Kor Hookspinner", "{1}{W}", "Creature — Kor Soldier Ally",
        "Rally — Whenever this creature or another Ally you control enters, creatures you control gain first strike until end of turn.", "2/2")
    private val wayfarer = Cards.invent("Wayfaring Ally", "{1}{W}", "Creature — Human Ally", "", "2/2")
    private val recruit = Cards.invent("Trailside Recruit", "{W}", "Creature — Human Ally", "", "1/1")
    private val loner = Cards.invent("Hedron Hopeful", "{W}", "Creature — Human", "", "1/1")

    /** Alice casts Oresk with two Allies among the top four cards, and is asked whether to look. */
    private fun Scenario.oreskEnters() {
        alice.library("Forest", recruit, "Island", wayfarer, "Swamp", "Plains")
        alice.hand(oresk)
        alice.castsWithoutCosts(oresk)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
    }

    // CR 401.4, 701.20a: the Allies revealed go on top and the rest to the bottom, each in the order chosen
    @Test
    fun theAlliesGoOnTopAndTheRestToTheBottomInTheChosenOrders() = scenario {
        oreskEnters()
        answer(Answer.YesNo(true))
        assertFails { alice.chooses("Forest") }
        assertEquals(0, decision<Decision.ChooseObjects>().min)
        alice.chooses(recruit, wayfarer)
        alice.chooses("Island", "Forest")
        alice.chooses(wayfarer, recruit)
        resolveAll()
        expect { alice.library.names shouldBe listOf(wayfarer, recruit, "Swamp", "Plains", "Island", "Forest") }
    }

    // "any number": an Ally not revealed goes to the bottom with the rest; none may be revealed
    @Test
    fun alliesNotRevealedGoToTheBottom() {
        scenario {
            oreskEnters()
            answer(Answer.YesNo(true))
            alice.chooses(wayfarer)
            alice.chooses(recruit, "Island", "Forest")
            resolveAll()
            expect { alice.library.names shouldBe listOf(wayfarer, "Swamp", "Plains", recruit, "Island", "Forest") }
        }
        scenario {
            oreskEnters()
            answer(Answer.YesNo(true))
            alice.chooses()
            alice.chooses(wayfarer, "Island", recruit, "Forest")
            resolveAll()
            expect { alice.library.names shouldBe listOf("Swamp", "Plains", wayfarer, "Island", recruit, "Forest") }
        }
    }

    // CR 608.2d: declining to look leaves the library as it was
    @Test
    fun decliningLeavesTheLibraryAlone() = scenario {
        oreskEnters()
        answer(Answer.YesNo(false))
        resolveAll()
        assertNull(pending)
        expect { alice.library.names shouldBe listOf("Forest", recruit, "Island", wayfarer, "Swamp", "Plains") }
    }

    // CR 603.2, 102.3: this creature or another Ally you control; not another player's Ally or a creature that isn't one; every opponent loses 1
    @Test
    fun theHealerDrainsEachOpponentForAlliesYouControl() = scenario(players = 3) {
        alice.hand(healer, wayfarer, loner)
        bob.hand(recruit)
        alice.castsWithoutCosts(healer)
        resolveAll()
        fun lives(a: Int, others: Int) = expect { alice.life shouldBe a; bob.life shouldBe others; carol.life shouldBe others }
        lives(21, 19)
        alice.castsWithoutCosts(wayfarer)
        resolveAll()
        lives(22, 18)
        alice.castsWithoutCosts(loner)
        resolveAll()
        lives(22, 18)
        bob.castsWithoutCosts(recruit)
        resolveAll()
        lives(22, 18)
    }

    // CR 611.2c: the creatures you control as the trigger resolves, the entering one among them, not one that comes later or an opponent's
    @Test
    fun onlyTheCreaturesThereAsItResolvesGainFirstStrike() = scenario {
        alice.battlefield(hookspinner)
        alice.hand(wayfarer, loner)
        bob.battlefield(recruit)
        alice.castsWithoutCosts(wayfarer)
        resolveAll()
        alice.castsWithoutCosts(loner)
        resolveAll()
        expect {
            hookspinner hasKeyword Keyword.FirstStrike.kind
            wayfarer hasKeyword Keyword.FirstStrike.kind
            loner lacksKeyword Keyword.FirstStrike.kind
            recruit lacksKeyword Keyword.FirstStrike.kind
        }
    }

    // CR 118.12: a Plant only when {1} is paid
    @Test
    fun theDruidsMakeAPlantOnlyWhenPaid() {
        for (pays in listOf(true, false)) scenario {
            alice.battlefield("Forest")
            alice.hand(druids)
            alice.castsWithoutCosts(druids)
            playOut(may = pays)
            expect {
                if (pays) alice.battlefield has "Plant Token" else alice.battlefield lacks "Plant Token"
                "Forest".tapped shouldBe pays
            }
        }
    }
}
