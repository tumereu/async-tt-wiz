package arcanum.engine.decision

import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Text for people (API review 3): decisions read as the printed text of the ability they are about, and changes made
 * by a spell's or ability's instructions say what made them, for history lines.
 */
class DecisionTextsTest {
    /** Warden's Reclamation cast from a graveyard: "you may copy this spell" is asked with its sentence of the card. */
    // CR 608.2d
    @Test
    fun aMayIsItsSentenceOfTheCard() = scenario {
        alice.graveyard("Warden's Reclamation", "Tinkered Mite")
        alice.castsWithoutCosts("Warden's Reclamation", target = "Tinkered Mite")
        resolve()
        assertEquals("If this spell was cast from a graveyard, you may copy this spell and may choose a new target for the copy.",
            decision<Decision.May>().text)
    }

    /** Stormforge Charm's modes are its three "• " lines. */
    // CR 700.2
    @Test
    fun modesAreTheirLines() = scenario {
        alice.battlefield("Island", "Mountain")
        alice.hand("Stormforge Charm")
        perform(Input.Cast(alice.id, card("Stormforge Charm")))
        assertEquals(listOf(
            "Counter target noncreature spell unless its controller pays {2}.",
            "Stormforge Charm deals 2 damage to target creature.",
            "Draw two cards, then discard two cards.",
        ), decision<Decision.Modes>().options.map { it.text })
    }

    /** "Unless its controller pays {2}": the payer is asked with the sentence of the mode. */
    // CR 118.12
    @Test
    fun aCostToPayOnResolutionIsItsSentence() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand("Storm Spark", "Stormforge Charm")
        alice.castsWithoutCosts("Storm Spark", target = "bob")
        alice.castsWithoutCosts("Stormforge Charm", modes = listOf(0), target = "Storm Spark")
        resolve()
        val pay = decision<Decision.May>()
        assertEquals(alice.id, pay.player)
        assertEquals("Counter target noncreature spell unless its controller pays {2}.", pay.text)
        assertNotNull(pay.cost)
    }

    /** An invented modal spell whose modes each make the target opponent choose what to exile. */
    private val grudges = arcanum.engine.cards.Cards.invent("Ledger of Grudges", "{2}{B}", "Instant", """
        Choose one —
        • Target opponent exiles a creature they control.
        • Target opponent exiles an enchantment they control.
    """.trimIndent())
    private val bear = arcanum.engine.cards.Cards.invent("Ledger Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ward = arcanum.engine.cards.Cards.invent("Ledger Ward", "{1}{W}", "Enchantment", "")
    private val seal = arcanum.engine.cards.Cards.invent("Ledger Seal", "{1}{W}", "Enchantment", "")

    /** Problem report PKSNR3: the opponent asked to choose for the caster's chosen mode is asked with that mode's line, never
     * the modal header ("Choose one —"); three players, the third untouched. */
    // CR 700.2, 701.21a
    @Test
    fun aChoiceOfAChosenModeIsThatModesLine() = scenario(players = 3) {
        alice.hand(grudges)
        alice.battlefield("Swamp", "Swamp", "Swamp")
        bob.battlefield(bear, ward, seal)
        carol.battlefield(arcanum.engine.cards.Cards.invent("Ledger Owl", "{1}{U}", "Enchantment", ""))
        alice.castsWithoutCosts(grudges, target = "bob", modes = listOf(1))
        resolve()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, choice.player)
        assertEquals("Target opponent exiles an enchantment they control.", choice.text)
        bob.chooses(ward)
        expect {
            ward.zone shouldBe arcanum.api.Zone.Exile
            seal.zone shouldBe arcanum.api.Zone.Battlefield
            bear.zone shouldBe arcanum.api.Zone.Battlefield
        }
    }

    /** Two triggers of one source waiting together are told apart by text and origin (Crimson Mourner dying with
     * another creature: its two triggers are the same ability, so take Vivacity's two enters abilities). */
    // CR 603.3b
    @Test
    fun triggersToOrderHaveTheirTextAndOrigin() = scenario {
        alice.battlefield("Mountain", "Mountain", "Forest", "Forest", "Forest")
        alice.hand("Vivacity")
        alice.library("Forest", "Island")
        alice.casts("Vivacity", paying = listOf("Mountain", "Mountain#1", "Forest", "Forest#1", "Forest#2"))
        allPass()
        val order = decision<Decision.OrderTriggers>()
        assertEquals(setOf(
            "When this creature enters, if {R}{R} was spent to cast it, this creature deals 3 damage to any target.",
            "When this creature enters, if {G}{G} was spent to cast it, search your library for a land card, reveal it, put it into your hand, then shuffle. You gain 2 life.",
        ), order.triggers.map { it.text }.toSet())
        assertEquals(2, order.triggers.mapNotNull { it.origin }.distinct().size)
    }

    // ---- History

    /** Storm Spark at bob: the damage names its source, and bob's life change says Storm Spark made it. */
    // D33
    @Test
    fun lifeLostToASpellSaysWhichSpell() = scenario {
        alice.hand("Storm Spark")
        alice.castsWithoutCosts("Storm Spark", target = "bob")
        resolve()
        val life = applied.filterIsInstance<Change.Life>().single()
        assertEquals(17, life.after)
        assertEquals("Storm Spark", life.by?.name)
        assertEquals(alice.id, life.by?.controller)
        assertNotNull(life.by?.item)
    }

    /** Ossein Shards destroying Elvish Seer: the move is tagged destroyed and made by Ossein Shards; Ossein Shards'
     * own way to the graveyard after it resolves is the rules', with no maker. */
    // D33, CR 608.2n
    @Test
    fun aDestroyedCreatureSaysWhatDestroyedIt() = scenario {
        alice.hand("Ossein Shards")
        bob.battlefield("Elvish Seer")
        alice.castsWithoutCosts("Ossein Shards", target = "Elvish Seer")
        resolve()
        val moves = applied.filterIsInstance<Change.ZoneChange>()
        val destroyed = moves.single { z -> z.moves.any { Meaning.Destroyed in it.meanings } }
        assertEquals("Ossein Shards", destroyed.by?.name)
        val resolved = moves.single { z -> z.moves.any { Meaning.Resolved in it.meanings } }
        assertNull(resolved.by)
    }

    /** Mana Seep countering Storm Spark: the Stack item is removed as countered, by Mana Seep. */
    // D33, CR 701.6a
    @Test
    fun aCounteredSpellSaysWhatCounteredIt() = scenario {
        alice.hand("Storm Spark")
        bob.hand("Mana Seep")
        alice.castsWithoutCosts("Storm Spark", target = "bob")
        bob.castsWithoutCosts("Mana Seep", target = "Storm Spark")
        resolve()
        if (pending is Decision.May) answer(Answer.YesNo(false))
        val removed = applied.filterIsInstance<Change.StackItemRemoved>().single { Meaning.Countered in it.meanings }
        assertEquals("Mana Seep", removed.by?.name)
        assertTrue(applied.filterIsInstance<Change.Life>().isEmpty())
    }

    /** A delayed triggered ability has the creating ability's words for it as its text: on the Stack, and wherever its
     * controller orders it among other triggers (a host's prod report: a delayed trigger read with no text). */
    // CR 603.7a
    @Test
    fun aDelayedTriggerHasTheCreatingAbilitysWordsForIt() = scenario {
        alice.battlefield("Ignia, Acolyte of Embers", counters = listOf(arcanum.api.CounterKind.Loyalty to 4))
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.activates("Ignia, Acolyte of Embers", ability = 1)
        repeat(5) { if (state.stack.isNotEmpty()) allPass() }
        val words = "Sacrifice them at the beginning of the next end step."
        assertEquals(listOf(words), state.delayedTriggers.values.map { it.text })
        advanceTo(arcanum.api.TurnStep.End)
        val item = assertNotNull(state.stackItems[state.stack.lastOrNull()], "the delayed trigger on the Stack")
        assertEquals(words, (item.ability as arcanum.api.Ability.Triggered).text)
    }

    /** The sentence a delayed trigger is said in: its step's or its event's, without the creating ability's own trigger
     * condition or cost; the whole effect when no sentence says it. */
    // CR 603.7a
    @Test
    fun aDelayedTriggersWordsAreItsSentence() {
        val step = arcanum.api.Trigger.On(listOf(arcanum.api.EventPattern.StepBegins(arcanum.api.TurnStep.End, arcanum.api.PlayerFilter.Any)))
        val none = arcanum.api.Instructions(steps = emptyList())
        fun triggered(text: String) = arcanum.api.Ability.Triggered(step, none, text = text)
        assertEquals("At the beginning of the next end step, return that card to the battlefield under its owner's control.",
            Texts.delayedTrigger(triggered("When this creature enters, exile another target creature. At the beginning of the next end " +
                "step, return that card to the battlefield under its owner's control."), step))
        assertEquals("Return it to its owner's hand at the beginning of the next end step.",
            Texts.delayedTrigger(arcanum.api.Ability.Spell(none, text = "Exile target creature you control. Return it to its owner's " +
                "hand at the beginning of the next end step."), step))
        assertEquals("Draw a card.", Texts.delayedTrigger(arcanum.api.Ability.Spell(none, text = "Draw a card."), step))
        assertNull(Texts.delayedTrigger(null, step))
    }
}
