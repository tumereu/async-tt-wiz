package arcanum.engine.sets.m12

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Magic 2012 chunk 07 in play: X chosen and paid in an attack trigger that already has its target (Flameblast Dragon), an optional damage trigger of a
 * creature that died (Goblin Arsonist), damage and life from one spell (Sorin's Vengeance) and a cast that taps several lands (Manabarbs).
 */
class M12Chunk07DamageScenariosTest {
    private val tyrant = Cards.invent("Furnacewing Tyrant", "{4}{R}{R}", "Creature — Dragon", """
        Flying
        Whenever this creature attacks, you may pay {X}{R}. If you do, it deals X damage to any target.
    """, "5/5")
    private val firebrand = Cards.invent("Snickering Firebrand", "{R}", "Creature — Goblin Shaman",
        "When this creature dies, you may have it deal 1 damage to any target.", "1/1")
    private val retribution = Cards.invent("Voskar's Retribution", "{4}{B}{B}{B}", "Sorcery",
        "Voskar's Retribution deals 10 damage to target player or planeswalker and you gain 10 life.")
    private val flame = Cards.invent("Tithing Flame", "{3}{R}", "Enchantment",
        "Whenever a player taps a land for mana, this enchantment deals 1 damage to that player.")
    private val ox = Cards.invent("Saltmeadow Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val walker = Cards.invent("Saltmeadow Recluse", "{3}{W}", "Legendary Planeswalker — Elspeth", "[+1]: You gain 1 life.", loyalty = "4")
    private val unmake = Cards.invent("Saltmeadow Unmaking", "{0}", "Instant", "Destroy target permanent.")
    private val salve = Cards.invent("Saltmeadow Salve", "{1}{W}", "Instant", "You gain 5 life.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    private fun Scenario.tyrantAttacksAiming(at: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tyrant, defender = "bob")
        targets(at)
    }

    // ---- Furnacewing Tyrant (Flameblast Dragon)

    // CR 603.3d, 107.3f, 118.12: the target is known before X is chosen and paid as the ability resolves; Carol isn't even attacked
    @Test
    fun tyrantPaysForXAfterItsTargetIsChosen() = scenario(players = 3) {
        alice.battlefield(tyrant, *lands("Mountain", 4))
        carol.battlefield(ox)
        tyrantAttacksAiming(ox)
        resolveAll()
        may(true)
        assertEquals(0, decision<Decision.ChooseNumber>().min)
        answer(Answer.Number(3))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect {
            carol.graveyard has ox
            "Mountain".tapped shouldBe true
            bob.life shouldBe 20
        }
    }

    // CR 118.12: not paying is no damage
    @Test
    fun tyrantsPaymentMayBeDeclined() = scenario {
        alice.battlefield(tyrant, *lands("Mountain", 4))
        tyrantAttacksAiming("bob")
        resolveAll()
        may(false)
        resolveAll()
        assertEquals(null, pending)
        expect {
            bob.life shouldBe 20
            "Mountain".tapped shouldBe false
        }
    }

    // CR 608.2b: its only target gone, the ability doesn't resolve, so nothing asks for a payment
    @Test
    fun tyrantAsksForNoPaymentWithoutItsTarget() = scenario {
        alice.battlefield(tyrant, *lands("Mountain", 4))
        bob.battlefield(ox)
        bob.hand(unmake)
        tyrantAttacksAiming(ox)
        alice.passes()
        bob.casts(unmake, target = ox)
        resolveAll()
        assertEquals(null, pending)
        expect {
            bob.graveyard has ox
            stack.isEmpty()
            "Mountain".tapped shouldBe false
        }
    }

    // ---- Snickering Firebrand (Goblin Arsonist)

    // CR 603.10a, 603.3d, 608.2d: the target as it is put on the Stack, yes or no as it resolves
    @Test
    fun firebrandMayDealItsDamage() {
        for (yes in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(firebrand)
            alice.hand(unmake)
            alice.casts(unmake, target = firebrand)
            resolveAll()
            targets("carol")
            resolveAll()
            may(yes)
            resolveAll()
            expect {
                alice.graveyard has firebrand
                carol.life shouldBe if (yes) 19 else 20
                bob.life shouldBe 20
            }
        }
    }

    // ---- Voskar's Retribution (Sorin's Vengeance)

    // CR 120.3c, 119.3: ten loyalty counters off, and ten life whatever was the target
    @Test
    fun retributionAtAPlaneswalkerStillGivesTheLife() = scenario {
        alice.battlefield(*lands("Swamp", 7))
        alice.hand(retribution)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 12))
        alice.casts(retribution, target = walker)
        resolveAll()
        expect {
            walker.counters(CounterKind.Loyalty) shouldBe 2
            alice.life shouldBe 30
            bob.life shouldBe 20
        }
    }

    // CR 608.2b: its target destroyed in response, it doesn't resolve and gives no life
    @Test
    fun retributionWithoutItsTargetGivesNoLife() = scenario {
        alice.battlefield(*lands("Swamp", 7))
        alice.hand(retribution)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 12))
        bob.hand(unmake)
        alice.casts(retribution, target = walker)
        alice.passes()
        bob.casts(unmake, target = walker)
        resolveAll()
        expect {
            alice.graveyard has retribution
            alice.life shouldBe 20
        }
    }

    // ---- Tithing Flame (Manabarbs)

    // CR 603.3, 605.4a: each land tapped to pay for a spell triggers; the abilities wait until the spell is cast and resolve before it
    @Test
    fun eachLandTappedForASpellBurnsItsCasterFirst() = scenario(players = 3) {
        alice.battlefield(flame)
        bob.battlefield("Plains", "Plains")
        bob.hand(salve)
        turn(number = 2, active = bob)
        bob.casts(salve)
        (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) }
        expect { stack.size shouldBe 3 }
        allPass()
        allPass()
        expect {
            bob.life shouldBe 18
            stack.names shouldBe listOf(salve)
        }
        allPass()
        expect {
            bob.life shouldBe 23
            alice.life shouldBe 20
            carol.life shouldBe 20
        }
    }
}
