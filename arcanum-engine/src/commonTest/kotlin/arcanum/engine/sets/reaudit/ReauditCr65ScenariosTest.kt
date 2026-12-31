package arcanum.engine.sets.reaudit

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 65 (from an independent review), played: zones exchanged in one event (CR 701.12),
 * counters doubled only where one was put (CR 701.10e), numbers held at the largest there is (CR 701.10b, e, g), several cards milled for one (CR 701.17d),
 * a revealed card chosen unseen (CR 701.20a, 401.2), libraries shuffled once the cards are in them (CR 701.24a), who puts a found card onto the battlefield
 * (CR 110.2a) and one search of only the top cards (CR 701.23f, h). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr65ScenariosTest {
    private val bear = Cards.invent("Ridge Bear C65", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ghoul = Cards.invent("Moss Ghoul C65", "{4}{B}", "Creature — Zombie", "", "4/4")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.controllerOf(name: String): PlayerId? = view()[card(name)]!!.controller

    // ---- 1. Two zones, and control of two permanents, are exchanged in one event (CR 701.12b, d, 603.8, 702.131b)

    private val inversion = Cards.invent("Mirrored Thoughts C65", "{2}{U}", "Sorcery", "Exchange your hand and graveyard.")
    private val miser = Cards.invent("Grave Miser C65", "{1}{B}", "Creature — Human", "When there are eight or more cards in your graveyard, sacrifice this creature.", "3/3")

    @Test
    fun noZoneHoldsBothZonesCards() = scenario(players = 3) {
        libraries()
        alice.battlefield(miser)
        alice.hand(inversion, bear, bear, bear, bear)
        alice.graveyard("Forest", "Swamp", "Plains", "Island")
        alice.castsWithoutCosts(inversion)
        playOut()
        expect {
            alice.battlefield has miser
            alice.hand.names.filterNotNull().sorted() shouldBe listOf("Forest", "Island", "Plains", "Swamp")
            alice.graveyard.names.count { it == bear } shouldBe 4
        }
    }

    private val pilgrim = Cards.invent("Sunlit Pilgrim C65", "{1}{W}", "Creature — Human", "Ascend", "1/1")
    private val barter = Cards.invent("Uneven Barter C65", "{2}{U}", "Sorcery", "Exchange control of target creature you control and target creature an opponent controls.")

    @Test
    fun anExchangeNeverGivesATenthPermanent() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        alice.hand(barter)
        bob.battlefield(pilgrim, ghoul, *Array(7) { "Island" })
        alice.castsWithoutCosts(barter, targets = listOf(bear, ghoul))
        playOut()
        assertEquals(listOf<PlayerId?>(bob.id, alice.id), listOf(bear, ghoul).map { controllerOf(it) })
        assertEquals(emptyList(), state.player(bob.id).designations)
    }

    // ---- 3. Counters are doubled only on a creature one was put on (CR 701.10e, 614.6, 608.2c)

    private val tusks = Cards.invent("Tusks of the Thicket C65", "{1}{G}", "Sorcery", "Put a +1/+1 counter on target creature you control, " +
        "then double the number of +1/+1 counters on each creature that had a +1/+1 counter put on it this way.")
    private val blight = Cards.invent("Withering Watcher C65", "{2}{B}", "Creature — Phyrexian", "If an opponent would put one or more counters on a permanent or player, " +
        "they put half that many of each of those kinds of counters on that permanent or player instead, rounded down.", "2/2")

    @Test
    fun countersAreDoubledOnlyWhereOneWasPut() {
        for ((watched, expected) in listOf(true to 4, false to 10)) scenario(players = 3) {
            alice.battlefield(bear, counters = listOf(p1p1 to 4))
            if (watched) bob.battlefield(blight)
            alice.hand(tusks)
            alice.castsWithoutCosts(tusks, target = bear)
            playOut()
            assertEquals(expected, state.objOrThrow(card(bear)).counters(p1p1))
        }
    }

    // ---- 4. A number grown past what the engine can hold stays the largest there is (CR 701.10b, e, g)

    private val growth = Cards.invent("Boundless Vigor C65", "{X}{X}{G}{G}", "Instant", "Until end of turn, double target creature's power X times.")
    private val furnace = Cards.invent("Doubling Furnace C65", "{3}{R}", "Enchantment",
        "If a source you control would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.")

    @Test
    fun aPowerDoubledForeverStaysVeryLarge() {
        for (times in listOf(30, 31, 32, 40)) scenario(players = 3) {
            alice.battlefield(bear, furnace)
            alice.hand(growth)
            turn(1)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(bear, defender = bob.id.value)
            alice.castsWithoutCosts(growth, target = bear, x = times)
            resolve()
            assertEquals(Int.MAX_VALUE, view()[card(bear)]!!.power, "$times")
            advanceTo(TurnStep.EndOfCombat)
            assertTrue(state.player(bob.id).lost, "$times: ${state.player(bob.id).life}")
        }
    }

    @Test
    fun countersHeldAtTheMostKeepTheirCreature() = scenario(players = 3) {
        alice.battlefield(bear, counters = listOf(p1p1 to Int.MAX_VALUE))
        resolveAll()
        assertEquals(Zone.Battlefield, state.objOrThrow(card(bear)).zone)
        assertEquals(Int.MAX_VALUE to Int.MAX_VALUE, view()[card(bear)]!!.let { it.power to it.toughness })
    }

    // ---- 5. "Mill a card. If it's …" gets an answer from each card milled (CR 701.17d)

    private val doubler = Cards.invent("Tide Doubler C65", "{3}{U}", "Enchantment", "If an opponent would mill one or more cards, they mill twice that many cards instead.")
    private val gleaner = Cards.invent("Bog Gleaner C65", "{1}{B}", "Creature — Human", "When this creature enters, mill a card. If it's a Zombie card, you gain 3 life.", "1/1")
    private val reckoner = Cards.invent("Grim Reckoner C65", "{2}{B}", "Creature — Horror", "Whenever this creature attacks, mill a card. You lose life equal to its mana value.", "3/3")
    private val digger = Cards.invent("Root Digger C65", "{1}{G}", "Creature — Badger", "When this creature enters, mill a card. If it's a land card, put it into your hand.", "1/1")

    @Test
    fun eachMilledCardAnswers() {
        for ((top, life) in listOf(listOf(ghoul, "Forest") to 23, listOf("Forest", ghoul) to 23, listOf("Forest", bear) to 20)) scenario(players = 3) {
            bob.battlefield(doubler)
            alice.library(*top.toTypedArray(), "Island")
            alice.hand(gleaner)
            alice.castsWithoutCosts(gleaner)
            playOut()
            expect { alice.life shouldBe life; alice.graveyard.names.size shouldBe 2 }
        }
    }

    @Test
    fun theMilledCardsNumbersAreAddedUp() = scenario(players = 3) {
        alice.battlefield(reckoner)
        bob.battlefield(doubler)
        alice.library(bear, ghoul, "Island")
        turn(1)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(reckoner, defender = bob.id.value)
        playOut()
        expect { alice.life shouldBe 13 }
    }

    // Only the cards the condition is true of are "it"
    @Test
    fun onlyTheLandsMilledGoToHand() = scenario(players = 3) {
        bob.battlefield(doubler)
        alice.library(bear, "Forest", "Island")
        alice.hand(digger)
        alice.castsWithoutCosts(digger)
        playOut()
        expect { alice.hand.names shouldBe listOf("Forest"); alice.graveyard.names shouldBe listOf(bear) }
    }

    // ---- 6. Every player mills the number there was before anyone milled (CR 608.2h, 701.17a): fixed in batch 63, for both wordings

    private val silt = Cards.invent("Rising Silt C65", "{2}{U}", "Sorcery", "Each player mills X cards, where X is the number of creature cards in all graveyards.")

    @Test
    fun everyoneMillsTheSameNumber() = scenario(players = 3) {
        players.forEach { it.library(*Array(9) { bear }) }
        alice.graveyard(bear)
        bob.graveyard(bear)
        alice.hand(silt)
        alice.castsWithoutCosts(silt)
        playOut()
        assertEquals(listOf(7, 7, 7), players.map { state.player(it.id).library.size })
    }

    // ---- 7. Hand or top card is chosen before the top card is seen (CR 701.20a, 401.2)

    private val caller = Cards.invent("Hollow Caller C65", "{2}{G}", "Creature — Elf Druid",
        "{G}, {T}: Reveal a card from your hand or the top card of your library. If you reveal a creature card this way, put it onto the battlefield.", "2/2")

    @Test
    fun theTopCardIsNotSeenBeforeItIsChosen() {
        for (fromHand in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(caller)
            alice.hand(bear, "Forest")
            alice.library(ghoul, "Island")
            alice.activatesWithoutCosts(caller)
            allPass()
            val where = decision<Decision.ChooseOption>()
            assertEquals(2, where.options.size)
            assertTrue(applied.none { it is Change.Shown && card(ghoul, zone = Zone.Library) in it.ids }, "The top card isn't shown first")
            answer(Answer.Option(where.options.single { ("hand" in it) == fromHand }))
            playOut(bear)
            expect {
                alice.battlefield has (if (fromHand) bear else ghoul)
                alice.battlefield lacks (if (fromHand) ghoul else bear)
            }
        }
    }

    // With nothing in hand there is nothing to choose
    @Test
    fun withAnEmptyHandItIsTheTopCard() = scenario(players = 3) {
        alice.battlefield(caller)
        alice.library(ghoul, "Island")
        alice.activatesWithoutCosts(caller)
        allPass()
        assertEquals(null, pending)
        expect { alice.battlefield has ghoul }
    }

    // ---- 8. The cards are in the library when it is shuffled (CR 701.24a)

    private val shells = Cards.invent("Shells of Renewal C65", "{5}{U}{U}", "Sorcery",
        "Each player may shuffle their hand and graveyard into their library, then each player who does draws seven cards.")

    @Test
    fun handAndGraveyardAreShuffledIn() = scenario(players = 3) {
        libraries(20)
        players.forEach { it.graveyard(*Array(3) { bear }) }
        alice.hand(shells, "Forest", "Forest")
        carol.hand("Swamp")
        alice.castsWithoutCosts(shells)
        allPass()
        while (pending is Decision.May) answer(Answer.YesNo(decision<Decision.May>().player != bob.id))
        playOut()
        fun shuffled(player: ScenarioPlayer) = applied.filterIsInstance<Change.Shuffle>().filter { it.player == player.id }.map { it.before.size }
        assertEquals(listOf(listOf(25), emptyList(), listOf(24)), listOf(alice, bob, carol).map { shuffled(it) })
        assertEquals(listOf(7, 0, 7), players.map { state.player(it.id).hand.size })
    }

    // ---- 9. The player told to search puts the card onto the battlefield, under their control (CR 110.2a)

    private val hellkite = Cards.invent("Cinder Hellkite C65", "{2}{R}{R}", "Creature — Dragon", "Flying\nWhen this creature enters, destroy target nonbasic land an opponent controls. " +
        "Its controller searches their library for a basic land card, puts it onto the battlefield tapped with a stun counter on it, then shuffles.", "4/5")
    private val tower = Cards.invent("Leaning Tower C65", null, "Land", "{T}: Add {C}.")

    @Test
    fun theLandFoundIsItsFindersOwn() = scenario(players = 3) {
        alice.hand(hellkite)
        bob.battlefield(tower)
        bob.library("Forest", "Forest")
        alice.castsWithoutCosts(hellkite)
        playOut(tower, "Forest")
        val forest = state.battlefield.single { state.objOrThrow(it).owner == bob.id }
        assertEquals(bob.id, view()[forest]!!.controller)
        assertEquals(1, state.objOrThrow(forest).counters(CounterKind.Stun))
    }

    // ---- 10. One search, of the same top cards, however many instructions it has (CR 701.23f, h)

    private val censor = Cards.invent("Watchful Censor C65", "{2}{W}", "Creature — Bird", "If an opponent would search a library, that player searches the top four cards of that library instead.", "2/1")
    private val rider = Cards.invent("Homestead Rider C65", "{3}{W}", "Creature — Human Knight", "When this creature enters, you may search your library for a Plains card and put it onto the battlefield tapped. " +
        "Then if an opponent controls more lands than you, repeat this process once. If you search your library this way, shuffle.", "3/3")

    @Test
    fun aRepeatedSearchLooksNoFurtherDown() {
        for (censored in listOf(true, false)) scenario(players = 3) {
            if (censored) bob.battlefield(censor)
            bob.battlefield("Island", "Island", "Island")
            alice.library("Plains", bear, bear, bear, "Plains", "Island")
            alice.hand(rider)
            alice.castsWithoutCosts(rider)
            playOut("Plains")
            assertEquals(null, pending)
            assertEquals(if (censored) 1 else 2, state.battlefield.count { state.objOrThrow(it).owner == alice.id && view()[it]!!.characteristics!!.name == "Plains" })
        }
    }
}
