package arcanum.engine.decision

import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId

/**
 * The one answer-validation path (spec §7.0): every answer, a player's or the host's (P7, D25), is checked against
 * what its decision asked before the engine goes on with it: its kind, and its contents within the allowed values,
 * counts, uniqueness and zones. A wrong answer is refused with [IllegalArgumentException] and changes nothing; the flows
 * check the rules that need the game further (a legal target, a payment that pays, a division of combat damage).
 */
internal object AnswerCheck {
    fun check(state: GameState, decision: Decision, answer: Answer) {
        when (decision) {
            is Decision.Targets -> {
                val chosen = expect<Answer.Targets>(decision, answer).chosen
                distinct(chosen, "target")
                among(chosen, decision.options, "a target offered")
                count(chosen.size, decision.min, decision.max, "targets")
            }
            is Decision.Modes -> {
                val chosen = expect<Answer.Modes>(decision, answer).chosen
                if (!decision.repeatable) distinct(chosen, "mode")
                among(chosen, decision.options.filter { it.available }.map { it.index }, "an available mode")
                count(chosen.size, decision.min, decision.max, "modes")
                if (!decision.allows(chosen.size)) refuse("Choose at most ${decision.fewerThanAll} modes, or all of them (CR 702.42a)")
                // blb: CR 700.2i
                decision.pawprintLimit?.let { limit ->
                    if (chosen.sumOf { i -> decision.options.first { it.index == i }.pawprints } > limit) refuse("More than $limit {P} worth of modes")
                }
            }
            is Decision.Announce -> {
                val v = expect<Answer.Number>(decision, answer).value
                if (v < decision.min || (decision.max != null && v > decision.max)) refuse("${decision.name} must be from ${decision.min} to ${decision.max ?: "any"}: $v")
            }
            is Decision.ChooseNumber -> {
                val v = expect<Answer.Number>(decision, answer).value
                if (v < decision.min || (decision.max != null && v > decision.max)) refuse("Choose a number from ${decision.min} to ${decision.max ?: "any"}: $v")
            }
            is Decision.ManaPayment -> expect<Answer.ManaPayment>(decision, answer)
            is Decision.May -> if (expect<Answer.YesNo>(decision, answer).yes && !decision.payable) refuse("The cost can't be paid: only no")
            is Decision.ChooseObjects -> {
                val chosen = expect<Answer.Objects>(decision, answer).chosen
                distinct(chosen, "object")
                among(chosen, decision.options, "an object offered")
                count(chosen.size, decision.min, decision.max, "objects")
                // CR 701.59a; in a cast or activation the plan checks it (casting's Answers), which sees the item on the Stack (CR 601.2a, 602.2a)
                if (state.pending?.continuation !is Continuation.Announcing && !reachesTotal(state, decision, chosen)) decision.total?.let { t ->
                    refuse("Their total ${Texts.property(t.property)} must be at least ${(t.atLeast as? arcanum.api.Value.Fixed)?.value ?: "what it asks"}")
                }
            }
            is Decision.ChooseOption -> {
                val chosen = expect<Answer.Option>(decision, answer).chosen
                among(listOf(chosen), decision.options, "an option offered")
                if (chosen in decision.unpayable) refuse("That way can't be paid now: $chosen")
            }
            // CR 106.7: colourless, where it is offered
            is Decision.ChooseColor -> if (answer is Answer.Colorless) { if (!decision.colorless) refuse("Colourless isn't offered") }
                else among(listOf(expect<Answer.ColorChoice>(decision, answer).color), decision.among, "a colour offered")
            is Decision.ChooseColors -> {
                val chosen = expect<Answer.Colors>(decision, answer).chosen
                // CR 106.1a, 105.1: different colours
                distinct(chosen, "colour")
                among(chosen, decision.among, "a colour offered")
                count(chosen.size, decision.min, decision.max, "colours")
            }
            is Decision.ChooseSubtype -> {
                val subtype = expect<Answer.SubtypeChoice>(decision, answer).subtype
                decision.among?.let { among(listOf(subtype), it, "a subtype offered") }
                if (subtype.name.isBlank()) refuse("Name a subtype")
                // cr 38, CR 205.3e: with no list given it is a creature type, and only an existing one
                if (decision.among == null && !arcanum.engine.view.Subtypes.isCreatureType(subtype)) refuse("${subtype.name} isn't a creature type (CR 205.3e)")
            }
            is Decision.ChooseCardType -> among(listOf(expect<Answer.CardTypeChoice>(decision, answer).cardType), decision.among, "a card type offered")
            is Decision.ChooseCardName -> {
                val name = expect<Answer.CardName>(decision, answer).name
                if (name.isBlank()) refuse("Name a card")
                // m21 sweep: CR 201.4a: a name with certain characteristics must be a card's with them; the basic land cards are a fixed list
                // (CR 205.4c, 305.6), so the engine itself refuses one the filter excludes ("other than a basic land card name", "a nonland card name")
                if (basicLand(name)?.let { matchesBasicLand(decision.filter, it) } == false) refuse("$name isn't a card name this choice allows")
            }
            is Decision.ChoosePlayer -> among(listOf(expect<Answer.Player>(decision, answer).player), decision.options, "a player offered")
            is Decision.Divide -> {
                val shares = expect<Answer.Division>(decision, answer).shares
                distinct(shares.map { it.target }, "share's target")
                among(shares.map { it.target }, decision.among, "one to divide among")
                if (shares.any { it.amount < decision.minEach }) refuse("Each gets at least ${decision.minEach}")
                shares.firstOrNull { it.amount > decision.most(it.target) }?.let { refuse("${it.target} gets at most ${decision.most(it.target)}") }
                if (shares.sumOf { it.amount } != decision.amount) refuse("Divide exactly ${decision.amount}")
            }
            is Decision.OrderTriggers -> {
                val order = expect<Answer.Order>(decision, answer).order
                if (order.size != decision.triggers.size || order.toSet() != decision.triggers.map { it.index }.toSet()) {
                    refuse("Order every trigger once: $order")
                }
            }
            is Decision.ChooseReplacement ->
                among(listOf(expect<Answer.Replacement>(decision, answer).index), decision.options.map { it.index }, "a replacement offered")
            is Decision.LegendRule -> among(listOf(expect<Answer.Keep>(decision, answer).kept), decision.among, "one of the legends")
            is Decision.Random -> random(decision, answer)
            is Decision.NamedCard -> if (expect<Answer.NamedCard>(decision, answer).definition.faces.none { it.name == decision.name }) {
                refuse("Not the card named ${decision.name}")
            }
            is Decision.Manual -> expect<Answer.Done>(decision, answer)
        }
    }

    /** Whether [chosen] add up to [decision]'s total; true when it asks none. */
    fun reachesTotal(state: GameState, decision: Decision.ChooseObjects, chosen: List<ObjectId>): Boolean {
        val total = decision.total ?: return true
        val e = arcanum.engine.casting.Snapshot(state).evaluator(decision.player)
        val sum = chosen.sumOf { e.property(total.property, it) }
        return if (total.exactly) sum == e.value(total.atLeast) else sum >= e.value(total.atLeast)
    }

    /** A basic land card (CR 205.4c): its name, its basic land type (none for Wastes, CR 305.6) and whether it's snow. */
    private class BasicLand(val name: String, val type: String?, val snow: Boolean)

    private val BASIC_LAND_TYPES = listOf("Plains", "Island", "Swamp", "Mountain", "Forest")

    /** The basic land card named [name], if it is one: Plains, Island, Swamp, Mountain, Forest, Wastes and their Snow-Covered versions. */
    private fun basicLand(name: String): BasicLand? {
        val snow = name.startsWith("Snow-Covered ")
        val base = name.removePrefix("Snow-Covered ")
        return when (base) {
            in BASIC_LAND_TYPES -> BasicLand(name, base, snow)
            "Wastes" -> BasicLand(name, null, snow)
            else -> null
        }
    }

    /** Whether the basic land card [land] matches [filter] (CR 201.4a), as far as its printed characteristics tell: a basic land card is
     * a colorless land card with mana value 0, supertype basic (and snow), and its basic land type; null where the filter asks anything else. */
    private fun matchesBasicLand(filter: arcanum.api.ObjectFilter, land: BasicLand): Boolean? = when (filter) {
        arcanum.api.ObjectFilter.Any -> true
        is arcanum.api.ObjectFilter.And -> filter.all.map { matchesBasicLand(it, land) }.let { all -> if (false in all) false else if (null in all) null else true }
        is arcanum.api.ObjectFilter.Or -> filter.any.map { matchesBasicLand(it, land) }.let { any -> if (true in any) true else if (null in any) null else false }
        is arcanum.api.ObjectFilter.Not -> matchesBasicLand(filter.filter, land)?.not()
        is arcanum.api.ObjectFilter.Type -> (filter.cardType as? arcanum.api.CardTypeRef.Literal)?.let { it.cardType == arcanum.api.CardType.Land }
        is arcanum.api.ObjectFilter.Super -> when (filter.supertype) {
            arcanum.api.Supertype.Basic -> true
            arcanum.api.Supertype.Snow -> land.snow
            else -> false
        }
        is arcanum.api.ObjectFilter.Sub -> (filter.subtype as? arcanum.api.SubtypeRef.Literal)?.let { it.subtype.name == land.type }
        is arcanum.api.ObjectFilter.Category -> when (filter.category) {
            arcanum.api.ObjectCategory.Card, arcanum.api.ObjectCategory.Permanent -> true
            arcanum.api.ObjectCategory.Token, arcanum.api.ObjectCategory.Spell, arcanum.api.ObjectCategory.StackAbility -> false
        }
        is arcanum.api.ObjectFilter.Named -> filter.name == land.name
        arcanum.api.ObjectFilter.Colorless -> true
        is arcanum.api.ObjectFilter.OfColor -> (filter.color as? arcanum.api.ColorRef.Literal)?.let { false }
        arcanum.api.ObjectFilter.Multicolored, arcanum.api.ObjectFilter.Monocolored -> false
        else -> null
    }

    private fun random(decision: Decision.Random, answer: Answer) {
        when (val what = decision.what) {
            RandomKind.CoinFlip -> expect<Answer.CoinFlip>(decision, answer)
            is RandomKind.Die -> {
                val results = expect<Answer.DieRolls>(decision, answer).results
                // CR 706.1a: one result per die, each a side of it
                if (results.size != what.count) refuse("Roll ${what.count} ${if (what.count == 1) "die" else "dice"}: $results")
                if (results.any { it !in 1..what.sides }) refuse("A ${what.sides}-sided die rolls 1 to ${what.sides}: $results")
            }
            is RandomKind.Objects -> {
                val chosen = expect<Answer.RandomObjects>(decision, answer).chosen
                distinct(chosen, "object")
                if (chosen.size != what.count) refuse("Pick ${what.count}: $chosen")
                among(chosen, what.among, "one of those to pick from")
            }
        }
    }

    private inline fun <reified A : Answer> expect(decision: Decision, answer: Answer): A =
        answer as? A ?: wrongKind(decision, answer)

    private fun wrongKind(decision: Decision, answer: Answer): Nothing =
        refuse("${answer::class.simpleName} doesn't answer ${decision.kind}")

    private fun <T> distinct(values: List<T>, what: String) {
        if (values.distinct().size != values.size) refuse("The same $what twice: $values")
    }

    private fun <T> among(values: List<T>, allowed: Collection<T>, what: String) {
        values.firstOrNull { it !in allowed }?.let { refuse("Not $what: $it") }
    }

    private fun count(n: Int, min: Int, max: Int?, what: String) {
        if (n < min || (max != null && n > max)) refuse("Choose ${if (max == min) "$min" else "$min to ${max ?: "any number of"}"} $what, not $n")
    }

    private fun refuse(why: String): Nothing = throw IllegalArgumentException(why)
}
