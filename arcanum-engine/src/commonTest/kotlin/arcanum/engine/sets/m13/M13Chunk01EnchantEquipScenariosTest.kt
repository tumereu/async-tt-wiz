package arcanum.engine.sets.m13

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * Magic 2013 chunk 01 in play: the invented names carry the oracle text of Volcanic Strength, Ring of Evos Isle and Ring of Xathrid. The chunk's
 * other Auras and Equipment play as wordings other sets already play and are parser tests only.
 */
class M13Chunk01EnchantEquipScenariosTest {
    private val heron = Cards.invent("Tidepool Heron", "{1}{U}", "Creature — Bird", "", "2/2")
    private val plowhorse = Cards.invent("Dun Plowhorse", "{1}{G}", "Creature — Horse", "", "2/2")
    private val ox = Cards.invent("Millrace Ox", "{1}{W}", "Creature — Ox", "", "2/2")
    private val daub = Cards.invent("Prismatic Daub", "{U}", "Instant", "Target creature becomes the color of your choice until end of turn.")
    private val verdict = Cards.invent("Rustfall Verdict", "{W}", "Instant", "Destroy target artifact.")
    private val smiting = Cards.invent("Plain Smiting", "{W}", "Instant", "Destroy target creature.")

    private val vigor = Cards.invent("Molten Vigor Mark", "{1}{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2 and has mountainwalk. (It can't be blocked as long as defending player controls a Mountain.)
    """)
    private val tidewater = Cards.invent("Band of Tidewater Isle", "{2}", "Artifact — Equipment", """
        {2}: Equipped creature gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)
        At the beginning of your upkeep, put a +1/+1 counter on equipped creature if it's blue.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val gravemoor = Cards.invent("Band of Gravemoor", "{2}", "Artifact — Equipment", """
        {2}: Regenerate equipped creature. (The next time that creature would be destroyed this turn, instead tap it, remove it from combat, and heal all damage on it.)
        At the beginning of your upkeep, put a +1/+1 counter on equipped creature if it's black.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // ---- Mountainwalk given by an Aura (CR 702.14c)

    private fun Scenario.vigorousPlowhorseAttacks(defender: String) {
        alice.battlefield("Mountain", "Mountain", plowhorse)
        alice.hand(vigor)
        bob.battlefield("Plains", ox)
        carol.battlefield("Mountain", heron)
        alice.casts(vigor, target = plowhorse)
        playOut()
        expect { plowhorse.power shouldBe 4 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(plowhorse, defender = defender)
        advanceTo(TurnStep.DeclareBlockers)
    }

    // CR 702.14c, 509.1b
    @Test
    fun givenMountainwalkStopsThePlayerWithAMountain() = scenario(players = 3) {
        vigorousPlowhorseAttacks("carol")
        assertFailsWith<IllegalArgumentException> { carol.blocks(heron to plowhorse) }
    }

    // CR 702.14c: neither the attacker's own Mountains nor the third player's count
    @Test
    fun givenMountainwalkLooksAtTheDefendingPlayerOnly() = scenario(players = 3) {
        vigorousPlowhorseAttacks("bob")
        bob.blocks(ox to plowhorse)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has ox
            plowhorse.zone shouldBe Zone.Battlefield
        }
    }

    // ---- "put a +1/+1 counter on equipped creature if it's blue"

    /** Alice's next upkeep, the Band's trigger on the Stack, the Band on [wearer]. */
    private fun Scenario.bandTriggersOn(wearer: String) {
        alice.battlefield(tidewater, heron, plowhorse, "Island", "Plains")
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.hand(daub, verdict)
        attach(tidewater, wearer)
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { stack.size shouldBe 1 }
    }

    private fun Scenario.daubs(creature: String, color: Color) {
        alice.casts(daub, target = creature)
        playOut()
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(color))
        playOut()
    }

    // CR 603.2b: only in the Band's controller's upkeep
    @Test
    fun blueCreatureGrowsInTheBandControllersUpkeep() = scenario {
        alice.battlefield(tidewater, heron)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        attach(tidewater, heron)
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { stack.size shouldBe 0 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect { heron.counters(p1p1) shouldBe 1 }
    }

    // CR 301.5d, 109.5: "your upkeep" is the Band's controller's also while another player controls the creature
    @Test
    fun creatureOfAnotherPlayerGrowsInTheBandControllersUpkeep() = scenario(players = 3) {
        alice.battlefield(tidewater, heron)
        listOf(alice, bob, carol).forEach { it.library("Island", "Island") }
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(heron), duration = Duration.Indefinitely)
        attach(tidewater, heron)
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { stack.size shouldBe 0 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        playOut()
        expect {
            heron.controller shouldBe carol.id
            heron.counters(p1p1) shouldBe 1
        }
    }

    // CR 608.2c: the creature's colour is asked, not the colourless Band's
    @Test
    fun creatureOfAnotherColorGetsNoCounter() = scenario {
        bandTriggersOn(plowhorse)
        playOut()
        expect { plowhorse.counters(p1p1) shouldBe 0 }
    }

    // CR 603.4: an "if" at the end is no intervening one, so the ability triggers anyway and asks only as it resolves
    @Test
    fun creatureMadeBlueInResponseGetsTheCounter() = scenario {
        bandTriggersOn(plowhorse)
        daubs(plowhorse, Color.Blue)
        expect { plowhorse.counters(p1p1) shouldBe 1 }
    }

    // CR 608.2h: the colour as the ability resolves
    @Test
    fun creatureNoLongerBlueGetsNoCounter() = scenario {
        bandTriggersOn(heron)
        daubs(heron, Color.Red)
        expect { heron.counters(p1p1) shouldBe 0 }
    }

    // CR 608.2h: the Band gone, the creature it was last attached to
    @Test
    fun bandDestroyedInResponseStillGivesTheCounter() = scenario {
        bandTriggersOn(heron)
        alice.casts(verdict, target = tidewater)
        playOut()
        expect {
            alice.graveyard has tidewater
            heron.counters(p1p1) shouldBe 1
        }
    }

    // ---- "Regenerate equipped creature"

    private fun Scenario.gravemoorBoard() {
        alice.battlefield(gravemoor, plowhorse, heron, "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(smiting, smiting)
    }

    // CR 701.19a, 614.8: one shield, one destruction
    @Test
    fun equippedCreatureRegeneratesOnce() = scenario {
        gravemoorBoard()
        attach(gravemoor, plowhorse)
        alice.activates(gravemoor)
        playOut()
        alice.casts(smiting, target = plowhorse)
        playOut()
        expect {
            plowhorse.zone shouldBe Zone.Battlefield
            plowhorse.tapped shouldBe true
        }
        alice.casts(smiting, target = plowhorse)
        playOut()
        expect { alice.graveyard has plowhorse }
    }

    // CR 701.19a, 611.2c: the shield is on the creature equipped as the ability resolved, and stays there when the Band moves
    @Test
    fun shieldStaysWhenTheBandMoves() = scenario {
        gravemoorBoard()
        attach(gravemoor, plowhorse)
        alice.activates(gravemoor)
        playOut()
        alice.activates(gravemoor, ability = 1, target = heron)
        playOut()
        alice.casts(smiting, target = plowhorse)
        playOut()
        alice.casts(smiting, target = heron)
        playOut()
        expect {
            plowhorse.zone shouldBe Zone.Battlefield
            alice.graveyard has heron
        }
    }

    // CR 301.5f: attached to nothing, there is no equipped creature
    @Test
    fun unattachedBandShieldsNothing() = scenario {
        gravemoorBoard()
        alice.activates(gravemoor)
        playOut()
        alice.casts(smiting, target = plowhorse)
        playOut()
        expect { alice.graveyard has plowhorse }
    }
}
