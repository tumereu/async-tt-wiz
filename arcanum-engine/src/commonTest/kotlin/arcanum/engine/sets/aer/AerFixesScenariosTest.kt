package arcanum.engine.sets.aer

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.payYes
import kotlin.test.Test

/**
 * AER fixes in cards outside the set: an effect finds the cards it milled in the public zone they went to, so in exile when a replacement put them
 * there instead of into the graveyard, but not in a hidden zone (CR 701.17c). The invented names carry the wordings of Ark of Hunger,
 * Cantankerous Keepers and Ripples of Undeath; Dread Shrine's is Rest in Peace's, Root Titan's Darksteel Colossus'.
 */
class AerFixesScenariosTest {
    private val dreadShrine = Cards.invent("Aer Dread Shrine", "{1}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")
    private val siftingChest = Cards.invent("Aer Sifting Chest", "{3}", "Artifact", "{T}: Mill a card. You may play that card this turn.")
    private val gladeCall = Cards.invent("Aer Glade Call", "{G}", "Sorcery", "Mill four cards, then put all Elf cards from among them into your hand.")
    private val tollingWater = Cards.invent("Aer Tolling Water", "{1}{B}", "Enchantment",
        "At the beginning of your first main phase, mill three cards. Then you may pay {1} and 3 life. If you do, put a card from among those cards into your hand.")
    private val gladeElf = Cards.invent("Aer Glade Elf", "{G}", "Creature — Elf", "", "1/1")
    private val rootTitan = Cards.invent("Aer Root Titan", "{8}{G}", "Creature — Elf Giant",
        "If Aer Root Titan would be put into a graveyard from anywhere, reveal Aer Root Titan and shuffle it into its owner's library instead.", "8/8")

    // CR 701.17c, 305.1, 614.6
    @Test
    fun milledLandExiledInsteadIsPlayedFromExile() = scenario {
        alice.battlefield(siftingChest, dreadShrine)
        alice.library("Forest", "Island")
        alice.activates(siftingChest)
        resolveAll()
        expect { alice.exile has "Forest" }
        alice.plays("Forest")
        expect { alice.battlefield has "Forest" }
    }

    // CR 701.17c, 614.6
    @Test
    fun milledElfExiledInsteadGoesToTheHand() = scenario {
        alice.battlefield(dreadShrine, "Forest")
        alice.library("Island", gladeElf, "Swamp", "Plains", "Mountain")
        alice.hand(gladeCall)
        alice.casts(gladeCall)
        resolveAll()
        expect {
            alice.hand has gladeElf
            alice.exile has "Island"
        }
    }

    /** One Elf went to the graveyard, the other was shuffled into the library: only the first is found. */
    // CR 701.17c ("as long as that zone is a public zone"), 614.6
    @Test
    fun milledElfShuffledIntoTheLibraryIsntFound() = scenario {
        alice.battlefield("Forest")
        alice.library(rootTitan, gladeElf, "Swamp", "Plains", "Mountain")
        alice.hand(gladeCall)
        alice.casts(gladeCall)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(gladeElf)
            alice.library has rootTitan
            alice.library.size shouldBe 2
        }
    }

    // CR 701.17c, 118.12
    @Test
    fun oneOfTheMilledCardsIsTakenFromExileAfterPaying() = scenario {
        alice.battlefield(tollingWater, dreadShrine, "Swamp")
        alice.library("Island", gladeElf, "Plains", "Mountain", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        resolveAll()
        payYes()
        alice.chooses(gladeElf)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Island", gladeElf)
            alice.life shouldBe 17
            alice.exile has "Plains"
        }
    }
}
