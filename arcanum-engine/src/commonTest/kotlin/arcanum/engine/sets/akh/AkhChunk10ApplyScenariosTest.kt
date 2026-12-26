package arcanum.engine.sets.akh

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** AKH chunk 10, played: effects that change creatures for a while (and chunk 15's audit findings). */
class AkhChunk10ApplyScenariosTest {
    private val m1m1 = CounterKind.PowerToughness(-1, -1)
    private val brick = CounterKind.Named("brick")

    private val surge = Cards.invent("Sinew Surge", "{1}{R}", "Instant",
        "Target creature gets +3/+1 and gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)")
    private val palace = Cards.invent("Palace of Edicts", "{3}", "Artifact", """
        {1}, {T}: Target creature can't attack this turn. Put a brick counter on this artifact.
        {1}, {T}: Until your next turn, target creature can't attack or block and its activated abilities can't be activated. Activate only if there are three or more brick counters on this artifact.
    """)
    private val patronage = Cards.invent("Ardent Patronage", "{2}{R}", "Enchantment",
        "At the beginning of combat on your turn, you may have target creature you control get +2/+0 and gain haste until end of turn. If you do, sacrifice it at the beginning of the next end step.")
    private val lantern = Cards.invent("By Her Lantern", "{1}{W}", "Instant",
        "Zombies you control get +2/+1 until end of turn. Other creatures you control get +1/+1 until end of turn.")
    private val meek = Cards.invent("Lift the Meek", "{1}{W}", "Instant",
        "Creatures you control with power 2 or less get +2/+2 until end of turn. You gain 2 life. Other creatures you control get +1/+1 until end of turn.")
    private val growth = Cards.invent("Akh10 Levelling Growth", "{G}", "Sorcery",
        "Put two +1/+1 counters on each creature with power 2 or less. Put a +1/+1 counter on each other creature.")
    private val vault = Cards.invent("Dune Vault", "{1}{W}", "Instant", "Target creature gets +2/+2 and gains flying until end of turn.")
    private val slough = Cards.invent("Slough the Blight", "{G}", "Instant",
        "Target creature gets +2/+2 until end of turn. You may remove a -1/-1 counter from it.")
    private val vigor = Cards.invent("Undying Vigor", "{B}", "Instant",
        "Until end of turn, target creature gets +2/+0 and gains \"When this creature dies, return it to the battlefield tapped under its owner's control.\"")
    private val ordeal = Cards.invent("Ordeal of Unity", "{2}{W}", "Enchantment", """
        When this enchantment enters, creatures you control get +2/+1 and gain vigilance until end of turn.
        When a Cartouche you control enters, return this enchantment to its owner's hand.
    """)
    private val stupor = Cards.invent("Stupor of the Ages", "{3}{U}", "Instant",
        "Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.")
    private val shroud = Cards.invent("Pollen Shroud", "{1}{G}", "Instant", """
        Prevent all combat damage that would be dealt this turn.
        Cycling {3} ({3}, Discard this card: Draw a card.)
    """)

    private val ox = Cards.invent("Akh10 Ox", "{1}{W}", "Creature — Ox", "", "2/2")
    private val yak = Cards.invent("Akh10 Yak", "{1}{W}", "Creature — Ox", "", "2/2")
    private val ghoul = Cards.invent("Akh10 Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val lateGhoul = Cards.invent("Akh10 Late Ghoul", "{B}", "Creature — Zombie", "Flash", "2/2")
    private val bobGhoul = Cards.invent("Akh10 Far Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val bull = Cards.invent("Akh10 Bull", "{2}{W}", "Creature — Ox", "", "3/3")
    private val runt = Cards.invent("Akh10 Runt", "{W}", "Creature — Goat", "", "1/1")
    private val ibis = Cards.invent("Akh10 Ibis", "{W}", "Creature — Bird", "Flying", "1/1")
    private val druid = Cards.invent("Akh10 Druid", "{G}", "Creature — Snake Druid", "{T}: Add {G}.", "2/2")
    private val sigil = Cards.invent("Akh10 Sigil", "{W}", "Enchantment — Cartouche", "")
    private val farSigil = Cards.invent("Akh10 Far Sigil", "{W}", "Enchantment — Cartouche", "")
    private val slay = Cards.invent("Akh10 Slay", "{B}", "Instant", "Destroy target creature.")
    private val lure = Cards.invent("Akh10 Lure", "{U}", "Instant", "Gain control of target creature.")
    private val jab = Cards.invent("Akh10 Jab", "{R}", "Instant", "Akh10 Jab deals 1 damage to any target.")

    /** Whether [player] may activate an ability of [name] now. */
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // CR 613.4c, 702.19b: a 2/2 becomes 5/3 with trample: 1 damage to the 1/1 that blocks it, 4 to Bob
    @Test
    fun surgeTramplesOverABlocker() = scenario {
        alice.battlefield("Mountain", "Mountain", ox)
        bob.battlefield(runt)
        alice.hand(surge)
        alice.casts(surge, target = ox)
        resolveAll()
        expect { ox.power shouldBe 5; ox.toughness shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(runt to ox)
        allPass()
        divideAsSuggested()
        expect {
            bob.life shouldBe 16
            bob.graveyard has runt
        }
    }

    // CR 702.9b: with flying until end of turn, a creature without flying or reach can't block it
    @Test
    fun vaultedCreatureFliesOverBlockers() = scenario {
        alice.battlefield("Plains", "Plains", ox)
        bob.battlefield(runt, ibis)
        alice.hand(vault)
        alice.casts(vault, target = ox)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(runt to ox) }
        bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 16 }
    }

    // CR 508.1c, 602.5b: on Bob's turn his creature can't attack; the third brick opens the second ability, not available before
    @Test
    fun palaceStopsAnAttackAndGathersBricks() = scenario(players = 3) {
        libraries()
        carol.library("Island", "Island", "Island")
        alice.battlefield(palace, counters = listOf(brick to 2))
        alice.battlefield("Plains", "Plains")
        bob.battlefield(ox, yak)
        turn(number = 2, active = bob)
        bob.passes()
        carol.passes()
        assertFailsWith<IllegalArgumentException> { alice.activates(palace, ability = 1, target = ox) }
        alice.activates(palace, ability = 0, target = ox)
        resolveAll()
        expect { palace.counters(brick) shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { bob.attacks(ox) }
        bob.attacks(yak)
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.activates(palace, ability = 1, target = ox)
    }

    // CR 611.2b, 605.1a, 508.1c, 509.1b: until Alice's next turn Bob's creature can't attack on his turn, block on Carol's or make mana on
    // either; from Alice's next turn on it can again
    @Test
    fun palaceLocksACreatureUntilItsControllersNextTurn() = scenario(players = 3) {
        libraries()
        carol.library("Island", "Island", "Island")
        alice.battlefield(palace, counters = listOf(brick to 3))
        alice.battlefield("Plains")
        bob.battlefield(druid)
        carol.battlefield(yak)
        alice.activates(palace, ability = 1, target = druid)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(false, canActivate(bob, druid))
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertFailsWith<IllegalArgumentException> { bob.attacks(druid) }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        carol.attacks(yak, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers, turn = 3)
        assertFailsWith<IllegalArgumentException> { bob.blocks(druid to yak) }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.passes()
        assertEquals(true, canActivate(bob, druid))
    }

    // CR 608.2d, 702.10b, 603.7: a creature that came this turn attacks for two more and is sacrificed at the end step
    @Test
    fun patronageGivesHasteThenTakesTheCreature() = scenario {
        libraries()
        alice.battlefield(patronage)
        alice.battlefield(ox, sick = true)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(ox)
        hits(ox)
        expect { bob.life shouldBe 16 }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.graveyard has ox }
    }

    // CR 608.2c: declined, nothing is given and nothing is sacrificed
    @Test
    fun patronageDeclinedLeavesTheCreature() = scenario {
        libraries()
        alice.battlefield(patronage, ox)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(ox, may = false)
        expect { ox.power shouldBe 2 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { alice.battlefield has ox }
    }

    // CR 701.21a: Alice can't sacrifice a creature Bob controls by then
    @Test
    fun patronageCantSacrificeACreatureAnotherPlayerTook() = scenario {
        libraries()
        alice.battlefield(patronage, ox)
        bob.battlefield("Island")
        bob.hand(lure)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(ox)
        alice.passes()
        bob.casts(lure, target = ox)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { ox.controller shouldBe bob.id }
    }

    // CR 608.2c, 611.2c: Alice's Zombie gets only +2/+1, her other creature +1/+1; Bob's Zombie and one that enters later get nothing
    @Test
    fun lanternGivesZombiesOneBonusAndOthersTheOther() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp", ghoul, ox)
        bob.battlefield(bobGhoul)
        alice.hand(lantern, lateGhoul)
        alice.casts(lantern)
        resolveAll()
        alice.casts(lateGhoul)
        resolveAll()
        expect {
            ghoul.power shouldBe 4; ghoul.toughness shouldBe 3
            ox.power shouldBe 3; ox.toughness shouldBe 3
            bobGhoul.power shouldBe 2; bobGhoul.toughness shouldBe 2
            lateGhoul.power shouldBe 2; lateGhoul.toughness shouldBe 2
        }
    }

    // CR 608.2c: "other" is other than the creatures that had power 2 or less as the spell began on them, though they have 4 then
    @Test
    fun theMeekAreNotTheOthersOnceTheyGrew() = scenario {
        alice.battlefield("Plains", "Plains", ox, bull)
        alice.hand(meek)
        alice.casts(meek)
        resolveAll()
        expect {
            ox.power shouldBe 4; ox.toughness shouldBe 4
            bull.power shouldBe 4; bull.toughness shouldBe 4
            alice.life shouldBe 22
        }
    }

    // CR 608.2c, 122.1a: the same with counters, on every player's creatures (3 players)
    @Test
    fun eachOtherCreatureIsJudgedBeforeTheCounters() = scenario(players = 3) {
        alice.battlefield("Forest", ox)
        bob.battlefield(bull)
        carol.battlefield(runt)
        alice.hand(growth)
        alice.casts(growth)
        resolveAll()
        expect {
            ox.power shouldBe 4
            bull.power shouldBe 4
            carol.battlefield has runt
            runt.power shouldBe 3
        }
    }

    /** Alice casts Slough the Blight on Bob's creature with a -1/-1 counter and removes it or not. */
    private fun sloughed(remove: Boolean, counters: Int) = scenario {
        alice.battlefield("Forest")
        bob.battlefield(ox, counters = listOf(m1m1 to 1))
        alice.hand(slough)
        alice.casts(slough, target = ox)
        allPass()
        may(remove)
        expect {
            ox.counters(m1m1) shouldBe counters
            ox.power shouldBe 4 - counters
            ox.toughness shouldBe 4 - counters
        }
    }

    // CR 608.2d, 122.1: the counter comes off the target, whoever controls it
    @Test
    fun sloughRemovesACounterFromTheTarget() = sloughed(remove = true, counters = 0)

    // CR 608.2d: "you may": the caster declines
    @Test
    fun sloughMayLeaveTheCounter() = sloughed(remove = false, counters = 1)

    // CR 603.10a, 400.7, 110.2a: Alice's stolen creature dies and returns tapped under Bob's control, its owner; the new object has no such
    // ability, so it stays dead the second time
    @Test
    fun vigorousCreatureReturnsTappedToItsOwnerOnce() = scenario(players = 3) {
        alice.battlefield("Island", "Swamp", "Swamp", "Swamp")
        bob.battlefield(ox)
        alice.hand(lure, vigor, slay, slay)
        alice.casts(lure, target = ox)
        resolveAll()
        alice.casts(vigor, target = ox)
        resolveAll()
        expect { ox.power shouldBe 4; ox.controller shouldBe alice.id }
        alice.casts(slay, target = ox)
        resolveAll()
        expect {
            ox.controller shouldBe bob.id
            ox.tapped shouldBe true
            ox.power shouldBe 2
        }
        alice.casts(slay, target = ox)
        resolveAll()
        expect { bob.graveyard has ox }
    }

    // CR 603.6a, 702.20b: your creatures get +2/+1 and vigilance; only a Cartouche you control returns the enchantment
    @Test
    fun ordealPumpsAndReturnsForYourOwnCartouche() = scenario {
        libraries()
        alice.battlefield("Plains", "Plains", "Plains", "Plains", ox)
        bob.battlefield("Plains", yak)
        alice.hand(ordeal, sigil)
        bob.hand(farSigil)
        alice.casts(ordeal)
        resolveAll()
        expect {
            ox.power shouldBe 4; ox.toughness shouldBe 3
            ox hasKeyword Keyword.Vigilance.kind
            yak.power shouldBe 2
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(farSigil)
        resolveAll()
        expect { alice.battlefield has ordeal; ox.power shouldBe 2 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.casts(sigil)
        resolveAll()
        expect { alice.hand has ordeal }
    }

    // CR 502.3, 611.2: each creature skips its own controller's next untap step, Bob's in turn 2 and Carol's in turn 3
    @Test
    fun stuporKeepsEachCreatureTappedThroughItsOwnControllersUntap() = scenario(players = 3) {
        libraries()
        carol.library("Island", "Island", "Island")
        alice.battlefield("Island", "Island", "Island", "Island")
        bob.battlefield(ox)
        carol.battlefield(yak)
        alice.hand(stupor)
        alice.casts(stupor, targets = listOf(ox, yak))
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { ox.tapped shouldBe true; yak.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect { ox.tapped shouldBe false; yak.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        expect { yak.tapped shouldBe false }
    }

    // CR 615.1: combat damage to the player, to the blocker and to the blocked creature is all prevented; other damage isn't
    @Test
    fun shroudPreventsCombatDamageToEveryone() = scenario {
        alice.battlefield("Forest", "Forest", "Mountain", ox, yak)
        bob.battlefield(bobGhoul)
        alice.hand(shroud, jab)
        alice.casts(shroud)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox, yak)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bobGhoul to ox)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 20
            bob.battlefield has bobGhoul
            alice.battlefield has ox
        }
        alice.casts(jab, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 19 }
    }
}
