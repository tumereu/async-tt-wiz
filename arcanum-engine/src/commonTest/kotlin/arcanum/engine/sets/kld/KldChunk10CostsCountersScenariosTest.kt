package arcanum.engine.sets.kld

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.payYes
import arcanum.engine.sets.dft.yes
import arcanum.engine.sets.eoe.pay
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Kaladesh chunk 10 in play: Equipment, additional costs, attack and block restrictions, a free cast from the graveyard, cost changes and
 * counterspells. The invented names carry the oracle text of the chunk's cards.
 */
class KldChunk10CostsCountersScenariosTest {
    private val monocle = Cards.invent("Tinkerer's Monocle", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+2.
        Whenever an Artificer you control enters, you may attach this Equipment to it.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val bracer = Cards.invent("Cinderplate Bracer", "{2}", "Artifact — Equipment", """
        Equipped creature gets +2/+0.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val gathering = Cards.invent("Purging Gathering", "{1}{R}", "Sorcery", """
        As an additional cost to cast this spell, discard two cards.
        Draw three cards.
    """)
    private val flourish = Cards.invent("Vanishing Flourish", "{1}{U}{U}", "Instant", """
        As an additional cost to cast this spell, return a permanent you control to its owner's hand.
        Counter target spell.
    """)
    private val cull = Cards.invent("Cull the Contenders", "{4}{B}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice X creatures.
        Destroy X target creatures.
    """)
    private val sabotage = Cards.invent("Volatile Sabotage", "{2}{R}{R}", "Instant", """
        As an additional cost to cast this spell, sacrifice an artifact.
        Volatile Sabotage deals 3 damage to each creature.
    """)
    private val inquiry = Cards.invent("Ghoulish Inquiry", "{1}{B}{B}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice an artifact or creature.
        Draw cards equal to the mana value of the sacrificed permanent.
    """)
    private val whale = Cards.invent("Broad-Finned Cloudwhale", "{2}{U}{U}", "Creature — Whale", """
        Flying
        This creature can block only creatures with flying.
    """, "4/3")
    private val hyena = Cards.invent("Steadfast Hyena", "{1}{W}", "Creature — Hyena", """
        Vigilance
        This creature can't attack alone.
    """, "3/2")
    private val swarm = Cards.invent("Fretsaw Swarm", "{1}{B}", "Creature — Insect", """
        This creature can't block.
        At the beginning of your upkeep, put a +1/+1 counter on this creature and you lose 1 life.
    """, "1/1")
    private val forager = Cards.invent("Slagpile Forager", "{2}", "Artifact Creature — Construct", """
        This creature can't block.
        {1}{B}, Exile another creature card from your graveyard: Return this card from your graveyard to the battlefield.
    """, "3/2")
    private val reclaimer = Cards.invent("Tidal Reclaimer Engine", "{4}{U}{U}", "Artifact Creature — Construct", """
        Flash
        When this creature enters, you may cast target instant card from your graveyard without paying its mana cost. If that spell would be put into your graveyard, exile it instead.
    """, "5/6")
    private val overseer = Cards.invent("Workshop Overseer", "{3}", "Artifact Creature — Construct",
        "Artifact spells you cast cost {1} less to cast.", "3/2")
    private val titan = Cards.invent("Forgeheap Titan", "{11}", "Artifact Creature — Construct", """
        This spell costs {X} less to cast, where X is the total mana value of noncreature artifacts you control.
        Sacrifice two artifacts: Return this card from your graveyard to your hand.
    """, "10/10")
    private val rebuke = Cards.invent("Solemn Rebuke of Gears", "{U}", "Instant", "Counter target colorless spell.")
    private val snub = Cards.invent("Radical Snub", "{1}{U}", "Instant", "Counter target nonartifact spell unless its controller pays {2}.")

    private val apprentice = Cards.invent("Kld10 Apprentice", "{U}", "Creature — Human Artificer", "", "1/1")
    private val servoMaker = Cards.invent("Kld10 Servo Pattern", "{W}", "Sorcery", "Create a 1/1 colorless Servo artifact creature token.")
    private val hydra = Cards.invent("Kld10 Coil Hydra", "{X}{G}{G}", "Creature — Hydra", "This creature enters with X +1/+1 counters on it.", "0/0")
    private val relic = Cards.invent("Kld10 Brass Relic", "{6}", "Artifact")
    private val oreCell = Cards.invent("Kld10 Ore Cell", "{4}", "Artifact", "{T}, Sacrifice this artifact: Add {C}{C}{C}.")
    private val blueRelic = Cards.invent("Kld10 Azure Relic", "{2}{U}", "Artifact")
    private val paleSpark = Cards.invent("Kld10 Pale Spark", "{R}", "Instant", """
        Devoid
        Kld10 Pale Spark deals 1 damage to any target.
    """)

    private fun ScenarioPlayer.lands(land: String, count: Int) = battlefield(*Array(count) { land })
    private fun Scenario.tappedCount(player: ScenarioPlayer): Int =
        view().objects.values.count { it.controller == player.id && it.obj?.zone == Zone.Battlefield && it.obj?.tapped == true }
    private fun Scenario.castable(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Cast && it.card == card(name) }
    private fun Scenario.activatable(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Equipment

    // CR 603.6a, 701.3a: the Equipment moves from the Bear to the Artificer
    @Test
    fun monocleMovesToAnEnteringArtificer() = scenario {
        alice.battlefield("Island", monocle, Plain.bear)
        attach(monocle, Plain.bear)
        alice.hand(apprentice)
        expect { Plain.bear.toughness shouldBe 4 }
        alice.casts(apprentice)
        resolveAll()
        yes()
        expect {
            apprentice.power shouldBe 2
            apprentice.toughness shouldBe 3
            Plain.bear.power shouldBe 2
            Plain.bear.toughness shouldBe 2
        }
    }

    // CR 603.5: "you may"
    @Test
    fun monocleMayStay() = scenario {
        alice.battlefield("Island", monocle, Plain.bear)
        attach(monocle, Plain.bear)
        alice.hand(apprentice)
        alice.casts(apprentice)
        resolveAll()
        yes(false)
        expect {
            apprentice.toughness shouldBe 1
            Plain.bear.toughness shouldBe 4
        }
    }

    // CR 603.2: an opponent's Artificer doesn't trigger it
    @Test
    fun monocleIgnoresAnOpponentsArtificer() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(monocle, Plain.bear)
        attach(monocle, Plain.bear)
        carol.battlefield("Island")
        carol.hand(apprentice)
        carol.casts(apprentice)
        allPass()
        expect {
            apprentice.zone shouldBe Zone.Battlefield
            stack.isEmpty()
            apprentice.toughness shouldBe 1
        }
    }

    // CR 701.3b: the Artificer died before the trigger resolved, so the Equipment doesn't move
    @Test
    fun monocleStaysWhenTheArtificerIsGone() = scenario {
        alice.battlefield("Island", monocle, Plain.bear)
        attach(monocle, Plain.bear)
        alice.hand(apprentice)
        bob.battlefield("Mountain")
        bob.hand(Plain.shock)
        alice.casts(apprentice)
        allPass()
        alice.passes()
        bob.casts(Plain.shock, target = apprentice)
        resolveAll()
        if (pending is Decision.May) yes()
        expect {
            apprentice.zone shouldBe Zone.Graveyard
            monocle.zone shouldBe Zone.Battlefield
            Plain.bear.toughness shouldBe 4
        }
    }

    // CR 301.5a, 702.6a: only a creature you control, and the bonus goes with the Equipment
    @Test
    fun bracerMovesBetweenYourCreatures() = scenario {
        alice.lands("Mountain", 4)
        alice.battlefield(bracer, Plain.bear, Plain.elf)
        bob.battlefield(Plain.ogre)
        alice.activates(bracer, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 4
            Plain.bear.toughness shouldBe 2
        }
        alice.activates(bracer, target = Plain.elf)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 2
            Plain.elf.power shouldBe 3
        }
    }

    // ---- Additional costs

    // CR 601.2h: the two cards are discarded as it's cast, before it resolves
    @Test
    fun gatheringDiscardsTwoThenDrawsThree() = scenario {
        alice.lands("Mountain", 2)
        alice.hand(gathering, Plain.bear, Plain.elf, Plain.ogre)
        alice.library("Island", "Swamp", "Forest", "Plains")
        alice.casts(gathering, choosing = listOf(Plain.bear, Plain.elf))
        expect {
            alice.graveyard has Plain.bear
            alice.graveyard has Plain.elf
            gathering.zone shouldBe Zone.Stack
        }
        resolveAll()
        expect {
            alice.hand.size shouldBe 4
            alice.hand has Plain.ogre
            alice.library.size shouldBe 1
        }
    }

    // CR 601.2h: partial payments aren't allowed, and the spell itself is no longer in hand (CR 601.2a)
    @Test
    fun gatheringNeedsTwoOtherCards() = scenario {
        alice.lands("Mountain", 2)
        alice.hand(gathering, Plain.bear)
        alice.library("Island", "Swamp", "Forest", "Plains")
        assertFalse(castable(alice, gathering))
    }

    // CR 601.2g-h: a land tapped for the spell's mana may be the permanent returned
    @Test
    fun flourishReturnsALandThatPaidForIt() = scenario {
        turn(number = 2, active = bob)
        alice.lands("Island", 3)
        alice.hand(flourish)
        bob.lands("Forest", 2)
        bob.hand(Plain.bear)
        bob.casts(Plain.bear)
        bob.passes()
        assertTrue(castable(alice, flourish))
        alice.casts(flourish, target = Plain.bear, choosing = listOf("Island"))
        expect {
            alice.hand has "Island"
            alice.battlefield.size shouldBe 2
        }
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            alice.graveyard has flourish
        }
    }

    // CR 400.3: a permanent you control goes to its owner's hand
    @Test
    fun flourishReturnsATakenCreatureToItsOwner() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.lands("Island", 3)
        carol.battlefield(Plain.ogre)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(Plain.ogre), duration = Duration.Indefinitely)
        alice.hand(flourish)
        bob.lands("Forest", 2)
        bob.hand(Plain.bear)
        bob.casts(Plain.bear)
        bob.passes()
        carol.passes()
        alice.casts(flourish, target = Plain.bear, choosing = listOf(Plain.ogre))
        expect { carol.hand has Plain.ogre }
        resolveAll()
        expect {
            bob.graveyard has Plain.bear
            alice.battlefield.size shouldBe 3
        }
    }

    // CR 601.2b-c: X = 2 is announced once for the sacrifice and the targets, among all players' creatures
    @Test
    fun cullTradesTwoCreaturesForTwo() = scenario(players = 3) {
        alice.lands("Swamp", 5)
        alice.battlefield(Plain.elf, Plain.bear, Plain.turtle)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.giant, Plain.dragon)
        alice.hand(cull)
        alice.casts(cull, x = 2, targets = listOf(Plain.ogre, Plain.dragon), choosing = listOf(Plain.elf, Plain.bear))
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            Plain.bear.zone shouldBe Zone.Graveyard
        }
        resolveAll()
        expect {
            Plain.ogre.zone shouldBe Zone.Graveyard
            Plain.dragon.zone shouldBe Zone.Graveyard
            Plain.giant.zone shouldBe Zone.Battlefield
            Plain.turtle.zone shouldBe Zone.Battlefield
        }
    }

    // CR 601.2c, 601.2h, 608.2b: targets are chosen before costs are paid, so a targeted creature may be sacrificed; the other is destroyed
    @Test
    fun cullMayTargetACreatureItSacrifices() = scenario {
        alice.lands("Swamp", 5)
        alice.battlefield(Plain.elf, Plain.bear, Plain.turtle)
        bob.battlefield(Plain.ogre)
        alice.hand(cull)
        alice.casts(cull, x = 2, targets = listOf(Plain.elf, Plain.ogre), choosing = listOf(Plain.elf, Plain.bear))
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Graveyard
            Plain.turtle.zone shouldBe Zone.Battlefield
        }
    }

    // CR 601.2h: X can't be more than the creatures Alice can sacrifice, however many could be targeted
    @Test
    fun cullsXIsLimitedByTheSacrifice() = scenario {
        alice.lands("Swamp", 5)
        alice.battlefield(Plain.elf)
        bob.battlefield(Plain.ogre, Plain.giant)
        alice.hand(cull)
        assertFails { alice.casts(cull, x = 2, targets = listOf(Plain.ogre, Plain.giant), choosing = listOf(Plain.elf)) }
    }

    // CR 107.3a: X may be 0, then nothing is sacrificed or destroyed
    @Test
    fun cullForZeroDoesNothing() = scenario {
        alice.lands("Swamp", 5)
        alice.battlefield(Plain.elf)
        bob.battlefield(Plain.ogre)
        alice.hand(cull)
        alice.casts(cull, x = 0)
        resolveAll()
        expect {
            cull.zone shouldBe Zone.Graveyard
            Plain.elf.zone shouldBe Zone.Battlefield
            Plain.ogre.zone shouldBe Zone.Battlefield
        }
    }

    // CR 601.2h, 120.3: an artifact creature may be sacrificed; the damage reaches every player's creatures, the caster's too
    @Test
    fun sabotageBurnsEachCreature() = scenario(players = 3) {
        alice.lands("Mountain", 4)
        alice.battlefield(Plain.golem, Plain.idol, Plain.bear)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.giant)
        alice.hand(sabotage)
        alice.casts(sabotage, choosing = listOf(Plain.golem))
        expect { Plain.golem.zone shouldBe Zone.Graveyard }
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Graveyard
            Plain.giant.view.obj?.damage shouldBe 3
            Plain.idol.zone shouldBe Zone.Battlefield
            carol.life shouldBe 20
        }
    }

    // CR 601.2h: an opponent's artifact can't be sacrificed (CR 701.21a)
    @Test
    fun sabotageNeedsAnArtifactOfYours() = scenario {
        alice.lands("Mountain", 4)
        bob.battlefield(Plain.idol)
        alice.hand(sabotage)
        assertFalse(castable(alice, sabotage))
    }

    // CR 202.3, 608.2h
    @Test
    fun inquiryDrawsTheManaValue() = scenario {
        alice.lands("Swamp", 3)
        alice.battlefield(Plain.golem, Plain.elf)
        alice.hand(inquiry)
        alice.library("Island", "Island", "Island", "Island")
        alice.casts(inquiry, choosing = listOf(Plain.golem))
        resolveAll()
        expect {
            alice.hand.size shouldBe 3
            Plain.elf.zone shouldBe Zone.Battlefield
        }
    }

    // CR 202.3e: X was 0 on the battlefield, whatever was paid for it
    @Test
    fun inquiryCountsXAsZero() = scenario {
        alice.lands("Swamp", 3)
        alice.battlefield(hydra, counters = listOf(Plain.p1p1 to 4))
        alice.hand(inquiry)
        alice.library("Island", "Island", "Island", "Island")
        alice.casts(inquiry)
        resolveAll()
        expect {
            hydra.zone shouldBe Zone.Graveyard
            alice.hand.size shouldBe 2
        }
    }

    // CR 202.3a: a token with no mana cost has mana value 0
    @Test
    fun inquiryDrawsNothingForAToken() = scenario {
        alice.lands("Swamp", 3)
        alice.battlefield("Plains")
        alice.hand(servoMaker, inquiry)
        alice.library("Island", "Island")
        alice.casts(servoMaker, paying = listOf("Plains"))
        resolveAll()
        alice.casts(inquiry)
        resolveAll()
        expect {
            alice.battlefield lacks "Servo Token"
            inquiry.zone shouldBe Zone.Graveyard
            alice.hand.isEmpty()
        }
    }

    // ---- Attack and block restrictions

    // CR 509.1b
    @Test
    fun whaleBlocksOnlyFlyers() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(whale)
        bob.battlefield(Plain.bear, Plain.flyer)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.bear, Plain.flyer)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { alice.blocks(whale to Plain.bear) }
        alice.blocks(whale to Plain.flyer)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            Plain.flyer.zone shouldBe Zone.Graveyard
            alice.life shouldBe 18
        }
    }

    // CR 506.5: alone means the only creature declared as an attacker; attackers of two different players aren't alone (CR 508.1c)
    @Test
    fun hyenaAttacksBesideAnAttackerOfAnotherPlayer() = scenario(players = 3) {
        alice.battlefield(hyena, Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(hyena) }
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(hyena), TargetRef.Player(bob.id)), Attack(card(Plain.bear), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.EndOfCombat)
        expect {
            hyena.tapped shouldBe false
            Plain.bear.tapped shouldBe true
            bob.life shouldBe 17
            carol.life shouldBe 18
        }
    }

    // CR 503.1a, 603.2: only its controller's upkeep, and only that player loses life
    @Test
    fun swarmGrowsInItsControllersUpkeep() = scenario(players = 3) {
        alice.battlefield(swarm)
        listOf(alice, bob, carol).forEach { it.library("Island", "Island", "Island") }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect {
            swarm.power shouldBe 1
            alice.life shouldBe 20
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            swarm.power shouldBe 2
            swarm.toughness shouldBe 2
            alice.life shouldBe 19
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 509.1b
    @Test
    fun swarmCantBlock() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(swarm, Plain.elf)
        bob.battlefield(Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { alice.blocks(swarm to Plain.bear) }
        alice.blocks(Plain.elf to Plain.bear)
    }

    // ---- The graveyard

    // CR 113.6m: the ability works only from the graveyard
    @Test
    fun foragerOnTheBattlefieldHasNothingToActivate() = scenario {
        alice.lands("Swamp", 2)
        alice.battlefield(forager)
        alice.graveyard(Plain.bear)
        assertFalse(activatable(alice, forager))
    }

    // CR 602.2b, 601.2h: "another creature card": it can't pay with itself, nor with a card in another graveyard
    @Test
    fun foragerNeedsAnotherCreatureCardOfYours() = scenario {
        alice.lands("Swamp", 2)
        alice.graveyard(forager, Plain.shock)
        bob.graveyard(Plain.bear)
        assertFalse(activatable(alice, forager))
    }

    // CR 113.6m, 602.2b
    @Test
    fun foragerReturnsForACreatureCard() = scenario {
        alice.lands("Swamp", 2)
        alice.graveyard(forager, Plain.bear, Plain.elf)
        assertTrue(activatable(alice, forager))
        alice.activates(forager, choosing = listOf(Plain.bear))
        expect { Plain.bear.zone shouldBe Zone.Exile }
        resolveAll()
        expect {
            alice.battlefield has forager
            Plain.elf.zone shouldBe Zone.Graveyard
        }
    }

    // CR 608.2g, 118.9, 614.1a: cast with the trigger's resolution on another player's turn; it counters the spell below and is exiled
    @Test
    fun reclaimerCastsACounterspellFromTheGraveyard() = scenario {
        turn(number = 2, active = bob)
        alice.lands("Island", 6)
        alice.hand(reclaimer)
        alice.graveyard(Plain.counterspell)
        bob.lands("Forest", 2)
        bob.hand(Plain.bear)
        bob.casts(Plain.bear)
        bob.passes()
        alice.casts(reclaimer)
        allPass()
        while (pending == null) allPass()
        may(true)
        if (pending is Decision.Targets) targets(Plain.bear)
        resolveAll()
        expect {
            reclaimer.zone shouldBe Zone.Battlefield
            bob.graveyard has Plain.bear
            alice.exile has Plain.counterspell
        }
    }

    // CR 118.9d: a spell cast without paying its mana cost still has its additional cost
    @Test
    fun reclaimersFreeSpellStillNeedsItsAdditionalCost() = scenario {
        alice.lands("Island", 6)
        alice.battlefield(Plain.idol, Plain.ogre)
        alice.hand(reclaimer)
        alice.graveyard(sabotage)
        alice.casts(reclaimer)
        resolveAll()
        may(true)
        alice.chooses(Plain.idol)
        resolveAll()
        expect {
            Plain.idol.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Graveyard
            reclaimer.view.obj?.damage shouldBe 3
            alice.exile has sabotage
        }
    }

    // CR 701.6a, 614.1a: countered, the spell would go to the graveyard too, so it's exiled
    @Test
    fun reclaimersCounteredSpellIsExiled() = scenario {
        alice.lands("Island", 6)
        alice.hand(reclaimer)
        alice.graveyard(Plain.heal)
        bob.lands("Island", 2)
        bob.hand(Plain.counterspell)
        alice.casts(reclaimer)
        resolveAll()
        may(true)
        alice.passes()
        bob.casts(Plain.counterspell, target = Plain.heal)
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.exile has Plain.heal
            bob.graveyard has Plain.counterspell
        }
    }

    // CR 603.3d, 115.1: instant cards in its controller's graveyard only; "you may", so the card can stay there
    @Test
    fun reclaimerTargetsOwnInstantsAndMayLeaveThem() = scenario(players = 3) {
        alice.lands("Island", 6)
        alice.hand(reclaimer)
        alice.graveyard(Plain.heal, Plain.growth, Plain.study, Plain.bear)
        carol.graveyard(Plain.shock)
        alice.casts(reclaimer)
        resolveAll()
        assertEquals(setOf(target(Plain.heal), target(Plain.growth)), decision<Decision.Targets>().options.toSet())
        targets(Plain.heal)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.graveyard has Plain.heal
        }
    }

    // ---- Cost changes

    // CR 601.2f, 118.7c: each Overseer takes {1} off an artifact spell's generic mana, never its blue mana, and nothing off other spells
    @Test
    fun overseersReduceOnlyGenericManaOfArtifactSpells() = scenario {
        alice.lands("Island", 6)
        alice.battlefield(overseer, overseer, overseer)
        alice.hand(blueRelic, Plain.turtle)
        alice.casts(blueRelic)
        resolveAll()
        assertEquals(1, tappedCount(alice))
        alice.casts(Plain.turtle)
        resolveAll()
        assertEquals(3, tappedCount(alice))
        expect {
            alice.battlefield has blueRelic
            alice.battlefield has Plain.turtle
        }
    }

    // CR 109.5: "you cast": an opponent pays the full cost
    @Test
    fun overseerDoesntHelpAnOpponent() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(overseer)
        carol.lands("Island", 3)
        carol.hand(Plain.golem)
        carol.casts(Plain.golem)
        resolveAll()
        assertEquals(3, tappedCount(carol))
    }

    // CR 601.2f, 202.3: 2 + 6 for Alice's Idol and Relic; the artifact creature and Bob's Relic don't count
    @Test
    fun titanCountsYourNoncreatureArtifacts() = scenario {
        alice.lands("Island", 5)
        alice.battlefield(Plain.idol, relic, Plain.golem)
        bob.battlefield(blueRelic)
        alice.hand(titan)
        alice.casts(titan)
        resolveAll()
        assertEquals(3, tappedCount(alice))
        expect { alice.battlefield has titan }
    }

    // CR 601.2f-g: the total cost is locked in before mana abilities, so an artifact sacrificed for mana still counts: {11} less 10
    @Test
    fun titanCountsAnArtifactSacrificedToPayForIt() = scenario {
        alice.battlefield(oreCell, relic)
        alice.hand(titan)
        assertTrue(castable(alice, titan))
        alice.casts(titan)
        resolveAll()
        expect {
            oreCell.zone shouldBe Zone.Graveyard
            alice.battlefield has titan
        }
    }

    // CR 113.6m, 602.2b: two artifacts of any kind, from the graveyard
    @Test
    fun titanReturnsForTwoArtifacts() = scenario {
        alice.battlefield(Plain.idol, Plain.golem, relic)
        alice.graveyard(titan)
        alice.activates(titan, choosing = listOf(Plain.idol, Plain.golem))
        expect {
            Plain.idol.zone shouldBe Zone.Graveyard
            Plain.golem.zone shouldBe Zone.Graveyard
        }
        resolveAll()
        expect {
            alice.hand has titan
            relic.zone shouldBe Zone.Battlefield
        }
    }

    // CR 113.6m: on the battlefield, it can't be activated, though Alice has the artifacts
    @Test
    fun titanOnTheBattlefieldHasNothingToActivate() = scenario {
        alice.battlefield(titan, Plain.idol, Plain.golem)
        assertFalse(activatable(alice, titan))
    }

    // ---- Counterspells

    // CR 105.2c, 702.114a: an artifact spell with no colored mana and a devoid spell are colorless; the red and the blue one aren't
    @Test
    fun rebukeTargetsColorlessSpells() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Island")
        alice.hand(rebuke)
        bob.lands("Mountain", 5)
        bob.hand(Plain.golem, paleSpark, Plain.shock)
        bob.casts(Plain.golem)
        bob.casts(paleSpark, target = "alice")
        bob.casts(Plain.shock, target = "alice")
        bob.passes()
        perform(Input.Cast(alice.id, card(rebuke)))
        assertEquals(setOf(target(Plain.golem), target(paleSpark)), decision<Decision.Targets>().options.toSet())
        targets(Plain.golem)
        pay()
        expect {
            bob.graveyard has Plain.golem
            alice.life shouldBe 17
        }
    }

    // CR 105.2: a blue artifact spell isn't colorless
    @Test
    fun rebukeCantCounterABlueArtifact() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Island")
        alice.hand(rebuke)
        bob.lands("Island", 3)
        bob.hand(blueRelic)
        bob.casts(blueRelic)
        bob.passes()
        assertFalse(castable(alice, rebuke))
    }

    /** Carol casts a Bear with [lands] Forests and Alice answers with the Snub, up to its resolution. */
    private fun Scenario.snubTheBear(lands: Int) {
        turn(number = 3, active = carol)
        alice.lands("Island", 2)
        alice.hand(snub)
        bob.lands("Island", 4)
        carol.lands("Forest", lands)
        carol.hand(Plain.bear)
        carol.casts(Plain.bear)
        carol.passes()
        alice.casts(snub, target = Plain.bear)
        resolveAll()
    }

    // CR 118.12a: the spell's controller is asked, no one else
    @Test
    fun snubLetsThroughASpellPaidFor() = scenario(players = 3) {
        snubTheBear(lands = 4)
        assertEquals(carol.id, decision<Decision.May>().player)
        payYes()
        assertEquals(4, tappedCount(carol))
        expect { carol.battlefield has Plain.bear }
    }

    // CR 118.12a
    @Test
    fun snubCountersASpellNotPaidFor() = scenario(players = 3) {
        snubTheBear(lands = 4)
        yes(false)
        expect { carol.graveyard has Plain.bear }
        assertEquals(2, tappedCount(carol))
    }

    // CR 118.3: a player who can't pay {2} can't choose to
    @Test
    fun snubCountersASpellItsControllerCantPayFor() = scenario(players = 3) {
        snubTheBear(lands = 3)
        (pending as? Decision.May)?.let {
            assertFalse(it.payable)
            yes(false)
        }
        expect { carol.graveyard has Plain.bear }
        assertEquals(2, tappedCount(carol))
    }

    // CR 115.1: an artifact creature spell is an artifact spell
    @Test
    fun snubCantTargetAnArtifactCreatureSpell() = scenario {
        turn(number = 2, active = bob)
        alice.lands("Island", 2)
        alice.hand(snub)
        bob.lands("Island", 3)
        bob.hand(Plain.golem)
        bob.casts(Plain.golem)
        bob.passes()
        assertFalse(castable(alice, snub))
    }
}
