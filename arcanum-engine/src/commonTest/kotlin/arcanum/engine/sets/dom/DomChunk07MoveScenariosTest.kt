package arcanum.engine.sets.dom

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The DOM cards of chunk 07 that give the engine something new, played: the invented names carry the oracle text of Gaea's Blessing, Guardians
 * of Koilos, Primevals' Glorious Rebirth, Rescue, Settle the Score, The Mirari Conjecture, Thran Temporal Gateway and Whisper, Blood Liturgist.
 */
class DomChunk07MoveScenariosTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val grace = Cards.invent("Mother Grove's Grace", "{1}{G}", "Sorcery", """
        Target player shuffles up to three target cards from their graveyard into their library.
        Draw a card.
        When this card is put into your graveyard from your library, shuffle your graveyard into your library.
    """)
    private val wardens = Cards.invent("Wardens of the Vault-Cradle", "{5}", "Artifact Creature — Construct",
        "When this creature enters, you may return another target historic permanent you control to its owner's hand. (Artifacts, legendaries, and Sagas are historic.)",
        "4/4")
    private val grandReturn = Cards.invent("Elder Dragons' Grand Return", "{5}{W}{B}", "Legendary Sorcery", """
        (You may cast a legendary sorcery only if you control a legendary creature or planeswalker.)
        Return all legendary permanent cards from your graveyard to the battlefield.
    """)
    private val extraction = Cards.invent("Timely Extraction", "{U}", "Instant", "Return target permanent you control to its owner's hand.")
    private val ledger = Cards.invent("Close the Ledger", "{2}{B}{B}", "Sorcery", "Exile target creature. Put two loyalty counters on a planeswalker you control.")
    private val theorem = Cards.invent("The Mirror-Orb Theorem", "{4}{U}", "Enchantment — Saga", """
        $sagaReminder
        I — Return target instant card from your graveyard to your hand.
        II — Return target sorcery card from your graveyard to your hand.
        III — Until end of turn, whenever you cast an instant or sorcery spell, copy it. You may choose new targets for the copy.
    """)
    private val portal = Cards.invent("Ancient Phase Portal", "{4}", "Legendary Artifact",
        "{4}, {T}: You may put a historic permanent card from your hand onto the battlefield. (Artifacts, legendaries, and Sagas are historic.)")
    private val murmur = Cards.invent("Murmur, Crimson Celebrant", "{3}{B}", "Legendary Creature — Human Cleric",
        "{T}, Sacrifice two creatures: Return target creature card from your graveyard to the battlefield.", "2/2")

    private val sift = Cards.invent("Grovesift Trickle", "{U}", "Sorcery", "Target player mills two cards.")
    private val relic = Cards.invent("Koilos Trinket", "{1}", "Artifact", "")
    private val elder = Cards.invent("Ysmar, Koilos Elder", "{1}", "Legendary Creature — Human", "", "1/1")
    private val elderTwo = Cards.invent("Ysmar, Koilos Heir", "{1}", "Legendary Creature — Human", "", "1/1")
    private val legendRelic = Cards.invent("Ysmar's Lantern", "{1}", "Legendary Artifact", "")
    private val legendRite = Cards.invent("Ysmar's Last Rite", "{1}", "Legendary Sorcery",
        "(You may cast a legendary sorcery only if you control a legendary creature or planeswalker.)\nYou gain 1 life.")
    private val tale = Cards.invent("The Koilos Chronicle", "{1}", "Enchantment — Saga", """
        $sagaReminder
        I, II, III — You gain 1 life.
    """)
    private val squire = Cards.invent("Koilos Squire", "{1}", "Creature — Human", "", "1/1")
    private val pikeman = Cards.invent("Koilos Pikeman", "{1}", "Creature — Human Soldier", "", "2/2")
    private val walkerA = Cards.invent("Ysmar, Ledger Sage", "{2}{B}{B}", "Legendary Planeswalker — Liliana", "[+1]: You gain 1 life.", null)
    private val walkerB = Cards.invent("Orsa, Ledger Keeper", "{2}{B}{B}", "Legendary Planeswalker — Jaya", "[+1]: You gain 1 life.", null)
    private val insight = Cards.invent("Mirror-Orb Insight", "{U}", "Instant", "You gain 3 life.")
    private val lesson = Cards.invent("Mirror-Orb Lesson", "{U}", "Sorcery", "You gain 2 life.")

    // CR 603.6d, 400.7: milled, the card triggers from the graveyard it is put into and shuffles that whole graveyard, itself included, into
    // the library (CR 701.24a); the other milled card goes back too
    @Test
    fun graceMilledShufflesTheGraveyardBack() = scenario {
        alice.battlefield("Island")
        alice.hand(sift)
        alice.graveyard(squire, pikeman)
        alice.library(grace, "Plains", "Forest")
        alice.casts(sift, target = "alice")
        playOut()
        expect {
            alice.graveyard.isEmpty()
            alice.library has grace
            alice.library has squire
            alice.library has pikeman
            alice.library has sift
            alice.library.size shouldBe 6
        }
    }

    // CR 700.6, 109.1: "another target historic permanent you control": not the Wardens itself (an artifact), not a plain creature nor an
    // opponent's legendary one; the Saga and the legendary creature are offered
    @Test
    fun wardensReturnsAnotherHistoricPermanent() = scenario(players = 3) {
        alice.battlefield(elder, squire, tale, "Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(elderTwo)
        alice.hand(wardens)
        alice.casts(wardens)
        resolveAll()
        assertEquals(setOf(target(elder), target(tale)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(elder))))
        playOut()
        expect {
            alice.hand has elder
            alice.battlefield has wardens
            alice.battlefield has squire
            alice.battlefield has tale
        }
    }

    // CR 205.4e: a legendary sorcery needs a legendary creature or planeswalker; CR 110.4a: only legendary permanent cards come back, not a
    // legendary sorcery nor a plain creature card
    @Test
    fun grandReturnBringsBackLegendaryPermanentCards() = scenario {
        alice.battlefield(elder, "Plains", "Plains", "Plains", "Plains", "Plains", "Swamp", "Swamp")
        alice.hand(grandReturn)
        alice.graveyard(elderTwo, legendRelic, legendRite, squire)
        alice.casts(grandReturn)
        resolveAll()
        expect {
            alice.battlefield has elderTwo
            alice.battlefield has legendRelic
            alice.graveyard has legendRite
            alice.graveyard has squire
            alice.graveyard has grandReturn
        }
    }

    // CR 115.1: only a permanent Alice controls is a legal target, of any type (a land); CR 400.7: it goes to its owner's hand
    @Test
    fun extractionReturnsOnlyYourOwnPermanent() = scenario(players = 3) {
        alice.battlefield("Island", "Forest", squire)
        bob.battlefield(pikeman, "Swamp")
        alice.hand(extraction)
        alice.casts(extraction)
        assertEquals(setOf(target("Island"), target("Forest"), target(squire)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target("Forest"))))
        playOut()
        expect {
            alice.hand has "Forest"
            alice.battlefield has squire
            bob.battlefield has pikeman
        }
    }

    // CR 608.2d: the planeswalker is chosen as the spell resolves (no target): of two, the chosen one gets the counters (CR 122.1)
    @Test
    fun ledgerExilesAndChargesAChosenPlaneswalker() = scenario {
        alice.battlefield(walkerA, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(walkerB, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        bob.battlefield(pikeman)
        alice.hand(ledger)
        alice.casts(ledger, target = pikeman)
        resolveAll()
        alice.chooses(walkerB)
        playOut()
        expect {
            bob.exile has pikeman
            walkerA.counters(CounterKind.Loyalty) shouldBe 3
            walkerB.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 603.7b, 603.7c: chapter III's delayed trigger copies every instant and sorcery Alice casts this turn, after the Saga was sacrificed
    // (CR 715.4); not Bob's spell; it ends with the turn (CR 514.2)
    @Test
    fun theoremChapterThreeCopiesEverySpellThisTurn() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        bob.battlefield("Island")
        alice.hand(insight, lesson, insight)
        bob.hand(insight)
        carol.library("Plains", "Plains")
        loreChapter(theorem, 3, "Plains", "Plains")
        playOut()
        expect { alice.graveyard has theorem }
        alice.casts(insight)
        resolveAll()
        expect { alice.life shouldBe 26 }
        alice.casts(lesson)
        resolveAll()
        expect { alice.life shouldBe 30 }
        alice.passes()
        bob.casts(insight)
        resolveAll()
        expect { bob.life shouldBe 23; alice.life shouldBe 30 }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        alice.casts(insight)
        resolveAll()
        expect { alice.life shouldBe 33 }
    }

    // CR 700.6, 110.4a: a historic permanent card (a legendary creature, an artifact, a Saga), not a legendary sorcery nor a plain creature
    @Test
    fun portalPutsAHistoricPermanentCardOntoTheBattlefield() = scenario {
        alice.battlefield(portal, "Plains", "Plains", "Plains", "Plains")
        alice.hand(elder, relic, tale, legendRite, squire)
        alice.activates(portal)
        resolveAll()
        assertEquals(setOf(card(elder), card(relic), card(tale)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(elder)
        playOut()
        expect {
            alice.battlefield has elder
            alice.hand has relic
            alice.hand has squire
        }
    }

    // CR 601.2c, 601.2h, 602.2b: the target is chosen before the cost is paid, and Murmur itself may be one of the two creatures sacrificed
    // (tapped and sacrificed by the same cost); a creature sacrificed this way wasn't in the graveyard to be targeted
    @Test
    fun murmurSacrificesItselfAndAnotherCreature() = scenario {
        alice.battlefield(murmur, squire, pikeman)
        alice.graveyard(elder)
        alice.activates(murmur, target = elder, choosing = listOf(murmur, squire))
        resolveAll()
        expect {
            alice.battlefield has elder
            alice.battlefield has pikeman
            alice.graveyard has murmur
            alice.graveyard has squire
        }
    }
}
