package arcanum.engine.sets.m12

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Magic 2012 chunk 09 in play: hands of different sizes discarded and refilled alike (Jace's Archivist), twenty cards in one graveyard (Visions of
 * Beyond), a turn ended with spells and a delayed trigger waiting (Sundial of the Infinite, Crumbling Colossus), spells of each colour (the five
 * "Whenever a player casts a ... spell" artifacts), a double block (Pride Guardian) and a target that must be tapped (Royal Assassin).
 */
class M12Chunk09DestroyDrawLifeScenariosTest {
    private val golem = Cards.invent("Cracked Pillar Golem", "{5}", "Artifact Creature — Golem", """
        Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        When this creature attacks, sacrifice it at end of combat.
    """, "7/4")
    private val keeper = Cards.invent("Keeper of Erased Pages", "{1}{U}{U}", "Creature — Vedalken Wizard",
        "{U}, {T}: Each player discards their hand, then draws cards equal to the greatest number of cards a player discarded this way.", "2/2")
    private val sight = Cards.invent("Sight Past the Last Page", "{U}", "Instant",
        "Draw a card. If a graveyard has twenty or more cards in it, draw three cards instead.")
    private val dial = Cards.invent("Dial of the Stopped Hour", "{2}", "Artifact",
        "{1}, {T}: End the turn. Activate only during your turn. (Exile all spells and abilities from the stack. Discard down to your maximum hand size. Damage wears off, and \"this turn\" and \"until end of turn\" effects end.)")
    private val talismans = listOf("Talisman of Pale Wings" to "white", "Talisman of Deep Tides" to "blue", "Talisman of Ashen Horns" to "black",
        "Talisman of Ember Claws" to "red", "Talisman of Mossy Teeth" to "green").map { (name, color) ->
        Cards.invent(name, "{2}", "Artifact", "Whenever a player casts a $color spell, you may gain 1 life.")
    }
    private val warden = Cards.invent("Sunlit Den Warden", "{W}", "Creature — Cat Monk", """
        Defender (This creature can't attack.)
        Whenever this creature blocks, you gain 3 life.
    """, "0/3")
    private val executioner = Cards.invent("Royal Executioner", "{1}{B}{B}", "Creature — Human Assassin", "{T}: Destroy target tapped creature.", "1/1")

    private val runt = Cards.invent("Orrowind Runt", "{G}", "Creature — Elf", "", "1/1")
    private val ox = Cards.invent("Orrowind Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val sentinel = Cards.invent("Orrowind Sentinel", "{1}{W}", "Creature — Human Soldier", "Vigilance", "2/2")
    private val steadying = Cards.invent("Orrowind Steadying", "{0}", "Instant", "Untap target creature.")
    private val spark = Cards.invent("Orrowind Spark", "{0}", "Instant", "Orrowind Spark deals 3 damage to any target.")
    private val formation = Cards.invent("Orrowind Accord", "{1}{W}", "Enchantment", "Each creature you control can block an additional creature each combat.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.libraries() = players.forEach { it.library(*lands("Plains", 8)) }

    // ---- Keeper of Erased Pages (Jace's Archivist)

    // CR 701.9a, 608.2c: whole hands, not one card each; Carol, who had no cards to discard, draws as many as the others
    @Test
    fun keeperRefillsEveryHandToTheLargest() = scenario(players = 3) {
        libraries()
        alice.battlefield(keeper, "Island")
        alice.hand("Forest")
        bob.hand("Swamp", "Swamp", "Swamp")
        alice.activates(keeper)
        playOut()
        expect {
            alice.graveyard.names shouldBe listOf("Forest")
            bob.graveyard.names shouldBe listOf("Swamp", "Swamp", "Swamp")
            carol.graveyard.size shouldBe 0
            for (p in listOf(alice, bob, carol)) p.hand.names shouldBe listOf("Plains", "Plains", "Plains")
        }
    }

    // ---- Sight Past the Last Page (Visions of Beyond)

    // CR 404.1, 608.2n: twenty cards in one graveyard, an opponent's too; not in two together, and the spell itself is still on the Stack
    @Test
    fun sightCountsEachGraveyardAlone() {
        for ((inAlices, inCarols, drawn) in listOf(Triple(0, 20, 3), Triple(20, 0, 3), Triple(19, 0, 1), Triple(10, 10, 1))) scenario(players = 3) {
            libraries()
            alice.battlefield("Island")
            alice.hand(sight)
            alice.graveyard(*lands("Forest", inAlices))
            carol.graveyard(*lands("Forest", inCarols))
            alice.casts(sight)
            playOut()
            expect { alice.hand.size shouldBe drawn }
        }
    }

    // ---- Dial of the Stopped Hour (Sundial of the Infinite)

    // CR 725.1b, 725.1d, 514.1: the spell waiting below the ability is exiled, then the cleanup step's discard down to seven cards
    @Test
    fun dialExilesTheStackAndEndsTheTurn() = scenario {
        libraries()
        alice.battlefield(dial, "Island")
        alice.hand(*lands("Forest", 9))
        bob.hand(spark)
        alice.passes()
        bob.casts(spark, target = "alice")
        bob.passes()
        alice.activates(dial)
        playOut("Forest", "Forest")
        assertEquals(listOf(2, bob.id), listOf(state.turn.number, state.turn.active))
        expect {
            bob.exile has spark
            alice.life shouldBe 20
            alice.hand.size shouldBe 7
        }
    }

    // CR 602.5b: not in another player's turn
    @Test
    fun dialWorksOnlyInYourTurn() = scenario {
        alice.battlefield(dial, "Island")
        turn(number = 2, active = bob, priority = alice)
        assertFails { alice.activates(dial) }
    }

    // CR 725.1d, 603.7b: the end of combat step is skipped, so the golem stays; the delayed trigger waits for the next one, in Bob's turn
    @Test
    fun dialPutsOffTheGolemsSacrifice() = scenario {
        libraries()
        alice.battlefield(golem, dial, "Island")
        bob.battlefield(runt)
        hits(golem)
        alice.activates(dial)
        playOut()
        assertEquals(2, state.turn.number)
        expect {
            bob.life shouldBe 13
            alice.battlefield has golem
        }
        advanceTo(TurnStep.EndOfCombat, turn = 2)
        playOut()
        expect { alice.graveyard has golem }
    }

    // ---- The five talismans (Angel's Feather, Kraken's Eye, Demon's Horn, Dragon's Claw, Wurm's Tooth)

    // CR 105.2, 603.2: each sees its own colour in any player's spell, two see a spell of two colours, none a colourless one; the life is optional
    @Test
    fun talismansSeeTheirColorInAnyPlayersSpell() {
        val spells = listOf(Triple("{W}", listOf("Plains"), 1), Triple("{U}", listOf("Island"), 1), Triple("{B}", listOf("Swamp"), 1),
            Triple("{R}", listOf("Mountain"), 1), Triple("{G}", listOf("Forest"), 1), Triple("{W}{U}", listOf("Plains", "Island"), 2),
            Triple("{1}", listOf("Plains"), 0))
        for ((cost, mana, gained) in spells) {
            val chant = Cards.invent("Orrowind Chant ${cost.filter { it.isLetterOrDigit() }}", cost, "Instant", "Draw a card.")
            for (taken in listOf(true, false)) scenario(players = 3) {
                libraries()
                alice.battlefield(*talismans.toTypedArray())
                carol.battlefield(*mana.toTypedArray())
                carol.hand(chant)
                turn(number = 3, active = carol)
                carol.casts(chant)
                playOut(may = taken)
                expect {
                    alice.life shouldBe if (taken) 20 + gained else 20
                    carol.life shouldBe 20
                    carol.hand.names shouldBe listOf("Plains")
                }
            }
        }
    }

    // ---- Sunlit Den Warden (Pride Guardian)

    // CR 509.3a: it blocks two creatures and triggers once
    @Test
    fun wardenGainsLifeOnceForADoubleBlock() = scenario {
        alice.battlefield(runt, ox)
        bob.battlefield(warden, formation)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(runt, ox)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(warden to runt, warden to ox)
        playOut()
        expect { bob.life shouldBe 23 }
    }

    // ---- Royal Executioner (Royal Assassin)

    // CR 508.1f, 702.20b, 115.1: an attacker with vigilance isn't tapped; CR 608.2b: one untapped in response is no legal target any more
    @Test
    fun executionerNeedsATappedCreatureAsItResolves() {
        for (untapped in listOf(false, true)) scenario {
            alice.battlefield(executioner)
            bob.battlefield(runt, ox, sentinel)
            bob.hand(steadying)
            turn(number = 2, active = bob)
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(runt, ox, sentinel)
            bob.passes()
            alice.activates(executioner)
            assertEquals(setOf(target(runt), target(ox)), decision<Decision.Targets>().options.toSet())
            targets(ox)
            if (untapped) {
                alice.passes()
                bob.casts(steadying, target = ox)
            }
            playOut()
            expect { if (untapped) bob.battlefield has ox else bob.graveyard has ox }
        }
    }
}
