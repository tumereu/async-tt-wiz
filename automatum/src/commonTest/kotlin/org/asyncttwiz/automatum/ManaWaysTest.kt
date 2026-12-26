package org.asyncttwiz.automatum

import arcanum.api.Color
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * STK-024, STK-159 (owner playtest 2026-11-09): a tap on a source with several ways to pay takes the sensible one: the way after which the
 * rest of the cost can still be paid (the engine's own fill of the payment with that way kept), and where the spell cares about
 * the colours spent on it, the way that serves that first.
 */
class ManaWaysTest {
    private val table = EngineTable()
    private val alice get() = table.alice

    private val ford = Cards.invent("Wayfinder Ford", null, "Land", "{T}: Add {W} or {U}.")
    private val grove = Cards.invent("Wayfinder Grove", null, "Land", "{T}: Add {G} or {R}.")

    /** Alice begins casting [spell] from her hand: its open payment. */
    private fun payment(spell: String): Pair<CastFlow, Decision.ManaPayment> {
        val (card) = table.put(alice, Zone.Hand, spell)
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, Input.Cast(arcanum.engine.state.PlayerId(alice), table.obj(card)), CastFlow.Seeds(table::seed))
        return flow to assertIs<Decision.ManaPayment>(flow.pending)
    }

    private fun waysOf(payment: Decision.ManaPayment, source: String) =
        payment.options.filterIsInstance<ManaUse.Ability>().filter { it.source == table.obj(source) }

    private fun CastFlow.care(payment: Decision.ManaPayment) = ManaWays.care(state, payment.source)

    // CR 601.2h: {W}{U} with the Ford and a Plains: the Ford's first listed way, {W}, leaves {U} unpaid; the tap takes {U}
    @Test fun aTapTakesTheWayThatKeepsTheRestPayable() {
        val (fordId) = table.put(alice, Zone.Battlefield, ford)
        table.put(alice, Zone.Battlefield, "Plains")
        val (flow, payment) = payment(Cards.invent("Wayfinder Bargain", "{W}{U}", "Sorcery", "Draw a card."))
        val ways = waysOf(payment, fordId)
        assertEquals(listOf(Color.White, Color.Blue), ways.map { it.color })
        val chosen = ManaWays.sensible(ways, flow.care(payment), emptySet()) { flow.fill(emptyList(), emptyList(), listOf(it)).isNotEmpty() }
        assertEquals(Color.Blue, (chosen as ManaUse.Ability).color)
    }

    // CR 702.44a (sunburst): with a Plains already paying {W}, the Ford pays a colour not spent yet ({U}), though {W} pays too
    @Test fun sunburstTakesAColourNotSpentYet() {
        val (fordId) = table.put(alice, Zone.Battlefield, ford)
        val (plains) = table.put(alice, Zone.Battlefield, "Plains")
        val (flow, payment) = payment(Cards.invent("Wayfinder Prism", "{2}", "Artifact Creature — Construct", "Sunburst", pt = "0/0"))
        assertEquals(ManaWays.ColorCare.Distinct, flow.care(payment))
        val kept = payment.options.filterIsInstance<ManaUse.Ability>().filter { it.source == table.obj(plains) }
        val spent = kept.flatMap(ManaWays::colorsOf).toSet()
        val chosen = ManaWays.sensible(waysOf(payment, fordId), flow.care(payment), spent) {
            flow.fill(kept, emptyList(), listOf(it)).isNotEmpty()
        }
        assertEquals(Color.Blue, (chosen as ManaUse.Ability).color)
    }

    // CR 603.4: "if {R}{R} was spent": the Grove pays {R} though {G} is listed first; without that, its first way
    @Test fun aSpellReadingRedSpentTakesRed() {
        val (groveId) = table.put(alice, Zone.Battlefield, grove)
        table.put(alice, Zone.Battlefield, "Mountain")
        val (flow, payment) = payment(Cards.invent("Wayfinder Ember", "{1}{R}", "Creature — Elemental",
            "When this creature enters, if {R}{R} was spent to cast it, this creature deals 3 damage to any target.", pt = "2/2"))
        assertEquals(ManaWays.ColorCare.Of(setOf(Color.Red)), flow.care(payment))
        val ways = waysOf(payment, groveId)
        assertEquals(Color.Green, ways.first().color)
        val pays: (ManaUse) -> Boolean = { flow.fill(emptyList(), emptyList(), listOf(it)).isNotEmpty() }
        assertEquals(Color.Red, (ManaWays.sensible(ways, flow.care(payment), emptySet(), pays) as ManaUse.Ability).color)
        assertEquals(Color.Green, (ManaWays.sensible(ways, ManaWays.ColorCare.None, emptySet(), pays) as ManaUse.Ability).color)
    }

    // When no way leaves the rest payable, the first preferred one: the payment then says what is missing
    @Test fun withNoWayPayingTheFirstIsTaken() {
        val (fordId) = table.put(alice, Zone.Battlefield, ford)
        val (flow, payment) = payment(Cards.invent("Wayfinder Toll", "{W}{U}{B}", "Sorcery", "Draw a card."))
        val chosen = ManaWays.sensible(waysOf(payment, fordId), flow.care(payment), emptySet()) {
            flow.fill(emptyList(), emptyList(), listOf(it)).isNotEmpty()
        }
        assertEquals(Color.White, (chosen as ManaUse.Ability).color)
    }

    // STK-154 (owner, 2026-11-22): a cast's payment keeps the only Island open for a blue card in hand, and the log says so beside
    // the plain order's payment; the plain order's own choice says nothing
    @Test fun whatAutotapKeepsOpenIsLogged() {
        val (island) = table.put(alice, Zone.Battlefield, "Island")
        val (mountain) = table.put(alice, Zone.Battlefield, "Mountain")
        val (blue) = table.put(alice, Zone.Hand, Cards.invent("Wayfinder Blue Note", "{U}", "Sorcery", "Draw a card."))
        val (_, payment) = payment(Cards.invent("Wayfinder Penny", "{1}", "Sorcery", "Draw a card."))
        assertEquals(listOf(table.obj(mountain)), payment.suggestion.filterIsInstance<ManaUse.Ability>().map { it.source })
        val names = mapOf<arcanum.engine.state.ObjectId, String>(table.obj(island) to "Island", table.obj(mountain) to "Mountain", table.obj(blue) to "Blue Note")
        assertEquals("Autotap keeps 1 of 1 spells and abilities payable, the plain order (Island {U}) 0; kept open: Blue Note",
            ManaWays.keptOpen(payment.keptOpen) { names.getValue(it) })
        assertEquals(null, ManaWays.keptOpen(null) { it.toString() })
    }

    @Test fun waysAreNamedByTheirMana() {
        val (fordId) = table.put(alice, Zone.Battlefield, ford)
        val (_, payment) = payment(Cards.invent("Wayfinder Errand", "{1}", "Sorcery", "Draw a card."))
        assertEquals(listOf("{W}", "{U}"), waysOf(payment, fordId).map(ManaWays::label))
        assertEquals("Convoke", ManaWays.label(ManaUse.Special(arcanum.api.ManaPaymentWay.TapCreatures, emptyList())))
    }

    // STK-160, STK-263, CR 106.1a: a way making two mana of different colours, its colours one answer, is named by both and makes both
    @Test fun twoColoursChosenAtOnceNameTheirWay() {
        val use = ManaUse.Ability(arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId("pairstone"), 0), arcanum.engine.view.AbilityOrigin.Printed(0, 0),
            arcanum.api.Color.Red, answers = listOf(arcanum.engine.decision.Answer.Colors(listOf(arcanum.api.Color.Red, arcanum.api.Color.Green))))
        assertEquals("{R}{G}", ManaWays.label(use))
        assertEquals(setOf(arcanum.api.Color.Red, arcanum.api.Color.Green), ManaWays.colorsOf(use))
    }

    // STK-160, STK-161, STK-166, CR 106.1b, 106.12a: with "add one mana of any type that land produced" a land that makes {C} and {G} pays in two
    // ways, told apart by the mana added after its own, colourless one of them; Autotap and a tap on it take the one that pays {C}{C}{G}
    @Test fun whatATriggerAddsNamesItsWayColourlessToo() {
        table.put(alice, Zone.Battlefield, Cards.invent("Wayfinder Echo", "{3}{G}", "Enchantment",
            "Whenever you tap a land for mana, add one mana of any type that land produced."))
        val (fen) = table.put(alice, Zone.Battlefield, Cards.invent("Wayfinder Fen", null, "Land", "{T}: Add {C}{G}."))
        val (flow, payment) = payment(Cards.invent("Wayfinder Dirge", "{C}{C}{G}", "Sorcery", "Draw a card."))
        val ways = waysOf(payment, fen)
        assertEquals(setOf("{C}{G}", "{C}{C}"), ways.map(ManaWays::label).toSet())
        assertEquals(ways.size, ways.map(ManaWays::label).toSet().size, "each way has a name of its own")
        assertEquals(listOf("{C}{C}"), payment.suggestion.map(ManaWays::label))
        val chosen = ManaWays.sensible(ways, flow.care(payment), emptySet()) { flow.fill(emptyList(), emptyList(), listOf(it)).isNotEmpty() }
        assertEquals("{C}{C}", ManaWays.label(chosen!!))
    }

    // STK-160, STK-166: the colour chosen for a trigger's "one mana of any color" too
    @Test fun aColourATriggerAddsNamesItsWay() {
        val use = ManaUse.Ability(arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId("forest"), 0), arcanum.engine.view.AbilityOrigin.Printed(0, 0),
            Color.Green, triggered = listOf(Color.White))
        assertEquals("{G}{W}", ManaWays.label(use))
    }
}
