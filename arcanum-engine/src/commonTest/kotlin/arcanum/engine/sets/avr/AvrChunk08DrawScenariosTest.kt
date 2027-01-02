package arcanum.engine.sets.avr

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.untapsForAlice
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 08, played: cards drawn for a sacrifice, for life, for creatures that die, enter or are counted, and for the greatest power. The
 * cards are invented, with the set's oracle wording.
 */
class AvrChunk08DrawScenariosTest {
    private val novice = Cards.invent("Flaskwright's Novice", "{1}{U}", "Creature — Human Wizard", "Sacrifice this creature: Draw a card.", "1/1")
    private val reagents = Cards.invent("Gather the Reagents", "{3}{U}", "Sorcery", "Draw three cards, then put a card from your hand on the bottom of your library.")
    private val morvessar = Cards.invent("Morvessar the Insatiable", "{4}{B}{B}{B}{B}", "Legendary Creature — Demon", """
        Flying, lifelink
        Pay 7 life: Draw seven cards.
    """, "7/7")
    private val soulgleaner = Cards.invent("Soulgleaner Demon", "{4}{B}{B}", "Creature — Demon", """
        Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
        Whenever another nontoken creature dies, you may draw a card.
    """, "5/5")
    private val savant = Cards.invent("Moonlit Savant", "{2}{U}{U}", "Creature — Human Wizard",
        "Whenever you cast an instant spell, you may pay {1}. If you do, draw a card.", "2/2")
    private val doomsayer = Cards.invent("Raving Doomsayer", "{3}{R}", "Creature — Human Shaman", """
        Haste
        {T}, Discard a card: Draw a card.
    """, "2/2")
    private val oratory = Cards.invent("Rallying Oratory", "{2}{U}", "Sorcery", "Draw a card for each Human you control.")
    private val scroll = Cards.invent("Scroll of Seraphs", "{1}", "Artifact",
        "{1}, Sacrifice this artifact: Draw a card. If you control an Angel, you gain 5 life.")
    private val orchard = Cards.invent("Heart of the Orchard", "{4}{G}{G}", "Creature — Elemental", """
        Trample
        Whenever another nontoken creature you control enters, you may draw a card.
    """, "6/6")
    private val exultation = Cards.invent("Exultation of Might", "{2}{G}", "Enchantment",
        "At the beginning of your upkeep, draw a card if you control the creature with the greatest power or tied for the greatest power.")

    private val bear = Cards.invent("Orchard Bear A08", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Orchard Ogre A08", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val sprout = Cards.invent("Orchard Sprout A08", "{G}", "Creature — Plant", "", "0/3")
    private val farmer = Cards.invent("Orchard Farmer A08", "{W}", "Creature — Human", "", "1/1")
    private val warden = Cards.invent("Orchard Warden A08", "{1}{W}", "Creature — Human Soldier", "", "2/1")
    private val seraph = Cards.invent("Orchard Seraph A08", "{3}{W}", "Creature — Angel", "Flying", "3/3")
    private val doom = Cards.invent("Orchard Doom A08", "{B}", "Instant", "Destroy target creature.")
    private val vigor = Cards.invent("Orchard Vigor A08", "{G}", "Instant", "Target creature gets +2/+2 until end of turn.")
    private val balm = Cards.invent("Orchard Balm A08", "{W}", "Instant", "You gain 1 life.")
    private val hymn = Cards.invent("Orchard Hymn A08", "{W}", "Sorcery", "You gain 1 life.")
    private val leveling = Cards.invent("Orchard Leveling A08", "{2}{W}", "Sorcery", "Destroy all creatures.")
    private val muster = Cards.invent("Orchard Muster A08", "{W}", "Instant", "Create a 1/1 white Human creature token.")

    private fun Scenario.libraries(cards: Int = 6) = players.forEach { it.library(*Array(cards) { "Island" }) }

    /** Passes until a decision is open or the Stack is empty, answering each "you may draw" with yes, and counts them. */
    private fun Scenario.draws(): Int {
        var asked = 0
        resolveAll()
        while (pending is Decision.May) {
            assertEquals(alice.id, pending!!.player)
            asked++
            answer(Answer.YesNo(true))
            resolveAll()
        }
        assertNull(pending)
        return asked
    }

    // CR 302.6: no {T} in the cost, so at once; in response to removal it draws and the removal has no target (CR 608.2b)
    @Test
    fun theNoviceIsSacrificedInResponse() = scenario {
        libraries()
        alice.battlefield(novice, sick = true)
        bob.hand(doom)
        bob.castsWithoutCosts(doom, target = novice)
        alice.activates(novice)
        expect { alice.graveyard has novice }
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            bob.graveyard has doom
        }
    }

    // CR 608.2c: any card of the hand, one just drawn too, goes under the library
    @Test
    fun theReagentsPutOneCardUnderTheLibrary() = scenario {
        alice.library(bear, ogre, sprout, "Island", "Island")
        alice.hand(reagents, farmer)
        alice.castsWithoutCosts(reagents)
        resolveAll()
        val offered = decision<Decision.ChooseObjects>().options
        assertEquals(4, offered.size)
        assertEquals(setOf<String?>(bear, ogre, sprout, farmer), offered.map { nameOf(state.objOrThrow(it)) }.toSet())
        alice.chooses(ogre)
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(bear, sprout, farmer)
            alice.library.names shouldBe listOf<String?>("Island", "Island", ogre)
        }
    }

    private fun Scenario.canPayForMorvessar(): Boolean = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(morvessar) }

    // CR 119.4: as often as the life total allows, not with less than 7
    @Test
    fun sevenLifeForSevenCards() = scenario {
        libraries(20)
        alice.battlefield(morvessar)
        alice.activates(morvessar)
        alice.activates(morvessar)
        expect { alice.life shouldBe 6 }
        assertFalse(canPayForMorvessar())
        resolveAll()
        expect { alice.hand.size shouldBe 14 }
    }

    // CR 119.4, 704.5a: the last 7 life may be paid, and the game is lost before any card is drawn
    @Test
    fun payingTheLastLifeLoses() = scenario(players = 3) {
        libraries(20)
        alice.battlefield(morvessar)
        alice.life = 7
        assertTrue(canPayForMorvessar())
        alice.activates(morvessar)
        assertTrue(state.player(alice.id).lost)
        assertFalse(state.player(bob.id).lost)
    }

    // CR 603.10a, 111.1: dying together with others it sees every nontoken one of every player, not itself, not the token
    @Test
    fun theSoulgleanerSeesThoseThatDieWithIt() = scenario(players = 3) {
        libraries()
        alice.battlefield(soulgleaner, bear)
        bob.battlefield(ogre)
        carol.battlefield(farmer)
        alice.hand(muster, leveling)
        alice.castsWithoutCosts(muster)
        resolveAll()
        expect { alice.battlefield has "Human Token" }
        alice.castsWithoutCosts(leveling)
        assertEquals(3, draws())
        expect {
            alice.battlefield.isEmpty()
            alice.hand.size shouldBe 3
        }
    }

    // CR 608.2d
    @Test
    fun theSoulgleanerMayDecline() = scenario {
        libraries()
        alice.battlefield(soulgleaner)
        bob.battlefield(ogre)
        bob.hand(doom)
        bob.castsWithoutCosts(doom, target = ogre)
        resolveAll()
        decision<Decision.May>()
        answer(Answer.YesNo(false))
        resolveAll()
        expect { alice.hand.isEmpty() }
    }

    // CR 603.2, 118.12: your instants only, and the card is drawn before the spell resolves
    @Test
    fun theSavantPaysForAnInstant() = scenario {
        libraries()
        alice.battlefield(savant, "Island", "Island")
        alice.hand(balm, hymn)
        bob.hand(balm)
        alice.castsWithoutCosts(hymn)
        resolveAll()
        bob.castsWithoutCosts(balm)
        resolveAll()
        assertNull(pending)
        expect { alice.hand.size shouldBe 1 }
        alice.castsWithoutCosts(balm)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect {
            alice.hand.size shouldBe 1
            alice.life shouldBe 21
        }
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 118.12: without the payment nothing is drawn
    @Test
    fun theSavantDeclines() = scenario {
        libraries()
        alice.battlefield(savant, "Island")
        alice.hand(balm)
        alice.castsWithoutCosts(balm)
        playOut(may = false)
        expect {
            alice.hand.isEmpty()
            alice.life shouldBe 21
        }
    }

    // CR 702.10c: with haste its {T} ability may be activated the turn it came, but not after attacking
    @Test
    fun theDoomsayerLootsAtOnceButNotOnceTapped() = scenario {
        libraries()
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(doomsayer, bear, ogre)
        alice.casts(doomsayer)
        resolveAll()
        fun canLoot() = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(doomsayer) }
        assertTrue(canLoot())
        alice.activates(doomsayer, choosing = listOf(ogre))
        expect { alice.graveyard has ogre }
        assertFalse(canLoot())
        resolveAll()
        expect {
            alice.hand has bear
            alice.hand has "Island"
            doomsayer.tapped shouldBe true
        }
    }

    // CR 608.2h: counted as the spell resolves, tokens too, an opponent's Humans not
    @Test
    fun theOratoryCountsHumansAsItResolves() = scenario(players = 3) {
        libraries()
        alice.battlefield(farmer, warden, novice, bear)
        bob.battlefield(savant)
        alice.hand(oratory, muster)
        carol.hand(doom)
        alice.castsWithoutCosts(oratory)
        alice.castsWithoutCosts(muster)
        carol.castsWithoutCosts(doom, target = warden)
        resolveAll()
        expect { alice.hand.size shouldBe 3 }
    }

    // CR 608.2c: with an Angel of your own only
    @Test
    fun theScrollGivesLifeWithYourAngel() = scenario(players = 3) {
        libraries()
        alice.battlefield(scroll, seraph, "Plains")
        alice.activates(scroll)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            alice.life shouldBe 25
            alice.graveyard has scroll
        }
    }

    // CR 608.2c, 109.5: an opponent's Angel doesn't count, the card is drawn all the same
    @Test
    fun theScrollIgnoresAnOpponentsAngel() = scenario(players = 3) {
        libraries()
        alice.battlefield(scroll, "Plains")
        carol.battlefield(seraph)
        alice.activates(scroll)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            alice.life shouldBe 20
        }
    }

    // CR 603.6a, 111.1: not for itself, a token or another player's creature
    @Test
    fun theOrchardDrawsForYourOtherNontokenCreatures() = scenario(players = 3) {
        libraries()
        alice.hand(orchard, bear, muster)
        bob.hand(ogre)
        alice.castsWithoutCosts(orchard)
        assertEquals(0, draws())
        alice.castsWithoutCosts(muster)
        assertEquals(0, draws())
        bob.castsWithoutCosts(ogre)
        assertEquals(0, draws())
        alice.castsWithoutCosts(bear)
        assertEquals(1, draws())
        expect { alice.hand.size shouldBe 1 }
    }

    /** Alice's upkeep with the Exultation's ability on the Stack, [hers], [bobs] and [carols] on the battlefield; Bob has an Orchard Vigor in hand. */
    private fun exultationUpkeep(hers: List<String>, bobs: List<String>, carols: List<String>, block: Scenario.() -> Unit) = scenario(players = 3) {
        libraries()
        alice.battlefield(exultation, *hers.toTypedArray())
        bob.battlefield(*bobs.toTypedArray())
        carol.battlefield(*carols.toTypedArray())
        bob.hand(vigor)
        untapsForAlice(players = 3)
        assertEquals(1, state.stack.size)
        block()
        resolveAll()
    }

    // CR 608.2h: tied with one opponent and above the other
    @Test
    fun aTieForTheGreatestPowerDraws() = exultationUpkeep(listOf(ogre, sprout), listOf(seraph), listOf(bear)) {
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
    }

    // One opponent with a greater power is enough; judged as it resolves (CR 603.4: no intervening "if")
    @Test
    fun aGreaterPowerInResponseDrawsNothing() = exultationUpkeep(listOf(ogre), listOf(bear), listOf(farmer)) {
        bob.castsWithoutCosts(vigor, target = bear)
        resolveAll()
        expect { alice.hand.isEmpty() }
    }

    // With no creature of your own there is nothing to draw for, even when no one has any
    @Test
    fun withoutCreaturesNothingIsDrawn() = exultationUpkeep(emptyList(), emptyList(), emptyList()) {
        resolveAll()
        expect { alice.hand.isEmpty() }
    }

    // A power of 0 is the greatest when no creature has more
    @Test
    fun aLonePowerOfZeroIsTheGreatest() = exultationUpkeep(listOf(sprout), emptyList(), emptyList()) {
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
    }
}
