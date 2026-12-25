package org.asyncttwiz.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import arcanum.api.Zone
import org.asyncttwiz.automatum.PlayerNames

/** Where a card of a choice's panel lies: its [zone] and, for a zone each player has their own of, whose ([owner], else null). */
data class ZonePlace(val zone: Zone, val owner: String?) {
    companion object {
        private val OWNED = setOf(Zone.Hand, Zone.Library, Zone.Graveyard)
        fun of(zone: Zone, owner: String) = ZonePlace(zone, owner.takeIf { zone in OWNED })
    }
}

/** The cards of one zone in a choice's panel: those that can be chosen ([options]), then those that can't ([others]). */
data class ZonePart<T>(val place: ZonePlace, val options: List<T>, val others: List<T>)

/**
 * STK-285 (problem report 39RUB9: "panel doesnt tell what are hand cards here"; owner, 2026-12-25): the parts of a choice's panel whose
 * cards lie in more than one zone ("a nonland card from it or a card from their graveyard"), a part per zone (hands, libraries,
 * graveyards, exile, the others), each player's own zones apart. Null when they all lie in one zone, or where one lies isn't known:
 * the panel then has no headings (STK-190, STK-224).
 */
fun <T> zoneParts(options: List<T>, others: List<T>, placeOf: (T) -> ZonePlace?): List<ZonePart<T>>? {
    val places = (options + others).map { placeOf(it) ?: return null }.distinct()
    if (places.size < 2) return null
    return places.sortedBy { ZONE_ORDER.indexOf(it.zone).takeIf { i -> i >= 0 } ?: ZONE_ORDER.size }
        .map { place -> ZonePart(place, options.filter { placeOf(it) == place }, others.filter { placeOf(it) == place }) }
}

private val ZONE_ORDER = listOf(Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Battlefield)

/** STK-285: a part's heading for [viewer]: "Bob's hand", "Your graveyard", "Exile". */
fun zoneHeading(place: ZonePlace, viewer: String, names: Map<String, String>): String {
    val zone = when (place.zone) {
        Zone.Hand -> "hand"
        Zone.Library -> "library"
        Zone.Graveyard -> "graveyard"
        Zone.Exile -> return "Exile"
        Zone.Battlefield -> return "Battlefield"
        Zone.Stack -> return "Stack"
        Zone.Command -> return "Command zone"
        Zone.Outside -> return "Outside the game"
    }
    val owner = place.owner
    return if (owner == null || owner == viewer) "Your $zone" else "${PlayerNames.of(names, owner, "The other player", "ZoneParts")}'s $zone"
}

/** STK-285: each of [parts] under its heading, its cards in one row: those that can be chosen, then the others ([card] draws them dimmed). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ZonePartRows(parts: List<ZonePart<T>>, viewer: String, card: @Composable (T, dimmed: Boolean) -> Unit) {
    val names = LocalPlayerNames.current.orEmpty()
    for (part in parts) {
        val heading = zoneHeading(part.place, viewer, names)
        val count = part.options.size + part.others.size
        WishPanelCards(count, choiceCardSize().first, 6.dp)
        Text(heading, Modifier.semantics { heading() }, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xff4b5a5f))
        FlowRow(Modifier.fillMaxWidth().semantics { contentDescription = "$heading, $count" },
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (c in part.options) card(c, false)
            for (c in part.others) card(c, true)
        }
    }
}

/** STK-285: what [parts] show, for the problem report's log. */
fun <T> zonePartsLog(parts: List<ZonePart<T>>?, said: (T) -> String): String = parts?.joinToString("; ") { p ->
    "${p.place.zone}${p.place.owner?.let { " of ${it.take(8)}" } ?: ""}: to choose ${p.options.map(said)}, dimmed ${p.others.map(said)}"
} ?: "one zone, no headings"
