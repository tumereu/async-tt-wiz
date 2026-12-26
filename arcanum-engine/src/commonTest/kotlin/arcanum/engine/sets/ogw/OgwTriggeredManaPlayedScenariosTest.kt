package arcanum.engine.sets.ogw

import arcanum.api.CounterKind
import arcanum.api.isManaAbility
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/*
 * OGW fix 14: whatever a triggered mana ability does as it resolves, right after the mana ability that triggered it (CR 605.1b, 605.4a), and how often it triggers (CR 603.2h, 603.4), counts in a
 * payment as it does when the lands are tapped by hand: the same boards are played both ways.
 */
class OgwTriggeredManaPlayedScenariosTest {
    private val waste = Cards.invent("Bare Hollow", null, "Land", "{T}: Add {C}.")

    /** A board where alice has [lands] of [waste] and [cards], and taps for at most [most] mana. */
    private class Case(val what: String, val lands: Int, val most: Int, vararg val cards: String, val players: Int = 2, val setUp: Scenario.() -> Unit = {})

    private fun bounty(name: String, text: String, type: String = "Enchantment") = Cards.invent("Bounty of $name", "{1}", type, text)
    private val tap = "Whenever you tap a land for mana,"
    private val once = bounty("Mornings", "$tap add an additional {C}. This ability triggers only once each turn.")
    private val ever = bounty("One Dawn", "$tap add an additional {C}. This ability triggers only once.")
    private val doOnce = bounty("Chosen Hours", "$tap you may add an additional {C}. Do this only once each turn.")
    private val may = bounty("Leave", "$tap you may add an additional {C}.")
    private val drain = bounty("Droughts", "$tap add an additional {C} and tap all lands you control.")
    private val burnt = bounty("Embers", "$tap add an additional {C} and sacrifice this enchantment.")
    private val razed = bounty("Landslides", "$tap add an additional {C} and sacrifice a land.")
    private val counted = bounty("Tallies", "$tap remove a charge counter from this enchantment. If you do, add an additional {C}.")
    private val mayCount = bounty("Free Tallies", "$tap you may remove a charge counter from this enchantment. If you do, add an additional {C}.")
    private val wearing = bounty("Rust", "$tap add an additional {C} and remove a charge counter from each artifact you control.")
    private val cell = Cards.invent("Hollow Cell", "{1}", "Artifact", "Remove a charge counter from this artifact: Add {C}.")
    private val ifMore = bounty("Company", "$tap if you control an untapped land, add an additional {C}.")
    private val thenIf = bounty("Good Company", "$tap add {C}. If you control an untapped land, add {C}.")
    private val instead = bounty("Fair Company", "$tap add {C}. If you control another untapped land, add {C}{C} instead.")
    private val forEach = bounty("Open Fields", "$tap add {C} for each untapped land you control.")
    private val lifeFor = bounty("Blood", "$tap you may pay 1 life. If you do, add an additional {C}.")
    private val manaFor = bounty("Exchange", "$tap you may pay {1}. If you do, add {C}{C}{C}.")
    private val minting = bounty("Coins", "$tap add an additional {C} and create a Treasure token.")
    private val anyone = bounty("Neighbours", "Whenever a player taps a land for mana, that player adds an additional {C}. This ability triggers only once each turn.")
    private val again = Cards.invent("Echo of Bounties", "{1}", "Enchantment", "If a triggered ability of another enchantment you control triggers, that ability triggers an additional time.")
    private val vow = Cards.invent("Vow of the Bounties", "{2}", "Enchantment", "You don't lose the game for having 0 or less life.")
    private val plain = bounty("Plenty", "$tap add an additional {C}.")

    private fun Scenario.charge(name: String, count: Int) {
        val id = card(name)
        state._timestampCounter++
        val stamp = state.timestampCounter
        state._objects[id] = state.objOrThrow(id).copy(counters = listOf(arcanum.engine.state.CounterEntry(CounterKind.Named("charge"), count, stamp)))
    }

    private val cases = listOf(
        // CR 603.2h
        Case("only once each turn", 3, 4, once),
        Case("only once each turn, two of them", 2, 4, once, once),
        Case("only once each turn, beside one that always does", 3, 7, once, plain),
        Case("only once each turn, another player's", 2, 3, players = 3, setUp = { carol.battlefield(anyone) }),
        Case("only once", 3, 4, ever),
        Case("do this only once each turn", 3, 4, doOnce),
        Case("you may", 2, 4, may),
        // CR 605.4a: the rest of what it does
        Case("tap all lands", 3, 2, drain),
        Case("sacrifice itself", 3, 4, burnt),
        Case("sacrifice a land", 3, 6, razed),
        Case("remove a counter, if you do", 3, 5, counted) { charge(counted, 2) },
        Case("you may remove a counter", 3, 4, mayCount) { charge(mayCount, 1) },
        Case("remove counters others pay with", 1, 4, wearing, cell) { charge(cell, 2) },
        Case("create a Treasure", 1, 3, minting),
        // CR 603.4
        Case("if, as it triggers", 2, 3, ifMore),
        Case("mana under an if", 2, 5, thenIf),
        Case("mana under an if, instead", 2, 5, instead),
        Case("mana for each untapped land", 3, 6, forEach),
        Case("life for mana", 2, 3, lifeFor, vow) { alice.life = 1 },
        Case("mana for mana", 2, 6, manaFor),
        // CR 603.2d
        Case("triggers an additional time", 2, 6, plain, again),
    )

    private fun Scenario.board(case: Case) {
        repeat(case.lands) { alice.battlefield(waste) }
        alice.battlefield(*case.cards)
        case.setUp(this)
    }

    /** The most {C} alice makes by activating mana abilities one after the other, whatever she chooses. */
    private fun byHand(start: GameState, me: arcanum.engine.state.PlayerId): Int {
        var most = 0
        fun go(state: GameState) {
            val d = state.pending?.decision
            if (d == null) most = maxOf(most, state.player(me).manaPool.size)
            val next: List<Input> = when (d) {
                null -> state.battlefield.filter { !state.objOrThrow(it).tapped }.flatMap { id ->
                    Engine.view(state)[id]?.characteristics?.abilities.orEmpty().filter { (it.ability as? arcanum.api.Ability.Activated)?.isManaAbility() == true }
                        .map { Input.Activate(me, id, it.origin) } }
                is Decision.May -> listOf(true, false).filter { !it || d.payable }.map { Input.Answer(d.id, Answer.YesNo(it)) }
                is Decision.ChooseObjects -> d.options.map { Input.Answer(d.id, Answer.Objects(listOf(it))) }
                is Decision.ManaPayment -> listOf(Input.Answer(d.id, Answer.ManaPayment(d.suggestion)))
                is Decision.ChooseColor -> listOf(Input.Answer(d.id, Answer.ColorChoice(d.among.first())))
                else -> error("Not answered here: $d")
            }
            next.forEach { input ->
                val done = try { Engine.perform(state, input) } catch (e: IllegalArgumentException) { return@forEach }
                go(state.deepCopy().also { s -> done.changes.forEach(s::apply) })
            }
        }
        go(start)
        return most
    }

    /** Says yes, and gives up the land just tapped, until the payment is made: the one suggested, its picks the other way round when [reversed]. */
    private fun Scenario.agree(reversed: Boolean = false) {
        while (true) when (val d = pending) {
            is Decision.May -> answer(Answer.YesNo(d.payable))
            is Decision.ChooseObjects -> answer(Answer.Objects(listOf(if (reversed) d.options.last() else d.options.first())))
            is Decision.ManaPayment -> answer(Answer.ManaPayment(if (reversed) d.suggestion.reversed() else d.suggestion))
            else -> return
        }
    }

    private fun cost(n: Int) = "{$n}"
    private val odes = (0..12).associateWith { n -> if (n == 0) "" else Cards.invent("Ode to $n Bounties", cost(n), "Instant", "You gain 1 life.") }

    /** What goes wrong when [body] is played for each case: all of it at once. */
    private fun each(body: (Case) -> Unit) {
        val wrong = cases.mapNotNull { case -> runCatching { body(case) }.exceptionOrNull()?.let { "${case.what}: ${it.message ?: it}" } }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n", "${wrong.size} of ${cases.size}:\n"))
    }

    @Test
    fun byHandTheLandsMakeAsMuch() = each { case ->
        scenario(players = case.players) {
            board(case)
            alice.hand(odes.getValue(1))
            assertEquals(case.most, byHand(state, alice.id))
        }
    }

    @Test
    fun aSpellIsCastableWithAsMuch() = each { case ->
        for (n in 1..case.most + 1) scenario(players = case.players) {
            board(case)
            alice.hand(odes.getValue(n))
            assertEquals(if (n <= case.most) listOf<String?>(odes.getValue(n)) else emptyList(), castable(), "castable for $n")
        }
    }

    @Test
    fun theSuggestedPaymentPays() = each { case ->
        for (n in 1..case.most) scenario(players = case.players) {
            board(case)
            alice.hand(odes.getValue(n))
            val life = alice.life
            alice.casts(odes.getValue(n))
            agree()
            assertEquals(null, pending, "for $n")
            assertEquals(1, state.stack.size, "cast for $n")
            val paid = alice.life
            resolveAll()
            assertEquals(paid + 1, alice.life, "resolved for $n, from $life")
        }
    }

    // CR 601.2g: the payer says what to activate, in whichever order; one that pays is found
    @Test
    fun itPaysWhicheverOrderItIsPickedIn() = each { case ->
        scenario(players = case.players) {
            board(case)
            alice.hand(odes.getValue(case.most))
            perform(Input.Cast(alice.id, card(odes.getValue(case.most))))
            agree(reversed = true)
            assertEquals(null, pending)
            assertEquals(1, state.stack.size)
        }
    }

    private val bells = (1..8).associateWith { n -> Cards.invent("Bell of $n Bounties", "{1}", "Artifact", "{$n}: You gain 1 life.") }

    // CR 602.2b
    @Test
    fun anAbilityIsPaidTheSame() = each { case ->
        for (n in listOf(case.most, case.most + 1)) scenario(players = case.players) {
            val bell = bells.getValue(n)
            board(case)
            alice.battlefield(bell)
            assertEquals(n <= case.most, bell in activatable(), "for $n")
            if (n <= case.most) {
                alice.activates(bell)
                agree()
                val paid = alice.life
                resolveAll()
                assertEquals(paid + 1, alice.life, "for $n")
            }
        }
    }

    private val alms = (1..8).associateWith { n -> Cards.invent("Alms of $n Bounties", "{0}", "Sorcery", "You may pay {$n}. If you do, you gain 5 life.") }

    // CR 118.12, 605.3a
    @Test
    fun whatIsPaidAsSomethingResolvesIsPaidTheSame() = each { case ->
        for (n in listOf(case.most, case.most + 1)) scenario(players = case.players) {
            board(case)
            alice.hand(alms.getValue(n))
            alice.casts(alms.getValue(n))
            val life = alice.life
            resolve()
            assertEquals(n <= case.most, (pending as? Decision.May)?.payable == true, "for $n")
            agree()
            assertEquals(null, pending, "for $n")
            assertEquals(n <= case.most, alice.life > life, "paid for $n")
        }
    }

    // CR 605.4a: a colour it asks is chosen as it resolves, the one time it does
    @Test
    fun aColorIsChosenOnce() {
        val dawn = bounty("Colored Dawns", "$tap add one mana of any color. This ability triggers only once each turn.")
        for ((spell, may) in listOf(Cards.invent("Ode to One Dawn", "{C}{C}{R}", "Instant", "You gain 1 life.") to true, Cards.invent("Ode to Two Dawns", "{C}{R}{R}", "Instant", "You gain 1 life.") to false)) scenario {
            alice.battlefield(waste, waste, dawn)
            alice.hand(spell)
            assertEquals(if (may) listOf<String?>(spell) else emptyList(), castable())
            if (may) { alice.casts(spell); assertEquals(null, pending); assertEquals(1, state.stack.size) }
        }
    }

    // CR 601.2h: what the rest of the cost taps or takes away has to be there still
    @Test
    fun theRestOfTheCostIsLeft() {
        val spell = Cards.invent("Ode to a Kept Hollow", "{2}", "Instant", "As an additional cost to cast this spell, tap an untapped land you control.\nYou gain 1 life.")
        for (trigger in listOf(drain, may)) scenario {
            alice.battlefield(waste, waste, trigger)
            alice.hand(spell)
            assertEquals(if (trigger == drain) emptyList() else listOf<String?>(spell), castable(), trigger)
        }
    }

    // CR 601.2g: as many different lands as a long game brings: all of it is found, and where not every way can be tried the spell is offered, not denied
    @Test
    fun aLargeBoard() {
        val lands = (1..10).map { Cards.invent("Bare Hollow $it", null, "Land", "{T}: Add {C}.") }
        val spells = listOf(3, 29, 30).associateWith { Cards.invent("Ode to $it Lands", "{$it}", "Instant", "You gain 1 life.") }
        for ((n, spell) in spells) scenario {
            alice.battlefield(*lands.toTypedArray(), thenIf)
            alice.hand(spell)
            assertEquals(listOf<String?>(spell), castable(), "for $n")
            if (n < 30) { alice.casts(spell); assertEquals(null, pending); assertEquals(1, state.stack.size); assertEquals(if (n == 3) 1 else 10, state.battlefield.count { state.objOrThrow(it).tapped }) }
        }
        // twelve alike, each there since another turn and tapped in another: which of them is tapped makes no difference, so all there is is tried
        for ((n, may) in listOf(35 to true, 36 to false)) scenario {
            val spell = Cards.invent("Ode to $n Hollows", "{$n}", "Instant", "You gain 1 life.")
            turn(20)
            repeat(12) { alice.battlefield(waste) }
            alice.battlefield(thenIf)
            alice.hand(spell)
            state.battlefield.filter { nameOf(state.objOrThrow(it)) == waste }.forEachIndexed { i, id -> state._objects[id] = state.objOrThrow(id).let { o -> o.copy(controlSince = o.controlSince?.copy(turn = i + 1),
                uses = o.uses.copy(activations = listOf(arcanum.engine.state.TurnCount("p0.0", i + 1, 1)))) } }
            assertEquals(if (may) listOf<String?>(spell) else emptyList(), castable())
        }
        // what only triggers less often than its text adds is denied all the same
        scenario {
            alice.battlefield(*lands.toTypedArray(), once)
            alice.hand(odes.getValue(11), spells.getValue(29))
            assertEquals(listOf<String?>(odes.getValue(11)), castable())
        }
    }

    // CR 601.2h: the rest is filled in around the payer's own picks
    @Test
    fun ownPicksAreKept() = scenario {
        alice.battlefield(waste, waste, waste, once)
        alice.hand(odes.getValue(3))
        perform(Input.Cast(alice.id, card(odes.getValue(3))))
        val d = decision<Decision.ManaPayment>()
        fun sources(uses: List<ManaUse>) = uses.filterIsInstance<ManaUse.Ability>().map { it.source }.toSet()
        val last = d.options.filterIsInstance<ManaUse.Ability>().single { it.source == card(waste, 2) }
        val filled = CastScreen.fillPayment(state, listOf(last), emptyList())
        assertEquals(2, sources(filled).size)
        assertTrue(last.source in sources(filled))
        val without = CastScreen.fillPayment(state, emptyList(), listOf(last))
        assertEquals(setOf(card(waste, 0), card(waste, 1)), sources(without))
        val two = d.options.filterIsInstance<ManaUse.Ability>().filter { it.source != last.source }
        assertEquals(emptyList(), CastScreen.fillPayment(state, emptyList(), two), "one land makes 2")
        answer(Answer.ManaPayment(filled))
        assertEquals(1, state.stack.size)
    }
}
