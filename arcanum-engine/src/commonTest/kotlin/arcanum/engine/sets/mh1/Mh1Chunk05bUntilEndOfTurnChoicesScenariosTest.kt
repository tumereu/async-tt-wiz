package arcanum.engine.sets.mh1

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** MH1 chunk 05b, played: a pump counted from the turn's draws and fixed as it resolves, every creature type for the creatures there as it
 * resolves, the untap symbol {Q} as a cost, up to two exiled sorceries cast free with the rest put on the bottom, and an "As this enters,
 * choose" enchantment whose Phyrexian end step makes the target opponent lose (three players). */
class Mh1Chunk05bUntilEndOfTurnChoicesScenariosTest {
    private val grasp = Cards.invent("Kindled Grasp", "{1}{R}", "Instant",
        "Draw a card. Until end of turn, target creature gains trample and gets +1/+0 for each card you've drawn this turn.")
    private val frenzy = Cards.invent("Shiftclaw Frenzy", "{2}{R}", "Instant", "Until end of turn, creatures you control get +2/+0 and gain all creature types.")
    private val gleaner = Cards.invent("Gristfield Gleaner", "{3}", "Artifact Creature — Scarecrow", """
        This creature doesn't untap during your untap step.
        {2}, {Q}: Put a +1/+1 counter on this creature.
    """.trimIndent(), "2/2")
    private val conjury = Cards.invent("Gathered Conjury", "{2}{U}{R}", "Sorcery",
        "Exile the top six cards of your library. You may cast up to two sorcery spells with mana value 3 or less from among them without paying their mana costs. Put the exiled cards not cast this way on the bottom of your library in a random order.")
    private val siege = Cards.invent("Mirrored Siege", "{2}{U}", "Enchantment", """
        As this enchantment enters, choose Mirran or Phyrexian.
        • Mirran — Whenever you cast an artifact spell, create a 1/1 colorless Myr artifact creature token.
        • Phyrexian — At the beginning of your end step, draw a card, then discard a card. Then if there are fifteen or more artifact cards in your graveyard, target opponent loses the game.
    """.trimIndent())
    private val cub = Cards.invent("Emberwake Cub", "{R}", "Creature — Elemental Cat", "", "1/1")
    private val ram = Cards.invent("Hollowpeak Ram", "{2}", "Creature — Goat", "", "2/2")
    private val pilgrim = Cards.invent("Ashgrove Pilgrim", "{G}", "Creature — Human", "", "1/2")
    private val bauble = Cards.invent("Scrap Bauble", "{1}", "Artifact", "")
    private val smallMending = Cards.invent("Small Mending", "{W}", "Sorcery", "You gain 2 life.")
    private val quietMending = Cards.invent("Quiet Mending", "{1}{W}{W}", "Sorcery", "You gain 3 life.")
    private val swiftMending = Cards.invent("Swift Mending", "{1}{W}", "Sorcery", "You gain 4 life.")
    private val grandMending = Cards.invent("Grand Mending", "{2}{W}{W}", "Sorcery", "You gain 5 life.")
    private val briefRespite = Cards.invent("Brief Respite", "{W}", "Instant", "You gain 1 life.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** The first one counts its own draw (+1); the second counts two draws (+2), and the first stays +1. */
    // CR 608.2h (the count fixed as it resolves), 702.19
    @Test
    fun graspCountsTheDrawsOnceAsItResolves() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", cub)
        alice.hand(grasp, grasp)
        alice.library("Island", "Island", "Island")
        alice.casts(grasp, target = cub)
        resolveAll()
        expect {
            cub.power shouldBe 2
            cub hasKeyword Keyword.Trample.kind
        }
        alice.casts(grasp, target = cub)
        resolveAll()
        expect { cub.power shouldBe 4 }
    }

    /** Alice's creature there as it resolves is every creature type and gets +2/+0; one cast after it and bob's creature aren't. */
    // CR 205.3m, 611.2c
    @Test
    fun frenzyGivesEveryTypeOnlyToCreaturesYouControlAsItResolves() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", cub)
        alice.hand(frenzy, ram)
        bob.battlefield(pilgrim)
        alice.casts(frenzy)
        resolveAll()
        alice.casts(ram)
        resolveAll()
        expect {
            cub.power shouldBe 3
            cub.view.characteristics!!.hasSubtype(Subtype("Elf")) shouldBe true
            cub.view.characteristics!!.hasSubtype(Subtype("Cat")) shouldBe true
            ram.power shouldBe 2
            ram.subtypes shouldBe listOf(Subtype("Goat"))
            pilgrim.power shouldBe 1
            pilgrim.subtypes shouldBe listOf(Subtype("Human"))
        }
    }

    /** Tapped, {Q} untaps it as the cost and it gets a counter; untapped, or tapped but new under its controller, it can't be paid. */
    // CR 107.6, 302.6, 602.2b
    @Test
    fun gleanerUntapsAsItsCost() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.battlefield(gleaner, tapped = true)
        alice.activates(gleaner)
        resolveAll()
        expect {
            gleaner.tapped shouldBe false
            gleaner.counters(p1p1) shouldBe 1
        }
    }

    // CR 107.6: an untapped permanent can't pay {Q}
    @Test
    fun anUntappedGleanerCantPayTheUntapSymbol() = scenario {
        alice.battlefield("Plains", "Plains", gleaner)
        assertFails { alice.activates(gleaner) }
    }

    // CR 302.6: {Q} needs the creature under its controller's control since the turn began
    @Test
    fun aSummoningSickGleanerCantPayTheUntapSymbol() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.battlefield(gleaner, tapped = true, sick = true)
        assertFails { alice.activates(gleaner) }
    }

    /** Of six exiled cards, only the sorceries of mana value 3 or less are offered, two at most; the two cast resolve after it, the other four
     * go under the card that was seventh. */
    // CR 608.2g, 118.9, 401.4
    @Test
    fun conjuryCastsUpToTwoSorceriesAndPutsTheRestOnTheBottom() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Mountain")
        alice.hand(conjury)
        alice.library(smallMending, quietMending, grandMending, briefRespite, swiftMending, "Plains", "Swamp")
        alice.casts(conjury)
        resolve()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(smallMending), card(quietMending), card(swiftMending)), choice.options.toSet())
        assertEquals(2, choice.max)
        alice.chooses(smallMending, quietMending)
        // the order to cast them (CR 608.2g)
        alice.chooses(smallMending, quietMending)
        resolveAll()
        expect {
            alice.life shouldBe 25
            alice.graveyard has smallMending
            alice.graveyard has quietMending
            alice.graveyard has conjury
            alice.exile.isEmpty()
            alice.library.names.first() shouldBe "Swamp"
            alice.library.names.drop(1).toSet() shouldBe setOf(grandMending, briefRespite, swiftMending, "Plains")
        }
    }

    /** Phyrexian: the card discarded at the end step makes fifteen artifact cards, so bob, the target, loses; carol plays on. */
    // CR 614.12, 607.2a, 608.2c (checked after the discard), 104.3a, 800.4a
    @Test
    fun phyrexianMakesTheTargetOpponentLoseWithFifteenArtifacts() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(siege, bauble)
        alice.graveyard(*Array(14) { bauble })
        alice.library("Island", "Island")
        alice.casts(siege)
        playOut(options = listOf("Phyrexian"))
        advanceTo(TurnStep.End)
        playOut("bob")
        // the discard: the artifact card in hand (the graveyard holds the same name)
        playOut(bauble)
        expect {
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe false
            state.player(alice.id).lost shouldBe false
            alice.graveyard.size shouldBe 15
        }
    }

    /** With a land discarded there are fourteen: nobody loses. */
    // CR 608.2c
    @Test
    fun phyrexianWithFourteenArtifactsDoesNothingMore() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(siege, bauble)
        alice.graveyard(*Array(14) { bauble })
        alice.library("Island", "Island")
        alice.casts(siege)
        playOut(options = listOf("Phyrexian"))
        advanceTo(TurnStep.End)
        playOut("bob", "Island")
        expect {
            state.player(bob.id).lost shouldBe false
            alice.hand has bauble
        }
    }

    /** Mirran: an artifact spell makes a Myr; the Phyrexian end step does nothing (no draw). */
    // CR 607.2a, 603.2
    @Test
    fun mirranMakesAMyrForAnArtifactSpell() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(siege, bauble)
        alice.library("Island", "Island")
        alice.casts(siege)
        playOut(options = listOf("Mirran"))
        alice.casts(bauble)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.battlefield has "Myr Token"
            alice.battlefield has bauble
            alice.library.size shouldBe 2
        }
    }
}
