package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** War of the Spark chunk 13 in play: sacrificing any number of other permanents as a creature enters and drawing as many; each
 * opponent sacrificing a creature, and also discarding only while the caster controls a Liliana planeswalker (3 players); a tapped
 * permanent destroyed only if it's an artifact. */
class WarChunk13SacrificeTapScenariosTest {
    private val morkhet = Cards.invent("God-Eternal Morkhet", "{3}{B}{B}", "Legendary Creature — Zombie God", """
        Menace
        When God-Eternal Morkhet enters, sacrifice any number of other permanents, then draw that many cards.
        When God-Eternal Morkhet dies or is put into exile from the battlefield, you may put her into her owner's library third from the top.
    """.trimIndent(), "5/6")
    private val triumph = Cards.invent("Vessa's Triumph", "{1}{B}", "Instant",
        "Each opponent sacrifices a creature of their choice. If you control a Liliana planeswalker, each opponent also discards a card.")
    private val fell = Cards.invent("Fell the Idol", "{2}{W}", "Instant", """
        Tap target permanent. If it's an artifact, destroy it.
        Draw a card.
    """.trimIndent())
    private val liliana = Cards.invent("Vessmira W13", "{2}{B}", "Legendary Planeswalker — Liliana", "[+1]: You gain 1 life.", loyalty = "3")
    private val oxcart = Cards.invent("Bone Oxcart W13", "{2}", "Artifact", "")
    private val hound = Cards.invent("Ashen Hound W13", "{1}{B}", "Creature — Dog", "", "2/2")
    private val boar = Cards.invent("Mire Boar W13", "{2}{G}", "Creature — Boar", "", "3/3")
    private val wisp = Cards.invent("Ember Wisp W13", "{R}", "Creature — Elemental", "", "1/1")
    private val note = Cards.invent("Quiet Note W13", "{U}", "Instant", "Draw a card.")

    /** Of Alice's other permanents she sacrifices two and draws two; the entering creature itself isn't offered. */
    // CR 701.21a: any number of other permanents she controls; CR 608.2c: "that many" is as many as were sacrificed
    @Test
    fun sacrificesOtherPermanentsAndDrawsThatMany() = scenario {
        alice.battlefield("Swamp", oxcart, hound)
        alice.hand(morkhet)
        alice.library("Island", "Island", "Island")
        bob.battlefield(boar)
        alice.castsWithoutCosts(morkhet)
        resolveAll()
        val offered = decision<Decision.ChooseObjects>().options
        assertFalse(card(morkhet) in offered, "the entering creature isn't another permanent")
        assertFalse(card(boar) in offered, "only permanents she controls")
        assertEquals(setOf(card("Swamp"), card(oxcart), card(hound)), offered.toSet())
        alice.chooses(oxcart, hound)
        resolveAll()
        expect {
            alice.graveyard has oxcart
            alice.graveyard has hound
            alice.battlefield has "Swamp"
            alice.battlefield has morkhet
            alice.hand.size shouldBe 2
        }
    }

    /** Without a Liliana of her own (Bob's doesn't count) both opponents sacrifice a creature of their choice and keep their hands. */
    // CR 701.21a, 101.4; CR 608.2c: "you control" is the caster
    @Test
    fun eachOpponentSacrificesButDoesntDiscardWithoutYourLiliana() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(triumph)
        bob.battlefield(liliana, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(boar, wisp)
        bob.hand(note)
        carol.battlefield(hound)
        carol.hand(note)
        alice.casts(triumph)
        playOut(wisp, hound)
        expect {
            bob.graveyard has wisp
            bob.battlefield has boar
            carol.graveyard has hound
            bob.hand has note
            carol.hand has note
        }
    }

    /** With Alice's Liliana each opponent also discards; one with no creature still discards. */
    // CR 701.21a, 701.9a; CR 608.2c: the condition as the spell resolves
    @Test
    fun eachOpponentAlsoDiscardsWhileYouControlALiliana() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.battlefield(liliana, counters = listOf(CounterKind.Loyalty to 3))
        alice.hand(triumph)
        bob.battlefield(boar, wisp)
        bob.hand(note)
        carol.hand(note)
        alice.casts(triumph)
        playOut(boar, note)
        expect {
            bob.graveyard has boar
            bob.battlefield has wisp
            bob.hand.size shouldBe 0
            carol.hand.size shouldBe 0
            carol.graveyard has note
        }
    }

    /** An artifact is tapped and destroyed; a creature is only tapped. Alice draws either way. */
    // CR 701.26a; CR 608.2c: "if it's an artifact" checks the target as the spell resolves
    @Test
    fun destroysTheTappedPermanentOnlyIfItsAnArtifact() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(fell, fell)
        alice.library("Island", "Island")
        bob.battlefield(oxcart, boar)
        alice.casts(fell, target = oxcart)
        resolveAll()
        alice.casts(fell, target = boar)
        resolveAll()
        expect {
            bob.graveyard has oxcart
            bob.battlefield has boar
            boar.tapped shouldBe true
            alice.hand.size shouldBe 2
        }
    }
}
