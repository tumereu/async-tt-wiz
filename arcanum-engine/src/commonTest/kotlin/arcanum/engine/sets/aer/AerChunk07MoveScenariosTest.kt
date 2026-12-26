package arcanum.engine.sets.aer

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AER chunk 07 in play: the invented names carry the oracle text of Baral's Expertise, Consulate Crackdown, Felidar Guardian, Restoration
 * Specialist and Salvage Scuttler. The chunk's other cards play as wordings already played and are parser tests only.
 */
class AerChunk07MoveScenariosTest {
    private val orsa = Cards.invent("Magistrate Orsa's Expertise", "{3}{U}{U}", "Sorcery", """
        Return up to three target artifacts and/or creatures to their owners' hands.
        You may cast a spell with mana value 4 or less from your hand without paying its mana cost.
    """)
    private val seizure = Cards.invent("Prefecture Seizure", "{3}{W}{W}", "Enchantment",
        "When this enchantment enters, exile all artifacts your opponents control until this enchantment leaves the battlefield.")
    private val ocelot = Cards.invent("Cloudstep Ocelot", "{3}{W}", "Creature — Cat Beast",
        "When this creature enters, you may exile another target permanent you control, then return that card to the battlefield under its owner's control.", "1/4")
    private val artisan = Cards.invent("Reclamation Artisan", "{1}{W}", "Creature — Dwarf Artificer",
        "{W}, Sacrifice this creature: Return up to one target artifact card and up to one target enchantment card from your graveyard to your hand.", "2/1")
    private val scuttler = Cards.invent("Tinplate Scuttler", "{4}{U}", "Creature — Crab",
        "Whenever this creature attacks, return an artifact you control to its owner's hand.", "4/4")

    private val pup = Cards.invent("Aer07 Cinder Pup", "{1}{R}", "Creature — Dog", "", "2/2")
    private val ox = Cards.invent("Aer07 Harbor Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val giant = Cards.invent("Aer07 Mire Giant", "{4}{B}", "Creature — Giant", "", "5/5")
    private val strider = Cards.invent("Aer07 Scrap Strider", "{4}", "Artifact Creature — Construct", "", "3/3")
    private val lantern = Cards.invent("Aer07 Tin Lantern", "{1}", "Artifact")
    private val cog = Cards.invent("Aer07 Copper Cog", "{1}", "Artifact")
    private val banner = Cards.invent("Aer07 Faded Banner", "{1}{W}", "Enchantment")
    private val shrine = Cards.invent("Aer07 Gilded Shrine", "{2}", "Artifact Enchantment")
    private val muster = Cards.invent("Aer07 Cogwork Muster", "{W}", "Sorcery", "Create a 1/1 colorless Servo artifact creature token.")
    private val sunder = Cards.invent("Aer07 Clean Sunder", "{W}", "Instant", "Destroy target enchantment.")
    private val heist = Cards.invent("Aer07 Lasting Heist", "{U}", "Instant", "Gain control of target artifact.")
    private val servo = "Servo Token"

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun Scenario.quiet() { assertNull(pending); assertTrue(state.stack.isEmpty()) }

    /** The cards the open choice offers, by name: one returned to the hand by the same resolution is a new object there (CR 400.7), which the
     * scenario's state doesn't show yet, so each is named by its card. */
    private fun Scenario.offered(): Map<String?, ObjectId> = decision<Decision.ChooseObjects>().options.associateBy { id ->
        val card = (id as ObjectId.Card).card
        nameOf(state.objects.values.first { it.card == card })
    }

    // ---- Magistrate Orsa's Expertise (Baral's Expertise)

    /**
     * Alice returns her own Lantern, Bob's Ox and Carol's Strider, each to its owner's hand, and may then cast the Lantern, in her hand by now,
     * for nothing. The Giant's mana value is 5, the Forest is no spell, and the Ox and the Strider aren't in her hand.
     */
    // CR 400.3, 608.2c (in the order written), 608.2g, 601.3e, 305.9
    @Test
    fun orsaCastsAnArtifactItReturnedForFree() = scenario(players = 3) {
        alice.battlefield(lantern, *Array(5) { "Island" })
        alice.hand(orsa, pup, giant, "Forest")
        bob.battlefield(ox)
        carol.battlefield(strider)
        alice.casts(orsa, targets = listOf(lantern, ox, strider))
        resolveAll()
        val choices = offered()
        assertEquals(setOf<String?>(lantern, pup), choices.keys)
        answer(Answer.Objects(listOf(choices.getValue(lantern))))
        assertNull(pending)
        expect {
            stack.names shouldBe listOf(lantern)
            alice.graveyard has orsa
            bob.hand.names shouldBe listOf(ox)
            carol.hand.names shouldBe listOf(strider)
        }
        resolveAll()
        quiet()
        expect {
            alice.battlefield has lantern
            alice.hand has pup
            alice.hand has giant
        }
    }

    /** Without targets the spell still resolves, and Alice casts the Pup; Bob's Ox stays. */
    // CR 115.6 (a spell that may have targets has none when none are chosen, so 608.2b doesn't stop it)
    @Test
    fun orsaWithoutTargetsStillCastsASpell() = scenario {
        alice.battlefield(*Array(5) { "Island" })
        alice.hand(orsa, pup)
        bob.battlefield(ox)
        alice.casts(orsa)
        targets()
        paySuggested()
        resolveAll()
        assertEquals(setOf<String?>(pup), offered().keys)
        alice.chooses(pup)
        resolveAll()
        quiet()
        expect {
            alice.battlefield has pup
            alice.graveyard has orsa
            bob.battlefield has ox
        }
    }

    /** A Servo token returned to Alice's hand is still there while the Expertise resolves, but it can't be cast: it can't change zones again. */
    // CR 111.8, 111.7, 704.4
    @Test
    fun orsaDoesntOfferATokenItReturned() = scenario {
        alice.battlefield("Plains", *Array(5) { "Island" })
        alice.hand(muster, orsa, pup)
        alice.casts(muster)
        resolveAll()
        alice.casts(orsa, targets = listOf(servo))
        resolveAll()
        assertEquals(setOf<String?>(pup), offered().keys)
        alice.chooses()
        quiet()
        expect {
            alice.battlefield lacks servo
            alice.hand.names shouldBe listOf(pup)
        }
    }

    // ---- Prefecture Seizure (Consulate Crackdown)

    /** Both opponents' artifacts go, the artifact creature too; Alice's Cog and Bob's Ox stay. They come back as the Seizure is destroyed. */
    // CR 610.3, 610.3c, 102.3
    @Test
    fun seizureHoldsEachOpponentsArtifactsUntilItLeaves() = scenario(players = 3) {
        alice.battlefield(cog, *Array(6) { "Plains" })
        alice.hand(seizure, sunder)
        bob.battlefield(lantern, ox)
        carol.battlefield(strider)
        alice.casts(seizure)
        resolveAll()
        quiet()
        expect {
            bob.exile.names shouldBe listOf(lantern)
            carol.exile.names shouldBe listOf(strider)
            alice.battlefield has cog
            bob.battlefield has ox
        }
        alice.casts(sunder, target = seizure)
        resolveAll()
        quiet()
        expect {
            alice.graveyard has seizure
            lantern.controller shouldBe bob.id
            strider.controller shouldBe carol.id
        }
    }

    /** Alice's own Cog, taken by Bob, is an artifact an opponent controls; it returns under her control, its owner's. */
    // CR 610.3c, 108.3, 400.7 (Bob's control effect doesn't follow the new object)
    @Test
    fun seizureReturnsAStolenArtifactToItsOwner() = scenario {
        alice.battlefield(cog, *Array(6) { "Plains" })
        alice.hand(seizure, sunder)
        bob.battlefield("Island")
        bob.hand(heist)
        alice.passes()
        bob.casts(heist, target = cog)
        resolveAll()
        expect { cog.controller shouldBe bob.id }
        alice.casts(seizure)
        resolveAll()
        expect { alice.exile.names shouldBe listOf(cog) }
        alice.casts(sunder, target = seizure)
        resolveAll()
        expect {
            cog.zone shouldBe Zone.Battlefield
            cog.controller shouldBe alice.id
        }
    }

    /** Bob destroys the Seizure with its ability on the Stack: nothing is exiled. */
    // CR 610.3b
    @Test
    fun seizureGoneBeforeItsAbilityResolvesExilesNothing() = scenario {
        alice.battlefield(*Array(5) { "Plains" })
        alice.hand(seizure)
        bob.battlefield(lantern, "Plains")
        bob.hand(sunder)
        alice.casts(seizure)
        allPass()
        expect { stack.names shouldBe listOf("ability of $seizure") }
        alice.passes()
        bob.casts(sunder, target = seizure)
        resolveAll()
        quiet()
        expect {
            alice.graveyard has seizure
            bob.battlefield has lantern
        }
    }

    // ---- Cloudstep Ocelot (Felidar Guardian)

    /**
     * The Ocelot exiles the Seizure, so Bob's Lantern comes back at once; the Seizure returns as a new object whose ability exiles the Lantern
     * again, until that Seizure leaves.
     */
    // CR 610.3, 400.7, 603.6a
    @Test
    fun ocelotReplaysTheSeizure() = scenario {
        alice.battlefield(*Array(10) { "Plains" })
        alice.hand(seizure, ocelot, sunder)
        bob.battlefield(lantern)
        alice.casts(seizure)
        resolveAll()
        expect { lantern.zone shouldBe Zone.Exile }
        alice.casts(ocelot)
        resolveAll()
        targets(seizure)
        resolveAll()
        may(true)
        expect {
            alice.battlefield has seizure
            lantern.zone shouldBe Zone.Battlefield
            stack.names shouldBe listOf("ability of $seizure")
        }
        resolveAll()
        quiet()
        expect { lantern.zone shouldBe Zone.Exile }
        alice.casts(sunder, target = seizure)
        resolveAll()
        expect {
            lantern.zone shouldBe Zone.Battlefield
            lantern.controller shouldBe bob.id
        }
    }

    /** Bob's Strider, taken by Alice, returns under Bob's control, untapped and without its counter. */
    // CR 110.2a, 400.7, 110.5b
    @Test
    fun ocelotReturnsAStolenPermanentToItsOwner() = scenario {
        alice.battlefield("Island", *Array(4) { "Plains" })
        alice.hand(heist, ocelot)
        bob.battlefield(strider, tapped = true, counters = listOf(p1p1 to 1))
        alice.casts(heist, target = strider)
        resolveAll()
        expect { strider.controller shouldBe alice.id }
        alice.casts(ocelot)
        resolveAll()
        targets(strider)
        resolveAll()
        may(true)
        resolveAll()
        quiet()
        expect {
            strider.controller shouldBe bob.id
            strider.tapped shouldBe false
            strider.counters(p1p1) shouldBe 0
        }
    }

    /** Alice may leave the Banner where it is: nothing leaves the battlefield. */
    // CR 603.5 (the choice is made as the ability resolves)
    @Test
    fun ocelotMayLeaveItsTarget() = scenario {
        alice.battlefield(*Array(4) { "Plains" })
        alice.battlefield(banner, counters = listOf(p1p1 to 1))
        alice.hand(ocelot)
        alice.casts(ocelot)
        resolveAll()
        targets(banner)
        resolveAll()
        may(false)
        quiet()
        expect { banner.counters(p1p1) shouldBe 1 }
    }

    /** An exiled token can't come back onto the battlefield; it ceases to exist. */
    // CR 111.8, 111.7, 704.5d
    @Test
    fun ocelotDoesntBringATokenBack() = scenario {
        alice.battlefield(*Array(5) { "Plains" })
        alice.hand(muster, ocelot)
        alice.casts(muster)
        resolveAll()
        expect { alice.battlefield has servo }
        alice.casts(ocelot)
        resolveAll()
        targets(servo)
        resolveAll()
        may(true)
        resolveAll()
        quiet()
        expect {
            alice.battlefield lacks servo
            alice.exile lacks servo
        }
    }

    // ---- Reclamation Artisan (Restoration Specialist)

    /** The Artisan returns the Lantern and the Banner; only cards of the right type in Alice's own graveyard are offered. */
    // CR 602.2b, 115.1c, 404.1
    @Test
    fun artisanReturnsAnArtifactAndAnEnchantment() = scenario {
        alice.battlefield(artisan, "Plains")
        alice.graveyard(lantern, banner, pup)
        bob.graveyard(cog)
        alice.activates(artisan)
        assertEquals(setOf(target(lantern)), decision<Decision.Targets>().options.toSet())
        targets(lantern)
        assertEquals(setOf(target(banner)), decision<Decision.Targets>().options.toSet())
        targets(banner)
        paySuggested()
        expect { alice.graveyard has artisan }
        resolveAll()
        quiet()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(lantern, banner)
            alice.graveyard.names.toSet() shouldBe setOf<String?>(artisan, pup)
        }
    }

    /** Alice takes no artifact card, only the Banner. */
    // CR 115.6, 601.2c
    @Test
    fun artisanMayTakeOnlyTheEnchantment() = scenario {
        alice.battlefield(artisan, "Plains")
        alice.graveyard(lantern, banner)
        alice.activates(artisan)
        targets()
        targets(banner)
        paySuggested()
        resolveAll()
        quiet()
        expect {
            alice.hand.names shouldBe listOf(banner)
            alice.graveyard has lantern
        }
    }

    /** The Shrine, an artifact and an enchantment, is chosen for both and returns once. */
    // CR 115.3 (rulings register: two slots without "other")
    @Test
    fun artisanMayChooseAnArtifactEnchantmentTwice() = scenario {
        alice.battlefield(artisan, "Plains")
        alice.graveyard(shrine, lantern, banner)
        alice.activates(artisan)
        targets(shrine)
        targets(shrine)
        paySuggested()
        resolveAll()
        quiet()
        expect {
            alice.hand.names shouldBe listOf(shrine)
            alice.graveyard has lantern
            alice.graveyard has banner
        }
    }

    // ---- Tinplate Scuttler (Salvage Scuttler)

    /**
     * Alice must return an artifact, chosen as the ability resolves among her own: the attacking Strider leaves combat, so Bob takes only the
     * Scuttler's 4.
     */
    // CR 608.2d, 506.4
    @Test
    fun scuttlerReturnsAnAttackingArtifactCreature() = scenario {
        alice.battlefield(scuttler, strider, lantern)
        bob.battlefield(cog)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scuttler, strider)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(strider), card(lantern)), choice.options.toSet())
        assertEquals(1, choice.min)
        alice.chooses(strider)
        quiet()
        expect {
            alice.hand.names shouldBe listOf(strider)
            alice.battlefield has lantern
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 16 }
    }

    /** The only artifact Alice controls is Bob's Lantern: it goes to Bob's hand. */
    // CR 400.3, 108.3
    @Test
    fun scuttlerReturnsAStolenArtifactToItsOwnersHand() = scenario {
        alice.battlefield(scuttler, "Island")
        alice.hand(heist)
        bob.battlefield(lantern)
        alice.casts(heist, target = lantern)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scuttler)
        resolveAll()
        quiet()
        expect {
            bob.hand.names shouldBe listOf(lantern)
            alice.hand.isEmpty()
        }
    }
}
