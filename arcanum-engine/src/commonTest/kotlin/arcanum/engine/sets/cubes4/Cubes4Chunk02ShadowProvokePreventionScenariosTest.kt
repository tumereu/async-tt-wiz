package arcanum.engine.sets.cubes4

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Cubes4 chunk 02 in play: shadow beside another restriction or requirement, a provoking creature that neither deals nor is dealt combat damage,
 * protection from monocolored, damage from sources of a chosen colour prevented for everyone, and an upkeep cost in life.
 */
class Cubes4Chunk02ShadowProvokePreventionScenariosTest {
    private val stalker = Cards.invent("Umbral Stalker", "{B}{B}", "Creature — Dauthi Soldier", """
        Shadow (This creature can block or be blocked by only creatures with shadow.)
        This creature attacks each combat if able.
    """, "2/2")
    private val terror = Cards.invent("Umbral Terror", "{1}{B}", "Creature — Dauthi Horror", """
        Shadow (This creature can block or be blocked by only creatures with shadow.)
        This creature can't be blocked by white creatures.
    """, "2/1")
    private val prowler = Cards.invent("Riftbank Prowler", "{1}{U}", "Creature — Kor Rogue", """
        Shadow (This creature can block or be blocked by only creatures with shadow.)
        Whenever this creature deals damage to an opponent, draw a card, then discard a card.
    """, "1/1")
    private val fencer = Cards.invent("Taunting Fencer", "{W}", "Creature — Human Soldier", """
        Provoke (Whenever this creature attacks, you may have target creature defending player controls untap and block it if able.)
        {1}{W}: Prevent all combat damage that would be dealt to and dealt by this creature this turn.
    """, "1/1")
    private val keeper = Cards.invent("Keeper of the Concord", "{3}{W}", "Creature — Spirit", "Protection from monocolored", "2/3")
    private val veils = Cards.invent("Spectral Veils", "{2}{W}", "Instant", """
        Prevent all damage that sources of the color of your choice would deal this turn.
        Flashback—Tap an untapped white creature you control. (You may cast this card from your graveyard for its flashback cost. Then exile it.)
    """)
    private val gnawer = Cards.invent("Ravening Gravegnawer", "{B}", "Creature — Zombie",
        "At the beginning of your upkeep, tap this creature unless you pay 1 life.", "2/2")

    private val whiteShade = Cards.invent("Cubes4 White Shade", "{W}", "Creature — Spirit", "Shadow", "1/1")
    private val blackShade = Cards.invent("Cubes4 Black Shade", "{B}", "Creature — Spirit", "Shadow", "1/1")
    private val ogre = Cards.invent("Cubes4 Red Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val shaman = Cards.invent("Cubes4 Gruul Shaman", "{R}{G}", "Creature — Human Shaman", "", "2/2")
    private val boar = Cards.invent("Cubes4 Green Boar", "{3}{G}", "Creature — Boar", "", "4/4")
    private val golem = Cards.invent("Cubes4 Golem", "{3}", "Artifact Creature — Golem", "", "3/3")
    private val cleric = Cards.invent("Cubes4 White Cleric", "{W}", "Creature — Human Cleric", "", "1/1")
    private val bolt = Cards.invent("Cubes4 Red Bolt", "{R}", "Instant", "Cubes4 Red Bolt deals 2 damage to any target.")
    private val goldDoom = Cards.invent("Cubes4 Gold Doom", "{W}{B}", "Instant", "Destroy target creature.")
    private val blackDoom = Cards.invent("Cubes4 Black Doom", "{B}", "Instant", "Destroy target creature.")
    private val greyDoom = Cards.invent("Cubes4 Grey Doom", "{1}", "Instant", "Destroy target creature.")
    private val dye = Cards.invent("Cubes4 Dye", "{G}", "Instant", "Target creature becomes the color of your choice until end of turn.")

    private fun Scenario.damageOn(name: String) = view()[card(name)]!!.obj!!.damage

    // CR 508.1d
    @Test
    fun stalkerMustAttack() = scenario {
        alice.battlefield(stalker)
        bob.battlefield(boar)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks() }
    }

    // CR 702.28b, 509.1b: both restrictions hold, so a white creature with shadow can't block it either
    @Test
    fun terrorIsNotBlockedByAWhiteCreatureWithShadow() = scenario {
        alice.battlefield(terror)
        bob.battlefield(whiteShade, blackShade)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(terror)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(whiteShade to terror) }
    }

    @Test
    fun terrorIsBlockedByABlackCreatureWithShadow() = scenario {
        alice.battlefield(terror)
        bob.battlefield(whiteShade, blackShade)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(terror)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(blackShade to terror)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 20
            alice.graveyard has terror
        }
    }

    // CR 608.2c: first the card, then a discard among all of them
    @Test
    fun prowlerDrawsThenDiscards() = scenario {
        alice.battlefield(prowler)
        bob.battlefield(boar)
        alice.hand("Swamp", "Mountain")
        alice.library("Island")
        hits(prowler)
        assertEquals(3, decision<Decision.ChooseObjects>().options.size)
        alice.chooses("Swamp")
        expect {
            bob.life shouldBe 19
            alice.hand has "Island"
            alice.hand has "Mountain"
            alice.graveyard has "Swamp"
        }
    }

    /** Alice's Fencer attacks Bob and provokes his tapped creature, which blocks it. */
    private fun Scenario.provokes(blocker: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(fencer)
        playOut(blocker)
        expect { blocker.tapped shouldBe false }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(blocker to fencer)
    }

    // CR 702.39a, 615.1a, 510.2: the provoked creature blocks, and neither is dealt damage; it stays blocked, so Bob isn't either
    @Test
    fun fencerProvokesAndNeitherIsDamaged() = scenario {
        alice.battlefield(fencer, "Plains", "Plains")
        bob.battlefield(ogre, tapped = true)
        provokes(ogre)
        alice.activates(fencer)
        playOut()
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(0, damageOn(fencer))
        assertEquals(0, damageOn(ogre))
        expect { bob.life shouldBe 20 }
    }

    @Test
    fun fencerDiesWithoutItsShield() = scenario {
        alice.battlefield(fencer, "Plains", "Plains")
        bob.battlefield(ogre, tapped = true)
        provokes(ogre)
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(1, damageOn(ogre))
        expect { alice.graveyard has fencer }
    }

    // CR 615.1a: only combat damage is prevented
    @Test
    fun fencerIsStillDealtOtherDamage() = scenario {
        alice.battlefield(fencer, "Plains", "Plains")
        bob.battlefield("Mountain")
        bob.hand(bolt)
        alice.activates(fencer)
        playOut()
        alice.passes()
        bob.casts(bolt, target = fencer)
        playOut()
        expect { alice.graveyard has fencer }
    }

    // CR 508.5a, 702.39a: only creatures of the player it attacks
    @Test
    fun fencerProvokesOnlyTheDefendingPlayersCreatures() = scenario(players = 3) {
        alice.battlefield(fencer)
        bob.battlefield(ogre)
        carol.battlefield(boar, golem)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(fencer, defender = "carol")
        assertEquals(setOf(target(boar), target(golem)), decision<Decision.Targets>().options.toSet())
    }

    /** Whether [player]'s [spell] may target the Keeper (another creature is there too, so it can be cast). */
    private fun keeperTargetedBy(spell: String, vararg lands: String): Boolean {
        var offered = false
        scenario {
            alice.battlefield(keeper, boar)
            bob.battlefield(*lands)
            bob.hand(spell)
            turn(number = 2, active = bob)
            bob.casts(spell)
            val options = decision<Decision.Targets>().options
            assertTrue(target(boar) in options)
            offered = target(keeper) in options
        }
        return offered
    }

    // CR 702.16b, 105.2: one colour is monocolored; two colours or none aren't
    @Test
    fun keeperCantBeTargetedByOneColorOnly() {
        assertEquals(false, keeperTargetedBy(blackDoom, "Swamp"))
        assertEquals(true, keeperTargetedBy(goldDoom, "Plains", "Swamp"))
        assertEquals(true, keeperTargetedBy(greyDoom, "Swamp"))
    }

    // CR 702.16f
    @Test
    fun keeperIsBlockedByGoldAndColorlessCreatures() = scenario {
        alice.battlefield(keeper)
        bob.battlefield(shaman, golem, boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(keeper)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(shaman to keeper, golem to keeper)
    }

    @Test
    fun keeperIsNotBlockedByAMonocoloredCreature() = scenario {
        alice.battlefield(keeper)
        bob.battlefield(shaman, golem, boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(keeper)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(boar to keeper) }
    }

    // CR 702.16e: damage from a monocolored source is prevented
    @Test
    fun keeperTakesNoDamageFromAMonocoloredCreature() = scenario {
        bob.battlefield(keeper, golem)
        alice.battlefield(boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(keeper to boar)
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(0, damageOn(keeper))
        assertEquals(2, damageOn(boar))
    }

    /** [player] casts the Veils (from the hand or the graveyard) and chooses [color] as it resolves. */
    private fun Scenario.veil(player: ScenarioPlayer, color: Color) {
        player.casts(veils)
        while (pending == null) allPass()
        decision<Decision.ChooseColor>()
        answer(Answer.ColorChoice(color))
        playOut()
    }

    // CR 608.2d, 609.7b, 615.3: red and red-green sources deal nothing to anyone for the turn, combat or not; green ones do
    @Test
    fun veilsStopEverySourceOfTheColor() = scenario {
        alice.battlefield(ogre, shaman, boar, "Mountain")
        alice.hand(bolt)
        bob.battlefield("Plains", "Plains", "Plains", golem)
        bob.hand(veils)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre, shaman, boar)
        alice.passes()
        veil(bob, Color.Red)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 16 }
        alice.casts(bolt, target = golem)
        playOut()
        assertEquals(0, damageOn(golem))
        expect { alice.graveyard has bolt }
    }

    // CR 609.7b: a source's colour is looked at as it would deal the damage
    @Test
    fun veilsJudgeTheColorAsDamageWouldBeDealt() = scenario {
        alice.battlefield(ogre, boar, "Forest", "Forest")
        alice.hand(dye, dye)
        bob.battlefield("Plains", "Plains", "Plains")
        bob.hand(veils)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre, boar)
        alice.passes()
        veil(bob, Color.Red)
        for ((creature, color) in listOf(boar to Color.Red, ogre to Color.Blue)) {
            alice.casts(dye, target = creature)
            while (pending == null) allPass()
            answer(Answer.ColorChoice(color))
            playOut()
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 17 }
    }

    // CR 702.34a, 602.5a: a white creature that came this turn may be tapped for it (no {T} cost); then the card is exiled
    @Test
    fun veilsFlashbackTapsAWhiteCreature() = scenario {
        alice.battlefield(ogre)
        bob.battlefield(cleric, sick = true)
        bob.battlefield(boar)
        bob.graveyard(veils)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        alice.passes()
        veil(bob, Color.Red)
        expect {
            cleric.tapped shouldBe true
            boar.tapped shouldBe false
            veils.zone shouldBe Zone.Exile
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 20 }
    }

    // CR 118.3
    @Test
    fun veilsFlashbackNeedsAnUntappedWhiteCreature() = scenario {
        alice.battlefield(cleric, tapped = true)
        alice.battlefield(boar)
        alice.graveyard(veils)
        assertFailsWith<IllegalArgumentException> { alice.casts(veils) }
    }

    // CR 615.1a: damage between two other players is prevented too
    @Test
    fun veilsProtectEveryPlayer() = scenario(players = 3) {
        alice.battlefield(ogre, boar)
        bob.battlefield("Plains", "Plains", "Plains")
        bob.hand(veils)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre, boar, defender = "carol")
        alice.passes()
        veil(bob, Color.Red)
        advanceTo(TurnStep.PostcombatMain)
        expect { carol.life shouldBe 16 }
    }

    // CR 118.12a, 119.4
    @Test
    fun gnawerStaysUntappedForALife() = scenario {
        alice.battlefield(gnawer)
        aliceUpkeep()
        playOut()
        expect {
            gnawer.tapped shouldBe false
            alice.life shouldBe 19
        }
    }

    @Test
    fun gnawerIsTappedWithoutPaying() = scenario {
        alice.battlefield(gnawer)
        aliceUpkeep()
        playOut(may = false)
        expect {
            gnawer.tapped shouldBe true
            alice.life shouldBe 20
        }
    }
}
