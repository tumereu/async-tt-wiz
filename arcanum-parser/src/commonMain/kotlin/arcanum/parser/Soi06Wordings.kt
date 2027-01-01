package arcanum.parser

import arcanum.api.Condition
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Value

/** Shadows over Innistrad (soi) chunk 06: regular expressions of the wordings read in [Sentences], and the phrases [Conditions] and [Values] read. */
internal object Soi06 {
    // Liliana's Indignation: "Target player loses 2 life for each creature card put into your graveyard this way." after a mill; m20 chunk 02a: Gorging
    // Vulture, "You gain 1 life for each creature card milled this way."; gtc chunk 12: "You draw a card for each creature card put into their graveyard
    // this way."
    val FOR_EACH_MILLED_THIS_WAY = Regex("""(.+) for each (.+?) (put into (?:your|their|a) graveyard|milled) this way\.""")
    // Goldnight Castigator: "If a source would deal damage to you, it deals double that damage to you instead."; also "… would deal combat damage to a
    // player" (Charging Tuskodon), "… noncombat damage to a permanent or player while …" (Fear of Burning Alive), "it deals triple that damage" (City on
    // Fire), "it deals twice that much damage" (Neriv), "that source deals double that damage to that player or permanent" (Gisela)
    val WOULD_DEAL_MULTIPLIED = Regex("""If (.+?) would deal (combat |noncombat )?damage(?: to (.+?))?(?: while (.+?))?, (?:it|that source) deals """ +
        """(?:(double|triple) that damage|twice that much damage)(?: to (.+?))? instead\.""")
    /** The name of each object dealt damage this way, in what happens to it. */
    const val DEALT_DAMAGE = "dealt damage"
    // Burn from Within, after "If a creature is dealt damage this way, it loses indestructible until end of turn."
    const val THAT_CREATURE_WOULD_DIE_EXILE = "If that creature would die this turn, exile it instead."
    // Corrupted Grafstone: "Choose a color of a card in your graveyard. Add one mana of that color."; Meteor Crater: "… of a permanent you control. …"
    val CHOOSE_A_COLOR_OF = Regex("""Choose a color of an? (.+)\.""")
    val ADD_MANA_OF_THAT_COLOR = Regex("""Add (\w+) mana of that color(?: for each (.+))?\.""") // bng chunk 05b: for each
    // Harness the Storm: "target card with the same name as that spell"
    val WITH_SAME_NAME_AS_THAT = Regex("""(.+?) with the same name as (that (?:card|spell|creature|permanent))""")

    // Fevered Visions: "the player is your opponent and has four or more cards in hand"
    private val PLAYER_IS_YOUR_OPPONENT = Regex("""(?:the|that) player is (?:your|an) opponent(?: and (has .+))?""")
    // Sorin, Grim Nemesis: "the highest life total among all players"; znr chunk 01: "… among players"; Malignus: "… among your opponents"
    private val HIGHEST_LIFE_TOTAL = Regex("""the (?:highest|greatest) life total among (players|all players|your opponents)""")

    /** A condition ("if …"): the player is the triggering event's, an opponent of this object's controller. */
    fun condition(text: String, self: Set<String>): Condition? {
        PLAYER_IS_YOUR_OPPONENT.matchEntire(text)?.let { m ->
            val opponent = Condition.PlayerMatches(Players.EventPlayer, PlayerFilter.Opponent)
            if (m.groupValues[1].isEmpty()) return opponent
            return Condition.And(listOf(opponent, Conditions.condition("that player ${m.groupValues[1]}", self) ?: return null))
        }
        return null
    }

    /** A number: the greatest of those players' life totals (CR 119.1). */
    fun value(text: String): Value? = HIGHEST_LIFE_TOTAL.matchEntire(text)?.let { m ->
        Value.GreatestFor(Players.Each(if (m.groupValues[1] == "your opponents") PlayerFilter.Opponent else PlayerFilter.Any), Value.LifeOf(Players.Tested))
    }
}
