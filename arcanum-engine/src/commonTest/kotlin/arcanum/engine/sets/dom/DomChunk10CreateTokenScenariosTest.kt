package arcanum.engine.sets.dom

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * The DOM cards of chunk 10 that give the engine something new, played: the invented names carry the oracle text of Aryel, Knight of
 * Windgrace, Fungal Plots, Mishra's Self-Replicator and Rite of Belzenlok.
 */
class DomChunk10CreateTokenScenariosTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val selvane = Cards.invent("Selvane, Knight of Gracewind", "{2}{W}{B}", "Legendary Creature — Human Knight", """
        Vigilance
        {2}{W}, {T}: Create a 2/2 white Knight creature token with vigilance.
        {B}, {T}, Tap X untapped Knights you control: Destroy target creature with power X or less.
    """, "4/4")
    private val tillage = Cards.invent("Mycelial Tillage", "{1}{G}", "Enchantment", """
        {1}{G}, Exile a creature card from your graveyard: Create a 1/1 green Saproling creature token.
        Sacrifice two Saprolings: You gain 2 life and draw a card.
    """)
    private val copier = Cards.invent("Thranwright Self-Copier", "{5}", "Artifact Creature — Assembly-Worker",
        "Whenever you cast a historic spell, you may pay {1}. If you do, create a token that's a copy of this creature. (Artifacts, legendaries, and Sagas are historic.)",
        "2/2")
    private val ritual = Cards.invent("Ritual of the Hollow Pit", "{2}{B}{B}", "Enchantment — Saga", """
        $sagaReminder
        I, II — Create two 0/1 black Cleric creature tokens.
        III — Create a 6/6 black Demon creature token with flying, trample, and "At the beginning of your upkeep, sacrifice another creature. If you can't, this token deals 6 damage to you."
    """)

    private val squireA = Cards.invent("Gracewind Squire", "{W}", "Creature — Human Knight", "", "1/1")
    private val squireB = Cards.invent("Gracewind Lancer", "{W}", "Creature — Human Knight", "", "1/1")
    private val brute = Cards.invent("Hollowmarsh Brute", "{1}{B}", "Creature — Ogre", "", "2/2")
    private val giant = Cards.invent("Hollowmarsh Giant", "{2}{B}", "Creature — Giant", "", "3/3")
    private val sporeA = Cards.invent("Tillage Sporeling", "{G}", "Creature — Saproling", "", "1/1")
    private val sporeB = Cards.invent("Tillage Sporecap", "{G}", "Creature — Saproling", "", "1/1")
    private val trinket = Cards.invent("Thranwright Cog", "{1}", "Artifact", "")
    private val salve = Cards.invent("Thranwright Salve", "{1}", "Instant", "You gain 1 life.")

    // CR 107.3a, 601.2b, 602.2b: X is chosen as the ability is activated; the cost taps X other Knights (Selvane's own {T} taps it, so it
    // can't also be one of them, CR 118.3) and the target must have power X or less (CR 601.2c)
    @Test
    fun selvaneDestroysWithPowerAtMostTheKnightsTapped() = scenario {
        alice.battlefield(selvane, squireA, squireB, "Swamp")
        bob.battlefield(brute)
        alice.activates(selvane, ability = 1, x = 2, target = brute, choosing = listOf(squireA, squireB))
        resolveAll()
        expect {
            bob.graveyard has brute
            squireA.tapped shouldBe true
            squireB.tapped shouldBe true
        }
    }

    // CR 601.2c: a power-3 creature isn't a legal target with X = 2; CR 118.3: with one other Knight, X can't be 2
    @Test
    fun selvaneCantTargetPastXNorCountItself() = scenario {
        alice.battlefield(selvane, squireA, squireB, "Swamp")
        bob.battlefield(giant, brute)
        assertFailsWith<IllegalArgumentException> { alice.activates(selvane, ability = 1, x = 2, target = giant, choosing = listOf(squireA, squireB)) }
        assertFailsWith<IllegalArgumentException> { alice.activates(selvane, ability = 1, x = 2, target = brute, choosing = listOf(selvane, squireA)) }
    }

    // Audit (unsure, false alarm): CR 118.3, 602.2b: "Exile a creature card from your graveyard" can't take a card from an opponent's
    // graveyard (the cost part's graveyard is the payer's own), so with only Bob's creature card it can't be activated
    @Test
    fun tillageCantExileFromAnOpponentsGraveyard() = scenario {
        alice.battlefield(tillage, "Forest", "Forest")
        bob.graveyard(brute)
        assertFailsWith<IllegalArgumentException> { alice.activates(tillage, ability = 0) }
    }

    // CR 118.3: only Alice's own creature card is offered (playOut answers a choice by itself only when every option is needed)
    @Test
    fun tillageExilesOnlyFromItsControllersGraveyard() = scenario {
        alice.battlefield(tillage, "Forest", "Forest")
        alice.graveyard(giant)
        bob.graveyard(brute)
        alice.activates(tillage, ability = 0)
        playOut()
        expect {
            alice.exile has giant
            bob.graveyard has brute
            alice.battlefield has "Saproling Token"
        }
    }

    // CR 701.21a: two Saprolings are sacrificed as the cost; then 2 life and a card
    @Test
    fun tillageSacrificesTwoSaprolingsToGainAndDraw() = scenario {
        alice.battlefield(tillage, sporeA, sporeB)
        alice.library("Forest")
        alice.activates(tillage, ability = 1, choosing = listOf(sporeA, sporeB))
        resolveAll()
        expect {
            alice.graveyard has sporeA
            alice.graveyard has sporeB
            alice.life shouldBe 22
            alice.hand has "Forest"
        }
    }

    // CR 700.6, 603.2: an artifact spell triggers it, a nonhistoric one doesn't; CR 608.2c, 707.2, 111.1: paying {1} makes a token copy,
    // which has the ability too
    @Test
    fun copierCopiesItselfForAHistoricSpell() = scenario {
        alice.battlefield(copier, "Island", "Island", "Island")
        alice.hand(salve, trinket)
        alice.casts(salve)
        resolveAll()
        expect { tokens(copier).size shouldBe 0 }
        alice.casts(trinket)
        playOut()
        expect {
            tokens(copier).size shouldBe 1
            alice.battlefield has trinket
        }
    }

    // CR 714.2b: chapter III makes the Demon; CR 603.2: at Alice's upkeep it sacrifices another creature, so no damage (CR 701.21a)
    @Test
    fun ritualDemonSacrificesAnotherCreature() = scenario {
        alice.battlefield(brute)
        loreChapter(ritual, 3, "Swamp", "Swamp")
        resolveAll()
        expect { alice.battlefield has "Demon Token" }
        advanceTo(TurnStep.Upkeep, turn = 5)
        playOut(brute)
        expect {
            alice.graveyard has brute
            alice.battlefield has "Demon Token"
            alice.life shouldBe 20
        }
    }

    // CR 701.21a, 608.2c: with no other creature, "If you can't" holds and the token deals 6 damage to Alice; it can't sacrifice itself
    @Test
    fun ritualDemonDealsSixWhenNothingElseCanBeSacrificed() = scenario {
        loreChapter(ritual, 3, "Swamp", "Swamp")
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 5)
        playOut()
        expect {
            alice.battlefield has "Demon Token"
            alice.life shouldBe 14
            log mentions "Demon Token dealt 6 damage"
        }
    }
}
