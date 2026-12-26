package arcanum.parser

import arcanum.api.Condition
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.Zone

/** OGW (Oath of the Gatewatch) chunk 02 wordings: payments, combat, copies and groups; read by the ogw rules in [Sentences]. */
internal object OgwKeyword {
    // ogw chunk 02: Stoneforge Masterwork: "for each other creature you control that shares a creature type with it" ("it": the equipped creature)
    val SHARES_WITH_IT = Regex("""(other .+?) that shares a (creature type|color|card type) with it""")
    // ogw chunk 02: Remorseless Punishment: the ways to pay, each with its own verb: "discards two cards or sacrifices a creature or planeswalker of
    // their choice"
    val OR_BEFORE_A_VERB = Regex(""" or (?=(?:sacrifice|discard|pay|exile|return)s? )""")
    val OR = Regex(" or ")
    // ogw chunk 02: Dazzling Reflection: "You gain life equal to target creature's power."
    val LIFE_EQUAL_TO_TARGETS = Regex("""You (gain|lose) life equal to target (.+?)'s (power|toughness|mana value)\.""")
    // ogw chunk 02: Dazzling Reflection: "The next time that creature would deal damage this turn, prevent that damage."
    val NEXT_TIME_WOULD_DEAL_DAMAGE_PREVENT = Regex("""[Tt]he next time (that creature|target .+?) would deal damage this turn, prevent that damage\.""")
    // ogw chunk 02: Deceiver of Form: "If a creature card is revealed this way, …" after one card was revealed
    val IF_REVEALED_THIS_WAY = Regex("""If (an? [^,]+? card) is revealed this way, (.+)""")
    // ogw chunk 02: Sylvan Advocate: "This creature and land creatures you control get +2/+2."
    val SELF_AND_GROUP = Regex("""([^,.]+?) and ([^,.]+? you control) ((?:get|have|gain|can't) .+)""")

    /** ogw chunk 02: General Tazri: a group's change by a number of that group ("…, where X is the number of colors among those creatures."). */
    private val GROUP_GETS_X_AMONG_THOSE = Regex(
        """^([A-Z][^.,"]*? you control) (get [+-]X/[+-]X[^.,"]*? until end of turn), where X is ([^.,"]+?) among those (?:creatures|permanents)\.""")

    /** [text] with "those creatures" of [GROUP_GETS_X_AMONG_THOSE] named as the sentence names them, for the "where X is" readers. */
    fun namingThose(text: String): String = GROUP_GETS_X_AMONG_THOSE.replace(text) { m ->
        val (group, change, number) = m.destructured
        val named = listOf(group.replaceFirstChar { it.lowercase() }, group).firstOrNull { Filters.noun(it) != null }
        if (named == null) m.value else "$group $change, where X is $number among $named."
    }

    private const val A_ZONE = "(?:in exile|in your hand|in your graveyard|on the battlefield)"
    private val OWN_IN_EACH_ZONE = Regex("""you own an? (.+?) ($A_ZONE(?:, $A_ZONE)+), and ($A_ZONE)""")

    /** Conditions, tried by [Conditions]. */
    fun condition(text: String): Condition? {
        // ogw chunk 02: Hedron Alignment: "you own a card named Hedron Alignment in exile, in your hand, in your graveyard, and on the battlefield": one in
        // each of those zones; on the battlefield too it is a card, never a token (CR 108.2b)
        OWN_IN_EACH_ZONE.matchEntire(text)?.let { m ->
            val card = Filters.noun(m.groupValues[1]) ?: return null
            return Condition.And((m.groupValues[2].split(", ") + m.groupValues[3]).map { where ->
                val zone = when (where) { "in exile" -> Zone.Exile; "in your hand" -> Zone.Hand; "in your graveyard" -> Zone.Graveyard; else -> Zone.Battlefield }
                Condition.Exists(Filters.all(card, ObjectFilter.Category(ObjectCategory.Card), ObjectFilter.InZone(zone), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 1)
            })
        }
        return null
    }
}
