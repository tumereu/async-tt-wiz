package arcanum.engine.resolution

import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.ManaCost
import arcanum.api.ManaSymbol
import arcanum.api.Zone
import arcanum.engine.action.Actions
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

    fun canPay(scope: Scope, payer: PlayerId, cost: Cost): Boolean = cost.parts.all { canPay(scope, payer, it) }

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
        is CostPart.Discard -> !part.random && poolDecides(scope, payer, part.what, Zone.Hand)
        is CostPart.Exile -> poolDecides(scope, payer, part.what, part.from)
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
            is CostPart.Mana -> part.timesChosenAs != null ||
                mayPay(scope, payer, manaCost(scope, part, unknownX(part.cost, part.x).associateWith { 0 })!!, hasX(part.cost))
            CostPart.ItsManaCost -> itsManaCost(scope)?.let { mayPay(scope, payer, it) } ?: false
            is CostPart.ItsManaCostLess -> itsManaCost(scope)?.let { mayPay(scope, payer, arcanum.engine.casting.Costs.reduce(it, part.less)) } ?: false
            is CostPart.Manual -> false
            // isd: only an activation or casting cost names it (Plan works it out from the cost's choices); not met in a resolving cost
            is CostPart.ManaCostOf -> false
            CostPart.TapSelf -> scope.self?.let { state.obj(it) }?.let { it.zone == Zone.Battlefield && !it.tapped } ?: false
            CostPart.UntapSelf -> scope.self?.let { state.obj(it) }?.let { it.zone == Zone.Battlefield && untappable(scope, it.id) } ?: false
            is CostPart.TapObjects -> enough(scope, part.what, candidates(scope, payer, part.what, Zone.Battlefield) { !(state.obj(it)?.tapped ?: true) })
            is CostPart.UntapObjects -> enough(scope, part.what, candidates(scope, payer, part.what, Zone.Battlefield) { untappable(scope, it) })
            // znr sweep: not a permanent that can't be sacrificed, which the sacrifice would leave (CR 701.21a, 118.3)
            is CostPart.Sacrifice -> enough(scope, part.what, candidates(scope, payer, part.what, Zone.Battlefield, sacrificable(scope)))
            is CostPart.Discard -> enough(scope, part.what, candidates(scope, payer, part.what, Zone.Hand))
            is CostPart.Exile -> enough(scope, part.what, candidates(scope, payer, part.what, part.from))
            is CostPart.ReturnToHand -> enough(scope, part.what, candidates(scope, payer, part.what, Zone.Battlefield))
            is CostPart.PutOnBottomOfLibrary -> enough(scope, part.what, candidates(scope, payer, part.what, part.from))
            is CostPart.Reveal -> enough(scope, part.what, candidates(scope, payer, part.what, Zone.Hand))
            // CR 119.4: a player can pay life only if their life total is at least that much
            // cr 05: 0 life can always be paid, at any life total (CR 118.3b, 119.4b)
            is CostPart.PayLife -> scope.value(part.amount).let { n -> n <= 0 || state.player(payer).life >= n && !Actions.cantLoseLife(scope.act, payer) } // mh3: CR 119.8
            is CostPart.PayEnergy -> state.player(payer).counters(CounterKind.Energy) >= scope.value(part.amount)
            // aer fixes, CR 118.3: that many on each object they're removed from, or on them all together ("from among")
            is CostPart.RemoveCounters -> counterSources(scope, payer, part).let { from ->
                if (part.distributed) from.sumOf { countersOn(scope, it, part.kind) } >= scope.value(part.amount) else from.size >= count(scope, part.from)
            }
            // khm fixes: counters on the source itself go wherever it is ("you may put a voyage counter on it" of a card in exile, CR 122.1), and can't
            // be put once it is gone (CR 400.7); aer fixes, cr 25: nor with nothing to put them on, or where they can't be put (CR 118.3, 614.17b)
            is CostPart.PutCounters -> counterHolders(scope, payer, part).size >= count(scope, part.on)
            is CostPart.GetCounters -> true
            is CostPart.Loyalty -> scope.value(part.amount) >= 0 ||
                (scope.self?.let { state.obj(it)?.counters(CounterKind.Loyalty) } ?: 0) >= -scope.value(part.amount)
            is CostPart.Mill -> state.cardsIn(Zone.Library, payer).size >= scope.value(part.count)
            // mkm fix: only a choice the source keeps can be revealed (CR 118.3)
            is CostPart.RevealChoice -> scope.self?.let { state.obj(it) }?.linked?.get(arcanum.engine.query.GrantedMemory.ownKey(scope.names, part.key)) != null
            is CostPart.OneOf -> part.options.any { canPay(scope, payer, it) }
            // blb: forage can be paid when one of its two ways can (CR 701.61a)
            is CostPart.Action -> when (val action = part.action) {
                arcanum.api.KeywordAction.Forage -> canPay(scope, payer, arcanum.engine.casting.Costs.forage)
                // fra: something to behold (CR 701.4a)
                is arcanum.api.KeywordAction.Behold -> Effects.beholdable(scope, payer, action.filter).size >= scope.value(action.count)
                // khm chunk 04: CR 701.3d: only an attached object can be unattached
                is arcanum.api.KeywordAction.Unattach -> scope.objects(action.objects).any { state.obj(it)?.zone == Zone.Battlefield && state.obj(it)?.attachedTo != null }
                // ecl: CR 701.68b: blighting needs a creature to put the counters on
                is arcanum.api.KeywordAction.Blight -> Effects.blightable(scope, payer).isNotEmpty()
                // CR 701.59b: collecting evidence needs that total mana value in the graveyard
                is arcanum.api.KeywordAction.CollectEvidence -> state.cardsIn(Zone.Graveyard, payer)
                    .sumOf { scope.eval().property(arcanum.api.NumericProperty.ManaValue, it) } >= scope.value(action.amount)
                else -> true
            }
            is CostPart.ChoosePlayer -> state.players.any { scope.eval().matches(part.filter, it.id) }
            // ecl: a choice made as the cost is paid can always be made
            is CostPart.Choose -> true
            // tla: CR 701.67a: tapping artifacts and creatures for its generic mana, the rest paid with mana
            is CostPart.Waterbend -> leastTaps(scope, payer, withX(scope, part.cost, part.x, unknownX(part.cost, part.x).associateWith { 0 })!!) != null
        }
    }

    private fun mayPay(scope: Scope, payer: PlayerId, cost: ManaCost, xCost: Boolean = false): Boolean =
        Mana.needs(cost).isEmpty() || Mana.mayPay(scope.act.recorder.snapshot(), payer, cost, null, xCost = xCost)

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
        payable: (ManaCost) -> Boolean = { mayPay(scope, payer, it) },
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

    /** mid chunk 10: "pay [cost] any number of times" (CR 603.12a): the payer chooses how many times, at most as many as they can pay (CR
     * 118.3), bound to [name], then pays them all as one payment. */
    private fun payAnyNumberOfTimes(scope: Scope, payer: PlayerId, part: CostPart.Mana, name: String) {
        val once = withX(scope, part.cost, part.x) ?: return
        fun repeated(n: Int) = ManaCost(List(n) { once.symbols }.flatten())
        var most = 0
        while (most < X_BOUND && mayPay(scope, payer, repeated(most + 1))) most++
        val times = scope.act.chooseNumber(payer, scope.self, 0, most)
        scope.bind(name, NamedValue.Number(times))
        if (times > 0) scope.act.payMana(payer, scope.self, repeated(times))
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
    private fun leastTaps(scope: Scope, payer: PlayerId, cost: ManaCost): Int? {
        val generic = cost.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 }
        val most = minOf(generic, waterbendTappers(scope, payer).size)
        return (0..most).firstOrNull { t ->
            val rest = arcanum.engine.casting.Costs.reduce(cost, ManaCost(listOf(ManaSymbol.Generic(t))))
            Mana.needs(rest).isEmpty() || Mana.mayPay(scope.act.recorder.snapshot(), payer, rest, null)
        }
    }

    fun pay(scope: Scope, payer: PlayerId, cost: Cost) {
        arcanum.engine.casting.Costs.events(cost.parts) { it }.forEach { parts ->
            if (parts.size == 1) pay(scope, payer, parts.single()) else payTogether(scope, payer, parts)
        }
    }

    /** emn, CR 118.1, 608.2f: sacrifices or exiles one instruction names together ("exile this spell and four cards named … from your graveyard"): the
     * objects of each are chosen, none for two of them, then all are moved in one event. */
    private fun payTogether(scope: Scope, payer: PlayerId, parts: List<CostPart>) {
        val act = scope.act
        val chosen = mutableListOf<List<ObjectId>>()
        parts.forEach { part ->
            val used = chosen.flatten().toSet()
            chosen.add(when (part) {
                is CostPart.Sacrifice -> sacrificable(scope).let { can -> choose(scope, payer, part.what, Zone.Battlefield, "sacrifice") { it !in used && can(it) } }
                is CostPart.Exile -> choose(scope, payer, part.what, part.from, "exile") { it !in used }
                else -> emptyList()
            })
        }
        parts.forEachIndexed { i, part ->
            scope.bind((part as? CostPart.Sacrifice)?.preBind ?: (part as? CostPart.Exile)?.preBind, NamedValue.Objects(chosen[i]))
        }
        val moved = if (parts.first() is CostPart.Sacrifice) Actions.sacrifice(act, scope.cause, chosen.flatten(), scope.sacrificeCausedBy)
            else Actions.moveTo(act, scope.cause, chosen.flatten(), Zone.Exile, listOf(Meaning.Paid))
        parts.forEachIndexed { i, part ->
            val after = chosen[i].mapNotNull { moved[it] }
            scope.bind((part as? CostPart.Sacrifice)?.postBind ?: (part as? CostPart.Exile)?.postBind, NamedValue.Objects(after))
            (part as? CostPart.Exile)?.remember?.let { keep(scope, it, after) }
        }
    }

    private fun pay(scope: Scope, payer: PlayerId, part: CostPart) {
        val act = scope.act
        val cause = scope.cause
        when (part) {
            is CostPart.Mana -> part.timesChosenAs?.let { payAnyNumberOfTimes(scope, payer, part, it) } ?: run {
                val chosen = chooseX(scope, payer, unknownX(part.cost, part.x), cost = { manaCost(scope, part, it)!! })
                act.payMana(payer, scope.self, manaCost(scope, part, chosen)!!, xCost = hasX(part.cost))
            }
            CostPart.ItsManaCost -> itsManaCost(scope)?.let { act.payMana(payer, scope.self, it) }
            is CostPart.ItsManaCostLess -> itsManaCost(scope)?.let { act.payMana(payer, scope.self, arcanum.engine.casting.Costs.reduce(it, part.less)) }
            // Can't be paid (canPay), so never chosen
            is CostPart.Manual, is CostPart.ManaCostOf -> Unit
            CostPart.TapSelf -> scope.self?.let { Actions.tap(act, listOf(it), true, listOf(Meaning.Paid), cause) }
            CostPart.UntapSelf -> scope.self?.let { Actions.tap(act, listOf(it), false, listOf(Meaning.Paid)) }
            is CostPart.TapObjects -> {
                val chosen = choose(scope, payer, part.what, Zone.Battlefield, "tap") { !(act.state.obj(it)?.tapped ?: true) }
                Actions.tap(act, chosen, true, listOf(Meaning.Paid), cause)
                scope.bind(part.bind, NamedValue.Objects(chosen))
            }
            is CostPart.UntapObjects -> {
                val chosen = choose(scope, payer, part.what, Zone.Battlefield, "untap") { untappable(scope, it) }
                Actions.tap(act, chosen, false, listOf(Meaning.Paid))
            }
            is CostPart.Sacrifice -> {
                val chosen = choose(scope, payer, part.what, Zone.Battlefield, "sacrifice", sacrificable(scope))
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                val moved = Actions.sacrifice(act, cause, chosen, scope.sacrificeCausedBy)
                scope.bind(part.postBind, NamedValue.Objects(moved.values.toList()))
            }
            is CostPart.Discard -> {
                val chosen = if (part.random) randomFromHand(scope, payer, count(scope, part.what))
                    else choose(scope, payer, part.what, Zone.Hand, "discard")
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                scope.bind(part.postBind, NamedValue.Objects(Actions.discard(act, cause, chosen).values.toList()))
            }
            is CostPart.Exile -> {
                val chosen = choose(scope, payer, part.what, part.from, "exile")
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                val moved = Actions.moveTo(act, cause, chosen, Zone.Exile, listOf(Meaning.Paid))
                scope.bind(part.postBind, NamedValue.Objects(moved.values.toList()))
                // mh2: "as this enters, exile a card": kept as the permanent's memory (CR 607.2a), as a remembered choice is
                part.remember?.let { key -> keep(scope, key, moved.values.toList()) }
            }
            is CostPart.PutOnBottomOfLibrary -> {
                val chosen = choose(scope, payer, part.what, part.from, "put on the bottom of your library")
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                // CR 401.4: cards put on the bottom at once are arranged by their owner (first: topmost of them)
                val ordered = if (chosen.size > 1) act.order(payer, scope.self, chosen, "Order on the bottom, first on top") else chosen
                scope.bind(part.postBind, NamedValue.Objects(Actions.moveTo(act, cause, ordered, Zone.Library, position = Changes.Position.Bottom).values.toList()))
            }
            is CostPart.ReturnToHand -> {
                val chosen = choose(scope, payer, part.what, Zone.Battlefield, "return")
                scope.bind(part.preBind, NamedValue.Objects(chosen))
                scope.bind(part.postBind, NamedValue.Objects(Actions.moveTo(act, cause, chosen, Zone.Hand, listOf(Meaning.ReturnedToHand)).values.toList()))
            }
            is CostPart.Reveal -> {
                val chosen = choose(scope, payer, part.what, Zone.Hand, "reveal")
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
                        choose(scope, payer, part.from, Zone.Battlefield, "remove counters from") { countersOn(scope, it, part.kind) >= n }
                    else if (n <= 0) emptyList()
                    else act.chooseReaching(payer, scope.self, counterSources(scope, payer, part), 1,
                        arcanum.api.Total(arcanum.api.NumericProperty.Counters(part.kind), arcanum.api.Value.Fixed(n)), "Choose to remove counters from")
                // of no named kind, or from several of them, the payer picks each counter where there is a choice (CR 118.3, 601.2h, 608.2d)
                Actions.removeChosenCountersAmong(act, payer, scope.self, ids, n, part.distributed, kind = part.kind)
            }
            // msh: "Get five poison counters" (ward, CR 122.1)
            is CostPart.GetCounters -> Actions.putCounters(act, cause, TargetRef.Player(payer), part.kind, scope.value(part.amount), listOf(Meaning.Paid))
            is CostPart.PutCounters -> (if (part.on is CostObjects.Choose) choose(scope, payer, part.on, Zone.Battlefield, "put counters on") { canHold(scope, payer, part, it) }
                else counterHolders(scope, payer, part)).forEach { id ->
                // the payer puts them ("if you would put", CR 118.3, 614.1a), as [canHold] judges
                Actions.putCounters(act, cause.copy(controller = payer), TargetRef.Object(id), part.kind, scope.value(part.amount), listOf(Meaning.Paid))
            }
            is CostPart.Loyalty -> scope.self?.let { id ->
                val n = scope.value(part.amount)
                if (n > 0) Actions.putCounters(act, cause, TargetRef.Object(id), CounterKind.Loyalty, n, listOf(Meaning.Paid))
                else Actions.removeCounters(act, TargetRef.Object(id), CounterKind.Loyalty, -n)
            }
            is CostPart.Mill -> Actions.mill(act, cause, payer, scope.value(part.count))
            // mkm fix: the secret choice is revealed: no longer marked secret
            is CostPart.RevealChoice -> scope.self?.let { act.state.obj(it) }?.let { o ->
                val key = arcanum.engine.state.Secrets.markerKey(arcanum.engine.query.GrantedMemory.ownKey(scope.names, part.key))
                o.linked[key]?.let { act.record(Change.Memory(o.id, key, it, null)) }
            }
            is CostPart.OneOf -> {
                val payable = part.options.filter { canPay(scope, payer, it) }
                // blb: the question says what foraging is (CR 701.61a), so its two ways read as a choice of how to forage
                val forage = part == arcanum.engine.casting.Costs.forage
                // CR 118.12: each way says what it takes ("sacrifice a creature", "pay 5 life"), and ways that read alike are told apart, so the
                // one chosen is the one paid
                val ways = arcanum.engine.decision.Texts.toldApart(payable.map { way ->
                    val words = if (forage) null else arcanum.engine.decision.CostWords.of(way) { scope.value(it) }
                    words?.replaceFirstChar { it.lowercase() } ?: describe(way)
                })
                val chosen = act.chooseOption(payer, scope.self, ways, text = if (forage) FORAGE_TEXT else null)
                ways.indexOf(chosen).takeIf { it >= 0 }?.let { pay(scope, payer, payable[it]) }
            }
            is CostPart.Action -> {
                // mkm sweep: what a keyword action as a cost exiles is kept as this object's memory too, as the casting path keeps it
                // (CR 607.2a: "you may collect evidence 1" in a triggered ability, then "each card exiled with it")
                val bind = part.bind ?: part.remember?.let { "remembered:$it" }
                Effects.perform(scope, arcanum.api.Effect.Action(part.action, bind))
                part.remember?.let { key -> keep(scope, key, (bind?.let { scope.names[it] } as? NamedValue.Objects)?.ids.orEmpty()) }
            }
            // Only a casting cost (gift, CR 702.174a)
            is CostPart.ChoosePlayer -> Unit
            // ecl: a choice made while paying (as a step of the same name)
            is CostPart.Choose -> Steps.run(scope, listOf(arcanum.api.Step.Choose(part.choice, part.bind, chooser = arcanum.api.Players.You)))
            // tla: CR 701.67a: tap some artifacts and creatures for its generic mana, pay the rest; that is waterbending (701.67c)
            is CostPart.Waterbend -> {
                // An X nothing defines: chosen up to what tapping and mana may pay together (CR 107.3f)
                val chosen = chooseX(scope, payer, unknownX(part.cost, part.x), { withX(scope, part.cost, part.x, it)!! }) { leastTaps(scope, payer, it) != null }
                val cost = withX(scope, part.cost, part.x, chosen)!!
                val generic = cost.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 }
                val tappers = waterbendTappers(scope, payer)
                val least = leastTaps(scope, payer, cost) ?: 0
                val tapped = act.chooseObjects(payer, scope.self, tappers, least, minOf(generic, tappers.size), "Tap artifacts and creatures to pay the waterbend cost")
                if (tapped.isNotEmpty()) Actions.tap(act, tapped, true, listOf(Meaning.Paid))
                act.payMana(payer, scope.self, arcanum.engine.casting.Costs.reduce(cost, ManaCost(listOf(ManaSymbol.Generic(tapped.size)))), xCost = hasX(part.cost))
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
        return what.shared?.let { q -> n < 2 || options.any { a -> options.count { b -> b != a && e.shares(q, a, b) } >= n - 1 } } != false && together(scope, what, options)
    }

    /** aer sweep: whether [ids] have what [what] asks of the chosen ones together: a total, different values of a quality (CR 118.3, 205.2a). */
    private fun together(scope: Scope, what: CostObjects.Choose, ids: List<ObjectId>): Boolean {
        val e = scope.eval()
        return what.total?.let { t -> ids.sumOf { e.property(t.property, it) } >= scope.value(t.atLeast) } != false &&
            what.distinct?.let { d -> e.distinct(d.quality, ids) >= d.atLeast } != false
    }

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
     * "unless you sacrifice" or "you may sacrifice … If you do" can't be paid with it (CR 118.3). znr fixes: a cost the payer chose to pay
     * isn't caused by the spell or ability ([Scope.sacrificeCausedBy], CR 118.12), so "can't cause you to sacrifice" doesn't bar it. */
    private fun sacrificable(scope: Scope): (ObjectId) -> Boolean = { id -> !Actions.cantBeSacrificed(scope.act, id, scope.sacrificeCausedBy) }

    /** cr 08: whether [id] can be untapped by this cost: a tapped permanent that can become untapped (CR 118.3). */
    private fun untappable(scope: Scope, id: ObjectId): Boolean = scope.act.state.obj(id)?.tapped == true &&
        !arcanum.engine.casting.Costs.cantUntap(scope.act.recorder.snapshot(), id)

    private fun candidates(scope: Scope, payer: PlayerId, what: CostObjects, zone: Zone, extra: (ObjectId) -> Boolean = { true }): List<ObjectId> {
        val state = scope.act.state
        return when (what) {
            CostObjects.Self -> listOfNotNull(scope.self?.takeIf { state.obj(it)?.zone == zone })
            is CostObjects.These -> scope.objects(what.objects).filter { state.obj(it)?.zone == zone }
            is CostObjects.Choose -> {
                val e = scope.eval()
                // reaudit cr 07, CR 614.13a: not the object becoming the entering permanent, nor another entering or leaving a zone with it
                pool(scope, payer, zone, what.filter).filter { e.matches(what.filter, it) && it !in scope.act.changingZones }
            }
        }.filter(extra)
    }

    /** What [payer] may choose from for a cost in [zone]: their own permanents, or cards they own there; mh2: cards of any player there
     * when the filter names their owner ("exile a creature card from a graveyard"). */
    private fun pool(scope: Scope, payer: PlayerId, zone: Zone, filter: arcanum.api.ObjectFilter? = null): List<ObjectId> {
        val state = scope.act.state
        if (zone != Zone.Battlefield && filter != null && namesOwner(filter))
            return if (zone == Zone.Exile || zone == Zone.Stack || zone == Zone.Command) state.cardsIn(zone, null) else state.players.flatMap { state.cardsIn(zone, it.id) }
        return when (zone) {
            Zone.Battlefield -> state.phasedIn.filter { scope.eval().controllerOf(it) == payer } // cr 11: CR 702.26b
            Zone.Exile, Zone.Stack, Zone.Command -> state.cardsIn(zone, null).filter { state.obj(it)?.owner == payer }
            else -> state.cardsIn(zone, payer)
        }
    }

    private fun choose(scope: Scope, payer: PlayerId, what: CostObjects, zone: Zone, verb: String, extra: (ObjectId) -> Boolean = { true }): List<ObjectId> {
        // I-D18: a forced choice of cards only the payer sees ("discard a land card" with one land card in hand)
        val hidden = zone != Zone.Battlefield && poolDecides(scope, payer, what, zone)
        val options = candidates(scope, payer, what, zone, extra)
        return when (what) {
            is CostObjects.Choose -> {
                val n = what.count?.let { scope.value(it) }
                val total = what.total
                val e = scope.eval()
                // aer sweep: only objects with enough others that share the quality; the chosen ones all share it (CR 118.3, 201.2)
                val sharing = what.shared?.let { q -> options.filter { a -> options.count { b -> b != a && e.shares(q, a, b) } >= (n ?: 1) - 1 } } ?: options
                val chosen = if (total != null) scope.act.chooseReaching(payer, scope.self, sharing, 1, total.copy(atLeast = arcanum.api.Value.Fixed(scope.value(total.atLeast))), "Choose to $verb")
                    else scope.act.chooseObjects(payer, scope.self, sharing, count(scope, what), n, "Choose to $verb", hidden)
                what.shared?.let { q -> require(chosen.all { a -> chosen.all { b -> a == b || e.shares(q, a, b) } }) { "The chosen objects must share $q" } }
                what.distinct?.let { d -> require(together(scope, what, chosen)) { "They must have ${d.atLeast} or more different ${d.quality} among them" } }
                chosen
            }
            else -> options
        }
    }

    private fun randomFromHand(scope: Scope, payer: PlayerId, n: Int): List<ObjectId> {
        val hand = scope.act.state.cardsIn(Zone.Hand, payer)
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
