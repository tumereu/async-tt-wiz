package org.asyncttwiz.android

import org.asyncttwiz.protocol.*
import org.asyncttwiz.storage.ArtworkReference
import kotlin.test.Test
import kotlin.test.*

class TableArtworkTest {
    // A table picture is asked for in steps of 32 pixels, never below the size drawn: a zoom (or a card growing a little)
    // asks again only as it passes a step (web frame rate, 2026-11-14: every step of a wheel zoom decoded every picture)
    @Test fun tablePicturesAreAskedForInStepsNeverSmallerThanDrawn() {
        assertEquals(32, tableArtworkPixels(1))
        assertEquals(32, tableArtworkPixels(0))
        assertEquals(96, tableArtworkPixels(65))
        assertEquals(96, tableArtworkPixels(96))
        assertEquals(128, tableArtworkPixels(97))
        // A wheel zoom of a 100 px card from 0.65× to 2× asks for a handful of sizes, not one per step
        assertEquals(5, (65..200).map(::tableArtworkPixels).distinct().size)
        assertEquals(4096, tableArtworkPixels(5000))
    }

    @Test fun everyServerAcceptedFaceCountFallsBackForUnsupportedArtworkIndices() {
        for (count in listOf(17, 64)) {
            val ids = List(count) { org.asyncttwiz.appui.randomUuid() }
            val definition = CardDefinition("Many faces", ids.map { id ->
                DefinitionFace(id, "Face", ids - id, scryfallId = printing, imageUri = custom.customUrl)
            })
            assertTrue(DeckValidation.definition(definition))
            val submitted = SubmittedDefinition(DeckJson.digest(definition), DeckJson.normalized(definition))
            val warmed = gameArtworkReferences(listOf(submitted))
            for (size in listOf("normal", "large")) assertEquals((0..15).toList(), warmed.filter { it.size == size }.map { it.face })
            assertTrue(InspectedCard.retained(definition).artwork.drop(16).all { it == null })
            val initial = TableFixture.play(board = 1, hand = 1)
            val play = initial.copy(definitions = listOf(submitted), board = initial.board.copy(cards = initial.board.cards.map {
                it.copy(definition = submitted.digest, faceId = ids.last())
            }))
            assertTrue(TableFixture.scene(play).items.filter { it.cardId != null }.all { it.artwork == null })
        }
    }

    private val printing = "2487c5bd-8d7f-5925-af7a-a2f6e5eb6b7a"
    private val full = ArtworkReference(printing, 0)
    private val custom = full.copy(customUrl = "https://example.com/card.png")

    // TBL-019, TBL-149
    @Test fun tableUsesArtCropButCustomUrlTakesPrecedenceOverPrinting() {
        assertEquals("art_crop", full.forTable().size)
        assertEquals(TableArtworkMode.ART_CROP, tableArtworkMode(full.forTable(), true))
        assertEquals("normal", custom.forTable().size)
        assertEquals(custom.customUrl, custom.forTable().customUrl)
        assertEquals(TableArtworkMode.CUSTOM_CARD, tableArtworkMode(custom.forTable(), true))
        assertEquals(TableArtworkMode.CUSTOM_CARD, tableArtworkMode(custom.copy(printing = null).forTable(), true))
        assertEquals("normal", full.size, "table conversion must not change full-card consumers")
        assertNotEquals(CardArtworkRequest(full, 100, 140).key, CardArtworkRequest(full.forTable(), 100, 140).key)
    }

    // LOB-097, LOB-236: one picture per printing, face and size, whichever card definition or screen asks for it.
    @Test fun twoDefinitionsOfOnePrintingShareTheirPicture() {
        val face = DefinitionFace("front", "Front", scryfallId = printing)
        val first = CardDefinition("Card", listOf(face))
        val second = CardDefinition("Card", listOf(face.copy(rulesText = "Reworded by a catalog update.")))
        assertNotEquals(DeckJson.digest(first), DeckJson.digest(second))
        assertEquals(InspectedCard.retained(first).artwork.single()!!.key, InspectedCard.retained(second).artwork.single()!!.key)
        assertEquals(1, gameArtworkReferences(listOf(first, second).map { SubmittedDefinition(DeckJson.digest(it), it) })
            .count { it.size == "art_crop" })
    }

    // SYS-072 (problem report YGBZ39, owner 2026-12-23): a token drawn with the upside-down half of a flip-layout token printing (the
    // Young Hero Role on the bottom of a two-Role token; its card data's "turned") is turned 180° on the table and in Inspect; a flip
    // card's own flipped half is not turned by its picture (Inspect turns it as the card's, TBL-106)
    @Test fun aTokenOnTheUpsideDownHalfOfItsPrintingIsTurnedWhereverDrawn() {
        val role = DefinitionFace("young-hero", "Young Hero", scryfallId = printing,
            sourceData = """{"name":"Cursed // Young Hero","faceName":"Young Hero","layout":"flip","side":"b","turned":true}""")
        val definition = CardDefinition("Young Hero", listOf(role), token = true)
        assertTrue(assertNotNull(role.tableArtwork(0)).forTable().turned, "on the table")
        assertTrue(assertNotNull(InspectedCard.retained(definition).artwork.single()).turned, "in Inspect")
        assertEquals(1, assertNotNull(role.artwork(0)).face, "the printing's second half")
        val submitted = SubmittedDefinition(DeckJson.digest(definition), DeckJson.normalized(definition))
        val initial = TableFixture.play(board = 1, hand = 0)
        val play = initial.copy(definitions = listOf(submitted), board = initial.board.copy(cards = initial.board.cards.map {
            it.copy(definition = submitted.digest, faceId = "young-hero")
        }))
        assertTrue(TableFixture.scene(play).items.filter { it.cardId != null }.all { it.artwork?.turned == true }, "drawn on the table")
        val flipped = DefinitionFace("flipped", "Flipped", scryfallId = printing, sourceData = """{"layout":"flip","side":"b"}""")
        assertFalse(assertNotNull(flipped.artwork(1)).turned)
        assertEquals(full.key, full.copy(turned = true).key, "the same picture")
    }

    // SYS-072, TBL-019, TBL-149 (push review 2026-12-24): the provider's one art crop of a token printing of two halves is its upper half's: the lower
    // half's small picture is its own art, cut from the whole printed picture in the app's frame; a custom picture is drawn whole
    @Test fun aLowerHalfsSmallPictureIsCutFromTheWholePrintedPicture() {
        val lower = full.copy(face = 1, turned = true).forTable()
        assertEquals("normal", lower.size, "not the art crop")
        assertEquals(TableArtworkMode.ART_CROP, tableArtworkMode(lower, true))
        val part = assertNotNull(lower.smallPart)
        assertTrue(part.left > .5f && part.top > .4f && part.right < 1f && part.bottom < 1f, "in the printed card's lower half: $part")
        assertTrue(partZoom(part) >= 3f, "asked for large enough for that part to be sharp")
        assertNull(full.forTable().smallPart)
        assertEquals(1f, partZoom(full.forTable().smallPart))
        assertNull(custom.copy(turned = true).forTable().smallPart)
    }

    // TBL-019
    @Test fun unavailableImagesKeepTheTypeIconFallback() {
        for (reference in listOf(full.forTable(), custom.forTable(), null)) {
            assertEquals(TableArtworkMode.TYPE_ICON, tableArtworkMode(reference, false))
        }
        assertEquals(TableArtworkMode.TYPE_ICON, tableArtworkMode(null, true))
    }

    @Test fun warmupUsesExactlyTheTableThenInspectorReferencesForEachFace() {
        val definition = CardDefinition("Card", listOf(
            DefinitionFace("front", "Front", scryfallId = printing),
            DefinitionFace("back", "Back", scryfallId = printing),
            DefinitionFace("custom", "Custom", scryfallId = printing, imageUri = custom.customUrl),
            DefinitionFace("missing", "Missing")))
        val submitted = SubmittedDefinition(DeckJson.digest(definition), definition)
        val references = gameArtworkReferences(listOf(submitted, submitted))
        assertEquals(listOf(0 to "art_crop", 1 to "art_crop", 2 to "normal", 0 to "large", 1 to "large", 2 to "large"),
            references.map { it.face to it.size })
        assertEquals(custom.customUrl, references.last().customUrl)
        // The very keys the inspector and the table request, so warmed entries are reused as-is.
        val inspected = InspectedCard.retained(definition).artwork.filterNotNull()
            .filter { it.printing != null || it.customUrl != null }
        assertEquals(inspected, references.drop(3))
        val initial = TableFixture.play(board = 1, hand = 1)
        val play = initial.copy(definitions = listOf(submitted), board = initial.board.copy(cards = initial.board.cards.map {
            it.copy(definition = submitted.digest, faceId = "front")
        }))
        val shown = TableFixture.scene(play).items.mapNotNull { it.artwork }.toSet()
        assertTrue(shown.isNotEmpty() && shown.all { it in references })
    }

    @Test fun gameWarmupStartsWithTheViewersHandThenBattlefield() {
        fun definition(name: String) = CardDefinition(name, listOf(DefinitionFace(org.asyncttwiz.appui.randomUuid(), name,
            scryfallId = org.asyncttwiz.appui.nameUuid(name.encodeToByteArray()))))
        val initial = TableFixture.play(board = 1, hand = 1)
        val viewer = initial.board.players.first().accountId
        val hand = initial.board.containers.single { it.accountId == viewer && it.zone == PlayZone.HAND && !it.temp }
        val field = initial.board.containers.single { it.accountId == viewer && it.zone == PlayZone.BATTLEFIELD && !it.temp }
        val names = mapOf(hand.id to "Hand", field.id to "Field")
        val definitions = initial.board.cards.associate { card ->
            val digestOf = definition(names[card.containerId] ?: "Other ${card.id}")
            card.id to SubmittedDefinition(DeckJson.digest(digestOf), digestOf)
        }
        // Definition order deliberately puts the hand last.
        val play = initial.copy(definitions = definitions.values.distinct().sortedBy { if (it.definition.name == "Hand") 1 else 0 },
            board = initial.board.copy(cards = initial.board.cards.map { card ->
                definitions.getValue(card.id).let { card.copy(definition = it.digest, faceId = it.definition.faces.single().faceId) }
            }))
        val order = gameArtworkReferences(tableBoard(play), viewer).filter { it.size == "art_crop" }.map { reference ->
            play.definitions.single { it.definition.faces.single().scryfallId == reference.printing }.definition.name
        }
        assertEquals(listOf("Hand", "Field"), order.take(2))
        assertEquals(play.definitions.size, order.size)
    }

    // TBL-139, TBL-146, TBL-148 (owner 2026-11-16): with "Hand cards: full picture" on, the viewer's hand cards ask for their whole printed card
    // and are drawn whole (the app's frame while it loads or fails); the battlefield keeps its art crops until its own switch
    // is on; covered cards (the other player's hand) stay hidden; the game's warm-up then takes the whole cards too
    @Test fun fullPicturesAskForTheWholePrintedCardOfTheirZone() {
        val definition = TableFixture.definition.copy(faces = TableFixture.definition.faces.map { it.copy(scryfallId = printing) })
        val submitted = SubmittedDefinition(DeckJson.digest(definition), definition)
        val initial = TableFixture.play(board = 2, hand = 2)
        val play = initial.copy(definitions = listOf(submitted), board = initial.board.copy(cards = initial.board.cards.map {
            it.copy(definition = submitted.digest)
        }))
        fun cards(appearance: CardAppearance, zone: PlayZone) = TablePresentation.scene(TableFixture.game, tableBoard(play), "a", 412f, 820f,
            false, appearance = appearance).items.filter { it.kind == TableItemKind.CARD && it.zone == zone && !it.covered }
        val hand = cards(CardAppearance(handFullPicture = true), PlayZone.HAND)
        assertTrue(hand.isNotEmpty() && hand.all { it.fullPicture && it.artwork?.size == "normal" && it.artwork?.printing == printing },
            "the hand's whole printed cards: ${hand.map { it.artwork }}")
        val fieldBefore = cards(CardAppearance(handFullPicture = true), PlayZone.BATTLEFIELD)
        assertTrue(fieldBefore.isNotEmpty() && fieldBefore.all { !it.fullPicture && it.artwork?.size == "art_crop" })
        val field = cards(CardAppearance(battlefieldFullPicture = true), PlayZone.BATTLEFIELD)
        assertTrue(field.isNotEmpty() && field.all { it.fullPicture && it.artwork?.size == "normal" })
        val covered = TablePresentation.scene(TableFixture.game, tableBoard(play), "a", 412f, 820f, false,
            appearance = CardAppearance(handFullPicture = true)).items.filter { it.kind == TableItemKind.CARD && it.covered }
        assertTrue(covered.isNotEmpty() && covered.all { it.artwork == null && !it.fullPicture }, "the other player's hand stays hidden")
        assertEquals(TableArtworkMode.CUSTOM_CARD, tableArtworkMode(full, true, fullPicture = true))
        assertEquals(TableArtworkMode.TYPE_ICON, tableArtworkMode(full, false, fullPicture = true), "the frame while it loads or fails")
        val warmed = gameArtworkReferences(listOf(submitted), fullPictures = true)
        assertEquals(listOf("art_crop", "normal", "large"), warmed.map { it.size })
        assertEquals(listOf("art_crop", "large"), gameArtworkReferences(listOf(submitted)).map { it.size })
        assertTrue(hand.all { it.artwork in warmed }, "the very pictures the hand asks for are warmed")
        // The desktop layout's defaults: its hand's on, its battlefield's off (WEB-022)
        assertTrue(DesktopCardAppearance.handFullPicture && !DesktopCardAppearance.battlefieldFullPicture)
        assertTrue(!CardAppearance().handFullPicture && !CardAppearance().battlefieldFullPicture)
    }

    @Test fun sceneRequestsTableVariantsWhileInspectionKeepsFullImagesAndCoveredCardsStayHidden() {
        for (imageUri in listOf(null, custom.customUrl)) {
            val definition = TableFixture.definition.copy(faces = TableFixture.definition.faces.map {
                it.copy(scryfallId = printing, imageUri = imageUri)
            })
            val submitted = SubmittedDefinition(DeckJson.digest(definition), definition)
            val initial = TableFixture.play(board = 1, hand = 1)
            val play = initial.copy(definitions = listOf(submitted), board = initial.board.copy(cards = initial.board.cards.map {
                it.copy(definition = submitted.digest)
            }))
            val scene = TableFixture.scene(play)
            val visible = scene.items.filter { it.cardId != null && !it.covered }
            assertTrue(visible.isNotEmpty())
            assertTrue(visible.all { it.artwork?.size == if (imageUri == null) "art_crop" else "normal" })
            assertTrue(scene.items.filter { it.covered }.all { it.artwork == null })
            assertEquals("large", InspectedCard.retained(definition).artwork.single()?.size)
        }
    }
}
