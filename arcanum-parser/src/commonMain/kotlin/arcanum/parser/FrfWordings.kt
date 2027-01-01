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
    // frf chunk 04a: Wardscale Dragon: "defending player can't cast spells."
    val DEFENDING_PLAYER_CANT_CAST = Regex("""[Dd]efending player can't cast ((?:[^".]+ )?spells)\.""")
    // frf chunk 04a: Arcbond: "it deals that much damage to each other creature and each player."
    val IT_DEALS_THAT_MUCH_TO_EACH_AND_EACH_PLAYER = Regex("""[Ii]t deals that much damage to each (other )?([^,.]+?) and each (opponent|player)\.""")
    // frf chunk 04a: Soulfire Grand Master: "The next time you cast an instant or sorcery spell from your hand this turn, put that card into your hand
    // instead of into your graveyard as it resolves."
    val NEXT_TIME_YOU_CAST_PUT_INTO_HAND =
        Regex("""[Tt]he next time you cast an? ([^,.]*spell) from your hand this turn, put that card into your hand instead of into your graveyard as it resolves\.""")
    // frf chunk 04b: Grim Contest, after "Choose target creature you control and target creature an opponent controls."
    val EACH_OF_THOSE_DEALS_TO_THE_OTHER = Regex("""Each of those (?:creatures|permanents) deals damage equal to its (power|toughness) to the other\.""")
    // frf chunk 04b: Friendly Fire: "Target creature's controller reveals a card at random from their hand."
    val TARGETS_CONTROLLER_REVEALS_AT_RANDOM = Regex("""Target ([^.]+?)'s controller reveals a card at random from their hand\.""")
    // frf chunk 04b: Channel Harm: "Prevent all damage that would be dealt to … . If damage is prevented this way, you may have Channel Harm deal
    // that much damage to target creature."
    // bng chunk 05c: also "Prevent the next X damage …" (Acolyte's Reward)
    val PREVENT_THEN_DEALS_THAT_MUCH =
        Regex("""(Prevent (?:all|the next) [^.]+\.) (If damage is prevented this way, (?:(you may have) (.+?) deal|(.+?) deals) that much damage to (any target|target [^.]+)\.)""")
    // frf chunk 10h: Brutal Hordechief: "Creatures your opponents control block this turn if able, and you choose how those creatures block."
    // m13 chunk 02a: Predatory Rampage: "Each creature your opponents control blocks this turn if able."
    val CREATURES_BLOCK_THIS_TURN_IF_ABLE = Regex("""(Creatures .+?|[Ee]ach .+?) blocks? this turn if able(, and you choose how those creatures block)?\.""")
    // m13 chunk 02a: Odric, Master Tactician: "you choose which creatures block this combat and how those creatures block."
    val YOU_CHOOSE_WHICH_CREATURES_BLOCK = Regex("""[Yy]ou choose which creatures block this (combat|turn) and how those creatures block\.""")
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
