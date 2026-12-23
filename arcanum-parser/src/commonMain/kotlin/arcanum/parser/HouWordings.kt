package arcanum.parser

import arcanum.api.EventPattern
import arcanum.api.Measure
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.Value

/** HOU (Hour of Devastation) wordings, read by the hou rules in [Sentences] and [HouPhrases]. */
internal object Hou {
    // hou chunk 01: Hollow One, "the number of cards you've cycled or discarded this turn" (also without "cycled or")
    val CARDS_DISCARDED_THIS_TURN = Regex("""the number of cards you've (?:cycled or )?discarded this turn""")
    // hou chunk 01: Imaginary Threats, "creatures target opponent controls" (a noun with its player target)
    val TARGET_PLAYER_CONTROLS = Regex("""(.+?) target (opponent|player) controls""")
    // hou chunk 01: Imaginary Threats, "During that player's next untap step, creatures they control don't untap."
    val DURING_THAT_PLAYERS_NEXT_UNTAP_DONT_UNTAP = Regex("""During that player's next untap step, (.+?) they control (?:don't|doesn't) untap\.""")
    // hou chunk 03: Refuse, "Refuse deals damage to target spell's controller equal to that spell's mana value."
    val DEALS_DAMAGE_TO_TARGETS_CONTROLLER_EQUAL = Regex("""(.+?) deals damage to target (spell|creature|permanent)'s controller equal to that \2's (mana value|power|toughness)\.""")
    // hou chunk 04: Fraying Sanity, "enchanted player mills X cards, where X is the number of cards put into their graveyard from anywhere this
    // turn." ("their": the player who mills)
    val MILLS_X_PUT_INTO_THEIR_GRAVEYARD = Regex("""(.+?) mills X cards, where X is the number of (.+?) (?:that were )?put into their graveyard from (anywhere|the battlefield) this turn\.""")
    // hou chunk 04: Overwhelming Splendor, "Enchanted player can't activate abilities that aren't mana abilities or loyalty abilities."
    val CANT_ACTIVATE_NON_MANA = Regex("""(.+?) can't activate abilities that aren't mana abilities( or loyalty abilities)?\.""")
}

internal object HouPhrases {
    fun value(text: String): Value? {
        // hou chunk 01: Hollow One, "the number of cards you've cycled or discarded this turn": cycling a card discards it (CR 702.29a, 702.29c),
        // so these are the cards you've discarded this turn, a cycled card once (CR 702.29d)
        if (Hou.CARDS_DISCARDED_THIS_TURN.matches(text))
            return Value.EventsThisTurn(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.You), Measure.Objects)
        return null
    }
}
