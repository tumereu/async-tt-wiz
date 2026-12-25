package arcanum.engine.sets.aer

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/**
 * AER fixes: "N damage to A and M damage to B" is one instruction, so one damage event (CR 608.2f). The invented names carry the wordings of
 * Dagger Caster, Seismic Wave and Jaya, Venerated Firemage. Hungry Flames' is in [AerChunk09CombatTokensDamageDestroyScenariosTest].
 */
class AerFixDamageAtOnceScenariosTest {
    private val pennon = Cards.invent("Aer Dawn Pennon", "{2}{W}", "Enchantment", "Creatures you control have lifelink.")
    private val listener = Cards.invent("Aer Glad Listener", "{1}{W}", "Creature — Human Cleric",
        "Whenever you gain life, put a +1/+1 counter on this creature.", "1/1")
    private val juggler = Cards.invent("Aer Lobby Juggler", "{3}{R}", "Creature — Viashino Rogue",
        "When this creature enters, it deals 1 damage to each opponent and 1 damage to each creature your opponents control.", "2/3")
    private val regent = Cards.invent("Aer Ember Regent", "{4}{R}", "Legendary Planeswalker — Jaya",
        "If another red source you control would deal damage to a permanent or player, it deals that much damage plus 1 to that permanent or player instead.",
        loyalty = "5")
    private val quake = Cards.invent("Aer Cresting Quake", "{2}{R}", "Instant",
        "Aer Cresting Quake deals 2 damage to any target and 1 damage to each nonartifact creature target opponent controls.")
    private val lizard = Cards.invent("Aer Thornback Lizard", "{4}{G}", "Creature — Lizard", "Whenever this creature is dealt damage, you gain 1 life.", "3/6")
    private val ox = Cards.invent("Aer Canal Ox", "{3}{G}", "Creature — Ox", "", "4/4")
    private val bull = Cards.invent("Aer Harbor Bull", "{3}{G}", "Creature — Ox", "", "4/4")
    private val yak = Cards.invent("Aer Pasture Yak", "{3}{G}", "Creature — Ox", "", "4/4")

    /** Two opponents and their three creatures are dealt damage at once: Alice gains the 5 life in one event, not 2 and then 3. */
    // CR 608.2f (one action on several players and objects is simultaneous), 702.15b, 119.9
    @Test
    fun eachOpponentAndTheirCreaturesAreDealtDamageAtOnce() = scenario(players = 3) {
        alice.battlefield(pennon, listener, *Array(4) { "Mountain" })
        alice.hand(juggler)
        bob.battlefield(ox)
        carol.battlefield(bull, yak)
        alice.casts(juggler)
        resolveAll()
        expect {
            alice.life shouldBe 25
            bob.life shouldBe 19
            carol.life shouldBe 19
            ox.view.obj?.damage shouldBe 1
            bull.view.obj?.damage shouldBe 1
            yak.view.obj?.damage shouldBe 1
            listener.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    /** Bob's Lizard is the target and one of the target opponent's creatures: the Quake deals it 3 at once. The Regent adds 1 to that once, not to a 2
     * and to a 1 separately, and the Lizard is dealt damage once. Carol's creature isn't touched. */
    // CR 608.2f, 120.4b, 614.5 (a replacement effect changes an event once)
    @Test
    fun aRecipientOfBothAmountsIsDealtTheirSumOnce() = scenario(players = 3) {
        alice.battlefield(regent, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(*Array(3) { "Mountain" })
        alice.hand(quake)
        bob.battlefield(lizard, ox)
        carol.battlefield(bull)
        alice.casts(quake, targets = listOf(lizard, "bob"))
        resolveAll()
        expect {
            lizard.view.obj?.damage shouldBe 4
            ox.view.obj?.damage shouldBe 2
            bull.view.obj?.damage shouldBe 0
            bob.life shouldBe 21
        }
    }
}
