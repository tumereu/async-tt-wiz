package arcanum.engine.sets.khm

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * KHM chunk 15: what the engine hadn't played: a creature that can't be countered and draws when any of your creatures hits a player, a
 * life-gain end-step trigger of "each end step" (the other player's too), and a two-part destroy-and-gain-life spell.
 */
class KhmChunk15CostsTokensDamageScenariosTest {
    private val nutKeeper = Cards.invent("Khm15 Nut Keeper", "{3}{G}", "Legendary Creature — Squirrel",
        "This spell can't be countered.\nIndestructible\nThis creature attacks each combat if able.\nWhenever a creature you control deals combat damage to a player, draw a card.", "1/1")
    private val denial = Cards.invent("Khm15 Hard Denial", "{U}{U}", "Instant", "Counter target spell.")
    private val bear = Cards.invent("Khm15 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val herald = Cards.invent("Khm15 Dawn Herald", "{4}{W}{W}", "Creature — Angel Cleric",
        "Flying\nLifelink\nAt the beginning of each end step, if you gained 4 or more life this turn, create a 4/4 white Angel creature token with flying and vigilance.", "4/5")
    private val balm = Cards.invent("Khm15 Healing Balm", "{W}", "Instant", "You gain 4 life.")
    private val sip = Cards.invent("Khm15 Small Sip", "{W}", "Instant", "You gain 3 life.")
    private val grace = Cards.invent("Khm15 Call Down Grace", "{2}{W}", "Instant", "Destroy target artifact or enchantment. You gain 4 life.")
    private val relic = Cards.invent("Khm15 Old Relic", "{2}", "Artifact", "")
    private val shrine = Cards.invent("Khm15 Quiet Shrine", "{1}{W}", "Enchantment", "")

    // CR 101.2: "can't be countered" beats a counterspell; the spell stays on the Stack and resolves
    @Test
    fun cantBeCounteredByACounterspell() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(nutKeeper)
        bob.battlefield("Island", "Island")
        bob.hand(denial)
        alice.casts(nutKeeper)
        alice.passes()
        bob.casts(denial, target = nutKeeper)
        resolveAll()
        expect {
            alice.battlefield has nutKeeper
            bob.graveyard has denial
        }
    }

    // CR 510.2, 603.2: any creature you control dealing combat damage to a player triggers it, once for each creature
    @Test
    fun drawsForEachCreatureThatHitsAPlayer() = scenario {
        alice.battlefield(nutKeeper, bear)
        alice.library("Forest", "Forest", "Forest")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(nutKeeper, bear)
        advanceTo(TurnStep.End)
        resolveAll()
        expect { bob.life shouldBe 17 }
        assertEquals(2, alice.hand.names.size)
    }

    // CR 603.4, 119.3: gaining 4 life with lifelink this turn makes the token at the end step
    @Test
    fun lifelinkDamageMakesAnAngelAtTheEndStep() = scenario {
        alice.battlefield(herald)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(herald)
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.life shouldBe 24
            alice.battlefield has "Angel Token"
        }
    }

    // CR 603.4: the intervening "if" is checked at the end step: 3 life is not enough
    @Test
    fun gainingThreeLifeMakesNoAngel() = scenario {
        alice.battlefield(herald, "Plains")
        alice.hand(sip)
        alice.casts(sip)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.life shouldBe 23 }
        assertEquals(0, alice.battlefield.names.count { it == "Angel Token" })
    }

    // CR 603.4: "each end step" includes the other player's: life gained in their turn counts
    @Test
    fun lifeGainedInAnOpponentsTurnMakesAnAngelAtTheirEndStep() = scenario {
        alice.battlefield(herald, "Plains")
        alice.hand(balm)
        alice.library("Plains", "Plains", "Plains")
        bob.library("Plains", "Plains", "Plains")
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.passes()
        alice.casts(balm)
        resolveAll()
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        expect { alice.battlefield has "Angel Token" }
    }

    // CR 608.2c: both parts of the spell happen in order; the target is destroyed and the caster gains the life
    @Test
    fun invokeTheDivineDestroysAnEnchantmentAndGainsLife() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(grace)
        bob.battlefield(shrine, relic)
        alice.casts(grace, target = shrine)
        resolveAll()
        expect {
            bob.graveyard has shrine
            bob.battlefield has relic
            alice.life shouldBe 24
        }
    }

    // CR 115.1, 608.2b: with two opponents, only the chosen target is destroyed
    @Test
    fun invokeTheDivineTargetsAnArtifact() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(grace)
        bob.battlefield(shrine)
        carol.battlefield(relic)
        alice.casts(grace, target = relic)
        resolveAll()
        expect {
            carol.graveyard has relic
            bob.battlefield has shrine
            alice.life shouldBe 24
        }
    }
}
