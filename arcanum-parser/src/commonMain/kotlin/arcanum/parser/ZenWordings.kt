package arcanum.parser

import arcanum.api.Choice
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.Measure
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** zen: phrases read by [Conditions]: what the Traps ask about the turn so far and about the combat. */
internal object ZenPhrases {
    private const val BY_AN_OPPONENT = "by a spell or ability an opponent controlled"
    private val HAD_ENTER = Regex("""an opponent had (?:an?|(\w+) or more) (.+?) enter the battlefield under their control this turn""")
    private val HAD_CARDS_PUT_INTO_GRAVEYARD = Regex("""an opponent had (\w+) or more (?:(.+) )?cards put into their graveyard from anywhere this turn""")
    private val SPELL_WAS_COUNTERED = Regex("""an? ((?:.+ )?spell) you cast this turn was countered $BY_AN_OPPONENT""")
    private val PERMANENT_WAS_DESTROYED = Regex("""an? (.+?) under your control was destroyed this turn $BY_AN_OPPONENT""")
    private val ARE_ATTACKING = Regex("""(?:exactly (\w+)|(\w+) or more) (\w+) (?:is|are) attacking""")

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
        // zen chunk 04b: "exactly one creature is attacking", "four or more creatures are attacking": now, whoever or whatever each attacks (CR 508.1k, 506.4)
        ARE_ATTACKING.matchEntire(text)?.let { m ->
            val attackers = Filters.noun("attacking " + m.groupValues[3]) ?: return null
            if (m.groupValues[1].isEmpty()) return Condition.Exists(attackers, atLeast = Numbers.count(m.groupValues[2]) ?: return null)
            return Condition.Compare(Value.Count(Objects.Each(attackers)), Comparison.Equal, Value.Fixed(Numbers.count(m.groupValues[1]) ?: return null))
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

/**
 * zen chunk 08: [steps] with "the chosen color" meaning the one they have a player choose as the ability resolves ("Choose a color. All creatures
 * gain protection from the chosen color until end of turn.", CR 608.2c, 608.2d). A phrase read by itself takes it for the color its permanent
 * remembers ("As this creature enters, choose a color.", CR 607.2d), which only an ability that chooses none itself can mean.
 */
internal fun withOwnChosenColor(steps: List<Step>): List<Step> {
    val json = Json
    val serializer = ListSerializer(Step.serializer())
    val before = json.encodeToJsonElement(serializer, steps)
    val color = json.encodeToJsonElement(Choice.serializer(), Choice.Color()).jsonObject["type"]
    val choose = json.encodeToJsonElement(Step.serializer(), Step.Choose(Choice.Color(), bind = "color", chooser = Players.You)).jsonObject["type"]
    val names = mutableSetOf<String>()
    fun find(e: JsonElement) {
        if (e is JsonObject && e["type"] == choose && (e["choice"] as? JsonObject)?.get("type") == color && e["remember"]?.jsonPrimitive?.booleanOrNull != true)
            e["bind"]?.jsonPrimitive?.contentOrNull?.let { names += it }
        when (e) { is JsonObject -> e.values.forEach(::find); is JsonArray -> e.forEach(::find); else -> {} }
    }
    find(before)
    val name = names.singleOrNull() ?: return steps
    val remembered = json.encodeToJsonElement(ColorRef.serializer(), ColorRef.Remembered("color"))
    val chosen = json.encodeToJsonElement(ColorRef.serializer(), ColorRef.Chosen(name))
    fun named(e: JsonElement): JsonElement = when {
        e == remembered -> chosen
        e is JsonObject -> JsonObject(e.mapValues { named(it.value) })
        e is JsonArray -> JsonArray(e.map(::named))
        else -> e
    }
    val after = named(before)
    return if (after == before) steps else json.decodeFromJsonElement(serializer, after)
}
