package arcanum.parser

import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.Measure
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Zone

/** zen: phrases read by [Conditions]: what the Traps ask about the turn so far. */
internal object ZenPhrases {
    private const val BY_AN_OPPONENT = "by a spell or ability an opponent controlled"
    private val HAD_ENTER = Regex("""an opponent had (?:an?|(\w+) or more) (.+?) enter the battlefield under their control this turn""")
    private val HAD_CARDS_PUT_INTO_GRAVEYARD = Regex("""an opponent had (\w+) or more (?:(.+) )?cards put into their graveyard from anywhere this turn""")
    private val SPELL_WAS_COUNTERED = Regex("""an? ((?:.+ )?spell) you cast this turn was countered $BY_AN_OPPONENT""")
    private val PERMANENT_WAS_DESTROYED = Regex("""an? (.+?) under your control was destroyed this turn $BY_AN_OPPONENT""")

    private val opponentControlled = ObjectFilter.ControlledBy(PlayerFilter.Opponent)

    fun condition(text: String): Condition? {
        // zen chunk 04a: a search of their own library, one that finds nothing too (CR 701.23a, b)
        if (text == "an opponent searched their library this turn") return happened(EventPattern.Search(PlayerFilter.Opponent, ownLibrary = true))
        // zen chunk 04a: "an opponent had an artifact enter …", "two or more creatures": under whose control they entered (CR 110.2a); several at once are
        // one event, so the permanents are counted
        HAD_ENTER.matchEntire(text)?.let { m ->
            val noun = Filters.noun(m.groupValues[2]) ?: return null
            fun entered(who: PlayerFilter) = EventPattern.ZoneChange(Filters.all(noun, ObjectFilter.ControlledBy(who)), to = Zone.Battlefield)
            if (m.groupValues[1].isEmpty()) return happened(entered(PlayerFilter.Opponent))
            return opponentDid(Numbers.count(m.groupValues[1]) ?: return null, Measure.Objects, ::entered)
        }
        // zen chunk 04a: cards, not tokens, each put into its owner's graveyard (CR 108.2b, 404.1)
        HAD_CARDS_PUT_INTO_GRAVEYARD.matchEntire(text)?.let { m ->
            val card = ObjectFilter.Category(ObjectCategory.Card)
            val cards = if (m.groupValues[2].isEmpty()) card else Filters.all(Filters.noun(m.groupValues[2] + " cards") ?: return null, card)
            return opponentDid(Numbers.count(m.groupValues[1]) ?: return null, Measure.Objects) { who ->
                EventPattern.ZoneChange(Filters.all(cards, ObjectFilter.OwnedBy(who)), to = Zone.Graveyard)
            }
        }
        // zen chunk 04a: "a creature spell you cast this turn was countered by …" (CR 701.6a): cast by you, whoever controlled it since; a copy wasn't
        // cast (CR 707.10)
        SPELL_WAS_COUNTERED.matchEntire(text)?.let { m ->
            val noun = Filters.noun(m.groupValues[1]) ?: return null
            return happened(EventPattern.Countered(Filters.all(noun, ObjectFilter.WasCast(by = PlayerFilter.You)), causedBy = opponentControlled))
        }
        // zen chunk 04a: "a noncreature permanent under your control was destroyed this turn by …" (CR 701.8a)
        PERMANENT_WAS_DESTROYED.matchEntire(text)?.let { m ->
            val noun = Filters.noun(m.groupValues[1]) ?: return null
            return happened(EventPattern.Destroyed(Filters.all(noun, ObjectFilter.ControlledBy(PlayerFilter.You)), causedBy = opponentControlled))
        }
        return null
    }

    /** [event] happened this turn, once or more. */
    private fun happened(event: EventPattern): Condition = Condition.HappenedThisTurn(event, atLeast = 1, measure = Measure.Events)

    /** One opponent did it all: [event], about that player, [atLeast] times this turn, not the opponents together. */
    private fun opponentDid(atLeast: Int, measure: Measure, event: (PlayerFilter) -> EventPattern): Condition =
        Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent,
            PlayerFilter.Where(Condition.HappenedThisTurn(event(PlayerFilter.Is(Players.Tested)), atLeast, measure)))), atLeast = 1)
}
