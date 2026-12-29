package org.asyncttwiz.automatum

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.ManaKind
import arcanum.api.ManaSymbol
import arcanum.api.Step
import arcanum.api.isManaAbility
import arcanum.engine.view.Characteristics
import arcanum.engine.view.Subtypes
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * TBL-245 (owner, 2026-11-29): the faint colour a card's frame takes, from its colours as Automatum works them out: one colour
 * its own ([Mono]), two or more gold ([Gold]), a hybrid card's two colours a gradient ([Pair]), none silver ([Colorless]). A
 * colourless land takes the colours of the mana it can make: one its colour, two a gradient as a dual land's frame, more (or any
 * colour) gold, only colourless mana (or none) silver. Colours are their mana letters (W U B R G).
 */
@Serializable
sealed interface FrameTint {
    @Serializable @SerialName("mono") data class Mono(val color: Char) : FrameTint
    /** A gradient from [first] (the frame's left) to [second] (its right). */
    @Serializable @SerialName("pair") data class Pair(val first: Char, val second: Char) : FrameTint
    @Serializable @SerialName("gold") data object Gold : FrameTint
    @Serializable @SerialName("colorless") data object Colorless : FrameTint
}

/** TBL-245: [FrameTint] and the mana cost a card's frame shows (TBL-246), from its characteristics. */
object CardFrames {
    /** The frame tint of a card with characteristics [chars]. */
    fun tint(chars: Characteristics): FrameTint {
        val colors = chars.colors
        if (colors.isEmpty() && chars.isType(CardType.Land)) {
            val made = landColors(chars) ?: return FrameTint.Gold
            return when (made.size) {
                0 -> FrameTint.Colorless
                1 -> FrameTint.Mono(made.single().symbol)
                2 -> FrameTint.Pair(made[0].symbol, made[1].symbol)
                else -> FrameTint.Gold
            }
        }
        return when (colors.size) {
            0 -> FrameTint.Colorless
            1 -> FrameTint.Mono(colors.single().symbol)
            else -> hybridPair(chars) ?: FrameTint.Gold
        }
    }

    /** A two-colour card whose cost's coloured symbols are all hybrid of exactly its two colours: the gradient of the colours, in
     * its first hybrid symbol's printed order ({R/W}: red, then white); null otherwise. */
    private fun hybridPair(chars: Characteristics): FrameTint.Pair? {
        if (chars.colors.size != 2) return null
        val symbols = chars.manaCost?.symbols.orEmpty()
        val pairs = symbols.mapNotNull { symbol ->
            when (symbol) {
                is ManaSymbol.Hybrid -> symbol.first to symbol.second
                is ManaSymbol.PhyrexianHybrid -> symbol.first to symbol.second
                is ManaSymbol.Colored, is ManaSymbol.Phyrexian, is ManaSymbol.GenericHybrid, is ManaSymbol.ColorlessHybrid -> return null
                else -> null
            }
        }
        val first = pairs.firstOrNull() ?: return null
        if (pairs.any { setOf(it.first, it.second) != setOf(first.first, first.second) }) return null
        if (setOf(first.first, first.second) != chars.colors.toSet()) return null
        return FrameTint.Pair(first.first.symbol, first.second.symbol)
    }

    /**
     * The colours of mana a land with [chars] can make with its mana abilities (its basic land types' among them, CR 305.6), in
     * the order its abilities name them; null when one of them makes mana of any colour (or of a colour not known before it is
     * made: a chosen colour, one a land could make, a colour among permanents).
     */
    fun landColors(chars: Characteristics): List<Color>? {
        val found = LinkedHashSet<Color>()
        for (type in chars.subtypes) Subtypes.basicLandTypes[type]?.let(found::add)
        for (instance in chars.abilities) {
            val ability = instance.ability
            if (!ability.isManaAbility()) continue
            val instructions = (ability as? Ability.Activated)?.instructions ?: (ability as? Ability.Triggered)?.instructions ?: continue
            for (effect in effects(instructions)) {
                val kind = (effect as? Effect.AddMana)?.mana?.kind ?: continue
                when (kind) {
                    is ManaKind.Fixed -> kind.mana.symbols.forEach { (it as? ManaSymbol.Colored)?.color?.let(found::add) }
                    is ManaKind.Choose -> {
                        val listed = kind.colors ?: return null
                        for (ref in listed) found += (ref as? ColorRef.Literal)?.color ?: return null
                    }
                    is ManaKind.AsCouldProduce, is ManaKind.EachColorAmong -> return null
                    is ManaKind.SameAsProduced -> Unit
                }
            }
        }
        return found.toList()
    }

    /** The printed mana cost (TBL-246) a card with [chars] shows, as its symbols' text ("{2}{W/U}"); null without one (a land, a
     * card with no mana cost, CR 202.1b). */
    fun manaCost(chars: Characteristics): String? = chars.manaCost?.takeIf { it.symbols.isNotEmpty() }?.toString()

    /** Every effect [instructions] can reach: nested steps, modes and its own replacements. */
    private fun effects(instructions: Instructions): List<Effect> {
        val found = mutableListOf<Effect>()
        fun visit(steps: List<Step>) {
            for (step in steps) when (step) {
                is Step.Do -> found += step.effect
                is Step.Simultaneously -> visit(step.steps)
                is Step.Pay -> visit(step.steps)
                is Step.May -> visit(step.steps)
                is Step.If -> { visit(step.then); visit(step.otherwise) }
                is Step.ForEach -> visit(step.steps)
                is Step.Repeat -> visit(step.steps)
                is Step.RepeatWhile -> visit(step.steps)
                is Step.Bind, is Step.BindValue, is Step.Modify, is Step.Choose, is Step.Vote, is Step.Manual -> Unit
            }
        }
        fun visit(instructions: Instructions) {
            visit(instructions.steps)
            instructions.modes?.options.orEmpty().forEach { visit(it.instructions) }
            instructions.replacements.forEach { replacement -> replacement.instead?.let { visit(it) } }
        }
        visit(instructions)
        return found
    }
}
