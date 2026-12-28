package arcanum.parser

import arcanum.api.Keyword
import arcanum.api.KeywordKind

/** Regular expressions of Dragons of Tarkir (dtk) wordings read in [Sentences]. */
internal object Dtk {
    // dtk chunk 01: "you may return this card from your graveyard to the battlefield face up or face down." (Deathmist Raptor)
    val RETURN_SELF_FACE_UP_OR_DOWN = Regex("""[Rr]eturn (.+?) from your graveyard to the battlefield face up or face down\.""")
    // dtk chunk 03: "Each player's life total becomes the number of creatures they control." (Shaman of Forgotten Ways)
    val EACH_PLAYERS_LIFE_BECOMES_NUMBER = Regex("""[Ee]ach (player|opponent)'s life total becomes (?:equal to )?the number of (.+?) (?:they control|that player controls)\.""")
    // dtk chunk 04: "Dash costs you pay cost {2} less (as long as this creature is on the battlefield)." (Warbringer: what the parentheses say is
    // so of any such ability of a permanent, CR 113.6), "Flashback costs your opponents pay cost {2} more."
    val KEYWORD_COSTS_PAID_BY = Regex("""(\w+) costs (you|your opponents) pay cost ((?:\{[^}]+\})+) (less|more)(?: \(as long as this creature is on the battlefield\))?\.""")
    // dtk chunk 05: "all creatures your opponents control with toughness less than the exploited creature's toughness" (Profaner of the Dead)
    val EXPLOITED_PROPERTY = Regex("""the exploited creature's (power|toughness|mana value)""")
    /** The keywords whose cost is an alternative one a spell is cast for (CR 118.9), recorded as paid on the spell. */
    val ALTERNATIVE_COST_KEYWORDS: Map<String, KeywordKind> = listOf(Keyword.Dash.Kind, Keyword.Blitz.Kind, Keyword.Evoke.Kind, Keyword.Flashback.Kind)
        .associateBy { it.text }
}
