package arcanum.engine.combat

import arcanum.engine.state.goadedBy
import arcanum.engine.state.protector
import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Recipients
import arcanum.api.Zone
import arcanum.engine.casting.Snapshot
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Attacker
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AppliedMechanic

/**
 * Who may attack what and who may block whom (CR 508.1, 509.1): the basic requirements (untapped creatures, haste or
 * controlled since the turn began), then restrictions (can't attack or block, defender, flying, menace, "can block only",
 * protection, shadow) and requirements (must attack). Mechanics come from the view (D24), each read with its own "you"
 * and source.
 */
internal object CombatRules {
    private fun creature(snap: Snapshot, id: ObjectId) = snap.view[id]?.characteristics?.isType(CardType.Creature) == true

    private fun onBattlefield(snap: Snapshot, id: ObjectId) =
        snap.state.obj(id)?.let { it.zone == Zone.Battlefield && !it.phasedOut } == true

    private fun mechanics(snap: Snapshot, id: ObjectId): List<AppliedMechanic> = snap.view[id]?.mechanics.orEmpty()

    /** What [player] may attack: each opponent still in the game, the planeswalkers they control and the battles they
     * protect, a Siege [player] controls among them (CR 506.2, 508.1b, 310.9b). */
    fun attackTargets(snap: Snapshot, player: PlayerId): List<TargetRef> {
        val opponents = snap.state.opponents(player)
        val walkers = snap.state.battlefield.filter { id ->
            onBattlefield(snap, id) && snap.view[id]?.characteristics?.isType(CardType.Planeswalker) == true &&
                snap.board.controller(id) in opponents &&
                // cr 61, CR 310.9b: one that is a battle too can never be attacked by its protector
                !(snap.view[id]?.characteristics?.isType(CardType.Battle) == true && snap.state.obj(id)?.protector == player) &&
                // dft: "can't be attacked" (CR 508.1b)
                snap.view[id]?.has { it == Mechanic.CantBeAttacked } != true
        }
        val battles = snap.state.battlefield.filter { id ->
            onBattlefield(snap, id) && snap.view[id]?.characteristics?.isType(CardType.Battle) == true &&
                snap.state.obj(id)?.protector in opponents && id !in walkers &&
                snap.view[id]?.has { it == Mechanic.CantBeAttacked } != true
        }
        return opponents.map { TargetRef.Player(it) } + walkers.map { TargetRef.Object(it) } + battles.map { TargetRef.Object(it) }
    }

    /** The defending player of an attack on [target] (CR 506.2, 310.9d). */
    fun defenderOf(snap: Snapshot, target: TargetRef): PlayerId? = Battles.defender(snap.state, snap.board, target)

    // reaudit cr 01
    /** The defending player for [attack]: the one defending against it as it began attacking a planeswalker or battle, also after that
     * was removed from combat (CR 506.4c, 802.2a), else the player it attacks. */
    fun defenderOf(snap: Snapshot, attack: Attacker): PlayerId? = attack.defender ?: defenderOf(snap, attack.target)

    /** Why a creature can't attack or block what it is declared to: the reasons a refusal names, else [Otherwise]. */
    private sealed interface Unable {
        /** CR 508.1a, 509.1a. */
        data object Tapped : Unable
        /** CR 302.6: without haste, and its controller hasn't controlled it since their turn began. */
        data object NewThisTurn : Unable
        /** CR 702.3b. */
        data object HasDefender : Unable
        /** CR 702.9b: the attacker flies, the blocker has neither flying nor reach. */
        data object AttackerFlies : Unable
        data object Otherwise : Unable
    }

    /** CR 508.1a, c: [id] could attack [target] (any target when null): an untapped creature [player] controls, not
     * summoning sick unless it has haste (CR 302.6), not restricted (defender, "can't attack"). */
    fun canAttack(snap: Snapshot, player: PlayerId, id: ObjectId, target: TargetRef?): Boolean = unableToAttack(snap, player, id, target) == null

    /** Why [id] couldn't attack [target] ([canAttack]); null when it could. */
    private fun unableToAttack(snap: Snapshot, player: PlayerId, id: ObjectId, target: TargetRef?): Unable? {
        val o = snap.state.obj(id) ?: return Unable.Otherwise
        val view = snap.view[id]
        if (view == null || !onBattlefield(snap, id) || !creature(snap, id) || snap.board.controller(id) != player) return Unable.Otherwise
        if (o.tapped) return Unable.Tapped
        if (view.characteristics?.isType(CardType.Battle) == true) return Unable.Otherwise
        // cr 62: it was put onto the battlefield attacking already (CR 508.4)
        if (!snap.state.attackersDeclared && snap.state.combat?.attackers.orEmpty().any { it.id == id }) return Unable.Otherwise
        if (view.summoningSick && !view.has { it == Mechanic.IgnoresSummoningSickness }) return Unable.NewThisTurn
        if (target != null && target !in attackTargets(snap, player)) return Unable.Otherwise
        val despiteDefender = view.has { it == Mechanic.CanAttackDespiteDefender }
        if (!despiteDefender && view.has { it is Mechanic.CantAttack && it.fromDefender }) return Unable.HasDefender
        val restricted = mechanics(snap, id).any { applied ->
            val m = applied.mechanic as? Mechanic.CantAttack ?: return@any false
            when {
                m.fromDefender -> false
                m.target == null -> true
                target == null -> false
                else -> target in recipients(snap, applied, id, m.target!!)
            }
        }
        return if (restricted) Unable.Otherwise else null
    }

    private fun recipients(snap: Snapshot, applied: AppliedMechanic, id: ObjectId?, r: Recipients): List<TargetRef> {
        val e = snap.evaluator(applied.controller, self = applied.source ?: id, names = applied.names).let { it.with(it.ctx.copy(affected = id)) }
        return r.objects?.let { e.objects(it).map { o -> TargetRef.Object(o) } }.orEmpty() +
            r.players?.let { e.players(it).map { p -> TargetRef.Player(p) } }.orEmpty()
    }

    /** CR 702.154a, c, d: each attacker enlists at most one creature per enlist ability it has; each creature enlisted is an
     * untapped creature [player] controls, chosen to attack by nobody, with haste or under their control since the turn began, and
     * enlisted only once (it is tapped as the cost, CR 508.1g). */
    private fun enlistProblem(snap: Snapshot, player: PlayerId, attacks: List<Attack>): String? {
        val all = attacks.flatMap { it.enlisted }
        if (all.isEmpty()) return null
        if (all.distinct().size != all.size) return "A creature is enlisted only once"
        val attackers = attacks.map { it.attacker }.toSet()
        attacks.filter { it.enlisted.isNotEmpty() }.forEach { a ->
            val instances = snap.view[a.attacker]?.characteristics?.abilities.orEmpty().count { it.ability == arcanum.api.Keyword.Enlist }
            if (a.enlisted.size > instances) return "${a.attacker} can enlist only ${creatures(instances)}"
            a.enlisted.forEach { id ->
                val o = snap.state.obj(id) ?: return "$id isn't on the battlefield"
                val view = snap.view[id]
                val ok = id !in attackers && onBattlefield(snap, id) && creature(snap, id) && !o.tapped && snap.board.controller(id) == player &&
                    view != null && (!view.summoningSick || view.has { it == Mechanic.IgnoresSummoningSickness })
                if (!ok) return "${a.attacker} can't enlist $id"
            }
        }
        return null
    }

    /** Why [attacks] isn't a legal declaration for [player], or null (CR 508.1a–d): it breaks a restriction, or obeys
     * fewer requirements than a declaration that breaks none could (CR 508.1d). One plain sentence without its period, objects
     * and targets by their ids. */
    fun illegalAttack(
        snap: Snapshot, player: PlayerId, attacks: List<Attack>, required: RequiredAttack = requiredAttack(snap, player),
    ): String? {
        attackRestriction(snap, player, attacks)?.let { return it }
        val requirements = required.requirements
        if (requirements.count { it.obeyedBy(attacks) } >= requirements.count { it.obeyedBy(required.least) }) return null
        // Said of a requirement that a legal declaration obeys and this one doesn't, so doing what it says helps
        val missed = requirements.first { !it.obeyedBy(attacks) && it.obeyedBy(required.least) }
        val whom = missed.targets?.filter { t ->
            if (missed.creature != null) canAttack(snap, player, missed.creature, t) else snap.state.battlefield.any { canAttack(snap, player, it, t) }
        }
        // xln: a requirement on the player (Trove of Temptation) names no creature
        return "${missed.creature ?: "At least one creature"} must attack${whom?.joinToString(" or ", " ").orEmpty()} if able"
    }

    private fun creatures(count: Int) = if (count == 1) "one creature" else "$count creatures"

    /** CR 508.1c: [id] can attack only with another creature ("can't attack alone"). */
    fun cantAttackAlone(snap: Snapshot, id: ObjectId): Boolean = mechanics(snap, id).any { it.mechanic == Mechanic.CantAttackAlone }

    /** CR 509.1b: [id] can block only with another creature ("can't block alone"). */
    private fun cantBlockAlone(snap: Snapshot, id: ObjectId): Boolean = mechanics(snap, id).any { it.mechanic == Mechanic.CantBlockAlone }

    /** The [requirements] on a declaration of attackers and the [least] one that obeys as many of them as any legal one can (CR 508.1d), empty
     * when there are none: worked out once for all the declarations tried on one board. */
    class RequiredAttack(val requirements: List<AttackRequirement>, val least: List<Attack>)

    /** What [player] must attack with (CR 508.1d). Its [RequiredAttack.least]: creatures that must attack, each attacking what obeys the
     * most of its requirements, and only the other creatures the requirements need (one attacking what a requirement on the player
     * names, company for one that can't attack alone). */
    fun requiredAttack(snap: Snapshot, player: PlayerId): RequiredAttack =
        attackRequirements(snap, player).let { RequiredAttack(it, if (it.isEmpty()) emptyList() else mostObeyedAttack(snap, player, it)) }

    /** CR 508.1a–c: the restrictions; adding attackers never mends a broken one, except "can't attack alone", checked only
     * on a [whole] declaration (one being built may still get company). */
    private fun attackRestriction(snap: Snapshot, player: PlayerId, attacks: List<Attack>, whole: Boolean = true): String? {
        if (attacks.map { it.attacker }.distinct().size != attacks.size) return "A creature attacks only once"
        attacks.forEach { a ->
            when (unableToAttack(snap, player, a.attacker, a.target)) {
                null -> Unit
                Unable.Tapped -> return "${a.attacker} is tapped"
                Unable.NewThisTurn -> return "${a.attacker} came under your control this turn"
                Unable.HasDefender -> return "${a.attacker} has defender"
                else -> return "${a.attacker} can't attack ${a.target} now"
            }
        }
        enlistProblem(snap, player, attacks)?.let { return it }
        // CR 508.1g: only the attacker's own "as it attacks" costs, each once
        attacks.forEach { a ->
            if (a.paying.distinct().size != a.paying.size) return "An optional cost to attack is paid once"
            val offered = optionalAttackCosts(snap, a.attacker).mapNotNull { it.origin }
            if (a.paying.any { it !in offered }) return "${a.attacker} has no optional cost to attack"
        }
        // CR 508.1c: "can't attack alone"
        if (whole) attacks.singleOrNull()?.let { a ->
            if (cantAttackAlone(snap, a.attacker)) return "${a.attacker} can't attack alone"
        }
        // dgm: CR 508.1c: "can only attack alone"
        if (attacks.size > 1) attacks.firstOrNull { a -> mechanics(snap, a.attacker).any { it.mechanic == Mechanic.CanOnlyAttackAlone } }?.let { a ->
            return "${a.attacker} can only attack alone"
        }
        // CR 508.1c: "no more than N creatures can attack": counted per effect among the creatures it restricts
        attacks.flatMap { a -> mechanics(snap, a.attacker).filter { it.mechanic is Mechanic.MaximumAttackers }.map { it to a } }
            .groupBy({ (applied, _) -> Triple(applied.source, applied.origin, applied.effect) }, { (applied, a) -> applied to a })
            .forEach { (_, list) ->
                val m = list.first().first.mechanic as Mechanic.MaximumAttackers
                val counted = list.filter { (applied, a) -> m.target == null || a.target in recipients(snap, applied, a.attacker, m.target!!) }
                if (counted.size > m.count) return "Only ${creatures(m.count)} can attack" +
                    if (m.target == null) "" else counted.map { (_, a) -> a.target }.distinct().joinToString(" or ", " ")
            }
        return null
    }

    /** The "as this creature attacks" optional costs [id] has (CR 508.1g, 701.43d): its [Mechanic.AsAttacks] with an origin. */
    fun optionalAttackCosts(snap: Snapshot, id: ObjectId): List<AppliedMechanic> =
        mechanics(snap, id).filter { it.mechanic is Mechanic.AsAttacks && it.origin != null }

    /** [m]'s cost parts with X and repetitions of mana worked out (the mana fixed, CR 508.1h "locked in"). */
    fun fixed(snap: Snapshot, applied: AppliedMechanic, creature: ObjectId, cost: arcanum.api.Cost): arcanum.api.Cost {
        val e = snap.evaluator(applied.controller, self = applied.source ?: creature, names = applied.names).let { it.with(it.ctx.copy(affected = creature)) }
        return arcanum.api.Cost(cost.parts.flatMap { part ->
            if (part !is arcanum.api.CostPart.Mana) return@flatMap listOf(part)
            val mana = part.x?.let { arcanum.engine.mana.Mana.withX(part.cost, mapOf('X' to e.value(it))) } ?: part.cost
            List(part.times?.let { e.value(it) } ?: 1) { arcanum.api.CostPart.Mana(mana) }
        })
    }

    /**
     * rtr chunk 07: the costs to attack with [attacks] (CR 508.1h): each "can't attack … unless their controller pays" that
     * applies to an attacker and what it attacks ([Mechanic.AttackCost]), and each optional "as it attacks" cost chosen for it
     * ([arcanum.engine.input.Attack.paying], [Mechanic.AsAttacks], CR 508.1g).
     */
    fun attackCosts(snap: Snapshot, attacks: List<Attack>): List<CombatCost> = attacks.flatMap { a ->
        mechanics(snap, a.attacker).mapNotNull { applied ->
            when (val m = applied.mechanic) {
                is Mechanic.AttackCost -> if (m.target != null && a.target !in recipients(snap, applied, a.attacker, m.target!!)) null
                    else CombatCost(a.attacker, applied, fixed(snap, applied, a.attacker, m.cost))
                is Mechanic.AsAttacks -> if (applied.origin == null || applied.origin !in a.paying) null
                    else CombatCost(a.attacker, applied, fixed(snap, applied, a.attacker, m.cost))
                else -> null
            }
        }
    }

    /** CR 509.1d: the costs to block with [blocks]: each "can't block … unless their controller pays" ([Mechanic.BlockCost]) that
     * applies to a blocker, once for the creature however many attackers it blocks (reaudit cr 09: the chosen creature's cost to block,
     * CR 509.1d, as it blocks once, 509.3a); one for some attackers only ([Mechanic.BlockCost.attackers]) when it blocks any of them. */
    fun blockCosts(snap: Snapshot, blocks: List<Block>): List<CombatCost> = blocks.groupBy { it.blocker }.flatMap { (blocker, bs) ->
        mechanics(snap, blocker).mapNotNull { applied ->
            val m = applied.mechanic as? Mechanic.BlockCost ?: return@mapNotNull null
            val e = snap.evaluator(applied.controller, self = applied.source ?: blocker, names = applied.names).let { it.with(it.ctx.copy(affected = blocker)) }
            if (m.attackers != null && bs.none { e.matches(m.attackers!!, it.attacker) }) null
            else CombatCost(blocker, applied, fixed(snap, applied, blocker, m.cost))
        }
    }

    /** The mana of [costs] as one total (CR 508.1h, 509.1d); null when no mana is asked. */
    fun manaOf(costs: List<CombatCost>): arcanum.api.ManaCost? =
        arcanum.api.ManaCost(costs.flatMap { c -> c.cost.parts.filterIsInstance<arcanum.api.CostPart.Mana>().flatMap { it.cost.symbols } })
            .takeIf { arcanum.engine.mana.Mana.needs(it).isNotEmpty() }

    /** The life [costs] ask [player] to pay. */
    fun lifeOf(snap: Snapshot, player: PlayerId, costs: List<CombatCost>): List<arcanum.engine.mana.LifeAmount> = costs.flatMap { c ->
        val e = snap.evaluator(player, self = c.creature, names = c.names)
        c.cost.parts.filterIsInstance<arcanum.api.CostPart.PayLife>().map { arcanum.engine.mana.LifeAmount.of(snap.state, player, e, it.amount) }
    }

    /** The total mana cost to attack with [attacks] (CR 508.1h), or null. */
    fun attackCost(snap: Snapshot, attacks: List<Attack>): arcanum.api.ManaCost? = manaOf(attackCosts(snap, attacks))

    /** rtr chunk 07: whether [player] could pay the costs to attack with [attacks] (CR 508.1d: a declaration needing a cost they
     * don't pay isn't made). */
    fun canPayToAttack(snap: Snapshot, player: PlayerId, attacks: List<Attack>): Boolean {
        val costs = attackCosts(snap, attacks)
        return costs.isEmpty() || canPay(tappedForAttack(snap, attacks), player, costs)
    }

    /** The creatures declaring [attacks] taps before the costs to attack are paid: each attacker without vigilance (CR 508.1f)
     * and each creature enlisted (CR 702.154a, 508.1g: tapped as a cost, so it can't also pay another one). */
    fun tappedByAttack(snap: Snapshot, attacks: List<Attack>): List<ObjectId> =
        attacks.filter { a -> snap.view[a.attacker]?.has { it == Mechanic.AttacksWithoutTapping } != true }.map { it.attacker } +
            attacks.flatMap { it.enlisted }

    /** CR 508.1f, i, j: [snap] as the costs to attack with [attacks] are paid, the creatures [tappedByAttack] tapped: a tapped
     * attacker is no mana source for them (a mana creature can't pay its own cost to attack). */
    private fun tappedForAttack(snap: Snapshot, attacks: List<Attack>): Snapshot {
        val tapping = tappedByAttack(snap, attacks).filter { snap.state.obj(it)?.tapped == false }
        if (tapping.isEmpty()) return snap
        val s = snap.state.deepCopy()
        tapping.forEach { id -> s._objects[id] = s.objOrThrow(id).copy(tapped = true) }
        return Snapshot(s)
    }

    /** CR 509.1d: whether [player] could pay the costs to block with [blocks]. */
    fun canPayToBlock(snap: Snapshot, player: PlayerId, blocks: List<Block>): Boolean = canPay(snap, player, blockCosts(snap, blocks))

    /** Whether [player] could pay all of [costs]: the mana as one payment, and each other part (objects to choose, life);
     * parts that take no resource (exert, CR 701.43b) always can. CR 508.1j "Partial payments are not allowed": an object
     * sacrificed, tapped, discarded, exiled or returned pays one such part only, so those parts together need distinct
     * objects (one land doesn't pay two "sacrifice a land"). */
    private fun canPay(snap: Snapshot, player: PlayerId, costs: List<CombatCost>): Boolean {
        if (costs.isEmpty()) return true
        // ogw fix 10: the mana abilities that pay the mana come before the life, which what they gain may pay too (CR 119.4, 508.1i, j)
        val mana = manaOf(costs)
        if (mana != null && !arcanum.engine.mana.Mana.mayPay(snap, player, mana, null, reserved = arcanum.engine.mana.Mana.Reserved(life = lifeOf(snap, player, costs)))) return false
        // ogw fix 12: each with the life the ones before leave (CR 119.4)
        if (mana == null && !arcanum.engine.mana.Mana.lifePays(snap, player, lifeOf(snap, player, costs))) return false
        // Each object a using-up part takes, as one slot with its options
        val slots = mutableListOf<List<ObjectId>>()
        val each = costs.all { c ->
            val e = snap.evaluator(player, self = c.creature, names = c.names)
            c.cost.parts.all { part ->
                when (part) {
                    is arcanum.api.CostPart.Mana -> true
                    is arcanum.api.CostPart.PayLife -> true
                    arcanum.api.CostPart.TapSelf -> snap.state.obj(c.creature)?.tapped == false
                    arcanum.api.CostPart.UntapSelf -> snap.state.obj(c.creature)?.tapped == true && !arcanum.engine.casting.Costs.cantUntap(snap, c.creature)
                    else -> arcanum.engine.casting.Costs.objectChoice(snap, player, null, part, e, c.creature.takeIf { arcanum.api.CostPart.TapSelf in c.cost.parts },
                        castOrActivate = false /* znr chunk 07b: an attack or block cost, CR 508.1h */, causedBy = c.ability.controller)?.let { choice ->
                        if (usesUp(part)) repeat(choice.min) { slots += choice.options }
                        choice.options.size >= choice.min
                    } ?: true
                }
            }
        }
        return each && distinctObjects(slots)
    }

    /** Whether paying [part] uses its chosen objects up, so no other part can choose them. */
    private fun usesUp(part: arcanum.api.CostPart): Boolean = part is arcanum.api.CostPart.Sacrifice || part is arcanum.api.CostPart.TapObjects ||
        part is arcanum.api.CostPart.Discard || part is arcanum.api.CostPart.Exile || part is arcanum.api.CostPart.PutOnBottomOfLibrary || part is arcanum.api.CostPart.PutIntoGraveyard ||
        part is arcanum.api.CostPart.ReturnToHand

    /** Whether each of [slots] can take a different object among its options (a bipartite matching, augmenting paths). */
    private fun distinctObjects(slots: List<List<ObjectId>>): Boolean {
        if (slots.size < 2) return true
        val holder = mutableMapOf<ObjectId, Int>()
        fun place(slot: Int, seen: MutableSet<ObjectId>): Boolean = slots[slot].any { id ->
            seen.add(id) && (holder[id]?.let { place(it, seen) } ?: true).also { ok -> if (ok) holder[id] = slot }
        }
        return slots.indices.all { place(it, mutableSetOf()) }
    }

    /** One requirement (CR 508.1d): [creature] attacks, anything when [targets] is null; with no [creature] (xln: one on the
     * player, "must attack … with at least one creature"), any creature attacking one of [targets] obeys it. */
    class AttackRequirement(val creature: ObjectId?, val targets: List<TargetRef>?) {
        fun obeyedBy(target: TargetRef) = targets == null || target in targets
        fun obeyedBy(attacks: List<Attack>) = attacks.any { (creature == null || it.attacker == creature) && obeyedBy(it.target) }
    }

    /** Each "attacks (…) each combat if able" on a creature [player] controls that could attack, and each goad on it:
     * it attacks, and attacks a player other than the goading player (CR 701.15b, c). */
    private fun attackRequirements(snap: Snapshot, player: PlayerId): List<AttackRequirement> =
        snap.state.battlefield.filter { id ->
            (mechanics(snap, id).any { it.mechanic is Mechanic.MustAttack } || snap.state.obj(id)?.goadedBy?.isNotEmpty() == true) &&
                canAttack(snap, player, id, null)
        }.flatMap { id ->
            mechanics(snap, id).mapNotNull { applied ->
                val m = applied.mechanic as? Mechanic.MustAttack ?: return@mapNotNull null
                // khm: "attack a player other than you if able": only an attack on another player meets it (CR 508.1d)
                m.playerOtherThan?.let { excluded ->
                    val not = recipients(snap, applied, id, Recipients(players = excluded))
                    return@mapNotNull AttackRequirement(id, snap.state.players.filter { !it.lost && it.id != player }.map { TargetRef.Player(it.id) }.filter { it !in not })
                }
                AttackRequirement(id, m.target?.let { recipients(snap, applied, id, it) })
            } + snap.state.obj(id)!!.goadedBy.flatMap { goader ->
                val others = snap.state.players.filter { !it.lost && it.id != goader && it.id != player }.map { TargetRef.Player(it.id) }
                listOf(AttackRequirement(id, null), AttackRequirement(id, others))
            }
        } + playerRequirements(snap, player)

    /** xln: each "must attack [target] with at least one creature each combat if able" on [player] (Trove of Temptation, "you"
     * being its controller) that a creature [player] controls could obey: any of them attacking one of its targets does (CR 508.1d). */
    private fun playerRequirements(snap: Snapshot, player: PlayerId): List<AttackRequirement> =
        snap.view.players[player]?.mechanics.orEmpty().mapNotNull { applied ->
            val m = applied.mechanic as? Mechanic.MustAttackWithACreature ?: return@mapNotNull null
            val targets = recipients(snap, applied, null, m.target).distinct()
            AttackRequirement(null, targets).takeIf { snap.state.battlefield.any { id -> targets.any { t -> canAttack(snap, player, id, t) } } }
        }

    /** Creatures that must attack choose among what they could attack; reaudit cr 01: when one of them can't attack alone, others join
     * as its company (CR 508.1c example, 508.1d: declarations adding creatures without requirements count), as few as it needs;
     * xln: others also join to obey a requirement on the player. */
    private fun mostObeyedAttack(snap: Snapshot, player: PlayerId, requirements: List<AttackRequirement>): List<Attack> {
        val targets = attackTargets(snap, player)
        val required = requirements.mapNotNull { it.creature }.distinct()
        val onPlayer = requirements.filter { it.creature == null }
        // CR 508.1c: a creature that must attack but can't attack alone may need another attacker beside it
        val alone = required.any { cantAttackAlone(snap, it) }
        // CR 508.1d: a cost to attack needn't be paid to obey a requirement
        fun free(id: ObjectId, t: TargetRef) = canAttack(snap, player, id, t) && attackCosts(snap, listOf(Attack(id, t))).isEmpty()
        val helpers = if (onPlayer.isEmpty() && !alone) emptyList() else snap.state.battlefield.filter { it !in required }
        val choices = required.map { id ->
            targets.filter { free(id, it) }.map { t -> Attack(id, t) to requirements.count { it.creature == id && it.obeyedBy(t) } }
        } + helpers.map { id ->
            targets.filter { t -> free(id, t) && (alone || onPlayer.any { it.obeyedBy(t) }) }.map { t -> Attack(id, t) to 0 }
        }.filter { it.isNotEmpty() }
        val best = mostObeyed(choices, { attackRestriction(snap, player, it, whole = false) == null }, { attackRestriction(snap, player, it) == null },
            shared = { d -> onPlayer.count { it.obeyedBy(d) } }, sharedMost = onPlayer.size)
        // Only the attacks the requirements need: one left out keeps the declaration legal and obeying as many (company no longer needed, a
        // creature whose own requirement nothing it could attack obeys)
        fun obeyed(d: List<Attack>) = requirements.count { it.obeyedBy(d) }
        var least = best
        best.forEach { a ->
            val without = least - a
            if (attackRestriction(snap, player, without) == null && obeyed(without) == obeyed(least)) least = without
        }
        return least
    }

    /** Declarations searched for the most requirements before taking the best found (a guard against huge boards). */
    private const val SEARCH_BUDGET = 20_000

    /**
     * A legal declaration that obeys as many requirements as any can (CR 508.1d): each creature takes one of
     * its [choices] (with the requirements that choice obeys) or none; [partial] refuses a declaration no addition could
     * make legal, [whole] checks a complete one. [shared] counts the requirements any creature may obey (xln: one on the
     * player), obeyed once however many do, at most [sharedMost]. Branches that can't beat the best so far are cut.
     */
    private fun <T> mostObeyed(
        choices: List<List<Pair<T, Int>>>, partial: (List<T>) -> Boolean, whole: (List<T>) -> Boolean,
        shared: (List<T>) -> Int = { 0 }, sharedMost: Int = 0,
    ): List<T> {
        val sorted = choices.map { list -> list.sortedByDescending { it.second } }
        val bound = IntArray(sorted.size + 1)
        for (i in sorted.indices.reversed()) bound[i] = bound[i + 1] + (sorted[i].maxOfOrNull { it.second } ?: 0).coerceAtLeast(0)
        var best = -1
        var bestDeclaration = emptyList<T>()
        var budget = SEARCH_BUDGET
        fun search(i: Int, declaration: List<T>, score: Int) {
            if (budget-- <= 0 || score + bound[i] + sharedMost <= best) return
            if (i == sorted.size) {
                val total = score + shared(declaration)
                if (total > best && whole(declaration)) { best = total; bestDeclaration = declaration }
                return
            }
            sorted[i].forEach { (choice, value) -> (declaration + choice).let { if (partial(it)) search(i + 1, it, score + value) } }
            search(i + 1, declaration, score)
        }
        search(0, emptyList(), 0)
        return bestDeclaration
    }

    /** Could anything [player] controls attack at all (P5: nothing to declare otherwise)? */
    fun anyAttacker(snap: Snapshot, player: PlayerId): Boolean =
        attackTargets(snap, player).isNotEmpty() && snap.state.battlefield.any { canAttack(snap, player, it, null) }

    // ---- Blocking

    /** CR 509.1a–b: [blocker] could block [attacker] for [player]: an untapped creature they control, an attacker
     * attacking them or a planeswalker they control, and no restriction on either (flying and reach, "can't be blocked
     * by", "can block only", protection, shadow). */
    fun canBlock(snap: Snapshot, player: PlayerId, blocker: ObjectId, attacker: ObjectId): Boolean = unableToBlock(snap, player, blocker, attacker) == null

    /** Why [blocker] couldn't block [attacker] ([canBlock]); null when it could. */
    private fun unableToBlock(snap: Snapshot, player: PlayerId, blocker: ObjectId, attacker: ObjectId): Unable? =
        unableOnItsOwn(snap, player, blocker, attacker)
            // bng chunk 05a, CR 509.1b: "unless all creatures defending player controls block it" and another of them can't
            ?: Unable.Otherwise.takeIf { blockedOnlyByAll(snap, attacker) && creaturesOf(snap, player).any { unableOnItsOwn(snap, player, it, attacker) != null } }

    // bng chunk 05a
    /** Whether [attacker] can't be blocked unless all creatures the player defending against it controls block it. */
    private fun blockedOnlyByAll(snap: Snapshot, attacker: ObjectId): Boolean = mechanics(snap, attacker).any { it.mechanic == Mechanic.BlockedOnlyByAllCreatures }

    /** The creatures [player] controls, tapped or not. */
    private fun creaturesOf(snap: Snapshot, player: PlayerId): List<ObjectId> =
        snap.state.battlefield.filter { onBattlefield(snap, it) && creature(snap, it) && snap.board.controller(it) == player }

    /** [unableToBlock], whatever [player]'s other creatures can do. */
    private fun unableOnItsOwn(snap: Snapshot, player: PlayerId, blocker: ObjectId, attacker: ObjectId): Unable? {
        val o = snap.state.obj(blocker) ?: return Unable.Otherwise
        if (!onBattlefield(snap, blocker) || !creature(snap, blocker) || snap.board.controller(blocker) != player) return Unable.Otherwise
        if (o.tapped) return Unable.Tapped
        // frf chunk 10h, CR 509.1c: its controller declined to pay for the block another player chose
        if (blocker in snap.state.combat?.blockCostsDeclined.orEmpty()) return Unable.Otherwise
        if (snap.view[blocker]?.characteristics?.isType(CardType.Battle) == true) return Unable.Otherwise
        val attack = snap.state.combat?.attackers?.firstOrNull { it.id == attacker } ?: return Unable.Otherwise
        if (!onBattlefield(snap, attacker)) return Unable.Otherwise
        // CR 310.9c: only a battle's protector blocks the creatures attacking it; reaudit cr 01: one whose planeswalker or battle was removed
        // from combat may still be blocked by the player defending against it (CR 506.4c, 802.2a)
        if (defenderOf(snap, attack) != player) return Unable.Otherwise
        // dtk chunk 08a: "can block Dragons as though it had reach": it blocks as it is, or exactly as if it had reach, never a mix of the two (CR 609.4)
        val asThoughReach = mechanics(snap, blocker).any { applied ->
            val m = applied.mechanic
            m is Mechanic.CanBlockAsThoughReach && snap.evaluator(applied.controller, self = applied.source ?: blocker, names = applied.names).matches(m.attackers, attacker)
        }
        fun allowed(withReach: Boolean) = !blockerRestricted(snap, blocker, attacker, withReach) && !attackerRefuses(snap, blocker, attacker, withReach)
        if (allowed(withReach = false) || asThoughReach && allowed(withReach = true)) return null
        if (blockerRestricted(snap, blocker, attacker, withReach = asThoughReach)) return Unable.Otherwise
        fun flies(id: ObjectId) = snap.view[id]?.characteristics?.hasKeyword(Keyword.Flying) == true
        val reach = asThoughReach || snap.view[blocker]?.characteristics?.hasKeyword(Keyword.Reach) == true
        return if (flies(attacker) && !flies(blocker) && !reach) Unable.AttackerFlies else Unable.Otherwise
    }

    /** Whether [blocker] matches [filter]; [withReach]: as if it had reach. */
    private fun blockerMatches(e: Evaluator, blocker: ObjectId, filter: ObjectFilter, withReach: Boolean): Boolean = when {
        !withReach -> e.matches(filter, blocker)
        filter == ObjectFilter.HasKeyword(Keyword.Reach) -> true
        filter is ObjectFilter.And -> filter.all.all { blockerMatches(e, blocker, it, true) }
        filter is ObjectFilter.Or -> filter.any.any { blockerMatches(e, blocker, it, true) }
        filter is ObjectFilter.Not -> !blockerMatches(e, blocker, filter.filter, true)
        else -> e.matches(filter, blocker)
    }

    /** Whether a restriction on [blocker] keeps it from blocking [attacker] (CR 509.1b); [withReach]: as if it had reach, when "creatures without flying or
     * reach can't block …" doesn't affect it. */
    private fun blockerRestricted(snap: Snapshot, blocker: ObjectId, attacker: ObjectId, withReach: Boolean): Boolean = mechanics(snap, blocker).any { applied ->
        val e = snap.evaluator(applied.controller, self = applied.source ?: blocker, names = applied.names)
        val refuses = when (val m = applied.mechanic) {
            is Mechanic.CantBlock -> e.matches(m.attackers, attacker)
            is Mechanic.CanBlockOnly -> !e.matches(m.attackers, attacker)
            else -> false
        }
        refuses && (!withReach || run {
            val static = applied.source?.let { snap.view[it] }?.characteristics?.abilities?.firstOrNull { it.origin == applied.origin }?.ability as? Ability.Static
            val each = ((static?.affects as? Affected.Objects)?.objects as? Objects.Each)?.filter
            each == null || blockerMatches(e, blocker, each, true)
        })
    }

    /** Whether a restriction on [attacker] keeps [blocker] from blocking it (CR 509.1b); [withReach]: as if the blocker had reach. */
    private fun attackerRefuses(snap: Snapshot, blocker: ObjectId, attacker: ObjectId, withReach: Boolean): Boolean = mechanics(snap, attacker).any { applied ->
        // "can't be blocked by creatures with greater power" given by another object compares with the attacker (Objects.Affected)
        val e = snap.evaluator(applied.controller, self = applied.source ?: attacker, names = applied.names, affected = attacker)
        when (val m = applied.mechanic) {
            Mechanic.CantBeBlocked -> true
            is Mechanic.CanBeBlockedOnlyBy -> !blockerMatches(e, blocker, m.blockers, withReach)
            is Mechanic.CantBeBlockedBy -> blockerMatches(e, blocker, m.blockers, withReach)
            // CR 702.16e: can't be blocked by creatures with the quality
            is Mechanic.Protection -> blockerMatches(e, blocker, m.from, withReach)
            else -> false
        }
    }

    /** How many creatures [blocker] can block at once (CR 509.1a); null: any number. */
    fun blockCapacity(snap: Snapshot, blocker: ObjectId): Int? {
        val ms = mechanics(snap, blocker).map { it.mechanic }
        if (ms.any { it == Mechanic.CanBlockAnyNumber }) return null
        return 1 + ms.filterIsInstance<Mechanic.CanBlockAdditional>().sumOf { it.count }
    }

    /** Why [blocks] isn't a legal declaration for [player], or null (CR 509.1a–c): it breaks a restriction, or obeys
     * fewer requirements than a declaration that breaks none could (CR 509.1c). A sentence as [illegalAttack]'s. */
    fun illegalBlock(snap: Snapshot, player: PlayerId, blocks: List<Block>): String? =
        blockRestriction(snap, player, blocks, whole = true) ?: BlockRequirements(snap, player).disobeyed(blocks)

    /**
     * Declarations of blockers [player] can make, for a host to offer (CR 509.1a–c): first the least one that obeys as many requirements as any
     * could (no blocks without requirements), then that one with each further block. Emn: with requirements, also one with each block that none of
     * those has: its creature leaves the block that obeyed a requirement to others. Without them, also one with each block of a creature that can't
     * block alone, beside another, and one for each attacker that only all of [player]'s creatures together can block (CR 509.1b).
     */
    fun blockDeclarations(snap: Snapshot, player: PlayerId): List<List<Block>> {
        val rules = BlockRequirements(snap, player)
        fun legal(d: List<Block>) = blockRestriction(snap, player, d, whole = true) == null && rules.disobeyed(d) == null
        val listed = (listOf(rules.most) + rules.possible.map { rules.most + it }).distinct().filter { legal(it) }
        val more = if (rules.none) rules.possible.filter { cantBlockAlone(snap, it.blocker) || blockedOnlyByAll(snap, it.attacker) } else rules.possible
        if (more.isEmpty()) return listed
        val offered = listed.flatten().toSet()
        return listed + more.filter { it !in offered }.mapNotNull { rules.with(it) }.distinct()
    }

    /** CR 509.1a–b: the restrictions; only "except by N or more" ([whole]) can be mended by adding blockers. */
    private fun blockRestriction(snap: Snapshot, player: PlayerId, blocks: List<Block>, whole: Boolean): String? {
        if (blocks.distinct().size != blocks.size) return "The same block twice"
        blocks.forEach { b ->
            when (unableToBlock(snap, player, b.blocker, b.attacker)) {
                null -> Unit
                Unable.Tapped -> return "${b.blocker} is tapped"
                Unable.AttackerFlies -> return "${b.attacker} has flying"
                else -> return "${b.blocker} can't block ${b.attacker}"
            }
        }
        return blockNumbers(snap, player, blocks, whole)
    }

    /** The restrictions on how many creatures block and are blocked (CR 509.1a–b), for [blocks] each possible on its own. */
    private fun blockNumbers(snap: Snapshot, player: PlayerId, blocks: List<Block>, whole: Boolean): String? {
        blocks.groupBy { it.blocker }.forEach { (blocker, bs) ->
            val capacity = blockCapacity(snap, blocker)
            if (capacity != null && bs.size > capacity) return "$blocker can block only ${creatures(capacity)}"
        }
        // CR 509.1b: "can't block alone" (another blocker mends it)
        blocks.map { it.blocker }.distinct().singleOrNull()?.let { blocker ->
            if (whole && cantBlockAlone(snap, blocker)) return "$blocker can't block alone"
        }
        blocks.groupBy { it.attacker }.forEach { (attacker, bs) ->
            mechanics(snap, attacker).forEach { applied ->
                when (val m = applied.mechanic) {
                    // CR 702.111b: menace and similar
                    is Mechanic.MinimumBlockers -> if (whole && bs.size < m.count) return "$attacker can't be blocked except by ${m.count} or more creatures"
                    // bng chunk 05a
                    Mechanic.BlockedOnlyByAllCreatures -> if (whole && bs.size < creaturesOf(snap, player).size)
                        return "$attacker can't be blocked unless all creatures defending player controls block it"
                    is Mechanic.MaximumBlockers -> if (bs.size > m.count) return "$attacker can't be blocked by more than ${creatures(m.count)}"
                    else -> Unit
                }
            }
        }
        return null
    }

    /** One requirement (CR 509.1c) on [creature], a creature that must block or an attacker that must be blocked ([words]: "block", "be blocked"): a
     * declaration obeys it with any of the blocks [by], those that could be made. */
    private class BlockRequirement(val creature: ObjectId, val words: String, val by: Set<Block>) {
        fun obeyedBy(blocks: List<Block>) = blocks.any { it in by }
    }

    /** The requirements on [player]'s declaration of blockers (CR 509.1c), worked out once for the declarations checked against them. */
    private class BlockRequirements(private val snap: Snapshot, private val player: PlayerId) {
        /** Each single block [player]'s creatures could make (CR 509.1a–b). */
        val possible: List<Block> by lazy {
            val attackers = snap.state.combat?.attackers.orEmpty().map { it.id }
            snap.state.battlefield.flatMap { b -> attackers.filter { a -> canBlock(snap, player, b, a) }.map { a -> Block(b, a) } }
        }

        private val requirements: List<BlockRequirement> = find()

        /** No requirement a block could obey. */
        val none: Boolean get() = requirements.isEmpty()

        /** The least declaration that obeys as many requirements as any legal one can; empty without requirements. */
        val most: List<Block> by lazy { if (none) emptyList() else best(emptyList()).orEmpty() }
        private val mostObeyed: Int by lazy { obeyed(most) }

        private fun obeyed(blocks: List<Block>) = requirements.count { it.obeyedBy(blocks) }

        /** Why [blocks], breaking no restriction, obeys too few requirements, or null: said of one that a legal declaration obeys and this one
         * doesn't, so doing what it says helps. */
        fun disobeyed(blocks: List<Block>): String? {
            if (none || obeyed(blocks) >= mostObeyed) return null
            val missed = requirements.first { it.obeyedBy(most) && !it.obeyedBy(blocks) }
            return "${missed.creature} must ${missed.words} if able"
        }

        /** The least declaration with [block] in it that obeys as many requirements as any legal one can; null when none does. */
        fun with(block: Block): List<Block>? = best(listOf(block), goal = mostObeyed) ?: atACost(block)

        /** CR 509.1d: [block] with the fewest others its creature or its attacker needs, where what blocks for free isn't enough ([best]) but [player]
         * can pay for them together. */
        private fun atACost(block: Block): List<Block>? {
            val together = maxOf(company(block.attacker), if (cantBlockAlone(snap, block.blocker)) 2 else 1)
            if (together < 2 || !costly) return null
            val others = possible.filter { it.blocker != block.blocker && (company(block.attacker) < 2 || it.attacker == block.attacker) }
            return picks(others, together - 1).map { listOf(block) + it }.firstOrNull { d ->
                blockNumbers(snap, player, d, whole = true) == null && disobeyed(d) == null && canPayToBlock(snap, player, d)
            }
        }

        /** Whether any of the blocks costs something (CR 509.1d). */
        private val costly: Boolean by lazy { possible.any { blockCosts(snap, listOf(it)).isNotEmpty() } }

        /** What [with] may still search, for all the blocks it is asked about together ([SEARCH_BUDGET]). */
        private var left = SEARCH_BUDGET

        /** Each "blocks (…) each combat if able" on a creature that could block a matching attacker, and each "must be blocked (by …) if able" on an
         * attacker such a creature could block: every one of them counts, also two on one creature. */
        private fun find(): List<BlockRequirement> {
            val attackers = snap.state.combat?.attackers.orEmpty().map { it.id }
            fun has(id: ObjectId, required: (Mechanic) -> Boolean) = mechanics(snap, id).any { required(it.mechanic) }
            if (snap.state.battlefield.none { id -> has(id) { it is Mechanic.MustBlock } } &&
                attackers.none { id -> has(id) { it == Mechanic.MustBeBlocked || it is Mechanic.MustBeBlockedBy } }) return emptyList()
            fun requirement(id: ObjectId, words: (List<Block>) -> String, obeys: (Block) -> Boolean) =
                possible.filter(obeys).takeIf { it.isNotEmpty() }?.let { BlockRequirement(id, words(it), it.toSet()) }
            return snap.state.battlefield.flatMap { id ->
                mechanics(snap, id).mapNotNull { applied ->
                    val m = applied.mechanic as? Mechanic.MustBlock ?: return@mapNotNull null
                    val e = snap.evaluator(applied.controller, self = applied.source ?: id, names = applied.names)
                    // Where only some attackers count the refusal names them
                    requirement(id, { by -> if (m.attackers == ObjectFilter.Any) "block" else "block ${by.joinToString(" or ") { "${it.attacker}" }}" }) {
                        it.blocker == id && e.matches(m.attackers, it.attacker) }
                }
            } + attackers.flatMap { id ->
                mechanics(snap, id).mapNotNull { applied ->
                    when (val m = applied.mechanic) {
                        Mechanic.MustBeBlocked -> requirement(id, { "be blocked" }) { it.attacker == id }
                        is Mechanic.MustBeBlockedBy -> {
                            val e = snap.evaluator(applied.controller, self = applied.source ?: id, names = applied.names, affected = id)
                            requirement(id, { "be blocked by ${arcanum.engine.view.Restrictions.creature(m.blockers)}" }) {
                                it.attacker == id && e.matches(m.blockers, it.blocker) }
                        }
                        else -> null
                    }
                }
            }
        }

        /** How many creatures have to block [attacker] at least, if any does (CR 702.111b); bng chunk 05a: all of them. */
        private fun company(attacker: ObjectId): Int = companies.getOrPut(attacker) {
            maxOf(mechanics(snap, attacker).mapNotNull { (it.mechanic as? Mechanic.MinimumBlockers)?.count }.maxOrNull() ?: 1,
                if (blockedOnlyByAll(snap, attacker)) creaturesOf(snap, player).size else 1)
        }
        private val companies = HashMap<ObjectId, Int>()

        /** The blocks that can matter: those that obey a requirement, and those of another creature beside one that does, where "except by N or more" or
         * "can't block alone" (CR 509.1b) asks for company. A cost to block needn't be paid to obey a requirement (CR 509.1c). */
        private val useful: List<Block> by lazy {
            val obeying = requirements.flatMap { it.by }.toSet()
            val shared = obeying.map { it.attacker }.filter { company(it) > 1 }.toSet()
            val alone = snap.state.battlefield.any { cantBlockAlone(snap, it) }
            possible.filter { b -> (alone || b in obeying || b.attacker in shared) && blockCosts(snap, listOf(b)).isEmpty() }
        }

        /** What [b] is worth at most: the requirements it obeys of its blocker, and its share of those on its attacker (all of its company needed). */
        private fun worth(b: Block): Double =
            requirements.count { it.creature == b.blocker && b in it.by } + requirements.count { it.creature == b.attacker }.toDouble() / company(b.attacker)

        /** A creature that may block to obey requirements: its [blocks] that can matter, at most [most] of them together. */
        private class Blocker(val blocks: List<Block>, val most: Int)

        /**
         * The legal declaration with all of [fixed] in it that obeys the most requirements (CR 509.1c), or the first found that obeys [goal] of them,
         * without blocks it doesn't need; null when there is none. The creatures take their blocks in turn; branches that can't beat the best so far
         * are cut.
         */
        private fun best(fixed: List<Block>, goal: Int? = null): List<Block>? {
            val joining = fixed.map { it.attacker }.filter { company(it) > 1 }
            val wanted = if (joining.isEmpty()) useful
                else (useful + possible.filter { it.attacker in joining && blockCosts(snap, listOf(it)).isEmpty() }).distinct()
            // bng chunk 05a: nothing to search on an attacker with fewer blocks left than have to block it
            val short = (wanted + fixed).groupBy { it.attacker }.filter { (a, on) -> on.map { it.blocker }.distinct().size < company(a) }.keys
            if (joining.any { it in short }) return null
            val blocks = wanted.filter { it.attacker !in short }
            val blockers = blocks.filter { it !in fixed }.groupBy { it.blocker }.map { (id, its) ->
                Blocker(its, minOf(its.size, blockCapacity(snap, id)?.let { n -> n - fixed.count { it.blocker == id } } ?: its.size))
            }.filter { it.most > 0 }
            // The most the creatures from each one on could add: the requirements one of them can obey, and what their blocks are worth
            val last = requirements.associateWith { r -> blockers.indexOfLast { c -> c.blocks.any { it in r.by } } }
            val rest = DoubleArray(blockers.size + 1)
            for (i in blockers.indices.reversed()) rest[i] = rest[i + 1] + blockers[i].blocks.map { worth(it) }.sortedDescending().take(blockers[i].most).sum()
            var found: List<Block>? = null
            var foundObeyed = (goal ?: 0) - 1
            var budget = if (goal == null) SEARCH_BUDGET else left
            var done = false
            fun search(i: Int, from: Int, made: Int, declared: List<Block>, open: List<BlockRequirement>, soFar: Double) {
                val now = requirements.size - open.size
                if (done || budget-- <= 0 || minOf(now + open.count { last.getValue(it) >= i }, (soFar + rest[i] + ROUNDING).toInt()) <= foundObeyed) return
                if (i == blockers.size) {
                    if (blockNumbers(snap, player, declared, whole = true) == null) {
                        found = declared; foundObeyed = now
                        done = goal != null
                    }
                    return
                }
                val c = blockers[i]
                fun take(k: Int) {
                    val block = c.blocks[k]
                    val next = declared + block
                    if (blockNumbers(snap, player, next, whole = false) != null) return
                    val unmet = open.filterNot { block in it.by }
                    if (made + 1 < c.most) search(i, k + 1, made + 1, next, unmet, soFar + worth(block))
                    else search(i + 1, 0, 0, next, unmet, soFar + worth(block))
                }
                // Beside a blocker that lacks company first, then what obeys the most, then no (more) block, then what only gives company
                val (obeying, joins) = (from until c.blocks.size).map { k ->
                    val block = c.blocks[k]
                    val lacks = declared.count { it.attacker == block.attacker } in 1 until company(block.attacker)
                    k to if (lacks) Int.MAX_VALUE else open.count { block in it.by }
                }.partition { it.second > 0 }
                obeying.sortedByDescending { it.second }.forEach { take(it.first) }
                search(i + 1, 0, 0, declared, open, soFar)
                joins.forEach { take(it.first) }
            }
            search(0, 0, 0, fixed, requirements.filterNot { it.obeyedBy(fixed) }, fixed.sumOf { worth(it) })
            if (goal != null) left = budget.coerceAtLeast(0)
            // Only the blocks it needs: one left out keeps it legal and obeying as many
            return found?.let { all ->
                all.filter { it !in fixed }.fold(all) { kept, b ->
                    val without = kept - b
                    if (blockNumbers(snap, player, without, whole = true) == null && obeyed(without) == foundObeyed) without else kept
                }
            }?.sortedBy { possible.indexOf(it) }
        }
    }

    /** The ways to pick [count] of [items]. */
    private fun <T> picks(items: List<T>, count: Int): Sequence<List<T>> = if (count == 0) sequenceOf(emptyList()) else
        (0..items.size - count).asSequence().flatMap { i -> picks(items.subList(i + 1, items.size), count - 1).map { listOf(items[i]) + it } }

    /** Added to sums of fractions before they are rounded down, so that three thirds are one. */
    private const val ROUNDING = 1e-6

    /** Could [player] block anything at all (P5: nothing to declare otherwise)? */
    fun anyBlocker(snap: Snapshot, player: PlayerId): Boolean {
        val attackers = snap.state.combat?.attackers.orEmpty().map { it.id }
        return snap.state.battlefield.any { b -> attackers.any { a -> canBlock(snap, player, b, a) } }
    }

    /** The defending players (CR 506.2): those attacked, controllers of attacked planeswalkers and protectors of attacked
     * battles (310.9d). */
    fun defendingPlayers(snap: Snapshot): List<PlayerId> {
        val combat = snap.state.combat ?: return emptyList()
        val players = combat.attackers.mapNotNull { a -> defenderOf(snap, a) }.toSet()
        return snap.state.apnap().filter { it in players && !snap.state.player(it).lost }
    }
}
