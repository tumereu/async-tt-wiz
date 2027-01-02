package arcanum.engine.sets.zen

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.tdm.pickTargets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Two ZEN Traps and a creature that attaches an Equipment, played: invented names with the real cards' oracle text. */
class ZenChunk09WalksTrapsAndCostsScenariosTest {
    private val thoughtshatter = Cards.invent("Thoughtshatter Trap", "{2}{U}{U}", "Instant — Trap", """
        If an opponent cast three or more spells this turn, you may pay {0} rather than pay this spell's mana cost.
        Exile any number of target spells.
    """)
    private val leechthorn = Cards.invent("Leechthorn Trap", "{5}{B}{B}", "Instant — Trap", """
        If an opponent gained life this turn, you may pay {B} rather than pay this spell's mana cost.
        Target player loses 5 life and you gain 5 life.
    """)
    private val outfitter = Cards.invent("Skyrope Outfitter", "{W}{W}", "Creature — Kor Soldier",
        "When this creature enters, you may attach target Equipment you control to target creature you control.", "2/2")

    private val echo = Cards.invent("Trapyard Echo", "{U}{R}", "Instant", "Copy target instant or sorcery spell you control.")
    private val roar = Cards.invent("Trapyard Roar", "{1}{G}", "Instant", "This spell can't be countered.\nYou gain 5 life.")
    private val cleaver = Cards.invent("Cragfall Cleaver", "{2}", "Artifact — Equipment", "Equipped creature gets +2/+2.\nEquip {3}")

    private fun Scenario.givePriority(to: ScenarioPlayer) { while (state.priority.holder != to.id) passPriority() }
    /** Whether Alice, given priority, is offered [trap] for its cheaper cost (CR 118.9a, 601.2b). */
    private fun Scenario.cheap(trap: String): Boolean {
        givePriority(alice)
        return Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(trap) && it.way.alternative != null }
    }

    // CR 601.2i, 707.10: three spells one opponent cast, resolved or not; not your own, a copy, or two opponents' together. CR 601.2c: some of
    // the spells on the Stack; exiling isn't countering (CR 701.6a), so one that can't be countered goes too
    @Test
    fun thoughtshatterIsFreeOnceOneOpponentCastThreeSpells() = scenario(players = 3) {
        alice.hand(thoughtshatter, Plain.heal, Plain.heal, Plain.heal)
        bob.hand(Plain.shock, echo, roar)
        carol.hand(Plain.heal)
        repeat(3) {
            alice.castsWithoutCosts(Plain.heal)
            playOut()
        }
        assertFalse(cheap(thoughtshatter))
        bob.castsWithoutCosts(Plain.shock, target = "alice")
        bob.castsWithoutCosts(echo, target = Plain.shock)
        resolve()
        assertEquals(2, state.stack.size, "the spell and its copy")
        assertFalse(cheap(thoughtshatter))
        carol.castsWithoutCosts(Plain.heal)
        assertFalse(cheap(thoughtshatter))
        bob.castsWithoutCosts(roar)
        assertTrue(cheap(thoughtshatter))
        alice.casts(thoughtshatter, targets = listOf(Plain.shock, roar), way = ownAlternative(thoughtshatter))
        playOut()
        expect {
            bob.exile has Plain.shock
            bob.exile has roar
            bob.life shouldBe 20
            carol.life shouldBe 22
            // the copy still dealt its 2
            alice.life shouldBe 26 - 2
        }
    }

    // CR 119.3, 118.9a: any opponent's gain counts, yours doesn't; the player who loses life may be another
    @Test
    fun leechthornIsCheapOnceAnOpponentGainedLife() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(leechthorn, Plain.heal)
        carol.hand(Plain.heal)
        alice.castsWithoutCosts(Plain.heal)
        playOut()
        assertFalse(cheap(leechthorn))
        carol.castsWithoutCosts(Plain.heal)
        playOut()
        assertTrue(cheap(leechthorn))
        alice.casts(leechthorn, target = "bob", way = ownAlternative(leechthorn))
        playOut()
        expect {
            bob.life shouldBe 15
            alice.life shouldBe 27
            carol.life shouldBe 22
        }
    }

    // CR 701.3a: taken from the creature it was on; CR 603.5: or left there
    @Test
    fun outfitterMayMoveAnEquipment() = listOf(true, false).forEach { yes ->
        scenario {
            alice.battlefield(Plain.bear, cleaver)
            attach(cleaver, Plain.bear)
            alice.hand(outfitter)
            alice.castsWithoutCosts(outfitter)
            playOut(cleaver, outfitter, may = yes)
            expect {
                outfitter.power shouldBe if (yes) 4 else 2
                Plain.bear.power shouldBe if (yes) 2 else 4
            }
        }
    }

    // CR 608.2b: with the creature gone the Equipment, still a legal target, stays where it is
    @Test
    fun outfitterMovesNothingToACreatureThatIsGone() = scenario {
        alice.battlefield(Plain.bear, cleaver)
        attach(cleaver, Plain.bear)
        alice.hand(outfitter)
        bob.hand(Plain.doom)
        alice.castsWithoutCosts(outfitter)
        resolveAll()
        pickTargets(cleaver, outfitter)
        assertEquals(1, state.stack.size)
        bob.castsWithoutCosts(Plain.doom, target = outfitter)
        playOut()
        expect {
            alice.graveyard has outfitter
            alice.battlefield has cleaver
            Plain.bear.power shouldBe 4
        }
    }
}
