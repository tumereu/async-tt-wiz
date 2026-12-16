package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.performClick
import org.asyncttwiz.android.TableMarks
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Castability, costs and payment (owner, report KX8GYS, castability spec §6), on two phones: which cards count as castable, what they
 * show, what can be picked given what is picked, and that the player can always finish what is offered. The other direction of each
 * search (nothing castable left out) is the engine's NoFalseDenialFuzzTest.
 */
class CastabilityTest : E2e() {
    private fun deck(vararg cards: Pair<TestCard, Int>) = TestDeck("Castability", cards.toList())

    /** A game with Alice holding at least these cards (by name, how many), and Bob at least [bobHolds]; both have kept. */
    private fun start(aliceDeck: TestDeck, aliceHolds: Map<String, Int>, bobDeck: TestDeck = TestDeck.glimmers(), bobHolds: Map<String, Int> = emptyMap(),
        bobStarts: Boolean = false, aliceSettings: PlaySettings? = null, bobSettings: PlaySettings? = null) {
        startGame(aliceDeck, bobDeck, bobStarts = bobStarts, aliceSettings = aliceSettings, bobSettings = bobSettings, deal = { a, b ->
            aliceHolds.all { (name, n) -> hand(a).count { it == name } >= n } && bobHolds.all { (name, n) -> hand(b).count { it == name } >= n }
        })
        bothOpen()
        if (bobStarts) {
            alice.tap("Keep")
            bob.tap("Keep")
            waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        } else bothKeep(bobAway = false)
    }

    /** [player] ends their turn, whatever is left of it, the other player's device doing as it does. */
    private fun endsTurn(player: E2ePlayer) = waitUntil("${player.name}'s turn over") {
        if (player.state.turn.active == player.me) player.playAlong()
        player.state.turn.active != player.me
    }

    /** [player] plays each of [cards] from their hand, one by one, on the server before the next. */
    private fun plays(player: E2ePlayer, vararg cards: String) {
        val other = if (player === alice) bob else alice
        for (card in cards) {
            val before = player.field(card).size
            player.playFromHand(card, this)
            waitUntil("$card on ${player.name}'s battlefield", along = listOf(other)) {
                player.field(card).size == before + 1 && player.inOwnMain() && player.engine { device.session.pending.isEmpty() }
            }
        }
    }

    private fun E2ePlayer.marks(name: String, owner: E2ePlayer = this): Set<String> =
        runCatching { battlefieldCard(name, owner).fetchSemanticsNode().config.getOrElse(TableMarks) { emptySet() } }.getOrDefault(emptySet())

    private fun E2ePlayer.tappedCount(name: String) = field(name).count { state.obj(it)?.tapped == true }

    private fun E2ePlayer.chipShown(text: String) = shows(hasContentDescription("Way $text"))

    /** The Done (or None) button of the target bar, when it can be pressed. */
    private fun E2ePlayer.doneEnabled(label: String = "Done") =
        shows(hasClickAction() and isEnabled() and (hasText(label) or hasAnyDescendant(hasText(label))))

    private fun E2ePlayer.tapDone(label: String = "Done") {
        val done = nodes(hasClickAction() and hasAnyDescendant(hasText(label))).fetchSemanticsNodes().minBy { it.size.width * it.size.height }
        node(SemanticsMatcher("$label button") { it.id == done.id }).performClick()
    }

    private fun E2ePlayer.choosingTargets() = shows(hasContentDescription("Choose targets"))

    private fun E2ePlayer.payment(): String? = nodes(hasContentDescription("Payment: ", substring = true)).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }?.joinToString()

    private fun E2ePlayer.tapCast(label: String = "Cast") {
        val cast = nodes(hasClickAction() and hasAnyDescendant(hasText(label))).fetchSemanticsNodes().minBy { it.size.width * it.size.height }
        node(SemanticsMatcher("$label button") { it.id == cast.id }).performClick()
    }

    /** A tap on a source on the table, under the panel hidden for it. */
    private fun E2ePlayer.onTable(name: String, index: Int = 0) {
        tap("Hide cast panel")
        waitUntil("the panel hidden") { showsControl("Show cast panel") }
        battlefieldCard(name, index = index).performClick()
        tap("Show cast panel")
        waitUntil("the panel back") { showsControl("Hide cast panel") }
    }

    private val rebukeDeck = deck(TestCards.shard to 14, TestCards.rebuke to 6, TestCards.pup to 10, TestCards.drowsy to 10)

    /** Alice has [shards] mana sources out, a Pup and a tapped Drowsy Pup, and raises the Rebuke. */
    private fun rebukeBoard(shards: Int) {
        start(rebukeDeck, mapOf("Ember Shard" to shards, "Ember Rebuke" to 1, "Ash Pup" to 1, "Drowsy Pup" to 1))
        plays(alice, *List(shards) { "Ember Shard" }.toTypedArray(), "Ash Pup", "Drowsy Pup")
        alice.handCard("Ember Rebuke").performClick()
    }

    // ZON-080, ZON-109, ZON-079, ZON-101, TBL-117, CR 601.2f (spec §6.1): enough for both, a tapped and an untapped creature: the chip shows the smallest +
    // {?}, the outline is for the minimum; both are offered; the cheap one taps two sources, the others stay
    @Test fun enoughForBothTheCheapOneTapsOnlyItsSources() {
        rebukeBoard(4)
        waitUntil("the chip with the smallest cost: ${alice.screen()}") { alice.chipShown("Cast {1}{R} + {?}") }
        waitUntil("two sources outlined for the minimum") { alice.nodes(SemanticsMatcher("source") { "source" in it.config.getOrElse(TableMarks) { emptySet() } }).fetchSemanticsNodes().size == 2 }
        alice.node(hasContentDescription("Way Cast {1}{R} + {?}")).performClick()
        waitUntil("the target bar") { alice.choosingTargets() }
        waitUntil("both creatures glow") { "target" in alice.marks("Ash Pup") && "target" in alice.marks("Drowsy Pup") }
        alice.battlefieldCard("Drowsy Pup").performClick()
        waitUntil("the Drowsy Pup exiled, on the server", along = listOf(bob)) {
            alice.field("Drowsy Pup").isEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        assertEquals(2, alice.tappedCount("Ember Shard"), "the right sources tap, the others stay")
    }

    // ZON-080, TBL-117, CR 601.2f (spec §6.1): the same start, the dear one: every source taps
    @Test fun enoughForBothTheDearOneTapsAll() {
        rebukeBoard(4)
        waitUntil("the chip") { alice.chipShown("Cast {1}{R} + {?}") }
        alice.node(hasContentDescription("Way Cast {1}{R} + {?}")).performClick()
        waitUntil("the target bar") { alice.choosingTargets() && "target" in alice.marks("Ash Pup") }
        alice.battlefieldCard("Ash Pup").performClick()
        waitUntil("the Ash Pup exiled, on the server", along = listOf(bob)) {
            alice.field("Ash Pup").isEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        assertEquals(4, alice.tappedCount("Ember Shard"))
    }

    // TBL-118, STK-047, STK-149, CR 601.2f (spec §6.2, report KX8GYS): exact mana for the cheap one: only it is offered, the other shakes
    @Test fun exactManaForTheCheapOneOnlyItIsOffered() {
        rebukeBoard(2)
        waitUntil("the chip") { alice.chipShown("Cast {1}{R} + {?}") }
        alice.node(hasContentDescription("Way Cast {1}{R} + {?}")).performClick()
        waitUntil("the target bar, only the tapped creature glowing") { alice.choosingTargets() && "target" in alice.marks("Drowsy Pup") }
        assertFalse("target" in alice.marks("Ash Pup"), "the dear one doesn't glow")
        alice.battlefieldCard("Ash Pup").performClick()
        run(skip = java.time.Duration.ofMillis(300))
        assertTrue(alice.choosingTargets(), "still choosing")
        assertEquals(1, alice.field("Ash Pup").size)
        alice.battlefieldCard("Drowsy Pup").performClick()
        waitUntil("the Drowsy Pup exiled", along = listOf(bob)) { alice.field("Drowsy Pup").isEmpty() && alice.inOwnMain() }
        assertEquals(2, alice.tappedCount("Ember Shard"))
    }

    // STK-047, STK-149, STK-150, CR 601.2c, 601.2f (spec §6.3, the owner's example): {R}{R} for each creature type among the targets, 6 mana: a 4-type creature
    // can't be picked; with a 2-type one picked another 2-type one with other types can't, 1-type ones can, and one sharing its types can;
    // unselecting opens them again; Done only on a payable selection
    @Test fun theOwnersMultiTargetExampleNarrowsAsTheyArePicked() {
        val bobs = deck(TestCards.quadBeast to 8, TestCards.twoTypes to 8, TestCards.otherTwoTypes to 8, TestCards.sameTwoTypes to 8, TestCards.oneType to 8)
        start(deck(TestCards.geode to 20, TestCards.typeToll to 20), mapOf("Ember Geode" to 3, "Ember Toll" to 1), bobDeck = bobs,
            bobHolds = mapOf("Quad Beast" to 1, "Elf Bear" to 1, "Ox Human" to 1, "Bear Elf" to 1, "Lone Goat" to 1), bobStarts = true)
        plays(bob, "Quad Beast", "Elf Bear", "Ox Human", "Bear Elf", "Lone Goat")
        waitUntil("Alice's turn", along = listOf(bob)) { alice.inOwnMain() }
        plays(alice, "Ember Geode", "Ember Geode", "Ember Geode")
        alice.handCard("Ember Toll").performClick()
        waitUntil("the Toll's chip: ${alice.screen()}") { alice.shows(hasContentDescription("Way Cast", substring = true)) }
        alice.node(hasContentDescription("Way Cast", substring = true)).performClick()
        waitUntil("the target bar") { alice.choosingTargets() && "target" in alice.marks("Elf Bear", bob) }
        assertFalse("target" in alice.marks("Quad Beast", bob), "8 mana")
        alice.battlefieldCard("Quad Beast", bob).performClick()
        run(skip = java.time.Duration.ofMillis(300))
        assertFalse("picked" in alice.marks("Quad Beast", bob), "it shakes")
        alice.battlefieldCard("Elf Bear", bob).performClick()
        waitUntil("the picks worked out again") { "picked" in alice.marks("Elf Bear", bob) && alice.doneEnabled() }
        waitUntil("another two types can't be picked") { "target" !in alice.marks("Ox Human", bob) }
        assertTrue("target" in alice.marks("Lone Goat", bob), "one type more can")
        assertTrue("target" in alice.marks("Bear Elf", bob), "the same two types count once")
        alice.battlefieldCard("Elf Bear", bob).performClick()
        waitUntil("unselected: they open again") { "target" in alice.marks("Ox Human", bob) }
        alice.battlefieldCard("Elf Bear", bob).performClick()
        waitUntil("picked again") { "picked" in alice.marks("Elf Bear", bob) && alice.doneEnabled() }
        alice.battlefieldCard("Lone Goat", bob).performClick()
        waitUntil("three types, still payable") { "picked" in alice.marks("Lone Goat", bob) && alice.doneEnabled() }
        alice.tapDone()
        waitUntil("the Toll resolved", along = listOf(bob)) {
            alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() } && alice.state.obj(alice.field("Lone Goat", bob.me).single())?.tapped == true
        }
        assertEquals(3, alice.tappedCount("Ember Geode"), "6 mana")
    }

    // STK-047, STK-149, STK-150, STK-145, CR 601.2f (spec §6.4): {5}, {1} less for each target, three sources: one target doesn't pay: Done greyed until the second
    @Test fun aCostFallingWithMoreTargetsKeepsDoneGreyUntilItPays() {
        start(deck(TestCards.shard to 16, TestCards.hush to 8, TestCards.pup to 8, TestCards.ashHound to 8), mapOf("Ember Shard" to 3, "Ember Hush" to 1, "Ash Pup" to 1, "Ash Hound" to 1))
        plays(alice, "Ember Shard", "Ember Shard", "Ember Shard", "Ash Pup", "Ash Hound")
        alice.handCard("Ember Hush").performClick()
        waitUntil("the Hush's chip, the smallest it can pay: ${alice.screen()}") { alice.chipShown("Cast {3} + {?}") }
        alice.node(hasContentDescription("Way Cast {3} + {?}")).performClick()
        waitUntil("the target bar, both offered") { alice.choosingTargets() && "target" in alice.marks("Ash Pup") && "target" in alice.marks("Ash Hound") }
        assertFalse(alice.doneEnabled("None"), "no targets cost {5}")
        alice.battlefieldCard("Ash Pup").performClick()
        waitUntil("picked") { "picked" in alice.marks("Ash Pup") }
        run(skip = java.time.Duration.ofMillis(200))
        assertFalse(alice.doneEnabled(), "one target costs {4}: ${alice.screen()}")
        alice.battlefieldCard("Ash Hound").performClick()
        waitUntil("two targets cost {3}") { "picked" in alice.marks("Ash Hound") && alice.doneEnabled() }
        alice.tapDone()
        waitUntil("the Hush resolved", along = listOf(bob)) {
            alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() } && alice.field("Ash Pup").all { alice.state.obj(it)?.tapped == true }
        }
        assertEquals(3, alice.tappedCount("Ember Shard"))
    }

    // STK-047, STK-149, CR 601.2f (spec §6.5): a rising cost per target (strive's template): with 3 mana a second target can be picked, a third can't
    @Test fun aRisingCostPerTargetStopsWhatCanBePicked() {
        start(deck(TestCards.shard to 12, TestCards.striving to 8, TestCards.pup to 7, TestCards.ashHound to 7, TestCards.drowsy to 6),
            mapOf("Ember Shard" to 3, "Ember Striving" to 1, "Ash Pup" to 1, "Ash Hound" to 1, "Drowsy Pup" to 1))
        plays(alice, "Ember Shard", "Ember Shard", "Ember Shard", "Ash Pup", "Ash Hound", "Drowsy Pup")
        alice.handCard("Ember Striving").performClick()
        waitUntil("the chip: ${alice.screen()}") { alice.chipShown("Cast {R} + {?}") }
        alice.node(hasContentDescription("Way Cast {R} + {?}")).performClick()
        waitUntil("the target bar") { alice.choosingTargets() && "target" in alice.marks("Ash Pup") }
        alice.battlefieldCard("Ash Pup").performClick()
        waitUntil("one picked") { "picked" in alice.marks("Ash Pup") && alice.doneEnabled() }
        alice.battlefieldCard("Ash Hound").performClick()
        waitUntil("two picked, the third out") { "picked" in alice.marks("Ash Hound") && alice.doneEnabled() && "target" !in alice.marks("Drowsy Pup") }
        alice.tapDone()
        waitUntil("the Striving resolved", along = listOf(bob)) { alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() } && alice.tappedCount("Ember Shard") == 3 }
    }

    // STK-047, STK-149, CR 601.2f (spec §6.5): "spells that target this cost more" on the other side: with one source it isn't offered
    @Test fun aCreatureThatTaxesTargetingIsNotOfferedWithoutTheMana() {
        start(deck(TestCards.shard to 20, TestCards.spark to 20), mapOf("Ember Shard" to 1, "Storm Spark" to 1),
            bobDeck = deck(TestCards.wardedPup to 20, TestCards.pup to 20), bobHolds = mapOf("Warded Pup" to 1, "Ash Pup" to 1), bobStarts = true)
        plays(bob, "Warded Pup", "Ash Pup")
        waitUntil("Alice's turn", along = listOf(bob)) { alice.inOwnMain() }
        plays(alice, "Ember Shard")
        alice.playFromHand("Storm Spark", this)
        waitUntil("the Spark's target bar, the other creature glowing") { alice.choosingTargets() && "target" in alice.marks("Ash Pup", bob) }
        assertFalse("target" in alice.marks("Warded Pup", bob), "{2} more can't be paid")
        alice.battlefieldCard("Ash Pup", bob).performClick()
        waitUntil("the Pup dead", along = listOf(bob)) { alice.field("Ash Pup", bob.me).isEmpty() && alice.inOwnMain() }
    }

    // STK-023, STK-138, CR 601.2b, 601.2c, 601.2f (spec §6.6): X and a reduction read from the target: X's most assumes the cheapest target (3 sources,
    // {X}{R} on a tapped creature: X = 2), and that X then leaves only the cheap target
    @Test fun xComesBeforeTargetsAndIsNeverADeadEnd() {
        start(deck(TestCards.shard to 16, TestCards.cleave to 8, TestCards.pup to 8, TestCards.drowsy to 8), mapOf("Ember Shard" to 3, "Ember Cleave" to 1, "Ash Pup" to 1, "Drowsy Pup" to 1))
        plays(alice, "Ember Shard", "Ember Shard", "Ember Shard", "Ash Pup", "Drowsy Pup")
        alice.handCard("Ember Cleave").performClick()
        waitUntil("the chip keeps {X}: ${alice.screen()}") { alice.chipShown("Cast {X}{R} + {?}") }
        alice.node(hasContentDescription("Way Cast {X}{R} + {?}")).performClick()
        waitUntil("X asked: ${alice.screen()}") { alice.shows(hasContentDescription("Value 0")) }
        alice.tap("One more")
        waitUntil("X = 1") { alice.shows(hasContentDescription("Value 1")) }
        alice.tap("One more")
        waitUntil("X = 2") { alice.shows(hasContentDescription("Value 2")) }
        assertTrue(alice.shows(hasContentDescription("One more") and isNotEnabled()), "2 is the most: ${alice.screen()}")
        alice.tapCast()
        waitUntil("the target bar, only the tapped creature") { alice.choosingTargets() && "target" in alice.marks("Drowsy Pup") }
        assertFalse("target" in alice.marks("Ash Pup"), "X = 2 on it costs {5}{R}")
        alice.battlefieldCard("Drowsy Pup").performClick()
        waitUntil("the Drowsy Pup dead", along = listOf(bob)) { alice.field("Drowsy Pup").isEmpty() && alice.inOwnMain() }
        assertEquals(3, alice.tappedCount("Ember Shard"))
    }

    // TBL-117, TBL-169, TBL-170, TBL-122, STK-024, STK-155 (spec §1.2, §6.7): floated mana counts and is spent first; the check doesn't look for "tap this first":
    // tapping your Sprite makes it the tapped target and the card then glows and can be cast
    @Test fun tappingYourCreatureFirstMakesItTheTappedTargetAndTheCardThenCasts() {
        start(deck(TestCards.shard to 14, TestCards.rebuke to 13, TestCards.sprite to 13), mapOf("Ember Shard" to 1, "Ember Rebuke" to 1, "Ember Sprite" to 1))
        plays(alice, "Ember Shard", "Ember Sprite")
        alice.handCard("Ember Rebuke").performClick()
        run(skip = java.time.Duration.ofMillis(300))
        assertEquals(null, alice.raisedInHand(), "two mana and no tapped creature: it isn't raised: ${alice.screen()}")
        alice.battlefieldCard("Ember Sprite").performClick()
        waitUntil("the Sprite tapped, its mana floating") { alice.state.player(alice.me).manaPool.size == 1 && alice.tappedCount("Ember Sprite") == 1 }
        alice.handCard("Ember Rebuke").performClick()
        waitUntil("raised, with its chip: ${alice.screen()}") { alice.chipShown("Cast {1}{R}") }
        alice.node(hasContentDescription("Way Cast {1}{R}")).performClick()
        waitUntil("the target bar") { alice.choosingTargets() && "target" in alice.marks("Ember Sprite") }
        alice.battlefieldCard("Ember Sprite").performClick()
        waitUntil("the Sprite exiled", along = listOf(bob)) { alice.field("Ember Sprite").isEmpty() && alice.inOwnMain() }
        assertEquals(1, alice.tappedCount("Ember Shard"), "pool first, then the Shard")
        assertTrue(alice.state.player(alice.me).manaPool.isEmpty())
    }

    /** Activates the Engine ({1}: you gain 1 life) and sees life rise; [pay] picks sources with Autotap off, null leaves it to Autotap. */
    private fun activatesEngine(pay: (() -> Unit)?, check: () -> Boolean) {
        val life = alice.state.player(alice.me).life
        alice.battlefieldCard("Ember Engine").performClick()
        if (pay != null) {
            waitUntil("the Engine's panel: ${alice.screen()}") { alice.showsControl("Hide cast panel") }
            pay()
            waitUntil("paid: ${alice.screen()}") { alice.payment()?.startsWith("Payment: Paid with") == true }
            alice.tapCast("Activate")
        }
        waitUntil("the Engine's ability on the Stack and resolved: ${alice.screen()}", along = listOf(bob)) {
            alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() } && alice.state.stack.isEmpty() && check() &&
                alice.state.player(alice.me).life >= 0 && alice.state.player(alice.me).life != life - 100
        }
    }

    // STK-059, CR 605.3a (spec §6.8): with Autotap off each mana kind is picked by hand at a payment: an Ancient Tomb style source, one removing a
    // counter, and a sacrifice altar with the creature it takes (tapped on the table: owner notes 2026-11-14, STK-024, STK-162, never a chip
    // naming the creature); mana left over floats
    @Test fun everyManaKindPaysByHandAtAPayment() {
        start(deck(TestCards.engineRock to 7, TestCards.tomb to 7, TestCards.chargeStone to 7, TestCards.bloodAltar to 7, TestCards.pup to 12),
            mapOf("Ember Engine" to 1, "Tomb Stone" to 1, "Charge Stone" to 1, "Blood Altar" to 1, "Ash Pup" to 1),
            aliceSettings = PlaySettings(autotap = false))
        plays(alice, "Ember Engine", "Tomb Stone", "Charge Stone", "Blood Altar", "Ash Pup")
        val start = alice.state.player(alice.me).life
        activatesEngine({ alice.onTable("Tomb Stone") }) { alice.tappedCount("Tomb Stone") == 1 && alice.state.player(alice.me).manaPool.size == 1 }
        activatesEngine({ alice.onTable("Charge Stone") }) { alice.tappedCount("Charge Stone") == 1 }
        activatesEngine({
            assertFalse(alice.shows(hasContentDescription("Mana source Blood Altar", substring = true)), "no chip naming the creature: ${alice.screen()}")
            alice.onTable("Blood Altar")
        }) { alice.field("Ash Pup").isEmpty() }
        assertEquals(start - 2 + 3, alice.state.player(alice.me).life, "the Tomb's damage, the life gained")
    }

    // STK-059, STK-165, CR 605.3a, 118.3 (spec §6.8): a pain source's coloured ability picked by hand: its damage comes with the mana
    @Test fun aPainSourcesColouredAbilityPaysByHand() {
        start(deck(TestCards.painStone to 20, TestCards.redFlash to 20), mapOf("Pain Stone" to 1, "Red Flash" to 1), aliceSettings = PlaySettings(autotap = false))
        plays(alice, "Pain Stone")
        alice.playFromHand("Red Flash", this)
        waitUntil("the panel: ${alice.screen()}") { alice.shows(hasContentDescription("Not paid: Still owed {R}: produce the mana on the board.")) }
        alice.onTable("Pain Stone")
        waitUntil("paid") { alice.payment() == "Payment: Paid with Pain Stone" }
        alice.tapCast()
        waitUntil("the Flash resolved", along = listOf(bob)) { alice.state.stack.isEmpty() && alice.inOwnMain() && alice.state.player(alice.me).life == 19 }
    }

    // STK-059, STK-166, CR 605.1b, CR 106.1 (spec §6.8): a Signet fed by a Shard, picked in either order; a two-colour filter; a colour choice; triggered mana
    @Test fun aSignetChainAndTheColourKindsPayByAutotapAndByHand() {
        start(deck(TestCards.signet to 8, TestCards.shard to 8, TestCards.filter to 8, TestCards.prism to 8, TestCards.blueNote to 8),
            mapOf("Ember Signet" to 1, "Ember Shard" to 2, "Filter Stone" to 1, "Ember Prism" to 1, "Blue Note" to 2))
        plays(alice, "Ember Signet", "Ember Shard")
        alice.playFromHand("Blue Note", this)
        waitUntil("the Note cast through the chain by Autotap", along = listOf(bob)) { alice.tappedCount("Ember Signet") == 1 && alice.tappedCount("Ember Shard") == 1 && alice.inOwnMain() && alice.state.stack.isEmpty() }
        assertEquals(1, alice.state.player(alice.me).manaPool.size, "the Signet's {R} left over")
        plays(alice, "Ember Shard", "Filter Stone")
        alice.playFromHand("Blue Note", this)
        waitUntil("the Note cast through the filter by Autotap", along = listOf(bob)) { alice.tappedCount("Filter Stone") == 1 && alice.inOwnMain() && alice.state.stack.isEmpty() }
    }

    @Test fun triggeredManaPays() {
        start(deck(TestCards.mountain to 14, TestCards.boost to 13, TestCards.twoPence to 13), mapOf("Mountain" to 1, "Mountain Hymn" to 1, "Two Pence" to 1))
        plays(alice, "Mountain", "Mountain Hymn")
        alice.playFromHand("Two Pence", this)
        waitUntil("{2} from one Mountain", along = listOf(bob)) { alice.tappedCount("Mountain") == 1 && alice.inOwnMain() && alice.state.stack.isEmpty() }
        assertTrue(alice.state.player(alice.me).manaPool.isEmpty())
    }

    // STK-059, STK-049, STK-168, CR 605.3a, 118.12 (spec §4, §6.8): a payment during resolution takes every mana ability, picked on the table (owner
    // playtest 2026-11-09): Autotap's source taken out, an Ancient Tomb style one fills in, whose extra mana floats; then the pool pays;
    // then a Signet picked is fed by a Shard
    @Test fun aPaymentDuringResolutionTakesEveryManaAbility() {
        start(deck(TestCards.tollkeeper to 14, TestCards.tomb to 8, TestCards.signet to 8, TestCards.shard to 10),
            mapOf("Ember Tollkeeper" to 3, "Tomb Stone" to 1, "Ember Signet" to 1, "Ember Shard" to 1))
        plays(alice, "Ember Shard", "Tomb Stone", "Ember Signet")
        fun tollAsked() = waitUntil("Alice asked to pay {1}: ${alice.screen()}", along = listOf(bob)) {
            alice.state.pending?.decision is arcanum.engine.decision.Decision.May && alice.shows(hasText("Pay {1}"))
        }
        alice.playFromHand("Ember Tollkeeper", this)
        tollAsked()
        waitUntil("Autotap's Shard outlined on the table: ${alice.screen()}") { "source" in alice.marks("Ember Shard") }
        alice.battlefieldCard("Ember Shard").performClick()
        waitUntil("the Shard out, the Tomb filled in: ${alice.screen()}") {
            "source" in alice.marks("Tomb Stone") && "source" !in alice.marks("Ember Shard")
        }
        alice.text("Pay").performClick()
        waitUntil("the Tomb paid, its other mana floats", along = listOf(bob)) {
            alice.state.stack.isEmpty() && alice.state.pending == null && alice.tappedCount("Tomb Stone") == 1 && alice.state.player(alice.me).manaPool.size == 1
        }
        assertEquals(18, alice.state.player(alice.me).life)
        alice.playFromHand("Ember Tollkeeper", this)
        tollAsked()
        alice.text("Pay").performClick()
        waitUntil("the pool paid", along = listOf(bob)) { alice.state.stack.isEmpty() && alice.state.pending == null && alice.state.player(alice.me).manaPool.isEmpty() }
        assertEquals(0, alice.tappedCount("Ember Shard"), "the pool first")
        alice.playFromHand("Ember Tollkeeper", this)
        tollAsked()
        alice.battlefieldCard("Ember Signet").performClick()
        waitUntil("the Signet picked, the Shard feeding it: ${alice.screen()}") {
            "source" in alice.marks("Ember Signet") && "source" in alice.marks("Ember Shard")
        }
        alice.text("Pay").performClick()
        waitUntil("the chain paid, one mana left over", along = listOf(bob)) {
            alice.state.stack.isEmpty() && alice.state.pending == null && alice.tappedCount("Ember Signet") == 1 && alice.state.player(alice.me).manaPool.size == 1
        }
    }

    // STK-024, STK-158 (spec §4, §6.9): partial override: a picked source stays and Autotap fills in the rest; one taken out isn't used again; picking
    // everything overrides completely
    @Test fun aPickedSourceStaysAndAutotapFillsInTheRest() {
        start(deck(TestCards.brood to 8, TestCards.shard to 11, TestCards.emberStone to 11, TestCards.sprite to 10), mapOf("Ember Brood" to 1, "Ember Shard" to 1, "Ember Stone" to 1, "Ember Sprite" to 1))
        plays(alice, "Ember Shard", "Ember Stone", "Ember Sprite")
        alice.playFromHand("Ember Brood", this)
        waitUntil("the Brood's panel") { alice.shows(hasContentDescription("Extra Offspring {2}")) }
        alice.node(hasContentDescription("Extra Offspring {2}")).performClick()
        waitUntil("Autotap's two sources chosen: ${alice.payment()}") { alice.payment()?.startsWith("Payment: Paid with ") == true }
        val first = alice.payment()!!.removePrefix("Payment: Paid with ").split(", ")
        assertEquals(setOf("Ember Shard", "Ember Stone"), first.toSet(), "lands and artifacts before creatures")
        alice.onTable("Ember Sprite")
        waitUntil("the Sprite picked, one other filled in: ${alice.payment()}") { alice.payment()?.contains("Ember Sprite") == true && alice.payment()!!.split(", ").size == 2 }
        val taken = if ("Ember Shard" in alice.payment()!!) "Ember Shard" else "Ember Stone"
        val out = if (taken == "Ember Shard") "Ember Stone" else "Ember Shard"
        alice.onTable(taken)
        waitUntil("the other fills in: ${alice.payment()}") { alice.payment()?.contains(out) == true && alice.payment()?.contains("Ember Sprite") == true }
        // Taking the rest out: greyed, says what is missing
        alice.onTable(out)
        waitUntil("Cast greyed with what is missing: ${alice.screen()}") { alice.shows(hasContentDescription("Not paid: Not enough to pay {2}", substring = true)) }
        // A complete override: picking everything
        alice.onTable(out)
        waitUntil("paid by the two picks: ${alice.payment()}") { alice.payment()?.contains(out) == true && alice.payment()?.contains("Ember Sprite") == true && !alice.shows(hasContentDescription("Not paid: ", substring = true)) }
        alice.tapCast()
        waitUntil("the Brood and its copy", along = listOf(bob)) { alice.field("Ember Brood").size == 2 && alice.inOwnMain() }
        assertEquals(1, alice.tappedCount(out))
        assertEquals(1, alice.tappedCount("Ember Sprite"))
    }

    // STK-024, STK-163 (spec §4, §6.9): when the cost changes the picks stay and Autotap's are worked out again (kicker turned on in the panel)
    @Test fun whenTheCostChangesPicksStayAndAutotapsAreWorkedOutAgain() {
        start(deck(TestCards.clan to 10, TestCards.shard to 10, TestCards.emberStone to 10, TestCards.sprite to 10), mapOf("Ember Clan" to 1, "Ember Shard" to 1, "Ember Stone" to 1, "Ember Sprite" to 1))
        plays(alice, "Ember Shard", "Ember Stone", "Ember Sprite")
        alice.playFromHand("Ember Clan", this)
        waitUntil("the Clan's panel: ${alice.screen()}") { alice.shows(hasContentDescription("Extra Kicker {1}")) }
        waitUntil("one source: ${alice.payment()}") { alice.payment()?.startsWith("Payment: Paid with ") == true }
        alice.onTable("Ember Sprite")
        waitUntil("the Sprite picked: ${alice.payment()}") { alice.payment() == "Payment: Paid with Ember Sprite" }
        alice.node(hasContentDescription("Extra Kicker {1}")).performClick()
        waitUntil("{2}: the pick stays, Autotap adds one: ${alice.payment()}") { alice.payment()?.contains("Ember Sprite") == true && alice.payment()!!.split(", ").size == 2 }
    }

    // STK-024, STK-155 (spec §6.9): with Autotap off the panel opens after the targets, and only what you pick pays
    // TBL-117, STK-024, STK-155 (spec §4, §6.14): a cast asking only targets goes out at once after its last target: floated mana pays it, not the
    // sources Autotap would take; with Autotap off the panel opens after the targets
    @Test fun aCastAskingOnlyTargetsGoesOutAtOnceAndFloatedManaPaysIt() {
        start(deck(TestCards.spark to 13, TestCards.shard to 13, TestCards.mountain to 14), mapOf("Storm Spark" to 1, "Ember Shard" to 1, "Mountain" to 1))
        plays(alice, "Mountain", "Ember Shard")
        alice.battlefieldCard("Ember Shard").performClick()
        waitUntil("the Shard's mana floats") { alice.state.player(alice.me).manaPool.size == 1 }
        alice.playFromHand("Storm Spark", this)
        waitUntil("the target bar") { alice.choosingTargets() }
        alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
        waitUntil("the Spark paid and resolved", along = listOf(bob)) { alice.state.stack.isEmpty() && alice.inOwnMain() && alice.state.player(bob.me).life == 17 }
        assertEquals(0, alice.tappedCount("Mountain"), "floated mana paid it instead of the Mountain")
    }

    @Test fun withAutotapOffThePanelOpensAfterTheTargets() {
        start(deck(TestCards.spark to 20, TestCards.mountain to 20), mapOf("Storm Spark" to 1, "Mountain" to 1), aliceSettings = PlaySettings(autotap = false))
        plays(alice, "Mountain")
        alice.playFromHand("Storm Spark", this)
        waitUntil("the target bar: ${alice.screen()}") { alice.choosingTargets() }
        alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
        waitUntil("the panel after the targets: ${alice.screen()}") { alice.shows(hasContentDescription("Not paid: Still owed {R}: produce the mana on the board.")) }
        assertTrue(alice.state.stack.isEmpty(), "nothing sent")
        alice.onTable("Mountain")
        waitUntil("paid") { alice.payment() == "Payment: Paid with Mountain" }
        alice.tapCast()
        waitUntil("resolved", along = listOf(bob)) { alice.state.player(bob.me).life == 17 && alice.inOwnMain() }
    }

    // STK-024, STK-154 (spec §6.10): Autotap prefers damage-free sources; a pain source only when needed
    @Test fun autotapPrefersDamageFreeSourcesAndAPainSourceOnlyWhenNeeded() {
        start(deck(TestCards.painStone to 14, TestCards.shard to 13, TestCards.engineRock to 13), mapOf("Pain Stone" to 1, "Ember Shard" to 1, "Ember Engine" to 1))
        plays(alice, "Pain Stone", "Ember Shard", "Ember Engine")
        val life = alice.state.player(alice.me).life
        activatesEngine(null) { alice.tappedCount("Ember Shard") == 1 && alice.tappedCount("Pain Stone") == 0 }
        assertEquals(life + 1, alice.state.player(alice.me).life, "no damage")
        activatesEngine(null) { alice.tappedCount("Pain Stone") == 1 }
    }

    // STK-154, ZON-101 (owner, 2026-11-22): Autotap keeps options open: with a blue card in hand the raised {1} card outlines the
    // Ember Shard, not the Blue Shard the plain order takes first, and its cast leaves the Blue Shard untapped for the Blue Note
    @Test fun autotapKeepsTheOnlyBlueSourceOpenForABlueCardInHand() {
        start(deck(TestCards.blueShard to 10, TestCards.shard to 10, TestCards.onePence to 10, TestCards.blueNote to 10),
            mapOf("Blue Shard" to 1, "Ember Shard" to 1, "One Pence" to 1, "Blue Note" to 1))
        plays(alice, "Blue Shard", "Ember Shard")
        alice.handCard("One Pence").performClick()
        waitUntil("the Ember Shard outlined, the Blue Shard not: ${alice.screen()}") {
            alice.raisedInHand() == "One Pence" && "source" in alice.marks("Ember Shard") && "source" !in alice.marks("Blue Shard")
        }
        alice.handCard("One Pence").performClick()
        waitUntil("the Pence resolved, paid by the Ember Shard", along = listOf(bob)) {
            alice.tappedCount("Ember Shard") == 1 && alice.inOwnMain() && alice.state.stack.isEmpty() && alice.engine { device.session.pending.isEmpty() }
        }
        assertEquals(0, alice.tappedCount("Blue Shard"), "the Blue Shard stays for the Blue Note")
        alice.playFromHand("Blue Note", this)
        waitUntil("the Blue Note paid by the Blue Shard", along = listOf(bob)) { alice.tappedCount("Blue Shard") == 1 && alice.inOwnMain() && alice.state.stack.isEmpty() }
    }

    // STK-024, STK-154, STK-059, STK-165, TRN-065, TRN-137, HIS-084, HIS-200, CR 605.3a, 704.3, 704.5a (spec §5, §6.10): a lethal source only when it's the only way: the cast finishes, the
    // game ends when priority would next come, and Undo reaches back from there
    @Test fun aLethalSourceOnlyWhenItIsTheOnlyWayThenUndoReachesBack() {
        start(deck(TestCards.doom to 20, TestCards.spark to 20), mapOf("Doom Stone" to 1, "Storm Spark" to 1))
        plays(alice, "Doom Stone")
        alice.playFromHand("Storm Spark", this)
        waitUntil("the target bar") { alice.choosingTargets() }
        alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
        waitUntil("the game over on Alice's table: ${alice.screen()}", along = listOf(bob)) { alice.showsText("You lost") }
        assertTrue(alice.state.player(alice.me).life <= 0)
        alice.tap("Undo")
        waitUntil("Undo back from the ending: ${alice.screen()}", along = listOf(bob)) {
            !alice.showsText("You lost") && alice.state.player(alice.me).life == 20
        }
    }

    // STK-024, TBL-117, TBL-170 (spec §1.3, §6.11): a way exists but Autotap finds none: the panel opens and you pay by hand
    @Test fun aWayAutotapDoesNotFindOpensThePanel() {
        start(deck(TestCards.shard to 14, TestCards.xStone to 13, TestCards.blueNote to 13), mapOf("Ember Shard" to 1, "Measure Stone" to 1, "Blue Note" to 1))
        plays(alice, "Ember Shard", "Measure Stone")
        alice.playFromHand("Blue Note", this)
        waitUntil("the panel: ${alice.screen()}") { alice.shows(hasContentDescription("Not paid: ", substring = true)) }
        alice.onTable("Measure Stone")
        waitUntil("the Stone picked") { alice.payment()?.contains("Measure Stone") == true }
        alice.onTable("Ember Shard")
        waitUntil("paid by hand: ${alice.screen()}") { !alice.shows(hasContentDescription("Not paid: ", substring = true)) }
        alice.tapCast()
        waitUntil("the Note resolved", along = listOf(bob)) { alice.tappedCount("Measure Stone") == 1 && alice.tappedCount("Ember Shard") == 1 && alice.inOwnMain() && alice.state.stack.isEmpty() }
    }

    // STK-059, STK-167, CR 601.2g, 601.2h (spec §1, §6.12): a land tapped for mana is then sacrificed as the cost: one Mountain pays "{R}, sacrifice a land"
    @Test fun aLandTappedForManaIsThenSacrificedAsTheCost() {
        start(deck(TestCards.mountain to 20, TestCards.landEater to 20), mapOf("Mountain" to 1, "Land Eater" to 1))
        plays(alice, "Mountain")
        alice.playFromHand("Land Eater", this)
        waitUntil("the Land Eater resolved, the Mountain gone: ${alice.screen()}", along = listOf(bob)) {
            alice.field("Mountain").isEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
    }

    // STK-059, STK-167, CR 601.2g, 601.2h (spec §1, §6.12): the creature the cost taps doesn't also tap for mana: Autotap takes the other one
    @Test fun autotapAvoidsTheCreatureTheCostTaps() {
        start(deck(TestCards.sprite to 13, TestCards.whisp to 13, TestCards.tapPact to 14), mapOf("Ember Sprite" to 1, "Ember Whisp" to 1, "Tap Pact" to 1))
        plays(alice, "Ember Sprite", "Ember Whisp")
        alice.playFromHand("Tap Pact", this)
        waitUntil("the creature to tap asked: ${alice.screen()}") { alice.shows(hasContentDescription("Choose on the table")) }
        alice.battlefieldCard("Ember Sprite").performClick()
        waitUntil("the Pact paid with the other creature", along = listOf(bob)) {
            alice.tappedCount("Ember Sprite") == 1 && alice.tappedCount("Ember Whisp") == 1 && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
    }

    // STK-059, STK-167, CR 601.2g, 601.2h, 119.4 (spec §1, §6.12): a pain source's damage comes before a paid-life cost: at 20 life they combine
    @Test fun aPainSourceAndAPaidLifeCostCombine() {
        start(deck(TestCards.painStone to 20, TestCards.bloodPact to 20), mapOf("Pain Stone" to 1, "Blood Pact" to 1))
        plays(alice, "Pain Stone")
        alice.playFromHand("Blood Pact", this)
        waitUntil("the Pact resolved", along = listOf(bob)) { alice.state.stack.isEmpty() && alice.inOwnMain() && alice.state.player(alice.me).life == 17 }
    }

    // STK-059, STK-167, CR 601.2g, 601.2h (spec §1, §6.12): a creature sacrificed for mana can't also be sacrificed for the cost: two creatures do both
    @Test fun aCreatureSacrificedForManaIsNotAlsoTheCost() {
        start(deck(TestCards.bloodAltar to 10, TestCards.pup to 10, TestCards.ashHound to 10, TestCards.offering to 10), mapOf("Blood Altar" to 1, "Ash Pup" to 1, "Ash Hound" to 1, "Altar Offering" to 1))
        plays(alice, "Blood Altar", "Ash Pup", "Ash Hound")
        alice.playFromHand("Altar Offering", this)
        waitUntil("the creature to sacrifice asked: ${alice.screen()}") { alice.shows(hasContentDescription("Choose on the table")) }
        alice.battlefieldCard("Ash Pup").performClick()
        waitUntil("both creatures gone, the Offering resolved", along = listOf(bob)) {
            alice.field("Ash Pup").isEmpty() && alice.field("Ash Hound").isEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
    }

    // STK-047, STK-149, STK-059, STK-167, CR 601.2c, 601.2h (spec §3): a cost's choice of objects is narrowed by the payment: the Sprite, the only mana, can't be tapped for the cost
    @Test fun aCostsChoiceOfObjectsIsNarrowedByThePayment() {
        start(deck(TestCards.sprite to 13, TestCards.pup to 13, TestCards.tapPact to 14), mapOf("Ember Sprite" to 1, "Ash Pup" to 1, "Tap Pact" to 1))
        plays(alice, "Ember Sprite", "Ash Pup")
        alice.playFromHand("Tap Pact", this)
        waitUntil("the creature to tap asked, the Pup glowing: ${alice.screen()}") { alice.shows(hasContentDescription("Choose on the table")) && "target" in alice.marks("Ash Pup") }
        assertFalse("target" in alice.marks("Ember Sprite"), "the Sprite is the only mana")
        alice.battlefieldCard("Ember Sprite").performClick()
        run(skip = java.time.Duration.ofMillis(300))
        assertTrue(alice.shows(hasContentDescription("Choose on the table")), "it shakes, still choosing")
        alice.battlefieldCard("Ash Pup").performClick()
        waitUntil("the Pact paid by the Sprite", along = listOf(bob)) {
            alice.tappedCount("Ember Sprite") == 1 && alice.tappedCount("Ash Pup") == 1 && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
    }

    // STK-059, STK-167, CR 601.2g, 601.2h (spec §1): a mana ability doesn't sacrifice the creature the cost taps: Autotap's suggestion takes the other one
    @Test fun autotapDoesNotSacrificeTheCreatureTheCostTaps() {
        start(deck(TestCards.bloodAltar to 10, TestCards.pup to 10, TestCards.ashHound to 10, TestCards.oneTap to 10), mapOf("Blood Altar" to 1, "Ash Pup" to 1, "Ash Hound" to 1, "One Tap" to 1))
        plays(alice, "Blood Altar", "Ash Pup", "Ash Hound")
        alice.playFromHand("One Tap", this)
        waitUntil("the creature to tap asked: ${alice.screen()}") { alice.shows(hasContentDescription("Choose on the table")) }
        alice.battlefieldCard("Ash Pup").performClick()
        waitUntil("the Hound gone, the Pup tapped", along = listOf(bob)) {
            alice.field("Ash Hound").isEmpty() && alice.tappedCount("Ash Pup") == 1 && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
    }

    // STK-059, STK-166, CR 605.1b, 605.3b, 605.4a (spec §1): triggered mana of a chosen colour: one Mountain with the Aura pays {R}{U}, Autotap saying the colour; nothing goes on the Stack
    @Test fun aTriggeredManaAbilityOfAnyColourPaysAtOnce() {
        start(deck(TestCards.mountain to 14, TestCards.bounty to 13, TestCards.redBlue to 13), mapOf("Mountain" to 1, "Ember Bounty" to 1, "Red Blue" to 1))
        plays(alice, "Mountain")
        alice.playFromHand("Ember Bounty", this)
        waitUntil("the Aura's target") { alice.choosingTargets() }
        alice.battlefieldCard("Mountain").performClick()
        waitUntil("the Aura on the Mountain", along = listOf(bob)) { alice.field("Ember Bounty").isNotEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() } }
        alice.playFromHand("Red Blue", this)
        waitUntil("the spell paid by one Mountain", along = listOf(bob)) { alice.tappedCount("Mountain") == 1 && alice.state.stack.isEmpty() && alice.inOwnMain() }
        assertTrue(alice.state.player(alice.me).manaPool.isEmpty())
    }

    // TBL-122, TBL-153, TBL-124, TBL-160 (owner, 2026-11-09): a card with two or more activated abilities (a mana ability counts) opens its chips
    // even with only one usable now, the other greyed with why (TBL-123: with two lands, not enough mana for {5}), activating nothing; a
    // source with one ability stays one tap
    @Test fun aCardWithTwoAbilitiesOpensItsChipsEvenWithOneUsableAndOneAbilityStaysOneTap() {
        start(deck(TestCards.cairn to 20, TestCards.shard to 20), mapOf("Ember Cairn" to 1, "Ember Shard" to 1))
        plays(alice, "Ember Cairn", "Ember Shard")
        alice.battlefieldCard("Ember Shard").performClick()
        waitUntil("the Shard's one ability at one tap, no chips") { alice.state.player(alice.me).manaPool.size == 1 && alice.tappedCount("Ember Shard") == 1 }
        alice.battlefieldCard("Ember Cairn").performClick()
        val add = hasContentDescription("{T}: Add {R}.")
        val greyed = hasContentDescription("{5}: You gain 1 life. (Not enough mana.)")
        waitUntil("both chips: ${alice.screen()}") { alice.shows(add) && alice.shows(greyed and isNotEnabled()) }
        assertEquals(0, alice.tappedCount("Ember Cairn"), "the tap only opened them")
        val life = alice.state.player(alice.me).life
        alice.node(greyed).performClick()
        run(skip = java.time.Duration.ofMillis(300))
        assertEquals(life, alice.state.player(alice.me).life, "a greyed chip activates nothing")
        assertTrue(alice.shows(add), "the chips stay")
        alice.node(add).performClick()
        waitUntil("the mana chip activated") { alice.state.player(alice.me).manaPool.size == 2 && alice.tappedCount("Ember Cairn") == 1 && !alice.shows(add) }
    }

    // TBL-123, TBL-160 (prod faults BQHYNK, YNLNTX, 2026-11-29: Professor Dellian Fel's −3 said the catch-all): a planeswalker with 2
    // loyalty opens its chips, its [−3] greyed saying "Not enough loyalty." (CR 606.6), not the catch-all; its [+1] is usable
    @Test fun aLoyaltyAbilityItCantPayIsGreyedWithNotEnoughLoyalty() {
        start(deck(TestCards.professor to 40), mapOf("Ember Professor" to 1))
        plays(alice, "Ember Professor")
        alice.battlefieldCard("Ember Professor").performClick()
        val plus = hasContentDescription("[+1]: You gain 1 life.")
        val minus = hasContentDescription("[−3]: Destroy target creature. (Not enough loyalty.)")
        waitUntil("both chips, the −3 greyed with its reason: ${alice.screen()}") { alice.shows(plus) && alice.shows(minus and isNotEnabled()) }
        assertFalse(alice.shows(hasContentDescription(org.asyncttwiz.android.CHIP_CATCH_ALL, substring = true)), "no catch-all: ${alice.screen()}")
    }

    // TBL-123, TBL-160 (problem report S9FE4U: Reckoner Bankbuster's draw ability with no charge counters said the catch-all), CR 602.2b: an
    // artifact whose ability removes a charge counter it doesn't have opens its chips (an Ember Geode out for its {2}), that one greyed saying
    // its cost can't be paid
    @Test fun anAbilityWithoutItsCounterIsGreyedWithItsCostCantBePaid() {
        start(deck(TestCards.coffer to 20, TestCards.geode to 20), mapOf("Ember Coffer" to 1, "Ember Geode" to 1))
        plays(alice, "Ember Geode", "Ember Coffer")
        alice.battlefieldCard("Ember Coffer").performClick()
        val life = hasContentDescription("{T}: You gain 1 life.")
        val draw = hasContentDescription("{2}, {T}, Remove a charge counter from this artifact: Draw a card. (Its cost can't be paid now.)")
        waitUntil("both chips, the draw greyed with its reason: ${alice.screen()}") { alice.shows(life) && alice.shows(draw and isNotEnabled()) }
        assertFalse(alice.shows(hasContentDescription(org.asyncttwiz.android.CHIP_CATCH_ALL, substring = true)), "no catch-all: ${alice.screen()}")
    }

    // TBL-124, TBL-157 (owner, 2026-11-12: chips said only "Mana ability"): a dual land's two mana abilities, given by its land types (CR
    // 305.6) with no printed text, read as the mana they make; no chip says "Mana ability"
    @Test fun aDualLandsChipsNameTheManaTheyMake() {
        start(deck(TestCards.ridge to 40), mapOf("Ember Ridge" to 1))
        plays(alice, "Ember Ridge")
        alice.battlefieldCard("Ember Ridge").performClick()
        val red = hasContentDescription("{T}: Add {R}.")
        val green = hasContentDescription("{T}: Add {G}.")
        waitUntil("both chips: ${alice.screen()}") { alice.shows(red) && alice.shows(green) }
        assertFalse(alice.shows(hasContentDescription("Mana ability", substring = true)), alice.screen())
        alice.node(green).performClick()
        waitUntil("the green chip activated") { alice.state.player(alice.me).manaPool.size == 1 && alice.tappedCount("Ember Ridge") == 1 }
    }

    // TBL-122, TBL-154, TBL-124, STK-024, STK-158 (owner, 2026-11-09): during a payment a tap on a source with two abilities still only picks it
    @Test fun duringAPaymentATapPicksTheSourceWithoutItsChips() {
        start(deck(TestCards.cairn to 20, TestCards.redFlash to 20), mapOf("Ember Cairn" to 1, "Red Flash" to 1), aliceSettings = PlaySettings(autotap = false))
        plays(alice, "Ember Cairn")
        alice.playFromHand("Red Flash", this)
        waitUntil("the panel: ${alice.screen()}") { alice.shows(hasContentDescription("Not paid: Still owed {R}: produce the mana on the board.")) }
        alice.onTable("Ember Cairn")
        waitUntil("paid") { alice.payment() == "Payment: Paid with Ember Cairn" }
        assertFalse(alice.shows(hasContentDescription("{T}: Add {R}.")), "no chips")
        alice.tapCast()
        waitUntil("the Flash resolved", along = listOf(bob)) { alice.state.stack.isEmpty() && alice.inOwnMain() }
    }

    // TBL-124, TBL-162, TBL-161, TBL-123 (owner playtest 2026-11-10): a tap on the other player's permanent whose abilities you may not activate
    // shows none of them (no chips, no menu), and no chips while targets are picked, on your own permanents or theirs
    @Test fun noAbilityChipsWhileTargetingOrOnTheOtherPlayersPermanents() {
        start(deck(TestCards.cairn to 20, TestCards.flick to 20), mapOf("Ember Cairn" to 1, "Ember Flick" to 1),
            bobDeck = deck(TestCards.cairn to 40), bobHolds = mapOf("Ember Cairn" to 1), bobStarts = true)
        plays(bob, "Ember Cairn")
        endsTurn(bob)
        waitUntil("Alice's Main 1", along = listOf(bob)) {
            // Her phone stops where Bob's assumed her passes in his turn: she passes on
            if (alice.status is org.asyncttwiz.protocol.game.GameDevice.Status.Stopped) alice.once { alice.stepArrow()?.let(alice::tap) }
            alice.inOwnMain()
        }
        plays(alice, "Ember Cairn")
        val add = hasContentDescription("{T}: Add {R}.")
        alice.battlefieldCard("Ember Cairn", owner = bob).performClick()
        run(skip = java.time.Duration.ofMillis(300))
        assertFalse(alice.shows(add), "no chips on Bob's Cairn")
        alice.playFromHand("Ember Flick", this)
        waitUntil("Ember Flick asking for its target") { alice.shows(hasContentDescription("Choose targets")) }
        alice.battlefieldCard("Ember Cairn").performClick()
        run(skip = java.time.Duration.ofMillis(300))
        assertFalse(alice.shows(add), "no chips on her own Cairn while targets are picked")
        alice.battlefieldCard("Ember Cairn", owner = bob).performClick()
        run(skip = java.time.Duration.ofMillis(300))
        assertFalse(alice.shows(add), "none on Bob's either")
        assertEquals(0, alice.tappedCount("Ember Cairn"), "nothing activated")
    }

    private fun E2ePlayer.shardStack(n: Int) = hasContentDescription("Ember Shard, owner $name,", substring = true) and hasContentDescription("stack of $n", substring = true)

    // STK-024, STK-156, TBL-053, TBL-178 (owner, 2026-11-09): a spell with convoke always opens the panel, also with Autotap on, and goes out only
    // with Cast; what pays it, Autotap's picks too, lies in its own pile to the right of its stack
    @Test fun aConvokeSpellAlwaysOpensThePanelAndWhatPaysItLiesInItsOwnPile() {
        start(deck(TestCards.shard to 20, TestCards.rally to 20), mapOf("Ember Shard" to 4, "Ember Rally" to 1))
        plays(alice, "Ember Shard", "Ember Shard", "Ember Shard", "Ember Shard")
        waitUntil("the four Shards in one stack") { alice.shows(alice.shardStack(4)) }
        assertTrue(alice.shown.settings.autotap, "Autotap on")
        alice.playFromHand("Ember Rally", this)
        waitUntil("the panel opens: ${alice.screen()}") { alice.showsControl("Hide cast panel") }
        assertTrue(alice.engine { device.session.pending.isEmpty() } && alice.state.stack.isEmpty(), "nothing sent")
        waitUntil("Autotap's three in their own pile, one left: ${alice.screen()}") { alice.shows(alice.shardStack(3)) && !alice.shows(alice.shardStack(4)) }
        alice.tapCast()
        waitUntil("the Rally resolved, the three tapped", along = listOf(bob)) { alice.tappedCount("Ember Shard") == 3 && alice.state.stack.isEmpty() && alice.inOwnMain() }
        waitUntil("the stack whole again") { alice.shows(alice.shardStack(4)) }
    }

    // STK-024, STK-156, STK-158, TBL-130, TBL-163 (owner, 2026-11-09): in any payment a picked card moves into its own pile: picked by hand from a stack it
    // leaves, a tap on it there takes it out and back; a partial override with Autotap on moves the same way
    @Test fun aPickedSourceMovesIntoItsOwnPileAndATapTakesItBack() {
        start(deck(TestCards.shard to 20, TestCards.redFlash to 20), mapOf("Ember Shard" to 3, "Red Flash" to 1), aliceSettings = PlaySettings(autotap = false))
        plays(alice, "Ember Shard", "Ember Shard", "Ember Shard")
        waitUntil("the three Shards in one stack") { alice.shows(alice.shardStack(3)) }
        alice.playFromHand("Red Flash", this)
        waitUntil("the panel: ${alice.screen()}") { alice.shows(hasContentDescription("Not paid: Still owed {R}: produce the mana on the board.")) }
        alice.tap("Hide cast panel")
        waitUntil("the panel hidden") { alice.showsControl("Show cast panel") }
        alice.node(alice.shardStack(3)).performClick()
        val picked = SemanticsMatcher("what pays") { "source" in it.config.getOrElse(TableMarks) { emptySet() } }
        waitUntil("the one picked in its own pile: ${alice.screen()}") { alice.shows(alice.shardStack(2)) && alice.shows(picked) }
        alice.node(picked).performClick()
        waitUntil("taken out, back in its stack: ${alice.screen()}") { alice.shows(alice.shardStack(3)) && !alice.shows(picked) }
        alice.node(alice.shardStack(3)).performClick()
        waitUntil("picked again") { alice.shows(alice.shardStack(2)) }
        alice.tap("Show cast panel")
        waitUntil("paid") { alice.payment() == "Payment: Paid with Ember Shard" }
        alice.tapCast()
        waitUntil("the Flash resolved", along = listOf(bob)) { alice.state.stack.isEmpty() && alice.inOwnMain() && alice.tappedCount("Ember Shard") == 1 }
    }

    // STK-024 (owner, 2026-11-09): a spell with no convoke goes out paid at once with Autotap on, as before
    @Test fun aSpellWithoutConvokeStillGoesOutAtOnceWithAutotap() {
        start(deck(TestCards.shard to 20, TestCards.redFlash to 20), mapOf("Ember Shard" to 1, "Red Flash" to 1))
        plays(alice, "Ember Shard")
        alice.playFromHand("Red Flash", this)
        waitUntil("the Flash cast without a panel", along = listOf(bob)) { alice.tappedCount("Ember Shard") == 1 && alice.state.stack.isEmpty() && alice.inOwnMain() }
    }

    // TBL-122, TBL-154, STK-025, STK-169, CR 605.3a (spec §6.12): during a cast non-mana abilities are refused: they shake, nothing happens
    @Test fun nonManaAbilitiesAreRefusedDuringACast() {
        start(deck(TestCards.engineRock to 10, TestCards.brood to 10, TestCards.shard to 10, TestCards.emberStone to 10), mapOf("Ember Engine" to 1, "Ember Brood" to 1, "Ember Shard" to 1, "Ember Stone" to 1))
        plays(alice, "Ember Shard", "Ember Stone", "Ember Engine")
        alice.playFromHand("Ember Brood", this)
        waitUntil("the Brood's panel") { alice.shows(hasContentDescription("Extra Offspring {2}")) }
        val life = alice.state.player(alice.me).life
        alice.tap("Hide cast panel")
        waitUntil("the panel hidden") { alice.showsControl("Show cast panel") }
        alice.battlefieldCard("Ember Engine").performClick()
        run(skip = java.time.Duration.ofMillis(300))
        // A row of its menu, if it shows one, does nothing either
        if (alice.showsText("{1}: You gain 1 life.", substring = true)) alice.text("{1}: You gain 1 life.", substring = true).performClick()
        run(skip = java.time.Duration.ofMillis(300))
        assertEquals(life, alice.state.player(alice.me).life, "nothing activated")
        assertTrue(alice.state.stack.isEmpty(), "nothing on the Stack")
        assertTrue(alice.engine { device.session.pending.isEmpty() }, "nothing sent")
        assertTrue(alice.showsControl("Show cast panel"), "the cast stays open: ${alice.screen()}")
    }

    // TRN-070, TBL-117 (spec §6.13): Quick mode doesn't pass your window while a card is castable only through a pain source
    @Test fun quickModeStopsForACardCastableOnlyThroughAPainSource() {
        start(deck(TestCards.painStone to 20, TestCards.redFlash to 20), mapOf("Pain Stone" to 1, "Red Flash" to 1), bobDeck = deck(TestCards.mountain to 40))
        plays(alice, "Pain Stone")
        endsTurn(alice)
        waitUntil("Bob's turn: Alice stops at a window: ${alice.screen()}", along = listOf(bob)) {
            alice.state.turn.active == bob.me && alice.state.priority.holder == alice.me && alice.current() && alice.settled(this)
        }
        val step = alice.state.turn.step
        repeat(3) { run(skip = java.time.Duration.ofMillis(500)) }
        assertEquals(step, alice.state.turn.step, "her device didn't pass it")
    }

    /** Bob's sorcery on the Stack in his Main 1, Alice holding an instant castable only after she floats: a tapped creature is what makes it cheap
     * enough, and tapping her Sprite is what would. Her device passes or stops by [mode]. */
    private fun bobCastsWhileAliceCouldOnlyAfterFloating(mode: ResponseMode) {
        startGame(deck(TestCards.sprite to 20, TestCards.tappedFlash to 20), deck(TestCards.mountain to 20, TestCards.study to 20), aliceSettings = PlaySettings(mode = mode),
            deal = { a, b -> "Ember Sprite" in hand(a) && "Tapped Flash" in hand(a) && "Ember Reading" in hand(b) })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        // In Control her own upkeep and draw are hers to pass
        waitUntil("Alice's Main 1", along = listOf(bob)) { if (!alice.inOwnMain() && mode == ResponseMode.FullControl) alice.playAlong(); alice.inOwnMain() }
        alice.playFromHand("Ember Sprite", this)
        waitUntil("the Sprite on her battlefield", along = listOf(bob)) {
            if (mode == ResponseMode.FullControl && alice.state.stack.isNotEmpty()) alice.playAlong()
            alice.field("Ember Sprite").isNotEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        endsTurn(alice)
        if (mode == ResponseMode.FullControl) return
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        bob.playFromHand("Ember Reading", this)
    }

    // Spec §9 (owner's decision): a spell castable only after floating first doesn't stop Quick mode: the spell resolves without Alice
    @Test fun quickPassesAWindowWhereASpellIsCastableOnlyAfterFloating() {
        bobCastsWhileAliceCouldOnlyAfterFloating(ResponseMode.AutoSkip)
        waitUntil("Bob's Study resolved, Alice's device passing") { bob.inOwnMain() && bob.state.stack.isEmpty() && bob.state.player(bob.me).library.size < 32 }
    }

    // Spec §9: Normal stops at the other player's spell whatever she can cast then (reported to the owner: what the spec asked to check)
    @Test fun normalStopsThereAndTheFlashCanBeCastAfterFloating() {
        bobCastsWhileAliceCouldOnlyAfterFloating(ResponseMode.Normal)
        waitUntil("Alice stops at Bob's spell: ${alice.screen()}") { alice.state.stack.isNotEmpty() && alice.state.priority.holder == alice.me && alice.current() }
        alice.battlefieldCard("Ember Sprite").performClick()
        waitUntil("her Sprite tapped, the mana floating: ${alice.screen()}") { alice.tappedCount("Ember Sprite") == 1 && alice.state.player(alice.me).manaPool.size == 1 }
        alice.playFromHand("Tapped Flash", this)
        waitUntil("the Flash's target bar") { alice.choosingTargets() }
    }

    // Spec §9: Control stops at every window of Bob's turn, so she can float there
    @Test fun controlStopsThere() {
        bobCastsWhileAliceCouldOnlyAfterFloating(ResponseMode.FullControl)
        waitUntil("Alice stops in Bob's turn: ${alice.screen()}") { alice.state.turn.active == bob.me && alice.state.priority.holder == alice.me && alice.current() }
        val step = alice.state.turn.step
        repeat(3) { run(skip = java.time.Duration.ofMillis(500)) }
        assertEquals(step, alice.state.turn.step, "she passes herself")
    }

    // Problem report SQNUTD, CR 601.2a, 601.3, 101.2: after Alice's "until your next turn, your opponents can't cast spells from anywhere other
    // than their hands" (Avatar's Wrath's wording), Bob still casts the spells in his hand (every spell was refused: "can't cast it")
    @Test fun aBanOnCastingFromOutsideTheHandStillLetsTheOtherPlayerCastFromHand() {
        start(deck(TestCards.wardcall to 20, TestCards.mountain to 20), mapOf("Ember Wardcall" to 1), bobHolds = mapOf("Idle Glimmer" to 1))
        fun graveyard(player: E2ePlayer, name: String) = player.state.player(player.me).graveyard.count { cardName(player.state, it) == name }
        alice.playFromHand("Ember Wardcall", this)
        waitUntil("the Wardcall resolved, on the server", along = listOf(bob)) {
            graveyard(alice, "Ember Wardcall") == 1 && alice.state.stack.isEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        endsTurn(alice)
        // His device stops where he could cast his instants (Alice's end step): he passes on to his Main 1
        waitUntil("Bob's Main 1: ${bob.screen()}", along = listOf(alice)) { bob.inOwnMain() || run { bob.playAlong(); false } }
        bob.playFromHand("Idle Glimmer", this)
        waitUntil("Bob's Glimmer cast from his hand and resolved: ${bob.screen()}", along = listOf(alice)) {
            graveyard(bob, "Idle Glimmer") == 1 && bob.state.stack.isEmpty() && bob.inOwnMain()
        }
        assertFalse(bob.refusalSeen, "no refusal: ${bob.shownTexts}")
    }
}
