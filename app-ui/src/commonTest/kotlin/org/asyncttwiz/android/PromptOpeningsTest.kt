package org.asyncttwiz.android

import arcanum.api.Zone
import org.asyncttwiz.android.EngineScene.Card
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.asyncttwiz.protocol.PlayZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * WEB-144 (owner, 2026-12-24): under the desktop overlay of a cast that shows its payment the cards that can pay stay bright and take their
 * clicks, exactly where they are seen: those with a mana ability usable now and (owner, 2026-12-27) those only tapped for convoke or improvise.
 */
class PromptOpeningsTest {
    // WEB-144, CR 605.1a, 702.51a: a ready Shard; not one tapped already, nor a Censer whose ability makes mana but moves a card from a library (no mana
    // ability); a creature that can only be tapped for convoke too
    @Test fun whatTheCastTakesCanPayThroughTheDimming() {
        val scene = EngineScene()
        val shard = Card("Ember Shard", type = "Artifact", text = "{T}: Add {R}.")
        val (ready) = scene.put(ALICE, Zone.Battlefield, shard)
        scene.put(ALICE, Zone.Battlefield, shard) { it.copy(tapped = true) }
        scene.put(ALICE, Zone.Battlefield, Card("Ember Censer", type = "Artifact", text = "{T}, Mill a card: Add {R}."))
        val (scout) = scene.put(ALICE, Zone.Battlefield, Card("Ember Scout", "{R}", "Creature — Goblin", power = "1", toughness = "1"))
        val (rally) = scene.put(ALICE, Zone.Hand, Card("Ember Rally", "{X}{R}", "Sorcery", "Convoke\nYou gain X life."))
        val play = scene.board(ALICE)
        val cast = CastController(ALICE, { play }, { }, engineSend = { null })
        assertEquals(emptySet(), cast.payableSources(), "nothing is cast")
        assertTrue(cast.start(rally.card.value))
        assertTrue(cast.paying, "its X panel shows the payment")
        assertEquals(setOf(ready.card.value, scout.card.value), cast.payableSources())
    }

    // WEB-144, CR 702.126a: improvise the same: an artifact without a mana ability can be tapped for it
    @Test fun anArtifactTappedForImproviseCanPayThroughTheDimming() {
        val scene = EngineScene()
        val (idol) = scene.put(ALICE, Zone.Battlefield, Card("Ember Idol", type = "Artifact", text = "{4}: You gain 1 life."))
        scene.put(ALICE, Zone.Battlefield, Card("Ember Scout", "{R}", "Creature — Goblin", power = "1", toughness = "1"))
        val (spell) = scene.put(ALICE, Zone.Hand, Card("Ember Tinkering", "{X}{1}", "Sorcery", "Improvise\nYou gain X life."))
        val play = scene.board(ALICE)
        val cast = CastController(ALICE, { play }, { }, engineSend = { null })
        assertTrue(cast.start(spell.card.value))
        assertEquals(setOf(idol.card.value), cast.payableSources())
    }

    // STK-160, TBL-130: Autotap's source swapped for the topmost of its stack still says all the mana it adds
    @Test fun theTopmostOfAStackSaysAllItsMana() {
        val scene = EngineScene()
        val rock = Card("Ember Twin Rock", type = "Artifact", text = "{T}: Add {C}{C}.")
        val (under, top) = scene.put(ALICE, Zone.Battlefield, rock, rock)
        val (spell) = scene.put(ALICE, Zone.Hand, Card("Ember Errand", "{X}{2}", "Sorcery", "You gain X life."))
        val play = scene.board(ALICE)
        val cast = CastController(ALICE, { play }, { }, engineSend = { null })
        assertTrue(cast.start(spell.card.value))
        val payment = cast.payment!!
        val swapped = TopmostMana.of(payment.suggestion, payment.options, listOf(listOf(under.card.value, top.card.value))) {
            (it as arcanum.engine.state.ObjectId.Card).card.value }
        assertEquals(listOf(top), swapped.map { (it as arcanum.engine.decision.ManaUse.Ability).source })
        assertEquals(listOf("{C}{C}"), swapped.map(org.asyncttwiz.automatum.ManaWays::label))
    }

    private fun card(id: String, bounds: TableBounds, visible: List<TableBounds> = listOf(bounds), viewport: String = "battlefield/$ALICE", leaving: Boolean = false) =
        TableItem("$viewport/$id", bounds, id, "", owner = ALICE, zone = PlayZone.BATTLEFIELD, kind = TableItemKind.CARD, viewport = viewport, cardId = id,
            visible = visible, leaving = leaving)

    // WEB-144, STK-024: the whole card with room for its amber outline is bright, its corner chip too; clicks go through on just the card and the chip;
    // nothing of another card, its copy on the combat band or a card on its way out
    @Test fun aCardThatCanPayIsOpenWithItsChip() {
        val at = TableBounds(100f, 100f, 40f, 56f)
        val chip = TableBounds(130f, 92f, 20f, 16f)
        val shard = card("shard", at)
        val scout = card("scout", TableBounds(200f, 100f, 40f, 56f))
        val scene = TableScene(listOf(shard, scout, card("shard", TableBounds(100f, 300f, 40f, 56f), viewport = "combat"),
            card("shard", TableBounds(100f, 400f, 40f, 56f), leaving = true)), emptyList())
        val open = DimOpenings.of(scene, setOf("shard"), mapOf(shard.id to chip, scout.id to TableBounds(230f, 92f, 20f, 16f)))
        assertEquals(setOf(at, chip), open.touch.toSet())
        assertEquals(setOf(TableBounds(93f, 93f, 54f, 70f), chip), open.bright.map { it.first }.toSet())
        assertTrue(DimOpenings.of(scene, emptySet(), emptyMap()).none)
    }

    // WEB-144: of a card another one partly covers only what is seen is open: a click on the covering card doesn't go through, nor is its edge bright
    @Test fun whatCoversACardThatCanPayStaysDimmed() {
        val seen = TableBounds(100f, 100f, 25f, 56f)
        val scene = TableScene(listOf(card("shard", TableBounds(100f, 100f, 40f, 56f), visible = listOf(seen)),
            card("aura", TableBounds(125f, 100f, 40f, 56f))), emptyList())
        val open = DimOpenings.of(scene, setOf("shard"), emptyMap())
        assertEquals(listOf(seen), open.touch)
        assertEquals(TableBounds(93f, 93f, 32f, 70f), open.bright.single().first)
    }

    // WEB-144: a card wholly covered or out of the battlefields' room has no opening
    @Test fun aCardNotSeenHasNoOpening() {
        val scene = TableScene(listOf(card("shard", TableBounds(100f, 100f, 40f, 56f), visible = emptyList())), emptyList())
        assertTrue(DimOpenings.of(scene, setOf("shard"), emptyMap()).none)
    }
}
