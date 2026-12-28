package arcanum.engine.sets.bfz

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.OgwPlain
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/*
 * BFZ chunk 12: a block restriction by two creature types, a counterspell for instants, a cast trigger's token, damage by count and divided among
 * creatures in combat, life each upkeep, exile until an artifact leaves, a graveyard ability paid with Scions, and targets under a total mana value.
 */
class BfzChunk12CountersTokensDamageAndMovesScenariosTest {
    private val castigator = Cards.invent("Castigator of Sejiri", "{1}{W}", "Creature — Kor Wizard Ally", """
        This creature can't be blocked by Eldrazi Scions.
    """, "3/1")
    private val hush = Cards.invent("Hush the Cant", "{U}", "Instant", """
        Counter target instant spell.
    """)
    private val thrall = Cards.invent("Thrall of the Couriers", "{1}{B}", "Creature — Vampire", """
        When this creature dies, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}." ({C} represents colorless mana.)
    """, "2/1")
    private val twin = Cards.invent("Twin of the Wastes", "{10}", "Creature — Eldrazi", """
        When you cast this spell, create a 10/10 colorless Eldrazi creature token.
    """, "10/10")
    private val outmatched = Cards.invent("Outmatched by Many", "{R}", "Instant", """
        Outmatched by Many deals damage to target creature equal to the number of creatures you control.
    """)
    private val retribution = Cards.invent("Retribution of the Roil", "{3}{W}{W}", "Instant", """
        Retribution of the Roil deals 5 damage divided as you choose among any number of target attacking or blocking creatures.
    """)
    private val vines = Cards.invent("Overrunning Vines", "{2}{G}{G}", "Sorcery", """
        Destroy target artifact, enchantment, or land.
    """)
    private val angel = Cards.invent("Angel of Restoring Light", "{5}{W}", "Creature — Angel Ally", """
        Flying
        When this creature enters, you gain 1 life for each creature you control.
    """, "4/4")
    private val emissary = Cards.invent("Emissary of House Drana", "{1}{W}{B}", "Creature — Vampire Cleric Ally", """
        Flying
        At the beginning of your upkeep, each opponent loses 1 life and you gain 1 life.
    """, "2/2")
    private val pulse = Cards.invent("Pulse of Dampening", "{3}{U}", "Enchantment", """
        Creatures your opponents control get -1/-0.
    """)
    private val network = Cards.invent("Hedron Network in Line", "{4}", "Artifact", """
        When this artifact enters, exile all creatures with power 5 or greater until this artifact leaves the battlefield. (Those creatures return under their owners' control.)
    """)
    private val behemoth = Cards.invent("Behemoth Past Death", "{6}", "Creature — Eldrazi", """
        Vigilance
        Sacrifice two Eldrazi Scions: Return this card from your graveyard to your hand. Activate only as a sorcery.
    """, "6/6")
    private val warden = Cards.invent("Warden of Green Murasa", "{4}{G}{G}", "Creature — Elemental", """
        When this creature enters, you may return target card from your graveyard to your hand.
        When this creature dies, you may exile it. If you do, return target card from your graveyard to your hand.
    """, "5/4")
    private val march = Cards.invent("March out of the Tomb", "{3}{W}{B}", "Sorcery", """
        Return any number of target Ally creature cards with total mana value 8 or less from your graveyard to the battlefield.
    """)
    private val scoured = Cards.invent("Scoured from Being", "{7}", "Instant", """
        Exile target permanent.
    """)

    /** One of Alice's Thralls dies by a Doom from her hand and leaves a Scion. */
    private fun Scenario.aliceGetsAScion() {
        alice.castsWithoutCosts(Plain.doom, target = thrall)
        playOut()
    }

    private fun Scenario.damageOn(name: String): Int? = state.obj(card(name))?.damage

    // CR 509.1b: a Scion can't block it, another Eldrazi can; CR 700.4: the Thrall that died left the Scion
    @Test
    fun onlyScionsCantBlockTheCastigator() = scenario {
        alice.battlefield(castigator)
        alice.hand(Plain.doom)
        bob.battlefield(thrall, twin)
        alice.castsWithoutCosts(Plain.doom, target = thrall)
        playOut()
        expect { OgwPlain.SCION.controller shouldBe bob.id }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(castigator)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(OgwPlain.SCION to castigator) }
        bob.blocks(twin to castigator)
        advanceTo(TurnStep.CombatDamage)
        expect { alice.graveyard has castigator }
    }

    // CR 701.6a, 601.2c: an instant spell is a legal target, a sorcery spell isn't
    @Test
    fun hushCountersInstantsOnly() = listOf(Plain.shock to true, Plain.study to false).forEach { (spell, legal) ->
        scenario {
            alice.battlefield("Mountain", "Island", "Island")
            alice.library("Plains")
            alice.hand(spell, hush)
            alice.casts(spell, targets = if (legal) listOf("bob") else emptyList())
            assertEquals(legal, hush in castable())
            if (legal) {
                alice.casts(hush, target = spell)
                playOut()
                expect {
                    bob.life shouldBe 20
                    alice.graveyard has spell
                }
            }
        }
    }

    // CR 603.3: the trigger resolves before the spell, and the token comes even if the spell is then countered
    @Test
    fun theTwinsTokenComesBeforeTheTwin() = scenario {
        alice.hand(twin, Plain.counterspell)
        alice.castsWithoutCosts(twin)
        allPass()
        assertEquals(1, tokens("Eldrazi Token").size)
        expect {
            stack has twin
            "Eldrazi Token".power shouldBe 10
            "Eldrazi Token".toughness shouldBe 10
            "Eldrazi Token".colors shouldBe emptyList()
        }
        alice.castsWithoutCosts(Plain.counterspell, target = twin)
        playOut()
        expect { alice.graveyard has twin }
        assertEquals(1, tokens("Eldrazi Token").size)
    }

    // CR 608.2h: your creatures are counted as it resolves, the one that died in response no longer; the opponent's aren't counted
    @Test
    fun outmatchedCountsAsItResolves() = scenario {
        alice.battlefield("Mountain", "Swamp", Plain.bear, Plain.ogre, Plain.elf)
        bob.battlefield(Plain.giant, Plain.turtle)
        alice.hand(outmatched, Plain.doom)
        alice.casts(outmatched, target = Plain.giant)
        alice.casts(Plain.doom, target = Plain.elf)
        playOut()
        assertEquals(2, damageOn(Plain.giant))
    }

    // CR 601.2c: attacking and blocking creatures only, either player's; CR 601.2d: divided as the spell is cast
    @Test
    fun retributionIsDividedAmongCreaturesInCombat() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", Plain.bear, Plain.ogre, Plain.elf)
        bob.battlefield(Plain.giant, Plain.turtle)
        alice.hand(retribution)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, Plain.ogre)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.giant to Plain.ogre)
        alice.casts(retribution)
        assertEquals(setOf(target(Plain.bear), target(Plain.ogre), target(Plain.giant)), (pending as Decision.Targets).options.toSet())
        answer(Answer.Targets(listOf(target(Plain.giant), target(Plain.ogre))))
        assertEquals(5, (pending as Decision.Divide).amount)
        answer(Answer.Division(listOf(Share(target(Plain.giant), 4), Share(target(Plain.ogre), 1))))
        playOut()
        assertEquals(4, damageOn(Plain.giant))
        assertEquals(1, damageOn(Plain.ogre))
        assertEquals(0, damageOn(Plain.bear))
    }

    // CR 601.2c, 701.8a: an artifact, an enchantment or a land, not a creature
    @Test
    fun vinesDestroyALand() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        bob.battlefield("Island", Plain.idol, Plain.charm, Plain.bear)
        alice.hand(vines)
        alice.casts(vines)
        val options = (pending as Decision.Targets).options
        listOf("Island", Plain.idol, Plain.charm).forEach { assertTrue(target(it) in options, it) }
        assertTrue(target(Plain.bear) !in options)
        playOut("Island")
        expect {
            bob.graveyard has "Island"
            bob.battlefield has Plain.idol
        }
    }

    // CR 115.1: any permanent, a land too; CR 701.13a
    @Test
    fun scouredExilesALand() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield("Island", Plain.bear)
        alice.hand(scoured)
        alice.casts(scoured, target = "Island")
        playOut()
        expect {
            bob.exile has "Island"
            bob.battlefield has Plain.bear
        }
    }

    // CR 608.2h, 119.3: the Angel itself counts, an opponent's creature doesn't
    @Test
    fun theAngelCountsYourCreatures() = scenario {
        alice.battlefield(Plain.bear, Plain.elf)
        bob.battlefield(Plain.giant)
        alice.hand(angel)
        alice.castsWithoutCosts(angel)
        playOut()
        expect { alice.life shouldBe 23 }
    }

    // CR 503.1a, 119.3: each of the two opponents loses 1 life, you gain 1 in all; nothing on an opponent's upkeep
    @Test
    fun theEmissaryDrainsEachOpponentOnYourUpkeepOnly() = scenario(players = 3) {
        alice.battlefield(emissary)
        beginStep(TurnStep.Upkeep, active = alice)
        playOut()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(21, 19, 19) }
        beginStep(TurnStep.Upkeep, active = bob)
        playOut()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(21, 19, 19) }
    }

    // CR 613.4c, 611.3a: every opponent's creatures, a later one too, and not yours
    @Test
    fun thePulseWeakensEachOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(pulse, Plain.golem)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        carol.hand(Plain.dragon)
        carol.castsWithoutCosts(Plain.dragon)
        playOut()
        expect {
            listOf(Plain.golem, Plain.bear, Plain.ogre, Plain.dragon).map { it.power } shouldBe listOf(3, 1, 2, 3)
            listOf(Plain.golem, Plain.bear, Plain.ogre, Plain.dragon).map { it.toughness } shouldBe listOf(3, 2, 3, 4)
        }
    }

    // CR 610.3: every player's creatures with power 5 or greater are exiled, and come back under their owners' control as the artifact leaves
    @Test
    fun theNetworkHoldsLargeCreaturesUntilItLeaves() = scenario(players = 3) {
        alice.battlefield(twin)
        bob.battlefield(Plain.giant, Plain.dragon)
        carol.battlefield(warden)
        alice.hand(network, vines)
        alice.castsWithoutCosts(network)
        playOut()
        expect {
            alice.exile has twin
            bob.exile has Plain.giant
            carol.exile has warden
            bob.battlefield has Plain.dragon
        }
        alice.castsWithoutCosts(vines, target = network)
        playOut()
        expect {
            alice.battlefield has twin
            Plain.giant.controller shouldBe bob.id
            warden.controller shouldBe carol.id
        }
    }

    // CR 610.3b: if the artifact left before its ability resolves, nothing is exiled
    @Test
    fun aNetworkThatIsGoneExilesNothing() = scenario {
        bob.battlefield(Plain.giant)
        alice.hand(network, vines)
        alice.castsWithoutCosts(network)
        allPass()
        alice.castsWithoutCosts(vines, target = network)
        playOut()
        expect {
            alice.graveyard has network
            bob.battlefield has Plain.giant
        }
    }

    // CR 118.3, 602.5d: two Scions of your own are needed, and only at sorcery speed
    @Test
    fun theBehemothReturnsForTwoScions() = scenario {
        alice.graveyard(behemoth)
        alice.battlefield("Mountain", twin, thrall, thrall)
        alice.hand(Plain.shock, Plain.doom, Plain.doom)
        aliceGetsAScion()
        assertTrue(behemoth !in activatable())
        aliceGetsAScion()
        assertTrue(behemoth in activatable())
        alice.casts(Plain.shock, target = "bob")
        assertTrue(behemoth !in activatable())
        playOut()
        alice.activates(behemoth, choosing = listOf(OgwPlain.SCION, OgwPlain.SCION))
        assertEquals(0, tokens(OgwPlain.SCION).size)
        playOut()
        expect {
            alice.hand has behemoth
            alice.battlefield has twin
        }
    }

    // CR 603.5
    @Test
    fun theWardenReturnsACardAsItEnters() = scenario {
        alice.graveyard("Forest", Plain.study)
        alice.hand(warden)
        alice.castsWithoutCosts(warden)
        playOut("Forest")
        expect {
            alice.hand has "Forest"
            alice.graveyard has Plain.study
        }
    }

    // CR 608.2c: only if the Warden is exiled does the card return
    @Test
    fun theDeadWardenIsExiledForACard() = listOf(true, false).forEach { exiled ->
        scenario {
            alice.battlefield(warden)
            alice.graveyard("Forest")
            bob.hand(Plain.doom)
            bob.castsWithoutCosts(Plain.doom, target = warden)
            playOut("Forest", may = exiled)
            expect {
                if (exiled) alice.exile has warden else alice.graveyard has warden
                if (exiled) alice.hand has "Forest" else alice.graveyard has "Forest"
            }
        }
    }

    // CR 603.3d, 400.7: the Warden is in the graveyard as the target is chosen and may be it; once exiled it is a new object and stays exiled
    @Test
    fun theWardenTargetingItselfStaysExiled() = scenario {
        alice.battlefield(warden)
        bob.hand(Plain.doom)
        bob.castsWithoutCosts(Plain.doom, target = warden)
        playOut(warden)
        expect {
            alice.exile has warden
            alice.hand lacks warden
        }
    }

    // CR 601.2c, 202.3: Ally creature cards of 6 and 2, not with a third of 3; CR 603.6a: both are there as the Angel's ability counts
    @Test
    fun theMarchReturnsAlliesUpToEight() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Swamp", "Swamp")
        alice.graveyard(angel, castigator, emissary, Plain.bear)
        bob.graveyard(castigator)
        alice.hand(march)
        alice.casts(march)
        assertEquals(3, (pending as Decision.Targets).options.size)
        assertFails { answer(Answer.Targets(listOf(target(angel), target(castigator), target(emissary)))) }
        playOut(angel, castigator)
        expect {
            alice.battlefield has angel
            alice.battlefield has castigator
            alice.graveyard has emissary
            alice.life shouldBe 22
        }
    }
}
