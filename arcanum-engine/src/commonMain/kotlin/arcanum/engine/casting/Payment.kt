package arcanum.engine.casting

import arcanum.engine.state.castOrNone
import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaPaymentWay
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.Progress
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.Asker
import arcanum.engine.action.Cause
import arcanum.engine.action.NeedDecision
import arcanum.engine.action.PlannedMove
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Paying
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ReplacementOption
import arcanum.engine.decision.ManaUse
import arcanum.engine.mana.Mana
import arcanum.engine.state.Bindings
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.ManaSpent
import arcanum.engine.state.CastFacts
import arcanum.engine.state.ManaUnit
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.PaidCost
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin

/**
 * Paying the total cost (CR 601.2g–h: mana abilities first, then every part, no partial payments) and finishing a
 * cast or activation (CR 601.2i, 602.2): the spell's cast facts (D22), its Stack item, the "becomes cast" event, the
 * effects that ride along (flashback's exile, mana riders), and priority back to the caster (CR 117.3c). A mana
 * ability adds its mana at once instead (CR 605.3b).
 *
 * The events of paying (objects sacrificed, discarded, exiled or returned, counters put) go through the event pipeline
 * ([Actions]), so replacement effects apply to them (CR 614: unearth's exile, madness); a replacement that needs a
 * decision stops the payment, which is redone from its start with the answers so far ([Paying], D29).
 */
internal object Payment {
    /** ecl: names of cost-kept cards the permanent the spell becomes remembers (CR 607.2a). */
    const val REMEMBERED = "remembered:"
    /** war sweep: the name under which a spell or ability keeps the cards its costs revealed (CR 701.20a: they remain revealed until it
     * leaves the Stack, [arcanum.engine.action.Knowledge.visible]). */
    const val REVEALED_FOR_COST = "revealed for cost"

    /** war sweep, CR 701.20a: keeps [ids], revealed for a cost, with the spell or ability being paid for. */
    private fun keepRevealed(bound: MutableMap<String, NamedValue>, ids: List<ObjectId>) {
        if (ids.isEmpty()) return
        bound[REVEALED_FOR_COST] = NamedValue.Objects((bound[REVEALED_FOR_COST] as? NamedValue.Objects)?.ids.orEmpty() + ids)
    }

    private fun refuse(why: String): Nothing = throw IllegalArgumentException(why)

    /** [keptBefore]: jou fixes 3: what the payment has done already as it asked after its mana abilities ([Paying.kept]): redone from its start on the game as it was then,
     * and only what is new passed on. */
    fun finish(recorder: Recorder, c: Continuation.Announcing, uses: List<ManaUse>, from: Int, answers: List<Answer> = emptyList(), keptBefore: Int = 0, keptFrom: Long = 0): Progress {
        val done = c.made.takeLast(keptBefore)
        val on = if (done.isEmpty()) recorder else Recorder(AfterMana.before(recorder.state, done, keptFrom), prefs = recorder.prefs)
        val mark = on.changes.size
        val counter = on.state.timestampCounter
        val act = Act(on, Asker(answers, askerPrefix(on.state, "pay")))
        val progress = try {
            pay(act, c, uses)
        } catch (n: NeedDecision) {
            val seen = arcanum.engine.action.Knowledge.libraryCardsSeen(on, mark) || act.randomSeen
            val kept = AfterMana.keep(on, mark)
            if (on !== recorder) AfterMana.passOn(recorder, done, on)
            return Progress.Waiting(Pending(n.decision, c.copy(choices = c.choices.copy(paying = Paying(uses, answers, seen, kept.size, if (kept.isEmpty()) 0 else counter)),
                made = if (on === recorder) c.made + recorder.madeSince(from) else c.made.dropLast(done.size) + kept)))
        }
        // jou fixes, CR 121.8: the spell is cast or the ability activated: that stays done while a player is asked whether to reveal what they drew
        val drawn = Actions.turnUpDrawn(act)
        if (on !== recorder) AfterMana.passOn(recorder, done, on)
        return if (drawn.none { it.first }) progress else arcanum.engine.action.Events.run(recorder, arcanum.engine.action.PlannedEvent.RevealDrawn(drawn, c.player), c.then)
    }

    /** [finish] for a spell cast while something else resolves (CR 608.2g): what paying asks (which of two replacements applies to a creature sacrificed for it, CR 616.1) is asked by that,
     * by [act], which is redone with the answer as for its other questions (D29). */
    fun finishWithin(act: Act, c: Continuation.Announcing, uses: List<ManaUse>) {
        val paying = Act(act.recorder, act.asker).also { it.underway = act.underway }
        pay(paying, c, uses)
        // The spell is cast: what the step asks after it is asked with the whole of it to be redone, as ever
        act.recorder.keepUpTo = null
        // jou fixes, CR 121.8
        if (act.underway > 0) act.drawnFaceDown += paying.drawnFaceDown else Actions.revealDrawn(act, Actions.turnUpDrawn(paying), committed = false)
    }

    // jou fixes
    /** CR 121.8: the spell or ability [act] was paying for has become cast or activated, or a mana ability has and now resolves (CR 605.3b): what was
     * drawn meanwhile is turned face up and revealed, unless another is still being cast or activated. */
    private fun activatedNow(act: Act) {
        act.underway--
        Actions.revealDrawn(act, Actions.turnUpDrawn(act), committed = false)
    }

    /** [nested]: a mana ability activated while another payment is made (CR 605.3a): it resolves at once and its asks go on [act]. */
    private fun pay(act: Act, c: Continuation.Announcing, uses: List<ManaUse>, nested: Boolean = false, triggered: List<Color?> = emptyList(), order: List<Answer.Replacement> = emptyList()): Progress {
        val recorder = act.recorder
        val plan = Plan(recorder.state, c)
        // emn: what the caster sacrifices from here on, for a cost of the spell or a mana ability, they sacrifice while casting it (CR 601.2g, h)
        if (plan.isSpell && !nested) act.casting = plan.player to plan.itemId
        // jou fixes, CR 121.8: a special action is neither
        if (!plan.isSpecialAction) act.underway++
        val total = plan.total
        // jou fixes 3, CR 601.2g, h: chosen once the mana abilities have resolved
        val waiting = if (nested) emptyList() else plan.waiting
        val before = if (waiting.isEmpty()) null else recorder.state.deepCopy()
        val bound = mutableMapOf<String, NamedValue>()
        val snapshots = mutableListOf<ObjectSnapshot>()
        var spent: List<ManaUnit> = emptyList()
        var paidWith: Map<ManaPaymentWay, List<ObjectId>> = emptyMap()
        // CR 702.132a: the assisting player pays their part of the generic mana first, with their own mana
        // (CR 106.6: spent to cast this spell, so mana restricted to such spells pays; CR 800.4f: not paid by a player who left)
        val assisted = plan.choices.assist?.let { a ->
            if (a.player == null || plan.assistPaid <= 0) return@let null
            // m12: read before that mana is gone from the game
            plan.manaToPay
            // cr 54, CR 800.4f: what they paid before they left the game stays paid
            Assisted(a.player, a.spent ?: payAssist(act, plan, a.player, a.uses ?: refuse("The assisting player hasn't paid")).also { act.assisted(a.player, plan.sourceId, it) })
        }
        if (total.hasMana && plan.manaToPay.symbols.isEmpty() && uses.isNotEmpty()) refuse("Nothing left to pay with mana")
        // cr 73, CR 702.170a, f: plotted from the top of a library, the card is exiled first
        val exiled = if (plan.exiledFirst) specialSteps(act, plan, plan.names, plan.sourceId, { it.take(1) }) else null
        if (total.hasMana && plan.manaToPay.symbols.isNotEmpty()) {
            val (cost, with) = wayPaid(recorder.state, plan, uses)
            val paid = payMana(act, plan, cost, with)
            spent = paid.first
            paidWith = paid.second
            stillChosen(act, plan)
            // cr 73, CR 734.1: a special action whose source a mana ability took away can't be completed
            if (plan.isSpecialAction && exiled == null && recorder.state.obj(plan.sourceId) == null) refuse("${plan.sourceId} is gone, taken away by the mana abilities paying for it")
        } else if (uses.isNotEmpty()) refuse("Nothing to pay with mana")
        val chosen = if (waiting.isEmpty()) c else {
            recorder.keepUpTo = recorder.changes.size
            chooseAfterMana(act, c, waiting)
        }
        val paying = if (waiting.isEmpty()) plan else Plan(recorder.state, chosen, paid = true)
        // The cost is as it was locked in (CR 601.2f), whatever the mana abilities changed
        val finishing = if (waiting.isEmpty()) plan else Plan(before!!, chosen)
        // mkm fix: a secret choice is revealed first, while its source is still there to keep it (costs are paid in any order, CR 601.2h)
        // cr 55, CR 601.2h: what another part taps before a part that takes a tapped permanent
        val tapsFirst = total.parts.any { Costs.takesTapped(it.part) }
        Costs.events(total.parts.sortedBy { kp -> when {
            kp.part is CostPart.RevealChoice -> 0
            tapsFirst && (kp.part == CostPart.TapSelf || kp.part is CostPart.TapObjects) -> 1
            // cr 73: and what another part needs of an object before one that moves it
            kp.key in paying.beforeMoving -> 1
            // cr 62, CR 601.2h: what is random or puts library cards into a public zone comes after all the others
            Costs.paidLast(kp.part) -> 3
            else -> 2
        } }) { it.part }.forEach { payParts(act, paying, it, bound, snapshots) }
        // as the mana was paid: what was chosen after it can't be among them
        paidWith = delveRest(act, plan, paidWith)
        // tla: paying a waterbend cost is waterbending, however it was paid (CR 701.67c)
        if (total.waterbends) recorder.record(Change.Happened(GameEvent.KeywordActionDone(arcanum.api.KeywordActionKind.Waterbend, plan.player)))
        // blb: each forage paid (its parts' keys carry it, Costs.total) is a forage (CR 701.61a)
        total.parts.mapNotNull { kp -> kp.key.substringBefore(Costs.FORAGE, "").takeIf { it.isNotEmpty() } }.distinct().forEach {
            recorder.record(Change.Happened(GameEvent.KeywordActionDone(arcanum.api.KeywordActionKind.Forage, plan.player)))
        }
        // a keyword action paid as the cost part it is (CR 701.59a: collecting evidence)
        total.parts.mapNotNull { it.doneAs }.forEach { recorder.record(Change.Happened(GameEvent.KeywordActionDone(it, plan.player))) }
        val names = Bindings(bound)
        return when {
            plan.isManaAbility -> finishManaAbility(act.also(::activatedNow), finishing, names, nested, triggered, order)
            plan.isSpecialAction -> finishSpecialAction(act, finishing, names, exiled)
            // what they drew is turned up by the caller, once this is done
            plan.isSpell -> finishSpell(recorder, finishing, names, snapshots, spent, paidWith, assisted).also { act.underway-- }
            else -> finishAbility(recorder, finishing, names, snapshots, spent).also { act.underway-- }
        }
    }

    // jou fixes 3
    /** [c] with the objects chosen that the parts [waiting] of its cost take, among those there are once the payment's mana abilities have resolved (CR 601.2g, h), asked by [act].
     * Refused when there are too few: that payment then doesn't pay the cost. */
    private fun chooseAfterMana(act: Act, c: Continuation.Announcing, waiting: List<KeyedPart>): Continuation.Announcing {
        var chosen = c
        // Nor are there enough for all of them together, or for a card discarded at random besides (CR 601.2h): no answer would do then
        if (!Plan(act.recorder.state, c, paid = true).distinctObjectsSuffice()) refuse("No object can pay two parts of the cost (CR 601.2h)")
        waiting.forEach { kp ->
            while (true) {
                val plan = Plan(act.recorder.state, chosen, paid = true)
                plan.lacks(kp)?.let { refuse(it) }
                val q = plan.objectsQuestion(kp) ?: break
                val answer = Answers.automatic(plan, q, act.recorder.prefs)?.takeIf { !Answers.askedAnyway(plan, q) } ?: act.ask { plan.decision(q, it) }
                chosen = chosen.copy(choices = Answers.apply(plan, q, answer))
            }
        }
        return chosen
    }

    /** The game once the mana of [plan] is paid with [uses], nothing else of its cost, tried on a copy; null when paying asks something first. Refused when they don't pay it. */
    fun manaPaid(plan: Plan, uses: List<ManaUse>): arcanum.engine.state.GameState? {
        val tried = Recorder(plan.start.deepCopy()).also { it.trial = true }
        return try {
            val (cost, with) = wayPaid(tried.state, plan, uses)
            payMana(Act(tried, Asker.NONE).also { it.underway = 1 }, plan, cost, with)
            tried.state
        } catch (_: NeedDecision) {
            null
        }
    }

    /** Assist (CR 702.132a): the mana [player] spent on the spell for its caster. */
    private class Assisted(val player: PlayerId, val spent: List<ManaUnit>)

    /** CR 702.132a: [player] pays the part of [plan]'s generic mana they said they would, with [uses]; returns the mana spent. */
    private fun payAssist(act: Act, plan: Plan, player: PlayerId, uses: List<ManaUse>): List<ManaUnit> =
        payOnResolution(act, player, plan.assistCost(plan.assistPaid), uses, spell = plan)

    // m12
    /** The mana [payAssist] would spend, tried on a copy of the game; null when paying asks something first or [uses] don't pay. */
    fun assistMana(state: arcanum.engine.state.GameState, plan: Plan, player: PlayerId, uses: List<ManaUse>): List<ManaUnit>? = try {
        payAssist(Act(Recorder(state.deepCopy()), Asker.NONE).also { it.underway = 1 }, plan, player, uses)
    } catch (_: arcanum.engine.action.NeedDecision) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /** reaudit cr 27: refuses [uses] that don't pay the assisting player's part of [plan] as they answer (CR 118.3), tried on a copy of the game: the
     * caster, who is asked for the rest next, can't change them. What paying would ask is asked when it is paid. */
    fun checkAssist(state: arcanum.engine.state.GameState, plan: Plan, player: PlayerId, uses: List<ManaUse>) {
        try {
            payAssist(Act(Recorder(state.deepCopy()), Asker.NONE).also { it.underway = 1 }, plan, player, uses)
        } catch (_: arcanum.engine.action.NeedDecision) {
        }
    }

    // ---- Mana (CR 601.2g–h, 605.3)

    // cr 45
    /** The first of the costs [plan] may pay ([Plan.waysToPay]) that [uses] pay, tried on a copy of the game, with them as they pay it: which hybrid symbols were
     * announced as what shows in the payment (CR 601.2b, 118.13a). When they pay none, the first is refused as it is paid. */
    private fun wayPaid(state: arcanum.engine.state.GameState, plan: Plan, uses: List<ManaUse>): Pair<ManaCost, List<ManaUse>> {
        val ways = plan.waysToPay
        return (if (ways.size == 1) null else ways.firstNotNullOfOrNull { way ->
            val with = plan.usesFor(way, uses) ?: return@firstNotNullOfOrNull null
            try {
                payMana(Act(Recorder(state.deepCopy()), Asker.NONE).also { it.underway = 1 }, plan, way, with)
                way to with
            } catch (_: arcanum.engine.action.NeedDecision) {
                way to with
            } catch (_: IllegalArgumentException) {
                null
            }
        }) ?: (ways.first() to uses)
    }

    // cr 69
    /** CR 601.2h, 702.66a: exiles the cards delved that the rest of the cost has now put into the graveyard ([Plan.delved]); [paidWith] with each as the card it was there. */
    private fun delveRest(act: Act, plan: Plan, paidWith: Map<ManaPaymentWay, List<ObjectId>>): Map<ManaPaymentWay, List<ObjectId>> {
        val cards = paidWith[ManaPaymentWay.ExileFromGraveyard].orEmpty()
        val later = cards.filter { it in plan.delved }.ifEmpty { return paidWith }.associateWith { id ->
            arcanum.engine.query.Lki.newObject(act.state, id)?.takeIf { act.state.obj(it)?.zone == Zone.Graveyard } ?: refuse("$id isn't in the graveyard to be exiled for delve")
        }
        Actions.move(act, costCause(plan), later.values.map { PlannedMove(it, Zone.Exile) })
        return paidWith + (ManaPaymentWay.ExileFromGraveyard to cards.map { later[it] ?: it })
    }

    private fun payMana(act: Act, plan: Plan, cost: ManaCost, uses: List<ManaUse>): Pair<List<ManaUnit>, Map<ManaPaymentWay, List<ObjectId>>> {
        val recorder = act.recorder
        val player = plan.player
        val poolBefore = recorder.state.player(player).manaPool
        if (plan.cantSpendMana && uses.any { it is ManaUse.Pool || it is ManaUse.Ability }) refuse("Mana can't be spent to cast this spell")
        val chosenPool = uses.filterIsInstance<ManaUse.Pool>().map { it.index }.distinct()
        if (chosenPool.any { it !in poolBefore.indices }) refuse("No such mana in the pool")
        val lifeFor = uses.filterIsInstance<ManaUse.Life>().map { it.symbol }.toSet()
        if (!Mana.lifeSymbols(plan.snap, player, cost, plan.lifeBarred).containsAll(lifeFor)) {
            refuse("Life pays only Phyrexian mana (CR 107.4f) or what an effect lets life pay")
        }
        // CR 601.2g: mana abilities are activated before costs are paid
        val specials = uses.filterIsInstance<ManaUse.Special>()
        val funds = recorder.ownAction { activateAll(act, player, uses, chosenPool, begun = (plan.ability as? Ability.Activated)?.label) {
            val board = boardNow(recorder.state, plan)
            Mana.Goal(board, Mana.needs(cost, lifeFor), plan.spendingAt(board),
                others = Mana.specialPayers(board, player, plan.manaWays, reserved = plan.reserved).filter { a -> (a.use as ManaUse.Special).let { one -> specials.any { it.way == one.way && it.objects.containsAll(one.objects) } } },
                symbolLife = 2 * lifeFor.size, life = (if (plan.exiledFirst) plan else Plan(recorder.state, plan.c)).reserved.life)
        } }
        val poolNow = recorder.state.player(player).manaPool
        // tla: CR 701.67b: tapping pays only the generic mana of the waterbend cost
        if (specials.filter { it.way == ManaPaymentWay.Waterbend }.sumOf { it.objects.size } > plan.total.waterbend)
            refuse("Tapping pays only the generic mana of the waterbend cost")
        // reaudit7 cr 23, CR 702.51a, 702.126a, 702.66a: each permanent tapped or card exiled pays for one mana; an already tapped one can't be tapped (701.26a)
        // cr 69: but one tapped and then sacrificed for the cost can be exiled from the graveyard too
        specials.partition { plan.reserved.delves(it) }.toList().forEach { uses -> uses.flatMap { it.objects }.let { ids -> if (ids.toSet().size < ids.size) refuse("One object can't pay for two mana") } }
        val board = boardNow(recorder.state, plan)
        val allowedSpecials = Mana.specialPayers(board, player, plan.manaWays, reserved = plan.reserved)
        val specialPayers = specials.flatMap { use ->
            use.objects.map { id ->
                allowedSpecials.firstOrNull { (it.use as ManaUse.Special).way == use.way && (it.use as ManaUse.Special).objects == listOf(id) }
                    ?: refuse("$id can't pay that way")
            }
        }
        val payers = plan.spendingAt(board).pool(funds) + specialPayers
        if (Mana.leastMana(cost, lifeFor) > payers.size) refuse("That doesn't pay ${cost.shown()}")
        val used = Mana.assign(Mana.needs(cost, lifeFor), payers) ?: refuse("That doesn't pay ${cost.shown()}")
        // CR 107.4f, 119.4: 2 life for each Phyrexian symbol paid with life, only with that much life
        if (lifeFor.isNotEmpty()) {
            val life = 2 * lifeFor.size
            if (recorder.state.player(player).life < life) refuse("Not enough life to pay $life")
            if (Actions.cantLoseLife(act, player)) refuse("Can't pay life (CR 119.8)") // mh3
            recorder.ownAction { Actions.payLife(act, Cause(player, null, key = "life:${recorder.state.nextTimestamp()}"), player, life) }
            // CR 702.150a: compleated reads how many Phyrexian symbols of a spell were paid with life
            if (plan.isSpell) recorder.state.obj(plan.itemId)?.let { o ->
                arcanum.engine.change.Changes.cast(recorder.state, plan.itemId, o.castOrNone.copy(phyrexianPaidWithLife = lifeFor.count { i ->
                    cost.symbols.getOrNull(i).let { it is arcanum.api.ManaSymbol.Phyrexian || it is arcanum.api.ManaSymbol.PhyrexianHybrid } }))?.let(recorder::record)
            }
        }
        val usedIndices = used.mapNotNull { (it.use as? ManaUse.Pool)?.index }.toSet()
        val spent = poolNow.filterIndexed { i, _ -> i in usedIndices }
        if (spent.isNotEmpty()) {
            recorder.record(Changes.manaPool(recorder.state, player, poolNow.filterIndexed { i, _ -> i !in usedIndices }, listOf(Meaning.ManaSpent)))
        }
        val byWay = used.mapNotNull { it.use as? ManaUse.Special }.groupBy({ it.way }, { it.objects.single() })
        byWay.forEach { (way, ids) ->
            when (way) {
                // CR 702.51a, 702.126a: tap them
                ManaPaymentWay.TapCreatures, ManaPaymentWay.TapArtifacts, ManaPaymentWay.TapCreaturesForAnyMana, ManaPaymentWay.Waterbend ->
                    recorder.tapsTogether { ids.forEach { recorder.record(Changes.tap(recorder.state, it)) } }
                // CR 702.66a: exile them from the graveyard
                // cr 69, CR 601.2h: those the rest of the cost puts there, once it is paid ([delveRest])
                ManaPaymentWay.ExileFromGraveyard -> ids.filter { it !in plan.delved }.takeIf { it.isNotEmpty() }?.let { there -> Actions.move(act, costCause(plan), there.map { PlannedMove(it, Zone.Exile) }) }
            }
        }
        return spent to byWay
    }

    /**
     * Pays mana [cost] for [player] while a spell or ability resolves (CR 118.12, 608.2g): the mana abilities and pool
     * mana [uses] names, life for Phyrexian symbols (CR 107.4f); refused unless it pays the whole cost (CR 118.3). The
     * mana pays for no spell, so restricted mana can't be spent, except "to pay a cost that contains {C}" (ogw chunk 01); [spell]: the cast
     * it is spent on instead (assist, CR 702.132a), restrictions read against that spell, provisionally on the Stack (CR 106.6). [xCost]:
     * the cost contains {X} (CR 107.3). ogw fix 11: [life]: what the rest of the cost pays after it. Returns the mana spent.
     */
    fun payOnResolution(act: Act, player: PlayerId, cost: ManaCost, uses: List<ManaUse>, spell: Plan? = null, xCost: Boolean = spell?.total?.hasX == true,
                        life: List<arcanum.engine.mana.LifeAmount> = emptyList()): List<ManaUnit> {
        val recorder = act.recorder
        if (uses.any { it is ManaUse.Special }) refuse("Only mana and life pay a cost while resolving")
        val poolBefore = recorder.state.player(player).manaPool
        val chosenPool = uses.filterIsInstance<ManaUse.Pool>().map { it.index }.distinct()
        if (chosenPool.any { it !in poolBefore.indices }) refuse("No such mana in the pool")
        val lifeFor = uses.filterIsInstance<ManaUse.Life>().map { it.symbol }.toSet()
        if (!Mana.lifeSymbols(recorder.snapshot(), player, cost, spell?.lifeBarred == true).containsAll(lifeFor)) {
            refuse("Life pays only Phyrexian mana (CR 107.4f) or what an effect lets life pay")
        }
        fun board() = spell?.let { Plan(recorder.state, it.c).snap } ?: recorder.snapshot()
        fun spending(board: Snapshot) = Mana.Spending(board, player, spell?.itemId, xCost = xCost, manaFrom = spell?.manaFrom,
            colorlessCost = spell?.total?.hasColorless ?: (arcanum.api.ManaSymbol.Colorless in cost.symbols))
        // CR 605.3a: every payment may use mana abilities, also one a spell or ability asks as it resolves, which doesn't make what they cost
        val funds = recorder.ownAction { activateAll(act, player, uses, chosenPool) {
            val board = board()
            Mana.Goal(board, Mana.needs(cost, lifeFor), spending(board), symbolLife = 2 * lifeFor.size, life = life)
        } }
        val poolNow = recorder.state.player(player).manaPool
        val payers = spending(board()).pool(funds)
        val used = Mana.assign(Mana.needs(cost, lifeFor), payers) ?: refuse("That doesn't pay ${cost.shown()}")
        if (lifeFor.isNotEmpty()) {
            val life = 2 * lifeFor.size
            if (recorder.state.player(player).life < life) refuse("Not enough life to pay $life")
            if (Actions.cantLoseLife(act, player)) refuse("Can't pay life (CR 119.8)") // mh3
            recorder.ownAction { Actions.payLife(act, Cause(player, null, key = "life:${recorder.state.nextTimestamp()}"), player, life) }
        }
        val usedIndices = used.mapNotNull { (it.use as? ManaUse.Pool)?.index }.toSet()
        if (usedIndices.isNotEmpty()) {
            recorder.record(Changes.manaPool(recorder.state, player, poolNow.filterIndexed { i, _ -> i !in usedIndices }, listOf(Meaning.ManaSpent)))
        }
        return poolNow.filterIndexed { i, _ -> i in usedIndices }
    }

    /**
     * Activates the mana abilities of a payment (CR 601.2g, 605.3a), each once it can be: those paying life before those dealing
     * damage (damage isn't a cost, CR 118.3; life can be paid only while it is there, CR 119.4), what taps before what sacrifices
     * (a creature tapped for mana can then be sacrificed), one that sacrifices another's source after that other (whichever order
     * the player picked them), and an ability with its own mana once the payment has that mana (a Plains into a Signet, whichever
     * order the player picked them). Returns the mana of the pool the payment may spend now
     * ([chosen], by index, and what the abilities added, less what their own costs spent); the rest of the pool is left alone,
     * and mana left over stays in the pool. [goal]: what the mana is for in the end, so an own cost spends what isn't needed, and of several
     * with one the first goes after which the others and the goal can still be paid ([Mana.spendFor]).
     * [begun]: the label of the ability being activated, whose activation this pays (exhaust, CR 702.177b).
     */
    private fun activateAll(act: Act, player: PlayerId, uses: List<ManaUse>, chosen: List<Int>, begun: arcanum.api.AbilityLabel? = null, goal: () -> Mana.Goal): List<Int> {
        val recorder = act.recorder
        var funds = chosen
        val start = recorder.snapshot()
        var asked = uses.filterIsInstance<ManaUse.Ability>()
        // ogw fix 13: tapped for mana, they set off a triggered mana ability that may cost life (CR 605.4a)
        val tapping = if (asked.size < 2) Mana.Tapping.NONE else Mana.tapping(start, player, asked.map { it.source }.toSet())
        val hurtful = tapping.hurt
        // ogw fix 14: the order may decide what the triggered mana abilities do: one that pays, found by playing it, is kept to while the game goes as it did there
        if (tapping.played && !recorder.trial) {
            var found: Mana.Order? = null
            while (asked.isNotEmpty()) {
                val order = found ?: Mana.orderOf(recorder.snapshot(), player, asked, funds, goal(), begun) ?: break
                val step = order.steps.first()
                funds = playForMana(act, player, step.use, funds, begun) { _, _ -> step.spent }
                asked = asked.toMutableList().also { it.remove(step.use) }
                found = order.after(recorder.state, funds)
            }
            if (asked.isEmpty()) return funds
        }
        fun hurts(use: ManaUse.Ability) = hurts(start, use) || use.source in hurtful && Mana.tapsItself(start, use)
        val left = asked.sortedBy { use -> order(start, use).let { if (it == PLAIN && hurts(use)) HURTS else it } }.toMutableList()
        // CR 601.2g: what each takes away: the others that are, tap or read any of it need it to be there still
        val takes = left.filter { left.size > 1 && order(start, it) == TAKES_AWAY }
            .associateWith { use -> Mana.sourcesFor(start, player, use, Mana.Reserved.NONE).flatMap { it.leaves }.toSet() }
        // ogw fixes: but one that costs mana and nothing of its source is activated first, that mana then made by taking its source away (CR 113.7a, 601.2g, 602.2a)
        val apart = if (takes.isEmpty()) emptySet() else left.filter { use -> Mana.sourcesFor(start, player, use).let { of -> of.isNotEmpty() && of.all { it.ownCost != null && !it.needsItself } } }.toSet()
        // By their place in [left] as they were: the same ability may be used twice
        val activated = mutableListOf<Pair<ManaUse.Ability, Readied>>()
        // cr 19: an exhaust ability used as though it hadn't been goes before the others with its label (CR 702.177b)
        fun instance(use: ManaUse.Ability) = Legality.instance(start, use.source, use.ability)
        val again = left.filter { use -> left.size > 1 && instance(use)?.let { Legality.manaUsedAgain(start, use.source, it, begun) } == true }.associateWith { (instance(it)?.ability as? Ability.Activated)?.label }
        fun waits(use: ManaUse.Ability): Boolean = use !in again && again.isNotEmpty() && (instance(use)?.ability as? Ability.Activated)?.label.let { label -> label != null && left.any { again[it] == label } } || takes[use].orEmpty().let { gone ->
            gone.isNotEmpty() && left.any { it !== use && (it.source in gone && it !in apart || it.answers.any { a -> a is Answer.Objects && a.chosen.any { o -> o in gone } }) }
        }
        fun next(): Next? {
            val aim by lazy { goal() }
            var any: Next? = null
            var works: Next? = null
            var refused: IllegalArgumentException? = null
            // ogw fix 9, 10: life is paid only while there is that much (CR 119.4): where there may not be enough, what costs life or changes how much there is goes next only if the payment then
            // still works; ogw fix 11: so does the order of what deals damage, where effects change it
            val careful = left.size > 1 && left.any { takesLife(start, it) || hurts(it) } && Mana.lifeDecides(recorder.snapshot(), player, left)
            for (use in left.filter { !waits(it) }.ifEmpty { left }) {
                val ready = activated.firstOrNull { it.first == use }?.second?.let { was ->
                    // the mana there is now, not as it was activated
                    Readied(was.continuation, was.owns, Plan(recorder.state, was.continuation!!, every = false).spending, was.life)
                } ?: (try { readied(recorder, player, use, begun) } catch (e: IllegalArgumentException) {
                    // One that can't be activated (yet: the life another gains comes first, CR 119.4) is no reason to refuse the payment while another can
                    if (refused == null) refused = e
                    null
                }) ?: continue
                if (ready.owns.isEmpty() && !(careful && (hurts(use) || takesLife(start, use)))) return Next(use, ready.continuation, emptyList(), ready.life)
                // cr 49: each of the costs it may pay
                for (own in ready.owns.ifEmpty { listOf(ManaCost(emptyList())) }) {
                    val spent = Mana.spendFor(player, use, own, if (ready.owns.isEmpty()) aim.spending else ready.spending!!, left - use, funds, start) { aim } ?: continue
                    if (spent.goesOn && (spent.alive || !careful)) return Next(use, ready.continuation, spent.pool, ready.life)
                    if (spent.goesOn && works == null) works = Next(use, ready.continuation, spent.pool, ready.life)
                    if (any == null) any = Next(use, ready.continuation, spent.pool, ready.life)
                }
            }
            return works ?: any ?: refused?.let { throw it }
        }
        while (left.isNotEmpty()) {
            val next = next() ?: refuse("That doesn't pay: nothing pays the mana of ${left.first().source}'s ability (CR 601.2g)")
            left.remove(next.use)
            activated.indexOfFirst { it.first == next.use }.let { if (it >= 0) activated.removeAt(it) }
            val gone = takes[next.use].orEmpty()
            if (gone.isNotEmpty()) left.filter { it in apart && it.source in gone && activated.none { (use, _) -> use.source == it.source } }.forEach { use ->
                val inst = Legality.instance(recorder.snapshot(), use.source, use.ability)
                if (inst != null && activated.count { (other, _) -> other.source == use.source && other.ability == use.ability } >= Legality.manaUsesLeft(recorder.snapshot(), use.source, inst, begun))
                    refuse("${use.source} can't be activated for mana again")
                activated += use to readied(recorder, player, use, begun, activated.size)
            }
            funds = activateForMana(act, player, next, funds)
        }
        return funds
    }

    /** The [order] of those whose cost takes objects away. */
    private const val TAKES_AWAY = 4
    /** The [order] of the others whose cost has mana in it. */
    private const val COSTS_MANA = 3
    /** The [order] of the others that deal damage or make a player lose life. */
    private const val HURTS = 2
    /** The [order] of those that take nothing. */
    private const val PLAIN = 1

    // ogw fix 9
    /** Whether activating [use] costs life: a part of its cost, or symbols of its mana cost ([ManaUse.Ability.lifeFor]). */
    private fun takesLife(snap: Snapshot, use: ManaUse.Ability): Boolean =
        use.lifeFor != null || (Legality.instance(snap, use.source, use.ability)?.ability as? Ability.Activated)?.cost?.parts.orEmpty().any { it is CostPart.PayLife }

    /** Whether [use]'s ability deals damage or makes a player lose life as it resolves. */
    private fun hurts(snap: Snapshot, use: ManaUse.Ability): Boolean = (Legality.instance(snap, use.source, use.ability)?.ability as? Ability.Activated)?.instructions?.steps.orEmpty()
        .any { (it as? Step.Do)?.effect.let { e -> e is Effect.DealDamage || e is Effect.LoseLife } }

    private fun order(snap: Snapshot, use: ManaUse.Ability): Int {
        val ability = Legality.instance(snap, use.source, use.ability)?.ability as? Ability.Activated ?: return PLAIN
        val parts = ability.cost.parts
        return when {
            parts.any { it is CostPart.Sacrifice || it is CostPart.Exile || it is CostPart.PutOnBottomOfLibrary || it is CostPart.PutIntoGraveyard || it is CostPart.ReturnToHand || it is CostPart.Discard } -> TAKES_AWAY
            parts.any { it is CostPart.Mana } -> COSTS_MANA
            !Mana.isSimple(ability) && ability.instructions.steps.any { (it as? Step.Do)?.effect.let { e -> e is Effect.DealDamage || e is Effect.LoseLife } } -> HURTS
            parts.any { it is CostPart.PayLife } -> 0
            else -> PLAIN
        }
    }

    /** The mana ability of a payment activated next, its own mana cost paid with [spent] (pool mana by index) and [life] for the symbols at those places. */
    private class Next(val use: ManaUse.Ability, val continuation: Continuation.Announcing?, val spent: List<Int>, val life: Set<Int> = emptySet())

    /** A mana ability's activation made ready: its choices answered from [ManaUse.Ability] (CR 602.2b), [owns] the mana it asks, empty when it asks none, with what may be
     * paid instead after the first ([Plan.waysToPay]), and [spending] the mana that takes; [life]: the places in its whole cost of the symbols life pays, which [owns] leave out. */
    private class Readied(val continuation: Continuation.Announcing?, val owns: List<ManaCost> = emptyList(), val spending: Mana.Spending? = null, val life: Set<Int> = emptySet())

    /** [use] readied to be activated now, the [nth] of those activated before any of them is paid for. Refused when its choices aren't answered. */
    private fun readied(recorder: Recorder, player: PlayerId, use: ManaUse.Ability, begun: arcanum.api.AbilityLabel?, nth: Int = 0): Readied {
        val snap = recorder.snapshot()
        val inst = Legality.instance(snap, use.source, use.ability) ?: refuse("${use.source} has no ability ${use.ability.key}")
        val ability = inst.ability as? Ability.Activated ?: refuse("Not an activated ability")
        if (!Legality.isManaAbility(ability)) refuse("Only mana abilities can be activated while paying (CR 605.3a)")
        if (!Mana.canActivate(snap, player, use.source, inst)) refuse("${use.source} can't be activated for mana now")
        if (Legality.manaUsesLeft(snap, use.source, inst, begun) <= 0) refuse("${use.source} can't be activated for mana again")
        // ogw fixes: one an effect makes cost mana is paid for as any other (CR 601.2f, 602.2b)
        if (use.lifeFor == null && Mana.isSimple(ability) && use.answers.isEmpty() && Mana.activationMana(snap, player, use.source, inst, null) == null &&
            // ogw sweep: nor one whose mana the order of its replacements decides (CR 616.1)
            Mana.yieldsEach(snap, player, use.source, ability, arcanum.engine.query.GrantedMemory.names(snap.state, use.source, inst.origin)).size == 1) return Readied(null)
        val id = "m${recorder.state.nextTimestamp()}${if (nth > 0) "+$nth" else ""}.${use.source}"
        var c = Continuation.Announcing(player, arcanum.engine.decision.Announced.Ability(use.source, use.ability, ability), arcanum.engine.decision.AnnounceStage.Modes,
            arcanum.engine.decision.Choices(item = id))
        val queue = use.answers.toMutableList()
        while (true) {
            val plan = Plan(recorder.state, c, every = false)
            val q = plan.next() ?: return if (use.lifeFor == null) Readied(c) else refuse("${use.source}'s mana ability costs no mana life could pay")
            plan.blocker(q)?.let { refuse(it) }
            if (q is Question.Pay) {
                val life = use.lifeFor?.let { Mana.placesOf(q.cost, it) ?: refuse("${use.source}'s mana ability doesn't cost $it") }.orEmpty()
                val owns = plan.waysToPay.mapNotNull { way -> (use.lifeFor?.let { Mana.placesOf(way, it) ?: return@mapNotNull null }.orEmpty()).let { Mana.without(way, it) } }
                return Readied(c, if (life.isNotEmpty() && owns.any { it.symbols.isEmpty() }) emptyList() else owns, plan.spending, life)
            }
            val answer = next(queue, q) ?: Answers.automatic(plan, q, recorder.prefs) ?: (q as? Question.ManaColor)?.let { _ -> use.color?.let { Answer.ColorChoice(it) } }
                // ogw fixes: no colour said where colorless is offered: colorless (CR 106.1b)
                ?: Answer.Colorless.takeIf { (q as? Question.ManaColor)?.colorless == true }
                ?: refuse("Say what ${use.source}'s mana ability asks: ${q.kind}")
            c = c.copy(choices = Answers.apply(plan, q, answer))
        }
    }

    /** The next of a mana ability's given answers, when it is what [q] asks. */
    private fun next(queue: MutableList<Answer>, q: Question): Answer? {
        val head = queue.firstOrNull() ?: return null
        val fits = when (q) {
            is Question.Objects -> head is Answer.Objects
            is Question.Announce -> head is Answer.Number
            is Question.ManaColor -> head is Answer.ColorChoice || head is Answer.Colorless && q.colorless
            is Question.ManaColors -> head is Answer.Colors
            is Question.Modes -> head is Answer.Modes
            is Question.OneOf -> head is Answer.Option
            is Question.CounterPick -> head is Answer.Option
            is Question.Player -> head is Answer.Player
            is Question.CostChoice -> head is Answer.SubtypeChoice || head is Answer.Objects
            else -> false
        }
        return if (fits) queue.removeAt(0) else null
    }

    /** cr 08: untaps [id] to pay a cost: not one that can't become untapped (CR 118.3), and one with a stun counter loses a stun counter
     * instead and stays tapped, the cost paid all the same (CR 122.1d, 118.11). */
    private fun payUntap(act: Act, id: ObjectId) {
        if (Costs.cantUntap(act.recorder.snapshot(), id)) refuse("$id can't become untapped")
        Actions.tap(act, listOf(id), tapped = false)
    }

    // ogw fix 14
    /** Activates the mana ability [use] says while paying (CR 605.3a), its own mana cost paid with the pool mana [spent] gives for it; refused when it gives none or it can't be activated. [begun]: as in [activateAll].
     * Returns [funds] as they are after it. */
    fun playForMana(act: Act, player: PlayerId, use: ManaUse.Ability, funds: List<Int>, begun: arcanum.api.AbilityLabel?, spent: (List<ManaCost>, Mana.Spending) -> List<Int>?): List<Int> {
        val ready = readied(act.recorder, player, use, begun)
        val own = ready.owns.takeIf { it.isNotEmpty() }?.let { spent(it, ready.spending!!) ?: refuse("Nothing pays the mana of ${use.source}'s ability (CR 601.2g)") }.orEmpty()
        return activateForMana(act, player, Next(use, ready.continuation, own, ready.life), funds)
    }

    /** Activates [next] while paying (CR 605.3a): pays its cost and adds its mana. Returns [funds] as they are after it. */
    private fun activateForMana(act: Act, player: PlayerId, next: Next, funds: List<Int>): List<Int> {
        val pool = act.recorder.state.player(player).manaPool
        val left = pool.filterIndexed { i, _ -> i !in next.spent }
        val after = activated(act, player, next, funds)
        // a triggered mana ability had some of the pool paid: which of it isn't told apart
        return act.recorder.state.player(player).manaPool.let { now -> if (now.take(left.size) == left) after else now.indices.toList() }
    }

    private fun activated(act: Act, player: PlayerId, next: Next, funds: List<Int>): List<Int> {
        val recorder = act.recorder
        val use = next.use
        val before = recorder.state.player(player).manaPool.size
        if (next.continuation != null) {
            val spent = next.spent
            pay(act, next.continuation, spent.map { ManaUse.Pool(it) } + next.life.map { ManaUse.Life(it) }, nested = true, triggered = use.triggered, order = use.answers.filterIsInstance<Answer.Replacement>())
            val kept = funds.filter { it !in spent }.map { i -> i - spent.count { it < i } }
            return kept + ((before - spent.size) until recorder.state.player(player).manaPool.size)
        }
        val snap = recorder.snapshot()
        val inst = Legality.instance(snap, use.source, use.ability) ?: refuse("${use.source} has no ability ${use.ability.key}")
        val ability = inst.ability as Ability.Activated
        val yields = Mana.yields(snap, player, use.source, ability, arcanum.engine.query.GrantedMemory.names(snap.state, use.source, inst.origin))
        // No colour said is colorless, where that is one of the types it can make (CR 106.1b)
        yields.filter { it.choice }.forEach { y -> if (use.color !in y.colors) refuse("Choose a colour it can make") }
        act.underway++
        ability.cost.parts.forEach { part ->
            when (part) {
                CostPart.TapSelf -> recorder.record(Changes.tap(recorder.state, use.source, meanings = listOf(Meaning.ManaAdded)))
                CostPart.UntapSelf -> payUntap(act, use.source)
                // znr chunk 07b: not a permanent that can't be sacrificed or an effect bars from the cost (CR 701.21a, 602.2b, 605.1a)
                is CostPart.Sacrifice -> if (Costs.sacrificeBarred(snap, player, use.source, castOrActivate = true, manaAbility = true)) refuse("${use.source} can't be sacrificed")
                    else Actions.move(act, Cause(player, use.source, key = "cost:${use.source}"),
                    listOf(PlannedMove(use.source, Zone.Graveyard, meanings = listOf(Meaning.Sacrificed))))
                is CostPart.PayLife -> snap.evaluator(player, self = use.source).value(part.amount).let { n ->
                    // mh3, dmu fixes: not by a player who can't lose life or can't pay life to activate it (CR 119.8, 119.4)
                    if (n > 0 && (Actions.cantLoseLife(act, player) || Mana.lifeBarred(snap.view, player, manaAbility = true))) refuse("Can't pay life (CR 119.4)")
                    Actions.payLife(act, Cause(player, use.source, key = "cost:${use.source}"), player, n)
                }
                else -> refuse("Not a simple mana ability")
            }
        }
        // snc fixes: the source as it produces the mana, before its costs are paid (CR 106.3, 605.3b: it resolves at once)
        val then = Mana.sourceThen(snap, use.source)
        addMana(recorder, player, yields.flatMap { Mana.units(it, use.color, use.source, then) })
        recorder.record(Change.Happened(GameEvent.Activated(player, use.source, inst.origin.key, manaAbility = true, label = ability.label)))
        countActivation(recorder, use.source, inst.origin, loyalty = false)
        activatedNow(act)
        arcanum.engine.trigger.Triggers.resolveManaTriggers(act, use.triggered)
        return funds + (before until recorder.state.player(player).manaPool.size)
    }

    private fun addMana(recorder: Recorder, player: PlayerId, units: List<ManaUnit>) {
        if (units.isEmpty()) return
        val pool = recorder.state.player(player).manaPool
        recorder.record(Changes.manaPool(recorder.state, player, pool + units, listOf(Meaning.ManaAdded)))
    }

    // ---- Other cost parts (CR 601.2h, 118)

    /** Who pays a cost (D19): the player, with the spell's or ability's source; no Stack item, so no own replacements. */
    private fun costCause(plan: Plan) = Cause(plan.player, plan.sourceId, key = "cost:${plan.itemId}")

    /** emn: what one part of an event of the payment moves, and the names it binds them by. */
    private class Moving(val ids: List<ObjectId>, val preBind: String?, val postBind: String?)

    /** Pays [parts], which are one event ([Costs.events]): one part, or several sacrifices or exiles one instruction names together. */
    /** What the costs of [plan] read [snap] with. */
    private fun costEvaluator(snap: Snapshot, plan: Plan): arcanum.engine.query.Evaluator =
        // hob: a permission's cost reads the spell as the affected object, as the plan does
        // cr 73, CR 601.2f, 719.3b: and as what it is cast as, a prototyped one with its own mana value
        plan.asItIsCast(snap).evaluator(plan.player, self = plan.sourceId, names = plan.names, stackItem = plan.item).let { e ->
            if (plan.isSpell) e.with(e.ctx.copy(affected = plan.itemId)) else e
        }

    // cr 71
    /** CR 601.2g, 601.2h, 118.3: the mana abilities of a payment come before the rest of the cost, which is paid as the game is then: refuses it when what was
     * chosen for a part doesn't fit it any more (a crew's total power, a creature to sacrifice that is none now). What has gone is refused as its part is paid. */
    private fun stillChosen(act: Act, plan: Plan) {
        val parts = plan.total.parts.mapNotNull { kp -> (Costs.objectsOf(kp.part) as? CostObjects.Choose)?.takeIf { !Costs.takesTapped(kp.part) }?.let { kp to it } }.ifEmpty { return }
        val eval by lazy { costEvaluator(act.recorder.snapshot(), plan) }
        parts.forEach { (kp, choose) ->
            val ids = (plan.choices.names[Plan.OBJECTS + kp.key] as? NamedValue.Objects)?.ids.orEmpty().ifEmpty { return@forEach }
            if (ids.any { act.recorder.state.obj(it) == null }) return@forEach
            ids.firstOrNull { !eval.matches(choose.filter, it) }?.let { refuse("$it can't pay that cost any more") }
            choose.total?.let { total ->
                val sum = ids.sumOf { eval.property(total.property, it) }
                val least = eval.value(total.atLeast)
                if (sum < least || total.exactly && sum != least)
                    refuse("Their total ${arcanum.engine.decision.Texts.property(total.property)} must be ${if (total.exactly) "exactly" else "at least"} $least")
            }
        }
    }

    private fun payParts(act: Act, plan: Plan, parts: List<KeyedPart>, bound: MutableMap<String, NamedValue>, snapshots: MutableList<ObjectSnapshot>) {
        val kp = parts.first()
        val recorder = act.recorder
        val cause = costCause(plan)
        val player = plan.player
        val s = recorder.state
        val snap = recorder.snapshot()
        val eval = costEvaluator(snap, plan)
        fun objects(what: CostObjects, of: KeyedPart = kp): List<ObjectId> = when (what) {
            CostObjects.Self -> listOf(plan.sourceId)
            // aer sweep: CR 118.3, 400.7
            is CostObjects.These -> if (Costs.namesNothing(of.part, eval)) refuse("There is nothing to ${Costs.describe(of.part).lowercase()}") else eval.objects(what.objects)
            is CostObjects.Choose -> (plan.choices.names[Plan.OBJECTS + of.key] as? NamedValue.Objects)?.ids?.also { ids ->
                // cr 37, CR 601.2g, h: one chosen untapped, to be tapped by paying the mana, is tapped by now
                if (Costs.takesTapped(of.part)) ids.forEach { if (s.obj(it)?.tapped != true) refuse("Tap ${snap.view[it]?.characteristics?.name} for this payment: only a tapped permanent pays the rest of the cost") }
            } ?: refuse("Nothing chosen for ${Costs.describe(of.part)}")
        }
        fun check(ids: List<ObjectId>, zone: Zone?) = ids.forEach { id ->
            // emn sweep, CR 109.1, 707.10a: a copy of a spell is a spell on the Stack too, though no card
            if (zone == Zone.Stack && s.stackItems[id]?.kind is arcanum.engine.state.StackItemKind.SpellCopy) return@forEach
            val o = s.obj(id) ?: refuse("$id is gone")
            if (zone != null && o.zone != zone) refuse("$id isn't in $zone")
        }
        fun moveAll(moving: List<Moving>, to: Zone, meanings: List<Meaning>, position: Changes.Position? = null): List<List<ObjectId>> {
            val ids = moving.flatMap { it.ids }
            if (moving.size > 1 && ids.toSet().size < ids.size) refuse("One object can't pay for two parts of the cost (CR 601.2h)")
            ids.forEach { snap.snapshot(it)?.let { lki -> snapshots += lki } }
            // One event through the pipeline (CR 614): where each goes may be replaced (unearth's exile, madness); each
            // keeps what was seen of it as it left (CR 608.2h)
            val moved = Actions.move(act, cause, ids.map { PlannedMove(it, to, position, meanings = meanings) })
            val after = moving.map { m -> m.ids.flatMap { moved.all(it) } }
            moving.forEachIndexed { i, m ->
                m.preBind?.let { bound[it] = NamedValue.Objects(m.ids) }
                m.postBind?.let { bound[it] = moved.named(m.ids) }
            }
            return after
        }
        fun move(ids: List<ObjectId>, to: Zone, meanings: List<Meaning>, preBind: String?, postBind: String?, position: Changes.Position? = null): List<ObjectId> =
            moveAll(listOf(Moving(ids, preBind, postBind)), to, meanings, position).single()
        when (val part = kp.part) {
            // tla: a waterbend cost is paid with the mana (Costs.total)
            is CostPart.Waterbend -> Unit
            // CR 302.6, 602.5a: checked when activating; {T} taps the source
            CostPart.TapSelf -> {
                if (s.obj(plan.sourceId)?.tapped != false) refuse("It's already tapped")
                // Tapped for mana (CR 106.12): what "whenever … is tapped for mana" looks for
                recorder.record(Changes.tap(s, plan.sourceId, meanings = if (plan.isManaAbility) listOf(Meaning.ManaAdded) else emptyList()))
            }
            CostPart.UntapSelf -> {
                if (s.obj(plan.sourceId)?.tapped != true) refuse("It isn't tapped")
                payUntap(act, plan.sourceId)
            }
            is CostPart.TapObjects -> {
                val ids = objects(part.what)
                check(ids, Zone.Battlefield)
                // msh: tapped to pay a keyword's cost ("becomes tapped to pay a teamwork cost", CR 702.194a)
                val paidFor = plan.costKeyword(kp.key)?.let { listOf(Meaning.PaidFor(it)) }.orEmpty() +
                    // dft: tapped for a Vehicle's crew or a Mount's saddle ability: it crewed or saddled that permanent (CR 702.122b, 702.171c)
                    listOfNotNull(plan.keyword()?.takeIf { it is Keyword.Crew || it is Keyword.Saddle }?.let { Meaning.PaidFor(it.kind, source = plan.sourceId) }) +
                    // tmt: tapped for a Vehicle's crew ability: they crewed it (CR 702.122b)
                    listOfNotNull(Meaning.Crewed(plan.sourceId).takeIf { plan.keyword() is Keyword.Crew })
                recorder.tapsTogether { ids.forEach { if (recorder.state.obj(it)?.tapped != false) refuse("$it is tapped"); recorder.record(Changes.tap(recorder.state, it, meanings = paidFor)) } }
                part.bind?.let { bound[it] = NamedValue.Objects(ids) }
            }
            // snc: "Untap two tapped creatures you control"
            is CostPart.UntapObjects -> {
                val ids = objects(part.what)
                check(ids, Zone.Battlefield)
                recorder.tapsTogether { ids.forEach { if (recorder.state.obj(it)?.tapped != true) refuse("$it isn't tapped"); payUntap(act, it) } }
            }
            is CostPart.Sacrifice -> {
                val moving = parts.map { p -> (p.part as CostPart.Sacrifice).let { Moving(objects(it.what, p), it.preBind, it.postBind) } }
                val ids = moving.flatMap { it.ids }
                check(ids, Zone.Battlefield)
                // trk chunk 08: CR 701.21a, 118.3: a permanent that can't be sacrificed can't pay the cost
                // znr chunk 07b: nor one an effect bars from this cost (CR 601.2h, 602.2b)
                ids.firstOrNull { id -> Costs.sacrificeBarred(snap, player, id, !plan.isSpecialAction, plan.isManaAbility) }?.let { refuse("$it can't be sacrificed") }
                moveAll(moving, Zone.Graveyard, listOf(Meaning.Sacrificed))
            }
            is CostPart.Discard -> {
                // bro sweep: "Discard a card at random" (CR 701.9b): the host picks among the cards in the hand the cost could discard
                val ids = if (!part.random) objects(part.what) else {
                    val choose = part.what as? CostObjects.Choose ?: refuse("A random discard picks among cards")
                    val among = s.cardsIn(Zone.Hand, player).filter { eval.matches(choose.filter, it) }
                    val n = choose.count?.let { eval.value(it) } ?: among.size
                    if (among.size < n) refuse("Not enough cards in hand to discard $n at random")
                    act.randomObjects(player, plan.sourceId, among, n)
                }
                check(ids, Zone.Hand)
                // CR 702.29c: discarding the card to pay a cycling (or typecycling) cost is cycling it
                val cycled = part.what == CostObjects.Self && plan.keyword().let { it is Keyword.Cycling || it is Keyword.Typecycling }
                // dft: the X of a cycling {X} cost, for "When you cycle this card, … X …" (CR 107.3a)
                val costX = plan.item.announced["X"]?.takeIf { cycled }?.let { Meaning.CostX(it) }
                // iko: counted per name for "if you've cycled a card named X N or more times this game" (CR 702.29c)
                val cycledNames = if (!cycled) emptyList() else ids.flatMap { id -> eval.characteristics(id)?.name?.split(" // ").orEmpty() }
                move(ids, Zone.Graveyard, listOf(Meaning.Discarded) + listOfNotNull(Meaning.Cycled.takeIf { cycled }, costX), part.preBind, part.postBind)
                cycledNames.forEach { name ->
                    val key = arcanum.engine.query.Evaluator.cycledKey(name)
                    val before = recorder.state.ledgers[player]?.get(key) ?: 0
                    recorder.record(Change.Ledger(player, key, before, before + 1))
                }
            }
            is CostPart.Exile -> {
                val moving = parts.map { p -> (p.part as CostPart.Exile).let { exile ->
                    val ids = objects(exile.what, p)
                    // lci: craft's materials come from the battlefield and/or the graveyard (CR 702.167a)
                    if (exile.alsoFrom.isEmpty()) check(ids, exile.from)
                    else ids.forEach { id -> if ((s.obj(id) ?: refuse("$id is gone")).zone !in exile.alsoFrom + exile.from) refuse("$id isn't in ${exile.from}") }
                    Moving(ids, exile.preBind, exile.postBind)
                } }
                // lci: exiled to pay a craft ability's cost ("exiled … while you're activating a craft ability", CR 702.167a)
                val paidFor = listOfNotNull(plan.keyword()?.takeIf { it is Keyword.Craft }?.let { Meaning.PaidFor(it.kind, source = plan.sourceId) })
                moveAll(moving, Zone.Exile, paidFor).forEachIndexed { i, after -> (parts[i].part as CostPart.Exile).remember?.let {
                    // lci: several exile parts kept under one key add up ("a Dinosaur, a Merfolk, …" of craft)
                    val kept = NamedValue.Objects((bound[it] as? NamedValue.Objects)?.ids.orEmpty() + after)
                    bound[it] = kept
                    // ecl: kept by the permanent the spell becomes (CR 607.2a, 400.7d)
                    bound[REMEMBERED + it] = kept
                    // mkm: an activated ability's cost exiles cards "exiled with" its source: kept as the source's memory as the cost is paid
                    // (CR 607.2a; "Collect evidence 6: …" then "cast a spell from among cards exiled with it")
                    if (!plan.isSpell) recorder.state.obj(plan.sourceId)?.let { source ->
                        val own = arcanum.engine.query.GrantedMemory.ownKey(plan.names, it)
                        val before = source.linked[own]
                        val linked = NamedValue.Objects(((before as? NamedValue.Objects)?.ids.orEmpty() + after).distinct())
                        if (linked != before) recorder.record(Change.Memory(plan.sourceId, own, before, linked))
                    }
                } }
            }
            is CostPart.PutOnBottomOfLibrary -> {
                val ids = objects(part.what)
                check(ids, part.from)
                // CR 401.4: cards put on the bottom at once are arranged by their owner (first: topmost of them)
                val ordered = if (ids.size > 1) act.order(player, plan.sourceId, ids, "Order on the bottom, first on top") else ids
                move(ordered, Zone.Library, emptyList(), part.preBind, part.postBind, Changes.Position.Bottom)
            }
            is CostPart.PutIntoGraveyard -> {
                val chosen = objects(part.what)
                check(chosen, part.from)
                // CR 406.4: a card face down in exile is picked at random from its pile, and shown only as the cost is paid
                val ids = (part.what as? CostObjects.Choose)?.takeIf { part.from == Zone.Exile }
                    ?.let { choose -> act.fromPiles(player, plan.sourceId, chosen, s.cardsIn(Zone.Exile, null).filter { eval.matches(choose.filter, it) }) } ?: chosen
                move(ids, Zone.Graveyard, emptyList(), part.preBind, part.postBind)
            }
            is CostPart.ReturnToHand -> {
                val ids = objects(part.what)
                check(ids, Zone.Battlefield)
                move(ids, Zone.Hand, listOf(Meaning.ReturnedToHand), part.preBind, part.postBind)
            }
            is CostPart.Reveal -> {
                val ids = objects(part.what)
                recorder.record(Change.Happened(GameEvent.Revealed(player, ids)))
                part.bind?.let { bound[it] = NamedValue.Objects(ids) }
                keepRevealed(bound, ids)
                // cr 69, CR 702.57b: a forecast card for longer than that
                if ((plan.ability as? Ability.Activated)?.label == arcanum.api.AbilityLabel.Forecast) ids.filter { recorder.state.obj(it)?.zone == Zone.Hand }.forEach { id ->
                    arcanum.engine.state.ObjectStatus.ForecastRevealed.let { arcanum.engine.change.Changes.status(recorder.state, id, it.key, it) }?.let(recorder::record)
                }
            }
            is CostPart.PayLife -> {
                // CR 119.4: a player can pay life only up to their life total
                val n = eval.value(part.amount)
                if (n > 0 && s.player(player).life < n) refuse("Not enough life to pay $n") // cr 05: 0 life can always be paid (CR 118.3b, 119.4b)
                if (n > 0 && Actions.cantLoseLife(act, player)) refuse("Can't pay life (CR 119.8)") // mh3
                if (n > 0 && plan.lifeBarred) refuse("Can't pay life to cast spells or activate this ability (CR 119.4)") // dmu fixes
                if (n > 0) Actions.payLife(act, cause, player, n)
            }
            is CostPart.PayEnergy -> {
                val n = eval.value(part.amount)
                if (s.player(player).counters(CounterKind.Energy) < n) refuse("Not enough energy")
                if (n > 0) recorder.record(Changes.counters(s, TargetRef.Player(player), CounterKind.Energy, -n, listOf(Meaning.Paid)))
            }
            is CostPart.RemoveCounters -> {
                val n = eval.value(part.amount)
                // znr chunk 05: the number removed, for "that much" (CR 601.2h); the counters of no one kind are counted as the payer picked them
                part.bind?.let { b ->
                    val removed = if (plan.picksCounters(part)) (plan.counterProgress(kp.key, part) as? CounterCosts.Progress.Done)?.removals?.sumOf { it.third } ?: 0
                        else n * objects(part.from).size
                    bound[b] = NamedValue.Number(removed)
                }
                // mh3 sweep: of no one kind, the counters the payer picked, of any kinds (CR 118.3); gtc, aer fixes: "remove N counters from among
                // …": as many from each of the chosen objects as the payer picked
                if (plan.picksCounters(part)) {
                    val done = plan.counterProgress(kp.key, part) as? CounterCosts.Progress.Done ?: refuse("Choose the counters to remove")
                    done.removals.forEach { (id, kind, count) ->
                        if (recorder.state.obj(id) == null) refuse("$id is gone")
                        recorder.record(Changes.counters(recorder.state, TargetRef.Object(id), kind, -count, listOf(Meaning.Paid)))
                    }
                    return
                }
                objects(part.from).forEach { id ->
                    val o = recorder.state.obj(id) ?: refuse("$id is gone")
                    val kind = part.kind!!
                    if (o.counters(kind) < n) refuse("Not enough counters on $id")
                    recorder.record(Changes.counters(recorder.state, TargetRef.Object(id), kind, -n, listOf(Meaning.Paid)))
                }
            }
            // msh: "Get five poison counters" (ward, CR 122.1)
            is CostPart.GetCounters -> {
                // hou sweep: a player who can't get the counters can't pay with them ("Players can't get counters", CR 118.3)
                if (eval.value(part.amount) > 0 && !Actions.canPutCounters(act, cause, TargetRef.Player(player), part.kind)) refuse("You can't get counters")
                Actions.putCounters(act, cause, TargetRef.Player(player), part.kind, eval.value(part.amount), listOf(Meaning.Paid))
            }
            is CostPart.PutCounters -> {
                val n = eval.value(part.amount)
                // hou chunk 06: a cost that puts counters where they can't be put can't be paid ("Counters can't be put on artifacts, creatures,
                // enchantments, or lands", CR 118.3, 122.1)
                objects(part.on).forEach { id -> if (n > 0 && !Actions.canPutCounters(act, cause, TargetRef.Object(id), part.kind)) refuse("Counters can't be put on $id") }
                // CR 122.6, 614.1a: counters put as a cost are put on it: replacements that change counters being put apply
                objects(part.on).forEach { id -> Actions.putCounters(act, cause, TargetRef.Object(id), part.kind, n, listOf(Meaning.Paid)) }
            }
            is CostPart.Loyalty -> {
                // CR 606.4, 606.6: put or remove loyalty counters; a negative cost needs that many
                // mh2: "cost an additional [+1]" (CR 606.4, 601.2f)
                val n = eval.value(part.amount) + additionalLoyalty(plan)
                val o = s.obj(plan.sourceId) ?: refuse("It's gone")
                if (n < 0 && o.counters(CounterKind.Loyalty) < -n) refuse("Not enough loyalty")
                // hou sweep: a planeswalker loyalty counters can't be put on (it is a creature too) can't pay a cost that puts them (CR 118.3, 606.4)
                if (n > 0 && !Actions.canPutCounters(act, cause, TargetRef.Object(plan.sourceId), CounterKind.Loyalty)) refuse("Counters can't be put on it")
                if (n > 0) Actions.putCounters(act, cause, TargetRef.Object(plan.sourceId), CounterKind.Loyalty, n, listOf(Meaning.Paid))
                else if (n < 0) recorder.record(Changes.counters(s, TargetRef.Object(plan.sourceId), CounterKind.Loyalty, n, listOf(Meaning.Paid)))
            }
            is CostPart.Mill -> {
                val n = eval.value(part.count).coerceAtLeast(0) // cr 30, CR 107.1b
                if (s.cardsIn(Zone.Library, player).size < n) refuse("Not enough cards to mill")
                // cr 39, CR 701.17a, 614.1a: milling as any other: what replaces it applies ("they mill twice that many cards instead")
                Actions.mill(act, cause, player, n).keys.forEach { id -> snap.snapshot(id)?.let { snapshots += it } }
            }
            // Reminder text the definition can't express: left to the players (P4)
            is CostPart.Manual, is CostPart.Repeated -> Unit
            // mkm fix: the secret choice the source keeps is revealed: no longer marked secret
            is CostPart.RevealChoice -> {
                val o = recorder.state.obj(plan.sourceId) ?: refuse("It's gone")
                val own = arcanum.engine.query.GrantedMemory.ownKey(plan.names, part.key)
                if (o.linked[own] == null) refuse("Nothing was chosen")
                val key = arcanum.engine.state.Secrets.markerKey(own)
                o.linked[key]?.let { recorder.record(Change.Memory(o.id, key, it, null)) }
            }
            // blb: the chosen player is recorded with the spell's facts as it becomes cast (CR 702.174a)
            is CostPart.ChoosePlayer -> Unit
            // ecl: CR 701.68a: N -1/-1 counters on the chosen creature you control; it is "the blighted creature" (701.68c)
            is CostPart.Action if part.action is arcanum.api.KeywordAction.Blight -> {
                val ids = objects(CostObjects.Choose(ObjectFilter.Any, count = arcanum.api.Value.Fixed(1)))
                check(ids, Zone.Battlefield)
                val n = eval.value((part.action as arcanum.api.KeywordAction.Blight).count)
                // hou fixes 5: nothing is blighted where the counters can't be put (CR 118.3, 701.68b), as the cost is paid: mana paid before may have changed that
                ids.forEach { id -> if (n > 0 && !Actions.canPutCounters(act, cause, TargetRef.Object(id), CounterKind.PowerToughness(-1, -1))) refuse("Counters can't be put on $id") }
                ids.forEach { id -> Actions.putCounters(act, cause, TargetRef.Object(id), CounterKind.PowerToughness(-1, -1), n, listOf(Meaning.Paid)) }
                part.bind?.let { bound[it] = NamedValue.Objects(ids) }
                recorder.record(Change.Happened(GameEvent.KeywordActionDone(arcanum.api.KeywordActionKind.Blight, player, ids)))
            }
            // ecl: a choice made with the costs ("choose a creature type and behold two creatures of that type"): asked by the plan
            is CostPart.Choose -> Unit
            // CR 701.43a, b: exerting the source (or what the cost names) is always possible on the battlefield; another keyword
            // action as a cost is done as the action, its source as "this"
            is CostPart.Action if part.action !is arcanum.api.KeywordAction.Behold -> {
                // cr 64, CR 701.3d, 601.2h: what an Equipment gave the ability for is that Equipment, which must still be there to be unattached
                val scope = arcanum.engine.resolution.Scope(act, cause, plan.names, null, granter = eval.objects(arcanum.api.Objects.Granter).firstOrNull())
                if (!Costs.canPerform(act.state, eval, part.action)) refuse("Can't ${Costs.describe(part).lowercase()} any more")
                arcanum.engine.resolution.Effects.perform(scope, arcanum.api.Effect.Action(part.action, part.bind))
                part.bind?.let { b -> scope.names[b]?.let { bound[b] = it } }
            }
            is CostPart.Action -> {
                // CR 701.4a: a card from the hand is revealed; a permanent is only chosen
                val ids = objects(CostObjects.Choose(ObjectFilter.Any, count = arcanum.api.Value.Fixed(1)))
                val revealed = ids.filter { s.obj(it)?.zone == Zone.Hand }
                if (revealed.isNotEmpty()) recorder.record(Change.Happened(GameEvent.Revealed(player, revealed)))
                keepRevealed(bound, revealed)
                part.bind?.let { bound[it] = NamedValue.Objects(ids) }
                recorder.record(Change.Happened(GameEvent.KeywordActionDone(arcanum.api.KeywordActionKind.Behold, player, ids)))
            }
            is CostPart.OneOf -> refuse("Choose which cost to pay first")
            is CostPart.Mana, CostPart.ItsManaCost, is CostPart.ItsManaCostLess, is CostPart.ManaCostOf -> Unit
        }
    }

    // ---- Finishing

    /** neo: the values inside the [arcanum.api.Value.AsCast] values in [instructions], wherever they are nested (found in its JSON form: a
     * value can sit in any effect, mechanic or filter). */
    private fun asCastValues(instructions: arcanum.api.Instructions): List<arcanum.api.Value> {
        val json = kotlinx.serialization.json.Json.encodeToJsonElement(arcanum.api.Instructions.serializer(), instructions)
        val found = mutableListOf<arcanum.api.Value>()
        fun walk(e: kotlinx.serialization.json.JsonElement) {
            when (e) {
                is kotlinx.serialization.json.JsonArray -> e.forEach(::walk)
                is kotlinx.serialization.json.JsonObject -> {
                    val type = (e["type"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                    if (type == "value-as-cast") e["value"]?.let { found += kotlinx.serialization.json.Json.decodeFromJsonElement(arcanum.api.Value.serializer(), it) }
                    e.values.forEach(::walk)
                }
                else -> Unit
            }
        }
        walk(json)
        return found.distinct()
    }

    /** The [arcanum.api.Condition.AsCast] conditions in [c], wherever they are nested. */
    private fun asCastIn(c: arcanum.api.Condition): List<arcanum.api.Condition> = when (c) {
        is arcanum.api.Condition.AsCast -> listOf(c.condition)
        is arcanum.api.Condition.And -> c.all.flatMap(::asCastIn)
        is arcanum.api.Condition.Or -> c.any.flatMap(::asCastIn)
        is arcanum.api.Condition.Not -> asCastIn(c.condition)
        else -> emptyList()
    }

    /** rna chunk 04: the [arcanum.api.Condition.AsCast] conditions of the spell's triggered and static abilities ("When this Aura enters, if
     * you cast it during your main phase"): answered as it's cast like its instructions' (CR 601.2i), for the permanent it becomes, which
     * reads them from that spell (CR 400.7d). rna fixes 2: an ability the spell or the permanent is granted asks them too (CR 400.7a, b;
     * "Creatures you control have \"When this creature enters, if you cast it during your main phase, ...\""), so they are the ones
     * of every card in the game, in any zone, wherever they sit in it ([arcanum.api.FaceDefinition.asCastConditions], worked out once per
     * face): any card that could grant one, now or before the permanent's ability asks. No layer run: the spell's view isn't needed. */
    private fun permanentAsCastConditions(s: arcanum.engine.state.GameState): List<arcanum.api.Condition> =
        s.objects.values.flatMap { o -> o.definition.faces.flatMap { it.asCastConditions } }.distinct()

    /** The [arcanum.api.Condition.AsCast] conditions in [instructions], wherever they are nested (woe, otj). */
    private fun asCastConditions(instructions: arcanum.api.Instructions): List<arcanum.api.Condition> {
        fun of(c: arcanum.api.Condition): List<arcanum.api.Condition> = asCastIn(c)
        fun of(steps: List<arcanum.api.Step>): List<arcanum.api.Condition> = steps.flatMap { step ->
            when (step) {
                is arcanum.api.Step.If -> of(step.condition) + of(step.then) + of(step.otherwise)
                is arcanum.api.Step.May -> of(step.steps)
                is arcanum.api.Step.ForEach -> of(step.steps)
                is arcanum.api.Step.Repeat -> of(step.steps)
                is arcanum.api.Step.RepeatWhile -> of(step.condition) + of(step.steps)
                is arcanum.api.Step.Simultaneously -> of(step.steps)
                is arcanum.api.Step.Pay -> of(step.steps)
                else -> emptyList()
            }
        }
        return of(instructions.steps) + instructions.modes?.options.orEmpty().flatMap { asCastConditions(it.instructions) } +
            instructions.spliced.flatMap { asCastConditions(it) }
    }

    private fun spentByKind(spent: List<ManaUnit>): List<ManaSpent> = (Color.all + listOf<Color?>(null)).mapNotNull { c ->
        spent.count { it.color == c }.takeIf { it > 0 }?.let { ManaSpent(c, it) }
    }

    private fun finishSpell(
        recorder: Recorder, plan: Plan, names: Bindings, snapshots: List<ObjectSnapshot>, own: List<ManaUnit>,
        paidWith: Map<ManaPaymentWay, List<ObjectId>>, assisted: Assisted?,
    ): Progress {
        // reaudit cr 27, CR 702.132a, 106.6, 601.2h: the mana an assisting player paid is spent to cast the spell too; what it does is by who spent it
        val by = assisted?.spent.orEmpty().map { it to assisted!!.player } + own.map { it to plan.player }
        val spent = by.map { it.first }
        val s = recorder.state
        val id = plan.itemId
        val o = s.objOrThrow(id)
        // trk: CR 601.2i: the spell is cast now; counted before the "as cast" conditions, so "the first spell you've cast this game" sees 1.
        // akh: counted by the name or names it has as it is cast, for "you've cast another spell named Approach of the Second Sun this game"
        // (CR 201.2). The name is read before the count changes: the view is usually still the payment's then, not a layer run of its own
        val castKey = arcanum.engine.query.Evaluator.castKey(
            recorder.snapshot().evaluator(plan.player, self = id, names = names, stackItem = plan.item).characteristics(id)?.name)
        val castBefore = s.ledgers[plan.player]?.get(castKey) ?: 0
        recorder.record(Change.Ledger(plan.player, castKey, castBefore, castBefore + 1))
        // woe, otj: CR 601.2i: "if you controlled a Faerie as you cast this spell", "if you controlled a Mount as you cast this spell" are
        // answered now, once, with the spell's choices
        val asCast = (asCastConditions(plan.instructions) + permanentAsCastConditions(s)).distinct().let { conditions ->
            if (conditions.isEmpty()) emptyList()
            else recorder.snapshot().evaluator(plan.player, self = id, names = names, stackItem = plan.item).let { e -> conditions.filter { e.holds(it) } }
        }
        // neo: CR 601.2i: "for each modified creature you controlled as you cast this spell" is counted now, once
        val counted = asCastValues(plan.instructions).let { values ->
            if (values.isEmpty()) emptyList()
            else recorder.snapshot().evaluator(plan.player, self = id, names = names, stackItem = plan.item).let { e ->
                values.map { arcanum.engine.state.CountedAsCast(it, e.value(it)) } }
        }
        val facts = o.castOrNone.copy(
            castFrom = plan.castFrom,
            castBy = CastFacts.castBy(plan.player, o.owner),
            heldAsCast = asCast,
            countedAsCast = counted,
            x = plan.choices.announced["X"],
            manaSpent = spentByKind(spent),
            manaSources = spent.mapNotNull { it.source },
            manaSourcesThen = spent.filter { it.source != null }.map { it.sourceThen },
            manaSourceColors = CastFacts.sourceColors(spent.map { it.color }, spent.filter { it.source != null }.map { it.color }),
            paid = paidCosts(plan),
            alternative = alternativePaid(plan),
            // cr 15, CR 719.3b: prototyped whatever cost was paid for it
            prototypedAsWell = plan.prototyped && alternativePaid(plan)?.keyword != Keyword.Prototype.Kind,
            withoutPayingManaCost = plan.permission?.first?.withoutPaying == true || plan.alternative?.second?.withoutPaying == true,
            modesChosen = (o.castOrNone.modesChosen + plan.choices.modes).distinct(),
            paidWith = Bindings(paidWith.map { (way, ids) -> way.toString() to NamedValue.Objects(ids) as NamedValue }.toMap()),
            paidWithThen = paidWith[ManaPaymentWay.ExileFromGraveyard].orEmpty().mapNotNull { arcanum.engine.query.Lki.find(s, it) },
            // blb: the opponent chosen for a gift (CR 702.174a)
            chosenPlayer = plan.total.parts.firstNotNullOfOrNull { kp ->
                (plan.choices.names[Plan.PLAYER + kp.key] as? NamedValue.Players)?.ids?.firstOrNull()?.takeIf { kp.part is CostPart.ChoosePlayer }
            },
        )
        arcanum.engine.change.Changes.cast(s, id, facts)?.let(recorder::record)
        // dmu chunk 05: the provisional item's cast facts were only for paying (the card holds them now)
        val shown = plan.spliced.map { it.card }.ifEmpty { null }?.let { cards ->
            Bindings.EMPTY.with(REVEALED_FOR_COST, NamedValue.Objects((names[REVEALED_FOR_COST] as? NamedValue.Objects)?.ids.orEmpty() + cards)) }
        val item = plan.item.copy(names = plan.item.names.with(names).let { if (shown == null) it else it.with(shown) }, snapshots = plan.item.snapshots + snapshots,
            divided = plan.item.divided + plan.wholeShares(), timestamp = s.nextTimestamp(), cast = null)
        // CR 702.47a: the spliced cards are revealed (and stay so until the spell leaves the Stack, CR 701.20a: [REVEALED_FOR_COST])
        if (plan.spliced.isNotEmpty()) recorder.record(Change.Happened(GameEvent.Revealed(plan.player, plan.spliced.map { it.card })))
        // CR 601.2i: the spell becomes cast; cr 68, CR 611.2f: with what an effect gives the next spell, so its "when you cast this spell" abilities
        // (storm, cascade) trigger
        NextSpells.useUp(recorder, id)
        recorder.record(Change.StackItemAdded(item, null, listOf(Meaning.Cast)), targeting = plan.snap)
        arcanum.engine.prepare.Prepare.onCast(recorder, id) // fra: CR 723.3c
        // CR 700.14: each player's own mana counts for them, an assisting player's too
        spentOnSpells(recorder, plan.player, own.size)
        assisted?.let { spentOnSpells(recorder, it.player, it.spent.size) }
        // CR 702.127a: an aftermath half cast from a graveyard is exiled whatever let it be cast from there
        val aftermath = plan.castFrom == Zone.Graveyard && o.definition.faces.getOrNull(plan.way.face)?.abilities.orEmpty().any { it == Keyword.Aftermath }
        if (aftermath) recorder.record(Changes.effect(recorder.state) { t -> leavesStackTo(id, plan.player, arcanum.api.Destination(Zone.Exile), null, t, s.turn.number) })
        plan.permission?.first?.let { permission ->
            permission.then?.takeIf { !aftermath }?.let { then ->
                recorder.record(Changes.effect(recorder.state) { t -> leavesStackTo(id, plan.player, then, permission.thenInsteadOf, t, s.turn.number) })
            }
            if (permission.perTurn != null) countPermission(recorder, plan)
            permission.total?.let { total -> usePermission(recorder, plan, total) }
            // blb: what the permission gives a spell cast with it ("that creature enters with a finality counter", CR 400.7d)
            if (permission.spellGets.isNotEmpty()) recorder.record(Changes.effect(recorder.state) { t ->
                val next = (id as? ObjectId.Card)?.next()
                EffectObject(EffectId("permission:$id"), permission.spellGets, affects = null, locked = listOfNotNull(id, next), source = null,
                    controller = plan.player, timestamp = t, createdTurn = s.turn.number, duration = Duration.Indefinitely,
                    names = Bindings(mapOf(arcanum.engine.resolution.Effects.FOLLOWS_SPELL to NamedValue.Objects(listOfNotNull(id, next)))))
            })
        }
        // cr 19, CR 611.3d: a keyword a static ability gave that let the spell be cast for its cost stays with it and the permanent it becomes
        val kept = plan.alternative?.let { (inst, _) -> KeptGrants.asCast(recorder, plan.snap, id, inst, plan.player) } == true
        // eoe: cast for a warp cost another object gave the card in hand (Tannuk, CR 702.185a): the spell keeps warp, so the permanent it
        // becomes is exiled at the beginning of the next end step and may be cast later
        plan.alternative?.let { (inst, m) ->
            if (m.keyword != Keyword.Warp.Kind) return@let
            if (kept || recorder.snapshot().view[id]?.characteristics?.hasKeyword(Keyword.Warp.Kind) == true) return@let
            recorder.record(Changes.effect(recorder.state) { t ->
                val next = (id as? ObjectId.Card)?.next()
                EffectObject(EffectId("warp:$id"), listOf(Mechanic.GainAbilities(listOf(Keyword.Warp(m.cost)))),
                    affects = arcanum.api.Affected.Objects(Objects.Self), locked = listOfNotNull(id, next), source = id,
                    controller = plan.player, timestamp = t, createdTurn = s.turn.number, duration = Duration.Indefinitely)
            })
        }
        // dsk gaps: a granted alternative cost with a limit each turn is used once more
        plan.alternative?.let { (inst, m) ->
            val origin = inst.origin as? AbilityOrigin.FromAbility ?: return@let
            if (m.perTurn == null) return@let
            val source = recorder.state.obj(origin.source) ?: return@let
            recorder.record(arcanum.engine.change.Changes.uses(recorder.state, source.id, source.uses.copy(
                activations = Legality.counted(source.uses.activations, Legality.alternativeKey(origin), recorder.state.turn.number))))
        }
        // CR 106.6a: mana that gives the spell something
        by.filter { (unit, _) -> unit.spellGets.isNotEmpty() }
            .filter { (unit, player) -> unit.spellGetsIf?.let { recorder.snapshot().evaluator(player, self = unit.source).matches(it, id) } ?: true }
            .forEachIndexed { i, (unit, player) ->
            recorder.record(Changes.effect(recorder.state) { t ->
                // the permanent a creature spell becomes keeps what the mana gave it (CR 106.6a, "it gains haste")
                EffectObject(EffectId("mana:$id:$i"), unit.spellGets, affects = null, locked = listOfNotNull(id, (id as? ObjectId.Card)?.next()), source = unit.source,
                    controller = player, timestamp = t, createdTurn = s.turn.number, duration = unit.spellGetsUntil ?: Duration.Indefinitely,
                    text = unit.words.joinToString(" ").ifEmpty { null })
            })
        }
        // CR 106.6, 603.7a: mana that creates a delayed trigger "when that mana is spent": one trigger for each such mana, with the
        // spell as its event object (an ability on the Stack above the spell, CR 603.3)
        by.filter { (unit, _) -> unit.whenSpent != null }.map { (unit, player) ->
            arcanum.engine.decision.WaitingTrigger(player, Ability.Triggered(arcanum.api.Trigger.On(emptyList()), unit.whenSpent!!,
                text = unit.words.firstOrNull { it.startsWith("When") }), null, unit.source,
                event = arcanum.engine.state.TriggerEvent(objects = listOf(arcanum.engine.state.RoleObjects(arcanum.api.EventRole.Object, listOf(id)))))
        }.let { arcanum.engine.trigger.Triggers.addWaiting(recorder, it) }
        // CR 608.2g: no player receives priority after a spell cast while another resolves
        if (!plan.byEffect) Casting.keepPriority(recorder, plan.player)
        return Progress.Done
    }

    /** CR 700.14: the mana [player] spent to cast spells this turn, counted in the engine's bookkeeping (the previous turn's
     * count replaced), and the [GameEvent.SpentOnSpells] event "whenever you expend N" triggers on. */
    private fun spentOnSpells(recorder: Recorder, player: PlayerId, amount: Int) {
        if (amount <= 0) return
        val s = recorder.state
        val counted = s.spent[player]
        val before = counted?.takeIf { it.turn == s.turn.number }?.amount ?: 0
        recorder.record(Change.SpentCounted(player, counted, arcanum.engine.state.SpentOnSpells(s.turn.number, before + amount)))
        recorder.record(Change.Happened(GameEvent.SpentOnSpells(player, before, before + amount)))
    }


    /** The effect object [leavesStackTo] makes for [spell]. */
    internal fun leavesStackId(spell: ObjectId) = EffectId("cast:$spell")

    /** "If it would leave the Stack, put it [then] instead" (flashback, CR 702.34a): an effect object on the spell. */
    private fun leavesStackTo(spell: ObjectId, player: PlayerId, then: arcanum.api.Destination, insteadOf: Zone?, timestamp: Long, turn: Int) =
        EffectObject(
            id = leavesStackId(spell),
            mechanics = listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound(SPELL)), from = Zone.Stack, to = insteadOf),
                modify = listOf(Modification.ChangeDestination(then)),
            )),
            affects = null, source = spell, controller = player, timestamp = timestamp, createdTurn = turn,
            duration = Duration.AsLongAs(Condition.ObjectMatches(Objects.Bound(SPELL), ObjectFilter.InZone(Zone.Stack))),
            names = Bindings.EMPTY.with(SPELL, NamedValue.Objects(listOf(spell))),
        )

    /** Optional and additional costs paid, with how often (CR 702.33, D22, D44). */
    private fun paidCosts(plan: Plan): List<PaidCost> = plan.additionalCosts.mapNotNull { (inst, m) ->
        val times = when {
            m.optional -> plan.optionalTimes(inst) ?: 0
            m.times != null -> plan.timesOf(m)
            else -> 1
        }
        if (times <= 0) null
        else paidCost(inst, m, times)
    }

    /** The alternative cost the spell was cast for (CR 118.9): its keyword, or [PaidCost.WITHOUT_KEYWORD]. cr 15: prototype is none
     * (CR 702.160a), so a prototyped spell cast for a permission's or effect's own cost (escape, madness) has that one; it stands for the
     * prototype's mana cost when nothing else was paid. */
    private fun alternativePaid(plan: Plan): PaidCost? {
        (plan.choices.names[Casting.FACE_DOWN] as? NamedValue.Option)?.let { return PaidCost(Casting.keywordKind(it.option), 1) }
        val announced = plan.alternative?.let { (inst, m) -> PaidCost(m.keyword, 1, instance = instanceOf(inst, m.keyword)) }
        if (announced != null && announced.keyword != Keyword.Prototype.Kind) return announced
        val (permission, origin) = plan.permission ?: return announced
        if (permission.cost == null && !permission.withoutPaying) return announced
        // cr 02: cast by an effect for a keyword's cost (madness, CR 702.35a-b)
        if (plan.byEffect) permission.viaAlternative?.let { return PaidCost(it, 1) }
        // cr 15, CR 702.138b: a permission from a keyword (flashback, escape) names that keyword, also one the card had only where it was cast from
        (plan.c.what as? arcanum.engine.decision.Announced.Spell)?.permissionKeyword?.let { return PaidCost(it, 1) }
        val root = (origin as? AbilityOrigin.Expansion)?.root
        val keyword = root?.let { r -> recorderKeyword(plan, r) }
        return PaidCost(keyword, 1)
    }

    private fun recorderKeyword(plan: Plan, root: AbilityOrigin) =
        plan.snap.view[plan.itemId]?.characteristics?.abilities?.firstOrNull { it.origin == root }?.let { (it.ability as? Keyword)?.kind }

    /** mom: a spell cast with a permission limited to [total] spells in all uses one up; the effect that grants it keeps the count (and its
     * other mechanics). */
    private fun usePermission(recorder: Recorder, plan: Plan, total: Int) {
        val effect = plan.way.permission?.effect?.let { recorder.state.effects[it] } ?: return
        recorder.record(Change.EffectUpdated(effect, effect.copy(usesLeft = (effect.usesLeft ?: total) - 1)))
    }

    private fun countPermission(recorder: Recorder, plan: Plan) {
        countPermissionUse(recorder, plan.way.permission ?: return)
    }

    /** One use of a "once each turn" permission (CR 601.2, 305.1: casting or playing a land with it). */
    internal fun countPermissionUse(recorder: Recorder, p: arcanum.engine.input.Permission) {
        val source = p.source?.let { recorder.state.obj(it)?.id } ?: return
        val key = Legality.PERMISSION_PREFIX + (p.ability?.key ?: p.effect?.value ?: "")
        val o = recorder.state.objOrThrow(source)
        recorder.record(arcanum.engine.change.Changes.uses(recorder.state, source, o.uses.copy(activations = Legality.counted(o.uses.activations, key, recorder.state.turn.number))))
    }

    /** The loyalty counters a loyalty ability [plan]'s player activates costs besides its own ("cost an additional [+1] to activate", CR 606.5). */
    private fun additionalLoyalty(plan: Plan): Int = plan.snap.view.players[plan.player]?.mechanics.orEmpty()
        .sumOf { (it.mechanic as? arcanum.api.Mechanic.AdditionalLoyaltyCost)?.amount ?: 0 }

    private fun finishAbility(recorder: Recorder, plan: Plan, names: Bindings, snapshots: List<ObjectSnapshot>, spent: List<ManaUnit>): Progress {
        val s = recorder.state
        val origin = plan.origin!!
        // fra: a loyalty ability's cost, for "if you removed two or more loyalty counters to activate it"; cr 63, CR 606.5: with what else it costs
        val loyaltyCost = (plan.ability as? Ability.Activated)?.cost?.parts.orEmpty().filterIsInstance<CostPart.Loyalty>().firstOrNull()?.let { part ->
            plan.snap.evaluator(plan.player, self = plan.sourceId, names = plan.names.with(names), stackItem = plan.item).value(part.amount) + additionalLoyalty(plan)
        }
        // snc: the mana spent to activate it, for "If mana from a Treasure was spent to activate this ability" (CR 602.2b, 106.3)
        val manaFacts = if (spent.isEmpty()) null else CastFacts(manaSpent = spentByKind(spent), manaSources = spent.mapNotNull { it.source },
            manaSourcesThen = spent.filter { it.source != null }.map { it.sourceThen }, manaSourceColors = CastFacts.sourceColors(spent.map { it.color }, spent.filter { it.source != null }.map { it.color }))
        val item = plan.item.copy(names = plan.item.names.with(names), snapshots = plan.item.snapshots + snapshots,
            divided = plan.item.divided + plan.wholeShares(), timestamp = s.nextTimestamp(), cast = manaFacts)
        recorder.record(Change.StackItemAdded(item, s.stack.size, listOf(Meaning.Activated)), targeting = plan.snap)
        // woe chunk 08: "{2}, {T}: Choose one that hasn't been chosen —": the modes this object has chosen (CR 700.2)
        if ((plan.ability as? Ability.Activated)?.instructions?.modes?.onlyUnchosen == true && plan.choices.modes.isNotEmpty())
            recorder.state.obj(plan.sourceId)?.let { o ->
                arcanum.engine.change.Changes.cast(recorder.state, o.id, o.castOrNone.copy(modesChosen = (o.castOrNone.modesChosen + plan.choices.modes).distinct()))
                    ?.let { recorder.record(it) }
            }
        // znr chunk 05: "{1}: Choose one that hasn't been chosen this turn —": the modes this object chose this turn (CR 700.2)
        if ((plan.ability as? Ability.Activated)?.instructions?.modes?.onlyUnchosenThisTurn == true && plan.choices.modes.isNotEmpty())
            recorder.state.obj(plan.sourceId)?.let { o ->
                val turn = recorder.state.turn.number
                recorder.record(arcanum.engine.change.Changes.uses(recorder.state, o.id, o.uses.copy(modeTurns = o.uses.modeTurns.filter { it.turn == turn } +
                    plan.choices.modes.distinct().map { arcanum.engine.state.TurnCount(it.toString(), turn, 1) })))
            }
        // otj chunk 06: the ability is on the Stack with its targets when it becomes activated (CR 602.2b, 601.2i), so "an ability that
        // targets a creature or player" reads them
        recorder.record(Change.Happened(GameEvent.Activated(plan.player, plan.sourceId, origin.key, manaAbility = false, loyalty = loyaltyCost,
            keyword = plan.keyword()?.kind?.id, item = plan.item.id, label = (plan.ability as? Ability.Activated)?.label)))
        val loyalty = (plan.ability as? Ability.Activated)?.cost?.parts.orEmpty().any { it is CostPart.Loyalty }
        countActivation(recorder, plan.sourceId, origin, loyalty)
        Casting.keepPriority(recorder, plan.player)
        return Progress.Done
    }

    /** Counts a use of [origin] on [source] this turn (CR 602.5b, 606.3, D41), when the source is still there. */
    private fun countActivation(recorder: Recorder, source: ObjectId, origin: AbilityOrigin, loyalty: Boolean) {
        val o = recorder.state.obj(source) ?: return
        val turn = recorder.state.turn.number
        var counts = Legality.counted(o.uses.activations, origin.key, turn)
        if (loyalty) counts = Legality.counted(counts, Legality.LOYALTY_KEY, turn)
        recorder.record(arcanum.engine.change.Changes.uses(recorder.state, source, o.uses.copy(activations = counts)))
    }

    /**
     * CR 605.3b: a mana ability resolves at once. What else it does ("Each opponent gains 1 life", "you may …", mana added only
     * if something holds) happens in the order written, as resolution steps would (CR 608.2c); what that asks stops the
     * activation, which is redone with the answers so far (D29). The triggered mana abilities follow all of it (CR 605.4a).
     */
    private fun finishManaAbility(outer: Act, plan: Plan, costBound: Bindings, nested: Boolean, triggered: List<Color?>, order: List<Answer.Replacement>): Progress {
        val recorder = outer.recorder
        val ability = plan.ability as Ability.Activated
        val snap = recorder.snapshot()
        // mh3 fixes: the objects its choice steps chose with the activation, bound before the mana is counted from them (CR 605.3b)
        val choiceSteps = Plan.manaChoices(ability)
        // CR 106.12b: what a replacement changes is all the mana the ability makes, what it adds under a condition too: put together first
        val replacements = Mana.tapReplacements(snap, plan.player, plan.sourceId, ability, before = plan.snap)
        outer.producing = replacements?.let { arcanum.engine.action.Producing(plan.sourceId) }
        val chosenFor = choiceSteps.fold(costBound) { b, (i, step) ->
            val chosen = plan.choices.names[Plan.OBJECTS + Plan.MANA_CHOICE + i] as? NamedValue.Objects ?: return@fold b
            b.with(step.bind, chosen)
        }
        // cr 59, CR 608.2c: its instructions are followed in the order written: what is added before the first of them that does something else ([Mana.actsAt]) is worked
        // out from the game as the costs left it, what comes later from what those before it did
        val steps = ability.instructions.steps
        val acts = Mana.actsAt(steps)
        // dtk fixes 5: a number named for the mana is found once, before the mana is made (CR 107.3i, 608.2h)
        val numbers = steps.let { all -> all.take(minOf(acts, all.indexOfLast { (it as? Step.Do)?.effect is Effect.AddMana } + 1)) }.filterIsInstance<Step.BindValue>()
        val bound = numbers.fold(chosenFor) { b, step ->
            b.with(step.bind, NamedValue.Number(snap.evaluator(plan.player, self = plan.sourceId, names = plan.names.with(b)).value(step.value)))
        }
        // ecl: "Add one mana of any color. This creature becomes that color": the colour chosen for the mana is what its
        // choice step binds, so that step isn't asked again (CR 605.3b: the ability resolves as a whole)
        var names = plan.names.with(bound)
        val answered = mutableSetOf<String>()
        steps.forEachIndexed { i, step ->
            val add = (step as? Step.Do)?.effect as? Effect.AddMana ?: return@forEachIndexed
            val colors = (plan.choices.names[Plan.COLOR + i] as? NamedValue.Colors)?.colors.orEmpty()
            if (colors.isEmpty()) return@forEachIndexed
            (add.mana.kind as? arcanum.api.ManaKind.Choose)?.colors.orEmpty().filterIsInstance<arcanum.api.ColorRef.Chosen>().forEach { ref ->
                names = names.with(ref.name, NamedValue.Colors(colors))
                answered += ref.name
            }
        }
        val chosenSteps = choiceSteps.map { it.second }.toSet()
        /** Adds the mana of the step [i], [add], read from [now] with [known]; false when its colours weren't all chosen as it was activated: they are asked as it is made. */
        fun adds(i: Int, step: Step, add: Effect.AddMana, now: Snapshot, known: Bindings): Boolean {
            // cr 75, CR 106.4: mana others get is added as its instruction is followed
            if (!Mana.addsToActivator(step)) return false
            val colors = (plan.choices.names[Plan.COLOR + i] as? NamedValue.Colors)?.colors.orEmpty()
            val one = ability.copy(instructions = ability.instructions.copy(steps = listOf(Mana.withChosenColors(ability, step))))
            // CR 608.2h: what a sacrificed or discarded object could produce is read as it last existed, before paying
            val yields = if (add.mana.kind is arcanum.api.ManaKind.AsCouldProduce) Mana.produced(plan.snap, plan.player, plan.sourceId, one, plan.manaNames())
                // one chunk 09: with the objects the cost bound ("an amount of {R} equal to the sacrificed artifact's mana value", CR 608.2h)
                // thb chunk 07a: and with the colour chosen for it under its choice step's name ("equal to your devotion to that color", CR 605.3b)
                else Mana.produced(now, plan.player, plan.sourceId, one, if (colors.size != 1) known else
                    steps.filterIsInstance<Step.Choose>().filter { it.choice is arcanum.api.Choice.Color }
                        .fold(known) { b, s -> b.with(s.bind, NamedValue.Colors(colors)) })
            val combination = (add.mana.kind as? arcanum.api.ManaKind.Choose)?.combination == true
            if (now !== snap && yields.any { it.choice } && (if (combination) colors.size < yields.sumOf { it.choices }
                else plan.choices.names[Plan.COLOR + i] == null || yields.any { y -> y.choice && colors.firstOrNull() !in y.colors })) return false
            // In any combination of colours: one mana of each colour chosen
            // snc fixes: the source as it produces the mana (CR 106.3)
            val then = Mana.sourceThen(plan.snap, plan.sourceId)
            val units = if (combination && colors.size > 1) yields.flatMap { y -> colors.take(y.amount).flatMap { Mana.units(y.copy(amount = 1), it, plan.sourceId, then) } }
                // no colour: colorless was chosen, or there was no choice ([Mana.units])
                else yields.flatMap { y -> Mana.units(y, colors.firstOrNull(), plan.sourceId, then) }
            if (outer.producing?.add(plan.sourceId, plan.player, units) != true) addMana(recorder, plan.player, units)
            return true
        }
        steps.take(acts).forEachIndexed { i, step -> ((step as? Step.Do)?.effect as? Effect.AddMana)?.let { adds(i, step, it, snap, plan.names.with(bound)) } }
        recorder.record(Change.Happened(GameEvent.Activated(plan.player, plan.sourceId, plan.origin!!.key, manaAbility = true,
            label = (plan.ability as? Ability.Activated)?.label)))
        countActivation(recorder, plan.sourceId, plan.origin, loyalty = false)
        if (!nested) Casting.keepPriority(recorder, plan.player)
        val rest = steps.withIndex().filterNot { (i, it) ->
            (i < acts && Mana.addsToActivator(it)) || (it is Step.Choose && it.choice is arcanum.api.Choice.Color && it.bind in answered) ||
                (it is Step.Choose && it in chosenSteps) || it in numbers
        }
        if (rest.isNotEmpty()) {
            // What it asks is asked of its player (inside a payment, the payment's), the activation (or the payment) redone with the answer (D29)
            val cause = arcanum.engine.action.Cause(plan.player, plan.sourceId, key = "mana:${plan.sourceId}:${recorder.state.nextTimestamp()}")
            val scope = arcanum.engine.resolution.Scope(outer, cause, names, null)
            val next = mutableListOf<Step>()
            fun follow() { arcanum.engine.resolution.Steps.run(scope, next.toList()); next.clear() }
            rest.forEach { (i, step) ->
                val add = (step as? Step.Do)?.effect as? Effect.AddMana ?: run { next += step; return@forEach }
                follow()
                if (!adds(i, step, add, recorder.snapshot(), scope.names)) next += step
            }
            follow()
        }
        outer.producing?.let { made ->
            outer.producing = null
            var asked = 0
            made.units.forEach { (player, units) -> addMana(recorder, player, replacements!!.of(units) { effects ->
                // ogw sweep, CR 616.1: which applies first decides the type of the mana: said already in a payment, else asked (the payment redone with the answer, D29)
                (order.getOrNull(asked++) ?: outer.ask { id -> Decision.ChooseReplacement(id, plan.player, plan.sourceId, effects.mapIndexed { i, e -> ReplacementOption(i, e.source, e.text) }) } as Answer.Replacement)
                    .index.also { require(it in effects.indices) { "No replacement $it" } }
            }) }
        }
        arcanum.engine.trigger.Triggers.resolveManaTriggers(outer, triggered)
        return Progress.Done
    }

    /**
     * CR 116.1, 116.2: a special action doesn't use the Stack: its steps run at once through the step runner, as a resolution's do, and
     * what they ask stops the payment like anything else asked while paying ([Paying]). "This" is the object it was taken from, also
     * after a step has moved it ("It becomes a plotted card", CR 702.170a). CR 116.3: its player has priority afterward.
     */
    private fun finishSpecialAction(act: Act, plan: Plan, bound: Bindings, begun: Pair<ObjectId, Bindings>?): Progress {
        val recorder = act.recorder
        countActivation(recorder, plan.sourceId, plan.origin!!, loyalty = false)
        // cr 73: [begun]: what its first step, done before it was paid, left: the card exiled ([Plan.exiledFirst]) and the names
        specialSteps(act, plan, (begun?.second ?: plan.names).with(bound), begun?.first ?: plan.sourceId, { if (begun == null) it else it.drop(1) })
        Casting.keepPriority(recorder, plan.player)
        return Progress.Done
    }

    /** Follows [which] steps of the special action [plan] pays for, from [source]: that object after them, and their names. */
    private fun specialSteps(act: Act, plan: Plan, names: Bindings, source: ObjectId, which: (List<arcanum.api.Step>) -> List<arcanum.api.Step>): Pair<ObjectId, Bindings> {
        var self = source
        var now = names
        which((plan.ability as Ability.SpecialAction).instructions.steps).forEach { step ->
            val scope = arcanum.engine.resolution.Scope(act, costCause(plan).copy(source = self), now, null)
            arcanum.engine.resolution.Steps.run(scope, step)
            now = scope.names
            if (act.recorder.state.obj(self) == null) self = (self as? ObjectId.Card)?.next() ?: self
        }
        return self to now
    }

    // cr 73
    /** The board as it is in [state] with what [plan] proposes on the Stack; also once the source of a special action has left the zone it was taken in ([Plan.exiledFirst]). */
    private fun boardNow(state: arcanum.engine.state.GameState, plan: Plan): Snapshot =
        if (!plan.isSpecialAction || state.obj(plan.sourceId) != null) Plan(state, plan.c).snap
        else Snapshot(state.deepCopy().also { s -> s._stackItems[plan.itemId] = plan.item; s._stack.add(plan.itemId) })

    /** The name the flashback-like replacement uses for the spell. */
    const val SPELL = "spell"
}
