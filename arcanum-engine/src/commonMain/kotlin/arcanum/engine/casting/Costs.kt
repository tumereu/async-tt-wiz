package arcanum.engine.casting

import arcanum.api.CardType
import arcanum.api.Cost
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.ManaCost
import arcanum.api.ManaSymbol
import arcanum.api.Mechanic
import arcanum.api.Zone
import arcanum.engine.query.Evaluator
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.perPlayer

/** One part of a total cost with a stable [key]: where its choices are kept while casting. */
internal data class KeyedPart(val key: String, val part: CostPart, val doneAs: arcanum.api.KeywordActionKind? = null,
    /** Where the part is printed, when known (its contribution's [Costs.Contribution.printed]). */
    val at: arcanum.engine.decision.CostPartAt? = null)

/**
 * The total cost of a spell or ability (CR 601.2f, 118): its mana, with X replaced and cost changes applied (CR
 * 118.7), and its other parts in order.
 */
internal data class TotalCost(
    val mana: ManaCost, val parts: List<KeyedPart>,
    // tla
    /** The generic mana of its waterbend costs, which untapped artifacts and creatures may pay (CR 701.67a, b). */
    val waterbend: Int = 0,
    /** Whether it has a waterbend cost: paying it is waterbending (CR 701.67c). */
    val waterbends: Boolean = false,
    /** isd: whether a part is based on the mana cost of an object with no mana cost: an unpayable cost (CR 118.6). */
    val unpayable: Boolean = false,
    /** mh3 fixes: a part had an {X} before X got its value: "costs that contain {X}" (CR 106.6, 107.3a). */
    val hasX: Boolean = false,
    // cr 45
    /** What the mana may be instead, the payer's choice: where its hybrid and Phyrexian symbols, announced before reductions apply (CR 601.2b, 601.2f, 118.13a),
     * and the halves of hybrid reductions (CR 118.7e) leave costs [mana] doesn't cover ({W/U}{W/B} less {W} is {W/B}, or {U}). */
    val orMana: List<ManaCost> = emptyList(),
) {
    val manaValue: Int get() = mana.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 1 }
    val hasMana: Boolean get() = mana.symbols.any { !(it is ManaSymbol.Generic && it.amount == 0) }
    /** ogw chunk 01: "a cost that contains {C}" (CR 106.6, 107.4c); {C/W} is another symbol (CR 107.4e). */
    val hasColorless: Boolean get() = ManaSymbol.Colorless in mana.symbols
}

/** Builds total costs from their contributions and applies cost changes (CR 601.2f, 118.7). */
internal object Costs {
    /** Cost contributions in order: the base (mana cost, an alternative cost or none), additional costs, chosen optional
     * costs (each repeated its times), mode costs; each with a key prefix. */
    data class Contribution(val key: String, val cost: Cost, val times: Int = 1,
        /** Where [cost] is printed: on the ability being activated (an [arcanum.engine.decision.CostPartAt] without an
         * ability), on the spell's ability of this origin (an additional or alternative cost); null when not printed (a
         * permission's, a mode's, a cost the engine makes). */
        val printed: Printed? = null)

    // emn
    /**
     * CR 118.1, 608.2f: [parts] as they are paid, one event each: a part one instruction names with the part of its kind before it ("Sacrifice this
     * creature and any number of other creatures", [CostPart.Sacrifice.together], [CostPart.Exile.together]) goes in that one's event, so "whenever one
     * or more creatures die" triggers once (CR 603.2c); the others are paid one after another (CR 601.2h).
     */
    fun <T> events(parts: List<T>, part: (T) -> CostPart): List<List<T>> {
        val events = mutableListOf<MutableList<T>>()
        parts.forEach { p ->
            val before = events.lastOrNull()?.last()?.let(part)
            val here = part(p)
            val joins = here is CostPart.Sacrifice && here.together && before is CostPart.Sacrifice || here is CostPart.Exile && here.together && before is CostPart.Exile
            if (joins) events.last().add(p) else events.add(mutableListOf(p))
        }
        return events
    }

    /** [Contribution.printed]: the cost is [ability]'s (null: the ability being activated). */
    data class Printed(val ability: arcanum.engine.view.AbilityOrigin?)

    /**
     * The total: mana parts merged ({X} replaced by [x], `times` and `x` values of mana parts evaluated, "its mana cost"
     * read from [itsManaCost]), [oneOf] choices resolved (the chosen option's parts replace the choice), then
     * [increases] added and [reductions] taken off (CR 601.2f: increases first, reductions last, 118.7).
     * m12: [xColors]: what the {X} the player chose may be paid with, whichever part it is in ([arcanum.api.Mechanic.XPaidWith]).
     */
    fun total(
        contributions: List<Contribution>, eval: Evaluator, x: Map<Char, Int>, itsManaCost: ManaCost?,
        oneOf: (String) -> Int?, increases: List<ManaCost> = emptyList(), reductions: List<Pair<ManaCost, Int>> = emptyList(),
        manaCostOf: (arcanum.api.Objects) -> List<ManaCost?>? = { null },
        coloredOnly: List<ManaCost> = emptyList(),
        xColors: List<arcanum.api.Color>? = null,
    ): TotalCost {
        var unpayable = false
        val symbols = mutableListOf<ManaSymbol>()
        // cr 47: each way the mana costs that are part of it and themselves reduced may be paid ([readings]); one where none is
        var bases = listOf(emptyList<ManaSymbol>())
        // m12: what each mana of an X paid only with some colours is paid with ([xMana]). It is generic mana (CR 107.4b) until the reductions are done (CR 118.7a)
        val restricted = mutableListOf<ManaSymbol>()
        fun addLess(cost: ManaCost, less: ManaCost, xOf: List<ManaSymbol>) {
            val ways = readings(cost, listOf(less to 0)).map { paidWith(cost, it, xOf) }
            bases = bases.flatMap { b -> ways.map { b + it.symbols } }
        }
        val parts = mutableListOf<KeyedPart>()
        var waterbend = 0
        var waterbends = false
        var at: arcanum.engine.decision.CostPartAt? = null
        var hasX = false
        fun withX(cost: ManaCost, x: Map<Char, Int>): ManaCost {
            if (cost.symbols.any { it is ManaSymbol.Variable && it.name == 'X' }) hasX = true
            return Costs.withX(cost, x)
        }
        fun add(key: String, part: CostPart) {
            when (part) {
                // tla: CR 701.67a: its mana is part of the total; its generic mana may be paid by tapping (701.67b)
                is CostPart.Waterbend -> {
                    val partX = part.x?.let { mapOf('X' to eval.value(it)) } ?: x
                    val mana = withX(part.cost, partX).symbols
                    symbols += mana
                    waterbend += mana.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 }
                    waterbends = true
                }
                is CostPart.Mana -> {
                    val times = part.times?.let { eval.value(it) } ?: 1
                    val partX = part.x?.let { mapOf('X' to eval.value(it)) } ?: x
                    repeat(times.coerceAtLeast(0)) {
                        symbols += withX(part.cost, partX).symbols
                        restricted += xMana(part.cost, partX, part.xColors ?: xColors.takeIf { part.x == null })
                    }
                }
                // isd: an object with no mana cost makes a cost based on it unpayable (CR 118.6)
                CostPart.ItsManaCost -> if (itsManaCost == null) unpayable = true else {
                    symbols += withX(itsManaCost, x).symbols
                    restricted += xMana(itsManaCost, x, xColors)
                }
                // isd: the mana cost of the objects another part of this cost chose (CR 601.2f), unknown until they are chosen; its {X}
                // is 0 (CR 107.3h)
                is CostPart.ManaCostOf -> manaCostOf(part.objects)?.let { costs ->
                    if (costs.any { it == null }) unpayable = true
                    val cost = ManaCost(costs.filterNotNull().flatMap { withX(it, emptyMap()).symbols })
                    part.less?.let { addLess(cost, it, emptyList()) } ?: run { symbols += cost.symbols }
                }
                // CR 702.143d, 118.7: "its mana cost reduced by {2}"; cr 47: as its hybrid symbols are announced (CR 601.2b, f, 118.13a)
                is CostPart.ItsManaCostLess -> if (itsManaCost == null) unpayable = true else addLess(withX(itsManaCost, x), part.less, xMana(itsManaCost, x, xColors))
                is CostPart.OneOf -> {
                    val chosen = oneOf(key)
                    if (chosen == null) parts += KeyedPart(key, part, at = at)
                    else part.options.getOrNull(chosen)?.parts?.forEachIndexed { j, p -> add("$key.o$chosen.$j", p) }
                }
                // blb: forage is "A or B" (CR 701.61a); its parts' keys carry FORAGE so paying it can be told
                is CostPart.Action -> asCostPart(part).let { p ->
                    if (p is CostPart.OneOf) add(key + FORAGE, p)
                    // CR 701.59a: paid as the exile it is, and it is still collecting evidence
                    else parts += KeyedPart(key, p, arcanum.api.KeywordActionKind.CollectEvidence.takeIf { part.action is arcanum.api.KeywordAction.CollectEvidence }, at)
                }
                else -> parts += KeyedPart(key, part, at = at)
            }
        }
        contributions.forEach { c -> repeat(c.times) { t -> c.cost.parts.forEachIndexed { j, p ->
            // A part a chosen option or a keyword action stands for is still where its printed part is
            at = c.printed?.let { arcanum.engine.decision.CostPartAt(it.ability, j) }
            add("${c.key}.$t.$j", p)
        } } }
        increases.forEach { symbols += it.symbols }
        // reaudit cr 09, CR 601.2f: "the player may apply them in any order": those that can't reduce the mana below a floor first, the
        // highest floor first, while the most is left for them to take off: no order leaves less to pay. cr 41: then all the others together, so
        // that their coloured mana comes off as many of the cost's symbols as it can
        val ways = bases.flatMap { b -> normalize(symbols + b).let { whole -> readings(whole, reductions, coloredOnly).map { paidWith(whole, it, restricted) } } }.distinct()
        val mana = ways.first()
        val generic = ways.maxOf { w -> w.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 } }
        return TotalCost(mana, parts, waterbend = minOf(waterbend, generic), waterbends = waterbends, unpayable = unpayable, hasX = hasX, orMana = ways.drop(1))
    }

    /** [mana] less [reductions] (each with the least mana it leaves) and [coloredOnly] ([reduce]), whatever is chosen for the hybrid symbols. */
    private fun reduced(mana: ManaCost, reductions: List<Pair<ManaCost, Int>>, coloredOnly: List<ManaCost>): ManaCost {
        val (floored, others) = reductions.partition { it.second > 0 }
        val left = floored.sortedByDescending { it.second }.fold(mana) { m, (r, minimum) -> reduce(m, r, minimum) }
        return if (others.isEmpty() && coloredOnly.isEmpty()) left
            else reduce(left, ManaCost(others.flatMap { it.first.symbols }), coloredOnly = coloredOnly.flatMap { it.symbols })
    }

    // cr 45
    /**
     * The costs [mana] may be less [reductions] and [coloredOnly], the payer's choice among them: how each hybrid and Phyrexian symbol in it will be
     * paid is announced before the reductions apply (CR 601.2b, 601.2f, 118.13a), and one half of each hybrid symbol of a reduction is chosen (CR
     * 118.7e). First what [reduce] leaves with those symbols kept open; then, without any that asks more than another, those it doesn't cover.
     */
    fun readings(mana: ManaCost, reductions: List<Pair<ManaCost, Int>>, coloredOnly: List<ManaCost> = emptyList()): List<ManaCost> {
        val open = reduced(mana, reductions, coloredOnly)
        val off = reductions.flatMap { it.first.symbols } + coloredOnly.flatMap { it.symbols }
        fun generic(s: ManaSymbol) = s is ManaSymbol.Generic || s == ManaSymbol.Snow || s is ManaSymbol.Variable
        // Nothing to announce, or generic mana that every announcement leaves as much of
        if (off.isEmpty() || mana.symbols.none { announced(it).size > 1 } || off.all(::generic) && reductions.none { it.second > 0 } && mana.symbols.none { it is ManaSymbol.GenericHybrid })
            return listOf(open)
        val halves = reductions.fold(setOf(emptyList<Pair<ManaCost, Int>>())) { ways, (r, minimum) ->
            val of = announcements(r.symbols.map { if (it is ManaSymbol.Phyrexian) ManaSymbol.Colored(it.color) else it }) { s -> announced(s).filter { it != s } }
            ways.flatMap { w -> of.map { w + (ManaCost(it) to minimum) } }.toSet()
        }
        val exact = least(announcements(mana.symbols, ::announced).flatMap { announcement ->
            // A symbol paid with life asks no mana (CR 107.4f)
            val (life, asked) = announcement.partition(::isPhyrexian)
            halves.map { normalize(reduced(normalize(asked), it, coloredOnly).symbols + life) }
        }.distinct())
        exact.firstOrNull { it.symbols.isEmpty() }?.let { return listOf(it) }
        val covered = announcements(open.symbols, ::announced).map(::normalize)
        // What is left open may only be what an announcement leaves ({1}{W/P} less {1}, not below one mana: {W}, or {1} and 2 life)
        if (covered.any { c -> exact.none { asksNoMore(it, c) } }) return exact
        return listOf(open) + exact.filter { e -> covered.none { asksNoMore(it, e) } }
    }

    // cr 45
    /** [uses] with each symbol of [from] paid with life as the same one of [to]; null when [to] hasn't got it. */
    fun movedLife(uses: List<arcanum.engine.decision.ManaUse>, from: ManaCost, to: ManaCost): List<arcanum.engine.decision.ManaUse>? {
        if (from == to) return uses
        val taken = mutableSetOf<Int>()
        return uses.map { use ->
            if (use !is arcanum.engine.decision.ManaUse.Life) return@map use
            val symbol = from.symbols.getOrNull(use.symbol) ?: return null
            arcanum.engine.decision.ManaUse.Life(to.symbols.indices.firstOrNull { it !in taken && to.symbols[it] == symbol }?.also { taken += it } ?: return null)
        }
    }

    /** The payment to suggest among those [of] suggests for each of [ways], a cost and what may be paid instead of it, with the player's [picks]: one
     * without life, then the one that uses the fewest, then the first. */
    fun suggested(ways: List<ManaCost>, picks: List<List<arcanum.engine.decision.ManaUse>>,
                  of: (ManaCost, List<List<arcanum.engine.decision.ManaUse>>) -> arcanum.engine.mana.Mana.Suggestion): arcanum.engine.mana.Mana.Suggestion {
        if (ways.size == 1) return of(ways.first(), picks)
        return ways.mapNotNull { way ->
            val on = picks.map { movedLife(it, ways.first(), way) ?: return@mapNotNull null }
            val found = of(way, on)
            movedLife(found.uses, way, ways.first())?.takeIf { it.isNotEmpty() }?.let { found.copy(uses = it) }
        }.minWithOrNull(compareBy({ s -> s.uses.count { it is arcanum.engine.decision.ManaUse.Life } }, { it.uses.size })) ?: arcanum.engine.mana.Mana.Suggestion(emptyList())
    }

    private fun isPhyrexian(s: ManaSymbol) = s is ManaSymbol.Phyrexian || s is ManaSymbol.PhyrexianHybrid

    /** The ways to pay for [s] a player may announce (CR 601.2b): a hybrid symbol's halves, a Phyrexian one's colour or, as the symbol itself, 2 life. */
    private fun announced(s: ManaSymbol): List<ManaSymbol> = when (s) {
        is ManaSymbol.Hybrid -> listOf(ManaSymbol.Colored(s.first), ManaSymbol.Colored(s.second))
        is ManaSymbol.GenericHybrid -> listOf(ManaSymbol.Generic(s.amount), ManaSymbol.Colored(s.color))
        is ManaSymbol.ColorlessHybrid -> listOf(ManaSymbol.Colorless, ManaSymbol.Colored(s.color))
        is ManaSymbol.Phyrexian -> listOf(ManaSymbol.Colored(s.color), s)
        is ManaSymbol.PhyrexianHybrid -> listOf(ManaSymbol.Colored(s.first), ManaSymbol.Colored(s.second), s)
        is ManaSymbol.Generic, is ManaSymbol.Colored, ManaSymbol.Colorless, ManaSymbol.Snow, is ManaSymbol.Variable -> listOf(s)
    }

    /** Every combination of one of [ways] of each of [symbols], whatever their order. */
    private fun announcements(symbols: List<ManaSymbol>, ways: (ManaSymbol) -> List<ManaSymbol>): List<List<ManaSymbol>> =
        symbols.fold(listOf(emptyList())) { all, s ->
            val of = ways(s).ifEmpty { listOf(s) }
            if (of.size == 1) all.map { it + of } else all.flatMap { a -> of.map { a + it } }.distinctBy { a -> a.groupingBy { it }.eachCount() }
        }

    /** [costs] without those that ask no less than another of them. */
    private fun least(costs: List<ManaCost>): List<ManaCost> =
        costs.filterIndexed { i, c -> costs.withIndex().none { (j, d) -> i != j && asksNoMore(d, c) && (j < i || !asksNoMore(c, d)) } }

    /** Whether whatever pays [b] pays [a] too; both without hybrid symbols, their Phyrexian ones paid with life. */
    private fun asksNoMore(a: ManaCost, b: ManaCost): Boolean {
        if (a.symbols.count(::isPhyrexian) > b.symbols.count(::isPhyrexian)) return false
        fun generic(c: ManaCost) = c.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 }
        fun others(c: ManaCost) = c.symbols.filterNot { it is ManaSymbol.Generic || isPhyrexian(it) }.groupingBy { it }.eachCount()
        val of = others(b)
        val needs = others(a)
        return needs.all { (s, n) -> n <= (of[s] ?: 0) } && generic(a) <= generic(b) + of.values.sum() - needs.values.sum()
    }

    /** A keyword action as a cost, as the cost part it is: collecting evidence N is exiling any number of cards from
     * your graveyard with total mana value N or greater (CR 701.59a). Others stay as they are (not supported yet). */
    fun asCostPart(part: CostPart.Action): CostPart = when (val action = part.action) {
        is arcanum.api.KeywordAction.CollectEvidence -> CostPart.Exile(
            CostObjects.Choose(arcanum.api.ObjectFilter.Any, count = null, total = arcanum.api.Total(arcanum.api.NumericProperty.ManaValue, action.amount)),
            Zone.Graveyard, postBind = part.bind, remember = part.remember)
        // blb: CR 701.61a: "Exile three cards from your graveyard or sacrifice a Food."
        arcanum.api.KeywordAction.Forage -> forage
        else -> part
    }

    /** blb: what foraging is (CR 701.61a), as a cost. */
    val forage: CostPart.OneOf = CostPart.OneOf(listOf(
        Cost(listOf(CostPart.Exile(CostObjects.Choose(arcanum.api.ObjectFilter.Any, count = arcanum.api.Value.Fixed(3)), Zone.Graveyard))),
        Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(arcanum.api.ObjectFilter.Sub(arcanum.api.Subtype("Food")), count = arcanum.api.Value.Fixed(1))))),
    ))

    /** blb: marks the keys of a forage's parts. */
    const val FORAGE = ".forage"

    /** {X} replaced by its value, as generic mana (CR 107.4b); X of 0 adds nothing (CR 107.3). */
    fun withX(cost: ManaCost, x: Map<Char, Int>): ManaCost = ManaCost(cost.symbols.flatMap { s ->
        if (s is ManaSymbol.Variable) (x[s.name] ?: 0).let { v -> if (v <= 0) emptyList() else listOf(ManaSymbol.Generic(v)) } else listOf(s)
    })

    // m12
    /** The mana of [cost]'s {X}, each as a symbol of what may pay it with [xColors] ("Spend only black mana on X", CR 107.3, 601.2h): {B}, or {B/R} for
     * two colours; none when anything may. */
    private fun xMana(cost: ManaCost, x: Map<Char, Int>, xColors: List<arcanum.api.Color>?): List<ManaSymbol> {
        val one = when (xColors?.size) {
            1 -> ManaSymbol.Colored(xColors[0])
            2 -> ManaSymbol.Hybrid(xColors[0], xColors[1])
            else -> return emptyList()
        }
        return List(cost.symbols.sumOf { s -> if (s is ManaSymbol.Variable) (x[s.name] ?: 0).coerceAtLeast(0) else 0 }) { one }
    }

    // m12
    /** [left], what reductions left of [whole], with the generic mana in it that is still [xOf] ([xMana]) as those symbols. The generic mana taken off was
     * that of X first: no rule says which a reduction takes, and what is left is then the easiest to pay (CR 118.7a, 601.2f). */
    private fun paidWith(whole: ManaCost, left: ManaCost, xOf: List<ManaSymbol>): ManaCost {
        if (xOf.isEmpty()) return left
        fun generic(c: ManaCost) = c.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 }
        val still = xOf.drop((generic(whole) - generic(left)).coerceAtLeast(0)).take(generic(left))
        val rest = left.symbols.filterNot { it is ManaSymbol.Generic }
        return normalize(listOf(ManaSymbol.Generic(generic(left) - still.size)) + still + rest)
    }

    /** Generic mana merged into one symbol, first; the rest in order. */
    fun normalize(symbols: List<ManaSymbol>): ManaCost {
        val generic = symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 }
        val rest = symbols.filterNot { it is ManaSymbol.Generic }
        return ManaCost((if (generic > 0) listOf(ManaSymbol.Generic(generic)) else emptyList()) + rest)
    }

    /**
     * CR 118.7: a reduction by generic mana reduces only generic mana (118.7a); by coloured or colourless mana, the
     * matching symbols, and generic mana for what the cost doesn't have (118.7b–d); Phyrexian by one mana of its colour
     * (118.7f); snow by generic (118.7g). The cost's mana, every symbol counted, never goes below [minimum] by taking off generic mana
     * ("This effect can't reduce the mana in that cost to less than one mana": {1}{U} reduced by {1} is {U}, {1} stays {1}).
     * cr 05: the cost's hybrid and Phyrexian symbols are announced before reductions apply (CR 601.2b, 601.2f, 118.13a), as the
     * payer would: a coloured reduction takes a symbol that can be paid with its colour, generic reductions the generic halves of
     * {2/W}-like symbols; a hybrid reduction's half is the payer's (118.7e), kept open where either half would leave a different symbol.
     * cr 41: [coloredOnly] are the symbols of effects that reduce "only the amount of [colour] mana you pay": they take off the same symbols, but
     * never generic mana for a colour the cost lacks (unlike CR 118.7b, c). All the coloured mana comes off together, each of as many of the cost's
     * symbols as can be ({W/B}{W/U} less {W}{B} is {0}, whichever is printed first).
     */
    fun reduce(cost: ManaCost, reduction: ManaCost, minimum: Int = 0, coloredOnly: List<ManaSymbol> = emptyList()): ManaCost {
        val symbols = cost.symbols.toMutableList()
        // CR 118.7a, g: {S} and the like take off one generic mana each
        var genericOff = reduction.symbols.sumOf { r -> when (r) {
            is ManaSymbol.Generic -> r.amount
            ManaSymbol.Snow, is ManaSymbol.Variable -> 1
            else -> 0
        } }
        fun genericLeft() = symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 } - genericOff
        fun off(i: Int): Boolean = (i >= 0).also { if (it) symbols.removeAt(i) }
        // One mana of [color] off a symbol ([takenIn]), for a hybrid or Phyrexian reduction
        fun colorOff(color: arcanum.api.Color): Boolean = off(symbols.indices.filter { i -> has(symbols[i], color) &&
            (takenIn(symbols[i])!! < GENERIC || genericLeft() <= 0) }.minByOrNull { takenIn(symbols[it])!! } ?: -1)
        fun colorlessOff(): Boolean = off(symbols.indexOf(ManaSymbol.Colorless)) || off(symbols.indexOfFirst { it is ManaSymbol.ColorlessHybrid })
        // CR 118.7e: the payer chooses a half; when the cost has a symbol for each, one of them stays, which one still open
        fun eitherOff(a: ManaSymbol, b: ManaSymbol, both: ManaSymbol, aOff: () -> Boolean, bOff: () -> Boolean) {
            val ia = symbols.indexOf(a)
            val ib = symbols.indexOf(b)
            when {
                ia >= 0 && ib >= 0 -> { symbols[minOf(ia, ib)] = both; symbols.removeAt(maxOf(ia, ib)) }
                off(ia) || off(ib) -> {}
                aOff() || bOff() -> {}
                else -> genericOff += 1
            }
        }
        // The coloured mana: what each takes off is one of the cost's symbols or one of its generic mana (null)
        val colors = (coloredOnly + reduction.symbols).filterIsInstance<ManaSymbol.Colored>().map { it.color }
        val only = coloredOnly.count { it is ManaSymbol.Colored }
        val slots = (symbols.indices.filter { takenIn(symbols[it]) != null } + List(genericLeft().coerceIn(0, colors.size)) { null })
            .sortedBy { i -> if (i == null) GENERIC else takenIn(symbols[i]) }
        val taken = paired(slots.size, colors.size) { s, c -> slots[s].let { i -> if (i == null) c >= only else has(symbols[i], colors[c]) } }
        // one that finds neither takes off a generic half (below), or nothing if it is of coloured mana only
        genericOff += taken.withIndex().count { (c, s) -> if (s == null) c >= only else slots[s] == null }
        taken.mapNotNull { s -> s?.let { slots[it] } }.sortedDescending().forEach { symbols.removeAt(it) }
        reduction.symbols.forEach { r ->
            when (r) {
                ManaSymbol.Colorless -> if (!colorlessOff()) genericOff += 1
                // CR 118.7f: one mana of its colour: a symbol of that colour, then the same Phyrexian symbol
                is ManaSymbol.Phyrexian -> if (!off(symbols.indexOf(ManaSymbol.Colored(r.color))) && !off(symbols.indexOf(r)) && !colorOff(r.color)) genericOff += 1
                // msh: CR 118.7e: the payer chooses a half ({W}{W/U} less {W/U} is {W/U})
                is ManaSymbol.Hybrid -> eitherOff(ManaSymbol.Colored(r.first), ManaSymbol.Colored(r.second), r, { colorOff(r.first) }, { colorOff(r.second) })
                is ManaSymbol.PhyrexianHybrid -> if (!off(symbols.indexOf(r))) eitherOff(ManaSymbol.Colored(r.first), ManaSymbol.Colored(r.second),
                    ManaSymbol.Hybrid(r.first, r.second), { colorOff(r.first) }, { colorOff(r.second) })
                is ManaSymbol.ColorlessHybrid -> if (!off(symbols.indexOf(r))) eitherOff(ManaSymbol.Colorless, ManaSymbol.Colored(r.color), r,
                    { colorlessOff() }, { colorOff(r.color) })
                // CR 118.7e: the generic half takes its number of generic mana off; with a symbol of its colour and generic mana in the cost,
                // either half leaves a different cost: that symbol becomes {N/C} for the N generic taken off
                is ManaSymbol.GenericHybrid -> if (!off(symbols.indexOf(r))) {
                    val i = symbols.indexOf(ManaSymbol.Colored(r.color))
                    val k = minOf(genericLeft(), r.amount)
                    when {
                        i >= 0 && k > 0 -> { symbols[i] = ManaSymbol.GenericHybrid(k, r.color); genericOff += k }
                        off(i) -> {}
                        genericLeft() > 0 -> genericOff += r.amount
                        !colorOff(r.color) -> genericOff += r.amount
                    }
                }
                is ManaSymbol.Generic, is ManaSymbol.Colored, ManaSymbol.Snow, is ManaSymbol.Variable -> {}
            }
        }
        val generic = symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 }
        val rest = symbols.filterNot { it is ManaSymbol.Generic }
        // woe chunk 08: "can't reduce the mana in that cost to less than one mana": the other symbols count toward the minimum
        val left = maxOf(minOf(generic, (minimum - rest.size).coerceAtLeast(0)), generic - genericOff)
        // cr 05: generic mana taken off beyond the cost's own comes off the generic halves of {2/W}-like symbols, announced so
        var extra = genericOff - (generic - left)
        var count = left + rest.size
        val lowered = rest.mapNotNull { s ->
            if (s !is ManaSymbol.GenericHybrid || extra <= 0) return@mapNotNull s
            val take = minOf(extra, s.amount - (if (count - 1 < minimum) 1 else 0))
            if (take <= 0) return@mapNotNull s
            extra -= take
            if (s.amount == take) null.also { count -= 1 } else ManaSymbol.GenericHybrid(s.amount - take, s.color)
        }
        return ManaCost((if (left > 0) listOf(ManaSymbol.Generic(left)) else emptyList()) + lowered)
    }

    /** cr 05: which of a cost's symbols a coloured reduction takes off first: one of its colour, then one announced as it (CR 601.2b): a {2/W}-like
     * or a hybrid one (paying its other half would leave as much to pay or more), then [GENERIC] mana, and last a Phyrexian one (2 life would pay it);
     * null: none. */
    private fun takenIn(s: ManaSymbol): Int? = when (s) {
        is ManaSymbol.Colored -> 0
        is ManaSymbol.GenericHybrid -> 1
        is ManaSymbol.Hybrid -> 2
        is ManaSymbol.ColorlessHybrid -> 3
        is ManaSymbol.Phyrexian, is ManaSymbol.PhyrexianHybrid -> GENERIC + 1
        is ManaSymbol.Generic, ManaSymbol.Colorless, ManaSymbol.Snow, is ManaSymbol.Variable -> null
    }

    private const val GENERIC = 4

    /** Whether [s] can be paid with one mana of [color] (CR 107.4e, f). */
    private fun has(s: ManaSymbol, color: arcanum.api.Color): Boolean = when (s) {
        is ManaSymbol.Colored -> s.color == color
        is ManaSymbol.GenericHybrid -> s.color == color
        is ManaSymbol.Hybrid -> s.first == color || s.second == color
        is ManaSymbol.ColorlessHybrid -> s.color == color
        is ManaSymbol.Phyrexian -> s.color == color
        is ManaSymbol.PhyrexianHybrid -> s.first == color || s.second == color
        is ManaSymbol.Generic, ManaSymbol.Colorless, ManaSymbol.Snow, is ManaSymbol.Variable -> false
    }

    /** The most pairs of one of [a] and one of [b] that [fit] each other: for each of [b], its one of [a] (null: none). One of [a] stays out only when it
     * can't be paired along with the earlier ones that are. */
    private fun paired(a: Int, b: Int, fit: (Int, Int) -> Boolean): List<Int?> {
        val of = arrayOfNulls<Int>(b)
        fun place(i: Int, tried: BooleanArray): Boolean = (0 until b).any { j ->
            if (tried[j] || !fit(i, j)) return@any false
            tried[j] = true
            (of[j].let { it == null || place(it, tried) }).also { if (it) of[j] = i }
        }
        for (i in 0 until a) place(i, BooleanArray(b))
        return of.toList()
    }

    /** A [CostChange] as mana and a count (CR 601.2f). */
    fun expand(change: CostChange, eval: Evaluator): ManaCost {
        val times = eval.value(change.times).coerceAtLeast(0)
        return ManaCost(List(times) { change.mana.symbols }.flatten())
    }

    fun isIncrease(change: CostChange) = change is CostChange.More

    /** Whether the cost names {X} anywhere ([Instructions.announced] aside). */
    fun mentionsX(contributions: List<Contribution>): Boolean = contributions.any { c -> c.cost.parts.any { mentionsX(it) } }

    /** ogw chunk 01: whether [cost] has a {C} in it, or an option of it does (CR 107.4c). */
    fun mentionsColorless(cost: Cost): Boolean = cost.parts.any { part ->
        when (part) {
            is CostPart.Mana -> ManaSymbol.Colorless in part.cost.symbols
            is CostPart.OneOf -> part.options.any { mentionsColorless(it) }
            else -> false
        }
    }

    private fun mentionsX(part: CostPart): Boolean = when (part) {
        is CostPart.Mana -> part.x == null && part.cost.symbols.any { it is ManaSymbol.Variable }
        is CostPart.OneOf -> part.options.any { o -> o.parts.any { mentionsX(it) } }
        else -> false
    }

    /**
     * soi chunk 04: whether [cost], an alternative one to a mana cost with {X} in it, includes X itself (CR 107.3b): in the mana it asks, as that same mana
     * cost ("its flashback cost is equal to its mana cost"), or in anything else ("Discard X cards", "exile a red card with mana value X").
     */
    fun includesX(cost: arcanum.api.Cost): Boolean = cost.parts.any { part ->
        when (part) {
            is CostPart.Mana -> mentionsX(part)
            CostPart.ItsManaCost, is CostPart.ItsManaCostLess -> true
            is CostPart.Waterbend -> part.x == null && part.cost.symbols.any { it is ManaSymbol.Variable }
            is CostPart.OneOf -> part.options.any { includesX(it) }
            // the announced X, or X as the spell's own ability names it ([arcanum.api.Value.CastX])
            else -> readsX(kotlinx.serialization.json.Json.encodeToString(CostPart.serializer(), part))
        }
    }

    // ---- Objects the parts use

    // cr 37
    /** Whether [part] takes only tapped permanents its payer chooses ("a tapped creature you control"). */
    fun takesTapped(part: CostPart): Boolean = (part is CostPart.ReturnToHand || part is CostPart.Sacrifice || part is CostPart.Exile && part.from == Zone.Battlefield) &&
        (objectsOf(part) as? CostObjects.Choose)?.filter.let { it == TAPPED || it is arcanum.api.ObjectFilter.And && TAPPED in it.all }

    /** [part] that [takesTapped], for the untapped ones too. */
    fun withoutTapped(part: CostPart): CostPart {
        fun any(what: CostObjects): CostObjects = if (what !is CostObjects.Choose) what
            else what.copy(filter = (what.filter as? arcanum.api.ObjectFilter.And)?.let { f -> f.copy(all = f.all - TAPPED) } ?: arcanum.api.ObjectFilter.Any)
        return when (part) {
            is CostPart.ReturnToHand -> part.copy(what = any(part.what))
            is CostPart.Sacrifice -> part.copy(what = any(part.what))
            is CostPart.Exile -> part.copy(what = any(part.what))
            else -> part
        }
    }

    private val TAPPED = arcanum.api.ObjectFilter.HasStatus(arcanum.api.Status.Tapped)

    /** How many objects a part uses and from which candidates (CR 601.2h): sacrifice, tap, discard, exile, return,
     * reveal. Null when the part uses no chosen objects. */
    data class ObjectChoice(
        val options: List<ObjectId>, val min: Int, val max: Int?, val text: String, val total: arcanum.api.Total?,
        // rtr chunk 07: the chosen objects must all share this quality ("two nonland cards with the same name")
        val shared: arcanum.api.SharedQuality? = null,
        // mh3 fixes: the chosen objects have at least this many different values of a quality ("four or more card types among them")
        val distinct: arcanum.api.Distinct? = null,
    )

    // znr chunk 07b
    // cr 08
    /** Whether [id] can't become untapped, so no cost can untap it (CR 118.3). */
    fun cantUntap(snap: Snapshot, id: ObjectId): Boolean = snap.view[id]?.has { it == Mechanic.CantBecomeUntapped } == true

    /** Whether [player] can't sacrifice [id] toward a cost: they don't control it, it can't be sacrificed ([Mechanic.CantBeSacrificed], CR 701.21a), or, for the cost
     * of a spell [player] casts or an ability they activate ([castOrActivate]; [manaAbility]: a mana ability), an effect bars it
     * ([Mechanic.CantSacrificeToCastOrActivate], CR 601.2h, 602.2b). */
    fun sacrificeBarred(snap: Snapshot, player: PlayerId, id: ObjectId, castOrActivate: Boolean, manaAbility: Boolean): Boolean {
        // cr 22: nor another player's permanent (CR 701.21a, 118.3): an Equipment its creature's new controller doesn't control (CR 301.5d)
        if (snap.view[id]?.let { it.zone == Zone.Battlefield && it.controller != player } == true) return true
        if (snap.view[id]?.has { it is Mechanic.CantBeSacrificed } == true) return true
        if (!castOrActivate) return false
        val bars = snap.view.players[player]?.mechanics.orEmpty().mapNotNull { a ->
            (a.mechanic as? Mechanic.CantSacrificeToCastOrActivate)?.takeIf { !manaAbility || !it.exceptManaAbilities }
        }
        if (bars.isEmpty()) return false
        val eval = snap.evaluator(player)
        return bars.any { eval.matches(it.permanents, id) }
    }

    // aer fixes
    /** Whether [objects] names a group that may have nothing in it ("your hand", "the cards exiled with it") rather than objects one by one ("it",
     * "this card", "that creature"). An empty group can pay a cost ("discard your hand" with no cards in hand); an object that isn't there any more,
     * or never was (an "up to one" target not chosen), can't (CR 118.3, 400.7). */
    fun mayBeNone(objects: arcanum.api.Objects): Boolean = when (objects) {
        is arcanum.api.Objects.Each, is arcanum.api.Objects.LibraryCards, is arcanum.api.Objects.AttachmentsOf, is arcanum.api.Objects.AttackedBy,
        is arcanum.api.Objects.Remembered, is arcanum.api.Objects.LinkedTo, is arcanum.api.Objects.PaidWith, is arcanum.api.Objects.Random,
        is arcanum.api.Objects.Where, is arcanum.api.Objects.Except, is arcanum.api.Objects.TopOfGraveyard,
        is arcanum.api.Objects.MostVotes -> true
        is arcanum.api.Objects.Union -> objects.parts.all { mayBeNone(it) }
        arcanum.api.Objects.Self, is arcanum.api.Objects.Target, is arcanum.api.Objects.Bound, is arcanum.api.Objects.EventObject,
        is arcanum.api.Objects.AttachedTo, arcanum.api.Objects.SelfAfter, arcanum.api.Objects.Tested, is arcanum.api.Objects.PairedWith,
        arcanum.api.Objects.Affected, arcanum.api.Objects.Granter, is arcanum.api.Objects.SourceOf, arcanum.api.Objects.Creator,
        arcanum.api.Objects.ThisAbility -> false
    }

    // aer sweep
    /** Whether [part] is paid with an object it names one by one that isn't there ([mayBeNone]), so it can't be paid (CR 118.3, 400.7). */
    fun namesNothing(part: CostPart, eval: Evaluator): Boolean {
        val what = objectsOf(part) as? CostObjects.These ?: return false
        return !mayBeNone(what.objects) && eval.objects(what.objects).isEmpty()
    }

    // cr 64
    /** What the keyword action [action], paid as a cost, needs where it is: the Equipment to unattach (CR 701.3d), the permanent to exert (CR 701.43c); null for another. */
    fun actsOn(action: arcanum.api.KeywordAction): arcanum.api.Objects? = when (action) {
        is arcanum.api.KeywordAction.Unattach -> action.objects
        is arcanum.api.KeywordAction.Exert -> action.objects
        else -> null
    }

    /** Whether [action] can be done to what it names ([actsOn]) as [state] is, so that it can be paid as a cost (CR 118.3): only an attached permanent can be unattached. */
    fun canPerform(state: arcanum.engine.state.GameState, eval: Evaluator, action: arcanum.api.KeywordAction): Boolean = actsOn(action)?.let { objects ->
        eval.objects(objects).any { id -> state.obj(id)?.let { o -> o.zone == Zone.Battlefield && !o.phasedOut && (action !is arcanum.api.KeywordAction.Unattach || o.attachedTo != null) } == true }
    } ?: true

    /** The objects [part] is paid with; null for a part paid with none, and for a keyword action. */
    fun objectsOf(part: CostPart): CostObjects? = when (part) {
        CostPart.TapSelf, CostPart.UntapSelf -> CostObjects.Self
        is CostPart.Sacrifice -> part.what
        is CostPart.TapObjects -> part.what
        is CostPart.UntapObjects -> part.what
        is CostPart.Discard -> part.what
        is CostPart.Exile -> part.what
        is CostPart.ReturnToHand -> part.what
        is CostPart.PutOnBottomOfLibrary -> part.what
        is CostPart.PutIntoGraveyard -> part.what
        is CostPart.Reveal -> part.what
        is CostPart.RemoveCounters -> part.from
        is CostPart.PutCounters -> part.on
        else -> null
    }

    /** The parts of one cost that need different objects, as casting and resolving pay them. */
    enum class Uses { Moves, Taps, Untaps }

    /**
     * lci: CR 601.2h, 118.3: each object pays one part of the cost: one sacrificed, exiled, discarded or returned for a part is gone for
     * the others, and one tapped for a part can't be tapped for another ("Craft with a Dinosaur, a Merfolk, …": a Dinosaur
     * Merfolk is one of them). The parts whose objects must differ from [part]'s, or null; one tapped can still be sacrificed.
     */
    fun usesOf(part: CostPart): Uses? = when (part) {
        is CostPart.Sacrifice, is CostPart.Exile, is CostPart.Discard, is CostPart.ReturnToHand, is CostPart.PutOnBottomOfLibrary,
        is CostPart.PutIntoGraveyard -> Uses.Moves
        CostPart.TapSelf, is CostPart.TapObjects -> Uses.Taps
        CostPart.UntapSelf, is CostPart.UntapObjects -> Uses.Untaps
        else -> null
    }

    /** CR 601.2h, 118.3: whether each of [places] can have an object of its own among those it offers. */
    fun eachHasItsOwn(places: List<List<ObjectId>>): Boolean {
        val holder = mutableMapOf<ObjectId, Int>()
        fun place(i: Int, seen: MutableSet<ObjectId>): Boolean = places[i].any { o ->
            seen.add(o) && (holder[o]?.let { place(it, seen) } ?: true).also { if (it) holder[o] = i }
        }
        return places.indices.all { place(it, mutableSetOf()) }
    }

    // cr 25
    /** Whether counters of a kind can't be put on an object by [player] paying a cost of [source] ("… can't have counters put on them", CR 614.17b). */
    fun countersBarred(snap: Snapshot, player: PlayerId, source: ObjectId?): (ObjectId, arcanum.api.CounterKind) -> Boolean {
        // worked out on a board of its own only when some effect keeps counters off something
        if (snap.view.game.rules.none { r -> (r.mechanic as? Mechanic.Replacement)?.let { it.event is arcanum.api.EventPattern.CountersPut && arcanum.api.Modification.Skip in it.modify } == true })
            return { _, _ -> false }
        val act = arcanum.engine.action.Act(arcanum.engine.change.Recorder(snap.state.deepCopy(), snap.view, snap.prefs), arcanum.engine.action.Asker.NONE)
        val cause = arcanum.engine.action.Cause(player, source, key = "cost")
        return { id, kind -> !arcanum.engine.action.Actions.canPutCounters(act, cause, arcanum.engine.state.TargetRef.Object(id), kind) }
    }

    // cr 62
    /** CR 601.2h: whether [part] involves a random element (a card discarded at random, a card picked from a face-down pile in exile, CR 406.4) or moves objects from
     * the library to a public zone: it is paid after the costs that don't. */
    fun paidLast(part: CostPart): Boolean = when (part) {
        is CostPart.Discard -> part.random
        is CostPart.Mill -> true
        is CostPart.Exile -> part.from == Zone.Library || Zone.Library in part.alsoFrom
        is CostPart.PutIntoGraveyard -> part.from == Zone.Library || part.from == Zone.Exile
        is CostPart.Action -> when (part.action) {
            is arcanum.api.KeywordAction.Manifest, is arcanum.api.KeywordAction.ManifestDread, is arcanum.api.KeywordAction.Cloak,
            is arcanum.api.KeywordAction.Discover, is arcanum.api.KeywordAction.Explore -> true
            else -> false
        }
        else -> false
    }

    /** The cards a cost discarding at random picks among (CR 701.9b) from [player]'s hand but for [but]; null for any other part. */
    fun randomDiscard(snap: Snapshot, player: PlayerId, but: Set<ObjectId>, part: CostPart, eval: Evaluator): ObjectChoice? {
        val choose = (part as? CostPart.Discard)?.takeIf { it.random }?.what as? CostObjects.Choose ?: return null
        val among = snap.state.cardsIn(Zone.Hand, player).filter { it !in but && eval.matches(choose.filter, it) }
        return ObjectChoice(among, choose.count?.let { eval.value(it) } ?: 0, null, describe(part), null)
    }

    /** The objects [part] names, chosen or not, a keyword action's too; null when it names none. */
    private fun named(part: CostPart): CostObjects? = when (part) {
        // CR 701.4a: beholding is revealing a card from the hand or choosing a permanent you control
        is CostPart.Action -> when (val action = part.action) {
            is arcanum.api.KeywordAction.Behold -> CostObjects.Choose(action.filter, count = action.count)
            // ecl: CR 701.68a: a creature you control gets the counters
            is arcanum.api.KeywordAction.Blight -> CostObjects.Choose(arcanum.api.ObjectFilter.Type(CardType.Creature), count = arcanum.api.Value.Fixed(1))
            else -> null
        }
        else -> objectsOf(part)
    }

    /** Whether an announced value says which objects may be chosen for [part] ("Sacrifice a creature with mana value X"), not only how many or how much of them. */
    fun choosesByAnnounced(part: CostPart): Boolean {
        val choose = named(part) as? CostObjects.Choose ?: return false
        return readsX(kotlinx.serialization.json.Json.encodeToString(CostObjects.serializer(), choose.copy(count = null, total = choose.total?.takeIf { it.exactly })))
    }

    /** Whether [written], a cost as it is serialized, reads an announced value: as [arcanum.api.Value.Announced], or the spell's X in a cost that isn't part of its text's instructions, a
     * flashback cost's ([arcanum.api.Value.CastX]). */
    fun readsX(written: String): Boolean = READS_ANNOUNCED in written || "\"cast-x\"" in written

    /** What a serialized definition holds when it reads an announced value ([arcanum.api.Value.Announced]). */
    const val READS_ANNOUNCED = "\"announced\""

    /** Whether an announced value says how much or how many [part] takes, and nothing else of it, so that it takes more the bigger the value is ("Discard X cards", "Pay X life", "−X"). */
    fun growsWithAnnounced(part: CostPart): Boolean = !choosesByAnnounced(part) && when (part) {
        is CostPart.PayLife -> grows(part.amount)
        is CostPart.PayEnergy -> grows(part.amount)
        is CostPart.Mill -> grows(part.count)
        is CostPart.RemoveCounters -> grows(part.amount)
        is CostPart.Loyalty -> (part.amount as? arcanum.api.Value.Times)?.let { it.factor < 0 && grows(it.value) } == true
        else -> (named(part) as? CostObjects.Choose)?.let { choose -> !choose.upTo && (choose.count?.let(::grows) == true || choose.count == null && choose.total?.let { grows(it.atLeast) } == true) } == true
    }

    /** Whether [value] is bigger with a bigger announced value. */
    private fun grows(value: arcanum.api.Value): Boolean = when (value) {
        is arcanum.api.Value.Announced -> true
        // The spell's own X in a cost that isn't part of its text's instructions ("Flashback—{R}{R}, Discard X cards", CR 107.3a)
        is arcanum.api.Value.CastX -> value.of == arcanum.api.Objects.Self
        is arcanum.api.Value.Times -> value.factor > 0 && grows(value.value)
        is arcanum.api.Value.Sum -> value.parts.any(::grows) && value.parts.all { it is arcanum.api.Value.Fixed || grows(it) }
        else -> false
    }

    /** [castOrActivate], [manaAbility]: the cost is of a spell cast or an ability activated (a mana ability), for [sacrificeBarred].
     * [causedBy]: the controller of the ability asking a cost that isn't of [player]'s own cast or activation (a cost to attack or block, CR 508.1h, 509.1d): one
     * including a sacrifice or discard that player's abilities can't cause can't be paid (emn fixes, CR 118.1, 614.17b). */
    fun objectChoice(snap: Snapshot, player: PlayerId, self: ObjectId?, part: CostPart, eval: Evaluator, tappedByCost: ObjectId? = null,
                     castOrActivate: Boolean = true, manaAbility: Boolean = false, causedBy: PlayerId? = null): ObjectChoice? {
        val what: CostObjects = named(part) ?: return null
        val choose = what as? CostObjects.Choose ?: return null
        if (part is CostPart.Discard && part.random) return null
        val s = snap.state
        val candidates: List<ObjectId> = when (part) {
            is CostPart.Sacrifice, is CostPart.ReturnToHand, is CostPart.TapObjects, is CostPart.UntapObjects, is CostPart.RemoveCounters, is CostPart.PutCounters ->
                s.phasedIn.filter { snap.board.controller(it) == player }
            is CostPart.Discard, is CostPart.Reveal -> s.cardsIn(Zone.Hand, player)
            is CostPart.Action -> (if (part.action is arcanum.api.KeywordAction.Blight) emptyList() else s.cardsIn(Zone.Hand, player)) +
                s.phasedIn.filter { snap.board.controller(it) == player }
            is CostPart.PutOnBottomOfLibrary -> s.cardsIn(part.from, player)
            // bfz: any player's, as its filter says whose (CR 404.1)
            is CostPart.PutIntoGraveyard -> if (part.from.perPlayer) s.players.flatMap { s.cardsIn(part.from, it.id) } else s.cardsIn(part.from, null)
            // lci: craft exiles from among permanents you control and/or cards in your graveyard (CR 702.167a)
            is CostPart.Exile -> (listOf(part.from) + part.alsoFrom).flatMap { from ->
                when (from) {
                    Zone.Battlefield -> s.phasedIn.filter { snap.board.controller(it) == player } // cr 11: CR 702.26b
                    // rtr chunk 11: spells the payer controls ("Exile an instant or sorcery spell you control")
                    Zone.Stack -> s.stack.filter { snap.board.controller(it) == player }
                    Zone.Exile, Zone.Command -> emptyList()
                    else -> s.cardsIn(from, player)
                }
            }
            else -> emptyList()
        }
        // aer fixes, CR 118.3: a cost can't be paid in part, so an object the counters are removed from has them all; one of those they are
        // removed from among has at least one, and together the chosen ones have them all (the total below)
        val removed = (part as? CostPart.RemoveCounters)?.let { eval.value(it.amount) } ?: 0
        val barred by lazy { countersBarred(snap, player, self) } // cr 25
        val options = candidates.filter { id ->
            // CR 602.2b, 701.26a: the {T} of the same cost has tapped the source first, so "Tap an untapped creature" can't be the source
            id != self && !(part is CostPart.TapObjects && id == tappedByCost) && eval.matches(choose.filter, id) && when (part) {
                // neo chunk 06: "can't crew Vehicles": not tapped for that keyword's cost (CR 702.122a)
                is CostPart.TapObjects -> s.obj(id)?.tapped == false && (choose.total?.property as? arcanum.api.NumericProperty.PowerFor)
                    ?.let { p -> snap.view[id]?.has { it is Mechanic.CantTapFor && it.keyword == p.keyword } } != true
                is CostPart.UntapObjects -> s.obj(id)?.tapped == true && !cantUntap(snap, id) // cr 08
                is CostPart.Sacrifice -> !sacrificeBarred(snap, player, id, castOrActivate, manaAbility) && // znr chunk 07b
                    (causedBy == null || !arcanum.engine.action.Actions.sacrificeShielded(snap.view[id]?.mechanics.orEmpty(), causedBy) { snap.evaluator(it) })
                is CostPart.Discard -> causedBy == null ||
                    !arcanum.engine.action.Actions.discardShielded(snap.view.players[player]?.mechanics.orEmpty(), causedBy) { snap.evaluator(it) }
                is CostPart.RemoveCounters -> eval.property(arcanum.api.NumericProperty.Counters(part.kind), id) >= if (part.distributed) 1 else removed
                // cr 25: nor what the counters can't be put on (CR 701.68b, 614.17b)
                is CostPart.PutCounters -> eval.value(part.amount) <= 0 || !barred(id, part.kind)
                // hou fixes 5: blight 0 puts none (CR 118.5)
                is CostPart.Action -> (part.action as? arcanum.api.KeywordAction.Blight)?.let { eval.value(it.count) <= 0 || !barred(id, arcanum.api.CounterKind.PowerToughness(-1, -1)) } != false
                else -> true
            }
        }
        val count = choose.count?.let { eval.value(it) }
        val text = describe(part)
        // rtr chunk 07: only objects with enough others sharing the quality can be among the chosen
        val sharing = choose.shared?.let { q -> options.filter { a -> options.count { b -> b != a && eval.shares(q, a, b) } >= (count ?: 1) - 1 } } ?: options
        // aer fixes: the counters taken from among them, together (CR 118.3, 601.2h); none (X = 0) ask nothing of the chosen ones
        val total = choose.total ?: (part as? CostPart.RemoveCounters)?.takeIf { it.distributed && removed > 0 }
            ?.let { arcanum.api.Total(arcanum.api.NumericProperty.Counters(it.kind), arcanum.api.Value.Fixed(removed)) }
        // cr 24, CR 701.59a: any number of cards with total mana value 0 or greater can be none; "one or more … with total mana value X" is exact
        val none = total?.let { t -> !t.exactly && eval.value(t.atLeast) <= 0 } == true
        return if (total != null) ObjectChoice(sharing, if (none) 0 else 1, null, text, total, choose.shared, choose.distinct)
            // lci: "one or more", "four or more" (craft, CR 702.167a)
            else ObjectChoice(sharing, if (choose.upTo) 0 else count ?: choose.atLeast ?: 0, count, text, null, choose.shared, choose.distinct)
    }

    /** lci chunk 09: some of [options], at least [min] of them, whose [value]s add up to exactly [target] ("with total mana value X");
     * null when none do. Values below 0 count as 0 (CR 107.1b). */
    fun exactSubset(options: List<ObjectId>, min: Int, target: Int, value: (ObjectId) -> Int): List<ObjectId>? {
        // for each sum reachable so far, the most objects reaching it (more objects only help reach [min]); each option used once
        val most = HashMap<Int, List<ObjectId>>().apply { put(0, emptyList()) }
        for (id in options) {
            val v = value(id).coerceAtLeast(0)
            for ((sum, chosen) in most.toList()) { // pairs, not live entries: Wasm entries refuse reads once the map changes
                val s = sum + v
                if (s <= target && (most[s]?.size ?: -1) < chosen.size + 1) most[s] = chosen + id
            }
        }
        return most[target]?.takeIf { it.size >= min && it.isNotEmpty() }
    }

    /** A plain description of a cost part, for decisions ("Sacrifice a creature"). */
    fun describe(part: CostPart): String = when (part) {
        is CostPart.Sacrifice -> "Sacrifice"
        is CostPart.TapObjects -> "Tap"
        is CostPart.UntapObjects -> "Untap"
        is CostPart.Discard -> "Discard"
        is CostPart.Exile -> "Exile from ${part.from}"
        is CostPart.ReturnToHand -> "Return to hand"
        is CostPart.PutOnBottomOfLibrary -> "Put on the bottom of your library from ${part.from}"
        is CostPart.PutIntoGraveyard -> "Put from ${part.from} into its owner's graveyard"
        is CostPart.Reveal -> "Reveal"
        is CostPart.Action -> when (part.action) {
            is arcanum.api.KeywordAction.Behold -> "Behold (reveal from your hand or choose one you control)"
            // ecl
            is arcanum.api.KeywordAction.Blight -> "Blight (put -1/-1 counters on a creature you control)"
            // blb
            arcanum.api.KeywordAction.Forage -> "Forage"
            // cr 64
            is arcanum.api.KeywordAction.Unattach -> "Unattach"
            is arcanum.api.KeywordAction.Exert -> "Exert"
            else -> "Do"
        }
        is CostPart.RemoveCounters -> "Remove counters from"
        is CostPart.PutCounters -> "Put counters on"
        is CostPart.PayLife -> "Pay life"
        is CostPart.Mana -> "Pay ${part.cost}"
        is CostPart.OneOf -> part.options.joinToString(" or ") { o -> o.parts.joinToString(", ") { describe(it) } }
        // blb
        is CostPart.ChoosePlayer -> "Choose a player"
        // ecl
        is CostPart.Choose -> "Choose"
        is CostPart.RevealChoice -> "Reveal the chosen ${part.key}"
        else -> arcanum.engine.decision.Texts.costName(part)
    }

    /** Whether a creature [id] can pay its own {T}: it isn't summoning sick (CR 302.6). */
    fun isCreature(snap: Snapshot, id: ObjectId) = snap.view[id]?.characteristics?.isType(CardType.Creature) == true
}
