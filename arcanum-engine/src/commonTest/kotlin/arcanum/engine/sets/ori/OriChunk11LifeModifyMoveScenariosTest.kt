package arcanum.engine.sets.ori

import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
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
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Magic Origins chunk 11: losing life, power and toughness bonuses, moving cards, played. */
class OriChunk11LifeModifyMoveScenariosTest {
    private val shaman = Cards.invent("Shaman of the Bramble Choir", "{1}{B}{G}", "Creature — Elf Shaman",
        "When this creature enters, target opponent loses life equal to the number of Elves you control.", "3/2")
    private val knight = Cards.invent("Shrineblood Knight", "{1}{W}{B}", "Creature — Vampire Knight",
        "As long as you control an enchantment, this creature gets +1/+1 and has lifelink.", "3/2")
    private val foreman = Cards.invent("Foreman of the Brassworks", "{3}", "Artifact Creature — Construct",
        "Other artifact creatures you control get +1/+1.", "2/3")
    private val thane = Cards.invent("Maerwynn, Goldbough Thane", "{2}{G}{G}", "Legendary Creature — Elf Warrior",
        "Reach\nOther Elf creatures you control get +1/+1.\nWhenever Maerwynn attacks, you gain 1 life for each attacking Elf you control.", "3/4")
    private val tusker = Cards.invent("Bristleback Tusker", "{4}{R}", "Creature — Boar",
        "During your turn, this creature gets +2/+0 and has first strike.", "3/3")
    private val drakeling = Cards.invent("Stormclap Drakeling", "{2}{W}{U}", "Creature — Drake",
        "Flash\nFlying\nOther creatures you control with flying get +1/+1.", "2/3")
    private val packwolf = Cards.invent("Timberline Packwolf", "{1}{G}", "Creature — Wolf",
        "This creature gets +1/+1 for each other creature you control named Timberline Packwolf.", "2/2")
    private val horn = Cards.invent("Horn of the Vanguard", "{3}", "Artifact", "Attacking creatures you control get +1/+0.")
    private val veilmender = Cards.invent("Veilmender", "{2}{W}", "Creature — Human Wizard",
        "When this creature enters, you may return target enchantment card from your graveyard to your hand.", "2/2")
    private val unmaking = Cards.invent("Unmaking of Days", "{2}{U}", "Sorcery",
        "Each player shuffles their hand and graveyard into their library, then draws seven cards. If it's your turn, end the turn.")
    private val tide = Cards.invent("Receding Tide", "{X}{U}{U}", "Sorcery",
        "Return all nonland permanents with mana value X or less to their owners' hands.")
    private val jailer = Cards.invent("Corvane, Oathbound Jailer", "{3}{W}{W}", "Legendary Creature — Human Soldier",
        "Flash\nWhenever a creature deals combat damage to you, if Corvane entered this turn, exile that creature until Corvane leaves the battlefield.", "4/4")
    private val nothing = Cards.invent("Cast into Nothing", "{3}{U}", "Sorcery", "Return up to two target creatures to their owners' hands.")
    private val ragman = Cards.invent("Stitched Ragman", "{3}{U}{B}", "Creature — Zombie",
        "When this creature enters, return target instant, sorcery, or creature card from your graveyard to your hand.\n" +
            "If this creature would die, exile it instead.", "3/2")

    private val boar = Cards.invent("Bramble Boar O11", "{1}{G}", "Creature — Boar", "", "2/2")
    private val ogre = Cards.invent("Quarry Ogre O11", "{3}{R}", "Creature — Ogre", "", "3/4")
    private val elf = Cards.invent("Glade Elf O11", "{G}", "Creature — Elf", "", "1/1")
    private val fenElf = Cards.invent("Fen Elf O11", "{B}", "Creature — Elf", "", "1/1")
    private val bat = Cards.invent("Cave Bat O11", "{B}", "Creature — Bat", "Flying", "1/1")
    private val hawk = Cards.invent("Ridge Hawk O11", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val hound = Cards.invent("Tin Hound O11", "{1}", "Artifact Creature — Dog", "", "1/1")
    private val balloon = Cards.invent("Swelling Balloon O11", "{X}{G}", "Creature — Ooze", "", "3/3")
    private val palisade = Cards.invent("Quiet Palisade O11", "{1}{W}", "Enchantment", "")
    private val ledger = Cards.invent("Dirge Ledger O11", "{3}{W}", "Enchantment", "Whenever you draw a card, you gain 1 life.")
    private val hour = Cards.invent("Loose Hour O11", "{3}", "Artifact", "You may cast sorcery spells as though they had flash.")
    private val spark = Cards.invent("Stray Spark O11", "{R}", "Instant", "Stray Spark O11 deals 2 damage to any target.")
    private val verdict = Cards.invent("Curt Verdict O11", "{B}", "Instant", "Destroy target creature.")
    private val unravel = Cards.invent("Unravel O11", "{W}", "Instant", "Destroy target enchantment.")
    private val swell = Cards.invent("Sudden Swell O11", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")

    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.priorityTo(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }
    private fun Scenario.attack(by: ScenarioPlayer, vararg pairs: Pair<String, ScenarioPlayer>) =
        perform(Input.DeclareAttackers(by.id, pairs.map { (name, defender) -> Attack(card(name), TargetRef.Player(defender.id)) }))

    // ---- Losing life

    // CR 608.2h: counted as it resolves (one Elf died meanwhile), itself included, only yours; CR 115.1: only the target
    @Test
    fun shamanCountsYourElvesOnResolution() = scenario(players = 3) {
        alice.battlefield("Swamp", "Forest", "Forest", "Mountain", elf, fenElf, boar)
        alice.hand(shaman, spark)
        bob.battlefield(elf)
        alice.casts(shaman, paying = listOf("Swamp", "Forest", "Forest"))
        resolveAll()
        assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
        targets("carol")
        alice.casts(spark, target = fenElf)
        playOut()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    // ---- Power and toughness

    // CR 611.3a, 702.15b: both while you control an enchantment, an opponent's doesn't count, neither once it's gone
    @Test
    fun knightNeedsYourOwnEnchantment() = scenario {
        alice.battlefield(knight, palisade, "Plains")
        alice.hand(unravel)
        bob.battlefield(ledger)
        expect {
            knight.power shouldBe 4
            knight.toughness shouldBe 3
        }
        hits(knight)
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 24
        }
        alice.casts(unravel, target = palisade)
        playOut()
        expect {
            knight.power shouldBe 3
            knight.toughness shouldBe 2
            knight lacksKeyword Keyword.Lifelink.kind
        }
    }

    // CR 613.4c: not itself, but its twin; neither other creatures nor an opponent's
    @Test
    fun foremenRaiseEachOtherAndYourArtifactCreatures() = scenario {
        alice.battlefield(foreman, foreman, boar)
        bob.battlefield(hound)
        expect {
            card(foreman, 0).power shouldBe 3
            card(foreman, 0).toughness shouldBe 4
            card(foreman, 1).power shouldBe 3
            boar.power shouldBe 2
            hound.power shouldBe 1
        }
    }

    // CR 608.2h, 508.1k: herself and the Elf attacking another player, not the one at home or the attacking Boar
    @Test
    fun thaneCountsAttackingElves() = scenario(players = 3) {
        alice.battlefield(thane, elf, fenElf, boar)
        expect {
            thane.power shouldBe 3
            elf.power shouldBe 2
            elf.toughness shouldBe 2
            boar.power shouldBe 2
        }
        advanceTo(TurnStep.DeclareAttackers)
        attack(alice, thane to bob, elf to carol, boar to bob)
        playOut()
        expect { alice.life shouldBe 22 }
    }

    // CR 702.7b: on your turn it kills the blocker before it strikes back
    @Test
    fun tuskerStrikesFirstOnYourTurn() = scenario {
        alice.battlefield(tusker)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tusker)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to tusker)
        advanceTo(TurnStep.EndOfCombat)
        assertEquals(0, state.obj(card(tusker))!!.damage)
        expect {
            tusker.power shouldBe 5
            bob.graveyard has ogre
        }
    }

    // CR 611.3a: "your turn" is its controller's
    @Test
    fun tuskerIsPlainOnAnotherTurn() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(tusker)
        expect {
            tusker.power shouldBe 3
            tusker lacksKeyword Keyword.FirstStrike.kind
        }
    }

    // CR 702.8a, 613.4c: cast during the attack, it raises the flying blocker, not itself, a ground creature or the attacker
    @Test
    fun drakelingRaisesAFlyingBlocker() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(bat, boar, "Plains", "Plains", "Island", "Island")
        alice.hand(drakeling)
        bob.battlefield(hawk)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(hawk)
        priorityTo(alice)
        alice.casts(drakeling)
        playOut()
        expect {
            bat.power shouldBe 2
            bat.toughness shouldBe 2
            drakeling.power shouldBe 2
            boar.power shouldBe 2
            hawk.power shouldBe 2
        }
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(bat to hawk)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has bat
            bob.graveyard has hawk
        }
    }

    // CR 201.2, 613.4c: each counts the two others of yours, not Bob's
    @Test
    fun packwolvesCountTheirNamesakes() = scenario {
        alice.battlefield(packwolf, packwolf, packwolf, boar)
        bob.battlefield(packwolf)
        expect {
            (0..2).forEach {
                card(packwolf, it).power shouldBe 4
                card(packwolf, it).toughness shouldBe 4
            }
            card(packwolf, 3).power shouldBe 2
        }
    }

    // CR 508.1k, 506.4: only while attacking, only yours
    @Test
    fun hornRaisesOnlyAttackers() = scenario {
        alice.battlefield(horn, boar, ogre)
        alice.library("Plains")
        bob.battlefield(elf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        expect {
            boar.power shouldBe 3
            boar.toughness shouldBe 2
            ogre.power shouldBe 3
            elf.power shouldBe 1
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            boar.power shouldBe 2
            bob.life shouldBe 17
        }
    }

    // ---- Moving cards

    // CR 115.1, 603.5: only an enchantment card of your own graveyard; returned if you wish
    @Test
    fun veilmenderReturnsAnEnchantment() = scenario {
        alice.battlefield(*lands("Plains", 3))
        alice.hand(veilmender)
        alice.graveyard(palisade, ledger, boar)
        bob.graveyard(palisade)
        alice.casts(veilmender)
        resolveAll()
        assertEquals(2, decision<Decision.Targets>().options.size)
        targets(ledger)
        resolveAll()
        may(true)
        expect {
            alice.hand.names shouldBe listOf<String?>(ledger)
            alice.graveyard has palisade
        }
    }

    // CR 603.5
    @Test
    fun veilmenderMayReturnNothing() = scenario {
        alice.battlefield(*lands("Plains", 3))
        alice.hand(veilmender)
        alice.graveyard(palisade)
        alice.casts(veilmender)
        playOut(palisade, may = false)
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard has palisade
        }
    }

    // CR 725.1a (the draw triggers waiting for the Stack cease to exist), 725.1b (the spell is exiled), 725.1d (straight to cleanup), 514.2
    @Test
    fun unmakingOnYourTurnEndsIt() = scenario(players = 3) {
        alice.battlefield(ledger, boar, "Forest", *lands("Island", 3))
        alice.hand(unmaking, elf, swell)
        alice.graveyard(ogre, hawk)
        alice.library(*lands("Plains", 8))
        bob.hand(bat)
        bob.graveyard(boar)
        bob.library(*lands("Swamp", 8))
        carol.library(*lands("Mountain", 8))
        alice.casts(swell, target = boar)
        playOut()
        alice.casts(unmaking)
        allPass()
        assertEquals(2, state.turn.number)
        assertTrue(state.stack.isEmpty())
        assertEquals(20, alice.life, "no draw trigger was put onto the Stack")
        assertEquals(2, view()[state.battlefield.first { nameOf(state.obj(it)!!) == boar }]!!.characteristics!!.power)
        expect {
            alice.exile has unmaking
            alice.hand.size shouldBe 7
            alice.library.size shouldBe 5
            alice.graveyard.size shouldBe 0
            bob.hand.size shouldBe 7
            bob.library.size shouldBe 3
            bob.graveyard.size shouldBe 0
            carol.hand.size shouldBe 7
            carol.library.size shouldBe 1
        }
    }

    // CR 608.2n: on another player's turn the turn goes on, the draw triggers resolve and the card goes to the graveyard
    @Test
    fun unmakingOnAnotherTurnDoesntEndIt() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(ledger, hour, *lands("Island", 3))
        alice.hand(unmaking)
        alice.library(*lands("Plains", 8))
        bob.library(*lands("Swamp", 8))
        alice.casts(unmaking)
        playOut()
        assertEquals(TurnStep.PrecombatMain, state.turn.step)
        assertEquals(2, state.turn.number)
        expect {
            alice.life shouldBe 27
            alice.hand.size shouldBe 7
            alice.graveyard.names shouldBe listOf<String?>(unmaking)
            bob.hand.size shouldBe 7
        }
    }

    // CR 202.3e (X is 0 on the battlefield), 400.3: everybody's, a stolen one to its owner; lands and dearer ones stay
    @Test
    fun tideReturnsEverythingCheapToItsOwner() = scenario(players = 3) {
        alice.battlefield(elf, ledger, *lands("Island", 4))
        alice.hand(tide)
        bob.battlefield(balloon, ogre, palisade)
        carol.battlefield(hawk)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(hawk), duration = Duration.Indefinitely)
        alice.casts(tide, x = 2)
        playOut()
        expect {
            alice.hand.names shouldBe listOf<String?>(elf)
            alice.battlefield has ledger
            alice.battlefield has "Island"
            bob.hand.names.toSet() shouldBe setOf<String?>(balloon, palisade)
            bob.battlefield has ogre
            carol.hand.names shouldBe listOf<String?>(hawk)
        }
    }

    // CR 603.4, 610.3, 610.3c: the creatures that damaged you, not the one that hit Carol; they return under their owners' control
    @Test
    fun jailerHoldsThoseWhoHurtYouUntilHeLeaves() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield("Swamp", *lands("Plains", 5))
        alice.hand(jailer, verdict)
        bob.battlefield(ogre, boar)
        carol.battlefield(hawk)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(hawk), duration = Duration.Indefinitely)
        effect(bob, Mechanic.GainAbilities(listOf(Keyword.Haste)), on = listOf(hawk), duration = Duration.Indefinitely)
        advanceTo(TurnStep.DeclareAttackers)
        attack(bob, ogre to alice, hawk to alice, boar to carol)
        priorityTo(alice)
        alice.casts(jailer, paying = listOf("Plains", "Plains", "Plains", "Plains", "Plains"))
        playOut()
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            alice.life shouldBe 15
            carol.life shouldBe 18
            bob.exile has ogre
            carol.exile has hawk
            boar.zone shouldBe Zone.Battlefield
        }
        priorityTo(alice)
        alice.casts(verdict, target = jailer)
        playOut()
        expect {
            alice.graveyard has jailer
            ogre.controller shouldBe bob.id
            hawk.controller shouldBe carol.id
        }
    }

    // CR 603.4: he entered on an earlier turn, so nothing triggers
    @Test
    fun jailerOfAnEarlierTurnHoldsNobody() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(jailer)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre)
        advanceTo(TurnStep.CombatDamage)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.life shouldBe 17
            ogre.zone shouldBe Zone.Battlefield
        }
    }

    // CR 610.3b: he left before the ability resolved: the creature doesn't move
    @Test
    fun jailerGoneBeforeResolutionHoldsNobody() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Swamp", *lands("Plains", 5))
        alice.hand(jailer, verdict)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre)
        priorityTo(alice)
        alice.casts(jailer, paying = listOf("Plains", "Plains", "Plains", "Plains", "Plains"))
        playOut()
        advanceTo(TurnStep.CombatDamage)
        assertEquals(1, state.stack.size)
        priorityTo(alice)
        alice.casts(verdict, target = jailer)
        playOut()
        expect {
            alice.graveyard has jailer
            ogre.zone shouldBe Zone.Battlefield
            bob.exile.size shouldBe 0
        }
    }

    // CR 115.6, 400.3: a stolen creature goes to its owner's hand, not its controller's
    @Test
    fun nothingReturnsTwoCreaturesToTheirOwners() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 4))
        alice.hand(nothing)
        bob.battlefield(ogre, boar)
        carol.battlefield(hawk)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(hawk), duration = Duration.Indefinitely)
        alice.casts(nothing, targets = listOf(ogre, hawk))
        playOut()
        expect {
            bob.hand.names shouldBe listOf<String?>(ogre)
            carol.hand.names shouldBe listOf<String?>(hawk)
            bob.battlefield has boar
        }
    }

    // CR 115.1, 614.6: any of the three types of your own graveyard; dying, it's exiled
    @Test
    fun ragmanReturnsACardAndIsExiledInsteadOfDying() = scenario {
        alice.battlefield("Mountain", *lands("Island", 3), "Swamp", "Swamp")
        alice.hand(ragman)
        alice.graveyard(spark, tide, boar, "Forest", palisade)
        bob.graveyard(elf)
        alice.casts(ragman, paying = listOf("Island", "Island", "Island", "Swamp", "Swamp"))
        resolveAll()
        assertEquals(setOf(target(spark), target(tide), target(boar)), decision<Decision.Targets>().options.toSet())
        targets(spark)
        playOut()
        expect { alice.hand has spark }
        alice.casts(spark, target = ragman)
        playOut()
        expect {
            alice.exile has ragman
            alice.graveyard lacks ragman
        }
    }
}
