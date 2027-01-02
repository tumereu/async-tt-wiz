package arcanum.engine.sets.zen

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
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
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The ZEN Auras, Equipment and doubling cards, played: invented names with the real cards' oracle text. */
class ZenChunk03AurasAndEquipmentScenariosTest {
    private val quest = CounterKind.Named("quest")

    private val halo = Cards.invent("Halo of the Exalted", "{3}{W}{W}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +3/+3.
        Whenever enchanted creature deals combat damage to a player, double its controller's life total.
    """)
    private val vigil = Cards.invent("Cinderheart Vigil", "{R}", "Enchantment", """
        Whenever a source you control deals damage to an opponent, you may put a quest counter on this enchantment.
        Remove four quest counters from this enchantment and sacrifice it: If any source you control would deal damage to a permanent or player this turn, it deals double that damage to that permanent or player instead.
    """)
    private val bidding = Cards.invent("Predator's Bidding", "{3}{G}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has "{T}: This creature deals damage equal to its power to target creature. That creature deals damage equal to its power to this creature."
    """)
    private val growthform = Cards.invent("Mammoth Growthform", "{3}{G}{G}", "Enchantment — Aura", """
        Kicker {4} (You may pay an additional {4} as you cast this spell.)
        Enchant creature
        Enchanted creature has base power and toughness 8/8 and has trample.
        When this Aura enters, if it was kicked, you may search your library for a card named Mammoth Growthform, put it onto the battlefield, then shuffle.
    """)
    private val outline = Cards.invent("Thornback Outline", "{2}{G}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2 and has "{1}{G}: Regenerate this creature."
    """)
    private val barbedLine = Cards.invent("Trapper's Barbed Line", "{4}", "Artifact — Equipment", """
        Equipped creature has double strike.
        Whenever equipped creature attacks, you may have target creature block it this turn if able.
        Equip {4}
    """)
    private val edge = Cards.invent("Edge of the Sanguine Court", "{1}", "Artifact — Equipment", """
        Whenever a creature dies, put a +1/+1 counter on equipped creature. If equipped creature is a Vampire, put two +1/+1 counters on it instead.
        Equip {1}
    """)
    private val spyglass = Cards.invent("Cartographer's Spyglass", "{1}", "Artifact — Equipment", """
        Whenever equipped creature attacks, look at the top card of your library. If it's a land card, you may put it onto the battlefield tapped.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val boots = Cards.invent("Wayfarer's Boots", "{2}", "Artifact — Equipment", """
        Equipped creature has nonbasic landwalk. (It can't be blocked as long as defending player controls a nonbasic land.)
        Equip {2}
    """)

    private val courtier = Cards.invent("Sanguine Court Page", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val sundering = Cards.invent("Foray Sundering", "{W}", "Instant", "Destroy target artifact.")
    private val vale = Cards.invent("Wayfarer's Vale", null, "Land", "{T}: Add {G}.")

    private fun Scenario.attackPlayers(vararg attackers: Pair<String, ScenarioPlayer>) =
        perform(Input.DeclareAttackers(alice.id, attackers.map { (name, at) -> Attack(card(name), TargetRef.Player(at.id)) }))
    private fun Scenario.damageOn(name: String): Int? = state.objOrThrow(card(name)).damage

    // ---- "double its controller's life total"

    // CR 701.10d, 303.4e: Bob's life, the creature's controller, not Alice's, the Aura's; CR 608.2h: also when the creature is gone by then
    @Test
    fun haloDoublesTheLifeOfTheCreaturesController() {
        for (killed in listOf(false, true)) scenario(players = 3) {
            turn(number = 2, active = bob)
            bob.life = 15
            alice.battlefield(halo)
            bob.battlefield(Plain.bear)
            carol.battlefield("Swamp")
            carol.hand(Plain.doom)
            attach(halo, Plain.bear)
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(Plain.bear, defender = "carol")
            advanceTo(TurnStep.CombatDamage)
            expect {
                stack.size shouldBe 1
                bob.life shouldBe 15
            }
            if (killed) {
                bob.passes()
                carol.casts(Plain.doom, target = Plain.bear)
            }
            resolveAll()
            expect {
                Plain.bear.zone shouldBe if (killed) Zone.Graveyard else Zone.Battlefield
                bob.life shouldBe 30
                alice.life shouldBe 20
                carol.life shouldBe 15
            }
        }
    }

    // CR 510.2, 603.2: blocked, it deals its damage to a creature only
    @Test
    fun haloDoublesNothingWhenTheCreatureIsBlocked() = scenario {
        alice.battlefield(halo, Plain.bear)
        bob.battlefield(Plain.giant)
        attach(halo, Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.giant to Plain.bear)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // CR 702.4b, 603.2c: damage in both combat damage steps, so doubled twice
    @Test
    fun haloOnADoubleStrikerDoublesTwice() = scenario {
        alice.battlefield(halo, barbedLine, Plain.bear)
        attach(halo, Plain.bear)
        attach(barbedLine, Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        resolveAll()
        if (pending is Decision.Targets) targets(Plain.bear)
        resolveAll()
        if (pending is Decision.May) may(false)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 80
            bob.life shouldBe 10
        }
    }

    // ---- "Whenever a source you control deals damage to an opponent"

    // CR 603.2c: one trigger for each creature that hit an opponent; CR 603.5: each asks as it resolves
    @Test
    fun vigilTriggersForEachSourceAndOpponent() = scenario(players = 3) {
        alice.battlefield(vigil, Plain.bear, Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        attackPlayers(Plain.bear to bob, Plain.ogre to carol)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        may(true)
        expect { vigil.counters(quest) shouldBe 1 }
        resolveAll()
        may(false)
        resolveAll()
        assertNull(pending)
        expect { vigil.counters(quest) shouldBe 1 }
    }

    // CR 120.1, 109.5: a spell of yours is a source too; not damage to you or to an opponent's creature, and not another player's source
    @Test
    fun vigilCountsOnlyYourSourcesAndOnlyOpponents() {
        for ((target, counted) in listOf("bob" to true, "carol" to true, "alice" to false, Plain.giant to false)) scenario(players = 3) {
            alice.battlefield(vigil, "Mountain")
            alice.hand(Plain.shock)
            bob.battlefield(Plain.giant)
            alice.casts(Plain.shock, target = target)
            resolveAll()
            assertEquals(counted, pending is Decision.May)
        }
        scenario(players = 3) {
            alice.battlefield(vigil)
            bob.battlefield("Mountain")
            bob.hand(Plain.shock)
            alice.passes()
            bob.casts(Plain.shock, target = "carol")
            resolveAll()
            assertNull(pending)
            expect { carol.life shouldBe 18 }
        }
    }

    // CR 118.3: all four counters are needed; CR 602.2b: the enchantment is sacrificed as the cost
    @Test
    fun vigilNeedsFourCounters() {
        for (counters in listOf(3, 4)) scenario {
            alice.battlefield(vigil, counters = listOf(quest to counters))
            assertEquals(counters == 4, vigil in activatable())
            if (counters == 4) {
                alice.activates(vigil)
                expect {
                    vigil.zone shouldBe Zone.Graveyard
                    stack.size shouldBe 1
                }
            }
        }
    }

    // CR 701.10g, 614.1a: every source of Alice's for the turn, to a player and to a permanent, spells and combat; not Bob's, and not next turn
    @Test
    fun vigilDoublesYourDamageForTheTurn() = scenario(players = 3) {
        alice.battlefield(vigil, counters = listOf(quest to 4))
        alice.battlefield(Plain.bear, "Mountain", "Mountain", "Mountain")
        alice.hand(Plain.shock, Plain.shock, Plain.shock)
        bob.battlefield(Plain.turtle, "Mountain")
        bob.hand(Plain.shock)
        alice.activates(vigil)
        resolveAll()
        alice.casts(Plain.shock, target = "carol")
        resolveAll()
        alice.casts(Plain.shock, target = Plain.turtle)
        resolveAll()
        alice.passes()
        bob.casts(Plain.shock, target = "alice")
        resolveAll()
        expect {
            carol.life shouldBe 16
            Plain.turtle.zone shouldBe Zone.Graveyard
            alice.life shouldBe 18
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, defender = "bob")
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        carol.passes()
        alice.casts(Plain.shock, target = "carol")
        resolveAll()
        expect { carol.life shouldBe 14 }
    }

    // ---- "That creature deals damage equal to its power to this creature."

    // CR 303.4e, 113.10: Bob's creature has the ability, so Bob activates it, at any creature
    @Test
    fun biddingIsUsedByTheCreaturesController() = scenario(players = 3) {
        alice.battlefield(bidding)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.bear)
        attach(bidding, Plain.ogre)
        assertFalse(Plain.ogre in activatable())
        alice.passes()
        bob.activates(Plain.ogre, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.ogre.tapped shouldBe true
        }
        assertEquals(2, damageOn(Plain.ogre))
    }

    // CR 608.2c, 704.3: the target deals its damage although the first damage was lethal to it
    @Test
    fun biddingKillsBothWhenBothDamagesAreLethal() = scenario {
        alice.battlefield(bidding, Plain.bear)
        bob.battlefield(courtier)
        attach(bidding, Plain.bear)
        alice.activates(Plain.bear, target = courtier)
        resolveAll()
        expect {
            courtier.zone shouldBe Zone.Graveyard
            Plain.bear.zone shouldBe Zone.Graveyard
        }
    }

    // CR 608.2c, 702.80a: one after the other, so the -1/-1 counters of a creature with wither lower what it is dealt back
    @Test
    fun biddingsSecondDamageIsCountedAfterTheFirst() = scenario {
        alice.battlefield(bidding, Plain.bear)
        bob.battlefield(Plain.ogre)
        attach(bidding, Plain.bear)
        effect(alice, Mechanic.GainAbilities(listOf(Keyword.Wither)), on = listOf(Plain.bear))
        alice.activates(Plain.bear, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.ogre.power shouldBe 1
            Plain.bear.zone shouldBe Zone.Battlefield
        }
        assertEquals(1, damageOn(Plain.bear))
    }

    // CR 608.2b: with its only target gone it doesn't resolve; CR 113.7a, 608.2h: a source that left still deals damage equal to its last power
    @Test
    fun biddingWhenOneOfTheTwoHasLeft() {
        for ((killed, other) in listOf(Plain.ogre to Plain.bear, Plain.bear to Plain.ogre)) scenario {
            alice.battlefield(bidding, Plain.bear)
            bob.battlefield(Plain.ogre, "Swamp")
            bob.hand(Plain.doom)
            attach(bidding, Plain.bear)
            alice.activates(Plain.bear, target = Plain.ogre)
            alice.passes()
            bob.casts(Plain.doom, target = killed)
            resolveAll()
            expect {
                killed.zone shouldBe Zone.Graveyard
                other.zone shouldBe Zone.Battlefield
            }
            assertEquals(if (killed == Plain.bear) 2 else 0, damageOn(other))
        }
    }

    // ---- "you may have target creature block it this turn if able"

    /** The equipped ogre and a golem attack Bob, the trigger targets Bob's turtle; [respond] acts before it resolves, then Alice answers [yes]. */
    private fun Scenario.lineAttack(yes: Boolean, respond: Scenario.() -> Unit = {}) {
        alice.battlefield(barbedLine, Plain.ogre, Plain.golem)
        bob.battlefield(Plain.turtle, "Plains")
        bob.hand(sundering)
        attach(barbedLine, Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        attackPlayers(Plain.ogre to bob, Plain.golem to bob)
        assertEquals(setOf(target(Plain.ogre), target(Plain.golem), target(Plain.turtle)), decision<Decision.Targets>().options.toSet())
        targets(Plain.turtle)
        respond()
        resolveAll()
        may(yes)
        advanceTo(TurnStep.DeclareBlockers)
    }

    // CR 509.1c: no block and a block of the other attacker disobey the requirement; CR 702.4b: struck twice, 3 and 3
    @Test
    fun barbedLineMakesTheTargetBlockTheEquippedCreature() = scenario {
        lineAttack(yes = true)
        assertFails { declareNone() }
        assertFails { bob.blocks(Plain.turtle to Plain.golem) }
        bob.blocks(Plain.turtle to Plain.ogre)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            Plain.turtle.zone shouldBe Zone.Graveyard
            bob.life shouldBe 17
        }
    }

    // CR 603.5: declined as it resolves, nothing is required
    @Test
    fun barbedLineDeclinedRequiresNothing() = scenario {
        lineAttack(yes = false)
        declareNone()
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 11 }
    }

    // CR 608.2k, 113.7a: with the Equipment gone "it" is still the creature that attacked (now without double strike)
    @Test
    fun barbedLineDestroyedInResponseStillMakesItBlock() = scenario {
        lineAttack(yes = true) {
            alice.passes()
            bob.casts(sundering, target = barbedLine)
            resolve()
            expect { barbedLine.zone shouldBe Zone.Graveyard }
        }
        assertFails { declareNone() }
        assertFails { bob.blocks(Plain.turtle to Plain.golem) }
        bob.blocks(Plain.turtle to Plain.ogre)
        advanceTo(TurnStep.EndOfCombat)
        expect { Plain.turtle.zone shouldBe Zone.Battlefield }
    }

    // CR 509.1a: Carol isn't attacked, so her creature can't block and Bob's needn't
    @Test
    fun barbedLineOnACreatureOfAPlayerNotAttacked() = scenario(players = 3) {
        alice.battlefield(barbedLine, Plain.ogre)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.turtle)
        attach(barbedLine, Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        attackPlayers(Plain.ogre to bob)
        targets(Plain.turtle)
        resolveAll()
        may(true)
        advanceTo(TurnStep.DeclareBlockers)
        declareNone()
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 14 }
    }

    // ---- The others

    // CR 702.33d, 603.4, 303.4f: kicked, another one is found and put onto a creature of its controller's choice; that one wasn't kicked
    @Test
    fun growthformKickedFetchesAnother() {
        for (times in listOf(0, 1)) scenario {
            alice.battlefield(Plain.bear, Plain.elf, *Array(9) { "Forest" })
            alice.hand(growthform)
            alice.library("Island", growthform, "Swamp")
            alice.casts(growthform, target = Plain.bear, kicked = times)
            resolveAll()
            if (times == 1) {
                may(true)
                assertEquals(1, decision<Decision.ChooseObjects>().options.size)
                alice.chooses(growthform)
                resolveAll()
                if (pending is Decision.ChooseObjects) alice.chooses(Plain.elf) else targets(Plain.elf)
                resolveAll()
            }
            assertNull(pending)
            assertTrue(state.stack.isEmpty())
            expect {
                Plain.bear.power shouldBe 8
                Plain.bear.toughness shouldBe 8
                Plain.bear hasKeyword Keyword.Trample.kind
                Plain.elf.power shouldBe if (times == 1) 8 else 1
                alice.library.size shouldBe if (times == 1) 2 else 3
            }
        }
    }

    // CR 113.10, 701.19a: Bob, whose creature it is, regenerates it: tapped and still there, the Aura too
    @Test
    fun outlineLetsTheCreaturesControllerRegenerateIt() = scenario {
        alice.battlefield(outline, "Swamp")
        alice.hand(Plain.doom)
        bob.battlefield(Plain.bear, "Forest", "Forest")
        attach(outline, Plain.bear)
        assertFalse(Plain.bear in activatable())
        alice.casts(Plain.doom, target = Plain.bear)
        alice.passes()
        bob.activates(Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.tapped shouldBe true
            Plain.bear.power shouldBe 4
            outline.zone shouldBe Zone.Battlefield
        }
    }

    // CR 608.2c: any player's creature dying; two counters instead of one on a Vampire, none when nothing is equipped
    @Test
    fun edgeGrowsAVampireTwice() {
        for ((wearer, counters) in listOf(courtier to 2, Plain.bear to 1, null to 0)) scenario(players = 3) {
            alice.battlefield(edge, courtier, Plain.bear, "Swamp")
            alice.hand(Plain.doom)
            carol.battlefield(Plain.giant)
            if (wearer != null) attach(edge, wearer)
            alice.casts(Plain.doom, target = Plain.giant)
            resolveAll()
            expect {
                Plain.giant.zone shouldBe Zone.Graveyard
                courtier.counters(Plain.p1p1) shouldBe if (wearer == courtier) counters else 0
                Plain.bear.counters(Plain.p1p1) shouldBe if (wearer == Plain.bear) counters else 0
            }
        }
    }

    // CR 603.5: a land may be put onto the battlefield tapped; another card just stays on top
    @Test
    fun spyglassPutsALandFromTheTop() {
        for (top in listOf("Forest", Plain.elf)) scenario {
            alice.battlefield(spyglass, Plain.bear)
            alice.library(top, "Island")
            attach(spyglass, Plain.bear)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(Plain.bear)
            resolveAll()
            if (top == "Forest") may(true)
            resolveAll()
            assertNull(pending)
            expect {
                top.zone shouldBe if (top == "Forest") Zone.Battlefield else Zone.Library
                if (top == "Forest") top.tapped shouldBe true
            }
        }
    }

    // CR 702.14c, 509.1b: only the defending player's own nonbasic land counts
    @Test
    fun bootsWalkPastAPlayerWithANonbasicLand() {
        for (defender in listOf("bob", "carol")) scenario(players = 3) {
            alice.battlefield(boots, Plain.ogre)
            bob.battlefield(Plain.bear, "Forest")
            carol.battlefield(Plain.elf, vale)
            attach(boots, Plain.ogre)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(Plain.ogre, defender = defender)
            allPass()
            if (defender == "bob") bob.blocks(Plain.bear to Plain.ogre) else assertFails { carol.blocks(Plain.elf to Plain.ogre) }
            advanceTo(TurnStep.EndOfCombat)
            expect {
                bob.life shouldBe 20
                carol.life shouldBe if (defender == "carol") 17 else 20
                Plain.bear.zone shouldBe if (defender == "bob") Zone.Graveyard else Zone.Battlefield
            }
        }
    }
}
