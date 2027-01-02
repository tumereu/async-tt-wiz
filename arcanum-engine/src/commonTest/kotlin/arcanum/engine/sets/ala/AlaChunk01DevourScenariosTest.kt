package arcanum.engine.sets.ala

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** ALA chunk 01: devour (CR 702.82) and the abilities that count the creatures devoured. */
class AlaChunk01DevourScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val sapling = "Saproling Token"

    private val brute = Cards.invent("Mudfen Brute", "{1}{R}", "Creature — Ogre", "", "2/2")
    private val imp = Cards.invent("Mudfen Imp", "{1}{B}", "Creature — Imp", "", "1/1")
    private val golem = Cards.invent("Mudfen Golem", "{3}", "Artifact Creature — Golem", "This creature can't be sacrificed.", "2/2")
    private val ox = Cards.invent("Mudfen Ox", "{4}{G}", "Creature — Ox", "", "4/7")
    private val sprout = Cards.invent("Mudfen Sprout", "{G}", "Sorcery", "Create a 1/1 green Saproling creature token.")
    private val doom = Cards.invent("Mudfen Doom", "{B}", "Instant", "Destroy target creature.")
    private val twin = Cards.invent("Mudfen Twin", "{2}{U}", "Instant", "Create a token that's a copy of target creature.")
    private val flicker = Cards.invent("Mudfen Flicker", "{W}", "Instant",
        "Exile target creature you control, then return it to the battlefield under its owner's control.")
    private val mimic = Cards.invent("Mudfen Mimic", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val summons = Cards.invent("Mudfen Summons", "{2}{B}", "Sorcery", "Put target creature card from a graveyard onto the battlefield under your control.")
    private val emptyGraves = Cards.invent("Mudfen Empty Graves", "{1}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")

    private val glutton = Cards.invent("Bogmulch Glutton", "{4}{G}", "Creature — Elemental",
        "Devour 1 (As this creature enters, you may sacrifice any number of creatures. It enters with that many +1/+1 counters on it.)\n" +
            "When this creature enters, draw a card for each creature it devoured.", "3/3")
    private val gourmand = Cards.invent("Cinder Gourmand", "{5}{B}", "Creature — Elemental",
        "Devour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)\n" +
            "When this creature enters, target player discards a card for each creature it devoured.", "4/4")
    private val hellion = Cards.invent("Pyre Gullet Hellion", "{3}{R}{R}", "Creature — Hellion",
        "Devour 1 (As this creature enters, you may sacrifice any number of creatures. It enters with that many +1/+1 counters on it.)\n" +
            "When this creature enters, it deals 3 damage to each creature.", "3/3")
    private val patriarch = Cards.invent("Sporemaw Patriarch", "{3}{G}{G}", "Creature — Fungus",
        "Devour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)\n" +
            "At the beginning of your upkeep, create a 1/1 green Saproling creature token for each +1/+1 counter on this creature.", "4/4")
    private val dragon = Cards.invent("Maw-Wing Dragon", "{3}{R}{R}{R}", "Creature — Dragon",
        "Flying, haste\nDevour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)", "4/4")
    private val elder = Cards.invent("Scaletooth Elder", "{2}{R}", "Creature — Lizard Warrior",
        "Devour 3 (As this creature enters, you may sacrifice any number of creatures. It enters with three times that many +1/+1 counters on it.)", "1/1")

    private fun Scenario.forests() = alice.library(*Array(8) { "Forest" })
    private fun Scenario.drawn() = alice.hand.names.count { it == "Forest" }

    // ---- A card for each creature devoured

    // CR 702.82b: a creature token counts though it is gone for good (CR 111.7), and so does a card exiled instead of put into the graveyard; only creatures
    // its controller controls are offered
    @Test
    fun aCardForEachCreatureDevouredWhereverItWent() {
        for (graves in listOf(true, false)) scenario(players = 3) {
            forests()
            alice.battlefield(brute, imp)
            bob.battlefield(ox)
            if (!graves) carol.battlefield(emptyGraves)
            alice.hand(sprout, glutton)
            alice.castsWithoutCosts(sprout)
            playOut()
            alice.castsWithoutCosts(glutton)
            resolve()
            val offered = decision<Decision.ChooseObjects>()
            assertEquals(3, offered.options.size)
            assertTrue(card(ox) !in offered.options)
            playOut(brute, sapling)
            assertEquals(2, drawn())
            expect {
                glutton.counters(p1p1) shouldBe 2
                brute.zone shouldBe if (graves) Zone.Graveyard else Zone.Exile
                alice.battlefield has imp
                alice.battlefield lacks sapling
            }
        }
    }

    // CR 702.82a: "any number" may be none
    @Test
    fun nothingDevouredNothingDrawn() = scenario {
        forests()
        alice.battlefield(brute)
        alice.hand(glutton)
        alice.castsWithoutCosts(glutton)
        playOut()
        assertEquals(0, drawn())
        expect {
            glutton.power shouldBe 3
            alice.battlefield has brute
        }
    }

    // CR 101.2, 702.82b: "devoured" is "sacrificed": a creature that can't be sacrificed wasn't, and gives neither a counter nor a card
    @Test
    fun aCreatureThatCantBeSacrificedIsntDevoured() = scenario {
        forests()
        alice.battlefield(brute, golem)
        alice.hand(glutton)
        alice.castsWithoutCosts(glutton)
        playOut(brute, golem)
        assertEquals(1, drawn())
        expect {
            glutton.counters(p1p1) shouldBe 1
            alice.battlefield has golem
        }
    }

    // CR 608.2h: destroyed with its trigger on the Stack, it is asked as it last existed
    @Test
    fun theNumberStaysWhenItDiesInResponse() = scenario {
        forests()
        alice.battlefield(brute, imp)
        alice.hand(glutton, doom)
        alice.castsWithoutCosts(glutton)
        resolve()
        alice.chooses(brute, imp)
        assertEquals(1, state.stack.size)
        alice.castsWithoutCosts(doom, target = glutton)
        resolve()
        expect { alice.graveyard has glutton }
        assertEquals(0, drawn())
        playOut()
        assertEquals(2, drawn())
    }

    // CR 400.7: blinked, it is a new object, which devours anew and counts only that
    @Test
    fun blinkedItCountsOnlyWhatItDevoursThen() = scenario {
        forests()
        alice.battlefield(brute, imp, ox)
        alice.hand(glutton, flicker)
        alice.castsWithoutCosts(glutton)
        playOut(brute, imp)
        assertEquals(2, drawn())
        alice.castsWithoutCosts(flicker, target = glutton)
        playOut(glutton, ox)
        assertEquals(3, drawn())
        expect { glutton.counters(p1p1) shouldBe 1 }
    }

    // CR 707.2, 702.82b, 111.1: a token copy and a creature entering as a copy devour and count their own, not what the original devoured
    @Test
    fun copiesCountWhatTheyDevoured() {
        for (token in listOf(true, false)) scenario(players = 3) {
            forests()
            alice.battlefield(brute, imp, ox)
            alice.hand(glutton, twin, mimic)
            alice.castsWithoutCosts(glutton)
            playOut(brute, imp)
            assertEquals(2, drawn())
            if (token) alice.castsWithoutCosts(twin, target = glutton) else {
                alice.castsWithoutCosts(mimic)
                resolve()
                alice.chooses(glutton)
            }
            playOut(ox)
            assertEquals(3, drawn(), "token: $token")
            assertEquals(listOf(4, 5), state.battlefield.mapNotNull { view()[it]!!.power }.sorted())
        }
    }

    // CR 110.2, 614.12: the player it enters under devours and draws, not its owner
    @Test
    fun thePlayerItEntersUnderDevoursAndDraws() = scenario(players = 3) {
        forests()
        bob.library("Island", "Island")
        bob.graveyard(glutton)
        bob.battlefield(ox)
        alice.battlefield(brute)
        alice.hand(summons)
        alice.castsWithoutCosts(summons, target = glutton)
        playOut(brute)
        assertEquals(1, drawn())
        expect {
            bob.hand.size shouldBe 0
            bob.battlefield has ox
        }
    }

    // ---- A discard for each creature devoured

    // CR 702.82b, 701.9b: two devoured are four counters but two cards, which the targeted player chooses; the third player isn't touched
    @Test
    fun theTargetDiscardsACardForEachNotForEachCounter() = scenario(players = 3) {
        alice.battlefield(brute, imp)
        alice.hand(gourmand)
        bob.hand("Island", "Swamp", "Mountain")
        carol.hand("Plains", "Plains")
        alice.castsWithoutCosts(gourmand)
        playOut(brute, imp, "bob")
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, choice.player)
        assertEquals(2, choice.min)
        bob.chooses("Island", "Mountain")
        playOut()
        expect {
            gourmand.counters(p1p1) shouldBe 4
            bob.hand.names shouldBe listOf("Swamp")
            carol.hand.size shouldBe 2
        }
    }

    // CR 609.3: more devoured than cards in hand: the whole hand; none devoured: nothing
    @Test
    fun theWholeHandOrNothing() {
        for (eats in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(brute, imp)
            alice.hand(gourmand)
            carol.hand("Plains")
            alice.castsWithoutCosts(gourmand)
            playOut(*(if (eats) arrayOf(brute, imp) else emptyArray()), "carol")
            expect { carol.hand.size shouldBe if (eats) 0 else 1 }
        }
    }

    // ---- The counters

    // CR 702.82a: what it devoured is gone before its damage; it is dealt 3 too and lives by its counter
    @Test
    fun theHellionSurvivesItsOwnDamageByDevouring() {
        for (eats in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(brute)
            bob.battlefield(imp)
            carol.battlefield(ox)
            alice.hand(hellion)
            alice.castsWithoutCosts(hellion)
            playOut(*(if (eats) arrayOf(brute) else emptyArray()))
            expect {
                hellion.zone shouldBe if (eats) Zone.Battlefield else Zone.Graveyard
                alice.graveyard has brute
                bob.graveyard has imp
                carol.battlefield has ox
            }
        }
    }

    // CR 702.82a, 122.1: twice as many counters, and a Saproling for each of them at its controller's upkeep only
    @Test
    fun thePatriarchGrowsASaprolingForEachCounter() = scenario {
        listOf(alice, bob).forEach { it.library(*Array(6) { "Forest" }) }
        alice.battlefield(brute, imp)
        alice.hand(patriarch)
        alice.castsWithoutCosts(patriarch)
        playOut(brute, imp)
        expect { patriarch.power shouldBe 8 }
        advanceTo(TurnStep.Draw, turn = 2)
        expect { alice.battlefield lacks sapling }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        assertEquals(4, alice.battlefield.names.count { it == sapling })
    }

    // CR 702.10b: it attacks at once with the counters
    @Test
    fun theDragonAttacksWithItsCounters() = scenario {
        alice.battlefield(brute)
        alice.hand(dragon)
        alice.castsWithoutCosts(dragon)
        playOut(brute)
        hits(dragon)
        expect { bob.life shouldBe 14 }
    }

    // CR 702.82a: three for each
    @Test
    fun theElderGetsThreeForEach() = scenario {
        alice.battlefield(brute, imp)
        alice.hand(elder)
        alice.castsWithoutCosts(elder)
        playOut(brute, imp)
        expect { elder.toughness shouldBe 7 }
    }
}
