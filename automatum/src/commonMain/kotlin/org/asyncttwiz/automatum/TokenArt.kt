package org.asyncttwiz.automatum

import org.asyncttwiz.protocol.DefinitionFace

/**
 * The picture a token Automatum makes is drawn with (integration spec §4.6, tokens): the host's best matching token
 * printing, looked up while the batch is planned. Its Scryfall id goes into the token's ATW card data in the
 * `CreateToken` itself, so both players, undo, redo and branches all show the same picture; the engine's token
 * definition (in the token's ledger) is unchanged. [None] keeps the plain token frame.
 */
fun interface TokenArt {
    /** The picture of the token printing [token] is drawn with (its side, for a face of a double-faced token), or null for
     * the plain token frame. */
    fun find(token: TokenArtQuery): TokenPicture?

    /** Whether [find] can answer yet: false while the device has no card records to look in (its answers are the plain
     * frame until they arrive, and the tokens drawn so are looked up again then). Cheap: asked on the engine's ticks. */
    fun ready(): Boolean = true

    companion object {
        val None = TokenArt { null }
    }
}

/**
 * A token face to find a picture for: as ATW shows it ([face]: name, type line, rules text, P/T, colour indicator) and the
 * card whose effect made it, by its card name ([sourceName]) and its catalog printing ([sourcePrintingId], when the game's
 * card data names one). SYS-072: for a later face of a double-faced token (an Incubator's Phyrexian), [otherSideOf] is the
 * printing found for its front: that printing's other side of the face's name is taken first.
 */
@kotlinx.serialization.Serializable
data class TokenArtQuery(val face: DefinitionFace, val sourceName: String? = null, val sourcePrintingId: String? = null,
    val otherSideOf: String? = null)

/** The picture a token face is drawn with: the token printing [printingId]'s [scryfallId], its [side] ("" or "a" the front,
 * "b" the back of a double-faced token printing, or a later half of a token printing of several). [turned]: the picture is
 * the whole printing and this face its upside-down half (a flip-layout token's second half, the Young Hero Role on the
 * bottom of a two-Role token), so it is drawn turned 180° to read upright (SYS-072). */
@kotlinx.serialization.Serializable
data class TokenPicture(val scryfallId: String, val side: String = "", val printingId: String? = null, val turned: Boolean = false)
