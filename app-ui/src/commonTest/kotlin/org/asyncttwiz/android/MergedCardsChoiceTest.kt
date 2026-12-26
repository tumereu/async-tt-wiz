package org.asyncttwiz.android

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.android.EngineScene.Card
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.asyncttwiz.protocol.game.EnginePreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * SYS-074, STK-054 (CR 731.3a, 401.4; push review 2026-12-24): the cards of a merged creature going into a library, which their owner puts in
 * order: each is drawn and inspected as itself, though on the table the creature's own card and its topmost one carry each other's picture.
 */
class MergedCardsChoiceTest {
    private val sink = Card("Ember Sinking", type = "Sorcery", text = "Put target creature on the bottom of its owner's library.")
    private val scene = EngineScene()
    private val names = HashMap<CardId, String>()

    private fun creature(name: String, text: String = "") = Card(name, type = "Creature — Beast", text = text, power = "2", toughness = "2")

    /** The players pass and Alice answers what is asked on the way (the only target, "on top"), until a choice of cards or nothing is. */
    private fun playOn() {
        while (true) {
            scene.resolve()
            scene.answer(when (val asked = scene.state.pending?.decision) {
                is Decision.Targets -> Answer.Targets(listOf(asked.options.first()))
                is Decision.ChooseOption -> Answer.Option("on top")
                null, is Decision.ChooseObjects -> return
                else -> error("Not expected here: $asked")
            })
        }
    }

    /** Alice's Stout Bear with [cards] mutated onto it, each on top of the last, and her Ember Sinking resolving on it: what she orders. */
    private fun ordered(vararg cards: String): List<ObjectId> {
        val (host) = scene.put(ALICE, Zone.Battlefield, creature("Stout Bear"))
        val hand = scene.put(ALICE, Zone.Hand, *cards.map { creature(it, "Mutate {0}") }.toTypedArray(), sink)
        names[host.card] = "Stout Bear"
        cards.forEachIndexed { i, name -> names[hand[i].card] = name }
        for (card in hand.dropLast(1)) {
            scene.perform(Engine.options(scene.state, PlayerId(ALICE), EnginePreferences.of(scene.state)).filterIsInstance<Input.Cast>()
                .first { it.card == card && it.way.alternative != null })
            playOn()
        }
        assertEquals(listOf<ObjectId>(host), scene.state.battlefield, "one creature")
        assertEquals(cards.last(), shown(listOf(host)).single().first, "which shows its topmost card")
        scene.cast(ALICE, hand.last())
        playOn()
        return assertIs<Decision.ChooseObjects>(scene.state.pending?.decision).options
    }

    /** The name each of [options] is drawn by in Alice's panel, with the name of the card Inspect opens for it. */
    private fun shown(options: List<ObjectId>): List<Pair<String, String>> {
        val play = scene.board(ALICE)
        val flows = scene.flows(ALICE, play)
        val faces = mergedFaces(scene.state, options)
        return options.map { id ->
            val card = choiceCardOf(flows, play, ALICE, id, face = faces[id] ?: id)
            val inspected = play.board.cards.single { it.id == card.cardId }.definition
            card.name to play.definitions.single { it.digest == inspected }.definition.faces.first().name
        }
    }

    /** Each of [options] by the name of the card it is. */
    private fun own(options: List<ObjectId>) = options.map { names.getValue((it as ObjectId.Card).card).let { name -> name to name } }

    // STK-054, SYS-074: a Drake on top of the Bear: the option that is the Bear's card shows the Bear, the other one the Drake
    @Test fun bothCardsOfAMergedCreatureAreDrawnAsThemselves() {
        val options = ordered("Sky Drake")
        assertEquals(2, options.size)
        assertEquals(own(options), shown(options))
    }

    // STK-054, SYS-074: a third card on top: the Bear's card and the new top one had their pictures swapped, the Drake its own
    @Test fun allThreeCardsOfAMergedCreatureAreDrawnAsThemselves() {
        val options = ordered("Sky Drake", "Hill Ogre")
        assertEquals(3, options.size)
        assertEquals(own(options), shown(options))
    }
}
