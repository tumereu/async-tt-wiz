package org.asyncttwiz.android

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.android.EngineScene.Card
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.asyncttwiz.android.EngineScene.Companion.BOB
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.PlayZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.asyncttwiz.protocol.game.EnginePreferences

/**
 * Cards outside the game (LOB-141) on the table: one cast from there is drawn on the Stack as any other spell (STK-298), and a wish's
 * choice shows the cards it offers as cards, each with its card data (STK-299). Found by the ROE pre-plan, 2027-01-01.
 */
class OutsideCardsTest {
    private val wish = Card("Ember Wish", type = "Instant", text = "You may put a card you own from outside the game into your hand.")
    private val rift = Card("Ember Rift", type = "Sorcery", text = "You may play a card you own from outside the game this turn.")
    private val hound = Card("Cinder Hound", type = "Creature — Elemental Dog", text = "Haste", power = "2", toughness = "1")
    private val herald = Card("Ember Herald", type = "Creature — Elemental", power = "1", toughness = "1")

    private val faults = mutableListOf<Fault>()
    private var sink: ((Fault) -> Unit)? = null
    @BeforeTest fun watchFaults() { sink = Faults.sink; Faults.sink = { faults += it } }
    @AfterTest fun stopWatching() { Faults.sink = sink }

    // STK-298, STK-001, CR 601.2a: on both players' tables the spell's Stack entry has its card, face up with its own card data, and the card
    // lies in no pile while it is there
    @Test fun aSpellCastFromOutsideTheGameIsDrawnOnTheStack() {
        val scene = EngineScene(active = ALICE)
        val (opening) = scene.put(ALICE, Zone.Hand, rift)
        val (dog) = scene.put(ALICE, Zone.Outside, hound)
        scene.cast(ALICE, opening)
        scene.resolve()
        scene.cast(ALICE, dog)
        assertEquals(1, scene.state.stack.size)
        for (viewer in listOf(ALICE, BOB)) {
            val play = scene.board(viewer)
            val drawn = CombatStackPresentation.stack(play.board, 28f, 40f).visible
            assertEquals(listOf(dog.card.value), drawn.map { it.card.id }, "$viewer's Stack")
            val card = drawn.single().card
            assertTrue(!card.covered, "face up for $viewer")
            assertEquals(hound.data.digest, card.definition, "its own card data")
            // Its card lies elsewhere than the Stack, as any spell's does (STK-001)
            assertEquals("Projection, Cinder Hound", CombatStackPresentation.label(play, drawn.single()))
            assertTrue(play.board.containers.none { dog.card.value in it.cards }, "in no pile")
            assertEquals(listOf("Creature"), assertNotNull(CardFaceValues.of(play, dog.card.value)).cardTypes)
        }
        assertEquals(emptyList(), faults.map { it.line() })
        // Resolved, it is a battlefield card like any other
        scene.resolve()
        val play = scene.board(BOB)
        val field = play.board.containers.single { it.zone == PlayZone.BATTLEFIELD && it.accountId == ALICE }
        assertEquals(listOf(dog.card.value), field.cards)
        assertEquals(hound.data.digest, play.board.cards.single { it.id == dog.card.value }.definition, "still its own card data")
    }

    // STK-299, STK-030: the cards a wish offers are the board's, so the panel draws them with their art and values and a hold inspects them
    // ([ChoiceInspector] needs the card); the other player's table has them covered
    @Test fun aWishOffersCards() {
        val scene = EngineScene(active = ALICE)
        val (wishing) = scene.put(ALICE, Zone.Hand, wish)
        val (dog, elemental) = scene.put(ALICE, Zone.Outside, hound, herald)
        scene.cast(ALICE, wishing)
        scene.resolve()
        val asked = assertIs<Decision.ChooseObjects>(scene.state.pending?.decision)
        assertEquals(setOf<ObjectId>(dog, elemental), asked.options.toSet())
        val play = scene.board(ALICE)
        val card = choiceCardOf(scene.flows(ALICE, play), play, ALICE, dog)
        assertEquals("Cinder Hound", card.name)
        assertEquals(dog.card.value, card.cardId)
        assertEquals("Creature, 2/1", assertNotNull(card.values).words)
        val inspector = ChoiceInspector()
        inspector.hold(card, true)
        assertEquals(card, inspector.held, "a hold inspects it")
        assertEquals(hound.data.digest, play.board.cards.single { it.id == dog.card.value }.definition)
        assertTrue(play.board.containers.none { dog.card.value in it.cards }, "in no pile")
        // HIS-062: Bob sees neither which cards she has there nor one drawn beside a question
        val bobs = scene.board(BOB)
        for (id in listOf(dog, elemental)) assertTrue(bobs.board.cards.single { it.id == id.card.value }.covered, "covered for Bob")
        // The one taken is an ordinary hand card
        scene.answer(Answer.Objects(listOf(dog)))
        val after = scene.board(ALICE)
        assertTrue(after.board.containers.single { it.zone == PlayZone.HAND && it.accountId == ALICE }.cards.contains(dog.card.value), "in her hand")
        assertEquals(hound.data.digest, after.board.cards.single { it.id == dog.card.value }.definition, "with its own card data")
        assertEquals(emptyList(), faults.map { it.line() })
    }

    // SYS-074, STK-299, CR 731.2a: a card wished for and mutated on top of a creature: the creature shows that card with its own card data, as a
    // card under it does, not one made from the rules' data
    @Test fun aWishedCardMergedWithACreatureKeepsItsCardData() {
        val scene = EngineScene(active = ALICE)
        val bear = Card("Stout Bear", type = "Creature — Bear", power = "2", toughness = "2")
        val otter = Card("Ember Otter", type = "Creature — Otter", text = "Mutate {0}", power = "3", toughness = "1")
        val (host) = scene.put(ALICE, Zone.Battlefield, bear)
        val (wishing) = scene.put(ALICE, Zone.Hand, wish)
        val (swimmer) = scene.put(ALICE, Zone.Outside, otter)
        scene.cast(ALICE, wishing)
        scene.resolve()
        scene.answer(Answer.Objects(listOf(swimmer)))
        val held = scene.state.player(PlayerId(ALICE)).hand.single()
        scene.perform(Engine.options(scene.state, PlayerId(ALICE), EnginePreferences.of(scene.state)).filterIsInstance<Input.Cast>()
            .first { it.card == held && it.way.alternative != null })
        while (true) {
            scene.resolve()
            scene.answer(when (val asked = scene.state.pending?.decision) {
                is Decision.Targets -> Answer.Targets(listOf(asked.options.first()))
                is Decision.ChooseOption -> Answer.Option("on top")
                null -> break
                else -> error("Not expected here: $asked")
            })
        }
        assertEquals(listOf<ObjectId>(host), scene.state.battlefield, "one creature")
        val cards = scene.board(ALICE).board.cards
        assertEquals(otter.data.digest, cards.single { it.id == host.card.value }.definition, "the creature shows the card on top")
        assertEquals(bear.data.digest, cards.single { it.id == swimmer.card.value }.definition)
        assertEquals(emptyList(), faults.map { it.line() })
    }

    // ZON-149, ZON-105, ZON-107, CR 400.11a (owner, 2027-01-01): a card a permission lets her play from outside the game is in her hand row, after
    // a card from another zone, for as long as she may; one she may not (the permission's one card played already) isn't, nor on Bob's table
    @Test fun aCardSheMayPlayFromOutsideTheGameIsInHerHandRow() {
        val scene = EngineScene(active = ALICE)
        val (opening) = scene.put(ALICE, Zone.Hand, rift)
        val (flare) = scene.put(ALICE, Zone.Graveyard, Card("Ember Flare", type = "Instant", text = "You gain 2 life.\nFlashback {0}"))
        val (dog, elemental) = scene.put(ALICE, Zone.Outside, hound, herald)
        fun row(viewer: String = ALICE) = HandRow.cards(scene.board(viewer), viewer)
        assertEquals(listOf(flare.card.value), row().map { it.cardId }, "no permission yet")
        scene.cast(ALICE, opening)
        scene.resolve()
        val shown = row()
        assertEquals(listOf(flare, dog, elemental).map { it.card.value }, shown.map { it.cardId })
        assertEquals(listOf("from graveyard", "from outside the game", "from outside the game"), shown.map { it.place })
        assertEquals(listOf(false, false, false), shown.map { it.companion })
        assertEquals(emptyList(), row(BOB), "none of it in Bob's")
        scene.cast(ALICE, dog)
        assertEquals(listOf(flare.card.value), row().map { it.cardId }, "the one card played: on the Stack, the other no longer allowed")
        assertEquals(emptyList(), faults.map { it.line() })
    }
}
