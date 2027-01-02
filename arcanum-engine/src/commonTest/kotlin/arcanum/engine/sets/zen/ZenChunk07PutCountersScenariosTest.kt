package arcanum.engine.sets.zen

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertNull

/** The ZEN cards that put counters on themselves or on Allies, played: invented names with the real cards' oracle text. */
class ZenChunk07PutCountersScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val quest = CounterKind.Named("quest")

    private val rising = Cards.invent("Packleader's Rising", "{2}{G}", "Enchantment", """
        Whenever a creature you control attacks, you may put a quest counter on this enchantment.
        As long as this enchantment has seven or more quest counters on it, creatures you control get +5/+5.
    """)
    private val blademaster = Cards.invent("Saltcliff Blademaster", "{W}{W}", "Creature — Human Soldier Ally", """
        First strike, vigilance
        Whenever this creature or another Ally you control enters, you may put a +1/+1 counter on this creature.
    """, "1/1")
    private val warcaller = Cards.invent("Gorrund Warcaller", "{4}{R}", "Creature — Minotaur Warrior Ally",
        "Whenever this creature or another Ally you control enters, you may put a +1/+1 counter on each Ally creature you control.", "3/3")
    private val secrets = Cards.invent("Quest for Drowned Secrets", "{U}", "Enchantment", """
        Whenever a card is put into your graveyard from anywhere, you may put a quest counter on this enchantment.
        Remove five quest counters from this enchantment and sacrifice it: Target player shuffles their graveyard into their library.
    """)
    private val runeblades = Cards.invent("Quest for the Runeblades", "{1}{G}", "Enchantment", """
        Whenever a creature you control deals combat damage to a creature, you may put a quest counter on this enchantment.
        Remove a quest counter from this enchantment and sacrifice it: Put four +1/+1 counters on target creature.
    """)

    private val recruit = Cards.invent("Saltcliff Recruit", "{W}", "Creature — Human Ally", "", "1/1")
    private val oathstone = Cards.invent("Warcaller's Oathstone", "{2}", "Kindred Artifact — Ally", "")
    private val sowing = Cards.invent("Mossbed Sowing", "{G}", "Sorcery", "Create a 1/1 green Saproling creature token.")

    // CR 508.3a: once for each attacker, each with its own "may" (CR 603.5); CR 611.3a: the bonus holds from the seventh counter on
    @Test
    fun theSeventhCounterComesBeforeTheDamage() = listOf(true, false).forEach { third ->
        scenario {
            bob.life = 40
            alice.battlefield(rising, counters = listOf(quest to 4))
            alice.battlefield(Plain.bear, Plain.ogre, Plain.elf, Plain.wall)
            bob.battlefield(Plain.turtle)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(Plain.bear, Plain.ogre, Plain.elf)
            for (yes in listOf(true, true, third)) {
                resolveAll()
                expect { Plain.bear.power shouldBe 2 }
                may(yes)
            }
            resolveAll()
            expect {
                rising.counters(quest) shouldBe if (third) 7 else 6
                Plain.wall.toughness shouldBe if (third) 9 else 4
                Plain.turtle.toughness shouldBe 4
            }
            advanceTo(TurnStep.EndOfCombat)
            expect { bob.life shouldBe if (third) 40 - 21 else 40 - 6 }
        }
    }

    // CR 603.2: its own entering and another Ally's, not that of an opponent's; an Ally that isn't a creature triggers it but gets no counter
    @Test
    fun warcallerPutsACounterOnEachAllyCreatureYouControl() = scenario(players = 3) {
        alice.battlefield(blademaster, Plain.bear)
        bob.battlefield(recruit)
        alice.hand(warcaller, oathstone)
        alice.castsWithoutCosts(warcaller)
        playOut()
        expect {
            blademaster.counters(p1p1) shouldBe 2
            warcaller.counters(p1p1) shouldBe 1
        }
        alice.castsWithoutCosts(oathstone)
        playOut()
        expect {
            blademaster.counters(p1p1) shouldBe 4
            warcaller.counters(p1p1) shouldBe 2
            oathstone.counters(p1p1) shouldBe 0
            Plain.bear.counters(p1p1) shouldBe 0
            recruit.counters(p1p1) shouldBe 0
        }
    }

    // CR 404.2, 111.1: your cards only, from the Stack too, and no token; CR 603.6c: the enchantment's own sacrifice doesn't trigger it,
    // and it lies in the graveyard that is shuffled away (CR 601.2h)
    @Test
    fun drownedSecretsCountsYourCardsAndGoesWithThem() = scenario(players = 3) {
        alice.battlefield(secrets, counters = listOf(quest to 2))
        alice.hand(sowing, Plain.doom, Plain.shock)
        alice.library("Island", "Island")
        bob.battlefield(Plain.bear)
        alice.castsWithoutCosts(sowing)
        playOut()
        expect { secrets.counters(quest) shouldBe 3 }
        alice.castsWithoutCosts(Plain.shock, target = "Saproling Token")
        playOut()
        expect { secrets.counters(quest) shouldBe 4 }
        alice.castsWithoutCosts(Plain.doom, target = Plain.bear)
        playOut()
        expect {
            secrets.counters(quest) shouldBe 5
            bob.graveyard has Plain.bear
        }
        alice.activates(secrets, target = "alice")
        assertNull(pending)
        expect {
            stack.size shouldBe 1
            alice.graveyard has secrets
        }
        resolveAll()
        expect {
            alice.graveyard.isEmpty()
            alice.library.size shouldBe 6
            alice.library has secrets
            bob.graveyard has Plain.bear
        }
    }

    // CR 510.2, 603.2c: two blockers dealt damage are two triggers; damage to a player, or dealt by the blockers, is none
    @Test
    fun runebladesTriggersForEachCreatureDealtDamage() = scenario {
        alice.battlefield(runeblades, Plain.giant, Plain.ogre)
        bob.battlefield(Plain.elf, Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.giant, Plain.ogre)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.elf to Plain.giant, Plain.bear to Plain.giant)
        allPass()
        answer(Answer.Division(listOf(Share(target(Plain.elf), 1), Share(target(Plain.bear), 4))))
        repeat(2) {
            resolveAll()
            may(true)
        }
        resolveAll()
        expect {
            bob.life shouldBe 17
            runeblades.counters(quest) shouldBe 2
        }
        alice.activates(runeblades, target = Plain.ogre)
        resolveAll()
        expect {
            runeblades.zone shouldBe Zone.Graveyard
            Plain.ogre.counters(p1p1) shouldBe 4
            Plain.ogre.power shouldBe 7
        }
    }
}
