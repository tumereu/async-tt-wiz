package arcanum.engine.sets.reaudit

import arcanum.api.CounterKind
import arcanum.api.ObjectMark
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 39 (push 2026-12-22), played: a creature fighting itself (CR 701.14c), a fight with a phased-out creature (CR 701.14b,
 * 702.26b), a mill paid as a cost and what replaces milling (CR 701.17a, 614.1a), a stolen Ring-bearer (CR 701.54a, e) and the card discovered when
 * the library runs out (CR 701.57c). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr39ScenariosTest {
    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.graveyard(player: arcanum.engine.scenario.ScenarioPlayer) = state.cardsIn(Zone.Graveyard, player.id).size
    private fun Scenario.hand(player: arcanum.engine.scenario.ScenarioPlayer) = state.cardsIn(Zone.Hand, player.id).size

    private val ox = Cards.invent("Harbor Ox C39", "{1}{W}", "Creature — Ox", "", "2/3")

    // ---- 1. A creature fights itself (CR 701.14c)

    private val brawler = Cards.invent("Cinder Brawler C39", "{3}{R}", "Creature — Giant", """
        {T}: This creature fights target creature.
        Whenever this creature deals damage to a creature, put a +1/+1 counter on this creature.
    """, "3/12")
    private val rage = Cards.invent("Cinder Fervor C39", "{2}{R}", "Enchantment",
        "If a red source you control would deal damage to a permanent or player, it deals that much damage plus 2 to that permanent or player instead.")

    // CR 701.14c: one amount of twice its power, from one source to one recipient: 3 x 2 + 2, and one trigger
    @Test
    fun aCreatureFightingItselfDealsTwiceItsPowerOnce() = scenario {
        libraries()
        alice.battlefield(brawler, rage)
        alice.activates(brawler, target = brawler)
        playOut()
        val o = state.objOrThrow(card(brawler))
        assertEquals(8, o.damage)
        assertEquals(1, o.counters(CounterKind.PowerToughness(1, 1)))
    }

    // ---- 2. A phased-out creature doesn't fight (CR 701.14b, 702.26b)

    private val thinker = Cards.invent("Ridge Thinker C39", "{3}{G}", "Creature — Giant",
        "When this creature enters, it fights up to one target creature an opponent controls.", "4/4")
    private val vanish = Cards.invent("Fold Away C39", "{U}", "Instant", "Target creature phases out.")

    @Test
    fun aPhasedOutCreatureDoesntFight() = scenario(players = 3) {
        libraries()
        carol.battlefield(ox)
        alice.hand(thinker)
        bob.hand(vanish)
        alice.castsWithoutCosts(thinker)
        allPass()
        alice.answers(Answer.Targets(listOf(target(ox))))
        alice.passes()
        bob.castsWithoutCosts(vanish, target = thinker)
        playOut()
        assertTrue(state.objOrThrow(card(thinker)).phasedOut)
        assertEquals(0, state.objOrThrow(card(thinker)).damage)
        assertEquals(Zone.Battlefield, state.objOrThrow(card(ox)).zone)
        assertEquals(0, state.objOrThrow(card(ox)).damage)
    }

    // ---- 4. Each opponent may mill (CR 701.17b)

    private val offer = Cards.invent("Silt Offering C39", "{1}{B}", "Sorcery", "Each opponent may mill two cards.")

    // CR 701.17b: Bob, with one card in his library, can't choose to mill two, so only Carol is asked
    @Test
    fun anOpponentWithTooFewCardsCantChooseToMill() = scenario(players = 3) {
        alice.library("Island", "Island", "Island")
        bob.library("Island")
        carol.library("Island", "Island", "Island")
        alice.hand(offer)
        alice.castsWithoutCosts(offer)
        allPass()
        assertEquals(carol.id, decision<Decision.May>().player)
        carol.answers(Answer.YesNo(true))
        assertEquals(null, pending)
        assertEquals(1, state.cardsIn(Zone.Library, bob.id).size)
        assertEquals(1, state.cardsIn(Zone.Library, carol.id).size)
    }

    // ---- 7. Milling as a cost (CR 701.17a, b, 614.1a)

    private val scholar = Cards.invent("Grave Scholar C39", "{1}{B}", "Creature — Human Wizard", "{T}, Mill two cards: Draw a card.", "1/3")
    private val doubler = Cards.invent("Tide Doubler C39", "{2}{U}", "Creature — Merfolk", "If an opponent would mill one or more cards, they mill twice that many cards instead.", "1/4")
    private val adder = Cards.invent("Tide Adder C39", "{2}{U}", "Creature — Merfolk", "If an opponent would mill one or more cards, they mill that many cards plus four instead.", "1/4")

    @Test
    fun aMillPaidAsACostIsReplaced() = scenario(players = 3) {
        libraries()
        alice.battlefield(scholar)
        bob.battlefield(doubler)
        alice.activates(scholar)
        assertEquals(4, graveyard(alice))
        val before = hand(alice)
        playOut()
        assertEquals(4, graveyard(alice))
        assertEquals(before + 1, hand(alice))
    }

    // CR 616.1: the player milling chooses which of two replacements applies first, as the cost is paid: (2 + 4) x 2 or 2 x 2 + 4
    @Test
    fun thePayerOrdersTheReplacementsOfAMilledCost() = listOf(true to 8, false to 12).forEach { (doublerFirst, milled) ->
        scenario(players = 3) {
            libraries(20)
            alice.battlefield(scholar)
            bob.battlefield(doubler)
            carol.battlefield(adder)
            alice.activates(scholar)
            val choice = decision<Decision.ChooseReplacement>()
            assertEquals(alice.id, choice.player)
            alice.answers(Answer.Replacement(choice.options.first { (it.source == card(doubler)) == doublerFirst }.index))
            assertEquals(milled, graveyard(alice))
        }
    }

    // CR 701.17b: the cost needs two cards there; what the replacement adds is milled as far as it goes
    @Test
    fun theLibraryNeedsTheCardsOfTheCostItself() {
        scenario {
            alice.battlefield(scholar)
            bob.battlefield(doubler)
            alice.library("Island", "Island", "Island")
            alice.activates(scholar)
            assertEquals(3, graveyard(alice))
        }
        scenario {
            alice.battlefield(scholar)
            alice.library("Island")
            assertFails { alice.activates(scholar) }
        }
    }

    // ---- 9. A stolen Ring-bearer (CR 701.54a, e)

    private val beckon = Cards.invent("Dark Beckoning C39", "{B}", "Sorcery", "The Ring tempts you.")
    private val seize = Cards.invent("Seize the Burden C39", "{3}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. If you control a Ring-bearer, draw two cards.")

    // CR 701.54a: it is nobody's Ring-bearer from the moment another player gains control of it, not only once state-based actions are checked
    @Test
    fun aStolenRingBearerIsntItsNewControllers() = scenario(players = 3) {
        libraries()
        alice.battlefield(ox)
        alice.hand(beckon)
        bob.hand(seize)
        alice.castsWithoutCosts(beckon)
        playOut()
        assertTrue(ObjectMark.RingBearer in state.objOrThrow(card(ox)).marks)
        bob.castsWithoutCosts(seize, target = ox)
        val before = hand(bob)
        playOut()
        assertEquals(bob.id, view()[card(ox)]!!.controller)
        assertEquals(before, hand(bob))
        assertTrue(ObjectMark.RingBearer !in state.objOrThrow(card(ox)).marks)
    }

    // CR 701.54a: her own Ring-bearer, which she gains control of again, stays it: no other player gained control
    @Test
    fun gainingControlOfYourOwnRingBearerKeepsIt() = scenario(players = 3) {
        libraries()
        alice.battlefield(ox)
        alice.hand(beckon, seize)
        alice.castsWithoutCosts(beckon)
        playOut()
        alice.castsWithoutCosts(seize, target = ox)
        val before = hand(alice)
        playOut()
        assertEquals(before + 2, hand(alice))
        assertTrue(ObjectMark.RingBearer in state.objOrThrow(card(ox)).marks)
    }

    // ---- 11. The discovered card when the library runs out (CR 701.57c)

    private val strike = Cards.invent("Strike the Vein C39", "{4}{R}", "Sorcery",
        "Discover 5. If the discovered card's mana value is less than 5, create a number of tapped Treasure tokens equal to the difference.")
    private val colossus = Cards.invent("Vein Colossus C39", "{12}", "Artifact Creature — Golem", "", "12/12")

    // CR 701.57c: the last card exiled is a land, mana value 0: it is the discovered card, though it can't be cast or put into the hand
    @Test
    fun aLandExiledLastIsTheDiscoveredCard() = scenario(players = 3) {
        alice.library(colossus, "Island")
        alice.hand(strike)
        alice.castsWithoutCosts(strike)
        playOut()
        assertEquals(5, state.battlefield.count { state.objOrThrow(it).token })
        assertEquals(2, state.cardsIn(Zone.Library, alice.id).size)
        assertEquals(0, hand(alice))
    }

    // CR 701.57c: the last card exiled has a greater mana value: there is no discovered card
    @Test
    fun aCardTooExpensiveExiledLastIsntTheDiscoveredCard() = scenario {
        alice.library("Island", colossus)
        alice.hand(strike)
        alice.castsWithoutCosts(strike)
        playOut()
        assertEquals(0, state.battlefield.count { state.objOrThrow(it).token })
        assertEquals(2, state.cardsIn(Zone.Library, alice.id).size)
    }
}
