package arcanum.engine.sets.m21

import arcanum.api.Keyword
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test

/** Chunk 12 of M21: destroying opponents' artifacts and enchantments, a modal destroy/exile, destroying a tapped creature, an opponent damage trigger and a turn-bound keyword. */
class M21Chunk12DestroyDamageScenariosTest {
    private val mutt = Cards.invent("Breaking the Hoard", "{3}{W}{W}", "Creature — Dog",
        "When this creature enters, destroy target artifact or enchantment an opponent controls.", "3/4")
    private val cleansing = Cards.invent("Cleansing Growth", "{1}{G}", "Instant", """
        Choose one —
        • Destroy target artifact.
        • Destroy target enchantment.
        • Exile target card from a graveyard.
    """)
    private val rebuke = Cards.invent("Swift Rebuke", "{1}{W}", "Instant", "Destroy target tapped creature.")
    private val ogre = Cards.invent("Flaming Ogre", "{3}{R}", "Creature — Ogre Warrior",
        "When this creature enters, if you control another creature with power 4 or greater, this creature deals 2 damage to each opponent.", "4/3")
    private val warden = Cards.invent("Forest Warden", "{1}{R}{G}", "Legendary Creature — Elf Warrior", """
        During your turn, Forest Warden has first strike.
        You may look at the top card of your library any time, and you may play lands from the top of your library.
    """, "3/3")

    // CR 701.8, 115.2: only an artifact or enchantment an opponent controls can be chosen; the controller's own is not offered
    @Test
    fun hoardDestroysAnOpponentsEnchantmentNotYourOwn() = scenario(players = 3) {
        alice.hand(mutt)
        alice.battlefield(Plain.idol)
        bob.battlefield(Plain.charm)
        carol.battlefield(Plain.bear)
        alice.castsWithoutCosts(mutt)
        playOut(Plain.idol, Plain.charm)
        expect {
            bob.graveyard has Plain.charm
            alice.battlefield has Plain.idol
            carol.battlefield has Plain.bear
        }
    }

    // CR 700.2, 701.8: the artifact mode destroys the artifact and leaves the enchantment
    @Test
    fun growthArtifactModeDestroysTheArtifact() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(cleansing)
        bob.battlefield(Plain.idol, Plain.charm)
        alice.casts(cleansing, modes = listOf(0), target = Plain.idol)
        playOut()
        expect {
            bob.graveyard has Plain.idol
            bob.battlefield has Plain.charm
        }
    }

    // CR 700.2, 406.1: the third mode exiles a card from a graveyard
    @Test
    fun growthExilesACardFromAGraveyard() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(cleansing)
        bob.graveyard(Plain.bear)
        alice.casts(cleansing, modes = listOf(2), target = Plain.bear)
        playOut()
        expect { bob.exile has Plain.bear }
    }

    // CR 701.8, 302.6: only the tapped creature can be targeted; the untapped one stays
    @Test
    fun rebukeDestroysTheTappedCreature() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(rebuke)
        bob.battlefield(Plain.ogre, tapped = true)
        bob.battlefield(Plain.bear)
        alice.casts(rebuke, target = Plain.ogre)
        playOut()
        expect {
            bob.graveyard has Plain.ogre
            bob.battlefield has Plain.bear
        }
    }

    // CR 603.4, 120.3, 102.2: with another creature of power 4 or more, each opponent (both) takes 2; without one nothing happens
    @Test
    fun ogreHurtsEachOpponentOnlyWithAPowerfulCreature() = scenario(players = 3) {
        alice.battlefield(Plain.giant)
        alice.hand(ogre)
        alice.castsWithoutCosts(ogre)
        playOut()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 20
        }
    }

    // CR 603.4: the Ogre itself has power 4, but "another" creature is required, so no damage
    @Test
    fun ogreAloneDealsNoDamage() = scenario {
        alice.hand(ogre)
        alice.castsWithoutCosts(ogre)
        playOut()
        expect { bob.life shouldBe 20 }
    }

    // CR 611.3a, 702.7: the Warden has first strike on its controller's turn only
    @Test
    fun wardenHasFirstStrikeOnlyDuringYourTurn() = scenario {
        alice.battlefield(warden)
        expect { warden hasKeyword Keyword.FirstStrike }
        turn(number = 2, active = bob)
        expect { warden lacksKeyword Keyword.FirstStrike }
    }
}
