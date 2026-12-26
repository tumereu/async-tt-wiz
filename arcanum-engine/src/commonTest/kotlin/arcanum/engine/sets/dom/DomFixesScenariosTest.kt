package arcanum.engine.sets.dom

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Dominaria fix step, played: "flip two coins" is two coin flips of one instruction (CR 705.1, 705.3), and "a source of your choice"
 * can be a creature that died while its ability waits on the Stack (CR 609.7a). The invented names carry the oracle text of Two-Headed
 * Giant and Healing Grace, beside a coin replacement, a coin-flip trigger and a dies trigger.
 */
class DomFixesScenariosTest {
    private val giant = Cards.invent("Twin-Skulled Brute DOMfx", "{2}{R}{R}", "Creature — Giant Warrior",
        "Whenever this creature attacks, flip two coins. If both coins come up heads, this creature gains double strike until end of turn. If both coins come up tails, this creature gains menace until end of turn.",
        "4/4")
    private val regent = Cards.invent("Lucky Regent DOMfx", "{4}{U}", "Legendary Creature — Human Noble",
        "The first time you flip one or more coins each turn, those coins come up heads and you win those flips.", "4/5")
    private val charm = Cards.invent("Gambler's Charm DOMfx", "{2}", "Artifact", "Whenever you win a coin flip, you gain 1 life.")

    // CR 705.1, 705.3: the two coins are flipped by one instruction, so "those coins" of the replacement are both (heads, won: double strike,
    // not the menace their tails would give), and each coin is its own flip: "whenever you win a coin flip" triggers twice (3 players)
    @Test
    fun twoHeadedGiantsCoinsAreTwoFlipsReplacedTogether() = scenario(players = 3) {
        alice.battlefield(giant, regent, charm)
        random(Answer.CoinFlip(false), Answer.CoinFlip(false))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant, defender = "bob")
        playOut()
        expect {
            giant hasKeyword Keyword.DoubleStrike.kind
            giant lacksKeyword Keyword.Menace.kind
            alice.life shouldBe 22
        }
    }

    // CR 705.1, 705.2: each coin comes up on its own: heads and tails is neither "both heads" nor "both tails", and nobody won either flip
    @Test
    fun twoHeadedGiantsHeadsAndTailsGivesNeither() = scenario {
        alice.battlefield(giant, charm)
        random(Answer.CoinFlip(true), Answer.CoinFlip(false))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant)
        playOut()
        expect {
            giant lacksKeyword Keyword.DoubleStrike.kind
            giant lacksKeyword Keyword.Menace.kind
            alice.life shouldBe 20
        }
    }

    private val grace = Cards.invent("Mending Grace DOMfx", "{W}", "Instant",
        "Prevent the next 3 damage that would be dealt to any target this turn by a source of your choice. You gain 3 life.")
    private val wisp = Cards.invent("Bursting Wisp DOMfx", "{R}", "Creature — Elemental", "When this creature dies, it deals 2 damage to each player.", "1/1")
    private val slay = Cards.invent("Swift Slaying DOMfx", "{B}", "Instant", "Destroy target creature.")

    // CR 609.7a, 603.10a: the creature that died is referred to only by its "when this creature dies" ability on the Stack, and can be chosen
    // as the source (as it last existed, not its card in the graveyard); CR 615.7: its 2 damage to Alice is prevented, not Bob's or Carol's
    @Test
    fun healingGraceChoosesTheDeadSourceOfATriggerOnTheStack() = scenario(players = 3) {
        bob.battlefield(wisp)
        val source = card(wisp)
        alice.hand(slay, grace)
        alice.castsWithoutCosts(slay, target = wisp)
        resolve()
        alice.castsWithoutCosts(grace, target = "alice")
        resolve()
        assertTrue(source in decision<Decision.ChooseObjects>().options)
        alice.answers(Answer.Objects(listOf(source)))
        resolveAll()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }
}
