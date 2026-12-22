package arcanum.engine.sets.mh1

import arcanum.api.CardType
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** MH1 sweep: siblings of the set's fixes, played. A trigger condition of another object works only where this object's abilities
 * usually work, whatever zone another trigger condition of the same ability works in (chunk 01: cycling); a damage-only life floor is
 * its controller's alone when one event damages every player (chunk 06a); a card type chosen from a list as the permanent enters (chunk 14's
 * class). Invented cards with real cards' oracle wordings. */
class Mh1SweepScenariosTest {
    // --- one triggered ability, trigger conditions in different zones (CR 113.6k; chunk 01 fixed the cycling ones only)
    private val herald = Cards.invent("Graveborn Herald MH1sw", "{3}{B}", "Creature — Zombie", """
        When you cast this spell and whenever another creature you control dies, you gain 2 life.
    """.trimIndent(), "3/3")
    private val mourner = Cards.invent("Hollow Mourner MH1sw", "{2}{B}", "Creature — Zombie", """
        When you discard this card and whenever another creature you control dies, you gain 2 life.
    """.trimIndent(), "2/2")
    private val bear = Cards.invent("Bog Bear MH1sw", "{1}{B}", "Creature — Bear", "", "2/2")
    private val otherBear = Cards.invent("Fen Bear MH1sw", "{1}{B}", "Creature — Bear", "", "2/2")
    private val slay = Cards.invent("Quick Slaying MH1sw", "{B}", "Instant", "Destroy target creature.")
    private val purge = Cards.invent("Mind Purge MH1sw", "{B}", "Sorcery", "Discard a card.")

    /** The spell on the Stack gains life for being cast, not for a creature dying while it's there; once on the battlefield it does. */
    // CR 113.6, 113.6k, 603.2
    @Test
    fun aCastTriggerDoesNotMakeAnotherConditionWorkOnTheStack() = scenario {
        alice.battlefield(bear, otherBear)
        alice.hand(herald, slay, slay)
        alice.castsWithoutCosts(herald)
        alice.castsWithoutCosts(slay, target = bear)
        resolveAll()
        expect {
            alice.battlefield has herald
            alice.life shouldBe 22
        }
        alice.castsWithoutCosts(slay, target = otherBear)
        resolveAll()
        expect { alice.life shouldBe 24 }
    }

    /** In the hand the card gains life for being discarded, not for a creature dying. */
    // CR 113.6, 113.6k, 603.2
    @Test
    fun aDiscardTriggerDoesNotMakeAnotherConditionWorkInTheHand() = scenario {
        alice.battlefield(bear)
        alice.hand(mourner, slay)
        alice.castsWithoutCosts(slay, target = bear)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }

    /** Discarded, it still triggers from the hand. */
    // CR 113.6k, 603.2
    @Test
    fun theDiscardConditionStillWorksFromTheHand() = scenario {
        alice.hand(mourner, purge)
        alice.castsWithoutCosts(purge)
        playOut(mourner)
        expect {
            alice.graveyard has mourner
            alice.life shouldBe 22
        }
    }

    // --- a life floor against damage (chunk 06a) when one event damages every player
    private val shelter = Cards.invent("Votive Shelter MH1sw", "{3}{W}", "Enchantment", """
        If you control a creature, damage that would reduce your life total to less than 1 reduces it to 1 instead.
    """.trimIndent())
    private val rift = Cards.invent("Searing Rift MH1sw", "{1}{R}", "Sorcery", "This spell deals 4 damage to each player.")

    /** Bob's spell deals 4 to everyone: Alice stays at 1, the others lose 4. */
    // CR 614.1a, 120.3a, 101.4 (each player's own replacement)
    @Test
    fun aLifeFloorKeepsOnlyItsControllerAtOne() = scenario(players = 3) {
        alice.battlefield(shelter, bear)
        bob.hand(rift)
        alice.life = 3
        turn(number = 1, active = bob)
        bob.castsWithoutCosts(rift)
        resolveAll()
        expect {
            alice.life shouldBe 1
            bob.life shouldBe 16
            carol.life shouldBe 16
        }
    }

    // --- a card type chosen from a list as the permanent enters (chunk 14's "the chosen type" read as a creature type)
    private val keystone = Cards.invent("Keystone of Cloudsong MH1sw", "{3}", "Artifact", """
        As this artifact enters, choose artifact, creature, enchantment, instant, or sorcery.
        Spells you cast of the chosen type cost {1} less to cast.
    """.trimIndent())
    private val sorceryTwo = Cards.invent("Measured Insight MH1sw", "{1}{U}", "Sorcery", "Draw a card.")
    private val creatureTwo = Cards.invent("Tidal Sprite MH1sw", "{1}{U}", "Creature — Faerie", "", "1/1")

    /** Sorcery chosen from the five listed card types: a sorcery costs {U}, a creature still {1}{U}. */
    // CR 205.2a, 614.12, 607.2d, 601.2f
    @Test
    fun aCardTypeChosenFromAListReducesSpellsOfThatCardType() = scenario {
        alice.battlefield("Island")
        alice.hand(keystone, sorceryTwo, creatureTwo)
        alice.library("Plains")
        alice.castsWithoutCosts(keystone)
        resolveAll()
        val d = decision<Decision.ChooseCardType>()
        assertEquals(listOf(CardType.Artifact, CardType.Creature, CardType.Enchantment, CardType.Instant, CardType.Sorcery), d.among)
        answer(Answer.CardTypeChoice(CardType.Sorcery))
        resolveAll()
        alice.casts(sorceryTwo)
        resolveAll()
        expect { alice.graveyard has sorceryTwo }
        alice.casts(creatureTwo)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }
}
