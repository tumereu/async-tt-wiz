package arcanum.engine.sets.eld

import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** ELD chunk 11: exile until a permanent leaves, play permissions on exiled cards with an extra land play, a return to hand with X, a damage trigger of a creature or a spell. */
class EldChunk11MoveScenariosTest {
    private val casket = Cards.invent("Quartz Casket", "{1}{W}", "Artifact",
        "When this artifact enters, exile target creature an opponent controls with mana value 3 or less until this artifact leaves the battlefield.")
    private val smash = Cards.invent("Casket Smasher", "{R}", "Instant", "Destroy target artifact.")
    private val lurker = Cards.invent("Pond Lurker", "{1}{U}", "Creature — Merfolk", "", "2/2")
    private val dash = Cards.invent("Dash for the Frontier", "{3}{R}{G}", "Sorcery", """
        Exile the top five cards of your library. You may play cards exiled this way until the end of your next turn.
        You may play an additional land this turn.
    """.trimIndent())
    private val swap = Cards.invent("Swapped by the Sprites", "{X}{U}{U}", "Sorcery",
        "Return target creature with mana value X to its owner's hand. You create X 1/1 blue Faerie creature tokens with flying.")
    private val kestrel = Cards.invent("Sir Kestrel the Reckless", "{3}{R}{R}", "Legendary Creature — Human Knight", """
        Whenever Sir Kestrel the Reckless or an instant or sorcery spell you control deals damage to a player, exile the top card of your library. You may play that card this turn.
        {T}: Sir Kestrel the Reckless deals 1 damage to any target.
    """.trimIndent(), "3/3")
    private val bolt = Cards.invent("Cinder Flick", "{R}", "Instant", "Cinder Flick deals 2 damage to any target.")

    // CR 610.3, 603.6a: the exiled creature comes back when the Casket leaves the battlefield
    @Test
    fun casketExilesUntilItLeaves() = scenario {
        alice.battlefield("Plains", "Plains", "Mountain")
        alice.hand(casket, smash)
        bob.battlefield(lurker)
        alice.casts(casket, target = lurker)
        resolveAll()
        expect { bob.exile has lurker }
        alice.casts(smash, target = casket)
        resolveAll()
        expect {
            bob.battlefield has lurker
            alice.graveyard has casket
        }
    }

    // CR 305.2, 611.2a, 400.7: one land from hand and one from the exiled cards in the same turn
    @Test
    fun exiledCardsPlayableWithAnExtraLandPlay() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Forest", "Forest")
        alice.hand(dash, "Swamp")
        alice.library("Island", "Island", "Island", "Plains", "Plains")
        alice.casts(dash)
        resolveAll()
        expect { alice.exile has "Plains" }
        alice.plays("Swamp")
        alice.plays("Plains")
        expect {
            alice.battlefield has "Swamp"
            alice.battlefield.names.count { it == "Plains" } shouldBe 1
        }
    }

    // CR 107.3, 202.3, 111.1: X = 2 returns the mana value 2 creature and makes two Faeries
    @Test
    fun returnsCreatureAndMakesXFaeries() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(swap)
        bob.battlefield(lurker)
        alice.casts(swap, target = lurker, x = 2)
        resolveAll()
        expect {
            bob.hand has lurker
            alice.battlefield.names.count { it?.startsWith("Faerie") == true } shouldBe 2
        }
    }

    // CR 120.2, 603.2, 611.2a: Alice's instant dealing damage to a player exiles her top card and lets her play it this turn
    @Test
    fun spellDamageExilesTopCardToPlay() = scenario {
        alice.battlefield(kestrel, "Mountain")
        alice.hand(bolt)
        alice.library("Forest", "Island")
        alice.casts(bolt, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.exile has "Forest"
        }
        alice.plays("Forest")
        expect { alice.battlefield has "Forest" }
    }

    // CR 120.2, 603.2: damage to a creature is not damage to a player, so nothing is exiled
    @Test
    fun spellDamageToACreatureExilesNothing() = scenario {
        alice.battlefield(kestrel, "Mountain")
        alice.hand(bolt)
        alice.library("Forest", "Island")
        bob.battlefield(lurker)
        alice.casts(bolt, target = lurker)
        resolveAll()
        expect { alice.library.size shouldBe 2 }
    }
}
