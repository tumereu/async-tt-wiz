package arcanum.engine.mana

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CostPart
import arcanum.api.CostObjects
import arcanum.api.Effect
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaPaymentWay
import arcanum.api.ManaProduction
import arcanum.api.ManaSymbol
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.isManaAbility
import arcanum.engine.casting.Legality
import arcanum.engine.casting.Plan
import arcanum.engine.casting.Snapshot
import arcanum.engine.decision.AnnounceStage
import arcanum.engine.decision.Announced
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Choices
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.KeptOpen
import arcanum.engine.decision.ManaUse
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Bindings
import arcanum.engine.state.ManaUnit
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityInstance
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.Characteristics
import arcanum.engine.view.Functioning

/**
 * Mana (CR 106, 107.4, 601.2g–h, 605): the mana abilities a player can use, what they add, paying a cost with pool
 * mana, mana abilities and other ways (convoke, delve, improvise, Phyrexian life), and the suggested payment (§7.8)
 * shown in [arcanum.engine.decision.Decision.ManaPayment].
 *
 * Every mana ability may be used while paying (CR 605.3a): a [Source] says what one activation takes (its own mana, life,
 * objects, damage it deals you) and adds. Three questions are asked of them, never mixed up: [verdict], whether a payment
 * can exist at all (denied only with proof: any search stopped early, or a source that can't be read, answers "maybe");
 * [suggest], Autotap's convenience, which never decides whether something can be cast; [options], what a player may pick
 * by hand.
 */
internal object Mana {
    /**
     * One activation of a mana ability and what it takes (CR 605.3a): [yields] per mana-adding step, [bonus] what triggered
     * mana abilities add when it taps for mana (CR 605.1b).
     */
    data class Source(
        val id: ObjectId,
        val origin: AbilityOrigin,
        val ability: Ability.Activated,
        val yields: List<Yield>,
        /** How much using it costs in options kept open (§7.8): lower is used first. */
        val penalty: Int,
        /** Uses the source up (tap or sacrifice it): one such ability of it at a time, but one that taps it and then one that only takes it away ([excludes]). */
        val exclusive: Boolean,
        /** The mana its own cost asks ("{1}, {T}: Add {W}{U}"), paid from the mana the payment has by then. */
        val ownCost: ManaCost? = null,
        // cr 49
        /** [ownCost] is another way to pay its own cost than the first ([activationCosts]): the same use for the payer ([ManaUse.Ability]), what pays it showing which it was. */
        val otherWay: Boolean = false,
        /** Life its own cost pays (CR 119.4: only with that much life). */
        val life: Int = 0,
        // ogw fix 9
        /** The symbols of its own mana cost that 2 life each pays, counted in [life] and not in [ownCost] ([ManaUse.Ability.lifeFor]). */
        val lifeFor: ManaCost? = null,
        /** Damage it deals its controller, or life it makes them lose, as it resolves (an effect, not a cost: CR 118.3, 119.4
         * limit only paid life, so it counts even when lethal): as its text says ([LifeTotals] what comes of it). */
        val damage: Int = 0,
        /** Autotap's order (owner, castability §4): 0 nothing given up, 1 damage or life, 2 sacrifices and other things used up. */
        val tier: Int = 0,
        /** Other objects its cost taps. */
        val taps: Set<ObjectId> = emptySet(),
        /** Objects its cost moves away (itself or others): each only once in a payment; they may tap for mana first. */
        val leaves: Set<ObjectId> = emptySet(),
        /** The answers its activation asks, in order, beside a colour (what its cost uses, an amount). */
        val answers: List<Answer> = emptyList(),
        // ogw sweep
        /** The answers its mana asks as it is made, after a colour: the order of what replaces it, where that decides its type (CR 616.1). */
        val order: List<Answer.Replacement> = emptyList(),
        /** How many times it can be used in one payment (counters, energy, a limit each turn). */
        val limit: Int = 1,
        val bonus: List<Yield> = emptyList(),
        // ogw fix 14
        /** Its tap sets off a triggered mana ability that does more, or triggers less, than is read here ([Follow]): [bonus] and [does] are only what its text says at most, and what a payment
         * comes to is found by playing it ([PlayedMana]). */
        val played: Follow = Follow.Read,
        /** What it adds or takes can't be read from the state (an X it announces, mana inside a "may pay"): not searched, so a
         * search that doesn't find a way can't deny (it may be the way); a player can still pick it by hand. */
        val unknown: Boolean = false,
        /** Only some of the objects its cost could use were tried: a search that doesn't find a way can't deny. */
        val partial: Boolean = false,
        /** [partial], and what it adds reads which objects they are ("an amount of {R} equal to the sacrificed artifact's mana value"): others may make more. */
        val readsObjects: Boolean = false,
        /** Energy counters its own cost pays: all that are used pay from the same ones (CR 107.14, 118.3). */
        val energy: Int = 0,
        // ogw fix 10, 11, 13
        /** What it does to the life of its controller as it resolves, then what the triggered mana abilities do that its tap sets off (CR 605.4a), in that order: what costs life may be paid with
         * more of it than they have now (CR 119.4), or with less. [damage] is all of it that is damage or life they lose. */
        val does: List<LifeStep> = emptyList(),
        // ogw fix 12
        /** Where one of those amounts reads the life its controller has ("Pay half your life"): the parts of its cost that pay life, as much as they are with other life than now. */
        val reads: List<LifeAmount>? = null,
        // ogw fix 13
        /** Only its uses whose mana has a type of each of these sets (true) or none (false): where a triggered mana ability that changes life asks for a type of mana (CR 106.12a), each of the
         * ways that set off the same ones is a source of its own. */
        val whenMade: Map<Set<Color?>, Boolean> = emptyMap(),
        // ogw fixes
        /** Its cost needs its source where it is when it is paid: to tap or untap it, or for its counters. One that doesn't can be activated and its source then go for the mana
         * of its own cost: on the Stack it exists apart from its source (CR 113.7a, 601.2g-h, 602.2a, b). */
        val needsItself: Boolean = false,
        /** cr 19: the label of an ability used up that may be activated only as though it hadn't been (CR 702.177b): one in a payment. */
        val again: arcanum.api.AbilityLabel? = null,
    ) {
        // ogw fix 12
        /** The life it costs whatever life its controller has. */
        val sureLife: Int get() = if (reads == null) life else 2 * (lifeFor?.symbols?.size ?: 0)
        /** It costs life, now or with other life than now. */
        val paysLife: Boolean get() = life > 0 || reads.orEmpty().isNotEmpty()
        /** They may gain life of it, as its text says. */
        val gains: Boolean get() = does.any { it is LifeStep.Gain }
        /** The life its controller has may be another once it has been used. */
        val changesLife: Boolean get() = paysLife || does.isNotEmpty() || reads != null
        val colors: Set<Color?> get() = yields.flatMap { it.colors }.toSet()
        val amount: Int get() = yields.sumOf { it.amount } + bonus.sumOf { it.amount }
        /** Its cost taps (or untaps) the source itself. */
        val tapsItself: Boolean get() = CostPart.TapSelf in ability.cost.parts || CostPart.UntapSelf in ability.cost.parts
        /** Whether only one of this and [other], abilities of the same object, can be used in a payment: two that tap it, or two that take it away. One that taps it and one that takes it away
         * without tapping it can both be, the first before the second (CR 601.2g, 605.3a: a creature token tapped for mana, then sacrificed for mana). */
        fun excludes(other: Source): Boolean = exclusive && other.exclusive && (tapsItself == other.tapsItself || id in leaves && id in other.leaves)
        /** Interchangeable with [other] in a search: only one of two such needs trying first. */
        fun alike(other: Source) = exclusive && other.exclusive && ownCost == other.ownCost && life == other.life && damage == other.damage &&
            taps.isEmpty() && other.taps.isEmpty() && answers.isEmpty() && other.answers.isEmpty() && (leaves - id).isEmpty() && (other.leaves - other.id).isEmpty() &&
            leaves.isEmpty() == other.leaves.isEmpty() && tapsItself == other.tapsItself && needsItself == other.needsItself && penalty == other.penalty && played == other.played && limit == other.limit && again == other.again && energy == other.energy && does == other.does && whenMade == other.whenMade &&
            reads == null && other.reads == null &&
            yields.map { it.colors to it.amount } == other.yields.map { it.colors to it.amount } && bonus.map { Triple(it.colors, it.amount, it.ifMade) } == other.bonus.map { Triple(it.colors, it.amount, it.ifMade) } &&
            bonus.map { it.combination to it.different } == other.bonus.map { it.combination to it.different } &&
            yields.map { it.snow } == other.yields.map { it.snow } && yields.map { it.production } == other.yields.map { it.production }
    }

    // ogw fix 14
    /** How much of what a triggered mana ability does is read from its text: all of it; all but how often it triggers (CR 603.2h, 603.4), so never more mana or life than read; or less. */
    enum class Follow { Read, Limited, Played }

    /** [amount] mana, each one of [colors] (null: colourless); [choice]: the player picks one of [colors] for all of it, or with
     * [combination] one for each, with [different] no two alike (CR 106.1a). ogw fixes: [each]: how much mana each colour chosen for a combination is ("it produces twice as much
     * of that mana instead", CR 106.12b); [ifMade], of what a triggered mana ability adds: only when the ability that triggers it makes one of these types (CR 106.12a). */
    data class Yield(val colors: List<Color?>, val amount: Int, val choice: Boolean, val production: ManaProduction, val snow: Boolean, val combination: Boolean = false,
        val different: Boolean = false, val each: Int = 1, val ifMade: Set<Color?>? = null) {
        /** How many colours are chosen for a [combination]. */
        val choices: Int get() = amount / each
    }

    /** What the other costs of the cast use (CR 601.2g comes before 601.2h): the targets and the cost are locked by then. */
    data class Reserved(
        /** Objects the cost taps: they can't also tap for mana. */
        val tapped: Set<ObjectId> = emptySet(),
        /** Objects the cost moves away: they may tap for mana first, but can't also be sacrificed for mana. */
        val leaving: Set<ObjectId> = emptySet(),
        // ogw fixes
        /** Objects the cost needs where they are for something else (their counters, to untap or reveal them): as [leaving], they can't go for mana. */
        val needed: Set<ObjectId> = emptySet(),
        // ogw fix 12
        /** Life each part of the cost pays after the mana abilities have run (damage from a mana ability comes first, CR 601.2g, 601.2h), in the order they are paid. */
        val life: List<LifeAmount> = emptyList(),
        // cr 69
        /** Objects the rest of the cost puts into the payer's graveyard: exiled from there they pay for delve, whatever they were tapped for before (CR 601.2h, 702.66a). */
        val delved: Set<ObjectId> = emptySet(),
    ) {
        /** Whether the objects of [use] can pay so although they have been tapped: ones in [delved]. */
        fun delves(use: ManaUse.Special): Boolean = use.way == ManaPaymentWay.ExileFromGraveyard && delved.containsAll(use.objects)
        /** All of [life] with the life there is now. */
        val paidLife: Int get() = life.sumOf { it.now }
        /** The part of [life] that is as much whatever life there is. */
        val sureLife: Int get() = life.sumOf { if (it.varies) 0 else it.now }
        /** Whether [id] can't also be moved away for mana (CR 601.2g, h). */
        fun keeps(id: ObjectId): Boolean = id in tapped || id in leaving || id in needed

        companion object { val NONE = Reserved() }
    }

    /** Whether a payment can be found: with the uses that make it, proven impossible, or not known (treated as possible). */
    sealed interface Verdict {
        data class Found(val uses: List<ManaUse>) : Verdict
        data object None : Verdict
        data object Maybe : Verdict
    }

    /** Something that can pay one mana symbol (or one generic mana): pool mana, a convoking creature, a delved card. */
    data class Payer(val colors: Set<Color?>, val snow: Boolean, val use: ManaUse, val unit: ManaUnit? = null)

    // ---- Mana abilities

    /** The mana abilities of [id] in its characteristics (CR 605.1a), granted ones included. */
    fun manaAbilities(snap: Snapshot, id: ObjectId): List<AbilityInstance> =
        snap.view[id]?.characteristics?.abilities.orEmpty().filter { it.ability is Ability.Activated && it.ability.isManaAbility() }

    /** Whether [player] may activate [instance] of [id] now as far as its source and cost go (CR 602.2, 602.5, 605.3a); cr 41: its own cost, or
     * [instead] (CR 118.9). ogw fix 10: [life]: the life they may have by the time they pay life ([lifeReach]), theirs now unless given. */
    fun canActivate(snap: Snapshot, player: PlayerId, id: ObjectId, instance: AbilityInstance, instead: arcanum.api.Cost? = null,
        life: () -> Int = { snap.state.player(player).life }): Boolean {
        val ability = instance.ability as? Ability.Activated ?: return false
        if (!functionsFor(snap, player, id, instance)) return false
        val ov = snap.view[id] ?: return false
        if (ov.has { it is Mechanic.CantBeActivated && (it.manaAbilities || !ability.isManaAbility()) }) return false
        // fra: a player who can't activate such abilities (split second, CR 702.61a)
        if (snap.view.players[player]?.mechanics.orEmpty().any { applied ->
                val m = applied.mechanic as? Mechanic.CantActivate ?: return@any false
                abilityMatches(snap.evaluator(applied.controller, self = applied.source, names = applied.names), m.abilities, ability, id)
            }) return false
        return (instead ?: ability.cost).parts.all { part -> costPartPossible(snap, player, id, part, life) }
    }

    /**
     * Why [canActivate] says no for [instance] of [id], in a few words with the rule: where it is, who may activate it, its
     * condition, an effect that stops it, or the first part of its cost that can't be paid ("it's tapped (CR 107.5)", "summoning
     * sickness (CR 302.6)"); null when it says yes. Worked out apart from [canActivate], which the mana search asks often.
     */
    fun cantActivate(snap: Snapshot, player: PlayerId, id: ObjectId, instance: AbilityInstance, instead: arcanum.api.Cost? = null): String? {
        val ability = instance.ability as? Ability.Activated ?: return "not an activated ability"
        val o = snap.state.obj(id) ?: return "no such object"
        val ov = snap.view[id] ?: return "no such object"
        // reaudit cr 09, CR 702.26b: a phased-out permanent is treated as though it doesn't exist
        if (o.phasedOut) return "it's phased out (CR 702.26b)"
        val instantOrSorcery = ov.characteristics?.let { it.isType(CardType.Instant) || it.isType(CardType.Sorcery) } == true
        // cr 05: an emblem's abilities function in the command zone, its activated ones too (CR 114.4, 113.6p)
        if (o.zone != Zone.Command && o.zone !in Functioning.zones(ability, instantOrSorcery)) return "it doesn't work from ${o.zone} (CR 113.6)"
        val controller = snap.board.controller(id) ?: o.owner
        if (!snap.evaluator(controller, self = id).matches(ability.rules.activatedBy, player)) return "$player may not activate it (CR 602.2)"
        if (!conditionHolds(snap, player, id, instance)) return "its condition isn't met (CR 602.5b)"
        if (ov.has { it is Mechanic.CantBeActivated && (it.manaAbilities || !ability.isManaAbility()) }) return "an effect says it can't be activated (CR 602.5)"
        if (snap.view.players[player]?.mechanics.orEmpty().any { applied ->
                val m = applied.mechanic as? Mechanic.CantActivate ?: return@any false
                abilityMatches(snap.evaluator(applied.controller, self = applied.source, names = applied.names), m.abilities, ability, id)
            }) return "an effect says $player can't activate it (CR 602.5)"
        for (part in (instead ?: ability.cost).parts) {
            if (costPartPossible(snap, player, id, part)) continue
            return when (part) {
                CostPart.TapSelf, CostPart.UntapSelf -> when {
                    o.zone != Zone.Battlefield -> "it isn't on the battlefield"
                    part == CostPart.TapSelf && o.tapped -> "it's tapped (CR 107.5)"
                    part == CostPart.UntapSelf && !o.tapped -> "it's untapped (CR 107.6)"
                    part == CostPart.UntapSelf && arcanum.engine.casting.Costs.cantUntap(snap, id) -> "it can't become untapped (CR 118.3)" // cr 08
                    else -> "summoning sickness: it hasn't been under its controller's control since their turn began (CR 302.6, 602.5a)"
                }
                is CostPart.Sacrifice -> "it can't be sacrificed (CR 701.21)"
                is CostPart.PayLife -> "$player can't pay that life (CR 119.4, 119.8)"
                else -> "its cost can't be paid (CR 602.2b)"
            }
        }
        return null
    }

    /**
     * Whether [ability] of [id] functions where [id] is (CR 113.6, 602.2: its zone) and [player] may activate it there (who may
     * activate it, its condition), whatever else stops it now: the part of [canActivate] that
     * [arcanum.engine.casting.Legality.cantUse] shares. reaudit cr 09: never while [id] is phased out, treated as though it doesn't
     * exist (CR 702.26b): its mana abilities pay for nothing either.
     */
    fun functionsFor(snap: Snapshot, player: PlayerId, id: ObjectId, instance: AbilityInstance): Boolean {
        val ability = instance.ability as? Ability.Activated ?: return false
        val o = snap.state.obj(id)?.takeIf { !it.phasedOut } ?: return false
        val ov = snap.view[id] ?: return false
        val instantOrSorcery = ov.characteristics?.let { it.isType(CardType.Instant) || it.isType(CardType.Sorcery) } == true
        if (o.zone != Zone.Command && o.zone !in Functioning.zones(ability, instantOrSorcery)) return false // cr 05: CR 114.4, 113.6p
        val controller = snap.board.controller(id) ?: o.owner
        return snap.evaluator(controller, self = id).matches(ability.rules.activatedBy, player) && conditionHolds(snap, player, id, instance)
    }

    // cr 75
    /** Whether the condition of [instance] of [id] ("Activate only if …") holds for [player] activating it: "you" is that player (CR 109.5), not the
     * object's controller, and a granted ability reads its granter's choices (m21 fixes: CR 607.1a, 607.2d). */
    private fun conditionHolds(snap: Snapshot, player: PlayerId, id: ObjectId, instance: AbilityInstance): Boolean =
        (instance.ability as? Ability.Activated)?.rules?.condition?.let {
            snap.evaluator(player, self = id, names = arcanum.engine.query.GrantedMemory.names(snap.state, id, instance.origin)).holds(it) } != false

    /** fra: whether [ability] of [source], being activated, matches [filter] (an ability filter: kind, source, label). */
    private fun abilityMatches(e: arcanum.engine.query.Evaluator, filter: arcanum.api.ObjectFilter, ability: Ability.Activated, source: ObjectId): Boolean =
        when (filter) {
            arcanum.api.ObjectFilter.Any -> true
            is arcanum.api.ObjectFilter.Not -> !abilityMatches(e, filter.filter, ability, source)
            is arcanum.api.ObjectFilter.And -> filter.all.all { abilityMatches(e, it, ability, source) }
            is arcanum.api.ObjectFilter.Or -> filter.any.any { abilityMatches(e, it, ability, source) }
            is arcanum.api.ObjectFilter.AbilityOf -> (filter.kind == null || when (filter.kind) {
                arcanum.api.AbilityKind.Mana -> ability.isManaAbility()
                arcanum.api.AbilityKind.Activated -> true
                arcanum.api.AbilityKind.Loyalty -> ability.cost.parts.any { it is CostPart.Loyalty }
                else -> false
            }) && (filter.source == null || e.matches(filter.source!!, source)) && (filter.label == null || ability.label == filter.label)
            else -> false
        }

    /** Parts of a mana ability's cost that need no choice: can they be paid now? Other parts are possible when there is
     * something to choose (checked by the casting flow). */
    private fun costPartPossible(snap: Snapshot, player: PlayerId, id: ObjectId, part: CostPart, life: () -> Int = { snap.state.player(player).life }): Boolean {
        val o = snap.state.obj(id) ?: return false
        val ov = snap.view[id]
        return when (part) {
            // CR 302.6, 602.5a: a creature's {T} or {Q} ability needs it controlled since the turn began
            CostPart.TapSelf -> o.zone == Zone.Battlefield && !o.tapped && !sick(snap, id)
            CostPart.UntapSelf -> o.zone == Zone.Battlefield && o.tapped && !sick(snap, id) && !arcanum.engine.casting.Costs.cantUntap(snap, id) // cr 08
            is CostPart.Sacrifice -> part.what != CostObjects.Self ||
                (o.zone == Zone.Battlefield && !arcanum.engine.casting.Costs.sacrificeBarred(snap, player, id, castOrActivate = true, manaAbility = true)) // znr chunk 07b
            // mh3 sweep: and not by a player who can't lose life (CR 119.8)
            is CostPart.PayLife -> LifeAmount.of(snap.state, player, snap.evaluator(player, self = id), part.amount).let { n ->
                n.now <= 0 || (snap.state.player(player).life >= n.now || life().let { it >= n.at(it) }) && snap.view.players[player]?.mechanics.orEmpty().none { it.mechanic == Mechanic.CantLoseLife } &&
                    !lifeBarred(snap.view, player, manaAbility = true) // dmu fixes
            }
            else -> true
        }
    }

    /** CR 302.6: a creature whose controller hasn't controlled it since their turn began, without haste. */
    fun sick(snap: Snapshot, id: ObjectId): Boolean {
        val ov = snap.view[id] ?: return false
        val creature = ov.characteristics?.isType(CardType.Creature) == true
        return creature && ov.summoningSick && !ov.has { it is Mechanic.IgnoresSummoningSickness || it is Mechanic.AbilitiesIgnoreSummoningSickness }
    }

    /** A mana ability that pays without any choice but a colour: only tap/untap/sacrifice itself/fixed life, and it does
     * nothing but add mana. */
    fun isSimple(ability: Ability.Activated): Boolean =
        ability.instructions.announced.isEmpty() &&
            ability.instructions.steps.all { addsToActivator(it) } &&
            ability.cost.parts.all {
                it == CostPart.TapSelf || it == CostPart.UntapSelf ||
                    (it is CostPart.Sacrifice && it.what == CostObjects.Self) ||
                    (it is CostPart.PayLife && it.amount is Value.Fixed)
            }

    /** What [ability] of [id] adds when [player] activates it, per adding step (CR 106.1). [names] holds announced X. */
    /**
     * ecl: [step] of [ability] with mana "of the colour chosen" by the ability's own colour choice ("{1}: Add one mana of any color.
     * This creature becomes that color", a [Step.Choose] of a colour bound and then named) read as mana of any of the colours that
     * choice offers: the colour is chosen as the mana is made (CR 605.3b), and the choice step then reuses it.
     */
    fun withChosenColors(ability: Ability.Activated, step: Step): Step {
        val add = (step as? Step.Do)?.effect as? Effect.AddMana ?: return step
        val kind = add.mana.kind as? ManaKind.Choose ?: return step
        val refs = kind.colors ?: return step
        val choices = ability.instructions.steps.filterIsInstance<Step.Choose>()
            .mapNotNull { c -> (c.choice as? arcanum.api.Choice.Color)?.let { c.bind to it } }.toMap()
        if (refs.none { it is arcanum.api.ColorRef.Chosen && it.name in choices }) return step
        val among = refs.flatMap { r ->
            val choice = (r as? arcanum.api.ColorRef.Chosen)?.let { choices[it.name] } ?: return@flatMap listOf(r)
            choice.among ?: return Step.Do(add.copy(mana = add.mana.copy(kind = kind.copy(colors = null))))
        }
        return Step.Do(add.copy(mana = add.mana.copy(kind = kind.copy(colors = among))))
    }

    // cr 59
    // cr 75
    /** Whether [step] adds mana to the player who activated the ability: mana others get too ("each player adds {R}") is added as its instructions are followed (CR 106.4). */
    fun addsToActivator(step: Step): Boolean = ((step as? Step.Do)?.effect as? Effect.AddMana)?.players == arcanum.api.Players.You

    /** The first of a mana ability's [steps] that does something else than add mana to its player, choose or name a number: those before it are read as it is activated. */
    fun actsAt(steps: List<Step>): Int = steps.indexOfFirst { !(it is Step.Choose || it is Step.BindValue || addsToActivator(it)) }.let { if (it < 0) steps.size else it }

    /** Whether how much mana [production] is depends on the game. */
    private fun readsTheGame(production: ManaProduction): Boolean = when (val kind = production.kind) {
        is ManaKind.Fixed -> kind.times.let { it != null && it !is Value.Fixed }
        is ManaKind.Choose -> kind.amount !is Value.Fixed
        is ManaKind.AsCouldProduce -> kind.amount !is Value.Fixed
        is ManaKind.SameAsProduced, is ManaKind.EachColorAmong -> true
    }

    /** Whether the colour of the mana [step] adds is one said before ("mana of the chosen color"), so nothing is chosen as the mana is made. */
    fun colorSaid(step: Step): Boolean = (((step as? Step.Do)?.effect as? Effect.AddMana)?.mana?.kind as? ManaKind.Choose)?.let { colorSaid(it) } == true

    fun colorSaid(kind: ManaKind.Choose): Boolean =
        kind.colors?.let { refs -> refs.isNotEmpty() && refs.all { it is arcanum.api.ColorRef.Chosen || it is arcanum.api.ColorRef.Remembered } } == true

    /** thb chunk 07a: what each of [colors] would make when [amount] reads a colour that is chosen as the mana is made and not chosen yet
     * ("an amount of mana of that color equal to your devotion to that color", CR 605.3b, 700.5); null when it reads none. thb sweep: any
     * amount that reads it ("equal to the number of permanents you control of that color"), not only devotion. */
    private fun perChosenColor(eval: Evaluator, kind: ManaKind.Choose, colors: List<Color?>): Map<Color, Int>? {
        val amount = kind.amount
        val read = kotlinx.serialization.json.Json.encodeToString(Value.serializer(), amount)
        val unbound = CHOSEN_COLOR_IN_JSON.findAll(read).map { it.groupValues[1] }.distinct().filter { eval.ctx.names[it] == null }.toList()
        if (unbound.isEmpty()) return null
        // the colours the mana is made in are the chosen one itself, not chosen yet: any colour may be chosen (CR 605.3b)
        val among = colors.filterNotNull().ifEmpty { if (kind.colors.orEmpty().all { it is arcanum.api.ColorRef.Chosen && it.name in unbound }) Color.all else emptyList() }
        return among.associateWith { c ->
            eval.with(eval.ctx.copy(names = unbound.fold(eval.ctx.names) { b, n -> b.with(n, NamedValue.Colors(listOf(c))) })).value(amount)
        }
    }

    /** thb sweep: a chosen colour ([arcanum.api.ColorRef.Chosen]) in a value's JSON form: its name. */
    private val CHOSEN_COLOR_IN_JSON = Regex(""""colors?":\[?\{"type":"chosen","name":"([^"]+)"\}""")

    /** thb chunk 07a: the colours the mana step of [ability] (one step, as [withChosenColors] gives it) offers when what it makes depends on the
     * colour chosen (CR 605.3b: any of them may be chosen, even one that makes no mana); null when it doesn't. */
    fun colorsChosenFirst(snap: Snapshot, player: PlayerId, id: ObjectId, ability: Ability.Activated, names: Bindings = Bindings.EMPTY): List<Color>? {
        val eval = snap.evaluator(player, self = id, names = names)
        val kind = ability.instructions.steps.firstNotNullOfOrNull { ((it as? Step.Do)?.effect as? Effect.AddMana)?.mana?.kind as? ManaKind.Choose } ?: return null
        if (kind.combination) return null
        val colors = kind.colors?.flatMap { eval.colors(it) }?.distinct() ?: Color.all
        return perChosenColor(eval, kind, colors)?.keys?.toList()
    }

    /** What [ability] of [id] adds when [player] activates it, as its instructions say, before anything replaces it ([yields]). */
    fun produced(snap: Snapshot, player: PlayerId, id: ObjectId, ability: Ability.Activated, names: Bindings = Bindings.EMPTY): List<Yield> =
        producedWays(snap, player, id, ability, names).first()

    // cr 59
    /** [produced], for each different amount the colour chosen for it may make ([waysOf]), the greatest first. */
    private fun producedWays(snap: Snapshot, player: PlayerId, id: ObjectId, ability: Ability.Activated, names: Bindings): List<List<Yield>> {
        val steps = numbersInPlace(ability.instructions).steps
        val eval = snap.evaluator(player, self = id, names = names)
        // a snow source that has left (sacrificed for the mana): as it last existed (CR 107.4h, 608.2h)
        val snow = (snap.view[id]?.characteristics ?: snap.board.snapshot(id)?.characteristics)?.supertypes?.contains(Supertype.Snow) == true
        // cr 75: what goes to other players only isn't [player]'s (CR 106.4)
        return steps.mapNotNull { (it as? Step.Do)?.effect as? Effect.AddMana }.filter { it.players == arcanum.api.Players.You || player in eval.players(it.players) }.fold(listOf(emptyList())) { ways, add ->
            waysOf(snap, eval, add.mana, snow).let { more -> ways.flatMap { way -> more.map { way + it } } }
        }
    }

    // dtk fixes 5
    /** [instructions] with each number a step names ([Step.BindValue]) also written where the steps after it read it: what a mana ability would
     * do is read step by step, without running it. The steps keep their places. */
    fun numbersInPlace(instructions: arcanum.api.Instructions): arcanum.api.Instructions {
        if (instructions.steps.none { it is Step.BindValue }) return instructions
        val json = kotlinx.serialization.json.Json
        val numbers = mutableMapOf<kotlinx.serialization.json.JsonElement, kotlinx.serialization.json.JsonElement>()
        fun written(e: kotlinx.serialization.json.JsonElement): kotlinx.serialization.json.JsonElement = numbers[e] ?: when (e) {
            is kotlinx.serialization.json.JsonObject -> kotlinx.serialization.json.JsonObject(e.mapValues { written(it.value) })
            is kotlinx.serialization.json.JsonArray -> kotlinx.serialization.json.JsonArray(e.map(::written))
            else -> e
        }
        return instructions.copy(steps = instructions.steps.map { step ->
            val now = json.decodeFromJsonElement(Step.serializer(), written(json.encodeToJsonElement(Step.serializer(), step)))
            if (now is Step.BindValue) numbers[json.encodeToJsonElement(Value.serializer(), Value.Bound(now.bind))] = json.encodeToJsonElement(Value.serializer(), now.value)
            now
        })
    }

    /** What [ability] of [id] adds when [player] activates it: [produced], with what replaces it as the permanent is tapped for mana (CR 106.12b); where the order of the replacements
     * decides the type (CR 616.1), one of the ways it may turn out ([yieldsEach]). [gone]: what its cost takes away. */
    fun yields(snap: Snapshot, player: PlayerId, id: ObjectId, ability: Ability.Activated, names: Bindings = Bindings.EMPTY, gone: Set<ObjectId> = emptySet()): List<Yield> =
        yieldsEach(snap, player, id, ability, names, gone).first().second

    // ogw sweep
    /** What [ability] of [id] may add when [player] activates it, one for each type the order of what replaces it can give (CR 106.7, 106.12b, 616.1), with the answers that say that order. */
    fun yieldsEach(snap: Snapshot, player: PlayerId, id: ObjectId, ability: Ability.Activated, names: Bindings = Bindings.EMPTY, gone: Set<ObjectId> = emptySet()):
        List<Pair<List<Answer.Replacement>, List<Yield>>> {
        val ways = producedWays(snap, player, id, ability, names)
        val replacements = tapReplacements(snap, player, id, ability, gone = gone) ?: return ways.map { emptyList<Answer.Replacement>() to it }
        return ways.flatMap { made -> replacements.each(made.sumOf { it.amount }).map { became ->
            val base = if (became.instead == null) made
                // ogw chunk 01: every limit on what the mana is spent on stays (CR 106.6): what else a restricted one may pay too
                else yieldsOf(snap, snap.evaluator(player, self = id, names = names), limitsOf(made.first().production, became.instead), made.first().snow)
            became.order to if (became.factor == 1) base else base.map { it.copy(amount = it.amount * became.factor, each = it.each * became.factor) }
        } }
    }

    /** [instead] with only the limits on spending of [production] (CR 106.6, 106.12b: produced instead of it). */
    private fun limitsOf(production: ManaProduction, instead: ManaCost): ManaProduction = ManaProduction(ManaKind.Fixed(instead), restriction = production.restriction,
        onlyCostsWithX = production.onlyCostsWithX, notForGeneric = production.notForGeneric, alsoCostsWithColorless = production.alsoCostsWithColorless, words = restrictionWords(production))

    /** The words of [production]'s limits on spending alone, for mana that keeps only those (CR 106.12: produced instead): all its words when
     * they are its only riders, else its sentences that limit spending ("Spend this mana only …", "This mana can't be spent …"). */
    private fun restrictionWords(production: arcanum.api.ManaProduction): List<String> =
        if (production.restriction == null && !production.onlyCostsWithX && !production.notForGeneric) emptyList()
        else if (production.copy(restriction = null, onlyCostsWithX = false, notForGeneric = false, words = emptyList()).hasRiders)
            production.words.filter { it.startsWith("Spend") || it.contains("can't be spent") }
        else production.words

    // ogw fixes
    /** One effect that replaces the mana a permanent tapped for mana produces: [factor] times as much of it, or [instead] of it; it [applies] to that amount of mana. [alike]: equal for
     * effects that do the same (two copies of one card), which aren't told apart in a choice. */
    class TapReplacement(val source: ObjectId?, val text: String?, val factor: Int, val instead: ManaCost?, val alike: Any, val applies: (Int) -> Boolean)

    /**
     * What replaces the mana a permanent tapped for mana produces (CR 106.12, 106.12b, 614.1a): some multiply it ("it produces three times as much of that mana instead", woe), and
     * some make it other mana when they apply to the amount it is then ("If a land is tapped for two or more mana, it produces {C} instead of any other type and amount", dmr).
     * Each applies once, and to what the ones before it left (CR 614.5, 616.1f).
     */
    class TapReplacements(private val effects: List<TapReplacement>) {
        /** [instead] of the mana when given, then [factor] times as much; [amount] in all. [order]: what the player answers for it, where they are asked. */
        class Became(val instead: ManaCost?, val factor: Int, val amount: Int, val order: List<Answer.Replacement> = emptyList()) {
            /** The types it is, null for those the ability makes. */
            val types: List<String>? = instead?.symbols?.map { "$it" }?.sorted()
        }

        private fun next(now: Became, e: TapReplacement): Became =
            if (e.instead != null) Became(e.instead, 1, e.instead.symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 1 })
            else Became(now.instead, now.factor * e.factor, now.amount * e.factor)

        private fun applying(now: Became, left: List<TapReplacement>): List<TapReplacement> = left.filter { now.amount > 0 && it.applies(now.amount) }.distinctBy { it.alike }

        /** The ways [now] can end up in, one for each type of mana: with the most of it. */
        private fun ends(now: Became, left: List<TapReplacement>): List<Became> = applying(now, left).ifEmpty { return listOf(now) }
            .flatMap { ends(next(now, it), left - it) }.groupBy { it.types }.map { (_, same) -> same.maxBy { it.amount } }

        /**
         * What [amount] mana becomes, its player choosing with [choose] which effect applies next where the order decides the type of the mana (CR 616.1). Where it decides only how
         * much there is they aren't asked: they get the most.
         */
        fun of(amount: Int, choose: (List<TapReplacement>) -> Int): Became {
            var now = Became(null, 1, amount)
            var left = effects
            while (true) {
                val can = applying(now, left).ifEmpty { return now }
                val end = ends(now, left)
                val pick = if (end.size > 1 && can.size > 1) can[choose(can)] else can.first { e -> ends(next(now, e), left - e).any { it.types == end.first().types && it.amount == end.first().amount } }
                now = next(now, pick)
                left = left - pick
            }
        }

        /** What [amount] mana may become, one for each type of mana, with the answers [of] asks for it. */
        fun each(amount: Int): List<Became> {
            val found = mutableListOf<Became>()
            fun follow(order: List<Int>) {
                var asked = 0
                var open = 0
                val became = of(amount) { can -> order.getOrNull(asked++) ?: 0.also { if (open == 0) open = can.size } }
                if (open == 0) found += Became(became.instead, became.factor, became.amount, order.map { Answer.Replacement(it) })
                else repeat(open) { follow(order + it) }
            }
            follow(emptyList())
            return found.groupBy { it.types }.map { (_, same) -> same.maxBy { it.amount } }
        }

        /** [units], all the mana one activation makes, as they become. */
        fun of(units: List<ManaUnit>, choose: (List<TapReplacement>) -> Int): List<ManaUnit> {
            val became = of(units.size, choose)
            val made = became.instead?.let { cost ->
                val first = units.first()
                val limits = limitsOf(ManaProduction(ManaKind.Fixed(cost), restriction = first.restriction, spellGets = first.spellGets, keptUntil = first.keptUntil,
                    whenSpent = first.whenSpent, spellGetsIf = first.spellGetsIf, spellGetsUntil = first.spellGetsUntil, onlyCostsWithX = first.onlyCostsWithX,
                    notForGeneric = first.notForGeneric, alsoCostsWithColorless = first.alsoCostsWithColorless, words = first.words), cost)
                cost.symbols.flatMap { s -> List((s as? ManaSymbol.Generic)?.amount ?: 1) { (s as? ManaSymbol.Colored)?.color } }
                    .map { c -> Mana.units(Yield(listOf(c), 1, choice = false, limits, first.snow), c, first.source!!, first.sourceThen).single() }
            } ?: units
            return made.flatMap { u -> List(became.factor) { u } }
        }
    }

    /** The replacements of what [id] produces when [player] taps it for mana with [ability] (one with {T} in its cost, CR 106.12) on [snap]; null when there are none. [before]: the board
     * before its cost was paid, where a source its cost took away is still what was tapped (CR 608.2h). [gone]: objects its cost takes away, whose replacements are gone too. */
    fun tapReplacements(snap: Snapshot, player: PlayerId, id: ObjectId, ability: Ability.Activated, before: Snapshot = snap, gone: Set<ObjectId> = emptySet()): TapReplacements? {
        if (CostPart.TapSelf !in ability.cost.parts) return null
        val effects = mutableListOf<TapReplacement>()
        snap.view.game.rules.forEach { applied ->
            val r = applied.mechanic as? Mechanic.Replacement ?: return@forEach
            val tap = r.event as? arcanum.api.EventPattern.Tap ?: return@forEach
            if (tap.forMana != true || r.optional || r.instead != null || applied.source in gone) return@forEach
            val other = (r.modify.singleOrNull() as? arcanum.api.Modification.ProducesInstead)?.mana
            if (other == null && (r.modify.isEmpty() || r.modify.any { it !is arcanum.api.Modification.MultiplyAmount })) return@forEach
            val e = before.evaluator(applied.controller, self = applied.source, names = applied.names)
            if (!e.matches(tap.objects, id) || (tap.by != null && !e.matches(tap.by!!, player))) return@forEach
            val factor = if (other != null) 1 else r.modify.fold(1) { n, m -> n * (m as arcanum.api.Modification.MultiplyAmount).factor }
            val text = arcanum.engine.decision.Texts.of(null, applied.origin, applied.source?.let { snap.view[it]?.characteristics })
            effects += TapReplacement(applied.source, text, factor, other, listOf(factor, other, r.condition, applied.controller, applied.names)) { amount ->
                r.condition?.let { e.with(e.ctx.copy(event = arcanum.engine.state.TriggerEvent(amount = amount))).holds(it) } != false }
        }
        return if (effects.isEmpty()) null else TapReplacements(effects)
    }

    /** rna chunk 04: the types of mana (null: colorless) the objects [filter] matches, read by [eval], could produce (CR 106.7): what each
     * of their mana abilities would make, read as its controller's, with the replacements that would apply to it; through another such
     * "could produce" ability among them too (a sacrificed Reflecting Pool: what the other lands could produce; an opponent's Exotic
     * Orchard: what your lands could), each object read once, so a loop of them adds nothing. */
    fun couldProduce(snap: Snapshot, eval: Evaluator, filter: ObjectFilter): List<Color?> = couldProduce(snap, eval, eval.each(filter))

    /** The types of mana (null: colorless) [objects] could produce (CR 106.7); cr 53: with any ability of theirs, not only a mana ability ([AddedMana]). */
    fun couldProduce(snap: Snapshot, eval: Evaluator, objects: List<ObjectId>): List<Color?> {
        val types = LinkedHashSet<Color?>()
        val made = LinkedHashMap<ObjectId, List<Making>>()
        val queue = ArrayDeque(objects)
        while (queue.isNotEmpty()) {
            val id = queue.removeAt(0)
            if (id in made) continue
            val makings = makings(snap, eval, id)
            made[id] = makings
            makings.forEach { m -> m.ways.forEach { way -> way.forEach { types += it.colors } }; m.reads.forEach { queue += it.objects } }
        }
        // Nothing replaced: every type found counts
        return if (made.values.all { all -> all.all { it.replacements == null } }) types.toList() else replaced(made, objects, types)
    }

    // cr 75
    /** One way an ability makes mana: the [ways] what it says itself may turn out, what it [reads] of other objects ("any type a land could produce"), and what replaces all of it
     * as its permanent is tapped for mana (CR 106.12b). */
    private class Making(val ways: List<List<Yield>>, val reads: List<Read>, val replacements: TapReplacements?)

    /** [amount] mana of a type any of [objects] could produce. */
    private class Read(val amount: Int, val objects: List<ObjectId>)

    /** What each ability of [id] would make (CR 106.7), as its controller's, or [eval]'s player's where it has none. */
    private fun makings(snap: Snapshot, eval: Evaluator, id: ObjectId): List<Making> {
        val controller = eval.controllerOf(id) ?: eval.ctx.you
        return (manaAbilities(snap, id) + snap.view[id]?.characteristics?.abilities.orEmpty().filter { AddedMana.isOther(it.ability) }).filter { eval.hasNow(id, it.ability) }.flatMap { inst ->
            // cr 59, CR 607.2d: one another object gave it reads that object's choices ("mana of the chosen color")
            val names = arcanum.engine.query.GrantedMemory.names(snap.state, id, inst.origin)
            // cr 61: an instruction of it read in the game as those before it leave it
            AddedMana.inOrder(inst.ability, snap, controller, id, names).flatMap { part ->
                val its = part.snap.evaluator(controller, self = id, names = part.names)
                AddedMana.of(part.ability, its).map { together ->
                    val reads = together.mapNotNull { it.kind as? ManaKind.AsCouldProduce }.map { Read(its.value(it.amount), its.each(it.filter)) }.filter { it.amount > 0 }
                    val own = together.filter { it.kind !is ManaKind.AsCouldProduce }
                    // Every colour that may be chosen for it counts, whatever amount it makes, and what replaces the mana of a permanent tapped for it (CR 106.12b)
                    val mana = (part.ability as? Ability.Activated)?.takeIf { !AddedMana.isOther(inst.ability) }
                    if (mana == null) Making(own.flatMap { m -> waysOf(part.snap, its, m, snow = false) }, reads, null)
                    else Making(producedWays(part.snap, controller, id, mana.copy(instructions = arcanum.api.Instructions(steps = own.map { Step.Do(Effect.AddMana(it, arcanum.api.Players.You)) })), part.names),
                        reads, tapReplacements(part.snap, controller, id, mana))
                }
            }
        }
    }

    /**
     * Of the [types] the objects of [made] would make unreplaced, and those put in their place, the ones [objects] could produce (CR 106.7: with the replacements that would apply
     * to each of them in any order): an object read through another has its own replacements first, then those of the one reading it. Objects reading each other in a loop add
     * nothing by it.
     */
    private fun replaced(made: Map<ObjectId, List<Making>>, objects: List<ObjectId>, types: LinkedHashSet<Color?>): List<Color?> {
        // First which could make any mana at all: how much there is to replace depends on it
        val any = HashSet<ObjectId>()
        while (made.any { (id, all) -> id !in any && all.any { m -> m.ways.any { it.isNotEmpty() } || m.reads.any { r -> r.objects.any { it in any } } } && any.add(id) }) Unit
        val could = made.keys.associateWith { LinkedHashSet<Color?>() }
        do {
            var more = false
            made.forEach { (id, all) -> all.forEach { m ->
                val read = m.reads.filter { r -> r.objects.any { it in any } }
                m.ways.ifEmpty { listOf(emptyList()) }.forEach way@{ way ->
                    val amount = way.sumOf { it.amount } + read.sumOf { it.amount }
                    if (amount == 0) return@way
                    val became = m.replacements?.each(amount)
                    became.orEmpty().forEach { b -> b.instead?.symbols?.forEach { s -> if (could.getValue(id).add((s as? ManaSymbol.Colored)?.color)) more = true } }
                    if (became == null || became.any { it.instead == null })
                        (way.flatMap { it.colors } + read.flatMap { r -> r.objects.flatMap { could[it].orEmpty() } }).forEach { if (could.getValue(id).add(it)) more = true }
                }
            } }
        } while (more)
        val found = objects.flatMap { could[it].orEmpty() }.toSet()
        return (types + found).filter { it in found }
    }

    // cr 59
    /** [yieldsOf], for each different amount above none the colour chosen for it may make ("an amount of mana of that color equal to your devotion to that color"), the greatest first:
     * its player may choose any colour (CR 106.3, 605.3b). */
    private fun waysOf(snap: Snapshot, eval: Evaluator, production: ManaProduction, snow: Boolean): List<List<Yield>> {
        val kind = (production.kind as? ManaKind.Choose)?.takeIf { !it.combination }
        val perColor = kind?.let { perChosenColor(eval, it, it.colors?.flatMap { c -> eval.colors(c) }?.distinct() ?: Color.all) } ?: return listOf(yieldsOf(snap, eval, production, snow))
        return perColor.entries.filter { it.value > 0 }.groupBy({ it.value }, { it.key }).entries.sortedByDescending { it.key }
            .map { (amount, colors) -> listOf(Yield(colors, amount, choice = colors.size > 1, production, snow)) }.ifEmpty { listOf(emptyList()) }
    }

    private fun yieldsOf(snap: Snapshot, eval: Evaluator, production: ManaProduction, snow: Boolean): List<Yield> =
        when (val kind = production.kind) {
            is ManaKind.Fixed -> {
                val times = kind.times?.let { eval.value(it) } ?: 1
                kind.mana.symbols.groupBy { (it as? ManaSymbol.Colored)?.color }.mapNotNull { (color, symbols) ->
                    val amount = symbols.sumOf { (it as? ManaSymbol.Generic)?.amount ?: 1 } * times
                    if (amount <= 0) null else Yield(listOf(color), amount, choice = false, production, snow)
                }
            }
            is ManaKind.Choose -> {
                val colors = kind.colors?.flatMap { eval.colors(it) }?.distinct() ?: Color.all
                // thb chunk 07a: an amount read with the colour still to be chosen ("equal to your devotion to that color", CR 605.3b, 700.5):
                // counted as the colours that make the most, each read with it chosen
                val perColor = if (kind.combination) null else perChosenColor(eval, kind, colors)
                val best = perColor?.values?.maxOrNull()
                val amount = best ?: eval.value(kind.amount)
                if (perColor != null) { if (amount <= 0) emptyList() else perColor.filterValues { it == amount }.keys.toList().let { c ->
                    listOf(Yield(c, amount, choice = c.size > 1, production, snow)) } }
                else if (amount <= 0 || colors.isEmpty()) emptyList()
                // war chunk 04: "two mana of different colors": no more mana than colours to choose from (CR 106.1a, 609.3)
                else (if (kind.different) minOf(amount, colors.size) else amount).let { n ->
                    listOf(Yield(colors, n, choice = colors.size > 1, production, snow, combination = kind.combination && n > 1 && colors.size > 1,
                        different = kind.different)) }
            }
            is ManaKind.AsCouldProduce -> {
                val amount = eval.value(kind.amount)
                val colors = couldProduce(snap, eval, kind.filter)
                if (amount <= 0 || colors.isEmpty()) emptyList()
                else listOf(Yield(colors, amount, choice = colors.size > 1, production, snow))
            }
            // Triggered mana abilities (CR 605.1b) aren't activated: counted with the source that taps ([triggeredMana]).
            is ManaKind.SameAsProduced -> emptyList()
            // ecl: one mana of each colour among the objects (CR 105.4, 106.1)
            is ManaKind.EachColorAmong -> eval.objects(kind.objects).flatMap { eval.characteristics(it)?.colors.orEmpty() }.distinct()
                .map { Yield(listOf(it), 1, choice = false, production, snow) }
        }

    /** The mana units [yield] adds, all of [color] when it is a choice (null: colorless where that is one of its types, CR 106.1b, else the
     * first), from [source]; [sourceThen]: what the source is as it produces them ([ManaUnit.sourceThen], [sourceThen]). */
    fun units(yield: Yield, color: Color?, source: ObjectId, sourceThen: Characteristics? = null): List<ManaUnit> {
        val c = if ((yield.choice || yield.colors.size > 1) && (color != null || null in yield.colors)) color else yield.colors.first()
        return List(yield.amount) {
            ManaUnit(c, source = source, snow = yield.snow, sourceThen = sourceThen, restriction = yield.production.restriction,
                spellGets = yield.production.spellGets, keptUntil = yield.production.keptUntil, whenSpent = yield.production.whenSpent,
                spellGetsIf = yield.production.spellGetsIf, spellGetsUntil = yield.production.spellGetsUntil, onlyCostsWithX = yield.production.onlyCostsWithX,
                notForGeneric = yield.production.notForGeneric, alsoCostsWithColorless = yield.production.alsoCostsWithColorless, words = yield.production.words)
        }
    }

    // ogw sweep
    /** Where [player] may have mana abilities to use: the battlefield, their hand, and the objects anywhere else one works from ("exile this card from your graveyard: add {R}", an
     * emblem's, CR 113.6, 114.4). */
    private fun manaPlaces(snap: Snapshot, player: PlayerId): List<ObjectId> = (snap.state.battlefield + snap.state.player(player).hand).let { usual ->
        usual + (Legality.abilitySources(snap.state, player) - usual.toSet()).filter { id -> manaAbilities(snap, id).any { functionsFor(snap, player, id, it) } }
    }

    /** The mana abilities [player] can use now to pay, one [Source] per use of what its cost asks, cheapest first (§7.8), wherever they work
     * ([manaPlaces]: CR 113.6, "exile this card from your hand: add {R}"). ogw fix 10: also those that cost more life than they have now, where the others may make them gain it first (CR 119.4). */
    fun sources(snap: Snapshot, player: PlayerId, reserved: Reserved = Reserved.NONE): List<Source> {
        val all = everySource(snap, player, reserved)
        val life = snap.state.player(player).life
        if (all.none { it.sureLife > 0 && it.sureLife > life }) return all
        val reach = reach(all, life, LifeTotals(snap, player))
        return all.filter { it.sureLife <= 0 || it.sureLife <= reach }
    }

    // ogw fix 10
    /** The most life [player] could have while they pay mana, all that their mana abilities may make them gain first counted (CR 119.4, 601.2g): never less than there may be. */
    fun lifeReach(snap: Snapshot, player: PlayerId): Int = reach(everySource(snap, player, Reserved.NONE), snap.state.player(player).life, LifeTotals(snap, player))

    /** The most life there may be, of [life], with what those of [all] gain whose own life can be paid by then. */
    private fun reach(all: List<Source>, life: Int, totals: LifeTotals): Int {
        var reach = life
        while (true) {
            val next = plus(life, totals.mostGained(all.filter { it.sureLife <= 0 || it.sureLife <= reach }))
            if (next <= reach) return reach
            reach = next
        }
    }

    /** [sources] by what one payment uses no more than one of: an object is tapped once and taken away once, so of its abilities one that taps it, one that only takes it away, and each
     * other one, whichever objects its cost uses. */
    fun groupsOf(sources: List<Source>): Collection<List<Source>> = sources.groupBy { s -> Triple(s.id, s.exclusive, if (s.exclusive) s.tapsItself else s.origin) }.values

    /** [n] more than [life], as far as numbers go. */
    fun plus(life: Int, n: Long): Int = (life + n).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

    /** [sources] whatever life they cost. */
    private fun everySource(snap: Snapshot, player: PlayerId, reserved: Reserved): List<Source> {
        val result = mutableListOf<Source>()
        val triggers = manaTriggers(snap, player)
        manaPlaces(snap, player).forEach { id ->
            val abilities = manaAbilities(snap, id)
            if (abilities.isEmpty()) return@forEach
            if (snap.board.controller(id) != player && snap.state.obj(id)?.owner != player && abilities.none { activatableByOthers(it) }) return@forEach
            val usable = abilities.filter { canActivate(snap, player, id, it) { Int.MAX_VALUE } && Legality.manaUsesLeft(snap, id, it) > 0 }.flatMap { sourcesOf(snap, player, id, it, triggers, reserved) }
            // A source that could make more colours (with any of its abilities) keeps more options open
            val colors = usable.flatMap { it.yields }.flatMap { it.colors }.distinct().size
            usable.forEach { s -> result += s.copy(penalty = penalty(snap, s, colors)) }
        }
        return result.sortedBy { it.penalty }
    }

    /**
     * The choices of objects the costs of [options]' mana abilities ask ([arcanum.engine.decision.Decision.ManaPayment.costChoices]):
     * for each ability with objects among its answers, each part of its cost that chooses objects, in the order of its answers.
     */
    fun costChoices(snap: Snapshot, player: PlayerId, options: List<ManaUse>): List<arcanum.engine.decision.ManaCostChoice> =
        options.filterIsInstance<ManaUse.Ability>().filter { u -> u.answers.any { it is Answer.Objects } }.distinctBy { it.source to it.ability }
            .flatMap { use ->
                val inst = Legality.instance(snap, use.source, use.ability) ?: return@flatMap emptyList()
                val ability = inst.ability as? Ability.Activated ?: return@flatMap emptyList()
                val eval = snap.evaluator(player, self = use.source)
                var index = 0
                costParts(ability).filter { choosesObjects(it) }.mapNotNull { part ->
                    val c = arcanum.engine.casting.Costs.objectChoice(snap, player, null, part, eval, use.source.takeIf { CostPart.TapSelf in ability.cost.parts }, manaAbility = true) ?: return@mapNotNull null
                    arcanum.engine.decision.ManaCostChoice(use.source, use.ability, index++, c.options, c.min, c.max, c.total, c.text)
                }
            }

    /** [ability]'s cost parts as a payment reads them: collecting evidence as the exile it is (CR 701.59a). */
    private fun costParts(ability: Ability.Activated): List<CostPart> = ability.cost.parts.map { p ->
        if (p is CostPart.Action && p.action is arcanum.api.KeywordAction.CollectEvidence) arcanum.engine.casting.Costs.asCostPart(p) else p
    }

    /** Whether [part] chooses objects other than its own source (a random discard chooses none). */
    private fun choosesObjects(part: CostPart): Boolean {
        val what = when (part) {
            is CostPart.Sacrifice -> part.what
            is CostPart.Exile -> part.what
            is CostPart.PutOnBottomOfLibrary -> part.what
            is CostPart.PutIntoGraveyard -> part.what
            is CostPart.Discard -> if (part.random) return false else part.what
            is CostPart.ReturnToHand -> part.what
            is CostPart.TapObjects -> part.what
            else -> return false
        }
        return what is CostObjects.Choose
    }

    /** The [Source]s of the mana ability [use] names with exactly the objects its answers give for its cost (CR 601.2h: the payer
     * chooses them), when those fit what the cost may use; empty when they don't. Life pays the symbols of its own cost [use] says, with [anyLife] any it may.
     * Whether they have the life now isn't asked: another ability may make them gain it first (CR 119.4). */
    fun sourcesFor(snap: Snapshot, player: PlayerId, use: ManaUse.Ability, reserved: Reserved = Reserved.NONE, anyLife: Boolean = false): List<Source> {
        val inst = Legality.instance(snap, use.source, use.ability) ?: return emptyList()
        if (inst.ability !is Ability.Activated || !Legality.isManaAbility(inst.ability as Ability.Activated)) return emptyList()
        if (!canActivate(snap, player, use.source, inst) { Int.MAX_VALUE } || Legality.manaUsesLeft(snap, use.source, inst) <= 0) return emptyList()
        return sourcesOf(snap, player, use.source, inst, manaTriggers(snap, player), reserved,
            given = use.answers.filterIsInstance<Answer.Objects>().map { it.chosen }).filter { anyLife || it.lifeFor.sameAs(use.lifeFor) }
    }

    // ogw fix 9
    /** Whether both name the same symbols, in whatever order. */
    private fun ManaCost?.sameAs(other: ManaCost?): Boolean = (this?.symbols.orEmpty()).groupingBy { it }.eachCount() == (other?.symbols.orEmpty()).groupingBy { it }.eachCount()

    /**
     * The ways life may pay for [asked], the own mana cost of a mana ability [player] activates (CR 107.4f, 601.2g, 602.2b): the symbols it pays, none first, then the fewest first, and one of each
     * choice of alike symbols; a "can't pay life" is read for a mana ability (CR 119.4, 119.8).
     */
    private fun ownLifeWays(snap: Snapshot, player: PlayerId, asked: ManaCost?): List<List<ManaSymbol>> {
        var ways: List<List<ManaSymbol>> = listOf(emptyList())
        if (asked == null) return ways
        val open = lifeSymbols(snap, player, asked, lifeBarred(snap.view, player, manaAbility = true)).map { asked.symbols[it] }
        open.groupingBy { it }.eachCount().forEach { (symbol, n) -> ways = ways.flatMap { w -> (0..n).map { w + List(it) { symbol } } } }
        return ways.sortedBy { it.size }
    }

    /** The places in [cost] of the symbols [paid] with life; null when it doesn't have them all. */
    fun placesOf(cost: ManaCost, paid: ManaCost): Set<Int>? {
        val places = mutableSetOf<Int>()
        paid.symbols.forEach { s -> places += cost.symbols.indices.firstOrNull { it !in places && cost.symbols[it] == s } ?: return null }
        return places
    }

    /** [cost] without the symbols at [places]. */
    fun without(cost: ManaCost, places: Set<Int>): ManaCost = ManaCost(cost.symbols.filterIndexed { i, _ -> i !in places })

    /** Whether [pick] is a set the cost's [choice] may use among [free]: distinct, enough and not too many, reaching its total. */
    private fun fitsGiven(eval: Evaluator, free: List<ObjectId>, choice: arcanum.engine.casting.Costs.ObjectChoice, pick: List<ObjectId>): Boolean {
        if (pick.distinct().size != pick.size || pick.any { it !in free } || pick.size < choice.min) return false
        if (choice.max != null && pick.size > choice.max!!) return false
        val total = choice.total ?: return true
        val need = eval.value(total.atLeast)
        val sum = pick.sumOf { eval.property(total.property, it).coerceAtLeast(0) }
        return if (total.exactly) sum == need else sum >= need
    }

    /** What activating [inst] of [id] takes and adds, one [Source] for each set of objects its cost could use; with [given], only the
     * one using those sets (the payer's own choice, one per part that chooses objects, in order), none when they don't fit. */
    private fun sourcesOf(snap: Snapshot, player: PlayerId, id: ObjectId, inst: AbilityInstance, triggers: List<ManaTrigger>, reserved: Reserved,
        given: List<List<ObjectId>>? = null): List<Source> {
        val ability = (inst.ability as Ability.Activated).let { it.copy(instructions = numbersInPlace(it.instructions)) }
        // m21 fixes: a granted mana ability reads its granter's choices (CR 607.1a, 607.2d)
        val granted = arcanum.engine.query.GrantedMemory.names(snap.state, id, inst.origin)
        val eval = snap.evaluator(player, self = id, names = granted)
        val you = snap.state.player(player)
        // CR 701.59a: collecting evidence as a cost is the exile it is (what the payment's activation asks, Costs.total)
        val parts = ability.cost.parts.map { p ->
            if (p is CostPart.Action && p.action is arcanum.api.KeywordAction.CollectEvidence) arcanum.engine.casting.Costs.asCostPart(p) else p
        }
        // Too few objects for a part is a certain no only when nothing else this payment may do first could bring more (no false denials,
        // owner 2026-11-19): asked only then
        val othersMayAdd = lazy { zonesOthersMayFill(snap, player, id, inst) }
        fun shortIsCertain(zones: Collection<Zone>) = zones.none { it in othersMayAdd.value }
        val tapsSelf = parts.any { it == CostPart.TapSelf }
        if (tapsSelf && id in reserved.tapped) return emptyList()
        var unknown = ability.instructions.announced.isNotEmpty() || ability.instructions.modes != null
        var own: ManaCost? = null
        // ogw fix 9: the symbols of its cost that are the same whatever it announces, and whether all of the cost is told by them
        val fixed = mutableListOf<ManaSymbol>()
        var ownTold = true
        // ogw fix 12
        val pays = mutableListOf<LifeAmount>()
        var energy = 0
        var limit = Legality.manaUsesLeft(snap, id, inst)
        val again = ability.label?.takeIf { Legality.manaUsedAgain(snap, id, inst) }
        var exclusive = false
        var tier = 0
        val leaves = mutableSetOf<ObjectId>()
        // The parts that choose objects: each with what it may choose (a single object each, the first ones otherwise)
        val chosen = mutableListOf<Triple<CostPart, List<List<ObjectId>>, Boolean>>()
        var choosing = 0
        parts.forEach { part ->
            when (part) {
                CostPart.TapSelf, CostPart.UntapSelf -> exclusive = true
                is CostPart.Mana -> {
                    if (part.times == null && part.timesChosenAs == null) fixed += part.cost.symbols.filter { it !is ManaSymbol.Variable }
                    if (part.times != null || part.x != null || part.timesChosenAs != null || part.cost.symbols.any { it is ManaSymbol.Variable }) { unknown = true; ownTold = false }
                    else own = ManaCost((own?.symbols ?: emptyList()) + part.cost.symbols)
                }
                CostPart.ItsManaCost, is CostPart.ItsManaCostLess, is CostPart.ManaCostOf -> { unknown = true; ownTold = false }
                is CostPart.PayLife -> { pays += LifeAmount.of(snap.state, player, eval, part.amount); tier = maxOf(tier, 1) }
                is CostPart.PayEnergy -> eval.value(part.amount).let { n -> if (n > 0) limit = minOf(limit, you.counters(arcanum.api.CounterKind.Energy) / n); energy += n; tier = maxOf(tier, 1) }
                is CostPart.PutCounters -> if (part.on != CostObjects.Self) unknown = true
                    // cr 25: counters that can't be put on it can't pay (CR 118.3, 614.17b)
                    else if (arcanum.engine.casting.Costs.countersBarred(snap, player, id)(id, part.kind)) return emptyList()
                is CostPart.RemoveCounters -> if (part.from == CostObjects.Self) {
                    val n = eval.value(part.amount)
                    val o = snap.state.obj(id)
                    // of no named kind, counters of any kinds add up (CR 122.1)
                    val has = part.kind?.let { o?.counters(it) } ?: o?.counters?.sumOf { it.count } ?: 0
                    if (n > 0) limit = minOf(limit, has / n)
                    tier = 2
                } else unknown = true
                is CostPart.Sacrifice, is CostPart.Exile, is CostPart.PutOnBottomOfLibrary, is CostPart.PutIntoGraveyard, is CostPart.Discard, is CostPart.ReturnToHand,
                is CostPart.TapObjects -> {
                    if (part !is CostPart.TapObjects) tier = 2
                    val what = when (part) {
                        is CostPart.Sacrifice -> part.what
                        is CostPart.Exile -> part.what
                        is CostPart.PutOnBottomOfLibrary -> part.what
                        is CostPart.PutIntoGraveyard -> part.what
                        is CostPart.Discard -> part.what
                        is CostPart.ReturnToHand -> part.what
                        is CostPart.TapObjects -> part.what
                        else -> error("Not this part")
                    }
                    when {
                        what == CostObjects.Self -> { exclusive = true; leaves += id; if (part is CostPart.TapObjects) unknown = true }
                        what is CostObjects.Choose -> {
                            val choice = arcanum.engine.casting.Costs.objectChoice(snap, player, null, part, eval, id.takeIf { CostPart.TapSelf in parts }, manaAbility = true)
                            if (choice == null || (part is CostPart.Discard && part.random)) unknown = true
                            else {
                                val single = choice.min <= 1 && choice.total == null && choice.shared == null && choice.distinct == null
                                // CR 601.2g before 601.2h: what the cost taps must still be there and untapped; what the cost moves away may tap
                                // for mana first but can't also go for mana
                                // aer sweep: nor what this cost moves away by name ("Sacrifice this artifact, Sacrifice an artifact", CR 601.2h)
                                val away = parts.any { it !== part && arcanum.engine.casting.Costs.usesOf(it) == arcanum.engine.casting.Costs.Uses.Moves &&
                                    arcanum.engine.casting.Costs.objectsOf(it) == CostObjects.Self }
                                val free = choice.options.filter { o -> o !in reserved.tapped && (part is CostPart.TapObjects || !reserved.keeps(o) && !(away && o == id)) }
                                // CR 602.2b, 601.2h: a cost can't be paid without enough objects; "with total mana value N or greater" (collect
                                // evidence, CR 701.59a) the first ones that reach it, "exactly N" some that add up to it
                                // CR 601.2h: the payer's own choice, when given, is the only set
                                val pick = given?.let { g -> g.getOrNull(choosing++)?.takeIf { fitsGiven(eval, free, choice, it) } ?: return emptyList() }
                                val some = when {
                                    pick != null -> pick
                                    free.size < choice.min -> null
                                    choice.total != null -> totalReached(eval, free, choice.min, choice.total!!)
                                    single -> free
                                    else -> free.take(choice.min)
                                }
                                when {
                                    pick != null -> chosen += Triple(part, listOf(pick), false)
                                    some != null -> chosen += if (single) Triple(part, some.take(MAX_OBJECTS).map { listOf(it) }, some.size > MAX_OBJECTS)
                                        else Triple(part, listOf(some), true)
                                    shortIsCertain(choiceZones(part)) -> return emptyList()
                                    // Another mana ability may bring what it lacks first: offered, not searched
                                    else -> unknown = true
                                }
                            }
                        }
                        else -> unknown = true
                    }
                }
                else -> unknown = true
            }
        }
        if (id in leaves && reserved.keeps(id)) return emptyList()
        if (limit <= 0) return emptyList()
        // ogw fixes: what changes activation costs changes this one's too (CR 601.2f, 602.2b)
        val owns = if (unknown) listOf(own) else activationCosts(snap, player, id, inst, own)
        own = owns.first()
        // ogw fix 9: one that isn't searched can still be picked by hand, life paying what it may of what its cost surely has
        val lifeWays = ownLifeWays(snap, player, when {
            !ownTold -> ManaCost(fixed)
            unknown && ability.instructions.announced.isEmpty() -> activationMana(snap, player, id, inst, own)
            else -> own
        })
        // cr 49: each of the costs it may pay with the symbols life pays, which are said as the first one has them ([Costs.movedLife])
        val costWays = lifeWays.map { own to it } + owns.drop(1).flatMap { o -> ownLifeWays(snap, player, o).filter { own != null && placesOf(own!!, ManaCost(it)) != null }.map { o to it } }
        // Each combination of the objects its cost could use
        var combos: List<List<Pair<CostPart, List<ObjectId>>>> = listOf(emptyList())
        chosen.forEach { (part, options, _) -> combos = combos.flatMap { c -> options.map { o -> c + (part to o) } }.take(MAX_OBJECTS) }
        val partial = chosen.any { it.third } || (combos.size >= MAX_OBJECTS && chosen.size > 1)
        val readsObjects = partial && kotlinx.serialization.json.Json.encodeToString(arcanum.api.Instructions.serializer(), ability.instructions).let { read ->
            chosen.any { (part, _, _) -> boundBy(part).any { "\"$it\"" in read } } }
        // ogw fix 10-13: what it does to their life, its amounts read once the objects its cost uses are known
        val does = mutableListOf<(Evaluator) -> LifeStep>()
        fun read(step: Step) {
            when (val effect = (step as? Step.Do)?.effect) {
                // cr 75: mana for a player still to be chosen, or whose type each player who gets it chooses, isn't told
                is Effect.AddMana -> if (effect.players != arcanum.api.Players.You && (effect.players !is arcanum.api.Players.Each || effect.mana.kind !is ManaKind.Fixed)) unknown = true
                // CR 120: to the player who activates it, whichever way the definition says "you"
                is Effect.DealDamage -> {
                    if (effect.parts.any { (to, _) -> to.players != arcanum.api.Players.You || to.objects != null || to.target != null }) unknown = true
                    else {
                        if (effect.parts.sumOf { (_, n) -> eval.value(n) } > 0) tier = maxOf(tier, 1)
                        does += { e -> LifeAmount.sum(effect.parts.map { LifeAmount.of(snap.state, player, e, it.amount) }).let { n -> LifeStep.Damage(n.now, read = n.takeIf { it.varies },
                            cantBePrevented = effect.cantBePrevented) } }
                    }
                }
                // ogw fix 10: each player's loss is theirs too
                is Effect.LoseLife -> if (player in eval.players(effect.players)) {
                    tier = maxOf(tier, 1)
                    does += { e -> LifeAmount.of(snap.state, player, e, effect.amount).let { n -> LifeStep.Loss(n.now, read = n.takeIf { it.varies }) } }
                }
                // "Each opponent gains 1 life": nothing a payment reads, but given up all the same
                is Effect.GainLife -> if (player in eval.players(effect.players)) does += { e -> LifeAmount.of(snap.state, player, e, effect.amount).let { n -> LifeStep.Gain(n.now, read = n.takeIf { it.varies }) } }
                    else tier = maxOf(tier, 1)
                // mh3 fixes: revealing what a choice chose changes nothing a payment reads
                is Effect.Reveal -> if (effect.objects !is arcanum.api.Objects.Bound) unknown = true
                // ogw fix 10: "If you control a Forest, you gain 1 life", its condition as it is now: not where what the cost takes away may change it
                else -> if (step is Step.If && leaves.isEmpty() && chosen.isEmpty() && (step.then + step.otherwise).all { ((it as? Step.Do)?.effect).let { e -> e is Effect.GainLife || e is Effect.LoseLife } })
                    (if (eval.holds(step.condition)) step.then else step.otherwise).forEach(::read)
                else if (step !is Step.Choose && step !is Step.BindValue) unknown = true
            }
        }
        ability.instructions.steps.forEach(::read)
        // cr 59, CR 608.2c: an amount read once instructions written before it are carried out isn't told by the game as it is now
        // (revealing what a choice chose changes nothing it could read)
        ability.instructions.steps.filterNot { ((it as? Step.Do)?.effect as? Effect.Reveal)?.objects is arcanum.api.Objects.Bound }.let { steps -> actsAt(steps).let { at -> if (steps.drop(at).any { ((it as? Step.Do)?.effect as? Effect.AddMana)?.mana?.let(::readsTheGame) == true }) unknown = true } }
        // ogw fix 13: what the triggered mana abilities its tap sets off do to their life (CR 605.4a), each with the types of mana it asks for
        val also = if (tapsSelf) triggeredLife(snap, player, id, triggers) else emptyList()
        // ogw fix 14
        val played = if (tapsSelf) triggers.filter { it.follow != Follow.Read && it.of(id) }.maxOfOrNull { it.follow } ?: Follow.Read else Follow.Read
        // mh3 fixes: the objects its choice steps may choose, the mana counted from them: each number of them, the first ones (a card
        // stands for any other there: only how many counts), up to MAX_ANNOUNCED
        var picked: List<List<Pair<String, List<ObjectId>>>> = listOf(emptyList())
        arcanum.engine.casting.Plan.manaChoices(ability).forEach { (_, step) ->
            val choice = step.choice as arcanum.api.Choice.Objects
            val options = eval.inZonesOf(choice.filter).filter { snap.state.obj(it) != null && eval.matches(choice.filter, it) }
            val min = eval.value(choice.min)
            val max = minOf(choice.max?.let { eval.value(it) } ?: options.size, options.size, MAX_ANNOUNCED)
            if (min > max) return emptyList()
            picked = picked.flatMap { p -> (min..max).map { n -> p + (step.bind to options.take(n)) } }
        }
        return combos.flatMap { combo -> picked.map { combo to it } }.flatMap { (combo, choices) ->
            // An amount it announces: its colours are read with one mana (the search leaves it out: [Source.unknown])
            var names = ability.instructions.announced.fold(granted) { b, name -> b.with(name, NamedValue.Number(1)) }
            val taps = mutableSetOf<ObjectId>()
            val away = leaves.toMutableSet()
            combo.forEach { (part, ids) ->
                boundBy(part).forEach { names = names.with(it, NamedValue.Objects(ids)) }
                if (part is CostPart.TapObjects) taps.addAll(ids) else away.addAll(ids)
            }
            choices.forEach { (name, ids) -> names = names.with(name, NamedValue.Objects(ids)) }
            yieldsEach(snap, player, id, ability.copy(instructions = ability.instructions.copy(steps = ability.instructions.steps.map { withChosenColors(ability, it) })), names, gone = away).mapNotNull each@{ (order, ys) ->
            // Mana only inside other steps ("you may pay {1}; if you do, add {G}{G}") can't be read here
            val cantRead = unknown || ability.instructions.steps.none { (it as? Step.Do)?.effect is Effect.AddMana }
            // Nothing from the objects tried, but another may make some (a Treasure's mana value, then a real artifact's): kept, not searched
            if (ys.isEmpty() && !cantRead && !readsObjects) return@each null
            // ogw fix 10: what it gains and loses as it resolves, amounts of what its cost took too
            val named = snap.evaluator(player, self = id, names = names)
            val itself = does.map { it(named) }
            val bonus = if (tapsSelf) triggeredMana(snap, id, ys, triggers) else emptyList()
            costWays.map { (asked, paid) ->
            // ogw fix 9: what life pays of its own cost, apart from what is left for mana (null: nothing)
            val left = asked?.let { o -> placesOf(o, ManaCost(paid))?.let { without(o, it) } ?: o }?.takeIf { paid.isEmpty() || it.symbols.isNotEmpty() }
            val made = Source(id, inst.origin, ability, ys, 0, exclusive, ownCost = left, otherWay = asked != own, life = pays.sumOf { it.now } + 2 * paid.size, lifeFor = paid.takeIf { it.isNotEmpty() }?.let { ManaCost(it) },
                taps = taps, leaves = away,
                answers = combo.map { (_, ids) -> Answer.Objects(ids) } + choices.map { (_, ids) -> Answer.Objects(ids) }, order = order, limit = if (exclusive) 1 else limit,
                bonus = bonus, played = played, unknown = cantRead || ys.isEmpty(), partial = partial,
                readsObjects = readsObjects, energy = energy, needsItself = parts.any { arcanum.engine.casting.Costs.objectsOf(it) == CostObjects.Self }, again = again)
            // CR 106.12a: which of them trigger may depend on the type of mana it makes
            waysMade(made, also).map { (whenMade, more) ->
                val steps = (itself + more).filter { it.now > 0 || it.read != null || it is LifeStep.Damage && it.others.isNotEmpty() }
                val hurts = steps.filter { it !is LifeStep.Gain }.sumOf { it.now }
                val worse = if (paid.isNotEmpty() || more.any { it !is LifeStep.Gain && it.now > 0 }) 1 else 0
                made.copy(does = steps, damage = hurts, reads = pays.takeIf { of -> of.any { it.varies } || steps.any { it.read != null } }, whenMade = whenMade, tier = maxOf(tier, worse))
            }
            }.flatten()
            }.flatten()
        }
    }

    // ogw fixes
    /**
     * The mana activating [inst] of [id] asks [player] for, null when none: the [printed] mana of its cost as the effects that change activation costs leave it (CR 118.7, 601.2f, 602.2b:
     * "Activated abilities of creatures you control cost {2} less to activate", "… of sources with the chosen name cost {2} more"), a cost with no mana in it raised too. Worked out as
     * the activation's own total ([Plan.total]) where one of them is or may be about it.
     */
    fun activationMana(snap: Snapshot, player: PlayerId, id: ObjectId, inst: AbilityInstance, printed: ManaCost?): ManaCost? =
        activationCosts(snap, player, id, inst, printed).first()

    // cr 49
    /** [activationMana], then what may be paid instead of it: how its hybrid and Phyrexian symbols are paid is announced before the cost is reduced (CR 601.2b, 601.2f, 602.2b,
     * 118.7e: {W/U}{W/B} less {W} is {W/B}, or {U}; [arcanum.engine.casting.TotalCost.orMana]). */
    fun activationCosts(snap: Snapshot, player: PlayerId, id: ObjectId, inst: AbilityInstance, printed: ManaCost?): List<ManaCost?> {
        val ability = inst.ability as Ability.Activated
        fun counts(change: arcanum.api.CostChange) = printed != null || change is arcanum.api.CostChange.More
        val changed = ability.rules.costChange?.let(::counts) == true || printed != null && ability.label == arcanum.api.AbilityLabel.PowerUp || snap.view.game.rules.any { applied ->
            val m = applied.mechanic as? Mechanic.CostChange ?: return@any false
            counts(m.change) && isAbout(snap.evaluator(applied.controller, self = applied.source, names = applied.names), m.what, ability, id) != false
        }
        if (!changed) return listOf(printed)
        return announcing(snap, player, id, inst.origin, ability).total.let { total -> if (total.hasMana) listOf(total.mana) + total.orMana else listOf(null) }
    }

    /** The activation of mana ability [origin] of [source] begun on [snap]'s state: on the Stack, provisionally (CR 602.2a, b). */
    private fun announcing(snap: Snapshot, player: PlayerId, source: ObjectId, origin: AbilityOrigin, ability: Ability.Activated): Plan =
        Plan(snap.state, Continuation.Announcing(player, Announced.Ability(source, origin, ability), AnnounceStage.Modes, Choices(item = "own.$source")), every = false)

    /** Whether [filter], what a cost change is about, is about [ability] of [source] being activated; null when that isn't told here. */
    private fun isAbout(e: Evaluator, filter: ObjectFilter, ability: Ability.Activated, source: ObjectId): Boolean? = when (filter) {
        ObjectFilter.Any -> true
        is ObjectFilter.Category -> if (filter.category == arcanum.api.ObjectCategory.Spell) false else null
        is ObjectFilter.AbilityOf -> if (filter.keyword == null) abilityMatches(e, filter, ability, source) else null
        is ObjectFilter.Not -> isAbout(e, filter.filter, ability, source)?.not()
        is ObjectFilter.And -> filter.all.map { isAbout(e, it, ability, source) }.let { all -> if (false in all) false else if (null in all) null else true }
        is ObjectFilter.Or -> filter.any.map { isAbout(e, it, ability, source) }.let { any -> if (true in any) true else if (null in any) null else false }
        else -> null
    }

    /** The names the objects chosen for the cost part [part] are kept under for the ability to read. */
    private fun boundBy(part: CostPart): List<String> = when (part) {
        is CostPart.Sacrifice -> listOfNotNull(part.preBind, part.postBind)
        is CostPart.Exile -> listOfNotNull(part.preBind, part.postBind)
        is CostPart.PutOnBottomOfLibrary -> listOfNotNull(part.preBind, part.postBind)
        is CostPart.PutIntoGraveyard -> listOfNotNull(part.preBind, part.postBind)
        is CostPart.Discard -> listOfNotNull(part.preBind, part.postBind)
        is CostPart.ReturnToHand -> listOfNotNull(part.preBind, part.postBind)
        is CostPart.TapObjects -> listOfNotNull(part.bind)
        else -> emptyList()
    }

    /** Some of [free], at least [min] of them, whose [total] property adds up to it ("N or greater": the first ones that reach it; "exactly
     * N": some that add up to it, [arcanum.engine.casting.Costs.exactSubset]); null when none do. Values below 0 count as 0 (CR 107.1b). */
    private fun totalReached(eval: Evaluator, free: List<ObjectId>, min: Int, total: arcanum.api.Total): List<ObjectId>? {
        val need = eval.value(total.atLeast)
        fun value(o: ObjectId) = eval.property(total.property, o).coerceAtLeast(0)
        if (total.exactly) return arcanum.engine.casting.Costs.exactSubset(free, min, need, ::value)
        val taken = mutableListOf<ObjectId>()
        var sum = 0
        for (o in free) {
            if (sum >= need && taken.size >= min) break
            taken += o
            sum += value(o)
        }
        return taken.takeIf { sum >= need && it.size >= min } // none of a total of 0 (CR 701.59a)
    }

    /** The zones a cost part's choice of objects chooses from. */
    internal fun choiceZones(part: CostPart): List<Zone> = when (part) {
        is CostPart.Exile -> listOf(part.from) + part.alsoFrom
        is CostPart.PutOnBottomOfLibrary -> listOf(part.from)
        is CostPart.PutIntoGraveyard -> listOf(part.from)
        is CostPart.Discard -> listOf(Zone.Hand)
        else -> listOf(Zone.Battlefield)
    }

    /**
     * The zones objects may come into while [player] pays, before [inst] of [id] is activated (CR 601.2g: mana abilities, in any order;
     * CR 601.2h: the parts of one cost, in any order): what the costs of their other mana abilities and the other parts of its own move
     * objects to (a sacrifice or discard fills a graveyard, CR 701.21a, 701.9a), and every zone for an ability that does more than add
     * mana, deal damage to or make its controller lose or gain life, or put counters (what it does can't be told here). A part lacking
     * objects is a certain no only when its zones aren't among them.
     */
    private fun zonesOthersMayFill(snap: Snapshot, player: PlayerId, id: ObjectId, inst: AbilityInstance): Set<Zone> {
        val zones = mutableSetOf<Zone>()
        fun costFills(source: ObjectId, part: CostPart) {
            when (part) {
                // a token sacrificed is no card (CR 111.1) and puts none into a graveyard; a permanent goes to its owner's (CR 701.21a)
                is CostPart.Sacrifice -> if (part.what != CostObjects.Self || snap.state.obj(source)?.let { !it.isToken && it.owner == player } != false) zones += Zone.Graveyard
                is CostPart.Discard -> zones += Zone.Graveyard
                is CostPart.ReturnToHand -> zones += Zone.Hand
                is CostPart.Exile -> zones += Zone.Exile
                is CostPart.PutOnBottomOfLibrary -> zones += Zone.Library
                is CostPart.PutIntoGraveyard -> zones += Zone.Graveyard
                is CostPart.OneOf -> part.options.forEach { o -> o.parts.forEach { costFills(source, it) } }
                // CR 701.59a, 701.61a: collecting evidence and foraging are the exiles and sacrifices they are; other keyword actions can't be told
                is CostPart.Action -> arcanum.engine.casting.Costs.asCostPart(part).let { if (it is CostPart.Action) zones += ALL_ZONES else costFills(source, it) }
                else -> Unit
            }
        }
        (inst.ability as Ability.Activated).cost.parts.forEach { costFills(id, it) }
        manaPlaces(snap, player).forEach { other ->
            val theirs = snap.board.controller(other) == player || snap.state.obj(other)?.owner == player
            manaAbilities(snap, other).forEach { each ->
                if (other == id && each.origin == inst.origin || !theirs && !activatableByOthers(each)) return@forEach
                val ability = each.ability as Ability.Activated
                ability.cost.parts.forEach { costFills(other, it) }
                val plain = ability.instructions.steps.all { step ->
                    step is Step.Choose || step is Step.BindValue || when ((step as? Step.Do)?.effect) {
                        is Effect.AddMana, is Effect.DealDamage, is Effect.LoseLife, is Effect.GainLife, is Effect.PutCounters -> true
                        else -> false
                    }
                }
                if (!plain) zones += ALL_ZONES
            }
        }
        return zones
    }

    // jou fixes 3
    /** What paying mana may bring where before the rest of a cost is paid (CR 601.2g, h): [objects] by the zone they may come into, and zones where what comes can't be told
     * ([open]: a card drawn or milled). [by]: whose abilities or tapping do it, those of [again] more than once or in ways not all listed. */
    class Brought(val objects: Map<Zone, Set<ObjectId>>, val open: Set<Zone>, val by: Set<ObjectId>, private val again: Set<ObjectId>) {
        fun unsure(use: ManaUse.Ability): Boolean = use.source in again
        companion object { val NOTHING = Brought(emptyMap(), emptySet(), emptySet(), emptySet()) }
    }

    /** What [player] may bring into zones by paying mana with their mana abilities (when [canSpendMana]) and in [ways]: what the costs of those abilities move there (CR 701.21a, 701.9a), what
     * they and the mana abilities that trigger on them draw or mill; anything, for an effect not known here. */
    fun brought(snap: Snapshot, player: PlayerId, ways: List<ManaPaymentWay>, canSpendMana: Boolean): Brought {
        val objects = mutableMapOf<Zone, MutableSet<ObjectId>>()
        val open = mutableSetOf<Zone>()
        val by = mutableSetOf<ObjectId>()
        val again = mutableSetOf<ObjectId>()
        if (ManaPaymentWay.ExileFromGraveyard in ways) objects.getOrPut(Zone.Exile) { mutableSetOf() } += snap.state.player(player).graveyard
        fun effects(source: ObjectId, steps: List<Step>) = steps.forEach { step ->
            if (step is Step.Choose || step is Step.BindValue) return@forEach
            val zones = when ((step as? Step.Do)?.effect) {
                is Effect.AddMana, is Effect.DealDamage, is Effect.LoseLife, is Effect.GainLife, is Effect.PutCounters -> return@forEach
                is Effect.Draw -> listOf(Zone.Hand)
                is Effect.Mill -> listOf(Zone.Graveyard)
                else -> ALL_ZONES
            }
            open += zones
            by += source
        }
        if (canSpendMana) {
            val triggers = manaTriggers(snap, player)
            sources(snap, player, Reserved.NONE).distinctBy { it.id to it.origin }.forEach { s ->
                fun cost(part: CostPart) {
                    val zone = when (part) {
                        is CostPart.Sacrifice, is CostPart.Discard, is CostPart.PutIntoGraveyard -> Zone.Graveyard
                        is CostPart.ReturnToHand -> Zone.Hand
                        is CostPart.Exile -> Zone.Exile
                        is CostPart.PutOnBottomOfLibrary -> Zone.Library
                        is CostPart.Mill -> { open += Zone.Graveyard; by += s.id; return }
                        is CostPart.OneOf -> return part.options.forEach { o -> o.parts.forEach(::cost) }
                        is CostPart.Action -> return arcanum.engine.casting.Costs.asCostPart(part).let { if (it is CostPart.Action) { open += ALL_ZONES; by += s.id } else cost(it) }
                        else -> return
                    }
                    val eval = snap.evaluator(player, self = s.id, names = arcanum.engine.query.GrantedMemory.names(snap.state, s.id, s.origin))
                    val moved = (if (arcanum.engine.casting.Costs.objectsOf(part) == CostObjects.Self) listOf(s.id)
                        else { again += s.id; arcanum.engine.casting.Costs.objectChoice(snap, player, null, part, eval)?.options ?: s.leaves.toList() })
                        // a token is no card and stays in no other zone (CR 111.1, 704.5d)
                        .filter { snap.state.obj(it)?.isToken == false }
                    if (moved.isEmpty()) return
                    objects.getOrPut(zone) { mutableSetOf() } += moved
                    by += s.id
                }
                s.ability.cost.parts.forEach(::cost)
                effects(s.id, s.ability.instructions.steps)
                if (s.ability.cost.parts.any { it == CostPart.TapSelf }) triggers.filter { it.of(s.id) }.forEach { effects(s.id, it.ability.instructions.steps) }
            }
        }
        return Brought(objects, open, by, again)
    }

    /** "Whenever you tap a land for mana, add …" (CR 605.1b) as [player] would get it: what taps it, what it adds, and all that its [ability] does, whose controller is [controller]. */
    private class ManaTrigger(val eval: Evaluator, val controller: PlayerId, val pattern: arcanum.api.EventPattern.Tap, val productions: List<ManaProduction>, val ability: Ability.Triggered,
        // ogw fix 14
        val follow: Follow) {
        /** Whether tapping [id] for mana may trigger it. */
        fun of(id: ObjectId): Boolean = (ability.trigger as arcanum.api.Trigger.On).events.any { it is arcanum.api.EventPattern.Tap && eval.matches(it.objects, id) }
    }

    /** How much of [ability] is read ([Follow]): mana of a fixed amount, and what it does to life. */
    private fun followOf(ability: Ability.Triggered): Follow {
        fun fixed(kind: ManaKind) = when (kind) {
            is ManaKind.Fixed -> kind.times.let { it == null || it is Value.Fixed }
            is ManaKind.Choose -> kind.amount is Value.Fixed
            is ManaKind.SameAsProduced -> kind.amount is Value.Fixed
            else -> false
        }
        val on = ability.trigger as arcanum.api.Trigger.On
        val tap = on.events.first() as arcanum.api.EventPattern.Tap
        val effects = ability.instructions.steps.filterNot { it is Step.BindValue }.map { (it as? Step.Do)?.effect }
        val read = effects.all { it is Effect.AddMana && fixed(it.mana.kind) || it is Effect.GainLife || it is Effect.LoseLife || it is Effect.DealDamage } && ability.instructions.replacements.isEmpty() &&
            on == arcanum.api.Trigger.On(on.events) && on.events.size == 1 && tap.by == null
        val limited = ability.perTurn != null || ability.once || ability.actionOncePerTurn || ability.interveningIf != null || ability.triggersOnlyIf != null
        return when {
            !read -> Follow.Played
            !limited -> Follow.Read
            effects.any { it is Effect.LoseLife || it is Effect.DealDamage } -> Follow.Played
            else -> Follow.Limited
        }
    }

    private fun manaTriggers(snap: Snapshot, player: PlayerId): List<ManaTrigger> {
        // CR 603.2d
        val moreOften by lazy { snap.view.game.rules.any { it.mechanic is Mechanic.TriggersAdditionalTime } }
        fun read(printed: Ability.Triggered, controller: PlayerId, eval: () -> Evaluator): ManaTrigger? {
            if (!arcanum.engine.trigger.Triggers.isManaTrigger(printed)) return null
            val ability = printed.copy(instructions = numbersInPlace(printed.instructions))
            val pattern = (ability.trigger as arcanum.api.Trigger.On).events.firstOrNull() as? arcanum.api.EventPattern.Tap ?: return null
            val productions = ability.instructions.steps.mapNotNull { ((it as? Step.Do)?.effect as? Effect.AddMana) }
                .filter { add -> add.players != arcanum.api.Players.You || controller == player }.map { it.mana }
            return ManaTrigger(eval(), controller, pattern, productions, ability, if (moreOften) Follow.Played else followOf(ability))
        }
        return snap.state.phasedIn.flatMap { id ->
            snap.view[id]?.characteristics?.abilities.orEmpty().mapNotNull { inst ->
                val ability = inst.ability as? Ability.Triggered ?: return@mapNotNull null
                val controller = snap.board.controller(id) ?: return@mapNotNull null
                read(ability, controller) { snap.evaluator(controller, self = id) }
            }
        // CR 603.7: and what an effect has made trigger for a time ("Until end of turn, whenever a player taps an Island for mana, …")
        } + arcanum.engine.trigger.Triggers.delayedNow(snap.state).filter { it.repeats }.mapNotNull { dt ->
            read(Ability.Triggered(dt.trigger, dt.instructions), dt.controller) { Evaluator(snap.board, arcanum.engine.query.Context(dt.controller, dt.source, dt.names)) }
        }
    }

    // ogw fix 13
    /** What a triggered mana ability does to the life of the player who uses the mana ability that sets it off ([steps]), when that makes one of the types [wanted] (null: any, CR 106.12a). */
    private class TriggeredLife(val wanted: Set<Color?>?, val steps: List<LifeStep>)

    /** What each of [triggers] that triggers as [player] taps [id] for mana does to their life, in the order of its text: to the players it names, "that player" too, from its own source, as
     * much as it says now, and what it does under a condition as that is now (CR 605.4a, 608.2c). */
    private fun triggeredLife(snap: Snapshot, player: PlayerId, id: ObjectId, triggers: List<ManaTrigger>): List<TriggeredLife> = triggers.mapNotNull { t ->
        if (!changesLife(t.ability.instructions.steps) || !t.eval.matches(t.pattern.objects, id)) return@mapNotNull null
        val eval = t.eval.with(t.eval.ctx.copy(event = arcanum.engine.state.TriggerEvent(listOf(arcanum.engine.state.RoleObjects(arcanum.api.EventRole.Object, listOf(id))), listOfNotNull(t.eval.controllerOf(id)))))
        val by = LifeStep.By(t.eval.ctx.self, t.controller)
        fun told(amount: Value) = LifeAmount.of(snap.state, player, eval, amount)
        fun of(step: Step): List<LifeStep> = when (val effect = (step as? Step.Do)?.effect) {
            is Effect.GainLife -> if (player in eval.players(effect.players)) listOf(told(effect.amount).let { n -> LifeStep.Gain(n.now, by, n.takeIf { it.varies }) }) else emptyList()
            is Effect.LoseLife -> if (player in eval.players(effect.players)) listOf(told(effect.amount).let { n -> LifeStep.Loss(n.now, by, n.takeIf { it.varies }) }) else emptyList()
            is Effect.DealDamage -> eval.objects(effect.source).firstOrNull()?.let { dealing ->
                val dealt = effect.parts.flatMap { (to, n) ->
                    (to.players?.let { eval.players(it) }.orEmpty().map { TargetRef.Player(it) } + to.objects?.let { eval.objects(it) }.orEmpty().map { TargetRef.Object(it) }).map { it to n } }
                val (theirs, others) = dealt.partition { (to, _) -> to == TargetRef.Player(player) }
                val n = LifeAmount.sum(theirs.map { told(it.second) })
                listOf(LifeStep.Damage(n.now, LifeStep.By(dealing, t.controller), n.takeIf { it.varies }, others.map { (to, amount) -> to to eval.value(amount) }.filter { it.second > 0 }, effect.cantBePrevented))
            }.orEmpty()
            else -> if (step is Step.If) (if (eval.holds(step.condition)) step.then else step.otherwise).flatMap(::of) else emptyList()
        }
        TriggeredLife(arcanum.engine.trigger.EventMatcher.producing(t.eval, t.pattern), t.ability.instructions.steps.flatMap(::of).filter { it.now > 0 || it.read != null || it is LifeStep.Damage && it.others.isNotEmpty() })
            .takeIf { it.steps.isNotEmpty() }
    }

    /** Whether any of [steps] deals damage, or makes a player gain or lose life. */
    private fun changesLife(steps: List<Step>): Boolean = steps.any { step ->
        (step as? Step.Do)?.effect.let { it is Effect.DealDamage || it is Effect.LoseLife || it is Effect.GainLife } || step is Step.If && (changesLife(step.then) || changesLife(step.otherwise))
    }

    /** The uses of [source] by which of [also] trigger with the mana they make: for each different set of those, the types that tell ([Source.whenMade]), and what they do. */
    private fun waysMade(source: Source, also: List<TriggeredLife>): List<Pair<Map<Set<Color?>, Boolean>, List<LifeStep>>> {
        val asked = also.mapNotNull { it.wanted }.distinct()
        val ways = if (asked.isEmpty()) listOf(emptyMap()) else ownPicks(source).map { p -> typesOf(p).let { types -> asked.associateWith { wanted -> types.any { it in wanted } } } }.distinct()
        return ways.map { way -> (if (ways.size == 1) emptyMap() else way) to also.filter { it.wanted == null || way[it.wanted] == true }.flatMap { it.steps } }
    }

    /** Whether [use] taps its own source for mana (CR 106.12). */
    fun tapsItself(snap: Snapshot, use: ManaUse.Ability): Boolean = CostPart.TapSelf in (Legality.instance(snap, use.source, use.ability)?.ability as? Ability.Activated)?.cost?.parts.orEmpty()

    /** What some sources set off, tapped for mana: which of them a triggered mana ability that may cost life ([hurt]), and whether one of them one whose doing is [played] ([Source.played]). */
    class Tapping(val hurt: Set<ObjectId>, val played: Boolean) {
        companion object { val NONE = Tapping(emptySet(), played = false) }
    }

    /** The [Tapping] of [sources] by [player]. */
    fun tapping(snap: Snapshot, player: PlayerId, sources: Set<ObjectId>): Tapping {
        val all = manaTriggers(snap, player)
        if (all.isEmpty()) return Tapping.NONE
        val played = all.any { t -> t.follow != Follow.Read && sources.any { t.of(it) } }
        val triggers = all.filter { changesLife(it.ability.instructions.steps) }
        return Tapping(if (triggers.isEmpty()) emptySet() else sources.filter { id -> triggeredLife(snap, player, id, triggers).any { t -> t.steps.any { it !is LifeStep.Gain } } }.toSet(), played)
    }

    // ogw fix 14
    /** An order of activations that pays, found by playing them: its [steps] left, and [boards], what the game is after each. */
    class Order(private val game: PlayedMana, val steps: List<PlayedMana.Step>, private val boards: List<Any>) {
        /** The rest of it, when the game is in [state] as it was there once the first step was taken, with [funds]; null when it isn't, or nothing is left. */
        fun after(state: arcanum.engine.state.GameState, funds: List<Int>): Order? =
            if (steps.size < 2 || game.keyOf(state, funds) != boards.first()) null else Order(game, steps.drop(1), boards.drop(1))
    }

    /** An order in which [player] can activate all of [uses] from the board of [snap], with the pool mana of [funds], and then pay [goal] (CR 601.2g, h), leaving them alive where one does; null
     * when none is found. [begun]: the label of the ability whose activation it pays for (CR 702.177b). */
    fun orderOf(snap: Snapshot, player: PlayerId, uses: List<ManaUse.Ability>, funds: List<Int>, goal: Goal, begun: arcanum.api.AbilityLabel? = null): Order? {
        val game = PlayedMana(snap, player, PlayedMana.Steps(), uses.map { it.source }.toSet(), funds, begun) { board, own, spending -> ownWays(board, own, spending, player, goal.spending, emptyList()) }
        fun pays(board: PlayedMana.Board, alive: Boolean): Boolean {
            val others = goal.others.filter { p -> (p.use as? ManaUse.Special)?.let { game.kept(board, it.objects.toSet(), untapped = it.way != ManaPaymentWay.ExileFromGraveyard) } != false }
            val pool = board.snap.state.player(player).manaPool
            val mana = board.funds.filter { goal.spending.takes(pool[it]) }.map { goal.spending.payer(pool[it], ManaUse.Pool(it)) }
            return assign(goal.needs, mana + others) != null && LifeTotals(board.snap, player).let { it.pays(it.now, listOf(LifeAmount.of(goal.symbolLife)) + goal.life, alive) }
        }
        val board = game.all(uses) { pays(it, alive = true) } ?: game.all(uses) { pays(it, alive = false) } ?: return null
        return Order(game, board.path, generateSequence(board) { it.before }.map { it.key }.toList().reversed().drop(1))
    }

    /** The ways to pay the [own] cost of a mana ability, which takes mana as [spending] says, on [board] ([waysToPay]): what the cost of the payment ([cost]) and the own costs of [others] don't
     * take first. */
    private fun ownWays(board: PlayedMana.Board, own: ManaCost, spending: Spending, player: PlayerId, cost: Spending, others: List<Spending>): List<List<Int>> {
        val pool = board.snap.state.player(player).manaPool
        val taken = board.funds.filter { spending.takes(pool[it]) }.sortedBy { i -> (others + cost).count { it.takes(pool[i]) } }
        val payers = taken.map { spending.payer(pool[it], ManaUse.Pool(it)) }
        return assignments(needs(own), payers) { a -> kindOf(a) to (others + cost).map { o -> if (o.takes(a.unit!!)) o.payer(a.unit, a.use).colors else null } }.map { way -> way.map { taken[it] } }
    }

    /** What the triggered mana abilities (CR 605.1b) add when [id] taps for the mana [yields]. */
    private fun triggeredMana(snap: Snapshot, id: ObjectId, yields: List<Yield>, triggers: List<ManaTrigger>): List<Yield> = triggers.flatMap { t ->
        if (!t.eval.matches(t.pattern.objects, id)) return@flatMap emptyList()
        // "tapped for mana of the chosen color": where the colour is chosen as the mana is made, only when it is that one ([bonusOf])
        val wanted = arcanum.engine.trigger.EventMatcher.producing(t.eval, t.pattern)
        if (wanted != null && yields.none { y -> y.colors.any { it in wanted } }) return@flatMap emptyList()
        t.productions.flatMap { production ->
            when (val kind = production.kind) {
                is ManaKind.SameAsProduced -> {
                    val colors = yields.flatMap { it.colors }.distinct()
                    val amount = t.eval.value(kind.amount)
                    if (amount <= 0 || colors.isEmpty()) emptyList()
                    else listOf(Yield(colors, amount, choice = colors.size > 1, production, snow = false))
                }
                else -> yieldsOf(snap, t.eval, production, snow = false)
            }
        }.map { if (wanted == null) it else it.copy(ifMade = wanted) }
    }

    private fun activatableByOthers(inst: AbilityInstance): Boolean =
        (inst.ability as? Ability.Activated)?.rules?.activatedBy != arcanum.api.PlayerFilter.You

    /** Cheaper sources are used first: lands before other permanents, few colours before many, nothing given up. */
    private fun penalty(snap: Snapshot, source: Source, colors: Int): Int {
        val c = snap.view[source.id]?.characteristics
        var p = colors * 2
        if (c?.isType(CardType.Creature) == true) p += 10
        if (c?.isType(CardType.Land) != true) p += 3
        if (source.ownCost != null) p += 5
        if (source.damage > 0) p += 30
        // ogw fix 9: the more symbols of its own cost life pays, the later
        if (source.paysLife) p += 40 * maxOf(1, source.lifeFor?.symbols?.size ?: 0)
        if (source.leaves.isNotEmpty()) p += 100
        if (source.amount > 1) p += 1
        return p
    }

    // ---- Paying

    /** One requirement of a cost: one of [alternatives], each a list of single-mana needs, or 2 life when [life]. */
    data class Need(val symbolIndex: Int, val alternatives: List<List<(Payer) -> Boolean>>, val life: Boolean, val generic: Boolean)

    /** The least mana that pays [cost], Phyrexian symbols and those of [lifeOk] paid with life (X symbols as replaced, [withX]). */
    fun leastMana(cost: ManaCost, lifeOk: Collection<Int> = emptyList()): Long = cost.symbols.withIndex().sumOf { (i, s) ->
        if (i in lifeOk) 0L else when (s) {
            is ManaSymbol.Generic -> s.amount.toLong()
            is ManaSymbol.Variable, is ManaSymbol.Phyrexian, is ManaSymbol.PhyrexianHybrid -> 0L
            else -> 1L
        }
    }

    /** The most mana [cost] can take, Phyrexian symbols paid with mana (X symbols as replaced, [withX]). */
    private fun mostMana(cost: ManaCost): Long = cost.symbols.sumOf { s ->
        when (s) {
            is ManaSymbol.Generic -> s.amount.toLong()
            is ManaSymbol.GenericHybrid -> maxOf(1L, s.amount.toLong())
            is ManaSymbol.Variable -> 0L
            else -> 1L
        }
    }

    /** The needs of [cost]: X symbols must have been replaced already ([withX]). */
    fun needs(cost: ManaCost, lifeFor: Set<Int> = emptySet()): List<Need> = cost.symbols.flatMapIndexed { i, s ->
        fun color(c: Color): (Payer) -> Boolean = { c in it.colors }
        val colorless: (Payer) -> Boolean = { null in it.colors }
        // iko chunk 03: mana that "can't be spent to pay generic mana costs" pays only the other symbols (CR 106.6, 107.4b)
        val any: (Payer) -> Boolean = { it.unit?.notForGeneric != true }
        // mh3 fixes: a symbol paid with life (Phyrexian, or "you may pay 2 life rather than pay that mana", [lifeSymbols]) needs no mana
        if (i in lifeFor) return@flatMapIndexed listOf(Need(i, emptyList(), life = true, generic = false))
        when (s) {
            is ManaSymbol.Generic -> List(s.amount) { Need(i, listOf(listOf(any)), life = false, generic = true) }
            is ManaSymbol.Colored -> listOf(Need(i, listOf(listOf(color(s.color))), false, false))
            ManaSymbol.Colorless -> listOf(Need(i, listOf(listOf(colorless)), false, false))
            ManaSymbol.Snow -> listOf(Need(i, listOf(listOf { p: Payer -> p.snow }), false, false))
            is ManaSymbol.Variable -> emptyList()
            // m12, CR 107.4b: the restriction is on the mana spent: a creature, an artifact or a card pays for it as for any generic mana (CR 702.51a, 702.66a, 702.126a);
            // not for a waterbend cost, whose own generic mana alone is paid by tapping (CR 701.67b)
            is ManaSymbol.GenericOf -> listOf(Need(i, listOf(listOf { p: Payer ->
                if (p.unit == null) (p.use as? ManaUse.Special)?.way != ManaPaymentWay.Waterbend else any(p) && s.colors.any { it in p.colors } }), false, false))
            is ManaSymbol.Hybrid -> listOf(Need(i, listOf(listOf(color(s.first)), listOf(color(s.second))), false, false))
            is ManaSymbol.GenericHybrid -> listOf(Need(i, listOf(listOf(color(s.color)), List(s.amount) { any }), false, false))
            is ManaSymbol.ColorlessHybrid -> listOf(Need(i, listOf(listOf(colorless), listOf(color(s.color))), false, false))
            is ManaSymbol.Phyrexian -> listOf(Need(i, listOf(listOf(color(s.color))), false, false))
            is ManaSymbol.PhyrexianHybrid -> listOf(Need(i, listOf(listOf(color(s.first)), listOf(color(s.second))), false, false))
        }
    }

    // dmu fixes
    /** Whether [player] can't pay life toward the cost of a spell they cast or an ability they activate ([manaAbility]: a mana ability) by an
     * effect like "Players can't pay life to cast spells or to activate abilities that aren't mana abilities"
     * ([Mechanic.CantPayLifeToCastOrActivate], CR 119.4, 601.2h, 602.2b). */
    fun lifeBarred(view: arcanum.engine.view.View, player: PlayerId, manaAbility: Boolean): Boolean =
        view.players[player]?.mechanics.orEmpty().any { m ->
            (m.mechanic as? Mechanic.CantPayLifeToCastOrActivate)?.let { !manaAbility || !it.exceptManaAbilities } == true
        }

    // mh3 fixes
    /** The symbols of [cost] [player] may pay with 2 life: Phyrexian ones (CR 107.4f) and, while an effect lets them pay life rather
     * than {B} (or another colour, [Mechanic.PayLifeForMana]), each symbol that can be announced as that colour: a plain one and a hybrid
     * one with that colour as a half ({B/G}, {2/B}, {C/B}), which is announced as its nonhybrid equivalent before it's paid (CR 601.2b). */
    fun lifeSymbols(snap: Snapshot, player: PlayerId, cost: ManaCost, lifeBarred: Boolean = false): List<Int> {
        // mh3 sweep: none for a player who can't lose life: they can't pay life (CR 119.8)
        if (snap.view.players[player]?.mechanics.orEmpty().any { it.mechanic == Mechanic.CantLoseLife }) return emptyList()
        // dmu fixes: none while they can't pay life to cast or activate this ([lifeBarred], CR 119.4, 601.2h)
        if (lifeBarred) return emptyList()
        val colors = snap.view.players[player]?.mechanics.orEmpty().mapNotNull { (it.mechanic as? Mechanic.PayLifeForMana)?.color }.toSet()
        return cost.symbols.withIndex().filter { (_, s) ->
            when (s) {
                is ManaSymbol.Phyrexian, is ManaSymbol.PhyrexianHybrid -> true
                is ManaSymbol.Colored -> s.color in colors
                is ManaSymbol.Hybrid -> s.first in colors || s.second in colors
                is ManaSymbol.GenericHybrid -> s.color in colors
                is ManaSymbol.ColorlessHybrid -> s.color in colors
                else -> false
            }
        }.map { it.index }
    }

    /** Replaces {X} (and {Y}, {Z}) with their announced values (CR 107.3). */
    fun withX(cost: ManaCost, values: Map<Char, Int>): ManaCost = ManaCost(cost.symbols.flatMap { s ->
        if (s is ManaSymbol.Variable) {
            val v = values[s.name] ?: 0
            if (v > 0) listOf(ManaSymbol.Generic(v)) else emptyList()
        } else listOf(s)
    })

    /**
     * Assigns [payers] to the [needs] (CR 601.2h): each need gets one payer per part of one of its alternatives; generic
     * needs come last. Returns the payers used, or null when they can't pay it all (or [budget] steps didn't tell).
     */
    fun assign(needs: List<Need>, payers: List<Payer>, budget: Int = 20_000, stopped: (() -> Unit)? = null): List<Payer>? {
        val ordered = needs.filterNot { it.life }.sortedBy { if (it.generic) 2 else if (it.alternatives.size > 1 || it.alternatives.firstOrNull()?.size != 1) 1 else 0 }
        // Fewer payers than the least it takes: seen at once, not by trying them in every order
        if (payers.size < ordered.sumOf { n -> n.alternatives.minOfOrNull { it.size } ?: 0 }) return null
        val used = BooleanArray(payers.size)
        val all = budget
        var budget = budget
        var hopeless = false
        fun go(i: Int): Boolean {
            // jou chunk 04: not found soon: too little of a colour is seen by counting, not by trying the payers in every order
            if (all - budget == STEPS_BEFORE_COUNTING && !enoughOfEach(ordered, payers)) hopeless = true
            if (hopeless) return false
            if (budget-- <= 0) { stopped?.invoke(); return false }
            if (i == ordered.size) return true
            val need = ordered[i]
            for (alternative in need.alternatives) {
                val picked = mutableListOf<Int>()
                fun pick(k: Int): Boolean {
                    if (k == alternative.size) return go(i + 1)
                    var tried = mutableSetOf<Pair<Set<Color?>, Boolean>>()
                    for (j in payers.indices) {
                        if (used[j] || !alternative[k](payers[j])) continue
                        // Payers alike are interchangeable: try one of each kind
                        if (!tried.add(payers[j].colors to payers[j].snow) && need.generic) continue
                        used[j] = true; picked += j
                        if (pick(k + 1)) return true
                        used[j] = false; picked.removeAt(picked.lastIndex)
                    }
                    return false
                }
                if (pick(0)) return true
            }
            return false
        }
        return if (go(0)) payers.filterIndexed { j, _ -> used[j] } else null
    }

    // jou chunk 04
    /** Whether each of [needs] can have a payer of its own, one that fits some part of it: where not, no assignment pays them ([assign]). It may say yes where none does ({2/W} is asked for one payer only). The
     * mana that can't pay generic mana (CR 107.4b) is given to the other symbols first, as much of it as they take, and generic mana is counted against the rest. */
    private fun enoughOfEach(needs: List<Need>, payers: List<Payer>): Boolean {
        val (generic, others) = needs.filter { n -> n.alternatives.none { it.isEmpty() } }.partition { it.generic }
        fun fits(need: Need, payer: Payer) = need.alternatives.any { parts -> parts.any { it(payer) } }
        val (open, only) = payers.partition { payer -> generic.isEmpty() || fits(generic.first(), payer) }
        val order = only + open
        val payerOf = IntArray(others.size) { -1 }
        fun place(j: Int, seen: BooleanArray): Boolean = others.indices.any { n ->
            if (seen[n] || !fits(others[n], order[j])) false
            else { seen[n] = true; if (payerOf[n] < 0 || place(payerOf[n], seen)) { payerOf[n] = j; true } else false }
        }
        var paid = 0
        for (j in order.indices) if (paid < others.size && place(j, BooleanArray(others.size))) paid++
        return paid == others.size && open.size - payerOf.count { it >= only.size } >= generic.size
    }

    /** Which mana may be spent as though it were mana of any colour (CR 609.4b): none, all of it ("mana of any type can be spent
     * to cast it"), or only colorless mana (mh3: "you may spend colorless mana as though it were mana of any color"). */
    sealed interface AsAnyColor {
        /** Whether mana of [color] (null: colorless), from a snow source if [snow], may be spent as though it were any colour. */
        fun covers(color: Color?, snow: Boolean): Boolean
        data object None : AsAnyColor { override fun covers(color: Color?, snow: Boolean) = false }
        data object All : AsAnyColor { override fun covers(color: Color?, snow: Boolean) = true }
        data object Colorless : AsAnyColor { override fun covers(color: Color?, snow: Boolean) = color == null }
        /** khm chunk 08: only mana from snow sources ("you may spend mana from snow sources as though it were mana of any color", CR 609.4b). */
        data object Snow : AsAnyColor { override fun covers(color: Color?, snow: Boolean) = snow }
        /** "Mana of any type can be spent": as though it were mana of any colour or colorless (CR 106.1b, 609.4b), so it pays {C} too. */
        data object AnyType : AsAnyColor { override fun covers(color: Color?, snow: Boolean) = true }
    }

    /** Payers from mana in [player]'s pool that may be spent on [paysFor] (CR 106.6); [anyColor]: spent as though it were
     * mana of any colour for it anyway (ecl: a permission that says so, CR 609.4b); [xCost]: the cost being paid contains {X},
     * [colorlessCost]: {C}; [manaFrom]: only mana whose source matches it ([producedBy]). [indices]: only those of the pool. */
    fun poolPayers(snap: Snapshot, player: PlayerId, paysFor: ObjectId?, indices: List<Int>? = null, anyColor: AsAnyColor = AsAnyColor.None,
                   xCost: Boolean = false, manaFrom: ObjectFilter? = null, colorlessCost: Boolean = false): List<Payer> =
        Spending(snap, player, paysFor, anyColor, xCost, manaFrom, colorlessCost).pool(indices)

    // ogw chunk 01
    /**
     * The mana [player] may spend on one cost, and as what: its restrictions read for that cost (CR 106.6: [paysFor], the spell or ability it is the cost
     * of, null for one paid as something resolves; [xCost] and [colorlessCost], whether it contains {X} or {C}), only mana [manaFrom] produced when
     * given ([producedBy]), and the colours it may be spent as ([anyColor], by the spell's own permission, and the player's, CR 609.4b). The own cost of a
     * mana ability activated for a payment is a cost apart from the one it is for (CR 602.2b, 605.3a; [Spendings]). [opens]: this mana too, though it can't
     * be spent on it yet ([verdict]).
     */
    class Spending(
        private val snap: Snapshot, private val player: PlayerId, private val paysFor: ObjectId?, anyColor: AsAnyColor = AsAnyColor.None,
        private val xCost: Boolean = false, val manaFrom: ObjectFilter? = null, private val colorlessCost: Boolean = false, private val opens: (ManaUnit) -> Boolean = { false },
    ) {
        val any = if (anyColor != AsAnyColor.AnyType && spendsAsAnyColor(snap, player, paysFor)) AsAnyColor.All else anyColor
        val anyType = any == AsAnyColor.AnyType || spendsAsAnyType(snap, player, paysFor)
        /** Whether something said about this cost alone makes it take other mana, or mana as other colours, than another cost does. */
        val particular = manaFrom != null || anyColor != AsAnyColor.None ||
            snap.view.players[player]?.mechanics.orEmpty().any { (it.mechanic as? Mechanic.SpendManaAsAnyColor)?.onlyFor != null }
        private val read = mutableMapOf<List<Any?>, Boolean>()

        /** Whether [unit] may be spent on it. */
        fun takes(unit: ManaUnit): Boolean =
            (!isLimited(unit) || read.getOrPut(listOf(unit.restriction, unit.source, unit.onlyCostsWithX, unit.alsoCostsWithColorless)) {
                allowed(snap, player, unit, paysFor, xCost, colorlessCost) || opens(unit)
            }) && producedBy(snap, player, unit.source, manaFrom, unit.sourceThen)

        /** [unit], which [use] adds or spends, with the colours it counts as here. */
        fun payer(unit: ManaUnit, use: ManaUse): Payer = Payer(colorsOf(unit, any, anyType), unit.snow, use, unit)

        /** The mana of the player's pool (only that at [indices] when given) that may be spent on it. */
        fun pool(indices: List<Int>? = null): List<Payer> = snap.state.player(player).manaPool.withIndex()
            .filter { (i, u) -> (indices == null || i in indices) && takes(u) }.map { (i, u) -> payer(u, ManaUse.Pool(i)) }
    }

    /** Whether [unit] may be spent only on some costs ([allowed]). */
    private fun isLimited(unit: ManaUnit): Boolean = unit.restriction != null || unit.onlyCostsWithX

    /** Whether some of the mana [source] makes may be spent only on some costs. */
    private fun makesLimited(source: Source): Boolean = (source.yields + source.bonus).any { it.production.restriction != null || it.production.onlyCostsWithX }

    /** The mana each cost of one payment takes ([Spending]): the [cost] it is for and the own cost of each mana ability it activates, told apart only where
     * something can: [limited] mana among what may pay, or a permission about one of them ([Spending.particular]). */
    class Spendings(private val snap: Snapshot, private val player: PlayerId, val cost: Spending, limited: Boolean) {
        val apart = limited || cost.particular
        private val owns = mutableMapOf<Pair<ObjectId, AbilityOrigin>, Spending>()

        /** The mana [source]'s own cost takes, read as that ability's activation is paid: with it on the Stack, provisionally (CR 602.2a, b). */
        fun own(source: Source): Spending = if (!apart) cost else owns.getOrPut(source.id to source.origin) {
            announcing(snap, player, source.id, source.origin, source.ability).spending
        }
    }

    /** fdn: "You can spend mana of any type" for [player]: as though it were colorless or any colour (CR 118.14). */
    fun spendsAsAnyType(snap: Snapshot, player: PlayerId, paysFor: ObjectId?): Boolean =
        snap.view.players[player]?.mechanics.orEmpty().any { applied ->
            val m = applied.mechanic as? Mechanic.SpendManaAsAnyColor ?: return@any false
            m.anyType && (m.onlyFor == null || (paysFor != null && snap.evaluator(applied.controller, self = applied.source).matches(m.onlyFor!!, paysFor)))
        }

    /** "Spend mana as though it were mana of any colour" for [player] (CR 609.4b). */
    fun spendsAsAnyColor(snap: Snapshot, player: PlayerId, paysFor: ObjectId?): Boolean =
        snap.view.players[player]?.mechanics.orEmpty().any { applied ->
            val m = applied.mechanic as? Mechanic.SpendManaAsAnyColor ?: return@any false
            m.onlyFor == null || (paysFor != null && snap.evaluator(applied.controller, self = applied.source).matches(m.onlyFor!!, paysFor))
        }

    /** snc fixes: whether mana from [source] may be spent where only mana produced by [manaFrom] may ("Spend only mana produced by
     * Treasures to cast it this way", [Mechanic.AlternativeCost.manaFrom]): the source of the mana (CR 106.3) as it was when it
     * produced the mana ([then], [ManaUnit.sourceThen]), else (a mana ability not activated yet) as it is; mana without a source never. */
    fun producedBy(snap: Snapshot, player: PlayerId, source: ObjectId?, manaFrom: ObjectFilter?, then: Characteristics? = null): Boolean =
        manaFrom == null || (source != null && snap.evaluator(player).matchesAsThen(manaFrom, source, then))

    /** snc fixes: what [source] is as it produces mana, for [ManaUnit.sourceThen] (CR 106.3): its characteristics now, or as it last
     * existed once it has left (a Treasure sacrificed for the mana, CR 608.2h), its abilities left out (no test of a mana's source
     * reads them). */
    fun sourceThen(snap: Snapshot, source: ObjectId?): Characteristics? = source?.let { id ->
        (snap.view[id]?.characteristics ?: snap.board.snapshot(id)?.characteristics)?.copy(abilities = emptyList(), identity = null)
    }

    /** Whether [unit] may be spent on [paysFor]: its restriction ("spend this mana only to cast artifact spells"); mh3 fixes: "only on
     * costs that contain {X}" when the cost being paid had an {X} ([xCost], CR 106.6, 107.3); ogw chunk 01: "or pay a cost that contains
     * {C}" when its total has the symbol {C} ([colorlessCost], CR 107.4c, 601.2f), whatever is paid for. */
    fun allowed(snap: Snapshot, player: PlayerId, unit: ManaUnit, paysFor: ObjectId?, xCost: Boolean = false, colorlessCost: Boolean = false): Boolean {
        if (unit.onlyCostsWithX && !xCost) return false
        if (unit.alsoCostsWithColorless && colorlessCost) return true
        val restriction = unit.restriction ?: return true
        if (paysFor == null) return false
        return snap.evaluator(player, self = unit.source).matches(restriction, paysFor)
    }

    /** The mana [player] has, or a mana ability of theirs could add, that may be spent on some things only ([ManaUnit.restriction], [ManaUnit.onlyCostsWithX], CR 106.6): one unit for each ability
     * that adds some, only its limits and its source filled in, whether it can be used now or not. */
    fun limited(snap: Snapshot, player: PlayerId): List<ManaUnit> =
        snap.state.player(player).manaPool.filter(::isLimited) + manaPlaces(snap, player).filter { snap.state.obj(it)?.phasedOut != true }.flatMap { id ->
            val theirs = snap.board.controller(id) == player || snap.state.obj(id)?.owner == player
            snap.view[id]?.characteristics?.abilities.orEmpty().flatMap { inst ->
                when (val a = inst.ability) {
                    is Ability.Activated -> if ((theirs || activatableByOthers(inst)) && a.isManaAbility()) a.instructions.steps else emptyList()
                    is Ability.Triggered -> if (arcanum.engine.trigger.Triggers.isManaTrigger(a)) a.instructions.steps else emptyList()
                    else -> emptyList()
                }
            }.mapNotNull { ((it as? Step.Do)?.effect as? Effect.AddMana)?.mana }.filter { it.restriction != null || it.onlyCostsWithX }
                .map { ManaUnit(null, source = id, restriction = it.restriction, onlyCostsWithX = it.onlyCostsWithX, alsoCostsWithColorless = it.alsoCostsWithColorless) }
        }

    /** Payers for the other ways the spell may pay ([ManaPaymentWay], CR 702.51, 702.66, 702.126); [ManaPaymentWay.Waterbend] is listed
     * once for each generic mana of the waterbend cost (tla, CR 701.67b), and [suggest] uses at most that many of its payers. */
    fun specialPayers(snap: Snapshot, player: PlayerId, ways: List<ManaPaymentWay>, exclude: Set<ObjectId> = emptySet(), reserved: Reserved = Reserved.NONE): List<Payer> =
        ways.distinct().flatMap { way ->
            when (way) {
                // tla: CR 701.67a: an untapped artifact or creature for one generic mana
                ManaPaymentWay.Waterbend -> snap.state.battlefield.filter { id ->
                    val o = snap.state.obj(id)
                    o != null && !o.tapped && !o.phasedOut && snap.board.controller(id) == player && id !in exclude &&
                        snap.view[id]?.characteristics?.let { it.isType(CardType.Artifact) || it.isType(CardType.Creature) } == true
                }.map { id -> Payer(emptySet(), snow = false, use = ManaUse.Special(way, listOf(id))) }
                ManaPaymentWay.TapCreatures -> untapped(snap, player, CardType.Creature).filter { it !in exclude }.map { id ->
                    Payer((snap.view[id]?.characteristics?.colors.orEmpty() + listOf<Color?>()).toSet(), snow = false,
                        use = ManaUse.Special(way, listOf(id)))
                }
                // blb gaps 2: any one mana of the cost, whatever the creature's colour
                ManaPaymentWay.TapCreaturesForAnyMana -> untapped(snap, player, CardType.Creature).filter { it !in exclude }.map { id ->
                    Payer((Color.all + listOf<Color?>(null)).toSet(), snow = false, use = ManaUse.Special(way, listOf(id)))
                }
                ManaPaymentWay.TapArtifacts -> untapped(snap, player, CardType.Artifact).filter { it !in exclude }.map { id ->
                    Payer(emptySet(), snow = false, use = ManaUse.Special(way, listOf(id)))
                }
                // cr 69: not a card the rest of the cost takes from there, but one it puts there
                ManaPaymentWay.ExileFromGraveyard -> (snap.state.cardsIn(Zone.Graveyard, player).filter { it !in exclude && !reserved.keeps(it) } + reserved.delved).distinct().map { id ->
                    Payer(emptySet(), snow = false, use = ManaUse.Special(way, listOf(id)))
                }
            }
        }

    /** aer chunk 04: each object in one way only: tapped once, an artifact creature pays for one mana though it could both convoke and improvise
     * (CR 601.2h, 702.51a, 702.126a). The way kept is the player's own pick ([pinned]), else the one that pays the most kinds of mana, so
     * nothing payable is lost. */
    private fun oncePerObject(payers: List<Payer>, pinned: List<ManaUse>, reserved: Reserved): List<Payer> {
        // cr 69: a creature sacrificed for the cost may be tapped for convoke first and be delved after
        val kept = payers.groupBy { (it.use as ManaUse.Special).let { use -> use.objects to reserved.delves(use) } }.values.map { same ->
            same.firstOrNull { it.use in pinned } ?: same.minBy { reach((it.use as ManaUse.Special).way) }
        }.toSet()
        return payers.filter { it in kept }
    }

    /** Lower for a way that pays everything the ways after it pay: any mana, generic mana and a colour, generic mana, a waterbend cost's. */
    private fun reach(way: ManaPaymentWay): Int = when (way) {
        ManaPaymentWay.TapCreaturesForAnyMana -> 0
        ManaPaymentWay.TapCreatures -> 1
        ManaPaymentWay.TapArtifacts, ManaPaymentWay.ExileFromGraveyard -> 2
        ManaPaymentWay.Waterbend -> 3
    }

    /** tla: at most as many waterbend payers as the waterbend cost has generic mana (CR 701.67b). */
    private fun capped(payers: List<Payer>, ways: List<ManaPaymentWay>): List<Payer> {
        val (waterbend, others) = payers.partition { (it.use as? ManaUse.Special)?.way == ManaPaymentWay.Waterbend }
        return if (waterbend.isEmpty()) payers else others + waterbend.take(ways.count { it == ManaPaymentWay.Waterbend })
    }

    private fun untapped(snap: Snapshot, player: PlayerId, type: CardType): List<ObjectId> = snap.state.battlefield.filter { id ->
        val o = snap.state.obj(id)
        o != null && !o.tapped && !o.phasedOut && snap.board.controller(id) == player && snap.view[id]?.characteristics?.isType(type) == true
    }

    // ---- The decision's options and suggestion

    /** Ways [player] could pay [cost] now (CR 601.2g–h, 605.3a): pool mana (ogw chunk 01: also what only a mana ability's own cost takes, CR 106.6),
     * every mana ability with each colour it can make and each set of objects its cost could use, life for Phyrexian symbols, and the spell's
     * other ways. [colorlessCost]: the total cost has a {C} in it (unless [cost] is only a part of it, [cost] tells). */
    fun options(
        snap: Snapshot, player: PlayerId, cost: ManaCost, paysFor: ObjectId?, ways: List<ManaPaymentWay> = emptyList(), anyColor: AsAnyColor = AsAnyColor.None,
        reserved: Reserved = Reserved.NONE, xCost: Boolean = false, lifeBarred: Boolean = false, manaFrom: ObjectFilter? = null,
        colorlessCost: Boolean = ManaSymbol.Colorless in cost.symbols,
    ): List<ManaUse> =
        buildList {
            val listed = sources(snap, player, reserved).filter { producedBy(snap, player, it.id, manaFrom) }
            val pool = snap.state.player(player).manaPool
            val spendings = Spendings(snap, player, Spending(snap, player, paysFor, anyColor, xCost, manaFrom, colorlessCost),
                limited = pool.any { isLimited(it) } || listed.any { makesLimited(it) })
            pool.forEachIndexed { i, u -> if (spendings.cost.takes(u) || listed.any { it.ownCost != null && spendings.own(it).takes(u) }) add(ManaUse.Pool(i)) }
            listed.filter { !it.otherWay }.forEach { s ->
                if (s.ability.instructions.announced.isNotEmpty()) {
                    // An amount it announces: the amounts a payment can use (what its cost then asks is checked as it is paid)
                    (1..MAX_ANNOUNCED).forEach { n -> offered(s).forEach { p -> add(use(p).let { u -> u.copy(answers = listOf<Answer>(Answer.Number(n)) + u.answers) }) } }
                } else offered(s).forEach { add(use(it)) }
            }
            lifeSymbols(snap, player, cost, lifeBarred).forEach { add(ManaUse.Life(it)) }
            specialPayers(snap, player, ways, reserved.tapped, reserved).forEach { add(it.use) }
        }

    /**
     * A payment of [cost] that keeps the most options open, or empty when none is found (§7.8, owner's order, castability §4): pool
     * mana first; then sources with no side effects, the cheapest first (lands before creatures, single colours before many);
     * then damage or life; then sacrifices; a source whose damage would be lethal only when it is the only way. Phyrexian symbols
     * by mana when it can be found, else by life you have. The spell's other ways to pay [ways] (convoke, delve, improvise, CR
     * 702.51, 702.66, 702.126) are used only when mana alone isn't found, or alone when mana can't be spent on it ([canSpendMana]
     * false); a creature tapped for mana isn't also tapped for convoke. [reserved]: what the rest of the cost uses. [pinned]: uses
     * the payment must hold (a player's picks), [removed]: uses it must not. This is a convenience: it never decides whether
     * something can be paid ([verdict] does). A pinned mana ability keeps its source, its colour free; one in [exact] is kept
     * exactly as given (its ability, colour and answers), as is any other use there.
     *
     * Within the tiers (owner, 2026-11-22, [KeepOpen]): among the payments using no more of the later tiers than the plain
     * order's first, the one after which the sources left can still pay the most of [player]'s other spells and abilities;
     * ties keep the plain order. When the payments to compare are too many, the plain order's.
     *
     * [last] (owner, 2026-12-27): a permanent used only when nothing else pays, whatever tier the rest is of, but for a payment that would be
     * lethal: one whose own ability is being paid for and makes it a creature, which would then be tapped. A player's own pick of it stays.
     */
    fun suggest(
        snap: Snapshot, player: PlayerId, cost: ManaCost, paysFor: ObjectId?,
        ways: List<ManaPaymentWay> = emptyList(), canSpendMana: Boolean = true, anyColor: AsAnyColor = AsAnyColor.None,
        reserved: Reserved = Reserved.NONE, pinned: List<ManaUse> = emptyList(), removed: List<ManaUse> = emptyList(),
        exact: List<ManaUse> = emptyList(), xCost: Boolean = false, lifeBarred: Boolean = false, manaFrom: ObjectFilter? = null,
        colorlessCost: Boolean = ManaSymbol.Colorless in cost.symbols, last: ObjectId? = null,
    ): List<ManaUse> = suggestion(snap, player, cost, paysFor, ways, canSpendMana, anyColor, reserved, pinned, removed, exact, xCost, lifeBarred, manaFrom, colorlessCost, last).uses

    /** A suggested payment ([suggest]) and what it keeps open, when that is worth a host's log ([KeptOpen]). */
    data class Suggestion(val uses: List<ManaUse>, val keptOpen: KeptOpen? = null)

    /** [suggest] with what it keeps open ([Suggestion.keptOpen]). */
    fun suggestion(
        snap: Snapshot, player: PlayerId, cost: ManaCost, paysFor: ObjectId?,
        ways: List<ManaPaymentWay> = emptyList(), canSpendMana: Boolean = true, anyColor: AsAnyColor = AsAnyColor.None,
        reserved: Reserved = Reserved.NONE, pinned: List<ManaUse> = emptyList(), removed: List<ManaUse> = emptyList(),
        exact: List<ManaUse> = emptyList(), xCost: Boolean = false, lifeBarred: Boolean = false, manaFrom: ObjectFilter? = null,
        colorlessCost: Boolean = ManaSymbol.Colorless in cost.symbols, last: ObjectId? = null,
    ): Suggestion {
        if (cost.symbols.all { it is ManaSymbol.Generic && it.amount == 0 || it is ManaSymbol.Variable }) return Suggestion(emptyList())
        fun search(spared: ObjectId?) = PaymentSearch(snap, player, cost, Spending(snap, player, paysFor, anyColor, xCost, manaFrom, colorlessCost), ways, canSpendMana, reserved,
            pinned + exact, removed, exact.filterIsInstance<ManaUse.Ability>().toSet(), lifeBarred, spared = spared)
        val picked = (pinned + exact).any { use -> when (use) {
            is ManaUse.Ability -> use.source == last || use.answers.any { it is Answer.Objects && last in it.chosen }
            is ManaUse.Special -> last in use.objects
            else -> false
        } }
        if (last != null && !picked) suggested(search(last), ways, canSpendMana, lethal = false).takeIf { it.uses.isNotEmpty() }?.let { return it }
        return suggested(search(null), ways, canSpendMana, lethal = true)
    }

    /** The payment [payment] finds, in Autotap's order ([suggest]); a lethal one only with [lethal]. */
    private fun suggested(payment: PaymentSearch, ways: List<ManaPaymentWay>, canSpendMana: Boolean, lethal: Boolean): Suggestion {
        val played = payment.played
        if (played == null && payment.impossible()) return Suggestion(emptyList())
        // Without other ways, then with them; each from the fewest side effects up, never a lethal source; then lethal ones
        val wayRounds = if (!canSpendMana) listOf(true) else if (ways.isEmpty()) listOf(false) else listOf(false, true)
        for (keepAlive in listOfNotNull(true, false.takeIf { lethal })) for (withWays in wayRounds) for (tier in if (keepAlive) 0..2 else 2..2) {
            // ogw fix 14: the plain order's payment when it pays as it is played, else one found by playing
            if (played != null) played.suggested(tier, withWays, keepAlive)?.let { return Suggestion(payment.withPinned(it.first), it.second) }
            else payment.search(tier, withWays, keepAlive, keepOpen = keepAlive)?.let { (uses, kept) -> return Suggestion(payment.withPinned(uses), kept) }
        }
        return Suggestion(emptyList())
    }

    /**
     * Whether a payment of [cost] can exist ([Verdict.Found], with one), is shown not to ([Verdict.None]), or the search couldn't
     * tell ([Verdict.Maybe]): stopped by a bound, or a source that can't be read ([Source.unknown], [Source.partial]), and a count of all there is didn't
     * show it either ([PaymentSearch.provenNot]). A cast is denied only on [Verdict.None] (castability §1.1). [opens]: mana that counts too though it can't be spent on this yet, for one asking whether it could be
     * paid once more of it is chosen ([arcanum.engine.casting.Plan.mayOpen]).
     */
    fun verdict(
        snap: Snapshot, player: PlayerId, cost: ManaCost, paysFor: ObjectId?,
        ways: List<ManaPaymentWay> = emptyList(), canSpendMana: Boolean = true, anyColor: AsAnyColor = AsAnyColor.None, reserved: Reserved = Reserved.NONE,
        xCost: Boolean = false, lifeBarred: Boolean = false, manaFrom: ObjectFilter? = null, colorlessCost: Boolean = ManaSymbol.Colorless in cost.symbols,
        opens: (ManaUnit) -> Boolean = { false },
    ): Verdict {
        if (cost.symbols.all { it is ManaSymbol.Generic && it.amount == 0 || it is ManaSymbol.Variable }) return Verdict.Found(emptyList())
        val payment = PaymentSearch(snap, player, cost, Spending(snap, player, paysFor, anyColor, xCost, manaFrom, colorlessCost, opens), ways, canSpendMana, reserved,
            emptyList(), emptyList(), lifeBarred = lifeBarred)
        val withWays = ways.isNotEmpty() || !canSpendMana
        payment.played?.let { return it.verdict(withWays) }
        if (!payment.impossible()) payment.search(2, withWays, keepAlive = false)?.let { return Verdict.Found(it.first) }
        return if (payment.cantTell && !payment.provenNot()) Verdict.Maybe else Verdict.None
    }

    /** [verdict] isn't [Verdict.None]. */
    fun mayPay(
        snap: Snapshot, player: PlayerId, cost: ManaCost, paysFor: ObjectId?,
        ways: List<ManaPaymentWay> = emptyList(), canSpendMana: Boolean = true, anyColor: AsAnyColor = AsAnyColor.None, reserved: Reserved = Reserved.NONE,
        xCost: Boolean = false, lifeBarred: Boolean = false, manaFrom: ObjectFilter? = null, colorlessCost: Boolean = ManaSymbol.Colorless in cost.symbols,
        opens: (ManaUnit) -> Boolean = { false },
    ): Boolean = verdict(snap, player, cost, paysFor, ways, canSpendMana, anyColor, reserved, xCost, lifeBarred, manaFrom, colorlessCost, opens) != Verdict.None

    /** One activation of a source as a search tries it, with the colours it makes (null: colorless); [triggered]: those chosen for what its
     * triggered mana abilities add ([freeBonus], in its order), which is [bonus]. */
    private class Pick(val source: Source, val color: Color?, val combination: List<Color> = emptyList(), val triggered: List<Color?> = emptyList(),
        val bonus: List<Yield> = source.bonus) {
        /** Another use of the same source, for the same mana. */
        fun repeats(other: Pick): Boolean = source === other.source && color == other.color && combination == other.combination && triggered == other.triggered
    }

    /** The colours to try for [s]: none to choose, each colour of a choice, or each way of a combination (CR 106.1). jou chunk 04: with [kind], which tells what one mana is to a search, only the first
     * of those that make as much of each kind: five Auras that each add two mana in any combination of colours have 759,375 ways, few of them different for a cost. */
    private fun picks(s: Source, kind: ((ManaUnit) -> Int)? = null): List<Pick> {
        fun kinds(p: Pick): List<Int> = unitsOf(p).map(kind!!).sorted()
        // ogw fix 13: only those with the mana it is about ([Source.whenMade])
        val own = ownPicks(s).filter { p -> s.whenMade.isEmpty() || typesOf(p).let { types -> s.whenMade.all { (asked, made) -> types.any { it in asked } == made } } }
        if (s.bonus.none { it.choice || it.ifMade != null }) return if (kind == null) own else own.distinctBy { kinds(it) }
        // CR 605.4a: what its triggered mana abilities let be chosen: each colour too, and colorless last where they ask a type (CR 106.1b)
        return own.flatMap { p ->
            val bonus = bonusOf(p)
            // The colours chosen, and the kinds of the mana they are
            var ways: List<Pair<List<Color?>, List<Int>>> = listOf(emptyList<Color?>() to emptyList())
            // jou chunk 03: "two mana in any combination of colors": a colour for each mana, each way of them once
            freeBonus(bonus).forEach { y ->
                val each = (if (y.combination) combinations(y) else y.colors.sortedBy { it == null }.map { listOf(it) })
                    .map { way -> way to if (kind == null) emptyList() else way.flatMap { c -> unitsFor(y, c, s.id).map(kind) }.sorted() }.let { all -> if (kind == null) all else all.distinctBy { it.second } }
                ways = ways.flatMap { (w, made) -> each.map { (way, more) -> w + way to if (kind == null) made else (made + more).sorted() } }
                if (kind != null) ways = ways.distinctBy { it.second }
            }
            ways.map { Pick(s, p.color, p.combination, it.first, bonus) }
        }.let { all -> if (kind == null || own.size == 1) all else all.distinctBy { kinds(it) } }
    }

    // jou chunk 04
    /** The [picks] of [s] a player is offered: where triggered mana abilities each let a combination be chosen, those that make the same mana once, whichever ability makes which of it ({W}{U} and {B}{R}, or
     * {W}{B} and {U}{R}). A payment may still name it either way ([picksOf]). */
    private fun offered(s: Source): List<Pick> {
        if (s.bonus.count { it.choice } < 2 || s.bonus.none { it.combination }) return picks(s)
        val seen = mutableMapOf<ManaUnit, Int>()
        return picks(s) { unit -> seen.getOrPut(unit) { seen.size } }
    }

    // ogw fixes
    /** What triggered mana abilities add to [p], "one mana of any type that land produced" narrowed to the types this activation makes, the
     * ones picked and what it adds beside them (CR 106.12a): with one type nothing is chosen; and only what those types trigger ([Yield.ifMade]). */
    private fun bonusOf(p: Pick): List<Yield> {
        val types = typesOf(p)
        return p.source.bonus.filter { y -> y.ifMade?.let { wanted -> types.any { it in wanted } } != false }.map { y -> if (y.choice && y.production.kind is ManaKind.SameAsProduced) y.copy(colors = types, choice = types.size > 1) else y }
    }

    /** The types of mana the activation [p] itself makes (null: colorless). */
    private fun typesOf(p: Pick): List<Color?> = p.source.yields.flatMap { y -> if (!y.choice) y.colors else p.combination.ifEmpty { listOf(p.color) } }.distinct()

    private fun ownPicks(s: Source): List<Pick> {
        val choosing = s.yields.filter { it.choice }
        if (choosing.isEmpty()) return listOf(Pick(s, null))
        val colors = choosing.flatMap { it.colors }.distinct().sortedBy { it == null }
        val combination = choosing.firstOrNull { it.combination } ?: return colors.map { Pick(s, it) }
        return combinations(combination).map { w -> Pick(s, w.first(), w) }
    }

    /** Each way to choose the colours of [yield], a combination, whatever their order. */
    private fun combinations(yield: Yield): List<List<Color>> {
        val each = yield.colors.filterNotNull()
        var ways: List<List<Color>> = listOf(emptyList())
        // war chunk 04: mana of different colours: each colour at most once (CR 106.1a)
        repeat(minOf(yield.choices, MAX_COMBINED)) { ways = ways.flatMap { w -> each.filter { c -> w.isEmpty() || each.indexOf(c) > each.indexOf(w.last()) ||
            !yield.different && c == w.last() }.map { w + it } } }
        // More than are worked out one by one: the rest of the last colour (another way may be missed, [manyColors])
        val rest = if (manyColors(yield)) yield.choices - MAX_COMBINED else 0
        return ways.map { w -> w + List(rest) { w.last() } }
    }

    /** Whether [yield] is a combination of more mana than its colours are worked out for one by one. */
    private fun manyColors(yield: Yield): Boolean = yield.combination && !yield.different && yield.choices > MAX_COMBINED

    /** The mana one colour chosen for [yield] is: all of it, or its part of a combination (CR 106.1, 106.12b). */
    private fun unitsFor(yield: Yield, color: Color?, id: ObjectId): List<ManaUnit> = units(if (yield.combination) yield.copy(amount = yield.each) else yield, color, id)

    /** All the mana the activation [p] makes, what triggered mana abilities add included. */
    private fun unitsOf(p: Pick): List<ManaUnit> {
        val s = p.source
        val free = freeBonus(p.bonus)
        val said = p.triggered.iterator()
        return s.yields.flatMap { y -> if (y.combination && p.combination.isNotEmpty()) p.combination.flatMap { c -> unitsFor(y, c, s.id) } else units(y, p.color, s.id) } +
            p.bonus.flatMap { y -> when {
                y !in free || !said.hasNext() -> units(y, p.color, s.id)
                // jou chunk 03: a colour for each mana (CR 106.1)
                y.combination -> List(y.choices) { said.next() }.flatMap { c -> unitsFor(y, c, s.id) }
                else -> units(y, said.next(), s.id)
            } }
    }

    /** Of the mana triggered mana abilities add ([Pick.bonus]), that whose colour is chosen as they resolve. */
    private fun freeBonus(bonus: List<Yield>): List<Yield> = bonus.filter { it.choice }

    private fun use(p: Pick): ManaUse.Ability {
        val s = p.source
        // war chunk 04: mana of different colours: its colours are one answer (CR 106.1a); any other combination's a colour each
        val different = s.yields.any { it.choice && it.combination && it.different }
        val colors = if (different && p.combination.isNotEmpty()) listOf(Answer.Colors(p.combination)) else p.combination.map { Answer.ColorChoice(it) }
        return ManaUse.Ability(s.id, s.origin, if (s.yields.any { it.choice }) p.color else s.colors.singleOrNull(), answers = s.answers + colors + s.order, triggered = p.triggered, lifeFor = s.lifeFor)
            .also { use -> ownMana(p).let { own -> if (s.lifeFor != null || own != listOf(use.color)) use.adds = own } }
    }

    /** The mana the activation [p] itself adds, each by its color (null: colorless): not what triggered mana abilities add to it. */
    private fun ownMana(p: Pick): List<Color?> = p.source.yields.flatMap { y ->
        if (y.combination && p.combination.isNotEmpty()) p.combination.flatMap { c -> List(y.each) { c } } else units(y, p.color, p.source.id).map { it.color }
    }

    private fun colorsOf(unit: ManaUnit, any: AsAnyColor, anyType: Boolean = false): Set<Color?> = when {
        anyType -> (Color.all + listOf<Color?>(null)).toSet()
        any.covers(unit.color, unit.snow) -> (Color.all + unit.color).toSet()
        else -> setOf(unit.color)
    }

    /**
     * Searching one payment of a cost (CR 601.2g–h): which activations, with which colours, cover the cost and each other's own
     * mana in some order (a chain: a Plains into a Signet). The search is exhaustive unless [cantTell] says otherwise.
     */
    private class PaymentSearch(
        val snap: Snapshot, val player: PlayerId, val cost: ManaCost,
        /** The mana the cost takes. */
        val spending: Spending,
        val ways: List<ManaPaymentWay>, val canSpendMana: Boolean, val reserved: Reserved, val pinned: List<ManaUse>, removed: List<ManaUse>,
        /** Pinned mana abilities held exactly as given (their colour and answers), not only by their source. */
        val exact: Set<ManaUse.Ability> = emptySet(),
        /** dmu fixes: life can't pay any of it ([lifeBarred]). */
        val lifeBarred: Boolean = false,
        /** Known already, for a payment being made ([spendFor]). */
        known: Spendings? = null,
        /** A permanent this payment leaves alone ([suggest]'s last). */
        val spared: ObjectId? = null,
    ) {
        private fun spares(s: Source): Boolean = spared == null || s.id != spared && spared !in s.taps && spared !in s.leaves
        val life = snap.state.player(player).life
        val energy = snap.state.player(player).counters(arcanum.api.CounterKind.Energy)
        private val removedPool = removed.filterIsInstance<ManaUse.Pool>().map { it.index }.toSet()
        val pool: List<Payer> = if (!canSpendMana) emptyList() else spending.pool().filter { (it.use as ManaUse.Pool).index !in removedPool }
        val pinnedSources = pinned.filterIsInstance<ManaUse.Ability>()
        private val removedSources = removed.filterIsInstance<ManaUse.Ability>()
        // CR 601.2h: a pinned use with objects of the payer's own choosing that no listed source uses: its own source
        private val all: List<Source> = if (!canSpendMana) emptyList() else sources(snap, player, reserved).let { listed ->
            listed + pinnedSources.filter { p -> p.answers.any { it is Answer.Objects } && listed.none { sameSource(p, it) } }
                .flatMap { sourcesFor(snap, player, it, reserved, anyLife = true) }
        }.filter { s -> removedSources.none { sameSource(it, s) } && spares(s) && producedBy(snap, player, s.id, spending.manaFrom) }
        private val readable = all.filter { !it.unknown }
        /** The mana the cost and each mana ability's own cost take (CR 106.6, 605.3a). */
        val spendings = known ?: Spendings(snap, player, spending, limited = snap.state.player(player).manaPool.any { isLimited(it) } || readable.any { makesLimited(it) })
        // ogw fix 9
        /** Those a payment can use: where one can be used again, without those whose own mana cost asks a type nothing makes ("{B}: Add {G}{G}" without black mana), which would seem to make mana
         * without end ([Search.growing]): the first of them activated couldn't be paid for (CR 601.2g). */
        private val searched: List<Source> = if (readable.none { it.ownCost != null && !it.exclusive && it.limit > 1 }) readable else {
            var (waiting, usable) = readable.partition { it.ownCost != null }
            val units = if (!canSpendMana) mutableListOf() else snap.state.player(player).manaPool.toMutableList()
            fun makes(s: Source) = (s.yields + s.bonus).flatMap { y -> y.colors.flatMap { units(y.copy(amount = 1), it, s.id) } }
            usable.forEach { units += makes(it) }
            do {
                val (now, still) = waiting.partition { s ->
                    val own = spendings.own(s)
                    val there = units.distinct().filter { own.takes(it) }.map { own.payer(it, ManaUse.Pool(-1)) }
                    needs(s.ownCost!!).all { n -> n.alternatives.any { ways -> ways.all { one -> there.any(one) } } }
                }
                now.forEach { units += makes(it) }
                waiting = still
            } while (now.isNotEmpty())
            readable.filter { it !in waiting }
        }
        /** ogw chunk 01: mana in the pool the cost doesn't take, but a mana ability's own cost does. */
        val ownOnly: List<Payer> = if (!canSpendMana) emptyList() else snap.state.player(player).manaPool.withIndex()
            .filter { (i, u) -> i !in removedPool && !spending.takes(u) && searched.any { it.ownCost != null && spendings.own(it).takes(u) } }
            .map { (i, u) -> spending.payer(u, ManaUse.Pool(i)) }
        private val phyrexian = lifeSymbols(snap, player, cost, lifeBarred)
        private val mustLife = pinned.filterIsInstance<ManaUse.Life>().map { it.symbol }.toSet()
        private val noLife = removed.filterIsInstance<ManaUse.Life>().map { it.symbol }.toSet()
        /** Every other way it may be paid, each object in one way ([oncePerObject]); how many of the waterbend ones a payment takes is counted once those used for mana are left out ([Search]). */
        private val specials: List<Payer> = oncePerObject(specialPayers(snap, player, ways, reserved.tapped + setOfNotNull(spared), reserved).filter { p -> removed.none { it == p.use } }, pinned, reserved)
        // ogw fix 10
        val totals by lazy { LifeTotals(snap, player) }
        /** All the life a payment could take. */
        private val takes: Long = reserved.paidLife + 2L * phyrexian.size + groups(all).sumOf { same -> same.maxOf { it.life.toLong() + it.damage } * same.maxOf { it.limit } }
        /** The life there is changes by more than what is paid and dealt while something that pays takes life, and may not be enough: the life gained first is counted then (CR 119.4, 601.2g), and
         * whether a payment's order leaves enough for each is asked once its activations are chosen ([Search.strained]). */
        val varies: Boolean = takes > 0 && (takes >= life && (all.any { it.gains } || totals.changed) || totals.lossChanged || all.any { totals.hitsChanged(it) }) ||
            all.any { it.reads != null } || reserved.life.any { it.varies } && (reserved.life.size > 1 || phyrexian.isNotEmpty() || all.any { it.changesLife })
        /** What a payment takes or gives isn't told by adding up amounts: effects change them, or they read the life there is (ogw fix 11, 12). */
        val counted: Boolean get() = !totals.changed && all.none { it.reads != null || totals.hitsChanged(it) } && reserved.life.none { it.varies }
        /** The most life there may be at once, or in all where what is paid isn't what is lost. */
        val reach: Int = if (!varies) life else if (totals.lossChanged) Int.MAX_VALUE else reach(all.filter { !it.unknown }, life, totals)

        /** The life [s] takes, as its text says. */
        fun taken(s: Source): Long = s.life.toLong() + s.damage

        /** A bound stopped a search, or a source wasn't searched: "not found" proves nothing. */
        var cantTell = all.any { it.unknown || it.partial || (it.yields + it.bonus).any { y -> manyColors(y) } }
            get() = field || varies && totals.unsure

        // ogw fix 14
        /** The payment looked for by playing it, where a triggered mana ability asks for that ([Source.played]); null elsewhere, and while it is being played ([Snapshot.trial]). */
        val played: Played? by lazy { if (snap.trial || all.none { it.played != Follow.Read }) null else Played() }

        // ogw fix 14
        /** This payment looked for on boards really played ([PlayedMana]): what the triggered mana abilities do is what the engine does (CR 605.4a). */
        inner class Played {
            private val steps = PlayedMana.Steps()
            private val funds = if (!canSpendMana) emptyList() else snap.state.player(player).manaPool.indices.filter { it !in removedPool }
            private val main by lazy { game(pinned.flatMap { u -> (u as? ManaUse.Ability)?.let { a -> listOf(a.source) + a.answers.filterIsInstance<Answer.Objects>().flatMap { it.chosen } }.orEmpty() }.toSet()) }
            private var unsure = false
            private fun game(named: Set<ObjectId>) = PlayedMana(snap, player, steps, named, funds) { board, own, sp -> ownWays(board, own, sp, player, spending, searched.filter { it.ownCost != null }.map { spendings.own(it) }.distinct()) }

            /** What pays the cost on [board] once its activations are made: null when nothing does. */
            private fun paid(game: PlayedMana, board: PlayedMana.Board, withWays: Boolean, keepAlive: Boolean): List<ManaUse>? {
                // CR 601.2h: what the rest of the cost uses is still there
                if (!game.kept(board, reserved.tapped, untapped = true) || !game.kept(board, reserved.leaving + reserved.needed)) return null
                if (pinnedSources.any { p -> board.path.none { uses(p, it.use) } }) return null
                val pool = board.snap.state.player(player).manaPool
                val there = board.funds.zip(board.from).filter { (i, _) -> spending.takes(pool[i]) }.map { (i, was) -> spending.payer(pool[i], ManaUse.Pool(was ?: -1)) }
                val others = if (!withWays) emptyList() else capped(specials.filter { (it.use as ManaUse.Special).let { use -> game.kept(board, use.objects.toSet(), untapped = !reserved.delves(use)) } }, ways)
                val life by lazy { LifeTotals(board.snap, player) }
                for (lifeFor in lifeWays) {
                    val used = assign(needs(cost, lifeFor), there + others) { unsure = true } ?: continue
                    if (reserved.life.isNotEmpty() || lifeFor.isNotEmpty() || keepAlive) if (!life.pays(life.now, listOf(LifeAmount.of(2 * lifeFor.size)) + reserved.life, keepAlive)) continue
                    return (used.map { it.use }.filter { it is ManaUse.Special || it is ManaUse.Pool && it.index >= 0 } + board.spent.sorted().map { ManaUse.Pool(it) }).distinct() + board.uses + lifeFor.sorted().map { ManaUse.Life(it) }
                }
                return null
            }

            /** Whether [use] is the pick [p], held exactly where it is one of [exact]. */
            private fun uses(p: ManaUse.Ability, use: ManaUse.Ability): Boolean = if (p in exact) use == p.copy(triggered = emptyList()) || use == p else
                use.source == p.source && p.answers.filterIsInstance<Answer.Objects>().let { it.isEmpty() || it == use.answers.filterIsInstance<Answer.Objects>() } && (p.lifeFor == null || p.lifeFor.sameAs(use.lifeFor))

            /** The activations to try on [board], the player's picks first, then those given up the least for. */
            private fun choices(board: PlayedMana.Board, tier: Int): List<ManaUse.Ability> {
                val life = board.snap.state.player(player).life
                val wanted = pinnedSources.filter { p -> board.path.none { uses(p, it.use) } }
                val there = sources(board.snap, player, reserved).let { listed ->
                    listed + wanted.filter { p -> p.answers.any { it is Answer.Objects } && listed.none { sameSource(p, it) } }.flatMap { sourcesFor(board.snap, player, it, reserved, anyLife = true) }
                }.filter { s -> removedSources.none { sameSource(it, s) } && spares(s) && producedBy(board.snap, player, s.id, spending.manaFrom) }
                if (there.any { s -> s.unknown || s.partial || s.yields.any { manyColors(it) } || goesFirst(s, there) }) unsure = true
                val picks = there.filter { !it.unknown && it.life <= life }.flatMap { s ->
                    val held = pinnedSources.any { sameSource(it, s) }
                    // what its triggered mana abilities ask is asked as they are played
                    if (s.tier > tier && !held) emptyList() else picks(s.copy(bonus = emptyList())).map { use(it) }
                }.distinct()
                return picks.map { u -> wanted.firstOrNull { it in exact && uses(it, u) } ?: u }.partition { u -> wanted.any { uses(it, u) } }.let { (first, rest) -> first + rest }
            }

            /** Whether [s] could be activated and its source then go for the mana of its own cost, which isn't played ([Source.needsItself]). */
            private fun goesFirst(s: Source, there: List<Source>): Boolean = s.ownCost != null && !s.needsItself && there.any { it !== s && s.id in it.leaves }

            /** [abilities] in an order in which they pay as they are played, with what else pays. */
            private fun works(abilities: List<ManaUse.Ability>, withWays: Boolean, keepAlive: Boolean, inOrder: Boolean = false): Pair<List<ManaUse>, PlayedMana.Board>? {
                val game = game(abilities.map { it.source }.toSet())
                val board = game.all(abilities, inOrder) { paid(game, it, withWays, keepAlive) != null } ?: return null
                return paid(game, board, withWays, keepAlive)!! to board
            }

            private fun found(tier: Int, withWays: Boolean, keepAlive: Boolean): List<ManaUse>? {
                val board = main.search({ choices(it, tier) }) { paid(main, it, withWays, keepAlive) != null } ?: return null
                return pruned(paid(main, board, withWays, keepAlive)!!, board, withWays, keepAlive)
            }

            /** [all], what pays on [board], with nothing tapped for no reason but a player's own picks. */
            private fun pruned(all: List<ManaUse>, board: PlayedMana.Board, withWays: Boolean, keepAlive: Boolean): List<ManaUse> {
                var best = all
                var left = board.uses
                for (use in board.uses.reversed()) {
                    if (pinnedSources.any { uses(it, use) }) continue
                    val fewer = left.toMutableList().also { it.removeAt(it.lastIndexOf(use)) }
                    works(fewer, withWays, keepAlive, inOrder = true)?.let { (uses, at) -> best = uses; left = at.uses }
                }
                return best
            }

            fun suggested(tier: Int, withWays: Boolean, keepAlive: Boolean): Pair<List<ManaUse>, KeptOpen?>? {
                search(tier, withWays, keepAlive, keepOpen = keepAlive)?.let { (uses, kept) -> works(uses.filterIsInstance<ManaUse.Ability>(), withWays, keepAlive)?.let { (all, board) -> return pruned(all, board, withWays, keepAlive) to kept } }
                return found(tier, withWays, keepAlive)?.let { it to null }
            }

            /** [Mana.verdict] of this payment. */
            fun verdict(withWays: Boolean): Verdict {
                val read = if (impossible()) null else search(2, withWays, keepAlive = false)?.first
                read?.let { uses -> works(uses.filterIsInstance<ManaUse.Ability>(), withWays, keepAlive = false)?.let { return Verdict.Found(it.first) } }
                // They make no more than read: with that nothing pays
                if (read == null && !cantTell && all.none { it.played == Follow.Played }) return Verdict.None
                found(2, withWays, keepAlive = false)?.let { return Verdict.Found(it) }
                return if (unsure || main.unsure) Verdict.Maybe else Verdict.None
            }
        }

        private fun sameSource(use: ManaUse.Ability, s: Source): Boolean {
            val objects = use.answers.filterIsInstance<Answer.Objects>()
            return use.source == s.id && (objects.isEmpty() || objects == s.answers.filterIsInstance<Answer.Objects>())
        }

        /** The Phyrexian symbols that may be paid with life (CR 107.4f): the fewest first, the last symbols first, every subset, only
         * with that much life (CR 119.4). */
        private val lifeWays: List<Set<Int>> = run {
            val free = phyrexian.filter { it !in mustLife && it !in noLife }
            val found = mutableListOf<Set<Int>>()
            fun pick(from: Int, left: Int, have: Set<Int>) {
                if (left == 0) { found += have + mustLife; return }
                for (i in from downTo 0) pick(i - 1, left - 1, have + free[i])
            }
            for (n in 0..free.size) pick(free.lastIndex, n, emptySet())
            found.filter { 2 * it.size + (if (varies) reserved.sureLife else reserved.paidLife) <= reach }
        }

        /** What [same], abilities of which one is used, make at most: as much mana as the one that makes the most, used as often as it can be (no more than the cost can take, [mostMana]), each
         * of any type one of them makes. */
        private fun allPayersOf(same: List<Source>): List<Payer> {
            val asked = mostMana(cost)
            val made = same.flatMap { s -> (s.yields + s.bonus).flatMap { it.colors } }.toSet()
            val snow = same.any { s -> s.yields.any { it.snow } }
            val colors = made + (if (made.any { spending.any.covers(it, snow) } || spending.anyType) Color.all else emptyList()) +
                (if (spending.anyType) listOf<Color?>(null) else emptyList())
            val n = same.maxOf { s -> (s.yields + s.bonus).sumOf { y -> units(y, y.colors.firstOrNull(), s.id).count { spending.takes(it) } }.toLong() * minOf(s.limit.toLong(), asked) }
            return List(minOf(n, asked).toInt()) { Payer(colors, snow, ManaUse.Life(-1)) }
        }

        fun groups(sources: List<Source>): Collection<List<Source>> = groupsOf(sources)

        /** Shown cheaply that nothing can pay: more mana than everything nets, or a colour nothing makes. */
        fun impossible(): Boolean = tooLittle(groups(searched)) { cantTell = true }

        /**
         * Proof that nothing can pay where [search] can't tell ([cantTell]): it tried only some of the objects a source's cost could use ([Source.partial]: "Tap an untapped creature you
         * control" with hundreds of them), or stopped at a bound; but all there is makes too little. No proof where a source can't be read, or makes what depends on the objects.
         */
        fun provenNot(): Boolean {
            // CR 107.6: one that is untapped as a cost can be tapped again
            if (all.any { it.unknown || it.readsObjects || CostPart.UntapSelf in it.ability.cost.parts }) return false
            return tooLittle(groups(all))
        }

        /** Whether [sources], one of each group used at a time, make less mana together than the cost asks or lack a colour of it. False when the look at the colours stops at its bound
         * ([stopped]). */
        private fun tooLittle(sources: Collection<List<Source>>, stopped: () -> Unit = {}): Boolean {
            // More mana than everything nets isn't worked out symbol by symbol (a huge X), however much life there may be: the symbols it can pay aren't in it
            val least = leastMana(cost, phyrexian)
            val special = capped(specials, ways)
            val net = pool.size + ownOnly.size + special.size + sources.sumOf { same ->
                same.maxOf { s -> maxOf(0L, s.amount.toLong() - (s.ownCost?.let { leastMana(it) } ?: 0L)) * minOf(s.limit.toLong(), least + 1) }
            }
            if (least > net) return true
            if (lifeWays.isEmpty()) return true
            val gross = pool + special + sources.flatMap(::allPayersOf)
            var cut = false
            val found = lifeWays.any { assign(needs(cost, it), gross) { cut = true } != null }
            if (cut) stopped()
            return !found && !cut
        }

        fun withPinned(uses: List<ManaUse>): List<ManaUse> = uses + pinned.filter { it !is ManaUse.Ability && it !in uses }

        /** One mana of each thing [s] adds. */
        private fun samples(s: Source): List<ManaUnit> = (s.yields + s.bonus).map { y -> units(y.copy(amount = 1), y.colors.firstOrNull(), s.id).single() }
        private val costs: List<Spending> by lazy { (listOf(spending) + searched.filter { it.ownCost != null }.map { spendings.own(it) }).distinct() }
        private val limitedMana: List<ManaUnit> by lazy { (snap.state.player(player).manaPool + searched.flatMap { samples(it) }).filter { isLimited(it) } }

        /** ogw chunk 01: only one of [a] and [b] needs trying first ([Source.alike]): the same costs take their mana too (what limits it may read the source
         * itself: "a creature spell of the chosen type", CR 106.6), and their own costs the same mana. */
        fun alike(a: Source, b: Source): Boolean = a.alike(b) && (!spendings.apart ||
            samples(a).zip(samples(b)).all { (x, y) -> costs.all { it.takes(x) == it.takes(y) } } &&
            (a.ownCost == null || listOf(spendings.own(a), spendings.own(b)).let { (x, y) ->
                x.any == y.any && x.anyType == y.anyType && limitedMana.all { x.takes(it) == y.takes(it) }
            })) && (!varies || !a.changesLife || counted || sameLife(a, b))

        // ogw fix 11
        /** Whether using [a] or [b] leaves the same life and effects, as things are now: a shield may be against one of them only. */
        private fun sameLife(a: Source, b: Source): Boolean = totals.after(totals.now, a, anyLife = true).toSet() == totals.after(totals.now, b, anyLife = true).toSet()

        /** The first payment found from sources of tier up to [tier]: with [withWays] the spell's other ways count, with
         * [keepAlive] nothing that would take the payer to 0 life or less. Null when none is found (see [cantTell]). With
         * [keepOpen], the one among the payments of the same life and no more of the later tiers that keeps the most open
         * ([keepingOpen]), with what it keeps when that is worth a log. */
        fun search(tier: Int, withWays: Boolean, keepAlive: Boolean, keepOpen: Boolean = false): Pair<List<ManaUse>, KeptOpen?>? {
            // ogw fix 9: a pick that pays life for symbols of its own cost keeps doing so; one that doesn't takes life only where life may be taken
            val required = pinnedSources.map { p -> searched.filter { s -> sameSource(p, s) && (if (p.lifeFor == null) s.lifeFor == null || tier >= 1 else s.lifeFor.sameAs(p.lifeFor)) } }
            if (required.any { it.isEmpty() }) return null
            // A pinned one that can be used again may be of use again (CR 605.3a)
            val from = searched.filter { it.tier <= tier && (!it.exclusive && it.limit > 1 || required.none { r -> it in r }) }
            for (lifeFor in lifeWays) {
                fun search(hasty: Boolean = false, activations: Int? = null) = Search(this, needs(cost, lifeFor), if (withWays) pool + specials else pool, from, required,
                    2 * lifeFor.size, keepAlive, hasty, activations)
                var first = search()
                var found = first.run()
                // Stopped with none found: a hastier look may still find one
                if (found == null && first.stopped) { first = search(hasty = true); found = first.run() }
                if (found == null) continue
                val life = lifeFor.sorted().map { ManaUse.Life(it) }
                if (!keepOpen) return found + life to null
                val far = first.activations
                val (uses, kept) = keepingOpen(found, first.picks()) { search(activations = far).collect() ?: search(hasty = true, activations = far).collect() }
                return uses + life to kept
            }
            return null
        }

        /** The payer's spells and abilities to keep payable ([KeepOpen.wants]). */
        private val wants: List<KeepOpen.Want> by lazy { KeepOpen.wants(snap, player) }

        /** What is left to pay with after [uses] (activations [picks]), and the objects no longer there to tap. */
        private fun left(uses: List<ManaUse>, picks: List<Source>): Pair<List<Payer>, Set<ObjectId>> {
            val (left, used) = KeepOpen.leftover(all.filter { it.sureLife <= 0 || it.sureLife <= life }, pool, uses, picks)
            return left to used + uses.filterIsInstance<ManaUse.Special>().filter { !reserved.delves(it) }.flatMap { it.objects } + reserved.tapped
        }

        /** How many of [wants] the sources left after [uses] (activations [picks]) still pay. */
        private fun keeps(uses: List<ManaUse>, picks: List<Source>): Int = left(uses, picks).let { (left, used) -> KeepOpen.score(wants, left, used) }

        /**
         * Owner, 2026-11-22: of [plain] (the plain order's first payment, its activations [plainPicks]) and the other payments
         * [collect] finds, the one that keeps the most of [wants] payable among those with no more sacrifices, then no more damage
         * or life, than the plain one (the tiers never trade off); ties keep the plain order. [collect] null: too many to compare,
         * the plain one stays.
         */
        private fun keepingOpen(plain: List<ManaUse>, plainPicks: List<Source>, collect: () -> List<Candidate>?): Pair<List<ManaUse>, KeptOpen?> {
            if (plain.none { it is ManaUse.Ability } || wants.isEmpty()) return plain to null
            val plainKeeps = keeps(plain, plainPicks)
            // Nothing can keep more than paying nothing does
            if (plainKeeps >= keeps(emptyList(), emptyList())) return plain to null
            val candidates = collect() ?: return plain to KeptOpen(wants.size, plainKeeps, plainKeeps, plain, tooMany = true)
            // ogw fix 9: and of as many that take life, those paying it for fewer symbols of their own costs
            fun tiers(picks: List<Source>) = Triple(picks.count { it.tier >= 2 }, picks.count { it.tier == 1 }, picks.sumOf { it.lifeFor?.symbols?.size ?: 0 })
            val plainTiers = tiers(plainPicks)
            var best: Candidate? = null
            var bestKeeps = plainKeeps
            var bestTiers = plainTiers
            for (c in candidates) {
                val t = tiers(c.picks)
                if (compareTiers(t, plainTiers) > 0) continue
                val k = keeps(c.uses, c.picks)
                val byTier = compareTiers(t, bestTiers)
                if (byTier < 0 || byTier == 0 && k > bestKeeps) { best = c; bestKeeps = k; bestTiers = t }
            }
            val chosen = best ?: return plain to null
            val (plainLeft, plainUsed) = left(plain, plainPicks)
            val (chosenLeft, chosenUsed) = left(chosen.uses, chosen.picks)
            val opened = wants.filter { KeepOpen.payable(it, chosenLeft, chosenUsed) && !KeepOpen.payable(it, plainLeft, plainUsed) }.map { it.of }.distinct()
            return chosen.uses to KeptOpen(wants.size, bestKeeps, plainKeeps, plain, opened)
        }

        private fun compareTiers(a: Triple<Int, Int, Int>, b: Triple<Int, Int, Int>): Int = compareValuesBy(a, b, { it.first }, { it.second }, { it.third })
    }

    /** One payment a search found ([Search.collect]): its [uses] and the activations [picks] that make them. */
    private class Candidate(val uses: List<ManaUse>, val picks: List<Source>)

    /** One depth-first search of [PaymentSearch]: sources are added one at a time, cheapest first, until the mana covers it. */
    private class Search(val p: PaymentSearch, val needs: List<Need>, val base: List<Payer>, val sources: List<Source>, val required: List<List<Source>>,
        /** The life that pays symbols of the cost. */
        val symbolLife: Int, val keepAlive: Boolean,
        /** Tries only the first of the sources that pay alike, whether it can be used or not and whatever else the others could do: few steps, but it may miss a payment. */
        val hasty: Boolean = false,
        /** The most activations it looks at; null: few first, and more when none of those pays ([run]). */
        activations: Int? = null,
        /** The life the cost pays beside its symbols ([Reserved.life]). */
        val costLife: List<LifeAmount> = p.reserved.life) {
        /** All the life the cost pays, with the life there is now. */
        private val paidLife: Int = symbolLife + costLife.sumOf { it.now }
        private var budget = SEARCH_STEPS
        /** Whether it ended at its bound. */
        val stopped: Boolean get() = budget <= 0
        private val chosen = mutableListOf<Pick>()
        private fun manaOf(needs: List<Need>) = needs.sumOf { n -> n.alternatives.maxOfOrNull { it.size } ?: 0 }
        private val mostMana = manaOf(needs)
        /** The least mana the cost takes. */
        private val leastNeeds = needs.sumOf { n -> n.alternatives.minOfOrNull { it.size } ?: 0 }
        private val all = sources + required.flatten()
        private fun ownMana(s: Source): Long = s.ownCost?.let { manaOf(needs(it)) }?.toLong() ?: 0L
        /** An ability that costs mana itself and can be used again ("{G}: Add one mana of any color"). */
        private fun again(s: Source): Boolean = s.ownCost != null && !s.exclusive && s.limit > 1
        /** One of them makes more mana than it costs: how often it may be of use has no bound here. */
        private val growing = all.any { again(it) && it.amount > ownMana(it) }
        // ogw fix 9
        /** [growing], but each such ability only as often as there is life for it: then what they make is bounded all the same. */
        private val boundedGrowth = growing && all.none { again(it) && it.amount > ownMana(it) && limit(it) > MAX_ACTIVATIONS }
        /** The mana [s] makes beyond what it costs itself at least: below 0 for one that costs more than it makes ("{2}: Add one mana of any color"). */
        private fun net(s: Source): Long = s.amount - (s.ownCost?.let { leastMana(it) } ?: 0L)
        /** How often [s] can be used by itself, the life it takes included (CR 119.4). */
        private fun limit(s: Source): Int = if (s.sureLife > 0) minOf(s.limit, maxOf(0, p.reach) / s.sureLife) else s.limit
        /** Each use of [s] taps or takes away other objects ("Sacrifice a creature: Add {C}{C}"). */
        private fun usesUp(s: Source): Boolean = !s.exclusive && (s.taps.isNotEmpty() || s.leaves.isNotEmpty())
        /** The mana there is beyond what the cost takes at least: what costs more than it makes takes of it with each use. Null where there is no bound to it here. */
        private val spare: Long? = if (growing && !boundedGrowth || all.any { net(it) > 0 && !usesUp(it) && limit(it) > MAX_ACTIVATIONS }) null
            else maxOf(0L, base.size + p.ownOnly.size +
                p.groups(all).sumOf { same -> if (usesUp(same.first())) same.sumOf { maxOf(0L, net(it)) } else same.maxOf { maxOf(0L, net(it)) } * same.maxOf { limit(it) } } - leastNeeds)
        /** A least payment uses each activation's mana: no more activations than the mana it pays, the own costs it may take included, each as often as its ability is used ([each]). */
        private val once: Long = required.size + mostMana + all.filter { !again(it) }.sumOf { ownMana(it) }
        // ogw fix 10
        /** The life that may be missing for all a payment takes: what gains some is of use for that too, whatever its mana is for (CR 119.4). */
        private val missing: Long = if (!p.varies) 0L else if (!p.counted) MAX_ACTIVATIONS.toLong() else
            (paidLife + p.groups(all).sumOf { same -> same.maxOf { p.taken(it) } * same.maxOf { minOf(it.limit.toLong(), once) } } + (if (keepAlive) 1 else 0) - p.life).coerceIn(0L, MAX_ACTIVATIONS.toLong())
        /** The activations of use for the life they gain. */
        private val gaining: Long = if (missing == 0L) 0L else p.groups(all.filter { p.totals.mayGive(it) }).sumOf { same -> same.maxOf { minOf(it.limit.toLong(), missing) } }
        /** On the way to one mana that is paid or that an ability used once costs, one that can be used again is of use once: what paid it the first time would pay it the second. */
        private val each: Long = all.filter { again(it) }.fold(once) { n, s -> minOf(MAX_ACTIVATIONS.toLong(), n * maxOf(1L, ownMana(s))) }
        /** How often each ability that costs mana itself may be of use. */
        private val uses: Map<Pair<ObjectId, AbilityOrigin>, Long> = all.filter { it.ownCost != null }.groupBy { it.id to it.origin }.mapValues { (_, same) ->
            same.maxOf { s ->
                val own = if (growing) limit(s).toLong() else minOf(limit(s).toLong(), if (!s.gains) each else each + missing)
                if (spare != null && net(s) < 0) minOf(own, spare / -net(s)) else own
            }
        }
        private val most: Int = minOf(MAX_ACTIVATIONS.toLong(), once + all.filter { again(it) }.sumOf { ownMana(it) * uses.getValue(it.id to it.origin).let { n -> if (boundedGrowth) minOf(n, MAX_ACTIVATIONS.toLong()) else if (!it.gains) minOf(n, each) else n } } + gaining).toInt()
        /** The most activations it looks at: first as many as there are when each ability that costs mana itself is used about once, most often enough and far fewer to look at. */
        var activations: Int = activations ?: minOf(most.toLong(), required.size + mostMana + all.sumOf { ownMana(it) } + gaining).toInt(); private set

        fun run(): List<ManaUse>? {
            var found = look()
            if (found == null && activations < most) { activations = most; budget = SEARCH_STEPS; found = look() }
            if (found == null) return null
            prune()
            return payment() ?: found
        }

        private fun look(): List<ManaUse>? = pinned(0).also { if (budget <= 0) p.cantTell = true }

        /** Nothing tapped for no reason: a source a chain was begun with that the later one made unneeded goes (never a player's own pick). */
        private fun prune() {
            // ogw fix 10: of several that gain life what is given up the least stays
            chosen.drop(required.size).let { of -> if (p.varies) of.sortedByDescending { it.source.penalty } else of }.forEach { pick ->
                chosen.remove(pick)
                if (payment() == null) chosen.add(pick)
            }
        }

        /** The activations of the payment [run] found. */
        fun picks(): List<Source> = chosen.map { it.source }

        /** Every payment the search finds, each with no activation it doesn't need, in the order it finds them (the first is
         * [run]'s), one for each set of activations whatever colours they make; null when there are more than [MAX_CANDIDATES]
         * or the steps ran out before all were found. */
        fun collect(): List<Candidate>? {
            val found = mutableListOf<Candidate>()
            collected = found
            budget = COLLECT_STEPS
            pinned(0)
            return if (overflow || budget <= 0) null else found
        }

        private var collected: MutableList<Candidate>? = null
        private var overflow = false
        private val seen = mutableSetOf<List<Any>>()

        private fun record(into: MutableList<Candidate>) {
            val saved = chosen.toList()
            prune()
            val uses = payment()
            if (uses != null) {
                val key = uses.filter { it !is ManaUse.Ability }.map { it as Any } +
                    chosen.map { listOf(it.source.id, it.source.origin, it.source.answers, it.source.lifeFor, it.source.ownCost) }.sortedBy { it.toString() }
                if (seen.add(key)) into += Candidate(uses, chosen.map { it.source })
                if (into.size > MAX_CANDIDATES) { overflow = true; budget = 0 }
            }
            chosen.clear()
            chosen.addAll(saved)
        }

        private fun pinned(i: Int): List<ManaUse>? {
            if (i == required.size) return go(0, chosen.sumOf { it.source.sureLife }, chosen.sumOf { it.source.damage })
            val want = p.pinnedSources.getOrNull(i)?.takeIf { it in p.exact }
            for (s in required[i]) {
                if (!fits(s, chosen.sumOf { it.source.sureLife }, chosen.sumOf { it.source.damage })) continue
                for (pick in if (want == null) ways(s) else picks(s)) {
                    // A use kept exactly: only its own colour and answers
                    if (want != null && use(pick) != want) continue
                    chosen += pick
                    pinned(i + 1)?.let { return it }
                    chosen.removeAt(chosen.lastIndex)
                }
            }
            return null
        }

        private fun fits(s: Source, life: Int, damage: Int): Boolean {
            if (chosen.any { it.source.id == s.id && it.source.excludes(s) }) return false
            val used = chosen.count { it.source.id == s.id && it.source.origin == s.origin }
            if (used >= s.limit || s.ownCost != null && used >= uses.getValue(s.id to s.origin)) return false
            if (s.energy > 0 && chosen.sumOf { it.source.energy } + s.energy > p.energy) return false
            if (s.again != null && chosen.any { it.source.again == s.again }) return false
            if (s.leaves.isNotEmpty() && chosen.any { c -> c.source.leaves.any { it in s.leaves } }) return false
            // Two that would take each other away: whichever went first, the other would be gone
            if (s.leaves.isNotEmpty() && chosen.any { c -> c.source.id != s.id && c.source.id in s.leaves && s.id in c.source.leaves }) return false
            // CR 601.2g: tapped once, for its own mana or for another's; one that is only taken away for its mana can have been tapped for another's before
            if (s.taps.isNotEmpty() && chosen.any { c -> c.source.taps.any { it in s.taps } || (c.source.id in s.taps && c.source.tapsItself) }) return false
            if (s.tapsItself && chosen.any { s.id in it.source.taps }) return false
            val paid = life + s.sureLife
            // ogw fix 10: with life gained on the way, once all are chosen ([strained])
            if (p.varies) return paid <= p.reach
            // CR 119.4: life is paid only when there is that much; life costs come first, damage only limits what the cast then pays
            if (paid > p.life) return false
            val left = p.life - paid - damage - s.damage
            if (paidLife > 0 && left < paidLife) return false
            if (keepAlive && left - paidLife <= 0 && (s.life > 0 || s.damage > 0)) return false
            return true
        }

        /** [way]: of the source [from], used once more, the first way to try: with an earlier one it was tried before, the other way round ([fund] finds the order that pays). */
        private fun go(from: Int, life: Int, damage: Int, way: Int = 0): List<ManaUse>? {
            if (budget-- <= 0) return null
            payment()?.let { found ->
                val into = collected ?: return found
                record(into)
                return null
            }
            if (chosen.size >= activations) {
                if (activations == most && (growing && !boundedGrowth || chosen.size >= MAX_ACTIVATIONS)) p.cantTell = true
                return null
            }
            var tried: Source? = null
            for (k in from until sources.size) {
                val s = sources[k]
                if (hasty && k > from && p.alike(s, sources[k - 1])) continue
                if (!fits(s, life, damage)) continue
                if (tried?.let { interchangeable(it, s) } == true) continue
                tried = s
                for ((i, pick) in (tries[k] ?: ways(s).also { tries[k] = it }).withIndex()) {
                    if (k == from && i < way) continue
                    chosen += pick
                    (if (s.exclusive) go(k + 1, life + s.sureLife, damage + s.damage) else go(k, life + s.sureLife, damage + s.damage, i))?.let { return it }
                    chosen.removeAt(chosen.lastIndex)
                    if (budget <= 0) return null
                }
            }
            return null
        }

        // jou chunk 04
        /** The [ways] of each of [sources]. */
        private val tries = arrayOfNulls<List<Pick>>(sources.size)
        /** The [picks] of [s] to try: where several colours are chosen at once, one of those that differ only in colours nothing here tells apart ("{U}{W}" and "{U}{B}" for a cost of {U}{R}). */
        private fun ways(s: Source): List<Pick> = if (s.bonus.none { it.choice } && s.yields.none { it.combination }) picks(s) else picks(s, ::kindOfMana)

        /** The costs a payment may have to pay, each with the mana it takes and the symbols it asks: the [needs], and the own cost of each mana ability (CR 602.2b, 605.3a). */
        private val asks: List<Pair<Spending, List<(Payer) -> Boolean>>> by lazy {
            fun parts(needs: List<Need>) = needs.flatMap { it.alternatives.flatten() }
            listOf(p.spending to parts(needs)) + all.filter { it.ownCost != null }.map { p.spendings.own(it) to it.ownCost!! }.distinct().map { (takes, own) -> takes to parts(needs(own)) }
        }
        private val manaKinds = mutableMapOf<Pair<ManaUnit, List<Boolean>>, Int>()
        private val seenMana = mutableMapOf<ManaUnit, Int>()
        /** What [unit] is to this payment: of one kind is mana that differs in nothing but its colour (its limits, its being snow, CR 106.6, 107.4h) and pays the same symbols of each of [asks], as what
         * each of them lets it be spent as (CR 609.4b). */
        private fun kindOfMana(unit: ManaUnit): Int = seenMana.getOrPut(unit) {
            val pays = asks.flatMap { (takes, parts) -> takes.payer(unit, ManaUse.Life(-1)).let { one -> parts.map { it(one) } } }
            manaKinds.getOrPut(unit.copy(color = null) to pays) { manaKinds.size }
        }

        /** Whether whatever a payment does with [b], another does with [a]: they pay alike, and so does all else their objects can pay with ([kinds]). */
        private fun interchangeable(a: Source, b: Source): Boolean = p.alike(a, b) && kinds[a.id] == kinds[b.id]

        /** The objects of the sources by kind: of one kind are those with as many sources each, alike one by one, that also pay alike another way (convoke, CR 702.51a) and that the abilities
         * of others tap or take away alike. */
        private val kinds: Map<ObjectId, Int> by lazy {
            val ofEach = (sources + required.flatten()).groupBy { it.id }
            val usedBy = mutableMapOf<ObjectId, MutableSet<List<Any?>>>()
            (sources + required.flatten()).forEach { s ->
                (s.taps + s.leaves - s.id).forEach { o ->
                    usedBy.getOrPut(o) { mutableSetOf() }.add(listOf(s.id, s.origin, s.yields, s.bonus, s.life, s.damage, s.does, s.whenMade, s.reads, o in s.taps, o in s.leaves, s.taps - o, s.leaves - o))
                }
            }
            val special = base.mapNotNull { payer -> (payer.use as? ManaUse.Special)?.let { it.objects.first() to (it.way to payer.colors) } }.groupBy({ it.first }, { it.second })
            fun same(a: ObjectId, b: ObjectId): Boolean {
                if (a == b) return true
                val ofA = ofEach.getValue(a)
                val ofB = ofEach.getValue(b)
                return ofA.size == ofB.size && ofA.indices.all { p.alike(ofA[it], ofB[it]) } && special[a] == special[b] && usedBy[a] == usedBy[b]
            }
            val first = mutableListOf<ObjectId>()
            ofEach.keys.associateWith { id ->
                if (first.none { same(it, id) }) first += id
                first.indexOfFirst { same(it, id) }
            }
        }

        private fun payersOf(pick: Pick): List<Payer> = use(pick).let { use -> unitsOf(pick).map { u -> p.spending.payer(u, use) } }

        /** The payment [chosen] makes, or null: its mana (in an order in which each own cost can be paid) covers the needs. */
        private fun payment(): List<ManaUse>? {
            // CR 601.2g before 601.2h: what was tapped or taken away for mana, by its own ability or another's, can't pay another way any more (convoke, CR 702.51a)
            val from = if (base.none { it.use is ManaUse.Special }) base else {
                val used = chosen.flatMap { c -> c.source.taps + c.source.leaves + listOfNotNull(c.source.id.takeIf { c.source.exclusive }) }.toSet()
                // CR 701.67b: and of what is left as many as the waterbend cost has generic mana
                capped(base.filter { b -> (b.use as? ManaUse.Special)?.let { use -> p.reserved.delves(use) || use.objects.none { it in used } } != false }, p.ways)
            }
            val strained = strained(chosen)
            if (strained && !lifeSuffices(chosen)) return null
            val (funded, free) = chosen.partition { it.source.ownCost != null || strained && it.source.changesLife }
            if (funded.isEmpty()) {
                if (strained && !ends(p.totals.now)) return null
                val used = assign(needs, from + usable(free.flatMap { payersOf(it) })) { p.cantTell = true } ?: return null
                return used.map { it.use }.filter { it is ManaUse.Pool || it is ManaUse.Special }.distinct() + chosen.map { use(it) }
            }
            if (!enough(from + p.ownOnly + chosen.flatMap { payersOf(it) }, funded)) return null
            val spent = mutableListOf<ManaUse>()
            val (held, now) = free.partition { it.source.leaves.isNotEmpty() }
            return if (fund(from + p.ownOnly + now.flatMap { payersOf(it) }, funded, held, spent, if (strained) p.totals.now else null)) spent.distinct() + chosen.map { use(it) } else null
        }

        // ogw fix 9
        /** Whether the order of [picks] decides whether there is life for what costs some, the final cost too (CR 119.4, 601.2g, h): there isn't life for all they take. What costs life goes
         * first where it can, but it may have to wait for the mana of one that deals damage, or (ogw fix 10) the life of one that gains some. */
        private fun strained(picks: List<Pick>): Boolean {
            val takes = picks.sumOf { p.taken(it.source) } + paidLife
            val reads = costLife.any { it.varies } || picks.any { it.source.reads != null }
            if (takes <= 0 && !reads) return false
            val pays = paidLife > 0 || costLife.isNotEmpty() || picks.any { it.source.paysLife }
            return if (p.totals.lossChanged || reads || picks.any { p.totals.hitsChanged(it.source) }) pays || keepAlive
                else pays && takes > p.life || keepAlive && p.varies && takes >= p.life
        }

        // ogw fix 10
        /** Whether [life], what there is once all mana abilities have been used, pays what the final cost takes: first for its symbols, then its own parts; staying above 0 where that is asked. */
        private fun ends(life: LifeTotals.Life): Boolean = p.totals.pays(life, listOf(LifeAmount.of(symbolLife)) + costLife, alive = keepAlive)

        // ogw fix 11
        /** Whether what each of [sources] does to the life there is is the same from [life] on whatever goes before it: no shield is used up, nothing reads the life total. */
        private fun steady(sources: List<Source>, life: LifeTotals.Life): Boolean = p.totals.changed.not() && sources.none { it.reads != null || p.totals.hitsChanged(it) } ||
            !p.totals.varies && sources.all { s -> s.reads == null && p.totals.after(life, s, anyLife = true).let { it.size == 1 && it.single().board === life.board } }

        /** Whether there is life for [picks] in the best order, whatever mana they need: where there isn't, no order of them pays ([fund]), seen here without trying each. Those that give at
         * least what they take go first, the cheapest first, then the others, those that give back the most first and last those that cost none, which can be used whatever life there is (CR 118.3). True where the order may change what each takes ([steady]). */
        private fun lifeSuffices(picks: List<Pick>, life: LifeTotals.Life = p.totals.now): Boolean {
            val sources = picks.map { it.source }.filter { it.changesLife }
            if (!steady(sources, life)) return true
            val (giving, taking) = sources.map { s -> s to p.totals.after(life, s, anyLife = true).single().total.toLong() - life.total }.partition { it.second >= 0 }
            var left = life
            (giving.sortedBy { it.first.life } + taking.sortedByDescending { (s, net) -> if (s.life == 0) Long.MIN_VALUE else s.life + net }).forEach { (s, _) -> left = p.totals.after(left, s).singleOrNull() ?: return false }
            return ends(left)
        }

        // ogw fix 11
        /** Whether [rest], none of which costs mana, and the mana of [held] can come in some order from [life], what the final cost takes of it left ([fund]). [seen]: what was tried to no avail. */
        private fun settles(rest: List<Pick>, held: List<Pick>, life: LifeTotals.Life?, seen: MutableSet<Pair<List<Pick>, LifeTotals.Life>> = mutableSetOf()): Boolean {
            var waiting = held
            while (true) {
                val still = waiting.filter { h -> (rest + waiting).any { waits(h, it) } }
                if (still.size == waiting.size) break
                waiting = still
            }
            if (rest.isEmpty()) return waiting.isEmpty() && (life == null || ends(life))
            if (life == null) return false
            if (waiting.isEmpty() && rest.none { it.source.leaves.isNotEmpty() } && steady(rest.map { it.source }, life)) return lifeSuffices(rest, life)
            val tried = mutableListOf<Pair<Source, Set<LifeTotals.Life>>>()
            for (next in rest) {
                if (next.source.leaves.isNotEmpty() && (rest + waiting).any { waits(next, it) }) continue
                val afters = p.totals.after(life, next.source)
                // one just like another of the same card, with the same come of it, needn't be tried too
                if (next.source.leaves.isEmpty() && afters.toSet().let { a -> tried.any { (s, b) -> a == b && s.alike(next.source) && twins(s, next.source) } }) continue
                tried += next.source to afters.toSet()
                val left = rest - next
                for (after in afters) {
                    if (left to after in seen) continue
                    if (budget-- <= 0) return false
                    if (settles(left, waiting, after, seen)) return true
                    seen += left to after
                }
            }
            return false
        }

        /** Whether [a] and [b] are of the same card, nothing else in the payment tapping or taking either. */
        private fun twins(a: Source, b: Source): Boolean = !p.totals.varies && p.snap.state.obj(a.id)?.definition == p.snap.state.obj(b.id)?.definition &&
            p.totals.after(p.totals.now, a, anyLife = true).toSet() == p.totals.after(p.totals.now, b, anyLife = true).toSet() &&
            chosen.none { c -> c.source.id != a.id && a.id in c.source.leaves + c.source.taps || c.source.id != b.id && b.id in c.source.leaves + c.source.taps }

        /** Whether [payers], all the mana there is and comes, are as many as the cost and [funded] themselves take, and of the colours the cost asks: where they aren't, no order of [funded] pays ([fund]),
         * which is seen here without trying each. */
        private fun enough(payers: List<Payer>, funded: List<Pick>): Boolean {
            if (payers.size < leastNeeds + funded.sumOf { f -> f.source.ownCost?.let { leastMana(it) } ?: 0L }) return false
            var stopped = false
            return assign(needs, usable(payers)) { stopped = true } != null || stopped
        }

        /** Whether the payment works from here: [there] is what can pay once the mana [next] costs itself has been paid, [next] adds its mana, and [later] are still to be activated ([fund]). */
        fun works(there: List<Payer>, next: Pick, later: List<Pick>): Boolean {
            val strained = strained(later + next)
            val (funded, free) = later.partition { it.source.ownCost != null || strained && it.source.changesLife }
            val (held, now) = free.partition { it.source.leaves.isNotEmpty() }
            return (if (strained) p.totals.after(p.totals.now, next.source) else listOf(null)).any { after ->
                fund(there + payersOf(next) + now.flatMap { payersOf(it) }, funded, held, mutableListOf(), after)
            }
        }

        /** Whether [a] has to come after [b]: its cost takes away what [b] is or taps, which must still be there for [b] (CR 601.2g); not one whose own mana [a] may pay as it is activated
         * already ([Source.needsItself]). */
        private fun waits(a: Pick, b: Pick): Boolean = a !== b && a.source.leaves.any { (it == b.source.id && (b.source.ownCost == null || b.source.needsItself)) || it in b.source.taps }

        private fun usable(payers: List<Payer>) = payers.filter { a -> a.unit == null || p.spending.takes(a.unit) }

        /** Whether [rest] can each be paid in some order from [payers] and what they add, the needs then covered. [held]: those with no mana in their cost that take something away, each adding
         * its mana once nothing still to come needs what it takes ([waits]). ogw fix 9: [life]: what there is for those that cost life or deal damage, all of them in [rest], where their order
         * decides ([strained]); ogw fix 10: and those that gain life. */
        private fun fund(payers: List<Payer>, rest: List<Pick>, held: List<Pick>, spent: MutableList<ManaUse>, life: LifeTotals.Life? = null): Boolean {
            val now = held.filter { h -> (rest + held).none { waits(h, it) } }
            if (now.isNotEmpty()) return fund(payers + now.flatMap { payersOf(it) }, rest, held.filter { it !in now }, spent, life)
            // ogw fix 11: none left that costs mana: all that is still to come pays the cost, if there is life for it in some order
            if (rest.none { it.source.ownCost != null }) {
                val used = assign(needs, usable(payers + (rest + held).flatMap { payersOf(it) })) { p.cantTell = true } ?: return false
                if (!settles(rest, held, life)) return false
                spent += used.map { it.use }.filter { it is ManaUse.Pool || it is ManaUse.Special }
                return true
            }
            // ogw fix 10: one that takes nothing anything else needs and leaves no less life can go at once: every order without it first is as good with it first
            if (life != null && !p.totals.varies) rest.firstNotNullOfOrNull { free ->
                p.totals.after(life, free.source).takeIf { free.source.ownCost == null && free.source.leaves.isEmpty() }?.singleOrNull()
                    ?.takeIf { it.board === life.board && it.total >= life.total }?.let { free to it }
            }?.let { (free, after) -> return fund(payers + payersOf(free), rest - free, held, spent, after) }
            val tried = mutableListOf<Pick>()
            for (next in rest) {
                if (next.source.leaves.isNotEmpty() && (rest + held).any { waits(next, it) }) continue
                // The same ability used for the same mana: what comes of it here has been tried
                if (tried.any { it.repeats(next) }) continue
                tried += next
                val afters = if (life == null) listOf(null) else p.totals.after(life, next.source)
                if (afters.isEmpty()) continue
                val later = rest - next
                for (way in if (next.source.ownCost == null) listOf(emptyList()) else waysToPay(next.source.ownCost, p.spendings.own(next.source), payers, p.spendings, later.map { it.source }) { p.cantTell = true }) {
                    val mark = spent.size
                    spent += way.map { payers[it].use }.filter { it is ManaUse.Pool }
                    if (afters.any { fund(payers.filterIndexed { i, _ -> i !in way } + payersOf(next), later, held, spent, it) }) return true
                    while (spent.size > mark) spent.removeAt(spent.lastIndex)
                    if (budget-- <= 0) return false
                }
            }
            return false
        }
    }

    // ogw chunk 01
    /** The different ways to pay the [own] cost of a mana ability, which takes mana as [spending] says, from [mana] (its indices): one of each kind, mana
     * that the cost of the payment and the own costs of the [later] abilities ([spendings]) take alike too; what they don't take first. */
    private fun waysToPay(own: ManaCost, spending: Spending, mana: List<Payer>, spendings: Spendings, later: List<Source>, stopped: () -> Unit): List<List<Int>> {
        val others = (later.map { spendings.own(it) } + spendings.cost).distinct().filter { it !== spending }
        val taken = mana.indices.filter { i -> mana[i].unit.let { it != null && spending.takes(it) } }
        val open = if (others.isEmpty()) taken else taken.sortedBy { i -> others.count { it.takes(mana[i].unit!!) } }
        val payers = open.map { i -> mana[i].let { m -> if (spending === spendings.cost) m else spending.payer(m.unit!!, m.use) } }
        val ways = assignments(needs(own), payers, stopped = stopped) { a ->
            if (others.isEmpty()) kindOf(a) else kindOf(a) to others.map { o -> if (o.takes(a.unit!!)) o.payer(a.unit, a.use).colors else null }
        }
        return ways.map { way -> way.map { open[it] } }
    }

    /** What tells one payer from another for a single cost. */
    private fun kindOf(payer: Payer): Any = Triple(payer.colors, payer.snow, payer.unit?.notForGeneric == true)

    /**
     * The different ways [payers] (by index) can cover [needs] by what they are ([kind]: one of each for a need), at most [limit]: what a mana
     * ability's own cost could be paid with, for a search or a payment to choose what leaves the rest payable. [stopped]: told when the limit
     * left ways untried, so a search that found nothing proves nothing.
     */
    fun assignments(needs: List<Need>, payers: List<Payer>, limit: Int = 24, stopped: (() -> Unit)? = null, kind: (Payer) -> Any = { kindOf(it) }): List<List<Int>> {
        val known = mutableMapOf<Any, Int>()
        val kinds = payers.map { p -> known.getOrPut(kind(p)) { known.size } }
        val found = LinkedHashMap<List<Int>, List<Int>>()
        val used = BooleanArray(payers.size)
        val picked = mutableListOf<Int>()
        fun go(i: Int) {
            if (found.size >= limit) { stopped?.invoke(); return }
            if (i == needs.size) {
                found.getOrPut(picked.map { kinds[it] }.sorted()) { picked.toList() }
                return
            }
            for (alternative in needs[i].alternatives) {
                fun pick(k: Int) {
                    if (k == alternative.size) return go(i + 1)
                    val tried = mutableSetOf<Int>()
                    for (j in payers.indices) {
                        if (used[j] || !alternative[k](payers[j]) || !tried.add(kinds[j])) continue
                        used[j] = true; picked += j
                        pick(k + 1)
                        used[j] = false; picked.removeAt(picked.lastIndex)
                    }
                }
                pick(0)
            }
        }
        go(0)
        return found.values.toList()
    }

    /** What the mana of a payment is for in the end: [needs], paid by the mana [spending] takes as the board is in [snap] and by [others], the payment's other ways to pay (convoke, CR 702.51a). */
    class Goal(val snap: Snapshot, val needs: List<Need>, val spending: Spending, val others: List<Payer> = emptyList(),
        // ogw fix 11
        /** The life it takes once the mana is there: [symbolLife] for symbols, then [life], the other parts of the cost ([Reserved.life]). */
        val symbolLife: Int = 0, val life: List<LifeAmount> = emptyList())

    /** The mana a mana ability's own cost spends ([pool], indices of the player's pool), and whether the rest of the payment is then known to work; [alive]: and to leave the payer with
     * life, where the order decides it. */
    class Spent(val pool: List<Int>, val goesOn: Boolean, val alive: Boolean = true)

    /**
     * The mana that [next], the mana ability of a payment activated next, spends on its [own] cost, which takes mana as [spending] says: of the ways to pay that the first after which the payment works,
     * that is, when [next] has added its mana, [later], the abilities still to be activated, can each be paid in some order and what is left covers [goal] (CR 601.2g-h). When none is found, or when one of
     * them can't be read, the first way, not known to go on: then another had better go first. Null when nothing pays it. [funds]: the pool mana the payment may spend. [asWas]: the board
     * before the payment, where the source of one activated already is read when it has gone for mana since ([Source.needsItself]).
     */
    fun spendFor(player: PlayerId, next: ManaUse.Ability, own: ManaCost, spending: Spending, later: List<ManaUse.Ability>, funds: List<Int>, asWas: Snapshot, goal: () -> Goal): Spent? {
        val open = spending.pool(funds)
        val needs = needs(own)
        // No more mana than it takes: nothing to choose
        if (later.isEmpty() && open.size <= needs.size) return if (assign(needs, open) == null) null else Spent(open.map { (it.use as ManaUse.Pool).index }, goesOn = true)
        if (assign(needs, open) == null) return null
        val goal = goal()
        val pool = goal.snap.state.player(player).manaPool
        val mana = funds.map { i -> goal.spending.payer(pool[i], ManaUse.Pool(i)) }
        val read = (listOf(next) + later).map { use -> picksOf(goal.snap, player, use).ifEmpty { picksOf(asWas, player, use) } }
        val spendings = Spendings(goal.snap, player, goal.spending, limited = funds.any { isLimited(pool[it]) } || read.flatten().any { makesLimited(it.source) })
        val ways = waysToPay(own, spending, mana, spendings, read.drop(1).mapNotNull { it.firstOrNull()?.source }.filter { it.ownCost != null }) {}
        // What a use leaves open (the colour a triggered mana ability asks as it resolves) may turn out any way
        var each: List<List<Pick>> = listOf(emptyList())
        read.forEach { picks -> each = each.flatMap { e -> picks.map { e + it } }.take(MAX_OPEN) }
        val search = PaymentSearch(goal.snap, player, ManaCost(emptyList()), goal.spending, emptyList(), canSpendMana = false, Reserved.NONE, emptyList(), emptyList(), known = spendings)
        fun working(keepAlive: Boolean) = ways.firstOrNull { way ->
            val left = mana.filterIndexed { i, _ -> i !in way } + goal.others
            each.any { Search(search, goal.needs, emptyList(), emptyList(), emptyList(), goal.symbolLife, keepAlive, costLife = goal.life).works(left, it.first(), it.drop(1)) }
        }
        // ogw fix 11: an order that leaves them alive before one that doesn't
        val matters = read.any { of -> of.any { search.totals.lossChanged && it.source.changesLife || it.source.reads != null || search.totals.hitsChanged(it.source) } }
        val alive = if (matters) working(keepAlive = true) else null
        val best = alive ?: working(keepAlive = false)
        return ways.firstOrNull()?.let { first -> Spent((best ?: first).map { funds[it] }, goesOn = best != null, alive = !matters || alive != null) }
    }

    // ogw fix 10
    /** Whether the order of [uses] may decide whether [player] has the life for each that costs some (CR 119.4, 601.2g), or ogw fix 11 how much they have in the end, read as the board is in
     * [snap]. */
    fun lifeDecides(snap: Snapshot, player: PlayerId, uses: List<ManaUse.Ability>): Boolean {
        // ogw fix 13: of one whose triggered mana abilities depend on the mana it makes, as it is used
        val read = uses.mapNotNull { use -> sourcesFor(snap, player, use).let { of -> if (of.size < 2) of.firstOrNull() else picksOf(snap, player, use).map { it.source }.ifEmpty { of }.maxByOrNull { it.damage } } }
        if (read.none { of -> of.paysLife || of.does.any { it is LifeStep.Damage } }) return false
        val totals = LifeTotals(snap, player)
        return read.any { it.reads != null || totals.hitsChanged(it) } ||
            read.any { it.life > 0 } && (read.sumOf { it.life.toLong() + it.damage } > snap.state.player(player).life || totals.lossChanged)
    }

    // ogw fix 12
    /** Whether [player] has the life for each of [costs], paid one after the other from the life they have now (CR 119.4, 601.2h). */
    fun lifePays(snap: Snapshot, player: PlayerId, costs: List<LifeAmount>): Boolean =
        costs.isEmpty() || LifeTotals(snap, player).let { it.pays(it.now, costs) }

    /** The activations the payer's use [asked] may turn out to be, as the board is now: one when it says all it chooses, one for each answer it leaves open
     * for its triggered mana abilities (CR 605.4a); none when it can't be told. */
    private fun picksOf(snap: Snapshot, player: PlayerId, asked: ManaUse.Ability): List<Pick> = sourcesFor(snap, player, asked).flatMap { s ->
        val read = picks(s).filter { p -> use(p).let { u -> u.answers == asked.answers && (u.color == asked.color || s.yields.none { it.choice }) } }
        if (asked.triggered.isEmpty()) return@flatMap read
        // jou chunk 03: the colours of a combination in another order, or only some of what is chosen said so far
        read.filter { it.triggered == asked.triggered }.ifEmpty { read.filter { p -> p.triggered.toMutableList().let { left -> asked.triggered.all { left.remove(it) } } } }
    }

    private const val SEARCH_STEPS = 3_000
    /** The steps [assign] takes before it counts whether there are payers enough of each kind. */
    private const val STEPS_BEFORE_COUNTING = 64
    /** The most ways a payment's activations may turn out that are looked at ([spendFor]). */
    private const val MAX_OPEN = 16
    /** The steps a search collecting the payments to compare may take ([KeepOpen]); past it, the plain order's payment. */
    private const val COLLECT_STEPS = 4_000
    /** The most payments compared for what they keep open ([KeepOpen]); past it, the plain order's payment. */
    private const val MAX_CANDIDATES = 48
    /** How many objects a cost's choice of one is tried with, in a search. */
    private const val MAX_OBJECTS = 8
    private val ALL_ZONES: Set<Zone> = setOf(Zone.Battlefield, Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command, Zone.Outside)
    /** The most activations of one payment a search goes to: past it, it can't tell. */
    private const val MAX_ACTIVATIONS = 200
    /** Amounts offered for an ability that announces how much it adds. */
    private const val MAX_ANNOUNCED = 8
    /** The most mana a combination's colours are worked out for one by one. */
    private const val MAX_COMBINED = 5

    /** Colours as named values, for a mana ability's colour choice. */
    fun colorChoice(color: Color): NamedValue = NamedValue.Colors(listOf(color))
}
