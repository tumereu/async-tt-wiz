package arcanum.engine.sets.ktk

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.payYes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/** KTK chunk 02: ferocious played, with and without a creature with power 4 or greater, asked as the spell resolves (CR 608.2c). */
class KtkChunk02FerociousScenariosTest {
    private val tusker = Cards.invent("Hulking Tusker", "{3}{G}", "Creature — Elephant", "", "4/4")
    private val whelp = Cards.invent("Steppe Whelp", "{1}{G}", "Creature — Hound", "", "2/2")
    private val raptor = Cards.invent("Cliffside Raptor", "{2}{G}", "Creature — Beast", "", "3/4")
    private val ambusher = Cards.invent("Reedbed Ambusher", "{G}", "Creature — Snake", "Flash", "2/2")
    private val pilgrim = Cards.invent("Lantern Pilgrim", "{W}", "Creature — Human", "", "1/1")
    private val solace = Cards.invent("Quiet Solace", "{W}", "Instant", "You gain 3 life.")
    private val dismissal = Cards.invent("Brusque Send-Off", "{U}", "Instant", "Return target creature to its owner's hand.")

    private val greatly = "you control a creature with power 4 or greater"
    private val talons = Cards.invent("Reaver's Talons", "{X}{R}", "Sorcery",
        "Reaver's Talons deals X damage to any target.\nFerocious — Reaver's Talons deals X plus 2 damage instead if $greatly.")
    private val haymaker = Cards.invent("Brutal Haymaker", "{1}{G}", "Sorcery",
        "Target creature you control fights target creature you don't control. (Each deals damage equal to its power to the other.)\n" +
            "Ferocious — The creature you control gets +2/+2 until end of turn before it fights if $greatly.")
    private val pack = Cards.invent("Unveil the Hidden Pack", "{4}{G}{G}", "Sorcery",
        "Reveal the top eight cards of your library. You may put a creature card from among them onto the battlefield. Put the rest into your graveyard.\n" +
            "Ferocious — If $greatly, you may put two creature cards onto the battlefield instead of one.")
    private val refusal = Cards.invent("Obstinate Refusal", "{U}", "Instant",
        "Counter target noncreature spell unless its controller pays {1}.\nFerocious — If $greatly, counter that spell instead.")
    private val crags = Cards.invent("Hail of Crags", "{2}{R}", "Sorcery",
        "Hail of Crags deals 1 damage to each creature you don't control.\nFerocious — If $greatly, creatures can't block this turn.")
    private val horde = Cards.invent("Nourish the Horde", "{1}{G}", "Instant", "You gain 5 life.\nFerocious — You gain 10 life instead if $greatly.")
    private val swat = Cards.invent("Swat Aside", "{1}{U}", "Instant",
        "Return target creature to its owner's hand.\nFerocious — If $greatly, you may draw a card. If you do, discard a card.")
    private val gust = Cards.invent("Glacial Gust", "{X}{U}", "Instant",
        "Tap X target creatures.\nFerocious — If $greatly, those creatures don't untap during their controllers' next untap steps.")
    private val bellow = Cards.invent("Bellow of Defiance", "{2}{G}", "Sorcery",
        "All creatures able to block target creature this turn do so.\n" +
            "Ferocious — That creature gains indestructible until end of turn if $greatly.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // CR 608.2c, 107.3i; an opponent's creature doesn't count
    @Test
    fun talonsDealTwoMore() {
        for (fierce in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(*lands("Mountain", 4))
            if (fierce) alice.battlefield(tusker) else bob.battlefield(tusker)
            alice.hand(talons)
            alice.casts(talons, target = "carol", x = 3)
            resolveAll()
            expect {
                carol.life shouldBe if (fierce) 15 else 17
                bob.life shouldBe 20
            }
        }
    }

    // CR 608.2c, 107.3i: X may be 0
    @Test
    fun talonsForNothingStillDealTwo() = scenario {
        alice.battlefield("Mountain", tusker)
        alice.hand(talons)
        alice.casts(talons, target = "bob", x = 0)
        resolveAll()
        expect { bob.life shouldBe 18 }
    }

    // CR 701.14a, 608.2c: pumped before it fights, it survives and kills; without ferocious it does neither
    @Test
    fun haymakerPumpsBeforeTheFight() {
        for (fierce in listOf(true, false)) scenario(players = 3) {
            alice.battlefield("Forest", "Forest", whelp)
            if (fierce) alice.battlefield(tusker)
            carol.battlefield(raptor)
            alice.hand(haymaker)
            alice.casts(haymaker, targets = listOf(whelp, raptor))
            resolveAll()
            expect {
                whelp.zone shouldBe if (fierce) Zone.Battlefield else Zone.Graveyard
                raptor.zone shouldBe if (fierce) Zone.Graveyard else Zone.Battlefield
                if (fierce) whelp.power shouldBe 4
            }
        }
    }

    // CR 608.2b, 701.14b: no fight once the other creature is gone, but the creature you control still gets +2/+2
    @Test
    fun haymakerStillPumpsWithoutAFight() = scenario {
        alice.battlefield("Forest", "Forest", whelp, tusker)
        bob.battlefield("Island", raptor)
        alice.hand(haymaker)
        bob.hand(dismissal)
        alice.casts(haymaker, targets = listOf(whelp, raptor))
        alice.passes()
        bob.casts(dismissal, target = raptor)
        resolveAll()
        expect {
            raptor.zone shouldBe Zone.Hand
            whelp.power shouldBe 4
            whelp.toughness shouldBe 4
        }
    }

    // CR 608.2c: up to two instead of one, judged as they are put: a big creature among the revealed cards doesn't count
    @Test
    fun packPutsTwo() {
        for (fierce in listOf(true, false)) scenario {
            alice.battlefield(*lands("Forest", 6))
            if (fierce) alice.battlefield(tusker)
            alice.hand(pack)
            // without ferocious the only big creature is the one revealed
            val fourth = if (fierce) raptor else tusker
            alice.library(whelp, "Swamp", solace, fourth, dismissal, "Island", pilgrim, crags, "Mountain")
            alice.casts(pack)
            resolveAll()
            val d = decision<Decision.ChooseObjects>()
            assertEquals(0, d.min)
            assertEquals(if (fierce) 2 else 1, d.max)
            assertEquals(3, d.options.size)
            if (fierce) alice.chooses(whelp, raptor) else alice.chooses(tusker)
            expect {
                fourth.zone shouldBe Zone.Battlefield
                whelp.zone shouldBe if (fierce) Zone.Battlefield else Zone.Graveyard
                pilgrim.zone shouldBe Zone.Graveyard
                solace.zone shouldBe Zone.Graveyard
                alice.library.names shouldBe listOf("Mountain")
            }
        }
    }

    // CR 118.12a, 608.2c: countered without a payment being offered, though its controller could pay
    @Test
    fun refusalCountersOutright() = scenario {
        turn(active = bob)
        alice.battlefield("Island", tusker)
        alice.hand(refusal)
        bob.battlefield("Plains", "Plains")
        bob.hand(solace)
        bob.casts(solace)
        bob.passes()
        alice.casts(refusal, target = solace)
        resolveAll()
        assertNull(pending)
        expect {
            bob.life shouldBe 20
            solace.zone shouldBe Zone.Graveyard
        }
    }

    // CR 118.12a: without ferocious (the big creature is the opponent's) its controller may pay
    @Test
    fun refusalAsksForPaymentWithoutFerocious() = scenario {
        turn(active = bob)
        alice.battlefield("Island", raptor)
        alice.hand(refusal)
        bob.battlefield("Plains", "Plains", tusker)
        bob.hand(solace)
        bob.casts(solace)
        bob.passes()
        alice.casts(refusal, target = solace)
        resolveAll()
        payYes()
        resolveAll()
        expect { bob.life shouldBe 23 }
    }

    // CR 608.2c: the creature is gone before the spell resolves
    @Test
    fun refusalAsksWhenTheCreatureLeftInResponse() = scenario {
        turn(active = bob)
        alice.battlefield("Island", tusker)
        alice.hand(refusal)
        bob.battlefield("Plains", "Plains", "Island")
        bob.hand(solace, dismissal)
        bob.casts(solace)
        bob.passes()
        alice.casts(refusal, target = solace)
        alice.passes()
        bob.casts(dismissal, target = tusker)
        resolveAll()
        payYes()
        resolveAll()
        expect { bob.life shouldBe 23 }
    }

    // CR 611.2c: no creature can block this turn, one that arrives after the spell included
    @Test
    fun cragsStopEveryBlock() {
        for (fierce in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(*lands("Mountain", 3), whelp)
            if (fierce) alice.battlefield(tusker)
            bob.battlefield("Forest", raptor)
            carol.battlefield(pilgrim)
            bob.hand(ambusher)
            alice.hand(crags)
            alice.casts(crags)
            resolveAll()
            expect {
                pilgrim.zone shouldBe Zone.Graveyard
                raptor.zone shouldBe Zone.Battlefield
                whelp.zone shouldBe Zone.Battlefield
            }
            alice.passes()
            bob.casts(ambusher)
            resolveAll()
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(whelp, defender = "bob")
            advanceTo(TurnStep.DeclareBlockers)
            if (fierce) {
                assertFails { bob.blocks(ambusher to whelp) }
            } else {
                bob.blocks(ambusher to whelp)
            }
        }
    }

    // CR 608.2c
    @Test
    fun hordeGainsTenNotFifteen() {
        for (fierce in listOf(true, false)) scenario {
            alice.battlefield("Forest", "Forest")
            if (fierce) alice.battlefield(tusker)
            alice.hand(horde)
            alice.casts(horde)
            resolveAll()
            expect { alice.life shouldBe if (fierce) 30 else 25 }
        }
    }

    // CR 608.2c: asked after the creature was returned: returning your own only big creature leaves nothing to draw for
    @Test
    fun swatAsksAfterTheReturn() {
        for (own in listOf(true, false)) scenario {
            alice.battlefield("Island", "Island", tusker)
            bob.battlefield(whelp)
            alice.hand(swat)
            alice.library("Plains", "Swamp")
            alice.casts(swat, target = if (own) tusker else whelp)
            resolveAll()
            if (own) {
                assertNull(pending)
                expect {
                    tusker.zone shouldBe Zone.Hand
                    alice.library.size shouldBe 2
                }
            } else {
                may(true)
                resolveAll()
                expect {
                    whelp.zone shouldBe Zone.Hand
                    "Plains".zone shouldBe Zone.Graveyard
                    alice.library.size shouldBe 1
                }
            }
        }
    }

    // CR 601.2c, 502.3, 611.2: each stays tapped through its own controller's next untap step
    @Test
    fun gustHoldsXCreatures() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 3), tusker)
        alice.hand(gust)
        bob.battlefield(whelp)
        carol.battlefield(raptor)
        for (p in listOf(alice, bob, carol)) p.library(*lands("Swamp", 6))
        alice.casts(gust, targets = listOf(whelp, raptor), x = 2)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            whelp.tapped shouldBe true
            raptor.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect {
            whelp.tapped shouldBe false
            raptor.tapped shouldBe false
        }
    }

    // CR 509.1c, 702.12b: every creature able to must block it, and lethal damage doesn't destroy it
    @Test
    fun bellowDrawsEveryBlockerAndSurvives() = scenario {
        alice.battlefield(*lands("Forest", 3), whelp, tusker)
        bob.battlefield(raptor, pilgrim)
        alice.hand(bellow)
        alice.casts(bellow, target = whelp)
        resolveAll()
        expect { whelp hasKeyword Keyword.Indestructible }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(whelp, tusker)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(raptor to whelp) }
        bob.blocks(raptor to whelp, pilgrim to whelp)
        advanceTo(TurnStep.CombatDamage)
        divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            whelp.zone shouldBe Zone.Battlefield
            bob.life shouldBe 16
        }
    }
}
