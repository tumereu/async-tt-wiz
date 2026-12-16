package arcanum.engine.sets.eld

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** ELD chunk 08 played: an attack trigger that pumps another attacker by the source's power, a hybrid-cost grant of indestructible, and a
 * planeswalker whose first ability pumps and whose second damages two creatures that then can't block. */
class EldChunk08ApplyScenariosTest {
    private fun Scenario.resolveAll() {
        var guard = 40
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    private val faren = Cards.invent("Syr Haren, the Hammerhand", "{G}{G}", "Legendary Creature — Human Knight",
        "Whenever Syr Haren attacks, another target attacking creature gets +X/+X until end of turn, where X is Syr Haren's power.", "2/2")
    private val rider = Cards.invent("Steadfast Rider", "{W/B}{W/B}{W/B}{W/B}", "Creature — Human Knight", """
        {W/B}{W/B}: This creature gains lifelink until end of turn.
        {W/B}{W/B}{W/B}: This creature gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
    """.trimIndent(), "4/2")
    private val ronan = Cards.invent("Ronan, Fearless Emberweaver", "{3}{R}{R}", "Legendary Planeswalker — Ronan", """
        [+1]: Up to one target creature gets +3/+0 and gains first strike until end of turn.
        [−2]: Ronan deals 1 damage to each of up to two target creatures. Those creatures can't block this turn.
        [−9]: Gain control of all creatures until end of turn. Untap them. They gain haste until end of turn.
    """.trimIndent(), loyalty = "5")
    private val ox = Cards.invent("Plodding Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val brute = Cards.invent("Hulking Brute", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val bear = Cards.invent("Marsh Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wall = Cards.invent("Lichenback Wall", "{1}{G}", "Creature — Wall", "", "0/5")

    // CR 508.2, 603.2, 613.4c: X is Haren's power (2), so the other attacker gets +2/+2 and Haren doesn't
    @Test
    fun harenPumpsTheOtherAttackerByItsPower() = scenario {
        alice.battlefield(faren, ox)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(faren, ox)
        resolveAll()
        expect {
            ox.power shouldBe 4
            ox.toughness shouldBe 4
            faren.power shouldBe 2
        }
    }

    // CR 702.12a (indestructible), 107.4e (each hybrid symbol is paid with W or B), 611.2c
    @Test
    fun riderGainsIndestructibleForThreeHybridMana() = scenario {
        alice.battlefield(rider, "Plains", "Swamp", "Plains")
        alice.activates(rider, ability = 1)
        playOut()
        expect {
            rider hasKeyword Keyword.Indestructible.kind
            rider lacksKeyword Keyword.Lifelink.kind
        }
    }

    // CR 606.3, 613.4c, 702.7a: the +1 gives up to one creature +3/+0 and first strike
    @Test
    fun ronanPlusOnePumpsACreature() = scenario {
        alice.battlefield(ronan, ox, counters = listOf(CounterKind.Loyalty to 5))
        alice.activates(ronan, ability = 0, target = ox)
        playOut()
        expect {
            ronan.loyalty shouldBe 6
            ox.power shouldBe 5
            ox hasKeyword Keyword.FirstStrike.kind
        }
    }

    // CR 120.3, 509.1b: 1 damage to each of two creatures, which then can't block this turn; a third creature still can
    @Test
    fun ronanMinusTwoDamagesTwoCreaturesThatCantBlock() = scenario(players = 3) {
        alice.battlefield(ronan, brute, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield(bear, wall)
        carol.battlefield(ox)
        alice.activates(ronan, ability = 1, targets = listOf(bear, wall))
        playOut()
        expect {
            ronan.loyalty shouldBe 3
            bear.view.obj?.damage shouldBe 1
            wall.view.obj?.damage shouldBe 1
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to brute) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(wall to brute) }
    }
}
