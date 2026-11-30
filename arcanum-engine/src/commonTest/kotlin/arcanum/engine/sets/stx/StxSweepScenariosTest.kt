package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * STX sweep: siblings of the bugs STX's chunks found, probed before a card finds them. Invented cards with real oracle templates.
 * A target filter's zones missed with an "or" filter under more conditions (stx chunk 02): here a controller condition. X left open when
 * the cost paid has none (stx chunk 03): madness, cascade and a "without paying" permission. Filters reading the spell being cast missed
 * its targets (stx chunk 05r): other objects' reductions, the spell's own increase and the X of its mana value. "They" in "each opponent
 * may ... If they don't" (stx chunk 01): other choices, other consequences, "If they do", an activated ability. "B instead if Y" kept its
 * first condition (stx chunk 06). "It" after creating or moving an object (stx chunk 07, 03). "Choose ..., then ... all other" (stx chunk
 * 10): other verbs, "that player". "That creature" after it left (stx fixes). A permanent entering caused another permanent's trigger
 * (stx chunk 08).
 */
class StxSweepScenariosTest {
    private val bear = Cards.invent("Pupil Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wolf = Cards.invent("Pupil Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val tonic = Cards.invent("Lecture Bell", "{G}", "Instant", "You gain 2 life.")

    // ---- stx chunk 02: an "or" filter under more conditions looks in both zones

    private val rebuff = Cards.invent("Scholarly Rebuff", "{1}{U}", "Instant",
        "Return target spell or nonland permanent an opponent controls to its owner's hand.")

    // CR 115.1, 115.4: "spell or nonland permanent an opponent controls": an opponent's creature on the battlefield is a legal target
    @Test
    fun aSpellOrPermanentAnOpponentControlsTargetsThePermanent() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(rebuff)
        bob.battlefield(bear)
        alice.casts(rebuff, target = bear)
        resolveAll()
        expect { bob.hand has bear }
    }

    // CR 115.1, 115.4: and an opponent's spell on the Stack
    @Test
    fun aSpellOrPermanentAnOpponentControlsTargetsTheSpell() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield("Forest")
        bob.hand(tonic)
        alice.battlefield("Island", "Island")
        alice.hand(rebuff)
        bob.casts(tonic)
        passPriority()
        alice.casts(rebuff, target = tonic)
        resolveAll()
        expect {
            bob.hand has tonic
            bob.life shouldBe 20
        }
    }

    // ---- stx chunk 03: X is 0 when the cost paid has no X

    private val outburst = Cards.invent("Furnace Outburst", "{X}{R}", "Sorcery", """
        Furnace Outburst deals X damage to any target.
        Madness {1}{R} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
    """.trimIndent())
    private val volley = Cards.invent("Arc Volley Study", "{X}{R}", "Sorcery", "Arc Volley Study deals X damage to target player.")
    private val desk = Cards.invent("Rummaging Desk", "{1}", "Artifact", "{T}, Discard a card: Draw a card.")
    private val prodigy = Cards.invent("Cascading Prodigy", "{3}{R}", "Creature — Human Wizard",
        "Cascade (When you cast this spell, exile cards from the top of your library until you exile a nonland card that costs less. You may cast it without paying its mana cost. Put the exiled cards on the bottom in a random order.)",
        "3/3")
    private val workshop = Cards.invent("Workshop Grant", "{4}{U}{U}", "Enchantment", "You may cast spells from your hand without paying their mana costs.")

    // CR 702.35a, 107.3b: cast for its madness cost (an alternative cost without X), X can only be 0: nothing asks for it, no damage
    @Test
    fun madnessCastsAnXSpellWithXZero() = scenario {
        alice.battlefield(desk, "Mountain", "Mountain")
        alice.hand(outburst)
        alice.library("Forest")
        alice.activates(desk, choosing = listOf(outburst))
        playOut("bob")
        assertFalse(pending is Decision.Announce, "X isn't asked: $pending")
        expect {
            alice.hand has "Forest"
            alice.graveyard has outburst
            bob.life shouldBe 20
        }
    }

    // CR 702.85a, 107.3b: cast by cascade without paying its mana cost, X can only be 0
    @Test
    fun cascadeCastsAnXSpellWithXZero() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(prodigy)
        alice.library(volley, "Forest")
        alice.casts(prodigy)
        playOut("bob")
        assertFalse(pending is Decision.Announce, "X isn't asked: $pending")
        expect {
            alice.graveyard has volley
            bob.life shouldBe 20
        }
    }

    // CR 118.9, 107.3b: cast from hand without paying its mana cost by a permission, X can only be 0
    @Test
    fun aWithoutPayingPermissionCastsAnXSpellWithXZero() = scenario {
        alice.battlefield(workshop)
        alice.hand(volley)
        alice.casts(volley, target = "bob", way = permitted(volley))
        assertFalse(pending is Decision.Announce, "X isn't asked: $pending")
        playOut("bob")
        expect { bob.life shouldBe 20 }
    }

    // ---- stx chunk 05r: what reads the spell being cast sees it as its costs are determined

    private val aegis = Cards.invent("Mentor's Aegis", "{2}", "Artifact", "Spells you cast that target a creature you control cost {1} less to cast.")
    private val word = Cards.invent("Sheltering Lesson", "{1}{W}", "Instant", "Target creature gets +2/+2 until end of turn.")
    private val tax = Cards.invent("Heavy Lecture Tax", "{2}{W}", "Enchantment", "Spells your opponents cast with mana value 4 or greater cost {2} more to cast.")
    private val strike = Cards.invent("Tardy Strike", "{2}{W}", "Instant",
        "This spell costs {1} less to cast if it targets an attacking or tapped creature.\nDestroy target creature.")

    // CR 601.2c, 601.2f: another object's reduction for spells that target a creature you control reads the targets just chosen: {W} only
    @Test
    fun anotherObjectsReductionReadsTheTargetsOfTheSpellBeingCast() = scenario {
        alice.battlefield(aegis, bear, "Plains")
        alice.hand(word)
        alice.casts(word, target = bear)
        assertFalse(pending is Decision.ManaPayment, "{W} with one Plains: $pending")
        resolveAll()
        expect { alice.graveyard has word }
    }

    // CR 601.2f: targeting an opponent's creature, no reduction: one Plains can't pay {1}{W}
    @Test
    fun anotherObjectsReductionDoesntApplyToOtherTargets() = scenario {
        alice.battlefield(aegis, "Plains")
        alice.hand(word)
        bob.battlefield(bear)
        alice.casts(word, target = bear)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{1}{W} with one Plains")
    }

    // CR 202.3e, 601.2f: X is chosen before the total cost, so a spell with X 3 has mana value 4 as it's cast and costs {2} more: four
    // Mountains can't pay {5}{R}
    @Test
    fun aCostIncreaseByManaValueCountsTheXOfTheSpellBeingCast() = scenario {
        bob.battlefield(tax)
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(volley)
        alice.casts(volley, target = "bob", x = 3)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{5}{R} with four Mountains")
    }

    // CR 601.2f: with X 2 (mana value 3) it costs no more: {2}{R}
    @Test
    fun aCostIncreaseByManaValueLeavesASmallerXAlone() = scenario {
        bob.battlefield(tax)
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(volley)
        alice.casts(volley, target = "bob", x = 2)
        resolveAll()
        expect { bob.life shouldBe 18 }
    }

    // CR 601.2f: the spell's own reduction reads its target: {1}{W} for a tapped creature
    @Test
    fun aSpellsOwnReductionReadsItsTarget() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(strike)
        bob.battlefield(bear, tapped = true)
        alice.casts(strike, target = bear)
        resolveAll()
        expect { bob.graveyard has bear }
    }

    // ---- stx chunk 01: "they" in "each opponent may ... If they don't" is each of them

    private val bell = Cards.invent("Toll of Silence", "{2}", "Artifact", "{T}: Each opponent may discard a card. If they don't, they lose 2 life.")
    private val estimate = Cards.invent("Tinker's Estimate", "{2}{B}", "Creature — Human Advisor",
        "When this creature enters, each opponent may pay {2}. If they don't, they lose 3 life.", "2/2")
    private val dilemma = Cards.invent("Scholar's Dilemma", "{1}{U}", "Sorcery", "Each opponent may discard a card. If they don't, you draw a card.")

    /** Bob says yes to every "may" (and pays or discards the first offered), Carol no. */
    private fun Scenario.bobYesCarolNo() {
        var guard = 30
        while (guard-- > 0) {
            val d = pending
            when {
                d == null -> if (state.stack.isEmpty()) return else allPass()
                d is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
                d is Decision.May -> answer(Answer.YesNo(d.player == bob.id))
                d is Decision.ChooseObjects -> answer(Answer.Objects(if (d.player == bob.id) d.options.take(maxOf(d.min, 1)) else d.options.take(d.min)))
                d is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                else -> return
            }
        }
    }

    // CR 608.2c, 101.4: bob discards, carol doesn't: only carol loses 2 life (activated ability)
    @Test
    fun eachOpponentMayDiscardIfTheyDontTheyLoseLife() = scenario(players = 3) {
        alice.battlefield(bell)
        bob.hand("Forest")
        carol.hand("Island")
        alice.activates(bell)
        bobYesCarolNo()
        expect {
            bob.graveyard has "Forest"
            carol.hand has "Island"
            bob.life shouldBe 20
            carol.life shouldBe 18
        }
    }

    // CR 608.2c, 118.12: bob pays {2}, carol doesn't: only carol loses 3 life (enters trigger)
    @Test
    fun eachOpponentMayPayIfTheyDontTheyLoseLife() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(estimate)
        bob.battlefield("Forest", "Forest")
        carol.battlefield("Island", "Island")
        alice.casts(estimate)
        bobYesCarolNo()
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 17
        }
    }

    // CR 608.2c: one card for each opponent who doesn't discard: carol doesn't, so alice draws one
    @Test
    fun eachOpponentMayDiscardIfTheyDontYouDraw() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(dilemma)
        alice.library("Plains", "Plains")
        bob.hand("Forest")
        carol.hand("Island")
        alice.casts(dilemma)
        bobYesCarolNo()
        expect {
            bob.graveyard has "Forest"
            alice.hand.size shouldBe 1
        }
    }

    // ---- stx chunk 06: "B instead if Y" replaces A only under A's condition

    private val grant = Cards.invent("Ledger of Valor", "{1}{W}", "Sorcery",
        "If you control an artifact, you gain 2 life. You gain 5 life instead if you control three or more artifacts.")
    private val estimateDraw = Cards.invent("Quad Monitor", "{1}{U}", "Sorcery",
        "If you control an artifact, draw a card. Draw two cards instead if you control three or more artifacts.")

    // CR 608.2c: no artifact: nothing (the instead sentence needs the first condition too)
    @Test
    fun insteadIfWithoutTheFirstConditionDoesNothing() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(grant)
        alice.casts(grant)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }

    // CR 608.2c: one artifact: 2 life; three: 5 instead
    @Test
    fun insteadIfReplacesOnlyWhenItsConditionHolds() = scenario {
        alice.battlefield("Plains", "Plains", desk, desk, desk)
        alice.hand(grant)
        alice.casts(grant)
        resolveAll()
        expect { alice.life shouldBe 25 }
    }

    // CR 608.2c: draw: no artifact, no card
    @Test
    fun drawInsteadIfWithoutTheFirstConditionDrawsNothing() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(estimateDraw)
        alice.library("Forest", "Forest", "Forest")
        alice.casts(estimateDraw)
        resolveAll()
        expect { alice.hand.size shouldBe 0 }
    }

    // ---- stx chunk 07, 03: "it" after creating or moving an object is that object

    private val herald = Cards.invent("Ink Herald", "{2}{W}", "Creature — Human Cleric",
        "When this creature enters, create a 1/1 white Spirit creature token with flying. It gains haste until end of turn.", "2/2")
    private val loom = Cards.invent("Quill Loom", "{3}", "Artifact",
        "{2}, {T}: Create a 1/1 white Spirit creature token with flying. Put a +1/+1 counter on it.")
    private val raise = Cards.invent("Raise the Studious", "{3}{B}", "Sorcery",
        "Return target creature card from your graveyard to the battlefield. Put a +1/+1 counter on it.")
    private val renewal = Cards.invent("Chalk Renewal", "{1}{W}", "Instant",
        "Exile target creature you control, then return it to the battlefield under its owner's control. Put a +1/+1 counter on it.")
    private val reclaim = Cards.invent("Gravecourt Reclaim", "{1}{B}", "Sorcery", "Exile target creature card from a graveyard. You may cast that card this turn.")

    private fun Scenario.spirit() = state.battlefield.single { state.obj(it)?.isToken == true }

    // CR 111.1, 608.2c: "It" is the token: the token has haste, the creature that made it doesn't
    @Test
    fun itAfterCreatingATokenIsTheToken() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(herald)
        alice.casts(herald)
        resolveAll()
        val keywords = { id: arcanum.engine.state.ObjectId -> view()[id]?.characteristics?.abilities.orEmpty().map { it.ability }.filterIsInstance<Keyword>() }
        assertTrue(keywords(spirit()).any { it is Keyword.Haste }, "the token has haste")
        assertFalse(keywords(card(herald)).any { it is Keyword.Haste }, "the creature doesn't")
    }

    // CR 111.1, 608.2c: the counter goes on the token, not on the artifact (activated ability)
    @Test
    fun putACounterOnItAfterCreatingATokenIsTheToken() = scenario {
        alice.battlefield(loom, "Island", "Island")
        alice.activates(loom)
        resolveAll()
        assertEquals(1, state.objOrThrow(spirit()).counters.filter { it.kind == CounterKind.PowerToughness(1, 1) }.sumOf { it.count })
        assertEquals(0, state.objOrThrow(card(loom)).counters.sumOf { it.count })
    }

    // CR 400.7, 608.2c: "it" is the returned creature
    @Test
    fun putACounterOnItAfterReturningFromTheGraveyard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(raise)
        alice.graveyard(bear)
        alice.casts(raise, target = bear)
        resolveAll()
        assertEquals(1, state.objOrThrow(card(bear)).counters.filter { it.kind == CounterKind.PowerToughness(1, 1) }.sumOf { it.count })
    }

    // CR 400.7, 608.2c: "it" is the creature returned from exile, a new object
    @Test
    fun putACounterOnItAfterAFlicker() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(renewal)
        alice.casts(renewal, target = bear)
        resolveAll()
        expect { alice.battlefield has bear }
        assertEquals(1, state.objOrThrow(card(bear)).counters.filter { it.kind == CounterKind.PowerToughness(1, 1) }.sumOf { it.count })
    }

    // CR 400.7, 608.2c: "that card" is the exiled card: alice may cast bob's creature card from exile this turn
    @Test
    fun castThatCardAfterExilingATarget() = scenario {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest")
        alice.hand(reclaim)
        bob.graveyard(bear)
        alice.casts(reclaim, target = bear)
        resolveAll()
        alice.casts(bear, way = permitted(bear))
        resolveAll()
        expect { alice.battlefield has bear }
    }

    // ---- stx chunk 10: "choose ..., then ... all other" leaves the chosen one

    private val monitor = Cards.invent("Hall Monitor's Choice", "{3}{U}", "Sorcery", "Choose a creature, then return all other creatures to their owners' hands.")
    private val standing = Cards.invent("Last Lesson Standing", "{2}{W}{W}", "Sorcery", "Each player chooses a creature they control. Destroy the rest.")

    // CR 608.2d: the chosen Bear stays, the Wolf returns
    @Test
    fun chooseThenReturnAllOtherKeepsTheChosen() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(monitor)
        bob.battlefield(bear, wolf)
        alice.casts(monitor)
        playOut(bear)
        expect {
            bob.battlefield has bear
            bob.hand has wolf
        }
    }

    // CR 608.2d, 101.4: each player keeps the creature they chose
    @Test
    fun eachPlayerChoosesDestroyTheRest() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(standing)
        bob.battlefield(bear, wolf)
        carol.battlefield(bear, wolf)
        alice.casts(standing)
        var guard = 10
        while (guard-- > 0) {
            val d = pending
            if (d is Decision.ChooseObjects) {
                answer(Answer.Objects(listOf(d.options.first { state.obj(it)?.let { o -> o.definition.faces[0].name } == bear })))
            } else if (d == null && state.stack.isNotEmpty()) allPass() else break
        }
        expect {
            bob.battlefield has bear
            bob.graveyard has wolf
            carol.battlefield has bear
            carol.graveyard has wolf
        }
    }

    // ---- stx fixes: "that creature" after it left the battlefield is the creature as it last existed

    private val ledger = Cards.invent("Library Pest", "{W}", "Instant", "Exile target creature you control. You gain life equal to that creature's power.")

    // CR 608.2h: the Bear had a +1/+1 counter as it was exiled: 3 life
    @Test
    fun thatCreaturesPowerAfterExileIsAsItLastExisted() = scenario {
        alice.battlefield("Plains")
        alice.battlefield(bear, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.hand(ledger)
        alice.casts(ledger, target = bear)
        resolveAll()
        expect {
            alice.exile has bear
            alice.life shouldBe 23
        }
    }

    // ---- stx chunk 08: a permanent entering causes another permanent's triggered ability to trigger

    private val proctor = Cards.invent("Hall Proctor Vigil", "{W}", "Creature — Human Cleric",
        "Whenever a permanent entering causes a triggered ability to trigger, counter that ability unless its controller pays {2}.",
        "1/1")
    private val lookout = Cards.invent("Choir Lookout", "{1}{W}", "Creature — Bird", "Whenever another creature you control enters, you gain 1 life.", "1/1")

    // CR 603.2, 118.12: the Bear entering causes carol's Lookout to trigger; carol doesn't pay, so it's countered
    @Test
    fun anotherPermanentsTriggerCausedByEnteringIsCountered() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(proctor)
        carol.battlefield(lookout, "Forest", "Forest")
        carol.hand(bear)
        carol.casts(bear)
        playOut(may = false)
        expect {
            carol.battlefield has bear
            carol.life shouldBe 20
        }
    }

    private val dismissal = Cards.invent("Last Bell Dismissal", "{2}{U}", "Sorcery", "Choose a creature, then tap all other creatures.")

    // CR 608.2d, 701.26a: "tap all other creatures" leaves the chosen one untapped
    @Test
    fun chooseThenTapAllOtherKeepsTheChosenUntapped() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(dismissal)
        bob.battlefield(bear, wolf)
        alice.casts(dismissal)
        playOut(bear)
        assertFalse(state.objOrThrow(card(bear)).tapped, "the chosen Bear stays untapped")
        assertTrue(state.objOrThrow(card(wolf)).tapped, "the Wolf is tapped")
    }

    private val wager = Cards.invent("Study Hall Wager", "{1}{B}", "Sorcery", "Each opponent may discard a card. If they do, you lose 2 life.")

    // CR 608.2c: "If they do" is each opponent's own choice: bob discards, carol doesn't: alice loses 2 life once
    @Test
    fun eachOpponentMayDiscardIfTheyDoYouLoseLifeForEach() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(wager)
        bob.hand("Forest")
        carol.hand("Island")
        alice.casts(wager)
        bobYesCarolNo()
        expect {
            bob.graveyard has "Forest"
            alice.life shouldBe 18
        }
    }

    private val fractalist = Cards.invent("Fractal Tutor", "{2}{G}{U}", "Creature — Human Druid",
        "When this creature enters, create a 0/0 green and blue Fractal creature token. Put X +1/+1 counters on it, where X is the number of artifacts you control.",
        "2/2")

    // CR 111.1, 107.3a, 608.2c: X counters (two artifacts) go on the Fractal, none on the creature that made it
    @Test
    fun putXCountersOnItAfterCreatingATokenIsTheToken() = scenario {
        alice.battlefield(desk, desk, "Forest", "Forest", "Island", "Island")
        alice.hand(fractalist)
        alice.casts(fractalist)
        resolveAll()
        assertEquals(2, state.objOrThrow(spirit()).counters.filter { it.kind == CounterKind.PowerToughness(1, 1) }.sumOf { it.count })
        assertEquals(0, state.objOrThrow(card(fractalist)).counters.sumOf { it.count })
    }

    private val reprimand = Cards.invent("Pointed Reprimand", "{R}", "Instant",
        "This spell costs {3} more to cast if it targets a creature you don't control.\nTarget creature gets +2/+0 until end of turn.")

    // CR 601.2c, 601.2f: the increase lapses with a target of her own, so the spell is offered and cast with one Mountain
    @Test
    fun anOwnIncreaseTheTargetMayLiftLetsTheSpellBeOffered() = scenario {
        alice.battlefield(bear, "Mountain")
        alice.hand(reprimand)
        assertTrue(arcanum.engine.Engine.options(state, alice.id).filterIsInstance<arcanum.engine.input.Input.Cast>().any { it.card == card(reprimand) },
            "offered: a target of her own costs {R}")
        alice.casts(reprimand, target = bear)
        resolveAll()
        expect { alice.graveyard has reprimand }
    }

    // CR 601.2f: targeting bob's creature it costs {3}{R}: one Mountain can't pay
    @Test
    fun anOwnIncreaseAppliesWithItsTarget() = scenario {
        alice.battlefield("Mountain")
        alice.hand(reprimand)
        bob.battlefield(bear)
        alice.casts(reprimand, target = bear)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{3}{R} with one Mountain")
    }

    private val purgeTheirs = Cards.invent("Expulsion Notice", "{3}{W}{W}", "Sorcery",
        "Choose a creature an opponent controls, then exile all other creatures that player controls.")

    // CR 608.2d, 101.4: the chosen Bear stays, bob's Wolf is exiled; carol's creatures aren't "that player's"
    @Test
    fun chooseThenExileAllOtherThatPlayerControls() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(purgeTheirs)
        bob.battlefield(bear, wolf)
        carol.battlefield(wolf)
        alice.casts(purgeTheirs)
        playOut(bear)
        expect {
            bob.battlefield has bear
            bob.exile has wolf
            carol.battlefield has wolf
        }
    }
}
