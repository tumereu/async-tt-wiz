package arcanum.engine.sets.khm

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * KHM chunk 02: boast (CR 702.142). The limits ("only if this creature attacked this turn", "only once each turn") are the label's
 * (checked here on a card with a different effect each); the effects the set's boast cards give the engine its tests haven't played.
 */
class KhmChunk02BoastScenariosTest {
    private val reminder = "(Activate only if this creature attacked this turn and only once each turn.)"
    private val big = Cards.invent("Khm02 Plain Brute", "{3}{G}", "Creature — Ogre", "", "4/4")
    private val smallA = Cards.invent("Khm02 Plain Pup A", "{1}", "Creature — Wolf", "", "1/1")
    private val smallB = Cards.invent("Khm02 Plain Pup B", "{1}", "Creature — Wolf", "", "1/1")
    private val dragonA = Cards.invent("Khm02 Plain Dragon A", "{3}{R}", "Creature — Dragon", "", "2/2")
    private val dragonB = Cards.invent("Khm02 Plain Dragon B", "{3}{R}", "Creature — Dragon", "", "2/2")

    private val arni = Cards.invent("Brokenhelm Berserker", "{2}{R}", "Legendary Creature — Human Berserker", """
        Haste
        Boast — {1}: You may have Brokenhelm Berserker's base power become 1 plus the greatest power among other creatures you control until end of turn. $reminder
    """, "3/3")
    private val dragonkin = Cards.invent("Wyrmkin Berserker", "{1}{R}", "Creature — Human Berserker", """
        First strike
        Boast abilities you activate cost {1} less to activate for each Dragon you control.
        Boast — {4}{R}: Create a 5/5 red Dragon creature token with flying. $reminder
    """, "2/2")
    private val tutor = Cards.invent("Bloodsky Tutor", "{2}{B}", "Legendary Creature — Demon Rogue", """
        Deathtouch
        Boast — {1}{B}: Target player searches their library for a card, then shuffles and puts that card on top. $reminder
    """, "2/3")
    private val braggart = Cards.invent("Hearthguard Braggart", "{3}{W}", "Creature — Dwarf Warrior",
        "Boast — {1}{W}: Untap this creature. Put a +1/+1 counter on it. $reminder", "3/3")
    private val valkyrie = Cards.invent("Doomsong Valkyrie", "{2}{B}{B}", "Creature — Angel Berserker", """
        Flying, lifelink, hexproof from planeswalkers
        Boast — {1}{B}, Sacrifice a creature: Each opponent sacrifices a creature or planeswalker. $reminder
    """, "4/3")
    private val firewalker = Cards.invent("Tuskmoor Firewalker", "{2}{R}", "Creature — Human Berserker",
        "Boast — {1}: Exile the top card of your library. You may play that card this turn. $reminder", "3/2")

    // CR 702.142a: not before the creature attacked this turn
    @Test
    fun boastNeedsAnAttackFirst() = scenario {
        alice.battlefield(braggart, "Plains", "Plains")
        advanceTo(TurnStep.PrecombatMain)
        assertFailsWith<IllegalArgumentException> { alice.activates(braggart) }
    }

    // CR 702.142a, 701.26 (untap), 122.1 (counter): the attacker untaps and grows
    @Test
    fun braggartUntapsAndGrowsAfterAttacking() = scenario {
        alice.battlefield(braggart, "Plains", "Plains")
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(braggart, defender = "bob")
        expect { braggart.tapped shouldBe true }
        alice.activates(braggart)
        playOut()
        expect { braggart.tapped shouldBe false; braggart.power shouldBe 4 }
    }

    // CR 613.4b, 608.2h: base power 1 plus the greatest power among the other creatures as it resolves (4 + 1), toughness unchanged
    @Test
    fun brokenhelmTakesOnePlusTheGreatestPowerOfTheOthers() = scenario {
        alice.battlefield(arni, big, smallA, "Mountain")
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(arni, defender = "bob")
        alice.activates(arni)
        playOut()
        expect { arni.power shouldBe 5; arni.toughness shouldBe 3 }
    }

    // CR 608.2d: "you may": declined, the power stays
    @Test
    fun brokenhelmMayDecline() = scenario {
        alice.battlefield(arni, big, "Mountain")
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(arni, defender = "bob")
        alice.activates(arni)
        playOut(may = false)
        expect { arni.power shouldBe 3 }
    }

    // CR 601.2f, 602.2b: one Dragon makes the {4}{R} boast cost {3}{R}: four lands are enough
    @Test
    fun oneDragonMakesTheBoastCostOneLess() = scenario {
        alice.battlefield(dragonkin, dragonA, "Mountain", "Mountain", "Mountain", "Mountain")
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dragonkin, defender = "bob")
        alice.activates(dragonkin)
        playOut()
        expect { alice.battlefield.names.count { it.orEmpty().contains("Dragon") } shouldBe 2 }
    }

    // CR 601.2f: each Dragon counts, a token one too: two Dragons, {2}{R}
    @Test
    fun eachDragonCountsTwoDragonsMakeItTwoLess() = scenario {
        alice.battlefield(dragonkin, dragonA, dragonB, "Mountain", "Mountain", "Mountain")
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dragonkin, defender = "bob")
        alice.activates(dragonkin)
        playOut()
        expect { alice.battlefield.names.count { it.orEmpty().contains("Dragon") } shouldBe 3 }
    }

    // CR 601.2f: with no Dragon the cost stays the printed {4}{R}: paying three lands leaves it owing
    @Test
    fun noDragonNoReduction() = scenario {
        alice.battlefield(dragonkin, "Mountain", "Mountain", "Mountain", "Mountain")
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dragonkin, defender = "bob")
        val refused = assertFailsWith<IllegalArgumentException> { alice.activates(dragonkin, paying = listOf("Mountain", "Mountain", "Mountain")) }
        assertTrue("{4}{R}" in refused.message.orEmpty(), "still owes the full cost: ${refused.message}")
    }

    // CR 701.23, 701.24, 401.1: the targeted player (a third player) searches their own library, shuffles, the card goes on top
    @Test
    fun targetedPlayerPutsTheFoundCardOnTop() = scenario(players = 3) {
        alice.battlefield(tutor, "Swamp", "Swamp")
        carol.library("Forest", "Swamp", "Plains", "Mountain")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tutor, defender = "bob")
        alice.activates(tutor, target = "carol")
        playOut("Plains")
        expect { carol.library.names.first() shouldBe "Plains"; carol.library.size shouldBe 4; alice.library.size shouldBe 0 }
    }

    // CR 701.21a, 101.4: each opponent (both of them) chooses and sacrifices a creature or planeswalker; the sacrifice cost is paid first
    @Test
    fun eachOpponentSacrificesInAThreePlayerGame() = scenario(players = 3) {
        alice.battlefield(valkyrie, smallA, "Swamp", "Swamp")
        bob.battlefield(big, smallB)
        carol.battlefield(dragonA)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(valkyrie, defender = "bob")
        alice.activates(valkyrie, choosing = listOf(smallA))
        playOut(smallB, dragonA)
        expect {
            alice.graveyard has smallA
            bob.graveyard has smallB
            big.zone shouldBe Zone.Battlefield
            carol.graveyard has dragonA
        }
    }

    // CR 702.142a, 406.3, 601.2a: the exiled top card may be played this turn
    @Test
    fun firewalkerExilesTheTopCardAndItMayBePlayed() = scenario {
        alice.battlefield(firewalker, "Mountain")
        alice.library("Forest", "Island")
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(firewalker, defender = "bob")
        alice.activates(firewalker)
        playOut()
        expect { "Forest".zone shouldBe Zone.Exile }
        advanceTo(TurnStep.PostcombatMain)
        alice.plays("Forest")
        expect { "Forest".zone shouldBe Zone.Battlefield }
    }
}
