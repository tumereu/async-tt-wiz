package arcanum.engine.sets.kld

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.choose
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Kaladesh chunk 07 in play: Vehicles crewed (CR 301.7, 702.122) to attack and block, with their triggers, mana ability and evasion. The
 * invented names carry the oracle text of Ballista Charger, Cultivator's Caravan, Demolition Stomper, Fleetwheel Cruiser, Renegade
 * Freighter, Skysovereign, Consul Flagship and Smuggler's Copter.
 */
class KldChunk07CrewScenariosTest {
    private val charger = Cards.invent("Ramshot Charger", "{5}", "Artifact — Vehicle", """
        Whenever this Vehicle attacks, it deals 1 damage to any target.
        Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle becomes an artifact creature until end of turn.)
    """, "6/6")
    private val caravan = Cards.invent("Seedkeeper's Caravan", "{3}", "Artifact — Vehicle", """
        {T}: Add one mana of any color.
        Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle becomes an artifact creature until end of turn.)
    """, "5/5")
    private val stomper = Cards.invent("Wreckyard Stomper", "{6}", "Artifact — Vehicle", """
        This Vehicle can't be blocked by creatures with power 2 or less.
        Crew 5 (Tap any number of creatures you control with total power 5 or more: This Vehicle becomes an artifact creature until end of turn.)
    """, "10/7")
    private val cruiser = Cards.invent("Spokefire Cruiser", "{4}", "Artifact — Vehicle", """
        Trample, haste
        When this Vehicle enters, it becomes an artifact creature until end of turn.
        Crew 2 (Tap any number of creatures you control with total power 2 or more: This Vehicle becomes an artifact creature until end of turn.)
    """, "5/3")
    private val freighter = Cards.invent("Outlaw Freighter", "{3}", "Artifact — Vehicle", """
        Whenever this Vehicle attacks, it gets +1/+1 and gains trample until end of turn.
        Crew 2 (Tap any number of creatures you control with total power 2 or more: This Vehicle becomes an artifact creature until end of turn.)
    """, "4/3")
    private val flagship = Cards.invent("Cloudregent, Guild Flagship", "{5}", "Legendary Artifact — Vehicle", """
        Flying
        Whenever Cloudregent enters or attacks, it deals 3 damage to target creature or planeswalker an opponent controls.
        Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle becomes an artifact creature until end of turn.)
    """, "6/5")
    private val rotor = Cards.invent("Contrabandist's Rotor", "{2}", "Artifact — Vehicle", """
        Flying
        Whenever this Vehicle attacks or blocks, you may draw a card. If you do, discard a card.
        Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)
    """, "3/3")

    private val vehicleOnly = listOf(CardType.Artifact)
    private val artifactCreature = listOf(CardType.Artifact, CardType.Creature)

    /** Alice's [vehicle] is crewed by [crew] with its [ability]th activated ability. */
    private fun Scenario.crewed(vehicle: String, vararg crew: String, ability: Int = 0) {
        alice.activates(vehicle, ability = ability, choosing = crew.toList())
        resolveAll()
    }

    // CR 301.7a, 508.1a: only a creature attacks; CR 508.3a: the trigger deals its damage before blocks
    @Test
    fun chargerShootsAsItAttacks() = scenario {
        alice.battlefield(charger, Plain.ogre)
        bob.battlefield(Plain.elf, Plain.bear)
        crewed(charger, Plain.ogre)
        expect {
            charger.types shouldBe artifactCreature
            Plain.ogre.tapped shouldBe true
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(charger)
        targets(Plain.elf)
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            bob.life shouldBe 20
        }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 14 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { charger.types shouldBe vehicleOnly }
    }

    // CR 702.122a: a Vehicle nobody crewed isn't a creature and can't attack
    @Test
    fun chargerNotCrewedCantAttack() = scenario {
        alice.battlefield(charger, Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(charger) }
    }

    // CR 302.6: the summoning sickness rule is about creatures: the Caravan taps for mana the turn it comes
    @Test
    fun caravanTapsForManaAtOnce() = scenario {
        alice.battlefield(caravan, sick = true)
        alice.activates(caravan, ability = 0, color = Color.Blue)
        expect {
            caravan.tapped shouldBe true
            alice.pool.size shouldBe 1
        }
    }

    // CR 302.6: crewed that turn it is a creature, and its {T} ability can't be activated
    @Test
    fun caravanCrewedTheTurnItCameCantTapForMana() = scenario {
        alice.battlefield(caravan, sick = true)
        alice.battlefield(Plain.ogre)
        crewed(caravan, Plain.ogre, ability = 1)
        expect { caravan.types shouldBe artifactCreature }
        assertFails { alice.activates(caravan, ability = 0, color = Color.Blue) }
    }

    // CR 509.1b: a creature with power 2 or less can't block it, one with power 3 can
    @Test
    fun stomperIsBlockedOnlyByPowerThreeOrMore() = scenario {
        alice.battlefield(stomper, Plain.giant)
        bob.battlefield(Plain.bear, Plain.ogre)
        crewed(stomper, Plain.giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(stomper)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(Plain.bear to stomper) }
        bob.blocks(Plain.ogre to stomper)
        advanceTo(TurnStep.CombatDamage)
        expect {
            Plain.ogre.zone shouldBe Zone.Graveyard
            stomper.zone shouldBe Zone.Battlefield
            bob.life shouldBe 20
        }
    }

    // CR 702.10b, 702.19b: a creature with haste as it enters, it attacks at once and tramples over; CR 514.2: only until end of turn
    @Test
    fun cruiserAttacksTheTurnItEnters() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(Plain.elf)
        alice.hand(cruiser)
        alice.casts(cruiser)
        resolveAll()
        expect { cruiser.types shouldBe artifactCreature }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cruiser)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.elf to cruiser)
        advanceTo(TurnStep.CombatDamage)
        if (pending is Decision.Divide) divideAsSuggested()
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            bob.life shouldBe 16
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { cruiser.types shouldBe vehicleOnly }
    }

    // CR 508.3a, 702.19b: 5/4 with trample once it attacks: 4 of its 5 damage go past a 1/1
    @Test
    fun freighterGrowsAndTramplesAsItAttacks() = scenario {
        alice.battlefield(freighter, Plain.bear)
        bob.battlefield(Plain.elf)
        crewed(freighter, Plain.bear)
        expect {
            freighter.power shouldBe 4
            freighter lacksKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(freighter)
        resolveAll()
        expect {
            freighter.power shouldBe 5
            freighter.toughness shouldBe 4
            freighter hasKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.elf to freighter)
        advanceTo(TurnStep.CombatDamage)
        if (pending is Decision.Divide) divideAsSuggested()
        expect { bob.life shouldBe 16 }
    }

    // CR 603.6a: it triggers as it enters, not a creature yet; CR 115.1: any opponent's creature or planeswalker, never your own
    @Test
    fun flagshipShootsAnyOpponentsCreatureAsItEnters() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", Plain.elf)
        bob.battlefield(Plain.ogre, Plain.idol)
        carol.battlefield(Plain.turtle)
        alice.hand(flagship)
        alice.casts(flagship)
        resolveAll()
        assertEquals(setOf(target(Plain.ogre), target(Plain.turtle)), decision<Decision.Targets>().options.toSet())
        targets(Plain.ogre)
        resolveAll()
        expect {
            flagship.types shouldBe vehicleOnly
            Plain.ogre.zone shouldBe Zone.Graveyard
            Plain.turtle.zone shouldBe Zone.Battlefield
        }
    }

    // CR 508.3a: attacking Bob, it may shoot Carol's planeswalker; CR 120.3c: 3 damage removes 3 loyalty counters
    @Test
    fun flagshipShootsAnotherOpponentsPlaneswalkerAsItAttacks() = scenario(players = 3) {
        alice.battlefield(flagship, Plain.ogre)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.walker, counters = listOf(arcanum.api.CounterKind.Loyalty to 3))
        crewed(flagship, Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(flagship, defender = "bob")
        targets(Plain.walker)
        resolveAll()
        expect {
            Plain.walker.zone shouldBe Zone.Graveyard
            Plain.bear.zone shouldBe Zone.Battlefield
        }
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        expect {
            bob.life shouldBe 14
            carol.life shouldBe 20
        }
    }

    // CR 608.2c: no card drawn, none discarded
    @Test
    fun rotorAttacksWithoutDrawing() = scenario {
        alice.battlefield(rotor, Plain.elf)
        alice.hand(Plain.idol)
        alice.library(Plain.study, Plain.heal)
        crewed(rotor, Plain.elf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rotor)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(Plain.idol)
            alice.graveyard.size shouldBe 0
        }
    }

    // CR 509.3a: crewed on Bob's turn it blocks, and blocking triggers it too: the card drawn may be the one discarded
    @Test
    fun rotorBlocksDrawsAndDiscards() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(rotor, Plain.elf)
        bob.battlefield(Plain.bear)
        alice.hand(Plain.idol)
        alice.library(Plain.study, Plain.heal)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.bear)
        bob.passes()
        crewed(rotor, Plain.elf)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(rotor to Plain.bear)
        resolveAll()
        may(true)
        choose(Plain.study)
        expect {
            alice.hand.names shouldBe listOf(Plain.idol)
            alice.graveyard.names shouldBe listOf(Plain.study)
        }
        advanceTo(TurnStep.CombatDamage)
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            rotor.zone shouldBe Zone.Battlefield
            alice.life shouldBe 20
        }
    }
}
