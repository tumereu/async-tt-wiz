package arcanum.engine.sets.thb

import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.modes
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Chunk 13 of THB: tokens made by a Saga, by devotion, by an opponent's spell and at the end step, a copy of a creature that died, a
 * modal attack trigger and a graveyard-exiling mode. */
class ThbChunk13CounterTokensDamageDestroyScenariosTest {
    private val aphemia = Cards.invent("Thb13 Aphemia", "{1}{B}", "Legendary Enchantment Creature — Harpy", """
        Flying
        At the beginning of your end step, you may exile an enchantment card from your graveyard. If you do, create a 2/2 black Zombie creature token.
    """.trimIndent(), "2/1")
    private val arasta = Cards.invent("Thb13 Arasta", "{2}{G}{G}", "Legendary Enchantment Creature — Spider", """
        Reach
        Whenever an opponent casts an instant or sorcery spell, create a 1/2 green Spider creature token with reach.
    """.trimIndent(), "3/5")
    private val shepherd = Cards.invent("Thb13 Shepherd", "{2}{B}{B}", "Enchantment Creature — Demon", """
        Flying
        Whenever another nontoken creature you control dies, you may exile it. If you do, create a token that's a copy of that creature, except it's 1/1 and it's a Nightmare in addition to its other types.
    """.trimIndent(), "4/4")
    private val intervention = Cards.invent("Thb13 Intercession", "{X}{R}", "Sorcery", """
        Choose one —
        • Create an X/1 red Elemental creature token with trample and haste. Sacrifice it at the beginning of the next end step.
        • Thb13 Intercession deals twice X damage to target creature or planeswalker.
    """.trimIndent())
    private val hoplite = Cards.invent("Thb13 Hoplite", "{4}{W}", "Creature — Human Soldier", """
        When this creature enters, create a number of 1/1 white Human Soldier creature tokens equal to your devotion to white.
    """.trimIndent(), "1/2")
    private val saga = Cards.invent("Thb13 Games", "{2}{G}", "Enchantment — Saga", """
        I — Create a 1/1 white Human Soldier creature token.
        II — Put three +1/+1 counters on target creature you control.
        III — If you control a creature with power 4 or greater, draw two cards.
        IV — Create a Gold token.
    """.trimIndent())
    private val giant = Cards.invent("Thb13 Giant", "{2}{R}{R}", "Creature — Elemental Giant", """
        Whenever this creature attacks or becomes the target of a spell an opponent controls, choose one —
        • This creature deals 3 damage to each opponent.
        • Exile the top two cards of your library. Choose one of them. Until the end of your next turn, you may play that card.
    """.trimIndent(), "3/4")
    private val nature = Cards.invent("Thb13 Back to Nature", "{1}{G}", "Instant", """
        Choose one —
        • Destroy target artifact.
        • Destroy target enchantment.
        • Exile target card from a graveyard.
    """.trimIndent())
    private val murder = Cards.invent("Thb13 Murder", "{B}", "Instant", "Destroy target creature.")
    private val cantrip = Cards.invent("Thb13 Cantrip", "{U}", "Instant", "Draw a card.")
    private val brute = Cards.invent("Thb13 Brute", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val ogre = Cards.invent("Thb13 Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val bear = Cards.invent("Thb13 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val omen = Cards.invent("Thb13 Omen", "{1}{W}", "Enchantment", "")
    private val disk = Cards.invent("Thb13 Disk", "{W}{W}", "Artifact", "")

    // CR 603.2, 513.1: the end step trigger exiles an enchantment card (not another card) from the graveyard and makes the Zombie
    @Test
    fun aphemiaExilesAnEnchantmentCardAtTheEndStep() = scenario {
        alice.battlefield(aphemia)
        alice.graveyard(omen, bear)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.End)
        playOut("Thb13 Omen")
        expect {
            alice.exile has "Thb13 Omen"
            bear.zone shouldBe Zone.Graveyard
            "Zombie Token".power shouldBe 2
        }
    }

    // CR 608.2c, 118.12: without an enchantment card in the graveyard nothing can be exiled, so no Zombie
    @Test
    fun aphemiaMakesNothingWithoutAnEnchantmentCard() = scenario {
        alice.battlefield(aphemia)
        alice.graveyard(bear)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(0, tokens("Zombie Token").size)
    }

    // CR 603.2: only an opponent's instant or sorcery spell triggers it; with three players either opponent does; CR 111.1
    @Test
    fun arastaMakesASpiderForAnOpponentsInstantButNotACreatureSpell() = scenario(players = 3) {
        alice.battlefield(arasta)
        bob.battlefield("Island", "Island", "Mountain", "Mountain", "Mountain")
        bob.hand(cantrip, ogre)
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.library("Island", "Island")
        turn(number = 2, active = bob)
        bob.casts(ogre)
        playOut()
        assertEquals(0, tokens("Spider Token").size)
        bob.casts(cantrip)
        playOut()
        assertEquals(1, tokens("Spider Token").size)
        expect { "Spider Token".power shouldBe 1 }
    }

    // CR 603.2: your own instant doesn't trigger it
    @Test
    fun arastaIgnoresItsControllersInstant() = scenario {
        alice.battlefield(arasta, "Island")
        alice.hand(cantrip)
        alice.library("Island", "Island")
        alice.casts(cantrip)
        playOut()
        assertEquals(0, tokens("Spider Token").size)
    }

    // CR 700.4, 707.9b: the dying creature is exiled and a 1/1 copy that is also a Nightmare enters
    @Test
    fun shepherdExilesADyingCreatureAndMakesANightmareCopy() = scenario {
        alice.battlefield(shepherd, bear, "Swamp")
        alice.hand(murder)
        alice.casts(murder, target = "Thb13 Bear")
        playOut()
        expect {
            alice.exile has "Thb13 Bear"
            bear.zone shouldBe Zone.Battlefield
            bear.power shouldBe 1
            bear.toughness shouldBe 1
            assertTrue(Subtype("Nightmare") in bear.subtypes && Subtype("Bear") in bear.subtypes, "the copy is a Nightmare Bear: ${bear.subtypes}")
        }
    }

    // CR 603.2, 608.2d: declining the optional exile leaves the creature in the graveyard and makes no copy
    @Test
    fun shepherdDoesNothingWhenYouDecline() = scenario {
        alice.battlefield(shepherd, bear, "Swamp")
        alice.hand(murder)
        alice.casts(murder, target = "Thb13 Bear")
        playOut(may = false)
        expect { bear.zone shouldBe Zone.Graveyard }
        assertEquals(0, tokens("Thb13 Bear").size)
    }

    // CR 700.5: devotion to white counts the {W} of the Disk and of the Hoplite itself once it is on the battlefield
    @Test
    fun hopliteMakesATokenForEachWhiteSymbolYouControl() = scenario {
        alice.battlefield(disk, "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(hoplite)
        alice.casts(hoplite)
        playOut()
        assertEquals(3, tokens("Human Soldier Token").size)
    }

    // CR 107.3, 111.1, 603.7 (delayed trigger): an X/1 Elemental with haste, sacrificed at the beginning of the next end step
    @Test
    fun interventionMakesAnXByOneElementalThatIsSacrificedAtTheEnd() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(intervention)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.casts(intervention, x = 3, modes = listOf(0))
        playOut()
        expect {
            "Elemental Token".power shouldBe 3
            "Elemental Token".toughness shouldBe 1
        }
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(0, tokens("Elemental Token").size)
    }

    // CR 107.3, 120.3: the second mode deals twice X damage
    @Test
    fun interventionDealsTwiceXDamage() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        bob.battlefield(ogre)
        alice.hand(intervention)
        alice.casts(intervention, x = 2, modes = listOf(1), target = "Thb13 Ogre")
        playOut()
        expect { ogre.zone shouldBe Zone.Graveyard }
    }

    // CR 715.3b: chapter I makes the token; chapter III draws two only with a power 4 creature
    @Test
    fun sagaChapterThreeDrawsTwoWithAPowerFourCreature() = scenario {
        alice.battlefield(brute)
        loreChapter(saga, 3, "Plains", "Forest", "Swamp")
        playOut()
        expect {
            alice.hand has "Plains"
            alice.hand has "Forest"
            alice.hand lacks "Swamp"
        }
    }

    @Test
    fun sagaChapterThreeDrawsNothingWithoutOne() = scenario {
        alice.battlefield(ogre)
        loreChapter(saga, 3, "Plains", "Forest", "Swamp")
        playOut()
        expect { alice.hand lacks "Plains" }
    }

    // CR 111.10 (Gold token), 715.3b
    @Test
    fun sagaChapterFourMakesAGoldToken() = scenario {
        loreChapter(saga, 4)
        playOut()
        assertEquals(1, tokens("Gold Token").size)
    }

    // CR 508.1m, 603.2, 120.3 (each opponent): attacking with three players, each opponent takes 3 damage
    @Test
    fun giantDealsThreeToEachOpponentWhenItAttacks() = scenario(players = 3) {
        alice.battlefield(giant)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Thb13 Giant")
        modes(0)
        playOut()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // CR 701.20 (exile a library's top cards), 614 not needed: the second mode exiles two and lets you play the chosen one
    @Test
    fun giantSecondModeExilesTwoCardsAndLetsYouPlayOne() = scenario {
        alice.battlefield(giant)
        alice.library("Forest", "Swamp", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Thb13 Giant")
        modes(1)
        playOut("Forest")
        expect {
            alice.exile has "Forest"
            alice.exile has "Swamp"
        }
    }

    // CR 700.2: the third mode exiles a card from a graveyard (any player's)
    @Test
    fun natureExilesACardFromAGraveyard() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(nature)
        bob.graveyard(bear)
        alice.casts(nature, modes = listOf(2), target = "Thb13 Bear")
        playOut()
        expect { bob.exile has "Thb13 Bear" }
    }
}
