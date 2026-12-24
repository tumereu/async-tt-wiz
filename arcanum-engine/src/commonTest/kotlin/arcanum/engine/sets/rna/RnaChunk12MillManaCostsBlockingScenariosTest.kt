package arcanum.engine.sets.rna

import arcanum.api.Color
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** RNA chunk 12, played: a Locket's two tap abilities (its own mana can't pay its draw cost), four summoning-sick Advisors tapped for a
 * cost and a tapped one refused, a mill ability an Equipment grants (not while the creature is summoning sick), a defender tapping a
 * summoning-sick creature for mana (not an opponent's), two creatures sacrificed as an additional cost, 5 life or a sacrifice (life only
 * while there is enough), and affinity counting only your own Gates. Revival // Revenge, Gyre Engineer, Azorius Knight-Arbiter, Enraged
 * Ceratok and Rubblebelt Runner are mechanically the same as tested cards (RVR's Reckoning split card, RTR's and FDN's blocking
 * restrictions, HOB's "can't be blocked by tokens": every blocker is a creature); their parser tests are in RnaChunk12MillManaCostsBlockingTest. */
class RnaChunk12MillManaCostsBlockingScenariosTest {
    private val locket = Cards.invent("Rna12 Lawkeeper's Charmstone", "{3}", "Artifact", """
        {T}: Add {W} or {U}.
        {W/U}{W/U}{W/U}{W/U}, {T}, Sacrifice this artifact: Draw two cards.
    """)
    private val pleaders = Cards.invent("Rna12 Dogged Pleaders", "{1}{U}", "Creature — Human Advisor", """
        {1}, {T}: Target player mills a card. (They put the top card of their library into their graveyard.)
        Tap four untapped Advisors you control: Target player mills twelve cards.
        A deck can have any number of cards named Rna12 Dogged Pleaders.
    """, "1/3")
    private val buckler = Cards.invent("Rna12 Wailing Buckler", "{1}", "Artifact — Equipment", """
        Equipped creature gets +0/+3 and has "{2}, {T}: Target player mills three cards."
        Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val dryad = Cards.invent("Rna12 Grovewarden Dryad", "{G}", "Creature — Dryad", """
        Defender
        {T}, Tap an untapped creature you control: Add one mana of any color.
    """, "0/3")
    private val ledger = Cards.invent("Rna12 Ledger of Blood", "{1}{B}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice two creatures.
        Draw three cards.
    """)
    private val tithe = Cards.invent("Rna12 Last Tithe", "{W}{B}", "Instant", """
        As an additional cost to cast this spell, pay 5 life or sacrifice a creature or enchantment.
        Destroy target creature.
    """)
    private val juggernaut = Cards.invent("Rna12 Archway Juggernaut", "{8}", "Artifact Creature — Construct", """
        Affinity for Gates (This spell costs {1} less to cast for each Gate you control.)
        This creature can't be blocked by creatures with power 2 or less.
        Whenever a Gate you control enters, you may put this card from your graveyard on top of your library.
    """, "8/8")
    private val archway = Cards.invent("Rna12 Plaza Archway", null, "Land — Gate", "{T}: Add {W}.")

    private fun Scenario.tappedOf(player: ScenarioPlayer): Int =
        state.battlefield.count { state.obj(it)?.tapped == true && state.obj(it)?.controller == player.id }

    // ---- Add mana

    /** Both abilities need {T}: tapped for mana, it can't also be tapped for the draw (CR 602.2b, 118.3); four lands pay the hybrid cost. */
    // CR 107.4e, 605.3a
    @Test
    fun locketTappedForManaCantDrawUntilItIsUntapped() = scenario {
        alice.battlefield(locket, "Plains", "Island", "Plains", "Island")
        alice.library("Forest", "Forest")
        alice.activates(locket, color = Color.White)
        assertFails { alice.activates(locket, ability = 1) }
    }

    // CR 601.2g-h, 602.2b: its own mana can't help pay a cost that also taps it
    @Test
    fun locketCantPayItsDrawCostWithItsOwnMana() = scenario {
        alice.battlefield(locket, "Plains", "Island", "Plains")
        alice.library("Forest", "Forest")
        alice.activates(locket, ability = 1)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 107.4e (hybrid paid with either colour), 602.2b
    @Test
    fun locketDrawsTwoAndIsSacrificed() = scenario {
        alice.battlefield(locket, "Plains", "Island", "Plains", "Island")
        alice.library("Forest", "Forest")
        alice.activates(locket, ability = 1)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            alice.graveyard has locket
        }
    }

    /** Tapping other creatures isn't their {T} ability: summoning-sick Advisors, this one too, pay the cost (CR 302.6). */
    // CR 118.3, 701.17a
    @Test
    fun pleadersTapFourSummoningSickAdvisors() = scenario {
        alice.battlefield(pleaders, pleaders, pleaders, pleaders, sick = true)
        bob.library(*Array(13) { "Island" })
        alice.activates(pleaders, ability = 1, target = "bob",
            choosing = listOf(pleaders, "$pleaders#1", "$pleaders#2", "$pleaders#3"))
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 12
            bob.library.size shouldBe 1
        }
        assertEquals(4, tappedOf(alice))
    }

    // CR 118.3: a tapped Advisor can't be tapped for the cost
    @Test
    fun pleadersCantTapATappedAdvisor() = scenario {
        alice.battlefield(pleaders, pleaders, pleaders)
        alice.battlefield(pleaders, tapped = true)
        bob.library(*Array(13) { "Island" })
        assertFails { alice.activates(pleaders, ability = 1, target = "bob") }
    }

    // CR 301.5c, 613.4c: the equipped creature has the ability and +0/+3
    @Test
    fun equippedCreatureMillsThree() = scenario {
        alice.battlefield(buckler, Plain.bear, "Plains", "Plains")
        attach(buckler, Plain.bear)
        bob.library("Island", "Island", "Island", "Island")
        alice.activates(Plain.bear, target = "bob")
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 3
            Plain.bear.toughness shouldBe 5
            Plain.bear.tapped shouldBe true
        }
    }

    // CR 302.6: a granted {T} ability of a summoning-sick creature can't be activated
    @Test
    fun summoningSickEquippedCreatureCantMill() = scenario {
        alice.battlefield(buckler, "Plains", "Plains")
        alice.battlefield(Plain.bear, sick = true)
        attach(buckler, Plain.bear)
        bob.library("Island", "Island", "Island", "Island")
        assertFails { alice.activates(Plain.bear, target = "bob") }
    }

    /** A defender's tap ability works (CR 702.3b); the other creature may be summoning sick (CR 302.6: not its own {T}). */
    // CR 118.3, 605.1a
    @Test
    fun dryadTapsASummoningSickCreatureForMana() = scenario {
        alice.battlefield(dryad)
        alice.battlefield(Plain.bear, sick = true)
        alice.hand(Plain.shock)
        alice.activates(dryad, choosing = listOf(Plain.bear), color = Color.Red)
        alice.casts(Plain.shock, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 18
            Plain.bear.tapped shouldBe true
            dryad.tapped shouldBe true
        }
    }

    // CR 118.3: only a creature you control; the Dryad's own {T} taps it already
    @Test
    fun dryadCantTapAnOpponentsCreature() = scenario(players = 3) {
        alice.battlefield(dryad)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.elf)
        assertFails { alice.activates(dryad, color = Color.Red) }
    }

    // ---- Additional costs

    // CR 601.2b, 601.2h: two creatures sacrificed as it is cast
    @Test
    fun ledgerSacrificesTwoAndDrawsThree() = scenario {
        alice.battlefield("Swamp", "Swamp", Plain.bear, Plain.elf, Plain.ogre)
        alice.hand(ledger)
        alice.library("Forest", "Forest", "Forest")
        alice.casts(ledger, choosing = listOf(Plain.bear, Plain.elf))
        payIfAsked()
        resolveAll()
        expect {
            alice.hand.size shouldBe 3
            alice.graveyard has Plain.bear
            alice.graveyard has Plain.elf
            alice.battlefield has Plain.ogre
        }
    }

    // CR 601.2h, 118.3: one creature can't pay for two
    @Test
    fun ledgerCantBeCastWithOneCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", Plain.bear)
        alice.hand(ledger)
        alice.library("Forest", "Forest", "Forest")
        assertFails { alice.casts(ledger, choosing = listOf(Plain.bear)) }
    }

    // CR 601.2b, 601.2f: the life option chosen, the creature kept
    @Test
    fun titheIsPaidWithFiveLife() = scenario {
        alice.battlefield("Plains", "Swamp", Plain.elf)
        alice.hand(tithe)
        bob.battlefield(Plain.ogre)
        alice.casts(tithe, target = Plain.ogre)
        option("Pay life")
        payIfAsked()
        resolveAll()
        expect {
            alice.life shouldBe 15
            alice.battlefield has Plain.elf
            bob.graveyard has Plain.ogre
        }
    }

    // CR 119.4: with 4 life, 5 life can't be paid: only the sacrifice is left
    @Test
    fun titheAtFourLifeSacrificesInstead() = scenario {
        alice.battlefield("Plains", "Swamp", Plain.charm)
        alice.hand(tithe)
        alice.life = 4
        bob.battlefield(Plain.ogre)
        alice.casts(tithe, target = Plain.ogre)
        (pending as? Decision.ChooseOption)?.let { d ->
            assertTrue(d.options.none { it.startsWith("Pay life") }, d.options.toString())
            option("Sacrifice")
        }
        if (pending is Decision.ChooseObjects) alice.chooses(Plain.charm)
        payIfAsked()
        resolveAll()
        expect {
            alice.life shouldBe 4
            alice.graveyard has Plain.charm
            bob.graveyard has Plain.ogre
        }
    }

    // ---- Affinity

    // CR 702.41a: only Gates you control; an opponent's don't lower the cost
    @Test
    fun affinityCountsOnlyYourGates() = scenario(players = 3) {
        alice.battlefield(archway, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(archway, archway)
        carol.battlefield(archway)
        alice.hand(juggernaut)
        alice.casts(juggernaut)
        payIfAsked()
        expect { stack.names shouldBe listOf(juggernaut) }
        assertEquals(7, tappedOf(alice))
    }
}
