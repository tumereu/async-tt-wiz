package arcanum.engine.resolution

import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.ManaCost
import arcanum.api.ManaSymbol
import arcanum.api.Zone
import arcanum.engine.action.Actions
import arcanum.engine.action.PlannedMove
import arcanum.engine.casting.snapshot
import arcanum.engine.mana.Mana
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Meaning
import arcanum.engine.decision.Answer
import arcanum.engine.decision.RandomKind
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef

/**
 * Costs paid while a spell or ability resolves (CR 118.12, D40): "you may pay …", "unless … pays", ward. A cost can be
 * chosen only if it can be paid in full (CR 601.2h, 118.3). Mana is paid with a
 * [arcanum.engine.decision.Decision.ManaPayment] (pool mana, every mana ability, life for Phyrexian symbols, CR 605.3a). An X nothing
 * defines is chosen by the payer as they pay, from 0 to the most they may pay (CR 107.3f), and the rest of the resolution reads it as X;
 * "its mana cost" is the mana cost of the resolving ability's source (CR 107.3h: its X is 0 unless it is a spell on the Stack; no mana
 * cost is an unpayable cost, CR 118.6). A [CostPart.Manual] (text a definition couldn't express, which
 * [arcanum.engine.CardSupport.manualParts] names) can't be paid.
 */
internal object Costs {
    fun describe(cost: Cost): String = cost.parts.joinToString(", ") { part ->
        when (part) {
            is CostPart.Mana -> if (part.timesChosenAs != null) "${part.cost} any number of times" else part.cost.toString()
            is CostPart.PayLife -> "life"
            // "Pay forage?" rather than "Pay action?" for a definition without printed text
            is CostPart.Action -> arcanum.engine.decision.Texts.words(arcanum.engine.decision.Texts.className(part.action) ?: "action")
            else -> arcanum.engine.decision.Texts.words(arcanum.engine.decision.Texts.costName(part))
        }
    }

    /** blb: the forage question's sentence (CR 701.61a). */
    const val FORAGE_TEXT = "To forage, exile three cards from your graveyard or sacrifice a Food."

    // cr 33
    /** [cost] with each [CostPart.Repeated] as the parts it is paid as now: its cost that many times, amounts of one thing (life, energy, milled cards)
     * added up, since they must be there together (CR 702.24a, 118.3, 119.4). */
    fun spelledOut(scope: Scope, cost: Cost): Cost {
        if (cost.parts.none { it is CostPart.Repeated }) return cost
        return Cost(cost.parts.flatMap { part ->
            if (part !is CostPart.Repeated) return@flatMap listOf(part)
            val n = scope.value(part.times).coerceAtLeast(0)
            spelledOut(scope, part.cost).parts.flatMap { copies(scope, it, n) }
        })
    }

    /** [part] to be paid [n] times: amounts of one thing (mana, life, energy, milled cards) as one part, any other listed [n] times. */
    private fun copies(scope: Scope, part: CostPart, n: Int): List<CostPart> {
        fun total(amount: arcanum.api.Value) = arcanum.api.Value.Fixed(scope.value(amount).coerceAtLeast(0) * n)
        return when {
            n <= 1 -> List(n) { part }
            part is CostPart.Mana && part.timesChosenAs == null && unknownX(part.cost, part.x).isEmpty() ->
                listOf(part.copy(times = total(part.times ?: arcanum.api.Value.Fixed(1))))
            part is CostPart.PayLife -> listOf(part.copy(amount = total(part.amount)))
            part is CostPart.PayEnergy -> listOf(part.copy(amount = total(part.amount)))
            part is CostPart.Mill -> listOf(part.copy(count = total(part.count)))
            else -> List(n) { part }
        }
    }

    /** Whether [payer] can pay all of [cost] (CR 118.3): each part, and (aer sweep) all of them together, each object paying one part. */
    fun canPay(scope: Scope, payer: PlayerId, cost: Cost): Boolean =
        cost.parts.all { canPay(scope, payer, it) || afterMana(scope, payer, it, cost.parts) } && (cost.parts.size < 2 || ways(cost.parts).any { together(scope, payer, it) })

    // ogw fix 10
    /** Whether [part] asks life [payer] may gain from the mana abilities that pay the mana of [parts] first (CR 119.4, 601.2g, h, 608.2g): whether a payment does is asked with the mana
     * ([together]). */
    private fun afterMana(scope: Scope, payer: PlayerId, part: CostPart, parts: List<CostPart>): Boolean = parts.any(::isMana) && when (part) {
        is CostPart.PayLife -> !Actions.cantLoseLife(scope.act, payer) && Mana.lifeReach(scope.act.recorder.snapshot(), payer).let { it >= lifeAmount(scope, payer, part).at(it) }
        is CostPart.OneOf -> part.options.any { way -> way.parts.all { canPay(scope, payer, it) || afterMana(scope, payer, it, parts) } }
        else -> false
    }

    /**
     * Whether [payer] being able to pay [cost] depends on cards only they may see (I-D18): a part that chooses cards in a
     * hidden zone by what they are ("discard a land card") could go either way, and every part that can't be paid is one
     * of those.
     */
    fun hiddenDecides(scope: Scope, payer: PlayerId, cost: Cost): Boolean {
        val deciding = cost.parts.filter { hiddenDecides(scope, payer, it) }
        return deciding.isNotEmpty() && cost.parts.all { it in deciding || canPay(scope, payer, it) }
    }

    private fun hiddenDecides(scope: Scope, payer: PlayerId, part: CostPart): Boolean = when (part) {
        is CostPart.Discard -> !part.random && !Actions.cantBeMadeToDiscard(scope.act, payer, scope.causedBy) && poolDecides(scope, payer, part.what, Zone.Hand)
        is CostPart.Exile -> poolDecides(scope, payer, part.what, part.from)
        is CostPart.PutIntoGraveyard -> poolDecides(scope, payer, part.what, part.from)
        is CostPart.Reveal -> poolDecides(scope, payer, part.what, Zone.Hand)
        // Each option is looked at, so every unknown card is filled in
        is CostPart.OneOf -> part.options.map { hiddenDecides(scope, payer, it) }.any { it }
        else -> false
    }

    private fun poolDecides(scope: Scope, payer: PlayerId, what: CostObjects, zone: Zone): Boolean {
        val choose = what as? CostObjects.Choose ?: return false
        val e = scope.eval()
        return scope.act.hiddenDecides(payer, pool(scope, payer, zone, choose.filter)) { e.identityDecides(choose.filter, it) }
    }

    private fun namesOwner(filter: arcanum.api.ObjectFilter): Boolean = when (filter) {
        is arcanum.api.ObjectFilter.OwnedBy -> true
        is arcanum.api.ObjectFilter.And -> filter.all.any { namesOwner(it) }
        else -> false
    }

    private fun canPay(scope: Scope, payer: PlayerId, part: CostPart): Boolean {
        val state = scope.act.state
        return when (part) {
            // CR 118.3, 608.2g: mana abilities may be activated while paying; a cost is payable when a payment is found
            // An X nothing defines may be chosen as 0 (CR 107.3f)
            // mid chunk 10: "pay {2}{R} any number of times": paying it 0 times is always possible (CR 603.12a)
            is CostPart.Mana, CostPart.ItsManaCost, is CostPart.ItsManaCostLess, is CostPart.ManaCostOf, is CostPart.Waterbend -> manaPayable(scope, payer, part)
            // (a repeated cost is spelled out before it is asked, [spelledOut])
            is CostPart.Manual, is CostPart.Repeated -> false
            CostPart.TapSelf, CostPart.UntapSelf, is CostPart.TapObjects, is CostPart.UntapObjects, is CostPart.Sacrifice, is CostPart.Discard,
            is CostPart.Exile, is CostPart.ReturnToHand, is CostPart.PutOnBottomOfLibrary, is CostPart.PutIntoGraveyard, is CostPart.Reveal, is CostPart.RemoveCounters,
            is CostPart.PutCounters -> suffices(scope, use(scope, payer, part)!!)
            // CR 119.4: a player can pay life only if their life total is at least that much
            // cr 05: 0 life can always be paid, at any life total (CR 118.3b, 119.4b)
            is CostPart.PayLife -> scope.value(part.amount).let { n -> n <= 0 || state.player(payer).life >= n && !Actions.cantLoseLife(scope.act, payer) } // mh3: CR 119.8
            is CostPart.PayEnergy -> state.player(payer).counters(CounterKind.Energy) >= scope.value(part.amount)
            // hou sweep: not by a player who can't get them (CR 118.3)
            is CostPart.GetCounters -> scope.value(part.amount) <= 0 ||
                Actions.canPutCounters(scope.act, scope.cause.copy(controller = payer), arcanum.engine.state.TargetRef.Player(payer), part.kind)
            is CostPart.Loyalty -> scope.value(part.amount) == 0 || scope.value(part.amount) > 0 &&
                scope.self?.let { Actions.canPutCounters(scope.act, scope.cause.copy(controller = payer), arcanum.engine.state.TargetRef.Object(it), CounterKind.Loyalty) } != false ||
                (scope.self?.let { state.obj(it)?.counters(CounterKind.Loyalty) } ?: 0) >= -scope.value(part.amount)
            is CostPart.Mill -> state.cardsIn(Zone.Library, payer).let { cards -> scope.leaving.let { gone -> cards.count { it !in gone } } } >= scope.value(part.count)
            // mkm fix: only a choice the source keeps can be revealed (CR 118.3)
            is CostPart.RevealChoice -> scope.self?.let { state.obj(it) }?.linked?.get(arcanum.engine.query.GrantedMemory.ownKey(scope.names, part.key)) != null
            is CostPart.OneOf -> part.options.any { canPay(scope, payer, it) }
            // blb: forage can be paid when one of its two ways can (CR 701.61a)
            is CostPart.Action -> when (val action = part.action) {
                arcanum.api.KeywordAction.Forage -> canPay(scope, payer, arcanum.engine.casting.Costs.forage)
                // fra: something to behold (CR 701.4a)
                is arcanum.api.KeywordAction.Behold -> Effects.beholdable(scope, payer, action.filter).size >= scope.value(action.count)
                // khm chunk 04: CR 701.3d: only an attached object can be unattached
                is arcanum.api.KeywordAction.Unattach -> scope.affected(action.objects).any { state.obj(it)?.zone == Zone.Battlefield && state.obj(it)?.attachedTo != null }
                // ecl: CR 701.68b: blighting needs a creature to put the counters on
                is arcanum.api.KeywordAction.Blight -> Effects.blightable(scope, payer, scope.value(action.count)).isNotEmpty()
                // CR 701.59b: collecting evidence needs that total mana value in the graveyard
                is arcanum.api.KeywordAction.CollectEvidence -> state.cardsIn(Zone.Graveyard, payer)
                    .sumOf { scope.eval().property(arcanum.api.NumericProperty.ManaValue, it) } >= scope.value(action.amount)
                else -> true
            }
            is CostPart.ChoosePlayer -> state.players.any { scope.eval().matches(part.filter, it.id) }
            // ecl: a choice made as the cost is paid can always be made
            is CostPart.Choose -> true
        }
    }

    // ogw fix 12
    private fun lifeAmount(scope: Scope, payer: PlayerId, part: CostPart.PayLife) = arcanum.engine.mana.LifeAmount.of(scope.act.state, payer, scope.eval(), part.amount)

    /** Whether the mana [part] asks for may be paid, any X nothing defines being 0, with [reserved] left for the rest of the cost. */
    private fun manaPayable(scope: Scope, payer: PlayerId, part: CostPart, reserved: Mana.Reserved = Mana.Reserved.NONE): Boolean = when (part) {
        is CostPart.Mana -> part.timesChosenAs != null ||
            mayPay(scope, payer, manaCost(scope, part, unknownX(part.cost, part.x).associateWith { 0 })!!, hasX(part.cost), reserved)
        CostPart.ItsManaCost -> itsManaCost(scope)?.let { mayPay(scope, payer, it, reserved = reserved) } ?: false
        is CostPart.ItsManaCostLess -> itsManaCost(scope)?.let { less(it, part.less).any { way -> mayPay(scope, payer, way, reserved = reserved) } } ?: false
        is CostPart.ManaCostOf -> manaCostOf(scope, part)?.any { mayPay(scope, payer, it, reserved = reserved) } ?: false
        // tla: CR 701.67a: tapping artifacts and creatures for its generic mana, the rest paid with mana
        is CostPart.Waterbend -> leastTaps(scope, payer, withX(scope, part.cost, part.x, unknownX(part.cost, part.x).associateWith { 0 })!!, reserved) != null
        else -> true
    }

    private fun mayPay(scope: Scope, payer: PlayerId, cost: ManaCost, xCost: Boolean = false, reserved: Mana.Reserved = Mana.Reserved.NONE): Boolean =
        if (Mana.needs(cost).isEmpty()) Mana.lifePays(scope.act.recorder.snapshot(), payer, reserved.life)
        else Mana.mayPay(scope.act.recorder.snapshot(), payer, cost, null, reserved = reserved, xCost = xCost)

    // ---- The parts of one cost together (aer sweep, CR 118.3, 601.2h)

    /** What a part of a cost can be paid with: [options], at least [least] of them ([named]: the part names them, nothing is chosen). */
    private class Use(val part: CostPart, val options: List<ObjectId>, val least: Int, val named: Boolean) {
        val moves: Boolean get() = arcanum.engine.casting.Costs.usesOf(part) == arcanum.engine.casting.Costs.Uses.Moves
        /** The part names a group, which may be left with less ("discard your hand"). */
        val group: Boolean get() = (arcanum.engine.casting.Costs.objectsOf(part) as? CostObjects.These)?.let { arcanum.engine.casting.Costs.mayBeNone(it.objects) } == true
        fun without(ids: Collection<ObjectId>): Use = if (options.none { it in ids }) this else Use(part, options.filter { it !in ids }, least, named)
    }

    /** What [payer] can pay [part] with; null when it takes no objects. */
    private fun use(scope: Scope, payer: PlayerId, part: CostPart): Use? {
        val state = scope.act.state
        fun of(what: CostObjects, zone: Zone, extra: (ObjectId) -> Boolean = { true }) =
            Use(part, candidates(scope, payer, what, zone, extra), count(scope, what), what !is CostObjects.Choose)
        return when (part) {
            CostPart.TapSelf -> of(CostObjects.Self, Zone.Battlefield) { state.obj(it)?.tapped == false }
            CostPart.UntapSelf -> of(CostObjects.Self, Zone.Battlefield) { untappable(scope, it) }
            is CostPart.TapObjects -> of(part.what, Zone.Battlefield) { !(state.obj(it)?.tapped ?: true) }
            is CostPart.UntapObjects -> of(part.what, Zone.Battlefield) { untappable(scope, it) }
            // znr sweep: not a permanent that can't be sacrificed, which the sacrifice would leave (CR 701.21a, 118.3)
            is CostPart.Sacrifice -> of(part.what, Zone.Battlefield, sacrificable(scope, payer))
            is CostPart.Discard -> of(part.what, Zone.Hand, discardable(scope, payer))
            is CostPart.Exile -> of(part.what, part.from)
            is CostPart.ReturnToHand -> of(part.what, Zone.Battlefield)
            is CostPart.PutOnBottomOfLibrary -> of(part.what, part.from)
            is CostPart.PutIntoGraveyard -> of(part.what, part.from)
            is CostPart.Reveal -> of(part.what, Zone.Hand)
            // aer fixes, CR 118.3: that many on each object they're removed from, or on them all together ("from among")
            is CostPart.RemoveCounters -> Use(part, counterSources(scope, payer, part),
                if (part.distributed) minOf(1, scope.value(part.amount)) else count(scope, part.from), part.from !is CostObjects.Choose)
            // khm fixes: counters on the source itself go wherever it is ("you may put a voyage counter on it" of a card in exile, CR 122.1), and can't
            // be put once it is gone (CR 400.7); aer fixes, cr 25: nor with nothing to put them on, or where they can't be put (CR 118.3, 614.17b)
            is CostPart.PutCounters -> Use(part, counterHolders(scope, payer, part), count(scope, part.on), part.on !is CostObjects.Choose)
            is CostPart.Action -> (part.action as? arcanum.api.KeywordAction.Blight)?.let { Use(part, Effects.blightable(scope, payer, scope.value(it.count)), 1, false) }
            else -> null
        }
    }

    /** Whether what [use] offers is enough to pay its part: as many as it takes, with what they must have together. */
    private fun suffices(scope: Scope, use: Use): Boolean {
        if (use.options.size < use.least) return false
        val part = use.part
        if (part is CostPart.RemoveCounters && part.distributed) return use.options.sumOf { countersOn(scope, it, part.kind) } >= scope.value(part.amount)
        return (arcanum.engine.casting.Costs.objectsOf(part) as? CostObjects.Choose)?.let { enough(scope, it, use.options) } ?: true
    }

    /** Whether an object that pays [first] can't pay [later] too: it is gone, or tapped (or untapped) already ([arcanum.engine.casting.Costs.usesOf]).
     * An object both name is the text's to follow ("exile it and put a time counter on it"). */
    private fun excludes(first: Use, later: Use): Boolean {
        val uses = arcanum.engine.casting.Costs.usesOf(first.part)
        return !(first.named && later.named) && uses != null && (first.moves || uses == arcanum.engine.casting.Costs.usesOf(later.part))
    }

    /** The order the parts are paid in, which is the payer's (CR 601.2h, 608.2g): mana first, as what moves away may tap for it, then what is
     * tapped or untapped, which may still move away; the others as written. A part that reads what an earlier one took stays after it. */
    private fun inOrder(parts: List<CostPart>): List<CostPart> {
        if (parts.size < 2) return parts
        val rank = parts.mapIndexed { i, part ->
            val first = when (part) {
                is CostPart.Mana, CostPart.ItsManaCost, is CostPart.ItsManaCostLess, is CostPart.ManaCostOf, is CostPart.Waterbend -> 0
                CostPart.TapSelf, CostPart.UntapSelf, is CostPart.TapObjects, is CostPart.UntapObjects, is CostPart.Reveal -> 1
                // what it takes is chosen without a look at the parts after it
                is CostPart.Action -> if (arcanum.engine.casting.Costs.asCostPart(part) != part) 3 else 2
                else -> 2
            }
            if (first < 2 && reads(part, parts.take(i))) 2 else first
        }
        return parts.indices.sortedBy { rank[it] }.map { parts[it] }
    }

    /** Whether [part] names what one of [before] takes ("sacrifice a creature and pay {X}, where X is that creature's power"). */
    private fun reads(part: CostPart, before: List<CostPart>): Boolean {
        val bound = before.flatMap { b ->
            when (b) {
                is CostPart.Sacrifice -> listOf(b.preBind, b.postBind)
                is CostPart.Discard -> listOf(b.preBind, b.postBind)
                is CostPart.Exile -> listOf(b.preBind, b.postBind)
                is CostPart.ReturnToHand -> listOf(b.preBind, b.postBind)
                is CostPart.PutOnBottomOfLibrary -> listOf(b.preBind, b.postBind)
                is CostPart.PutIntoGraveyard -> listOf(b.preBind, b.postBind)
                is CostPart.TapObjects -> listOf(b.bind)
                is CostPart.UntapObjects -> listOf(b.bind)
                is CostPart.Reveal -> listOf(b.bind)
                is CostPart.Choose -> listOf(b.bind)
                is CostPart.Action -> listOf(b.bind)
                else -> emptyList()
            }
        }.filterNotNull()
        if (bound.isEmpty()) return false
        val text = kotlinx.serialization.json.Json.encodeToString(CostPart.serializer(), part)
        return bound.any { "\"$it\"" in text }
    }

    /** [parts] as each choice between ways to pay makes them (CR 118.12, 701.61a); a keyword action as the cost it stands for. */
    private fun ways(parts: List<CostPart>): List<List<CostPart>> = parts.fold(listOf(emptyList<CostPart>())) { found, written ->
        val part = if (written is CostPart.Action) arcanum.engine.casting.Costs.asCostPart(written) else written
        if (part is CostPart.OneOf) found.flatMap { before -> part.options.flatMap { ways(it.parts) }.map { before + it } }
            // cr 33: the same choice many times over: which of them chose what makes no difference
            .let { all -> if (all.size <= MAX_TRIED) all else all.distinctBy { way -> way.groupingBy { it }.eachCount() } } else found.map { it + part }
    }

    /** Whether the object parts among [uses], in the order they are paid, can each have objects of their own. */
    private fun apart(scope: Scope, uses: List<Use>): Boolean {
        val open = open(uses)
        if (!open.all { suffices(scope, it) }) return false
        val moves = open.filter { it.moves }
        val groups = open.filter { !it.moves }.groupBy { arcanum.engine.casting.Costs.usesOf(it.part) }.filterKeys { it != null }.values.toMutableList()
        groups += moves
        // something else done to an object after one is moved away is done to another
        val firstMove = open.indexOfFirst { it.moves }
        if (firstMove >= 0) open.drop(firstMove).filter { !it.moves }.forEach { groups += moves + it }
        return groups.all { group -> group.size < 2 || arcanum.engine.casting.Costs.eachHasItsOwn(group.flatMap { u -> List(u.least) { u.options } }) && totalsApart(scope, group) }
    }

    // cr 68
    /** A part of a cost to be given objects: [need] in all, [worth] what each object that can pay it counts for (1 each where only their number matters). */
    private class Place(val need: Int, val worth: Map<ObjectId, Int>)

    /** Whether the parts of [group], which can't share an object, can all be paid when some need objects with a total ("collect evidence 3" for each of two
     * age counters): each with objects of its own that reach it (CR 118.3, 702.24a). A search stopped at [MAX_PLACED] says yes (deny only with proof). */
    private fun totalsApart(scope: Scope, group: List<Use>): Boolean {
        val e = scope.eval()
        val places = group.map { u ->
            val total = (arcanum.engine.casting.Costs.objectsOf(u.part) as? CostObjects.Choose)?.total
            if (total == null) Place(u.least, u.options.associateWith { 1 })
            else Place(scope.value(total.atLeast), u.options.associateWith { e.property(total.property, it).coerceAtLeast(0) })
        }.filter { it.need > 0 }
        if (places.size < 2 || group.none { (arcanum.engine.casting.Costs.objectsOf(it.part) as? CostObjects.Choose)?.total != null }) return true
        // the objects worth most first, each to the place that lacks most: what finds a way soonest
        val objects = places.flatMap { it.worth.keys }.distinct().sortedByDescending { id -> places.maxOf { it.worth[id] ?: 0 } }
        val left = places.map { p -> IntArray(objects.size + 1).also { sums -> for (i in objects.indices.reversed()) sums[i] = sums[i + 1] + (p.worth[objects[i]] ?: 0) } }
        val most = IntArray(objects.size + 1).also { sums -> for (i in objects.indices.reversed()) sums[i] = sums[i + 1] + places.maxOf { it.worth[objects[i]] ?: 0 } }
        val seen = mutableSetOf<Pair<Int, List<Int>>>()
        fun place(i: Int, lacks: List<Int>): Boolean {
            if (lacks.all { it <= 0 }) return true
            if (i == objects.size || lacks.sum() > most[i] || lacks.indices.any { lacks[it] > left[it][i] }) return false
            if (seen.size >= MAX_PLACED) return true
            if (!seen.add(i to lacks)) return false
            return lacks.indices.filter { lacks[it] > 0 && (places[it].worth[objects[i]] ?: 0) > 0 }.sortedByDescending { lacks[it] }.any { p ->
                place(i + 1, lacks.mapIndexed { j, n -> if (j == p) (n - places[p].worth.getValue(objects[i])).coerceAtLeast(0) else n })
            } || place(i + 1, lacks)
        }
        return place(0, places.map { it.need })
    }

    /** The parts of [uses] whose objects are chosen, without the objects the others name: "this creature and a creature" are two. */
    private fun open(uses: List<Use>): List<Use> = uses.mapIndexedNotNull { i, u ->
        if (u.named) null else u.without(uses.flatMapIndexed { j, n ->
            if (n.named && (if (j < i) excludes(n, u) else excludes(u, n) && !n.group)) n.options else emptyList()
        })
    }

    /** Whether [parts] can be paid together: each with objects of its own, and the mana without what the others need (CR 118.3). */
    private fun together(scope: Scope, payer: PlayerId, parts: List<CostPart>): Boolean {
        val order = inOrder(parts)
        return amountsSuffice(scope, payer, order) && apart(scope, order.mapNotNull { use(scope, payer, it) }) && order.withIndex().all { (i, part) ->
            !isMana(part) || manaWith(scope, payer, order.take(i) + order.drop(i + 1)) { manaPayable(scope, payer, part, it) } != null
        } && allMana(scope, payer, order)
    }

    // cr 53
    /** Whether [payer] has as much life, energy, cards to mill and counters to remove as all of [parts] take together (CR 118.3, 119.4). */
    private fun amountsSuffice(scope: Scope, payer: PlayerId, parts: List<CostPart>): Boolean {
        fun <P : CostPart> total(of: List<P>, amount: (P) -> arcanum.api.Value): Int = if (of.size < 2) 0 else of.sumOf { scope.value(amount(it)).coerceAtLeast(0) }
        val state = scope.act.state
        // (with mana to pay, what its mana abilities may gain counts too: asked with the mana, [manaWith])
        if (parts.none(::isMana) && total(parts.filterIsInstance<CostPart.PayLife>()) { it.amount }.let { it > 0 && state.player(payer).life < it }) return false
        if (total(parts.filterIsInstance<CostPart.PayEnergy>()) { it.amount } > state.player(payer).counters(CounterKind.Energy)) return false
        if (total(parts.filterIsInstance<CostPart.Mill>()) { it.count } > state.cardsIn(Zone.Library, payer).size) return false
        // The same counters pay only once: each object has enough for some of the parts alike, and gives to one of them once
        return parts.filterIsInstance<CostPart.RemoveCounters>().groupingBy { it }.eachCount().all { (part, times) ->
            val each = scope.value(part.amount)
            if (times < 2 || each <= 0) return@all true
            val use = use(scope, payer, part)!!
            if (part.distributed) use.options.sumOf { countersOn(scope, it, part.kind) } >= each * times
            else use.options.sumOf { minOf(times, countersOn(scope, it, part.kind) / each) } >= use.least * times
        }
    }

    /** Whether the mana of all of [parts] can be paid, not only that of each (CR 118.3). */
    private fun allMana(scope: Scope, payer: PlayerId, parts: List<CostPart>): Boolean {
        val (mana, rest) = parts.partition { it == CostPart.ItsManaCost || it is CostPart.Mana && it.timesChosenAs == null }
        if (mana.size < 2) return true
        val costs = mana.map { part -> (if (part is CostPart.Mana) manaCost(scope, part, unknownX(part.cost, part.x).associateWith { 0 }) else itsManaCost(scope)) ?: return false }
        val all = ManaCost(costs.flatMap { it.symbols })
        return manaWith(scope, payer, rest) { mayPay(scope, payer, all, xCost = mana.any { it is CostPart.Mana && hasX(it.cost) }, reserved = it) } != null
    }

    private fun isMana(part: CostPart): Boolean =
        part is CostPart.Mana || part == CostPart.ItsManaCost || part is CostPart.ItsManaCostLess || part is CostPart.ManaCostOf || part is CostPart.Waterbend

    /** What the parts of [rest] could take that leaves a payment [payable] finds (CR 601.2g before 601.2h: what moves away may tap for mana first, but not
     * be sacrificed for it; what is tapped can't; life is paid after a mana ability's damage); null when nothing they could take does. A search stopped at
     * [MAX_TRIED] reserves nothing (deny only with proof). */
    private fun manaWith(scope: Scope, payer: PlayerId, rest: List<CostPart>, payable: (Mana.Reserved) -> Boolean): Mana.Reserved? {
        if (!payable(Mana.Reserved.NONE)) return null
        if (rest.isEmpty()) return Mana.Reserved.NONE
        var tried = 0
        val snap = scope.act.recorder.snapshot()
        // objects that make no mana first: they are the likeliest to do
        val sources by lazy { Mana.sources(snap, payer).flatMap { it.leaves + it.id }.toSet() }
        ways(rest).forEach { way ->
            val order = inOrder(way)
            val uses = order.mapNotNull { use(scope, payer, it) }
            val life = order.mapNotNull { part -> (part as? CostPart.PayLife)?.let { lifeAmount(scope, payer, it) } }
            // ogw fixes: also what it only needs where it is, for its counters
            val named = uses.filter { it.named }.associateWith { it.options }
            val open = open(uses).map { u -> if (u.options.none { it in sources }) u else Use(u.part, u.options.sortedBy { it in sources }, u.least, false) }
            taken(scope, open).forEach { chosen ->
                if (tried++ >= MAX_TRIED) return Mana.Reserved.NONE
                val all = (named + chosen).entries
                val (taps, others) = all.partition { arcanum.engine.casting.Costs.usesOf(it.key.part) == arcanum.engine.casting.Costs.Uses.Taps }
                val reserved = Mana.Reserved(taps.flatMap { it.value }.toSet(), others.flatMap { it.value }.toSet(), life = life)
                if (payable(reserved)) return reserved
            }
        }
        return null
    }

    /** What the parts of [uses] could take, each the fewest it can: one object for a total that needs any number, or as many as it needs in the order given. */
    private fun taken(scope: Scope, uses: List<Use>): Sequence<Map<Use, List<ObjectId>>> = sequence {
        if (uses.isEmpty()) { yield(emptyMap()); return@sequence }
        val first = uses.first()
        val rest = uses.drop(1)
        val what = arcanum.engine.casting.Costs.objectsOf(first.part) as? CostObjects.Choose
        val together = what?.total != null || what?.shared != null || what?.distinct != null || (first.part as? CostPart.RemoveCounters)?.distributed == true
        // of those that must have something together, the first ones that do, from each place on
        val picks: Sequence<List<ObjectId>> = if (!together) subsets(first.options, first.least) else sequence {
            for (start in first.options.indices) {
                val options = first.options.drop(start)
                (1..options.size).firstOrNull { n -> suffices(scope, Use(first.part, options.take(n), first.least, false)) }?.let { yield(options.take(it)) }
            }
            if (suffices(scope, Use(first.part, emptyList(), first.least, false))) yield(emptyList())
        }
        picks.forEach { ids ->
            val left = rest.map { if (excludes(first, it)) it.without(ids) else it }
            if (left.all { suffices(scope, it) }) taken(scope, left).forEach { after -> yield(mapOf(first to ids) + after) }
        }
    }

    private fun subsets(options: List<ObjectId>, size: Int, from: Int = 0): Sequence<List<ObjectId>> = sequence {
        if (size <= 0) { yield(emptyList()); return@sequence }
        for (i in from..options.size - size) subsets(options, size - 1, i + 1).forEach { yield(listOf(options[i]) + it) }
    }

    /** How many ways the rest of a cost could be paid are tried for its mana. */
    private const val MAX_TRIED = 40

    /** How many steps of giving objects to the parts of a cost are tried ([totalsApart]). */
    private const val MAX_PLACED = 20_000

    // cr 47
    /** What [cost] reduced by [less] may be, the payer's choice: how its hybrid and Phyrexian symbols are paid is chosen before the reduction applies (CR 118.13b, 118.7a). */
    private fun less(cost: ManaCost, less: ManaCost): List<ManaCost> = arcanum.engine.casting.Costs.readings(cost, listOf(less to 0))

    /** Pays mana of [cost] with [later] still to pay: a payment that leaves too little for it is refused (CR 118.3, 601.2h), and none such is suggested.
     * [or]: what may be paid instead of it ([less]). */
    private fun payMana(scope: Scope, payer: PlayerId, cost: ManaCost, later: List<CostPart>, xCost: Boolean = false, or: List<ManaCost> = emptyList()) {
        val ways = listOf(cost) + or
        if (ways.any { Mana.needs(it).isEmpty() }) return
        val could = later.isNotEmpty() && (canPay(scope, payer, Cost(later)) || ways.any { canPay(scope, payer, Cost(listOf(CostPart.Mana(it)) + later)) })
        val reserved = if (could) manaWith(scope, payer, later) { ways.any { way -> mayPay(scope, payer, way, xCost, it) } } else null
        scope.act.payMana(payer, scope.self, cost, xCost, reserved ?: Mana.Reserved.NONE, or)
        if (could) require(canPay(scope, payer, Cost(later))) { NOTHING_LEFT }
    }

    private const val NOTHING_LEFT = "That leaves too little to pay the rest of the cost with (CR 118.3)"

    /** mh3 fixes: [cost] contains {X}, so mana spent "only on costs that contain {X}" may pay it (CR 106.6, 107.3). */
    private fun hasX(cost: ManaCost): Boolean = cost.symbols.any { it is ManaSymbol.Variable && it.name == 'X' }

    /** The letters of [cost]'s variables ({X}, {Y}) nothing defines: [x] defines X when the text does ("where X is …"). */
    private fun unknownX(cost: ManaCost, x: arcanum.api.Value?): List<Char> =
        cost.symbols.filterIsInstance<ManaSymbol.Variable>().map { it.name }.distinct().filter { x == null || it != 'X' }

    /** [cost] with its X: [x] when the text defines it, the others from [chosen]; null when a variable is left unknown. */
    private fun withX(scope: Scope, cost: ManaCost, x: arcanum.api.Value?, chosen: Map<Char, Int> = emptyMap()): ManaCost? {
        val values = chosen + (x?.let { mapOf('X' to scope.value(it)) } ?: emptyMap())
        if (cost.symbols.any { it is ManaSymbol.Variable && it.name !in values }) return null
        return Mana.withX(cost, values)
    }

    /**
     * CR 107.3f: [payer] chooses each of [letters] as they pay, from 0 to the most they may pay with the ones chosen before (at most
     * [X_BOUND]; [payable] says whether a cost may be paid); each is bound by its letter, so the rest of the resolution reads it ("you
     * gain X life").
     */
    private fun chooseX(
        scope: Scope, payer: PlayerId, letters: List<Char>, cost: (Map<Char, Int>) -> ManaCost,
        payable: (ManaCost) -> Boolean,
    ): Map<Char, Int> {
        var chosen = letters.associateWith { 0 }
        letters.forEach { letter ->
            var most = 0
            while (most < X_BOUND && payable(cost(chosen + (letter to most + 1)))) most++
            val value = scope.act.chooseNumber(payer, scope.self, 0, most)
            chosen = chosen + (letter to value)
            scope.bind(letter.toString(), NamedValue.Number(value))
        }
        return chosen
    }

    /** rix sweep, CR 107.3f: an X nothing defines that says how much or how many a part other than mana takes ("pay X life", "sacrifice X lands", "discard
     * X cards"): [payer] chooses it as they pay, from 0 to the most they can pay (CR 118.3), and the rest of the resolution reads it. Gives [cost], an
     * {X} in it meaning that X too (CR 107.3i). */
    private fun chooseAmountX(scope: Scope, payer: PlayerId, cost: Cost, later: List<CostPart>): Cost {
        if (scope.names["X"] != null || scope.cause.item?.announced?.get("X") != null) return cost
        if (cost.parts.none { it !is CostPart.Mana && arcanum.engine.casting.Costs.growsWithAnnounced(it) && ANNOUNCED_X in it.toString() }) return cost
        val same = cost.copy(parts = cost.parts.map { if (it is CostPart.Mana && it.x == null && hasX(it.cost)) it.copy(x = arcanum.api.Value.Announced("X")) else it })
        fun payable(x: Int): Boolean {
            val tried = Scope(scope.act, scope.cause, scope.names.with("X", NamedValue.Number(x)), scope.event, scope.actor, scope.batch, scope.entering, scope.seen)
            return canPay(tried, payer, Cost(same.parts + later))
        }
        var most = 0
        while (most < X_BOUND && payable(most + 1)) most++
        scope.bind("X", NamedValue.Number(scope.act.chooseNumber(payer, scope.self, 0, most)))
        return same
    }

    private val ANNOUNCED_X = arcanum.api.Value.Announced("X").toString()

    /** mid chunk 10: "pay [cost] any number of times" (CR 603.12a): the payer chooses how many times, at most as many as they can pay (CR
     * 118.3), bound to [name], then pays them all as one payment. */
    private fun payAnyNumberOfTimes(scope: Scope, payer: PlayerId, part: CostPart.Mana, name: String, later: List<CostPart>) {
        val once = withX(scope, part.cost, part.x) ?: return
        fun repeated(n: Int) = ManaCost(List(n) { once.symbols }.flatten())
        var most = 0
        while (most < X_BOUND && manaWith(scope, payer, later) { mayPay(scope, payer, repeated(most + 1), reserved = it) } != null) most++
        val times = scope.act.chooseNumber(payer, scope.self, 0, most)
        scope.bind(name, NamedValue.Number(times))
        if (times > 0) payMana(scope, payer, repeated(times), later)
    }

    /** The largest X offered for a cost paid on resolution. */
    private const val X_BOUND = 99

    /** "Its mana cost" (the resolving ability's source's, CR 107.3h: X is 0 unless it is a spell on the Stack); null when it has none,
     * an unpayable cost (CR 118.6). */
    private fun itsManaCost(scope: Scope): ManaCost? {
        val self = scope.self ?: return null
        val cost = scope.eval().characteristics(self)?.manaCost ?: return null
        val spell = scope.act.state.stackItems[self]?.takeIf { it.kind == arcanum.engine.state.StackItemKind.Spell }
        return Mana.withX(cost, spell?.announced.orEmpty().mapNotNull { (k, v) -> k.singleOrNull()?.let { it to v } }.toMap())
    }

    /** vcube chunk 03: the mana costs of what [part] names, as they are now or last were (CR 608.2h), an {X} in them 0 (CR 107.3h), its reduction
     * taken off (CR 118.7), each way that may be paid ([less]); null (it can't be paid) when one has no mana cost (CR 118.6) or there is nothing named. */
    private fun manaCostOf(scope: Scope, part: CostPart.ManaCostOf): List<ManaCost>? {
        val e = scope.eval()
        val costs = scope.objects(part.objects).ifEmpty { return null }.map { e.characteristics(it)?.manaCost ?: return null }
        val cost = Mana.withX(ManaCost(costs.flatMap { it.symbols }), emptyMap())
        return part.less?.let { less(cost, it) } ?: listOf(cost)
    }

    /** tla: untapped artifacts and creatures [payer] could tap for a waterbend cost (CR 701.67a). */
    private fun waterbendTappers(scope: Scope, payer: PlayerId): List<ObjectId> {
        val e = scope.eval()
        val state = scope.act.state
        return state.battlefield.filter { id ->
            val o = state.obj(id)!!
            !o.tapped && !o.phasedOut && e.controllerOf(id) == payer &&
                e.characteristics(id)?.let { it.isType(arcanum.api.CardType.Artifact) || it.isType(arcanum.api.CardType.Creature) } == true
        }
    }

    /** tla: the fewest objects [payer] must tap so that the rest of [cost] can be paid with mana; null when even tapping all can't. */
    private fun leastTaps(scope: Scope, payer: PlayerId, cost: ManaCost, reserved: Mana.Reserved = Mana.Reserved.NONE): Int? {
        val generic = cost.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 }
        val most = minOf(generic, waterbendTappers(scope, payer).count { it !in reserved.tapped })
        return (0..most).firstOrNull { t ->
            val rest = arcanum.engine.casting.Costs.reduce(cost, ManaCost(listOf(ManaSymbol.Generic(t))))
            mayPay(scope, payer, rest, reserved = reserved)
        }
    }

    /** [payer] pays [cost], which they can ([canPay]); [later]: the parts of a cost it is a way to pay a part of, paid after it. */
    fun pay(scope: Scope, payer: PlayerId, cost: Cost, later: List<CostPart> = emptyList()) {
        // cr 53, CR 702.24a: with several choices between ways to pay, each is made first, then all of it is paid
        if (cost.parts.count { it is CostPart.OneOf } > 1) return pay(scope, payer, chosenWays(scope, payer, cost, later), later)
        val events = arcanum.engine.casting.Costs.events(inOrder(chooseAmountX(scope, payer, cost, later).parts)) { it }
        events.forEachIndexed { i, parts ->
            val rest = events.drop(i + 1).flatten() + later
            if (parts.size == 1) pay(scope, payer, parts.single(), rest) else payTogether(scope, payer, parts, rest)
        }
    }

    /** [cost] with the way [payer] chooses for each [CostPart.OneOf] in it, alike ones added up ([copies]). */
    private fun chosenWays(scope: Scope, payer: PlayerId, cost: Cost, later: List<CostPart>): Cost {
        var parts = cost.parts
        while (true) {
            val i = parts.indexOfFirst { it is CostPart.OneOf }
            if (i < 0) break
            parts = parts.take(i) + chooseWay(scope, payer, parts[i] as CostPart.OneOf, parts.take(i) + parts.drop(i + 1) + later).parts + parts.drop(i + 1)
        }
        return Cost(parts.groupingBy { it }.eachCount().flatMap { (part, times) -> copies(scope, part, times) })
    }

    /** The way [payer] chooses to pay [part], among those that leave [others], the rest of the cost, payable (aer sweep, CR 118.3). */
    private fun chooseWay(scope: Scope, payer: PlayerId, part: CostPart.OneOf, others: List<CostPart>): Cost {
        val payable = part.options.filter { canPay(scope, payer, Cost(it.parts + others)) }.ifEmpty { part.options.filter { canPay(scope, payer, it) } }
        // blb: the question says what foraging is (CR 701.61a), so its two ways read as a choice of how to forage
        val forage = part == arcanum.engine.casting.Costs.forage
        // CR 118.12: each way says what it takes ("sacrifice a creature", "pay 5 life"), and ways that read alike are told apart, so the
        // one chosen is the one paid
        val ways = arcanum.engine.decision.Texts.toldApart(payable.map { way ->
            val words = if (forage) null else arcanum.engine.decision.CostWords.of(way) { scope.value(it) }
            words?.replaceFirstChar { it.lowercase() } ?: describe(way)
        })
        val chosen = scope.act.chooseOption(payer, scope.self, ways, text = if (forage) FORAGE_TEXT else null)
        return payable[ways.indexOf(chosen).also { require(it >= 0) { "Not one of the ways to pay" } }]
    }

    /** emn, CR 118.1, 608.2f: sacrifices or exiles one instruction names together ("exile this spell and four cards named … from your graveyard"): the
     * objects of each are chosen, none for two of them, then all are moved in one event. */
    private fun payTogether(scope: Scope, payer: PlayerId, parts: List<CostPart>, later: List<CostPart>) {
        val chosen = mutableListOf<List<ObjectId>>()
        parts.forEachIndexed { i, part ->
            val used = chosen.flatten().toSet()
            val rest = parts.drop(i + 1) + later
            chosen.add(when (part) {
                is CostPart.Sacrifice -> sacrificable(scope, payer).let { can -> choose(scope, payer, part, part.what, Zone.Battlefield, "sacrifice", rest, used) { it !in used && can(it) } }
                is CostPart.Exile -> choose(scope, payer, part, part.what, part.from, "exile", rest, used) { it !in used }
                else -> emptyList()
            })
        }
        parts.forEachIndexed { i, part ->
            scope.bind((part as? CostPart.Sacrifice)?.preBind ?: (part as? CostPart.Exile)?.preBind, NamedValue.Objects(chosen[i]))
        }
        fun named(moved: arcanum.engine.action.Moved) = parts.forEachIndexed { i, part ->
            // cr 45, CR 713.8c, 731.3c: a merged or melded permanent became all of its cards
            val after = moved.named(chosen[i])
            scope.bind((part as? CostPart.Sacrifice)?.postBind ?: (part as? CostPart.Exile)?.postBind, after)
            (part as? CostPart.Exile)?.remember?.let { keep(scope, it, after.ids) }
        }
        if (parts.first() is CostPart.Sacrifice) sacrifice(scope, chosen.flatten(), ::named) else move(scope, chosen.flatten(), Zone.Exile, listOf(Meaning.Paid), then = ::named)
    }

    private fun pay(scope: Scope, payer: PlayerId, part: CostPart, later: List<CostPart>) {
        val act = scope.act
        val cause = scope.cause
        when (part) {
            is CostPart.Mana -> part.timesChosenAs?.let { payAnyNumberOfTimes(scope, payer, part, it, later) } ?: run {
                val chosen = chooseX(scope, payer, unknownX(part.cost, part.x), cost = { manaCost(scope, part, it)!! }) { cost ->
                    manaWith(scope, payer, later) { mayPay(scope, payer, cost, reserved = it) } != null
                }
                payMana(scope, payer, manaCost(scope, part, chosen)!!, later, xCost = hasX(part.cost))
            }
            CostPart.ItsManaCost -> itsManaCost(scope)?.let { payMana(scope, payer, it, later) }
            is CostPart.ItsManaCostLess -> itsManaCost(scope)?.let { less(it, part.less) }?.let { payMana(scope, payer, it.first(), later, or = it.drop(1)) }
            is CostPart.ManaCostOf -> manaCostOf(scope, part)?.let { payMana(scope, payer, it.first(), later, or = it.drop(1)) }
            // Can't be paid (canPay), so never chosen
            is CostPart.Manual, is CostPart.Repeated -> Unit
            CostPart.TapSelf -> scope.self?.let { Actions.tap(act, listOf(it), true, listOf(Meaning.Paid), cause) }
            CostPart.UntapSelf -> scope.self?.let { Actions.tap(act, listOf(it), false, listOf(Meaning.Paid)) }
            is CostPart.TapObjects -> {
                val chosen = choose(scope, payer, part, part.what, Zone.Battlefield, "tap", later) { !(act.state.obj(it)?.tapped ?: true) }
                Actions.tap(act, chosen, true, listOf(Meaning.Paid), cause)
                scope.bind(part.bind, NamedValue.Objects(chosen))
            }
            is CostPart.UntapObjects -> {
                val chosen = choose(scope, payer, part, part.what, Zone.Battlefield, "untap", later) { untappable(scope, it) }
                val untapped = Actions.tap(act, chosen, false, listOf(Meaning.Paid))
                scope.bind(part.bind, NamedValue.Objects(untapped))
            }
            is CostPart.Sacrifice -> {
                val chosen = choose(scope, payer, part, part.what, Zone.Battlefield, "sacrifice", later, extra = sacrificable(scope, payer))
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                // cr 45, CR 713.8c, 731.3c: a merged or melded permanent became all of its cards, here and for the costs below
                sacrifice(scope, chosen) { scope.bind(part.postBind, it.named(chosen)) }
            }
            is CostPart.Discard -> {
                val chosen = if (part.random) randomFromHand(scope, payer, count(scope, part.what))
                    else choose(scope, payer, part, part.what, Zone.Hand, "discard", later)
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                // CR 404.3: with others to choose before the cards move, those chosen are arranged with the choice
                if (scope.batch != null && !part.random) act.arrangeAhead(payer, scope.self, chosen)
                move(scope, chosen.filter { act.obj(it)?.zone == Zone.Hand }, Zone.Graveyard, listOf(Meaning.Discarded)) { scope.bind(part.postBind, it.named(chosen)) }
            }
            is CostPart.Exile -> {
                val chosen = choose(scope, payer, part, part.what, part.from, "exile", later)
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                move(scope, chosen, Zone.Exile, listOf(Meaning.Paid)) { moved ->
                    val after = moved.named(chosen)
                    scope.bind(part.postBind, after)
                    // mh2: "as this enters, exile a card": kept as the permanent's memory (CR 607.2a), as a remembered choice is
                    part.remember?.let { key -> keep(scope, key, after.ids) }
                }
            }
            is CostPart.PutOnBottomOfLibrary -> {
                val chosen = choose(scope, payer, part, part.what, part.from, "put on the bottom of your library", later)
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                // CR 401.4: cards put on the bottom at once are arranged by their owner (first: topmost of them)
                val ordered = if (chosen.size > 1) act.order(payer, scope.self, chosen, "Order on the bottom, first on top") else chosen
                move(scope, ordered, Zone.Library, emptyList(), Changes.Position.Bottom) { scope.bind(part.postBind, it.named(ordered)) }
            }
            is CostPart.PutIntoGraveyard -> {
                val several = (part.what as? CostObjects.Choose)?.let { count(scope, it) != 1 } == true
                val chosen = choose(scope, payer, part, part.what, part.from, if (several) "put into their owners' graveyards" else "put into its owner's graveyard", later)
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                move(scope, chosen, Zone.Graveyard, listOf(Meaning.Paid)) { scope.bind(part.postBind, it.named(chosen)) }
            }
            is CostPart.ReturnToHand -> {
                val chosen = choose(scope, payer, part, part.what, Zone.Battlefield, "return", later)
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                move(scope, chosen, Zone.Hand, listOf(Meaning.ReturnedToHand)) { scope.bind(part.postBind, it.named(chosen)) }
            }
            is CostPart.Reveal -> {
                val chosen = choose(scope, payer, part, part.what, Zone.Hand, "reveal", later)
                act.show(payer, chosen, public = true)
                act.record(Change.Happened(GameEvent.Revealed(payer, chosen)))
                scope.bind(part.bind, NamedValue.Objects(chosen))
            }
            is CostPart.PayLife -> {
                val amount = scope.value(part.amount)
                if (amount > 0) Actions.payLife(act, cause, payer, amount)
            }
            is CostPart.PayEnergy -> Actions.removeCounters(act, TargetRef.Player(payer), CounterKind.Energy, scope.value(part.amount))
            is CostPart.RemoveCounters -> {
                val n = scope.value(part.amount)
                // aer fixes, CR 118.3, 601.2h: the payer chooses among the objects with enough; "from among" them, ones with enough together
                val ids = if (part.from !is CostObjects.Choose || !part.distributed)
                        choose(scope, payer, part, part.from, Zone.Battlefield, "remove counters from", later) { countersOn(scope, it, part.kind) >= n }
                    else if (n <= 0) emptyList()
                    else choose(scope, payer, part, (part.from as CostObjects.Choose).copy(total = arcanum.api.Total(arcanum.api.NumericProperty.Counters(part.kind), arcanum.api.Value.Fixed(n))),
                        Zone.Battlefield, "remove counters from", later) { countersOn(scope, it, part.kind) >= 1 }
                // of no named kind, or from several of them, the payer picks each counter where there is a choice (CR 118.3, 601.2h, 608.2d)
                Actions.removeChosenCountersAmong(act, payer, scope.self, ids, n, part.distributed, kind = part.kind,
                    counted = arcanum.engine.casting.CounterCosts.counted(part.amount) && (part.kind == null || ids.size > 1))
            }
            // msh: "Get five poison counters" (ward, CR 122.1)
            is CostPart.GetCounters -> Actions.putCounters(act, cause, TargetRef.Player(payer), part.kind, scope.value(part.amount), listOf(Meaning.Paid))
            is CostPart.PutCounters -> (if (part.on is CostObjects.Choose) choose(scope, payer, part, part.on, Zone.Battlefield, "put counters on", later) { canHold(scope, payer, part, it) }
                else counterHolders(scope, payer, part)).forEach { id ->
                // the payer puts them ("if you would put", CR 118.3, 614.1a), as [canHold] judges
                Actions.putCounters(act, cause.copy(controller = payer), TargetRef.Object(id), part.kind, scope.value(part.amount), listOf(Meaning.Paid))
            }
            is CostPart.Loyalty -> scope.self?.let { id ->
                val n = scope.value(part.amount)
                if (n > 0) Actions.putCounters(act, cause, TargetRef.Object(id), CounterKind.Loyalty, n, listOf(Meaning.Paid))
                else Actions.removeCounters(act, TargetRef.Object(id), CounterKind.Loyalty, -n)
            }
            is CostPart.Mill -> Actions.milling(act, cause, payer, scope.value(part.count), taken = scope.leaving).let { moves ->
                scope.batch?.add(Batched(scope, moves, null)) ?: Actions.move(act, cause, moves)
            }
            // mkm fix: the secret choice is revealed: no longer marked secret
            is CostPart.RevealChoice -> scope.self?.let { act.state.obj(it) }?.let { o ->
                val key = arcanum.engine.state.Secrets.markerKey(arcanum.engine.query.GrantedMemory.ownKey(scope.names, part.key))
                o.linked[key]?.let { act.record(Change.Memory(o.id, key, it, null)) }
            }
            is CostPart.OneOf -> pay(scope, payer, chooseWay(scope, payer, part, later), later)
            is CostPart.Action -> {
                // mkm sweep: what a keyword action as a cost exiles is kept as this object's memory too, as the casting path keeps it
                // (CR 607.2a: "you may collect evidence 1" in a triggered ability, then "each card exiled with it")
                val bind = part.bind ?: part.remember?.let { "remembered:$it" }
                // cr 68: cards that leave enough for the rest of the cost (CR 118.3, 702.24a)
                val action = part.action
                if (action is arcanum.api.KeywordAction.CollectEvidence) {
                    val exile = arcanum.engine.casting.Costs.asCostPart(part) as CostPart.Exile
                    val chosen = choose(scope, payer, exile, exile.what, exile.from, "exile", later, text = Effects.evidenceText(scope.value(action.amount)))
                    Effects.collected(scope, chosen, bind)
                } else Effects.perform(scope, arcanum.api.Effect.Action(action, bind))
                part.remember?.let { key -> keep(scope, key, (bind?.let { scope.names[it] } as? NamedValue.Objects)?.ids.orEmpty()) }
            }
            // Only a casting cost (gift, CR 702.174a)
            is CostPart.ChoosePlayer -> Unit
            // ecl: a choice made while paying (as a step of the same name)
            is CostPart.Choose -> Steps.run(scope, listOf(arcanum.api.Step.Choose(part.choice, part.bind, chooser = arcanum.api.Players.You)))
            // tla: CR 701.67a: tap some artifacts and creatures for its generic mana, pay the rest; that is waterbending (701.67c)
            is CostPart.Waterbend -> {
                // An X nothing defines: chosen up to what tapping and mana may pay together (CR 107.3f)
                val chosen = chooseX(scope, payer, unknownX(part.cost, part.x), { withX(scope, part.cost, part.x, it)!! }) { cost -> manaWith(scope, payer, later) { leastTaps(scope, payer, cost, it) != null } != null }
                val cost = withX(scope, part.cost, part.x, chosen)!!
                val generic = cost.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 }
                val tappers = waterbendTappers(scope, payer)
                val least = (manaWith(scope, payer, later) { leastTaps(scope, payer, cost, it) != null } ?: Mana.Reserved.NONE).let { leastTaps(scope, payer, cost, it) } ?: 0
                val could = later.isNotEmpty() && canPay(scope, payer, Cost(later))
                val tapped = act.chooseObjects(payer, scope.self, tappers, least, minOf(generic, tappers.size), "Tap artifacts and creatures to pay the waterbend cost")
                if (tapped.isNotEmpty()) Actions.tap(act, tapped, true, listOf(Meaning.Paid))
                if (could) require(canPay(scope, payer, Cost(later))) { NOTHING_LEFT }
                payMana(scope, payer, arcanum.engine.casting.Costs.reduce(cost, ManaCost(listOf(ManaSymbol.Generic(tapped.size)))), later, xCost = hasX(part.cost))
                act.record(Change.Happened(GameEvent.KeywordActionDone(arcanum.api.KeywordActionKind.Waterbend, payer)))
            }
        }
    }

    /** The mana [part] costs here: [CostPart.Mana.times] repeats it, [CostPart.Mana.x] is its X (CR 107.3), the other variables
     * [chosen]; null when one is left unknown. */
    private fun manaCost(scope: Scope, part: CostPart.Mana, chosen: Map<Char, Int> = emptyMap()): ManaCost? {
        val withX = withX(scope, part.cost, part.x, chosen) ?: return null
        val times = part.times?.let { scope.value(it).coerceAtLeast(0) } ?: 1
        return ManaCost(List(times) { withX.symbols }.flatten())
    }


    /** How many objects paying with [what] takes. aer fixes, CR 118.3: an object it names that isn't there ("exile this card from your graveyard" of a
     * token, or of a card that has left it, CR 111.7, 400.7) is one it lacks, while a group it names may be empty ("discard your hand"). */
    private fun count(scope: Scope, what: CostObjects): Int = when (what) {
        CostObjects.Self -> 1
        is CostObjects.These -> scope.objects(what.objects).size.let { n -> if (n == 0 && !arcanum.engine.casting.Costs.mayBeNone(what.objects)) 1 else n }
        // aer sweep: none is enough of "up to N", at least one of "one or more"
        is CostObjects.Choose -> if (what.upTo) 0 else what.count?.let { scope.value(it) } ?: what.atLeast ?: 0
    }

    /** aer sweep, CR 118.3: whether [options] are enough to pay with [what]: as many as it takes, with what they must have together. */
    private fun enough(scope: Scope, what: CostObjects, options: List<ObjectId>): Boolean {
        val n = count(scope, what)
        if (options.size < n) return false
        if (what !is CostObjects.Choose) return true
        val e = scope.eval()
        what.shared?.let { q -> if (n >= 2 && options.none { a -> options.count { b -> b != a && e.shares(q, a, b) } >= n - 1 }) return false }
        what.total?.let { t ->
            val least = scope.value(t.atLeast)
            if (options.sumOf { e.property(t.property, it).coerceAtLeast(0) } < least) return false
            if (t.exactly && arcanum.engine.casting.Costs.exactSubset(options, minOf(1, least), least) { e.property(t.property, it) } == null) return false
        }
        return distinctEnough(scope, what, options)
    }

    /** aer sweep: whether [ids] have the different values of a quality [what] asks of the chosen ones (CR 118.3, 205.2a). */
    private fun distinctEnough(scope: Scope, what: CostObjects.Choose, ids: List<ObjectId>): Boolean =
        what.distinct?.let { d -> scope.eval().distinct(d.quality, ids) >= d.atLeast } != false

    /** aer fixes: how many counters of [kind] (of every kind when null) are on [id] (CR 122.1). */
    private fun countersOn(scope: Scope, id: ObjectId, kind: CounterKind?): Int =
        scope.eval().property(arcanum.api.NumericProperty.Counters(kind), id)

    /** aer fixes: the objects [part]'s counters can come from (CR 118.3): each with them all, or, taken from among them, with any. */
    private fun counterSources(scope: Scope, payer: PlayerId, part: CostPart.RemoveCounters): List<ObjectId> {
        val least = if (part.distributed) 1 else scope.value(part.amount)
        return candidates(scope, payer, part.from, Zone.Battlefield) { countersOn(scope, it, part.kind) >= least }
    }

    /** aer fixes: the objects [part]'s counters can go on: the objects it names wherever they are ("you may put a voyage counter on it" of a card in
     * exile, CR 122.1) while they are there (CR 400.7, 702.26b), else [payer]'s permanents. */
    private fun counterHolders(scope: Scope, payer: PlayerId, part: CostPart.PutCounters): List<ObjectId> = when (val on = part.on) {
        CostObjects.Self -> listOfNotNull(scope.self)
        is CostObjects.These -> scope.objects(on.objects)
        is CostObjects.Choose -> candidates(scope, payer, on, Zone.Battlefield)
    }.filter { id -> scope.act.state.obj(id)?.phasedOut == false && canHold(scope, payer, part, id) }

    /** aer fixes: whether nothing stops [payer] from putting [part]'s counters on [id] ("Counters can't be put on artifacts, creatures, …", CR 614.17b). */
    private fun canHold(scope: Scope, payer: PlayerId, part: CostPart.PutCounters, id: ObjectId): Boolean = scope.value(part.amount) <= 0 ||
        Actions.canPutCounters(scope.act, scope.cause.copy(controller = payer), TargetRef.Object(id), part.kind)

    /** The objects [payer] could use for [what] in [zone]: their own permanents, or cards they own there. */
    /** znr sweep: whether a permanent can be sacrificed by this cost: not one that can't be ([Actions.cantBeSacrificed], CR 701.21a), so an
     * "unless you sacrifice" or "you may sacrifice … If you do" can't be paid with it (CR 118.3), nor one the spell or ability containing the cost can't
     * cause its payer to sacrifice ([Scope.causedBy], CR 614.17b), nor one [payer] doesn't control ("sacrifice it. If you do, …" of a permanent another
     * player has gained control of). */
    private fun sacrificable(scope: Scope, payer: PlayerId): (ObjectId) -> Boolean =
        { id -> scope.act.controllerOf(id) == payer && !Actions.cantBeSacrificed(scope.act, id, scope.causedBy) }

    /** emn fixes: whether [payer] can discard a card for this cost: not one the spell or ability containing it can't cause them to discard (CR 614.17b). */
    private fun discardable(scope: Scope, payer: PlayerId): (ObjectId) -> Boolean =
        Actions.cantBeMadeToDiscard(scope.act, payer, scope.causedBy).let { shielded -> { !shielded } }

    /** cr 08: whether [id] can be untapped by this cost: a tapped permanent that can become untapped (CR 118.3). */
    private fun untappable(scope: Scope, id: ObjectId): Boolean = scope.act.state.obj(id)?.tapped == true &&
        !arcanum.engine.casting.Costs.cantUntap(scope.act.recorder.snapshot(), id)

    private fun candidates(scope: Scope, payer: PlayerId, what: CostObjects, zone: Zone, extra: (ObjectId) -> Boolean = { true }): List<ObjectId> {
        val state = scope.act.state
        val leaving = scope.leaving // cr 59: paying another cost of the same event already (CR 118.3)
        return when (what) {
            CostObjects.Self -> listOfNotNull(scope.self?.takeIf { state.obj(it)?.let { o -> o.zone == zone && !o.phasedOut } == true }) // reaudit cr 17: CR 702.26b
            is CostObjects.These -> scope.affected(what.objects).filter { state.obj(it)?.zone == zone }
            is CostObjects.Choose -> {
                val e = scope.eval()
                // reaudit cr 07, CR 614.13a: not the object becoming the entering permanent, nor another entering or leaving a zone with it
                pool(scope, payer, zone, what.filter).filter { e.matches(what.filter, it) && it !in scope.act.changingZones }
            }
        }.filter { it !in leaving && extra(it) }
    }

    // cr 59
    /**
     * Moves [ids], what a cost takes, as one event; [then] names what they became. Where several players pay at the same time ("each opponent may sacrifice a
     * creature") each decides and chooses in turn order, then all of it moves in one event with the others' (CR 101.4, 608.2e): it waits in [Scope.batch].
     */
    private fun move(scope: Scope, ids: List<ObjectId>, to: Zone, meanings: List<Meaning>, position: Changes.Position? = null, then: (arcanum.engine.action.Moved) -> Unit) {
        val moves = ids.map { PlannedMove(it, to, position, meanings = meanings) }
        val batch = scope.batch
        if (batch != null) batch += Batched(scope, moves, null, then = then) else then(Actions.move(scope.act, scope.cause, moves))
    }

    /** Sacrifices [ids] for a cost (CR 701.21a), as [move]. */
    private fun sacrifice(scope: Scope, ids: List<ObjectId>, then: (arcanum.engine.action.Moved) -> Unit) = move(scope,
        ids.distinct().filter { scope.act.obj(it)?.zone == Zone.Battlefield && !Actions.cantBeSacrificed(scope.act, it, scope.causedBy) }, Zone.Graveyard, listOf(Meaning.Sacrificed), then = then)

    /** What [payer] may choose from for a cost in [zone]: their own permanents, or cards they own there; mh2: cards of any player there
     * when the filter names their owner ("exile a creature card from a graveyard"). */
    private fun pool(scope: Scope, payer: PlayerId, zone: Zone, filter: arcanum.api.ObjectFilter? = null): List<ObjectId> {
        val state = scope.act.state
        if (zone != Zone.Battlefield && filter != null && namesOwner(filter))
            return if (zone == Zone.Exile || zone == Zone.Stack || zone == Zone.Command) state.cardsIn(zone, null) else state.players.flatMap { state.cardsIn(zone, it.id) }
        return when (zone) {
            Zone.Battlefield -> state.phasedIn.filter { scope.eval().controllerOf(it) == payer } // cr 11: CR 702.26b
            // emn sweep: the spells the payer controls, copies of spells among them (CR 109.1, 112.2, 707.10), not those they own
            Zone.Stack -> state.stack.filter { id -> state.stackItems[id]?.let { scope.eval().controllerOf(id) == payer &&
                (it.kind == arcanum.engine.state.StackItemKind.Spell || it.kind is arcanum.engine.state.StackItemKind.SpellCopy) } == true }
            Zone.Exile, Zone.Command -> state.cardsIn(zone, null).filter { state.obj(it)?.owner == payer }
            else -> state.cardsIn(zone, payer)
        }
    }

    /** The objects [payer] pays [part] with: those it names ([what]), or their choice among those that leave [later], the parts paid after it,
     * payable (aer sweep, CR 118.3); [used]: chosen already for parts of the same event. */
    private fun choose(scope: Scope, payer: PlayerId, part: CostPart, what: CostObjects, zone: Zone, verb: String, later: List<CostPart>,
                       used: Set<ObjectId> = emptySet(), text: String = "Choose to $verb", extra: (ObjectId) -> Boolean = { true }): List<ObjectId> {
        val options = candidates(scope, payer, what, zone, extra)
        if (what !is CostObjects.Choose) return options
        // I-D18: a forced choice of cards only the payer sees ("discard a land card" with one land card in hand)
        val hidden = zone != Zone.Battlefield && poolDecides(scope, payer, what, zone)
        val n = what.count?.let { scope.value(it) }
        val total = what.total
        val e = scope.eval()
        val rest = if (later.isEmpty() || options.isEmpty()) emptyList() else ways(later).map { way -> inOrder(way).mapNotNull { use(scope, payer, it)?.without(used) } }
        fun leavesRest(ids: List<ObjectId>): Boolean = rest.any { uses ->
            val mine = Use(part, ids, ids.size, false)
            apart(scope, uses.map { if (excludes(mine, it)) it.without(ids) else it }) && uses.none { it.named && !it.group && excludes(mine, it) && it.options.any { o -> o in ids } }
        }
        val judged = rest.isNotEmpty() && leavesRest(emptyList())
        val leaving = if (judged) options.filter { leavesRest(listOf(it)) }.takeIf { it.size >= count(scope, what) } ?: options else options
        // aer sweep: only objects with enough others that share the quality; the chosen ones all share it (CR 118.3, 201.2)
        val sharing = what.shared?.let { q -> leaving.filter { a -> leaving.count { b -> b != a && e.shares(q, a, b) } >= (n ?: 1) - 1 } } ?: leaving
        // cr 24, CR 701.59a: any number of cards with a total of 0 or more can be none
        val chosen = if (total != null) scope.act.chooseReaching(payer, scope.self, sharing, if (!total.exactly && scope.value(total.atLeast) <= 0) 0 else 1, total.copy(atLeast = arcanum.api.Value.Fixed(scope.value(total.atLeast))), text)
            else scope.act.chooseObjects(payer, scope.self, sharing, count(scope, what), n, text, hidden)
        what.shared?.let { q -> require(chosen.all { a -> chosen.all { b -> a == b || e.shares(q, a, b) } }) { "The chosen objects must share $q" } }
        what.distinct?.let { d -> require(distinctEnough(scope, what, chosen)) { "They must have ${d.atLeast} or more different ${d.quality} among them" } }
        // cr 68: for a total, all of them may be more than it takes
        if (judged && chosen.size > 1 && (total != null || chosen.size < sharing.size)) require(leavesRest(chosen)) { NOTHING_LEFT }
        // cr 53: what this removes counters from leaves enough for the same again (CR 118.3)
        if (part is CostPart.RemoveCounters && !part.distributed && chosen.size < options.size) {
            val again = later.count { it == part }
            val each = scope.value(part.amount)
            if (again > 0 && each > 0) require(options.sumOf { id -> minOf(again, (countersOn(scope, id, part.kind) - (if (id in chosen) each else 0)) / each) } >= count(scope, what) * again) { NOTHING_LEFT }
        }
        return chosen
    }

    private fun randomFromHand(scope: Scope, payer: PlayerId, n: Int): List<ObjectId> {
        val hand = scope.act.state.cardsIn(Zone.Hand, payer).let { cards -> scope.leaving.let { gone -> cards.filter { it !in gone } } }
        if (hand.size <= n) return hand
        return (scope.act.random(payer, scope.self, RandomKind.Objects(hand, n)) as Answer.RandomObjects).chosen
    }
    /** Cards a cost exiled, kept as the memory [key] of the permanent entering or of this object (CR 607.2a): added to those an
     * earlier payment kept ("cards exiled with it" are every payment's, mkm sweep), as the casting path keeps them. */
    private fun keep(scope: Scope, key: String, ids: List<arcanum.engine.state.ObjectId>) {
        val act = scope.act
        val entering = scope.entering
        if (entering != null) {
            val before = (entering.memory[key] as? NamedValue.Objects)?.ids.orEmpty()
            scope.entering = entering.copy(memory = entering.memory.with(key, NamedValue.Objects((before + ids).distinct())))
            return
        }
        val id = scope.self ?: return
        val o = act.state.obj(id) ?: return
        val own = arcanum.engine.query.GrantedMemory.ownKey(scope.names, key)
        val before = o.linked[own]
        val kept = NamedValue.Objects(((before as? NamedValue.Objects)?.ids.orEmpty() + ids).distinct())
        if (kept != before) act.record(arcanum.engine.change.Change.Memory(id, own, before, kept))
    }
}
