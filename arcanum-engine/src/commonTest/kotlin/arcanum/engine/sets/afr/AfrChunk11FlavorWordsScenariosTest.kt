package arcanum.engine.sets.afr

import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * AFR chunk 11: draws replaced by exiling the top card face down and those cards returned for a life each, a delayed "whenever a creature
 * an opponent controls is dealt damage" for the rest of the turn, and a target card exiled with this creature, of mana value X, put into
 * its owner's graveyard. Invented cards with the real cards' oracle text.
 */
class AfrChunk11FlavorWordsScenariosTest {
    private val malvoroth = Cards.invent("Malvoroth the Contractor", "{4}{B}{B}", "Legendary Creature — Devil God", """
        Binding Contract — If you would draw a card, exile the top card of your library face down instead.
        {B}{B}{B}: Draw seven cards.
        {B}: Return all cards exiled with Malvoroth to their owner's hand and you lose that much life.
    """.trimIndent(), "6/6")
    private val venomWyrm = Cards.invent("Venom Wyrm of the Fens", "{4}{G}{G}", "Creature — Dragon", """
        Flying
        Poison Breath — When this creature enters, until end of turn, whenever a creature an opponent controls is dealt damage, destroy it.
    """.trimIndent(), "4/4")
    private val sparkstorm = Cards.invent("Afr11 Sparkstorm", "{R}", "Sorcery", "Afr11 Sparkstorm deals 1 damage to each creature.")
    private val gelBlock = Cards.invent("Quivering Gel Block", "{2}{B}{B}", "Creature — Ooze", """
        Engulf — When this creature enters, exile target non-Ooze creature an opponent controls until this creature leaves the battlefield.
        Dissolve — {X}{B}: Put target creature card with mana value X exiled with this creature into its owner's graveyard.
    """.trimIndent(), "4/3")
    private val bear = Cards.invent("Afr11 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Afr11 Plain Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Afr11 Plain Boar", "{2}{G}", "Creature — Boar", "", "3/3")

    // CR 614.1a, 614.6: each of the seven draws is replaced; with the library empty the replaced draws exile nothing and are no draws, so
    // the player doesn't lose (CR 121.3, 704.5b); CR 406.3: face down; CR 607.2a, 119.3: the three come back and cost three life
    @Test
    fun malvorothExilesInsteadOfDrawingThenReturnsThemForLife() = scenario {
        alice.battlefield(malvoroth, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.library("Plains", "Island", "Forest")
        alice.activates(malvoroth, ability = 0)
        playOut()
        expect {
            alice.exile has "Plains"
            alice.exile has "Island"
            alice.exile has "Forest"
            alice.hand lacks "Plains"
        }
        assertTrue(state.obj(card("Island"))!!.faceDown)
        assertFalse(state.player(alice.id).lost)
        alice.activates(malvoroth, ability = 1)
        playOut()
        expect {
            alice.hand has "Plains"
            alice.hand has "Island"
            alice.hand has "Forest"
            alice.life shouldBe 17
        }
    }

    // CR 603.7a, 603.2c: for the rest of the turn each creature an opponent controls that is dealt damage is destroyed, one trigger each,
    // every opponent's (3 players); the controller's own creature isn't
    @Test
    fun venomWyrmDestroysOpponentsCreaturesDealtDamageThisTurn() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Mountain", bear)
        alice.hand(venomWyrm, sparkstorm)
        bob.battlefield(ox)
        carol.battlefield(boar)
        alice.casts(venomWyrm)
        playOut()
        expect { alice.battlefield has venomWyrm }
        alice.casts(sparkstorm)
        playOut()
        expect {
            bob.graveyard has ox
            carol.graveyard has boar
            alice.battlefield has bear
        }
    }

    // CR 607.2a: the creature card exiled with it is a legal target in exile for X equal to its mana value (CR 107.3a), not for another X;
    // put into its owner's graveyard
    @Test
    fun gelBlockDissolvesTheEngulfedCreature() = scenario {
        alice.battlefield(*Array(7) { "Swamp" })
        alice.hand(gelBlock)
        bob.battlefield(ox)
        alice.casts(gelBlock)
        playOut()
        expect { alice.exile lacks ox; bob.exile has ox }
        runCatching { alice.activates(gelBlock, ability = 0, x = 2, target = ox); playOut() }
        expect { bob.exile has ox; bob.graveyard lacks ox }
    }

    @Test
    fun gelBlockDissolvesTheEngulfedCreatureForItsManaValue() = scenario {
        alice.battlefield(*Array(8) { "Swamp" })
        alice.hand(gelBlock)
        bob.battlefield(ox)
        alice.casts(gelBlock)
        playOut()
        alice.activates(gelBlock, ability = 0, x = 3, target = ox)
        playOut()
        expect { bob.graveyard has ox; bob.exile lacks ox }
    }
}
