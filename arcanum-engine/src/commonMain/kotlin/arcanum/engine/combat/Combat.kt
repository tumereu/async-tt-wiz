package arcanum.engine.combat

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.Progress
import arcanum.engine.casting.Snapshot
import arcanum.engine.casting.decisionId
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.DamageDealt
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.change.sumSaturated
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Assignment
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.decision.TurnAction
import arcanum.engine.input.Input
import arcanum.engine.state.Attacker
import arcanum.engine.state.Blocker
import arcanum.engine.state.CombatState
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.protector

/**
 * Combat (CR 506–511): declaring attackers and blockers ([CombatRules]), and the combat damage steps: first and double
 * strike (CR 510.4), trample (CR 702.19), deathtouch (CR 702.2c), lifelink (CR 702.15), infect and wither (CR 120.3),
 * dividing damage among several creatures (and the defender with trample) as its controller chooses whenever more than
 * one division is legal (CR 510.1c–d, 702.19b, [TurnAction.CombatDamage]). Declarations are inputs
 * ([Input.DeclareAttackers], [Input.DeclareBlockers]); while one is awaited nobody has priority. The changes carry
 * [Meaning.AttackersDeclared] and [Meaning.BlockersDeclared] for triggers (CR 508.1m, 509.1i); the last blockers
 * declaration also makes attackers blocked or unblocked (CR 509.1h). What leaves combat is removed after every event
 * ([removeWhatLeft], CR 506.4).
 */
internal object Combat {
    /** What one of [ids] attacks, or last attacked this turn before it left combat (ninjutsu, sneak: "the same player,
     * planeswalker, or battle as the returned creature", CR 702.49c, 702.190b); null when none attacked, or it attacked a planeswalker or battle that
     * was removed from combat (CR 506.4c). */
    fun lastTarget(s: GameState, ids: Collection<ObjectId>): TargetRef? {
        val of = ids.toSet()
        val attack = s.combat?.attackers.orEmpty().firstOrNull { it.id in of }
            ?: s.eventsOf(s.turn.number).asReversed().asSequence().filterIsInstance<Change.Combat>()
                .mapNotNull { c -> c.before?.attackers.orEmpty().firstOrNull { it.id in of } }.firstOrNull()
        return attack?.takeIf { !it.targetRemoved }?.target
    }

    // cr 62
    /** The combat a creature may be put onto the battlefield attacking in (CR 508.4): the current one, or, in the combat phase before attackers are declared, a new one
     * they are yet to be declared in; null outside the combat phase. */
    fun toEnter(s: GameState): CombatState? = s.combat ?:
        CombatState(undeclared = true).takeIf { s.turn.step == TurnStep.BeginningOfCombat || s.turn.step == TurnStep.DeclareAttackers }

    /** CR 506.3, 506.3a, b, f, 508.1k: whether [id], as it is on the battlefield of [snap], can be an attacking creature: a creature that isn't a battle too,
     * controlled by the attacking player. */
    fun canBeAttacker(snap: Snapshot, id: ObjectId): Boolean = belongsInCombat(snap, id, snap.state.turn.active)

    // cr 34
    /** CR 508.4a, b: whether a creature may enter, or be made, attacking [target]: a player still in the game, a planeswalker a defending player controls or
     * a battle one protects; else it is never an attacking creature. */
    fun canEnterAttacking(act: arcanum.engine.action.Act, target: TargetRef): Boolean {
        val s = act.state
        val defending = s.opponents(s.turn.active)
        return when (target) {
            is TargetRef.Player -> !s.player(target.id).lost
            is TargetRef.Object -> {
                val c = act.view()[target.id]?.characteristics
                onBattlefield(s, target.id) && c != null &&
                    // cr 61, CR 310.9b: never one that is a battle too, protected by the attacking player
                    !(c.isType(CardType.Battle) && s.obj(target.id)?.protector == s.turn.active) &&
                    (c.isType(CardType.Planeswalker) && act.controllerOf(target.id) in defending || c.isType(CardType.Battle) && s.obj(target.id)?.protector in defending)
            }
        }
    }

    /** Whether the game waits for attackers or blockers to be declared (CR 508.1, 509.1). */
    fun waitingForDeclaration(s: GameState): Boolean = when (s.turn.step) {
        TurnStep.DeclareAttackers -> !s.attackersDeclared
        TurnStep.DeclareBlockers -> s.combat != null && pendingDefenders(Snapshot(s)).isNotEmpty()
        else -> false
    }

    /** Defending players who still have to declare blockers, in APNAP order. */
    fun pendingDefenders(snap: Snapshot): List<PlayerId> {
        val combat = snap.state.combat ?: return emptyList()
        return CombatRules.defendingPlayers(snap).filter { it !in combat.blockersDeclaredBy }
    }

    /** reaudit cr 09, CR 802.4: the defending player who declares blockers now: defending players declare in APNAP order, the first all
     * their blocks, then the next, so the first of [pendingDefenders]; null when none is to declare. */
    fun nextDefender(snap: Snapshot): PlayerId? = pendingDefenders(snap).firstOrNull()

    // frf chunk 10h
    /** Who chooses the blocks of [player], the next to declare blockers ([nextDefender]), when it isn't they: the controller of the latest effect saying
     * so (a later instruction overrides an earlier one, as CR 613.7 and 724.1a have it) of those whose controller is still in the game ([Mechanic.YouChooseTheirBlocks]); null when they choose
     * themselves or the game doesn't wait for their blocks. The step, the open decision and the combat are looked at before any layers are worked out. */
    fun blocksChooser(s: GameState, player: PlayerId): PlayerId? {
        if (s.turn.step != TurnStep.DeclareBlockers || s.pending != null || s.priority.holder != null) return null
        if (s.combat?.blocksDecided != false) return null
        val snap = Snapshot(s)
        return if (nextDefender(snap) == player) chooser(snap, player) else null
    }

    /** [blocksChooser] for [player] on [snap], whoever declares now. */
    private fun chooser(snap: Snapshot, player: PlayerId): PlayerId? = snap.view.players[player]?.mechanics.orEmpty()
        .filter { it.mechanic == Mechanic.YouChooseTheirBlocks && snap.state.players.any { p -> p.id == it.controller && !p.lost } }
        .maxByOrNull { it.timestamp }?.controller?.takeIf { it != player }

    /** As the declare attackers step begins: when nothing can attack, no attackers are declared (P5, CR 508.8). */
    fun beginDeclareAttackers(recorder: Recorder) {
        val s = recorder.state
        if (!CombatRules.anyAttacker(Snapshot(s), s.turn.active)) {
            recorder.record(Change.Combat(s.combat, s.combat?.copy(undeclared = false) ?: CombatState(), listOf(Meaning.AttackersDeclared)))
        }
    }

    fun declareAttackers(recorder: Recorder, input: Input.DeclareAttackers): Progress {
        val s = recorder.state
        require(s.turn.step == TurnStep.DeclareAttackers && !s.attackersDeclared) { "Attackers are declared at the start of the declare attackers step" }
        require(input.player == s.turn.active) { "Only the active player declares attackers (CR 508.1)" }
        val snap = Snapshot(s)
        CombatRules.illegalAttack(snap, input.player, input.attacks)?.let { throw IllegalArgumentException("Illegal attack: $it") }
        Banding.illegal(snap, input.attacks)?.let { throw IllegalArgumentException("Illegal attack: $it") }
        // rtr chunk 07: the costs to attack are paid first (CR 508.1g–j), as an event that waits for the payment's decisions (D29)
        if (CombatRules.attackCosts(snap, input.attacks).isNotEmpty()) {
            require(CombatRules.canPayToAttack(snap, input.player, input.attacks)) { "Illegal attack: the cost to attack can't be paid (CR 508.1d)" }
            return arcanum.engine.action.Events.run(recorder, arcanum.engine.action.PlannedEvent.DeclareAttackers(input.attacks, controller = input.player))
        }
        attack(recorder, input.attacks)
        return Progress.Done
    }

    /** CR 508.1h–j, 509.1d–f: [player] pays [costs] in full: the mana as one payment, then the other parts, each read with
     * its creature as "this"; each paid optional cost's "when you do" triggers (CR 603.12, 607.2h). CR 508.1j "Partial
     * payments are not allowed": a part that can't be paid in full when its turn comes (an object a cost before it took)
     * refuses the declaration ([IllegalArgumentException]). */
    fun payCosts(act: arcanum.engine.action.Act, player: PlayerId, costs: List<CombatCost>) {
        CombatRules.manaOf(costs)?.let {
            act.payMana(player, null, it, reserved = arcanum.engine.mana.Mana.Reserved(life = CombatRules.lifeOf(Snapshot(act.state), player, costs)))
        }
        costs.forEachIndexed { i, c ->
            val rest = arcanum.api.Cost(c.cost.parts.filter { it !is arcanum.api.CostPart.Mana })
            if (rest.parts.isEmpty()) return@forEachIndexed
            val cause = arcanum.engine.action.Cause(player, c.creature, key = "combat-cost:${c.creature}:$i")
            val scope = arcanum.engine.resolution.Scope(act, cause, c.names, null).also { it.causedBy = c.ability.controller }
            require(arcanum.engine.resolution.Costs.canPay(scope, player, rest)) {
                "The cost to attack or block with ${c.creature} can't be paid in full (CR 508.1j, 509.1f: no partial payments)"
            }
            arcanum.engine.resolution.Costs.pay(scope, player, rest)
        }
        val linked = costs.filter { it.then != null }.map { c ->
            // frf sweep: in its own words, "When you do, …"
            val printed = arcanum.engine.decision.Texts.of(null, c.origin, act.view()[c.creature]?.characteristics)
            val words = arcanum.engine.decision.Texts.reflexive(printed?.let { arcanum.api.Ability.Spell(arcanum.api.Instructions(), text = it) }, c.then!!)
            arcanum.engine.decision.WaitingTrigger(player, arcanum.api.Ability.Triggered(arcanum.api.Trigger.On(emptyList()), c.then!!, text = words),
                c.origin, c.creature, names = c.names)
        }
        arcanum.engine.trigger.Triggers.addWaiting(act.recorder, linked)
    }

    /** CR 508.1f, k: [attacks] become attacking creatures, tapped unless they have vigilance. */
    fun attack(recorder: Recorder, attacks: List<arcanum.engine.input.Attack>) {
        tapForAttack(recorder, attacks)
        becomeAttacking(recorder.state, recorder::record, attacks)
    }

    /** CR 508.1f: the chosen attackers without vigilance become tapped; CR 508.1g, j, 702.154a: the creatures enlisted are
     * tapped as the optional cost to attack. Done before the other costs to attack are paid ([payCosts]), so none of them taps
     * for mana towards those costs ([CombatRules.tappedByAttack]). */
    fun tapForAttack(recorder: Recorder, attacks: List<arcanum.engine.input.Attack>) {
        // rna: an attacker is tapped because it is declared ("if it isn't being declared as an attacker"); an enlisted creature as a cost
        val attackers = attacks.map { it.attacker }.toSet()
        val (declared, enlisted) = CombatRules.tappedByAttack(Snapshot(recorder.state), attacks).partition { it in attackers }
        // cr 62, CR 508.1f, 603.2c: the attackers become tapped together, as one event
        recorder.tapsTogether { declared.forEach { recorder.record(Changes.tap(recorder.state, it, meanings = listOf(Meaning.DeclaredAsAttacker))) } }
        enlisted.forEach { recorder.record(Changes.tap(recorder.state, it)) }
    }

    /** CR 508.1k: [attacks] become attacking creatures, once [tapForAttack] has tapped them and the costs are paid ([state] is the
     * game, which [record] changes). Each one's power as it became attacking, effects on attacking creatures included, is then
     * recorded ([arcanum.engine.change.GameEvent.AttackedWithPower]). */
    fun becomeAttacking(state: GameState, record: (Change) -> Unit, attacks: List<arcanum.engine.input.Attack>) {
        // CR 508.1k: they become attacking creatures: each one the active player still controls, not one that left to pay a cost to attack (CR 508.1j),
        // nor one that stopped being a creature as it was paid (CR 506.3)
        val chosen = Snapshot(state)
        val still = attacks.filter { canBeAttacker(chosen, it.attacker) }
        // cr 62, CR 508.4: beside those already attacking, put onto the battlefield so in the beginning of combat step
        val combat = state.combat
        record(Change.Combat(combat, CombatState(attackers = combat?.attackers.orEmpty() + still.map { a -> attacker(state, chosen.board, a.attacker, a.target, a.band) },
            hadAttackers = combat?.hadAttackers == true || still.isNotEmpty()), listOf(Meaning.AttackersDeclared)))
        // afr pack tactics ("if you attacked with creatures with total power 6 or greater this combat") reads their power as
        // declared: from the view of the game now, the one the attack triggers were just detected in (no extra layer run)
        val view = Snapshot(state).view
        still.forEach { record(Change.Happened(arcanum.engine.change.GameEvent.AttackedWithPower(it.attacker, view[it.attacker]?.characteristics?.power ?: 0, seen(view, it.attacker),
            (it.target as? TargetRef.Object)?.let { t -> seen(view, t.id) }))) }
        // CR 702.154a, c: "When you do" (the linked trigger, 607.2h) sees each creature an attacker enlisted
        // cr 28, CR 702.154d: each for one of the attacker's enlist abilities, which are all alike
        still.filter { it.enlisted.isNotEmpty() }.forEach { a ->
            val instances = view[a.attacker]?.characteristics?.abilities.orEmpty().filter { it.ability == arcanum.api.Keyword.Enlist }.map { it.origin.key }
            a.enlisted.forEachIndexed { i, id -> record(Change.Happened(arcanum.engine.change.GameEvent.Enlisted(a.attacker, id, instances.getOrNull(i).orEmpty()))) }
        }
    }

    /** As the declare blockers step begins: defending players who can't block anything declare no blockers (P5). */
    // reaudit cr 01
    /** [id] attacking [target] as it is declared or put onto the battlefield attacking (CR 508.1k, 508.4), with the player defending
     * against it when that is a planeswalker or battle ([Attacker.defender], CR 506.2, 310.9d). */
    fun attacker(state: GameState, board: arcanum.engine.query.Board, id: ObjectId, target: TargetRef, band: Int? = null): Attacker {
        val attacked = target as? TargetRef.Object ?: return Attacker(id, target, band = band)
        val types = board.characteristics(attacked.id)?.types.orEmpty()
        return Attacker(id, target, band = band, defender = Battles.defender(state, board, attacked), targetController = board.controller(attacked.id),
            atPlaneswalker = CardType.Planeswalker in types, atBattle = CardType.Battle in types)
    }

    /** [combat] with [added] put onto the battlefield attacking (CR 508.4): the combat had attackers (CR 508.8). */
    fun withAttackers(combat: CombatState, added: List<Attacker>): CombatState =
        combat.copy(attackers = combat.attackers + added, hadAttackers = true)

    fun beginDeclareBlockers(recorder: Recorder) = withoutIdle(recorder.state, recorder::record)

    private fun withoutIdle(state: GameState, record: (Change) -> Unit) {
        val combat = state.combat ?: return
        val after = idleDeclared(Snapshot(state), combat)
        if (after != combat) record(Change.Combat(combat, after, listOf(Meaning.BlockersDeclared)))
    }

    /** [combat], with the defending players whose turn to declare it is now and who can't block anything having declared no blockers (P5), then [decided]. Only
     * up to the first who can block: the costs that player pays may change what a later one can block with (CR 802.4, 509.1f), so a later one is looked
     * at once it is their turn. */
    private fun idleDeclared(snap: Snapshot, combat: CombatState): CombatState {
        if (combat.blocksDecided) return combat
        val idle = CombatRules.defendingPlayers(snap).filter { it !in combat.blockersDeclaredBy }.takeWhile { !CombatRules.anyBlocker(snap, it) }
        return decided(snap, combat.copy(blockersDeclaredBy = combat.blockersDeclaredBy + idle))
    }

    /** CR 509.1c, d (frf chunk 10h): the controller of [creature], which another player chose to block with, doesn't pay its cost to block: the declaration
     * isn't made (CR 509.1) and is chosen again without that creature. */
    fun declinedToPay(state: GameState, record: (Change) -> Unit, creature: ObjectId) {
        val combat = state.combat!!
        record(Change.Combat(combat, combat.copy(blockCostsDeclined = combat.blockCostsDeclined + creature)))
        withoutIdle(state, record)
    }

    fun declareBlockers(recorder: Recorder, input: Input.DeclareBlockers): Progress {
        val s = recorder.state
        val snap = Snapshot(s)
        val pending = pendingDefenders(snap)
        require(s.turn.step == TurnStep.DeclareBlockers && input.player in pending) {
            "${input.player} isn't a defending player waiting to declare blockers (CR 509.1)"
        }
        require(input.player == pending.first()) { "${pending.first()} declares blockers first: defending players declare in APNAP order (CR 802.4)" }
        CombatRules.illegalBlock(snap, input.player, input.blocks)?.let { throw IllegalArgumentException("Illegal block: $it") }
        // CR 509.1d–f: the costs to block are paid first, as an event that waits for the payment's decisions (D29)
        if (CombatRules.blockCosts(snap, input.blocks).isNotEmpty()) {
            require(CombatRules.canPayToBlock(snap, input.player, input.blocks)) { "Illegal block: the cost to block can't be paid (CR 509.1d)" }
            return arcanum.engine.action.Events.run(recorder, arcanum.engine.action.PlannedEvent.DeclareBlockers(input.blocks, controller = input.player,
                chosenBy = chooser(snap, input.player)))
        }
        block(s, recorder::record, input.player, input.blocks)
        return Progress.Done
    }

    /** CR 509.1g–h: [blocks] become blocking creatures for [player], once the costs are paid; [record] makes the change. A chosen creature [player]
     * no longer controls (it left to pay a cost to block, CR 509.1f) or that is no creature any more never does, so it isn't declared as a blocker:
     * nothing triggers on it, and an attacker only it was chosen for becomes unblocked. The restrictions were checked before the costs (CR 509.1b, c)
     * and aren't again. */
    fun block(state: GameState, record: (Change) -> Unit, player: PlayerId, blocks: List<arcanum.engine.input.Block>) {
        val snap = Snapshot(state)
        val combat = state.combat!!
        // CR 702.22h: blocking a member of a band blocks the whole band
        // CR 509.1g: each blocks the attacking creatures chosen for it, not one removed from combat as the costs were paid (CR 506.4)
        val attacking = combat.attackers.map { it.id }.toSet()
        val blockers = blocks.groupBy { it.blocker }.filterKeys { belongsInCombat(snap, it, player) }
            .map { (b, bs) -> Banding.blocks(combat, Blocker(b, bs.map { it.attacker }.filter { it in attacking }, player)) }
        // CR 509.1g: they become blocking creatures; CR 509.1h: with the last declaration, attackers become blocked or
        // unblocked in the same event, so triggers on it see the final state (CR 509.3c, 509.3g)
        val blocked = blockers.flatMap { it.attackers }.toSet()
        record(Change.Combat(combat, idleDeclared(snap, combat.copy(
            attackers = combat.attackers.map { if (it.id in blocked) it.copy(blockersDeclared = true) else it }, blockers = combat.blockers + blockers,
            blockersDeclaredBy = combat.blockersDeclaredBy + player)), listOf(Meaning.BlockersDeclared),
            seen = (blockers.map { it.id } + blocked).mapNotNull { seen(snap.view, it) }))
    }

    /** cr 52: [id] as [view] shows it now, for what looks back at the declaration later (CR 608.2i). */
    private fun seen(view: arcanum.engine.view.View, id: ObjectId): arcanum.engine.change.SeenThen? =
        view[id]?.let { arcanum.engine.change.SeenThen(id, it.controller, it.characteristics) }

    /** reaudit cr 16, CR 800.4a, 509.1h: a player left the game during the declare blockers step: when the other defending players have all
     * declared blockers, their declarations stand and the attackers become blocked or unblocked now; those next to declare who can't block
     * anything declare no blockers. */
    fun defenderLeft(recorder: Recorder) {
        val combat = recorder.state.combat ?: return
        if (recorder.state.turn.step != TurnStep.DeclareBlockers) return
        val after = idleDeclared(Snapshot(recorder.state), combat)
        if (after != combat) recorder.record(Change.Combat(combat, after, listOf(Meaning.BlockersDeclared)))
    }

    /** CR 509.1h: once every defending player has declared blockers, an attacker with blockers is blocked, one without
     * is unblocked; [combat] as it is until then. */
    private fun decided(snap: Snapshot, combat: CombatState): CombatState {
        if (combat.blocksDecided || CombatRules.defendingPlayers(snap).any { it !in combat.blockersDeclaredBy }) return combat
        val blocked = combat.blockers.flatMap { it.attackers }.toSet()
        return combat.copy(attackers = combat.attackers.map { it.copy(blocked = it.blocked || it.blockersDeclared || it.id in blocked, blockersDeclared = false) },
            blocksDecided = true)
    }

    /**
     * CR 506.4: removes from combat what no longer belongs in it: an attacker or blocker that left the battlefield,
     * phased out, stopped being a creature or became a battle, or whose controller changed (an attacker not controlled
     * by the attacking player, CR 506.3b; a blocker not controlled by the player who declared it, CR 509.1g). Run after
     * every event ([Recorder.record]), so the removal is its own change ([Meaning.RemovedFromCombat]) right after the
     * event that caused it, and nothing later sees a stale combat. An attacker stays blocked when its blockers go
     * (CR 509.1h); a blocker whose attackers went stays blocking (CR 510.1d).
     */
    fun removeWhatLeft(recorder: Recorder) {
        val s = recorder.state
        val combat = s.combat ?: return
        if (combat.attackers.isEmpty() && combat.blockers.isEmpty()) return
        val snap = Snapshot(s)
        // CR 506.4, 506.4c: a planeswalker or battle being attacked that leaves the battlefield or stops being one is
        // removed from combat; its attackers go on attacking nothing. reaudit cr 01: so is one whose controller or protector changes
        // cr 61, CR 506.4, 506.4e: so is one attacked as a battle that is now only a planeswalker, or the other way round; one that was both stays as what it still
        // is, as a planeswalker only while its protector controls it. Its attacker with what it is by now, null: removed
        fun attacking(a: Attacker): Attacker? {
            val t = a.target as? TargetRef.Object ?: return a
            val c = snap.view[t.id]?.characteristics?.takeIf { onBattlefield(s, t.id) } ?: return null
            val walker = c.isType(CardType.Planeswalker)
            val battle = c.isType(CardType.Battle)
            val controller = snap.board.controller(t.id)
            // cr 44: a battle's controller too, whoever its protector is
            if (a.targetController != null && controller != a.targetController) return null
            val defender = CombatRules.defenderOf(snap, t)
            val still = when {
                a.atPlaneswalker && a.atBattle -> battle || walker && s.obj(t.id)?.protector == controller
                a.atPlaneswalker -> walker
                a.atBattle -> battle
                else -> walker || battle
            }
            if (!still || a.defender != null && a.atBattle && battle && defender != a.defender) return null
            // CR 310.9d: a planeswalker that has become a battle too is defended by its protector
            return a.copy(atPlaneswalker = walker, atBattle = battle, defender = if (battle && !a.atBattle) defender ?: a.defender else a.defender)
        }
        val attackers = combat.attackers.filter { belongsInCombat(snap, it.id, s.turn.active) }
            .map { a -> if (a.targetRemoved) a else attacking(a) ?: a.copy(targetRemoved = true) }
        val gone = combat.attackers.map { it.id }.toSet() - attackers.map { it.id }.toSet()
        val blockers = combat.blockers.filter { belongsInCombat(snap, it.id, it.player) }
            .map { b -> if (b.attackers.any { it in gone }) b.copy(attackers = b.attackers.filter { it !in gone }) else b }
        if (gone.isEmpty() && blockers == combat.blockers && attackers == combat.attackers) return
        val removed = gone.isNotEmpty() || blockers != combat.blockers || attackers.map { it.targetRemoved } != combat.attackers.map { it.targetRemoved }
        recorder.record(Change.Combat(combat, combat.copy(attackers = attackers, blockers = blockers), listOfNotNull(Meaning.RemovedFromCombat.takeIf { removed })))
    }

    /** CR 506.3, 506.4, 508.1k, 509.1g: whether [id] can be an attacking or blocking creature of [controller] (null: of anyone): on the battlefield, a
     * creature, no battle, and theirs. */
    fun belongsInCombat(snap: Snapshot, id: ObjectId, controller: PlayerId?): Boolean {
        if (!onBattlefield(snap.state, id)) return false
        val c = snap.view[id]?.characteristics ?: return false
        if (!c.isType(CardType.Creature) || c.isType(CardType.Battle)) return false
        return controller == null || snap.board.controller(id) == controller
    }

    // ---- Combat damage (CR 510)

    /** As a combat damage step begins: who deals damage in it (CR 510.4), their assignments, decisions where there is a
     * choice, then all the damage at once (CR 510.2). */
    fun damageStep(recorder: Recorder): Progress {
        val s = recorder.state
        val combat = s.combat ?: return Progress.Done
        val snap = Snapshot(s)
        val inCombat = (combat.attackers.map { it.id } + combat.blockers.map { it.id }).filter { onBattlefield(s, it) }
        val firstStep = when {
            // The second of two combat damage steps
            combat.firstStrikeStep -> false
            combat.firstStrikers == null && inCombat.any { hasFirstStrike(snap, it) || hasDoubleStrike(snap, it) } -> true
            else -> false
        }
        // CR 510.4: who assigns damage in this step
        val dealers = inCombat.filter { id ->
            when {
                firstStep -> hasFirstStrike(snap, id) || hasDoubleStrike(snap, id)
                combat.firstStrikers != null -> id !in combat.firstStrikers!! || hasDoubleStrike(snap, id)
                else -> true
            }
        }
        val updated = when {
            combat.firstStrikeStep -> combat.copy(firstStrikeStep = false)
            firstStep -> combat.copy(firstStrikeStep = true, firstStrikers = dealers)
            else -> combat
        }
        if (updated != combat) recorder.record(Change.Combat(combat, updated))
        // CR 510.1, reaudit cr 16: 802.5: the active player's attackers first, then the blockers, their players' in APNAP order
        val apnap = s.apnap()
        // cr 25, CR 702.19b, 510.1e: an attacker with trample whose blocker blocks others too is asked after them, those with deathtouch first: what
        // they assign to that blocker counts, in whatever order they were declared
        // cr 33, CR 702.19c: and one with trample over planeswalkers after the others attacking that planeswalker
        // cr 51: among those, what the ones asked later may assign counts too ([SharedLethal])
        val sharing = dealers.filter { id -> trample(snap, id) && updated.blockers.any { b -> id in b.attackers && b.attackers.size > 1 } ||
                updated.attackers.firstOrNull { it.id == id }?.let { a -> trampledWalker(snap, a) != null && updated.attackers.any { it.id != id && it.target == a.target } } == true }
            .sortedBy { !has(snap, it, Mechanic.Deathtouch) }
        val ordered = dealers.filter { id -> id !in sharing && updated.attackers.any { it.id == id } } + sharing +
            dealers.filter { id -> updated.blockers.any { it.id == id } && updated.attackers.none { it.id == id } }
                .sortedBy { id -> apnap.indexOf(updated.blockers.first { it.id == id }.player ?: snap.board.controller(id)) }
        val assigned = mutableListOf<Assignment>()
        val toDecide = mutableListOf<ObjectId>()
        ordered.forEachIndexed { i, id ->
            val plan = assignmentOf(snap, id, assigned, ordered.drop(i + 1))
            // (after an open choice it waits for the answer)
            if (plan is Plan.Fixed && (id !in sharing || toDecide.isEmpty())) assigned += plan.assignments else toDecide += id
        }
        return continueAssigning(recorder, TurnAction.CombatDamage(firstStep, assigned, toDecide))
    }

    private fun onBattlefield(s: GameState, id: ObjectId) = s.obj(id)?.let { it.zone == Zone.Battlefield && !it.phasedOut } == true

    private fun hasFirstStrike(snap: Snapshot, id: ObjectId) = snap.view[id]?.has { it == Mechanic.FirstStrike } == true
    private fun hasDoubleStrike(snap: Snapshot, id: ObjectId) = snap.view[id]?.has { it == Mechanic.DoubleStrike } == true
    fun has(snap: Snapshot, id: ObjectId, m: Mechanic) = snap.view[id]?.has { it == m } == true
    fun trample(snap: Snapshot, id: ObjectId) = snap.view[id]?.has { it is Mechanic.Trample } == true

    // cr 33
    /** The planeswalker [attack] attacks with trample over planeswalkers (CR 702.19c), if it does: damage beyond its loyalty may go to its controller,
     * also when it is a creature too (cr 53). */
    fun trampledWalker(snap: Snapshot, attack: Attacker): ObjectId? =
        (attack.target.takeIf { !attack.targetRemoved && stillAttackable(snap, it) } as? TargetRef.Object)?.id
            ?.takeIf { overPlaneswalkers(snap, attack.id) && isWalker(snap, it) }

    private fun overPlaneswalkers(snap: Snapshot, id: ObjectId): Boolean = snap.view[id]?.has { it is Mechanic.Trample && it.overPlaneswalkers } == true

    // cr 51
    /** Whether [id] is a planeswalker. */
    fun isWalker(snap: Snapshot, id: ObjectId): Boolean = snap.view[id]?.characteristics?.isType(CardType.Planeswalker) == true

    // cr 53
    /** What [attack]'s damage goes to where its blockers don't take it: what it attacks (CR 510.1b), or, with trample over planeswalkers, the defending
     * player once the planeswalker it attacked was removed from combat (CR 702.19e); null: nothing (CR 506.4c). */
    fun struck(snap: Snapshot, attack: Attacker): TargetRef? =
        attack.target.takeIf { !attack.targetRemoved && stillAttackable(snap, it) }
            ?: attack.defender?.takeIf { attack.atPlaneswalker && overPlaneswalkers(snap, attack.id) }?.let { TargetRef.Player(it) }?.takeIf { stillAttackable(snap, it) }

    /** The creatures still blocking [attack]. */
    fun blockersOf(snap: Snapshot, attack: Attacker): List<ObjectId> = if (!attack.blocked) emptyList()
        else snap.state.combat!!.blockers.filter { attack.id in it.attackers && onBattlefield(snap.state, it.id) }.map { it.id }

    /** Who assigns [id]'s combat damage: its controller, or with banding the other player (CR 702.22j, k). */
    fun assigner(snap: Snapshot, id: ObjectId): PlayerId =
        Banding.assigner(snap, snap.state.combat!!, id) ?: snap.board.controller(id) ?: snap.state.turn.active

    /** How a creature's combat damage is assigned: fixed, or a choice among [Plan.Choice.among]. */
    private sealed interface Plan {
        data class Fixed(val assignments: List<Assignment>) : Plan
        data class Choice(
            val amount: Int, val among: List<TargetRef>, val lethal: List<Share>, val trampleTo: TargetRef?, val suggested: List<Share>,
            // mom, cr 58
            /** "As though it weren't blocked": what is also legal, besides a division among [among] (CR 510.1c). */
            val unblocked: Decision.AsUnblocked? = null,
            /** The only other legal division, when the creature's own assignment would be fixed. */
            val only: List<Share>? = null,
            // cr 33
            /** The attacked planeswalker with trample over planeswalkers: damaged only once each blocker has lethal damage (CR 702.19c). */
            val walker: TargetRef? = null,
        ) : Plan
    }

    /** CR 510.1a: power (or toughness) of damage; 0 or less assigns none. */
    fun amount(snap: Snapshot, id: ObjectId): Int {
        val c = snap.view[id]?.characteristics ?: return 0
        if (has(snap, id, Mechanic.AssignsNoCombatDamage)) return 0
        // fra: "assigns combat damage as though his power were positive" (negative power counts as its size)
        val power = c.power?.let { if (it < 0 && has(snap, id, Mechanic.AssignsDamageAsThoughPowerPositive)) -it else it }
        return (if (has(snap, id, Mechanic.AssignsDamageByToughness)) c.toughness else power)?.coerceAtLeast(0) ?: 0
    }

    // cr 53
    /** What a creature or planeswalker trampled over still needs assigned to it: [lethal] damage as a blocker, which any damage from a source with
     * deathtouch is (CR 702.2c, 702.19b), and damage equal to its [loyalty] as the attacked planeswalker (CR 702.19c); one that is both, both. */
    class Need(val lethal: Int, val loyalty: Int) {
        val amount: Int get() = maxOf(lethal, loyalty)

        /** What is left once a source, with [deathtouch] or not, assigns [n] more to it. */
        fun after(n: Int, deathtouch: Boolean): Need = Need(if (deathtouch && n > 0) 0 else (lethal - n).coerceAtLeast(0), (loyalty - n).coerceAtLeast(0))

        /** The least one source, with [deathtouch] or not, meets it all with. */
        fun from(deathtouch: Boolean): Int = if (deathtouch) maxOf(minOf(lethal, 1), loyalty) else amount
    }

    /** What [target], trampled over as a [blocker], as the attacked planeswalker ([walker]) or as both, needs beyond what is [assigned] to it and the
     * damage already marked on it (CR 120.4a, 702.19b, c); cr 25: any [assigned] by a creature with deathtouch is lethal damage. */
    fun need(snap: Snapshot, target: ObjectId, assigned: List<Assignment>, blocker: Boolean, walker: Boolean): Need {
        val shares = assigned.filter { it.target == TargetRef.Object(target) }
        val sum = shares.sumSaturated { it.amount }
        val lethal = if (!blocker || shares.any { it.amount > 0 && has(snap, it.source, Mechanic.Deathtouch) }) 0
            // iko: under "lethal damage ... is determined by their power" the blocker's power (CR 702.19b, 120.6)
            else (snap.view[target]?.lethalDamageMeasure ?: 0) - (snap.state.obj(target)?.damage ?: 0) - sum
        val loyalty = if (walker) (snap.state.obj(target)?.counters(arcanum.api.CounterKind.Loyalty) ?: 0) - sum else 0
        return Need(lethal.coerceAtLeast(0), loyalty.coerceAtLeast(0))
    }

    /** How [id] assigns its combat damage, given what others have assigned in this step so far ([assigned]) and those that do after it ([later]). */
    private fun assignmentOf(snap: Snapshot, id: ObjectId, assigned: List<Assignment>, later: List<ObjectId>): Plan {
        val by = assigner(snap, id)
        val helpers = SharedLethal.helpers(snap, later, by)
        val plan = ownAssignmentOf(snap, id, assigned, helpers)
        // mom: "you may have it assign its combat damage as though it weren't blocked": a blocked attacker may instead give all of it to what
        // it attacks (CR 510.1b, c); cr 58, CR 702.19c: with trample over planeswalkers, all but the attacked planeswalker's loyalty to its controller
        val attack = snap.state.combat!!.attackers.firstOrNull { it.id == id }?.takeIf { it.blocked && has(snap, id, Mechanic.AssignsDamageAsThoughUnblocked) }
            ?: return plan
        val target = struck(snap, attack) ?: return plan
        val n = amount(snap, id)
        // cr 51: another tramples over what it blocks with this one's damage
        if (n <= 0 || !SharedLethal.completes(snap, assigned + Assignment(id, target, n), helpers, by)) return plan
        val walker = trampledWalker(snap, attack)
        val least = unblockedTargets(snap, attack).map { t ->
            Share(t, if (walker != null && t == TargetRef.Object(walker)) SharedLethal.least(snap, id, walker, assigned, helpers, blocker = false, walker = true) else 0) }
        // (its own way may not do, when another tramples over that planeswalker with this one's damage)
        fun stands(shares: List<Share>) = SharedLethal.completes(snap, assigned + shares.filter { it.amount > 0 }.map { Assignment(id, it.target, it.amount) }, helpers, by)
        val all = listOf(Share(target, n))
        return when (plan) {
            is Plan.Choice -> plan.copy(unblocked = Decision.AsUnblocked(least, only = plan.trampleTo == null), suggested = plan.suggested.takeIf(::stands) ?: all)
            is Plan.Fixed -> {
                val own = plan.assignments.map { Share(it.target, it.amount) }
                val lethal = own.mapNotNull { s -> (s.target as? TargetRef.Object)?.let { Share(it, SharedLethal.least(snap, id, it.id, assigned, helpers)) } }
                Plan.Choice(n, own.map { it.target }, lethal + least.dropLast(1).filter { l -> own.none { it.target == l.target } }, null,
                    own.takeIf { it.isNotEmpty() && stands(it) } ?: all, Decision.AsUnblocked(least, only = true), only = own)
            }
        }
    }

    // cr 58
    /** Who [attack]'s damage goes to as though it weren't blocked, in the order they get it: what it attacks (CR 510.1b), and with trample over
     * planeswalkers then the planeswalker's controller (CR 702.19c). */
    fun unblockedTargets(snap: Snapshot, attack: Attacker): List<TargetRef> = listOfNotNull(struck(snap, attack),
        trampledWalker(snap, attack)?.let { snap.board.controller(it) }?.let { TargetRef.Player(it) })

    private fun ownAssignmentOf(snap: Snapshot, id: ObjectId, assigned: List<Assignment>, helpers: List<SharedLethal.Helper>): Plan {
        val s = snap.state
        val combat = s.combat!!
        val n = amount(snap, id)
        if (n <= 0) return Plan.Fixed(emptyList())
        val attack = combat.attackers.firstOrNull { it.id == id }
        if (attack != null) {
            val target = struck(snap, attack)
            // mh2: trample over planeswalkers (CR 702.19c): beyond lethal damage to the attacked planeswalker, the rest may go to its controller
            val walker = trampledWalker(snap, attack)
            val walkerController = walker?.let { snap.board.controller(it) }?.let { TargetRef.Player(it) }
            // CR 510.1b: unblocked, to what it attacks
            if (!attack.blocked) return if (walker != null && walkerController != null) divide(snap, id, n, emptyList(), walkerController, assigned, helpers, walker)
                else Plan.Fixed(listOfNotNull(target?.let { Assignment(id, it, n) }))
            val blockers = blockersOf(snap, attack)
            val tramples = trample(snap, id)
            if (walker != null && walkerController != null) {
                // cr 33, CR 702.19c: with no more than lethal damage for the only blocker, all of it
                if (blockers.size == 1 && blockers.single() != walker && n <= SharedLethal.least(snap, id, blockers.single(), assigned, helpers)) return Plan.Fixed(listOf(Assignment(id, TargetRef.Object(blockers.single()), n)))
                // cr 53: one that is a creature blocking this attacker gets damage as a blocker does, whatever the others have
                return divide(snap, id, n, blockers, walkerController, assigned, helpers, walker)
                    .let { if (it is Plan.Choice && walker !in blockers) it.copy(walker = TargetRef.Object(walker)) else it }
            }
            return when {
                // CR 510.1c, 702.19d: blocked with no blockers left: no damage, unless it has trample
                blockers.isEmpty() -> Plan.Fixed(if (tramples && target != null) listOf(Assignment(id, target, n)) else emptyList())
                blockers.size == 1 && !tramples -> Plan.Fixed(listOf(Assignment(id, TargetRef.Object(blockers.single()), n)))
                else -> divide(snap, id, n, blockers, if (tramples) target else null, assigned, helpers)
            }
        }
        // CR 510.1d: a blocker's damage goes to what it blocks
        val blocks = combat.blockers.firstOrNull { it.id == id }?.attackers.orEmpty().filter { onBattlefield(s, it) }
        return when (blocks.size) {
            0 -> Plan.Fixed(emptyList())
            1 -> Plan.Fixed(listOf(Assignment(id, TargetRef.Object(blocks.single()), n)))
            else -> divide(snap, id, n, blocks, null, assigned, helpers)
        }
    }

    /** Damage among several creatures, or among a blocker and the attacked player or planeswalker with trample: divided
     * as its controller chooses (CR 510.1c–d, 702.19b), even when there is enough for lethal damage to each; fixed only
     * when one division is legal (one blocker and no more than lethal damage for it). The suggestion gives lethal damage
     * to each in turn, then the rest to the defender with trample, else to the last; short of that, the rest to the
     * next. cr 51: [helpers] assign theirs after it: what each needs from this one is what they can't give it, and what an earlier assignment
     * needs from this one comes first in the suggestion ([SharedLethal]). [walker]: the attacked planeswalker trampled over after [blockers]. */
    private fun divide(snap: Snapshot, source: ObjectId, n: Int, blockers: List<ObjectId>, trampleTo: TargetRef?, assigned: List<Assignment>,
                       helpers: List<SharedLethal.Helper>, walker: ObjectId? = null): Plan {
        val creatures = (blockers + listOfNotNull(walker)).distinct()
        val lethal = creatures.map { Share(TargetRef.Object(it), SharedLethal.least(snap, source, it, assigned, helpers, blocker = it in blockers, walker = it == walker)) }
        if (creatures.size == 1 && (trampleTo == null || n <= lethal.single().amount)) {
            return Plan.Fixed(listOf(Assignment(source, TargetRef.Object(creatures.single()), n)))
        }
        val owed = SharedLethal.owed(snap, source, n, assigned, helpers, assigner(snap, source))
        if (helpers.isEmpty() && owed.values.sum() == n) return Plan.Fixed(owed.map { (id, share) -> Assignment(source, TargetRef.Object(id), share) })
        var left = n - owed.values.sum()
        val suggested = creatures.map { id ->
            val first = owed[id] ?: 0
            val lethalAlone = need(snap, id, assigned.filter { it.source != source }, blocker = id in blockers, walker = id == walker).from(has(snap, source, Mechanic.Deathtouch))
            Share(TargetRef.Object(id), first + minOf(left, (lethalAlone - first).coerceAtLeast(0)).also { left -= it })
        }.toMutableList()
        if (left > 0) {
            if (trampleTo != null) suggested += Share(trampleTo, left)
            else suggested[suggested.lastIndex] = suggested.last().copy(amount = suggested.last().amount + left)
        }
        return Plan.Choice(n, lethal.map { it.target } + listOfNotNull(trampleTo), lethal, trampleTo, suggested)
    }

    private fun merge(list: List<Assignment>): List<Assignment> =
        list.groupBy { it.source to it.target }.map { (k, v) -> Assignment(k.first, k.second, v.sumOf { it.amount }) }

    fun stillAttackable(snap: Snapshot, target: TargetRef): Boolean = when (target) {
        is TargetRef.Player -> !snap.state.player(target.id).lost
        // CR 506.4c, 510.1b: a planeswalker that left the battlefield or stopped being one takes no damage
        is TargetRef.Object -> onBattlefield(snap.state, target.id) &&
            snap.view[target.id]?.characteristics?.let { it.isType(CardType.Planeswalker) || it.isType(CardType.Battle) } == true
    }

    /** Asks for the next assignment with a choice, or deals all the damage. */
    private fun continueAssigning(recorder: Recorder, action: TurnAction.CombatDamage): Progress {
        val next = action.attackers.firstOrNull() ?: return deal(recorder, action)
        val snap = Snapshot(recorder.state)
        val plan = when (val p = assignmentOf(snap, next, action.assigned, action.attackers.drop(1))) {
            is Plan.Choice -> p
            is Plan.Fixed -> return continueAssigning(recorder, action.copy(assigned = action.assigned + p.assignments, attackers = action.attackers.drop(1)))
        }
        // CR 702.22j, k: banding gives the assignment to the other player
        val player = assigner(snap, next)
        val decision = Decision.Divide(decisionId(recorder.state, player, "combat-damage:$next"), player, next, plan.amount,
            (plan.among + plan.unblocked?.least.orEmpty().map { it.target }).distinct(), minEach = 0, lethal = plan.lethal, suggested = plan.suggested, unblocked = plan.unblocked)
        return Progress.Waiting(Pending(decision, Continuation.TurnBased(action)))
    }

    /** The answer to a damage assignment (CR 510.1c–d, 702.19b): it must use all the damage, only on those it may go
     * to, and with trample the defender gets damage only once each blocker has lethal damage. */
    fun resume(recorder: Recorder, continuation: Continuation.TurnBased, answer: Answer?): Progress {
        val action = continuation.action as TurnAction.CombatDamage
        if (answer == null) return assignAgain(recorder, action)
        val source = action.attackers.first()
        val snap = Snapshot(recorder.state)
        val plan = assignmentOf(snap, source, action.assigned, action.attackers.drop(1)) as? Plan.Choice ?: throw IllegalStateException("No choice for $source")
        val shares = (answer as? Answer.Division)?.shares ?: throw IllegalArgumentException("Expected a division of damage")
        val among = (plan.among + plan.unblocked?.least.orEmpty().map { it.target }).distinct()
        require(shares.all { it.target in among && it.amount >= 0 }) { "Damage goes only to $among" }
        require(shares.map { it.target }.distinct().size == shares.size) { "Each one once" }
        require(shares.sumOf { it.amount } == plan.amount) { "Assign all ${plan.amount} damage" }
        val given = shares.filter { it.amount > 0 }
        // mom: as though it weren't blocked (CR 510.1c); else its own assignment
        if (plan.unblocked?.allows(given) != true) {
            plan.only?.let { only -> require(given.toSet() == only.filter { it.amount > 0 }.toSet()) { "Damage as assigned: $only, or all past the blockers" } }
            require(given.all { it.target in plan.among }) { "All the damage or none past the blockers" }
            plan.walker?.let { w ->
                val blockersLethal = plan.lethal.all { l -> l.target == w || shares.filter { it.target == l.target }.sumOf { it.amount } >= l.amount }
                require(given.none { it.target == w } || blockersLethal) { "Trample over planeswalkers: the planeswalker gets damage only after lethal damage to each blocker (CR 702.19c)" }
            }
            plan.trampleTo?.let { defender ->
                val toDefender = shares.filter { it.target == defender }.sumOf { it.amount }
                val allLethal = plan.lethal.all { l -> shares.filter { it.target == l.target }.sumOf { it.amount } >= l.amount }
                require(toDefender == 0 || allLethal) { "Trample: the defender gets damage only after lethal damage to each blocker (CR 702.19b)" }
            }
        }
        val assignments = shares.filter { it.amount > 0 }.map { Assignment(source, it.target, it.amount) }
        // cr 51, CR 510.1e: the total has to be legal once the rest have assigned theirs
        val by = assigner(snap, source)
        require(SharedLethal.completes(snap, action.assigned + assignments, SharedLethal.helpers(snap, action.attackers.drop(1), by), by)) {
            "Trample: each creature or planeswalker trampled over needs lethal damage from your attackers together (CR 510.1e, 702.19b)" }
        return continueAssigning(recorder, action.copy(assigned = action.assigned + assignments, attackers = action.attackers.drop(1)))
    }

    // cr 49
    /** A player left the game while combat damage was being assigned: nothing is assigned to them (CR 800.4e) or by and to what left with them
     * (CR 800.4a); the creatures that had assigned damage to what is gone assign theirs again, as do all of them when one that had is gone (what
     * it assigned counted as lethal damage, CR 702.19b). The other divisions stand. */
    private fun assignAgain(recorder: Recorder, action: TurnAction.CombatDamage): Progress {
        val s = recorder.state
        val combat = s.combat ?: return Progress.Done
        val fighting = (combat.attackers.map { it.id } + combat.blockers.map { it.id }).filter { onBattlefield(s, it) }.toSet()
        fun gone(t: TargetRef) = when (t) {
            is TargetRef.Player -> s.player(t.id).lost
            is TargetRef.Object -> !onBattlefield(s, t.id)
        }
        val sources = action.assigned.map { it.source }.distinct()
        val waiting = action.attackers.filter { it in fighting }
        val again = if (sources.any { it !in fighting }) sources.filter { it in fighting }
            else sources.filter { id -> action.assigned.any { it.source == id && gone(it.target) } }
        val standing = action.assigned.filter { it.source in fighting && it.source !in again }
        // cr 51: or all, when the rest can't make lethal any more what they trampled over (CR 510.1e)
        val snap = Snapshot(s)
        val stands = standing.map { assigner(snap, it.source) }.distinct().all { by ->
            SharedLethal.completes(snap, standing, SharedLethal.helpers(snap, again + waiting, by), by) }
        return continueAssigning(recorder, if (stands) action.copy(assigned = standing, attackers = again + waiting)
            else action.copy(assigned = emptyList(), attackers = sources.filter { it in fighting } + waiting))
    }

    /** CR 510.2, 120.3: all combat damage at once, as one damage event through the event pipeline (prevention,
     * replacements, results, lifelink: [arcanum.engine.action.Actions.damage]); a replacement order to choose waits
     * ([Continuation.Event]). */
    private fun deal(recorder: Recorder, action: TurnAction.CombatDamage): Progress {
        val list = action.assigned.filter { it.amount > 0 }
        if (list.isEmpty()) return Progress.Done
        val dealt = list.map { DamageDealt(it.source, it.target, it.amount, combat = true) }
        return arcanum.engine.action.Events.run(recorder, arcanum.engine.action.PlannedEvent.Damage(dealt, recorder.state.turn.active))
    }
}
