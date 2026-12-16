package arcanum.engine.sets.thb

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.spm.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Chunk 12 of THB: additional costs (sacrifice, discard), devotion and turn-dependent cost reductions, the blocker restriction
 * "enchanted creatures or enchantment creatures" and removing a creature from combat. */
class ThbChunk12CostsAndRestrictionsScenariosTest {
    private val burglar = Cards.invent("Thb12 Shrine Burglar", "{1}{B}", "Creature — Human Rogue",
        "This creature can't be blocked by enchanted creatures or enchantment creatures.", "2/2")
    private val ward = Cards.invent("Thb12 Ward", "{W}", "Enchantment — Aura", "Enchant creature")
    private val bear = Cards.invent("Thb12 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Thb12 Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val spirit = Cards.invent("Thb12 Spirit", "{1}{W}", "Enchantment Creature — Spirit", "", "2/2")
    private val omen = Cards.invent("Thb12 Omen", "{1}{W}", "Enchantment", "")
    private val flare = Cards.invent("Thb12 Burning Tribute", "{2}{R}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature or enchantment.
        Thb12 Burning Tribute deals 5 damage to target creature.
    """.trimIndent())
    private val thrill = Cards.invent("Thb12 Chance of Fortune", "{1}{R}", "Instant", """
        As an additional cost to cast this spell, discard a card.
        Draw two cards.
    """.trimIndent())
    private val chimera = Cards.invent("Thb12 Sunrise Chimera", "{3}{W}{W}", "Creature — Chimera", """
        This spell costs {X} less to cast, where X is your devotion to white.
        Flying
    """.trimIndent(), "3/3")
    private val temple = Cards.invent("Thb12 White Temple", "{W}{W}", "Enchantment", "")
    private val naiad = Cards.invent("Thb12 Nymph of Hidden Pools", "{2}{U}", "Enchantment Creature — Nymph",
        "During turns other than yours, spells you cast cost {1} less to cast.", "2/3")
    private val dream = Cards.invent("Thb12 Quiet Dream", "{1}{U}", "Instant", "Draw a card.")
    private val labyrinth = Cards.invent("Thb12 Warren of Echoes", null, "Land", """
        {T}: Add {C}.
        {4}, {T}: Remove target attacking or blocking creature from combat.
    """.trimIndent())

    private fun Scenario.toCombat() = advanceTo(TurnStep.DeclareAttackers)

    private fun Scenario.cantPay() = assertEquals(emptyList(), decision<Decision.ManaPayment>().suggestion)

    // CR 509.1b, 303.4: an Aura makes a creature enchanted; neither it nor an enchantment creature may block, a plain creature may
    @Test
    fun enchantedCreaturesAndEnchantmentCreaturesCantBlockIt() = scenario {
        turn(step = TurnStep.PrecombatMain)
        alice.battlefield(burglar, "Plains")
        alice.hand(ward)
        bob.battlefield(bear, ox, spirit)
        alice.casts(ward, target = bear)
        resolveAll()
        toCombat()
        alice.attacks(burglar)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks("Thb12 Bear" to "Thb12 Shrine Burglar") }
        assertFailsWith<Throwable> { bob.blocks("Thb12 Spirit" to "Thb12 Shrine Burglar") }
        bob.blocks("Thb12 Ox" to "Thb12 Shrine Burglar")
    }

    // CR 601.2b, 118.8: sacrificing an enchantment pays the additional cost; the creature stays
    @Test
    fun tributeCanSacrificeAnEnchantment() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", omen, bear)
        alice.hand(flare)
        bob.battlefield(bear)
        alice.casts(flare, target = "Thb12 Bear", choosing = listOf("Thb12 Omen"))
        resolveAll()
        expect {
            alice.graveyard has omen
            alice.graveyard has flare
        }
    }

    // CR 601.2b: with nothing to sacrifice the spell can't be cast
    @Test
    fun tributeNeedsSomethingToSacrifice() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Plains")
        alice.hand(flare)
        bob.battlefield(bear)
        assertFailsWith<Throwable> { alice.casts(flare, target = "Thb12 Bear") }
    }

    // CR 601.2b, 118.8: the discarded card is chosen as the cost, then two cards are drawn
    @Test
    fun chanceDiscardsAsItIsCastAndDraws() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(thrill, omen)
        alice.library("Island", "Forest")
        alice.casts(thrill, choosing = listOf("Thb12 Omen"))
        resolveAll()
        expect {
            alice.graveyard has omen
            alice.hand has "Island"
            alice.hand has "Forest"
        }
    }

    // CR 601.2b: the spell itself is no card to discard
    @Test
    fun chanceNeedsAnotherCardToDiscard() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(thrill)
        assertFailsWith<Throwable> { alice.casts(thrill) }
    }

    // CR 700.5, 601.2f: a {W}{W} enchantment makes devotion 2, so {3}{W}{W} costs {1}{W}{W}
    @Test
    fun chimeraCostsLessByDevotion() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", temple)
        alice.hand(chimera)
        alice.casts(chimera)
        resolveAll()
        expect { chimera.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2f: without the devotion the full cost is due
    @Test
    fun chimeraWithoutDevotionCostsFive() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(chimera)
        alice.casts(chimera)
        cantPay()
    }

    // CR 601.2f: on an opponent's turn the spell is {1} cheaper, on its controller's own turn it isn't
    @Test
    fun spellsCostLessOnlyOnOtherPlayersTurns() = scenario {
        alice.battlefield(naiad, "Island")
        alice.hand(dream, dream)
        alice.library("Island", "Island")
        turn(1, active = bob)
        bob.passes()
        alice.casts(dream)
        resolveAll()
        expect { alice.graveyard has dream }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        alice.casts(dream)
        cantPay()
    }

    // CR 506.4, 702.12: removed from combat, the attacker deals no damage; the land's two abilities share its tapped state
    @Test
    fun labyrinthRemovesAnAttackerFromCombat() = scenario {
        alice.battlefield(bear)
        bob.battlefield(labyrinth, "Mountain", "Mountain", "Mountain", "Mountain")
        turn(step = TurnStep.PrecombatMain)
        toCombat()
        alice.attacks(bear)
        alice.passes()
        bob.activates(labyrinth, ability = 1, target = "Thb12 Bear", paying = listOf("Mountain", "Mountain", "Mountain", "Mountain"))
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 20
            labyrinth.tapped shouldBe true
        }
    }
}
