package arcanum.parser

import arcanum.api.ObjectFilter
import arcanum.api.Objects

/** Fate Reforged (frf): regular expressions of the wordings read in [Sentences]. */
internal object Frf {
    // frf chunk 01: Cloudform: "it becomes an Aura with enchant creature."
    val BECOMES_AN_AURA = Regex("""(.+?) becomes an Aura with (enchant [^".]+)\.""")
    // frf chunk 01: Write into Being, after "Look at the top two cards of your library.": "Manifest one of those cards, then put the other on the top
    // or bottom of your library."
    val MANIFEST_ONE_PUT_OTHER_TOP_OR_BOTTOM = Regex("""[Mm]anifest one of (?:those cards|them), then put the other on the top or bottom of your library\.""")
    // frf chunk 02: Flamerush Rider: "Exile the token at end of combat."
    val THE_TOKEN_AT_END_OF_COMBAT = Regex("""(Exile|Sacrifice) (?:the|that|those) tokens? at end of combat\.""")
    // frf chunk 02: Soulflayer: "If a creature card with flying was exiled with this creature's delve ability, this creature has flying. The same is true
    // for first strike, …, and vigilance."
    val EXILED_WITH_DELVE_HAS_SAME_FOR = Regex("""If an? (.+?) with ([a-z ]+) was exiled with (.+?)'s delve ability, (.+?) has \2\. The same is true for (.+)\.""")
    // frf chunk 03: Frontier Siege: "the beginning of each of your main phases"
    const val EACH_OF_YOUR_MAIN_PHASES = "the beginning of each of your main phases"
    // frf chunk 03: Sudden Reclamation: "return a creature card and a land card from your graveyard to your hand."
    val RETURN_ONE_OF_EACH_FROM_YOUR_GRAVEYARD = Regex("""[Rr]eturn an? ([^,.]+?) card and an? ([^,.]+?) card from your graveyard to (your hand|the battlefield)( tapped)?\.""")
}

internal object FrfPhrases {
    // frf chunk 03: Sage's Reverie: "Aura you control that's attached to a creature"
    private val THATS_ATTACHED_TO_A = Regex("""(.+?) that(?:'s| is| are) attached to an? (.+)""")

    fun noun(phrase: String): ObjectFilter? {
        // attached to any such object, whoever controls it, not to a player (CR 301.5, 303.4b)
        THATS_ATTACHED_TO_A.matchEntire(phrase)?.let { m ->
            return Filters.all(Filters.noun(m.groupValues[1]) ?: return null, ObjectFilter.Attached(to = Objects.Each(Filters.noun(m.groupValues[2]) ?: return null)))
        }
        return null
    }
}
