package org.asyncttwiz.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import coil3.compose.LocalPlatformContext
import org.asyncttwiz.protocol.SubmittedDefinition
import org.asyncttwiz.protocol.DefinitionFace
import org.asyncttwiz.protocol.PlayContainer
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.storage.ArtworkReference
import org.asyncttwiz.protocol.DeckJson
import kotlinx.serialization.json.*

/** The small picture of a card, on the table and in panels: the provider's crop of its art, or a custom picture whole. SYS-072: of the
 * upside-down half of a token printing, its part of the whole printed picture ([smallPart]). */
fun ArtworkReference.forTable() = copy(size = if (customUrl != null || turned) "normal" else "art_crop")

/**
 * SYS-072 (push review 2026-12-24): the part of its picture this card's small picture shows, turned upright, in shares of the picture's
 * width and height; null: all of it. The provider has one crop for a token printing of two halves, its upper half's: turned, it
 * showed a Role on the lower half with the other Role's art. So the lower half's art is cut out of the whole printed picture.
 */
val ArtworkReference.smallPart: androidx.compose.ui.geometry.Rect? get() = LOWER_HALF_ART.takeIf { turned && customUrl == null }

/** Where the art of the lower, upside-down half lies on a printed two-Role token. */
private val LOWER_HALF_ART = androidx.compose.ui.geometry.Rect(.64f, .49f, .965f, .778f)

/** How much larger than [part] of it a picture must be asked for, for the part to be as sharp as a whole small picture. */
fun partZoom(part: androidx.compose.ui.geometry.Rect?): Float = if (part == null) 1f else 1f / minOf(part.width, part.height)

/** Server definitions support more faces than the artwork provider. Keep the ordinary fallback. */
fun DefinitionFace.tableArtwork(index: Int): ArtworkReference? =
    if (scryfallId == null && imageUri == null) null else artwork(index)

/** MTGJSON side letters describe provider rows, not necessarily physical image sides. Retain
 * the exact provider face name as well, notably for meld and separately printed token sides. SYS-072: a token face drawn
 * with the upside-down half of a flip-layout token printing (its card data's `"turned": true`, ShownObjects) is turned 180°. */
fun DefinitionFace.artwork(index: Int, size: String = "normal"): ArtworkReference? {
    if (index !in 0..15) return null
    val source = sourceData?.let { runCatching { DeckJson.format.parseToJsonElement(it).jsonObject }.getOrNull() }
    val side = (source?.get("side") as? JsonPrimitive)?.contentOrNull
    val providerIndex = if (side.isNullOrEmpty()) index else side.singleOrNull()?.let { it - 'a' }
    val providerName = (source?.get("faceName") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        ?: (source?.get("name") as? JsonPrimitive)?.contentOrNull
    return providerIndex?.takeIf { it in 0..15 }?.let {
        ArtworkReference(scryfallId, it, size, imageUri, providerName,
            turned = (source?.get("turned") as? JsonPrimitive)?.booleanOrNull == true)
    }
}

enum class TableArtworkMode { TYPE_ICON, ART_CROP, CUSTOM_CARD }

/** A failed or pending custom image keeps the ordinary name/icon/corner fallback; so does a pending or failed full picture
 * ([fullPicture], TBL-139), which is otherwise drawn whole as a custom image is. */
fun tableArtworkMode(reference: ArtworkReference?, imageAvailable: Boolean, fullPicture: Boolean = false): TableArtworkMode = when {
    reference == null || !imageAvailable -> TableArtworkMode.TYPE_ICON
    reference.customUrl != null || fullPicture -> TableArtworkMode.CUSTOM_CARD
    else -> TableArtworkMode.ART_CROP
}

/** TBL-139: the whole printed card picture of a table card drawn as a full picture (Scryfall's "normal"). */
fun ArtworkReference.fullPicture() = copy(size = "normal")

/** Exactly what the table (art crop, or a custom full card; with [fullPictures] the whole printed card too, TBL-139) and then
 * the inspector (large) request for every face, in definition order: all table images first, since they are what a player
 * sees first. */
fun gameArtworkReferences(definitions: List<SubmittedDefinition>, fullPictures: Boolean = false): List<ArtworkReference> {
    val faces = definitions.flatMap { submitted ->
        submitted.definition.faces.mapIndexedNotNull { index, face -> face.tableArtwork(index) }
    }
    val table = faces.flatMap { listOfNotNull(it.forTable(), it.fullPicture().takeIf { fullPictures }) }
    return (table + faces.map { it.copy(size = "large") }).distinct()
}

/** The viewer's hand, then their battlefield, then the shared battlefield/Stack, then everything else ([fullPictures]: the
 * whole printed cards too, TBL-139). */
fun gameArtworkReferences(play: TableBoard, viewer: String, fullPictures: Boolean = false): List<ArtworkReference> {
    val byDigest = play.definitions.associateBy { it.digest }
    val cards = play.board.cards.associateBy { it.id }
    fun rank(container: PlayContainer) = when {
        container.accountId == viewer && container.zone == PlayZone.HAND -> 0
        container.accountId == viewer && container.zone == PlayZone.BATTLEFIELD -> 1
        container.zone == PlayZone.BATTLEFIELD || container.zone == PlayZone.STACK -> 2
        else -> 3
    }
    val ordered = play.board.containers.sortedBy(::rank).flatMap { it.cards }.mapNotNull { cards[it]?.definition } +
        play.definitions.map { it.digest }
    return gameArtworkReferences(ordered.distinct().mapNotNull(byDigest::get), fullPictures)
}

/** Warm the retained game definitions in the background queue while this game is open ([fullPictures]: hand or battlefield
 * cards are drawn as full pictures, TBL-139, so the whole printed cards are warmed too). */
@Composable
fun PrefetchGameArtwork(play: TableBoard, viewer: String, fullPictures: Boolean = false) {
    val context = LocalPlatformContext.current
    // Ordered by the board when the game opens (or its definitions change), not on every move.
    val references = remember(play.gameId, viewer, play.definitions, fullPictures) { gameArtworkReferences(play, viewer, fullPictures) }
    DisposableEffect(play.gameId, references) {
        val tag = "game:${play.gameId}"
        AppLog.info("artwork", "Game ${play.gameId.take(8)} pictures warmed: ${references.size}" +
            (if (fullPictures) ", whole printed cards included (full pictures on)" else ""))
        PublicArtwork.prefetch(context, tag, references)
        onDispose { PublicArtwork.cancelPrefetch(tag) }
    }
}

/** Saved deck cards in the sizes the table and the inspector use, downloaded ahead of any game. */
fun prefetchDeckArtwork(context: coil3.PlatformContext, deckId: String, definitions: List<SubmittedDefinition>) {
    PublicArtwork.prefetch(context, "deck:$deckId", gameArtworkReferences(definitions))
}
