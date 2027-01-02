package arcanum.engine.casting

import arcanum.api.CostPart
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Choices
import arcanum.engine.state.DividedShare
import arcanum.engine.state.NamedValue

/**
 * Reading an answer to a cast's question into its choices, checked against what was asked (D32: a rule-breaking
 * answer is refused), and the questions that answer themselves because there is only one way (P5).
 */
internal object Answers {
    fun apply(plan: Plan, q: Question, answer: Answer): Choices {
        val c = plan.choices
        fun refuse(why: String): Nothing = throw IllegalArgumentException(why)
        return when (q) {
            is Question.Modes -> {
                val chosen = (answer as? Answer.Modes)?.chosen ?: refuse("Expected modes")
                val d = plan.decision(q, arcanum.engine.decision.DecisionId("check")) as arcanum.engine.decision.Decision.Modes
                // CR 700.2: the number of modes, each available, and the same one again only when allowed
                if (chosen.size !in d.min..d.max) refuse("Choose ${d.min} to ${d.max} modes")
                if (!d.allows(chosen.size)) refuse("Choose at most ${d.fewerThanAll} modes, or all of them (CR 702.42a)")
                if (chosen.any { i -> d.options.getOrNull(i)?.available != true }) refuse("Not an available mode")
                if (!d.repeatable && chosen.distinct().size != chosen.size) refuse("A mode can be chosen only once")
                // jou sweep, CR 700.2a: modes that can't have their targets together
                if (q.splice == null && !d.repeatable && !plan.modesFit(chosen.sorted())) refuse("Those modes can't each have a legal target together")
                // blb: CR 700.2i: at most the limit's worth of pawprints
                d.pawprintLimit?.let { limit -> if (chosen.sumOf { i -> d.options[i].pawprints } > limit) refuse("More than $limit {P} worth of modes") }
                // CR 700.2d, 608.2c: the modes are done in the order the card prints them, whatever order they were picked in
                if (q.splice != null) c.copy(costs = c.costs.with(plan.splicedModesKey(q.splice), NamedValue.Names(chosen.sorted().map { it.toString() })))
                else c.copy(modes = chosen.sorted(), names = c.names.with(Plan.MODES_ASKED, NamedValue.Number(1)))
            }
            is Question.OptionalCost -> {
                val times = when (answer) {
                    is Answer.YesNo -> if (answer.yes) 1 else 0
                    is Answer.Number -> answer.value
                    else -> refuse("Expected yes or no, or a number")
                }
                if (times < 0 || (!q.mechanic.repeatable && times > 1)) refuse("Not a number of times it can be paid")
                // CR 601.2b, 601.2h: an optional cost that can't be paid now is only declined (Decision.May.payable)
                if (times > 0 && !q.mechanic.repeatable && !optionalPayable(plan, q.mechanic.cost.parts)) refuse("That cost can't be paid now")
                // tdm: cast when only an instant could be, "as though it had flash if you [pay this cost]": it must be paid (CR 702.8a, 601.2b)
                if (q.mechanic.flash && times == 0 && !Legality.flashWithoutCost(plan, q.key)) refuse("Cast as though it had flash only by paying that cost")
                c.copy(costs = c.costs.with(q.key, NamedValue.Number(times)))
            }
            is Question.Splice -> {
                val yes = (answer as? Answer.YesNo)?.yes ?: refuse("Expected yes or no")
                c.copy(costs = c.costs.with(q.key, NamedValue.Number(if (yes) 1 else 0)))
            }
            is Question.SpliceOrder -> {
                val order = (answer as? Answer.Objects)?.chosen ?: refuse("Expected the spliced cards in order")
                if (order.size != q.cards.size || order.toSet() != q.cards.toSet()) refuse("Order every one once: $order")
                c.copy(costs = c.costs.with(Plan.SPLICE_ORDER, NamedValue.Objects(order)))
            }
            is Question.Announce -> {
                val v = (answer as? Answer.Number)?.value ?: refuse("Expected a number")
                if (v < q.min) refuse("${q.name} must be at least ${q.min}")
                // ecl: "X can't be greater than …" (CR 107.3a)
                if (q.name == "X") plan.xMaximum()?.let { max -> if (v > max) refuse("X can't be greater than $max") }
                c.copy(announced = c.announced + (q.name to v))
            }
            is Question.Target -> {
                // dgm: a target chosen at random: the die result picks it (CR 115: still targeted)
                val rolled = (answer as? Answer.DieRolls)?.takeIf { q.slot.slot.atRandom }?.results?.singleOrNull()
                    ?.let { r -> listOfNotNull(q.options.getOrNull(r - 1)) }
                val chosen = rolled ?: (answer as? Answer.Targets)?.chosen ?: refuse("Expected targets")
                // CR 601.2c, 115.3: legal targets, the right number, each object or player once per slot
                if (chosen.size < q.min || (q.max != null && chosen.size > q.max)) refuse("Choose ${q.min} to ${q.max ?: "any number of"} targets")
                if (chosen.distinct().size != chosen.size) refuse("The same target twice in one slot")
                if (chosen.any { it !in q.options }) refuse("Not a legal target: ${chosen.filter { it !in q.options }}")
                // One controller or owner, shared or different qualities, one for each value, a total (CR 601.2c)
                arcanum.engine.action.Targeting.groupRefusal(q.slot.slot, chosen, plan.snap.evaluator(plan.player))?.let(::refuse)
                val key = q.slot.key
                if (q.forPlayer == null) c.copy(targets = c.targets + (key to chosen))
                else c.copy(
                    targets = c.targets + (key to (c.targets[key].orEmpty() + chosen)),
                    names = c.names.with(Plan.PER_PLAYER + key + ":" + q.forPlayer.value, NamedValue.Targets(chosen)),
                )
            }
            is Question.Divide -> {
                val shares = (answer as? Answer.Division)?.shares ?: refuse("Expected a division")
                // CR 601.2d: each target gets at least one, and all of it is divided
                if (shares.map { it.target }.toSet() != q.among.toSet() || shares.size != q.among.size) refuse("Divide among exactly the targets")
                if (shares.any { it.amount < 1 }) refuse("Each target gets at least 1")
                if (shares.sumOf { it.amount } != q.amount) refuse("Divide exactly ${q.amount}")
                c.copy(divided = c.divided + shares.map { DividedShare(q.key, it.target, it.amount) })
            }
            is Question.CounterPick -> {
                val chosen = (answer as? Answer.Option)?.chosen ?: refuse("Expected an option")
                if (chosen !in q.labels) refuse("Not an option: $chosen")
                val before = (c.names[Plan.COUNTERS + q.key] as? NamedValue.Names)?.names.orEmpty()
                c.copy(names = c.names.with(Plan.COUNTERS + q.key, NamedValue.Names(before + chosen)))
            }
            is Question.OneOf -> {
                val chosen = (answer as? Answer.Option)?.chosen ?: refuse("Expected an option")
                val index = q.labels.indexOf(chosen).takeIf { it >= 0 } ?: refuse("Not an option: $chosen")
                // CR 118.3, 601.2h
                if (!payable(plan, q.part.options[index].parts)) refuse("That cost can't be paid now: $chosen")
                c.copy(names = c.names.with(Plan.ONE_OF + q.key, NamedValue.Number(index)))
            }
            is Question.Objects -> {
                val chosen = (answer as? Answer.Objects)?.chosen ?: refuse("Expected objects")
                val ch = q.choice
                if (chosen.distinct().size != chosen.size || chosen.any { it !in ch.options }) refuse("Not among the options")
                if (chosen.size < ch.min || (ch.max != null && chosen.size > ch.max)) refuse("Choose ${ch.min} to ${ch.max ?: "any number"}")
                // rtr chunk 07: "with the same name": all of them share it
                ch.shared?.let { quality ->
                    if (chosen.any { a -> chosen.any { b -> a != b && !plan.eval.shares(quality, a, b) } }) refuse("The chosen objects must share $quality")
                }
                // mh3 fixes: "with four or more card types among them" (CR 205.2a)
                ch.distinct?.let { d ->
                    if (plan.eval.distinct(d.quality, chosen) < d.atLeast) refuse("They must have ${d.atLeast} or more different ${d.quality} among them")
                }
                ch.total?.let { total ->
                    val sum = chosen.sumOf { plan.eval.property(total.property, it) }
                    if (sum < plan.eval.value(total.atLeast)) refuse("Their total ${arcanum.engine.decision.Texts.property(total.property)} must be at least ${plan.eval.value(total.atLeast)}")
                    if (total.exactly && sum != plan.eval.value(total.atLeast)) refuse("Their total ${arcanum.engine.decision.Texts.property(total.property)} must be exactly ${plan.eval.value(total.atLeast)}")
                }
                c.copy(names = c.names.with(Plan.OBJECTS + q.key, NamedValue.Objects(chosen)))
            }
            is Question.ManaColor -> {
                // CR 106.7: colourless said: no colour, which makes the mana colourless ([arcanum.engine.mana.Mana.units])
                if (answer is Answer.Colorless) {
                    if (!q.colorless) refuse("It can't make colourless mana")
                    return c.copy(names = c.names.with(q.key, NamedValue.Colors((c.names[q.key] as? NamedValue.Colors)?.colors.orEmpty())))
                }
                val color = (answer as? Answer.ColorChoice)?.color ?: refuse("Expected a colour")
                if (color !in q.among) refuse("It can't make $color")
                val before = (c.names[q.key] as? NamedValue.Colors)?.colors.orEmpty()
                c.copy(names = c.names.with(q.key, NamedValue.Colors(before + color)))
            }
            // war chunk 04: CR 106.1a: each mana a different colour
            is Question.ManaColors -> {
                val colors = (answer as? Answer.Colors)?.chosen ?: refuse("Expected colours")
                colors.firstOrNull { it !in q.among }?.let { refuse("It can't make $it") }
                if (colors.distinct().size != colors.size) refuse("The colours must be different: $colors")
                if (colors.size != q.count) refuse("Choose ${q.count} colours, not ${colors.size}")
                c.copy(names = c.names.with(q.key, NamedValue.Colors(colors)))
            }
            is Question.Pay -> refuse("Mana is paid when the cast finishes")
            // CR 702.132a: assist
            is Question.Assist -> {
                val chosen = (answer as? Answer.Option)?.chosen ?: refuse("Expected an option")
                if (chosen == Plan.NOBODY) c.copy(assist = arcanum.engine.decision.Assisting(null))
                // cr 52: or the player chosen before they left the game ([Plan.assistingLeft])
                else (q.among + plan.snap.state.players.filter { it.lost }.map { it.id }).firstOrNull { it.value == chosen }?.let { c.copy(assist = arcanum.engine.decision.Assisting(it)) }
                    ?: refuse("Not a player to choose: $chosen")
            }
            is Question.AssistAmount -> {
                val n = (answer as? Answer.Number)?.value ?: refuse("Expected a number")
                if (n !in 0..q.max) refuse("Pay 0 to ${q.max}")
                c.copy(assist = c.assist?.copy(amount = n))
            }
            is Question.AssistPay -> {
                val uses = (answer as? Answer.ManaPayment)?.uses ?: refuse("Expected a mana payment")
                plan.checkAssist(q.player, uses)
                c.copy(assist = c.assist?.copy(uses = uses))
            }
            // ecl: a creature type chosen with the costs, kept under its name for the parts and the spell that read it
            // eoe: objects chosen with the costs, kept under the choice's name for the spell
            is Question.CostChoice -> if (q.part.choice is arcanum.api.Choice.Objects) {
                val choice = q.part.choice as arcanum.api.Choice.Objects
                val ids = (answer as? Answer.Objects)?.chosen ?: refuse("Expected objects")
                val options = plan.costChoiceObjects(choice)
                if (ids.any { it !in options } || ids.distinct().size != ids.size) refuse("Not objects to choose")
                if (ids.size < plan.eval.value(choice.min) || choice.max?.let { ids.size > plan.eval.value(it) } == true) refuse("Wrong number of objects")
                c.copy(names = c.names.with(q.part.bind, NamedValue.Objects(ids)))
            } else {
                val subtype = (answer as? Answer.SubtypeChoice)?.subtype ?: refuse("Expected a creature type")
                (q.part.choice as? arcanum.api.Choice.CreatureTypeAmong)?.let { if (subtype !in it.among) refuse("Not one of the types offered") }
                c.copy(names = c.names.with(q.part.bind, NamedValue.SubtypeValue(subtype)))
            }
            is Question.Player -> {
                val chosen = (answer as? Answer.Player)?.player ?: refuse("Expected a player")
                if (chosen !in q.among) refuse("Not a player to choose: $chosen")
                c.copy(names = c.names.with(Plan.PLAYER + q.key, NamedValue.Players(listOf(chosen))))
            }
        }
    }

    /** Whether [q] is asked though its only answer is known ([automatic]): of a player asked every choice ([Plan.every]), where there is something to choose (not "up to 0"). Who
     * makes a choice isn't one of the player's own ([arcanum.engine.action.Act.whoChooses]); it is that player's setting that counts for it. */
    fun askedAnyway(plan: Plan, q: Question): Boolean = when (q) {
        is Question.OneOf -> plan.every
        is Question.Objects -> plan.every && q.choice.options.isNotEmpty() && q.choice.max != 0
        is Question.Target -> q.options.isNotEmpty() && q.max != 0 && plan.asksEvery(q.chooser ?: plan.player)
        is Question.Player -> plan.every && !q.key.startsWith(Plan.CHOOSER)
        is Question.ManaColors -> plan.every
        else -> false
    }

    /** Some of a question's [answers], in the order to try them, and what is known of the others ([rest]). [rising]: each asks for no less mana than the one before it, but for what
     * their targets change, so once one ends at mana that isn't there the later ones aren't worth a try. */
    class Tries(val answers: Sequence<Answer>, val rest: Rest = Rest.None, val rising: Boolean = false) {
        sealed interface Rest {
            /** There are no others, or none that makes a difference to whether the cast can be finished. */
            data object None : Rest
            /** They ask for every target and object one of the answers tried asks for, and more; but maybe for less mana ("costs {2} less to cast if it targets a creature"). */
            data object More : Rest
            /** One of them may do where none of those tried does. */
            data object Open : Rest
        }
    }

    /**
     * Answers to try for [q] to see whether the cast can be finished with one ([Casting.look]). A bigger group of modes or targets asks for all that a smaller one does, so only the smallest
     * are tried; for "up to" none and each one, as a later target may be about it.
     */
    fun tries(plan: Plan, q: Question): Tries = when (q) {
        is Question.Modes -> (plan.decision(q, arcanum.engine.decision.DecisionId("check")) as arcanum.engine.decision.Decision.Modes).let { d ->
            Tries(groups(d.options.filter { it.available }.map { it.index }, d.min, d.repeatable).map { Answer.Modes(it) }, if (d.max > d.min) Tries.Rest.More else Tries.Rest.None)
        }
        is Question.OptionalCost -> if (q.mechanic.repeatable) Tries(sequenceOf(Answer.Number(0), Answer.Number(1)), if (plan.opensLaterSlots(q)) Tries.Rest.Open else Tries.Rest.More)
            else Tries(sequenceOf(Answer.YesNo(false), Answer.YesNo(true)))
        // Spliced text only asks for more (CR 702.47b)
        is Question.Splice -> Tries(sequenceOf(Answer.YesNo(false)), Tries.Rest.More)
        // CR 702.47b: the order asks for nothing more
        is Question.SpliceOrder -> Tries(sequenceOf(Answer.Objects(q.cards)))
        // A bigger X costs more and finds other targets ("with mana value X"), CR 107.3
        is Question.Announce -> (if (q.name == "X") plan.xMaximum() else null).let { max ->
            Tries(generateSequence(q.min) { it + 1 }.takeWhile { max == null || it <= max }.map { Answer.Number(it) }, Tries.Rest.Open, rising = true)
        }
        is Question.Target -> Tries(
            (if (q.min > 0) groups(q.options, q.min, again = false) else sequenceOf(emptyList<arcanum.engine.state.TargetRef>()) + q.options.asSequence().map { listOf(it) })
                .map { Answer.Targets(it) },
            when {
                q.max == maxOf(q.min, 1) -> Tries.Rest.None
                plan.opensLaterSlots(q) -> Tries.Rest.Open
                else -> Tries.Rest.More
            })
        // CR 601.2d: at least one each; how it is divided asks for nothing more
        is Question.Divide -> Tries(if (q.amount < q.among.size) emptySequence()
            else sequenceOf(Answer.Division(q.among.mapIndexed { i, t -> arcanum.engine.decision.Share(t, if (i == 0) q.amount - q.among.size + 1 else 1) })))
        is Question.OneOf -> Tries(q.labels.asSequence().map { Answer.Option(it) })
        is Question.CounterPick -> Tries(q.labels.asSequence().map { Answer.Option(it) })
        is Question.Player -> Tries(q.among.asSequence().map { Answer.Player(it) })
        is Question.Objects -> objects(q.choice.options, q.choice.min, q.choice.max)
        is Question.CostChoice -> when (val choice = q.part.choice) {
            is arcanum.api.Choice.Objects -> objects(plan.costChoiceObjects(choice), plan.eval.value(choice.min), choice.max?.let { plan.eval.value(it) })
            arcanum.api.Choice.CreatureType -> Tries(creatureTypes(plan).asSequence().map { Answer.SubtypeChoice(it) })
            is arcanum.api.Choice.CreatureTypeAmong -> Tries(choice.among.asSequence().map { Answer.SubtypeChoice(it) })
            else -> Tries(emptySequence(), Tries.Rest.Open)
        }
        // CR 702.132a: nobody, or each other player for each amount of what they can pay
        is Question.Assist -> Tries((listOf(Plan.NOBODY) + q.among.map { it.value }).asSequence().map { Answer.Option(it) })
        is Question.AssistAmount -> Tries((0..q.max).asSequence().map { Answer.Number(it) })
        is Question.AssistPay -> (plan.decision(q, arcanum.engine.decision.DecisionId("check")) as arcanum.engine.decision.Decision.ManaPayment)
            .let { d -> Tries(sequenceOf(Answer.ManaPayment(d.suggestion))) }
        else -> Tries(emptySequence(), Tries.Rest.Open)
    }

    /** [tries] of objects for a cost: every group of [among] when their number is given (which one it is may change the mana, CR 601.2f, 601.2g); else all that may be chosen together, which
     * may make the spell cheaper ("costs {2} less to cast for each creature sacrificed this way") or reach a total asked, and the smallest groups. */
    private fun objects(among: List<arcanum.engine.state.ObjectId>, min: Int, max: Int?): Tries =
        if (min == max) Tries(groups(among, min, again = false).map { Answer.Objects(it) })
        else Tries((sequenceOf(if (max == null) among else among.take(max)) + groups(among, min, again = false)).map { Answer.Objects(it) }, Tries.Rest.Open)

    /** The creature types a choice of one can make a difference with (CR 205.3m): each one an object in the game has, those most of the player's objects have first, and one for all the others,
     * which at most an object of every creature type has (CR 702.73a). */
    private fun creatureTypes(plan: Plan): List<arcanum.api.Subtype> {
        val held = mutableMapOf<arcanum.api.Subtype, Int>()
        plan.snap.view.objects.values.forEach { o ->
            o.characteristics?.subtypes.orEmpty().filter { arcanum.engine.view.Subtypes.isCreatureType(it) }
                .forEach { held[it] = (held[it] ?: 0) + if ((o.controller ?: o.owner) == plan.player) 1 else 0 }
        }
        return held.entries.sortedWith(compareByDescending<Map.Entry<arcanum.api.Subtype, Int>> { it.value }.thenBy { it.key.name }).map { it.key } +
            listOfNotNull(arcanum.engine.view.Subtypes.creatureTypes.firstOrNull { it !in held }) // one that nothing has
    }

    /** Every group of [size] of [among] in its order, with one of them more than once only when [again]; made as they are asked for. */
    fun <T> groups(among: List<T>, size: Int, again: Boolean, from: Int = 0): Sequence<List<T>> =
        if (size <= 0) sequenceOf(emptyList())
        // Each once: no group begins where fewer are left than it needs
        else (from..(if (again) among.lastIndex else among.size - size)).asSequence()
            .flatMap { i -> groups(among, size - 1, again, if (again) i else i + 1).map { rest -> listOf(among[i]) + rest } }

    /** The answer when there is only one possible one (P5): an option of "A or B" that alone can be paid (but for one that is
     * [askedAnyway]), objects that must all be used, choosing nothing where nothing can be chosen ("up to X targets", "discard X cards" with X = 0).
     * Other targets and modes, and payments, are always asked. [prefs]: whether a player for whom only cards in their own hand leave nothing to choose is
     * asked all the same (I-D18). */
    fun automatic(plan: Plan, q: Question, prefs: arcanum.engine.Preferences): Answer? = when (q) {
        is Question.OneOf -> {
            val payable = q.part.options.indices.filter { i -> plan.canPay(q, i) }
            payable.singleOrNull()?.takeIf { i -> !askedAnyway(q.part.options[i].parts) }?.let { i -> Answer.Option(q.labels[i]) }
        }
        is Question.Modes -> if (noModes(plan, q)) Answer.Modes(emptyList()) else null
        is Question.Objects -> {
            val ch = q.choice
            // Nothing can be chosen and nothing is needed, a total of 0 too (cr 24: evidence 0 from an empty graveyard, CR 701.59a)
            if (ch.max == 0 || ch.options.isEmpty() && ch.min == 0 && ch.distinct == null &&
                (prefs.skipsWhenNoChoice(plan.player) || !plan.choosesFromHand(q.key))) Answer.Objects(emptyList())
            else if (ch.total == null && ch.shared == null && ch.distinct == null && ch.max != null && ch.min == ch.max && ch.options.size == ch.min) Answer.Objects(ch.options) else null
        }
        is Question.Target -> if (q.min == 0 && (q.max == 0 || q.options.isEmpty())) Answer.Targets(emptyList()) else null
        is Question.CostChoice -> (q.part.choice as? arcanum.api.Choice.Objects)?.let { choice ->
            if (choice.max?.let { plan.eval.value(it) } == 0 || plan.eval.value(choice.min) <= 0 && plan.costChoiceObjects(choice).isEmpty() &&
                (prefs.skipsWhenNoChoice(plan.player) || !plan.choosesFromHand(choice))) Answer.Objects(emptyList()) else null
        }
        // blb: the only opponent there is (CR 702.174a, two players)
        is Question.Player -> q.among.singleOrNull()?.let { Answer.Player(it) }
        // stx chunk 03: X can only be 0 (CR 107.3b); emn fixes: "X can't be greater than …" with nothing to count (CR 107.3a)
        is Question.Announce -> if (q.name == "X" && q.min == 0 && plan.xMaximum() == 0) Answer.Number(0) else null
        // assist: nobody to choose
        is Question.Assist -> if (q.among.isEmpty()) Answer.Option(Plan.NOBODY) else null
        // CR 106.1a: as many colours offered as mana made: each of them
        is Question.ManaColors -> if (q.count <= 0) Answer.Colors(emptyList()) else if (q.among.size <= q.count) Answer.Colors(q.among) else null
        else -> null
    }

    /** aer fixes: whether a way to pay taking [parts] is asked about also when it is the only one of its cost's that can be paid now, rather than taken
     * for its payer (P5): announcing how they pay is the player's (CR 601.2b, 602.2b), who may rather not pay at all. Only removing a loyalty
     * counter is, for now: which ways are is decided here alone. */
    fun askedAnyway(parts: List<CostPart>): Boolean = parts.any { it is CostPart.RemoveCounters && it.kind == arcanum.api.CounterKind.Loyalty }

    /** emn fixes: whether none of the modes [q] asks for can be chosen and none need be ("choose up to X", X = 0; CR 700.2). */
    fun noModes(plan: Plan, q: Question.Modes): Boolean {
        if (q.modes.min > 0 && q.modes.minIfCount != 0) return false
        val d = plan.decision(q, arcanum.engine.decision.DecisionId("none")) as arcanum.engine.decision.Decision.Modes
        return d.min <= 0 && (d.max <= 0 || d.options.none { it.available })
    }

    /** Whether the optional additional cost [parts] could be paid now ([payable]), as far as it is known before its own choices: a cost
     * that asks a choice of its own ("choose a creature type and behold two creatures of that type", CR 601.2f) counts as payable, what
     * it needs depending on that choice. */
    fun optionalPayable(plan: Plan, parts: List<CostPart>): Boolean =
        parts.any { it is CostPart.Choose || it is CostPart.ChoosePlayer } || payable(plan, parts)

    // ogw fix 10
    /** Whether [plan]'s player may have [life] life by the time they pay it: where the cost asks mana, the mana abilities that pay it come first and may make them gain some (CR 119.4,
     * 601.2g, h); whether a payment does is asked with its mana ([Plan.reserved]). */
    private fun mayGain(plan: Plan, parts: List<CostPart>, life: arcanum.engine.mana.LifeAmount): Boolean =
        (parts.any { it is CostPart.Mana } || plan.total.hasMana && plan.manaToPay.symbols.isNotEmpty()) && arcanum.engine.mana.Mana.lifeReach(plan.snap, plan.player).let { it >= life.at(it) }

    /** Whether cost [parts] could be paid: enough objects to choose (aer chunk 01: also for the total they must reach, crew's power,
     * [Plan.shortfall]), enough life (CR 119.4), energy, cards to mill, counters to remove from the objects it names (CR 118.3). */
    fun payable(plan: Plan, parts: List<CostPart>): Boolean = parts.all { part ->
        val you = plan.snap.state.player(plan.player)
        if (Costs.namesNothing(part, plan.eval)) false else if (plan.snap.state.obj(plan.sourceId) == null && (Costs.objectsOf(part) == arcanum.api.CostObjects.Self ||
                part is CostPart.Loyalty)) false // cr 94, CR 118.3: what it takes of its source, which left the game with its owner
        else when (part) { // aer sweep
            // cr 05: 0 life can always be paid (CR 118.3b, 119.4b)
            is CostPart.PayLife -> arcanum.engine.mana.LifeAmount.of(plan.snap.state, plan.player, plan.eval, part.amount).let { n -> n.now <= 0 || (you.life >= n.now || mayGain(plan, parts, n)) && (
                plan.snap.view.players[plan.player]?.mechanics.orEmpty().none { it.mechanic == arcanum.api.Mechanic.CantLoseLife } &&
                !plan.lifeBarred) } // mh3: CR 119.8; dmu fixes: CR 119.4
            is CostPart.PayEnergy -> you.counters(arcanum.api.CounterKind.Energy) >= plan.eval.value(part.amount)
            is CostPart.Mill -> plan.snap.state.cardsIn(arcanum.api.Zone.Library, plan.player).size >= plan.eval.value(part.count)
            // mkm fix: "Reveal the creature type you chose": only a choice the source keeps (CR 118.3)
            is CostPart.RevealChoice -> plan.snap.state.obj(plan.sourceId)?.linked?.get(arcanum.engine.query.GrantedMemory.ownKey(plan.names, part.key)) != null
            is CostPart.RemoveCounters -> when (val from = part.from) {
                // From among them: all of them together must have that many (CR 118.3)
                is arcanum.api.CostObjects.Choose -> choosable(plan, part) && (!part.distributed || Costs.objectChoice(plan.snap, plan.player, if (plan.isSpell) plan.itemId else null, part, plan.eval,
                    plan.tappedByCost, castOrActivate = !plan.isSpecialAction, manaAbility = plan.isManaAbility)?.let { choice -> CounterCosts.progress(plan.snap.state, choice.options,
                        plan.eval.value(part.amount), distributed = true, emptyList(), part.kind) { it.toString() } != CounterCosts.Progress.Unpayable } ?: true)
                arcanum.api.CostObjects.Self -> enoughCounters(plan, part, listOf(plan.sourceId))
                is arcanum.api.CostObjects.These -> enoughCounters(plan, part, plan.eval.objects(from.objects))
            }
            // CR 606.6; mh2: "cost an additional [+1]" (CR 606.4, 606.5)
            is CostPart.Loyalty -> (plan.eval.value(part.amount) + plan.snap.view.players[plan.player]?.mechanics.orEmpty().sumOf { (it.mechanic as? arcanum.api.Mechanic.AdditionalLoyaltyCost)?.amount ?: 0 })
                .let { n -> n >= 0 || (plan.snap.state.obj(plan.sourceId)?.counters(arcanum.api.CounterKind.Loyalty) ?: 0) >= -n }
            // trk chunk 08: "Sacrifice this …" or named objects: not when one of them can't be sacrificed (CR 701.21a, 118.3)
            is CostPart.Sacrifice -> when (val what = part.what) {
                arcanum.api.CostObjects.Self -> sacrificable(plan, listOf(plan.sourceId))
                is arcanum.api.CostObjects.These -> sacrificable(plan, plan.eval.objects(what.objects))
                is arcanum.api.CostObjects.Choose -> choosable(plan, part)
            }
            // cr 25: nor counters put on what can't get them (CR 118.3, 614.17b)
            is CostPart.PutCounters -> when (val on = part.on) {
                arcanum.api.CostObjects.Self -> takesCounters(plan, part, listOf(plan.sourceId))
                is arcanum.api.CostObjects.These -> takesCounters(plan, part, plan.eval.objects(on.objects))
                is arcanum.api.CostObjects.Choose -> choosable(plan, part)
            }
            // aer chunk 01: one that can be paid in several ways, when one of them can; a keyword action as the cost it stands for ("you may collect
            // evidence 6": not with less in the graveyard, CR 701.59b; foraging is either of two costs, CR 701.61a)
            is CostPart.OneOf -> part.options.any { payable(plan, it.parts) }
            is CostPart.Action -> Costs.asCostPart(part).let { p -> if (p is CostPart.Action) Costs.canPerform(plan.snap.state, plan.eval, p.action) && choosable(plan, p) else payable(plan, listOf(p)) }
            else -> choosable(plan, part)
        }
    }

    /** Whether the objects [part] asks its payer to choose can be found ([Plan.shortfall]); true for a part that asks for none. */
    private fun choosable(plan: Plan, part: CostPart): Boolean =
        Costs.objectChoice(plan.snap, plan.player, if (plan.isSpell) plan.itemId else null, part, plan.eval, plan.tappedByCost,
            castOrActivate = !plan.isSpecialAction, manaAbility = plan.isManaAbility)?.let { plan.shortfall(plan.orTappedPaying(part, it)) == null || plan.mayGrow(part, it) } ?: true

    /** Whether none of [ids] can't be sacrificed ([arcanum.api.Mechanic.CantBeSacrificed], CR 701.21a; znr chunk 07b: or can't for this cost,
     * [Costs.sacrificeBarred]). */
    private fun sacrificable(plan: Plan, ids: List<arcanum.engine.state.ObjectId>): Boolean =
        ids.none { id -> Costs.sacrificeBarred(plan.snap, plan.player, id, !plan.isSpecialAction, plan.isManaAbility) }

    /** Whether the counters [part] puts can be put on each of [ids] ([Costs.countersBarred]). */
    private fun takesCounters(plan: Plan, part: CostPart.PutCounters, ids: List<arcanum.engine.state.ObjectId>): Boolean =
        plan.eval.value(part.amount) <= 0 || Costs.countersBarred(plan.snap, plan.player, plan.sourceId).let { barred -> ids.none { barred(it, part.kind) } }

    /** Whether each of [ids] has the counters [part] removes (of its kind; mh3 sweep: else of any kinds, CR 118.3). */
    private fun enoughCounters(plan: Plan, part: CostPart.RemoveCounters, ids: List<arcanum.engine.state.ObjectId>): Boolean {
        val n = plan.eval.value(part.amount)
        if (part.kind == null) return CounterCosts.progress(plan.snap.state, ids, n, part.distributed, emptyList()) { it.toString() } != CounterCosts.Progress.Unpayable
        return ids.all { id ->
            val o = plan.snap.state.obj(id) ?: return@all false
            o.counters(part.kind!!) >= n
        }
    }
}
