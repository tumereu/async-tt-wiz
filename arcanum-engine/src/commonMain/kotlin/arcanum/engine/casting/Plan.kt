package arcanum.engine.casting

import arcanum.engine.state.castOrNone
import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Cost
import arcanum.api.CostChange
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaSymbol
import arcanum.api.ManaKind
import arcanum.api.ManaPaymentWay
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.decision.AnnounceStage
import arcanum.engine.decision.Announced
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.decision.ManaUse
import arcanum.engine.decision.ModeOption
import arcanum.engine.input.CastWay
import arcanum.engine.mana.Mana
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Bindings
import arcanum.engine.state.GameState
import arcanum.engine.state.ManaUnit
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityInstance
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.givenBy
import arcanum.engine.view.AppliedMechanic
import arcanum.engine.view.Layers
import arcanum.engine.view.keywordOf
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a cast or activation asks next (CR 601.2b–h), in rules order. */
internal sealed interface Question {
    val stage: AnnounceStage

    /**
     * The question's name in its decision id. Written out, not the class's name: a shrunk Android build names a nested
     * class "Question$Pay" where the JVM says "Pay", and a device and a server must make the same decision ids.
     */
    val kind: String get() = when (this) {
        is Modes -> "Modes"
        is OptionalCost -> "OptionalCost"
        is Splice -> "Splice"
        is SpliceOrder -> "SpliceOrder"
        is Announce -> "Announce"
        is Target -> "Target"
        is Divide -> "Divide"
        is OneOf -> "OneOf"
        is Objects -> "Objects"
        is ManaColor -> "ManaColor"
        is ManaColors -> "ManaColors"
        is Player -> "Player"
        is CostChoice -> "CostChoice"
        is CounterPick -> "CounterPick"
        is Pay -> "Pay"
        is Assist -> "Assist"
        is AssistAmount -> "AssistAmount"
        is AssistPay -> "AssistPay"
    }

    /** [splice]: the card spliced onto the spell whose text has these modes (CR 702.47b), the spell itself for a fused one's right half (CR 702.102d); null for its own. */
    data class Modes(val modes: arcanum.api.Modes, val splice: ObjectId? = null) : Question { override val stage get() = AnnounceStage.Modes }
    data class OptionalCost(val key: String, val mechanic: Mechanic.AdditionalCost) : Question { override val stage get() = AnnounceStage.Modes }
    /** Whether to splice [splice] onto the spell (CR 702.47a). */
    data class Splice(val key: String, val splice: Plan.Spliceable) : Question { override val stage get() = AnnounceStage.Modes }
    /** The order in which the effects of [cards], all those spliced onto the spell, happen (CR 702.47b). */
    data class SpliceOrder(val cards: List<ObjectId>) : Question { override val stage get() = AnnounceStage.Modes }
    data class Announce(val name: String, val min: Int) : Question { override val stage get() = AnnounceStage.Announce }
    /** [chooser]: the player who chooses these targets when not the controller ([arcanum.api.TargetSlot.chosenBy], CR 601.2c). */
    data class Target(val slot: SlotOf, val forPlayer: PlayerId?, val options: List<TargetRef>, val min: Int, val max: Int?,
                      val chooser: PlayerId? = null) : Question {
        override val stage get() = AnnounceStage.Targets
    }
    data class Divide(val key: String, val amount: Int, val among: List<TargetRef>) : Question { override val stage get() = AnnounceStage.Divide }
    data class OneOf(val key: String, val part: CostPart.OneOf, val labels: List<String>) : Question { override val stage get() = AnnounceStage.Costs }
    data class Objects(val key: String, val choice: Costs.ObjectChoice) : Question { override val stage get() = AnnounceStage.Costs }
    /** A colour among [among] for a mana ability's mana; [colorless]: colourless too ("any type … could produce", CR 106.7). */
    data class ManaColor(val key: String, val among: List<Color>, val colorless: Boolean = false) : Question { override val stage get() = AnnounceStage.Costs }
    /** war chunk 04: the [count] different colours of "two mana of different colors" among [among], chosen at once (CR 106.1a). */
    data class ManaColors(val key: String, val among: List<Color>, val count: Int) : Question { override val stage get() = AnnounceStage.Costs }
    /** blb: a player chosen as a cost ("you may choose an opponent", gift, CR 702.174a). */
    /** rvr: also the player who chooses a target of an opponent's choice ([stage] Targets, CR 601.2c). */
    data class Player(val key: String, val among: List<PlayerId>, override val stage: AnnounceStage = AnnounceStage.Costs) : Question
    /** ecl: a creature type chosen as part of the cost ("you may choose a creature type and behold two creatures of that type", CR 601.2f);
     * grn fixes: also one announced before the targets that depend on it ([arcanum.api.Instructions.announcedChoices], [stage] Targets,
     * CR 601.2c). */
    data class CostChoice(val key: String, val part: CostPart.Choose, override val stage: AnnounceStage = AnnounceStage.Costs) : Question
    /** mh3 sweep: the next counter a "remove N counters" cost whose payer picks them takes, among [labels] ([CounterCosts], CR 118.3). */
    data class CounterPick(val key: String, val labels: List<String>) : Question { override val stage get() = AnnounceStage.Costs }
    data class Pay(val cost: ManaCost) : Question { override val stage get() = AnnounceStage.Mana }
    /** Assist (CR 702.132a): the caster may choose another player among [among] to help pay. */
    data class Assist(val among: List<PlayerId>) : Question { override val stage get() = AnnounceStage.Costs }
    /** Assist: how much of the [max] generic mana [player] pays. */
    data class AssistAmount(val player: PlayerId, val max: Int) : Question { override val stage get() = AnnounceStage.Costs }
    /** Assist: [player] pays [cost], generic mana of the spell's total cost. */
    data class AssistPay(val player: PlayerId, val cost: ManaCost) : Question { override val stage get() = AnnounceStage.Mana }
}

/**
 * A cast or activation worked out from its continuation (CR 601.2, 602.2): the spell's or ability's instructions, its
 * Stack item as chosen so far (put on a copy of the state, so filters that ask about "this spell" see it), its total
 * cost, and the next question. Recomputed on every call, so answers are read against the same question that was asked.
 */
internal class Plan(private val base: GameState, val c: Continuation.Announcing, every: Boolean? = null, private val paid: Boolean = false) {
    // jou fixes 3
    /** Whether this only pays for something else: its answers come with that payment. */
    private val within = every == false

    /** The game this is worked out on, without its Stack item. */
    val start: GameState get() = base

    /** What the mana abilities and other ways to pay this cost's mana may bring where ([Mana.Brought]); nothing once it is [paid]. */
    val broughtByMana: Mana.Brought by lazy { if (paid || within || !paysMana) Mana.Brought.NOTHING else Mana.brought(snap, player, manaWays, !cantSpendMana) }

    private val growing = mutableMapOf<CostPart, Boolean>()

    /** Whether the objects [choice] of [part] may be more by the time the mana is paid ([AfterMana.mayBring]). */
    fun mayGrow(part: CostPart, choice: Costs.ObjectChoice): Boolean = !paid && !within && growing.getOrPut(part) { AfterMana.mayBring(this, part, choice) }

    /** The parts of the total cost whose objects are chosen after the mana is paid (CR 601.2g before 601.2h): those of which the payment may bring more. All others are chosen before. */
    val waiting: List<KeyedPart> by lazy {
        if (paid || within || !paysMana) return@lazy emptyList()
        val may = total.parts.filter { kp -> choices.names[OBJECTS + kp.key] == null && choiceOf(kp)?.let { mayGrow(kp.part, it) } == true }
        // What the cost puts into the graveyard can be delved only when it is chosen before the mana ([delved], CR 702.66a): so it is where the mana isn't there without it
        val first = if (ManaPaymentWay.ExileFromGraveyard !in manaWays) emptyList() else may.filter { toGraveyard(it.part) && lacks(it) == null }
        if (first.isEmpty() || AfterMana.payment(this, waiting = may).uses != null) may else may - first
    }

    /** Whether not every payment of the mana will do: it must leave, or bring, what the rest of the cost takes after it: [waiting], or cards to discard at random that aren't there yet. */
    val needsMana: Boolean by lazy { waiting.isNotEmpty() || total.parts.any(::randomMayGrow) && !sufficeFor(total.parts) }

    /** Whether more cards may be there to discard at random for [kp] by the time the mana is paid. */
    private fun randomMayGrow(kp: KeyedPart): Boolean = randomDiscard(kp)?.let { mayGrow(kp.part, it) } == true

    /** What the part [kp] of the cost may take now, or null when it chooses no objects. */
    fun choiceOf(kp: KeyedPart): Costs.ObjectChoice? =
        Costs.objectChoice(snap, player, if (isSpell) itemId else null, kp.part, eval, tappedByCost)?.let { notUsedByOthers(kp, orTappedPaying(kp.part, it)) }

    /** Why [kp] can't take the objects it asks of those there are now, or null. */
    fun lacks(kp: KeyedPart): String? = if (choices.names[OBJECTS + kp.key] != null) null else choiceOf(kp)?.let(::shortfall)

    /** The question of which objects or counters the part [kp] of the cost takes, or null when it is answered or there is none. */
    fun objectsQuestion(kp: KeyedPart): Question? {
        val part = kp.part
        // mh3 sweep: which counters a "remove N counters" cost of no one kind takes, once its objects are known (CR 118.3); aer fixes: and
        // from which of the chosen objects each of those it takes from among them comes
        if (part is CostPart.RemoveCounters && picksCounters(part))
            (counterProgress(kp.key, part, every && CounterCosts.counted(part.amount)) as? CounterCosts.Progress.Ask)?.let { return Question.CounterPick(kp.key, it.labels) }
        val choice = choiceOf(kp) ?: return null
        return if (choices.names[OBJECTS + kp.key] == null) Question.Objects(kp.key, choice) else null
    }

    /** Whether the total mana cost is worked out from one of the names [written] that a part of the cost binds: in another part, or in what changes what the spell or ability costs. */
    fun manaCostReads(written: List<String>): Boolean {
        val json = kotlinx.serialization.json.Json
        val texts = contributions.asSequence().flatMap { it.cost.parts }.filter { it is CostPart.Mana || it is CostPart.ManaCostOf || it is CostPart.ItsManaCostLess }
                .map { json.encodeToString(CostPart.serializer(), it) } +
            listOfNotNull(ownCostChange, permission?.first?.costChange).asSequence().map { json.encodeToString(CostChange.serializer(), it) } +
            (snap0Abilities().map { it.ability } + grantedByNextSpells()).asSequence().filterIsInstance<Ability.Static>().map { json.encodeToString(Ability.serializer(), it) } +
            listOfNotNull(alternative?.second).asSequence().map { json.encodeToString(Mechanic.serializer(), it) }
        return texts.any { text -> written.any { it in text } }
    }

    /** What pays its mana, whatever the player picks ([Decision.ManaPayment.options]). */
    fun manaOptions(): List<ManaUse> = Mana.options(snap, player, manaToPay, itemId, manaWays, manaAsAnyColor, reserved, xCost = total.hasX, lifeBarred = lifeBarred, manaFrom = manaFrom,
        colorlessCost = total.hasColorless)

    /** The payment Autotap suggests with [reserved] left alone, around the player's picks [pinned] and [exact] and without [removed]. */
    fun suggestion(reserved: Mana.Reserved, pinned: List<ManaUse>, removed: List<ManaUse>, exact: List<ManaUse>): Mana.Suggestion =
        suggested(pinned + owedTaps().orEmpty(), removed, exact) { cost, (pins, without, asGiven) -> Mana.suggestion(snap, player, cost, itemId, manaWays, !cantSpendMana, manaAsAnyColor, reserved, pins, without, asGiven,
            xCost = total.hasX, lifeBarred = lifeBarred, manaFrom = manaFrom, colorlessCost = total.hasColorless, last = payLast) }

    /** Whether a question with a single possible answer is asked too: of a player asked every choice ([GameState.askedEveryChoice]), not for a mana ability
     * that only pays for something (its answers come with the payment). */
    val every: Boolean = every ?: base.asksEvery(c.player)

    /** [every], of [who] instead: a player who chooses a target of it for its controller ([Question.Target.chooser]). */
    fun asksEvery(who: PlayerId): Boolean = if (who == player) every else base.asksEvery(who)

    val player: PlayerId = c.player
    val choices = c.choices
    val isSpell = c.what is Announced.Spell
    val way: CastWay = (c.what as? Announced.Spell)?.way ?: CastWay()

    /** The spell's card on the Stack, or the ability's Stack item id. */
    val itemId: ObjectId = when (val w = c.what) {
        is Announced.Spell -> w.card
        is Announced.Ability -> ObjectId.StackItem(choices.item ?: error("No item id"))
        is Announced.Trigger -> error("Triggers are put on the Stack by the triggers part")
    }

    /** The spell itself, or the object the ability is of. */
    val sourceId: ObjectId = (c.what as? Announced.Ability)?.source ?: itemId
    val ability: Ability? = (c.what as? Announced.Ability)?.ability
    val origin: AbilityOrigin? = (c.what as? Announced.Ability)?.origin
    /** The source when the ability's cost taps it with {T}: a "tap an untapped creature" part of that cost can't choose it (CR 602.2b). */
    val tappedByCost: ObjectId? = sourceId.takeIf { (ability as? Ability.Activated)?.cost?.parts?.contains(CostPart.TapSelf) == true }
    val isManaAbility = ability != null && Legality.isManaAbility(ability)
    // dmu fixes
    /** Whether life can't pay toward this cast's or activation's cost (CR 119.4, 601.2h, 602.2b; [Mana.lifeBarred]). */
    val lifeBarred: Boolean by lazy { Mana.lifeBarred(snap.view, player, isManaAbility) }
    val isSpecialAction = ability is Ability.SpecialAction
    // cr 73
    /** A special action that exiles its source from the top of a library (plot, CR 702.170f): the card is exiled before the mana abilities paying for it: a triggered one
     * (CR 605.1b) may draw or mill what is then the top card. From a hand nothing but its player's own choice takes it. */
    val exiledFirst: Boolean = isSpecialAction && base.obj(sourceId)?.zone == Zone.Library &&
        (((ability as Ability.SpecialAction).instructions.steps.firstOrNull() as? Step.Do)?.effect as? Effect.Move)?.let { it.objects == arcanum.api.Objects.Self && it.to.zone == Zone.Exile } == true
    /** The ability's own cost change: "This ability costs {1} less to activate for each …"; mkm: a disguise cost's "This cost is reduced by
     * {1} for each …" on the special action (CR 118.7). */
    private val ownCostChange: CostChange? get() = (ability as? Ability.Activated)?.rules?.costChange ?: (ability as? Ability.SpecialAction)?.costChange

    /** Before any provisional item: what the card and the board are now. */
    private val plain = Snapshot(base)

    val castFrom: Zone? = choices.from

    /** The alternative cost used: its static ability (looked up on the card on the Stack) and mechanic, or one another
     * object's ability gives the spell (dsk gaps: the spell is one cast from [castFrom], CR 601.2a). */
    val alternative: Pair<AbilityInstance, Mechanic.AlternativeCost>? = if (!isSpell || way.alternative == null) null
        else plain.view[itemId]?.characteristics?.abilities.orEmpty().firstOrNull { it.origin == way.alternative }?.let { inst ->
            (inst.ability as? Ability.Static)?.mechanics?.filterIsInstance<Mechanic.AlternativeCost>()?.firstOrNull()?.let { inst to it }
        } ?: way.alternative?.takeIf { it is AbilityOrigin.FromAbility || it is AbilityOrigin.FromEffect }?.let { origin ->
            Legality.alternativeCosts(plain, itemId, player).firstOrNull { it.first.origin == origin }
        } ?: (c.what as? Announced.Spell)?.alternativeAsCast?.let { m ->
            // tmt: an alternative cost the card had only where it was cast from (granted to cards in a graveyard, CR 601.2a, b)
            AbilityInstance(Ability.Static(listOf(m), affects = arcanum.api.Affected.Objects(arcanum.api.Objects.Self)), way.alternative!!) to m
        }

    /** Cast while another spell or ability resolves (CR 608.2g). */
    val byEffect: Boolean = (c.what as? Announced.Spell)?.byEffect == true

    /** The permission used to cast it from elsewhere than the hand (D41): found by where it was granted; for a spell
     * cast by an effect, the effect's terms. */
    val permission: Pair<Mechanic.MayPlay, AbilityOrigin?>? = if (byEffect) (c.what as Announced.Spell).permitted?.let { it to null }
        else way.permission?.let { p -> (c.what as? Announced.Spell)?.permitted?.let { it to p.ability } ?: permissionMechanic(plain, p) }

    /** trk fixes: when the permission comes from a keyword another object's static ability gives ("each card in your graveyard has beam
     * me up"), that object ([arcanum.api.Objects.Granter] in its cost, CR 702.196b). */
    private val permissionGranter: ObjectId? get() = generateSequence(permission?.second) { (it as? AbilityOrigin.Expansion)?.keyword }
        .firstNotNullOfOrNull { (it as? AbilityOrigin.FromAbility)?.source }

    /**
     * What the other parts of the total cost use, for the mana paid before them (CR 601.2g before 601.2h): what the cost taps (its
     * own {T}, tla, CR 107.5; the creatures it asks) can't also tap for mana; what it moves away may tap for mana first, but can't
     * also be sacrificed for mana; the life it pays comes after a mana ability's damage.
     */
    val reserved: Mana.Reserved get() {
        val tapped = mutableSetOf<ObjectId>()
        val leaving = mutableSetOf<ObjectId>()
        // ogw fixes: what it needs where it is for something else (counters to remove from it, a card to reveal)
        val needed = mutableSetOf<ObjectId>()
        // ogw sweep, CR 116.2: a special action is about its source, which is still there when it's done: the creature turned face up, the card plotted, the door unlocked
        if (isSpecialAction && !exiledFirst) needed += sourceId
        val life = mutableListOf<arcanum.engine.mana.LifeAmount>()
        total.parts.forEach { kp ->
            // cr 64: and the object whose effect gave the ability ("Sacrifice [this Equipment]")
            val chosen = (choices.names[OBJECTS + kp.key] as? NamedValue.Objects)?.ids.orEmpty() +
                ((Costs.objectsOf(kp.part) as? arcanum.api.CostObjects.These)?.objects?.takeIf { it == arcanum.api.Objects.Granter }?.let(eval::objects).orEmpty())
            when (val part = kp.part) {
                CostPart.TapSelf -> tapped += sourceId
                is CostPart.TapObjects -> tapped += chosen
                is CostPart.Sacrifice -> if (part.what == arcanum.api.CostObjects.Self) leaving += sourceId else leaving += chosen
                is CostPart.ReturnToHand -> if (part.what == arcanum.api.CostObjects.Self) leaving += sourceId else leaving += chosen
                is CostPart.Exile -> if (part.what == arcanum.api.CostObjects.Self) leaving += sourceId else leaving += chosen
                is CostPart.PutOnBottomOfLibrary -> if (part.what == arcanum.api.CostObjects.Self) leaving += sourceId else leaving += chosen
                is CostPart.PutIntoGraveyard -> if (part.what == arcanum.api.CostObjects.Self) leaving += sourceId else leaving += chosen
                is CostPart.Discard -> if (part.what == arcanum.api.CostObjects.Self) leaving += sourceId else leaving += chosen
                is CostPart.PayLife -> life += arcanum.engine.mana.LifeAmount.of(snap.state, player, eval, part.amount)
                is CostPart.Loyalty -> needed += sourceId
                // cr 64: the Equipment to unattach, the permanent to exert
                is CostPart.Action -> needed += chosen + Costs.actsOn(part.action)?.let(eval::objects).orEmpty()
                else -> if (Costs.objectsOf(part) == arcanum.api.CostObjects.Self) needed += sourceId else needed += chosen
            }
        }
        return Mana.Reserved(tapped, leaving, needed, life, delved)
    }

    // cr 69
    /** CR 601.2h, 702.66a: the cards the rest of the cost puts into [player]'s graveyard, by what is chosen for it: with the total cost paid in any order, a creature sacrificed or a card
     * discarded for it can then be exiled for delve. Not a token, another player's card or one that would go elsewhere instead (CR 614.6). */
    val delved: Set<ObjectId> by lazy {
        if (arcanum.api.ManaPaymentWay.ExileFromGraveyard !in manaWays) return@lazy emptySet()
        total.parts.filter { toGraveyard(it.part) }.flatMap { (choices.names[OBJECTS + it.key] as? NamedValue.Objects)?.ids.orEmpty() }.distinct().filter { id ->
            val o = snap.state.obj(id)
            o != null && !o.isToken && o.owner == player && reachesGraveyard(id)
        }.toSet()
    }

    private fun toGraveyard(part: CostPart): Boolean = part is CostPart.Sacrifice || part is CostPart.Discard && !part.random || part is CostPart.PutIntoGraveyard

    private fun delve(ability: Ability): Boolean = (ability as? Ability.Static)?.mechanics.orEmpty().any { it is Mechanic.PayManaBy && it.way == ManaPaymentWay.ExileFromGraveyard }

    /** Whether it has delve whatever leaves the battlefield, not from a permanent there ("Spells you cast have delve."). */
    private val delvesOnItsOwn: Boolean by lazy { !isSpell || snap0Abilities().any { delve(it.ability) && it.origin.root !is AbilityOrigin.FromAbility } || grantedByNextSpells().any(::delve) }

    /** Whether [id], put into a graveyard for the cost, gets there and the spell still has delve then: tried alone on a copy of the game; true where a replacement asks something first. */
    private fun reachesGraveyard(id: ObjectId): Boolean {
        val act = arcanum.engine.action.Act(arcanum.engine.change.Recorder(snap.state.deepCopy(), snap.view, snap.prefs), arcanum.engine.action.Asker.NONE)
        val meaning = if (snap.state.obj(id)?.zone == Zone.Hand) arcanum.engine.change.Meaning.Discarded else arcanum.engine.change.Meaning.Sacrificed
        return try {
            arcanum.engine.action.Actions.move(act, arcanum.engine.action.Cause(player, itemId, key = "delve"), listOf(arcanum.engine.action.PlannedMove(id, Zone.Graveyard, meanings = listOf(meaning))))[id]
                ?.let { act.state.obj(it)?.zone == Zone.Graveyard } == true && (delvesOnItsOwn || act.view()[itemId]?.characteristics?.abilities.orEmpty().any { delve(it.ability) })
        } catch (_: arcanum.engine.action.NeedDecision) {
            true
        }
    }

    /** The most cards that what is still to be chosen may put into [player]'s graveyard to delve ([delved]); an upper bound. */
    val mayDelve: Int by lazy {
        if (arcanum.api.ManaPaymentWay.ExileFromGraveyard !in manaWays) return@lazy 0
        val open = total.parts.any { toGraveyard(it.part) && choices.names[OBJECTS + it.key] == null } || undecidedCosts().any { cost -> cost.parts.any(::toGraveyard) }
        if (!open) 0 else (snap.state.battlefield + snap.state.player(player).hand).count { id -> id != itemId && snap.state.obj(id)?.let { !it.isToken && it.owner == player } == true }
    }

    /** Owner, 2026-12-27: the permanent Autotap uses last for this cost ([Mana.suggest]): the source of an ability that makes it a creature ("{2}: This land
     * becomes a 3/3 creature until end of turn. It's still a land."), which tapped for it couldn't attack or block. */
    val payLast: ObjectId? = sourceId.takeIf { (ability as? Ability.Activated)?.instructions?.steps.orEmpty().any(::animatesItself) }

    private fun animatesItself(step: Step): Boolean = when (step) {
        is Step.Do -> (step.effect as? Effect.ApplyMechanics)?.let { e -> (e.affects as? arcanum.api.Affected.Objects)?.objects == arcanum.api.Objects.Self &&
            e.mechanics.any { it is Mechanic.SetTypes && arcanum.api.CardType.Creature in it.add } } == true
        is Step.May -> step.steps.any(::animatesItself)
        is Step.Pay -> step.steps.any(::animatesItself)
        is Step.Simultaneously -> step.steps.any(::animatesItself)
        is Step.If -> (step.then + step.otherwise).any(::animatesItself)
        else -> false
    }

    val overloaded = alternative?.second?.keyword == Keyword.Overload.Kind
    // gtc
    val fused = way.fused
    /** Cast prototyped (CR 719.3), whatever is paid for it. */
    val prototyped = way.prototyped || alternative?.second?.keyword == Keyword.Prototype.Kind
    val bestowed = alternative?.second?.keyword == Keyword.Bestow.Kind
    /** Cast for its mutate cost: a mutating creature spell (CR 702.140a). */
    val mutating = alternative?.second?.keyword == Keyword.Mutate.Kind

    /** A card in the caster's hand with "splice onto [quality]" that matches this spell (CR 702.47a): its mechanic, the [instructions] it would add, those of
     * its [modes] chosen so far only, and the [other] abilities of its rules text (CR 702.47c). */
    data class Spliceable(val card: ObjectId, val name: String, val mechanic: Mechanic.SpliceOnto, val instructions: Instructions, val modes: arcanum.api.Modes?,
                          val other: List<Ability>)

    /**
     * The cards that can be spliced onto this spell, in hand order (CR 702.47a): each only once (702.47b), also onto one an
     * effect casts (CR 608.2g). Its text is a part of the spell of its own ([Instructions.spliced]), whatever its targets are called, with modes of
     * its own chosen for it (CR 601.2b). Overloading changes "target" to "each" in the spliced text too: its
     * text change depends on splice's (CR 613.8a, 702.47c, 702.96a), so the spell has no targets (702.96b); a card whose text can't be read so isn't offered.
     */
    val spliceable: List<Spliceable> by lazy {
        // cr 03: a fused split spell too (CR 702.102b, 709.4d: an instant or sorcery spell when its halves are)
        if (!isSpell) return@lazy emptyList()
        val e = plain.evaluator(player, self = itemId)
        plain.state.player(player).hand.filter { it != itemId }.mapNotNull { id ->
            val c = plain.view[id]?.characteristics ?: return@mapNotNull null
            val m = c.abilities.flatMap { (it.ability as? Ability.Static)?.mechanics.orEmpty() }.filterIsInstance<Mechanic.SpliceOnto>().firstOrNull()
                ?: return@mapNotNull null
            if (!e.matches(m.onto, itemId)) return@mapNotNull null
            val own = c.abilities.mapNotNull { (it.ability as? Ability.Spell)?.instructions }
            if (own.isEmpty()) return@mapNotNull null
            // cr 69: an X of its mana cost only, not of an additional cost its text asks
            val xOfItsManaCost = c.manaCost?.symbols.orEmpty().any { it is ManaSymbol.Variable } && c.abilities.none { a ->
                (a.ability as? Ability.Static)?.mechanics.orEmpty().any { m -> m is Mechanic.AdditionalCost && Costs.includesX(m.cost) } }
            // (cr 58: also where only a "When you do" trigger or a mode of it targets)
            val text = if (!overloaded) own
                else c.abilities.firstNotNullOfOrNull { (it.ability as? Keyword.Splice)?.overloaded }?.let { listOf(it) } ?: own.takeIf { it.none(::hasTargets) }
                ?: return@mapNotNull null
            val whole = inOrder(if (xOfItsManaCost) text.map(::withoutX) else text)
            Spliceable(id, c.name ?: "", m, withChosenModes(whole, id), whole.modes,
                other = c.abilities.filter { it.origin is AbilityOrigin.Printed && it.ability !is Ability.Spell }.map { it.ability })
        }
    }

    /** cr 54: [whole], the text of a part of the spell, with only those of its modes that were chosen for it, kept under [part] (CR 700.2c, d). */
    private fun withChosenModes(whole: Instructions, part: ObjectId): Instructions {
        val modes = whole.modes ?: return whole
        val chosen = splicedModes(part).mapNotNull { modes.options.getOrNull(it) }
        return whole.copy(modes = modes.copy(options = chosen),
            announced = (whole.announced + chosen.flatMap { it.instructions.announced }).distinct(),
            announcedChoices = (whole.announcedChoices + chosen.flatMap { it.instructions.announcedChoices }).distinct())
    }

    // cr 71
    /** The right half of a fused split spell: its [instructions], with those of its [modes] chosen so far only. */
    private class RightHalf(val instructions: Instructions, val modes: arcanum.api.Modes?)

    /** The right half of a fused split spell, followed after the left one as a text of its own (CR 702.102d), as a card spliced onto the spell is ([Instructions.spliced]):
     * with its own targets, and modes of its own chosen for it (CR 601.2b, 700.2a), kept under the spell ([splicedModesKey]); null for any other spell. */
    private val rightHalf: RightHalf? by lazy {
        if (!fused) null else inOrder(halfAbilities(right = true)).let { whole -> RightHalf(withChosenModes(whole, itemId), whole.modes) }
    }

    /** What the spell abilities of one half of a fused split spell do, a keyword's (ascend's) too, a gift first (CR 702.174j). */
    private fun halfAbilities(right: Boolean): List<Instructions> = spellAbilities().filter { inst ->
        ((inst.origin.root as? AbilityOrigin.Printed)?.takeIf { it.card == null }?.face == 0) != right
    }.partition(::isGift).let { (gifts, others) -> gifts + others }.map { (it.ability as Ability.Spell).instructions }

    /** Whether the right half of a fused split spell has modes still to be chosen. */
    private val rightModesOpen: Boolean get() = rightHalf?.modes != null && choices.costs[splicedModesKey(itemId)] == null

    // cr 69
    /** [text], spliced onto a spell from a card with {X} in its mana cost, with 0 for that X: the spell gains the text but not the mana cost, so nothing defines X in it
     * (CR 107.3j, 702.47c), whatever X the spell has of its own. An activated ability in it with an X of its own keeps that (CR 107.3k). */
    private fun withoutX(text: Instructions): Instructions {
        val json = kotlinx.serialization.json.Json
        val x = json.encodeToJsonElement(Value.serializer(), Value.Announced("X"))
        val castX = json.encodeToJsonElement(Value.serializer(), Value.CastX(arcanum.api.Objects.Self))
        val zero = json.encodeToJsonElement(Value.serializer(), Value.Fixed(0))
        fun announcesX(e: JsonElement?): Boolean =
            (((e as? JsonObject)?.get("announced")) as? JsonArray)?.any { it == JsonPrimitive("X") } == true
        fun walk(e: JsonElement): JsonElement = when (e) {
            x, castX -> zero
            is JsonArray -> JsonArray(e.map(::walk))
            is JsonObject -> {
                val type = (e["type"] as? JsonPrimitive)?.content
                val cost = (e["cost"] as? JsonPrimitive)?.content
                if (type == "activated" && announcesX(e["instructions"])) e
                else JsonObject(e.mapValues { (key, value) ->
                    if (key == "announced" && value is JsonArray) JsonArray(value.filter { it != JsonPrimitive("X") })
                    else walk(value)
                } + if (type == "mana" && cost != null && "{X}" in cost && (e["x"] ?: JsonNull) == JsonNull) mapOf("x" to zero) else emptyMap())
            }
            else -> e
        }
        return json.decodeFromJsonElement(Instructions.serializer(), walk(json.encodeToJsonElement(Instructions.serializer(), text)))
    }

    // cr 58
    /** Whether something in [text] targets: itself, a mode of it, or an ability it makes (a "When you do" trigger, one it gives). */
    private fun hasTargets(text: Instructions): Boolean {
        fun slots(e: kotlinx.serialization.json.JsonElement): Boolean = when (e) {
            is kotlinx.serialization.json.JsonObject -> (e["targets"] as? kotlinx.serialization.json.JsonArray)?.isNotEmpty() == true || e.values.any(::slots)
            is kotlinx.serialization.json.JsonArray -> e.any(::slots)
            else -> false
        }
        return text.targets.isNotEmpty() || slots(kotlinx.serialization.json.Json.encodeToJsonElement(Instructions.serializer(), text))
    }

    fun spliceKey(card: ObjectId) = "splice:$card"

    // cr 54
    /** Where the modes chosen for the text of [card], spliced onto the spell, are kept in [Choices.costs]: their numbers as names. */
    fun splicedModesKey(card: ObjectId) = "splice-modes:$card"

    /** The modes chosen for the text of [card] spliced onto the spell, in the order they are followed (CR 601.2b, 700.2d). */
    fun splicedModes(card: ObjectId): List<Int> = (choices.costs[splicedModesKey(card)] as? NamedValue.Names)?.names.orEmpty().map { it.toInt() }

    // cr 56
    /** The entwine cost written in [splice]'s text (CR 702.42a, 702.47a: the spell gains it too): paid to choose all the modes of that text. */
    private fun entwineOf(splice: Spliceable): Cost? = splice.other.firstNotNullOfOrNull { (it as? Keyword.Entwine)?.cost }

    /** Whether all modes of [splice]'s text were chosen instead of just the number it says, for its [entwineOf] (as [timesOf] for the spell's own). */
    private fun entwined(splice: Spliceable): Boolean = entwineOf(splice) != null &&
        splice.modes?.let { modes -> splicedModes(splice.card).size.let { it == modes.options.size && it > printedModes(modes) } } == true

    /** Whether [splice]'s text has modes still to be chosen. */
    private fun modesOpen(splice: Spliceable): Boolean = splice.modes != null && choices.costs[splicedModesKey(splice.card)] == null

    /** The abilities [all] of one text as one, followed in the order written. */
    private fun inOrder(all: List<Instructions>): Instructions {
        // reaudit cr 27, CR 608.2c: the instructions are followed in the order written: what is before the modal ability (ascend, CR 702.131a)
        // before its chosen modes, what is after it after them
        val modal = all.indexOfFirst { it.modes != null }
        return when (all.size) {
            0 -> Instructions()
            1 -> all.single()
            else -> Instructions(
                targets = all.flatMap { it.targets }, modes = all.getOrNull(modal)?.modes,
                stepsBeforeModes = if (modal < 0) emptyList() else all.take(modal).flatMap { it.steps } + all[modal].stepsBeforeModes,
                steps = all.drop(maxOf(modal, 0)).flatMap { it.steps }, announced = all.flatMap { it.announced }.distinct(),
                replacements = all.flatMap { it.replacements }, announcedChoices = all.flatMap { it.announcedChoices }.distinct(),
            )
        }
    }

    /** The cards chosen to be spliced onto it so far, in the order their effects happen once that is chosen (CR 702.47b), till then in hand order. */
    val spliced: List<Spliceable> get() {
        val chosen = spliceable.filter { (choices.costs[spliceKey(it.card)] as? NamedValue.Number)?.value == 1 }
        val order = spliceOrder ?: return chosen
        return chosen.sortedBy { order.indexOf(it.card) }
    }

    private val spliceOrder: List<ObjectId>? get() = (choices.costs[SPLICE_ORDER] as? NamedValue.Objects)?.ids

    /** cr 34, CR 702.47b: a splice ability can't be used when a target or (cr 54) enough of the modes its card's text needs can't be chosen. */
    private fun canChooseFor(splice: Spliceable): Boolean = !modeWithoutTargets(arcanum.api.Mode(splice.instructions)) && splice.modes?.let { modes ->
        val d = decision(Question.Modes(modes, splice.card), DecisionId("check")) as Decision.Modes
        val there = d.options.count { it.available }
        d.min <= 0 || (if (d.repeatable) there > 0 else there >= d.min)
    } != false

    /** What it does: the spell abilities of the face cast (overload's own when overloaded, CR 702.96b), or the
     * ability's; an Aura spell's enchant target (CR 303.4a, bestow 702.103b) is the slot [ENCHANT_SLOT]. */
    val instructions: Instructions = run {
        val base = if (isSpell) spellInstructions() else when (val a = ability) {
            is Ability.Activated -> a.instructions
            is Ability.SpecialAction -> a.instructions
            else -> Instructions()
        }
        val enchant = if (isSpell) enchantSlot() else null
        // CR 702.140a: a mutating creature spell targets a non-Human creature with the same owner
        val mutate = if (mutating) arcanum.engine.mutate.Mutate.slot else null
        val extra = listOfNotNull(enchant, mutate)
        if (extra.isNotEmpty()) base.copy(targets = extra + base.targets) else base
    }

    /** The provisional Stack item: everything chosen so far. */
    val item: StackItem = StackItem(
        id = itemId,
        kind = if (isSpell) StackItemKind.Spell else StackItemKind.Activated,
        controller = player,
        source = sourceId,
        ability = if (isSpell) spellAbility() else ability,
        origin = if (isSpell) spellOrigin() else origin,
        targets = choices.targets,
        targetPlayers = targetPlayers(),
        divided = choices.divided,
        modes = choices.modes,
        modesChooser = (if (choices.names[MODES_ASKED] != null) modesChooser()
            else if (rightHalf?.modes != null && !rightModesOpen) modesChooser(rightHalf?.modes, itemId)
            else spliced.firstOrNull { it.modes != null && !modesOpen(it) }?.let { modesChooser(it.modes, it.card) })?.takeIf { it != player },
        announced = choices.announced,
        names = publicNames(choices.names).let { if (isSpell) it else it.with(arcanum.engine.query.GrantedMemory.names(base, sourceId, origin)) },
        snapshots = choices.snapshots,
        timestamp = base.nextTimestamp(),
        // dmu chunk 05: the optional costs chosen so far (CR 601.2b) are the spell's as it is paid for: mana restricted to "a kicked spell"
        // reads them (CR 601.2h, 106.6); only on this provisional item (a spell's card holds its cast facts once cast)
        cast = if (!isSpell) null else plain.view[itemId]?.characteristics?.abilities.orEmpty().flatMap { inst ->
            (inst.ability as? Ability.Static)?.mechanics.orEmpty().filterIsInstance<Mechanic.AdditionalCost>().filter { it.optional }.mapNotNull { m ->
                optionalTimes(inst)?.takeIf { it > 0 }?.let { paidCost(inst, m, it) }
            }
        }.takeIf { it.isNotEmpty() }?.let { arcanum.engine.state.CastFacts(paid = it) },
        // neo fixes: the keyword this ability expands, as the source has it now (CR 702.122e, 113.7a)
        keyword = if (isSpell) null else plain.view.keywordOf(base, origin, plain.view[sourceId]?.characteristics?.abilities.orEmpty()),
    )

    /** The board with the provisional item on the Stack. Its view is worked out once while [base] stays as it is
     * (plans made one after another for the same choices, [arcanum.engine.view.ViewCache.provisional]). */
    val snap: Snapshot = run {
        val paid = provisionalPaid()
        val alternativeKeyword = provisionalAlternative()
        // cr 15: prototyped for a permission's keyword cost (escape): both are known (CR 118.9a, 719.3b)
        val prototypedToo = prototyped && alternativeKeyword != Keyword.Prototype.Kind
        base.deepCopy().also { s ->
            s._stackItems[itemId] = item
            if (!isSpell && itemId !in s.stack) s._stack.add(itemId)
            // mkm: the card's optional costs chosen so far count as paid while its total cost is determined ("This spell costs {2} less to
            // cast if evidence was collected", CR 601.2f, 701.59c)
            if (paid.isNotEmpty()) s._objects[itemId]?.let { o -> s._objects[itemId] = o.copy(cast = (o.cast ?: arcanum.engine.state.CastFacts()).copy(paid = paid)) }
            // mid chunk 10: the keyword alternative cost it is cast for, chosen before its costs are paid (CR 601.2b, 601.2h), so mana spendable
            // only "to pay a disturb cost" may pay it
            if (alternativeKeyword != null) s._objects[itemId]?.takeIf { it.cast?.alternative == null }?.let { o ->
                s._objects[itemId] = o.copy(cast = (o.cast ?: arcanum.engine.state.CastFacts()).copy(alternative = arcanum.engine.state.PaidCost(alternativeKeyword, 1),
                    prototypedAsWell = prototypedToo))
            }
        }.let { s -> Snapshot(s) { (if (paid.isEmpty() && alternativeKeyword == null) base.viewCache?.provisional(item) { Layers.view(s) } else null) ?: Layers.view(s) } }
    }

    // cr 73
    /** [now], the board as the costs are paid, with the spell as its alternative cost makes it (prototyped, bestowed), which is recorded on it only once it is paid (CR 719.3b, 702.103b). */
    fun asItIsCast(now: Snapshot): Snapshot {
        val keyword = provisionalAlternative()?.takeIf { Legality.changesCharacteristics(it) } ?: return now
        val spell = now.state.obj(itemId)?.takeIf { it.cast?.alternative == null } ?: return now
        return Snapshot(now.state.deepCopy().also { s ->
            s._objects[itemId] = spell.copy(cast = (spell.cast ?: arcanum.engine.state.CastFacts()).copy(alternative = arcanum.engine.state.PaidCost(keyword, 1)))
        }, now.prefs)
    }

    /** mid chunk 10: the keyword of the alternative cost or keyword permission (disturb, flashback) the spell is cast for, as it will be recorded
     * once paid; null for none. cr 03: one that changes what the spell is too (bestow, prototype): its targets, total cost and the mana spent
     * on it are determined for the Aura or prototyped spell (CR 702.103b, 719.3b, 601.2c, f-h). soi chunk 04: also the keyword whose cost an effect
     * casts it for (madness, miracle, CR 702.35a-b, 702.94a), as [Payment] records it: its targets and their division may read it (CR 601.2c, d). */
    private fun provisionalAlternative(): arcanum.api.KeywordKind? {
        if (!isSpell) return null
        // a permission from a keyword names it: printed on the card's face the cast started from (a disturbed spell is its back face by now)
        val announced = alternative?.second?.keyword
        if (announced != null && announced != Keyword.Prototype.Kind) return announced
        if (byEffect) permission?.first?.takeIf { it.cost != null || it.withoutPaying }?.viaAlternative?.let { return it }
        (c.what as? Announced.Spell)?.permissionKeyword?.takeIf { permission?.first?.let { it.cost != null || it.withoutPaying } == true }?.let { return it }
        return ((permission?.second as? AbilityOrigin.Expansion)?.root as? AbilityOrigin.Printed)?.takeIf { it.card == null }?.let { root ->
            (base.obj(itemId)?.definition?.faces?.getOrNull(root.face)?.abilities?.getOrNull(root.index) as? arcanum.api.Keyword)?.kind
        } ?: announced
    }

    /** mkm: the card's own optional additional costs chosen so far, as they will be recorded once paid. */
    private fun provisionalPaid(): List<arcanum.engine.state.PaidCost> = if (!isSpell) emptyList() else snap0Abilities().flatMap { inst ->
        (inst.ability as? Ability.Static)?.mechanics.orEmpty().filterIsInstance<Mechanic.AdditionalCost>().filter { it.optional }.mapNotNull { m ->
            optionalTimes(inst)?.takeIf { it > 0 }?.let { times ->
                paidCost(inst, m, times)
            }
        }
    }

    /** Names filters and values see: choices so far, announced values and targets by slot. */
    val names: Bindings = run {
        // m21 fixes: a granted ability reads its granter's choices (CR 607.1a, 607.2d)
        var b = if (isSpell) choices.names else choices.names.with(arcanum.engine.query.GrantedMemory.names(base, sourceId, origin))
        choices.announced.forEach { (k, v) -> b = b.with(k, NamedValue.Number(v)) }
        choices.targets.forEach { (k, v) -> b = b.with(k, NamedValue.Targets(v)) }
        b
    }

    // hob: a permission's cost reads the spell it lets be cast as the affected object ("pay life equal to its mana value
    // rather than pay its mana cost", CR 118.9)
    val eval: Evaluator = snap.evaluator(player, self = sourceId, names = names, stackItem = item).let { e ->
        if (isSpell) e.with(e.ctx.copy(affected = itemId, granter = permissionGranter)) else e
    }

    // ---- Instructions

    /** CR 113.3a: spell abilities are followed only as an instant or sorcery resolves (a gift's "if the gift cost was
     * paid" ability of a permanent card does nothing, 702.174b). */
    private fun spellAbilities(): List<AbilityInstance> {
        val types = plain.view[itemId]?.characteristics?.types.orEmpty()
        if (types.none { it == arcanum.api.CardType.Instant || it == arcanum.api.CardType.Sorcery }) return emptyList()
        return snap0Abilities().filter { it.ability is Ability.Spell }
    }

    private fun snap0Abilities(): List<AbilityInstance> = plain.view[itemId]?.characteristics?.abilities.orEmpty()

    /** sos: the card's abilities and those other objects give it as the spell it is becoming ("Each instant and sorcery spell you cast has
     * casualty 1": the spell has it as its costs are determined, CR 601.2a, 601.2b), seen with the provisional item on the Stack. */
    private fun withGrantedAsSpell(): List<AbilityInstance> {
        val own = snap0Abilities()
        val origins = own.map { it.origin }.toSet()
        return own + snap.view[itemId]?.characteristics?.abilities.orEmpty().filter { it.origin !in origins }
    }

    /** What the spell does: its own text, then the right half's of a fused split spell (CR 702.102d), then that of the cards spliced onto it, each a part of its
     * own (CR 702.47b, c). */
    private fun spellInstructions(): Instructions {
        val own = ownInstructions()
        val added = listOfNotNull(rightHalf?.instructions) + spliced.map { it.instructions }
        return if (added.isEmpty()) own else own.copy(announced = (own.announced + added.flatMap { it.announced }).distinct(),
            announcedChoices = (own.announcedChoices + added.flatMap { it.announcedChoices }).distinct(), spliced = added,
            splicedAbilities = spliced.flatMap { it.other })
    }

    private fun ownInstructions(): Instructions {
        // cr 70, CR 702.96a, c: overload changes the words of the spell's printed text; its other spell abilities (gift's, CR 702.174j, ascend's, CR
        // 702.131a) stay as they are, each in its place
        val each = if (overloaded) snap0Abilities().firstNotNullOfOrNull { (it.ability as? Keyword.Overload)?.instructions } else null
        if (each != null) {
            val (gifts, others) = spellAbilities().partition(::isGift)
            val texts = (gifts + others).map { if (it.origin is AbilityOrigin.Printed) null else (it.ability as Ability.Spell).instructions }
            return inOrder(if (null in texts) texts.map { it ?: each } else texts.filterNotNull() + each)
        }
        // gtc, cr 71, CR 702.102d: a fused split spell follows its left half's instructions, then its right half's ([rightHalf])
        if (fused) return inOrder(halfAbilities(right = false))
        // cr 19, CR 702.174j: a gift happens before any other spell ability of the card, its chosen modes too
        val (gifts, others) = spellAbilities().partition(::isGift)
        return inOrder((gifts + others).map { (it.ability as Ability.Spell).instructions })
    }

    /** Whether spell ability [inst] is the gift keyword's (CR 702.174b). */
    private fun isGift(inst: AbilityInstance): Boolean = (inst.origin as? AbilityOrigin.Expansion)?.keyword
        ?.let { keyword -> snap0Abilities().any { it.origin == keyword && it.ability is Keyword.Gift } } == true

    private fun spellAbility(): Ability? = when {
        overloaded || fused || spliced.isNotEmpty() -> Ability.Spell(spellInstructions())
        spellAbilities().size == 1 -> spellAbilities().single().ability
        spellAbilities().isEmpty() -> null
        // A keyword's own wordless spell ability beside the printed one (gift's, CR 702.174j): the spell's text is the printed
        // one's, whose target phrases its slots place (they are the only slots with words)
        else -> Ability.Spell(spellInstructions(), text = spellAbilities().mapNotNull { (it.ability as Ability.Spell).text?.takeIf(String::isNotBlank) }.singleOrNull())
    }

    private fun spellOrigin(): AbilityOrigin? = if (overloaded) alternative?.first?.origin else spellAbilities().firstOrNull()?.origin

    private fun enchantSlot(): TargetSlot? {
        if (bestowed) {
            // CR 702.103b: an Aura spell with enchant creature
            return TargetSlot(ENCHANT_SLOT, TargetKind.Objects(ObjectFilter.Type(CardType.Creature)), Value.Fixed(1), Value.Fixed(1))
        }
        val c = plain.view[itemId]?.characteristics ?: return null
        if (!c.isType(CardType.Enchantment) || c.subtypes.none { it.name == "Aura" }) return null
        val enchant = arcanum.engine.resolution.Effects.enchants(c.keywords) ?: return null
        // m21: "You can't choose an untapped creature as this spell's target as you cast it" (CR 601.2c)
        val notChosen = snap0Abilities().flatMap { (it.ability as? Ability.Static)?.mechanics.orEmpty() }
            .filterIsInstance<Mechanic.CantChooseAsTarget>().map { it.what }.let { if (it.isEmpty()) null else ObjectFilter.Or(it) }
        return TargetSlot(ENCHANT_SLOT, enchant, Value.Fixed(1), Value.Fixed(1), notChosen = notChosen)
    }

    // ---- Costs

    /** Static abilities of the spell with [Mechanic.AdditionalCost], by origin. */
    val additionalCosts: List<Pair<AbilityInstance, Mechanic.AdditionalCost>> = if (!isSpell) emptyList() else
        withGrantedAsSpell().flatMap { inst ->
            (inst.ability as? Ability.Static)?.mechanics.orEmpty().filterIsInstance<Mechanic.AdditionalCost>().map { inst to it }
        }

    fun optionalKey(inst: AbilityInstance) = "opt:${inst.origin.key}"

    /** msh: the keyword whose additional cost the cost part keyed [key] is part of (teamwork, CR 702.194a), if any. */
    fun costKeyword(key: String): arcanum.api.KeywordKind? =
        additionalCosts.firstOrNull { (inst, _) -> key.startsWith("add:${inst.origin.key}.") }?.second?.keyword

    /** blb: the target slots, without those whose [arcanum.api.TargetSlot.onlyIf] doesn't hold as the targets are chosen,
     * after the optional costs are (CR 601.2b, c; a gift's targets only if it was promised, 702.174m). */
    private fun targetSlots(): List<SlotOf> = Targets.slots(instructions, choices.modes).filter { s -> s.slot.onlyIf?.let { holdsAsCast(it) } ?: true }

    /** A condition about the spell being cast, read from the choices so far: its optional costs paid (an unpaid or
     * unasked one counts as not paid); other conditions as the game is. */
    private fun holdsAsCast(condition: arcanum.api.Condition): Boolean = when (condition) {
        is arcanum.api.Condition.Paid -> condition.of == arcanum.api.Objects.Self && (additionalCosts
            // cr 67, CR 607.2i, 701.59c: without a keyword, the cost its own text lists, not one another object's ability gives it
            .filter { (inst, m) -> m.keyword == condition.keyword && (m.keyword != null || inst.origin.givenBy == null) }
            .sumOf { (inst, _) -> optionalTimes(inst) ?: 0 } >= condition.times ||
            // CR 702.113b: the alternative cost chosen (awaken); soi chunk 04: or that a permission or an effect casts it for (flashback, madness)
            (condition.keyword != null && condition.times <= 1 &&
                (alternative?.second?.keyword == condition.keyword || provisionalAlternative() == condition.keyword)))
        // rvr fixes: "if you cast this spell during your main phase" (any "as you cast this spell" condition) is known as it is cast
        // (CR 601.2a, 601.2c, 601.2i), before the cast is recorded
        is arcanum.api.Condition.AsCast -> holdsAsCast(condition.condition)
        is arcanum.api.Condition.Not -> !holdsAsCast(condition.condition)
        is arcanum.api.Condition.And -> condition.all.all { holdsAsCast(it) }
        is arcanum.api.Condition.Or -> condition.any.any { holdsAsCast(it) }
        else -> eval.holds(condition)
    }

    /** woe chunk 04: whether [condition] reads the spell's own optional costs ([holdsAsCast] reads them from the choices). */
    private fun readsCastChoices(condition: arcanum.api.Condition): Boolean = when (condition) {
        is arcanum.api.Condition.Paid -> condition.of == arcanum.api.Objects.Self
        is arcanum.api.Condition.Not -> readsCastChoices(condition.condition)
        is arcanum.api.Condition.And -> condition.all.any(::readsCastChoices)
        is arcanum.api.Condition.Or -> condition.any.any(::readsCastChoices)
        else -> false
    }

    /** cr 67, CR 601.3c: whether an additional cost that lets the spell be cast as though it had flash is paid, or may still be ([besides]: another than that one). */
    fun flashByCost(besides: String? = null): Boolean =
        additionalCosts.any { (inst, m) -> m.flash && optionalKey(inst) != besides && optionalTimes(inst) != 0 }

    /** How often the optional cost of [inst] was chosen; null while not asked. */
    fun optionalTimes(inst: AbilityInstance): Int? = (choices.costs[optionalKey(inst)] as? NamedValue.Number)?.value

    /** isd: why the total cost can't be paid, once that is known (CR 118.6: a spell with no mana cost cast for it, or a cost based on the
     * mana cost of an object with no mana cost; an alternative cost or a permission's cost may still be paid, CR 118.6a). */
    val unpayable: String? get() = when {
        isSpell && permission?.first?.withoutPaying != true && choices.names[Casting.FACE_DOWN] == null && alternative == null &&
            permission?.first?.cost == null && !way.fused && plain.view[itemId]?.characteristics?.manaCost == null && snap0Face()?.manaCost == null ->
            "it has no mana cost, an unpayable cost (CR 118.6)"
        total.unpayable -> "its cost is based on the mana cost of an object with no mana cost, an unpayable cost (CR 118.6)"
        else -> null
    }

    val contributions: List<Costs.Contribution> = buildList {
        if (isSpell) {
            val base: Cost? = when {
                permission?.first?.withoutPaying == true -> null
                // CR 702.37c, 708.4: a face-down spell costs {3}
                choices.names[Casting.FACE_DOWN] != null -> Cost.mana(ManaCost.parse("{3}")!!)
                // CR 118.9a, 702.160a: a permission with a cost goes with no other alternative cost, but its spell may be cast prototyped
                permission?.first?.cost != null -> permission.first.cost
                alternative != null -> alternative.second.cost
                else -> plain.view[itemId]?.characteristics?.manaCost?.let { Cost.mana(it) }
                    ?: (if (snap0Face()?.manaCost != null) Cost.mana(snap0Face()!!.manaCost!!) else null)
            }
            base?.let { add(Costs.Contribution("base", it, printed = alternative?.takeIf { a -> a.second.cost === it }?.let { a -> Costs.Printed(a.first.origin) })) }
            additionalCosts.forEach { (inst, m) ->
                val key = "add:${inst.origin.key}"
                when {
                    m.optional -> optionalTimes(inst)?.takeIf { it > 0 }?.let { add(Costs.Contribution(key, m.cost, it, Costs.Printed(inst.origin))) }
                    m.times != null -> timesOf(m).takeIf { it > 0 }?.let { add(Costs.Contribution(key, m.cost, it, Costs.Printed(inst.origin))) }
                    else -> add(Costs.Contribution(key, m.cost, printed = Costs.Printed(inst.origin)))
                }
            }
            choices.modes.forEachIndexed { p, index ->
                instructions.modes?.options?.getOrNull(index)?.extraCost?.let { add(Costs.Contribution("mode:$p", it)) }
            }
            rightHalf?.instructions?.modes?.options.orEmpty().forEachIndexed { p, mode -> mode.extraCost?.let { add(Costs.Contribution("mode:right:$p", it)) } }
            // CR 702.47a: each splice cost is an additional cost
            spliced.forEach { splice ->
                add(Costs.Contribution(spliceKey(splice.card), splice.mechanic.cost))
                // cr 54, CR 700.2h: what the modes chosen for its text cost more
                splice.instructions.modes?.options.orEmpty().forEachIndexed { p, mode ->
                    mode.extraCost?.let { add(Costs.Contribution("mode:${splice.card}:$p", it)) } }
                if (entwined(splice)) add(Costs.Contribution("entwine:${splice.card}", entwineOf(splice)!!))
            }
            permission?.first?.additionalCost?.let { add(Costs.Contribution(PERMISSION, it)) }
            // otj: a cost increase other objects give it that isn't mana ("cost an additional 3 life", CR 601.2f)
            snap.view.game.rules.forEachIndexed { i, applied ->
                val m = applied.mechanic as? Mechanic.AdditionalCostOf ?: return@forEachIndexed
                if (snap.evaluator(applied.controller, self = applied.source, names = applied.names).matches(m.what, itemId))
                    add(Costs.Contribution("rule:$i", m.cost))
            }
        } else {
            when (val a = ability) {
                is Ability.Activated -> add(activationCost(a.cost))
                // CR 118.9: so for a special action ("the first card you foretell each turn costs {0} to foretell")
                is Ability.SpecialAction -> add(activationCost(a.cost))
                else -> Unit
            }
        }
    }

    /**
     * What this activation (or special action) is paid with: its [own] cost or an alternative one (CR 118.9, 602.2b). aer chunk 01: the player
     * announces which one they pay (CR 601.2b): one part offering them all ([ALTERNATIVE]) until it is chosen, then the chosen cost alone. cr 56: a free
     * one too ("you may pay {0} rather than pay the equip cost"): it is optional (CR 118.9b), and their own cost may be worth paying ("Equip—Discard a
     * card"). akh: each alternative takes the place of the cost of the keyword the ability stands for only ([keywordCostReplaced]).
     */
    private fun activationCost(own: Cost): Costs.Contribution {
        val printed = Costs.Contribution("base", own, printed = Costs.Printed(null))
        val others = otherCosts(own)
        if (others.isEmpty()) return printed
        val chosen = (choices.names[ALTERNATIVE_CHOSEN] as? NamedValue.Number)?.value
            ?: return Costs.Contribution(ALTERNATIVE, Cost(listOf(CostPart.OneOf(listOf(own) + others))))
        return others.getOrNull(chosen - 1)?.let { Costs.Contribution("base", it) } ?: printed
    }

    /** The costs that may be paid rather than this activation's [own]: the same one from two effects, or the ability's own (however it is written), is one way. */
    private fun otherCosts(own: Cost): List<Cost> =
        alternativeCosts().map { keywordCostReplaced(own, it) }.distinctBy { it.parts }.filter { it.parts != own.parts }

    /** Every cost this activation (or special action) may be paid with, its own first ([activationCost]); empty for anything else. */
    internal fun activationCosts(): List<Cost> {
        val own = when (val a = ability) { is Ability.Activated -> a.cost; is Ability.SpecialAction -> a.cost; else -> return emptyList() }
        return listOf(own) + otherCosts(own)
    }

    /** hob: the alternative activation costs the player has for this ability ([Mechanic.AbilityAlternativeCost]), each within its
     * "first … each turn" (the abilities matching it activated earlier this turn, by the keyword they stand for). */
    internal fun alternativeCosts(): List<Cost> = snap.view.players[player]?.mechanics.orEmpty().mapNotNull { applied ->
        val m = applied.mechanic as? Mechanic.AbilityAlternativeCost ?: return@mapNotNull null
        val e = snap.evaluator(applied.controller, self = applied.source, names = applied.names)
        if (!e.matches(m.abilities, itemId)) return@mapNotNull null
        if (m.firstEachTurn) {
            val keyword = (m.abilities as? ObjectFilter.AbilityOf)?.keyword?.id
            val earlier = snap.state.eventsOf(snap.state.turn.number).count { c ->
                when (val event = (c as? arcanum.engine.change.Change.Happened)?.event) {
                    is arcanum.engine.change.GameEvent.Activated -> event.player == player && !event.manaAbility && (keyword == null || event.keyword == keyword)
                    // CR 702.143c: foretelling is a special action, so no activation: its own event counts
                    is arcanum.engine.change.GameEvent.KeywordActionDone -> keyword == Keyword.Foretell.Kind.id && event.action == arcanum.api.KeywordActionKind.Foretell && event.player == player
                    else -> false
                }
            }
            if (earlier > 0) return@mapNotNull null
        }
        m.cost
    }

    /** akh: [cost] with [alternative] paid rather than the cost of the keyword this ability stands for ("rather than pay cycling costs"): a
     * cycling cost is the [Cost] of "[Cost], Discard this card", so the card is still discarded (CR 702.29a, 118.9); the whole cost when the
     * keyword's cost is all of it (equip, CR 702.6a) or the ability is no keyword's. */
    private fun keywordCostReplaced(cost: Cost, alternative: Cost): Cost {
        val own = (keyword() as? arcanum.api.HasCost)?.cost?.parts ?: return alternative
        if (own.isEmpty() || cost.parts.size <= own.size || cost.parts.take(own.size) != own) return alternative
        return Cost(alternative.parts + cost.parts.drop(own.size))
    }

    /** The keyword whose expansion this activated ability is (cycling, crew), as the source is now. */
    fun keyword(): Keyword? = snap.view.keywordOf(base, origin, snap.view[sourceId]?.characteristics?.abilities.orEmpty())

    private fun snap0Face() = plain.state.obj(itemId)?.let { o -> o.definition.faces.getOrNull(o.face) }

    /** Cost changes that apply (CR 601.2f): from the game's rules and the ability's own (CR 602.2b): increases, reductions with
     * their minimums, and reductions of coloured mana only. */
    private fun changes(): Triple<List<ManaCost>, List<Pair<ManaCost, Int>>, List<ManaCost>> {
        val increases = mutableListOf<ManaCost>()
        val reductions = mutableListOf<Pair<ManaCost, Int>>()
        val coloredOnlyReductions = mutableListOf<ManaCost>()
        // afr chunk 10: "This effect reduces only the amount of colored mana you pay" (no generic mana for a missing colour, unlike CR 118.7b, c)
        fun change(m: Mechanic.CostChange, mana: ManaCost) {
            if (m.change is CostChange.More) increases += mana else if (m.coloredOnly) coloredOnlyReductions += mana else reductions += mana to m.minimum
        }
        // woe chunk 04: the spell's own reductions on a condition about its optional costs ("This spell costs {2} less to cast if it's bargained"),
        // read from the choices made (CR 601.2b comes before 601.2f); the game's view can't know them before the spell is cast
        val ownOnChoices = if (!isSpell) emptyList() else withGrantedAsSpell().filter { inst ->
            (inst.ability as? Ability.Static)?.condition?.let(::readsCastChoices) == true }
        ownOnChoices.forEach { inst ->
            val static = inst.ability as Ability.Static
            if (!holdsAsCast(static.condition!!)) return@forEach
            val e = snap.evaluator(player, self = itemId, names = chosenCostObjects(inst.origin))
            static.mechanics.filterIsInstance<Mechanic.CostChange>().filter { e.matches(it.what, itemId) }.forEach { change(it, Costs.expand(it.change, e)) }
        }
        snap.view.game.rules.forEach { applied: AppliedMechanic ->
            val m = applied.mechanic as? Mechanic.CostChange ?: return@forEach
            if (applied.source == itemId && ownOnChoices.any { it.origin == applied.origin }) return@forEach
            // The spell's own reduction may count what its additional cost will use ("for each card exiled this way")
            val names = if (applied.source == itemId) applied.names.with(chosenCostObjects(applied.origin)) else applied.names
            val e = snap.evaluator(applied.controller, self = applied.source, names = names)
            if (!e.matches(m.what, itemId)) return@forEach
            // "The next spell …" (CR 611.2f): only a spell it is still waiting for
            if (!NextSpells.appliesTo(snap.state, applied.effect, e, itemId)) return@forEach
            // rvr chunk 04: the count may be about the spell itself ("for each of the chosen colors it is")
            change(m, Costs.expand(m.change, e.with(e.ctx.copy(tested = itemId))))
        }
        // tmt backfill: "the next noncreature spell you cast this turn has affinity for artifacts": a keyword an effect
        // grants the next spells whose meaning changes the spell's cost applies as that spell is cast (CR 601.2f, 611.2f)
        val own = snap.evaluator(player, self = itemId)
        grantedByNextSpells().filterIsInstance<Ability.Static>().flatMap { it.mechanics }.filterIsInstance<Mechanic.CostChange>()
            .filter { own.matches(it.what, itemId) }
            .forEach { change(it, Costs.expand(it.change, own)) }
        // eoe: "Each spell cast this way costs {1} more to cast" (the permission it is cast with, CR 601.2f)
        permission?.first?.costChange?.let { ch ->
            val mana = Costs.expand(ch, eval)
            if (ch is CostChange.More) increases += mana else reductions += mana to 0
        }
        ownCostChange?.let { ch ->
            val mana = Costs.expand(ch, eval)
            if (ch is CostChange.More) increases += mana else reductions += mana to 0
        }
        // msh: CR 702.193a, b: a power-up ability costs less by its permanent's mana cost (X as 0) if the permanent entered this turn
        (ability as? Ability.Activated)?.takeIf { it.label == arcanum.api.AbilityLabel.PowerUp }?.let {
            val entered = snap.evaluator(player, self = sourceId).matches(ObjectFilter.ThisTurn(arcanum.api.EventPattern.ZoneChange(ObjectFilter.Any,
                to = arcanum.api.Zone.Battlefield), role = arcanum.api.EventRole.After), sourceId)
            val own = snap.view[sourceId]?.characteristics?.manaCost
            if (entered && own != null) reductions += Costs.withX(own, emptyMap()) to 0
        }
        return Triple(increases, reductions, coloredOnlyReductions)
    }

    /**
     * Whether the mana may be there with a choice not made yet though it isn't with what is chosen so far (CR 601.2f-h come after 601.2b-e; report KX8GYS):
     * a question is still open before the payment, and it may cost less: the spell or ability has a reduction of its own (which may read its
     * targets or what its costs use: "costs {2} less if it targets a tapped creature", emerge, harmonize), any other object has a
     * reduction, whether it applies yet or not (its amount may read the target: "Equip abilities that target this creature cost
     * {2} less", "costs {1} less for each target"), or another player may still assist (CR 702.132a); or mana may then be spent on it that can't be yet
     * ([manaMayOpen]), or what is chosen for the cost may then be delved ([mayDelve]). Which choice does it is for the caller to try.
     */
    val manaMayCome: Boolean get() {
        if (!payableWithGaps) return false
        val q = next()
        return q != null && q !is Question.Pay
    }

    /** Whether the mana may be there with more chosen though it isn't now, so with a bigger X where it isn't with a smaller one: it may cost less ([anyReduction]), or more mana may be spent on it
     * ([manaMayOpen]; CR 106.6, 202.3e, 601.2f). */
    val payableWithGaps: Boolean get() = anyReduction || manaMayOpen || mayDelve > 0

    /** Whether what may be chosen for this depends on a value it announces ("target permanent with mana value X", "Sacrifice a creature with mana value X"), or whether it can be cast at all: with one
     * value there may be nothing to choose, or a rule against it, where there isn't with another (CR 202.3e, 601.2b, c, e, h). */
    val choicesByAnnounced: Boolean get() = targetsByAnnounced || prohibitedByAnnounced || total.parts.any { Costs.choosesByAnnounced(it.part) }

    /** Whether what may be targeted depends on a value it announces, or that value can be too little for the targets asked ("X damage divided as you choose among one or two targets", CR 601.2d). How many
     * targets it asks, or may have, otherwise only grows with it. */
    private val targetsByAnnounced: Boolean get() = targetSlots().any { s ->
        val none = Value.Fixed(0)
        // With the least value it asks for none
        val fromNone = s.slot.min == none || Costs.READS_ANNOUNCED in kotlinx.serialization.json.Json.encodeToString(Value.serializer(), s.slot.min)
        Costs.READS_ANNOUNCED in Targets.written(s.slot.copy(min = none, max = s.slot.max.takeUnless { fromNone }, divided = s.slot.divided.takeUnless { fromNone }))
    }

    /** Whether a rule about some spells, or what lets this be cast now, may hold with one X and not with another: X counts in its mana value on the Stack (CR 202.3e, 601.3a). */
    private val prohibitedByAnnounced: Boolean get() = isSpell && (permission?.first?.resultingSpell != null ||
        snap.view.players[player]?.mechanics.orEmpty().any { it.mechanic is Mechanic.CantCast } ||
        snap0Abilities().any { inst -> (inst.ability as? Ability.Static)?.let { it.condition != null && Mechanic.InstantSpeed in it.mechanics } == true })

    /** Whether a value announced asks more of something than there is, where a bigger one only asks more of it ("Discard X cards", "Pay X life", "−X"): proof that no bigger one can be paid
     * either (CR 118.3, 119.4, 601.2h, 606.6). */
    val tooMuchAnnounced: Boolean get() = total.parts.any { Costs.growsWithAnnounced(it.part) && unpaid(it) != null }

    /** Why the values announced can't be taken where others may be ([choicesByAnnounced]), or null when nothing says so before the rest is chosen. */
    fun announcedRefusal(): arcanum.engine.AnnouncedRefusal? {
        if (Legality.prohibitedAsProposed(this)) return arcanum.engine.AnnouncedRefusal.Prohibited
        val next = next()
        if (targetsByAnnounced && (untargeted(next) ?: slotWithoutTargets(next)) != null) return arcanum.engine.AnnouncedRefusal.Targets
        return arcanum.engine.AnnouncedRefusal.Objects.takeIf { total.parts.any { kp -> Costs.choosesByAnnounced(kp.part) && unpaid(kp) != null } }
    }

    /** Whether the player has, or could make, mana that can't be spent on this with what is chosen so far but may be with more ([mayOpen]). */
    val manaMayOpen: Boolean by lazy { Mana.limited(snap, player).any { !Mana.allowed(snap, player, it, itemId, total.hasX, total.hasColorless) && mayOpen(it) } }

    /** Whether [unit] may be spent on this with what is still to be chosen (CR 106.6): its restriction reads some of that ("only to cast spells with mana value 4 or greater", "a kicked spell"), or it
     * is for costs with {X} or {C} and one may still be added. An upper bound, as [mostFall]; an X already said counts as one that may yet be bigger. */
    fun mayOpen(unit: ManaUnit): Boolean {
        val e = snap.evaluator(player, self = unit.source)
        return (!unit.onlyCostsWithX || total.hasX || undecidedCosts().any { Costs.mentionsX(listOf(Costs.Contribution("undecided", it))) }) &&
            (unit.alsoCostsWithColorless && (total.hasColorless || undecidedCosts().any { Costs.mentionsColorless(it) }) ||
                unit.restriction.let { r -> r == null || mayMatch(r) { e.matches(it, itemId) } })
    }

    /** The costs that what isn't chosen yet may add (CR 601.2b): the optional ones, those of cards that may be spliced onto it, what a mode costs more, each option of an "A or B". */
    private fun undecidedCosts(): List<Cost> = additionalCosts.filter { (inst, m) -> m.optional && optionalTimes(inst) == null }.map { it.second.cost } +
        spliceable.filter { choices.costs[spliceKey(it.card)] == null && canChooseFor(it) }.map { it.mechanic.cost } +
        spliceable.filter { modesOpen(it) && (choices.costs[spliceKey(it.card)] as? NamedValue.Number)?.value != 0 }
            .flatMap { it.modes?.options.orEmpty().mapNotNull { mode -> mode.extraCost } + listOfNotNull(entwineOf(it)) } +
        (if (rightModesOpen) rightHalf?.modes?.options.orEmpty().mapNotNull { it.extraCost } else emptyList()) +
        (if (choices.names[MODES_ASKED] != null) emptyList() else instructions.modes?.options.orEmpty().mapNotNull { it.extraCost }) +
        total.parts.mapNotNull { it.part as? CostPart.OneOf }.flatMap { it.options }

    /** Whether this spell or ability may match [f] with what is still to be chosen: the parts of [f] that nothing chosen changes as it [matches] them now, any other maybe. */
    private fun mayMatch(f: ObjectFilter, matches: (ObjectFilter) -> Boolean): Boolean = when {
        fixedBeforeChoices(f) -> matches(f)
        f is ObjectFilter.And -> f.all.all { mayMatch(it, matches) }
        f is ObjectFilter.Or -> f.any.any { mayMatch(it, matches) }
        // No spell is an ability
        f is ObjectFilter.AbilityOf && isSpell -> false
        // CR 202.3e: only an X changes it
        f is ObjectFilter.ManaValue -> Costs.mentionsX(contributions) || matches(f)
        else -> true
    }

    /** Whether any reduction exists that may come to apply, whatever is left to choose (the cheap checks first: most cards a player can't pay have
     * nothing of this, on every look at their hand). */
    val anyReduction: Boolean get() {
        fun lower(m: Mechanic) = m is Mechanic.CostChange && m.change !is CostChange.More
        return (assistable > 0 && choices.assist?.amount == null) ||
            ownCostChange?.let { it !is CostChange.More } == true ||
            withGrantedAsSpell().any { inst -> (inst.ability as? Ability.Static)?.mechanics.orEmpty().any(::lower) } ||
            snap.view.game.rules.any { lower(it.mechanic) } ||
            // dmu sweep: an optional additional cost not decided yet that, paid, reduces the coloured mana (the Defilers, CR 601.2b, 601.2f)
            undecidedReductions().isNotEmpty() ||
            // stx chunk 05r: a permission's increase whose count reads what is chosen (Mavinda: unless the spell targets a creature you control)
            permission?.first?.costChange?.let(::mayLapse) == true
    }

    /** stx chunk 05r: an increase whose count isn't fixed: it may come to nothing with the choices still to make (CR 601.2c, 601.2f). */
    private fun mayLapse(change: CostChange): Boolean = change is CostChange.More && change.times !is Value.Fixed

    /** The coloured mana each optional additional cost still to be decided would take off, paid ("you may pay 2 life. Those spells cost {G}
     * less", CR 601.2b, 601.2f); one decided is in [total] already. */
    private fun undecidedReductions(): List<ManaCost> =
        additionalCosts.mapNotNull { (inst, m) -> m.reducesBy?.takeIf { m.optional && optionalTimes(inst) == null } }

    /**
     * The most the cost's mana can still fall by with what is known (CR 601.2f): every reduction that may come to apply, at its amount, or null when
     * one can't be bounded (its amount reads a choice, another player may assist). A reduction whose filter this can't come to match ([mayMatch]) doesn't
     * count, nor one that applies already by an amount that is fixed: it is in [total]. An upper bound: a search may stop when even this doesn't pay (deny
     * only with proof).
     */
    val mostFall: ManaCost? get() {
        if (assistable > 0 && choices.assist?.amount == null) return null
        val symbols = mutableListOf<ManaSymbol>()
        fun add(change: CostChange): Boolean {
            if (change is CostChange.More) return true
            val times = when (val t = change.times) {
                is Value.Fixed -> t.value
                // "costs {2} less for each card exiled this way": at most as many as the spell's own cost may take
                // jou chunk 04: "for each creature it targets": at most as many as it may target
                is Value.Count -> (t.objects as? arcanum.api.Objects.Bound)?.let { mostBoundByOwnCost(it.name) } ?: mostTargeted(t.objects) ?: return false
                else -> return false
            }
            repeat(times.coerceAtLeast(0)) { symbols += change.mana.symbols }
            return true
        }
        ownCostChange?.let { if (!add(it)) return null }
        undecidedReductions().forEach { symbols += it.symbols }
        // stx chunk 05r: a permission's increase that may lapse with the targets ("If that spell doesn't target a creature you control, it costs
        // {8} more"): all of it as it reads now
        permission?.first?.costChange?.takeIf(::mayLapse)?.let { symbols += Costs.expand(it, eval).symbols }
        withGrantedAsSpell().forEach { inst -> (inst.ability as? Ability.Static)?.mechanics.orEmpty().filterIsInstance<Mechanic.CostChange>().forEach { if (!add(it.change)) return null } }
        snap.view.game.rules.forEach { applied ->
            val m = applied.mechanic as? Mechanic.CostChange ?: return@forEach
            if (m.change is CostChange.More) return@forEach
            val e = snap.evaluator(applied.controller, self = applied.source, names = applied.names)
            if (!mayMatch(m.what) { e.matches(it, itemId) }) return@forEach
            // As [changes] takes it off already (the spell's own are counted above)
            if (applied.source != itemId && m.change.times is Value.Fixed && e.matches(m.what, itemId) && NextSpells.appliesTo(snap.state, applied.effect, e, itemId)) return@forEach
            if (!add(m.change)) return null
        }
        return ManaCost(symbols)
    }

    /**
     * The most objects the spell's own additional costs can bind under [name] (CR 601.2b, 601.2f: "As an additional cost to cast this spell,
     * you may exile any number of white cards from your hand. This spell costs {2} less to cast for each card exiled this way"): every card
     * in the zones a part takes them from, whatever it may choose (an upper bound, never a count of what matches); null when a part binding
     * [name] can't be bounded so (it takes from the battlefield or another player's zones, or is paid more than once). A spell
     * whose cost was searched with this unbounded tried every X up to [arcanum.engine.Options]' limit with every target on each
     * phone look at the hand (prod 2026-12-24: TjamTjam's March of Otherworldly Light froze the app at each Resolve).
     */
    private fun mostBoundByOwnCost(name: String): Int? {
        var most = 0
        var found = false
        for ((_, m) in additionalCosts) for (part in m.cost.parts) {
            val (what, zones) = when (part) {
                is CostPart.Exile -> if (part.preBind == name || part.postBind == name) part.what to (listOf(part.from) + part.alsoFrom) else continue
                is CostPart.Discard -> if (part.preBind == name || part.postBind == name) part.what to listOf(Zone.Hand) else continue
                else -> continue
            }
            if (m.repeatable || m.times != null || zones.any { it != Zone.Hand && it != Zone.Graveyard && it != Zone.Library }) return null
            val pool = zones.distinct().sumOf { z -> snap.state.zone(z, player).count { it != itemId } }
            val fixed = ((what as? arcanum.api.CostObjects.Choose)?.count as? Value.Fixed)?.value
            most += when (what) {
                is arcanum.api.CostObjects.Choose -> if (fixed != null) minOf(fixed, pool) else pool
                is arcanum.api.CostObjects.Self -> 1
                is arcanum.api.CostObjects.These -> return null
            }
            found = true
        }
        return most.takeIf { found }
    }

    // jou chunk 04
    /** The most objects [counted] can come to be where it counts permanents this targets ("costs {1} less to cast for each creature it targets", CR 601.2f): those of the types it names on the
     * battlefield, and no more than this may target; null where it counts anything else. */
    private fun mostTargeted(counted: arcanum.api.Objects): Int? {
        val terms = ((counted as? arcanum.api.Objects.Each)?.filter as? ObjectFilter.And)?.all ?: return null
        val types = terms.filter { it != ObjectFilter.TargetedBy(arcanum.api.Objects.Tested) }
        if (types.isEmpty() || types.size == terms.size || types.any { it !is ObjectFilter.Type || !fixedBeforeChoices(it) }) return null
        val there = snap.state.phasedIn.count { id -> types.all { eval.matches(it, id) } }
        return minOf(there, mostTargets ?: there)
    }

    /** The most targets this may have in all (CR 601.2c); null where that isn't known: any number of them, as many as a value says, some for each player, modes or cards spliced onto it that bring their own. */
    private val mostTargets: Int? get() {
        if (instructions.modes != null || instructions.spliced.isNotEmpty() || spliceable.isNotEmpty()) return null
        return instructions.targets.sumOf { slot -> (slot.max as? Value.Fixed)?.value?.takeIf { slot.perPlayer == null } ?: return null }
    }

    /** Whether a filter on the spell can't change with what is chosen while casting (an allow-list: its mana value can, with X, CR 202.3e; a term not
     * known here may). */
    private fun fixedBeforeChoices(f: ObjectFilter): Boolean = when (f) {
        ObjectFilter.Any, ObjectFilter.Colorless, ObjectFilter.Multicolored, ObjectFilter.Monocolored, ObjectFilter.XInManaCost, ObjectFilter.HasAdventure -> true
        is ObjectFilter.ColorCount -> true
        is ObjectFilter.And -> f.all.all(::fixedBeforeChoices)
        is ObjectFilter.Or -> f.any.all(::fixedBeforeChoices)
        is ObjectFilter.Not -> fixedBeforeChoices(f.filter)
        is ObjectFilter.Category, is ObjectFilter.Super, is ObjectFilter.InZone, is ObjectFilter.Named, is ObjectFilter.WasCast -> true
        is ObjectFilter.Type -> f.cardType is arcanum.api.CardTypeRef.Literal
        is ObjectFilter.Sub -> f.subtype is arcanum.api.SubtypeRef.Literal
        is ObjectFilter.OfColor -> f.color is arcanum.api.ColorRef.Literal
        is ObjectFilter.ControlledBy -> f.players == arcanum.api.PlayerFilter.You || f.players == arcanum.api.PlayerFilter.Opponent || f.players == arcanum.api.PlayerFilter.Any
        is ObjectFilter.OwnedBy -> f.players == arcanum.api.PlayerFilter.You || f.players == arcanum.api.PlayerFilter.Opponent || f.players == arcanum.api.PlayerFilter.Any
        is ObjectFilter.AbilityOf -> f.source?.let(::fixedBeforeChoices) ?: true
        is ObjectFilter.Is -> f.objects == arcanum.api.Objects.Self
        else -> false
    }

    /**
     * Whether a question still open may change what it costs at all, up or down (CR 601.2f): a cost change of its own or from
     * any object, a repeated or per-mode additional cost, a mode that costs more, an "A or B" cost, another player's assist.
     * Without any, every way through has the same cost and the first one says it.
     */
    val costMayVary: Boolean get() {
        fun change(m: Mechanic) = m is Mechanic.CostChange || (m is Mechanic.AdditionalCost && m.times != null) || m is Mechanic.AdditionalCostOf
        val any = assistable > 0 || ownCostChange != null ||
            withGrantedAsSpell().any { inst -> (inst.ability as? Ability.Static)?.mechanics.orEmpty().any(::change) } ||
            snap.view.game.rules.any { change(it.mechanic) } ||
            (instructions.modes?.options.orEmpty() + rightHalf?.modes?.options.orEmpty() + spliceable.flatMap { it.modes?.options.orEmpty() }).any { it.extraCost != null } || spliceable.any { entwineOf(it) != null } || additionalCosts.any { it.second.keyword == Keyword.Entwine.Kind || it.second.times != null || it.second.reducesBy != null } ||
            contributions.any { c -> c.cost.parts.any { it is CostPart.OneOf } } ||
            // Mana that rises with what is chosen ("{B}{B} for each creature type among them" read by a value)
            contributions.any { c -> c.cost.parts.any { it is CostPart.Mana && (it.times != null || it.x != null) } }
        if (!any) return false
        val q = next()
        return q != null && q !is Question.Pay
    }

    /** Whether the open slot's targets limit each other (CR 601.2c): the same controller or owner, a shared or differing quality, a
     * total, one for each: some candidates then stop being legal with others picked. */
    fun targetsLimitEachOther(key: String): Boolean = instructions.let { Targets.slots(it, choices.modes) }.any { s ->
        s.key == key.substringBefore(":") && arcanum.engine.action.Targeting.limitsEachOther(s.slot)
    }

    /** The objects chosen so far for cost parts that bind them, under their bound names (CR 601.2b, 601.2f: the
     * total cost is worked out after the costs' choices are announced, before they are paid). [reader]: the ability reading them: one of a
     * keyword's abilities reads only what that same instance of the keyword chose, not another instance's (emerge twice, reaudit cr 27, CR 607.1,
     * 607.5, 113.2c). */
    private fun chosenCostObjects(reader: AbilityOrigin? = null): Bindings {
        var b = Bindings.EMPTY
        val keyword = (reader as? AbilityOrigin.Expansion)?.keyword
        contributions.forEach { c ->
            // cr 52, CR 702.180a: the tap of the harmonize it is cast by is that instance's too
            val paidFor = ((c.printed?.ability ?: permission?.second?.takeIf { c.key == PERMISSION }) as? AbilityOrigin.Expansion)?.keyword
            if (keyword != null && paidFor != null && paidFor != keyword) return@forEach
            repeat(c.times) { t ->
                c.cost.parts.forEachIndexed { j, part ->
                    val ids = choices.names[OBJECTS + "${c.key}.$t.$j"] ?: return@forEachIndexed
                    val bindNames = when (part) {
                        is CostPart.Exile -> listOf(part.preBind, part.postBind)
                        is CostPart.PutOnBottomOfLibrary -> listOf(part.preBind, part.postBind)
                        is CostPart.PutIntoGraveyard -> listOf(part.preBind, part.postBind)
                        is CostPart.Sacrifice -> listOf(part.preBind, part.postBind)
                        is CostPart.Discard -> listOf(part.preBind, part.postBind)
                        is CostPart.ReturnToHand -> listOf(part.preBind, part.postBind)
                        // CR 702.180a: the creature tapped for harmonize
                        is CostPart.TapObjects -> listOf(part.bind)
                        else -> emptyList()
                    }
                    bindNames.filterNotNull().forEach { b = b.with(it, ids) }
                }
            }
        }
        return b
    }

    val total: TotalCost by lazy {
        val (increases, reductions, coloredOnlyReductions) = changes()
        val x = choices.announced.mapNotNull { (k, v) -> k.singleOrNull()?.let { it to v } }.toMap()
        // cr 15, CR 719.3b: a prototyped spell's mana cost is its prototype's, also in an escape cost "equal to the card's mana cost"
        val its = (if (prototyped) snap else plain).view[itemId]?.characteristics?.manaCost ?: plain.view[sourceId]?.characteristics?.manaCost
        // isd: "pay its mana cost" of an object the cost chose: read from the choice (CR 601.2b, 601.2f)
        val chosen by lazy { eval.with(eval.ctx.copy(names = eval.ctx.names.with(chosenCostObjects()))) }
        Costs.total(contributions, eval, x, its, { key -> (choices.names[ONE_OF + key] as? NamedValue.Number)?.value },
            increases, reductions, manaCostOf = { objects ->
                chosen.objects(objects).takeIf { it.isNotEmpty() }?.map { id -> plain.view[id]?.characteristics?.manaCost }
            }, xColors = xColors, coloredOnly = coloredOnlyReductions + additionalCosts.flatMap { (inst, m) ->
                // dmu: an optional additional cost that, paid, reduces the spell's coloured mana (the Defilers, CR 601.2f)
                val r = m.reducesBy ?: return@flatMap emptyList()
                List((if (m.optional) optionalTimes(inst) else 1) ?: 0) { r }
            })
    }

    /** The abilities effects give the next spells ("the next spell you cast this turn has improvise") still waiting for this
     * spell, keywords expanded: they apply as it is cast (CR 601.2f, 611.2f). */
    private fun grantedByNextSpells(): List<Ability> = snap.state.effects.values.filter { it.affects is arcanum.api.Affected.NextSpells }.flatMap { effect ->
        val granted = effect.mechanics.filterIsInstance<Mechanic.GainAbilities>().flatMap { it.abilities }
        if (granted.isEmpty()) return@flatMap emptyList()
        val e = snap.evaluator(effect.controller, self = effect.source, names = effect.names)
        if (!NextSpells.appliesTo(snap.state, effect.id, e, itemId)) return@flatMap emptyList()
        granted.flatMap { a -> (a as? Keyword)?.let { arcanum.api.KeywordExpansions.expand(it) } ?: listOf(a) }
    }

    /** Other ways to pay its mana (CR 702.51, 702.66, 702.126); an activated ability's own ways (blb gaps 2); ecl: also those
     * other objects give the spell ("Creature spells you cast have convoke", CR 601.2a); mh3: and those an effect gives the
     * next spell ("The next spell you cast this turn has improvise"). */
    val manaWays: List<ManaPaymentWay> by lazy {
        (if (!isSpell) (ability as? Ability.Activated)?.rules?.payManaBy.orEmpty() else
            (withGrantedAsSpell().map { it.ability } + grantedByNextSpells())
                .flatMap { (it as? Ability.Static)?.mechanics.orEmpty().filterIsInstance<Mechanic.PayManaBy>().map { m -> m.way } }) +
            // tla: one Waterbend for each generic mana of its waterbend costs (CR 701.67b; Mana.specialPayers)
            List(total.waterbend) { ManaPaymentWay.Waterbend }
    }

    /** ecl: the permission it is cast with lets mana be spent as though it were mana of any type (CR 609.4b); snc fixes: or as
     * though it were mana of any colour (not colorless); mh3: or only colorless mana as though it were mana of any colour. */
    val manaAsAnyColor: Mana.AsAnyColor get() = permission?.first.let { p ->
        when {
            // trk fixes: "mana of any type" pays {C} too (CR 106.1b, 609.4b)
            p?.manaAsAnyColor == true -> Mana.AsAnyColor.AnyType
            // snc fixes: "as though it were mana of any color": coloured mana still can't pay {C} (CR 106.1b, 609.4b)
            p?.manaAsAnyColorOnly == true -> Mana.AsAnyColor.All
            p?.colorlessAsAnyColor == true -> Mana.AsAnyColor.Colorless
            // khm chunk 08: only mana from snow sources (CR 609.4b)
            p?.snowAsAnyColor == true -> Mana.AsAnyColor.Snow
            else -> Mana.AsAnyColor.None
        }
    }

    /** snc fixes: cast for an alternative cost that lets only some mana be spent ("Spend only mana produced by Treasures to cast it
     * this way", [Mechanic.AlternativeCost.manaFrom]): only mana from sources matching it pays its costs. */
    val manaFrom: arcanum.api.ObjectFilter? get() = alternative?.second?.manaFrom

    // ogw chunk 01
    /** The mana that may pay it, and as what (CR 106.6, 609.4b). */
    val spending: Mana.Spending by lazy { spendingAt(snap) }

    /** [spending] with the board as it is in [board], this still on the Stack (its mana abilities may have changed it since, CR 601.2g). */
    fun spendingAt(board: Snapshot): Mana.Spending = Mana.Spending(board, player, itemId, manaAsAnyColor, total.hasX, manaFrom, total.hasColorless)

    /** "You can't spend mana to cast this spell": only its other ways pay (convoke, delve). */
    val cantSpendMana: Boolean = isSpell &&
        snap0Abilities().any { (it.ability as? Ability.Static)?.mechanics.orEmpty().any { m -> m == Mechanic.CantSpendMana } }

    /** ecl: the greatest X may be ("X can't be greater than the greatest toughness among creatures you control", CR 107.3a). */
    fun xMaximum(): Int? = if (xOnlyZero()) 0 else snap0Abilities().flatMap { (it.ability as? Ability.Static)?.mechanics.orEmpty() }
        .filterIsInstance<Mechanic.XAtMost>().minOfOrNull { maxOf(0, eval.value(it.max)) } // CR 107.1b

    /** stx chunk 03: a spell with {X} in its mana cost cast while paying neither that mana cost nor a cost that includes X (an alternative cost
     * without X, or without paying its mana cost): the only legal choice for X is 0 (CR 107.3b). soi chunk 04: the alternative cost may also be a
     * permission's ("Flashback {2}{R}", "for {2} rather than its mana cost") or an effect's (madness). An X in an additional cost only ("pay X
     * life") is its player's to choose however the spell is cast (CR 107.3a). */
    fun xOnlyZero(): Boolean = isSpell && !Legality.xChosen(permission?.first, alternative?.second) &&
        (plain.view[itemId]?.characteristics?.manaCost ?: snap0Face()?.manaCost)?.symbols?.any { it is arcanum.api.ManaSymbol.Variable } == true

    /** m12: the colours of the only mana that may be spent on this spell's X ("Spend only black mana on X.", CR 107.3a, 601.2h); null: any. */
    private val xColors: List<arcanum.api.Color>? get() = if (!isSpell) null else snap0Abilities().flatMap { (it.ability as? Ability.Static)?.mechanics.orEmpty() }
        .filterIsInstance<Mechanic.XPaidWith>().firstOrNull()?.colors

    /** The least X may be ("X can't be 0", CR 107.3). */
    private fun xMinimum(): Int = if (!isSpell) (ability as? Ability.Activated)?.rules?.minimumX ?: 0 // tla: an activated ability's own
        else snap0Abilities().flatMap { (it.ability as? Ability.Static)?.mechanics.orEmpty() }
            .filterIsInstance<Mechanic.XAtLeast>().filter { m -> m.castWith.let { it == null || castWith(it) } }.maxOfOrNull { it.min } ?: 0

    /** mid: cast with [kind]'s alternative cost, or with the permission that keyword gives ("If you cast this spell this way" after a flashback
     * cost, CR 702.34a). */
    private fun castWith(kind: arcanum.api.KeywordKind): Boolean {
        if (alternative?.second?.keyword == kind) return true
        val abilities = plain.view[itemId]?.characteristics?.abilities.orEmpty()
        return generateSequence(way.permission?.ability) { (it as? AbilityOrigin.Expansion)?.keyword }
            .any { origin -> (abilities.firstOrNull { it.origin == origin }?.ability as? Keyword)?.kind == kind }
    }

    /** CR 700.2e: when another player chooses the modes ("an opponent chooses one —") and several could, the controller first
     * picks which one. */
    private fun modesChooserQuestion(q: Question.Modes): Question? {
        if (q.modes.chooser == arcanum.api.Players.You || choices.names[PLAYER + modesChooserKey(q.splice)] != null) return null
        val among = eval.players(q.modes.chooser)
        return if (among.size > 1 && !Answers.noModes(this, q)) Question.Player(modesChooserKey(q.splice), among, AnnounceStage.Modes) else null
    }

    private fun modesChooserKey(splice: ObjectId?): String = CHOOSER + MODES_ASKED + (splice?.let { ":$it" } ?: "")

    /** Who chooses [modes], the spell's or ability's own or those of the text of the card [splice] (CR 700.2a, 700.2e): the controller unless the modes
     * name another player. */
    fun modesChooser(modes: arcanum.api.Modes? = instructions.modes, splice: ObjectId? = null): PlayerId {
        if (modes == null || modes.chooser == arcanum.api.Players.You) return player
        return (choices.names[PLAYER + modesChooserKey(splice)] as? NamedValue.Players)?.ids?.firstOrNull()
            ?: eval.players(modes.chooser).singleOrNull() ?: player
    }

    // ---- The next question

    fun next(): Question? {
        // CR 601.2b: modes, optional and additional costs, announced values; ecl: optional costs first when how many modes may be
        // chosen depends on them ("If this spell's additional cost was paid, choose both instead")
        val modesFirst = instructions.modes?.maxIf == null
        fun ownModes(): Question? = instructions.modes?.takeIf { choices.names[MODES_ASKED] == null }?.let { Question.Modes(it) }?.let { modesChooserQuestion(it) ?: it }
        // cr 71, CR 702.102b, 700.2a: then those of a fused split spell's right half
        fun rightModes(): Question? = rightHalf?.modes?.takeIf { rightModesOpen }?.let { Question.Modes(it, itemId) }?.let { modesChooserQuestion(it) ?: it }
        val rightFirst = rightHalf?.modes?.maxIf == null
        if (modesFirst) ownModes()?.let { return it }
        if (rightFirst) rightModes()?.let { return it }
        additionalCosts.forEach { (inst, m) -> if (m.optional && optionalTimes(inst) == null) return Question.OptionalCost(optionalKey(inst), m) }
        if (!modesFirst) ownModes()?.let { return it }
        if (!rightFirst) rightModes()?.let { return it }
        spliceable.forEach {
            val chosen = choices.costs[spliceKey(it.card)] as? NamedValue.Number
            if (chosen == null && canChooseFor(it)) return Question.Splice(spliceKey(it.card), it)
            // cr 54, CR 601.2b: a modal text's modes are chosen for it
            if (chosen?.value == 1 && modesOpen(it)) return Question.Modes(it.modes!!, it.card).let { q -> modesChooserQuestion(q) ?: q }
        }
        // CR 702.47b: the order the spliced cards' effects happen in, unless they are all the same text
        if (spliceOrder == null) spliced.let { cards -> if (cards.distinctBy { it.instructions }.size > 1) return Question.SpliceOrder(cards.map { it.card }) }
        // aer chunk 01: which of an ability's alternative costs is paid ([activationCost]), before X and the targets (CR 601.2b, 602.2b)
        total.parts.forEach { kp -> if (kp.key.startsWith(ALTERNATIVE)) (kp.part as? CostPart.OneOf)?.let { return Question.OneOf(kp.key, it, labels(it)) } }
        val announce = (instructions.announced + (if (Costs.mentionsX(contributions)) listOf("X") else emptyList())).distinct()
        announce.forEach { name -> if (name !in choices.announced) return Question.Announce(name, if (name == "X") xMinimum() else 0) }
        // grn fixes: choices the targets depend on, announced before them ("X target creatures of the creature type of your choice", CR 601.2c)
        (instructions.announcedChoices + choices.modes.flatMap { instructions.modes?.options?.getOrNull(it)?.instructions?.announcedChoices.orEmpty() })
            .forEach { c -> if (choices.names[c.bind] == null) return Question.CostChoice(ANNOUNCED_CHOICE + c.bind, CostPart.Choose(c.choice, c.bind), AnnounceStage.Targets) }
        // CR 601.2c: targets
        targetSlots().forEach { slot ->
            val forPlayers = slot.slot.perPlayer?.let { f -> snap.state.playersFrom(player).filter { eval.matches(f, it) } }
            if (forPlayers == null) {
                // rvr fixes: a target of an opponent's choice: the controller first picks which opponent chooses it (CR 601.2c; 801.5a's example)
                val chosenBy = slot.slot.chosenBy?.takeIf { arcanum.engine.action.Targeting.maxTargets(slot.slot, eval) != 0 }
                if (chosenBy != null && slot.key !in choices.targets && choices.names[PLAYER + CHOOSER + slot.key] == null) {
                    val among = snap.state.playersFrom(player).filter { eval.matches(chosenBy, it) }
                    if (among.isNotEmpty()) return Question.Player(CHOOSER + slot.key, among, AnnounceStage.Targets)
                }
                if (slot.key !in choices.targets) targetQuestion(slot, null)?.let { return it }
            } else forPlayers.forEach { p ->
                if (choices.names[PER_PLAYER + slot.key + ":" + p.value] == null) targetQuestion(slot, p)?.let { return it }
            }
        }
        // CR 601.2d: division
        targetSlots().forEach { slot ->
            val divided = slot.slot.divided ?: return@forEach
            val chosen = choices.targets[slot.key].orEmpty()
            if (chosen.size >= 2 && choices.divided.none { it.slot == slot.key }) {
                return Question.Divide(slot.key, eval.value(divided), chosen)
            }
        }
        // CR 601.2f–h: the total cost's choices; cr 55: those of a part that takes a tapped permanent last, as another part may tap it ([orTappedPaying])
        total.parts.sortedBy { Costs.takesTapped(it.part) }.forEach { kp ->
            val part = kp.part
            if (part is CostPart.OneOf) return Question.OneOf(kp.key, part, labels(part))
            // ecl: the choice is made before the parts that read it
            if (part is CostPart.Choose) {
                if (choices.names[part.bind] == null) return Question.CostChoice(kp.key, part)
                return@forEach
            }
            if (part is CostPart.ChoosePlayer) {
                if (choices.names[PLAYER + kp.key] == null) return Question.Player(kp.key, snap.state.playersFrom(player).filter { eval.matches(part.filter, it) })
                return@forEach
            }
            // jou fixes 3: what the mana may bring more of is chosen after it
            objectsQuestion(kp)?.let { q -> if (q !is Question.Objects || kp !in waiting) return q }
        }
        if (isManaAbility) manaChoiceQuestion()?.let { return it }
        if (isManaAbility) colorQuestion()?.let { return it }
        // CR 702.132a: before mana abilities are activated, another player may be chosen to pay part of the generic mana
        if (assistable > 0) {
            val a = choices.assist ?: return Question.Assist(snap.state.playersFrom(player).filter { it != player })
            if (assistingLeft) return if (total.hasMana && manaToPay.symbols.isNotEmpty()) Question.Pay(manaToPay) else null
            if (a.player != null && a.amount == null) return Question.AssistAmount(a.player, mostAssist(a.player))
            if (a.player != null && (a.amount ?: 0) > 0 && a.uses == null) return Question.AssistPay(a.player, assistCost(a.amount!!))
        }
        if (total.hasMana && manaToPay.symbols.isNotEmpty()) return Question.Pay(manaToPay)
        return null
    }

    /** Whether the payer picks the counters [part] removes one by one where there is a choice (CR 118.3, 601.2h): of which kinds when it names
     * none, from which of the objects when it takes them from among several. */
    fun picksCounters(part: CostPart.RemoveCounters): Boolean = part.kind == null || part.distributed

    /** mh3 sweep: where choosing the counters of [part] (a cost whose payer picks them, [picksCounters], keyed [key]) stands; null before its
     * objects are chosen. [every]: a counter that is the only one to pick is asked too, where its kind or its object is theirs to say. */
    fun counterProgress(key: String, part: CostPart.RemoveCounters, every: Boolean = false): CounterCosts.Progress? {
        val ids = when (val from = part.from) {
            arcanum.api.CostObjects.Self -> listOf(sourceId)
            is arcanum.api.CostObjects.These -> eval.objects(from.objects)
            is arcanum.api.CostObjects.Choose -> (choices.names[OBJECTS + key] as? NamedValue.Objects)?.ids ?: return null
        }
        val picks = (choices.names[COUNTERS + key] as? NamedValue.Names)?.names.orEmpty()
        return CounterCosts.progress(snap.state, ids, eval.value(part.amount), part.distributed, picks, part.kind, every && (part.kind == null || ids.distinct().size > 1)) { id ->
            snap.view[id]?.characteristics?.name ?: id.toString()
        }
    }

    /** Assist (CR 702.132a): the generic mana of the total cost another player may pay, also of a spell cast while something resolves
     * (CR 608.2g); 0 without assist. */
    val assistable: Int by lazy {
        if (!isSpell || withGrantedAsSpell().none { it.ability == Keyword.Assist }) 0
        else total.mana.genericMana
    }

    // m12
    /** What a player who pays [n] of the generic mana pays (CR 702.132a): the generic mana any mana may be spent on first, then that which only some
     * colours may ("Spend only black mana on X"). Mana of those colours they pay it all with is spent on that X first ([assistedOnX]). */
    internal fun assistCost(n: Int): ManaCost {
        val open = minOf(n, total.mana.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 0 })
        return Costs.normalize(listOf(ManaSymbol.Generic(open)) + total.mana.symbols.filterIsInstance<ManaSymbol.GenericOf>().take(n - open))
    }

    /** What each mana the assisting player pays with may be spent as; null while it isn't known (not paid yet, or paying asks something). */
    private val assistedWith: List<Set<arcanum.api.Color?>>? by lazy {
        val assist = choices.assist ?: return@lazy null
        val by = assist.player ?: return@lazy null
        val units = assist.spent ?: assist.uses?.let { Payment.assistMana(base, this, by, it) } ?: return@lazy null
        val spending = Mana.Spending(snap, by, itemId, xCost = total.hasX, manaFrom = manaFrom, colorlessCost = total.hasColorless)
        units.map { spending.payer(it, ManaUse.Life(-1)).colors }
    }

    /** The symbols of [cost] that only some colours may pay, by place, the assisting player's mana pays: as many as it can, as what is left is then the easiest
     * to pay (no rule says which generic mana they pay); the fewest they must have paid while [assistedWith] isn't known. */
    private fun assistedOnX(cost: ManaCost): Set<Int> {
        val restricted = cost.symbols.withIndex().filter { it.value is ManaSymbol.GenericOf }.ifEmpty { return emptySet() }
        val with = assistedWith?.toMutableList()
            ?: return restricted.take((assistPaid - (cost.genericMana - restricted.size)).coerceAtLeast(0)).map { it.index }.toSet()
        return restricted.filter { (_, s) -> with.indexOfFirst { colors -> (s as ManaSymbol.GenericOf).colors.any { it in colors } }.let { i -> if (i >= 0) with.removeAt(i); i >= 0 } }
            .map { it.index }.toSet()
    }

    /** [Payment.checkAssist]. */
    fun checkAssist(player: PlayerId, uses: List<arcanum.engine.decision.ManaUse>) = Payment.checkAssist(base, this, player, uses)

    /** Whether the mana [q] asks of the assisting player could be paid now (CR 118.3). */
    fun mayAssist(q: Question.AssistPay): Boolean = Mana.mayPay(snap, q.player, q.cost, itemId, xCost = total.hasX, manaFrom = manaFrom, colorlessCost = total.hasColorless)

    // cr 71
    /** The most of [assistable] that [player], chosen to assist, could pay now (CR 118.3): only that much can be said to be paid. */
    private fun mostAssist(player: PlayerId): Int =
        (assistable downTo 1).firstOrNull { mayAssist(Question.AssistPay(player, assistCost(it))) } ?: 0

    /** CR 800.4f: the player chosen to assist left the game: "that cost is not paid", so their part is 0 and the caster pays the
     * whole cost; nobody else is asked. */
    val assistingLeft: Boolean get() = choices.assist?.player?.let { base.player(it).lost } == true && choices.assist?.spent == null

    /** The generic mana the assisting player pays (CR 702.132a): 0 when nobody assists or they left the game (CR 800.4f). */
    val assistPaid: Int get() = if (assistingLeft) 0 else choices.assist?.amount ?: 0

    /** The total mana cost the caster pays: less the generic mana an assisting player pays (CR 702.132a). */
    val manaToPay: ManaCost get() = notAssisted(total.mana)!!

    /** [cost] less what the assisting player pays; null when what they pay with doesn't pay that much of it. */
    private fun notAssisted(cost: ManaCost): ManaCost? {
        if (assistPaid == 0) return cost
        val onX = assistedOnX(cost)
        var left = assistPaid - onX.size
        return ManaCost(cost.symbols.mapIndexedNotNull { i, s ->
            if (i in onX) return@mapIndexedNotNull null
            if (s !is ManaSymbol.Generic || left == 0) return@mapIndexedNotNull s
            val taken = minOf(left, s.amount)
            left -= taken
            if (s.amount - taken > 0) ManaSymbol.Generic(s.amount - taken) else null
        }).takeIf { left == 0 || cost === total.mana }
    }

    // cr 45
    /** [manaToPay], then what the caster may pay instead of it ([TotalCost.orMana]). */
    val waysToPay: List<ManaCost> by lazy {
        listOf(manaToPay) + total.orMana.mapNotNull(::notAssisted)
    }

    /** [uses], an answer to the payment of [manaToPay], as they pay [way] of [waysToPay]; null when they can't. */
    fun usesFor(way: ManaCost, uses: List<ManaUse>): List<ManaUse>? = Costs.movedLife(uses, manaToPay, way)

    /** The payment to suggest among those [of] suggests for each of [waysToPay] (with the player's [picks]), as [Costs.suggested]. */
    fun suggested(vararg picks: List<ManaUse>, of: (ManaCost, List<List<ManaUse>>) -> Mana.Suggestion): Mana.Suggestion = Costs.suggested(waysToPay, picks.toList(), of)

    /**
     * Why the cast or activation can't be finished whatever is chosen from here (CR 601.2c, 601.2h, 119.4), or null:
     * the [next] question is a target slot without enough legal targets (later slots may depend on earlier targets or
     * on X, so they are checked as they come), or a cost part of the total known so far has too few objects to use (or
     * objects that can't reach the total it asks), an "A or B" cost has no payable option, or it asks more life, energy
     * or cards to mill than there are (values not announced yet count as 0). Mana is paid with a decision and isn't
     * checked here.
     */
    fun blocker(next: Question? = next()): String? {
        untargeted(next)?.let { return it }
        if (next is Question.Modes && !someModeWorks(next)) return "No mode can be chosen with what it needs (CR 700.2, 601.2c)"
        total.parts.forEach { kp ->
            // ecl: the parts after a choice not made yet may depend on it ("behold two creatures of that type")
            if (kp.part is CostPart.Choose && choices.names[kp.part.bind] == null) return null
            unpaid(kp)?.let { return it }
        }
        if (!distinctObjectsSuffice()) return "No object can pay two parts of the cost (CR 601.2h)"
        return null
    }

    /** Why the targets [next] asks can't be chosen (CR 601.2c), or null: too few are legal, or there is too little to divide among them (CR 601.2d). */
    private fun untargeted(next: Question?): String? = when {
        next !is Question.Target -> null
        next.options.size < next.min -> tooFewTargets(next)
        next.max != null && next.max < next.min -> "Too little to divide among the targets of ${next.slot.key}"
        else -> null
    }

    /** Why the part [kp] of the cost can't be paid as far as it is known, or null. */
    private fun unpaid(kp: KeyedPart): String? {
        val part = kp.part
        if (part is CostPart.OneOf) return if (part.options.none { option -> Answers.payable(this, option.parts) }) "None of ${labels(part)} can be paid" else null
        // tdm: objects a cost names by a value still to be announced ("Sacrifice a creature you control with mana value X") are
        // checked once it is (CR 601.2b before 601.2h)
        val unannounced = instructions.announced.any { it !in choices.announced } &&
            Costs.readsX(kotlinx.serialization.json.Json.encodeToString(CostPart.serializer(), part))
        if (unannounced) return null
        if (choices.names[OBJECTS + kp.key] == null) {
            choiceOf(kp)?.let { choice -> shortfall(choice)?.takeIf { !mayGrow(part, choice) } }?.let { return it }
        }
        return if (Answers.payable(this, listOf(part))) null else "Can't pay ${Costs.describe(part)}"
    }

    /** That [next] has too few legal targets (CR 601.2c), in the words a host reads; they say so when nothing at all is one: its only target
     * slot finds none ([arcanum.engine.CastScreen.NOTHING_TO_TARGET]). */
    fun tooFewTargets(next: Question.Target): String = "Not enough legal targets for ${next.slot.key}: ${next.options.size} of ${next.min}" +
        if (next.options.isEmpty() && next.slot.slot.perPlayer == null && targetSlots().size == 1) ", ${arcanum.engine.CastScreen.NOTHING_TO_TARGET}" else ""

    /** Why no pick among the objects [choice] offers can pay its cost part (CR 118.3, 601.2h): too few of them, or all together don't have what
     * it asks of the picked ones (different qualities, a total); null when one can. */
    fun shortfall(choice: Costs.ObjectChoice): String? {
        if (choice.options.size < choice.min) return "Not enough to ${choice.text.lowercase()}: ${choice.options.size} of ${choice.min}"
        // mh3 fixes: "with four or more card types among them": all the options together must have them
        choice.distinct?.let { d ->
            if (eval.distinct(d.quality, choice.options) < d.atLeast) return "Not ${d.atLeast} different ${d.quality} among them"
        }
        choice.total?.let { t ->
            val most = choice.options.sumOf { eval.property(t.property, it).coerceAtLeast(0) }
            if (most < eval.value(t.atLeast)) return "Their total ${arcanum.engine.decision.Texts.property(t.property)} can't reach ${eval.value(t.atLeast)}"
            // lci chunk 09: "with total mana value X": some of them must add up to exactly X
            if (t.exactly && Costs.exactSubset(choice.options, choice.min, eval.value(t.atLeast)) { eval.property(t.property, it) } == null)
                return "No choice adds up to a total ${arcanum.engine.decision.Texts.property(t.property)} of exactly ${eval.value(t.atLeast)}"
        }
        return null
    }

    // cr 37
    /** [choice] for [part], a cost that takes a tapped permanent ("returning a tapped creature you control to its owner's hand", CR 702.188a), with the untapped
     * ones that another part of the cost taps ([tappedByParts]) or paying the mana can tap (for mana, convoke, improvise): mana abilities come before costs are
     * paid and those are paid in any order (CR 601.2g, h), so it is tapped by the time it is returned. Without such a part the payment must then tap it
     * ([owedTaps]). */
    fun orTappedPaying(part: CostPart, choice: Costs.ObjectChoice): Costs.ObjectChoice {
        if (!Costs.takesTapped(part)) return choice
        val byParts = tappedByParts(open = true)
        if (!paysMana && byParts.isEmpty()) return choice
        val untapped = snap.state.phasedIn.filter { it !in choice.options && snap.board.controller(it) == player && (it != sourceId || it in byParts) &&
            snap.state.obj(it)?.tapped == false }
        if (untapped.isEmpty()) return choice
        val anyState = Costs.objectChoice(snap, player, if (isSpell) itemId else null, Costs.withoutTapped(part), eval, tappedByCost)?.options.orEmpty().toSet()
        val tappable = untapped.filter { it in anyState && (it in byParts || owedTaps(listOf(it)) != null) }
        return if (tappable.isEmpty()) choice else choice.copy(options = choice.options + tappable)
    }

    // cr 55
    /** The permanents parts of the cost tap ({T}, "tap an untapped creature you control", teamwork): those chosen for them, and with [open] those that can still be
     * chosen for a part nothing is chosen for yet. */
    private fun tappedByParts(open: Boolean): Set<ObjectId> = total.parts.flatMap { kp ->
        when (val part = kp.part) {
            CostPart.TapSelf -> listOf(sourceId)
            is CostPart.TapObjects -> (choices.names[OBJECTS + kp.key] as? NamedValue.Objects)?.ids
                ?: if (!open) emptyList() else Costs.objectChoice(snap, player, if (isSpell) itemId else null, part, eval, tappedByCost)?.takeIf { it.max != 0 }?.options.orEmpty()
            else -> emptyList()
        }
    }.toSet()

    private val paysMana: Boolean get() = total.hasMana && manaToPay.symbols.isNotEmpty()

    /** The untapped permanents chosen for a cost that takes tapped ones ([orTappedPaying]) and that no other part of it taps: the payment has to tap them. */
    private val toTap: List<ObjectId> get() = total.parts.filter { Costs.takesTapped(it.part) }
        .flatMap { (choices.names[OBJECTS + it.key] as? NamedValue.Objects)?.ids.orEmpty() }.filter { snap.state.obj(it)?.tapped == false }
        .let { ids -> if (ids.isEmpty()) ids else ids - tappedByParts(open = false) }

    /** Uses of a payment, with the player's own picks [picked] and none of [removed], that tap each of [ids] for it; empty when nothing has to be tapped or the
     * picks do it, null when no payment does. */
    fun owedTaps(ids: List<ObjectId> = toTap, picked: List<ManaUse> = emptyList(), removed: List<ManaUse> = emptyList()): List<ManaUse>? {
        if (ids.isEmpty()) return emptyList()
        if (!paysMana) return null
        return waysToPay.firstNotNullOfOrNull { way -> usesFor(way, picked)?.let { owedTaps(way, ids, it, usesFor(way, removed).orEmpty()) } }
    }

    /** [owedTaps] as [cost] is paid. */
    private fun owedTaps(cost: ManaCost, ids: List<ObjectId>, picked: List<ManaUse>, removed: List<ManaUse>): List<ManaUse>? {
        val kept = reserved.let { it.copy(leaving = it.leaving + ids) }
        val all = Mana.options(snap, player, cost, itemId, manaWays, manaAsAnyColor, kept, xCost = total.hasX, lifeBarred = lifeBarred, manaFrom = manaFrom,
            colorlessCost = total.hasColorless).filter { it !in removed && (!cantSpendMana || it is ManaUse.Special) }
        val pins = mutableListOf<ManaUse>()
        ids.forEach { id ->
            if (picked.any { taps(it, id) }) return@forEach
            pins += all.firstOrNull { use -> taps(use, id) && Mana.suggest(snap, player, cost, itemId, manaWays, !cantSpendMana, manaAsAnyColor, kept, picked + pins + use, removed,
                xCost = total.hasX, lifeBarred = lifeBarred, manaFrom = manaFrom, colorlessCost = total.hasColorless).isNotEmpty() } ?: return null
        }
        return pins
    }

    /** Whether [use] taps [id] as it pays. */
    private fun taps(use: ManaUse, id: ObjectId): Boolean = when (use) {
        is ManaUse.Special -> use.way != ManaPaymentWay.ExileFromGraveyard && id in use.objects
        is ManaUse.Ability -> use.source == id && Mana.tapsItself(snap, use)
        else -> false
    }

    /** [choice] for [kp] without the objects another part of its [Costs.usesOf] takes: those chosen for it, and (aer sweep) those it names
     * ("Sacrifice this creature, Sacrifice a creature"). */
    private fun notUsedByOthers(kp: KeyedPart, choice: Costs.ObjectChoice): Costs.ObjectChoice {
        val uses = Costs.usesOf(kp.part) ?: return choice
        val used = total.parts.filter { it.key != kp.key && Costs.usesOf(it.part) == uses }.flatMap(::objectsFor).toSet()
        return if (used.isEmpty()) choice else choice.copy(options = choice.options.filter { it !in used })
    }

    /** The objects [kp] is paid with: those chosen for it or those it names. */
    private fun objectsFor(kp: KeyedPart): List<ObjectId> = when (val what = Costs.objectsOf(kp.part)) {
        arcanum.api.CostObjects.Self -> listOf(sourceId)
        is arcanum.api.CostObjects.These -> if (Costs.mayBeNone(what.objects)) emptyList() else eval.objects(what.objects)
        else -> (choices.names[OBJECTS + kp.key] as? NamedValue.Objects)?.ids.orEmpty()
    }

    // cr 73
    /** CR 601.2h: the parts of the total cost, paid in any order, to pay before those that move an object ("return a creature you control to its owner's hand"): what taps that object for
     * another (teamwork), or takes counters from it. */
    val beforeMoving: Set<String> by lazy {
        val (moving, others) = total.parts.partition { Costs.usesOf(it.part) == Costs.Uses.Moves }
        val moved = moving.flatMap(::objectsFor).toSet()
        if (moved.isEmpty()) emptySet() else others.filter { kp -> objectsFor(kp).any { it in moved } }.map { it.key }.toSet()
    }

    // cr 62
    /** The cards a cost discarding at random picks among (CR 701.9b), those the other parts don't take, as they are paid before it (CR 601.2h); null for any other part. */
    private fun randomDiscard(kp: KeyedPart): Costs.ObjectChoice? = Costs.randomDiscard(snap, player, setOf(itemId, sourceId), kp.part, eval)

    /** CR 601.2h: whether the parts still to choose objects for can each have their least number of different objects
     * ([Costs.eachHasItsOwn], within each [Costs.usesOf]), but for those the mana may bring objects for. */
    fun distinctObjectsSuffice(): Boolean = sufficeFor(total.parts.filter { it !in waiting && !randomMayGrow(it) })

    private fun sufficeFor(some: List<KeyedPart>): Boolean {
        val open = some.filter { kp -> Costs.usesOf(kp.part) != null && choices.names[OBJECTS + kp.key] == null }
        return open.groupBy { Costs.usesOf(it.part) }.values.all { parts ->
            parts.size < 2 && parts.none { (it.part as? CostPart.Discard)?.random == true } || Costs.eachHasItsOwn(parts.flatMap { kp ->
                val choice = randomDiscard(kp) ?: Costs.objectChoice(snap, player, if (isSpell) itemId else null, kp.part, eval, tappedByCost)?.let { notUsedByOthers(kp, orTappedPaying(kp.part, it)) }
                    ?: return@flatMap emptyList()
                List(choice.min) { choice.options }
            })
        }
    }

    /**
     * CR 700.2a, 601.2b: a mode that couldn't choose its targets (a slot needing targets with too few legal ones) can't be chosen.
     * A slot whose options can't be judged yet (it reads a value announced later) doesn't rule the mode out: "target creature with mana value X or less" is chosen before X is (CR 601.2b).
     */
    private fun modeWithoutTargets(mode: arcanum.api.Mode): Boolean {
        // Its targets depend on a choice announced after the modes (CR 601.2b, 601.2c)
        if (mode.instructions.announcedChoices.isNotEmpty()) return false
        val open = !xOnlyZero() && ((instructions.announced + mode.instructions.announced).any { it !in choices.announced } || Costs.mentionsX(contributions) && "X" !in choices.announced)
        // jou chunk 05: the mode's targets are chosen together, one about another's or different from it only as it leaves enough (CR 601.2c), and so with the targets of
        // the spell itself that the mode's are about
        val own = mode.instructions.targets.map { SlotOf("${it.name}@mode", it, 0) }
        val before = instructions.targets.map { SlotOf(it.name, it, null) }.filter { b -> own.none { it.slot.name == b.slot.name } && own.any { Targets.readsTargetsOf(it, b) } }
        var slots = (before + own).filter { s -> s.slot.onlyIf?.let { holdsAsCast(it) } ?: true }
        if (open) slots.filter { Costs.READS_ANNOUNCED in Targets.written(it.slot) }.let { unknown ->
            slots = slots.filter { s -> s !in unknown && unknown.none { Targets.readsTargetsOf(s, it) } }
        }
        if (slots.none { it.modePosition != null }) return false
        return runCatching { !laterTargets(slots).canAllBeChosen() }.getOrDefault(false)
    }

    // jou sweep
    /** CR 700.2a: whether the modes [some] of the spell or ability can have their targets together; taken as so where they depend on what is announced later ([modeWithoutTargets]). */
    fun modesFit(some: List<Int>): Boolean {
        if (some.size < 2 || some.any { instructions.modes?.options?.getOrNull(it)?.instructions?.announcedChoices?.isNotEmpty() == true }) return true
        val slots = Targets.slots(instructions, some).filter { s -> s.slot.onlyIf?.let { holdsAsCast(it) } ?: true }
        if (slots.any { Costs.READS_ANNOUNCED in Targets.written(it.slot) }) return true
        return runCatching { laterTargets(slots).canAllBeChosen() }.getOrDefault(true)
    }

    /** The targets of [slots], none chosen yet, as they limit each other ([arcanum.engine.action.LaterTargets]). */
    private fun laterTargets(slots: List<SlotOf>): arcanum.engine.action.LaterTargets {
        fun reading(p: PlayerId?, seen: Map<String, List<TargetRef>>) =
            eval.with(eval.ctx.copy(slotPlayer = p, names = seen.entries.fold(eval.ctx.names) { n, (k, v) -> n.with(k, NamedValue.Targets(v)) }))
        return arcanum.engine.action.LaterTargets(slots, playersFor = { f -> snap.state.playersFrom(player).filter { eval.matches(f, it) } },
            options = { s, p, seen -> Targets.options(snap, reading(p, seen), itemId, if (isSpell) null else sourceId, s.slot).filterNot { ref ->
                s.slot.distinctFrom.any { other -> ref in seen[other].orEmpty() } } },
            evaluator = ::reading)
    }

    /** For modes of which one may be chosen: whether some available mode leaves the next question answerable. */
    private fun someModeWorks(q: Question.Modes): Boolean {
        val d = decision(q, DecisionId("check")) as Decision.Modes
        if (d.min != 1) return true
        return d.options.filter { it.available }.any { m ->
            val after = Plan(base, c.copy(choices = Answers.apply(this, q, arcanum.engine.decision.Answer.Modes(listOf(m.index)))))
            after.blocker() == null
        }
    }

    /**
     * Why a target slot still to come can't have its targets whatever is chosen before it (CR 601.2c), or null: too few are legal, or they can't be chosen together. Only of
     * slots that read neither the targets of an earlier slot nor a value not announced yet (those are seen as they come, [blocker]), once the modes and the optional
     * costs are chosen ([next] is past them). A single slot that is [next] itself is left to [blocker].
     */
    fun slotWithoutTargets(next: Question?): String? {
        if (next == null || next.stage == AnnounceStage.Modes) return null
        // Nothing is judged before a choice the targets depend on is announced ("creatures of the creature type of your choice", CR 601.2c): that is [next] itself
        if (next is Question.CostChoice && next.key.startsWith(ANNOUNCED_CHOICE)) return null
        val open = targetSlots().filter { it.key !in choices.targets }
        if (open.isEmpty() || open.size == 1 && next is Question.Target) return null
        val announced = instructions.announced.all { it in choices.announced } && (!Costs.mentionsX(contributions) || "X" in choices.announced)
        for (s in open) {
            val reads = Targets.written(s.slot)
            if (!announced && Costs.READS_ANNOUNCED in reads || open.any { it.key != s.key && Targets.isAbout(reads, it.slot.name) }) continue
            // One for each of several players: each is asked in turn (CR 601.2c)
            s.slot.perPlayer?.let { f -> snap.state.playersFrom(player).filter { eval.matches(f, it) }.forEach { p -> untargeted(targetQuestion(s, p))?.let { return it } } }
            if (s.slot.perPlayer != null) continue
            val q = targetQuestion(s, null) ?: continue
            untargeted(q)?.let { return it }
            if (!arcanum.engine.action.Targeting.possible(s.slot, q.options, q.min, eval)) return "Not enough legal targets for ${s.key}: ${q.options.size} of ${q.min}"
        }
        return null
    }

    /** Whether a target slot still to come may have more to choose from the more is chosen for [q]: it is about the targets of [q]'s slot ("two target artifacts their controllers control"),
     * or for an optional cost about how many times one was paid. */
    fun opensLaterSlots(q: Question): Boolean = Targets.slots(instructions, choices.modes).any { s ->
        s.key !in choices.targets && if (q is Question.Target) s.key != q.slot.key && Targets.isAbout(Targets.written(s.slot), q.slot.slot.name) else "\"times-paid\"" in Targets.written(s.slot)
    }

    /** jou chunk 05: whether what a slot still to come can target depends on the targets chosen for the open slot [key] (CR 601.2c): one of its candidates may leave none. */
    fun laterSlotsRead(key: String): Boolean {
        val slots = targetSlots()
        val open = slots.firstOrNull { it.key == key.substringBefore(":") } ?: return false
        return slots.any { it.key !in choices.targets && it.key != open.key && Targets.readsTargetsOf(it, open) }
    }

    /** CR 601.2d: a divided amount with a single target in its slot goes all to that target, without asking. */
    fun wholeShares(): List<arcanum.engine.state.DividedShare> = targetSlots().mapNotNull { slot ->
        val divided = slot.slot.divided ?: return@mapNotNull null
        val chosen = choices.targets[slot.key].orEmpty().singleOrNull() ?: return@mapNotNull null
        if (choices.divided.any { it.slot == slot.key }) null else arcanum.engine.state.DividedShare(slot.key, chosen, eval.value(divided))
    }

    /** The ways to pay [part] as their buttons say them: what each takes, with its objects and amount ("Sacrifice a creature", "Pay 5 life"), or
     * its parts' names where there are no words for it. */
    private fun labels(part: CostPart.OneOf): List<String> = arcanum.engine.decision.Texts.toldApart(part.options.map { way ->
        arcanum.engine.decision.CostWords.of(way) { eval.value(it) } ?: way.parts.joinToString(", ") { label(it) } })

    // cr 56
    /** Whether way [i] of [q] could be paid now (CR 118.3): what it takes ([Answers.payable]), and of an activation's own and alternative costs
     * ([activationCost]) the mana too, so that a free one alone isn't asked about. */
    fun canPay(q: Question.OneOf, i: Int): Boolean = Answers.payable(this, q.part.options[i].parts) &&
        (!q.key.startsWith(ALTERNATIVE) || arcanum.engine.Options.payableYet(withWay(q, q.labels[i])))

    private fun withWay(q: Question.OneOf, label: String): Plan = Plan(base, c.copy(choices = Answers.apply(this, q, arcanum.engine.decision.Answer.Option(label))))

    /** aer fixes: the ways of [q] that can't be paid now (CR 118.3), by what they take ([Answers.payable]) or by their mana (no payment may exist,
     * [arcanum.engine.Options.payableYet]), when one of its ways is [Answers.askedAnyway]; else none is said ([Decision.ChooseOption.unpayable]). */
    private fun unpayableWays(q: Question.OneOf): List<String> =
        if (q.part.options.none { Answers.askedAnyway(it.parts) }) emptyList()
        else q.labels.filterIndexed { i, label ->
            !Answers.payable(this, q.part.options[i].parts) ||
                !arcanum.engine.Options.payableYet(withWay(q, label))
        }

    /** aer chunk 01: the name of a cost part [arcanum.engine.decision.CostWords] has no words for: [Costs.describe], but the counters a cost removes
     * named with their number ("Remove a loyalty counter"), and a total to tap for ("Tap creatures", crew) said of what is tapped. */
    private fun label(part: CostPart): String = when {
        part is CostPart.RemoveCounters && part.kind != null -> {
            val kind = arcanum.engine.resolution.Effects.counterLabel(part.kind!!)
            val n = eval.value(part.amount)
            if (n == 1) "Remove ${if (kind.first() in "aeiou") "an" else "a"} $kind counter" else "Remove $n $kind counters"
        }
        part is CostPart.TapObjects && (part.what as? arcanum.api.CostObjects.Choose)?.total != null -> "Tap creatures"
        else -> Costs.describe(part)
    }

    /** reaudit cr 10: the player each target of a per-player slot was chosen for ([StackItem.targetPlayers]), in the order they were asked. */
    private fun targetPlayers(): Map<String, List<PlayerId>> = choices.targets.keys.mapNotNull { key ->
        base.playersFrom(player).flatMap { p ->
            (choices.names[PER_PLAYER + key + ":" + p.value] as? NamedValue.Targets)?.refs.orEmpty().map { p }
        }.takeIf { it.isNotEmpty() }?.let { key to it }
    }.toMap()

    private fun targetQuestion(slot: SlotOf, forPlayer: PlayerId?): Question.Target? {
        // cr 34, CR 700.2d, 702.47d: a slot of a chosen mode or a spliced card reads the targets of its own part's slots by their names
        val chosen = if (slot.modePosition == null) choices.targets else Targets.others(slot, Targets.slots(instructions, choices.modes), choices.targets)
        val e = eval.with(eval.ctx.copy(slotPlayer = forPlayer, names = if (slot.modePosition == null) eval.ctx.names
            else chosen.entries.fold(eval.ctx.names) { n, (k, v) -> n.with(k, NamedValue.Targets(v)) }))
        val min = e.value(slot.slot.min)
        val max = arcanum.engine.action.Targeting.maxTargets(slot.slot, e)
        val options = Targets.options(snap, e, itemId, if (isSpell) null else sourceId, slot.slot).filterNot { ref ->
            slot.slot.distinctFrom.any { other -> chosen[other].orEmpty().contains(ref) }
        }
        val chooser = (choices.names[PLAYER + CHOOSER + slot.key] as? NamedValue.Players)?.ids?.firstOrNull()
        // m19 sweep: "For each opponent, gain control of target permanent that player controls." on a spell or activated ability, as a
        // triggered ability's (resolution Casts): a player with nothing to choose gets no target while another player has one (CR 601.2c);
        // with nothing for any player the slot can't be chosen and the spell can't be cast
        val perPlayer = slot.slot.perPlayer
        if (forPlayer != null && perPlayer != null && options.isEmpty() && min > 0 && snap.state.playersFrom(player).any { p ->
                p != forPlayer && eval.matches(perPlayer, p) &&
                    Targets.options(snap, eval.with(eval.ctx.copy(slotPlayer = p)), itemId, if (isSpell) null else sourceId, slot.slot).isNotEmpty()
            }) return Question.Target(slot, forPlayer, options, 0, max, chooser)
        return Question.Target(slot, forPlayer, options, min, max, chooser)
    }

    /**
     * mh3 fixes: a mana ability's choice of objects its mana is counted from ("Reveal any number of cards with {X} in their mana cost in
     * your hand. Add {C}{C} for each card revealed this way"): asked with the activation, the choice its key under [OBJECTS], as the ability
     * resolves at once (CR 605.3b) and its mana is added from it ([Payment] binds it before adding the mana).
     */
    private fun manaChoiceQuestion(): Question.Objects? {
        val a = ability as? Ability.Activated ?: return null
        manaChoices(a).forEach { (i, step) ->
            val key = "$MANA_CHOICE$i"
            if (choices.names[OBJECTS + key] != null) return@forEach
            val choice = step.choice as arcanum.api.Choice.Objects
            val options = eval.inZonesOf(choice.filter).filter { snap.state.obj(it) != null && eval.matches(choice.filter, it) }
            return Question.Objects(key, Costs.ObjectChoice(options, eval.value(choice.min), choice.max?.let { eval.value(it) },
                arcanum.engine.decision.ChoiceQuestion.of(a, emptyList(), step), null))
        }
        return null
    }

    private fun colorQuestion(): Question? {
        val a = (ability as? Ability.Activated ?: return null).let { it.copy(instructions = Mana.numbersInPlace(it.instructions)) }
        a.instructions.steps.forEachIndexed { i, step ->
            val add = (step as? Step.Do)?.effect as? Effect.AddMana ?: return@forEachIndexed
            if (add.mana.kind !is ManaKind.Choose && add.mana.kind !is ManaKind.AsCouldProduce) return@forEachIndexed
            if (!Mana.addsToActivator(step)) return@forEachIndexed // cr 75: each who gets it chooses as it is added
            val key = "$COLOR$i"
            val chosen = (choices.names[key] as? NamedValue.Colors)?.colors.orEmpty()
            // "In any combination of colors": a colour for each mana, else one for all of it
            val combination = (add.mana.kind as? ManaKind.Choose)?.combination == true
            // war chunk 04: "two mana of different colors": all of its colours are one answer (owner, 2026-12-23)
            val different = combination && (add.mana.kind as? ManaKind.Choose)?.different == true
            if (choices.names[key] != null && (!combination || different)) return@forEachIndexed
            val choosing = Mana.withChosenColors(a, step)
            val yields = Mana.yields(snap, player, sourceId, a.copy(instructions = a.instructions.copy(steps = listOf(choosing))), manaNames())
            if (combination && chosen.size >= yields.sumOf { it.choices }) return@forEachIndexed
            // thb chunk 07a: an amount that depends on the colour chosen: every colour is offered (CR 605.3b)
            val offered = Mana.colorsChosenFirst(snap, player, sourceId, a.copy(instructions = a.instructions.copy(steps = listOf(choosing))),
                manaNames()) ?: yields.flatMap { it.colors }.filterNotNull().distinct()
            // CR 106.7: "any type … could produce": colourless is one of the types to choose from where it could make it
            val colorless = add.mana.kind is ManaKind.AsCouldProduce && yields.any { null in it.colors }
            val types = offered.size + if (colorless) 1 else 0
            // "Mana of the chosen color" has nothing left to choose
            if (types < 2 && (!every || types == 0 || Mana.colorSaid(choosing))) return@forEachIndexed
            // CR 106.1a: as many different colours as it makes mana (no more mana than colours to choose from, Mana.yields)
            return if (different) Question.ManaColors(key, offered, yields.sumOf { it.choices }) else Question.ManaColor(key, offered, colorless)
        }
        return null
    }

    /** [names] and the objects chosen for costs under the names they get as they were (`preBind`), before paying: what
     * a mana ability's mana sees ("any type the sacrificed land could produce", CR 605.3b, 608.2h). */
    fun manaNames(): Bindings = total.parts.fold(names) { b, kp ->
        val pre = when (val part = kp.part) {
            is CostPart.Sacrifice -> part.preBind
            is CostPart.Discard -> part.preBind
            is CostPart.Exile -> part.preBind
            is CostPart.PutOnBottomOfLibrary -> part.preBind
            is CostPart.PutIntoGraveyard -> part.preBind
            is CostPart.ReturnToHand -> part.preBind
            else -> null
        }
        val chosen = choices.names[OBJECTS + kp.key] as? NamedValue.Objects
        if (pre != null && chosen != null) b.with(pre, chosen) else b
    }

    /** cr 14: how often [m], an additional cost with [Mechanic.AdditionalCost.times], is paid. Entwine's is once when all modes are chosen instead of just
     * the number the card says, which the expansion can't see (CR 702.42a, 601.2f). */
    fun timesOf(m: Mechanic.AdditionalCost): Int =
        if (m.keyword != Keyword.Entwine.Kind) eval.value(m.times!!)
        else instructions.modes?.let { modes -> if (choices.modes.size == modes.options.size && choices.modes.size > printedModes(modes)) 1 else 0 } ?: 0

    private fun moreModes(modes: arcanum.api.Modes): Boolean = modes.maxIf != null && holdsAsCast(modes.maxIf!!)

    /** The most modes that may be chosen by what the card says, entwine aside. */
    private fun printedModes(modes: arcanum.api.Modes): Int {
        val printed = if (moreModes(modes)) modes.maxIfCount ?: modes.max else modes.max
        // msh: "choose up to X"
        return modes.maxCount?.let { minOf(printed, maxOf(modes.min, eval.value(it))) } ?: printed
    }

    /** The decision that asks [q]. */
    fun decision(q: Question, id: DecisionId): Decision = when (q) {
        is Question.Modes -> {
            // cr 54: a spliced text's modes are asked about its card
            val chosenBefore = if (q.splice != null) emptyList() else snap.state.obj(sourceId)?.castOrNone?.modesChosen.orEmpty()
            // znr chunk 05: "{1}: Choose one that hasn't been chosen this turn —": the modes this object chose this turn (CR 700.2)
            val chosenThisTurn = if (!q.modes.onlyUnchosenThisTurn) emptySet() else snap.state.obj(sourceId)?.uses?.modeTurns.orEmpty()
                .filter { it.turn == snap.state.turn.number }.mapNotNull { it.key.toIntOrNull() }.toSet()
            val raised = moreModes(q.modes)
            val counted = printedModes(q.modes)
            // CR 702.42a: entwine lets every mode be chosen instead of the printed number ([timesOf]: then its cost is added)
            // cr 56: a spliced text's own entwine is for the modes of that text
            val entwine = if (q.splice != null) spliceable.firstOrNull { it.card == q.splice }?.let(::entwineOf) != null
                else additionalCosts.any { it.second.keyword == arcanum.api.Keyword.Entwine.Kind }
            val printed = if (entwine) maxOf(counted, q.modes.options.size) else counted
            // ecl: "Choose one. If …, choose both instead": exactly that many
            // dsk backfill: "choose one or more instead" keeps the minimum (CR 700.2d)
            // reaudit fixes 02: "choose any number instead" may be none (CR 107.1c)
            val min = if (raised && q.modes.minIfCount != null) q.modes.minIfCount!!
                else if (raised && q.modes.min == q.modes.max && !q.modes.upToMaxIf) counted else q.modes.min
            val options = q.modes.options.mapIndexed { i, m ->
                ModeOption(i, m.text, available = !(q.modes.onlyUnchosen && i in chosenBefore) && i !in chosenThisTurn && !modeWithoutTargets(m), pawprints = m.pawprints)
            }
            // jou sweep, CR 700.2a: no more modes than can have their targets together
            val max = if (q.splice != null) printed else arcanum.engine.action.LaterTargets.mostModes(instructions, options.filter { it.available }.map { it.index }, printed, ::modesFit)
                .let { if (it < printed) maxOf(it, min) else printed }
            Decision.Modes(id, modesChooser(q.modes, q.splice), q.splice ?: sourceId, options, min, max, q.modes.repeatable, pawprintLimit = q.modes.pawprintLimit,
                fewerThanAll = counted.takeIf { max > it + 1 })
        }
        is Question.OptionalCost -> if (q.mechanic.repeatable) Decision.ChooseNumber(id, player, sourceId, 0, null)
            // CR 601.2b, 601.2h: a cost that can't be paid now (a kicker's sacrifice while sacrificing to cast is barred) can only be declined
            else Decision.May(id, player, sourceId, "Pay the ${q.mechanic.keyword?.text ?: "optional"} cost?", q.mechanic.cost,
                payable = Answers.optionalPayable(this, q.mechanic.cost.parts))
        is Question.Splice -> Decision.May(id, player, sourceId, "Splice ${q.splice.name} onto it?", q.splice.mechanic.cost)
        is Question.SpliceOrder -> Decision.ChooseObjects(id, player, sourceId, q.cards, q.cards.size, q.cards.size, Decision.ChooseObjects.ORDER_SPLICED)
        is Question.Announce -> Decision.Announce(id, player, sourceId, q.name, q.min)
        // dgm: "any target chosen at random": the host picks one of the legal targets (a die with a side for each)
        is Question.Target -> if (q.slot.slot.atRandom) Decision.Random(id, player, sourceId, arcanum.engine.decision.RandomKind.Die(q.options.size, 1))
            else Decision.Targets(id, q.chooser ?: player, sourceId, q.slot.key + (q.forPlayer?.let { ":$it" } ?: ""), q.options, q.min, q.max)
        is Question.Divide -> Decision.Divide(id, player, sourceId, q.amount, q.among, minEach = 1)
        // CR 118.3, 601.2h: an option that can't be paid isn't one; aer fixes: but told where one is asked about though it may be the only one left
        is Question.OneOf -> if (q.part.options.any { Answers.askedAnyway(it.parts) }) Decision.ChooseOption(id, player, sourceId, q.labels, unpayable = unpayableWays(q))
            else Decision.ChooseOption(id, player, sourceId, q.labels.filterIndexed { i, _ -> canPay(q, i) })
        is Question.CounterPick -> Decision.ChooseOption(id, player, sourceId, q.labels, "Choose a counter to remove")
        is Question.Objects -> Decision.ChooseObjects(id, player, sourceId, q.choice.options, q.choice.min, q.choice.max, q.choice.text,
            q.choice.total?.let { arcanum.api.Total(it.property, arcanum.api.Value.Fixed(eval.value(it.atLeast)), it.exactly) },
            cost = total.parts.firstOrNull { it.key == q.key }?.at)
        is Question.ManaColor -> Decision.ChooseColor(id, player, sourceId, q.among, q.colorless)
        is Question.ManaColors -> Decision.ChooseColors(id, player, sourceId, q.among, q.count, q.count)
        is Question.Player -> Decision.ChoosePlayer(id, player, sourceId, q.among)
        is Question.Assist -> Decision.ChooseOption(id, player, sourceId, listOf(NOBODY) + q.among.map { it.value }, ASSIST)
        is Question.AssistAmount -> Decision.ChooseNumber(id, q.player, sourceId, 0, q.max)
        // CR 702.132a, 106.6: the assisting player spends mana to cast this spell: mana restricted to such spells may pay
        is Question.AssistPay -> Mana.suggestion(snap, q.player, q.cost, itemId, emptyList(), xCost = total.hasX, manaFrom = manaFrom, colorlessCost = total.hasColorless).let { s ->
            Decision.ManaPayment(id, q.player, sourceId, q.cost, Mana.options(snap, q.player, q.cost, itemId, emptyList(), xCost = total.hasX, manaFrom = manaFrom, colorlessCost = total.hasColorless),
                s.uses, keptOpen = s.keptOpen)
        }
        // eoe: objects chosen with the costs ("choose a creature you control or a warped creature card you own in exile", CR 601.2f)
        is Question.CostChoice -> (q.part.choice as? arcanum.api.Choice.Objects)?.let { choice ->
            val at = total.parts.firstOrNull { it.key == q.key }?.at
            val printed = at?.ability?.let { origin -> snap.view[itemId]?.characteristics?.abilities?.firstOrNull { it.origin == origin }?.ability } ?: ability
            Decision.ChooseObjects(id, player, sourceId, costChoiceObjects(choice), eval.value(choice.min), choice.max?.let { eval.value(it) },
                arcanum.engine.decision.Texts.sentence(printed, "choose", "Choose"), cost = at)
        } ?: Decision.ChooseSubtype(id, player, sourceId, (q.part.choice as? arcanum.api.Choice.CreatureTypeAmong)?.among)
        is Question.Pay -> if (cantSpendMana) {
            Decision.ManaPayment(id, player, sourceId, q.cost, Mana.options(snap, player, q.cost, itemId, manaWays, manaAsAnyColor, reserved, xCost = total.hasX, lifeBarred = lifeBarred, manaFrom = manaFrom)
                .filter { it is ManaUse.Special || it is ManaUse.Life }, suggested { cost, _ -> Mana.suggestion(snap, player, cost, itemId, manaWays, canSpendMana = false, reserved = reserved, pinned = owedTaps().orEmpty(), xCost = total.hasX, lifeBarred = lifeBarred, manaFrom = manaFrom, last = payLast) }.uses,
                orCosts = waysToPay.drop(1))
        } else Mana.options(snap, player, q.cost, itemId, manaWays, manaAsAnyColor, reserved, xCost = total.hasX, lifeBarred = lifeBarred, manaFrom = manaFrom).let { options ->
            val suggested = suggested { cost, _ -> Mana.suggestion(snap, player, cost, itemId, manaWays, anyColor = manaAsAnyColor, reserved = reserved, pinned = owedTaps().orEmpty(), xCost = total.hasX, lifeBarred = lifeBarred, manaFrom = manaFrom, last = payLast) }
            // jou fixes 3: one after which the rest of the cost can be paid
            val uses = if (!needsMana) suggested.uses else AfterMana.payment(this).uses ?: suggested.uses
            Decision.ManaPayment(id, player, sourceId, q.cost, options, uses,
                costChoices = Mana.costChoices(snap, player, options), keptOpen = suggested.keptOpen, orCosts = waysToPay.drop(1))
        }
    }

    /** emn fixes, I-D18: whether [key]'s cost chooses cards of the payer's hand while there are any: that none of them fits is for the payer to say. */
    fun choosesFromHand(key: String): Boolean = snap.state.cardsIn(arcanum.api.Zone.Hand, player).isNotEmpty() &&
        when (val part = total.parts.firstOrNull { it.key == key }?.part) {
            is CostPart.Discard, is CostPart.Reveal, is CostPart.Action -> true
            is CostPart.Exile -> part.from == arcanum.api.Zone.Hand || arcanum.api.Zone.Hand in part.alsoFrom
            is CostPart.PutOnBottomOfLibrary -> part.from == arcanum.api.Zone.Hand
            is CostPart.PutIntoGraveyard -> part.from == arcanum.api.Zone.Hand
            else -> false
        }

    /** [choosesFromHand] of a choice made with the costs ([costChoiceObjects]). */
    fun choosesFromHand(choice: arcanum.api.Choice.Objects): Boolean = eval.inZonesOf(choice.filter).any { snap.state.obj(it)?.zone == arcanum.api.Zone.Hand }

    /** eoe: the objects a [CostPart.Choose] of objects may choose, in the zones its filter names (the battlefield otherwise). */
    fun costChoiceObjects(choice: arcanum.api.Choice.Objects): List<ObjectId> =
        eval.inZonesOf(choice.filter).filter { snap.state.obj(it) != null && eval.matches(choice.filter, it) }

    companion object {
        /** The target slot of an Aura spell (CR 303.4a) and of a bestowed spell (CR 702.103b). */
        const val ENCHANT_SLOT = arcanum.api.Keyword.Enchant.SLOT
        /** The key of the additional cost of the permission a spell is cast by. */
        private const val PERMISSION = "perm"

        /** The text of the choice of a player to assist (CR 702.132a). */
        const val ASSIST = "Choose a player to assist"

        /** Assist's "no player" option (CR 702.132a: "you may choose another player"). */
        const val NOBODY = "nobody"

        // Keys in [arcanum.engine.decision.Choices.names] the casting flow keeps for itself; [publicNames] drops them.
        const val MODES_ASKED = "\$modes"
        /** Under this in [arcanum.engine.decision.Choices.costs]: the cards spliced onto the spell in the order their effects happen (CR 702.47b). */
        const val SPLICE_ORDER = "splice-order"
        const val ONE_OF = "\$oneof:"
        /** aer chunk 01: the key of the part offering an ability's own cost and its alternative costs ([activationCost]). */
        const val ALTERNATIVE = "alternative"
        /** The key under which the place of the chosen one of [activationCosts] is kept. */
        const val ALTERNATIVE_CHOSEN = "$ONE_OF$ALTERNATIVE.0.0"
        /** blb: the player chosen for a [CostPart.ChoosePlayer] cost, by its key. */
        const val PLAYER = "\$player:"
        const val OBJECTS = "\$objects:"
        /** mh3 sweep: under this + a cost part's key, the labels of the counters picked for it so far ([Question.CounterPick]). */
        const val COUNTERS = "\$counters:"
        const val PER_PLAYER = "\$per-player:"
        /** rvr: under [PLAYER] + this + a slot's key, the player who chooses that slot's targets ([arcanum.api.TargetSlot.chosenBy]). */
        const val CHOOSER = "\$chooser:"
        /** grn fixes: the key of the question asking a choice announced before the targets ([arcanum.api.Instructions.announcedChoices]) */
        const val ANNOUNCED_CHOICE = "\$announced-choice:"
        const val COLOR = "\$color:"
        /** mh3 fixes: under [OBJECTS] + this + a step's index, the objects a mana ability's choice step chose ([manaChoices]). */
        const val MANA_CHOICE = "\$mana-choice:"

        /** mh3 fixes: the steps of mana ability [a] that choose objects its mana is counted from, by index: chosen by its controller
         * from the zones its filter names (not from other objects) before a step adding mana that reads the choice (CR 605.3b). */
        fun manaChoices(a: Ability.Activated): List<Pair<Int, Step.Choose>> = a.instructions.steps.withIndex().mapNotNull { (i, step) ->
            val choose = step as? Step.Choose ?: return@mapNotNull null
            val choice = choose.choice as? arcanum.api.Choice.Objects ?: return@mapNotNull null
            if (choice.from != null || choice.distinct != null || choice.onePer != null || choice.totalAtMost != null || choice.oneEach != null) return@mapNotNull null
            if (choose.chooser != arcanum.api.Players.You) return@mapNotNull null
            val bound = "Bound(name=${choose.bind})"
            val read = a.instructions.steps.drop(i + 1).any { ((it as? Step.Do)?.effect as? Effect.AddMana)?.toString()?.contains(bound) == true }
            if (read) i to choose else null
        }

        fun publicNames(names: Bindings): Bindings = Bindings(names.values.filterKeys { !it.startsWith("$") })


        /** The [Mechanic.MayPlay] a [arcanum.engine.input.Permission] names, with its origin: in an effect object, in a
         * static ability of its source, or of the card itself (now on the Stack, D41). */
        fun permissionMechanic(snap: Snapshot, p: arcanum.engine.input.Permission): Pair<Mechanic.MayPlay, AbilityOrigin?>? {
            p.effect?.let { e -> return snap.state.effects[e]?.mechanics?.filterIsInstance<Mechanic.MayPlay>()?.firstOrNull()?.let { it to null } }
            val source = p.source ?: return null
            val current = snap.state.obj(source)?.id ?: (source as? ObjectId.Card)?.card?.let { snap.state.current(it)?.id } ?: return null
            val inst = snap.view[current]?.characteristics?.abilities?.firstOrNull { it.origin == p.ability }
            val ability = inst?.ability ?: p.ability?.let { grantedByEffect(snap, it) }
            val m = (ability as? Ability.Static)?.mechanics?.filterIsInstance<Mechanic.MayPlay>()?.firstOrNull() ?: return null
            return m to (inst?.origin ?: p.ability)
        }

        /** A keyword an effect granted the card ("gains flashback until end of turn"): the card on the Stack is a new
         * object the effect doesn't apply to (CR 400.7), so the permission is read from the effect itself. */
        private fun grantedByEffect(snap: Snapshot, origin: AbilityOrigin): Ability? {
            val expansion = origin as? AbilityOrigin.Expansion ?: return null
            val from = expansion.keyword as? AbilityOrigin.FromEffect ?: return null
            val gain = snap.state.effects[from.effect]?.mechanics?.getOrNull(from.mechanic) as? Mechanic.GainAbilities ?: return null
            val keyword = gain.abilities.getOrNull(from.index) as? Keyword ?: return null
            return arcanum.engine.view.KeywordMeanings.expand(keyword).getOrNull(expansion.index)
        }
    }
}

/** The keywords whose abilities count the payments made for their own instance of the keyword only (CR 702.56b, 702.157b, 702.153b, 702.78b, 702.175b; cr 49:
 * blitz, 702.152b). */
private val COUNTED_PER_INSTANCE = setOf<arcanum.api.KeywordKind>(Keyword.Replicate.Kind, Keyword.Squad.Kind, Keyword.Casualty.Kind, Keyword.Conspire, Keyword.Offspring.Kind,
    Keyword.Blitz.Kind)

/** cr 49: the instance of [keyword] that the ability [inst], one of those the keyword stands for, belongs to, where payments count for their own instance only. */
internal fun instanceOf(inst: AbilityInstance, keyword: arcanum.api.KeywordKind?): String? =
    (inst.origin as? AbilityOrigin.Expansion)?.keyword?.key?.takeIf { keyword in COUNTED_PER_INSTANCE }

/** cr 18: the additional cost [m] of ability [inst], paid [times] times, as the spell remembers it. */
internal fun paidCost(inst: AbilityInstance, m: Mechanic.AdditionalCost, times: Int): arcanum.engine.state.PaidCost {
    val origin = inst.origin as? AbilityOrigin.Expansion
    return arcanum.engine.state.PaidCost(m.keyword, times, costIndex = origin?.index?.takeIf { m.keyword == Keyword.Kicker.Kind },
        instance = if (m.keyword == null) inst.origin.givenBy else instanceOf(inst, m.keyword))
}
