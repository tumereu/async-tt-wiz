package org.asyncttwiz.android

import arcanum.api.Zone
import arcanum.api.ObjectMark
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import org.asyncttwiz.protocol.game.EnginePreferences
import kotlin.test.Test
import kotlin.test.assertEquals

/** TBL-255, TBL-109 (CR 708.5): a face-down card's front in Inspect, for each player the rules let look at it and nobody else. */
class FaceDownSightTest {
    private val scene = EngineScene()
    private val lens = EngineScene.Card("Ember Lens", type = "Artifact",
        text = "You may look at the top card of your library and at face-down creatures you don't control any time.")
    private val lurker = EngineScene.Card("Ember Lurker", "{2}{R}", "Creature — Goblin Scout", power = "4", toughness = "1")
    private val mask = EngineScene.Card("Ash Mask", "{B}", "Creature — Spirit", power = "1", toughness = "1")

    /** What holding [id] shows [viewer]: the names on its pictures with whether they're marked "Face down", or "Covered card". */
    private fun held(viewer: String, id: ObjectId.Card, scene: EngineScene = this.scene): List<Pair<String, Boolean>> {
        val play = scene.board(viewer)
        val card = play.board.cards.single { it.id == id.card.value }
        val inspection = TableToolkitController(viewer, { play }, { true }, { _, _ -> true }).inspection(card.id)!!
        val shown = gameInspectGroups(play, viewer, inspection, card, EngineScene.NAMES).single()
        val tiles = gameQuickLookTiles(play, viewer, inspection, card, EngineScene.NAMES)
        assertEquals(shown.tiles, tiles, "the desktop's quick look shows the same")
        return tiles.map { if (it is InspectTile.Face) it.name to it.faceDown else (it as InspectTile.Covered).text to false }
    }

    // TBL-255, TBL-109: Alice's Lens lets her look at Bob's face-down creature at any time: her Inspect shows its front marked "Face down"; Bob,
    // who may look at none of hers, sees her own face-down creature covered
    @Test fun aPlayerAllowedToLookSeesTheFrontAndNobodyElseDoes() {
        scene.put(EngineScene.ALICE, Zone.Battlefield, lens)
        val (his) = scene.put(EngineScene.BOB, Zone.Battlefield, lurker) { it.copy(faceDown = true) }
        val (hers) = scene.put(EngineScene.ALICE, Zone.Battlefield, mask) { it.copy(faceDown = true) }
        assertEquals(listOf("Ember Lurker" to true), held(EngineScene.ALICE, his))
        assertEquals(listOf("Ember Lurker" to true), held(EngineScene.BOB, his))
        assertEquals(listOf("Ash Mask" to true), held(EngineScene.ALICE, hers))
        assertEquals(listOf("Covered card" to false), held(EngineScene.BOB, hers))
        assertEquals("Ember Lurker", linkedCard(scene.board(EngineScene.ALICE), EngineScene.ALICE, his.card.value)!!.name)
    }

    // TBL-109: without such an ability the other player's face-down creature stays covered
    @Test fun withoutSuchAnAbilityItStaysCovered() {
        val (his) = scene.put(EngineScene.BOB, Zone.Battlefield, lurker) { it.copy(faceDown = true) }
        assertEquals(listOf("Covered card" to false), held(EngineScene.ALICE, his))
        assertEquals("Hidden card", linkedCard(scene.board(EngineScene.ALICE), EngineScene.ALICE, his.card.value)!!.name)
    }

    // TBL-255 (CR 406.3): a card exiled face down is looked at by nobody no effect lets look at it, its owner neither
    @Test fun aCardExiledFaceDownIsCoveredToItsOwnerToo() {
        val (exiled) = scene.put(EngineScene.ALICE, Zone.Exile, lurker) { it.copy(faceDown = true) }
        assertEquals(listOf("Covered card" to false), held(EngineScene.ALICE, exiled))
        assertEquals(listOf("Covered card" to false), held(EngineScene.BOB, exiled))
    }

    // TBL-255 (CR 702.143a): a foretold card shows to its owner alone
    @Test fun aForetoldCardShowsToItsOwner() {
        val (foretold) = scene.put(EngineScene.ALICE, Zone.Exile, lurker) { it.copy(faceDown = true, marks = listOf(ObjectMark.Foretold)) }
        assertEquals(listOf("Ember Lurker" to true), held(EngineScene.ALICE, foretold))
        assertEquals(listOf("Covered card" to false), held(EngineScene.BOB, foretold))
    }

    // TBL-255 (CR 406.3, 702.75a): a card exiled face down shows to the player the instructions let look at it, or who looked at it as it was
    // exiled or may play it, whoever owns it, and to nobody else
    @Test fun aCardExiledFaceDownShowsToWhoeverMayLookAtIt() {
        val enters = "When this creature enters, "
        val said = listOf(
            "hideaway" to "Hideaway 4 (When this creature enters, look at the top four cards of your library, exile one face down, then put the rest on " +
                "the bottom in a random order.)",
            "may look" to "${enters}exile the top card of your library face down. You may look at that card for as long as it remains exiled.",
            "look and play, the opponent's" to "${enters}exile the top two cards of target opponent's library face down. You may look at and play those " +
                "cards for as long as they remain exiled.",
            "looked at and may play, the opponent's" to "${enters}look at the top nine cards of target opponent's library, exile two of them face down, then " +
                "put the rest on the bottom of their library in a random order. You may play the exiled cards for as long as they remain exiled. " +
                "Mana of any type can be spent to cast spells this way.",
            "exiled and looked at" to "${enters}exile the top card of your library face down and look at it. Create a 2/2 colorless Spirit creature token. " +
                "When that token leaves the battlefield, put the exiled card into your hand.",
            "may cast a creature" to "${enters}look at the top three cards of your library. Exile one face down and put the rest on the bottom of your " +
                "library in any order. For as long as it remains exiled, you may cast it if it's a creature spell.",
            "searched for" to "${enters}search your library for a card, exile it face down, then shuffle.",
        ).map { (what, text) ->
            val scene = EngineScene()
            for (player in listOf(EngineScene.ALICE, EngineScene.BOB)) scene.put(player, Zone.Library, *Array(10) { lurker })
            val (caster) = scene.put(EngineScene.ALICE, Zone.Hand, EngineScene.Card("Ember Hider", text = text, power = "1", toughness = "1"))
            scene.cast(EngineScene.ALICE, caster)
            while (true) {
                scene.resolve()
                val d = scene.state.pending?.decision ?: break
                scene.perform(if (d is Decision.ChooseObjects) Input.Answer(d.id, Answer.Objects(d.options.take(maxOf(1, d.min))))
                    else Engine.options(scene.state, d.player, EnginePreferences.of(scene.state)).filterIsInstance<Input.Answer>().first { it.decision == d.id })
            }
            val hidden = scene.state.exile.firstOrNull { scene.state.obj(it)!!.faceDown } as? ObjectId.Card
            what to listOf(EngineScene.ALICE, EngineScene.BOB).map { viewer -> hidden?.let { held(viewer, it, scene).single().first } }
        }
        assertEquals(said.map { it.first to listOf<String?>("Ember Lurker", "Covered card") }, said)
    }
}
