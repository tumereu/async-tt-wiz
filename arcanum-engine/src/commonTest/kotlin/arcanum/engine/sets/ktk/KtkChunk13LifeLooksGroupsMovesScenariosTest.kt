package arcanum.engine.sets.ktk

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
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
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/** KTK chunk 13: life gained and lost, looks at the top cards, creatures changed as a group, and cards moved between zones. */
class KtkChunk13LifeLooksGroupsMovesScenariosTest {
    private val flayer = Cards.invent("Mirebrood Flayer", "{3}{G}", "Creature — Snake Shaman",
        "Whenever a creature you control with toughness 4 or greater dies, you gain 4 life.", "3/4")
    private val disclosure = Cards.invent("Galling Disclosure", "{3}{B}", "Sorcery",
        "Look at the top four cards of your library. Put two of them into your hand and the rest into your graveyard. You lose 2 life.")
    private val rampart = Cards.invent("Bowmen's Rampart", "{1}{G}", "Creature — Wall", "Defender\n{1}{B}, {T}: Each opponent loses 1 life.", "0/5")
    private val leech = Cards.invent("Ghoulbloom Leech", "{2}{B}", "Creature — Vampire",
        "Whenever a creature you control with toughness 4 or greater dies, each opponent loses 2 life and you gain 2 life.\n" +
            "{2}{B}, Sacrifice another creature: Put a +1/+1 counter on this creature.", "2/2")
    private val blade = Cards.invent("Captain of the Blade", "{W}{B}", "Creature — Human Warrior", "Other Warrior creatures you control get +1/+0.", "3/2")
    private val shield = Cards.invent("Captain of the Shield", "{W}{B}", "Creature — Human Warrior", "Other Warrior creatures you control get +0/+1.", "2/3")
    private val sentinels = Cards.invent("Sentinels of the Zephyr", "{3}{W}", "Creature — Bird Soldier", """
        Flying
        This creature gets +1/+1 for each other creature you control with a +1/+1 counter on it.
        {3}{W}: Put a +1/+1 counter on target creature.
    """, "3/4")
    private val plunder = Cards.invent("Reavers' Plunder", "{3}{B}", "Enchantment",
        "Creatures you control get +1/+0.\nWhenever a Warrior you control deals combat damage to a player, you may pay 1 life. If you do, draw a card.")
    private val designs = Cards.invent("Hidden Designs", "{G}{U}", "Enchantment",
        "Face-down creatures you control get +0/+1.\nWhenever a permanent you control is turned face up, draw a card.")
    private val veilwalker = Cards.invent("Dusk Veilwalker", "{2}{G}", "Creature — Human Scout", "Morph {G}", "3/3")
    private val dunescaleCharm = Cards.invent("Dunescale Charm", "{W}{B}{G}", "Instant", """
        Choose one —
        • Exile target creature with power 3 or greater.
        • You draw two cards and you lose 2 life.
        • Distribute two +1/+1 counters among one or two target creatures.
    """)
    private val repository = Cards.invent("Skull Repository", "{2}", "Artifact",
        "{2}, Exile this artifact: Target player shuffles their graveyard into their library. Draw a card.")
    private val strike = Cards.invent("Strike from Memory", "{W}", "Instant", "Exile target enchantment.")
    private val windmonkCharm = Cards.invent("Windmonk Charm", "{U}{R}{W}", "Instant", """
        Choose one —
        • Put target creature on top of its owner's library.
        • Windmonk Charm deals 4 damage to target opponent or planeswalker.
        • Creatures you control get +1/+1 and gain lifelink until end of turn.
    """)
    private val meadow = Cards.invent("Stasis Meadow", "{1}{W}", "Enchantment",
        "When this enchantment enters, you may exile target creature with toughness 3 or greater until this enchantment leaves the battlefield. " +
            "(That creature returns under its owner's control.)")
    private val opulence = Cards.invent("Ruinous Opulence", "{X}{B}{G}{U}", "Sorcery",
        "Target opponent exiles the top X cards of their library. You may cast any number of spells with mana value X or less from among them " +
            "without paying their mana costs.")
    private val keeper = Cards.invent("Keeper of the Gaze", "{2}{U}{R}{W}", "Creature — Djinn Wizard",
        "When this creature enters, return target noncreature, nonland card from your graveyard to your hand.", "3/3")
    private val eddies = Cards.invent("Twin Eddies", "{4}{U}{U}", "Instant", "Return up to two target creatures to their owners' hands.")

    /** Three lands of each basic type. */
    private fun ScenarioPlayer.lands() = listOf("Plains", "Island", "Swamp", "Mountain", "Forest").forEach { battlefield(it, it, it) }

    private fun Scenario.attackBob(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
    }

    /** [player] turns [name] face up for its morph cost (CR 702.37e, 116.2b). */
    private fun Scenario.turnUp(name: String, player: ScenarioPlayer) {
        perform(Engine.options(state, player.id).filterIsInstance<Input.Activate>().single { it.source == card(name) })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    // CR 603.10a: the toughness it died with, the Flayer's own death too; not a smaller creature's nor an opponent's
    @Test
    fun theFlayerCountsYourToughCreatures() {
        for ((victim, grown, life) in listOf(Triple(Plain.turtle, false, 24), Triple(flayer, false, 24), Triple(Plain.ogre, false, 20),
            Triple(Plain.ogre, true, 24), Triple(Plain.giant, false, 20))) scenario {
            alice.lands()
            alice.battlefield(flayer, Plain.turtle, Plain.ogre)
            alice.hand(Plain.growth, Plain.doom)
            bob.battlefield(Plain.giant)
            if (grown) alice.casts(Plain.growth, target = victim)
            resolveAll()
            alice.casts(Plain.doom, target = victim)
            resolveAll()
            expect {
                victim.zone shouldBe Zone.Graveyard
                alice.life shouldBe life
                bob.life shouldBe 20
            }
        }
    }

    // CR 608.2c
    @Test
    fun theDisclosureKeepsTwoOfFour() = scenario {
        alice.lands()
        alice.hand(disclosure)
        alice.library(Plain.bear, Plain.heal, Plain.idol, Plain.elf, Plain.ogre)
        alice.casts(disclosure)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(2 to 2, choice.min to choice.max)
        assertEquals(listOf(Plain.bear, Plain.heal, Plain.idol, Plain.elf).map { card(it) }.toSet(), choice.options.toSet())
        alice.chooses(Plain.heal, Plain.elf)
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf(Plain.heal, Plain.elf)
            alice.graveyard.names.toSet() shouldBe setOf(disclosure, Plain.bear, Plain.idol)
            alice.library.names shouldBe listOf(Plain.ogre)
            alice.life shouldBe 18
        }
    }

    // CR 609.3: a single card goes to the hand, and the life is lost
    @Test
    fun theDisclosureWithOneCardLeft() = scenario {
        alice.lands()
        alice.hand(disclosure)
        alice.library(Plain.bear)
        alice.casts(disclosure)
        playOut(Plain.bear)
        expect {
            alice.hand.names shouldBe listOf(Plain.bear)
            alice.library.size shouldBe 0
            alice.life shouldBe 18
        }
    }

    // CR 102.2, 119.3
    @Test
    fun theRampartDrainsEachOpponent() = scenario(players = 3) {
        alice.lands()
        alice.battlefield(rampart)
        alice.activates(rampart)
        resolveAll()
        expect {
            rampart.tapped shouldBe true
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 602.2b, 603.3b: sacrificed as a cost, so the drain resolves first; you gain 2 once, however many opponents there are
    @Test
    fun theLeechFeedsOnToughCreatures() {
        for ((meal, tough) in listOf(Plain.turtle to true, Plain.ogre to false)) scenario(players = 3) {
            alice.lands()
            alice.battlefield(leech, Plain.turtle, Plain.ogre)
            alice.activates(leech, choosing = listOf(meal))
            expect {
                meal.zone shouldBe Zone.Graveyard
                stack.size shouldBe if (tough) 2 else 1
            }
            if (tough) {
                resolve()
                expect { leech.counters(Plain.p1p1) shouldBe 0 }
            }
            expect {
                alice.life shouldBe if (tough) 22 else 20
                for (opponent in listOf(bob, carol)) opponent.life shouldBe if (tough) 18 else 20
            }
            resolveAll()
            expect { leech.power shouldBe 3 }
        }
    }

    // CR 118.3: "another creature": it can't be sacrificed to its own ability, nor can an opponent's creature
    @Test
    fun theLeechNeedsAnotherCreature() {
        for (another in listOf(true, false)) scenario {
            alice.lands()
            alice.battlefield(leech)
            (if (another) alice else bob).battlefield(Plain.bear)
            assertEquals(another, leech in activatable())
        }
    }

    // CR 613.4c, 109.5: each other Warrior of yours, no other creature and no opponent's Warrior
    @Test
    fun theCaptainsLeadOtherWarriors() = scenario {
        alice.battlefield(blade, blade, Plain.bear)
        bob.battlefield(shield, Plain.ogre)
        expect {
            repeat(2) {
                card(blade, it).power shouldBe 4
                card(blade, it).toughness shouldBe 2
            }
            shield.power shouldBe 2
            shield.toughness shouldBe 3
            for (other in listOf(Plain.bear to 2, Plain.ogre to 3)) {
                other.first.power shouldBe other.second
                other.first.toughness shouldBe other.second
            }
        }
    }

    // CR 613.4c, 704.5g: together both are 3/3; with the Shield gone, two damage is enough for the Blade
    @Test
    fun theCaptainsLeadEachOther() = scenario {
        alice.lands()
        alice.battlefield(blade, shield)
        alice.hand(Plain.shock, Plain.doom)
        expect {
            for (captain in listOf(blade, shield)) {
                captain.power shouldBe 3
                captain.toughness shouldBe 3
            }
        }
        alice.casts(Plain.shock, target = blade)
        resolveAll()
        expect { blade.zone shouldBe Zone.Battlefield }
        alice.casts(Plain.doom, target = shield)
        resolveAll()
        expect { blade.zone shouldBe Zone.Graveyard }
    }

    // CR 613.4c, 122.1: creatures with a +1/+1 counter, not counters; not itself, another kind of counter or an opponent's creature
    @Test
    fun theSentinelsCountOtherCreaturesWithCounters() {
        for ((grown, size) in listOf(Plain.ogre to 5, sentinels to 5, Plain.bear to 4, Plain.giant to 4)) scenario {
            alice.lands()
            alice.battlefield(sentinels, Plain.ogre)
            alice.battlefield(Plain.bear, counters = listOf(Plain.p1p1 to 2))
            alice.battlefield(Plain.turtle, counters = listOf(CounterKind.PowerToughness(-1, -1) to 1))
            bob.battlefield(Plain.giant, counters = listOf(Plain.p1p1 to 1))
            expect {
                sentinels.power shouldBe 4
                sentinels.toughness shouldBe 5
            }
            alice.activates(sentinels, target = grown)
            resolveAll()
            expect {
                sentinels.power shouldBe size
                sentinels.toughness shouldBe size + 1
            }
        }
    }

    // CR 510.2, 603.2, 118.12: the Warrior's damage alone triggers, and the card costs 1 life
    @Test
    fun thePlunderDrawsForAWarrior() {
        for (pays in listOf(true, false)) scenario {
            alice.battlefield(plunder, blade, Plain.bear)
            alice.library("Island", "Forest")
            attackBob(blade, Plain.bear)
            while (state.stack.isEmpty()) passPriority()
            assertEquals(TurnStep.CombatDamage, state.turn.step)
            assertEquals(1, state.stack.size)
            playOut(may = pays)
            expect {
                // 3 + 1 and 2 + 1
                bob.life shouldBe 13
                alice.life shouldBe if (pays) 19 else 20
                alice.hand.names shouldBe if (pays) listOf("Island") else emptyList()
            }
        }
    }

    // CR 708.2a, 708.8, 109.5: a face-down 2/2 is a 2/3 until it is turned up, which draws a card; an opponent's does neither
    @Test
    fun theDesignsHelpYourFaceDownCreatures() {
        for (yours in listOf(true, false)) scenario {
            val player = if (yours) alice else bob
            turn(active = player)
            alice.battlefield(designs, Plain.bear)
            alice.library("Island", "Island")
            player.battlefield("Forest")
            player.battlefield(veilwalker, faceDown = true)
            expect {
                veilwalker.power shouldBe 2
                veilwalker.toughness shouldBe if (yours) 3 else 2
                Plain.bear.toughness shouldBe 2
            }
            turnUp(veilwalker, player)
            assertEquals(if (yours) 1 else 0, state.stack.size)
            resolveAll()
            expect {
                veilwalker.power shouldBe 3
                veilwalker.toughness shouldBe 3
                alice.hand.size shouldBe if (yours) 1 else 0
                bob.hand.size shouldBe 0
            }
        }
    }

    // CR 115.1, 208.1
    @Test
    fun theDunescaleCharmExilesAStrongCreature() = scenario {
        alice.lands()
        alice.battlefield(Plain.giant)
        alice.hand(dunescaleCharm)
        bob.battlefield(Plain.bear, Plain.turtle, Plain.ogre)
        alice.casts(dunescaleCharm, modes = listOf(0))
        assertEquals(setOf(target(Plain.giant), target(Plain.ogre)), decision<Decision.Targets>().options.toSet())
        targets(Plain.ogre)
        playOut()
        expect { bob.exile.names shouldBe listOf(Plain.ogre) }
    }

    @Test
    fun theDunescaleCharmDrawsTwo() = scenario {
        alice.lands()
        alice.hand(dunescaleCharm)
        alice.library("Island", "Forest", "Swamp")
        alice.casts(dunescaleCharm, modes = listOf(1))
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf("Island", "Forest")
            alice.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    // CR 601.2d, 608.2b: two on one creature or one on each; the share of a target that is gone is lost
    @Test
    fun theDunescaleCharmDistributesTwoCounters() {
        for ((chosen, response) in listOf(listOf(Plain.elf) to false, listOf(Plain.elf, Plain.bear) to false, listOf(Plain.elf, Plain.bear) to true)) scenario {
            alice.lands()
            alice.battlefield(Plain.elf, Plain.bear)
            alice.hand(dunescaleCharm, Plain.doom)
            alice.casts(dunescaleCharm, modes = listOf(2), targets = chosen)
            if (pending is Decision.Divide) answer(Answer.Division(chosen.map { arcanum.engine.decision.Share(target(it), 2 / chosen.size) }))
            while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            expect { stack.names shouldBe listOf(dunescaleCharm) }
            if (response) alice.casts(Plain.doom, target = Plain.bear)
            resolveAll()
            expect {
                Plain.elf.counters(Plain.p1p1) shouldBe 2 / chosen.size
                Plain.bear.zone shouldBe if (response) Zone.Graveyard else Zone.Battlefield
                if (!response) Plain.bear.counters(Plain.p1p1) shouldBe chosen.size - 1
            }
        }
    }

    // CR 701.24a, 608.2c: the exiled Repository isn't shuffled in, and the draw comes after the shuffle: an empty library has the graveyard's card
    @Test
    fun theRepositoryRefillsALibraryThenDraws() {
        for (whose in listOf("alice", "bob")) scenario {
            alice.battlefield("Swamp", "Swamp", repository)
            alice.graveyard(Plain.heal)
            if (whose == "bob") alice.library("Island")
            bob.graveyard(Plain.bear, Plain.elf)
            bob.library("Forest")
            alice.activates(repository, target = whose)
            expect { alice.exile.names shouldBe listOf(repository) }
            resolveAll()
            expect {
                alice.hand.names shouldBe listOf(if (whose == "alice") Plain.heal else "Island")
                alice.graveyard.size shouldBe if (whose == "alice") 0 else 1
                alice.library.size shouldBe 0
                bob.graveyard.size shouldBe if (whose == "bob") 0 else 2
                bob.library.names.toSet() shouldBe if (whose == "bob") setOf("Forest", Plain.bear, Plain.elf) else setOf("Forest")
            }
        }
    }

    // CR 401.3, 108.3: its owner's library, not its controller's
    @Test
    fun theWindmonkCharmPutsACreatureOnItsOwnersLibrary() = scenario {
        alice.lands()
        alice.hand(windmonkCharm)
        alice.library("Island")
        bob.battlefield(Plain.bear)
        bob.library("Forest")
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(Plain.bear), duration = Duration.Indefinitely)
        expect { Plain.bear.controller shouldBe alice.id }
        alice.casts(windmonkCharm, modes = listOf(0), target = Plain.bear)
        resolveAll()
        expect {
            bob.library.names shouldBe listOf(Plain.bear, "Forest")
            alice.library.names shouldBe listOf("Island")
        }
    }

    // CR 115.4, 120.3c: any opponent or any planeswalker, neither yourself nor a creature
    @Test
    fun theWindmonkCharmHitsAnOpponentOrAPlaneswalker() {
        for (hit in listOf("carol", Plain.walker)) scenario(players = 3) {
            alice.lands()
            alice.battlefield(Plain.bear)
            alice.hand(windmonkCharm)
            bob.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 5))
            alice.casts(windmonkCharm, modes = listOf(1))
            assertEquals(setOf(target("bob"), target("carol"), target(Plain.walker)), decision<Decision.Targets>().options.toSet())
            targets(hit)
            playOut()
            expect {
                carol.life shouldBe if (hit == "carol") 16 else 20
                bob.life shouldBe 20
                Plain.walker.counters(CounterKind.Loyalty) shouldBe if (hit == "carol") 5 else 1
            }
        }
    }

    // CR 611.2c, 702.15b, 514.2: the creatures you control as it resolves, until end of turn
    @Test
    fun theWindmonkCharmGrowsYourCreatures() = scenario {
        alice.lands()
        alice.battlefield(Plain.bear, Plain.turtle)
        alice.hand(windmonkCharm, Plain.elf)
        bob.battlefield(Plain.ogre)
        alice.casts(windmonkCharm, modes = listOf(2))
        resolveAll()
        alice.casts(Plain.elf)
        resolveAll()
        expect {
            Plain.elf.power shouldBe 1
            Plain.elf lacksKeyword Keyword.Lifelink.kind
            Plain.ogre.power shouldBe 3
            Plain.ogre lacksKeyword Keyword.Lifelink.kind
            Plain.turtle.toughness shouldBe 5
        }
        attackBob(Plain.bear, Plain.turtle)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 15
            alice.life shouldBe 25
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            Plain.bear.power shouldBe 2
            Plain.bear lacksKeyword Keyword.Lifelink.kind
        }
    }

    // CR 610.3, 610.3c: exiled if you wish, and back under its owner's control once the enchantment is gone
    @Test
    fun theMeadowHoldsACreatureUntilItLeaves() {
        for (exiles in listOf(true, false)) scenario {
            alice.lands()
            alice.hand(meadow, strike)
            alice.battlefield(Plain.turtle)
            bob.battlefield(Plain.ogre, Plain.bear)
            effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(Plain.ogre), duration = Duration.Indefinitely)
            alice.casts(meadow)
            resolveAll()
            assertEquals(setOf(target(Plain.turtle), target(Plain.ogre)), decision<Decision.Targets>().options.toSet())
            targets(Plain.ogre)
            playOut(may = exiles)
            expect {
                Plain.ogre.zone shouldBe if (exiles) Zone.Exile else Zone.Battlefield
                Plain.turtle.zone shouldBe Zone.Battlefield
            }
            alice.casts(strike, target = meadow)
            resolveAll()
            expect {
                meadow.zone shouldBe Zone.Exile
                Plain.ogre.zone shouldBe Zone.Battlefield
                Plain.ogre.controller shouldBe if (exiles) bob.id else alice.id
            }
        }
    }

    // CR 610.3b: gone before its trigger resolves, it exiles nothing
    @Test
    fun theMeadowGoneInResponseExilesNothing() = scenario {
        alice.lands()
        alice.hand(meadow)
        bob.battlefield("Plains", Plain.ogre, Plain.turtle)
        bob.hand(strike)
        alice.casts(meadow)
        resolveAll()
        targets(Plain.ogre)
        alice.passes()
        bob.casts(strike, target = meadow)
        playOut()
        expect {
            meadow.zone shouldBe Zone.Exile
            Plain.ogre.zone shouldBe Zone.Battlefield
        }
    }

    // CR 107.3a, 608.2g, 305.9, 110.2a: spells of mana value X or less, never the land; yours to cast and control, their owner's in the graveyard
    @Test
    fun theOpulenceCastsFromAnOpponentsLibrary() {
        for (cast in listOf(listOf(Plain.heal, Plain.ogre), listOf(Plain.ogre), emptyList())) scenario(players = 3) {
            alice.lands()
            alice.hand(opulence)
            bob.library("Swamp")
            carol.library("Forest", Plain.heal, Plain.giant, Plain.ogre, Plain.bear)
            alice.casts(opulence, x = 4, target = "carol")
            resolveAll()
            assertEquals(setOf(card(Plain.heal), card(Plain.ogre)), decision<Decision.ChooseObjects>().options.toSet())
            alice.chooses(*cast.toTypedArray())
            playOut(*cast.toTypedArray())
            expect {
                carol.exile.names.toSet() shouldBe setOf("Forest", Plain.heal, Plain.giant, Plain.ogre) - cast.toSet()
                carol.library.names shouldBe listOf(Plain.bear)
                bob.library.size shouldBe 1
                alice.life shouldBe if (Plain.heal in cast) 22 else 20
                carol.graveyard.names shouldBe if (Plain.heal in cast) listOf(Plain.heal) else emptyList()
                if (Plain.ogre in cast) Plain.ogre.controller shouldBe alice.id
                alice.graveyard.names shouldBe listOf(opulence)
            }
        }
    }

    // CR 115.1, 205.2: neither a creature card (an artifact creature is one) nor a land card, and only from your own graveyard
    @Test
    fun theKeeperReturnsANoncreatureNonlandCard() = scenario {
        alice.lands()
        alice.hand(keeper)
        alice.graveyard(Plain.bear, "Island", Plain.golem, Plain.idol, Plain.heal)
        bob.graveyard(Plain.shock)
        alice.casts(keeper)
        resolveAll()
        assertEquals(setOf(target(Plain.idol), target(Plain.heal)), decision<Decision.Targets>().options.toSet())
        targets(Plain.heal)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(Plain.heal)
            alice.graveyard.size shouldBe 4
        }
    }

    // CR 115.6, 400.3: none, one or two creatures, each to its owner's hand
    @Test
    fun theEddiesReturnUpToTwoCreatures() {
        for (chosen in listOf(emptyList(), listOf(Plain.ogre), listOf(Plain.bear, Plain.ogre))) scenario {
            alice.lands()
            alice.battlefield(Plain.bear)
            alice.hand(eddies)
            bob.battlefield(Plain.ogre, Plain.giant)
            alice.casts(eddies)
            val choice = decision<Decision.Targets>()
            assertEquals(0 to 2, choice.min to choice.max)
            assertEquals(setOf(target(Plain.bear), target(Plain.ogre), target(Plain.giant)), choice.options.toSet())
            targets(*chosen.toTypedArray())
            playOut()
            expect {
                eddies.zone shouldBe Zone.Graveyard
                alice.hand.names shouldBe listOf(Plain.bear).filter { it in chosen }
                bob.hand.names shouldBe listOf(Plain.ogre).filter { it in chosen }
                Plain.giant.zone shouldBe Zone.Battlefield
            }
        }
    }
}
