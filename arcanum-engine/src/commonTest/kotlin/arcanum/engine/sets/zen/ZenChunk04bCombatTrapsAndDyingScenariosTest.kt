package arcanum.engine.sets.zen

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.jou.tappedOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** ZEN chunk 04b, played: the Traps that count attackers, and what asks about dying, counters and empty hands. Invented names, real oracle text. */
class ZenChunk04bCombatTrapsAndDyingScenariosTest {
    private val gapfall = Cards.invent("Gapfall Trap", "{2}{W}", "Instant — Trap", """
        If exactly one creature is attacking, you may pay {W} rather than pay this spell's mana cost.
        Destroy target attacking creature without flying.
    """)
    private val arrowstorm = Cards.invent("Arrowstorm Hollow Trap", "{3}{W}{W}", "Instant — Trap", """
        If four or more creatures are attacking, you may pay {1}{W} rather than pay this spell's mana cost.
        Arrowstorm Hollow Trap deals 5 damage divided as you choose among any number of target attacking creatures.
    """)
    private val torpor = Cards.invent("Torpor Trap", "{3}{U}", "Instant — Trap", """
        If three or more creatures are attacking, you may pay {U} rather than pay this spell's mana cost.
        Attacking creatures get -3/-0 until end of turn.
    """)
    private val colossus = Cards.invent("Cinderwake Colossus", "{1}{R}{R}{R}", "Creature — Elemental", """
        {1}{R}{R}: Put a blaze counter on target land without a blaze counter on it. For as long as that land has a blaze counter on it, it has "At the beginning of your upkeep, this land deals 1 damage to you." (The land continues to burn after this creature has left the battlefield.)
    """, "4/4")
    private val mordant = Cards.invent("Mordant, Blood Regent", "{5}{B}{B}", "Legendary Creature — Vampire Warrior", """
        {B}{B}{B}, {T}: Destroy target creature. If that creature dies this way, create a black Vampire creature token. Its power is equal to that creature's power and its toughness is equal to that creature's toughness.
    """, "5/5")
    private val haunt = Cards.invent("Duskmaw Haunt", "{2}{B}{B}", "Creature — Specter", """
        Flying
        This creature gets +3/+3 as long as an opponent has no cards in hand.
        Whenever this creature deals combat damage to a player, that player discards a card.
    """, "2/2")
    private val chosen = Cards.invent("Thornbark Chosen", "{G}{G}", "Creature — Elf Warrior",
        "If this creature would die, put it on the bottom of its owner's library instead.", "2/3")

    private val sip = Cards.invent("Gapyard Sip", "{U}", "Sorcery", "Target player draws a card.")
    private val theft = Cards.invent("Gapyard Theft", "{U}", "Sorcery", "Gain control of target creature.")
    private val rezoning = Cards.invent("Gapyard Rezoning", "{U}", "Sorcery", "Gain control of target land.")
    private val flood = Cards.invent("Gapyard Flood", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val mourner = Cards.invent("Gapyard Mourner", "{1}", "Artifact", "Whenever a creature dies, you gain 1 life.")
    private val recruit = Cards.invent("Gapyard Recruitment", "{W}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val hush = Cards.invent("Gapyard Hush", "{1}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")
    private val statue = Cards.invent("Gapyard Statue", "{2}{W}", "Creature — Golem", "Indestructible", "2/5")
    private val troll = Cards.invent("Gapyard Troll", "{2}{G}", "Creature — Troll", "{G}: Regenerate this creature.", "3/3")
    private val blaze = CounterKind.Named("blaze")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** In turn 2 Bob attacks with each creature what it is paired with, and Alice gets priority. */
    private fun Scenario.bobAttacks(vararg attacks: Pair<String, TargetRef>) {
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, attacks.map { (name, at) -> Attack(card(name), at) }))
        givePriority(alice)
    }
    private fun at(player: ScenarioPlayer): TargetRef = TargetRef.Player(player.id)

    // CR 118.9, 506.4: creatures attacking now: with two the Trap costs its mana cost, and once one of them has died {W}; a flying one counts though
    // it isn't a legal target
    @Test
    fun gapfallIsCheapAgainstASingleAttacker() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(gapfall, Plain.doom)
        bob.battlefield(Plain.bear, Plain.flyer, Plain.ogre)
        bobAttacks(Plain.bear to at(alice), Plain.flyer to at(alice))
        assertTrue(gapfall in castable(alice))
        assertFalse(cheap(gapfall))
        alice.castsWithoutCosts(Plain.doom, target = Plain.flyer)
        playOut()
        givePriority(alice)
        assertTrue(cheap(gapfall))
        alice.casts(gapfall, way = ownAlternative(gapfall))
        assertEquals(listOf(target(Plain.bear)), decision<Decision.Targets>().options)
        playOut(Plain.bear)
        assertEquals(1, tappedOf(alice))
        expect { bob.graveyard has Plain.bear }
    }

    // CR 508.1k, 601.2d: four attacking creatures, whichever player or planeswalker each attacks; three aren't enough
    @Test
    fun arrowstormCountsEveryAttacker() {
        for (four in listOf(true, false)) scenario(players = 3) {
            alice.battlefield("Plains", "Plains")
            alice.hand(arrowstorm)
            carol.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 3))
            bob.battlefield(Plain.bear, Plain.ogre, Plain.elf, Plain.giant)
            bobAttacks(*listOfNotNull(Plain.bear to at(alice), Plain.ogre to at(carol), Plain.elf to TargetRef.Object(card(Plain.walker)),
                (Plain.giant to at(carol)).takeIf { four }).toTypedArray())
            assertEquals(four, cheap(arrowstorm))
            if (four) {
                alice.casts(arrowstorm, way = ownAlternative(arrowstorm))
                answer(Answer.Targets(listOf(target(Plain.bear), target(Plain.ogre))))
                answer(Answer.Division(listOf(Share(target(Plain.bear), 2), Share(target(Plain.ogre), 3))))
                playOut()
                expect {
                    bob.graveyard has Plain.bear
                    bob.graveyard has Plain.ogre
                    Plain.elf.zone shouldBe Zone.Battlefield
                }
            }
        }
    }

    // CR 508.1k, 611.2c: three attacking creatures, one of them attacking Carol; two aren't enough
    @Test
    fun torporCountsEveryAttacker() {
        for (three in listOf(true, false)) scenario(players = 3) {
            alice.battlefield("Island")
            alice.hand(torpor)
            bob.battlefield(Plain.bear, Plain.ogre, Plain.giant)
            bobAttacks(*listOfNotNull(Plain.bear to at(alice), Plain.giant to at(carol), (Plain.ogre to at(alice)).takeIf { three }).toTypedArray())
            assertEquals(three, cheap(torpor))
            if (three) {
                alice.casts(torpor, way = ownAlternative(torpor))
                playOut()
                expect {
                    Plain.bear.power shouldBe -1
                    Plain.ogre.power shouldBe 0
                    Plain.giant.power shouldBe 2
                    Plain.giant.toughness shouldBe 5
                }
            }
        }
    }

    // CR 611.2b, 109.5: the land burns its own controller in each of their upkeeps, without the creature too, until the counter is gone
    @Test
    fun colossusLeavesALandBurningItsController() = scenario(players = 3) {
        alice.battlefield(colossus, "Mountain", "Mountain", "Mountain")
        alice.hand(Plain.doom)
        bob.battlefield("Forest")
        listOf(alice, bob, carol).forEach { it.library("Island", "Island", "Island") }
        alice.activates(colossus, target = "Forest")
        playOut()
        alice.castsWithoutCosts(Plain.doom, target = colossus)
        playOut()
        expect {
            alice.graveyard has colossus
            "Forest".counters(blaze) shouldBe 1
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut()
        expect { bob.life shouldBe 19 }
        advanceTo(TurnStep.Draw, turn = 4)
        change(Changes.counters(state, target("Forest"), blaze, -1))
        advanceTo(TurnStep.Draw, turn = 5)
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 20
        }
    }

    // CR 109.5: "your upkeep" and "you" follow the land to its new controller
    @Test
    fun colossusBurnsWhoeverControlsTheLand() = scenario {
        alice.battlefield(colossus, "Mountain", "Mountain", "Mountain")
        alice.hand(rezoning)
        bob.battlefield("Forest")
        listOf(alice, bob).forEach { it.library("Island", "Island") }
        alice.activates(colossus, target = "Forest")
        playOut()
        alice.castsWithoutCosts(rezoning, target = "Forest")
        playOut()
        advanceTo(TurnStep.Draw, turn = 2)
        expect { bob.life shouldBe 20 }
        advanceTo(TurnStep.Draw, turn = 3)
        expect {
            bob.life shouldBe 20
            alice.life shouldBe 19
        }
    }

    // CR 608.2b: the second ability's land has a counter by then: one counter, one trigger; CR 601.2c: nor can it be targeted again
    @Test
    fun colossusLightsALandOnce() = scenario {
        alice.battlefield(colossus, *Array(9) { "Mountain" })
        bob.battlefield("Forest")
        bob.library("Island")
        repeat(2) { alice.activates(colossus, target = "Forest") }
        playOut()
        expect { "Forest".counters(blaze) shouldBe 1 }
        alice.activates(colossus)
        val options = decision<Decision.Targets>().options
        assertTrue(target("Mountain") in options)
        assertFalse(target("Forest") in options)
        answer(Answer.Targets(listOf(target("Mountain"))))
        playOut()
        advanceTo(TurnStep.Draw, turn = 2)
        expect { bob.life shouldBe 19 }
    }

    /** Mordant and the mana for its ability, for Alice. */
    private fun Scenario.mordantReady() = alice.battlefield(mordant, "Swamp", "Swamp", "Swamp")
    private fun Scenario.mordantDestroys(victim: String) {
        alice.activates(mordant, target = victim)
        playOut()
    }

    // CR 608.2h, 111.3: the power and toughness it last had, counters included
    @Test
    fun mordantsVampireIsAsBigAsTheCreatureWas() = scenario {
        mordantReady()
        bob.battlefield(Plain.turtle, counters = listOf(p1p1 to 2))
        mordantDestroys(Plain.turtle)
        expect {
            bob.graveyard has Plain.turtle
            "Vampire Token".power shouldBe 3
            "Vampire Token".toughness shouldBe 6
            "Vampire Token".colors shouldBe listOf(Color.Black)
            "Vampire Token".subtypes shouldBe listOf(Subtype("Vampire"))
            "Vampire Token".controller shouldBe alice.id
        }
    }

    // CR 700.4, 111.7: a destroyed token was put into the graveyard, so it died; so did Mordant itself
    @Test
    fun mordantsVictimMayBeATokenOrItself() {
        scenario {
            mordantReady()
            bob.hand(recruit)
            bob.castsWithoutCosts(recruit)
            playOut()
            mordantDestroys("Soldier Token")
            assertEquals(0, tokens("Soldier Token").size)
            expect { "Vampire Token".power shouldBe 1 }
        }
        scenario {
            mordantReady()
            mordantDestroys(mordant)
            expect {
                alice.graveyard has mordant
                "Vampire Token".power shouldBe 5
            }
        }
    }

    // CR 614.6, 700.4: exiled or put into a library instead it was destroyed but didn't die; CR 702.12b, 701.19a: nor was one that stayed
    @Test
    fun mordantMakesNoVampireForACreatureThatDidntDie() {
        for ((victim, zone) in listOf(Plain.bear to Zone.Exile, chosen to Zone.Library, statue to Zone.Battlefield, troll to Zone.Battlefield)) scenario {
            mordantReady()
            bob.battlefield(victim)
            if (zone == Zone.Exile) bob.battlefield(hush)
            if (victim == troll) {
                bob.activatesWithoutCosts(troll)
                playOut()
            }
            mordantDestroys(victim)
            assertEquals(0, tokens("Vampire Token").size, victim)
            expect { victim.zone shouldBe zone }
        }
    }

    // CR 611.3a: one opponent with an empty hand is enough, her own doesn't count
    @Test
    fun hauntGrowsWhileAnOpponentsHandIsEmpty() = scenario(players = 3) {
        alice.battlefield(haunt)
        alice.hand(sip)
        bob.hand("Island")
        carol.library("Swamp")
        expect { haunt.power shouldBe 5 }
        alice.castsWithoutCosts(sip, target = "carol")
        playOut()
        expect {
            alice.hand.size shouldBe 0
            haunt.power shouldBe 2
            haunt.toughness shouldBe 2
        }
    }

    // CR 510.2, 603.2: 2 damage, then the discard empties Bob's hand
    @Test
    fun hauntGrowsAfterItsDamage() = scenario(players = 3) {
        alice.battlefield(haunt)
        bob.hand("Island")
        carol.hand("Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(haunt, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        playOut("Island")
        expect {
            bob.life shouldBe 18
            bob.graveyard has "Island"
            haunt.power shouldBe 5
        }
    }

    // CR 614.1a, 614.6: to the bottom of its owner's library, though Alice controls it, and it never died
    @Test
    fun chosenGoesToItsOwnersLibrary() = scenario {
        alice.battlefield(mourner)
        alice.hand(theft, Plain.doom, Plain.doom)
        bob.battlefield(chosen, Plain.bear)
        bob.library("Island", "Forest")
        alice.castsWithoutCosts(theft, target = chosen)
        playOut()
        alice.castsWithoutCosts(Plain.doom, target = chosen)
        playOut()
        expect {
            bob.library.names shouldBe listOf("Island", "Forest", chosen)
            alice.life shouldBe 20
        }
        alice.castsWithoutCosts(Plain.doom, target = Plain.bear)
        playOut()
        expect { alice.life shouldBe 21 }
    }

    // CR 401.4, 614.6: two destroyed at once, both on the bottom; the creature beside them dies
    @Test
    fun twoChosenDestroyedTogetherBothGoToTheBottom() = scenario {
        alice.battlefield(mourner)
        alice.hand(flood)
        bob.battlefield(chosen, chosen, Plain.bear)
        bob.library("Island")
        alice.castsWithoutCosts(flood)
        playOut()
        expect {
            bob.library.names shouldBe listOf("Island", chosen, chosen)
            bob.graveyard.names shouldBe listOf(Plain.bear)
            alice.life shouldBe 21
        }
    }
}
