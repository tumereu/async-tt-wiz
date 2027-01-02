package arcanum.engine.decision

import arcanum.api.CardType
import arcanum.api.CardTypeRef
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Cost
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.KeywordAction
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Status
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.resolution.Effects

/**
 * A way to pay a cost in words, for the choice between the ways of a [CostPart.OneOf] ("sacrifice a creature or pay 5 life", CR 118.12, 601.2b): what
 * its payer does, with the objects and the amount ("Sacrifice a creature", "Pay 5 life").
 *
 * Null when a part of it says something these words don't (a filter with no words here, objects known only as it is paid), never a part said wrongly:
 * an asker then names the way as it names a cost elsewhere.
 */
internal object CostWords {
    /** "flying", "islandwalk", "protection from black": the keyword [filter] asks for. */
    fun keywordWord(filter: ObjectFilter.HasKeyword): String {
        val word = filter.keyword.id.replace('-', ' ')
        return when (val quality = filter.quality) {
            is ObjectFilter.Sub -> (quality.subtype as? SubtypeRef.Literal)?.subtype?.name?.takeIf { filter.keyword == arcanum.api.Keyword.Landwalk.Kind }?.lowercase()?.plus("walk")
            is ObjectFilter.OfColor -> color(quality)?.let { "$word from $it" }
            else -> null
        } ?: word
    }

    /** [cost] in words; [value] is an amount's value where it is paid. */
    fun of(cost: Cost, value: (Value) -> Int): String? {
        val parts = cost.parts.map { of(it, value) ?: return null }.ifEmpty { return null }
        return listed(parts.take(1) + parts.drop(1).map { p -> p.replaceFirstChar { it.lowercase() } })
    }

    // dka
    /** [cost] as a keyword's line says it after the keyword when it is only mana ("{2}", "{2} or {B}"), else null. */
    fun mana(cost: Cost): String? = when (val part = cost.parts.singleOrNull()) {
        is CostPart.Mana -> part.cost.toString().takeIf { part.times == null && part.timesChosenAs == null }
        is CostPart.OneOf -> part.options.map { mana(it) ?: return null }.joinToString(" or ")
        else -> null
    }

    /** [cost] as a keyword's line prints it after the dash ("Sacrifice an artifact", "{2}, Pay 2 life"), an amount known only as it is paid said as it is found;
     * null when a part of it says something these words don't. */
    fun printed(cost: Cost): String? = cost.parts.map { part ->
        when (part) {
            is CostPart.Mana -> mana(Cost(listOf(part)))
            CostPart.TapSelf -> "{T}"
            CostPart.UntapSelf -> "{Q}"
            else -> {
                var known = true
                val said = of(part) { amount -> (amount as? Value.Fixed)?.value ?: 0.also { known = false } }
                if (known) said else if (part == PAY_ITS_POWER) "Pay life equal to this creature's power" else null
            }
        } ?: return null
    }.ifEmpty { return null }.joinToString(", ")

    /** The sentence of an equip ability's line that changes its cost ("This ability costs {1} less to activate for each color of the creature it targets.", CR 601.2f);
     * null when it counts something these words don't say. */
    fun equipChange(change: CostChange): String? {
        val each = when (val times = change.times) {
            is Value.Of -> ((times.property as? NumericProperty.Counters)?.kind?.let { "${Effects.counterLabel(it)} counter on the creature it targets" })
                .takeIf { times.objects == EQUIPPED && times.how == Combine.Single }
            is Value.CountDistinct -> "color of the creature it targets".takeIf { times.objects == EQUIPPED && times.quality == SharedQuality.Color }
            is Value.Count -> (times.objects as? Objects.Each)?.filter?.let(::eachYouControl)
            else -> null
        } ?: return null
        return "This ability costs ${change.mana} ${if (change is CostChange.Less) "less" else "more"} to activate for each $each."
    }

    private val EQUIPPED = Objects.Target("creature")

    /** "other Equipment you control"; null unless [filter] asks for your permanents in words known here. */
    private fun eachYouControl(filter: ObjectFilter): String? {
        if (ObjectFilter.ControlledBy(PlayerFilter.You) !in (filter as? ObjectFilter.And)?.all.orEmpty()) return null
        val one = words(filter, Zone.Battlefield)?.said(Amount(1), Zone.Battlefield, whose = YOU_CONTROL) ?: return null
        return if (one.startsWith("another ")) "other " + one.removePrefix("another ") else one.substringAfter(' ')
    }

    private val PAY_ITS_POWER = CostPart.PayLife(Value.Of(arcanum.api.NumericProperty.Power, Objects.Self, arcanum.api.Combine.Single))

    /** The noun of one permanent [filter] asks for, without an article ("legendary creature", "Shaman, Warlock, or Wizard"); null without words for it. */
    fun noun(filter: ObjectFilter): String? {
        if (filter is ObjectFilter.CommanderOf) return "commander"
        val parts = (filter as? ObjectFilter.And)?.all ?: listOf(filter)
        if (parts.any { it is ObjectFilter.CommanderOf }) return "commander"
        val all = words(filter, Zone.Battlefield) ?: return null
        val kinds = if (all.either.size > 2) Words(all.before, listOf(TYPE to all.either.dropLast(1).joinToString(", ") + ", or " + all.either.last()), after = all.after) else all
        return kinds.said(Amount(1), Zone.Battlefield)?.substringAfter(' ')
    }

    private fun of(part: CostPart, value: (Value) -> Int): String? {
        fun amount(of: Value): Amount = if (of is Value.Announced) Amount(null, of.name) else Amount(value(of))
        fun objects(what: CostObjects, zone: Zone, state: String? = null, whose: String? = null): String? =
            objects(what, zone, ::amount, state, whose)
        // What is used from [zone], said with where it is
        fun from(what: CostObjects, zone: Zone): String? = whose(zone)?.let { objects(what, zone, whose = it) }
        return when (part) {
            is CostPart.Mana -> "Pay ${part.cost}".takeIf { part.times == null && part.x == null && part.timesChosenAs == null }
            CostPart.ItsManaCost -> "Pay its mana cost"
            is CostPart.Waterbend -> "Waterbend ${part.cost}".takeIf { part.x == null }
            is CostPart.PayLife -> "Pay ${amount(part.amount).digits} life"
            // CR 107.14: "{E}{E}", "eight {E}"
            is CostPart.PayEnergy -> amount(part.amount).let { n -> "Pay " + if (n.count in 1..5) "{E}".repeat(n.count!!) else "${n.words} {E}" }
            CostPart.TapSelf -> "Tap this permanent"
            CostPart.UntapSelf -> "Untap this permanent"
            is CostPart.TapObjects -> objects(part.what, Zone.Battlefield, "untapped", YOU_CONTROL)?.let { "Tap $it" }
            is CostPart.UntapObjects -> objects(part.what, Zone.Battlefield, "tapped", YOU_CONTROL)?.let { "Untap $it" }
            is CostPart.Sacrifice -> objects(part.what, Zone.Battlefield)?.let { "Sacrifice $it" }
            is CostPart.Discard -> objects(part.what, Zone.Hand)?.let { "Discard $it" + if (part.random) " at random" else "" }
            is CostPart.Exile -> if (part.alsoFrom.isEmpty()) from(part.what, part.from)?.let { "Exile $it" } else null
            is CostPart.Reveal -> from(part.what, Zone.Hand)?.let { "Reveal $it" }
            is CostPart.PutOnBottomOfLibrary -> from(part.what, part.from)?.let { "Put $it on the bottom of your library" }
            is CostPart.ReturnToHand -> from(part.what, Zone.Battlefield)?.let {
                "Return $it to ${if (one(part.what, ::amount)) "its" else "their"} owner's hand" }
            is CostPart.RemoveCounters -> counters(part.kind, amount(part.amount))?.let { counters ->
                when {
                    part.from == CostObjects.Self -> "Remove $counters"
                    part.distributed -> null
                    else -> from(part.from, Zone.Battlefield)?.let { "Remove $counters from $it" }
                }
            }
            is CostPart.PutCounters -> counters(part.kind, amount(part.amount))?.let { counters ->
                from(part.on, Zone.Battlefield)?.let { "Put $counters on $it" } }
            is CostPart.GetCounters -> counters(part.kind, amount(part.amount))?.let { "Get $it" }
            is CostPart.Mill -> counted(amount(part.count), "card", "cards")?.let { "Mill $it" }
            is CostPart.Action -> action(part.action, ::amount)
            else -> null
        }
    }

    private fun action(action: KeywordAction, amount: (Value) -> Amount): String? = when (action) {
        // CR 701.4a
        is KeywordAction.Behold -> amount(action.count).let { n ->
            words(action.filter, Zone.Battlefield)?.said(n, Zone.Battlefield)?.let {
                "Behold $it (reveal from your hand or choose ${if (n.one) "one" else "ones"} you control)" }
        }
        is KeywordAction.Blight -> amount(action.count).takeIf { action.players == Players.You }?.let { n ->
            counters(CounterKind.PowerToughness(-1, -1), n)?.let { "Blight ${n.digits} (put $it on a creature you control)" }
        }
        KeywordAction.Forage -> "Forage"
        is KeywordAction.CollectEvidence -> "Collect evidence ${amount(action.amount).digits}"
        else -> null
    }

    private const val YOU_CONTROL = "you control"

    /** Where the payer's objects of [zone] are, said after what they are. */
    private fun whose(zone: Zone): String? = when (zone) {
        Zone.Battlefield -> YOU_CONTROL
        Zone.Hand -> "from your hand"
        Zone.Graveyard -> "from your graveyard"
        Zone.Library -> "from your library"
        else -> null
    }

    // ---- Amounts

    /** An amount: [count], or null for one said by its [name]: one announced later in the cast ("X"), "any number of". */
    private class Amount(val count: Int?, private val name: String = "") {
        val one: Boolean get() = count == 1
        val digits: String get() = count?.toString() ?: name
        val words: String get() = if (count == null) name else NUMBERS.getOrNull(count) ?: "$count"
    }

    private val NUMBERS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")

    /** "a card", "two cards", "X cards"; null for none. */
    private fun counted(n: Amount, singular: String, plural: String?): String? = when {
        n.one -> "${article(singular)} $singular"
        n.count != null && n.count < 1 -> null
        else -> plural?.let { "${n.words} $it" }
    }

    private fun counters(kind: CounterKind?, n: Amount): String? {
        val named = when (kind) {
            null -> ""
            is CounterKind.Keyword -> kind.keyword.id.replace('-', ' ') + " "
            else -> Effects.counterLabel(kind) + " "
        }
        return counted(n, "${named}counter", "${named}counters")
    }

    /** "an Elf", "a Unicorn". */
    private fun article(words: String): String =
        if (words.first().lowercaseChar() in "aeiou" && !words.startsWith("Uni") && !words.startsWith("Utr")) "an" else "a"

    private fun listed(parts: List<String>): String = when (parts.size) {
        1 -> parts.single()
        2 -> parts.joinToString(" and ")
        else -> parts.dropLast(1).joinToString(", ") + ", and " + parts.last()
    }

    // ---- Objects

    private fun one(what: CostObjects, amount: (Value) -> Amount): Boolean =
        what == CostObjects.Self || (what as? CostObjects.Choose)?.count?.let(amount)?.one == true

    /** [what] in [zone]: "a creature", "two other artifacts", "an untapped artifact you control"; [state] is said of each of them, [whose] of where they
     * are. */
    private fun objects(what: CostObjects, zone: Zone, amount: (Value) -> Amount, state: String?, whose: String?): String? = when (what) {
        CostObjects.Self -> if (zone == Zone.Battlefield) "this permanent" else listOfNotNull("this card", whose).joinToString(" ")
        is CostObjects.These -> null
        is CostObjects.Choose -> {
            val count = what.count
            val total = what.total
            when {
                what.shared != null || what.distinct != null || what.upTo || total != null && (count != null || total.exactly) -> null
                else -> words(what.filter, zone)?.said(
                    if (count != null) amount(count) else Amount(null, what.atLeast?.let { "${Amount(it).words} or more" } ?: "any number of"),
                    zone, state, whose, total?.let { "with total ${Texts.property(it.property)} ${amount(it.atLeast).digits} or more" })
            }
        }
    }

    /**
     * A filter's words: [before] the noun, each with its place in the printed order; the kinds the object has together ([kinds]: "artifact creature") or
     * one of ([either]: "creature or enchantment"), none for any; what follows the noun ([after]: "with flying"); [other]: "another".
     */
    private class Words(
        val before: List<Pair<Int, String>> = emptyList(), val kinds: List<Pair<Int, String>> = emptyList(), val either: List<String> = emptyList(),
        val after: List<String> = emptyList(), val other: Boolean = false,
    ) {
        /** Both; null when their kinds can't be said together. */
        operator fun plus(more: Words): Words? =
            if (either.isNotEmpty() && (more.either.isNotEmpty() || more.kinds.isNotEmpty()) || kinds.isNotEmpty() && more.either.isNotEmpty()) null
            else Words(before + more.before, kinds + more.kinds, either + more.either, after + more.after, other || more.other)

        /** The noun phrase of [n] of them; [total]: what they add up to. */
        fun said(n: Amount, zone: Zone, state: String? = null, whose: String? = null, total: String? = null): String? {
            val inPlay = zone == Zone.Battlefield
            val kind = either.ifEmpty { listOf(kinds.sortedBy { it.first }.joinToString(" ") { it.second }).filter { it.isNotEmpty() } }
            val or = if (n.one) " or " else " and/or "
            val noun = when {
                !inPlay -> (kind.joinToString(or) + if (n.one) " card" else " cards").trim()
                kind.isEmpty() -> if (n.one) "permanent" else "permanents"
                n.one -> kind.joinToString(or)
                else -> kind.map { plural(it) ?: return null }.joinToString(or)
            }
            val adjectives = (listOfNotNull(state?.let { STATE to it }) + before).distinct().sortedBy { it.first }.map { it.second }
            val them = (adjectives + noun).joinToString(" ")
            val phrase = (if (other && n.one) "another $them" else counted(n, them, if (other) "other $them" else them)) ?: return null
            val with = after.joinToString(" and ").takeIf { it.isNotEmpty() }
            return ((if (inPlay) listOf(phrase, whose, with) else listOf(phrase, with, whose)) + total).filterNotNull().joinToString(" ")
        }
    }

    /** A noun of permanents in the plural; null for a subtype, whose plural may not be its name and an "s" ("Elves", "Samurai"). */
    private fun plural(noun: String): String? = "${noun}s".takeIf { noun.substringAfterLast(' ') in PERMANENTS }

    private val PERMANENTS = setOf("artifact", "battle", "creature", "enchantment", "land", "planeswalker", "token")

    // The order of the words before a noun ("another untapped nontoken legendary nonland blue creature") and of its kinds ("Food token", "Elf creature")
    private const val STATE = 0
    private const val MODIFIED = 1
    private const val TOKEN = 2
    private const val SUPERTYPE = 3
    private const val NOT_TYPE = 4
    private const val COLOR = 5
    private const val SUBTYPE = 0
    private const val TYPE = 1

    private fun words(filter: ObjectFilter, zone: Zone): Words? = when (filter) {
        ObjectFilter.Any -> Words()
        is ObjectFilter.And -> filter.all.fold(Words()) { all, one -> all + (words(one, zone) ?: return null) ?: return null }
        is ObjectFilter.Or -> either(filter.any.map { words(it, zone) ?: return null })
        is ObjectFilter.Not -> not(filter.filter)
        is ObjectFilter.Type -> type(filter)?.let { Words(kinds = listOf(TYPE to it)) }
        is ObjectFilter.Sub -> subtype(filter)?.let { Words(kinds = listOf(SUBTYPE to it)) }
        is ObjectFilter.Super -> Words(before = listOf(SUPERTYPE to supertype(filter.supertype)))
        is ObjectFilter.OfColor -> color(filter)?.let { Words(before = listOf(COLOR to it)) }
        ObjectFilter.Colorless -> Words(before = listOf(COLOR to "colorless"))
        ObjectFilter.Multicolored -> Words(before = listOf(COLOR to "multicolored"))
        ObjectFilter.Monocolored -> Words(before = listOf(COLOR to "monocolored"))
        ObjectFilter.Modified -> Words(before = listOf(MODIFIED to "modified"))
        is ObjectFilter.HasStatus -> if (filter.status == Status.Tapped) Words(before = listOf(STATE to "tapped")) else null
        // What the noun without another says already: a permanent on the battlefield, a card elsewhere (CR 109.2, 109.2a)
        is ObjectFilter.Category -> when (filter.category) {
            ObjectCategory.Permanent -> if (zone == Zone.Battlefield) Words() else Words(either = listOf("permanent"))
            ObjectCategory.Card -> if (zone == Zone.Battlefield) null else Words()
            ObjectCategory.Token -> if (zone == Zone.Battlefield) Words(kinds = listOf(TOKEN to "token")) else null
            else -> null
        }
        is ObjectFilter.HasKeyword -> Words(after = listOf("with ${keywordWord(filter)}"))
        is ObjectFilter.Power -> compared("power", filter.comparison, filter.value)
        is ObjectFilter.Toughness -> compared("toughness", filter.comparison, filter.value)
        is ObjectFilter.ManaValue -> compared("mana value", filter.comparison, filter.value)
        // The payer's own, as every cost's objects are (CR 118.3)
        is ObjectFilter.ControlledBy -> if (filter.players == PlayerFilter.You && zone == Zone.Battlefield) Words() else null
        is ObjectFilter.OwnedBy -> if (filter.players == PlayerFilter.You && zone != Zone.Battlefield) Words() else null
        is ObjectFilter.InZone -> if (filter.zone == zone) Words() else null
        else -> null
    }

    private fun not(filter: ObjectFilter): Words? = when (filter) {
        is ObjectFilter.Is -> if (filter.objects == Objects.Self) Words(other = true) else null
        is ObjectFilter.Type -> type(filter)?.let { Words(before = listOf(NOT_TYPE to "non$it")) }
        is ObjectFilter.Sub -> subtype(filter)?.let { Words(before = listOf(NOT_TYPE to "non-$it")) }
        is ObjectFilter.Super -> Words(before = listOf(SUPERTYPE to "non${supertype(filter.supertype)}"))
        is ObjectFilter.OfColor -> color(filter)?.let { Words(before = listOf(COLOR to "non$it")) }
        is ObjectFilter.Category -> if (filter.category == ObjectCategory.Token) Words(before = listOf(TOKEN to "nontoken")) else null
        is ObjectFilter.HasStatus -> if (filter.status == Status.Tapped) Words(before = listOf(STATE to "untapped")) else null
        is ObjectFilter.HasKeyword -> Words(after = listOf("without ${keywordWord(filter)}"))
        else -> null
    }

    /** "creature or enchantment", "blue or red"; null for alternatives of more than one word's kind. */
    private fun either(any: List<Words>): Words? = when {
        any.any { it.after.isNotEmpty() || it.other } -> null
        any.all { it.before.isEmpty() && it.kinds.size + it.either.size == 1 } -> Words(either = any.flatMap { w -> w.kinds.map { it.second } + w.either })
        any.all { it.before.size == 1 && it.kinds.isEmpty() && it.either.isEmpty() } && any.map { it.before.single().first }.distinct().size == 1 ->
            Words(before = listOf(any.first().before.single().first to any.joinToString(" or ") { it.before.single().second }))
        else -> null
    }

    private fun compared(what: String, comparison: Comparison, value: Value): Words? {
        val n = (value as? Value.Fixed)?.value ?: return null
        return Words(after = listOf("with $what " + when (comparison) {
            Comparison.Equal -> "$n"
            Comparison.AtMost -> "$n or less"
            Comparison.AtLeast -> "$n or greater"
            Comparison.Less -> "less than $n"
            Comparison.Greater -> "greater than $n"
            Comparison.NotEqual -> return null
        }))
    }

    private fun type(filter: ObjectFilter.Type): String? = (filter.cardType as? CardTypeRef.Literal)?.let {
        when (it.cardType) {
            CardType.Artifact -> "artifact"
            CardType.Battle -> "battle"
            CardType.Creature -> "creature"
            CardType.Enchantment -> "enchantment"
            CardType.Instant -> "instant"
            CardType.Kindred -> "kindred"
            CardType.Land -> "land"
            CardType.Planeswalker -> "planeswalker"
            CardType.Sorcery -> "sorcery"
            CardType.Dungeon -> "dungeon"
            CardType.Conspiracy -> "conspiracy"
        }
    }

    private fun subtype(filter: ObjectFilter.Sub): String? = (filter.subtype as? SubtypeRef.Literal)?.subtype?.name

    private fun supertype(supertype: Supertype): String = when (supertype) {
        Supertype.Basic -> "basic"
        Supertype.Legendary -> "legendary"
        Supertype.Snow -> "snow"
        Supertype.World -> "world"
    }

    private fun color(filter: ObjectFilter.OfColor): String? = when ((filter.color as? ColorRef.Literal)?.color) {
        null -> null
        Color.White -> "white"
        Color.Blue -> "blue"
        Color.Black -> "black"
        Color.Red -> "red"
        Color.Green -> "green"
    }
}
