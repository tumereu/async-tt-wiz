package arcanum.engine.resolution

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Problem report N6J6XR (owner playtest, 2026-12-25): a copy of a spell whose targets are limited by its X has the X of the spell it copies (CR 707.10),
 * so its controller may choose new targets for it among all that X allows (CR 707.10c); and what is asked as the copy resolves, and as a
 * spell is cast while it does, is asked in its own words.
 */
class CopyOfXSpellTargetsTest {
    private val goblin = Cards.invent("Coin Test Goblin", "{0}", "Legendary Creature — Goblin Wizard",
        "Whenever you cast an instant or sorcery spell, flip a coin. If you lose the flip, return that spell to its owner's hand. If you win the flip, " +
            "copy that spell, and you may choose new targets for the copy.", "2/2")
    private val finale = Cards.invent("Coin Test Finale", "{X}{R}", "Sorcery",
        "You may cast up to one target instant card and/or up to one target sorcery card from your graveyard each with mana value X or less without " +
            "paying their mana costs. If a spell cast this way would be put into your graveyard, exile it instead. If X is 10 or more, copy each of those " +
            "spells twice. You may choose new targets for the copies.")
    private val jab = Cards.invent("Coin Test Jab", "{R}", "Instant", "Kicker {1}\nCoin Test Jab deals 1 damage to any target.")
    private val tonic = Cards.invent("Coin Test Tonic", "{1}", "Instant", "You gain 2 life.")
    private val costly = Cards.invent("Coin Test Feast", "{4}", "Instant", "You gain 5 life.")

    private val warp = Cards.invent("Coin Test Warp", "{2}{U}", "Enchantment",
        "Whenever an opponent casts an instant or sorcery spell, you gain 1 life. You may choose new targets for that spell.")

    /** Alice casts the Finale for X = 2 at the Jab, wins the flip, and the trigger resolves. */
    private fun Scenario.copied() {
        alice.battlefield(goblin, "Mountain", "Mountain", "Mountain")
        alice.graveyard(jab, tonic, costly)
        alice.hand(finale)
        random(Answer.CoinFlip(true))
        alice.casts(finale, x = 2, targets = listOf(jab))
        allPass()
    }

    /** Answers the question of new targets with [name]; whatever way it is asked. */
    private fun Scenario.newTarget(name: String) {
        if (pending is Decision.May) answer(Answer.YesNo(true))
        val d = decision<Decision.Targets>()
        assertEquals(setOf<TargetRef>(target(jab), target(tonic)), d.options.toSet(), "every card X allows, the present one too, not the costlier one")
        answer(Answer.Targets(listOf(target(name))))
    }

    // CR 707.10, 707.10c
    @Test fun aCopysNewTargetsAreThoseItsXAllows() = scenario {
        copied()
        assertTrue(pending != null, "asked about new targets as the copy is made: ${state.stack}")
        newTarget(tonic)
        expect { stack.names shouldBe listOf(finale, "copy of $finale") }
        allPass()
        alice.chooses(tonic)
        // Under the Goblin's trigger for it
        assertTrue(state.stack.any { state.obj(it)?.definition?.faces?.first()?.name == tonic }, "the copy casts its new target: ${state.stack}")
    }

    // CR 707.10c: nothing to ask when the X allows only the present target
    @Test fun aCopyWithNoOtherLegalTargetIsNotAskedAbout() = scenario {
        alice.battlefield(goblin, "Mountain", "Mountain", "Mountain")
        alice.graveyard(jab, costly)
        alice.hand(finale)
        random(Answer.CoinFlip(true))
        alice.casts(finale, x = 2, targets = listOf(jab))
        allPass()
        assertEquals(null, pending)
        expect { stack.names shouldBe listOf(finale, "copy of $finale") }
    }

    // CR 115.7d: new targets for the spell itself are among those its X allows, too
    @Test fun aSpellsNewTargetsAreThoseItsXAllows() = scenario {
        alice.graveyard(jab, tonic, costly)
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(finale)
        bob.battlefield(warp)
        alice.casts(finale, x = 2, targets = listOf(jab))
        allPass()
        assertEquals("Choose new targets?", decision<Decision.May>().text)
        newTarget(tonic)
        assertEquals(listOf<TargetRef>(target(tonic)), state.stackItems.getValue(state.stack.last()).targets.values.flatten())
    }

    // STK-260, CR 608.2d
    @Test fun theCopysOwnChoiceAsksInItsOwnSentence() = scenario {
        copied()
        while (pending is Decision.May) answer(Answer.YesNo(false))
        (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(target(jab)))) }
        allPass()
        assertTrue(decision<Decision.ChooseObjects>().text.startsWith("You may cast up to one target instant card"),
            "the choice of what to cast: ${pending}")
        alice.chooses(jab)
        assertEquals("Pay the Kicker cost?", decision<Decision.May>().text)
    }
}
