package arcanum.engine.sets.m12

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Magic 2012 chunk 05 in play: the invented names carry the oracle text of Alabaster, Crimson and Onyx Mage, Chasm Drake, Crown of Empires,
 * Devouring Swarm, Guardians' Pledge, Hideous Visage, Inferno Titan, Master Thief and Stave Off. Aegis Angel, Benalish Veteran, Goblin
 * Tunneler and Wring Flesh are played under ORI, M14, DSK and M15 (the last two with other numbers or costs).
 */
class M12Chunk05ApplyScenariosTest {
    private val ox = Cards.invent("Ashen Hill Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Marsh Path Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val kite = Cards.invent("Gale Ridge Kite", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val mammoth = Cards.invent("Pale Steppe Mammoth", "{4}{W}", "Creature — Elephant", "", "4/5")
    private val squire = Cards.invent("Salt Flat Squire", "{W}", "Creature — Human Soldier", "", "1/1")
    private val ram = Cards.invent("Rivet-Joint Ram", "{3}", "Artifact Creature — Construct", "", "1/4")
    private val idol = Cards.invent("Brasswork Idol of Nhal", "{2}", "Artifact", "")
    private val lance = Cards.invent("Jolting Thrice Lance", "{2}{R}", "Instant", "Jolting Thrice Lance deals 3 damage to any target.")
    private val spite = Cards.invent("Unraveled Gearwork Spite", "{1}{R}", "Instant", "Destroy target artifact.")
    private val bulk = Cards.invent("Sudden Bulk Surge", "{G}", "Instant", "Target creature gets +3/+0 until end of turn.")

    private val opaline = Cards.invent("Opaline Mage", "{1}{W}", "Creature — Human Wizard",
        "{1}{W}: Target creature you control gains lifelink until end of turn. (Damage dealt by the creature also causes its controller to gain that much life.)", "2/1")
    private val cinder = Cards.invent("Cinder Mage", "{1}{R}", "Creature — Human Shaman",
        "{R}: Target creature you control gains haste until end of turn. (It can attack and {T} this turn.)", "2/1")
    private val umbral = Cards.invent("Umbral Mage", "{1}{B}", "Creature — Human Wizard",
        "{1}{B}: Target creature you control gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)", "2/1")
    private val drake = Cards.invent("Prowling Peak Drake", "{4}{U}", "Creature — Drake", """
        Flying
        Whenever this creature attacks, target creature you control gains flying until end of turn.
    """, "3/3")
    private val seat = Cards.invent("Gilded Seat of Aldrath", "{4}", "Artifact",
        "{1}, {T}: Create a 1/1 white Soldier creature token. Create five of those tokens instead if you control artifacts named Gilded Circlet of Aldrath and Gilded Rod of Aldrath.")
    private val rod = Cards.invent("Gilded Rod of Aldrath", "{3}", "Artifact",
        "{T}: This artifact deals 1 damage to target player or planeswalker. It deals 3 damage instead if you control artifacts named Gilded Circlet of Aldrath and Gilded Seat of Aldrath.")
    private val circlet = Cards.invent("Gilded Circlet of Aldrath", "{2}", "Artifact",
        "{3}, {T}: Tap target creature. Gain control of that creature instead if you control artifacts named Gilded Rod of Aldrath and Gilded Seat of Aldrath.")
    private val swarm = Cards.invent("Carrion Brood Swarm", "{1}{B}{B}", "Creature — Insect", """
        Flying
        Sacrifice a creature: This creature gets +1/+1 until end of turn.
    """, "2/1")
    private val oath = Cards.invent("Wardens' Oath", "{1}{W}{W}", "Instant", "White creatures you control get +2/+2 until end of turn.")
    private val countenance = Cards.invent("Dread Countenance", "{2}{B}", "Sorcery",
        "Creatures you control gain intimidate until end of turn. (Each of those creatures can't be blocked except by artifact creatures and/or creatures that share a color with it.)")
    private val titan = Cards.invent("Emberpeak Titan", "{4}{R}{R}", "Creature — Giant", """
        {R}: This creature gets +1/+0 until end of turn.
        Whenever this creature enters or attacks, it deals 3 damage divided as you choose among one, two, or three targets.
    """, "6/6")
    private val thief = Cards.invent("Cunning Artifact Thief", "{2}{U}{U}", "Creature — Human Rogue",
        "When this creature enters, gain control of target artifact for as long as you control this creature.", "2/2")
    private val aside = Cards.invent("Turn Aside Harm", "{W}", "Instant",
        "Target creature gains protection from the color of your choice until end of turn. (It can't be blocked, targeted, dealt damage, enchanted, or equipped by anything of that color.)")

    private fun lands(count: Int, name: String) = Array(count) { name }

    // ---- The three Mages (Alabaster, Crimson and Onyx Mage)

    // CR 702.15b: lent to another attacker, and only to a creature its controller controls
    @Test
    fun theOpalineMageLendsLifelink() = scenario {
        alice.battlefield(opaline, ox, "Plains", "Plains")
        bob.battlefield(boar)
        alice.activates(opaline)
        assertEquals(setOf(target(opaline), target(ox)), decision<Decision.Targets>().options.toSet())
        targets(ox)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 17
        }
    }

    // CR 702.10b, 302.6
    @Test
    fun theCinderMageLetsANewCreatureAttack() = scenario {
        alice.battlefield(cinder, "Mountain")
        alice.battlefield(ox, sick = true)
        alice.activates(cinder, target = ox)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 17 }
    }

    // CR 702.2b: 3 damage destroys a 4/5
    @Test
    fun theUmbralMageLendsDeathtouch() = scenario {
        alice.battlefield(umbral, ox, "Swamp", "Swamp")
        bob.battlefield(mammoth)
        alice.activates(umbral, target = ox)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(mammoth to ox)
        advanceTo(TurnStep.CombatDamage)
        expect {
            alice.graveyard has ox
            bob.graveyard has mammoth
        }
    }

    // ---- Prowling Peak Drake (Chasm Drake)

    // CR 508.3a, 702.9b: itself or another creature of its controller's; the one it lifts can't be blocked by what has neither flying nor reach
    @Test
    fun theDrakeLiftsAnotherAttacker() = scenario {
        alice.battlefield(drake, ox, mammoth)
        bob.battlefield(boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drake, ox, mammoth)
        assertEquals(setOf(target(drake), target(ox), target(mammoth)), decision<Decision.Targets>().options.toSet())
        targets(ox)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(boar to ox) }
        bob.blocks(boar to mammoth)
        advanceTo(TurnStep.CombatDamage)
        expect {
            bob.life shouldBe 14
            bob.graveyard has boar
        }
    }

    // ---- Gilded Circlet of Aldrath (Crown of Empires)

    // CR 608.2c, 611.2a: control instead of the tap, and for good: losing the Circlet doesn't end it
    @Test
    fun theCircletTakesTheCreatureWithTheOtherTwo() = scenario(players = 3) {
        alice.battlefield(circlet, rod, seat, *lands(3, "Plains"))
        bob.battlefield(boar)
        carol.battlefield(ox)
        bob.hand(spite)
        alice.activates(circlet, target = ox)
        playOut()
        expect {
            ox.controller shouldBe alice.id
            ox.tapped shouldBe false
        }
        bob.castsWithoutCosts(spite, target = circlet)
        playOut()
        expect {
            alice.graveyard has circlet
            ox.controller shouldBe alice.id
        }
    }

    // CR 608.2c: read as the ability resolves
    @Test
    fun theCircletOnlyTapsWhenOneOfThemIsGoneInResponse() = scenario(players = 3) {
        alice.battlefield(circlet, rod, seat, *lands(3, "Plains"))
        bob.battlefield(boar)
        carol.battlefield(ox)
        bob.hand(spite)
        alice.activates(circlet, target = ox)
        bob.castsWithoutCosts(spite, target = seat)
        playOut()
        expect {
            ox.controller shouldBe carol.id
            ox.tapped shouldBe true
        }
    }

    // ---- Carrion Brood Swarm (Devouring Swarm)

    // CR 602.2b, 701.21a: once for each creature sacrificed, never an opponent's
    @Test
    fun theSwarmGrowsForEachCreatureSacrificed() = scenario {
        alice.battlefield(swarm, kite, squire)
        bob.battlefield(boar)
        alice.activates(swarm)
        assertEquals(setOf(card(swarm), card(kite), card(squire)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(kite)
        playOut()
        alice.activates(swarm, choosing = listOf(squire))
        playOut()
        expect {
            swarm.power shouldBe 4
            swarm.toughness shouldBe 3
            alice.graveyard has kite
            alice.graveyard has squire
        }
    }

    // ---- Wardens' Oath (Guardians' Pledge)

    // CR 611.2c: the white creatures its controller has as it resolves, none that enters later; CR 514.2: until end of turn
    @Test
    fun theOathRaisesWhiteCreaturesThereAsItResolves() = scenario {
        alice.battlefield(kite, ox, *lands(4, "Plains"))
        alice.hand(oath, squire)
        bob.battlefield(mammoth)
        alice.casts(oath)
        playOut()
        alice.casts(squire)
        playOut()
        expect {
            kite.power shouldBe 3
            kite.toughness shouldBe 3
            ox.power shouldBe 3
            mammoth.power shouldBe 4
            squire.power shouldBe 1
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { kite.power shouldBe 1 }
    }

    // ---- Dread Countenance (Hideous Visage)

    // CR 702.13b: blocked only by artifact creatures and creatures sharing a colour; CR 611.2c: not a creature that enters later
    @Test
    fun theCountenanceStopsBlockersOfOtherColors() = scenario {
        alice.battlefield(ox, mammoth, *lands(3, "Swamp"), "Plains")
        alice.hand(countenance, squire)
        bob.battlefield(boar, kite, ram)
        alice.casts(countenance, paying = listOf("Swamp", "Swamp#1", "Swamp#2"))
        playOut()
        alice.casts(squire)
        playOut()
        expect {
            ox hasKeyword Keyword.Intimidate.kind
            squire lacksKeyword Keyword.Intimidate.kind
            boar lacksKeyword Keyword.Intimidate.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox, mammoth)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(kite to ox) }
        assertFails { bob.blocks(boar to mammoth) }
        bob.blocks(boar to ox, ram to mammoth)
        advanceTo(TurnStep.CombatDamage)
        expect {
            bob.life shouldBe 20
            bob.graveyard has boar
            bob.graveyard has ram
        }
    }

    // ---- Emberpeak Titan (Inferno Titan)

    // CR 601.2d, 603.3d: entering, one each among two players and a creature
    @Test
    fun theTitanEntersAndDividesAmongThree() = scenario(players = 3) {
        alice.battlefield(*lands(6, "Mountain"))
        alice.hand(titan)
        bob.battlefield(kite)
        alice.casts(titan)
        allPass()
        assertEquals(3, decision<Decision.Targets>().max)
        targets("bob", "carol", kite)
        playOut()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            bob.graveyard has kite
        }
    }

    // CR 608.2b, 601.2d: attacking, the share of a target that left is lost, the other keeps its own
    @Test
    fun theTitanAttacksAndALostTargetsShareIsLost() = scenario {
        alice.battlefield(titan, "Mountain")
        bob.battlefield(kite, mammoth)
        bob.hand(lance)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(titan)
        targets(kite, mammoth)
        answer(Answer.Division(listOf(Share(target(kite), 1), Share(target(mammoth), 2))))
        bob.castsWithoutCosts(lance, target = kite)
        playOut()
        expect { card(mammoth).view.obj!!.damage shouldBe 2 }
        alice.activates(titan)
        playOut()
        expect {
            titan.power shouldBe 7
            titan.toughness shouldBe 6
        }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 13 }
    }

    // ---- Cunning Artifact Thief (Master Thief)

    // CR 611.2b: back to the player it was taken from as the Thief leaves
    @Test
    fun theThiefGivesTheArtifactBackAsItDies() = scenario(players = 3) {
        alice.battlefield(*lands(4, "Island"))
        alice.hand(thief)
        carol.battlefield(idol)
        bob.hand(lance)
        alice.casts(thief)
        allPass()
        targetsIfAsked(idol)
        playOut()
        expect { idol.controller shouldBe alice.id }
        bob.castsWithoutCosts(lance, target = thief)
        playOut()
        expect { idol.controller shouldBe carol.id }
    }

    // CR 611.2b: a duration that ends before the effect begins does nothing
    @Test
    fun theThiefGoneInResponseTakesNothing() = scenario(players = 3) {
        alice.battlefield(*lands(4, "Island"))
        alice.hand(thief)
        carol.battlefield(idol)
        bob.hand(lance)
        alice.casts(thief)
        allPass()
        targetsIfAsked(idol)
        assertEquals(1, state.stack.size)
        bob.castsWithoutCosts(lance, target = thief)
        playOut()
        expect {
            alice.graveyard has thief
            idol.controller shouldBe carol.id
        }
    }

    // ---- Turn Aside Harm (Stave Off)

    // CR 702.16b, 608.2b: the red spell's target became illegal
    @Test
    fun harmIsTurnedAsideFromYourCreature() = scenario {
        alice.battlefield(boar, "Plains")
        alice.hand(aside)
        bob.hand(lance)
        bob.castsWithoutCosts(lance, target = boar)
        alice.castsWithoutCosts(aside, target = boar)
        playOut()
        assertEquals(alice.id, decision<Decision.ChooseColor>().player)
        answer(Answer.ColorChoice(Color.Red))
        playOut()
        expect {
            alice.battlefield has boar
            bob.graveyard has lance
        }
    }

    // CR 115.1: any creature, an opponent's too; its caster chooses the colour, and its controller's own green spell fizzles
    @Test
    fun anOpponentsCreatureIsKeptFromItsOwnPump() = scenario {
        alice.battlefield(ox, "Plains")
        alice.hand(aside)
        bob.battlefield(boar)
        bob.hand(bulk)
        bob.castsWithoutCosts(bulk, target = boar)
        alice.castsWithoutCosts(aside, target = boar)
        playOut()
        assertEquals(alice.id, decision<Decision.ChooseColor>().player)
        answer(Answer.ColorChoice(Color.Green))
        playOut()
        expect {
            boar.power shouldBe 2
            bob.graveyard has bulk
        }
    }
}
