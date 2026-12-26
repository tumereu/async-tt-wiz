package arcanum.engine.sets.reaudit4

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Comprehensive Rules review fixes, lane 4 batch 19 (push 2026-12-22): gift (CR 702.174), offspring (CR 702.175), impending (CR 702.176) and exhaust
 * (CR 702.177), played; each scenario fails before its fix unless its comment says otherwise. The cards are invented.
 */
class Reaudit4CrFixes19ScenariosTest {
    private val library = arrayOf("Island", "Forest", "Plains", "Swamp", "Mountain", "Island", "Forest", "Plains")
    private val smite = Cards.invent("Plain Smiting C19", "{1}{W}", "Instant", "Destroy target permanent.")

    // ---- 1. A gift promised to a player who has left (CR 800.4b; fixed by CR fixes 16, Actions.createTokensTogether)

    private val snare = Cards.invent("Kelp Snare C19", "{1}{U}", "Instant",
        "Gift a tapped Fish (You may promise an opponent a gift as you cast this spell. If you do, they create a tapped 1/1 blue Fish creature token before its other effects.)\nTap target creature.")
    private val herald = Cards.invent("Tidewatch Herald C19", "{1}{W}", "Creature — Bird", "Whenever another creature enters, you gain 1 life.", "1/1")

    // CR 702.174f, 800.4b
    @Test
    fun aPlayerWhoLeftGetsNoGift() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        carol.battlefield(herald)
        alice.hand(snare)
        alice.casts(snare, target = herald, kicked = 1)
        answer(Answer.Player(bob.id))
        answer(Answer.ManaPayment((pending as Decision.ManaPayment).suggestion))
        assertEquals(null, pending)
        perform(Input.Concede(bob.id))
        resolveAll()
        expect { herald.tapped shouldBe true }
        assertEquals(20, state.player(carol.id).life)
    }

    // ---- 2. An ability a static ability gives a permanent spell stays on the permanent (CR 400.7b, 611.3d)

    private val choir = Cards.invent("Valley Choir C19", "{1}{W}", "Enchantment", "Creature spells you cast have offspring {2}.")
    private val vole = Cards.invent("Meadow Vole C19", "{1}{G}", "Creature — Mouse", "", "2/2")
    private val stout = Cards.invent("Tinshield Vole C19", "{3}{G}", "Creature — Mouse", "Offspring {1}", "3/3")
    private val hush = Cards.invent("Deep Hush C19", "{4}{W}", "Enchantment", "Creatures lose all abilities.")

    private fun Scenario.onBattlefield(name: String): Int = state.battlefield.count { view()[it]?.characteristics?.name == name }

    // CR 400.7b, 702.175a
    @Test
    fun aGrantedOffspringMakesItsToken() = scenario(players = 3) {
        alice.battlefield(choir, *Array(4) { "Forest" })
        alice.hand(vole)
        alice.casts(vole, kicked = 1)
        resolveAll()
        assertEquals(2, onBattlefield(vole))
        assertEquals(1, tokens(vole).size)
    }

    // CR 603.4, 702.175a: not paid, nothing triggers (already worked)
    @Test
    fun aGrantedOffspringNotPaidMakesNothing() = scenario {
        alice.battlefield(choir, *Array(4) { "Forest" })
        alice.hand(vole)
        alice.casts(vole, kicked = 0)
        resolveAll()
        assertEquals(1, onBattlefield(vole))
    }

    // CR 702.175b: its own and the granted one, both paid, make a token each
    @Test
    fun printedAndGrantedOffspringBothPaidMakeTwoTokens() = scenario(players = 3) {
        alice.battlefield(choir, *Array(7) { "Forest" })
        alice.hand(stout)
        alice.casts(stout, kicked = 1)
        resolveAll()
        assertEquals(2, tokens(stout).size)
    }

    // CR 702.175b: only the granted one paid: one token
    @Test
    fun onlyTheGrantedOffspringPaidMakesOneToken() = scenario(players = 3) {
        alice.battlefield(choir, *Array(7) { "Forest" })
        alice.hand(stout)
        alice.casts(stout)
        answer(Answer.YesNo(false))
        answer(Answer.YesNo(true))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        assertEquals(1, tokens(stout).size)
    }

    // CR 611.3d: the permanent keeps it once the enchantment has left, and the enchantment only gives it to spells
    @Test
    fun theGrantedAbilityOutlivesItsGranter() = scenario {
        alice.battlefield(choir, vole, *Array(4) { "Forest" })
        alice.hand(stout)
        bob.hand(smite)
        alice.casts(stout, kicked = 0)
        resolveAll()
        bob.castsWithoutCosts(smite, target = choir)
        resolveAll()
        fun offspring(name: String) = view()[card(name)]?.characteristics?.abilities.orEmpty().count { it.ability is Keyword.Offspring }
        assertEquals(2, offspring(stout), "its own and the one it was given")
        assertEquals(0, offspring(vole))
    }

    // CR 613.7, 400.7b: it is the same effect, older than the one that takes the abilities away
    @Test
    fun aLaterEffectStillTakesTheGrantedAbilityAway() = scenario {
        alice.battlefield(choir, *Array(4) { "Forest" })
        alice.battlefield(hush)
        alice.hand(vole)
        alice.casts(vole, kicked = 1)
        resolveAll()
        assertEquals(1, onBattlefield(vole))
    }

    private val forge = Cards.invent("Ashen Forge C19", "{2}{R}", "Enchantment", "Elemental spells you cast have evoke {1}.")
    private val cinder = Cards.invent("Cinder Giant C19", "{4}{R}", "Creature — Elemental", "", "5/5")

    // CR 611.3d, 702.74a: evoke let it be cast, so its trigger lasts though the Forge left before the spell resolved
    @Test
    fun aGrantedEvokeOutlivesItsGranterBeforeTheSpellResolves() = scenario {
        alice.battlefield(forge, "Mountain")
        alice.hand(cinder)
        bob.hand(smite)
        alice.casts(cinder, way = alternativeOf(cinder, Keyword.Evoke.Kind))
        bob.castsWithoutCosts(smite, target = forge)
        resolveAll()
        expect { alice.graveyard has cinder }
    }

    // ---- 3. An exhaust mana ability as though it hadn't been activated (CR 702.177b)

    private val refueler = Cards.invent("Grove Refueler C19", "{3}{G}", "Creature — Elf", """
        During your turn, as long as you haven't activated an exhaust ability this turn, you may activate exhaust abilities as though they haven't been activated.
        Exhaust — {1}{G}: Put a +1/+1 counter on this creature. (Activate each exhaust ability only once.)
    """.trimIndent(), "3/3")
    private val noggle = Cards.invent("Pathfinder Noggle C19", "{2}{G}", "Creature — Noggle", "Haste\nExhaust — {G}, {T}: Add three mana of any one color. (Activate each exhaust ability only once.)", "2/2")
    private val ogre = Cards.invent("Plain Ogre C19", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val p1p1 = arcanum.api.CounterKind.PowerToughness(1, 1)

    // CR 702.177b, 605.3a: used up on an earlier turn, it pays for a spell again
    @Test
    fun anExhaustManaAbilityPaysAgain() = scenario {
        alice.library(*library)
        bob.library(*library)
        alice.battlefield(refueler, noggle, "Forest")
        alice.hand(ogre)
        alice.activates(noggle, color = Color.Red)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.casts(ogre)
        resolveAll()
        expect { ogre.zone shouldBe Zone.Battlefield }
        assertEquals(true, state.objOrThrow(card(noggle)).tapped)
    }

    // CR 702.177a: without such an effect it doesn't (already worked)
    @Test
    fun anExhaustManaAbilityIsUsedOnce() = scenario {
        alice.library(*library)
        bob.library(*library)
        alice.battlefield(noggle, "Forest")
        alice.hand(ogre)
        alice.activates(noggle, color = Color.Red)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(false, Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(ogre) })
    }

    // CR 702.177b (its Elvish Refueler and Loot example): not to pay for another exhaust ability, which has begun to be activated
    @Test
    fun anExhaustManaAbilityDoesntPayAgainForAnotherExhaustAbility() = scenario {
        alice.library(*library)
        bob.library(*library)
        alice.battlefield(refueler, noggle, "Forest")
        alice.activates(refueler, color = Color.Green)
        resolveAll()
        expect { refueler.counters(p1p1) shouldBe 1 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(false, Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(refueler) })
    }

    private val bounty = Cards.invent("Bounty of Early Hours C19", "{1}", "Enchantment", "Whenever you tap a land for mana, add an additional {C}. This ability triggers only once each turn.")
    private val stoker = Cards.invent("Lane Stoker C19", "{1}{R}", "Creature — Goblin", "Haste\nExhaust — {T}: Add {R}{R}. (Activate each exhaust ability only once.)", "2/1")
    private val titan = Cards.invent("Lane Titan C19", "{4}{G}", "Creature — Giant", "Exhaust — {3}{G}: Put a +1/+1 counter on this creature. (Activate each exhaust ability only once.)", "4/4")
    private val five = Cards.invent("Five Lanes C19", "{5}", "Creature — Ogre", "", "3/3")
    private val six = Cards.invent("Six Lanes C19", "{6}", "Creature — Ogre", "", "3/3")

    // CR 702.177b, 601.2g: it goes before another exhaust ability of the payment, in whatever order they were picked; with a triggered mana ability whose payment is
    // found by playing it too (CR 603.2h, 605.4a)
    @Test
    fun anExhaustManaAbilityPaysAgainBeforeAnotherOne() = listOf(false to five, true to six).forEach { (withBounty, spell) ->
        scenario {
            alice.library(*library)
            bob.library(*library)
            alice.battlefield(refueler, noggle, stoker, "Forest")
            if (withBounty) alice.battlefield(bounty)
            alice.hand(spell)
            alice.activates(noggle, color = Color.Red)
            advanceTo(TurnStep.PrecombatMain, turn = 3)
            alice.casts(spell)
            (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion.reversed())) }
            resolveAll()
            expect { spell.zone shouldBe Zone.Battlefield }
        }
    }

    // CR 702.177b: nor for another exhaust ability where the payment is found by playing it
    @Test
    fun anExhaustManaAbilityDoesntPayForAnotherExhaustAbilityWithATriggeredManaAbility() = scenario {
        alice.library(*library)
        bob.library(*library)
        alice.battlefield(refueler, noggle, titan, bounty, "Forest")
        alice.activates(noggle, color = Color.Red)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(false, Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(titan) })
    }

    // ---- 4. A gift before the chosen modes (CR 702.174j)

    private val bargain = Cards.invent("Hollow Bargain C19", "{1}{B}", "Sorcery", """
        Gift a card (You may promise an opponent a gift as you cast this spell. If you do, they draw a card before its other effects.)
        Choose one —
        • Each player discards their hand.
        • Each player loses 2 life.
    """.trimIndent())

    // CR 702.174j
    @Test
    fun theGiftHappensBeforeTheChosenMode() = scenario {
        bob.library(*library)
        alice.battlefield("Swamp", "Swamp")
        alice.hand(bargain)
        bob.hand(vole)
        alice.casts(bargain, modes = listOf(0), kicked = 1)
        resolveAll()
        assertEquals(0, state.player(bob.id).hand.size, "the card drawn is discarded too")
        assertEquals(2, state.player(bob.id).graveyard.size)
    }

    // CR 702.174j: the other mode, and the gift not promised (already worked)
    @Test
    fun theOtherModeWithoutAGift() = scenario {
        bob.library(*library)
        alice.battlefield("Swamp", "Swamp")
        alice.hand(bargain)
        alice.casts(bargain, modes = listOf(1), kicked = 0)
        resolveAll()
        assertEquals(0, state.player(bob.id).hand.size)
        assertEquals(18, state.player(bob.id).life)
    }

    // ---- 5. The gift of a token that has ceased to exist (CR 702.174c)

    private val host = Cards.invent("Burrow Host C19", "{1}{W}", "Creature — Mouse", "Whenever you give a gift, draw a card.", "2/3")
    private val slinger = Cards.invent("Junkyard Slinger C19", "{1}{G}{G}", "Creature — Raccoon",
        "Gift a card (You may promise an opponent a gift as you cast this spell. If you do, when it enters, they draw a card.)\nReach", "3/4")
    private val twin = Cards.invent("Twin Spark C19", "{G}{U}", "Instant", "Copy target creature spell you control.")

    // CR 702.174c, 608.2h, 707.10
    @Test
    fun aGiftOfATokenThatIsGoneIsGiven() = scenario {
        alice.library(*library)
        bob.library(*library)
        alice.battlefield(host, "Forest", "Forest", "Forest")
        alice.hand(slinger, twin)
        bob.hand(smite)
        alice.casts(slinger, kicked = 1)
        alice.castsWithoutCosts(twin, target = slinger)
        resolve() // Twin Spark
        resolve() // the copy: the token's gift trigger is on the Stack
        assertEquals(1, tokens(slinger).size)
        bob.castsWithoutCosts(smite, target = slinger)
        resolve()
        assertEquals(0, tokens(slinger).size)
        resolveAll()
        assertEquals(2, state.player(bob.id).hand.size, "a card for each gift")
        assertEquals(2, state.player(alice.id).hand.size, "and one for each gift given")
    }

    // ---- 6. A copy of a spell cast for its impending cost (CR 702.176a, 707.10; the token's cast facts: Board.castFacts, as in CR fixes 14)

    private val overlord = Cards.invent("Briar Overlord C19", "{4}{G}{G}", "Enchantment Creature — Avatar Horror",
        "Impending 4—{1}{G}{G} (If you cast this spell for its impending cost, it enters with four time counters and isn't a creature until the last is removed. At the beginning of your end step, remove a time counter from it.)", "6/5")

    @Test
    fun aCopyOfAnImpendingSpellEntersWithTimeCounters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(overlord, twin)
        alice.casts(overlord, way = alternativeOf(overlord, Keyword.Impending.Kind))
        alice.castsWithoutCosts(twin, target = overlord)
        resolve()
        resolve()
        val token = tokens(overlord).single()
        assertEquals(4, state.objOrThrow(token).counters(arcanum.api.CounterKind.Time))
        assertEquals(false, view()[token]!!.characteristics!!.types.contains(arcanum.api.CardType.Creature))
    }
}
