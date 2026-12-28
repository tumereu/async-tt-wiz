package arcanum.engine.sets.bfz

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/*
 * BFZ chunks 13 and 14: a creature everything must block, counters given between the two combat damage steps, a land animated by a spell cast,
 * a payment for life gained, a sacrifice at sorcery speed, a search as a spell is cast, an Ally tapped as a cost, and the order of cards put on the bottom.
 */
class BfzChunk13BlockCountersAndSearchScenariosTest {
    private val shatterer = Cards.invent("Shatterer of Hosts", "{8}", "Creature — Eldrazi", "All creatures able to block this creature do so.", "10/8")
    private val vessa = Cards.invent("Vessa, Redeemer of Sejiri", "{1}{B}{B}", "Legendary Creature — Vampire Ally", """
        Flying, first strike
        Whenever Vessa deals combat damage to a player, put a +1/+1 counter on each attacking creature you control.
    """, "2/3")
    private val oren = Cards.invent("Oren Tal, Tide Shaper", "{3}{W}{U}", "Legendary Creature — Merfolk Ally",
        "Whenever you cast an instant or sorcery spell, you may put three +1/+1 counters on target land you control. If you do, that land becomes a 0/0 Elemental creature with haste that's still a land.", "4/4")
    private val quartermaster = Cards.invent("Tranquil Quartermaster", "{1}{W}", "Creature — Human Cleric Ally",
        "Whenever you gain life, you may pay {W}. If you do, put a +1/+1 counter on target creature.", "2/2")
    private val husk = Cards.invent("Ravening Husk", "{2}{B}", "Creature — Zombie",
        "{1}{B}, Sacrifice another creature: Put two +1/+1 counters on this creature. Activate only as a sorcery.", "2/2")
    private val channel = Cards.invent("Channel of Desolation", "{6}", "Creature — Eldrazi", """
        When you cast this spell, you may search your library for a colorless creature card with mana value 7 or greater, reveal it, then shuffle and put that card on top.
        The first creature spell you cast each turn costs {2} less to cast.
    """, "5/5")
    private val warmarshal = Cards.invent("Seasoned Warmarshal", "{1}{G}{W}", "Creature — Human Soldier Ally", """
        Seasoned Warmarshal's power and toughness are each equal to the number of creatures you control.
        Tap another untapped Ally you control: This creature gains your choice of first strike, vigilance, or trample until end of turn.
    """, "*/*")
    private val foretell = Cards.invent("Foretell the Tide", "{1}{U}", "Instant",
        "Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.")
    private val elder = Cards.invent("Elder of the Murk Vale", "{6}{G}", "Creature — Giant", "", "7/7")

    // CR 509.1c: every untapped creature blocks it, a tapped one can't
    @Test
    fun everyCreatureThatCanBlocksTheShatterer() = scenario {
        alice.battlefield(shatterer, Plain.elf)
        bob.battlefield(Plain.bear, Plain.ogre)
        bob.battlefield(Plain.turtle, tapped = true)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shatterer, Plain.elf)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(Plain.bear to shatterer) }
        assertFails { bob.blocks(Plain.bear to shatterer, Plain.ogre to Plain.elf) }
        bob.blocks(Plain.bear to shatterer, Plain.ogre to shatterer)
        advanceTo(TurnStep.CombatDamage)
        divideAsSuggested()
        expect {
            bob.life shouldBe 19
            bob.graveyard has Plain.bear
            bob.graveyard has Plain.ogre
        }
    }

    // CR 510.4: the counters come after first-strike damage, so the Bear deals 3; a creature that didn't attack gets none
    @Test
    fun vessasCountersCountInTheSecondDamageStep() = scenario {
        alice.battlefield(vessa, Plain.bear, Plain.elf)
        hits(vessa, Plain.bear)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 15
            listOf(vessa, Plain.bear, Plain.elf).map { it.counters(Plain.p1p1) } shouldBe listOf(1, 1, 0)
        }
    }

    // CR 603.3, 118.12: the trigger resolves before the spell; declined, nothing changes. A second spell adds three more
    @Test
    fun orenAnimatesALandForEachSpell() = listOf(true, false).forEach { yes ->
        scenario {
            alice.battlefield(oren, "Island", "Mountain", "Mountain")
            alice.hand(Plain.shock, Plain.bolt)
            alice.casts(Plain.bolt, target = "bob")
            playOut("Island", may = yes)
            expect {
                bob.life shouldBe 19
                "Island".counters(Plain.p1p1) shouldBe if (yes) 3 else 0
                "Island".types.toSet() shouldBe if (yes) setOf(CardType.Land, CardType.Creature) else setOf(CardType.Land)
            }
            if (yes) {
                alice.casts(Plain.shock, target = "bob")
                playOut("Island")
                expect {
                    "Island".power shouldBe 6
                    "Island".toughness shouldBe 6
                    "Island" hasKeyword Keyword.Haste
                }
            }
        }
    }

    // CR 118.12, 118.3: paid, declined, and without the mana
    @Test
    fun theQuartermasterAsksForMana() = listOf(Triple(2, true, 1), Triple(2, false, 0), Triple(1, true, 0)).forEach { (plains, yes, counters) ->
        scenario {
            alice.battlefield(quartermaster, Plain.bear, *Array(plains) { "Plains" })
            alice.hand(Plain.heal)
            alice.casts(Plain.heal)
            playOut(Plain.bear, may = yes)
            expect {
                alice.life shouldBe 22
                Plain.bear.counters(Plain.p1p1) shouldBe counters
            }
        }
    }

    // CR 602.5d, 118.3: another creature, at sorcery speed only
    @Test
    fun theHuskEatsAnotherCreature() = scenario {
        alice.battlefield(husk, "Swamp", "Swamp", "Mountain")
        bob.battlefield(Plain.ogre)
        alice.hand(Plain.shock)
        assertTrue(husk !in activatable())
        alice.battlefield(Plain.bear)
        assertTrue(husk in activatable())
        alice.casts(Plain.shock, target = "bob", paying = listOf("Mountain"))
        assertTrue(husk !in activatable())
        playOut()
        alice.activates(husk, choosing = listOf(Plain.bear))
        playOut()
        expect {
            alice.graveyard has Plain.bear
            husk.power shouldBe 4
            husk.toughness shouldBe 4
        }
    }

    // CR 701.23a, 202.3, 105.2c: only the colorless creature card of 7 or more; it is on top while the spell is still on the stack
    @Test
    fun theChannelPutsAColorlessCreatureOnTop() = scenario {
        alice.library("Forest", elder, Plain.golem, shatterer, Plain.idol)
        alice.hand(channel)
        alice.castsWithoutCosts(channel)
        allPass()
        alice.answers(Answer.YesNo(true))
        assertEquals(listOf(card(shatterer)), (pending as Decision.ChooseObjects).options)
        alice.chooses(shatterer)
        expect {
            stack has channel
            alice.library.names.first() shouldBe shatterer
            alice.library.names.size shouldBe 5
        }
    }

    // CR 601.2f: the first creature spell of the turn only
    @Test
    fun theChannelMakesTheFirstCreatureSpellCheaper() = scenario {
        alice.battlefield(channel, "Forest", "Forest")
        alice.hand(Plain.golem, Plain.bear)
        alice.casts(Plain.golem)
        playOut()
        expect { alice.battlefield has Plain.golem }
        assertTrue(Plain.bear !in castable())
    }

    // CR 601.2f: the Channel itself was the turn's first creature spell
    @Test
    fun theChannelItselfWasTheFirstCreatureSpell() = scenario {
        alice.battlefield("Forest")
        alice.hand(channel, Plain.bear)
        alice.castsWithoutCosts(channel)
        playOut(may = false)
        expect { alice.battlefield has channel }
        assertTrue(Plain.bear !in castable())
    }

    // CR 604.3; CR 302.6: an Ally that just came may be tapped for it; not itself, not a tapped one, not another player's
    @Test
    fun theWarmarshalTapsAnotherAllyOfYours() = scenario {
        alice.battlefield(warmarshal, Plain.bear)
        bob.battlefield(oren)
        assertTrue(warmarshal !in activatable())
        alice.battlefield(quartermaster, sick = true)
        expect {
            warmarshal.power shouldBe 3
            warmarshal.toughness shouldBe 3
        }
        alice.activates(warmarshal, choosing = listOf(quartermaster))
        playOut(options = listOf("vigilance"))
        expect {
            quartermaster.tapped shouldBe true
            warmarshal.tapped shouldBe false
            warmarshal hasKeyword Keyword.Vigilance
            warmarshal lacksKeyword Keyword.Trample
            warmarshal lacksKeyword Keyword.FirstStrike
        }
        assertTrue(warmarshal !in activatable())
    }

    // CR 401.4: the player orders the two cards going to the bottom
    @Test
    fun foretellAsksForTheOrderOnTheBottom() = scenario {
        alice.library("Forest", "Swamp", "Mountain", "Plains", "Island")
        alice.hand(foretell)
        alice.castsWithoutCosts(foretell)
        allPass()
        alice.chooses("Swamp")
        alice.chooses("Mountain", "Forest")
        expect {
            alice.hand has "Swamp"
            alice.library.names shouldBe listOf("Plains", "Island", "Mountain", "Forest")
        }
    }
}
