package arcanum.engine.sets.frf

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * FRF sweep: the siblings of the set's fixes: what "that creature" is after a token was made, what a cost used asked turns later, exiles that
 * replace a spell's way to the graveyard beside another replacement, the words of a question asked with nothing on the Stack, and who
 * decides during combat.
 */
class FrfSweepScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island") }

    // ---- 1. The object a sentence just put onto the battlefield

    private val captain = Cards.invent("Frfswp Captain", "{0}", "Creature — Human",
        "When this creature enters, create a 1/1 white Soldier creature token. That creature gains haste until end of turn.", "2/2")
    private val muster = Cards.invent("Frfswp Muster", "{0}", "Sorcery", "Create a 1/1 white Soldier creature token. That creature gains haste until end of turn.")

    // CR 608.2c: "that creature" after a token was created is the token, not the creature whose trigger made it
    @Test
    fun thatCreatureIsTheTokenJustMade() = scenario {
        alice.hand(captain)
        alice.casts(captain)
        playOut()
        expect {
            "Soldier Token" hasKeyword Keyword.Haste
            captain lacksKeyword Keyword.Haste
        }
    }

    // CR 608.2c: and in a spell
    @Test
    fun thatCreatureIsTheTokenASpellMade() = scenario {
        alice.hand(muster)
        alice.casts(muster)
        playOut()
        expect { "Soldier Token" hasKeyword Keyword.Haste }
    }

    // ---- 2. What a cost used, asked turns later

    private val chorus = Cards.invent("Frfswp Chorus", "{2}", "Creature — Elf",
        "Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)\n" +
            "Whenever this creature attacks, put a +1/+1 counter on each creature that convoked it.", "2/2")

    // CR 702.51c, 400.7: the creatures that convoked it are known turns later, when the host no longer keeps those turns; one that left is no longer one of them
    @Test
    fun whatConvokedItIsKnownTurnsLater() = scenario {
        libraries()
        alice.battlefield(Plain.elf, Plain.bear, Plain.ogre)
        alice.hand(chorus)
        alice.casts(chorus, paying = listOf(Plain.elf, Plain.bear))
        playOut()
        move(Plain.bear, Zone.Hand)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        state.forgetOlderTurns()
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(chorus)
        playOut()
        expect {
            Plain.elf.counters(p1p1) shouldBe 1
            Plain.ogre.counters(p1p1) shouldBe 0
        }
    }

    // ---- 3. A spell's exile beside another replacement of its way to the graveyard (CR 616.1e)

    private val plume = Cards.invent("Frfswp Plume", "{0}", "Creature — Angel", "Whenever you cast an instant or sorcery spell that targets a creature you control, " +
        "exile that card instead of putting it into your graveyard as it resolves. If you do, return it to your hand at the beginning of the next end step.", "3/4")
    private fun boost(name: String, keyword: String) = Cards.invent(name, "{0}", "Instant", "Target creature gets +1/+1 until end of turn.\n$keyword")
    private val recalled = boost("Frfswp Recalled Boost", "Flashback {0}")
    private val jumped = boost("Frfswp Leaping Boost", "Jump-start")
    private val returned = boost("Frfswp Bought Boost", "Buyback {0}")
    private val repeated = boost("Frfswp Twice Boost", "Rebound")
    private val denial = Cards.invent("Frfswp Denial", "{0}", "Instant", "Counter target spell.")

    /** Alice, with the Plume, casts [spell] on it from her graveyard and lets it resolve. */
    private fun Scenario.castsFromGraveyard(spell: String, vararg discards: String) {
        libraries()
        alice.battlefield(plume)
        alice.graveyard(spell)
        alice.hand(*discards)
        alice.casts(spell, target = plume, choosing = discards.toList())
        playOut()
    }

    // CR 616.1e, 702.34a: flashback's exile and the Plume's both replace its going to the graveyard: its controller chooses, and with the Plume's it
    // comes back to their hand
    @Test
    fun flashbackOrTheOtherExile() {
        for (plumes in listOf(true, false)) scenario {
            castsFromGraveyard(recalled)
            choosesExile(plumes)
            expect { alice.exile has recalled }
            advanceTo(TurnStep.End)
            playOut()
            expect { recalled.zone shouldBe if (plumes) Zone.Hand else Zone.Exile }
        }
    }

    // CR 616.1e, 702.133a: jump-start's too
    @Test
    fun jumpStartOrTheOtherExile() {
        for (plumes in listOf(true, false)) scenario {
            castsFromGraveyard(jumped, "Swamp")
            choosesExile(plumes)
            advanceTo(TurnStep.End)
            playOut()
            expect { jumped.zone shouldBe if (plumes) Zone.Hand else Zone.Exile }
        }
    }

    /** Answers the open choice between the two exiles: the Plume's or the keyword's. */
    private fun Scenario.choosesExile(plumes: Boolean) {
        val choice = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, choice.player)
        assertEquals(2, choice.options.size)
        assertEquals(2, choice.options.map { it.text }.toSet().size, "${choice.options}")
        answer(Answer.Replacement(choice.options.single { ("return it to your hand" in it.text.orEmpty()) == plumes }.index))
        playOut()
    }

    // CR 702.34a: countered, only flashback's applies, as the Plume's is for a spell that resolves; and with nothing else flashback's isn't asked about
    @Test
    fun flashbackAloneAsksNothing() = scenario {
        libraries()
        alice.battlefield(plume, Plain.bear)
        alice.graveyard(recalled)
        bob.hand(denial)
        alice.casts(recalled, target = plume)
        playOutTop()
        alice.passes()
        bob.casts(denial, target = recalled)
        playOut()
        assertNull(pending)
        expect { alice.exile has recalled }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.exile has recalled }
    }

    /** Resolves what lies over the spell cast first (the Plume's trigger). */
    private fun Scenario.playOutTop() {
        while (state.stack.size > 1) allPass()
    }

    // CR 616.1e, 702.27a, 702.88a: buyback's "into your hand" and rebound's exile are chosen beside it as well
    @Test
    fun buybackOrReboundBesideAnotherExile() {
        for (own in listOf(true, false)) {
            scenario {
                libraries()
                alice.battlefield(plume)
                alice.hand(returned)
                alice.casts(returned, target = plume, kicked = 1)
                playOut()
                choosesExile(!own)
                expect { returned.zone shouldBe if (own) Zone.Hand else Zone.Exile }
            }
            scenario {
                libraries()
                alice.battlefield(plume)
                alice.hand(repeated)
                alice.casts(repeated, target = plume)
                playOut()
                choosesExile(!own)
                advanceTo(TurnStep.End)
                playOut()
                expect { repeated.zone shouldBe if (own) Zone.Exile else Zone.Hand }
            }
        }
    }

    private val seer = Cards.invent("Frfswp Compleated Seer", "{G/P}", "Legendary Planeswalker — Seer",
        "Compleated ({G/P} can be paid with {G} or 2 life. If life was paid, this planeswalker enters with two fewer loyalty counters.)\n[+1]: You gain 1 life.", loyalty = "5")
    private val growth = Cards.invent("Frfswp Season", "{0}", "Enchantment",
        "If an effect would put one or more counters on a permanent you control, it puts twice that many of those counters on that permanent instead.")

    // CR 702.150a, 616.1g, 122.6: compleated replaces how the planeswalker enters, the doubling the putting of those counters, which is part of that:
    // compleated first, five less two, doubled, and nothing to choose
    @Test
    fun compleatedComesBeforeDoublingItsCounters() = scenario {
        alice.battlefield(growth)
        alice.hand(seer)
        perform(Input.Cast(alice.id, card(seer)))
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(listOf(ManaUse.Life(0))))
        playOut()
        expect {
            alice.life shouldBe 18
            seer.counters(CounterKind.Loyalty) shouldBe 6
        }
    }

    // ---- 4. The words of a question asked with nothing on the Stack

    /** The words of the open question. */
    private fun Scenario.asked(): String = when (val d = pending) {
        is Decision.May -> d.text
        is Decision.ChooseObjects -> d.text
        else -> error("No question to read: $d")
    }

    private val sifter = Cards.invent("Frfswp Sifter", "{0}", "Enchantment",
        "If you would draw a card, instead look at the top three cards of your library, then put one into your hand and the rest into your graveyard.")
    private val reaper = Cards.invent("Frfswp Reaper", "{0}", "Enchantment", "If a creature an opponent controls would die, instead exile it and you may draw a card.")
    private val hide = Cards.invent("Frfswp Hide", "{0}", "Creature — Beast", "If damage would be dealt to this creature, prevent that damage. You may put a +1/+1 counter on this creature.", "2/2")
    private val shell = Cards.invent("Frfswp Shell", "{0}", "Creature — Turtle", "If damage would be dealt to this creature, prevent that damage and you may draw a card.", "2/2")
    private val friend = Cards.invent("Frfswp Friend", "{0}", "Creature — Human", "As this creature enters, choose another creature you control.", "2/2")
    private val gatecrasher = Cards.invent("Frfswp Gatecrasher", "{0}", "Creature — Human", "As this creature enters, you may pay 3 life. If you don't, it enters tapped.", "2/2")
    private val riser = Cards.invent("Frfswp Riser", "{3}", "Creature — Beast", "Morph {0}\nAs this creature is turned face up, you may put a +1/+1 counter on it.", "2/2")
    private val study = Cards.invent("Frfswp Study", "{0}", "Sorcery", "Draw a card.")
    private val fell = Cards.invent("Frfswp Fell", "{0}", "Instant", "Destroy target creature.")
    private val zap = Cards.invent("Frfswp Zap", "{0}", "Instant", "Frfswp Zap deals 1 damage to any target.")

    // CR 608.2d, 614.6: what is done instead of a draw asks in the replacement effect's words
    @Test
    fun aChoiceOfAReplacedDraw() = scenario {
        libraries()
        alice.battlefield(sifter)
        alice.hand(study)
        alice.casts(study)
        playOut()
        assertTrue("put one into your hand" in asked(), asked())
    }

    // CR 608.2d, 614.6: "instead exile it and you may draw a card", asked as the destroyed creature is exiled
    @Test
    fun aMayOfAReplacedDeath() = scenario {
        libraries()
        alice.battlefield(reaper)
        alice.hand(fell)
        bob.battlefield(Plain.bear)
        alice.casts(fell, target = Plain.bear)
        while (pending == null && state.stack.isNotEmpty()) allPass()
        assertTrue("you may draw a card" in asked(), asked())
        assertTrue("You may:" !in asked(), asked())
    }

    // CR 608.2d, 615.5: what a prevention effect lets its controller do besides, asked in its words
    @Test
    fun aMayOfAPrevention() {
        for ((creature, words) in listOf(hide to "You may put a +1/+1 counter on this creature.", shell to "you may draw a card")) scenario {
            libraries()
            alice.battlefield(creature)
            alice.hand(zap)
            alice.casts(zap, target = creature)
            while (pending == null && state.stack.isNotEmpty()) allPass()
            assertTrue(words in asked(), asked())
            assertTrue("You may:" !in asked(), asked())
        }
    }

    // CR 614.1c, 614.12: "as this creature enters": a choice of a creature, and a cost that may be paid
    @Test
    fun choicesAsAPermanentEnters() {
        scenario {
            alice.battlefield(Plain.bear, Plain.elf)
            alice.hand(friend)
            alice.casts(friend)
            while (pending == null && state.stack.isNotEmpty()) allPass()
            assertTrue("choose another creature you control" in asked(), asked())
        }
        scenario {
            alice.hand(gatecrasher)
            alice.casts(gatecrasher)
            while (pending == null && state.stack.isNotEmpty()) allPass()
            assertTrue("you may pay 3 life. If you don't, it enters tapped." in asked(), asked())
        }
    }

    // CR 708.11, 702.37e: "as this creature is turned face up"
    @Test
    fun aMayAsACreatureIsTurnedFaceUp() = scenario {
        alice.battlefield(riser, faceDown = true)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(riser) })
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(emptyList()))
        assertTrue("you may put a +1/+1 counter on it" in asked(), asked())
        assertTrue("You may:" !in asked(), asked())
    }

    private val exerter = Cards.invent("Frfswp Exerter", "{0}", "Creature — Human", "You may exert this creature as it attacks. When you do, you may draw a card.", "2/2")
    private val offerer = Cards.invent("Frfswp Offerer", "{0}", "Creature — Human", "Whenever this creature attacks, you may sacrifice another creature. When you do, you may draw a card.", "2/2")
    private val later = Cards.invent("Frfswp Later", "{0}", "Instant", "At the beginning of the next end step, you may draw a card.")

    // CR 603.12, 607.2h: a "when you do" trigger, reflexive or linked to a cost to attack, is asked about in its own sentence, and so is ordered on the Stack
    @Test
    fun aMayOfAReflexiveTrigger() {
        scenario {
            libraries()
            alice.battlefield(offerer, Plain.bear)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(offerer)
            allPass()
            answer(Answer.YesNo(true))
            if (pending is Decision.ChooseObjects) alice.chooses(Plain.bear)
            allPass()
            assertEquals("When you do, you may draw a card.", asked())
        }
        scenario {
            libraries()
            alice.battlefield(exerter)
            advanceTo(TurnStep.DeclareAttackers)
            perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(exerter), TargetRef.Player(bob.id), paying = listOf(AbilityOrigin.Printed(0, 0))))))
            allPass()
            assertEquals("When you do, you may draw a card.", asked())
        }
    }

    // CR 603.7a: a delayed trigger's question after its spell has gone
    @Test
    fun aMayOfADelayedTrigger() = scenario {
        libraries()
        alice.hand(later)
        alice.casts(later)
        playOut()
        while (state.turn.step != TurnStep.End) { if (state.priority.holder == null) declareNone() else passPriority() }
        allPass()
        assertTrue("you may draw a card" in asked(), asked())
        assertTrue("You may:" !in asked(), asked())
    }

    // ---- 5. Who decides during combat

    private val blockmaster = Cards.invent("Frfswp Blockmaster", "{0}", "Creature — Orc",
        "{0}: Creatures your opponents control block this turn if able, and you choose how those creatures block.", "3/3")
    private val chains = Cards.invent("Frfswp Chains", "{0}", "Enchantment", "Creatures can't block unless their controller pays {1} for each blocking creature they control.")
    private val toll = Cards.invent("Frfswp Toll", "{0}", "Enchantment", "Creatures can't attack you unless their controller pays {1} for each creature they control that's attacking you.")
    private val gambit = Cards.invent("Frfswp Gambit", "{0}", "Sorcery", "You control target opponent during their next turn.")

    // CR 802.4, 802.4a, 509.1a: two opponents attacked at once: each one's blocks are chosen for them, one player after the other, against what attacks them
    @Test
    fun bothDefendersBlocksAreChosen() = scenario(players = 3) {
        libraries()
        alice.battlefield(blockmaster, Plain.turtle, Plain.wall)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.elf)
        alice.activates(blockmaster)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(blockmaster), TargetRef.Player(bob.id)), Attack(card(Plain.turtle), TargetRef.Player(carol.id)))))
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(alice.id, Host.decider(state, bob.id))
        assertFails { bob.blocks(Plain.bear to Plain.turtle) }
        bob.blocks(Plain.bear to blockmaster)
        assertEquals(alice.id, Host.decider(state, carol.id))
        assertFails { carol.blocks() }
        carol.blocks(Plain.elf to Plain.turtle)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 20; carol.life shouldBe 20; bob.graveyard has Plain.bear }
    }

    // CR 509.1d, f, 800.4a: the block's cost is its controller's to pay or not. When the player who chose the blocks leaves while it is being paid, the
    // game goes on and, declined, the blocks are the defending player's own again
    @Test
    fun theChooserLeavesWhileABlockIsPaidFor() = scenario(players = 3) {
        libraries()
        alice.battlefield(Plain.turtle)
        alice.library("Island")
        carol.battlefield(blockmaster)
        bob.battlefield(Plain.bear, chains, "Forest")
        alice.passes()
        bob.passes()
        carol.activates(blockmaster)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(Plain.turtle), TargetRef.Player(bob.id)))))
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(carol.id, Host.decider(state, bob.id))
        perform(Input.DeclareBlockers(bob.id, listOf(Block(card(Plain.bear), card(Plain.turtle)))))
        val cost = checkNotNull(pending)
        assertEquals(bob.id to bob.id, cost.player to Host.decider(state, cost.player))
        perform(Input.Concede(carol.id))
        assertEquals(bob.id, Host.decider(state, bob.id))
        val still = pending
        if (still is Decision.May) answer(Answer.YesNo(false)) else if (still is Decision.ManaPayment) answer(Answer.ManaPayment(still.suggestion))
        if (pending == null && state.priority.holder == null) { assertEquals(bob.id, Host.decider(state, bob.id)); bob.blocks() }
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(TurnStep.PostcombatMain, state.turn.step)
    }

    // CR 724.5, 724.5a, 508.1h, 510.1c: in a controlled player's turn, the cost to attack is asked of that player, paid from their own lands, and decided by
    // the player controlling them; so is how their creature's damage is divided
    @Test
    fun aControlledPlayersAttackCostAndDamage() = scenario {
        libraries()
        alice.battlefield(toll, Plain.bear, Plain.elf)
        alice.hand(gambit)
        bob.battlefield(Plain.giant, "Mountain")
        alice.casts(gambit, target = "bob")
        playOut()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertEquals(alice.id, Host.decider(state, bob.id))
        bob.attacks(Plain.giant)
        val payment = decision<Decision.ManaPayment>()
        assertEquals(bob.id to alice.id, payment.player to Host.decider(state, payment.player))
        assertTrue(payment.options.filterIsInstance<ManaUse.Ability>().all { it.source == card("Mountain") })
        answer(Answer.ManaPayment(payment.suggestion))
        playOut()
        advanceTo(TurnStep.DeclareBlockers, turn = 2)
        assertEquals(alice.id, Host.decider(state, alice.id))
        alice.blocks(Plain.bear to Plain.giant, Plain.elf to Plain.giant)
        while (pending == null) if (state.priority.holder == null) declareNone() else passPriority()
        val divide = decision<Decision.Divide>()
        assertEquals(bob.id to alice.id, divide.player to Host.decider(state, divide.player))
        divideAsSuggested()
    }

    // CR 724.5: a player controlled during a turn in which they may choose another's blocks: whoever controls them chooses those too
    @Test
    fun aControlledChoosersBlocks() = scenario(players = 3) {
        libraries()
        alice.hand(gambit)
        bob.battlefield(blockmaster)
        carol.battlefield(Plain.bear)
        alice.casts(gambit, target = "bob")
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.activates(blockmaster)
        playOut()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(blockmaster), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.DeclareBlockers, turn = 2)
        assertEquals(alice.id, Host.decider(state, carol.id))
        assertFails { carol.blocks() }
        carol.blocks(Plain.bear to blockmaster)
    }
}
