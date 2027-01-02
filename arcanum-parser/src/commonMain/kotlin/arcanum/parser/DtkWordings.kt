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
    // dtk chunk 07: "This Equipment can be attached only to a creature with toughness 4 or greater." (Gate Smasher)
    val CAN_BE_ATTACHED_ONLY_TO = Regex("""(.+?) can be attached only to an? (.+)\.""")
    // dtk chunk 07: "attach this Aura to that creature" (Illusory Gains)
    val ATTACH_SELF_TO_THAT = Regex("""[Aa]ttach (.+?) to (that (?:creature|permanent))\.""")
    // dtk chunk 07: "a creature you control fights" (Foe-Razer Regent)
    val FIGHTS = Regex("""(.+) fights""")
    // dtk chunk 07: "you revealed a Dragon card or controlled a Dragon as you cast this spell" (Silumgar's Scorn)
    val REVEALED_OR_CONTROLLED_AS_CAST = Regex("""you revealed an? (.+) card or controlled an? (.+) as you cast this spell""")
    // dtk chunk 07: "Exile that token at end of combat." after "you may create a token ..." (Mirror Mockery)
    val THAT_TOKEN_AT_LATER_STEP = Regex("""(?:Exile|Sacrifice) that token at (?:end of combat|the beginning of the next end step)\.""")
    // dtk chunk 08a: "As long as you control exactly one creature, that creature gets +2/+0 and has deathtouch and lifelink." (Deadly Wanderings)
    val AS_LONG_AS_EXACTLY_ONE_THAT = Regex("""As long as you control exactly one (.+?), that (\w+) ((?:gets|has|can't) .+)\.""")
    // dtk chunk 08a: "You may cast this creature from your graveyard if you pay {1} more to cast it for each other creature card in your graveyard."
    // (Risen Executioner)
    val MAY_CAST_SELF_FROM_GRAVEYARD_PAYING_MORE = Regex("""You may cast (.+?) from your graveyard if you pay ((?:\{[^}]+\})+) more to cast it(?: for each (.+))?\.""")
    // dtk chunk 08a: "can block Dragons as though it had reach" (Dragon Hunter)
    val CAN_BLOCK_AS_THOUGH_REACH = Regex("""can block (.+) as though (?:it|they) had reach""")
    // dtk chunk 08a: "the number of cards exiled this way" about the cards an activation cost exiled (Corpseweft)
    val NUMBER_OF_CARDS_EXILED_THIS_WAY = Regex("""(twice )?the number of cards exiled this way""")
    // dtk chunk 08b: "Permanents you control can't be the targets of blue or black spells your opponents control this turn." (Display of Dominance)
    // zen chunk 01: "Target creature can't be the target of spells or abilities your opponents control this turn." (Vines of Vastwood)
    val CANT_BE_TARGETS_THIS_TURN =
        Regex("""(.+?) can't be the targets? of (.+? spells(?: your opponents control)?|spells or abilities your opponents control) this turn\.""")
    // dtk chunk 08b: "Volcanic Vision deals damage equal to that card's mana value to each creature your opponents control."
    val DEALS_THAT_CARDS_NUMBER_TO_EACH = Regex("""(.+?) deals damage equal to that card's (power|toughness|mana value) to each (.+)\.""")
    // dtk chunk 09: "That creature gains haste." with no duration (Swift Warkite)
    val THAT_GAINS = Regex("""[Tt]hat (?:creature|permanent) gains ([a-z ,]+)\.""")
    // dtk chunk 09: "You may look at each face-down creature that's attacking or blocking." (Revealing Wind)
    val LOOK_AT_EACH_FACE_DOWN = Regex("""[Ll]ook at each (face-down .+)\.""")
    // dtk chunk 09: "you may put it on your choice of the top or bottom of its owner's library." (Arashin Sovereign)
    val PUT_IT_ON_YOUR_CHOICE_OF_TOP_OR_BOTTOM = Regex("""[Pp]ut it on your choice of the top or bottom of its owner's library\.""")
    // dtk chunk 09: "Turn this enchantment face down." (Obscuring Aether)
    val TURN_SELF_FACE_DOWN = Regex("""[Tt]urn (.+?) face down\.""")
    // dtk chunk 09: "where X is the toughness of the card returned this way" (Foul Renewal)
    val NUMBER_OF_RETURNED_CARD = Regex("""the (power|toughness|mana value) of the card returned this way""")
    // dtk chunk 09: "an opponent casts a creature or planeswalker spell with the same name as a card in their graveyard" (Dragonlord Kolaghan)
    val CASTS_SAME_NAME_AS_IN_GRAVEYARD = Regex("""(?:(you) cast|(an opponent|a player) casts) an? (.+?) (?:with|that has) the same name as a card in (your|their) graveyard""")
    // dtk fixes 3: "Those creatures gain indestructible until end of turn." / "Untap those creatures." about the objects an instruction counted (Inspiring Call)
    val THOSE_DO = Regex("""Those ([A-Za-z]+s) ((?:get|gain|can't|don't) .+\.)""")
    val TAP_THOSE = Regex("""(Tap|Untap) those ([A-Za-z]+s)\.""")
    /** The keywords whose cost is an alternative one a spell is cast for (CR 118.9), recorded as paid on the spell. */
    val ALTERNATIVE_COST_KEYWORDS: Map<String, KeywordKind> = listOf(Keyword.Dash.Kind, Keyword.Blitz.Kind, Keyword.Evoke.Kind, Keyword.Flashback.Kind)
        .associateBy { it.text }
}
