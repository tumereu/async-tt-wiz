package org.asyncttwiz.automatum

import arcanum.api.Color
import arcanum.api.ManaPaymentWay
import arcanum.engine.decision.Answer
import arcanum.engine.decision.ManaUse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * STK-024 (owner playtest 2026-11-09): the ways one source can pay (a land of two colours, a creature with a mana ability and
 * convoke, several mana abilities) and which of them a tap on it takes: the sensible one ([sensible]), the one after which the
 * rest of the cost can still be paid, as the engine works it out; when the spell cares about the colours spent on it
 * (converge, sunburst, adamant, "if {R} was spent", [ColorCare]) the one that serves that first.
 */
object ManaWays {
    /** STK-024: what [payment] asks for: its cost, and the costs that may be paid instead, which other halves of its hybrid symbols leave of a reduced one
     * (CR 601.2b, 118.7e): "{W/B} or {U}"; an X only black mana may be spent on as {B}s. */
    fun costText(payment: arcanum.engine.decision.Decision.ManaPayment): String = (listOf(payment.cost) + payment.orCosts).joinToString(" or ") { it.shown().toString() }

    /** What a spell cares about in the colours of the mana spent to cast it. */
    sealed interface ColorCare {
        /** Nothing: any colour does. */
        data object None : ColorCare
        /** The number of colours spent (converge, sunburst): a colour not spent yet serves it. */
        data object Distinct : ColorCare
        /** Mana of these colours ("if {R} was spent", adamant's "at least three white mana"). */
        data class Of(val colors: Set<Color>) : ColorCare
    }

    /** What the spell [spell] on [state] cares about in the colours spent on it ([care] of its abilities as they are, keywords
     * such as sunburst expanded); [ColorCare.None] without one. */
    fun care(state: arcanum.engine.state.GameState, spell: arcanum.engine.state.ObjectId?): ColorCare {
        spell ?: return ColorCare.None
        val abilities = arcanum.engine.Engine.view(state)[spell]?.characteristics?.abilities.orEmpty().map { it.ability }
        return care(abilities)
    }

    /**
     * What a spell with [abilities] cares about in the colours spent to cast it: the number of colours wherever its text reads
     * how many colours of mana were spent ([arcanum.api.Value.ManaSpent] with distinct colours: converge, sunburst), else the
     * colours it reads the amount of ("if {R}{R} was spent", adamant); [ColorCare.None] for anything else.
     */
    fun care(abilities: List<arcanum.api.Ability>): ColorCare {
        var distinct = false
        val colors = mutableSetOf<Color>()
        fun visit(element: JsonElement) {
            when (element) {
                is JsonArray -> element.forEach(::visit)
                is JsonObject -> {
                    if ((element["type"] as? JsonPrimitive)?.content == "mana-spent") {
                        if ((element["distinctColors"] as? JsonPrimitive)?.content == "true") distinct = true
                        (element["color"] as? JsonPrimitive)?.content?.singleOrNull()?.let(Color::of)?.let(colors::add)
                    }
                    element.values.forEach(::visit)
                }
                is JsonPrimitive -> Unit
            }
        }
        abilities.forEach { ability -> runCatching { Json.encodeToJsonElement(arcanum.api.Ability.serializer(), ability) }.getOrNull()?.let(::visit) }
        return when {
            distinct -> ColorCare.Distinct
            colors.isNotEmpty() -> ColorCare.Of(colors)
            else -> ColorCare.None
        }
    }

    /** The colours of mana [use] makes as far as its payment says: the colour it chooses, or each colour of a combination it
     * chooses; none for colourless mana, life and the ways that spend no mana (convoke, improvise, delve). */
    fun colorsOf(use: ManaUse): Set<Color> = when (use) {
        is ManaUse.Ability -> (listOfNotNull(use.color) + chosenColors(use)).toSet()
        else -> emptySet()
    }

    /** The colours [use]'s answers choose, in order: each colour of a combination, and the colours of "two mana of different colors"
     * chosen at once. */
    private fun chosenColors(use: ManaUse.Ability): List<Color> = use.answers.flatMap { a ->
        when (a) { is Answer.ColorChoice -> listOf(a.color); is Answer.Colors -> a.chosen; else -> emptyList() }
    }

    /** Whether [use] serves [care] beside the colours [spent] by the rest of the payment. */
    fun serves(use: ManaUse, care: ColorCare, spent: Set<Color>): Boolean = when (care) {
        ColorCare.None -> false
        ColorCare.Distinct -> (colorsOf(use) - spent).isNotEmpty()
        is ColorCare.Of -> colorsOf(use).any { it in care.colors }
    }

    /** [ways] in the order a tap tries them: those serving [care] (beside the colours [spent] by the rest) first, otherwise as the
     * engine lists them. */
    fun preferred(ways: List<ManaUse>, care: ColorCare, spent: Set<Color>): List<ManaUse> =
        if (care == ColorCare.None) ways else ways.sortedBy { if (serves(it, care, spent)) 0 else 1 }

    /**
     * STK-024 (owner playtest 2026-11-09): the way a tap on a source with [ways] pays: the first in [preferred] order after which
     * the rest of the cost can still be paid ([completes]: the engine's own check of the whole payment with that way kept);
     * the first preferred one when none can (the payment then shows what is missing). Null for no ways.
     */
    fun sensible(ways: List<ManaUse>, care: ColorCare, spent: Set<Color>, completes: (ManaUse) -> Boolean): ManaUse? {
        val ordered = preferred(ways, care, spent)
        return ordered.firstOrNull(completes) ?: ordered.firstOrNull()
    }

    /**
     * STK-154 (owner, 2026-11-22): for the log, what Autotap's suggestion keeps open beside the plain order's payment ([kept], the
     * engine's [arcanum.engine.decision.Decision.ManaPayment.keptOpen]), objects named by [name]; null when it is the plain order's.
     */
    fun keptOpen(kept: arcanum.engine.decision.KeptOpen?, name: (arcanum.engine.state.ObjectId) -> String): String? {
        kept ?: return null
        val plain = kept.plain.joinToString { use -> if (use is ManaUse.Ability) "${name(use.source)} ${label(use)}" else label(use) }
        return if (kept.tooMany) "Autotap had too many payments to compare: the plain order's ($plain) keeps ${kept.keeps} of ${kept.wanted} " +
            "spells and abilities payable"
        else "Autotap keeps ${kept.keeps} of ${kept.wanted} spells and abilities payable, the plain order ($plain) ${kept.plainKeeps}; " +
            "kept open: ${kept.opened.joinToString { name(it) }}"
    }

    /** A way as the chip of a source's ways names it: all the mana it adds ("{G}", "{G}{G}", "{W}{U}"; "{C}" for colourless or what the
     * payment doesn't name), then the mana chosen for the triggered mana abilities it sets off (STK-166: "{G}{W}", "{C}{C}"), "Convoke",
     * "Improvise" and the like for the ways that spend no mana, "2 life", "Pool mana". One whose own cost is paid partly with life says so
     * in card wording, cost then effect: "Pay 2 life: Add {G}{G}" ([lifeOf]). */
    fun label(use: ManaUse): String = when (use) {
        is ManaUse.Ability -> if (lifeOf(use) > 0) withLife(lifeOf(use), manaOf(use)) else manaOf(use)
        is ManaUse.Special -> wayName(use.way)
        is ManaUse.Life -> "2 life"
        is ManaUse.Pool -> "Pool mana"
    }

    /** STK-160 (owner, 2026-12-26): the life [use] pays for symbols of its mana ability's own cost, 2 for each (CR 107.4f); 0 when mana
     * pays all of it. */
    fun lifeOf(use: ManaUse): Int = 2 * ((use as? ManaUse.Ability)?.lifeFor?.symbols?.size ?: 0)

    /** STK-160: [life] paid for [mana] in card wording ("Pay 2 life: Add {G}{G}"): the one wording for it everywhere. */
    fun withLife(life: Int, mana: String): String = "Pay $life life: Add $mana"

    /** [name], the source of [use], where a chip names the source rather than its mana: with the way it pays when that takes life. */
    fun named(name: String, use: ManaUse): String = if (lifeOf(use) > 0) "$name · ${label(use)}" else name

    /** The mana [use] makes, as symbols: all its ability adds ([ManaUse.Ability.adds]; where that isn't said, the one colour it pays or those chosen); then
     * the mana chosen for the triggered mana abilities it sets off. */
    fun manaOf(use: ManaUse.Ability): String = symbols(use.adds).ifEmpty {
        colorsOf(use).takeIf { it.isNotEmpty() }?.let { colors ->
            val combination = chosenColors(use)
            symbols(combination.ifEmpty { colors.toList() })
        } ?: "{C}"
    } + symbols(use.triggered)

    private fun symbols(mana: List<Color?>): String = mana.joinToString("") { "{${it?.symbol ?: 'C'}}" }

    /** A way to pay that spends no mana, by its keyword. */
    fun wayName(way: ManaPaymentWay): String = when (way) {
        ManaPaymentWay.TapCreatures -> "Convoke"
        ManaPaymentWay.TapCreaturesForAnyMana -> "Tap for any mana"
        ManaPaymentWay.TapArtifacts -> "Improvise"
        ManaPaymentWay.ExileFromGraveyard -> "Delve"
        ManaPaymentWay.Waterbend -> "Waterbend"
    }
}
