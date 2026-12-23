package arcanum.engine.sets.xln

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.rtr.may
import arcanum.engine.sets.rtr.payIfAsked
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * XLN chunk 10 in play: the invented names carry the oracle text of Fathom Fleet Captain, Mavren Fein, Crushing Canopy, Demolish and
 * Wakening Sun's Avatar. The chunk's other cards play as wordings other sets already play and are parser tests only.
 */
class XlnChunk10TokensDamageDestroyScenariosTest {
    private val captain = Cards.invent("Fathomline Corsair Captain", "{1}{B}", "Creature — Human Pirate", """
        Menace
        Whenever this creature attacks, if you control another nontoken Pirate, you may pay {2}. If you do, create a 2/2 black Pirate creature token with menace.
    """.trimIndent(), "2/1")
    private val deckhand = Cards.invent("Xln10 Bilge Deckhand", "{1}{B}", "Creature — Human Pirate", "", "2/2")
    private val pressGang = Cards.invent("Xln10 Press Gang", "{1}{B}", "Sorcery", "Create a 2/2 black Pirate creature token with menace.")
    private val ilsabet = Cards.invent("Ilsabet Morne, Dusk Herald", "{2}{W}", "Legendary Creature — Vampire Cleric",
        "Whenever one or more nontoken Vampires you control attack, create a 1/1 white Vampire creature token with lifelink.", "2/2")
    private val knight = Cards.invent("Xln10 Dusk Knight", "{1}{W}", "Creature — Vampire Knight", "", "2/2")
    private val boughs = Cards.invent("Toppling Boughs", "{2}{G}", "Instant", """
        Choose one —
        • Destroy target creature with flying.
        • Destroy target enchantment.
    """.trimIndent())
    private val rubble = Cards.invent("Raze to Rubble", "{3}{R}", "Sorcery", "Destroy target artifact or land.")
    private val avatar = Cards.invent("Dawning Sun's Avatar", "{5}{W}{W}{W}", "Creature — Dinosaur Avatar",
        "When this creature enters, if you cast it from your hand, destroy all non-Dinosaur creatures.", "7/7")
    private val revive = Cards.invent("Xln10 Raise the Fallen", "{2}{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val gull = Cards.invent("Xln10 Harbor Gull", "{U}", "Creature — Bird", "Flying", "1/1")
    private val bear = Cards.invent("Xln10 Jungle Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val raptor = Cards.invent("Xln10 Sun Raptor", "{1}{W}", "Creature — Dinosaur", "", "2/2")
    private val ward = Cards.invent("Xln10 Tidal Ward", "{1}{U}", "Enchantment", "")
    private val anchor = Cards.invent("Xln10 Rusted Anchor", "{1}", "Artifact", "")

    // CR 603.4, 118.3, 111.1: with another nontoken Pirate the attack trigger asks for {2}, and the payment makes the token
    @Test
    fun captainPaysForAPirateWithAnotherNontokenPirate() = scenario {
        alice.battlefield(captain, deckhand, "Swamp", "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(captain, defender = "bob")
        resolveAll()
        may(true)
        payIfAsked()
        resolveAll()
        expect { tokens("Pirate Token").size shouldBe 1 }
    }

    // CR 603.4, 111.1: a Pirate token isn't a nontoken Pirate, so the ability doesn't trigger and nothing is asked
    @Test
    fun captainIgnoresAPirateToken() = scenario {
        alice.battlefield(captain, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(pressGang)
        alice.casts(pressGang)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(captain, defender = "bob")
        resolveAll()
        assertTrue(pending !is Decision.May, "No payment should be offered: $pending")
        expect { tokens("Pirate Token").size shouldBe 1 }
    }

    // CR 508.3d, 603.2c: two nontoken Vampires attacking together trigger it once, with three players
    @Test
    fun ilsabetMakesOneVampireForTwoAttackers() = scenario(players = 3) {
        alice.battlefield(ilsabet, knight)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ilsabet, knight, defender = "carol")
        resolveAll()
        expect { tokens("Vampire Token").size shouldBe 1 }
    }

    // CR 603.2: a non-Vampire attacking alone doesn't trigger it
    @Test
    fun ilsabetIgnoresANonVampireAttacker() = scenario {
        alice.battlefield(ilsabet, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        resolveAll()
        expect { tokens("Vampire Token").size shouldBe 0 }
    }

    // CR 700.2, 701.8a: the first mode destroys a creature with flying
    @Test
    fun boughsDestroyAFlier() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(boughs)
        bob.battlefield(gull, ward)
        alice.casts(boughs, target = gull, modes = listOf(0))
        resolveAll()
        expect { bob.graveyard has gull; ward.zone shouldBe Zone.Battlefield }
    }

    // CR 700.2, 701.8a: the second mode destroys an enchantment
    @Test
    fun boughsDestroyAnEnchantment() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(boughs)
        bob.battlefield(gull, ward)
        alice.casts(boughs, target = ward, modes = listOf(1))
        resolveAll()
        expect { bob.graveyard has ward; gull.zone shouldBe Zone.Battlefield }
    }

    // CR 115.1, 601.2c: a creature without flying isn't a legal target of the first mode
    @Test
    fun boughsCantTargetAGroundCreature() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(boughs)
        bob.battlefield(bear)
        assertFails { alice.casts(boughs, target = bear, modes = listOf(0)) }
    }

    // CR 701.8a: a land is destroyed, and so is an artifact
    @Test
    fun rubbleDestroysALand() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(rubble)
        bob.battlefield("Island", anchor)
        alice.casts(rubble, target = "Island")
        resolveAll()
        expect { bob.graveyard has "Island"; anchor.zone shouldBe Zone.Battlefield }
    }

    // CR 701.8a: an artifact is a legal target too
    @Test
    fun rubbleDestroysAnArtifact() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(rubble)
        bob.battlefield(anchor, bear)
        alice.casts(rubble, target = anchor)
        resolveAll()
        expect { bob.graveyard has anchor; bear.zone shouldBe Zone.Battlefield }
    }

    // CR 115.1, 601.2c: a creature is neither an artifact nor a land
    @Test
    fun rubbleCantTargetACreature() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(rubble)
        bob.battlefield(bear)
        assertFails { alice.casts(rubble, target = bear) }
    }

    // CR 603.4, 601.2a: cast from Alice's hand, it destroys every non-Dinosaur creature of each player and keeps the Dinosaurs
    @Test
    fun avatarCastFromHandDestroysNonDinosaurs() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", knight)
        alice.hand(avatar)
        bob.battlefield(bear, raptor)
        carol.battlefield(gull)
        alice.casts(avatar)
        resolveAll()
        expect {
            avatar.zone shouldBe Zone.Battlefield
            raptor.zone shouldBe Zone.Battlefield
            alice.graveyard has knight
            bob.graveyard has bear
            carol.graveyard has gull
        }
    }

    // CR 603.4: put onto the battlefield from the graveyard it wasn't cast from a hand, so the ability doesn't trigger
    @Test
    fun avatarReturnedFromTheGraveyardDestroysNothing() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", knight)
        alice.graveyard(avatar)
        alice.hand(revive)
        bob.battlefield(bear)
        alice.casts(revive, target = avatar)
        resolveAll()
        expect {
            avatar.zone shouldBe Zone.Battlefield
            knight.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Battlefield
        }
    }
}
