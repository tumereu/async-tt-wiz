package arcanum.engine.sets.thb

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Chunk 15 of THB: a sacrifice cost and trigger with a "can't block" rider, "creature and/or land" from a reveal, a reveal-until
 * after a paid sacrifice, a graveyard cost reduction and a devotion-sized creature that makes more tokens for a big creature. */
class ThbChunk15CountersRevealSacrificeSearchScenariosTest {
    private val seeker = Cards.invent("Thb15 Seeker", "{1}{R}", "Creature — Satyr Berserker", """
        Whenever you sacrifice a permanent, put a +1/+1 counter on this creature.
        {1}{R}, {T}, Sacrifice a creature or enchantment: This creature deals 1 damage to target creature. That creature can't block this turn.
    """.trimIndent(), "1/1")
    private val chase = Cards.invent("Thb15 Chase", "{2}{G}", "Sorcery",
        "Reveal the top four cards of your library. You may put a creature card and/or a land card from among them into your hand. Put the rest into your graveyard.")
    private val shaman = Cards.invent("Thb15 Shaman", "{5}{R}", "Enchantment Creature — Minotaur Shaman", """
        At the beginning of your end step, you may pay {2}{R} and sacrifice a nonland permanent. If you do, reveal cards from the top of your library until you reveal a nonland permanent card. Put that card onto the battlefield and the rest on the bottom of your library in a random order.
    """.trimIndent(), "5/4")
    private val lamia = Cards.invent("Thb15 Lamia", "{4}{B}", "Enchantment Creature — Snake Lamia", """
        Lifelink
        When this creature enters, search your library for a card, put it into your graveyard, then shuffle.
        Spells you cast from your graveyard cost {1} less to cast.
    """.trimIndent(), "4/4")
    private val tonic = Cards.invent("Thb15 Tonic", "{W}", "Sorcery", "You gain 3 life.\nFlashback {2}{W}")
    private val anax = Cards.invent("Thb15 Anax", "{1}{R}{R}", "Legendary Enchantment Creature — Demigod", """
        Thb15 Anax's power is equal to your devotion to red.
        Whenever Thb15 Anax or another nontoken creature you control dies, create a 1/1 red Satyr creature token with "This token can't block." If the creature had power 4 or greater, create two of those tokens instead.
    """.trimIndent(), "*/3")
    private val doom = Cards.invent("Thb15 Doom", "{B}", "Instant", "Destroy target creature.")
    private val bear = Cards.invent("Thb15 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb15 Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val wolf = Cards.invent("Thb15 Wolf", "{2}{G}", "Creature — Wolf", "", "3/3")
    private val giant = Cards.invent("Thb15 Giant", "{4}{G}", "Creature — Giant", "", "5/5")
    private val shrine = Cards.invent("Thb15 Shrine", "{2}", "Enchantment", "")

    // CR 701.21a, 602.2b: sacrificing an own creature pays the cost; the sacrifice triggers the counter; CR 509.1b: the damaged creature can't block
    @Test
    fun seekerSacrificesAnEnchantmentDamagesAndStopsABlock() = scenario {
        alice.battlefield(seeker, shrine, ogre, "Mountain", "Mountain")
        bob.battlefield(wolf, bear)
        alice.activates(seeker, target = wolf, choosing = listOf(shrine))
        playOut()
        expect {
            shrine.zone shouldBe Zone.Graveyard
            seeker.power shouldBe 2
            wolf.view.obj?.damage shouldBe 1
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        allPass()
        val options = Engine.options(state, bob.id).filterIsInstance<Input.DeclareBlockers>()
        assertTrue(options.isNotEmpty())
        assertTrue(options.all { o -> o.blocks.none { it.blocker == card(wolf) } })
        assertTrue(options.any { o -> o.blocks.any { it.blocker == card(bear) } })
    }

    // CR 118.3, 701.21a: only permanents its controller has can be sacrificed to pay the cost
    @Test
    fun seekerCannotSacrificeAnOpponentsCreature() = scenario {
        alice.battlefield(seeker, "Mountain", "Mountain")
        bob.battlefield(wolf)
        alice.activates(seeker, target = wolf)
        // the only creature or enchantment it may sacrifice is itself, so the cost takes it without asking
        expect {
            seeker.zone shouldBe Zone.Graveyard
            wolf.zone shouldBe Zone.Battlefield
        }
    }

    // CR 701.20a (reveal), 608.2d ("up to" one of each kind), 701.17a: the unchosen revealed cards go to the graveyard
    @Test
    fun chaseTakesACreatureAndALandAndMillsTheRest() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(chase)
        alice.library(bear, ogre, "Mountain", "Island", wolf)
        alice.casts(chase)
        playOut("Thb15 Bear", "Mountain")
        expect {
            alice.hand has bear
            alice.hand has "Mountain"
            alice.graveyard has ogre
            alice.graveyard has "Island"
            alice.library has wolf
        }
    }

    // CR 608.2d: either choice may be declined; with no land among them only the creature is taken
    @Test
    fun chaseWithNoLandTakesOnlyTheCreature() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(chase)
        alice.library(bear, ogre, wolf, giant, "Island")
        alice.casts(chase)
        playOut("Thb15 Ogre")
        expect {
            alice.hand has ogre
            alice.graveyard has bear
            alice.graveyard has wolf
            alice.graveyard has giant
            alice.library has "Island"
        }
    }

    // CR 701.21a, 701.20 (reveal until), 608.2c: paying and sacrificing, then the first nonland permanent card enters and the lands go below
    @Test
    fun shamanSacrificesAndPutsTheNextPermanentOntoTheBattlefield() = scenario {
        alice.battlefield(shaman, shrine, "Mountain", "Mountain", "Mountain")
        alice.library("Island", "Swamp", ogre, bear)
        advanceTo(TurnStep.End)
        playOut("Thb15 Shrine")
        expect {
            shrine.zone shouldBe Zone.Graveyard
            ogre.zone shouldBe Zone.Battlefield
            alice.library has "Island"
            alice.library has "Swamp"
            alice.library has bear
        }
        assertEquals("Thb15 Bear", alice.library.names.first())
    }

    // CR 118.12, 608.2c: without the sacrifice nothing is revealed
    @Test
    fun shamanDecliningRevealsNothing() = scenario {
        alice.battlefield(shaman, shrine, "Mountain", "Mountain", "Mountain")
        alice.library(ogre, bear)
        advanceTo(TurnStep.End)
        playOut(may = false)
        expect {
            shrine.zone shouldBe Zone.Battlefield
            ogre.zone shouldBe Zone.Library
        }
    }

    // CR 601.2f: a card cast from the graveyard (flashback {2}{W}) costs {1} less with the Lamia: {1}{W}
    @Test
    fun lamiaMakesGraveyardSpellsCheaper() = scenario {
        alice.battlefield(lamia, "Plains", "Plains")
        alice.graveyard(tonic)
        alice.casts(tonic)
        playOut()
        expect { alice.life shouldBe 23 }
    }

    @Test
    fun withoutTheLamiaTheFlashbackNeedsAllThreeMana() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.graveyard(tonic)
        alice.casts(tonic)
        assertEquals(emptyList(), decision<Decision.ManaPayment>().suggestion)
    }

    // CR 700.5, 604.3: power equals the devotion to red: {1}{R}{R} here and {2}{R} of the Ogre
    @Test
    fun anaxPowerIsDevotionToRed() = scenario {
        alice.battlefield(anax)
        expect { anax.power shouldBe 2 }
        alice.battlefield(ogre)
        expect { anax.power shouldBe 3 }
    }

    // CR 603.10a: the creature's power as it died decides: 5 power makes two tokens, 3 power one
    @Test
    fun aBigCreatureDyingMakesTwoSatyrsAndASmallOneMakesOne() = scenario {
        alice.battlefield(anax, giant, ogre, "Swamp", "Swamp")
        alice.hand(doom, doom)
        alice.casts(doom, target = giant)
        playOut()
        expect { alice.battlefield.names.count { it == "Satyr Token" } shouldBe 2 }
        alice.casts(doom, target = ogre)
        playOut()
        expect { alice.battlefield.names.count { it == "Satyr Token" } shouldBe 3 }
    }
}
