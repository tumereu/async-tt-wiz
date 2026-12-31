package arcanum.engine.sets.m14

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.castable
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Magic 2014 chunk 08 in play: the invented names carry the oracle text of Into the Wilds, Garruk's Horde, Battle, Megantic, Predatory and
 * Steelform Sliver, Path of Bravery, Woodborn Behemoth, Auramancer, Corpse Hauler, Tenacious Dead, Vile Rebirth, Marauding Maulhorn,
 * Advocate of the Beast and Seraph of the Sword.
 */
class M14Chunk08LookLifeModifyMovePreventionScenariosTest {
    private val farmer = Cards.invent("Hedge Farmer", "{W}", "Creature — Human Peasant", "", "1/1")
    private val hob = Cards.invent("Quarry Hob", "{2}{U}", "Creature — Goblin", "", "2/2")
    private val demon = Cards.invent("Barrow Demon", "{4}{B}{B}", "Creature — Demon", "Flying", "5/5")
    private val hatchling = Cards.invent("Hatchling Sliver", "{1}", "Creature — Sliver", "", "1/1")
    private val gear = Cards.invent("Idle Gearwork M14", "{1}", "Artifact")
    private val wards = Cards.invent("Hearthlight Wards", "{W}", "Enchantment", "Creatures you control have lifelink.")
    private val strike = Cards.invent("Rotting Strike", "{B}", "Instant", "Destroy target creature.")
    private val lance = Cards.invent("Emberlance", "{R}", "Instant", "Emberlance deals 3 damage to any target.")

    private val vigil = Cards.invent("Trailblaze Vigil", "{3}{G}", "Enchantment",
        "At the beginning of your upkeep, look at the top card of your library. If it's a land card, you may put it onto the battlefield.")
    private val stampede = Cards.invent("Sorrel's Stampede", "{5}{G}{G}", "Creature — Beast", """
        Trample
        Play with the top card of your library revealed.
        You may cast creature spells from the top of your library. (Do this only any time you could cast that creature spell. You still pay the spell's costs.)
    """, "7/7")
    private val skirmish = Cards.invent("Skirmish Sliver", "{4}{R}", "Creature — Sliver", "Sliver creatures you control get +2/+0.", "3/3")
    private val colossus = Cards.invent("Colossus Sliver", "{5}{G}", "Creature — Sliver", "Sliver creatures you control get +3/+3.", "3/3")
    private val stalking = Cards.invent("Stalking Sliver", "{1}{G}", "Creature — Sliver", "Sliver creatures you control get +1/+1.", "1/1")
    private val plateback = Cards.invent("Plateback Sliver", "{2}{W}", "Creature — Sliver", "Sliver creatures you control get +0/+1.", "2/2")
    private val road = Cards.invent("Road of Valiance", "{2}{W}", "Enchantment", """
        As long as your life total is greater than or equal to your starting life total, creatures you control get +1/+1.
        Whenever one or more creatures you control attack, you gain life equal to the number of attacking creatures.
    """)
    private val titan = Cards.invent("Grovebound Titan", "{3}{G}{G}", "Creature — Elemental",
        "As long as you control eight or more lands, this creature gets +4/+4 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)", "4/4")
    private val adept = Cards.invent("Rune Weaver Adept", "{2}{W}", "Creature — Human Wizard",
        "When this creature enters, you may return target enchantment card from your graveyard to your hand.", "2/2")
    private val porter = Cards.invent("Carrion Porter", "{1}{B}", "Creature — Human Rogue",
        "{2}{B}, Sacrifice this creature: Return target creature card from your graveyard to your hand.", "2/1")
    private val remains = Cards.invent("Stubborn Remains", "{B}", "Creature — Skeleton Warrior",
        "When this creature dies, you may pay {1}{B}. If you do, return it to the battlefield tapped under its owner's control.", "1/1")
    private val resurgence = Cards.invent("Foul Resurgence", "{B}", "Instant",
        "Exile target creature card from a graveyard. Create a 2/2 black Zombie creature token.")
    private val hornbeast = Cards.invent("Blundering Hornbeast", "{2}{R}{R}", "Creature — Beast",
        "This creature attacks each combat if able unless you control a creature named Hornbeast Drover.", "5/3")
    private val drover = Cards.invent("Hornbeast Drover", "{2}{G}", "Creature — Elf Shaman",
        "At the beginning of your end step, put a +1/+1 counter on target Beast creature you control.", "2/3")
    private val seraph = Cards.invent("Seraph of the Shield Wall", "{3}{W}", "Creature — Angel", """
        Flying
        Prevent all combat damage that would be dealt to this creature.
    """, "3/3")

    /** The audit asked whether the land may be declined: it may, and stays on top; another card is only looked at. */
    // CR 608.2d, 701.20e
    @Test
    fun vigilMayPutALandOntoTheBattlefield() {
        for ((top, yes) in listOf("Forest" to true, "Forest" to false, farmer to null)) scenario {
            alice.battlefield(vigil)
            alice.library(top, "Island", "Island")
            turn(number = 3, step = TurnStep.Upkeep)
            beginStep(TurnStep.Upkeep)
            resolve()
            if (yes == null) assertEquals(null, pending) else {
                assertEquals(alice.id, decision<Decision.May>().player)
                may(yes)
            }
            expect {
                stack.isEmpty()
                alice.battlefield.names shouldBe if (yes == true) listOf(vigil, "Forest") else listOf(vigil)
                alice.library.names shouldBe if (yes == true) listOf("Island", "Island") else listOf(top, "Island", "Island")
            }
            if (yes == true) expect { "Forest".tapped shouldBe false }
        }
    }

    // CR 401.5, 601.3: everybody sees the top card; a creature card there may be cast for its cost, then the next card, no creature, may not
    @Test
    fun stampedeCastsCreaturesFromTheTop() = scenario(players = 3) {
        alice.battlefield(stampede, "Plains", "Forest")
        alice.library(farmer, gear, hob)
        for (p in listOf(alice, bob, carol)) {
            assertEquals(true, card(farmer) in Host.visible(state, p.id))
            assertEquals(false, card(gear) in Host.visible(state, p.id))
        }
        assertEquals(listOf<String?>(farmer), castable())
        alice.casts(farmer)
        resolveAll()
        assertEquals(true, card(gear) in Host.visible(state, bob.id))
        assertEquals(emptyList(), castable())
        expect {
            farmer.zone shouldBe Zone.Battlefield
            "Plains".tapped shouldBe true
            alice.library.names shouldBe listOf(gear, hob)
        }
    }

    // CR 613.4c: they add up, each one counting itself, for Slivers of their controller only
    @Test
    fun sliverLordsAddUp() = scenario(players = 3) {
        alice.battlefield(skirmish, colossus, stalking, plateback, farmer)
        bob.battlefield(hatchling)
        expect {
            skirmish.power shouldBe 3 + 6; skirmish.toughness shouldBe 3 + 5
            colossus.power shouldBe 3 + 6; colossus.toughness shouldBe 3 + 5
            stalking.power shouldBe 1 + 6; stalking.toughness shouldBe 1 + 5
            plateback.power shouldBe 2 + 6; plateback.toughness shouldBe 2 + 5
            farmer.power shouldBe 1
            hatchling.power shouldBe 1
            hatchling.toughness shouldBe 1
        }
    }

    /** At 18 the bonus is off; one trigger for the whole attack takes Alice to 20, and the attackers hit with the bonus. */
    // CR 603.2c, 611.3a, 510.1a
    @Test
    fun roadLiftsItsControllerBackToTheBonus() = scenario {
        alice.life = 18
        alice.battlefield(road, farmer, hob, demon)
        expect { farmer.power shouldBe 1 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(farmer, hob)
        expect { stack.names shouldBe listOf("ability of $road") }
        resolveAll()
        expect {
            alice.life shouldBe 20
            farmer.power shouldBe 2
            demon.toughness shouldBe 6
        }
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 20 - 2 - 3 }
    }

    // CR 608.2h: attackers are counted as it resolves; an opponent's attack is no attack of yours, and their creatures have no bonus
    @Test
    fun roadCountsTheAttackersLeft() = scenario {
        alice.battlefield(road, farmer, hob)
        bob.battlefield(road)
        bob.hand(strike)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(farmer, hob)
        expect { stack.size shouldBe 1 }
        bob.castsWithoutCosts(strike, target = hob)
        resolveAll()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 20
            farmer.power shouldBe 2
        }
    }

    // CR 611.3a, 702.19b
    @Test
    fun titanNeedsEightLands() = scenario {
        repeat(8) { alice.battlefield("Forest") }
        alice.battlefield(titan)
        repeat(4) { bob.battlefield("Forest") }
        expect {
            titan.power shouldBe 8
            titan.toughness shouldBe 8
            titan hasKeyword Keyword.Trample.kind
        }
        move("Forest", Zone.Graveyard)
        expect {
            titan.power shouldBe 4
            titan.toughness shouldBe 4
            titan lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 603.3d, 603.5: enchantment cards of your own graveyard only
    @Test
    fun adeptMayReturnAnEnchantment() {
        for (yes in listOf(true, false)) scenario {
            alice.battlefield("Plains", "Plains", "Plains")
            alice.hand(adept)
            alice.graveyard(wards, road, hob)
            bob.graveyard(vigil)
            alice.casts(adept)
            resolveAll()
            assertEquals(setOf(target(wards), target(road)), decision<Decision.Targets>().options.toSet())
            targets(road)
            resolveAll()
            may(yes)
            expect {
                road.zone shouldBe if (yes) Zone.Hand else Zone.Graveyard
                wards.zone shouldBe Zone.Graveyard
            }
        }
    }

    // CR 602.2b, 601.2c, 601.2h: the target is chosen before the Porter is sacrificed, so it can't return itself
    @Test
    fun porterReturnsAnotherCreature() = scenario {
        alice.battlefield(porter, "Swamp", "Swamp", "Swamp")
        alice.graveyard(hob, gear)
        bob.graveyard(farmer)
        alice.activates(porter)
        (pending as? Decision.Targets)?.let {
            assertEquals(listOf(target(hob)), it.options)
            targets(hob)
        }
        playOut()
        expect {
            alice.hand.names shouldBe listOf(hob)
            alice.graveyard has porter
            bob.graveyard has farmer
        }
    }

    // CR 603.3a, 603.10a, 118.12: Carol, who controlled it as it died, may pay; it comes back to its owner, tapped
    @Test
    fun remainsReturnToTheirOwner() = scenario(players = 3) {
        alice.battlefield(remains)
        carol.battlefield("Swamp", "Swamp")
        bob.hand(strike)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(remains), duration = Duration.Indefinitely)
        bob.castsWithoutCosts(strike, target = remains)
        resolveAll()
        decision<Decision.May>().let {
            assertEquals(carol.id, it.player)
            assertEquals(true, it.payable)
        }
        playOut()
        expect {
            remains.zone shouldBe Zone.Battlefield
            remains.controller shouldBe alice.id
            remains.tapped shouldBe true
            card("Swamp", 0).tapped shouldBe true
            card("Swamp", 1).tapped shouldBe true
        }
    }

    // CR 118.12, 118.3: declined, or with too little mana, it stays in the graveyard
    @Test
    fun remainsStayDeadUnpaid() {
        for (swamps in listOf(2, 1)) scenario {
            repeat(swamps) { alice.battlefield("Swamp") }
            alice.battlefield(remains)
            bob.hand(strike)
            bob.castsWithoutCosts(strike, target = remains)
            resolveAll()
            playOut(may = swamps == 1)
            expect {
                stack.isEmpty()
                alice.graveyard has remains
            }
        }
    }

    // CR 608.2b: the same card taken in response, the first one does nothing at all, no Zombie either
    @Test
    fun resurgenceNeedsItsCard() = scenario {
        alice.battlefield("Swamp")
        bob.battlefield("Swamp")
        alice.hand(resurgence)
        bob.hand(resurgence)
        alice.graveyard(hob, gear)
        bob.graveyard(farmer)
        alice.casts(resurgence)
        assertEquals(setOf(target(hob), target(farmer)), decision<Decision.Targets>().options.toSet())
        targets(farmer)
        if (pending is Decision.ManaPayment) alice.answers(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        alice.passes()
        bob.casts(resurgence, target = farmer, paying = listOf("Swamp#1"))
        resolveAll()
        val zombie = tokens("Zombie Token").single()
        expect {
            farmer.zone shouldBe Zone.Exile
            CardRef(zombie, "Zombie").controller shouldBe bob.id
            CardRef(zombie, "Zombie").power shouldBe 2
        }
    }

    // CR 508.1d: kept home only by a Drover of its controller's
    @Test
    fun hornbeastAttacksUnlessItsDroverIsThere() {
        for (whose in listOf("alice", "bob", null)) scenario {
            alice.battlefield(hornbeast)
            if (whose == "alice") alice.battlefield(drover)
            if (whose == "bob") bob.battlefield(drover)
            advanceTo(TurnStep.DeclareAttackers)
            if (whose == "alice") {
                alice.attacks()
            } else {
                assertFails { alice.attacks() }
                alice.attacks(hornbeast)
            }
        }
    }

    // CR 513.1, 603.3d: a Beast of yours, neither another creature nor another player's Beast
    @Test
    fun droverFeedsABeastEachEndStep() = scenario {
        libraries()
        alice.battlefield(drover, stampede, hob)
        alice.battlefield(hornbeast, tapped = true)
        bob.battlefield(hornbeast)
        advanceTo(TurnStep.End)
        val fed = card(hornbeast, owner = alice)
        assertEquals(setOf(target(stampede), TargetRef.Object(fed)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(TargetRef.Object(fed))))
        resolveAll()
        expect {
            CardRef(fed, "Hornbeast").counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            CardRef(fed, "Hornbeast").power shouldBe 6
            stampede.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
        }
    }

    // CR 615.1a, 510.2: combat damage to it only: it deals its own, and other damage kills it
    @Test
    fun seraphIsSafeInCombatOnly() = scenario {
        alice.battlefield(demon)
        bob.battlefield(seraph, "Mountain")
        bob.hand(lance)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(demon)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(seraph to demon)
        advanceTo(TurnStep.CombatDamage)
        expect {
            seraph.zone shouldBe Zone.Battlefield
            seraph.view.obj?.damage shouldBe 0
            demon.view.obj?.damage shouldBe 3
        }
        alice.passes()
        bob.casts(lance, target = seraph)
        resolveAll()
        expect { bob.graveyard has seraph }
    }
}
