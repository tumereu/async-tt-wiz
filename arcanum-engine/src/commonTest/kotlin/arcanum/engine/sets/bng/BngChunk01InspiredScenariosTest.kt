package arcanum.engine.sets.bng

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.BngCards.rouse
import arcanum.engine.sets.bng.BngCards.scour
import arcanum.engine.sets.bng.BngCards.tallier
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Born of the Gods chunk 01 in play: inspired, "Whenever this creature becomes untapped" (CR 603.2e). The invented names carry the oracle text of
 * Arbiter of the Ideal, Felhide Spiritbinder, God-Favored General, Kragma Butcher, Pheres-Band Tromper, Servant of Tymaret and Siren of the Silent Song.
 */
class BngChunk01InspiredScenariosTest {
    private val sphinx = Cards.invent("Riddle Sphinx of Omens", "{4}{U}{U}", "Creature — Sphinx", """
        Flying
        Inspired — Whenever this creature becomes untapped, reveal the top card of your library. If it's an artifact, creature, or land card, you may put it onto the battlefield with a manifestation counter on it. That permanent is an enchantment in addition to its other types.
    """, "4/5")
    private val conjurer = Cards.invent("Mirrorhorn Conjurer", "{3}{R}", "Creature — Minotaur Shaman",
        "Inspired — Whenever this creature becomes untapped, you may pay {1}{R}. If you do, create a token that's a copy of another target creature, except it's an enchantment in addition to its other types. It gains haste. Exile it at the beginning of the next end step.", "3/4")
    private val captain = Cards.invent("Banner Captain of the Shrine", "{1}{W}", "Creature — Human Soldier",
        "Inspired — Whenever this creature becomes untapped, you may pay {2}{W}. If you do, create two 1/1 white Soldier enchantment creature tokens.", "1/1")
    private val thrall = Cards.invent("Thrall of the Bleak King", "{2}{B}", "Creature — Zombie", """
        Inspired — Whenever this creature becomes untapped, each opponent loses 1 life. You gain life equal to the life lost this way.
        {2}{B}: Regenerate this creature.
    """, "1/3")
    private val siren = Cards.invent("Hushed Choir Siren", "{1}{U}{B}", "Creature — Zombie Siren", """
        Flying
        Inspired — Whenever this creature becomes untapped, each opponent discards a card, then each opponent mills a card.
    """, "2/1")
    private val cleaver = Cards.invent("Ridge Cleaver", "{2}{R}", "Creature — Minotaur Warrior",
        "Inspired — Whenever this creature becomes untapped, it gets +2/+0 until end of turn.", "2/3")
    private val stomper = Cards.invent("Thunderhoof Stomper", "{3}{G}", "Creature — Centaur Warrior",
        "Inspired — Whenever this creature becomes untapped, put a +1/+1 counter on it.", "3/3")
    private val manifestation = CounterKind.Named("manifestation")

    // CR 611.2e: it enters as an enchantment, so "an enchantment enters" sees it; 122.6: with its counter; 205.1b: still a creature;
    // 611.2a: an enchantment for good, whatever becomes of the counter
    @Test
    fun sphinxPutsACreatureThatEntersAsAnEnchantmentToo() = scenario {
        alice.battlefield(sphinx, tapped = true)
        alice.battlefield(tallier, "Island")
        alice.hand(scour)
        alice.library(Plain.ogre, "Island")
        untapsForAlice()
        resolveAll()
        may(true)
        resolveAll()
        expect {
            sphinx.tapped shouldBe false
            Plain.ogre.zone shouldBe Zone.Battlefield
            Plain.ogre.counters(manifestation) shouldBe 1
            Plain.ogre.types.toSet() shouldBe setOf(CardType.Creature, CardType.Enchantment)
            alice.life shouldBe 21
        }
        alice.casts(scour, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.ogre.counters(manifestation) shouldBe 0
            Plain.ogre.types.toSet() shouldBe setOf(CardType.Creature, CardType.Enchantment)
        }
    }

    // CR 305.4: putting the land onto the battlefield isn't playing it
    @Test
    fun sphinxPutsALandAndTheLandPlayIsLeft() = scenario {
        alice.battlefield(sphinx, tapped = true)
        alice.battlefield(tallier)
        alice.hand("Forest")
        alice.library("Swamp", "Island")
        untapsForAlice()
        resolveAll()
        may(true)
        resolveAll()
        expect {
            "Swamp".types.toSet() shouldBe setOf(CardType.Land, CardType.Enchantment)
            "Swamp".counters(manifestation) shouldBe 1
            alice.life shouldBe 21
        }
        advanceTo(TurnStep.PrecombatMain)
        alice.plays("Forest")
        expect { "Forest".zone shouldBe Zone.Battlefield }
    }

    // CR 608.2c, 701.20b: an instant is revealed and stays on top; nothing is asked
    @Test
    fun sphinxLeavesAnInstantOnTop() = scenario {
        alice.battlefield(sphinx, tapped = true)
        alice.library(rouse, "Island")
        untapsForAlice()
        resolveAll()
        assertNull(pending)
        expect { alice.library.names shouldBe listOf(rouse, "Island") }
    }

    // CR 608.2d, 701.20b: a creature card declined stays on top
    @Test
    fun sphinxLeavesADeclinedCardOnTop() = scenario {
        alice.battlefield(sphinx, tapped = true)
        alice.library(Plain.ogre, "Island")
        untapsForAlice()
        resolveAll()
        may(false)
        resolveAll()
        expect {
            alice.library.names shouldBe listOf(Plain.ogre, "Island")
            alice.battlefield lacks Plain.ogre
        }
    }

    // CR 603.2e: untapped by a spell in the main phase; 118.12: paid, two tokens, each an enchantment as it enters
    @Test
    fun captainMusterEnchantmentsWhenASpellUntapsIt() = scenario {
        alice.battlefield(captain, tapped = true)
        alice.battlefield(tallier, "Island", "Plains", "Plains", "Plains")
        alice.hand(rouse)
        alice.casts(rouse, target = captain, paying = listOf("Island"))
        resolveAll()
        playOut()
        assertEquals(2, tokens("Soldier Token").size)
        expect {
            alice.life shouldBe 22
            card("Plains", 0).tapped shouldBe true
        }
    }

    // CR 118.12: the payment may be declined, and then there are no tokens
    @Test
    fun captainNeedNotPay() = scenario {
        alice.battlefield(captain, tapped = true)
        alice.battlefield("Plains", "Plains", "Plains")
        alice.library("Island")
        untapsForAlice()
        resolveAll()
        may(false)
        resolveAll()
        assertTrue(tokens("Soldier Token").isEmpty())
        expect { card("Plains", 0).tapped shouldBe false }
    }

    // CR 603.2e: a creature already untapped doesn't become untapped
    @Test
    fun captainAlreadyUntappedDoesNotTrigger() = scenario {
        alice.battlefield(captain, "Island", "Plains", "Plains", "Plains")
        alice.hand(rouse)
        alice.casts(rouse, target = captain, paying = listOf("Island"))
        resolveAll()
        assertNull(pending)
        assertTrue(tokens("Soldier Token").isEmpty())
        expect { stack.isEmpty() }
    }

    // CR 603.3d (the target before the payment, any other creature), 707.9b, 611.2a, 603.7c: an opponent's creature copied as an enchantment with
    // haste, exiled at the end step of the same turn
    @Test
    fun conjurerCopiesAnOpponentsCreatureUntilTheEndStep() = scenario(players = 3) {
        alice.battlefield(conjurer, tapped = true)
        alice.battlefield(tallier, "Mountain", "Mountain")
        alice.library("Island", "Island")
        bob.battlefield(Plain.ogre)
        untapsForAlice(players = 3)
        assertEquals(setOf(target(tallier), target(Plain.ogre)), decision<Decision.Targets>().options.toSet())
        playOut(Plain.ogre)
        val token = tokens(Plain.ogre).single()
        expect {
            val copy = CardRef(token, "the copy")
            copy.controller shouldBe alice.id
            copy.types.toSet() shouldBe setOf(CardType.Creature, CardType.Enchantment)
            copy hasKeyword Keyword.Haste
            alice.life shouldBe 21
        }
        advanceTo(TurnStep.End)
        resolveAll()
        assertTrue(tokens(Plain.ogre).isEmpty())
        expect { bob.battlefield has Plain.ogre }
    }

    // CR 502.3, 603.3b: both untap together and both trigger; "it" is the creature that became untapped; CR 613.4c
    @Test
    fun cleaverAndStomperGrowThemselves() = scenario {
        alice.battlefield(cleaver, stomper, tapped = true)
        alice.library("Island", "Island")
        untapsForAlice()
        resolveAll()
        expect {
            cleaver.power shouldBe 4
            cleaver.toughness shouldBe 3
            stomper.power shouldBe 4
            stomper.toughness shouldBe 4
            stomper.counters(Plain.p1p1) shouldBe 1
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            cleaver.power shouldBe 2
            stomper.power shouldBe 4
        }
    }

    // CR 119.3: the life every opponent lost
    @Test
    fun thrallDrainsEachOpponent() = scenario(players = 3) {
        alice.battlefield(thrall, tapped = true)
        alice.library("Island")
        untapsForAlice(players = 3)
        resolveAll()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 608.2c, 608.2f: Bob chooses his discard, Carol has nothing to discard, then both mill
    @Test
    fun sirenMakesEachOpponentDiscardThenMill() = scenario(players = 3) {
        alice.battlefield(siren, tapped = true)
        alice.hand("Forest")
        alice.library("Island")
        bob.hand("Plains", "Swamp")
        bob.library("Mountain", "Island")
        carol.library("Forest", "Island")
        untapsForAlice(players = 3)
        resolveAll()
        bob.chooses("Swamp")
        resolveAll()
        expect {
            bob.hand.names shouldBe listOf("Plains")
            bob.graveyard.names.toSet() shouldBe setOf("Swamp", "Mountain")
            carol.graveyard.names shouldBe listOf("Forest")
            alice.hand has "Forest"
            alice.graveyard.isEmpty()
        }
    }
}
