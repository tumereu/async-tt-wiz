package org.asyncttwiz.android

import org.asyncttwiz.automatum.TokenArt
import org.asyncttwiz.automatum.TokenArtQuery
import org.asyncttwiz.automatum.TokenPicture
import org.asyncttwiz.storage.CardCatalog
import org.asyncttwiz.storage.upsideDownHalf
import kotlin.concurrent.Volatile
import org.asyncttwiz.appui.Synchronized
import org.asyncttwiz.appui.concurrentMapOf
import org.asyncttwiz.appui.getOrPutConcurrently

/**
 * The pictures of tokens Automatum makes (integration spec §4.6): the installed catalog's best matching token printing
 * ([CatalogRepository.tokenArt]). Answers are kept per catalog generation, so planning looks each kind up once.
 * Without card records, or when reading them fails, a token keeps the plain frame. Each kind's answer is logged once
 * (problem report VSVLSK), and the pictures found are named in [TokenPictures] for the log of their loading.
 */
class CatalogTokenArt(private val repository: () -> CardCatalog) : TokenArt {
    private val found = concurrentMapOf<Pair<String, TokenArtQuery>, Pair<TokenPicture?, Unit>>()
    @Volatile private var withoutRecords = false
    override fun find(token: TokenArtQuery): TokenPicture? {
        var generation: String? = null
        return try {
            val catalog = repository()
            generation = catalog.tokenGeneration()
            if (generation == null) {
                if (!withoutRecords) AppLog.info("automatum", "Token picture of ${describe(token)}: no card records yet, the plain frame")
                withoutRecords = true
                null
            } else {
                withoutRecords = false
                found.getOrPutConcurrently(generation to token) {
                    // SYS-072: a later face of a double-faced token: its front printing's other side of its name first, else
                    // the best token of its name on its own
                    val side = token.otherSideOf?.let { catalog.tokenOtherSide(it, token.face) }
                    // SYS-072: for none, what the printings looked at were and what kept each out
                    var lookedAt: String? = null
                    val printing = side ?: catalog.tokenArt(token.face, token.sourceName, token.sourcePrintingId) { lookedAt = it }
                    val id = printing?.scryfallId.orEmpty()
                    val sideName = printing?.side?.ifEmpty { "a" }
                    // SYS-072: the upside-down half of a flip-layout token printing is drawn turned 180°
                    val turned = printing?.upsideDownHalf() == true
                    AppLog.info("automatum", "Token picture of ${describe(token)}: " + when {
                        printing == null -> "no matching token in the card records, the plain frame (looked at: ${lookedAt ?: "nothing"})"
                        id.isEmpty() -> "${printing.name} of ${printing.set} ${printing.number} has no picture, the plain frame"
                        else -> "$id side $sideName (${printing.name} of ${printing.set} ${printing.number}" +
                            (if (side != null) ", the other side of ${token.otherSideOf})" else if (sideName != "a") ", its side of that face)" else ")") +
                            (if (turned) ", the upside-down half of a flip-layout printing: turned 180°" else "")
                    })
                    if (id.isNotEmpty()) TokenPictures.found(id, token.face.name)
                    // Owner rule (2026-11-19, N25; LOB-283): a picture missing once the card records answered is a fault, reported with what was asked
                    else org.asyncttwiz.protocol.Faults.report("CatalogTokenArt", "token without a picture in the card records",
                        mapOf("token" to describe(token), "typeLine" to token.face.typeLine, "found" to (printing?.let { "${it.name} ${it.set} ${it.number}" } ?: "none"),
                            "lookedAt" to (lookedAt ?: "nothing").take(600)))
                    (if (printing != null && id.isNotEmpty()) TokenPicture(id, printing.side, printing.id, turned) else null) to Unit
                }.first
            }
        } catch (problem: Exception) {
            if (problem is kotlin.coroutines.cancellation.CancellationException) throw problem
            AppLog.warn("automatum", "Token picture lookup of ${describe(token)} failed: ${problem.message?.take(200)}")
            // LOB-283: a lookup that failed once card records are installed is a fault; before them the token is looked up again
            if (generation != null) org.asyncttwiz.protocol.Faults.report("CatalogTokenArt", "token picture lookup failed",
                mapOf("token" to describe(token), "problem" to problem.toString().take(200)))
            null
        }
    }

    /** Card records installed (once they are, for good: asked on the engine's ticks, this reads the device's records only
     * until they first are). */
    @Volatile private var recordsSeen = false
    override fun ready(): Boolean = recordsSeen || try { repository().tokenGeneration() != null } catch (problem: Exception) { false }
        .also { recordsSeen = it }

    private fun describe(token: TokenArtQuery) = token.face.name +
        (token.sourceName?.let { " made by $it" } ?: "") + (token.sourcePrintingId?.let { " ($it)" } ?: "") +
        (token.otherSideOf?.let { ", the other side of $it" } ?: "")
}

/** The token pictures found in this run ([CatalogTokenArt]), by picture id, with their tokens' names: their loading is
 * logged by the browser's picture service (problem report VSVLSK), a few hundred at most. */
object TokenPictures {
    private val names = concurrentMapOf<String, String>()
    internal fun found(id: String, name: String) { if (names.size < 512) names.getOrPutConcurrently(id) { name } }
    /** The name of the token drawn with picture [id], null when [id] isn't a token picture found here. */
    fun name(id: String?): String? = id?.let { names[it] }
}

/** One [CatalogTokenArt] per process, on the app's catalog. */
object AndroidTokenArt {
    @Volatile private var instance: Pair<AppServices, CatalogTokenArt>? = null
    @Synchronized fun of(services: AppServices): TokenArt {
        instance?.takeIf { it.first === services }?.let { return it.second }
        return CatalogTokenArt { services.catalogRepository() }.also { instance = services to it }
    }
}
