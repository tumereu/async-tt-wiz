package arcanum.engine.sets.m14

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Magic 2014 chunk 07 in play: the invented names carry the oracle text of Burning Earth, Chandra's Outrage, Lava Axe, Scourge of Valkas,
 * Windstorm, Bramblecrush, Doom Blade, Fleshpulper Giant, Liturgy of Blood, Liliana's Reaver, Academy Raider, Dark Prophecy, Brindle Boar,
 * Bubbling Cauldron, Congregate and Trading Post.
 */
class M14Chunk07DamageDestroyDiscardDrawLifeScenariosTest {
    private val farmer = Cards.invent("Hedge Farmer", "{W}", "Creature — Human Peasant", "", "1/1")
    private val hob = Cards.invent("Quarry Hob", "{2}{U}", "Creature — Goblin", "", "2/2")
    private val heron = Cards.invent("Drifting Heron", "{2}{U}", "Creature — Bird", "Flying", "2/2")
    private val demon = Cards.invent("Barrow Demon", "{4}{B}{B}", "Creature — Demon", "Flying", "5/5")
    private val whelp = Cards.invent("Pyre Whelp", "{R}", "Creature — Dragon", "Lifelink", "1/1")
    private val gear = Cards.invent("Idle Gearwork M14", "{1}", "Artifact")
    private val cog = Cards.invent("Cogwork Heifer M14", "{2}", "Artifact Creature — Ox", "", "2/2")
    private val raze = Cards.invent("Raze All Things", "{3}{W}{W}", "Sorcery", "Destroy all artifacts and creatures.")
    private val strike = Cards.invent("Rotting Strike", "{B}", "Instant", "Destroy target creature.")
    private val kessa = Cards.invent("Kessa of the Cinders", "{2}{R}", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.", loyalty = "6")
    private val eft = Cards.invent("Pustulent Eft", "{B}", "Creature — Salamander",
        "When this creature dies, target creature an opponent controls gets -1/-1 until end of turn. " +
            "That creature gets -4/-4 instead if you control a creature named Fenbrew Hag.", "1/1")
    private val barrens = Cards.invent("Creeping Barrens", null, "Land", """
        {T}: Add {C}.
        {4}, {T}, Sacrifice this land: Destroy target nonbasic land.
    """)

    private val soil = Cards.invent("Smoldering Soil", "{3}{R}", "Enchantment",
        "Whenever a player taps a nonbasic land for mana, this enchantment deals 1 damage to that player.")
    private val fury = Cards.invent("Kessa's Fury", "{2}{R}{R}", "Instant",
        "Kessa's Fury deals 4 damage to target creature and 2 damage to that creature's controller.")
    private val cleaver = Cards.invent("Magma Cleaver", "{4}{R}", "Sorcery", "Magma Cleaver deals 5 damage to target player or planeswalker.")
    private val terror = Cards.invent("Terror of Valdrun", "{2}{R}{R}{R}", "Creature — Dragon", """
        Flying
        Whenever this creature or another Dragon you control enters, it deals X damage to any target, where X is the number of Dragons you control.
        {R}: This creature gets +1/+0 until end of turn.
    """, "4/4")
    private val gale = Cards.invent("Skyshear Gale", "{X}{G}", "Instant", "Skyshear Gale deals X damage to each creature with flying.")
    private val briar = Cards.invent("Briarcrush", "{2}{G}{G}", "Sorcery", "Destroy target noncreature permanent.")
    private val dirge = Cards.invent("Dirge Blade", "{1}{B}", "Instant", "Destroy target nonblack creature.")
    private val giant = Cards.invent("Bonemasher Giant", "{5}{R}{R}", "Creature — Giant",
        "When this creature enters, you may destroy target creature with toughness 2 or less.", "4/4")
    private val litany = Cards.invent("Litany of Gore", "{3}{B}{B}", "Sorcery", "Destroy target creature. Add {B}{B}{B}.")
    private val ravager = Cards.invent("Velira's Ravager", "{2}{B}{B}", "Creature — Zombie", """
        Deathtouch
        Whenever this creature deals combat damage to a player, that player discards a card and you create a tapped 2/2 black Zombie creature token.
    """, "4/3")
    private val marauder = Cards.invent("Athenaeum Marauder", "{2}{R}", "Creature — Human Warrior", """
        Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
        Whenever this creature deals combat damage to a player, you may discard a card. If you do, draw a card.
    """, "1/1")
    private val augury = Cards.invent("Grim Augury", "{B}{B}{B}", "Enchantment", "Whenever a creature you control dies, you draw a card and you lose 1 life.")
    private val boar = Cards.invent("Dappled Boar", "{2}{G}", "Creature — Boar", "Sacrifice this creature: You gain 4 life.", "2/2")
    private val cauldron = Cards.invent("Seething Cauldron", "{2}", "Artifact", """
        {1}, {T}, Sacrifice a creature: You gain 4 life.
        {1}, {T}, Sacrifice a creature named Pustulent Eft: Each opponent loses 4 life. You gain life equal to the life lost this way.
    """)
    private val convocation = Cards.invent("Convocation of Hope", "{3}{W}", "Instant", "Target player gains 2 life for each creature on the battlefield.")
    private val outpost = Cards.invent("Barter Outpost", "{4}", "Artifact", """
        {1}, {T}, Discard a card: You gain 4 life.
        {1}, {T}, Pay 1 life: Create a 0/1 white Goat creature token.
        {1}, {T}, Sacrifice a creature: Return target artifact card from your graveyard to your hand.
        {1}, {T}, Sacrifice an artifact: Draw a card.
    """)

    /** The player who tapped it is dealt the damage, which waits on the Stack while the mana is there at once; a basic land does nothing. */
    // CR 106.12a, 605.1b, 603.3
    @Test
    fun soilBurnsWhoeverTapsANonbasicLand() = scenario(players = 3) {
        alice.battlefield(soil)
        bob.battlefield(barrens, "Plains")
        turn(number = 2, active = bob)
        bob.activates("Plains")
        expect { stack.isEmpty() }
        bob.activates(barrens)
        assertEquals(2, bob.pool.size)
        bob.passes()
        expect { stack.names shouldBe listOf("ability of $soil") }
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 20
        }
    }

    // CR 106.12: a {T} in the cost of an ability that isn't a mana ability doesn't tap the land for mana
    @Test
    fun soilIgnoresALandTappedForAnotherAbility() = scenario {
        alice.battlefield(soil, barrens, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(barrens)
        alice.activates(barrens, ability = 1)
        answer(arcanum.engine.decision.Answer.Targets(listOf(arcanum.engine.state.TargetRef.Object(card(barrens, 1)))))
        playOut()
        expect {
            alice.life shouldBe 20
            alice.graveyard has barrens
            bob.graveyard has barrens
        }
    }

    // CR 109.5, 608.2h: Carol, who controls Bob's creature, is dealt the 2
    @Test
    fun furyHitsTheCreaturesController() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(fury)
        bob.battlefield(hob)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(hob), duration = Duration.Indefinitely)
        alice.casts(fury, target = hob)
        resolveAll()
        expect {
            bob.graveyard has hob
            bob.life shouldBe 20
            carol.life shouldBe 18
        }
    }

    // CR 115.1, 120.3a, 120.3c
    @Test
    fun cleaverHitsAPlayerOrAPlaneswalker() {
        for (at in listOf("bob", kessa)) scenario {
            alice.hand(cleaver)
            alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
            bob.battlefield(kessa, counters = listOf(CounterKind.Loyalty to 6))
            bob.battlefield(hob)
            alice.casts(cleaver)
            assertEquals(setOf(target("alice"), target("bob"), target(kessa)), decision<Decision.Targets>().options.toSet())
            targets(at)
            playOut()
            expect {
                bob.life shouldBe if (at == "bob") 15 else 20
                kessa.counters(CounterKind.Loyalty) shouldBe if (at == "bob") 6 else 1
            }
        }
    }

    /** "It" is the Dragon that entered: the Whelp's lifelink shows that the Whelp, not the Terror, dealt the damage for the two Dragons. */
    // CR 608.2k, 120.3f
    @Test
    fun theDragonThatEnteredDealsTheDamage() = scenario {
        alice.battlefield(terror, "Mountain")
        alice.hand(whelp)
        alice.casts(whelp)
        allPass()
        targets("bob")
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.life shouldBe 22
            log mentions "Pyre Whelp dealt 2 damage"
        }
    }

    // CR 603.6a, 608.2k: entering itself, it is the source, alone 1 damage
    @Test
    fun theTerrorCountsItself() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(terror)
        bob.battlefield(whelp)
        alice.casts(terror)
        allPass()
        targets("bob")
        resolveAll()
        expect {
            bob.life shouldBe 19
            log mentions "Terror of Valdrun dealt 1 damage"
        }
    }

    // CR 608.2h, 113.7a: killed in response, the Whelp still deals the damage as it last was, and X counts the one Dragon left
    @Test
    fun aDragonGoneInTheMeantimeStillDealsIt() = scenario {
        alice.battlefield(terror, "Mountain")
        alice.hand(whelp)
        bob.battlefield("Swamp")
        bob.hand(strike)
        alice.casts(whelp)
        allPass()
        targets("bob")
        alice.passes()
        bob.casts(strike, target = whelp)
        resolveAll()
        expect {
            alice.graveyard has whelp
            bob.life shouldBe 19
            alice.life shouldBe 21
        }
    }

    // CR 120.4: every creature with flying, the caster's too, and nothing else
    @Test
    fun galeHitsOnlyFlyers() = scenario {
        alice.battlefield(heron, "Forest", "Forest", "Forest")
        alice.hand(gale)
        bob.battlefield(demon, heron, hob)
        alice.casts(gale, x = 2)
        resolveAll()
        expect {
            alice.graveyard has heron
            bob.graveyard has heron
            hob.zone shouldBe Zone.Battlefield
            demon.zone shouldBe Zone.Battlefield
            demon.view.obj?.damage shouldBe 2
            hob.view.obj?.damage shouldBe 0
            bob.life shouldBe 20
        }
    }

    // CR 601.2c, 105.2: a land is a noncreature permanent, an artifact creature isn't; a colourless creature is nonblack
    @Test
    fun whatBriarcrushAndDirgeBladeMayDestroy() {
        for ((spell, legal) in listOf(briar to setOf(gear, "Island"), dirge to setOf(cog, hob))) scenario {
            repeat(2) { alice.battlefield("Swamp", "Forest") }
            alice.hand(spell)
            bob.battlefield(gear, cog, hob, demon, "Island")
            alice.casts(spell)
            val mine = listOf("Swamp", "Forest").flatMap { listOf(card(it, 0), card(it, 1)) }
            assertEquals(legal.map { target(it) }.toSet(), decision<Decision.Targets>().options
                .filter { (it as? arcanum.engine.state.TargetRef.Object)?.id !in mine }.toSet())
            targets(legal.last())
            playOut()
            expect { bob.graveyard.names shouldBe listOf(legal.last()) }
        }
    }

    // CR 603.5, 603.3d: toughness 2 or less only; declined, nothing is destroyed
    @Test
    fun giantMayDestroyASmallCreature() {
        for (yes in listOf(true, false)) scenario {
            repeat(7) { alice.battlefield("Mountain") }
            alice.hand(giant)
            bob.battlefield(hob, farmer, demon)
            alice.casts(giant)
            allPass()
            assertEquals(setOf(target(hob), target(farmer)), decision<Decision.Targets>().options.toSet())
            targets(hob)
            allPass()
            may(yes)
            expect { hob.zone shouldBe if (yes) Zone.Graveyard else Zone.Battlefield }
        }
    }

    /** The mana comes as it resolves, not before; its target sacrificed in response, it does nothing at all. */
    // CR 608.2b, 106.4
    @Test
    fun litanyAddsManaOnlyWithItsTarget() {
        for (response in listOf(false, true)) scenario {
            repeat(5) { alice.battlefield("Swamp") }
            alice.hand(litany)
            bob.battlefield(boar)
            alice.casts(litany, target = boar)
            assertEquals(0, alice.pool.size)
            if (response) {
                alice.passes()
                bob.activates(boar)
            }
            resolveAll()
            assertEquals(if (response) 0 else 3, alice.pool.size)
            expect {
                bob.graveyard has boar
                bob.life shouldBe if (response) 24 else 20
            }
        }
    }

    // CR 510.2, 701.9b: Bob chooses what to discard; the token comes even when he has nothing to discard
    @Test
    fun ravagerTakesACardAndRaisesAZombie() {
        for (cards in listOf(listOf(gear, cog), emptyList())) scenario {
            alice.battlefield(ravager)
            alice.hand(hob)
            bob.hand(*cards.toTypedArray())
            hits(ravager, picks = listOf(cog))
            expect {
                bob.life shouldBe 16
                bob.hand.names shouldBe cards.take(1)
                bob.graveyard.names shouldBe cards.drop(1)
                alice.hand has hob
            }
            val zombie = tokens("Zombie Token").single()
            expect {
                CardRef(zombie, "Zombie").controller shouldBe alice.id
                CardRef(zombie, "Zombie").tapped shouldBe true
            }
        }
    }

    // CR 118.12: with no card to discard there is no draw
    @Test
    fun marauderDrawsOnlyForACardDiscarded() {
        for (cards in listOf(listOf(gear, cog), emptyList())) scenario {
            alice.battlefield(marauder)
            alice.hand(*cards.toTypedArray())
            alice.library("Island", "Forest")
            hits(marauder, picks = listOf(cog))
            expect {
                bob.life shouldBe 19
                alice.hand.names shouldBe if (cards.isEmpty()) emptyList() else listOf(gear, "Island")
                alice.graveyard.names shouldBe cards.drop(1)
            }
        }
    }

    // CR 603.2c, 603.10a: once for each creature of yours, all dying together
    @Test
    fun auguryPaysForEachOfYourDead() = scenario {
        alice.battlefield(augury, hob, farmer)
        alice.hand(raze)
        alice.library("Island", "Forest", "Mountain")
        bob.battlefield(heron)
        alice.castsWithoutCosts(raze)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Island", "Forest")
            alice.life shouldBe 18
        }
    }

    // CR 201.2, 119.3: only the named creature pays; the life both opponents lost together is gained
    @Test
    fun cauldronBrewsTheNamedCreature() = scenario(players = 3) {
        alice.battlefield(cauldron, farmer, eft, "Swamp")
        alice.activates(cauldron, ability = 1)
        expect {
            alice.graveyard.names shouldBe listOf(eft)
            farmer.zone shouldBe Zone.Battlefield
            cauldron.tapped shouldBe true
        }
        playOut()
        expect {
            alice.life shouldBe 28
            bob.life shouldBe 16
            carol.life shouldBe 16
        }
    }

    // CR 602.5b, 118.3: one {T} for both abilities; any creature pays for the first
    @Test
    fun cauldronWorksOnceATurn() = scenario {
        alice.battlefield(cauldron, farmer, eft, "Swamp", "Swamp")
        alice.activates(cauldron, ability = 0, choosing = listOf(farmer))
        resolveAll()
        expect {
            alice.life shouldBe 24
            bob.life shouldBe 20
            alice.graveyard.names shouldBe listOf(farmer)
        }
        assertFails { alice.activates(cauldron, ability = 1) }
    }

    // CR 608.2h
    @Test
    fun convocationCountsEveryCreature() = scenario(players = 3) {
        repeat(4) { alice.battlefield("Plains") }
        alice.battlefield(farmer)
        alice.hand(convocation)
        bob.battlefield(cog, gear)
        carol.battlefield(hob)
        alice.casts(convocation, target = "bob")
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 26
        }
    }

    // CR 602.1a, 119.4
    @Test
    fun outpostTradesACardAndLife() {
        scenario {
            alice.battlefield(outpost, "Plains")
            alice.hand(hob, farmer)
            alice.activates(outpost, ability = 0, choosing = listOf(hob))
            expect { alice.graveyard.names shouldBe listOf(hob) }
            resolveAll()
            expect {
                alice.life shouldBe 24
                alice.hand.names shouldBe listOf(farmer)
            }
        }
        scenario {
            alice.battlefield(outpost, "Plains")
            alice.activates(outpost, ability = 1)
            expect { alice.life shouldBe 19 }
            resolveAll()
            val goat = tokens("Goat Token").single()
            expect {
                CardRef(goat, "Goat").power shouldBe 0
                CardRef(goat, "Goat").toughness shouldBe 1
            }
        }
    }

    // CR 601.2c, 601.2h, 602.2b: the target is chosen before the cost is paid, so the artifact creature sacrificed isn't there to return
    @Test
    fun outpostReturnsAnArtifactAlreadyInTheGraveyard() = scenario {
        alice.battlefield(outpost, cog, "Plains")
        alice.graveyard(gear, hob)
        alice.activates(outpost, ability = 2)
        assertEquals(listOf(arcanum.engine.state.TargetRef.Object(card(gear))), decision<Decision.Targets>().options)
        targets(gear)
        playOut()
        expect {
            alice.hand.names shouldBe listOf(gear)
            alice.graveyard has cog
        }
    }

    // CR 602.2b, 113.7a: tapped for the cost it can still be the artifact sacrificed, and the card is drawn all the same
    @Test
    fun outpostTradesItselfForACard() = scenario {
        alice.battlefield(outpost, "Plains")
        alice.library("Island", "Forest")
        alice.activates(outpost, ability = 3)
        expect { alice.graveyard.names shouldBe listOf(outpost) }
        resolveAll()
        expect { alice.hand.names shouldBe listOf("Island") }
    }
}
