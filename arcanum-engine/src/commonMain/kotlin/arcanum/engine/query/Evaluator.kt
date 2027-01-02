package arcanum.engine.query

import arcanum.engine.change.plusSaturated
import arcanum.engine.change.sumSaturated
import arcanum.engine.change.timesSaturated
import arcanum.engine.state.mutations
import arcanum.engine.state.copyOfCard
import arcanum.engine.state.dealtCombatDamage
import arcanum.engine.state.dealtDamage
import arcanum.engine.state.goadedBy
import arcanum.engine.state.faceParts
import arcanum.engine.state.prepareSpellOf
import arcanum.engine.state.protector
import arcanum.engine.state.status
import arcanum.api.Ability
import arcanum.api.AbilityKind
import arcanum.api.CardType
import arcanum.api.CardTypeRef
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.ManaSymbol
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Status
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.isManaAbility
import arcanum.engine.state.Bindings
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PayOutcome
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TriggerEvent
import arcanum.engine.view.givenBy
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.Characteristics
import arcanum.engine.view.Subtypes
import arcanum.engine.view.SubtypeKind

/**
 * What the evaluator reads about objects: their characteristics as far as they are worked out (part-way through the
 * layers, or the final view) and their controllers. Off the battlefield and the Stack an object has no controller and
 * its owner answers for it (CR 108.4a).
 */
internal interface Board {
    val state: GameState
    fun characteristics(id: ObjectId): Characteristics?
    fun controller(id: ObjectId): PlayerId?

    /** Last known information of an object that has left its zone (CR 608.2h, 603.10): null for a current object. */
    fun snapshot(id: ObjectId): arcanum.engine.state.ObjectSnapshot? = Lki.find(state, id)

    /** The zone of an object that doesn't exist yet but is being tested as it would be (CR 614.12): an entering token. */
    fun proposedZone(id: ObjectId): Zone? = null

    // cr 94
    /** Whether [id] is about to enter the battlefield and is tested as the permanent it will be there (CR 614.12), wherever it is now. */
    fun entering(id: ObjectId): Boolean = false

    /** cr 14: how an object that doesn't exist yet was cast: a token a copy of a spell becomes (CR 707.10, 608.3f). */
    fun castFacts(id: ObjectId): arcanum.engine.state.CastFacts? = null

    /** cr 14: the card types [id], about to enter the battlefield, has there from its copiable values, ignoring type-changing effects (a copy effect
     * isn't one, CR 613.1a, d; 702.44a); null: its own as printed. */
    fun enteringTypes(id: ObjectId): List<CardType>? = null

    /** reaudit cr 07: the objects of the zone change whose replacements are being applied (CR 614.13a, b): an effect applied as a permanent
     * enters can't choose them, and cards milled or exiled from the top of a library leave out those entering the battlefield from it. */
    val changingZones: Set<ObjectId> get() = emptySet()

    // cr 20
    /** Whether [id], a merged permanent that is a token, is tested for its components that are cards (CR 731.3e: what applies to a "card" being
     * put into a zone applies to those). */
    fun testedAsCard(id: ObjectId): Boolean = false

    // dtk chunk 08b
    /** The abilities face-down permanent [id] would have if it were face up now (CR 702.37e, 708.8); none for a board without a view. */
    fun faceUpAbilities(id: ObjectId): List<arcanum.engine.view.AbilityInstance> = emptyList()

    /** Told before a power or toughness is read: the layer system tracks which effects read them (CR 613.8a). */
    fun readingPowerToughness() {}

    /** Told before the tagged events (D33) are read, or last known information found in them: a view that read none
     * stays the same while only events are added ([arcanum.engine.view.ViewCache]). */
    fun readingLog() {}

    // cr 46
    /** What a permanent entered the battlefield as is read from an event that doesn't say it isn't what is printed on it
     * ([arcanum.engine.change.Move.entered]), as an event just made doesn't yet. */
    fun readingEntered() {}

    /** eoe: whether a rule matching [mechanic] applies to [id] in the finished view (false part-way through the layers). */
    fun hasMechanic(id: ObjectId, mechanic: (arcanum.api.Mechanic) -> Boolean): Boolean = false

    /** dft: the rules that apply to [id] in the finished view (none part-way through the layers). */
    fun mechanicsOf(id: ObjectId): List<arcanum.api.Mechanic> = appliedMechanicsOf(id).map { it.mechanic }

    /** m21 fixes: [mechanicsOf] with where each comes from, for evaluating them as their source does. */
    fun appliedMechanicsOf(id: ObjectId): List<arcanum.engine.view.AppliedMechanic> = emptyList()

    // m14 fixes
    /** What applies to [player], with where each comes from; none for a board without a view. */
    fun appliedMechanicsOf(player: PlayerId): List<arcanum.engine.view.AppliedMechanic> = emptyList()

    /** lci: its base power (CR 208.4b), its power after layer 7b; null when not worked out (then its power is read). */
    fun basePower(id: ObjectId): Int? = null

    /** thb fixes: the static abilities of [id] that modify devotion as they are after copy, control and text-changing effects (layers 1–3),
     * for every count of devotion alike (CR 700.5a: before any other effect that modifies characteristics, so an ability-removing effect
     * doesn't take them away); null while layer 3 isn't done yet: then read from its characteristics. */
    fun devotionAbilities(id: ObjectId): List<arcanum.engine.view.AbilityInstance>? = null

    /** isd: the object whose ability created the token [id], from its copiable values (a copy of a token has the original's, CR 201.5a). */
    fun createdBy(id: ObjectId): ObjectId? = state.obj(id)?.let { o -> o.statuses.filterIsInstance<arcanum.engine.state.ObjectStatus.CreatedBy>().firstOrNull()?.source }
}

/**
 * Who "you", "this" and the other references of a definition are while it is evaluated (CR 109.5, D19): [you] the
 * controller, [self] the object the ability is on, [names] the names in scope (a Stack item's targets and choices, an
 * effect object's frozen names, a resolution's binds), [affected] / [affectedPlayer] the object or player a static
 * ability's mechanics are applied to, [tested] / [testedPlayer] what a filter is testing.
 */
internal data class Context(
    val you: PlayerId,
    val self: ObjectId? = null,
    val names: Bindings = Bindings.EMPTY,
    val affected: ObjectId? = null,
    val affectedPlayer: PlayerId? = null,
    val tested: ObjectId? = null,
    val testedPlayer: PlayerId? = null,
    val slotPlayer: PlayerId? = null,
    val holder: PlayerId? = null,
    val event: TriggerEvent? = null,
    val stackItem: StackItem? = null,
    /** The share of a divided amount for the target being affected (CR 601.2d). */
    val dividedShare: Int? = null,
    /** The card memory an "as enters" step has set on the object entering as ctx.self, not yet on its object (CR 614.12). */
    val enteringMemory: Bindings? = null,
    // dsk gaps
    /** Cards not on the Stack or the battlefield are tested as the spell they would be if cast from where they are
     * (CR 601.2a): [ObjectFilter.WasCast] from their zone, a spell, controlled by [you]. For alternative costs given to
     * spells cast from a zone and to the next spells cast. */
    val prospectiveCast: Boolean = false,
    /** SQNUTD fix: with [prospectiveCast], the player who would cast the card (CR 601.2a: the spell's controller), when it isn't
     * [you] ("Your opponents can't cast spells …" is tested with "you" its controller on a card an opponent would cast). */
    val caster: PlayerId? = null,
    /** reaudit cr 09: the X [tested] is judged with, as a value its caster could announce for it (CR 601.3a, 202.3e), wherever it is. */
    val prospectiveX: Int? = null,
    /** mkm fix: the object an event of the history is read as, as it was at that event (CR 603.4: "if a face-down creature entered
     * … this turn" is about the creature as it entered, not as it is now): its controller and its statuses; its characteristics then are the
     * board's ([arcanum.engine.trigger.Entered]). */
    val asOf: GameObject? = null,
    // reaudit2 fixes 05
    /** The permanents that left the battlefield in the event a leaves-the-battlefield trigger is being matched against: still on
     * it, as they last existed, since the game looks back at the objects as they were just before the event ("the greatest power
     * among creatures that player controls" as creatures die at once, CR 603.10a). */
    val lookedBack: List<ObjectId> = emptyList(),
    // trk fixes
    /** The object whose static ability gives the keyword a spell is being cast with ("each card in your graveyard has beam me up"):
     * [Objects.Granter] in that permission's cost (CR 702.196b). */
    val granter: ObjectId? = null,
    // cr 18
    /** What the ability read here comes from, when it isn't on the Stack yet ([stackItem] says it then): a keyword's trigger counts only the
     * payments made for that instance of the keyword ([arcanum.engine.state.PaidCost.instance]). */
    val origin: arcanum.engine.view.AbilityOrigin? = null,
)

/**
 * Works out what the definition building blocks of arcanum-api mean in a game: [Objects], [Players], [ObjectFilter],
 * [PlayerFilter], [Value], [Condition] and the colour/type references. Shared by the view, and by casting,
 * resolution and triggers.
 *
 * "This turn" questions ([ObjectFilter.ThisTurn], [Condition.HappenedThisTurn], [Value.EventsThisTurn],
 * [Value.SpellsCastBefore]) read the tagged events through [History].
 */
internal class Evaluator(val board: Board, val ctx: Context) {
    private val state: GameState get() = board.state

    /** rvr fixes: whether [attachment] could legally be attached to the permanent [host] as both are (CR 701.3b): an Aura as its enchant
     * abilities allow (CR 303.4d), an Equipment to a creature or as its abilities allow (CR 301.5c), a Fortification to a land (CR 301.6),
     * not to itself or to a permanent with protection from it (CR 702.16c, d); cr 40: nothing else, nor a battle or a creature but an Equipment with
     * reconfigure (CR 303.4d, 301.5c, 301.6, 310.10, 701.3b). */
    private fun attachable(attachment: ObjectId, host: ObjectId): Boolean {
        // m14 chunk 02: an attachment that has left can't be attached to anything (CR 400.7)
        if (attachment == host || state.obj(attachment) == null || state.obj(host)?.let { it.zone == Zone.Battlefield && !it.phasedOut } != true) return false
        val a = board.characteristics(attachment) ?: return false
        val h = board.characteristics(host) ?: return false
        val owner = board.controller(attachment) ?: return false
        val e = Evaluator(board, Context(owner, attachment))
        val mechanics = attachingRules(attachment, a)
        val legal = when {
            a.isType(CardType.Battle) -> false
            a.hasSubtype(Subtype("Aura")) -> !a.isType(CardType.Creature) && mechanics.filterIsInstance<arcanum.api.Mechanic.CanEnchant>().all { m ->
                when (val what = m.what) {
                    is arcanum.api.TargetKind.Objects -> e.matches(what.filter, host)
                    is arcanum.api.TargetKind.Either -> e.matches(what.objects, host)
                    is arcanum.api.TargetKind.Players -> false
                }
            }
            else -> arcanum.engine.sba.StateBasedActions.equipsOrFortifies(a.subtypes, a.isType(CardType.Creature), a.hasKeyword(arcanum.api.Keyword.Reconfigure), h) {
                mechanics.filterIsInstance<arcanum.api.Mechanic.CanAttachTo>().any { e.matches(it.what, host) }
            }
        }
        // m21 fixes: each protection judged as its own ability sees it (its controller, source and names: a granted keyword reads its
        // granter's choice, CR 607.2d), as targeting and state-based actions do
        // dtk chunk 07: "can be attached only to ..."
        val allowed = mechanics.filterIsInstance<arcanum.api.Mechanic.CanAttachOnlyTo>().all { e.matches(it.what, host) }
        return legal && allowed && board.appliedMechanicsOf(host).none { applied ->
            val p = applied.mechanic as? arcanum.api.Mechanic.Protection ?: return@none false
            Evaluator(board, Context(applied.controller, applied.source ?: host, applied.names)).matches(p.from, attachment)
        }
    }

    // m14 fixes
    /** What [attachment] says of what it can be attached to, among its mechanics: a card that isn't on the battlefield is judged by its own
     * abilities, as it will be there (CR 303.4f, i, 301.5e). */
    private fun attachingRules(attachment: ObjectId, c: Characteristics): List<arcanum.api.Mechanic> =
        if (state.obj(attachment)?.zone == Zone.Battlefield) board.mechanicsOf(attachment)
        else c.abilities.flatMap { a ->
            when (val ability = a.ability) {
                is Ability.Static -> ability.mechanics
                is arcanum.api.Keyword.Enchant -> listOf(arcanum.api.Mechanic.CanEnchant(ability.what))
                else -> emptyList()
            }
        }

    /** Whether the Aura [attachment] could legally be attached to [player] as both are (CR 303.4, 701.3b): each of its enchant abilities allows
     * the player, who has no protection from it (CR 702.16c); no Aura that's also a creature (CR 303.4d) or a battle (CR 310.10). */
    private fun attachable(attachment: ObjectId, player: PlayerId): Boolean {
        if (state.obj(attachment) == null || state.player(player).lost) return false
        val a = board.characteristics(attachment) ?: return false
        if (!a.hasSubtype(Subtype("Aura")) || a.isType(CardType.Creature) || a.isType(CardType.Battle)) return false
        val e = Evaluator(board, Context(board.controller(attachment) ?: return false, attachment))
        return attachingRules(attachment, a).filterIsInstance<arcanum.api.Mechanic.CanEnchant>().all { m ->
            when (val what = m.what) {
                is arcanum.api.TargetKind.Players -> e.matches(what.filter, player)
                is arcanum.api.TargetKind.Either -> e.matches(what.players, player)
                is arcanum.api.TargetKind.Objects -> false
            }
        } && board.appliedMechanicsOf(player).none { applied ->
            val p = applied.mechanic as? arcanum.api.Mechanic.Protection ?: return@none false
            Evaluator(board, Context(applied.controller, applied.source, applied.names)).matches(p.from, attachment)
        }
    }

    fun with(ctx: Context) = Evaluator(board, ctx)

    /** [value] with [Objects.Tested] as [id]; a value that doesn't name it is read as it is. */
    private fun valueTesting(id: ObjectId, value: arcanum.api.Value): Int =
        if (ctx.tested == id || !namesTested(value)) value(value) else with(ctx.copy(tested = id)).value(value)
    private fun namesTested(value: arcanum.api.Value): Boolean = value is arcanum.api.Value.Of && value.objects == arcanum.api.Objects.Tested ||
        // eld chunk 04c: a count of objects of the tested object's controller or owner ("mana value less than or equal to the number of cards in its
        // controller's graveyard": the graveyard of the object tested, CR 404.1)
        value is arcanum.api.Value.Count && (value.objects as? Objects.Each)?.filter?.let(::filterNamesTested) == true ||
        // reaudit2 fixes 05: the greatest of a value for the tested object's controller or owner ("the greatest power among creatures that
        // player controls", the player being the tested creature's controller, CR 603.10a)
        value is arcanum.api.Value.GreatestFor && playersNameTested(value.players) ||
        value is arcanum.api.Value.LeastFor && playersNameTested(value.players)

    private fun filterNamesTested(filter: ObjectFilter): Boolean = when (filter) {
        is ObjectFilter.And -> filter.all.any(::filterNamesTested)
        is ObjectFilter.Or -> filter.any.any(::filterNamesTested)
        is ObjectFilter.Not -> filterNamesTested(filter.filter)
        is ObjectFilter.OwnedBy -> playerFilterNamesTested(filter.players)
        is ObjectFilter.ControlledBy -> playerFilterNamesTested(filter.players)
        else -> false
    }

    /** xln fixes: this evaluator reading [Objects.Tested] as [id] when [players] name it and no enclosing filter or value has bound it ("a spell
     * they don't own", "from their hand" in a cast trigger: the spell's controller, its caster as it is cast, CR 601.2a); once bound it stays
     * the outer object ("the number of cards in its controller's graveyard" counts the graveyard of the object measured, CR 404.1). */
    private fun testing(id: ObjectId, players: arcanum.api.PlayerFilter): Evaluator =
        if (ctx.tested == null && playerFilterNamesTested(players)) with(ctx.copy(tested = id)) else this

    private fun playerFilterNamesTested(filter: arcanum.api.PlayerFilter): Boolean =
        (filter as? arcanum.api.PlayerFilter.Is)?.players?.let(::playersNameTested) == true

    private fun playersNameTested(players: Players): Boolean =
        players is Players.ControllerOf && players.objects == Objects.Tested || players is Players.OwnerOf && players.objects == Objects.Tested

    // ---- Objects

    /** cr 04, CR 713.8e, 731.3: how many [ids] are among [what] moved ("for each creature exiled this way"): the cards one merged or melded
     * permanent became count as the one object that moved, unless it is cards that are counted. */
    private fun counted(ids: List<ObjectId>, what: Objects): Int = if (ids.size < 2 || !mergedMoved(what)) ids.size else Merges.units(state, ids).size

    /** cr 44, CR 713.8e: whether [what] was named by the event in which a merged or melded permanent among them moved ([arcanum.engine.state.NamedValue.Objects.merged]),
     * and not as cards. Cards named later, revealed or chosen where they lie, are separate cards though they left the battlefield together. */
    fun mergedMoved(what: Objects): Boolean = when (what) {
        is Objects.Bound -> (ctx.names[what.name] as? arcanum.engine.state.NamedValue.Objects)?.merged == true
        is Objects.Where -> mergedMoved(what.objects) && !asksForCards(what.filter)
        else -> false
    }

    private fun asksForCards(filter: ObjectFilter): Boolean = when (filter) {
        is ObjectFilter.Category -> filter.category == arcanum.api.ObjectCategory.Card
        is ObjectFilter.And -> filter.all.any(::asksForCards)
        else -> false
    }

    fun objects(objects: Objects): List<ObjectId> = when (objects) {
        Objects.Self -> listOfNotNull(ctx.self)
        // A spell's own static ability reads the spell's chosen targets ("costs {1} less if it targets a tapped creature",
        // CR 601.2f: the total cost is determined after the targets are chosen)
        is Objects.Target -> ctx.names[objects.slot]?.let { boundObjects(it) }
            ?: ctx.self?.let { s -> state.stackItems[s]?.targets?.get(objects.slot)?.filterIsInstance<TargetRef.Object>()?.map { it.id } }.orEmpty()
        // spm: a name a keyword's cost made for the spell is kept by the permanent it became ("the returned creature")
        is Objects.Bound -> boundObjects(ctx.names[objects.name]
            ?: selfMemory(objects.name).takeIf { objects.name in arcanum.api.KeywordExpansions.COST_NAMES }
            // snc fixes: and, for a spell's own triggered ability while it is on the Stack ("When you cast this spell"), the spell's
            ?: ctx.self?.takeIf { objects.name in arcanum.api.KeywordExpansions.COST_NAMES }?.let { state.stackItems[it]?.names?.get(objects.name) })
        is Objects.Remembered -> remembered(objects).let { ids ->
            if (objects.key != Objects.Remembered.EXILED && objects.key != Objects.Remembered.IMPRINTED) ids
            else ids.filter { state.obj(it) != null || takenFromExileByThis(it) }
        }
        // inr chunk 05: an effect that outlasts its trigger finds the event's objects by name ("it doesn't untap during its controller's
        // next untap step" after an attack trigger)
        is Objects.EventObject -> ctx.event?.objects?.filter { it.role == objects.role }?.flatMap { it.ids }
            ?: (ctx.names[eventObjects(objects.role)] as? arcanum.engine.state.NamedValue.Objects)?.ids.orEmpty()
        // ecl: an Aura sacrificed to pay its own ability's cost still names what it was attached to (CR 608.2h)
        is Objects.AttachedTo -> objects(objects.of).mapNotNull { ((state.obj(it)?.attachedTo ?: lki(it)?.attachedTo) as? TargetRef.Object)?.id }
        // tla: in an ability another object's static ability gives, that object (CR 113.10)
        Objects.Granter -> listOfNotNull((ctx.stackItem?.origin as? arcanum.engine.view.AbilityOrigin.FromAbility)?.source ?: ctx.granter ?: ctx.self)
        // isd: in a token's ability, the object that created it while it is still that object (CR 201.5a, 400.7)
        Objects.Creator -> listOfNotNull(ctx.self?.let { board.createdBy(it) }?.takeIf { state.obj(it) != null })
        // The source's new object after a zone change: bound by a flow that knows the move, else found in the log
        // (only a source that has left has one: the log isn't read for one still there, so a view of "another creature" stays cached)
        Objects.SelfAfter -> ctx.names[SELF_AFTER]?.let { boundObjects(it) }
            // cr 46: an ability that triggered on this card itself put into a graveyard or exile "from anywhere", where it is, already is
            // the new object's (CR 603.6c, 603.10)
            ?: ctx.self?.let { self ->
                when {
                    state.obj(self) == null -> { board.readingLog(); Lki.newObjects(state, self) }
                    zoneOf(self) != Zone.Battlefield && ctx.event?.objects.orEmpty().any { it.role == arcanum.api.EventRole.After && self in it.ids } -> listOf(self)
                    else -> emptyList()
                }
            }.orEmpty()
        Objects.Tested -> listOfNotNull(ctx.tested)
        // snc: the resolving activated ability, for what was spent to activate it (CR 602.2b)
        Objects.ThisAbility -> listOfNotNull(ctx.stackItem?.id)
        is Objects.AttackedBy -> {
            objects(objects.attackers).toSet().mapNotNull { (attackOf(it)?.target as? TargetRef.Object)?.id }
        }
        is Objects.AttachmentsOf -> {
            val hosts = objects(objects.of).toSet()
            // fin: a host that has left the battlefield: what was attached to it as it last existed (CR 608.2h), those still unattached
            val gone = hosts.filter { state.obj(it)?.zone != Zone.Battlefield }.map { TargetRef.Object(it) }.toSet()
            val wereAttached = if (gone.isEmpty()) emptySet() else {
                board.readingLog()
                state.eventsOf(state.turn.number).filterIsInstance<arcanum.engine.change.Change.Attached>().filter { it.before in gone && it.after == null }
                    .map { it.id }.toSet()
            }
            val there = state.phasedIn.filter { id ->
                val a = state.obj(id)?.attachedTo
                ((a is TargetRef.Object && a.id in hosts) || (a == null && id in wereAttached)) && matches(objects.filter, id)
            }
            // thb chunk 09b: and those that have left the battlefield since, as they last existed ("draw a card for each Aura you controlled
            // that was attached to it" after it died: the Auras went to the graveyard too, CR 704.5m, 608.2h); nothing acts on those (CR 400.7)
            val left = gone.flatMap { lki(it.id)?.attachments.orEmpty() }.filter { state.obj(it) == null && matches(objects.filter, it) }
            (there + left).distinct()
        }
        is Objects.Each -> each(objects.filter)
        is Objects.LibraryCards -> players(objects.of).flatMap { p ->
            // reaudit cr 07, CR 614.13b: not a card entering the battlefield from that library as this is done
            val library = state.cardsIn(Zone.Library, p).let { l -> if (board.changingZones.isEmpty()) l else l.filter { it !in board.changingZones } }
            val n = value(objects.count).coerceIn(0, library.size)
            if (objects.fromTop) library.take(n) else library.takeLast(n)
        }
        // vcube, CR 404.2: the last card put into a graveyard is its top one
        is Objects.TopOfGraveyard -> players(objects.of).mapNotNull { p -> state.cardsIn(Zone.Graveyard, p).lastOrNull { matches(objects.filter, it) } }
        // vcube, CR 701.38
        is Objects.MostVotes -> {
            val counts = (ctx.names[objects.vote] as? arcanum.engine.state.NamedValue.Objects)?.ids.orEmpty().groupingBy { it }.eachCount()
            val most = counts.values.maxOrNull()
            boundObjects(arcanum.engine.state.NamedValue.Objects(counts.filterValues { it == most }.keys.toList()))
        }
        is Objects.Union -> objects.parts.flatMap { objects(it) }.distinct()
        Objects.Affected -> listOfNotNull(ctx.affected)
        // CR 702.95b
        // lci: the source of an ability on the Stack (CR 113.7)
        is Objects.SourceOf -> objects(objects.of).mapNotNull { id -> state.stackItems[id]?.takeIf {
            it.kind == StackItemKind.Activated || it.kind == StackItemKind.Triggered }?.source }.distinct()
        is Objects.PairedWith -> objects(objects.of).mapNotNull { arcanum.engine.soulbond.Soulbond.partner(state, it) }.distinct()
        is Objects.LinkedTo -> boundObjects(selfMemory(objects.keyword.id)).let { linked ->
            // cr 11, CR 702.167c: "the exiled cards used to craft it" are cards still in exile: not a token exiled for it (CR 111.7), nor a
            // card that has left exile since, a new object (CR 400.7)
            if (objects.keyword != arcanum.api.Keyword.Craft.Kind) linked
            else linked.filter { id -> state.obj(id)?.let { it.zone == Zone.Exile && !it.token } == true }
        }
        is Objects.PaidWith -> objects(objects.of).flatMap { id ->
            boundObjects(facts(id)?.paidWith?.get(objects.way.toString()))
        }
        // Random picks are asked from the host (D25) by the resolution that needs them (Scope.objects)
        is Objects.Random -> error("\"At random\" objects are picked by the resolution that uses them (D25), not evaluated")
        is Objects.Where -> objects(objects.objects).filter { matches(objects.filter, it) }
        is Objects.Except -> {
            val minus = objects(objects.minus).toSet()
            objects(objects.base).filterNot { it in minus }
        }
    }

    /** Every object matching [filter] in the zones it names, else on the battlefield (the Stack for spells and
     * abilities); phased-out permanents are treated as though they don't exist (CR 702.26b). */
    fun each(filter: ObjectFilter): List<ObjectId> = inZonesOf(filter).filter { matches(filter, it) }

    private fun ownZones(filter: ObjectFilter): Set<Zone> = mixedZones(filter) ?: zonesIn(filter).ifEmpty { defaultZones(filter) }

    // m14 sweep
    /** The zones [each] looks in for [filter]. */
    fun looksIn(filter: ObjectFilter): Set<Zone> = ownZones(filter) + prospectiveZones(filter)

    /** The objects [each] looks at for [filter]: everything in the zones it names (the battlefield, or the Stack, when
     * it names none; both for "spell or creature", ecl). */
    fun inZonesOf(filter: ObjectFilter): List<ObjectId> {
        // rvr: "a card from their hand or a permanent they control": each alternative looks where it names, or where it would alone
        val own = ownZones(filter)
        val zones = own + prospectiveZones(filter)
        return zones.flatMap { zone ->
            when (zone) {
                Zone.Stack -> state.stack
                Zone.Battlefield -> state.battlefield.filter { state.obj(it)?.phasedOut != true } + ctx.lookedBack
                // emn chunk 01: in a zone the filter names, cards, not tokens or copies of cards (CR 109.2a); in one a spell could be cast from,
                // also the copy of a card that would be that spell (CR 109.2b, 707.12)
                Zone.Exile -> if (zone in own) state.cardsIn(zone, null) else state.exile
                Zone.Command -> state.command
                else -> state.players.flatMap { if (zone in own) state.cardsIn(zone, it.id) else state.zone(zone, it.id) }
            }
        }
    }

    /**
     * Whether [id] matching [filter] depends on what card it is (I-D18): with its identity unknown, it could
     * match and could fail to. Parts about what the card is (types, colours, name, abilities, keywords, P/T, mana value,
     * sharing a quality) could go either way; the rest (zone, owner, controller, status, counters, what it targets, a
     * card or a token, events) is read as it is.
     */
    fun identityDecides(filter: ObjectFilter, id: ObjectId): Boolean = could(filter, id, true) && could(filter, id, false)

    /** Whether [filter] could be [result] for [id] whatever card it is. */
    private fun could(filter: ObjectFilter, id: ObjectId, result: Boolean): Boolean = when (filter) {
        is ObjectFilter.And -> if (result) filter.all.all { could(it, id, true) } else filter.all.any { could(it, id, false) }
        is ObjectFilter.Or -> if (result) filter.any.any { could(it, id, true) } else filter.any.all { could(it, id, false) }
        is ObjectFilter.Not -> if (filter.filter == IS_SELF) matches(filter, id) == result else could(filter.filter, id, !result)
        ObjectFilter.Any, is ObjectFilter.Is, is ObjectFilter.Category, is ObjectFilter.ControlledBy, is ObjectFilter.OwnedBy,
        is ObjectFilter.InZone, is ObjectFilter.AbilityOf, is ObjectFilter.WasCast, is ObjectFilter.WasPaid,
        is ObjectFilter.HasStatus, ObjectFilter.SummoningSick, ObjectFilter.Paired, is ObjectFilter.HasCounter, is ObjectFilter.Targets,
        is ObjectFilter.Blocking, is ObjectFilter.BlockedBy,
        is ObjectFilter.Attached, is ObjectFilter.ThisTurn, is ObjectFilter.ThisCombat -> matches(filter, id) == result
        else -> true
    }

    /** What [objects] keeps, also cards that have left exile since. */
    private fun remembered(objects: Objects.Remembered): List<ObjectId> =
        boundObjects(if (objects.ofCreator) creatorMemory(objects.key) else selfMemory(objects.key))

    /** bng sweep, CR 608.2h: whether the spell or ability resolving is itself what moved [id], which is gone, out of exile ("Put the exiled card into your
     * hand. You lose life equal to the exiled card's mana value."). */
    private fun takenFromExileByThis(id: ObjectId): Boolean {
        val item = ctx.stackItem?.id ?: return false
        board.readingLog()
        for (i in state.log.indices.reversed()) {
            val change = state.log[i].change as? arcanum.engine.change.Change.ZoneChange ?: continue
            if (change.moves.any { it.before.id == id }) return change.by?.item == item
        }
        return false
    }

    private fun boundObjects(value: NamedValue?): List<ObjectId> = when (value) {
        is NamedValue.Objects -> value.ids
        is NamedValue.Targets -> value.refs.mapNotNull { (it as? TargetRef.Object)?.id }
        is NamedValue.Spell -> listOf(value.item.id)
        else -> emptyList()
    }

    private fun boundPlayers(value: NamedValue?): List<PlayerId> = when (value) {
        is NamedValue.Players -> value.ids
        is NamedValue.Targets -> value.refs.mapNotNull { (it as? TargetRef.Player)?.id }
        else -> emptyList()
    }

    /** What the source remembers (D41); after it left its zone, what it remembered then (its last known information,
     * kept by the Stack item or the log): a leaves-the-battlefield ability still finds the cards its linked ability
     * exiled (CR 607.2a). An ability another object gave reads that object's memory first (m21 fixes: CR 607.1a, 607.2d, [GrantedMemory]);
     * one acquired by becoming a copy only what its own pair kept (CR 607.5). */
    private fun selfMemory(key: String): NamedValue? = ctx.enteringMemory?.get(key)
        ?: GrantedMemory.of(ctx.names)?.let { memoryOf(it, GrantedMemory.key(ctx.names, key)) }
        ?: ctx.self?.let { memoryOf(it, GrantedMemory.ownKey(ctx.names, key)) }

    private fun memoryOf(id: ObjectId, key: String): NamedValue? {
        val o = state.obj(id)
        return if (o != null) o.linked[key]
        else {
            board.readingLog()
            (board.snapshot(id)?.linked?.takeIf { it.values.isNotEmpty() } ?: Lki.memory(state, id))?.get(key)
        }
    }

    /** khm: what the object whose ability created the source (an emblem or token) keeps under [key]; after it left its zone, what it kept
     * then (linked abilities on two objects, CR 607.1d). */
    private fun creatorMemory(key: String): NamedValue? = ctx.self?.let { board.createdBy(it) }?.let { creator ->
        // cr 06: or under the pair of the ability that created it, one the creator had acquired (CR 607.5)
        fun kept(memory: arcanum.engine.state.Bindings) = memory[key] ?: memory.values.entries.lastOrNull { GrantedMemory.plainKey(it.key) == key }?.value
        state.obj(creator)?.linked?.let(::kept) ?: run {
            board.readingLog()
            (board.snapshot(creator)?.linked?.takeIf { it.values.isNotEmpty() } ?: Lki.memory(state, creator))?.let(::kept)
        }
    }

    /** The source's statuses; after it left its zone, those it had then (its last known information). */
    private fun selfStatuses(): List<arcanum.engine.state.ObjectStatus> = ctx.self?.let { self ->
        state.obj(self)?.statuses ?: run {
            board.readingLog()
            board.snapshot(self)?.statuses
        }
    }.orEmpty()

    /** iko fixes: the creatures that blocked [id] this combat just before it was removed from combat (left the battlefield, CR 506.4), from
     * the log; empty when it wasn't blocked this combat. */
    private fun blockedBefore(id: ObjectId, untilPhasedOut: Boolean = false): List<ObjectId> {
        if (state.combat == null) return emptyList()
        board.readingLog()
        for (i in state.log.indices.reversed()) {
            val logged = state.log[i].change
            if (untilPhasedOut && logged.phasesOut(id)) return emptyList()
            val change = logged as? arcanum.engine.change.Change.Combat ?: continue
            val before = change.before ?: return emptyList()
            if (before.attackers.any { it.id == id }) return before.blockers.filter { id in it.attackers }.map { it.id }
        }
        return emptyList()
    }

    /** dmu sweep: how [id] attacked this combat before it was removed from combat (left the battlefield, CR 506.4), from the log; null when it
     * didn't attack this combat. cr 43: with [untilPhasedOut] only when phasing out removed it: its latest phasing out is logged just before
     * the removal it causes ([arcanum.engine.combat.Combat.removeWhatLeft]), so one removed from combat earlier is null. */
    internal fun attackedBefore(id: ObjectId, untilPhasedOut: Boolean = false): arcanum.engine.state.Attacker? {
        if (state.combat == null) return null
        board.readingLog()
        for (i in state.log.indices.reversed()) {
            val logged = state.log[i].change
            if (untilPhasedOut && logged.phasesOut(id)) return null
            val change = logged as? arcanum.engine.change.Change.Combat ?: continue
            change.before?.attackers?.firstOrNull { it.id == id }?.let { return it }
            if (change.before == null) return null
        }
        return null
    }

    private fun arcanum.engine.change.Change.phasesOut(id: ObjectId): Boolean =
        this is arcanum.engine.change.Change.Status && this.id == id && after && flag == arcanum.engine.state.StatusFlag.PhasedOut

    // bng chunk 05a
    /** The creatures blocking [id] as it left the battlefield or phased out (CR 608.2h, 702.26b); none when it was removed from combat before that, or
     * is still there: that ended its being blocked (CR 506.4). */
    private fun blockersAsItLeft(id: ObjectId): List<ObjectId> = when {
        state.obj(id)?.phasedOut == true -> blockedBefore(id, untilPhasedOut = true)
        lki(id)?.blocked == true -> blockedBefore(id)
        else -> emptyList()
    }

    /** The attackers [id] was blocking as it left the battlefield or phased out, as [blockersAsItLeft]. */
    private fun blockedAsItLeft(id: ObjectId): List<ObjectId> = when {
        state.obj(id)?.phasedOut == true -> attackersBlockedBefore(id, untilPhasedOut = true)
        lki(id)?.blocking == true -> attackersBlockedBefore(id)
        else -> emptyList()
    }

    // cr 43
    /** How [id] is attacking (CR 506.3), or, when it left the battlefield or phased out while attacking, how it was as it last existed there
     * (CR 608.2h, 702.26b). Null for a creature that isn't attacking: one removed from combat attacks nothing, still on the battlefield or gone
     * since (CR 506.4); and null once the planeswalker or battle it attacks was removed from combat (CR 506.4c). */
    private fun attackOf(id: ObjectId): arcanum.engine.state.Attacker? =
        (state.combat?.attackers?.firstOrNull { it.id == id } ?: when {
            state.combat == null -> null
            state.obj(id)?.phasedOut == true -> attackedBefore(id, untilPhasedOut = true)
            lki(id)?.attacking == true -> attackedBefore(id)
            else -> null
        })?.takeIf { !it.targetRemoved }

    // ---- Players

    fun players(players: Players): List<PlayerId> = when (players) {
        Players.You -> listOf(ctx.you)
        // mkm chunk 02: as for objects, a spell's own static ability reads the players it targets ("costs {W}{U} more for each target beyond the
        // first", CR 601.2f)
        is Players.Target -> ctx.names[players.slot]?.let { boundPlayers(it) }
            ?: ctx.self?.let { s -> state.stackItems[s]?.targets?.get(players.slot)?.filterIsInstance<TargetRef.Player>()?.map { it.id } }.orEmpty()
        is Players.Bound -> boundPlayers(ctx.names[players.name])
        is Players.Remembered -> boundPlayers(selfMemory(players.key))
        // blb: the opponent chosen for a gift, kept by the permanent the spell became (CR 702.174a, 400.7d)
        is Players.ChosenAsCost -> objects(players.of).mapNotNull { facts(it)?.chosenPlayer }.distinct()
        // fin: in an effect a triggered ability created, "that player" is its event's player, kept as the effect began (CR 608.2h)
        Players.EventPlayer -> ctx.event?.players ?: (ctx.names[EVENT_PLAYERS] as? arcanum.engine.state.NamedValue.Players)?.ids.orEmpty()
        Players.EventController -> ctx.event?.controllers
            ?: (ctx.names[arcanum.engine.state.EffectObject.EVENT_CONTROLLERS] as? arcanum.engine.state.NamedValue.Players)?.ids.orEmpty()
        // dmu chunk 04: "its controller" of an object that has left its zone is its last known controller (CR 608.2h)
        // cr 33, CR 608.2h, 702.21a: an activated or triggered ability that has left the Stack too ("unless that player pays"), as it last existed there
        is Players.ControllerOf -> objects(players.objects).mapNotNull { controllerOf(it) ?: lki(it)?.controller ?: Lki.stackItem(state, it)?.controller }.distinct()
        is Players.OwnerOf -> objects(players.objects).mapNotNull { ownerOf(it) }.distinct()
        // reaudit2: a turn that goes on after its player left the game has no active player (CR 800.4j): "an opponent's turn" isn't one
        Players.Active -> listOf(state.turn.active).filterNot { state.player(it).lost }
        is Players.DefendingPlayerOf -> {
            val attackers = objects(players.attackers)
            // dmu sweep: one no longer attacking names the player it attacked before it was removed from combat (CR 508.5)
            // The controller of the planeswalker, or the protector of the battle (CR 506.2, 310.9d)
            // reaudit cr 01: the one defending against it as it began attacking a planeswalker or battle, also once that was removed from
            // combat (CR 802.2a)
            attackers.mapNotNull { id -> state.combat?.attackers?.firstOrNull { it.id == id } ?: attackedBefore(id) }
                .mapNotNull { it.defender ?: arcanum.engine.combat.Battles.defender(state, board, it.target) }.distinct()
                // cr 77, CR 508.5a: one defending player, whom the ability's controller chose ([arcanum.engine.resolution.Resolution.chooseDefending])
                .let { among -> if (among.size < 2 || players != DEFENDING_ATTACKERS) among
                    else (ctx.names[DEFENDING_PLAYER] as? arcanum.engine.state.NamedValue.Players)?.ids?.filter { it in among }?.ifEmpty { null } ?: among }
        }
        // mom: the player protecting each battle (CR 310.8)
        is Players.ProtectorOf -> objects(players.battles).mapNotNull { state.obj(it)?.protector }.distinct()
        // m20: the players attacked directly, not a planeswalker's controller or a battle's protector (CR 506.3)
        // reaudit cr 27, CR 508.6: only the active player declares attackers (CR 508.1)
        is Players.AttackedThisCombat -> if (state.turn.active !in players(players.by)) emptyList()
            else declaredAttackers().mapNotNull { (it.target as? TargetRef.Player)?.id }.distinct()
        is Players.AttackedBy -> objects(players.attackers).mapNotNull { (attackOf(it)?.target as? TargetRef.Player)?.id }.distinct()
        Players.Holder -> listOfNotNull(ctx.holder)
        Players.Tested -> listOfNotNull(ctx.testedPlayer)
        Players.SlotPlayer -> listOfNotNull(ctx.slotPlayer)
        // soi chunk 05: as for objects, a Curse that has left the battlefield still names the player it enchanted (CR 113.7a, 608.2h)
        is Players.AttachedTo -> objects(players.of).mapNotNull { ((state.obj(it)?.attachedTo ?: lki(it)?.attachedTo) as? TargetRef.Player)?.id }
        Players.Affected -> listOfNotNull(ctx.affectedPlayer)
        is Players.Each -> state.apnap().filter { matches(players.filter, it) }
    }

    fun matches(filter: PlayerFilter, player: PlayerId): Boolean = when (filter) {
        PlayerFilter.Any -> true
        PlayerFilter.You -> player == ctx.you
        // CR 102.2, 102.3: every other player is an opponent (no teams)
        PlayerFilter.Opponent -> player != ctx.you
        is PlayerFilter.Where -> with(ctx.copy(testedPlayer = player)).holds(filter.condition)
        is PlayerFilter.Is -> player in players(filter.players)
        is PlayerFilter.And -> filter.all.all { matches(it, player) }
        is PlayerFilter.Or -> filter.any.any { matches(it, player) }
        is PlayerFilter.Not -> !matches(filter.filter, player)
        is PlayerFilter.Has -> filter.designation in state.player(player).designations
        is PlayerFilter.Life -> compare(state.player(player).life, filter.comparison, value(filter.value))
        is PlayerFilter.ThisTurn -> History.happened(this, filter.event, player = player)
        // dmr fixes: the latest turn that player began (CR 800.4i); with 3+ players it can be older than last turn
        is PlayerFilter.LastTurn -> state.turn.turnStarted[player]?.let { History.happened(this, filter.event, player = player, turn = it) } ?: false
        is PlayerFilter.AttachableBy -> objects(filter.attachment).any { attachable(it, player) } // m14 fixes
    }

    // ---- Object filters

    /** thb chunk 08a: what effects that modify devotion add for [who] (CR 700.5a): the static abilities of permanents with
     * [arcanum.api.Mechanic.DevotionIncrease], as the permanents are after copy, control and text-changing effects
     * ([Board.devotionAbilities]: the same part-way through the layers, so a God's "isn't a creature" can read it, and in the finished
     * view, where an ability-removing effect has applied since), each counted once for each of [who] it affects. */
    private fun devotionIncrease(who: Set<PlayerId>): Int = state.phasedIn.sumOf { id ->
        (board.devotionAbilities(id) ?: characteristics(id)?.abilities.orEmpty()).sumOf { inst ->
            val static = inst.ability as? arcanum.api.Ability.Static
            val amount = static?.mechanics?.filterIsInstance<arcanum.api.Mechanic.DevotionIncrease>()?.sumOf { it.amount } ?: 0
            val affects = static?.affects as? arcanum.api.Affected.Players
            val controller = controllerOf(id)
            if (amount == 0 || affects == null || controller == null) 0 else {
                val e = with(Context(controller, id))
                if (static.condition?.let { e.holds(it) } == false) 0 else e.players(affects.players).count { it in who } * amount
            }
        }
    }

    /** thb sweep: the attackers [blocker] was blocking this combat just before it was removed from combat (it left the battlefield, CR
     * 506.4), from the log; empty when it wasn't blocking this combat. */
    private fun attackersBlockedBefore(blocker: ObjectId, untilPhasedOut: Boolean = false): List<ObjectId> {
        if (state.combat == null) return emptyList()
        board.readingLog()
        for (i in state.log.indices.reversed()) {
            val logged = state.log[i].change
            if (untilPhasedOut && logged.phasesOut(blocker)) return emptyList()
            val change = logged as? arcanum.engine.change.Change.Combat ?: continue
            val before = change.before ?: return emptyList()
            before.blockers.firstOrNull { it.id == blocker }?.let { return it.attackers }
        }
        return emptyList()
    }

    fun controllerOf(id: ObjectId): PlayerId? = board.controller(id)

    fun ownerOf(id: ObjectId): PlayerId? = state.obj(id)?.owner ?: state.stackItems[id]?.controller ?: lki(id)?.owner

    fun characteristics(id: ObjectId): Characteristics? = board.characteristics(id)

    /** snc fixes: whether [id] matched [filter] when its characteristics were [then] (a mana's source as it produced the mana,
     * CR 106.3); null: [matches] as it is. */
    fun matchesAsThen(filter: ObjectFilter, id: ObjectId, then: Characteristics?): Boolean =
        if (then == null) matches(filter, id) else Evaluator(arcanum.engine.trigger.CharacteristicsThenBoard(board, id, then), ctx).matches(filter, id)

    fun matches(filter: ObjectFilter, id: ObjectId): Boolean {
        val then = ctx.asOf?.takeIf { it.id == id }
        val o = then ?: state.obj(id)
        val c = characteristics(id)
        return when (filter) {
            ObjectFilter.Any -> true
            is ObjectFilter.And -> filter.all.all { matches(it, id) }
            is ObjectFilter.Or -> filter.any.any { matches(it, id) }
            // "another" is neither the source nor the new object it became (CR 400.7, 603.10a): a dies trigger's "another creature card
            // from your graveyard" never offers this card
            is ObjectFilter.Not -> !matches(filter.filter, id) && !(filter.filter == IS_SELF && id in objects(Objects.SelfAfter))
            // bng sweep: a card played from exile is known as the one it was there ("Whenever you play a card exiled with this creature")
            is ObjectFilter.Is -> id in ((filter.objects as? Objects.Remembered)?.let(::remembered) ?: objects(filter.objects))
            is ObjectFilter.Category -> when (filter.category) {
                // dsk gaps: a copy of a card isn't a card (CR 109.1)
                ObjectCategory.Card -> (o != null && (!o.isToken || board.testedAsCard(id)) && !o.copyOfCard) || (o == null && lki(id)?.token == false)
                ObjectCategory.Token -> o?.isToken ?: lki(id)?.token ?: false
                // A permanent that left is read as it last existed (CR 608.2h): "a permanent you controlled left"; an object of the history
                // read as of its event ([Context.asOf]) as it was then, so one that entered and has left since still entered as a permanent
                ObjectCategory.Permanent -> board.entering(id) || (then?.zone ?: zoneOf(id)) == Zone.Battlefield || (o == null && lki(id)?.zone == Zone.Battlefield)
                // A card on the Stack is a spell (CR 112.1): also while it is being cast, before its item is (CR 601.2a), so effects
                // that apply to spells apply to it as its costs are determined (CR 601.2b, 613.1). msh: with prospectiveCast, a card
                // tested as the spell it would be as it is cast
                // khm chunk 11: a spell that left the Stack is read as it last existed, like a permanent ("a spell you controlled dealt damage to it
                // this turn", CR 608.2h)
                ObjectCategory.Spell -> state.stackItems[id]?.kind.let { it == StackItemKind.Spell || it is StackItemKind.SpellCopy } ||
                    state.obj(id)?.zone == Zone.Stack || ctx.prospectiveCast && prospectiveCastFrom(id) != null ||
                    (then?.zone ?: if (o == null) lki(id)?.zone else null) == Zone.Stack
                ObjectCategory.StackAbility -> state.stackItems[id]?.kind.let { it == StackItemKind.Activated || it == StackItemKind.Triggered }
            }
            is ObjectFilter.Type -> {
                val types = if (filter.ignoringTypeChanges) board.enteringTypes(id) ?: o?.unchangedTypes() else c?.types
                cardTypes(filter.cardType).any { types.orEmpty().contains(it) }
            }
            is ObjectFilter.Super -> c?.supertypes.orEmpty().contains(filter.supertype)
            is ObjectFilter.Sub -> subtypes(filter.subtype).any { c?.hasSubtype(it) == true }
            is ObjectFilter.OfColor -> colors(filter.color).any { c?.colors.orEmpty().contains(it) }
            // fra: a prepare spell (CR 723.3c, d)
            // cr 15, CR 723.3d: a copy of a prepare spell too, the copied spell read as it was as it was copied
            // cr 94, CR 608.2h: one that has left the Stack as it last was there ("if you've cast a prepared spell this turn")
            ObjectFilter.PrepareSpell -> o?.prepareSpellOf != null ||
                lki(id)?.statuses.orEmpty().any { it is arcanum.engine.state.ObjectStatus.PrepareSpellOf } || (state.stackItems[id] ?: Lki.stackItem(state, id))?.let { item ->
                val copied = (item.kind as? StackItemKind.SpellCopy)?.copied
                copied != null && item.snapshots.any { it.id == copied && it.statuses.any { s -> s is arcanum.engine.state.ObjectStatus.PrepareSpellOf } }
            } == true
            ObjectFilter.HasDealtCombatDamage -> o?.dealtCombatDamage == true
            ObjectFilter.HasDealtDamage -> o?.dealtDamage == true // tdm
            // msh: the only creature declared as an attacker in this combat (CR 506.5)
            // mkm: declared as an attacker this combat, still attacking or not (CR 506.4)
            ObjectFilter.AttackedThisCombat -> declaredAttackers().any { it.id == id }
            // reaudit cr 01: CR 506.5: attacking, and no other creature is, whatever was declared
            // soi close: one that has left the battlefield as it last was there (CR 608.2h)
            ObjectFilter.AttackingAlone -> state.combat?.isAttackingAlone(id) == true || (o == null && lki(id)?.attackingAlone == true)
            // msh: a target of one of these spells or abilities (CR 115.1)
            is ObjectFilter.TargetedBy -> objects(filter.objects).any { item ->
                state.stackItems[item]?.targets?.values?.any { refs -> refs.any { it == TargetRef.Object(id) } }
                    // vcube chunk 04: the spell a cast trigger is about, once it has left the Stack: what it targeted as it was cast (CR 608.2h)
                    ?: ctx.event?.objects.orEmpty().let { roles -> roles.any { it.role == arcanum.api.EventRole.Object && item in it.ids } &&
                        roles.any { it.role == arcanum.api.EventRole.Targeted && id in it.ids } }
            }
            // hob: the condition read with this object as the tested one
            is ObjectFilter.Where -> with(ctx.copy(tested = id)).holds(filter.condition)
            ObjectFilter.Colorless -> c != null && c.colors.isEmpty()
            ObjectFilter.Multicolored -> c != null && c.colors.size >= 2
            ObjectFilter.Monocolored -> c != null && c.colors.size == 1
            is ObjectFilter.ColorCount -> c != null && c.colors.size == filter.count
            // mom chunk 09: CR 712.1: two faces of a nonmodal or modal double-faced card (or token, CR 111.13); a meld card isn't one (CR 713.1)
            ObjectFilter.DoubleFaced -> o != null && o.definition.faces.size > 1 &&
                (o.definition.layout == arcanum.api.Layout.Transform || o.definition.layout == arcanum.api.Layout.ModalDoubleFaced)
            is ObjectFilter.Shares -> objects(filter.objects).filter { it != id }.let { others ->
                if (filter.each) others.isNotEmpty() && others.all { shares(filter.quality, id, it) } else others.any { shares(filter.quality, id, it) } }
            // msh: a card tested as the spell it would be is controlled by the player who would cast it (CR 601.2a)
            // emn chunk 12: an object of the history read as of its entering is its controller's then ("if a planeswalker entered the battlefield
            // under your control this turn": not that of a player who took it since, CR 110.2, 603.4); cr 48: whoever it entered under, not its
            // controller by default (CR 608.3a)
            is ObjectFilter.ControlledBy -> (then?.heldBy ?: controllerOf(id) ?: prospectiveCastFrom(id)?.let { ctx.caster ?: ctx.you })?.let { testing(id, filter.players).matches(filter.players, it) } ?: false
            is ObjectFilter.OwnedBy -> ownerOf(id)?.let { testing(id, filter.players).matches(filter.players, it) } ?: false
            is ObjectFilter.ProtectedBy -> state.obj(id)?.protector?.let { matches(filter.players, it) } ?: false
            // emn chunk 01: "a creature card put into a graveyard this way" is never a token put there with it (CR 108.2b, 109.2a)
            // cr 53, CR 702.26b, d: a phased-out permanent isn't on the battlefield as far as anything can tell
            is ObjectFilter.InZone -> zoneOf(id) == filter.zone && (filter.zone != Zone.Graveyard || state.isCard(id)) &&
                (filter.zone != Zone.Battlefield || state.obj(id)?.phasedOut != true)
            is ObjectFilter.Named -> filter.name in names(c)
            // CR 708.2a: a face-down permanent has no name
            ObjectFilter.HasName -> names(c).isNotEmpty()
            // CR 709.4a: a split card has each of its halves' names
            is ObjectFilter.SameNameAs -> names(c).let { mine -> mine.isNotEmpty() && objects(filter.objects).any { other -> !(filter.other && other == id) && names(characteristics(other)).any { it in mine } } }
            is ObjectFilter.ChosenName -> hasChosenName(c, ctx.names[filter.name])
            // CR 702.106f: double agenda's second name counts as the chosen name too
            is ObjectFilter.RememberedName -> hasChosenName(c, selfMemory(filter.key)) ||
                (filter.key == arcanum.engine.conspiracy.Conspiracies.CHOSEN_NAME &&
                    hasChosenName(c, selfMemory(arcanum.engine.conspiracy.Conspiracies.SECOND_NAME)))
            is ObjectFilter.HasKeyword -> if (filter.quality == null) c?.hasKeyword(filter.keyword) == true
                // m15 chunk 04, sweep: "without islandwalk", "without protection from black": another landwalk or protection isn't it (CR 702.14a, 702.16a)
                else c?.hasKeyword(filter.keyword) == true && KeywordQualities.read(this, filter.quality!!).let { quality ->
                    val controller = controllerOf(id) ?: ownerOf(id) ?: ctx.you
                    c.abilities.any { KeywordQualities.isOf(board, state, id, controller, it, filter.keyword, quality) }
                }
            is ObjectFilter.HasAbilityKind -> c?.abilities.orEmpty().any { it.ability.isKind(filter.kind) && filter.except?.let { e -> it.ability.isKind(e) } != true && hasNow(id, it.ability) }
            // otj: a spell ability with modes (CR 700.2)
            // cr 54: a spell with a modal text spliced onto it too (CR 702.47c)
            ObjectFilter.Modal -> c?.abilities.orEmpty().any { (it.ability as? arcanum.api.Ability.Spell)?.instructions?.modes != null } ||
                (state.stackItems[id]?.ability as? arcanum.api.Ability.Spell)?.instructions?.spliced.orEmpty().any { it.modes != null }
            ObjectFilter.HasTapAbility -> c?.abilities.orEmpty().any { a -> (a.ability as? Ability.Activated)?.cost?.parts?.any { it == CostPart.TapSelf } == true && hasNow(id, a.ability) } // rvr
            is ObjectFilter.HasMechanic -> board.mechanicsOf(id).any { it == filter.mechanic } // trk
            is ObjectFilter.AttachableBy -> objects(filter.attachment).any { attachable(it, id) } // rvr
            is ObjectFilter.AttachableTo -> objects(filter.hosts).any { attachable(id, it) } // m14 fixes
            is ObjectFilter.AbilityOf -> matchesAbility(filter, id)
            is ObjectFilter.WasCast -> (facts(id)?.castFrom ?: prospectiveCastFrom(id))?.let { filter.from == null || it == filter.from } == true &&
                // xln fixes: who cast it (CR 601.2a), the player about to when it is being cast
                (filter.by?.let { by -> (casterOf(id) ?: prospectiveCastFrom(id)?.let { ctx.caster ?: ctx.you })?.let { matches(by, it) } == true } ?: true)
            // eoe: an alternative cost counts too ("a spell was warped this turn": cast for its warp cost, CR 702.185c)
            // dmu chunk 05: a spell being paid for, its optional costs chosen so far (on its provisional item)
            is ObjectFilter.WasPaid -> facts(id).let { f -> (f?.paid.orEmpty().ifEmpty { state.stackItems[id]?.cast?.paid.orEmpty() } + listOfNotNull(f?.alternative)) }
                .filter { it.keyword == filter.keyword }.sumOf { it.times } >= filter.times
            // khm chunk 01: "this spell was foretold": its card had the mark as it was cast (CR 702.143c)
            is ObjectFilter.CastMarked -> facts(id)?.marksAsCast?.contains(filter.mark) == true
            is ObjectFilter.HasStatus -> hasStatus(id, o, filter.status)
            // gtc chunk 07: the blocking relation of this combat (CR 509.1a, 509.1h)
            // iko fixes: a creature that left the battlefield is removed from combat (CR 506.4), but its blockers stay blocking creatures
            // (CR 509.1h); "each creature blocking it" of that creature is read from how it was blocked before it left (CR 608.2h)
            is ObjectFilter.Blocking -> objects(filter.objects).let { them -> state.combat?.blockers.orEmpty().any { b -> b.id == id &&
                (b.attackers.any { it in them } || them.any { a -> state.combat?.attackers.orEmpty().none { it.id == a } && id in blockersAsItLeft(a) }) } ||
                // soi fixes: a blocker that has left the battlefield itself was blocking what it blocked as it left (CR 608.2h)
                (them.isNotEmpty() && o == null && lki(id)?.blocking == true && attackersBlockedBefore(id).any { it in them }) }
            // thb sweep: a blocker that left the battlefield is removed from combat (CR 506.4), but the creatures it blocked stay blocked (CR
            // 509.1h); "each creature blocked by it" of that blocker is read from what it blocked before it left (CR 608.2h)
            is ObjectFilter.BlockedBy -> objects(filter.objects).let { them -> state.combat?.blockers.orEmpty().let { blockers -> blockers.any { b ->
                b.id in them && id in b.attackers } || them.any { b -> blockers.none { it.id == b } && id in blockedAsItLeft(b) &&
                    (o == null || state.combat?.attackers.orEmpty().any { it.id == id }) } } ||
                // soi fixes: so was a blocked attacker blocked by those that blocked it as it left
                (them.isNotEmpty() && o == null && lki(id)?.blocked == true && blockedBefore(id).any { it in them }) }
            ObjectFilter.SummoningSick -> o != null && summoningSick(o, controllerOf(id))
            ObjectFilter.Paired -> arcanum.engine.soulbond.Soulbond.partner(state, id) != null
            is ObjectFilter.HasCounter -> counterList(id)?.let { counters ->
                (if (filter.kind == null) counters.sumOf { it.count } else counters.filter { it.kind == filter.kind }.sumOf { it.count }) >= filter.atLeast
            } ?: false
            // lci: a number about "its" own characteristics ("with power greater than its base power", "toughness greater than its power")
            // reads [Objects.Tested] as the object this filter tests, wherever the filter is matched (a trigger's event, a cost)
            is ObjectFilter.Power -> {
                board.readingPowerToughness()
                c?.power?.let { compare(it, filter.comparison, valueTesting(id, filter.value)) } ?: false
            }
            is ObjectFilter.Toughness -> {
                board.readingPowerToughness()
                c?.toughness?.let { compare(it, filter.comparison, valueTesting(id, filter.value)) } ?: false
            }
            is ObjectFilter.ManaValue -> c != null && compare(manaValue(id, c), filter.comparison, valueTesting(id, filter.value))
            is ObjectFilter.Targets -> {
                // stx chunk 05r: also the spell being cast, as its cost is determined after its targets are chosen (CR 601.2c, 601.2f)
                val item = state.stackItems[id] ?: ctx.stackItem?.takeIf { it.id == id }
                val targets = item?.targets?.values?.flatten().orEmpty()
                val objectsTargeted = filter.objects?.let { objects(it).toSet() }.orEmpty()
                val playersTargeted = filter.players?.let { players(it).toSet() }.orEmpty()
                targets.any { (it is TargetRef.Object && it.id in objectsTargeted) || (it is TargetRef.Player && it.id in playersTargeted) }
            }
            // grn fixes: "other creatures that spell could target": a legal target of that spell or ability now, for each of its targets (CR 707.10d)
            is ObjectFilter.CouldBeTargetedBy -> objects(filter.spell).any { spell -> arcanum.engine.casting.Targets.couldTarget(board, spell, id) }
            is ObjectFilter.Attached -> {
                val toOk = filter.to?.let { to ->
                    // soi sweep: one that left: what it was attached to as it last existed (CR 608.2h), as for its own attachments
                    val a = if (o == null) lki(id)?.attachedTo else o.attachedTo
                    a is TargetRef.Object && a.id in objects(to)
                } ?: true
                val attachmentsOk = filter.attachments?.let { f ->
                    // khm chunk 11: one that left: what was attached to it as it last existed ("if it was enchanted or equipped", CR 603.10a)
                    if (o == null) lki(id)?.attachments.orEmpty().any { matches(f, it) }
                    else state.phasedIn.any { other ->
                        val a = state.obj(other)?.attachedTo
                        a is TargetRef.Object && a.id == id && matches(f, other)
                    }
                } ?: true
                // isd chunk 07: attached to one of these players (CR 303.4e)
                val toPlayersOk = filter.toPlayers?.let { p ->
                    val a = if (o == null) lki(id)?.attachedTo else o.attachedTo
                    a is TargetRef.Player && a.id in players(p)
                } ?: true
                toOk && attachmentsOk && toPlayersOk
            }
            is ObjectFilter.ThisTurn -> History.happened(this, filter.event, objectId = id, role = filter.role)
            is ObjectFilter.ThisCombat -> History.happenedThisCombat(this, filter.event, id, filter.role)
            // tmt: tapped this turn to pay a crew cost of one of the Vehicles (CR 702.122c)
            is ObjectFilter.CrewedThisTurn -> History.crewed(this, id, objects(filter.vehicles).toSet())
            // fin: a Vehicle one of [crew] crewed this turn (CR 702.122b)
            is ObjectFilter.CrewedBy -> objects(filter.crew).any { History.crewed(this, it, setOf(id)) }
            // otj: tapped this turn to pay a saddle cost of one of the Mounts (CR 702.171c)
            is ObjectFilter.SaddledThisTurn -> History.saddled(this, id, objects(filter.mounts).toSet())
            // blb gaps 2: "with {X} in its mana cost" (CR 107.3, 202.1); "the first instant spell you've cast this turn"
            // iko chunk 03: a mana symbol more than once in its mana cost (CR 107.4, 202.1)
            ObjectFilter.RepeatedManaSymbol -> c?.manaCost?.symbols.orEmpty().let { it.size != it.distinct().size }
            ObjectFilter.XInManaCost -> c?.manaCost?.symbols.orEmpty().any { it is arcanum.api.ManaSymbol.Variable && it.name == 'X' }
            // mh1 chunk 06b: an activated ability on the Stack with {X} in its activation cost (CR 107.3a, 602.1a)
            ObjectFilter.XInActivationCost -> (state.stackItems[id] ?: ctx.stackItem?.takeIf { it.id == id })?.takeIf { it.kind == arcanum.engine.state.StackItemKind.Activated }
                ?.let { item -> (item.ability as? arcanum.api.Ability.Activated)?.cost?.parts.orEmpty().any { part ->
                    part is arcanum.api.CostPart.Mana && part.cost.symbols.any { it is arcanum.api.ManaSymbol.Variable && it.name == 'X' } } } == true
            is ObjectFilter.NthSpellThisTurn -> History.isNthSpell(this, filter, id)
            // CR 115.7: one target in all ("with a single target"), of [target] when given
            // dft: no abilities at all (CR 113.1)
            ObjectFilter.NoAbilities -> c?.abilities.orEmpty().isEmpty()
            // snc fixes: exiled by a spell or ability of one of those players (CR 113.8), kept on the card while it stays in exile
            is ObjectFilter.ExiledBy -> o?.zone == Zone.Exile && o.statuses.status<arcanum.engine.state.ObjectStatus.ExiledBy>()?.let { by ->
                (!filter.byAbility || !by.spell) && matches(filter.players, by.player)
            } == true
            // eld chunk 06b: the engine's games have no commanders (CR 903.3: a designation chosen before the game, not a characteristic)
            is ObjectFilter.CommanderOf -> false
            // woe: an Adventure in its copiable values, used or not (CR 716.2a, b)
            // cr 94, CR 608.2h: one that has left its zone as it last existed there ("creatures that have an Adventure died this turn")
            ObjectFilter.HasAdventure -> arcanum.engine.view.Copiable(state).let { it.values(id) ?: lki(id)?.copiable ?: it.lastKnown(id) }?.faceUp?.let { it.layout == arcanum.api.Layout.Adventure && it.faces.size > 1 } == true
            // spm: modified (CR 700.9): a counter on it, an Equipment attached, or an Aura its controller controls attached
            // soi sweep: one that left: what was attached to it as it last existed ("Destroy target creature. If it was modified, …", CR 608.2h)
            ObjectFilter.Modified -> (counterList(id)?.any { it.count > 0 } == true) || (if (o == null) lki(id)?.attachments.orEmpty()
                else state.phasedIn.filter { other -> (state.obj(other)?.attachedTo as? TargetRef.Object)?.id == id }).any { other ->
                characteristics(other)?.let { oc ->
                    oc.hasSubtype(Subtype("Equipment")) || (oc.hasSubtype(Subtype("Aura")) && lastController(other) == lastController(id))
                } == true
            }
            is ObjectFilter.SingleTarget -> {
                // cr 05: "targets only a single …" counts the different objects and players (CR 115.9c), "with a single target" each
                // time one was chosen (CR 115.9a)
                val targets = state.stackItems[id]?.targets?.values?.flatten().orEmpty().let { if (filter.distinct) it.distinct() else it }
                // cr 60, CR 115.9b, c: a target that has left the zone it was in, or the game, is ignored: what it last was doesn't count
                targets.size == 1 && (filter.target.let { f -> f == null || (targets[0] as? TargetRef.Object)?.id?.let { isStillThere(it) && matches(f, it) } == true } ||
                    // mh2: "a single permanent or player"
                    filter.players?.let { p -> (targets[0] as? TargetRef.Player)?.id?.let { !state.player(it).lost && matches(p, it) } } == true)
            }
            // mh2: one of its mana abilities could add mana of that kind (CR 106.7)
            is ObjectFilter.CouldProduce -> c != null && (couldProduceNow(id, filter.mana) ?: couldProduce(c, filter.mana, id))
            // mh2: its mana cost is exactly that (CR 202.1)
            is ObjectFilter.HasManaCost -> c?.manaCost == filter.cost
        }
    }

    // cr 60
    /** Whether [id], as it was when it became a target, is still where it was (CR 115.9b): an object that changed zones is a new one (CR 400.7). */
    private fun isStillThere(id: ObjectId): Boolean = state.obj(id)?.let { !it.phasedOut } ?: (id in state.stackItems)

    private fun matchesAbility(filter: ObjectFilter.AbilityOf, id: ObjectId): Boolean = matchesAbility(filter, state.stackItems[id] ?: return false)

    /** Whether [item], on the Stack or one that has left it (a logged one, mh1 chunk 05), is an ability matching [filter]. */
    internal fun matchesAbility(filter: ObjectFilter.AbilityOf, item: arcanum.engine.state.StackItem): Boolean {
        if (item.kind != StackItemKind.Activated && item.kind != StackItemKind.Triggered) return false
        val ability = item.ability
        // cr 26, CR 116.2, 602.1: a special action (suspending, plotting, turning face up), a provisional item while its cost is paid, isn't an
        // activated ability: only a filter naming its kind or keyword matches it ("foretelling costs {1} less", "mana only to unlock a door")
        val special = ability is Ability.SpecialAction
        val kindOk = when (filter.kind) {
            null -> !special || filter.keyword != null
            AbilityKind.Activated -> item.kind == StackItemKind.Activated && !special
            AbilityKind.Triggered -> item.kind == StackItemKind.Triggered
            AbilityKind.Static -> false
            AbilityKind.Mana -> ability?.isManaAbility() == true
            AbilityKind.Loyalty -> (ability as? Ability.Activated)?.cost?.parts.orEmpty().any { it is CostPart.Loyalty }
            // Special actions don't use the Stack (CR 116.1): only one being taken matches (a provisional item, for its
            // costs and the mana spent on it)
            AbilityKind.Unlock -> arcanum.engine.room.Rooms.isUnlockRule(item.origin)
            AbilityKind.TurnFaceUp -> (ability as? Ability.SpecialAction)?.instructions?.steps.orEmpty()
                .any { (it as? arcanum.api.Step.Do)?.effect is arcanum.api.Effect.TurnFaceUp }
        }
        val sourceOk = filter.source?.let { f -> item.source?.let { matches(f, it) } ?: false } ?: true
        val labelOk = filter.label?.let { label ->
            when (ability) {
                is Ability.Activated -> ability.label == label
                is Ability.Triggered -> ability.label == label
                else -> false
            }
        } ?: true
        val keywordOk = filter.keyword?.let ofKeyword@{ kind ->
            // CR 702.143a: foretelling is the rules' special action of the foretell keyword, not its expansion
            if (arcanum.engine.foretell.Foretell.isForetell(item.origin)) return@ofKeyword kind == Keyword.Foretell.Kind
            // dtk fixes: an ability on the Stack stays its keyword's whatever its source has lost or become since (CR 113.7a)
            item.keyword?.let { return@ofKeyword it.kind == kind }
            val root = item.origin?.root
            // mh2: a source that left (modular's "when it dies") is read as it last existed (CR 608.2h)
            item.origin is AbilityOrigin.Expansion && root != null &&
                // dtk chunk 08b: a face-down permanent shows no abilities; its morph cost is that of the keyword it would have face up (CR 702.37e)
                item.source?.let { s -> (if (special && state.obj(s)?.let { it.faceDown && it.zone == Zone.Battlefield } == true) board.faceUpAbilities(s)
                    else (characteristics(s) ?: lki(s)?.characteristics)?.abilities)?.any { it.origin == root && (it.ability as? Keyword)?.kind == kind } } == true
        } ?: true
        return kindOk && sourceOk && labelOk && keywordOk
    }

    private fun hasStatus(id: ObjectId, o: GameObject?, status: Status): Boolean = when (status) {
        Status.Tapped -> o?.tapped ?: lki(id)?.tapped ?: false
        Status.FaceDown -> o?.faceDown == true
        Status.Transformed -> o?.transformed == true
        Status.Flipped -> o?.flipped == true
        Status.PhasedOut -> o?.phasedOut == true
        // fra: one that left is read as it last existed (CR 608.2h)
        Status.Attacking -> state.combat?.attackers.orEmpty().any { it.id == id } || (o == null && lki(id)?.attacking == true)
        // soi fixes: so are these (CR 608.2h, 113.7a, 506.4); one still on the battlefield but removed from combat is none of them
        Status.Blocking -> state.combat?.isBlocking(id) == true || (o == null && lki(id)?.blocking == true)
        Status.Blocked -> state.combat?.isBlocked(id) == true || (o == null && lki(id)?.blocked == true)
        // CR 509.1h, 508.4d: unblocked once blockers are declared
        Status.Unblocked -> state.combat?.isUnblocked(id) == true || (o == null && lki(id)?.unblocked == true)
        Status.Goaded -> o?.goadedBy?.isNotEmpty() == true
        // reaudit cr 17, CR 702.30a: during that player's upkeep, the last one is the one before it
        Status.CameUnderControlSinceLastUpkeep -> o?.controlSince?.let { since ->
            val begun = (state.turn.upkeeps[since.player] ?: 0) - (since.upkeeps ?: return@let false)
            val underWay = state.turn.active == since.player && state.turn.step == arcanum.api.TurnStep.Upkeep
            controllerOf(id) == since.player && begun <= (if (underWay) 1 else 0)
        } == true
        // mkm: one that left is read as it last existed ("if the sacrificed creature was suspected", CR 608.2h)
        is Status.Marked -> (o?.marks ?: lki(id)?.marks)?.contains(status.mark) == true &&
            (status.mark != arcanum.api.ObjectMark.RingBearer || stillRingBearer(id, o))
    }

    /** cr 39, CR 701.54a: a Ring-bearer is one until another player gains control of it: from that moment, not from the next check of the
     * state-based actions, which takes the mark away (TheRing.check). */
    private fun stillRingBearer(id: ObjectId, o: GameObject?): Boolean {
        val last = if (o == null) lki(id) else null
        val of = (o?.statuses ?: last?.statuses).orEmpty().firstNotNullOfOrNull { it as? arcanum.engine.state.ObjectStatus.RingBearer }?.player ?: return true
        return (if (o != null) controllerOf(id) else last?.controller) == of
    }

    /** CR 302.6: [controller] hasn't controlled [o] continuously since their most recent turn began. */
    fun summoningSick(o: GameObject, controller: PlayerId?): Boolean {
        if (o.zone != Zone.Battlefield || controller == null) return false
        val since = o.controlSince ?: return true
        val started = state.turn.turnStarted[controller] ?: return true
        return since.player != controller || since.turn >= started
    }

    /** Where [id] is now. An object that left its zone is in none (CR 400.7): "if this card is in your graveyard" is false
     * for it, whatever its last known information says (CR 603.4); an object about to exist is where it would be. */
    // dsk gaps
    /** With [Context.prospectiveCast]: the zones spells matching [filter]'s [ObjectFilter.WasCast] (or, without one, any spell:
     * "creature spells you cast") are being or could be cast from, and the Stack. */
    private fun prospectiveZones(filter: ObjectFilter): Set<Zone> {
        if (!ctx.prospectiveCast) return emptySet()
        fun froms(f: ObjectFilter): List<Zone?> = when (f) {
            is ObjectFilter.WasCast -> listOf(f.from)
            // mh3 chunk 07: "Each creature spell you cast has emerge": a spell, cast from wherever (CR 601.2a)
            is ObjectFilter.Category -> if (f.category == arcanum.api.ObjectCategory.Spell) listOf(null) else emptyList()
            is ObjectFilter.And -> f.all.flatMap { froms(it) }
            is ObjectFilter.Or -> f.any.flatMap { froms(it) }
            else -> emptyList()
        }
        val from = froms(filter)
        if (from.isEmpty()) return emptySet()
        return setOf(Zone.Stack) + from.flatMap { z -> z?.let { listOf(it) } ?: CAST_FROM }
    }

    /** Where spells can be cast from ("spells you cast"). */
    private val CAST_FROM = listOf<Zone>(Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Command)

    private fun prospectiveCastFrom(id: ObjectId): Zone? =
        if (!ctx.prospectiveCast) null else zoneOf(id)?.takeIf { it != Zone.Stack && it != Zone.Battlefield }

    private fun zoneOf(id: ObjectId): Zone? = state.obj(id)?.zone ?: if (id in state.stackItems) Zone.Stack else board.proposedZone(id)

    /** Last known information of [id] when it has left its zone (CR 608.2h). */
    private fun lki(id: ObjectId): arcanum.engine.state.ObjectSnapshot? {
        if (state.obj(id) != null) return null
        board.readingLog()
        return board.snapshot(id)
    }

    private fun lastController(id: ObjectId): PlayerId? = controllerOf(id) ?: lki(id)?.controller

    /** What happened to [id] as an object: a card's facts, a copy of a spell's own (CR 707.10), or as it last existed. */
    private fun facts(id: ObjectId) = state.obj(id)?.cast ?: board.castFacts(id) ?: copyFacts(id) ?: lki(id)?.cast

    private fun turnedUpX(id: ObjectId): Int? =
        (state.obj(id)?.statuses ?: lki(id)?.statuses).orEmpty().firstNotNullOfOrNull { (it as? arcanum.engine.state.ObjectStatus.TurnedUpX)?.x }

    /** cr 18: whether [paid] counts for the ability being read: a keyword's own ability counts only the payments made for that instance of the
     * keyword (CR 702.56b, 702.157b); any other ability ("if its offspring cost was paid") counts all of them. cr 50, CR 607.2i, 607.5, 702.33e: one that
     * [id], its own object, has as a copy (dka: or from another object, "has all activated and triggered abilities of") counts no additional cost and no instance's payment: they were made for the abilities the object was cast with. */
    private fun ofThisInstance(paid: arcanum.engine.state.PaidCost, id: ObjectId): Boolean {
        if (id == ctx.self && GrantedMemory.fromAnother(ctx.names) && (paid.instance != null || facts(id)?.paid.orEmpty().any { it === paid })) return false
        val instance = paid.instance ?: return true
        // cr 67, CR 607.2i, 701.59c: a cost another object's ability gave the spell is read only by an ability the same one gave it
        if (paid.keyword == null) return (ctx.origin ?: ctx.stackItem?.origin)?.givenBy == instance
        val from = ((ctx.origin ?: ctx.stackItem?.origin) as? arcanum.engine.view.AbilityOrigin.Expansion)?.keyword?.key ?: return true
        return from == instance
    }

    /** otj: the zone [id] was cast from, also once the spell has left the Stack (its last known information, CR 608.2h). */
    fun castFrom(id: ObjectId): arcanum.api.Zone? = facts(id)?.castFrom

    private fun copyFacts(id: ObjectId) = (state.stackItems[id] ?: ctx.stackItem?.takeIf { it.id == id })?.cast

    /** xln fixes: the player who cast [id] (CR 601.2a), also once it has left (its last known information); null if it wasn't cast. */
    private fun casterOf(id: ObjectId): PlayerId? = ownerOf(id)?.let { owner -> facts(id)?.caster(owner) }

    private fun counterList(id: ObjectId) = state.obj(id)?.counters ?: lki(id)?.counters

    /** tdm: the kinds of counters on [id] (CR 122.1). */
    private fun counterKinds(id: ObjectId) = counterList(id).orEmpty().filter { it.count > 0 }.map { it.kind }.distinct()

    private fun GameObject.printedTypes(): List<CardType> = definition.faces.getOrNull(face)?.types.orEmpty()

    // cr 69
    /** Its types before type-changing effects: on the battlefield those of its copiable values, a copy's the copied object's (CR 613.1a, d, 702.44a). */
    private fun GameObject.unchangedTypes(): List<CardType> = if (zone != Zone.Battlefield) printedTypes()
        else arcanum.engine.view.Copiable(state).values(id)?.faceUp?.let { it.faces.getOrNull(it.up)?.types } ?: printedTypes()

    /** [a] and [b] share [quality] ("share a color", "with the same power"). */
    fun shares(quality: SharedQuality, a: ObjectId, b: ObjectId): Boolean {
        val ca = characteristics(a) ?: return false
        val cb = characteristics(b) ?: return false
        return when (quality) {
            SharedQuality.Color -> ca.colors.any { it in cb.colors }
            SharedQuality.CardType -> ca.types.any { it in cb.types }
            SharedQuality.CreatureType -> creatureTypes(ca).let { ta ->
                (ca.allCreatureTypes && (cb.allCreatureTypes || creatureTypes(cb).isNotEmpty())) ||
                    (cb.allCreatureTypes && ta.isNotEmpty()) || ta.any { it in creatureTypes(cb) }
            }
            SharedQuality.Name -> names(ca).let { na -> names(cb).any { it in na } } // cr 38, CR 201.2a: one name in common is enough
            SharedQuality.Controller -> board.controller(a) != null && board.controller(a) == board.controller(b) // snc
            SharedQuality.BasicLandType -> ca.subtypes.any { it in Subtypes.basicLandTypes && it in cb.subtypes }
            SharedQuality.PlaneswalkerType -> planeswalkerTypes(ca).any { it in planeswalkerTypes(cb) }
            is SharedQuality.Number -> property(quality.property, a) == property(quality.property, b)
            SharedQuality.CounterKind -> counterKinds(a).any { it in counterKinds(b) } // tdm
            SharedQuality.ColorPair -> colorPair(ca) != null && colorPair(ca) == colorPair(cb) // mkm
            SharedQuality.PermanentType -> permanentTypes(ca).any { it in cb.types } // rvr, lci
            SharedQuality.LandType -> landTypes(ca).any { it in landTypes(cb) } // vow
            SharedQuality.ManaCost -> manaCostKey(ca) != null && manaCostKey(ca) == manaCostKey(cb) // m20
        }
    }

    /** cr 38: whether [id] can be one of some objects that differ in [quality]: one with no name isn't differently named from anything (CR 201.2b). */
    fun canDiffer(quality: SharedQuality, id: ObjectId): Boolean = quality != SharedQuality.Name || namesOf(id).isNotEmpty()

    /** cr 38: whether [ids] all differ in [quality] ("with different names"): no two share it, and for names each has one (CR 201.2b). */
    fun allDiffer(quality: SharedQuality, ids: List<ObjectId>): Boolean =
        ids.all { canDiffer(quality, it) } && ids.indices.none { i -> (0 until i).any { j -> shares(quality, ids[i], ids[j]) } }

    // cr 40
    /** The most of [ids] that all differ in [quality] ([allDiffer]): one with both names of a fully unlocked Room is one object, and can't be counted
     * together with one that has either of them (CR 201.2b). */
    internal fun mostDiffering(quality: SharedQuality, ids: List<ObjectId>): Int {
        val able = ids.distinct().filter { canDiffer(quality, it) }.let { all -> if (quality == SharedQuality.Name) all.distinctBy { namesOf(it).toSet() } else all }
        val sharing = able.associateWith { id -> able.filter { it != id && shares(quality, id, it) }.toSet() }
        fun most(left: Set<ObjectId>): Int {
            if (left.isEmpty()) return 0
            // One whose sharers all share with each other too can always be the one of them that counts
            val sure = left.firstOrNull { id -> (sharing.getValue(id) intersect left).let { with -> with.all { a -> with.all { b -> a == b || b in sharing.getValue(a) } } } }
            if (sure != null) return 1 + most(left - sharing.getValue(sure) - sure)
            val id = left.maxBy { (sharing.getValue(it) intersect left).size }
            return maxOf(1 + most(left - sharing.getValue(id) - id), most(left - id))
        }
        return most(able.toSet())
    }

    /** Its names: one, or each half's (CR 709.4a), or none (face down, CR 708.2a). */
    /** blb gaps: whether each of [ids] can stand for a different value of [quality] that it has ("for each card type, … a
     * card of that type": an artifact creature card is the artifact or the creature), found by matching each object to a
     * value of its own, trying again with another for the objects already matched (CR 205.2a). An object with every
     * creature type (changeling, CR 702.73a) can always stand for one more. */
    fun eachStandsForOne(quality: SharedQuality, ids: List<ObjectId>): Boolean {
        val values: List<List<Any>> = ids.mapIndexed { i, id ->
            val c = characteristics(id) ?: return false
            when (quality) {
                SharedQuality.Color -> c.colors
                SharedQuality.CardType -> c.types
                SharedQuality.CreatureType -> if (c.allCreatureTypes) listOf("every creature type $i") else creatureTypes(c)
                SharedQuality.Name -> names(c)
                SharedQuality.BasicLandType -> c.subtypes.filter { it in Subtypes.basicLandTypes }
                SharedQuality.PlaneswalkerType -> planeswalkerTypes(c)
                is SharedQuality.Number -> listOf(property(quality.property, id))
                SharedQuality.CounterKind -> counterKinds(id) // tdm
                SharedQuality.ColorPair -> listOfNotNull(colorPair(c)) // mkm
                SharedQuality.PermanentType -> permanentTypes(c) // rvr, lci
                SharedQuality.LandType -> landTypes(c) // vow
                SharedQuality.ManaCost -> listOfNotNull(manaCostKey(c)) // m20
                SharedQuality.Controller -> listOfNotNull(board.controller(id)) // snc
            }
        }
        val holder = mutableMapOf<Any, Int>()
        fun place(i: Int, tried: MutableSet<Any>): Boolean = values[i].any { v ->
            tried.add(v) && (holder[v]?.let { other -> place(other, tried) } ?: true).also { placed -> if (placed) holder[v] = i }
        }
        return values.indices.all { place(it, mutableSetOf()) }
    }

    /** Its names; none for a face-down permanent (CR 708.2a), so two face-down permanents never share a name (CR 201.2). */
    /** m20: a mana cost as a whole, its symbols in any order (CR 202.1); null for no mana cost (CR 202.1b). */
    private fun manaCostKey(c: Characteristics): List<String>? = c.manaCost?.symbols?.map { it.toString() }?.sorted()

    /** The names [id] has: two for a split card (CR 709.4a), none for a face-down object. */
    internal fun namesOf(id: ObjectId): List<String> = names(characteristics(id))

    private fun names(c: Characteristics?): List<String> = c?.name?.split(" // ")?.filter { it.isNotEmpty() }.orEmpty()

    /** CR 709.4a: an object has the chosen name if one of its names is it. */
    private fun hasChosenName(c: Characteristics?, chosen: NamedValue?): Boolean {
        val name = (chosen as? NamedValue.Name)?.name ?: return false
        return name in names(c)
    }

    private fun creatureTypes(c: Characteristics) = c.subtypes.filter { Subtypes.kindOf(it) == SubtypeKind.Creature }
    // vow: a land's land types (CR 205.3i)
    private fun landTypes(c: Characteristics) =
        if (c.isType(arcanum.api.CardType.Land)) c.subtypes.filter { Subtypes.kindOf(it) == SubtypeKind.Land } else emptyList()
    // fra: a planeswalker's planeswalker types (CR 205.3j)
    private fun planeswalkerTypes(c: Characteristics) =
        if (c.isType(arcanum.api.CardType.Planeswalker)) c.subtypes.filter { Subtypes.kindOf(it) == SubtypeKind.Planeswalker } else emptyList()

    // ---- References to colours and types

    fun colors(ref: ColorRef): List<Color> = when (ref) {
        is ColorRef.Literal -> listOf(ref.color)
        is ColorRef.Chosen -> (ctx.names[ref.name] as? NamedValue.Colors)?.colors.orEmpty()
        is ColorRef.Remembered -> (selfMemory(ref.key) as? NamedValue.Colors)?.colors.orEmpty()
        is ColorRef.Of -> objects(ref.objects).flatMap { characteristics(it)?.colors.orEmpty() }.distinct()
        // khm chunk 09: "any other color" (CR 105.1)
        is ColorRef.Other -> colors(ref.of).let { not -> Color.all.filter { it !in not } }
        // eld chunk 04b: this engine's games have no commanders, so a commander's color identity is undefined: no colour (CR 903.4f)
        is ColorRef.CommanderIdentity -> emptyList()
    }

    fun subtypes(ref: SubtypeRef): List<Subtype> = when (ref) {
        is SubtypeRef.Literal -> listOf(ref.subtype)
        is SubtypeRef.Chosen -> when (val v = ctx.names[ref.name]) {
            is NamedValue.SubtypeValue -> listOf(v.subtype)
            is NamedValue.Subtypes -> v.subtypes
            else -> emptyList()
        }
        is SubtypeRef.Remembered -> listOfNotNull((selfMemory(ref.key) as? NamedValue.SubtypeValue)?.subtype)
    }

    fun cardTypes(ref: CardTypeRef): List<CardType> = when (ref) {
        is CardTypeRef.Literal -> listOf(ref.cardType)
        is CardTypeRef.Chosen -> listOfNotNull((ctx.names[ref.name] as? NamedValue.CardTypeValue)?.cardType)
        is CardTypeRef.Remembered -> listOfNotNull((selfMemory(ref.key) as? NamedValue.CardTypeValue)?.cardType)
    }

    // cr 73
    /** CR 702.178a, 702.186b: whether [id] has [ability], one of its characteristics', now: what "max speed" or ∞ gives it, it has only while its controller's speed is 4 or it is
     * harnessed (kept there with that as a condition, [arcanum.api.KeywordExpansions.labelGrant]). One it can't activate now for another reason it has. */
    fun hasNow(id: ObjectId, ability: arcanum.api.Ability): Boolean = arcanum.api.KeywordExpansions.labelGrant(ability)
        ?.let { with(ctx.copy(self = id, you = controllerOf(id) ?: ownerOf(id) ?: ctx.you)).holds(it) } ?: true

    // ogw sweep
    /** Whether [id], on the battlefield, could produce [mana], one symbol: what its mana abilities would make now, replaced as it would be (CR 106.7); null where that can't be worked
     * out: elsewhere, or while the game's view is being made. */
    private fun couldProduceNow(id: ObjectId, mana: arcanum.api.ManaCost): Boolean? {
        val view = (board as? ViewBoard)?.view ?: (board as? arcanum.engine.casting.ViewBoard)?.view ?: return null
        if (state.obj(id)?.zone != arcanum.api.Zone.Battlefield || view[id] == null) return null
        val wanted = when (val symbol = mana.symbols.singleOrNull()) {
            is arcanum.api.ManaSymbol.Colored -> symbol.color
            is arcanum.api.ManaSymbol.Colorless -> null
            else -> return false
        }
        return wanted in arcanum.engine.mana.Mana.couldProduce(arcanum.engine.casting.Snapshot(state) { view }, this, listOf(id))
    }

    /** mh2: whether one of [c]'s mana abilities (those its basic land types give included, CR 305.6) adds mana of [mana]'s kind, one symbol:
     * a colour or colourless (CR 106.7). [id]: the object [c] is, so that "any type that a land you control could produce" can read its
     * controller's lands ([couldProduceThrough]); not [through] them for an object that reading asks about, whose own such abilities it follows itself. */
    private fun couldProduce(c: Characteristics, mana: arcanum.api.ManaCost, id: ObjectId, through: Boolean = true): Boolean {
        val symbol = mana.symbols.singleOrNull() ?: return false
        val color = (symbol as? arcanum.api.ManaSymbol.Colored)?.color
        val colorless = symbol is arcanum.api.ManaSymbol.Colorless
        val its = if (!through) this else with(Context(you = controllerOf(id) ?: ctx.you, self = id))
        return c.abilities.filter { hasNow(id, it.ability) }.any { inst ->
            its.addedBy(inst.ability).any { made ->
                when (val kind = made.kind) {
                    is arcanum.api.ManaKind.Fixed -> kind.mana.symbols.any { s ->
                        (colorless && (s is arcanum.api.ManaSymbol.Colorless || s is arcanum.api.ManaSymbol.Generic)) ||
                            (color != null && s is arcanum.api.ManaSymbol.Colored && s.color == color)
                    }
                    is arcanum.api.ManaKind.Choose -> color != null && (kind.colors == null || kind.colors!!.flatMap { its.colors(it) }.contains(color))
                    is arcanum.api.ManaKind.EachColorAmong -> color != null
                    // rna chunk 04: "any type that a land you control could produce" (a Reflecting Pool): what those other lands could produce
                    // (CR 106.7)
                    is arcanum.api.ManaKind.AsCouldProduce -> through && couldProduceThrough(id, kind.filter, mana)
                    is arcanum.api.ManaKind.SameAsProduced -> false
                }
            }
        }
    }

    // cr 53
    /** The mana [ability] adds as it would resolve now (CR 106.7). */
    private fun addedBy(ability: arcanum.api.Ability): List<arcanum.api.ManaProduction> = arcanum.engine.mana.AddedMana.of(ability, this).flatten()

    /** rna chunk 04: whether an object [filter] matches, read as [reader]'s controller, could produce [mana], through another such "could
     * produce" ability among them too (read as its own controller: an opponent's Exotic Orchard reads your lands), each object read once,
     * so a loop of them adds nothing (CR 106.7). */
    private fun couldProduceThrough(reader: ObjectId, filter: ObjectFilter, mana: arcanum.api.ManaCost): Boolean {
        fun readAs(id: ObjectId) = with(Context(you = controllerOf(id) ?: ctx.you, self = id))
        val read = hashSetOf(reader)
        val queue = ArrayDeque(readAs(reader).each(filter))
        while (queue.isNotEmpty()) {
            val id = queue.removeAt(0)
            if (!read.add(id)) continue
            val c = characteristics(id) ?: continue
            if (couldProduceNow(id, mana) ?: couldProduce(c, mana, id, through = false)) return true
            c.abilities.forEach { inst ->
                readAs(id).addedBy(inst.ability).mapNotNull { it.kind as? arcanum.api.ManaKind.AsCouldProduce }.forEach { queue += readAs(id).each(it.filter) }
            }
        }
        return false
    }

    // ---- Values

    fun value(value: Value): Int = when (value) {
        is Value.Fixed -> value.value
        // spm: the turns that player has had this game, this one included; m13 chunk 07: those they actually began (CR 500.7, 500.11)
        is Value.TurnsTaken -> players(value.players).firstOrNull()?.let { state.turn.turnsBegunBy(it, state.players.size) } ?: 0
        // trk: counted in each player's ledger as a cast finishes (casting.Payment)
        is Value.SpellsCastThisGame -> players(value.players).sumOf { spellsCast(state.ledgers[it].orEmpty(), value.named) }
        // iko: the player's ledger counts the cards of each name they cycled (CR 702.29c)
        is Value.CycledThisGame -> players(value.players).sumOf { state.ledgers[it]?.get(cycledKey(value.named)) ?: 0 }
        // neo: counted as the spell's casting finished (casting.Payment); a copy wasn't cast (CR 707.10)
        is Value.AsCast -> ctx.self?.let { facts(it) }?.countedAsCast?.firstOrNull { it.value == value.value }?.amount ?: 0
        is Value.Announced -> (ctx.names[value.name] as? NamedValue.Number)?.value ?: ctx.stackItem?.announced?.get(value.name) ?: 0
        is Value.Bound -> boundNumber(ctx.names[value.name])
        is Value.Remembered -> boundNumber(selfMemory(value.key))
        // eld chunk 04b: outside an effect that fixed it (CR 608.2h), it is the value now
        is Value.AsResolved -> value(value.value)
        // While it is being cast, the spell's X is the one announced so far (CR 601.2b, 601.2f)
        is Value.CastX -> objects(value.of).firstNotNullOfOrNull { id ->
            // cr 73, CR 702.37f, 702.168e: once turned face up for a morph or disguise cost with X, the X of that cost
            ctx.prospectiveX?.takeIf { id == ctx.tested } ?: turnedUpX(id) ?: facts(id)?.x ?: ctx.stackItem?.takeIf { it.id == id }?.announced?.get("X")
        } ?: 0
        is Value.SpellsCastBefore -> History.spellsCastBefore(this, objects(value.of), value.spells, value.caster)
        Value.ModesChosen -> ctx.stackItem?.let(::modesChosen) ?: 0
        // otj: that spell's modes, each time chosen (CR 700.2)
        is Value.ModesChosenFor -> objects(value.of).firstNotNullOfOrNull { id -> (state.stackItems[id] ?: ctx.stackItem?.takeIf { it.id == id })?.let(::modesChosen) } ?: 0
        // neo: every target of the spell or ability, each instance counted (CR 115.1, 601.2f)
        is Value.TargetsOf -> objects(value.of).sumOf { id -> (state.stackItems[id] ?: ctx.stackItem?.takeIf { it.id == id })?.targets?.values?.sumOf { it.size } ?: 0 }
        Value.EventAmount -> ctx.event?.amount ?: 0
        Value.HighestEventRoll -> ctx.event?.rolls?.maxOrNull() ?: 0 // afr: the highest of the triggering roll's results (CR 706.2)
        // xln chunk 04: "a third of their life, rounded up" (CR 107.1a): rounded towards the larger number, negative values too
        is Value.Quotient -> if (value.divisor <= 0) 0 else value(value.value).let { if (value.roundUp) -((-it).floorDiv(value.divisor)) else it / value.divisor }
        // m12 chunk 03b: "divided evenly, rounded down, among …" (CR 107.1a)
        is Value.DividedBy -> value(value.by).let { by -> if (by <= 0) 0 else value(value.value).floorDiv(by) }
        // sos: "2ˣ" (2⁰ = 1), held to an Int (a game never needs more)
        is Value.Exponential -> {
            var result = 1L
            repeat(value(value.exponent).coerceIn(0, 62)) { result = (result * value.base).coerceAtMost(Int.MAX_VALUE.toLong()) }
            result.toInt()
        }
        is Value.Count -> counted(objects(value.objects), value.objects)
        is Value.CountPlayers -> players(value.players).size
        is Value.CountDistinct -> distinct(value.quality, objects(value.objects))
        is Value.CountDiffering -> mostDiffering(value.quality, objects(value.objects)) // cr 40
        // tla: unspent mana (CR 106.4)
        is Value.ManaInPool -> players(value.players).sumOf { state.player(it).manaPool.size }
        // tla: the most objects sharing one value of the quality (a changeling shares every creature type, CR 702.73a)
        is Value.RingTemptations -> players(value.players).sumOf { arcanum.engine.ring.TheRing.temptations(state, it) }
        is Value.DungeonsCompleted -> players(value.players).sumOf { arcanum.engine.dungeon.Dungeons.completed(state, it, value.named, value.differentlyNamed) }
        is Value.MostSharing -> mostSharing(value.quality, objects(value.objects))
        // afr pack tactics: the creatures the active player declared as attackers this combat, each with its power as declared (CR 508.1k)
        is Value.DeclaredAttackersPower -> if (state.turn.active !in players(value.players)) 0 else declaredAttackersPower()
        // dft: a player's speed, 0 without speed (CR 702.179f)
        is Value.Speed -> players(value.players).sumOf { arcanum.engine.turn.Speed.of(state, it) }
        // znr: creatures in a player's party (CR 700.8)
        is Value.PartySize -> players(value.players).sumOf { partySize(it) }
        // dft: the X of the cycling that triggered this ability (CR 107.3a, 702.29c)
        Value.EventX -> ctx.event?.x ?: 0
        // mh2: coin flips won and lost (CR 705.2)
        is Value.FlipsWon -> when (val f = ctx.names[value.name]) { is NamedValue.Flip -> if (f.won) 1 else 0; is NamedValue.Flips -> f.won; else -> 0 }
        is Value.FlipsLost -> when (val f = ctx.names[value.name]) { is NamedValue.Flip -> if (f.won) 0 else 1; is NamedValue.Flips -> f.lost; else -> 0 }
        is Value.Of -> combine(value.how, objects(value.objects).map { property(value.property, it) })
        is Value.PlayerCounters -> players(value.players).sumOf { state.player(it).counters(value.kind) }
        // m19: "loses all counters" (CR 122.1)
        is Value.AllPlayerCounters -> players(value.players).sumOf { p -> state.player(p).counters.sumOf { it.count } }
        is Value.LifeOf -> players(value.players).sumSaturated { state.player(it).life }
        is Value.HandSize -> players(value.players).sumOf { state.cardsIn(Zone.Hand, it).size }
        // CR 700.5: mana symbols of those colours among the mana costs of permanents they control
        is Value.Devotion -> {
            val who = players(value.players).toSet()
            state.phasedIn.filter { controllerOf(it) in who }.sumOf { id ->
                characteristics(id)?.manaCost?.symbols.orEmpty().count { symbol -> symbolColors(symbol).any { it in value.colors } }
            } + devotionIncrease(who)
        }
        // thb chunk 07a: devotion to a chosen colour (CR 700.5)
        is Value.DevotionTo -> {
            val who = players(value.players).toSet()
            val colors = value.colors.flatMap { colors(it) }.toSet()
            state.phasedIn.filter { controllerOf(it) in who }.sumOf { id ->
                characteristics(id)?.manaCost?.symbols.orEmpty().count { symbol -> symbolColors(symbol).any { it in colors } }
            } + (if (colors.isEmpty()) 0 else devotionIncrease(who))
        }
        is Value.EventsThisTurn -> History.count(this, value.event, value.measure)
        is Value.StartingLife -> players(value.players).sumOf { state.player(it).startingLife }
        is Value.ManaSpent -> objects(value.of).sumOf { id ->
            val spent = facts(id)?.manaSpent.orEmpty()
            // khm chunk 08: only mana of the colours that object has (CR 105.2)
            val colors = value.colorsOf?.let { of -> colors(arcanum.api.ColorRef.Of(of)).toSet() }
            when {
                // hob: only mana from sources matching (as they last existed, CR 106.3)
                // snc fixes: each source as it produced the mana (CR 106.3)
                value.source != null -> facts(id)?.let { f -> f.manaSources.withIndex().count { (i, s) -> matchesAsThen(value.source!!, s, f.manaSourcesThen.getOrNull(i)) &&
                    (colors == null || f.manaSourceColor(i) in colors) } } ?: 0
                colors != null -> spent.filter { it.color in colors }.sumOf { it.amount }
                // mh3: only colorless mana (CR 106.1b)
                value.colorless -> spent.filter { it.color == null }.sumOf { it.amount }
                value.distinctColors -> spent.filter { it.color != null && it.amount > 0 }.map { it.color }.distinct().size
                value.color != null -> spent.filter { it.color == value.color }.sumOf { it.amount }
                else -> spent.sumOf { it.amount }
            }
        }
        is Value.TimesPaid -> objects(value.of).sumOf { id ->
            facts(id)?.paid.orEmpty().filter { it.keyword == value.keyword && ofThisInstance(it, id) }.sumOf { it.times }
        }
        is Value.AbilityUsesThisTurn -> boundNumber(ctx.names[if (value.resolved) USES_RESOLVED else USES_ACTIVATED])
        is Value.Excess -> boundNumber(ctx.names[EXCESS_PREFIX + value.name])
        Value.DividedShare -> ctx.dividedShare ?: 0
        is Value.Sum -> value.parts.sumSaturated { value(it) }
        is Value.Difference -> (value(value.from).toLong() - value(value.minus)).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        is Value.Times -> value(value.value).timesSaturated(value.factor)
        is Value.Half -> value(value.value).let { if (value.roundUp) it.plusSaturated(1) / 2 else it / 2 }
        is Value.Max -> value.parts.maxOfOrNull { value(it) } ?: 0
        // rtr chunk 09: how many of the colours (each counted once) the objects have (CR 105.2)
        is Value.SharedColors -> {
            val among = value.colors.flatMap { colors(it) }.toSet()
            objects(value.objects).flatMap { characteristics(it)?.colors.orEmpty() }.distinct().count { it in among }
        }
        is Value.Min -> value.parts.minOfOrNull { value(it) } ?: 0
        is Value.If -> if (holds(value.condition)) value(value.then) else value(value.otherwise)
        // gtc chunk 05: the greatest of a value for each player ("the greatest number of cards a player discarded this way")
        is Value.GreatestFor -> players(value.players).maxOfOrNull { p -> with(ctx.copy(testedPlayer = p)).value(value.value) } ?: 0
        is Value.LeastFor -> players(value.players).minOfOrNull { p -> with(ctx.copy(testedPlayer = p)).value(value.value) } ?: 0
    }

    /**
     * cr 30, CR 107.1b: what "gets +X/+X" or "gets -X/-X" adds to a power or toughness, and "that much plus X" to an amount: an X worked out to be negative (the power of a
     * -2/4 creature) is 0; a number the card says ("-3/-0") is as it is. [multiplied]: doubling or tripling it, which does use the negative
     * number (CR 701.10c).
     */
    fun modifier(value: Value, multiplied: Boolean = false): Int = when {
        multiplied || value is Value.Fixed -> value(value)
        value is Value.Times -> value(value.value).coerceAtLeast(0).timesSaturated(value.factor)
        value is Value.If -> modifier(if (holds(value.condition)) value.then else value.otherwise)
        else -> value(value).coerceAtLeast(0)
    }

    // cr 54
    /** How many modes were chosen for [item] (CR 700.2), with those of the cards spliced onto it (CR 702.47b). */
    private fun modesChosen(item: arcanum.engine.state.StackItem): Int = item.modes.size + arcanum.engine.casting.Targets.splicedModes(item)

    private fun boundNumber(value: NamedValue?): Int = when (value) {
        is NamedValue.Number -> value.value
        is NamedValue.Rolls -> value.results.sum() + value.modifier
        is NamedValue.Objects -> value.ids.size
        else -> 0
    }

    /** A number of an object (CR 208, 202.3, 306.5, 122): power, toughness, mana value, loyalty, counters. */
    fun property(property: NumericProperty, id: ObjectId): Int {
        val c = characteristics(id)
        val o = state.obj(id)
        return when (property) {
            NumericProperty.Power, NumericProperty.Toughness -> {
                board.readingPowerToughness()
                (if (property == NumericProperty.Power) c?.power else c?.toughness) ?: 0
            }
            NumericProperty.ManaValue -> c?.let { manaValue(id, it) } ?: 0
            // lci: CR 208.4b, its power before effects and counters that modify it
            NumericProperty.BasePower -> {
                board.readingPowerToughness()
                board.basePower(id) ?: c?.power ?: 0
            }
            NumericProperty.Loyalty -> c?.loyalty ?: 0
            is NumericProperty.Counters -> counterList(id).orEmpty().let { counters ->
                if (property.kind == null) counters.sumOf { it.count } else counters.filter { it.kind == property.kind }.sumOf { it.count }
            }
            // eoe: what it stations with: its power, or its toughness when a rule says so (CR 702.184a, c)
            NumericProperty.Stationing -> property(if (board.hasMechanic(id) { it == arcanum.api.Mechanic.StationsWithToughness })
                NumericProperty.Toughness else NumericProperty.Power, id)
            // dft: what it crews or saddles with: its power or toughness, and "as though its power were N greater" (CR 702.122a, 702.171a)
            is NumericProperty.PowerFor -> {
                val rules = board.mechanicsOf(id)
                val toughness = rules.any { it is arcanum.api.Mechanic.UsesToughnessFor && it.keyword == property.keyword }
                property(if (toughness) NumericProperty.Toughness else NumericProperty.Power, id) +
                    rules.filterIsInstance<arcanum.api.Mechanic.PowerGreaterFor>().filter { it.keyword == property.keyword }.sumOf { it.amount }
            }
            // one: "its total toxic value", the sum of its toxic abilities' N (CR 702.164c)
            is NumericProperty.KeywordTotal -> c?.keywords.orEmpty().filter { it.kind == property.keyword }.sumOf { (it as? arcanum.api.HasAmount)?.amount ?: 0 }
            // tla: how many creature types it has (every one for a changeling, CR 702.73a)
            NumericProperty.CreatureTypes -> c?.let { if (it.allCreatureTypes) Subtypes.creatureTypeCount else creatureTypes(it).distinct().size } ?: 0
            // CR 709.5c
            NumericProperty.UnlockedDoors -> o?.marks.orEmpty().count { it is arcanum.api.ObjectMark.Unlocked }
            // iko: each mutating spell that merged with it is one component above or below its own card (CR 702.140c-d, 731.2)
            NumericProperty.TimesMutated -> o?.mutations?.size ?: 0
            // mom: coloured mana symbols in its mana cost, each counted once (CR 107.4, 202.1)
            NumericProperty.ColoredManaSymbols -> c?.manaCost?.symbols.orEmpty().count { s ->
                s is arcanum.api.ManaSymbol.Colored || s is arcanum.api.ManaSymbol.Hybrid || s is arcanum.api.ManaSymbol.GenericHybrid ||
                    s is arcanum.api.ManaSymbol.ColorlessHybrid || s is arcanum.api.ManaSymbol.Phyrexian || s is arcanum.api.ManaSymbol.PhyrexianHybrid
            }
            // msh: mana symbols of a colour in its mana cost, hybrid ones included (CR 107.4, 202.1)
            is NumericProperty.ManaSymbols -> c?.manaCost?.symbols.orEmpty().count { s ->
                when (s) {
                    is arcanum.api.ManaSymbol.Colored -> s.color == property.color
                    is arcanum.api.ManaSymbol.Hybrid -> s.first == property.color || s.second == property.color
                    is arcanum.api.ManaSymbol.GenericHybrid -> s.color == property.color
                    is arcanum.api.ManaSymbol.ColorlessHybrid -> s.color == property.color
                    is arcanum.api.ManaSymbol.Phyrexian -> s.color == property.color
                    is arcanum.api.ManaSymbol.PhyrexianHybrid -> s.first == property.color || s.second == property.color
                    else -> false
                }
            }
        }
    }

    /** The attackers declared this combat (CR 508.1), as they were declared: also those that have left combat since, not creatures put onto the
     * battlefield attacking (CR 508.4). None before the declaration and outside combat. */
    private fun declaredAttackers(): List<arcanum.engine.state.Attacker> {
        if (!state.attackersDeclared) return emptyList()
        board.readingLog()
        val declared = state.eventsOf(state.turn.number).lastOrNull { c ->
            c is arcanum.engine.change.Change.Combat && arcanum.engine.change.Meaning.AttackersDeclared in c.meanings
        } as? arcanum.engine.change.Change.Combat
        return declared?.declaredAttackers.orEmpty()
    }

    /** afr pack tactics: the total power of the attackers declared this combat, each as it became attacking (CR 508.1k); 0 before
     * attackers are declared. Right after the declaration, while its attack triggers are detected (CR 603.4) and before their
     * powers are recorded ([arcanum.engine.change.GameEvent.AttackedWithPower]), they are the declared attackers' powers now. */
    private fun declaredAttackersPower(): Int {
        if (!state.attackersDeclared) return 0
        board.readingLog()
        val events = state.eventsOf(state.turn.number)
        val at = events.indexOfLast { c -> c is arcanum.engine.change.Change.Combat && arcanum.engine.change.Meaning.AttackersDeclared in c.meanings }
        if (at < 0) return 0
        val recorded = events.subList(at + 1, events.size)
            .mapNotNull { ((it as? arcanum.engine.change.Change.Happened)?.event as? arcanum.engine.change.GameEvent.AttackedWithPower) }
        val declared = (events[at] as arcanum.engine.change.Change.Combat).declaredAttackers
        if (recorded.isEmpty() && declared.isNotEmpty()) { board.readingPowerToughness(); return declared.sumSaturated { board.characteristics(it.id)?.power ?: 0 } }
        return recorded.sumSaturated { it.power }
    }

    /** Mana value; X counts its announced value on the Stack (CR 202.3e), also for a spell that has left the Stack and is
     * read as it last existed there (CR 608.2h: "that spell's mana value" of a countered spell). */
    fun manaValue(id: ObjectId, c: Characteristics): Int {
        val x = ctx.prospectiveX?.takeIf { id == ctx.tested } ?: when {
            zoneOf(id) == Zone.Stack -> state.stackItems[id]?.announced?.get("X") ?: 0
            else -> lki(id)?.takeIf { it.zone == Zone.Stack }?.cast?.x ?: 0
        }
        return (frontFaceCost(id)?.let { c.copy(manaCost = it) } ?: c).manaValue(x)
    }

    /** The mana cost the mana value of [id] comes from when that isn't its own ([FrontFaces.cost]), as it last existed once it has left
     * (CR 608.2h: "the sacrificed creature's mana value" of a transformed or melded one). */
    private fun frontFaceCost(id: ObjectId): arcanum.api.ManaCost? = state.obj(id)?.let { FrontFaces.cost(state, it) } ?: lki(id)?.frontFaceCost

    private fun combine(how: Combine, values: List<Int>): Int = when (how) {
        Combine.Single -> values.firstOrNull() ?: 0
        Combine.Total -> values.sumSaturated { it }
        Combine.Greatest -> values.maxOrNull() ?: 0
        Combine.Least -> values.minOrNull() ?: 0
    }

    /** tla: the most of [ids] that share one value of [quality]. */
    /** znr: the number of creatures in [player]'s party: the most of Cleric, Rogue, Warrior and Wizard that distinct creatures they control can
     * fill, each creature filling one role (CR 700.8a-b: counted the way that gives the highest result; a changeling can fill any). */
    private fun partySize(player: PlayerId): Int {
        val roles = PARTY_ROLES
        val fits = state.battlefield.filter { state.obj(it)?.phasedOut != true && controllerOf(it) == player }.mapNotNull { id ->
            val c = characteristics(id)?.takeIf { it.isType(CardType.Creature) } ?: return@mapNotNull null
            roles.indices.filter { c.hasSubtype(roles[it]) }.takeIf { it.isNotEmpty() }
        }
        // a matching of creatures to roles (augmenting paths; at most four roles)
        val holder = IntArray(roles.size) { -1 }
        fun place(creature: Int, seen: BooleanArray): Boolean {
            for (role in fits[creature]) {
                if (seen[role]) continue
                seen[role] = true
                if (holder[role] < 0 || place(holder[role], seen)) { holder[role] = creature; return true }
            }
            return false
        }
        var size = 0
        for (creature in fits.indices) { if (size == roles.size) break; if (place(creature, BooleanArray(roles.size))) size++ }
        return size
    }

    private fun mostSharing(quality: SharedQuality, ids: List<ObjectId>): Int {
        val cs = ids.mapNotNull { characteristics(it) }
        if (quality == SharedQuality.CreatureType) {
            val all = cs.count { it.allCreatureTypes }
            val counts = cs.filter { !it.allCreatureTypes }.flatMap { creatureTypes(it).distinct() }.groupingBy { it }.eachCount()
            return all + (counts.values.maxOrNull() ?: 0)
        }
        val values: List<List<Any>> = when (quality) {
            SharedQuality.Color -> cs.map { it.colors }
            SharedQuality.CardType -> cs.map { it.types }
            SharedQuality.Name -> cs.map { names(it) }
            SharedQuality.BasicLandType -> cs.map { c -> c.subtypes.filter { it in Subtypes.basicLandTypes } }
            SharedQuality.PlaneswalkerType -> cs.map { planeswalkerTypes(it) }
            is SharedQuality.Number -> ids.map { listOf(property(quality.property, it)) }
            SharedQuality.CounterKind -> ids.map { counterKinds(it) } // tdm
            SharedQuality.ColorPair -> cs.map { listOfNotNull(colorPair(it)) } // mkm
            SharedQuality.PermanentType -> cs.map { permanentTypes(it) } // rvr, lci
            SharedQuality.LandType -> cs.map { landTypes(it) } // vow
            SharedQuality.ManaCost -> cs.map { listOfNotNull(manaCostKey(it)) } // m20
            SharedQuality.Controller -> ids.map { listOfNotNull(board.controller(it)) } // snc
            SharedQuality.CreatureType -> emptyList()
        }
        return values.flatMap { it.distinct() }.groupingBy { it }.eachCount().values.maxOrNull() ?: 0
    }

    internal fun distinct(quality: SharedQuality, ids: List<ObjectId>): Int {
        val cs = ids.mapNotNull { characteristics(it) }
        return when (quality) {
            SharedQuality.Color -> cs.flatMap { it.colors }.distinct().size
            SharedQuality.CardType -> cs.flatMap { it.types }.distinct().size
            // trk: an object with every creature type (changeling) brings all of them (CR 702.73a, 205.3m)
            SharedQuality.CreatureType -> if (cs.any { it.allCreatureTypes }) Subtypes.creatureTypeCount else cs.flatMap { creatureTypes(it) }.distinct().size
            SharedQuality.Name -> cs.flatMap { names(it) }.distinct().size
            SharedQuality.BasicLandType -> cs.flatMap { c -> c.subtypes.filter { it in Subtypes.basicLandTypes } }.distinct().size
            SharedQuality.PlaneswalkerType -> cs.flatMap { planeswalkerTypes(it) }.distinct().size
            is SharedQuality.Number -> ids.map { property(quality.property, it) }.distinct().size
            SharedQuality.CounterKind -> ids.flatMap { counterKinds(it) }.distinct().size // tdm
            SharedQuality.ColorPair -> cs.mapNotNull { colorPair(it) }.distinct().size // mkm
            SharedQuality.PermanentType -> cs.flatMap { permanentTypes(it) }.distinct().size // rvr, lci
            SharedQuality.LandType -> cs.flatMap { landTypes(it) }.distinct().size // vow
            SharedQuality.ManaCost -> cs.mapNotNull { manaCostKey(it) }.distinct().size // m20
            SharedQuality.Controller -> ids.mapNotNull { board.controller(it) }.distinct().size // snc
        }
    }

    /** rvr, lci: its permanent types (CR 110.4a), its card types without instant, sorcery, kindred and the others. */
    private fun permanentTypes(c: Characteristics): List<CardType> = c.types.filter { it in PERMANENT_TYPES }
    private val PERMANENT_TYPES = setOf<CardType>(CardType.Artifact, CardType.Battle, CardType.Creature, CardType.Enchantment, CardType.Land,
        CardType.Planeswalker)

    /** mkm: the pair of colours of an object that is exactly two colours (CR 105.2), else null. */
    private fun colorPair(c: arcanum.engine.view.Characteristics): Set<arcanum.api.Color>? = c.colors.toSet().takeIf { it.size == 2 }

    // ---- Conditions

    // zen chunk 04a
    /** Whether [filter] asks only what players did ("an opponent drew three or more cards this turn"): that finds the actions of a player who has left the
     * game too (CR 800.4i); a question about anything they have or are now is about the players still in it. */
    private fun aboutThePast(filter: PlayerFilter): Boolean = when (filter) {
        is PlayerFilter.ThisTurn -> true
        is PlayerFilter.Where -> filter.condition is Condition.HappenedThisTurn || filter.condition is Condition.HappenedLastTurn
        is PlayerFilter.And -> filter.all.any(::aboutThePast) &&
            filter.all.all { it == PlayerFilter.Opponent || it == PlayerFilter.You || it == PlayerFilter.Any || aboutThePast(it) }
        else -> false
    }

    /** Whether [value] is a number of a single object ("its mana value") and there is no such object. */
    private fun ofNoObject(value: Value): Boolean = value is Value.Of && value.how == Combine.Single && objects(value.objects).isEmpty()

    fun holds(condition: Condition): Boolean = when (condition) {
        is Condition.And -> condition.all.all { holds(it) }
        is Condition.Or -> condition.any.any { holds(it) }
        is Condition.Not -> !holds(condition.condition)
        // kld sweep: a number of one object that doesn't exist ("If its mana value is 3 or less" with no card revealed or found) isn't 0: it
        // compares as nothing (CR 608.2c, 609.3)
        is Condition.Compare -> !ofNoObject(condition.left) && !ofNoObject(condition.right) &&
            compare(value(condition.left), condition.comparison, value(condition.right))
        is Condition.Exists -> each(condition.filter).size >= condition.atLeast
        is Condition.PlayerMatches -> players(condition.players).let { ps -> ps.isNotEmpty() && ps.all { matches(condition.filter, it) } }
        is Condition.PlayerExists -> (if (aboutThePast(condition.filter)) state.players.map { it.id } else state.apnap()).count { matches(condition.filter, it) } >= condition.atLeast
        is Condition.ObjectMatches -> objects(condition.objects).let { ids -> ids.isNotEmpty() && ids.all { matches(condition.filter, it) } }
        Condition.YourTurn -> state.turn.active == ctx.you
        is Condition.StepIs -> state.turn.step == condition.step
        is Condition.Did -> (ctx.names[condition.name] as? NamedValue.Payment)?.outcome == PayOutcome.Paid
        is Condition.CouldNot -> (ctx.names[condition.name] as? NamedValue.Payment)?.outcome == PayOutcome.CouldNotPay
        is Condition.WonFlip -> (ctx.names[condition.name] as? NamedValue.Flip)?.won == true || ((ctx.names[condition.name] as? NamedValue.Flips)?.won ?: 0) > 0
        is Condition.Paid -> objects(condition.of).any { id ->
            val facts = facts(id) ?: return@any false
            // mkm chunk 03: no keyword is the spell's own additional cost ("if evidence was collected", CR 701.59c, 607.2), never an
            // alternative cost without a keyword ("you may collect evidence 10 rather than pay the mana cost")
            // stx chunk 03: an alternative cost without a keyword only when the condition names it so ("If the {2}{U} cost was paid")
            val paid = (if (condition.alternative) listOfNotNull(facts.alternative)
                else facts.paid + listOfNotNull(facts.alternative?.takeIf { condition.keyword != null }))
                .filter { it.keyword == condition.keyword && (condition.costIndex == null || it.costIndex == condition.costIndex) && ofThisInstance(it, id) }
                // cr 14, CR 702.138b, 707.10: it escaped only when it was cast from a graveyard; a copy of an escaped spell wasn't cast
                .filter { it.keyword != Keyword.Escape.Kind || facts.castFrom == Zone.Graveyard }
            paid.sumOf { it.times } >= condition.times
        }
        // woe, otj: held as the spell became cast (CR 601.2i); a copy wasn't cast (CR 707.10)
        is Condition.AsCast -> ctx.self?.let { facts(it) }?.heldAsCast?.contains(condition.condition) == true
        // xln fixes: "if you cast it from your hand": who cast it (CR 601.2a) and whose hand it was (its owner's, CR 400.3)
        is Condition.CastFrom -> objects(condition.of).any { id ->
            val facts = facts(id) ?: return@any false
            val from = facts.castFrom ?: return@any false
            (condition.zone == null || from == condition.zone) &&
                (condition.by?.let { by -> casterOf(id)?.let { matches(by, it) } == true } ?: true) &&
                (condition.owner?.let { owner -> ownerOf(id)?.let { matches(owner, it) } == true } ?: true)
        }
        // dmr: "If you cast it any time a sorcery couldn't have been cast" (CR 307.1)
        is Condition.CastOutsideSorceryTiming -> objects(condition.of).any { id -> facts(id)?.outsideSorceryTiming == true }
        is Condition.HappenedThisTurn -> History.count(this, condition.event, condition.measure) >= condition.atLeast
        is Condition.HappenedThisCombat -> History.count(this, condition.event, condition.measure, thisCombat = true) >= condition.atLeast // ori
        is Condition.HappenedLastTurn -> History.count(this, condition.event, condition.measure, turn = state.turn.number - 1) >= condition.atLeast
        // mom: every turn after your last one ended, this one included (CR 500.1); turns a host dropped from the log count none
        is Condition.HappenedSinceYourLastTurn -> {
            val last = (if (state.turn.active == ctx.you) state.turn.previousTurnStarted[ctx.you] else state.turn.turnStarted[ctx.you]) ?: 0
            (last + 1..state.turn.number).sumOf { History.count(this, condition.event, condition.measure, turn = it) } >= condition.atLeast
        }
        is Condition.NonEmpty -> boundObjects(ctx.names[condition.name]).isNotEmpty()
        // sos: paradigm (CR 702.192a): a spell with that name controlled by such a player resolved earlier this game
        is Condition.ResolvedEarlierThisGame -> objects(condition.of).flatMap { names(characteristics(it)) }.any { name ->
            state.players.any { p -> matches(condition.controller, p.id) && (state.ledgers[p.id]?.get(resolvedKey(name)) ?: 0) > 0 }
        }
        // trk: a matching player began an extra turn this game (CR 500.7); the turn change counts it in the player's ledger
        is Condition.BegunExtraTurnThisGame -> state.players.any { p -> matches(condition.players, p.id) && (state.ledgers[p.id]?.get(EXTRA_TURN_BEGUN) ?: 0) > 0 }
        // ths: CR 500.7
        Condition.ExtraTurn -> state.turn.orderFrom != null
        // CR 702.179e: max speed is speed 4
        Condition.MaxSpeed -> arcanum.engine.turn.Speed.of(state, ctx.you) >= arcanum.engine.turn.Speed.MAX
        // The revealed companion is set up before the game (CR 702.139a)
        Condition.RevealedCompanion -> selfStatuses().status<arcanum.engine.state.ObjectStatus.RevealedCompanion>() != null
        is Condition.Chose -> (ctx.names[condition.name] as? NamedValue.Option)?.option == condition.option
        is Condition.ModeChosen -> ctx.stackItem?.modes?.contains(condition.index) == true
        // Checked by resolution against the Stack item's targets (CR 608.2b).
        is Condition.TargetsLegal ->
            condition.slots.all { slot -> (ctx.names[TARGETS_LEGAL_PREFIX + slot] as? NamedValue.Number)?.value != 0 }
        is Condition.Searched -> ctx.names[SEARCHED_PREFIX + condition.name + ":" + condition.zone] != null
        // A Class's level is its status (CR 717); a leveler's is its level counters (CR 711.2)
        is Condition.ClassLevelAtLeast -> {
            // cr 04, CR 717.2b, d: a level is a designation of the permanent, whatever it is or copies; without one it is level 1
            (selfStatuses().status<arcanum.engine.state.ObjectStatus.ClassLevel>()?.level ?: 1) >= condition.level
        }
        is Condition.Prime -> value(condition.value).let { n -> n >= 2 && (2..n / 2).none { n % it == 0 } }
        // hob
        is Condition.Odd -> value(condition.value) % 2 != 0
        is Condition.RememberedOption -> (selfMemory(condition.key) as? NamedValue.Option)?.option == condition.option
        Condition.IsDay -> arcanum.engine.turn.DayNight.of(state) == DAY
        Condition.IsNight -> arcanum.engine.turn.DayNight.of(state) == NIGHT
    }

    companion object {
        /** Names flows bind for references the evaluator can't work out alone. */
        const val SELF_AFTER = "\$self-after"
        private val IS_SELF: ObjectFilter = ObjectFilter.Is(Objects.Self)
        /** fin: the players of the event of the triggered ability that created an effect ([Players.EventPlayer] in it). */
        const val EVENT_PLAYERS = arcanum.engine.state.EffectObject.EVENT_PLAYERS
        /** inr: the objects of one role of the event of the triggered ability that created an effect ([Objects.EventObject] in it). */
        fun eventObjects(role: arcanum.api.EventRole): String = arcanum.engine.state.EffectObject.eventObjectsName(role)
        const val USES_ACTIVATED = "\$uses-activated"
        const val USES_RESOLVED = "\$uses-resolved"
        const val EXCESS_PREFIX = "\$excess:"
        const val TARGETS_LEGAL_PREFIX = "\$targets-legal:"
        const val SEARCHED_PREFIX = "\$searched:"
        // cr 77
        /** The defending player an ability with several to mean was given by its controller as it resolves (CR 508.5a): what [DEFENDING_ATTACKERS]'s is then. */
        const val DEFENDING_PLAYER = "\$defending-player"
        /** "Defending player" in an ability triggered by several creatures attacking at once. */
        val DEFENDING_ATTACKERS = Players.DefendingPlayerOf(Objects.EventObject(arcanum.api.EventRole.Object))
        /** sos: the player ledger key counting resolutions of spells named [name] that player controlled (CR 702.192a). */
        fun resolvedKey(name: String): String = "resolved:$name"
        /** The ledger key counting the extra turns a player has begun (CR 500.7). */
        const val EXTRA_TURN_BEGUN = "extra-turn-begun"
        /** iko: the player ledger key counting the cards named [name] that player cycled this game ([Value.CycledThisGame]). */
        fun cycledKey(name: String): String = "cycled:$name"
        /** trk, akh: the player ledger keys counting the spells that player cast this game ([Value.SpellsCastThisGame]): one key for each name
         * spells were cast with, this alone for a spell with no name (cast face down, CR 708.2, 708.4). */
        private const val SPELLS_CAST = "spells-cast"

        /** The key a spell cast with [name] is counted under; a fused split spell's has both its names ("A // B", CR 709.4a). */
        fun castKey(name: String?): String = if (name.isNullOrEmpty()) SPELLS_CAST else "$SPELLS_CAST:$name"

        /** How many spells [ledger], a player's, counts as cast: all of them, or those with the name [named] (CR 201.2). */
        private fun spellsCast(ledger: Map<String, Int>, named: String?): Int = ledger.entries.sumOf { (key, count) ->
            val names = when {
                key == SPELLS_CAST -> emptyList()
                key.startsWith("$SPELLS_CAST:") -> key.removePrefix("$SPELLS_CAST:").split(" // ")
                else -> return@sumOf 0
            }
            if (named == null || named in names) count else 0
        }

        /** Day and night as [arcanum.engine.turn.DayNight.of] reads them (0: neither). */
        const val DAY = 1
        const val NIGHT = 2

        fun compare(left: Int, comparison: Comparison, right: Int): Boolean = when (comparison) {
            Comparison.Equal -> left == right
            Comparison.NotEqual -> left != right
            Comparison.Less -> left < right
            Comparison.AtMost -> left <= right
            Comparison.Greater -> left > right
            Comparison.AtLeast -> left >= right
        }

        /** The colours a mana symbol counts for (CR 202.2, 700.5). */
        fun symbolColors(symbol: ManaSymbol): List<Color> = when (symbol) {
            is ManaSymbol.Colored -> listOf(symbol.color)
            is ManaSymbol.Hybrid -> listOf(symbol.first, symbol.second)
            is ManaSymbol.GenericHybrid -> listOf(symbol.color)
            is ManaSymbol.ColorlessHybrid -> listOf(symbol.color)
            is ManaSymbol.Phyrexian -> listOf(symbol.color)
            is ManaSymbol.PhyrexianHybrid -> listOf(symbol.first, symbol.second)
            else -> emptyList()
        }

        /** The zones a filter names with [ObjectFilter.InZone], anywhere in it. */
        fun zonesIn(filter: ObjectFilter): Set<Zone> = when (filter) {
            is ObjectFilter.InZone -> setOf(filter.zone)
            is ObjectFilter.And -> filter.all.flatMap { zonesIn(it) }.toSet()
            is ObjectFilter.Or -> filter.any.flatMap { zonesIn(it) }.toSet()
            // inr chunk 09: "that isn't on the battlefield": every other zone of the game (CR 400.1)
            is ObjectFilter.Not -> (filter.filter as? ObjectFilter.InZone)?.let { n -> GAME_ZONES - n.zone } ?: emptySet()
            else -> emptySet()
        }

        /** For an "or" filter whose alternatives name zones only in part ("spell, nonland permanent, or card in a graveyard"), each
         * alternative looks where it names, or where it would alone; also for such an "or" under conditions naming no zone ("nonland
         * permanent or card in a graveyard with mana value 2 or less", stx close: CR 115.1, 109.2); null for any other filter. */
        fun mixedZones(filter: ObjectFilter): Set<Zone>? = when {
            filter is ObjectFilter.Or && filter.any.any { zonesIn(it).isEmpty() } && filter.any.any { zonesIn(it).isNotEmpty() } ->
                filter.any.flatMap { zonesIn(it).ifEmpty { defaultZones(it) } }.toSet()
            filter is ObjectFilter.And -> filter.all.singleOrNull { zonesIn(it).isNotEmpty() }
                ?.let { (it as? ObjectFilter.Or)?.let(::mixedZones) }
            else -> null
        }

        private val GAME_ZONES = setOf<Zone>(Zone.Battlefield, Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command)

        /** Where a filter naming no zone looks: the Stack for spells and abilities, the battlefield otherwise, and both for
         * "either" filters with one of each ("target spell or creature", CR 115.4). */
        private fun defaultZones(filter: ObjectFilter): Set<Zone> = when {
            filter.isStackOrBattlefield() -> setOf(Zone.Stack, Zone.Battlefield)
            filter.mentionsStack() -> setOf(Zone.Stack)
            else -> setOf(Zone.Battlefield)
        }

        /** An "either" filter with a spell and a permanent alternative, alone or with more conditions ("target spell or permanent with mana
         * value 1 or greater", stx chunk 02): both zones, as the conditions don't name one. */
        private fun ObjectFilter.isStackOrBattlefield(): Boolean = when (this) {
            is ObjectFilter.Or -> any.any { it.mentionsStack() } && any.any { !it.mentionsStack() && zonesIn(it).isEmpty() }
            is ObjectFilter.And -> all.any { it is ObjectFilter.Or && it.isStackOrBattlefield() } && all.none { zonesIn(it).isNotEmpty() }
            else -> false
        }

        private fun ObjectFilter.mentionsStack(): Boolean = when (this) {
            is ObjectFilter.Category -> category == ObjectCategory.Spell || category == ObjectCategory.StackAbility
            is ObjectFilter.AbilityOf, is ObjectFilter.Targets -> true
            // cr 15: "target prepared spell" (CR 723.3d)
            ObjectFilter.PrepareSpell -> true
            is ObjectFilter.And -> all.any { it.mentionsStack() }
            is ObjectFilter.Or -> any.any { it.mentionsStack() }
            else -> false
        }

        private fun Ability.isKind(kind: AbilityKind): Boolean = when (kind) {
            AbilityKind.Activated -> this is Ability.Activated
            AbilityKind.Triggered -> this is Ability.Triggered
            AbilityKind.Static -> this is Ability.Static
            AbilityKind.Mana -> isManaAbility()
            AbilityKind.Loyalty -> this is Ability.Activated && cost.parts.any { it is CostPart.Loyalty }
            // CR 709.5e: unlocking is a rule of Room permanents, not an ability they have
            AbilityKind.Unlock -> false
            AbilityKind.TurnFaceUp -> this is Ability.SpecialAction && instructions.steps.any { (it as? arcanum.api.Step.Do)?.effect is arcanum.api.Effect.TurnFaceUp }
        }
    }
}

/**
 * "This turn" questions over the tagged events (D33): the events of this turn matched against an
 * [arcanum.api.EventPattern] ([arcanum.engine.trigger.EventMatcher]), as the evaluator's "you" sees them.
 */
internal object History {
    fun happened(
        evaluator: Evaluator, event: arcanum.api.EventPattern, objectId: ObjectId? = null, player: PlayerId? = null,
        // rtr chunk 05: only in this role of the event ("that dealt damage this turn": the source)
        role: arcanum.api.EventRole? = null,
        // dmr fixes: in that turn (this turn when null)
        turn: Int? = null,
    ): Boolean = instances(evaluator, event, turn).any { e ->
        (objectId == null || e.objects.any { (role == null || it.role == role) && objectId in it.ids }) && (player == null || player in e.players)
    }

    /** war chunk 06: whether [event] happened to [objectId] (in [role] when given) during the current combat phase: this turn's events since its
     * beginning of combat step began (CR 506.1); never outside a combat phase. */
    fun happenedThisCombat(evaluator: Evaluator, event: arcanum.api.EventPattern, objectId: ObjectId, role: arcanum.api.EventRole?): Boolean {
        evaluator.board.readingLog()
        val back = lastKnown(evaluator)
        return eventsThisCombat(evaluator.board.state).any { change ->
            arcanum.engine.trigger.EventMatcher.instances(back, event, change, history = true).any { e ->
                e.objects.any { (role == null || it.role == role) && objectId in it.ids }
            }
        }
    }

    /** This turn's events since the current combat phase's beginning of combat step began (CR 506.1); none outside a combat phase. */
    private fun eventsThisCombat(state: GameState): List<arcanum.engine.change.Change> {
        if (state.turn.step !in COMBAT_STEPS) return emptyList()
        val events = state.eventsOf(state.turn.number)
        val began = events.indexOfLast { it is arcanum.engine.change.Change.Step && arcanum.engine.change.Meaning.StepBegan in it.meanings &&
            it.after.step == arcanum.api.TurnStep.BeginningOfCombat }
        return if (began < 0) emptyList() else events.drop(began)
    }

    /** The steps of a combat phase (CR 506.1). */
    private val COMBAT_STEPS: Set<arcanum.api.TurnStep> = setOf(arcanum.api.TurnStep.BeginningOfCombat, arcanum.api.TurnStep.DeclareAttackers,
        arcanum.api.TurnStep.DeclareBlockers, arcanum.api.TurnStep.CombatDamage, arcanum.api.TurnStep.EndOfCombat)

    /** How many times [event] happened in [turn] (this turn when null; fra: the previous turn for "last turn"; ori: only during the current
     * combat phase with [thisCombat]). */
    fun count(evaluator: Evaluator, event: arcanum.api.EventPattern, measure: arcanum.api.Measure, turn: Int? = null, thisCombat: Boolean = false): Int {
        evaluator.board.readingLog()
        val state = evaluator.board.state
        val changes = if (thisCombat) eventsThisCombat(state) else state.eventsOf(turn ?: state.turn.number)
        return when (measure) {
            arcanum.api.Measure.Events -> lastKnown(evaluator).let { back ->
                changes.count { change -> arcanum.engine.trigger.EventMatcher.instances(back, event, change, history = true).isNotEmpty() }
            }
            // mkm chunk 06: each object once ("three or more creatures attacked": a creature attacking in two combats is one creature)
            arcanum.api.Measure.Objects -> instances(evaluator, event, changes).flatMap { e ->
                (e.objects.firstOrNull { it.role == arcanum.api.EventRole.Object || it.role == arcanum.api.EventRole.Before }
                    ?: e.objects.firstOrNull())?.ids.orEmpty()
            }.distinct().size
            arcanum.api.Measure.Amount -> instances(evaluator, event, changes).sumSaturated { it.amount ?: 0 }
            // mkm: each source once, however often it dealt damage
            arcanum.api.Measure.Sources -> instances(evaluator, event, changes).flatMap { e ->
                e.objects.filter { it.role == arcanum.api.EventRole.Source }.flatMap { it.ids }
            }.distinct().size
            // tmt: the qualities among the events' objects, each as it was then ("card types among spells you've cast this turn")
            is arcanum.api.Measure.Distinct -> evaluator.distinct(measure.quality, instances(evaluator, event, changes).flatMap { e ->
                (e.objects.firstOrNull { it.role == arcanum.api.EventRole.Object || it.role == arcanum.api.EventRole.Before }
                    ?: e.objects.firstOrNull())?.ids.orEmpty()
            }.distinct())
        }
    }

    /** tmt: whether [id] was tapped this turn to pay the crew cost of one of [vehicles] (CR 702.122b, c). */
    fun crewed(evaluator: Evaluator, id: ObjectId, vehicles: Set<ObjectId>): Boolean {
        evaluator.board.readingLog()
        val state = evaluator.board.state
        return state.eventsOf(state.turn.number).any { change ->
            change is arcanum.engine.change.Change.Status && change.id == id &&
                change.meanings.any { it is arcanum.engine.change.Meaning.Crewed && it.vehicle in vehicles }
        }
    }

    /** otj: whether [id] was tapped this turn to pay the saddle cost of one of [mounts] (CR 702.171c). */
    fun saddled(evaluator: Evaluator, id: ObjectId, mounts: Set<ObjectId>): Boolean {
        evaluator.board.readingLog()
        val state = evaluator.board.state
        return state.eventsOf(state.turn.number).any { change ->
            change is arcanum.engine.change.Change.Status && change.id == id && change.meanings.any {
                it is arcanum.engine.change.Meaning.PaidFor && it.keyword == arcanum.api.Keyword.Saddle.Kind && it.source in mounts
            }
        }
    }

    /** Spells cast this turn before the cast of [of] (storm, CR 702.40a). */
    fun spellsCastBefore(evaluator: Evaluator, of: List<ObjectId>, spells: ObjectFilter? = null, caster: arcanum.api.PlayerFilter? = null): Int {
        evaluator.board.readingLog()
        val state = evaluator.board.state
        val casts = state.eventsOf(state.turn.number).filter { arcanum.engine.trigger.EventMatcher.isCast(it) }
        val index = casts.indexOfFirst { c -> arcanum.engine.trigger.EventMatcher.castObject(c) in of }
        val before = if (index < 0) casts else casts.take(index)
        if (spells == null && caster == null) return before.size
        // fdn: only the matching spells, judged as they were cast (CR 608.2h), by the matching caster
        return before.map { (it as arcanum.engine.change.Change.StackItemAdded).item }.count { item ->
            (caster == null || evaluator.matches(caster, item.controller)) && (spells == null || evaluator.matches(spells, item.id))
        }
    }

    /** blb gaps 2: whether [id] is the [ObjectFilter.NthSpellThisTurn.n]th spell matching its filter that its caster cast
     * this turn. A cast spell that became the evaluator's own object (CR 400.7) is judged as that object ("the first Otter
     * spell other than Alania"). */
    fun isNthSpell(evaluator: Evaluator, filter: ObjectFilter.NthSpellThisTurn, id: ObjectId): Boolean {
        evaluator.board.readingLog()
        val state = evaluator.board.state
        val casts = state.eventsOf(state.turn.number).filter { arcanum.engine.trigger.EventMatcher.isCast(it) }
            .map { (it as arcanum.engine.change.Change.StackItemAdded).item }
        // khm chunk 08: a permanent is judged as the spell it was ("if it was the second spell you cast this turn", CR 400.7d)
        val found = casts.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: casts.indexOfFirst { Lki.newObject(state, it.id) == id }
        // tla: a spell on the Stack not yet cast (its costs being determined, CR 601.2f) is the next one cast
        val beingCast = found < 0 && state.obj(id)?.zone == Zone.Stack
        if (found < 0 && !beingCast) return false
        val index = if (beingCast) casts.size else found
        val self = evaluator.ctx.self
        fun counts(spell: ObjectId): Boolean {
            val judged = if (self != null && spell != self && Lki.newObject(state, spell) == self) self else spell
            return evaluator.matches(filter.spells, judged)
        }
        if (!counts(id)) return false
        val caster = if (beingCast) evaluator.board.controller(id) else casts[index].controller
        return casts.take(index).count { it.controller == caster && counts(it.id) } + 1 == filter.n
    }

    private fun instances(evaluator: Evaluator, event: arcanum.api.EventPattern, turn: Int? = null): List<TriggerEvent> =
        evaluator.board.state.let { state -> instances(evaluator, event, state.eventsOf(turn ?: state.turn.number)) }

    private fun instances(evaluator: Evaluator, event: arcanum.api.EventPattern, changes: List<arcanum.engine.change.Change>): List<TriggerEvent> {
        evaluator.board.readingLog()
        val back = lastKnown(evaluator)
        return changes.flatMap { arcanum.engine.trigger.EventMatcher.instances(back, event, it, history = true) }
    }

    /** mkm sweep: the history's objects are read as they last existed when they have left since, their controller too (CR 608.2h,
     * 603.10a), whichever board asks: "if you attacked this turn" in a static ability counts an attacker that died since, as
     * chunk 14's sacrificed artifact does. */
    private fun lastKnown(evaluator: Evaluator): Evaluator = Evaluator(arcanum.engine.trigger.LastKnownBoard(evaluator.board), evaluator.ctx)
}

/** Counter kinds that modify power and toughness (CR 122.1a, 613.4c). */
internal val CounterKind.powerToughness: Pair<Int, Int>?
    get() = (this as? CounterKind.PowerToughness)?.let { it.power to it.toughness }

/** znr: the creature types a party has one of each (CR 700.8). */
private val PARTY_ROLES = listOf("Cleric", "Rogue", "Warrior", "Wizard").map { arcanum.api.Subtype(it) }
