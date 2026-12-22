package arcanum.parser

import arcanum.api.Condition
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Zone

/** DOM (Dominaria) wordings, read by the dom rules in [Sentences] and [DomPhrases]. */
internal object Dom {
    // dom chunk 03: Two-Headed Giant, "If both coins come up heads, this creature gains double strike until end of turn." after "flip two coins"
    val IF_BOTH_COINS_COME_UP = Regex("""If both coins come up (heads|tails), (.+)""")
    // dom chunk 03: Demonlord Belzenlok, "exile cards from the top of your library until you exile a nonland card, then put that card into your
    // hand. If the card's mana value is 4 or greater, repeat this process. Demonlord Belzenlok deals 1 damage to you for each card put into your
    // hand this way."
    val EXILE_UNTIL_TO_HAND_REPEAT_IF_DAMAGE_FOR_EACH = Regex(
        """((?:[Ee]xile|[Rr]eveal) cards from the top of your library until you (?:exile|reveal) an? .+?, then put that card into your hand\.) If the card's mana value is (\d+) or greater, repeat this process\. (.+?) deals (\d+) damage to you for each card put into your hand this way\.""")

    // dom chunk 03: Rampaging Cyclops, "two or more creatures are blocking it" (blocking this creature, CR 509.1h)
    val N_OR_MORE_ARE_BLOCKING = Regex("""(\w+) or more (.+?) are blocking (it|this creature)""")
    // dom chunk 03: Darigaaz Reincarnated, "this card is exiled with an egg counter on it"
    val IS_EXILED_WITH_COUNTER = Regex("""(.+?) is exiled with an? (\S+) counter on it""")
}

/** dom: condition phrases; regexes in [Dom]. */
internal object DomPhrases {
    fun condition(text: String, self: Set<String>): Condition? {
        fun isSelf(t: String) = t in self || t.replaceFirstChar { it.lowercase() } in self || t == "this card"
        // dom chunk 03: Rampaging Cyclops, "two or more creatures are blocking it" (the creatures blocking this one, CR 509.1h)
        Dom.N_OR_MORE_ARE_BLOCKING.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            // "it" only where the caller names this object so ("This creature gets -2/-0 as long as …")
            if (!isSelf(m.groupValues[3])) return null
            return Condition.Exists(Filters.all(Filters.noun(m.groupValues[2]) ?: return null, ObjectFilter.Blocking(Objects.Self)), atLeast = n)
        }
        // dom chunk 03: Darigaaz Reincarnated, "if this card is exiled with an egg counter on it" (this card in exile, so the ability functions
        // there, CR 113.6, 603.4)
        Dom.IS_EXILED_WITH_COUNTER.matchEntire(text)?.let { m ->
            if (!isSelf(m.groupValues[1])) return null
            return Condition.ObjectMatches(Objects.Self, Filters.all(ObjectFilter.InZone(Zone.Exile),
                ObjectFilter.HasCounter(Counters.kind(m.groupValues[2]) ?: return null, atLeast = 1)))
        }
        return null
    }
}
