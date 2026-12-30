package arcanum.engine.sets.ths

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.seal
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Chunk 10a of THS: haste and lifelink for all your creatures, an ability each Human has, a creature back for one turn, life for draws, enchantments
 * and devotion. */
class ThsChunk10aAbilitiesAndLifeScenariosTest {
    private val hammer = Cards.invent("Hammer of the Forge Father", "{1}{R}{R}", "Legendary Enchantment Artifact", """
        Creatures you control have haste.
        {2}{R}, {T}, Sacrifice a land: Create a 3/3 colorless Golem enchantment artifact creature token.
    """)
    private val warcaller = Cards.invent("Kragmoor Warcaller", "{3}{B}{R}", "Creature — Minotaur Warrior", """
        Minotaur creatures you control have haste.
        Whenever a Minotaur you control attacks, it gets +2/+0 until end of turn.
    """, "2/3")
    private val titan = Cards.invent("Titan of Undying Flame", "{5}{R}", "Creature — Giant",
        "Each Human creature you control has \"{R}, {T}: This creature deals 1 damage to any target.\"", "5/6")
    private val scourge = Cards.invent("Scourge of the Underworld's Lord", "{2}{B}{B}", "Legendary Enchantment Artifact", """
        Creatures you control have lifelink.
        {2}{B}{B}, {T}: Return target creature card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step. If it would leave the battlefield, exile it instead of putting it anywhere else. Activate only as a sorcery.
    """)
    private val chimera = Cards.invent("Dawnrim Chimera", "{2}{G}{U}", "Creature — Chimera", """
        Flash
        Flying, trample
        Whenever you draw a card, you gain 1 life.
    """, "3/2")
    private val elder = Cards.invent("Lagonna-Trail Elder", "{2}{W}", "Creature — Centaur Advisor",
        "When this creature enters, if you control an enchantment, you gain 3 life.", "3/2")
    private val disciple = Cards.invent("Disciple of the Green Huntress", "{2}{G}{G}", "Creature — Centaur Archer",
        "When this creature enters, you gain life equal to your devotion to green.", "3/3")
    private val harpy = Cards.invent("Bloodtithe Harpy", "{2}{B}", "Creature — Harpy", """
        Flying
        When this creature enters, each player loses 1 life.
    """, "2/1")

    private val bull = Cards.invent("Hollow-Horn Bull", "{1}{R}", "Creature — Minotaur", "", "2/3")
    private val stranger = Cards.invent("Labyrinth Bull", "{1}{R}", "Creature — Minotaur", "", "2/2")
    private val pilgrim = Cards.invent("Wayside Pilgrim", "{W}", "Creature — Human", "", "1/1")
    private val novice = Cards.invent("Wayside Novice", "{W}", "Creature — Human", "", "1/1")
    /** Two hybrid symbols, each both red and green (CR 107.4e, 700.5). */
    private val dryad = Cards.invent("Emberleaf Dryad", "{R/G}{R/G}", "Creature — Dryad", "", "2/2")
    private val study = Cards.invent("Plain Study", "{1}{U}", "Instant", "Draw two cards.")
    private val unweaving = Cards.invent("Plain Unweaving", "{W}", "Instant", "Destroy target enchantment.")
    private val current = Cards.invent("Homeward Current", "{U}", "Instant", "Return target creature to its owner's hand.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(8) { "Forest" }) }
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Hammer of the Forge Father

    // CR 702.10b, 111.4, 611.3a: the new Calf and the Golem just made attack at once; Bob's Ogre has no haste
    @Test
    fun theHammersGolemAttacksAtOnce() = scenario {
        turn(number = 3, active = alice)
        alice.battlefield(hammer, "Mountain", "Mountain", "Mountain", "Forest")
        alice.battlefield(calf, sick = true)
        bob.battlefield(ogre)
        alice.activates(hammer, choosing = listOf("Forest"))
        playOut()
        expect {
            alice.graveyard has "Forest"
            hammer.tapped shouldBe true
            "Golem Token".power shouldBe 3
            "Golem Token".toughness shouldBe 3
            "Golem Token".colors shouldBe emptyList()
            "Golem Token".types.toSet() shouldBe setOf(CardType.Enchantment, CardType.Artifact, CardType.Creature)
            ogre lacksKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, "Golem Token")
        fightOut()
        expect { bob.life shouldBe 15 }
    }

    // ---- Kragmoor Warcaller

    // CR 508.3a, 702.10b: each attacking Minotaur gets its own +2/+0, the Warcaller too, the Calf none; Bob's Minotaur has no haste; gone next turn
    @Test
    fun theWarcallerPumpsEachMinotaurThatAttacks() = scenario {
        libraries()
        turn(number = 3, active = alice)
        alice.battlefield(warcaller, bull, sick = true)
        alice.battlefield(calf)
        bob.battlefield(stranger)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(warcaller, bull, calf)
        resolveAll()
        expect {
            warcaller.power shouldBe 4
            warcaller.toughness shouldBe 3
            bull.power shouldBe 4
            calf.power shouldBe 2
            stranger lacksKeyword Keyword.Haste.kind
        }
        fightOut()
        expect { bob.life shouldBe 10 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            warcaller.power shouldBe 2
            bull.power shouldBe 2
        }
    }

    // ---- Titan of Undying Flame

    // CR 113.3b, 302.6: Alice's Humans have the ability, not the Titan or the Calf, nor Bob's Human; the one that came this turn can't pay {T}
    @Test
    fun onlyAlicesHumansHaveTheTitansFlame() = scenario {
        turn(number = 3, active = alice)
        alice.battlefield(titan, votary, calf, "Mountain")
        alice.battlefield(novice, sick = true)
        bob.battlefield(pilgrim)
        assertTrue(canActivate(alice, votary))
        for (other in listOf(titan, calf, novice)) assertFalse(canActivate(alice, other), other)
        expect {
            assertTrue(novice.view.characteristics!!.abilities.any { it.ability is Ability.Activated })
            assertTrue(pilgrim.view.characteristics!!.abilities.none { it.ability is Ability.Activated })
        }
    }

    // CR 113.7a: the ability on the Stack is independent of the Titan that gave it; its source is the Human
    @Test
    fun theFlameResolvesThoughTheTitanDies() = scenario {
        alice.battlefield(titan, votary, "Mountain")
        bob.hand(unmaking)
        alice.activates(votary, target = "bob")
        bob.castsWithoutCosts(unmaking, target = titan)
        resolveAll()
        expect {
            alice.graveyard has titan
            votary.tapped shouldBe true
            bob.life shouldBe 19
            log mentions "Shore Votary dealt 1 damage"
        }
        assertFalse(canActivate(alice, votary))
    }

    // ---- Scourge of the Underworld's Lord

    // CR 702.10b, 702.15b, 603.7b: only a creature card in Alice's own graveyard; the Ogre attacks at once with lifelink and is exiled at the end step
    @Test
    fun theScourgesOgreFightsForOneTurn() = scenario {
        turn(number = 3, active = alice)
        alice.battlefield(scourge, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(ogre, "Forest")
        bob.graveyard(calf)
        alice.activates(scourge)
        assertEquals(listOf(target(ogre)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(ogre))))
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        fightOut()
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 24
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.exile has ogre }
    }

    // CR 614.1a, 614.6: destroyed or returned to hand, it is exiled instead
    @Test
    fun theScourgesOgreIsExiledWhereverItWouldGo() {
        for (removal in listOf(unmaking, current)) scenario {
            alice.battlefield(scourge)
            alice.graveyard(ogre)
            bob.hand(removal)
            alice.activatesWithoutCosts(scourge, target = ogre)
            resolveAll()
            expect { alice.battlefield has ogre }
            bob.castsWithoutCosts(removal, target = ogre)
            resolveAll()
            expect {
                bob.graveyard has removal
                alice.exile has ogre
                alice.graveyard lacks ogre
                alice.hand lacks ogre
            }
        }
    }

    // CR 611.2a, 603.7e: what the ability did goes on without the Scourge: the haste stays and the exile comes; its own lifelink ends with it (CR 611.3b)
    @Test
    fun theOgreKeepsItsHasteAndItsFateWithoutTheScourge() = scenario {
        alice.battlefield(scourge)
        alice.graveyard(ogre)
        alice.activatesWithoutCosts(scourge, target = ogre)
        resolveAll()
        expect { ogre hasKeyword Keyword.Lifelink.kind }
        move(scourge, Zone.Graveyard)
        expect {
            ogre lacksKeyword Keyword.Lifelink.kind
            ogre hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.exile has ogre }
    }

    // CR 602.5d: in Alice's own main phase with an empty Stack, not over a spell nor in Bob's turn
    @Test
    fun theScourgeIsUsedOnlyAsASorcery() {
        scenario {
            alice.battlefield(scourge, "Swamp", "Swamp", "Swamp", "Swamp", "Island", "Island")
            alice.graveyard(ogre)
            alice.hand(study)
            assertTrue(canActivate(alice, scourge))
            alice.casts(study, paying = listOf("Island", "Island"))
            assertEquals(alice.id, state.priority.holder)
            assertFalse(canActivate(alice, scourge))
        }
        scenario {
            alice.battlefield(scourge, "Swamp", "Swamp", "Swamp", "Swamp")
            alice.graveyard(ogre)
            turn(number = 2, active = bob, priority = alice)
            assertFalse(canActivate(alice, scourge))
        }
    }

    // ---- Dawnrim Chimera

    // CR 121.2, 603.2c: two cards drawn are two triggers; Bob's draws none
    @Test
    fun theChimeraGainsLifeForEachCardAliceDraws() = scenario {
        libraries()
        alice.battlefield(chimera)
        alice.hand(study)
        bob.hand(study)
        bob.castsWithoutCosts(study)
        resolveAll()
        expect {
            bob.hand.size shouldBe 2
            alice.life shouldBe 20
        }
        alice.castsWithoutCosts(study)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            alice.life shouldBe 22
            bob.life shouldBe 20
        }
    }

    // ---- Lagonna-Trail Elder

    // CR 603.4: Bob's enchantment doesn't make it trigger; Alice's does, and must still be there as the trigger resolves
    @Test
    fun theElderNeedsAnEnchantmentTwice() {
        scenario {
            alice.hand(elder)
            bob.battlefield(seal)
            alice.castsWithoutCosts(elder)
            resolve()
            expect {
                stack.isEmpty()
                alice.battlefield has elder
            }
        }
        for ((destroyed, life) in listOf(false to 23, true to 20)) scenario {
            alice.battlefield(seal)
            alice.hand(elder)
            bob.hand(unweaving)
            alice.castsWithoutCosts(elder)
            resolve()
            assertEquals(1, state.stack.size)
            if (destroyed) bob.castsWithoutCosts(unweaving, target = seal)
            playOut()
            expect { alice.life shouldBe life }
        }
    }

    // ---- Disciple of the Green Huntress

    // CR 700.5, 608.2h: its own two symbols, the Calf's one and the Dryad's two hybrid ones, not Bob's; without the Disciple only the other three
    @Test
    fun theDisciplesLifeIsTheDevotionAtResolution() {
        for ((killed, life) in listOf(false to 25, true to 23)) scenario {
            alice.battlefield(calf, dryad)
            alice.hand(disciple)
            bob.battlefield(calf)
            bob.hand(unmaking)
            alice.castsWithoutCosts(disciple)
            resolve()
            if (killed) bob.castsWithoutCosts(unmaking, target = disciple)
            playOut()
            expect {
                alice.life shouldBe life
                bob.life shouldBe 20
            }
        }
    }

    // ---- Bloodtithe Harpy

    // CR 119.3: its controller too
    @Test
    fun theHarpyBleedsEveryPlayer() = scenario(players = 3) {
        alice.hand(harpy)
        alice.castsWithoutCosts(harpy)
        resolveAll()
        expect { for (p in listOf(alice, bob, carol)) p.life shouldBe 19 }
    }
}
