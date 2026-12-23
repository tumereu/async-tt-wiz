package arcanum.engine.sets.m19

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Core Set 2019 chunk 12 in play: "another creature dies" seeing every player's creatures beside a dies trigger of its own (3 players),
 * no maximum hand size at cleanup, charge counters put and removed for an extra turn, gold counters from entering Dragons spent to draw,
 * an optional payment and its reflexive damage (paid and declined), sacrificing lands to find as many, and an attack trigger that
 * targets only the defending player's creatures (3 players). The cards are invented, with the real cards' exact oracle text.
 */
class M19Chunk12LifeCountersPermissionsAndMoreScenariosTest {
    private val sniper = Cards.invent("Venomshaft Sniper", "{2}{B}{G}", "Creature — Elf Archer", """
        Reach (This creature can block creatures with flying.)
        Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
        Whenever another creature dies, each opponent loses 1 life.
    """, "2/3")
    private val husk = Cards.invent("Frayed Wrapping Husk", "{1}{B}", "Creature — Zombie Jackal",
        "When this creature dies, each opponent loses 2 life.", "1/2")
    private val spire = Cards.invent("Hoardkeep Spire", null, "Land", """
        You have no maximum hand size.
        {T}: Add {C}.
    """)
    private val rod = Cards.invent("Chancellor's Rod", "{3}", "Artifact", """
        {4}, {T}: Put a charge counter on this artifact.
        {T}, Remove three charge counters from this artifact: Take an extra turn after this one.
    """)
    private val trove = Cards.invent("Wyrm's Trove", "{3}", "Artifact", """
        Whenever a Dragon you control enters, put a gold counter on this artifact.
        {T}, Remove a gold counter from this artifact: Draw a card.
        {T}: Add one mana of any color.
    """)
    private val wyrm = Cards.invent("Emberlash Wyrm", "{3}{R}{R}", "Creature — Dragon", """
        Flying
        When this creature enters, you may pay {2}{R}. When you do, it deals 3 damage to any target.
    """, "3/3")
    private val rite = Cards.invent("Terrashift Rite", "{2}{G}{G}", "Sorcery",
        "Sacrifice any number of lands. Search your library for up to that many land cards, put them onto the battlefield tapped, then shuffle.")
    private val elk = Cards.invent("Starhorn Elk", "{3}{W}", "Creature — Elk",
        "Whenever this creature attacks, tap target creature defending player controls.", "3/3")

    private val jolt = Cards.invent("Searing Jolt M19c12", "{R}", "Instant", "Searing Jolt M19c12 deals 3 damage to any target.")
    private val whelp = Cards.invent("Cinder Whelp M19c12", "{R}", "Creature — Dragon", "", "1/1")
    private val ox = Cards.invent("Plodding Ox M19c12", "{1}{W}", "Creature — Ox", "", "2/2")
    private val bull = Cards.invent("Stout Bull M19c12", "{2}{G}", "Creature — Ox", "", "3/3")

    private val charge = CounterKind.Named("charge")
    private val gold = CounterKind.Named("gold")

    /** The Husk's death triggers both its own ability and the Sniper's; an opponent's creature dying triggers the Sniper too. */
    // CR 700.4, 603.10a (leaves-the-battlefield abilities look back), 603.3b, 119.3 (each opponent, 3 players)
    @Test
    fun sniperSeesEveryCreatureDieBesideTheHusksOwnTrigger() = scenario(players = 3) {
        alice.battlefield(sniper, husk)
        bob.battlefield(ox)
        alice.hand(jolt, jolt)
        alice.castsWithoutCosts(jolt, target = husk)
        resolveAll()
        expect {
            alice.graveyard has husk
            bob.life shouldBe 17
            carol.life shouldBe 17
            alice.life shouldBe 20
        }
        alice.castsWithoutCosts(jolt, target = ox)
        resolveAll()
        expect {
            bob.graveyard has ox
            bob.life shouldBe 16
            carol.life shouldBe 16
            alice.life shouldBe 20
        }
    }

    /** Nine cards in hand stay nine through Alice's cleanup step: nothing asks her to discard. */
    // CR 402.2, 514.1
    @Test
    fun spireKeepsAHandOverSevenThroughCleanup() = scenario {
        alice.battlefield(spire)
        alice.hand("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.library("Swamp", "Swamp")
        bob.library("Swamp", "Swamp")
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            alice.hand.size shouldBe 9
            alice.graveyard.size shouldBe 0
        }
    }

    // CR 122.1, 602.2 ({4} and {T} paid, then a charge counter)
    @Test
    fun rodGainsAChargeCounter() = scenario {
        alice.battlefield(rod, counters = listOf(charge to 2))
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.activates(rod, ability = 0)
        resolveAll()
        expect {
            rod.counters(charge) shouldBe 3
            rod.tapped shouldBe true
        }
    }

    /** Three charge counters removed, Alice takes the next turn; with two, the cost can't be paid. */
    // CR 602.2b, 118.3 (a cost that can't be paid), 500.7
    @Test
    fun rodSpendsThreeCountersForAnExtraTurn() = scenario {
        alice.battlefield(rod, counters = listOf(charge to 3))
        alice.library("Swamp", "Swamp")
        bob.library("Swamp", "Swamp")
        alice.activates(rod, ability = 1)
        resolveAll()
        expect { rod.counters(charge) shouldBe 0 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(alice.id, state.turn.active)
    }

    // CR 118.3, 602.2b: two charge counters can't pay for three
    @Test
    fun rodNeedsThreeChargeCounters() = scenario {
        alice.battlefield(rod, counters = listOf(charge to 2))
        assertFailsWith<IllegalArgumentException> { alice.activates(rod, ability = 1) }
    }

    /** Alice's Dragon entering puts a gold counter on the Trove; the counter is then removed to draw. */
    // CR 603.2, 122.1, 602.2b
    @Test
    fun troveCountsAlicesDragonsAndSpendsGoldToDraw() = scenario {
        alice.battlefield(trove)
        alice.hand(whelp)
        alice.library("Swamp", "Swamp")
        alice.castsWithoutCosts(whelp)
        resolveAll()
        expect { trove.counters(gold) shouldBe 1 }
        alice.activates(trove, ability = 0)
        resolveAll()
        expect {
            trove.counters(gold) shouldBe 0
            alice.hand.size shouldBe 1
            alice.library.size shouldBe 1
        }
    }

    /** Paid, the reflexive trigger asks its target afterwards and the Wyrm deals 3 damage to it. */
    // CR 118.12, 603.12 (the target is chosen when the reflexive trigger is put on the stack)
    @Test
    fun wyrmPaidDealsThreeDamage() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(wyrm)
        alice.castsWithoutCosts(wyrm)
        resolveAll()
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        targets("bob")
        resolveAll()
        expect {
            bob.life shouldBe 17
            "Mountain".tapped shouldBe true
        }
    }

    /** Declined, nothing is paid and no reflexive trigger happens. */
    // CR 118.12, 603.12
    @Test
    fun wyrmDeclinedDealsNoDamage() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(wyrm)
        alice.castsWithoutCosts(wyrm)
        resolveAll()
        decision<Decision.May>()
        answer(Answer.YesNo(false))
        resolveAll()
        assertNull(pending)
        expect {
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
        assertTrue(state.stack.isEmpty())
    }

    /** Two lands sacrificed find two land cards, which enter tapped. */
    // CR 701.21a, 701.23a, 701.23d (up to that many), 701.24a
    @Test
    fun riteSacrificesTwoLandsAndFindsTwo() = scenario {
        alice.battlefield("Swamp", "Plains", "Forest")
        alice.library("Island", "Mountain", "Forest")
        alice.hand(rite)
        alice.castsWithoutCosts(rite)
        resolveAll()
        alice.chooses("Swamp", "Plains")
        resolveAll()
        val search = decision<Decision.ChooseObjects>()
        assertEquals(2, search.max)
        alice.chooses("Island", "Mountain")
        resolveAll()
        expect {
            alice.graveyard has "Swamp"
            alice.graveyard has "Plains"
            "Island".tapped shouldBe true
            "Mountain".tapped shouldBe true
            alice.library.size shouldBe 1
            alice.battlefield.size shouldBe 3
        }
    }

    /** Attacking Bob, only Bob's creatures are legal targets, not Carol's; the tapped one can't block. */
    // CR 508.5, 701.26a, 509.1a (a tapped creature can't block); 3 players
    @Test
    fun elkTapsOnlyTheDefendingPlayersCreature() = scenario(players = 3) {
        alice.battlefield(elk)
        bob.battlefield(ox, bull)
        carol.battlefield(whelp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(elk, defender = "bob")
        resolveAll()
        val options = decision<Decision.Targets>().options
        assertEquals(setOf(target(ox), target(bull)), options.toSet())
        targets(bull)
        resolveAll()
        expect {
            bull.tapped shouldBe true
            ox.tapped shouldBe false
            whelp.tapped shouldBe false
        }
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(bull to elk) }
    }
}
