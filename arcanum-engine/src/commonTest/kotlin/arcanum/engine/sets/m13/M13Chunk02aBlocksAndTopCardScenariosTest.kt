package arcanum.engine.sets.m13

import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Magic 2013 chunk 02, first part, in play: the invented names carry the oracle text of Harbor Serpent, Vampire Nocturnus, Courtly Provocateur,
 * Predatory Rampage and Odric, Master Tactician. Stormtide Leviathan and Jace, Memory Adept are played in M15's chunk 04a and M14's chunk 02.
 */
class M13Chunk02aBlocksAndTopCardScenariosTest {
    private val coilfin = Cards.invent("Harbor Coilfin", "{4}{U}{U}", "Creature — Serpent", """
        Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
        This creature can't attack unless there are five or more Islands on the battlefield.
    """, "5/5")
    private val patriarch = Cards.invent("Nightmoor Patriarch", "{1}{B}{B}{B}", "Creature — Vampire", """
        Play with the top card of your library revealed.
        As long as the top card of your library is black, this creature and other Vampire creatures you control get +2/+1 and have flying.
    """, "3/3")
    private val instigator = Cards.invent("Courtroom Instigator", "{2}{U}", "Creature — Human Wizard", """
        {T}: Target creature attacks this turn if able.
        {T}: Target creature blocks this turn if able.
    """, "1/1")
    private val hour = Cards.invent("Rampant Hour of Teeth", "{3}{G}{G}", "Sorcery",
        "Creatures you control get +3/+3 until end of turn. Each creature your opponents control blocks this turn if able.")
    private val maren = Cards.invent("Maren, Field Tactician", "{2}{W}{W}", "Legendary Creature — Human Soldier", """
        First strike (This creature deals combat damage before creatures without first strike.)
        Whenever Maren and at least three other creatures attack, you choose which creatures block this combat and how those creatures block.
    """, "3/4")

    private val thrall = Cards.invent("Nightmoor Thrall", "{B}", "Creature — Vampire", "", "1/1")
    private val stray = Cards.invent("Nightmoor Stray", "{B}", "Creature — Vampire", "", "2/2")
    private val twoTone = Cards.invent("Sootflame Rite", "{B}{R}", "Instant", "You gain 1 life.")
    private val hollow = Cards.invent("Hollow Pale Thing", "{B}", "Creature — Eldrazi", "Devoid (This card has no color.)", "1/1")
    private val menacer = Cards.invent("Rowdy Gatecrusher", "{R}", "Creature — Ogre", "Menace", "3/3")
    private val lurker = Cards.invent("Underbrush Pouncer", "{0}", "Creature — Cat", "Flash", "1/1")
    private val latecomer = Cards.invent("Tardy Campfollower", "{0}", "Creature — Human", "", "1/1")
    private val encore = Cards.invent("Bugler's Encore", "{0}", "Sorcery",
        "Untap all creatures you control. After this main phase, there is an additional combat phase followed by an additional main phase.")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island") }
    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })
    /** Who chooses [player]'s blocks now. */
    private fun Scenario.chooses(player: ScenarioPlayer) = Host.decider(state, player.id)
    private fun Scenario.attack(by: ScenarioPlayer, vararg attacks: Pair<String, ScenarioPlayer>) =
        perform(Input.DeclareAttackers(by.id, attacks.map { (attacker, defender) -> Attack(card(attacker), TargetRef.Player(defender.id)) }))
    private fun refused(block: () -> Unit) { assertFailsWith<IllegalArgumentException> { block() } }

    // ---- Harbor Coilfin (Harbor Serpent)

    // CR 508.1c: the Islands of all players together
    @Test
    fun coilfinWaitsForFiveIslands() = scenario(players = 3) {
        alice.battlefield(coilfin)
        alice.lands("Island", 2)
        bob.lands("Island", 1)
        carol.lands("Island", 1)
        advanceTo(TurnStep.DeclareAttackers)
        refused { alice.attacks(coilfin, defender = "bob") }
    }

    // CR 702.14c: unblockable for the attacked player with an Island, not for the one without
    @Test
    fun coilfinSlipsPastThePlayerWithAnIsland() {
        for (defended in listOf("bob", "carol")) scenario(players = 3) {
            alice.battlefield(coilfin)
            alice.lands("Island", 3)
            bob.battlefield(Plain.bear, "Island", "Island")
            carol.battlefield(Plain.wall)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(coilfin, defender = defended)
            advanceTo(TurnStep.DeclareBlockers)
            if (defended == "bob") refused { bob.blocks(Plain.bear to coilfin) } else carol.blocks(Plain.wall to coilfin)
            advanceTo(TurnStep.EndOfCombat)
            expect { bob.life shouldBe if (defended == "bob") 15 else 20; carol.life shouldBe 20 }
        }
    }

    // ---- Nightmoor Patriarch (Vampire Nocturnus)

    // CR 611.3a, 613.4c, 704.5g: the bonus is there exactly while the card on top is black
    @Test
    fun patriarchsBonusFollowsTheTopCard() = scenario(players = 3) {
        alice.battlefield(patriarch, thrall, Plain.bear, Plain.looter, Plain.pinger)
        alice.library(Plain.doom, "Mountain", "Mountain")
        bob.battlefield(stray)
        expect {
            patriarch.power shouldBe 5
            patriarch.toughness shouldBe 4
            patriarch hasKeyword Keyword.Flying
            thrall.power shouldBe 3
            thrall.toughness shouldBe 2
            thrall hasKeyword Keyword.Flying
            Plain.bear.power shouldBe 2
            Plain.bear lacksKeyword Keyword.Flying
            stray.power shouldBe 2
            stray lacksKeyword Keyword.Flying
        }
        alice.activates(Plain.pinger, target = thrall)
        playOut()
        expect { alice.battlefield has thrall }
        alice.activates(Plain.looter)
        playOut()
        expect {
            alice.hand has Plain.doom
            alice.graveyard has thrall
            patriarch.power shouldBe 3
            patriarch lacksKeyword Keyword.Flying
        }
    }

    // CR 105.2, 604.3, 702.114a: a black and red card is black; an artifact and a card with devoid are colourless; no card is no black card
    @Test
    fun patriarchLooksForABlackCard() {
        for ((top, black) in listOf(twoTone to true, Plain.idol to false, hollow to false, Plain.bolt to false, null to false)) scenario {
            alice.battlefield(patriarch)
            if (top != null) alice.library(top)
            expect { patriarch.power shouldBe if (black) 5 else 3 }
        }
    }

    // CR 109.5: "your library" is its controller's, not its owner's
    @Test
    fun aStolenPatriarchLooksAtItsNewControllersLibrary() {
        for (thiefsIsBlack in listOf(true, false)) scenario {
            alice.battlefield(patriarch, thrall)
            alice.library(if (thiefsIsBlack) "Mountain" else Plain.doom)
            bob.battlefield(stray)
            bob.library(if (thiefsIsBlack) Plain.doom else "Mountain")
            effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(patriarch))
            expect {
                patriarch.controller shouldBe bob.id
                patriarch.power shouldBe if (thiefsIsBlack) 5 else 3
                stray.power shouldBe if (thiefsIsBlack) 4 else 2
                thrall.power shouldBe 1
            }
        }
    }

    // ---- Courtroom Instigator (Courtly Provocateur)

    // CR 508.1d: that creature attacks, whom is its controller's choice; the others are free
    @Test
    fun instigatorMakesACreatureAttackAnyone() = scenario(players = 3) {
        turn(number = 2, active = bob, step = TurnStep.Upkeep, priority = alice)
        libraries()
        alice.battlefield(instigator)
        bob.battlefield(Plain.bear, Plain.elf)
        alice.activates(instigator, ability = 0, target = Plain.bear)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        refused { attack(bob) }
        refused { attack(bob, Plain.elf to carol) }
        attack(bob, Plain.bear to carol)
        advanceTo(TurnStep.EndOfCombat)
        expect { alice.life shouldBe 20; carol.life shouldBe 18 }
    }

    // CR 509.1c, 802.4a: that creature blocks something that attacks its controller
    @Test
    fun instigatorMakesACreatureBlock() = scenario(players = 3) {
        libraries()
        alice.battlefield(instigator, Plain.ogre, Plain.giant)
        bob.battlefield(Plain.wall, Plain.turtle)
        alice.activates(instigator, ability = 1, target = Plain.wall)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        attack(alice, Plain.ogre to bob, Plain.giant to carol)
        advanceTo(TurnStep.DeclareBlockers)
        refused { bob.blocks() }
        refused { bob.blocks(Plain.turtle to Plain.ogre) }
        refused { bob.blocks(Plain.wall to Plain.giant) }
        bob.blocks(Plain.wall to Plain.ogre)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 20; carol.life shouldBe 15 }
    }

    // ---- Rampant Hour of Teeth (Predatory Rampage)

    // CR 611.2c: the bonus is for the creatures there as it resolves, the requirement for every creature of an opponent's this turn; 509.1a, c: the
    // defending player chooses how each of them blocks
    @Test
    fun theHourMakesEveryUntappedDefenderBlock() = scenario(players = 3) {
        libraries()
        alice.battlefield(Plain.bear, Plain.elf)
        alice.lands("Forest", 5)
        alice.hand(hour, latecomer)
        bob.battlefield(Plain.wall)
        bob.battlefield(Plain.giant, tapped = true)
        bob.hand(lurker)
        carol.battlefield(Plain.ogre)
        alice.casts(hour)
        playOut()
        alice.casts(latecomer)
        playOut()
        expect { Plain.bear.power shouldBe 5; latecomer.power shouldBe 1; Plain.ogre.power shouldBe 3 }
        alice.passes()
        bob.casts(lurker)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        attack(alice, Plain.bear to bob, Plain.elf to bob)
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(bob.id, chooses(bob))
        refused { bob.blocks() }
        refused { bob.blocks(Plain.wall to Plain.bear) }
        refused { bob.blocks(lurker to Plain.bear) }
        bob.blocks(Plain.wall to Plain.bear, lurker to Plain.elf)
        // Carol, whom nothing attacks, has nothing to declare
        assertEquals(true, state.combat?.blocksDecided)
    }

    // ---- Maren, Field Tactician (Odric, Master Tactician)

    // CR 509.1a, 802.4: the ability's controller chooses for each defending player in turn, also that nothing blocks; 509.1b: flying, menace and tapped
    // creatures bind her, and 802.4a: a creature blocks only what attacks its controller
    @Test
    fun marenChoosesTheBlocksOfEveryDefendingPlayer() = scenario(players = 3) {
        libraries()
        alice.battlefield(maren, Plain.flyer, menacer, Plain.elf)
        bob.battlefield(Plain.bear, Plain.giant)
        bob.battlefield(Plain.turtle, tapped = true)
        carol.battlefield(Plain.ogre, Plain.wall)
        advanceTo(TurnStep.DeclareAttackers)
        attack(alice, maren to bob, Plain.flyer to bob, menacer to bob, Plain.elf to carol)
        expect { stack.size shouldBe 1 }
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(alice.id, chooses(bob))
        assertTrue(Engine.options(state, bob.id, prefs).any { it is Input.DeclareBlockers && it.blocks.isEmpty() })
        refused { bob.blocks(Plain.bear to Plain.flyer) }
        refused { bob.blocks(Plain.bear to menacer) }
        refused { bob.blocks(Plain.turtle to maren) }
        refused { bob.blocks(Plain.bear to Plain.elf) }
        refused { carol.blocks() }
        bob.blocks(Plain.bear to maren)
        assertEquals(bob.id, chooses(bob))
        assertEquals(alice.id, chooses(carol))
        refused { carol.blocks(Plain.ogre to menacer) }
        carol.blocks()
        assertEquals(carol.id, chooses(carol))
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 15
            carol.life shouldBe 19
            bob.graveyard has Plain.bear
            alice.battlefield has maren
        }
    }

    // CR 113.7a, 509.1c: the choice stays hers though Maren has left; a creature that must block still must
    @Test
    fun aRequirementToBlockBindsTheChooser() = scenario(players = 3) {
        libraries()
        alice.battlefield(maren, instigator, Plain.elf, Plain.bear, Plain.turtle)
        bob.battlefield(Plain.giant, Plain.ogre, "Swamp")
        bob.hand(Plain.doom)
        alice.activates(instigator, ability = 1, target = Plain.giant)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        attack(alice, maren to bob, Plain.elf to bob, Plain.bear to bob, Plain.turtle to carol)
        playOut()
        alice.passes()
        bob.casts(Plain.doom, target = maren)
        playOut()
        expect { alice.graveyard has maren }
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(alice.id, chooses(bob))
        refused { bob.blocks() }
        refused { bob.blocks(Plain.ogre to Plain.elf) }
        refused { bob.blocks(Plain.giant to Plain.turtle) }
        bob.blocks(Plain.giant to Plain.elf)
        assertEquals(listOf(card(Plain.giant)), state.combat?.blockers?.map { it.id })
    }

    // CR 508.3a: Maren and two others aren't enough
    @Test
    fun marenNeedsThreeOthers() = scenario {
        libraries()
        alice.battlefield(maren, Plain.elf, Plain.bear, Plain.turtle)
        bob.battlefield(Plain.giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(maren, Plain.elf, Plain.bear)
        expect { stack.isEmpty() }
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(bob.id, chooses(bob))
    }

    // CR 511.2, 500.8: this combat only: in the next one of the turn the defending player chooses again
    @Test
    fun marensChoiceEndsWithTheCombat() = scenario {
        libraries()
        alice.battlefield(maren, Plain.elf, Plain.bear, Plain.ogre, Plain.turtle)
        alice.hand(encore)
        bob.battlefield(Plain.wall)
        alice.casts(encore)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(maren, Plain.elf, Plain.bear, Plain.ogre)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(alice.id, chooses(bob))
        bob.blocks()
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 11 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.turtle)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(bob.id, chooses(bob))
        bob.blocks(Plain.wall to Plain.turtle)
    }
}
