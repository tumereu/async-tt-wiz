package arcanum.engine.sets.rna

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** RNA chunk 08, played: a one-or-both spell with both modes; a creature that can't block and a land that becomes a hasty 4/4 the turn it
 * came; a return from your graveyard only while you control a creature with power 4 or greater; a sweep exiling the creature cards put into
 * graveyards from the battlefield this turn (not those put there otherwise or earlier) and the creatures it kills; reach given by a pump
 * blocking a flyer; a team pump that untaps your creatures only; a trigger on a creature of power 4 or greater entering under your control; an
 * attacker that only defenders can block.
 * Bedeck // Bedazzle, Bladebrand, Bloodmist Infiltrator, Domri, End-Raze Forerunners, Pitiless Pontiff, Resolute Watchdog, Smelt-Ward Ignus and
 * Spire Mangler are mechanically the same as tested cards (parser tests in RnaChunk08ApplyTest and RVR's lookalikes). */
class RnaChunk08ApplyScenariosTest {
    private val biomancy = Cards.invent("Rna08 Grafted Insight", "{G}{U}", "Instant", """
        Choose one or both —
        • Target creature gets +1/+1 until end of turn.
        • Return target creature to its owner's hand.
    """)
    private val guildmage = Cards.invent("Rna08 Stomp-Clan Mystic", "{R}{G}", "Creature — Human Shaman", """
        {1}{R}, {T}: Target creature can't block this turn.
        {2}{G}, {T}: Target land you control becomes a 4/4 Elemental creature with haste until end of turn. It's still a land.
    """, "2/2")
    private val clearStage = Cards.invent("Rna08 Sweep the Arena", "{4}{B}", "Instant",
        "Target creature gets -3/-3 until end of turn. If you control a creature with power 4 or greater, you may return up to one target creature " +
            "card from your graveyard to your hand.")
    private val cry = Cards.invent("Rna08 Wail of the Rot Pits", "{1}{B}{B}", "Sorcery",
        "All creatures get -2/-2 until end of turn. Exile all creature cards in all graveyards that were put there from the battlefield this turn. " +
            "If a creature would die this turn, exile it instead.")
    private val gift = Cards.invent("Rna08 Boon of Sinew", "{1}{G}", "Instant", "Target creature gets +3/+3 and gains reach until end of turn.")
    private val rally = Cards.invent("Rna08 Muster for War", "{3}{W}", "Instant", "Creatures you control get +1/+3 until end of turn. Untap them.")
    private val boar = Cards.invent("Rna08 Proud Tusker", "{1}{G}", "Creature — Boar",
        "Whenever a creature you control with power 4 or greater enters, this creature gets +1/+1 and gains vigilance until end of turn.", "2/2")
    private val dodger = Cards.invent("Rna08 Alley Scamp", "{R}", "Creature — Goblin Rogue", """
        Haste
        {R}: This creature can't be blocked this turn except by creatures with defender.
    """, "1/1")
    private val shot = Cards.invent("Rna08 Cinder Shot", "{R}", "Instant", "Rna08 Cinder Shot deals 5 damage to any target.")
    private val rot = Cards.invent("Rna08 Mind Gnaw", "{B}", "Sorcery", "Target player discards a card.")
    private val bear = Cards.invent("Rna08 Ridge Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Rna08 Ridge Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val cub = Cards.invent("Rna08 Moss Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Rna08 Tusk Brute", "{3}{G}", "Creature — Boar", "", "4/4")
    private val flyer = Cards.invent("Rna08 Sky Raider", "{2}{U}", "Creature — Bird", "Flying", "3/3")
    private val wall = Cards.invent("Rna08 Brick Wall", "{1}{W}", "Creature — Wall", "Defender", "0/4")

    // CR 700.2, 700.2d (one or both: both modes chosen, in printed order), 115.3 (each mode's own target): Alice's creature gets +1/+1 and
    // Bob's goes back to his hand (CR 110.2)
    @Test
    fun bothModesPumpOneCreatureAndBounceAnother() = scenario {
        alice.battlefield("Forest", "Island", bear)
        bob.battlefield(ogre)
        alice.hand(biomancy)
        alice.casts(biomancy, modes = listOf(0, 1), targets = listOf(bear, ogre))
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 3
            bob.hand has ogre
        }
    }

    // CR 509.1a: the targeted creature can't block this turn; another creature of Bob's still can
    @Test
    fun guildmageStopsOneBlocker() = scenario {
        alice.battlefield(guildmage, "Mountain", "Forest", cub)
        bob.battlefield(bear, ogre)
        alice.activates(guildmage, ability = 0, target = bear)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cub)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(bear to cub) }
        bob.blocks(ogre to cub)
        expect { cub.zone shouldBe Zone.Battlefield }
    }

    // CR 205.1b, 613.1d, 613.4b: a land played this turn becomes a 4/4 Elemental creature that is still a land; CR 702.10a, 302.6: with haste it
    // attacks that turn, and deals 4 combat damage
    @Test
    fun guildmageAnimatesAHastyLandThatAttacks() = scenario {
        alice.battlefield(guildmage, "Forest", "Swamp", "Swamp")
        alice.battlefield("Plains", sick = true)
        alice.activates(guildmage, ability = 1, target = "Plains", paying = listOf("Forest", "Swamp", "Swamp#1"))
        resolveAll()
        expect {
            "Plains".power shouldBe 4
            "Plains".toughness shouldBe 4
            assertTrue(arcanum.api.CardType.Land in "Plains".types && arcanum.api.CardType.Creature in "Plains".types)
            "Plains" hasKeyword Keyword.Haste
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Plains")
        advanceTo(TurnStep.End)
        expect { bob.life shouldBe 16 }
    }

    // CR 608.2b, 608.2c: with a creature of power 4 or greater as it resolves, Alice may return the targeted creature card to her hand
    @Test
    fun clearTheStageReturnsWithAPowerFourCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", brute)
        alice.graveyard(cub)
        bob.battlefield(ogre)
        alice.hand(clearStage)
        alice.casts(clearStage, targets = listOf(ogre, cub))
        resolveAll()
        may(true)
        resolveAll()
        expect {
            bob.graveyard has ogre
            alice.hand has cub
        }
    }

    // CR 608.2c: without a creature of power 4 or greater the card stays in the graveyard, nothing asked; a 3/3 isn't enough
    @Test
    fun clearTheStageKeepsTheCardWithoutOne() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", ogre)
        alice.graveyard(cub)
        bob.battlefield(bear)
        alice.hand(clearStage)
        alice.casts(clearStage, targets = listOf(bear, cub))
        resolveAll()
        expect {
            assertTrue(pending !is Decision.May, "Nothing is asked")
            bob.graveyard has bear
            alice.graveyard has cub
        }
    }

    // CR 400.7, 700.4: Carol's creature that died this turn is exiled from her graveyard, the creature card Bob discarded this turn and the one
    // Carol had before stay; CR 614.1a, 614.6: Bob's creature killed by the -2/-2 is exiled instead; Alice's 4/4 survives as a 2/2 (CR 613.4c)
    @Test
    fun cryExilesWhatDiedThisTurnAndWhatItKills() = scenario(players = 3) {
        alice.battlefield("Mountain", "Swamp", "Swamp", "Swamp", "Swamp", brute)
        alice.hand(shot, rot, cry)
        bob.battlefield(bear)
        bob.hand(cub)
        carol.battlefield(ogre)
        carol.graveyard(flyer)
        alice.casts(shot, target = ogre)
        resolveAll()
        alice.casts(rot, target = "bob")
        resolveAll()
        expect {
            carol.graveyard has ogre
            bob.graveyard has cub
        }
        alice.casts(cry)
        resolveAll()
        expect {
            carol.exile has ogre
            bob.exile has bear
            bob.graveyard has cub
            carol.graveyard has flyer
            brute.power shouldBe 2
            brute.toughness shouldBe 2
        }
    }

    // CR 702.17b: a creature given reach until end of turn blocks a flyer on the opponent's turn; CR 613.4c: as a 5/5 it kills the 3/3 and lives
    @Test
    fun reachFromThePumpBlocksAFlyer() = scenario {
        alice.battlefield("Forest", "Forest", bear)
        alice.hand(gift)
        bob.battlefield(flyer)
        turn(number = 2, active = bob, priority = alice)
        alice.casts(gift, target = bear)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(flyer)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(bear to flyer)
        advanceTo(TurnStep.End)
        expect {
            bob.graveyard has flyer
            bear.zone shouldBe Zone.Battlefield
            alice.life shouldBe 20
        }
    }

    // CR 701.26b, 611.2c: Alice's tapped creatures untap and get +1/+3; Bob's tapped creature stays tapped and isn't pumped
    @Test
    fun rallyUntapsAndPumpsYourCreaturesOnly() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.battlefield(bear, ogre, tapped = true)
        bob.battlefield(cub, tapped = true)
        alice.hand(rally)
        alice.casts(rally)
        resolveAll()
        expect {
            bear.tapped shouldBe false
            ogre.tapped shouldBe false
            bear.power shouldBe 3
            bear.toughness shouldBe 5
            cub.tapped shouldBe true
            cub.toughness shouldBe 2
        }
    }

    // CR 603.2, 603.6a, 603.10: a 4/4 entering under Alice's control triggers the boar (+1/+1 and vigilance), a 2/2 doesn't
    @Test
    fun boarTriggersOnlyOnPowerFourOrGreater() = scenario {
        alice.battlefield(boar, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(brute, cub)
        alice.casts(cub)
        resolveAll()
        expect {
            boar.power shouldBe 2
            boar lacksKeyword Keyword.Vigilance
        }
        alice.casts(brute)
        resolveAll()
        expect {
            boar.power shouldBe 3
            boar.toughness shouldBe 3
            boar hasKeyword Keyword.Vigilance
        }
    }

    // CR 509.1b: after the activation only a creature with defender can block the dodger
    @Test
    fun onlyADefenderBlocksTheDodger() = scenario {
        alice.battlefield(dodger, "Mountain")
        bob.battlefield(bear, wall)
        alice.activates(dodger)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dodger)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(bear to dodger) }
        bob.blocks(wall to dodger)
        advanceTo(TurnStep.End)
        expect { bob.life shouldBe 20 }
    }
}
