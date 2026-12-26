package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 26: graft (CR 702.58), vanishing (CR 702.63) and copies, cost changes and special actions
 * (CR 702.62, 116.2), conspire (CR 702.78), persist and undying (CR 702.79, 702.93), played. Only the special actions' scenarios fail before
 * this batch's fix; the others guard what earlier batches fixed. The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes26ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val m1m1: CounterKind = CounterKind.PowerToughness(-1, -1)
    private val time: CounterKind = CounterKind.Time
    private val cub = Cards.invent("Mossfield Cub C26", "{1}{G}", "Creature — Bear", "", "2/2")
    private val slay = Cards.invent("Grim Verdict C26", "{B}", "Instant", "Destroy target creature.")
    private val pool = Cards.invent("Mirrorpool Ooze C26", "{3}{U}", "Creature — Ooze", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val twin = Cards.invent("Mirror Kin C26", "{1}{U}", "Sorcery", "Create a token that's a copy of target creature you control.")

    private fun Scenario.counters(name: String, kind: CounterKind) = state.objOrThrow(card(name)).counters(kind)
    private fun Scenario.tokens() = state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }

    // ---- 1. Graft moves a counter (CR 702.58a, 122.5)

    private val grafter = Cards.invent("Splicefin Grafter C26", "{2}{G}", "Creature — Frog Mutant",
        "Graft 2 (This creature enters with two +1/+1 counters on it. Whenever another creature enters, you may move a +1/+1 counter from this creature onto it.)", "0/0")
    private val blink = Cards.invent("Sudden Blink C26", "{W}", "Instant", "Exile target creature, then return that card to the battlefield under its owner's control.")

    /** Alice's Grafter sees the Cub enter; Bob answers its trigger with [response]. */
    private fun Scenario.graftAnsweredWith(response: String) {
        alice.battlefield(grafter, counters = listOf(p1p1 to 2))
        alice.hand(cub)
        bob.hand(response)
        alice.castsWithoutCosts(cub)
        resolve()
        assertEquals(1, state.stack.size, "graft triggered")
        bob.castsWithoutCosts(response, target = grafter)
        playOut(may = true)
    }

    // already worked (CR fixes 14)
    @Test
    fun aGrafterThatDiedMovesNoCounter() = scenario {
        graftAnsweredWith(slay)
        assertEquals(0, counters(cub, p1p1))
    }

    // CR 400.7, already worked: the Grafter that came back is a new object
    @Test
    fun aFlickeredGrafterMovesNoCounterOfItsOwn() = scenario {
        graftAnsweredWith(blink)
        assertEquals(0, counters(cub, p1p1))
        assertEquals(2, counters(grafter, p1p1))
    }

    // ---- 2, 3. A copy has graft's and vanishing's counters as it enters (CR 614.12, 707.2), already worked (CR fixes 03)

    private val drake = Cards.invent("Echo Chronodrake C26", "{3}{U}", "Creature — Drake", """
        Flying
        Vanishing 3 (This creature enters with three time counters on it. At the beginning of your upkeep, remove a time counter from it. When the last is removed, sacrifice it.)
    """, "3/3")

    @Test
    fun aCloneOfAGrafterEntersWithItsCounters() = scenario {
        bob.battlefield(grafter, counters = listOf(p1p1 to 2))
        alice.hand(pool)
        alice.castsWithoutCosts(pool)
        playOut(grafter)
        val clone = state.battlefield.map { state.objOrThrow(it) }.single { it.owner == alice.id }
        // its own two, and one that Bob's Grafter moved onto it as it entered
        assertEquals(3, clone.counters(p1p1))
        assertEquals(1, state.battlefield.map { state.objOrThrow(it) }.single { it.owner == bob.id }.counters(p1p1))
    }

    // CR 702.63a: the token counts down and is sacrificed as its last counter goes, in its controller's third upkeep
    @Test
    fun aTokenCopyVanishes() = scenario {
        alice.battlefield(drake, counters = listOf(time to 9))
        alice.library(*Array(6) { "Island" })
        bob.library(*Array(6) { "Island" })
        alice.hand(twin)
        alice.castsWithoutCosts(twin, target = drake)
        playOut()
        assertEquals(3, tokens().single().counters(time))
        listOf(3 to 2, 5 to 1).forEach { (turn, left) ->
            advanceTo(TurnStep.Upkeep, turn = turn)
            playOut()
            assertEquals(left, tokens().single().counters(time), "turn $turn")
        }
        advanceTo(TurnStep.Upkeep, turn = 7)
        playOut()
        assertTrue(tokens().isEmpty(), "sacrificed")
    }

    // ---- 4. Special actions aren't activated abilities (CR 116.2, 602.1, 702.62a, 702.37e, 702.170a)

    private val lattice = Cards.invent("Dampening Lattice C26", "{2}{W}", "Enchantment", "Activated abilities cost {2} more to activate unless they're mana abilities.")
    private val warden = Cards.invent("Toll Warden C26", "{1}{W}", "Creature — Human Cleric", "Abilities your opponents activate cost {1} more to activate unless they're mana abilities.", "2/2")
    private val bloom = Cards.invent("Seedling Bloom C26", null, "Artifact", "Suspend 3—{0}\n{T}: Add {G}.")
    private val skulker = Cards.invent("Veiled Skulker C26", "{3}{G}", "Creature — Beast", "Morph {G}", "4/4")
    private val schemer = Cards.invent("Patient Schemer C26", "{2}{G}", "Creature — Human Rogue", "Plot {G}", "3/2")
    private val slinger = Cards.invent("Ember Slinger C26", "{1}{R}", "Creature — Goblin", "{0}: This creature deals 1 damage to any target.", "1/1")

    private fun Scenario.offered(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().any { it.source == card(name) }

    @Test
    fun suspendingCostsNoMoreThanItsCost() = scenario(players = 3) {
        bob.battlefield(lattice)
        carol.battlefield(warden)
        alice.hand(bloom)
        val suspend = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(bloom) }
        perform(suspend)
        expect { alice.exile has bloom }
        assertEquals(3, counters(bloom, time))
    }

    @Test
    fun turningFaceUpCostsNoMoreThanItsCost() = scenario {
        bob.battlefield(lattice, warden)
        alice.battlefield(skulker, faceDown = true)
        alice.battlefield("Forest")
        val turnUp = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(skulker) }
        perform(turnUp)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        assertFalse(state.objOrThrow(card(skulker)).faceDown)
    }

    @Test
    fun plottingCostsNoMoreThanItsCost() = scenario {
        bob.battlefield(lattice)
        alice.battlefield("Forest")
        alice.hand(schemer)
        assertTrue(offered(alice, schemer))
    }

    // CR 602.2b, it did before too: an activated ability does cost more
    @Test
    fun anActivatedAbilityStillCostsMore() = scenario {
        bob.battlefield(lattice)
        alice.battlefield(slinger, "Mountain")
        assertFalse(offered(alice, slinger))
    }

    // ---- 5. Two instances of conspire (CR 702.78b), already worked (CR fixes 18)

    private val coven = Cards.invent("Coven of Plots C26", "{2}{R}", "Enchantment", "Each noncreature spell you cast has conspire.")
    private val jab = Cards.invent("Cinder Jab C26", "{1}{R}", "Instant", """
        Conspire (As you cast this spell, you may tap two untapped creatures you control that share a color with it. When you do, copy it and you may choose a new target for the copy.)
        Cinder Jab C26 deals 2 damage to any target.
    """)
    private val imp = Cards.invent("Coal Imp C26", "{R}", "Creature — Imp", "", "1/1")
    private val ogre = Cards.invent("Coal Ogre C26", "{2}{R}", "Creature — Ogre", "", "3/3")

    @Test
    fun onlyThePaidConspireCopies() = scenario {
        alice.battlefield(coven, imp, ogre, "Mountain", "Mountain")
        alice.hand(jab)
        alice.casts(jab)
        listOf(true, false).forEach { pays ->
            assertTrue(pending is Decision.May, "each conspire cost is asked for: $pending")
            answer(Answer.YesNo(pays))
        }
        answer(Answer.Targets(listOf(target("bob"))))
        playOut(imp, ogre, may = false)
        expect {
            imp.tapped shouldBe true
            ogre.tapped shouldBe true
        }
        assertEquals(16, bob.life)
    }

    // ---- 7. The player it enters under puts persist's counter (CR 702.79a, 122.6a), already worked (CR fixes 08)

    private val shade = Cards.invent("Barrowmoss Shade C26", "{2}{B}", "Creature — Spirit",
        "Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)", "3/3")
    private val sigil = Cards.invent("Doubling Sigil C26", "{3}{G}", "Enchantment",
        "If you would put one or more counters on a permanent or player, put twice that many of each of those kinds of counters on that permanent or player instead.")
    private val treason = Cards.invent("Lasting Treason C26", "{2}{R}", "Sorcery", "Gain control of target creature.")

    /** Alice takes Bob's Shade, and it dies: Alice controls the persist trigger, Bob gets the Shade back. */
    private fun Scenario.stolenShadeDies() {
        bob.battlefield(shade)
        alice.hand(treason, slay)
        alice.castsWithoutCosts(treason, target = shade)
        playOut()
        assertEquals(alice.id, view()[card(shade)]!!.controller)
        alice.castsWithoutCosts(slay, target = shade)
        playOut()
        assertEquals(bob.id, view()[card(shade)]!!.controller)
    }

    @Test
    fun theOwnersReplacementAppliesToPersistsCounter() = scenario {
        bob.battlefield(sigil)
        stolenShadeDies()
        assertEquals(2, counters(shade, m1m1))
    }

    @Test
    fun theTriggersControllersReplacementDoesNot() = scenario {
        alice.battlefield(sigil)
        stolenShadeDies()
        assertEquals(1, counters(shade, m1m1))
    }

    // ---- 10. Undying returns every card of a merged permanent (CR 702.93a, 731.3c), already worked (CR fixes 04)

    private val horror = Cards.invent("Gravemaw Horror C26", "{3}{B}", "Creature — Zombie Horror",
        "Undying (When this creature dies, if it had no +1/+1 counters on it, return it to the battlefield under its owner's control with a +1/+1 counter on it.)", "3/3")
    private val mutant = Cards.invent("Spinechill Mutant C26", "{3}{B}", "Creature — Nightmare Beast",
        "Mutate {2}{B} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)", "4/3")

    @Test
    fun undyingReturnsBothCardsOfAMutatedCreature() = scenario {
        alice.battlefield(horror, "Swamp", "Swamp", "Swamp")
        alice.hand(mutant, slay)
        alice.casts(mutant, way = alternativeOf(mutant, Keyword.Mutate.Kind), target = horror)
        allPass()
        answer(Answer.Option(Mutate.ON_TOP))
        alice.castsWithoutCosts(slay, target = mutant)
        resolveAll()
        listOf(horror, mutant).forEach {
            assertEquals(Zone.Battlefield, state.objOrThrow(card(it)).zone, it)
            assertEquals(1, counters(it, p1p1), it)
        }
    }
}
