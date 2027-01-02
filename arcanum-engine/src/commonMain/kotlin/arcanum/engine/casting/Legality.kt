package arcanum.engine.casting

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CostPart
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.PlayKind
import arcanum.api.Timing
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.api.isManaAbility
import arcanum.engine.input.CastWay
import arcanum.engine.input.Permission
import arcanum.engine.mana.Mana
import arcanum.engine.input.Input
import arcanum.engine.state.GameObject
import arcanum.engine.state.castOrNone
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TurnCount
import arcanum.engine.view.keywordOf
import arcanum.engine.view.AbilityInstance
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.AppliedMechanic
import arcanum.engine.view.Functioning

/**
 * When a player may play a land, cast a spell or activate an ability (CR 117.1, 305, 307.1, 601.3, 602.5, 606.3), and
 * the permissions that let a card be played from elsewhere than its owner's hand (D41).
 */
internal object Legality {
    /** A main phase of [player]'s turn with an empty Stack while they have priority: sorcery timing (CR 307.1). */
    fun sorceryTiming(snap: Snapshot, player: PlayerId): Boolean {
        val s = snap.state
        return s.turn.active == player && s.stack.isEmpty() && s.priority.holder == player &&
            (s.turn.step == TurnStep.PrecombatMain || s.turn.step == TurnStep.PostcombatMain)
    }

    fun hasPriority(snap: Snapshot, player: PlayerId): Boolean = snap.state.priority.holder == player

    // ---- Lands (CR 305)

    /** Why [player] can't play the land [card] now, or null when they can (CR 305.1–305.3). */
    fun cantPlayLand(snap: Snapshot, player: PlayerId, card: ObjectId, face: Int = 0): String? {
        val o = snap.state.obj(card) ?: return "no such card"
        if (face !in playableFaces(o)) return "no face $face to play"
        if (!isLandAsPlayed(snap, o, face)) return "not a land"
        if (o.zone != Zone.Hand || o.owner != player) {
            if (permissions(snap, player, card, PlayKind.Play).isEmpty()) return "no permission to play it from ${o.zone}"
        }
        // rvr: "Your opponents can't play land cards from graveyards" (CR 101.2)
        if (cantPlayLandBy(snap, player, card, face)) return "an effect says this player can't play that land (CR 101.2)"
        if (arcanum.engine.action.Actions.cantEnterAsPlayed(snap, player, card, face)) return "an effect says that land can't enter the battlefield (CR 101.2, 116.2a)"
        // cr 25, CR 702.8a: with flash, any time its player could cast an instant, on their own turn only (CR 305.3)
        if (!sorceryTiming(snap, player) && !(snap.state.turn.active == player && hasPriority(snap, player) && landHasFlash(snap, player, card, face)))
            return "lands are played in your main phase with an empty Stack (CR 305.1)"
        if (snap.state.turn.landsPlayed[player] ?: 0 >= landPlays(snap, player)) return "no land plays left this turn (CR 305.2)"
        return null
    }

    /** The faces a card may be played as: the front, or either of a modal double-faced card (CR 712.9). */
    private fun playableFaces(o: GameObject): List<Int> =
        if (o.definition.layout == Layout.ModalDoubleFaced) o.definition.faces.indices.toList() else listOf(0)

    // cr 43
    /** The faces [card] can be played as a land with, whether or not anyone may now (CR 305.1, 712.9). */
    fun landFaces(snap: Snapshot, card: ObjectId): List<Int> =
        snap.state.obj(card)?.let { o -> playableFaces(o).filter { isLandAsPlayed(snap, o, it) } }.orEmpty()

    /** Whether [o] played as its [face] is a land. woe: a card exiled face down has no characteristics, but it's turned face up as it's played (CR 406.3a):
     * its card's types. */
    private fun isLandAsPlayed(snap: Snapshot, o: GameObject, face: Int): Boolean = CardType.Land in
        if (face == 0 && !(o.faceDown && o.zone == Zone.Exile)) snap.view[o.id]?.characteristics?.types.orEmpty() else o.definition.faces[face].types

    // cr 42
    /** The faces [card] can be played as as a land while a spell or ability resolves (CR 608.2g): either face of a modal double-faced card (CR 712.9), any other
     * card as it is (an Adventure's land, CR 716.3), each a land. None on another player's turn or with no land play left (CR 305.2b, 305.3), or when an
     * effect says [player] can't play that land or it can't enter the battlefield (CR 101.2, 116.2a). */
    fun landFacesByEffect(snap: Snapshot, player: PlayerId, card: ObjectId): List<Int> {
        val o = snap.state.obj(card) ?: return emptyList()
        val turn = snap.state.turn
        if (turn.active != player || (turn.landsPlayed[player] ?: 0) >= landPlays(snap, player)) return emptyList()
        return playableFaces(o).filter { isLandAsPlayed(snap, o, it) && !cantPlayLandBy(snap, player, card, it) &&
            !arcanum.engine.action.Actions.cantEnterAsPlayed(snap, player, card, it) }
    }

    /** Whether the land [card], played with its [face] up, has flash there (CR 702.8a, 712.8c). */
    private fun landHasFlash(snap: Snapshot, player: PlayerId, card: ObjectId, face: Int): Boolean {
        val o = snap.state.obj(card) ?: return false
        val asItIs = face == o.face && !o.faceDown
        // the provisional board is only worked out when something could give that face flash
        if (!asItIs && o.definition.faces[face].abilities.none(::givesFlash) && snap.state.effects.values.none { e -> e.mechanics.any(::grantsFlash) } &&
            snap.state.objects.keys.none { id -> snap.view[id]?.characteristics?.abilities.orEmpty().any { (it.ability as? Ability.Static)?.mechanics.orEmpty().any(::grantsFlash) } })
            return false
        val (board, id) = (if (asItIs) null else asCast(snap.state, player, card, face, faceDown = false, alternative = null)
            ?.let { (state, spell) -> Snapshot(state) to spell }) ?: (snap to card)
        return board.view[id]?.characteristics?.hasKeyword(Keyword.Flash) == true
    }

    /** Lands [player] may play this turn: one plus extra land plays (CR 305.2); [Int.MAX_VALUE] for any number. */
    fun landPlays(snap: Snapshot, player: PlayerId): Int {
        val extras = snap.view.players[player]?.mechanics.orEmpty().mapNotNull { it.mechanic as? Mechanic.ExtraLandPlays }
        if (extras.any { it.count == null }) return Int.MAX_VALUE
        // znr chunk 07b: an effect's amount, fixed as it resolved (CR 608.2h)
        return 1 + extras.sumOf { (it.count ?: 0) + ((it.amount as? arcanum.api.Value.Fixed)?.value ?: 0) }
    }

    // ---- Spells (CR 601.3)

    /** The face a spell has when cast [way] (CR 709.3, 716.3, 712.8). */
    fun face(o: GameObject, way: CastWay): FaceDefinition? = o.definition.faces.getOrNull(way.face)

    /** Faces a card can be cast as: the front, the other half of a split card, an Adventure, a modal double-faced
     * card's back (CR 709.3, 716.3, 712.8). */
    fun castableFaces(o: GameObject): List<Int> {
        val d = o.definition
        return when (d.layout) {
            Layout.Split, Layout.Adventure, Layout.ModalDoubleFaced, Layout.Omen -> d.faces.indices.toList()
            else -> listOf(0)
        }
    }

    /** The [Mechanic.MayPlay] permissions [player] has for [card] in its zone (CR 601.3a, D41) to cast it ([kind] [PlayKind.Cast]) or to play it as
     * a land (any other [kind]). cr 43: one to play lands only lets nobody cast it (CR 305.1, 601.3), one to cast it never lets it be played as a
     * land (CR 305.9). */
    fun permissions(snap: Snapshot, player: PlayerId, card: ObjectId, kind: PlayKind): List<Pair<Permission, AppliedMechanic>> {
        val o = snap.state.obj(card) ?: return emptyList()
        return snap.view[card]?.mechanics.orEmpty().mapNotNull { applied ->
            val m = applied.mechanic as? Mechanic.MayPlay ?: return@mapNotNull null
            // hou fixes: or in the zone the granting effect found it in (CR 400.7j)
            if (m.from != o.zone && !foundElsewhere(applied, card)) return@mapNotNull null
            // A card in a hand is cast by its owner (CR 601.2, "from their hand")
            if (o.zone == Zone.Hand && o.owner != player) return@mapNotNull null
            if (m.how == (if (kind == PlayKind.Cast) PlayKind.Land else PlayKind.Cast)) return@mapNotNull null
            val eval = snap.evaluator(applied.controller, self = applied.source, names = applied.names, holder = player)
            if (!eval.matches(m.holder, player)) return@mapNotNull null
            // hob: "you may play them if you control a Wizard"
            if (m.condition != null && !eval.holds(m.condition!!)) return@mapNotNull null
            if (m.topOnly && snap.state.player(o.owner).library.firstOrNull() != card) return@mapNotNull null
            if (m.perTurn != null && usedThisTurn(snap, applied) >= m.perTurn!!) return@mapNotNull null
            // mom: "you may cast an instant or sorcery spell from among those exiled cards": the granting effect counts the spells left
            if (m.total != null && (applied.effect?.let { snap.state.effects[it] }?.usesLeft ?: m.total!!) <= 0) return@mapNotNull null
            Permission(source = applied.source, ability = applied.origin, effect = applied.effect) to applied
        }
    }

    /** hou fixes, CR 400.7j: whether [applied], a permission to play cards from exile, lets [card] be played from where the effect that grants it found it. */
    fun foundElsewhere(applied: AppliedMechanic, card: ObjectId): Boolean = (applied.mechanic as? Mechanic.MayPlay)?.from == Zone.Exile &&
        (applied.names[arcanum.engine.resolution.Effects.PLAYED_FROM_ELSEWHERE] as? arcanum.engine.state.NamedValue.Objects)?.ids?.contains(card) == true

    private fun usedThisTurn(snap: Snapshot, applied: AppliedMechanic): Int {
        val source = applied.source ?: return 0
        val key = PERMISSION_PREFIX + (applied.origin?.key ?: applied.effect?.value ?: "")
        return snap.state.obj(source)?.uses?.activations.orEmpty()
            .filter { it.key == key && it.turn == snap.state.turn.number }.sumOf { it.count }
    }

    /** The permission [way] names, or the first that applies when it names none and the card isn't in its owner's hand (the first that
     * lets the card be cast as [way] casts it, CR 601.3e, 118.9a). */
    fun permission(snap: Snapshot, player: PlayerId, card: ObjectId, way: CastWay, kind: PlayKind): Pair<Permission, AppliedMechanic>? {
        val all = permissions(snap, player, card, kind)
        if (way.permission != null) return all.firstOrNull { it.first == way.permission }
        // reaudit fixes 22: a permission for some spells only that doesn't let it be cast this way is passed over ([permitsSpell])
        if (all.size < 2) return all.firstOrNull()
        val alternative = alternative(snap, card, way, player)?.second
        return all.firstOrNull { !twoAlternativeCosts(it.second.mechanic as? Mechanic.MayPlay, alternative) &&
            permitsSpell(snap, player, card, way.face, alternative, it.second, precise = true, fused = way.fused, prototyped = way.prototyped) } ?: all.firstOrNull()
    }

    /** cr 02, CR 118.9a, 601.2b: whether casting with [permission] for [alternative] would apply two alternative costs to one spell: the
     * permission's own (flashback, escape, "without paying its mana cost") and the announced one (morph's {3}, spectacle, "rather than
     * pay this spell's mana cost"). Prototype is no alternative cost but another set of characteristics (CR 702.160a, 719.3a); a
     * permission to cast by that very cost ([Mechanic.MayPlay.viaAlternative]) has none of its own. */
    private fun twoAlternativeCosts(permission: Mechanic.MayPlay?, alternative: Mechanic.AlternativeCost?): Boolean =
        permission != null && alternative != null && (permission.cost != null || permission.withoutPaying) &&
            alternative.keyword != Keyword.Prototype.Kind && permission.viaAlternative?.let { it == alternative.keyword } != true

    // gtc
    /** Whether [o] is a split card with fuse (CR 702.102a). */
    fun fusable(o: GameObject): Boolean =
        o.definition.layout == arcanum.api.Layout.Split && o.definition.faces.any { f -> f.abilities.any { it is Keyword.Fuse } }

    /** Why [o] can't be cast fused (CR 702.102a): a split card with fuse, from its owner's hand, both halves at once. cr 03: under a
     * permission to cast it from the hand, or for an alternative cost ("without paying its mana cost", "rather than pay the mana cost": it
     * replaces the halves' mana costs, CR 702.102c, 118.9, 601.2f), too; not face down or as other characteristics ([alternative]). */
    private fun cantFuse(o: GameObject, way: CastWay, fromHand: Boolean, alternative: Mechanic.AlternativeCost?): String? {
        if (!fusable(o)) return "it has no fuse"
        if (!fromHand) return "fused only from your hand (CR 702.102a)"
        if (way.face != 0 || alternative != null && (alternative.faceDown || changesCharacteristics(alternative.keyword)))
            return "both halves can't be cast that way"
        return null
    }

    /** The face [o] has as the spell cast [way] with [permission]. cr 04, CR 712.8a, 712.8c: a permission to cast it transformed (disturb) has its back
     * face judged. */
    private fun faceCast(o: GameObject, way: CastWay, permission: Mechanic.MayPlay?): Int =
        if (permission?.transformed == true && o.definition.layout == Layout.Transform && o.definition.faces.size > 1) 1 else way.face

    /** Why [player] can't begin to cast [card] [way] now, or null when they can (CR 601.3, 117.1a). Costs and targets
     * are checked as the cast goes on. */
    fun cantCast(snap: Snapshot, player: PlayerId, card: ObjectId, way: CastWay): String? {
        val o = snap.state.obj(card) ?: return "no such card"
        if (way.face !in castableFaces(o)) return "face ${way.face} can't be cast"
        val fromHand = o.zone == Zone.Hand && o.owner == player
        val permission = if (fromHand && way.permission == null) null else permission(snap, player, card, way, PlayKind.Cast)
        val up = faceCast(o, way, permission?.second?.mechanic as? Mechanic.MayPlay)
        val face = o.definition.faces.getOrNull(up) ?: return "no face $up"
        val chars = snap.view[card]?.characteristics
        val alternative = alternative(snap, card, way, player)
        val faceDown = alternative?.second?.faceDown == true
        val types = if (faceDown) listOf(CardType.Creature)
            else if (way.fused) o.definition.faces.flatMap { it.types }.distinct().let { t -> if (CardType.Sorcery in t) t - CardType.Instant else t }
            else face.types
        if (CardType.Land in types) return "lands are played, not cast (CR 305.9)"
        if (!hasPriority(snap, player)) return "$player doesn't have priority"
        if (!fromHand && permission == null) return "no permission to cast it from ${o.zone}"
        // CR 702.127a: an aftermath half is cast only from a graveyard, and its permission is for that half only
        val aftermathHalf = face.abilities.any { it == Keyword.Aftermath }
        if (aftermathHalf && o.zone != Zone.Graveyard) return "that half is cast only from a graveyard (CR 702.127a)"
        val byAftermath = (permission?.second?.origin as? AbilityOrigin.Expansion)?.let { e ->
            chars?.abilities.orEmpty().firstOrNull { it.origin == e.keyword }?.ability == Keyword.Aftermath } == true
        if (byAftermath && !aftermathHalf) return "only the aftermath half is cast from a graveyard (CR 702.127a)"
        // cr 15, CR 719.3, 118.9a: prototyped for another alternative cost than its prototype's mana cost
        if (way.prototyped && (way.alternative == null || way.fused || way.face != 0 || !prototype(o))) return "it can't be cast prototyped that way"
        if (way.alternative != null && alternative == null) return "no such alternative cost, or its condition isn't met"
        if (way.prototyped && (faceDown || alternative?.second?.keyword == Keyword.Prototype.Kind)) return "it can't be cast prototyped that way"
        alternative?.let { (inst, alt) ->
            notItsCost(o, up, inst, alt, permission?.second?.mechanic as? Mechanic.MayPlay)?.let { return it }
        }
        // tmt: a permission to cast only by an alternative cost ("using their sneak abilities", "using its bestow ability")
        (permission?.second?.mechanic as? Mechanic.MayPlay)?.viaAlternative?.let { via ->
            if (alternative?.second?.keyword != via) return "only by its ${via.text.lowercase()} cost"
        }
        if (twoAlternativeCosts(permission?.second?.mechanic as? Mechanic.MayPlay, alternative?.second))
            return "only one alternative cost can be applied to a spell (CR 118.9a)"
        // msh: sneak (CR 702.190a): only during the caster's declare blockers step, then as though it had flash
        val during = alternative?.second?.duringYour
        if (during != null && (snap.state.turn.active != player || snap.state.turn.step != during)) return "only during your $during step (CR 702.190a)"
        if (way.fused) cantFuse(o, way, fromHand, alternative?.second)?.let { return it }
        // CR 307.1, 702.8a: sorcery timing unless it's an instant or has flash
        // A permission a mark gives may hold it to sorcery timing (a plotted card, CR 702.170d)
        val asSorcery = arcanum.engine.foretell.MarkCasts.asSorcery(permission?.second?.origin)
        // cr 02, CR 702.37c, 708.4: what applies to casting a card face down applies to the face-down spell, not to the face-up card: rules
        // and effects are tested on that spell, and the card's own text (its flash, "cast this spell only …") doesn't count
        val asFaceDown by lazy { asCast(snap.state, player, card, way.face, faceDown = true, alternative?.second?.keyword)
            ?.let { (state, spell) -> Snapshot(state) to spell } ?: (snap to card) }
        // cr 03, CR 702.103d, 601.3e: cast bestowed or prototyped, only the spell as proposed is judged whether it may be cast now ("you may
        // cast Aura spells as though they had flash", the CR 601.3b example), its own flash among its abilities, and what prohibits it
        val changed = alternative?.second?.takeIf { way.prototyped || changesCharacteristics(it.keyword) }
        val asChanged by lazy { changed?.let { alt -> asCast(snap.state, player, card, up, false, alt.keyword, prototyped = way.prototyped)
            ?.let { (state, spell) -> Snapshot(state) to spell } } }
        // cr 04, CR 709.3a, 712.8c, 601.3e: and only the half or face being cast is judged, not the card as it is where it is
        val asFace by lazy { if (way.fused) null else asFace(snap, player, card, up) }
        val choosesX = xChosen(permission?.second?.mechanic as? Mechanic.MayPlay, alternative?.second)
        // cr 44, CR 601.3b: "without paying their mana costs and as though they had flash" is about what is cast with that permission only
        val instant by lazy { !asSorcery && (during != null || (permission?.second?.mechanic as? Mechanic.MayPlay)?.asThoughFlash == true || if (faceDown) faceDownAtInstantSpeed(snap, player, card, asFaceDown) else
            asChanged?.let { (board, spell) -> board.view[spell]?.characteristics.let { c ->
                instantSpeed(board, player, spell, c?.types.orEmpty(), c?.hasKeyword(Keyword.Flash) == true || ownConditionalFlash(snap, player, card), changed,
                    someX = choosesX) } ||
                // cr 44: an effect that names the card, whatever spell is made of it
                cardAsThoughFlash(snap, card) }
                ?: faceAtInstantSpeed(snap, player, card, types, alternative?.second, choosesX) { asFace }) }
        if (!sorceryTiming(snap, player)) {
            if (!instant) return "only as a sorcery: your main phase, empty Stack (CR 307.1)"
            if (hasRule(snap, player) { it is Mechanic.CastOnlyAsSorcery } &&
                (if (faceDown) asFaceDown else asChanged ?: asFace ?: (snap to card)).let { (board, spell) -> onlyAsSorcery(board, player, spell) })
                return "$player can cast it only as a sorcery (CR 307.5)"
        }
        legendarySpellWithoutLegend(snap, player, face, types)?.let { return it }
        if (!faceDown) restriction(snap, player, card, up.takeIf { !way.fused })?.let { return it }
        // rvr sweep, CR 601.3a, 601.3e: cast prototyped or bestowed the spell has other characteristics (CR 719.3b, 702.103b): the
        // prohibition is tested on the spell as proposed ([prohibitedAsProposed]), not on the card as it is now
        if (faceDown) {
            if (hasRule(snap, player) { it is Mechanic.CantCast } && cantCastBy(asFaceDown.first, player, asFaceDown.second)) return "$player can't cast it face down"
        } else if (changed != null) {
            // cr 47, CR 601.3a: some X it can be announced with may take it out of the prohibition, as for any other spell
            if (hasRule(snap, player) { it is Mechanic.CantCast } && asChanged?.let { (board, spell) -> cantCastBy(board, player, spell) &&
                    !(choosesX && someXEscapes(board, player, spell)) } == true)
                return "$player can't cast it"
        } else if (hasRule(snap, player) { it is Mechanic.CantCast } &&
            (asFace ?: (snap to card)).let { (board, spell) -> cantCastBy(board, player, spell) &&
                !(choosesX && someXEscapes(board, player, spell)) })
            return "$player can't cast it"
        // A permission for some spells only ("it may not be cast as an Adventure this way", CR 716.4; "creature spells", "a permanent spell
        // with mana value 2 or less"): the spell this way of casting it makes (reaudit fixes 02, 22: CR 601.3e); last, as the dearest check
        permission?.second?.let { applied ->
            if (!permitsSpell(snap, player, card, way.face, alternative?.second, applied, precise = true, fused = way.fused,
                    prototyped = way.prototyped))
                return "that permission doesn't let it be cast as ${if (faceDown) "a face-down spell" else face.name}"
        }
        return null
    }

    /**
     * reaudit fixes 22: whether the permission [applied] lets [card] be cast as its [face] (for [alternative], face down when that's a
     * morph-like cost) when it is for some spells only ([Mechanic.MayPlay.resultingSpell]: "you may cast creature spells from the top of
     * your library", "a permanent spell with mana value 2 or less from your graveyard"): the spell that cast would make is judged, not the
     * card where it is (CR 601.3e): an Adventure (CR 716.3a), one half of a split card (CR 709.3a), the face of a modal double-faced card
     * cast (CR 712.8c), a face-down spell (CR 708.2; the CR 601.3e example of a noncreature card with morph), a bestowed or prototyped
     * one (CR 702.103b, 718.3b). A card cast face up as its only face is judged as it is where it is, its characteristics there being the
     * spell's. Otherwise its printed face answers type, subtype, mana value and the like ([faceMatches]); what that can't answer is judged
     * on a provisional Stack when [precise] ([asSpellMatches]), and taken as allowed when not (the [arcanum.engine.state.ObjectStatus.Playable]
     * view, which names every card a cast may be begun from, CR 601.3). cr 57, CR 601.2b, 601.2e, 202.3e: with {X} in its cost to choose, some X the
     * permission allows ("spells with mana value 4 or greater") is enough to begin; the X announced is judged as proposed ([permissionLostAsProposed]).
     */
    fun permitsSpell(snap: Snapshot, player: PlayerId, card: ObjectId, face: Int, alternative: Mechanic.AlternativeCost?, applied: AppliedMechanic,
                     precise: Boolean, fused: Boolean = false, prototyped: Boolean = false): Boolean {
        val terms = applied.mechanic as? Mechanic.MayPlay
        val filter = terms?.resultingSpell?.let(::asResultingSpell) ?: return true
        val o = snap.state.obj(card) ?: return false
        val choosesX = xChosen(terms, alternative)
        fun someX(board: Snapshot, spell: ObjectId, e: arcanum.engine.query.Evaluator): Boolean = e.matches(filter, spell) ||
            choosesX && hasX(board, spell) && (1..X_CONSIDERED).any { x -> e.with(e.ctx.copy(tested = spell, prospectiveX = x)).matches(filter, spell) }
        val faceDown = alternative?.faceDown == true
        val changed = alternative?.keyword?.takeIf(::changesCharacteristics)
        val context = arcanum.engine.query.Context(applied.controller, self = applied.source, names = applied.names, holder = player)
        // cr 03: cast [fused], the spell is both halves combined (CR 702.102b, 709.4d): judged on the provisional Stack
        val asItIs = !faceDown && changed == null && !fused && !prototyped
        if (asItIs && !o.faceDown && face == o.face && castableFaces(o).size == 1)
            return someX(snap, card, snap.evaluator(applied.controller, self = applied.source, names = applied.names, holder = player))
        if (asItIs) o.definition.faces.getOrNull(face)?.let { f ->
            val altered = alteredFromPrint(o, snap.view[card])
            val atZero = faceMatches(filter, f, altered)
            val hasX = choosesX && f.manaCost?.symbols.orEmpty().any { it is arcanum.api.ManaSymbol.Variable }
            if (atZero == false && hasX && (1..X_CONSIDERED).any { x -> faceMatches(filter, f, altered, x) != false }) null else atZero
        }?.let { return it }
        if (!precise) return true
        val (state, spell) = asCast(snap.state, player, card, face, faceDown, changed, fused, prototyped) ?: return false
        val board = Snapshot(state)
        return someX(board, spell, arcanum.engine.query.Evaluator(board.board, context))
    }

    /** Why the alternative cost [alternative] of [instance] can't be announced for [o] cast as its [face] with [permission] (CR 601.2b), or null. */
    private fun notItsCost(o: GameObject, face: Int, instance: AbilityInstance, alternative: Mechanic.AlternativeCost, permission: Mechanic.MayPlay?): String? {
        // cr 04, CR 709.3a, 712.8c, 716.3a: an alternative cost printed on another half or face isn't the spell's
        (instance.origin.root as? AbilityOrigin.Printed)?.let { if (it.face != face) return "that alternative cost is for its other face" }
        // eoe: an alternative cost for a card cast from one zone only (warp: "from your hand", CR 702.185a), or from where a permission
        // names its keyword ("You may cast this card from your graveyard using its warp ability")
        val only = alternative.from ?: return null
        val via = permission?.viaAlternative
        if (o.zone != only && (via == null || via != alternative.keyword)) return "that alternative cost is only for a card cast from the ${only.toString().lowercase()}"
        return null
    }

    /**
     * Why [player] can't cast [card] as its [face] while a spell or ability resolves and tells them to, on its [terms] (CR 608.2g, 601.3):
     * the effect allows it, so timing and permissions don't matter, but lands aren't cast (CR 305.9), and an effect
     * that says they can't (CR 101.2), the card's own casting condition (CR 601.3e) or the rules for the kind of card it is (an aftermath half,
     * a legendary sorcery) still stop it. cr 15: cast [prototyped], the
     * prototyped spell is judged (CR 719.3a). cr 41: cast for [alternative], a bestowed spell is (CR 702.103d); what only an X its caster
     * still chooses takes out of a prohibition may be begun (CR 601.3a), and is judged again with that X ([prohibitedAsProposed]).
     */
    fun cantCastByEffect(snap: Snapshot, player: PlayerId, card: ObjectId, face: Int, terms: Mechanic.MayPlay,
                         alternative: Mechanic.AlternativeCost? = null, prototyped: Boolean = false): String? {
        val o = snap.state.obj(card) ?: return "no such card"
        // cr 44, CR 702.37c, 702.168b: cast face down, only the face-down creature spell is judged, not the card (a land with morph too)
        if (alternative?.faceDown == true) {
            if (!hasRule(snap, player) { it is Mechanic.CantCast || it is Mechanic.CastOnlyAsSorcery }) return null
            val (state, spell) = asCast(snap.state, player, card, face, faceDown = true, alternative.keyword) ?: return "no such card"
            val board = Snapshot(state)
            if (cantCastBy(board, player, spell)) return "$player can't cast it face down"
            return if (onlyAsSorcery(board, player, spell)) "$player can cast it only as a sorcery (CR 307.5)" else null
        }
        val f = o.definition.faces.getOrNull(face) ?: return "no face $face"
        if (CardType.Land in f.types) return "lands are played, not cast (CR 305.9)"
        if (o.zone != Zone.Graveyard && f.abilities.any { it == Keyword.Aftermath }) return "that half is cast only from a graveyard (CR 702.127a)"
        legendarySpellWithoutLegend(snap, player, f, f.types)?.let { return it }
        restriction(snap, player, card, face, timing = false)?.let { return it }
        val changed = prototyped || changesCharacteristics(alternative?.keyword)
        // cr 04, CR 709.3a, 712.8c: only the half or face being cast is judged
        val (board, spell) = (if (hasRule(snap, player) { it is Mechanic.CantCast || it is Mechanic.CastOnlyAsSorcery }) {
            if (changed) asCast(snap.state, player, card, face, faceDown = false, alternative?.keyword ?: Keyword.Prototype.Kind, prototyped = prototyped)
                ?.let { (state, on) -> Snapshot(state) to on }
            else asFace(snap, player, card, face)
        } else null)
            ?: (snap to card)
        if (cantCastBy(board, player, spell) && !(xChosen(terms, alternative) && someXEscapes(board, player, spell))) return "$player can't cast it"
        // rvr chunk 04: "can cast spells only any time they could cast a sorcery" needs priority, so not while resolving (CR 307.5)
        if (onlyAsSorcery(board, player, spell)) return "$player can cast it only as a sorcery (CR 307.5)"
        return null
    }

    /** As [cantCastByEffect] for [card], a split card, with both halves (CR 702.102a): one spell with the characteristics of both (CR 709.4d), so a rule about some spells is held to that one,
     * not to each half, whose own casting conditions both count. cr 47: some X of either half's cost, chosen on the effect's [terms] or for [alternative],
     * may take it out of a prohibition (CR 601.3a, 709.4d). */
    fun cantCastFusedByEffect(snap: Snapshot, player: PlayerId, card: ObjectId, terms: Mechanic.MayPlay, alternative: Mechanic.AlternativeCost? = null): String? {
        val o = snap.state.obj(card) ?: return "no such card"
        o.definition.faces.indices.forEach { face -> restriction(snap, player, card, face, timing = false)?.let { return it } }
        if (!hasRule(snap, player) { it is Mechanic.CantCast || it is Mechanic.CastOnlyAsSorcery }) return null
        val (state, spell) = asCast(snap.state, player, card, face = 0, faceDown = false, alternative = null, fused = true) ?: return null
        val board = Snapshot(state)
        if (cantCastBy(board, player, spell) && !(xChosen(terms, alternative) && someXEscapes(board, player, spell))) return "$player can't cast it with both halves"
        if (onlyAsSorcery(board, player, spell)) return "$player can cast it only as a sorcery (CR 307.5)"
        return null
    }

    /**
     * cr 41: the alternative costs [player] may announce for [card] cast as its [face] by an effect on its [terms] (CR 601.2b, 608.2g): those of
     * [alternativeCosts] for the spell it is there ([notItsCost]) that no rule keeps it from being cast for ([cantCastByEffect]). None when the
     * terms are an alternative cost already (CR 118.9a), and none for a step "you could cast an instant" in (sneak, CR 702.190a): nobody has
     * priority while something resolves (CR 304.5). cr 44: morph's and disguise's {3} among them (CR 702.37c, 702.168b); prototype is no cost but other characteristics (CR 719.3).
     * [fused]: for a split card with both halves, judged as the one spell it is already ([cantCastFusedByEffect]).
     */
    fun alternativesByEffect(snap: Snapshot, player: PlayerId, card: ObjectId, face: Int, terms: Mechanic.MayPlay,
                             prototyped: Boolean = false, fused: Boolean = false): List<Pair<AbilityInstance, Mechanic.AlternativeCost>> {
        val o = snap.state.obj(card) ?: return emptyList()
        if (terms.withoutPaying || terms.cost != null) return emptyList()
        return alternativeCosts(snap, card, player, prototyped, face.takeIf { !fused }).filter { (inst, m) ->
            !(m.faceDown && (prototyped || fused)) && m.duringYour == null && m.keyword != Keyword.Prototype.Kind && notItsCost(o, face, inst, m, terms) == null &&
                (if (fused) cantCastFusedByEffect(snap, player, card, terms, m) else cantCastByEffect(snap, player, card, face, terms, m, prototyped)) == null
        }
    }

    /** Whether a rule [player] is under ([arcanum.engine.view.PlayerView.mechanics]) is one [of] these. */
    private fun hasRule(snap: Snapshot, player: PlayerId, of: (Mechanic) -> Boolean): Boolean =
        snap.view.players[player]?.mechanics.orEmpty().any { of(it.mechanic) }

    /** Whether [o] cast as its [face] isn't what it is where it is ([asFace]). */
    private fun judgedAsFace(o: GameObject, face: Int): Boolean = castableFaces(o).size > 1 || o.faceDown || face != o.face

    /** cr 04, CR 709.3a, 712.8c, 716.3a, 601.3e: [card] as the spell its [face] would be, on a provisional board ([asCast]), when that isn't the
     * card as it is where it is: a card with several faces to cast (in a hand a split card is both halves combined, CR 709.4, a double-faced
     * one its front, CR 712.6a), one cast transformed, or one face down in exile; null when the card itself is judged. */
    private fun asFace(snap: Snapshot, player: PlayerId, card: ObjectId, face: Int): Pair<Snapshot, ObjectId>? {
        val o = snap.state.obj(card) ?: return null
        if (!judgedAsFace(o, face)) return null
        return asCast(snap.state, player, card, face, faceDown = false, alternative = null)?.let { (state, spell) -> Snapshot(state) to spell }
    }

    /** cr 04: whether [card] cast as its [face] (of [types]) may be begun any time [player] could cast an instant ([instantSpeed]), judged as the
     * spell [asFace] gives when that face isn't the card as it is where it is: only its own flash and "as though it had flash" count, and
     * effects for some spells ask what it is (CR 709.3a, 712.8c, 601.3b). What an effect says of the card itself counts for every face.
     * [choosesX]: its X is still [player]'s to choose. */
    private fun faceAtInstantSpeed(snap: Snapshot, player: PlayerId, card: ObjectId, types: List<CardType>,
                                   alternative: Mechanic.AlternativeCost?, choosesX: Boolean, asFace: () -> Pair<Snapshot, ObjectId>?): Boolean {
        if (CardType.Instant in types || alternative?.flash == true) return true
        val o = snap.state.obj(card) ?: return false
        val view = snap.view[card]
        // the provisional board is only worked out when something could give it flash
        val could = view?.characteristics?.hasKeyword(Keyword.Flash) == true || view?.has { it == Mechanic.InstantSpeed } == true ||
            hasRule(snap, player) { it is Mechanic.CastAsThoughFlash } || snap.view.game.rules.any { it.mechanic == Mechanic.InstantSpeed } ||
            o.definition.faces.any { f -> f.abilities.any(::givesFlash) }
        if (!could) return false
        val (board, spell) = asFace() ?: (snap to card)
        val flash = board.view[spell]?.characteristics?.hasKeyword(Keyword.Flash) == true || ownConditionalFlash(board, player, spell)
        // cr 47: its own "as though it had flash if …" is judged for the caster on that spell ([ownAsThoughFlash])
        return instantSpeed(board, player, spell, types, flash, alternative, someX = choosesX) ||
            spell != card && (cardAsThoughFlash(snap, card) || beginsWithOwnFlash(snap, player, card) { board to spell })
    }

    // cr 62
    /** CR 601.3d: whether [player] may begin to cast [card] as though it had flash by the own words of the [spell] it is cast as, whatever is announced for it: "has
     * flash" or "you may cast this spell as though it had flash" under a condition met now, on [snap], with the card still where it is ("if you have seven or
     * more cards in hand"). Such a cast goes on when the condition stops being met (CR 601.6a). A condition on X is judged as proposed ([flashLostAsProposed]). */
    private fun beginsWithOwnFlash(snap: Snapshot, player: PlayerId, card: ObjectId, spell: () -> Pair<Snapshot, ObjectId>): Boolean {
        if (snap.state.obj(card)?.definition?.faces.orEmpty().none { f -> f.abilities.any(::givesFlash) }) return false
        val (board, id) = spell()
        val eval = snap.evaluator(player, self = card)
        return board.view[id]?.characteristics?.abilities.orEmpty().any { inst ->
            val static = inst.ability as? Ability.Static ?: return@any false
            static.affects == arcanum.api.Affected.Objects(arcanum.api.Objects.Self) &&
                static.mechanics.any { m -> m == Mechanic.InstantSpeed || m is Mechanic.GainAbilities && Keyword.Flash in m.abilities } &&
                static.condition?.let { !readsX(it) && eval.holds(it) } ?: true
        }
    }

    private fun readsX(condition: arcanum.api.Condition): Boolean =
        Costs.readsX(FORMAT.encodeToString(arcanum.api.Condition.serializer(), condition))

    private val FORMAT = kotlinx.serialization.json.Json

    /** [Announced.Spell.cardAsThoughFlash][arcanum.engine.decision.Announced.Spell.cardAsThoughFlash] of [card] as [way] begins its cast. */
    fun begunAsThoughFlash(snap: Snapshot, player: PlayerId, card: ObjectId, way: arcanum.engine.input.CastWay, face: Int, faceDown: Boolean): Boolean =
        cardAsThoughFlash(snap, card) || !faceDown && beginsWithOwnFlash(snap, player, card) { (if (way.fused) null else asFace(snap, player, card, face)) ?: (snap to card) }

    private fun grantsFlash(m: Mechanic): Boolean = m is Mechanic.GainAbilities && Keyword.Flash in m.abilities

    private fun givesFlash(ability: Ability): Boolean = ability == Keyword.Flash || ability is Ability.Static && ability.mechanics.any { m ->
        m == Mechanic.InstantSpeed || m is Mechanic.AdditionalCost && m.flash || m is Mechanic.GainAbilities && Keyword.Flash in m.abilities }

    /** rvr chunk 04: [Mechanic.CastOnlyAsSorcery] on [player] for this spell (CR 307.5), the card tested as the spell it would be
     * ([asProspectiveSpell]). */
    private fun onlyAsSorcery(snap: Snapshot, player: PlayerId, card: ObjectId): Boolean =
        snap.view.players[player]?.mechanics.orEmpty().any { applied ->
            val m = applied.mechanic as? Mechanic.CastOnlyAsSorcery ?: return@any false
            asProspectiveSpell(snap, applied, player, card).matches(asSpell(m.spells), card)
        }

    /**
     * SQNUTD fix, CR 601.2a, 601.3: the evaluator for a rule [applied] on [player] about the spells they cast, testing [card] as the
     * spell it would be if [player] cast it from where it is now: cast from its zone ("from anywhere other than their hands" holds
     * for an exiled card, not for one in their hand) and controlled by [player], whoever controls the rule. A card already on the
     * Stack (being cast) is read as it was cast.
     */
    private fun asProspectiveSpell(snap: Snapshot, applied: arcanum.engine.view.AppliedMechanic, player: PlayerId, card: ObjectId) =
        snap.evaluator(applied.controller, self = applied.source, names = applied.names).let { e ->
            e.with(e.ctx.copy(tested = card, affectedPlayer = player, prospectiveCast = true, caster = player))
        }

    /** rvr chunk 04: "The next sorcery spell you cast this turn can be cast as though it had flash": [Mechanic.InstantSpeed] of an effect
     * on [player]'s next spells, tested on the card as the spell it would be (CR 601.3a, 611.2f); casting it uses the effect up. */
    private fun nextSpellFlash(snap: Snapshot, player: PlayerId, card: ObjectId, x: Int? = null): Boolean = snap.view.game.rules.any { applied ->
        if (applied.mechanic != Mechanic.InstantSpeed || applied.controller != player) return@any false
        val id = applied.effect ?: return@any false
        val effect = snap.state.effects[id]?.takeIf { it.affects is arcanum.api.Affected.NextSpells } ?: return@any false
        val e = snap.evaluator(player, self = effect.source, names = effect.names)
        NextSpells.appliesTo(snap.state, id, e.with(e.ctx.copy(prospectiveCast = true, tested = if (x == null) e.ctx.tested else card, prospectiveX = x)), card)
    }

    /** A filter on the spell a card will become ("if it's an instant spell with mana value 2 or less"), judged on the card before it is
     * cast: the object being cast becomes a spell (CR 601.2a), so the filter's "spell" part holds for it. */
    internal fun asResultingSpell(filter: ObjectFilter): ObjectFilter = when (filter) {
        is ObjectFilter.Category -> if (filter.category == arcanum.api.ObjectCategory.Spell) ObjectFilter.Any else filter
        is ObjectFilter.And -> ObjectFilter.And(filter.all.map(::asResultingSpell))
        is ObjectFilter.Or -> ObjectFilter.Or(filter.any.map(::asResultingSpell))
        is ObjectFilter.Not -> ObjectFilter.Not(asResultingSpell(filter.filter))
        else -> filter
    }

    /** reaudit fixes 22: whether the permission [applied] may let [player] cast [card] some way ([permitsSpell], not [precise][permitsSpell]):
     * a face that isn't a land (CR 305.9) cast face up, or for an alternative cost that changes what the spell is (face down, bestowed). cr 43:
     * false for a land with no such way, whatever spells the permission is for. */
    fun permitsSomeSpell(snap: Snapshot, player: PlayerId, card: ObjectId, applied: AppliedMechanic): Boolean {
        val o = snap.state.obj(card) ?: return false
        if (castableFaces(o).any { f -> CardType.Land !in o.definition.faces[f].types && permitsSpell(snap, player, card, f, null, applied, precise = false) }) return true
        return alternativeCosts(snap, card, player).any { (_, alt) ->
            (alt.faceDown || changesCharacteristics(alt.keyword)) && permitsSpell(snap, player, card, o.face, alt, applied, precise = false)
        }
    }

    /**
     * reaudit fixes 02: whether casting [card] as its [face] would make a spell [matches] accepts (CR 601.3e): only the characteristics it
     * would have on the Stack count, an Adventure's (CR 716.3a), one half of a split card (CR 709.3a), the face of a modal double-faced
     * card cast (CR 712.8c), with the continuous effects that would apply to it there (CR 601.3e). It is judged as a provisional spell of
     * [player] on a copy of the game; a card exiled face down is cast face up (CR 601.2a, 708.2). [matches] judges the object on that board.
     * reaudit fixes 22: cast [faceDown] (morph, disguise), it is a face-down spell (CR 708.2); cast for the alternative cost [alternative]
     * that changes what it is (bestow, prototype), it has those characteristics (CR 702.103b, 718.3b); cr 15: so it has [prototyped] for
     * any other cost.
     */
    fun asSpellMatches(state: arcanum.engine.state.GameState, player: PlayerId, card: ObjectId, face: Int, faceDown: Boolean = false,
                       alternative: arcanum.api.KeywordKind? = null, fused: Boolean = false, prototyped: Boolean = false,
                       matches: (arcanum.engine.query.ViewBoard, ObjectId) -> Boolean): Boolean {
        val (s, spell) = asCast(state, player, card, face, faceDown, alternative, fused, prototyped) ?: return false
        return matches(arcanum.engine.query.ViewBoard(s, arcanum.engine.Engine.view(s)), spell)
    }

    /** The provisional board of [asSpellMatches] and the spell on it, cast from where [card] is (CR 601.2a); null when there is no card. */
    private fun asCast(state: arcanum.engine.state.GameState, player: PlayerId, card: ObjectId, face: Int, faceDown: Boolean,
                       alternative: arcanum.api.KeywordKind?, fused: Boolean = false, prototyped: Boolean = false): Pair<arcanum.engine.state.GameState, ObjectId>? {
        val o = state.obj(card) ?: return null
        if (o.zone == Zone.Stack) return state to card
        val s = state.deepCopy()
        if (o.faceDown && !faceDown) s.apply(arcanum.engine.change.Change.Status(card, arcanum.engine.state.StatusFlag.FaceDown, before = true, after = false))
        s.apply(arcanum.engine.change.Changes.move(s, listOf(card), Zone.Stack, controller = player, faceDown = faceDown))
        val spell = (card as? ObjectId.Card)?.next() ?: return null
        val up = s.obj(spell)?.face ?: return null
        if (up != face && !faceDown) s.apply(arcanum.engine.change.Change.Face(spell, up, face))
        s.obj(spell)?.let { moved ->
            s._objects[spell] = moved.copy(cast = moved.castOrNone.copy(castFrom = o.zone, castBy = arcanum.engine.state.CastFacts.castBy(player, moved.owner), fused = fused || moved.castOrNone.fused, prototypedAsWell = prototyped,
                alternative = alternative?.let { arcanum.engine.state.PaidCost(it, 1) } ?: moved.castOrNone.alternative))
        }
        return s to spell
    }

    /** cr 02, CR 702.37c, 708.4, 601.3b: whether a face-down cast of [card] may be begun any time [player] could cast an instant: an effect
     * gives the 2/2 creature spell [spell] flash or lets [player] cast it as though it had flash. The card's own flash doesn't count. An
     * effect that lets [player] cast [card] itself so ("you may cast them as though they had flash") counts however it is cast. */
    private fun faceDownAtInstantSpeed(snap: Snapshot, player: PlayerId, card: ObjectId, spell: Pair<Snapshot, ObjectId>): Boolean {
        val (board, id) = spell
        return board.view[id]?.characteristics?.hasKeyword(Keyword.Flash) == true || castsAsThoughFlash(board, player, id) || nextSpellFlash(board, player, id) ||
            cardAsThoughFlash(snap, card)
    }

    // cr 44
    /** Whether an effect lets [card] itself be cast as though it had flash ("cards exiled with ~ … you may cast them as though they had flash",
     * CR 601.3b), however it is cast; not what the card says of itself. */
    fun cardAsThoughFlash(snap: Snapshot, card: ObjectId): Boolean =
        snap.view[card]?.mechanics.orEmpty().any { it.mechanic == Mechanic.InstantSpeed && it.source != card }

    /** Whether the spell [plan] proposes was begun with an effect that lets it be cast as though it had flash whatever is announced for it: the
     * permission it is cast with, or one about the card itself; cr 62: or its own words, their condition met then (CR 601.6a). */
    private fun begunAsThoughFlash(plan: Plan): Boolean =
        plan.permission?.first?.asThoughFlash == true || (plan.c.what as? arcanum.engine.decision.Announced.Spell)?.cardAsThoughFlash == true

    // tdm
    /** Whether the spell [plan] proposes can be cast now without the additional cost of [key] that lets it be cast as though it had flash: an effect casts it,
     * whose timing doesn't matter (CR 608.2g), it is cast when a sorcery could be, apart from the spell itself on the Stack (CR 307.1), or it is an instant.
     * cr 67: or anything else lets it be cast then: its own flash or a granted one, an effect or a rule on its player, its alternative cost, another such
     * additional cost (CR 601.3b, c, 702.8a). */
    fun flashWithoutCost(plan: Plan, key: String): Boolean {
        if (plan.byEffect || begunAsThoughFlash(plan) || sorceryTime(plan) || plan.flashByCost(besides = key)) return true
        val c = plan.snap.view[plan.itemId]?.characteristics ?: return false
        return instantSpeed(plan.snap, plan.player, plan.itemId, c.types, c.hasKeyword(Keyword.Flash), plan.alternative?.second, plan.item.announced["X"],
            someX = xOpen(plan), byCost = false)
    }

    /** Whether the spell [plan] proposes could be cast now as a sorcery is, apart from the spell itself on the Stack (CR 307.1). */
    private fun sorceryTime(plan: Plan): Boolean = plan.snap.state.let { s ->
        s.turn.active == plan.player && s.stack.all { it == plan.itemId } && (s.turn.step == TurnStep.PrecombatMain || s.turn.step == TurnStep.PostcombatMain) }

    // vcube sweep
    /** Whether card [o], seen as [seen], is every creature type, or an effect gives it other types, subtypes, supertypes or colors than any of its faces, or all of them
     * together (a split card off the Stack, CR 709.4), has printed. */
    private fun alteredFromPrint(o: arcanum.engine.state.GameObject, seen: arcanum.engine.view.ObjectView?): Boolean {
        val c = seen?.characteristics ?: return false
        fun <T> printed(now: Collection<T>, of: (FaceDefinition) -> Collection<T>): Boolean {
            val faces = o.definition.faces.map { of(it).toSet() }
            return now.toSet().let { it in faces || it == faces.flatten().toSet() }
        }
        // cr 70, CR 702.73a: every creature type, a changeling's own ability included, which the type line doesn't say
        return c.allCreatureTypes || seen.coloredWithAll != null || !printed(c.types) { it.types } || !printed(c.subtypes) { it.subtypes } ||
            !printed(c.supertypes) { it.supertypes } || !printed(c.colors) { arcanum.engine.view.Copiable.colorsOf(it) }
    }

    /**
     * Whether the printed [face] makes a spell [filter] accepts, or null when the filter asks what the face alone can't answer (what
     * other objects are, a count on the board). reaudit fixes 22: its types, subtypes, supertypes, colours, mana value (with its X as [x], CR 202.3e),
     * printed power and toughness and keywords, and these combined. vcube chunk 10, sweep: not its types and
     * whether it's colorless while an effect changes those of the card ([altered], CR 105.3, 613.1d-e).
     */
    private fun faceMatches(filter: ObjectFilter, face: arcanum.api.FaceDefinition, altered: Boolean, x: Int = 0): Boolean? = when (filter) {
        ObjectFilter.Any -> true
        is ObjectFilter.Not -> faceMatches(filter.filter, face, altered, x)?.not()
        is ObjectFilter.And -> filter.all.map { faceMatches(it, face, altered, x) }.let { all -> if (false in all) false else if (null in all) null else true }
        is ObjectFilter.Or -> filter.any.map { faceMatches(it, face, altered, x) }.let { any -> if (true in any) true else if (null in any) null else false }
        is ObjectFilter.Sub -> if (altered || Keyword.Changeling in face.abilities) null else (filter.subtype as? arcanum.api.SubtypeRef.Literal)?.let { it.subtype in face.subtypes }
        is ObjectFilter.Type -> if (altered) null else (filter.cardType as? arcanum.api.CardTypeRef.Literal)?.let { it.cardType in face.types }
        is ObjectFilter.Super -> if (altered) null else filter.supertype in face.supertypes
        is ObjectFilter.ManaValue -> (filter.value as? arcanum.api.Value.Fixed)?.let { v ->
            arcanum.engine.query.Evaluator.compare(arcanum.engine.view.Characteristics(null, manaCost = face.manaCost).manaValue(x), filter.comparison, v.value) }
        is ObjectFilter.Power -> (filter.value as? arcanum.api.Value.Fixed)?.let { v ->
            (face.power as? arcanum.api.PrintedNumber.Fixed)?.let { arcanum.engine.query.Evaluator.compare(it.value, filter.comparison, v.value) } }
        is ObjectFilter.Toughness -> (filter.value as? arcanum.api.Value.Fixed)?.let { v ->
            (face.toughness as? arcanum.api.PrintedNumber.Fixed)?.let { arcanum.engine.query.Evaluator.compare(it.value, filter.comparison, v.value) } }
        is ObjectFilter.Colorless -> if (altered) null else arcanum.engine.view.Copiable.colorsOf(face).isEmpty()
        is ObjectFilter.HasKeyword -> face.abilities.filterIsInstance<Keyword>().let { keywords ->
            filter.quality?.let { arcanum.engine.query.KeywordQualities.printed(keywords, filter.keyword, it) } ?: if (filter.quality != null) null else keywords.any { it.kind == filter.keyword }
        }
        else -> null
    }

    /** ltr chunk 05: a legendary instant or sorcery is cast only by a player who controls a legendary creature or planeswalker (CR 205.4e). */
    private fun legendarySpellWithoutLegend(snap: Snapshot, player: PlayerId, face: FaceDefinition, types: List<CardType>): String? {
        if (arcanum.api.Supertype.Legendary !in face.supertypes || (CardType.Instant !in types && CardType.Sorcery !in types)) return null
        val has = snap.state.phasedIn.any { id ->
            val v = snap.view[id] ?: return@any false
            val c = v.characteristics ?: return@any false
            v.controller == player && arcanum.api.Supertype.Legendary in c.supertypes && (c.isType(CardType.Creature) || c.isType(CardType.Planeswalker))
        }
        return if (has) null else "a legendary instant or sorcery needs a legendary creature or planeswalker (CR 205.4e)"
    }

    /** ltr: "you may activate equip abilities any time you could cast an instant" ([Mechanic.ActivateAtInstantSpeed]): the ability is the
     * expansion of a keyword the filter names, or of an ability of a source the filter's source matches (CR 602.5d). */
    fun activatesAtInstantSpeed(snap: Snapshot, player: PlayerId, source: ObjectId, instance: AbilityInstance): Boolean =
        snap.view.players[player]?.mechanics.orEmpty().any { applied ->
            val m = applied.mechanic as? Mechanic.ActivateAtInstantSpeed ?: return@any false
            val filter = m.abilities as? ObjectFilter.AbilityOf ?: return@any false
            val keywordOk = filter.keyword?.let { kind ->
                // CR 702.143a: foretelling is the rules' special action of the foretell keyword, not its expansion
                if (arcanum.engine.foretell.Foretell.isForetell(instance.origin)) return@let kind == Keyword.Foretell.Kind
                // cr 71: one had through "has all activated abilities of" too
                snap.view.keywordOf(snap.state, instance.origin, snap.view[source]?.characteristics?.abilities.orEmpty())?.kind == kind
            } ?: true
            val sourceOk = filter.source?.let { snap.evaluator(applied.controller, self = applied.source, holder = player).matches(it, source) } ?: true
            keywordOk && sourceOk
        }

    /** otj chunk 10: "This spell has flash as long as …": a spell that would have flash only if conditions are met may be begun to be
     * cast as though it had flash while they are (CR 601.3d, 702.8a). */
    private fun ownConditionalFlash(snap: Snapshot, player: PlayerId, card: ObjectId): Boolean =
        snap.view[card]?.characteristics?.abilities.orEmpty().any { inst ->
            val static = inst.ability as? Ability.Static ?: return@any false
            static.affects == arcanum.api.Affected.Objects(arcanum.api.Objects.Self) &&
                static.mechanics.any { m -> m is Mechanic.GainAbilities && m.abilities.any { it == Keyword.Flash } } &&
                static.condition?.let { snap.evaluator(player, self = card).holds(it) } ?: true
        }

    // cr 47
    /** "You may cast this spell as though it had flash if you control a Wizard": whether [card]'s own ability says so of [player] casting it: "you" is
     * the player casting it, whoever owns it (CR 109.5, 601.3d); with its X as [x] when given. */
    private fun ownAsThoughFlash(snap: Snapshot, player: PlayerId, card: ObjectId, x: Int? = null): Boolean {
        val eval = snap.evaluator(player, self = card).let { e -> if (x == null) e else e.with(e.ctx.copy(tested = card, prospectiveX = x)) }
        return snap.view[card]?.characteristics?.abilities.orEmpty().any { inst ->
            val static = inst.ability as? Ability.Static ?: return@any false
            Mechanic.InstantSpeed in static.mechanics && static.affects == arcanum.api.Affected.Objects(arcanum.api.Objects.Self) &&
                static.condition?.let { eval.holds(it) } ?: true
        }
    }

    /** With [x], [card]'s X is taken to be that (CR 202.3e); without it, as it is announced on the Stack, else 0. */
    private fun castsAsThoughFlash(snap: Snapshot, player: PlayerId, card: ObjectId, x: Int? = null): Boolean =
        snap.view.players[player]?.mechanics.orEmpty().any { applied ->
            val m = applied.mechanic as? Mechanic.CastAsThoughFlash ?: return@any false
            // blb backfill: the card is judged as the spell it would be ("noncreature spells", CR 601.3a)
            val e = snap.evaluator(applied.controller, self = applied.source, holder = player)
            e.with(e.ctx.copy(prospectiveCast = true, caster = player, tested = if (x == null) e.ctx.tested else card, prospectiveX = x)).matches(m.spells, card)
        }

    /** "Cast this spell only …" (CR 601.3e): the card's own [Mechanic.CastRestriction]s; [timing] too unless an effect
     * has it cast while resolving (CR 608.2g). cr 04: only those of the [face] cast (null: a fused spell, both halves), not of its other
     * half or face (CR 709.3a, 712.8c). */
    private fun restriction(snap: Snapshot, player: PlayerId, card: ObjectId, face: Int?, timing: Boolean = true): String? {
        val shown = snap.view[card]?.characteristics?.abilities.orEmpty()
        val o = snap.state.obj(card)
        val abilities = if (face == null || o == null || castableFaces(o).size == 1 && !o.faceDown && face == o.face) shown else {
            fun printed(inst: AbilityInstance) = inst.origin.root as? AbilityOrigin.Printed
            shown.filter { inst -> printed(inst)?.let { it.face == face } != false } +
                (if (shown.any { printed(it)?.face == face }) emptyList() else arcanum.engine.view.Copiable.expand(
                    o.definition.faces.getOrNull(face)?.abilities.orEmpty().mapIndexed { i, a -> AbilityInstance(a, AbilityOrigin.Printed(face, i)) }))
        }
        abilities.forEach { inst ->
            val static = inst.ability as? Ability.Static ?: return@forEach
            static.mechanics.filterIsInstance<Mechanic.CastRestriction>().forEach { r ->
                val eval = snap.evaluator(player, self = card)
                if (r.condition != null && !eval.holds(r.condition!!)) return "its casting condition isn't met"
                if (timing && r.timing == Timing.Sorcery && !sorceryTiming(snap, player)) return "only as a sorcery"
            }
        }
        return null
    }

    /** rvr: [Mechanic.CantPlayLands] on [player] for this land (CR 101.2). bfz fixes: one exiled face down is turned face up just before it's
     * played, so it is judged face up (CR 406.3a: face down it would be no land card). bfz sweep: played as its [face], which "can't play lands"
     * judges ([Mechanic.CantPlayLands.asPlayed], CR 712.9). */
    internal fun cantPlayLandBy(snap: Snapshot, player: PlayerId, card: ObjectId, face: Int): Boolean {
        if (!hasRule(snap, player) { it is Mechanic.CantPlayLands }) return false
        val o = snap.state.obj(card)
        val turnUp = o != null && o.faceDown && o.zone == Zone.Exile
        fun board(up: Int?) = if (o == null || !turnUp && (up == null || up == o.face)) snap else Snapshot(snap.state.deepCopy().also {
            if (turnUp) it.apply(arcanum.engine.change.Change.Status(card, arcanum.engine.state.StatusFlag.FaceDown, before = true, after = false))
            if (up != null && up != o.face) it.apply(arcanum.engine.change.Change.Face(card, o.face, up)) })
        val asCard by lazy { board(null) }
        val asPlayed by lazy { board(face) }
        return snap.view.players[player]?.mechanics.orEmpty().any { applied ->
            val m = applied.mechanic as? Mechanic.CantPlayLands ?: return@any false
            val board = if (m.asPlayed) asPlayed else asCard
            board.evaluator(applied.controller, self = applied.source, names = applied.names).let { e ->
                e.with(e.ctx.copy(tested = card, affectedPlayer = player)).matches(m.lands, card)
            }
        }
    }

    /** rvr fixes, CR 601.2e: whether [Mechanic.CantCast] prohibits the player from casting the spell [plan] proposes, with what has been
     * chosen for it so far (its announced X counting in its mana value, CR 202.3e), on the board with its provisional item. */
    fun prohibitedAsProposed(plan: Plan): Boolean {
        if (!plan.isSpell) return false
        // rvr sweep, CR 601.3a, 601.3e: cast prototyped or bestowed, it is tested with those characteristics (CR 719.3b, 702.103b)
        val keyword = plan.alternative?.second?.keyword
        if (changesCharacteristics(keyword) || plan.prototyped) {
            val s = plan.snap.state.deepCopy()
            val o = s.obj(plan.itemId) ?: return false
            if (o.castOrNone.alternative == null) s._objects[plan.itemId] = o.copy(cast = o.castOrNone.copy(alternative = arcanum.engine.state.PaidCost(keyword, 1)))
            val proposed = Snapshot(s)
            if (cantCastBy(proposed, plan.player, plan.itemId) && !(xOpen(plan) && someXEscapes(proposed, plan.player, plan.itemId))) return true
            // CR 601.3b: begun outside sorcery timing because an effect let it be cast as though it had flash, that effect must still
            // apply to the spell as proposed ("creature spells" don't include a bestowed Aura spell)
            val st = plan.snap.state
            val sorceryTime = st.turn.active == plan.player && st.stack.all { it == plan.itemId } &&
                (st.turn.step == TurnStep.PrecombatMain || st.turn.step == TurnStep.PostcombatMain)
            if (permissionLostAsProposed(plan, proposed)) return true
            val c = proposed.view[plan.itemId]?.characteristics
            // cr 41, CR 719.3, 702.190a: a cost for a step it could cast an instant in (sneak) lets any spell be cast then, prototyped too
            if (plan.byEffect || plan.alternative?.second?.duringYour != null || begunAsThoughFlash(plan)) return false
            return !sorceryTime && c != null && !instantSpeed(proposed, plan.player, plan.itemId, c.types, c.hasKeyword(Keyword.Flash), plan.alternative?.second,
                plan.item.announced["X"], someX = xOpen(plan))
        }
        if (flashLostAsProposed(plan)) return true
        if (permissionLostAsProposed(plan)) return true
        return plan.item.announced.isNotEmpty() && cantCastBy(plan.snap, plan.player, plan.itemId)
    }

    /** reaudit fixes 22, CR 601.2e, 202.3e: a spell begun with a permission for some spells only ("a permanent spell with mana value 2 or
     * less from your graveyard") must still be one with what has been announced for it: its X counts in its mana value on the Stack. */
    private fun permissionLostAsProposed(plan: Plan, s: Snapshot = plan.snap): Boolean {
        if (plan.byEffect || plan.item.announced.isEmpty()) return false
        val filter = plan.permission?.first?.resultingSpell?.let(::asResultingSpell) ?: return false
        val p = plan.way.permission ?: return false
        // judged as the permission is (its controller, its source and what that remembers, or the effect that grants it)
        val effect = p.effect?.let { s.state.effects[it] }
        val source = effect?.source ?: p.source
        val controller = effect?.controller ?: source?.let { s.view[it]?.controller ?: s.state.obj(it)?.controller } ?: plan.player
        val names = effect?.names ?: source?.let { arcanum.engine.query.GrantedMemory.names(s.state, it, p.ability) } ?: arcanum.engine.state.Bindings.EMPTY
        return !s.evaluator(controller, self = source, names = names, holder = plan.player).matches(filter, plan.itemId)
    }

    /** dmu chunk 05, CR 601.2e, 601.3a: "You may cast this spell as though it had flash if X is 3 or less": begun when only an instant could
     * be cast because its own conditional flash held, that condition must still hold with what has been announced (its X, CR 601.2b);
     * other ways to cast it any time it could cast an instant still count. cr 47: so must an effect for some spells ("creature spells with mana value 3
     * or less as though they had flash") that some X would have it apply to (CR 601.3b, 202.3e). */
    private fun flashLostAsProposed(plan: Plan): Boolean {
        if (plan.byEffect || plan.alternative?.second?.duringYour != null || begunAsThoughFlash(plan)) return false
        val o = plan.snap.state.obj(plan.itemId) ?: return false
        // CR 702.37c: a face-down spell wasn't begun by its card's own flash
        if (o.faceDown) return false
        val own = o.definition.faces.flatMap { it.abilities }.filterIsInstance<Ability.Static>()
            .filter { it.condition != null && Mechanic.InstantSpeed in it.mechanics }
        val x = plan.item.announced["X"]
        if (own.isEmpty() && x == null) return false
        if (sorceryTime(plan)) return false
        val c = plan.snap.view[plan.itemId]?.characteristics ?: return false
        if (instantSpeed(plan.snap, plan.player, plan.itemId, c.types, c.hasKeyword(Keyword.Flash), plan.alternative?.second, x, someX = xOpen(plan),
                byCost = plan.flashByCost())) return false
        // otherwise its timing came from something else than its X, as the cast was begun
        return if (own.isNotEmpty()) own.none { plan.eval.holds(it.condition!!) }
            else (0..X_CONSIDERED).any { byFlashRule(plan.snap, plan.player, plan.itemId, it) }
    }

    /** Whether [card] (of [types], [flash] when it has flash) may be cast any time [player] could cast an instant: an instant or with
     * flash (CR 307.1, 702.8a), or an effect or the [alternative] cost it is cast for lets it be cast as though it had flash. cr 47: with its X as [x], the
     * one announced; with [someX], its X is still to be chosen and one of its values is enough (CR 601.3b). cr 67: [byCost]: an additional cost with flash can
     * still be paid (CR 601.3c). */
    private fun instantSpeed(
        snap: Snapshot, player: PlayerId, card: ObjectId, types: List<CardType>, flash: Boolean, alternative: Mechanic.AlternativeCost?,
        x: Int? = null, someX: Boolean = false, byCost: Boolean = true,
    ): Boolean =
        CardType.Instant in types || flash ||
            snap.view[card]?.mechanics.orEmpty().any { it.mechanic == Mechanic.InstantSpeed && (it.source != card || it.effect != null) } ||
            byFlashRule(snap, player, card, x) || someX && hasX(snap, card) && (1..X_CONSIDERED).any { byFlashRule(snap, player, card, it) } ||
            // mh3: an alternative cost that lets the spell cast by paying it be cast as though it had flash (CR 601.3c)
            alternative?.flash == true ||
            // tdm: an additional cost whose payment lets it be cast as though it had flash (the cast then pays it)
            byCost && snap.view[card]?.characteristics?.abilities.orEmpty().any { inst ->
                (inst.ability as? arcanum.api.Ability.Static)?.mechanics.orEmpty().any { it is Mechanic.AdditionalCost && it.flash }
            }

    // cr 47
    /** Whether [card]'s own text, a rule on [player] or an effect waiting for their next spells lets it be cast as though it had flash, with its X as [x]. */
    private fun byFlashRule(snap: Snapshot, player: PlayerId, card: ObjectId, x: Int?): Boolean =
        ownAsThoughFlash(snap, player, card, x) || castsAsThoughFlash(snap, player, card, x) || nextSpellFlash(snap, player, card, x)

    // cr 15
    /** Whether [o] has a prototype it can be cast as (CR 719.3). */
    fun prototype(o: GameObject): Boolean = prototypeCost(o) != null

    /** [o]'s prototype keyword and the ability [CastWay.alternative] names to cast it prototyped, as its printed face has them, however the
     * card is now (exiled face down, CR 708.2); null for a card without one. */
    fun prototypeCost(o: GameObject): Pair<Keyword.Prototype, AbilityOrigin>? = o.definition.faces.firstOrNull()?.abilities.orEmpty()
        .withIndex().firstNotNullOfOrNull { (i, a) -> (a as? Keyword.Prototype)?.let { it to AbilityOrigin.Expansion(AbilityOrigin.Printed(0, i), 0) } }

    /** An alternative cost that gives the spell other characteristics: prototype (CR 719.3b), bestow (CR 702.103b). */
    internal fun changesCharacteristics(keyword: arcanum.api.KeywordKind?): Boolean =
        keyword == Keyword.Prototype.Kind || keyword == Keyword.Bestow.Kind

    /** [Mechanic.CantCast] on [player] for this spell (CR 101.2), with its X as [x] when given (reaudit cr 09, CR 601.3a). */
    private fun cantCastBy(snap: Snapshot, player: PlayerId, card: ObjectId, x: Int? = null): Boolean =
        snap.view.players[player]?.mechanics.orEmpty().any { prohibits(snap, it, player, card, x) }

    /** reaudit cr 09, CR 601.3a: whether some X [player] could announce for [card], as the spell it is on this board, takes it out of every
     * prohibition: X counts in its mana value on the Stack (CR 202.3e), so a spell prohibited with X as 0 ("mana value 3 or less") may be begun when a
     * greater X isn't; the X announced is judged as proposed ([prohibitedAsProposed]). Values up to [X_CONSIDERED] are tried. */
    private fun someXEscapes(snap: Snapshot, player: PlayerId, card: ObjectId): Boolean =
        hasX(snap, card) && (1..X_CONSIDERED).any { x -> !cantCastBy(snap, player, card, x) }

    // cr 47
    /** Whether the mana cost of [card] on this board has {X}: a fused spell's, both halves' (CR 709.4b, d). */
    private fun hasX(snap: Snapshot, card: ObjectId): Boolean =
        snap.view[card]?.characteristics?.manaCost?.symbols.orEmpty().any { it is arcanum.api.ManaSymbol.Variable }

    /** Whether the X of the spell [plan] proposes is its player's to choose and isn't announced yet: what depends on it is still open (CR 601.3). */
    private fun xOpen(plan: Plan): Boolean = "X" !in plan.item.announced && xChosen(plan.permission?.first, plan.alternative?.second)

    /** Whether the caster chooses the X of a mana cost with {X} casting the spell under [permission] with [alternative] ([Plan.xOnlyZero]): not
     * when it is cast without paying its mana cost, or for an alternative cost that doesn't include X; then X is 0 (CR 107.3b). */
    internal fun xChosen(permission: Mechanic.MayPlay?, alternative: Mechanic.AlternativeCost?): Boolean = permission?.withoutPaying != true &&
        (permission?.cost ?: alternative?.cost)?.let { Costs.includesX(it) } != false

    /** The greatest X [someXEscapes] tries. */
    private const val X_CONSIDERED = 100

    /** The [Mechanic.CantCast] rules on [player] that prohibit them casting [card] as its [face] now (CR 101.2), for a host's log. */
    internal fun prohibitions(snap: Snapshot, player: PlayerId, card: ObjectId, face: Int): List<arcanum.engine.view.AppliedMechanic> {
        val (board, spell) = asFace(snap, player, card, face) ?: (snap to card)
        return board.view.players[player]?.mechanics.orEmpty().filter { prohibits(board, it, player, spell) }
    }

    /** Whether [applied] is a [Mechanic.CantCast] whose spells include [card] as [player] would cast it (CR 601.2a, 601.3), with its X
     * as [x] when given. */
    private fun prohibits(snap: Snapshot, applied: arcanum.engine.view.AppliedMechanic, player: PlayerId, card: ObjectId, x: Int? = null): Boolean {
        val m = applied.mechanic as? Mechanic.CantCast ?: return false
        return asProspectiveSpell(snap, applied, player, card).let { e -> if (x == null) e else e.with(e.ctx.copy(prospectiveX = x)) }
            .matches(asSpell(m.spells), card)
    }

    /** CR 601.3: the card is tested as the spell it would become: "noncreature spells" match a noncreature card. */
    private fun asSpell(filter: arcanum.api.ObjectFilter): arcanum.api.ObjectFilter = when (filter) {
        is arcanum.api.ObjectFilter.Category ->
            if (filter.category == arcanum.api.ObjectCategory.Spell) arcanum.api.ObjectFilter.Any else filter
        is arcanum.api.ObjectFilter.And -> arcanum.api.ObjectFilter.And(filter.all.map { asSpell(it) })
        is arcanum.api.ObjectFilter.Or -> arcanum.api.ObjectFilter.Or(filter.any.map { asSpell(it) })
        else -> filter
    }

    /** The alternative cost [way] names: its static ability and mechanic, when it exists and its condition holds (CR 118.9). */
    fun alternative(snap: Snapshot, card: ObjectId, way: CastWay, player: PlayerId): Pair<AbilityInstance, Mechanic.AlternativeCost>? {
        val origin = way.alternative ?: return null
        val o = snap.state.obj(card) ?: return null
        val face = if (way.fused) null else faceCast(o, way, way.permission?.let { permission(snap, player, card, way, PlayKind.Cast) }?.second?.mechanic as? Mechanic.MayPlay)
        return alternativeCosts(snap, card, player, way.prototyped, face).firstOrNull { it.first.origin == origin }
    }

    /** The alternative costs [player] may cast a card for, whose conditions hold: [Mechanic.AlternativeCost] in its
     * static abilities, and those another object's static ability gives the spells its controller casts (dsk gaps: "you
     * may pay {0} rather than pay the mana cost for a spell you cast from exile", tested on the card as the spell cast
     * from where it is, CR 601.2a; their origin is [AbilityOrigin.FromAbility] of that ability), each
     * [Mechanic.AlternativeCost.perTurn] times each turn. cr 15: cast [prototyped], those the prototyped spell gets are judged on that spell
     * (CR 719.3a, 601.3e: "spells with mana value 3 or less"); cr 45: cast as its [face], those that spell gets on it (CR 709.3a, 712.8c, 716.3a:
     * a sorcery Adventure of a creature card is no creature spell); null: both halves of a split card, or a card on the Stack, as it is. */
    fun alternativeCosts(snap: Snapshot, card: ObjectId, player: PlayerId, prototyped: Boolean = false, face: Int? = null): List<Pair<AbilityInstance, Mechanic.AlternativeCost>> {
        if (snap.state.obj(card) == null) return emptyList()
        // reaudit cr 10, CR 109.5: "you" of its own condition ("if an opponent lost life this turn") is the player casting it, not its owner
        val you = snap.board.controller(card)?.takeIf { snap.state.obj(card)?.zone == Zone.Stack } ?: player
        val o = snap.state.objOrThrow(card)
        // cr 47, CR 406.3a, 601.2b: a card exiled face down is turned up just before it is cast, or is cast face down for its morph: its own costs are its
        // printed face's
        val abilities = if (o.faceDown && o.zone != Zone.Stack && o.zone != Zone.Battlefield) (face ?: 0).let { up ->
                arcanum.engine.view.Copiable.expand(o.definition.faces.getOrNull(up)?.abilities.orEmpty().mapIndexed { i, a -> AbilityInstance(a, AbilityOrigin.Printed(up, i)) }) }
            else snap.view[card]?.characteristics?.abilities.orEmpty().let { if (o.zone == Zone.Stack || player == o.owner) it else asCastBy(snap, card, player, face ?: 0, it) }
        val own = abilities.flatMap { inst ->
            val static = inst.ability as? Ability.Static ?: return@flatMap emptyList()
            val costs = static.mechanics.filterIsInstance<Mechanic.AlternativeCost>()
            static.condition?.let { condition ->
                if (o.zone != Zone.Stack && costs.any { it.keyword == Keyword.Prowl.Kind }) {
                    if (!prowled(snap, card, player, face ?: 0, condition)) return@flatMap emptyList()
                } else if (!snap.evaluator(you, self = card).holds(condition)) return@flatMap emptyList()
            }
            costs.map { inst to it }
        }
        return own + spellAlternatives(if (prototyped) asCast(snap.state, player, card, 0, faceDown = false, Keyword.Prototype.Kind)
            ?.let { (state, spell) -> Snapshot(state) to spell } ?: return own
            else face?.takeIf { judgedAsFace(snap.state.objOrThrow(card), it) && snap.givesAlternativeCosts }?.let { asFace(snap, player, card, it) } ?: (snap to card), player)
    }

    // cr 70
    /** CR 702.76a, 601.2a, b: whether prowl's [condition] holds for [card] cast by [player] as its [face]: "this spell's creature types" are those of the
     * spell on the Stack, with the effects on spells its caster controls, not those of the card where it is. */
    private fun prowled(snap: Snapshot, card: ObjectId, player: PlayerId, face: Int, condition: arcanum.api.Condition): Boolean {
        // Without combat damage this turn no spell is worked out
        if (snap.state.eventsOf(snap.state.turn.number).none { e -> e is arcanum.engine.change.Change.Damage && e.dealt.any { it.combat } }) return false
        val (state, spell) = asCast(snap.state, player, card, face, faceDown = false, alternative = null) ?: return false
        return Snapshot(state).evaluator(player, self = spell).holds(condition)
    }

    // cr 73
    /** CR 601.2a, 702.188a: the [abilities] of [card], another player's, as [player] casts it as its [face]: those given to spells ("each creature spell you cast has emerge")
     * are the ones it has as [player]'s spell, not the ones it has in the view, which knows no caster and has the card as its owner would cast it. */
    private fun asCastBy(snap: Snapshot, card: ObjectId, player: PlayerId, face: Int, abilities: List<AbilityInstance>): List<AbilityInstance> {
        fun given(inst: AbilityInstance, on: Snapshot): Boolean = when (val from = inst.origin.root) {
            is AbilityOrigin.FromAbility -> (on.view[from.source]?.characteristics?.abilities.orEmpty().firstOrNull { it.origin == from.by }?.ability as? Ability.Static)?.affects?.let(::aboutSpells) == true
            is AbilityOrigin.FromEffect -> on.state.effects[from.effect]?.affects?.let(::aboutSpells) == true
            else -> false
        }
        // Whether anything gives spells an ability: only then is the spell worked out
        fun gives(mechanics: List<Mechanic>, affects: arcanum.api.Affected?) = affects != null && mechanics.any { it is Mechanic.GainAbilities } && aboutSpells(affects)
        if (snap.view.objects.none { (_, v) -> v.characteristics?.abilities.orEmpty().any { inst -> (inst.ability as? Ability.Static)?.let { gives(it.mechanics, it.affects) } == true } } &&
            snap.state.effects.values.none { gives(it.mechanics, it.affects) }) return abilities
        val rest = abilities.filterNot { given(it, snap) }
        val (state, spell) = asCast(snap.state, player, card, face, faceDown = false, alternative = null) ?: return rest
        val board = Snapshot(state)
        return rest + board.view[spell]?.characteristics?.abilities.orEmpty().filter { given(it, board) }
    }

    /** Whether [affects] says spells rather than cards in a zone. */
    private fun aboutSpells(affects: arcanum.api.Affected): Boolean {
        fun says(filter: arcanum.api.ObjectFilter): Boolean = when (filter) {
            is arcanum.api.ObjectFilter.And -> filter.all.any(::says)
            is arcanum.api.ObjectFilter.Or -> filter.any.any(::says)
            is arcanum.api.ObjectFilter.Category -> filter.category == arcanum.api.ObjectCategory.Spell
            is arcanum.api.ObjectFilter.WasCast -> true
            else -> false
        }
        return ((affects as? arcanum.api.Affected.Objects)?.objects as? arcanum.api.Objects.Each)?.filter?.let(::says) == true
    }

    /** The alternative costs other objects and effects give the spell [cast] on its board ([alternativeCosts]). */
    private fun spellAlternatives(cast: Pair<Snapshot, ObjectId>, player: PlayerId): List<Pair<AbilityInstance, Mechanic.AlternativeCost>> {
        val (snap, card) = cast
        // dsk gaps
        val granted = snap.view[card]?.mechanics.orEmpty().mapNotNull { applied ->
            val m = applied.mechanic as? Mechanic.AlternativeCost ?: return@mapNotNull null
            val source = applied.source?.takeIf { it != card } ?: return@mapNotNull null
            val by = applied.origin ?: return@mapNotNull null
            if (applied.controller != player) return@mapNotNull null
            val index = (snap.view[source]?.characteristics?.abilities.orEmpty().firstOrNull { it.origin == by }?.ability as? Ability.Static)
                ?.mechanics?.indexOf(m)?.takeIf { it >= 0 } ?: 0
            val origin = AbilityOrigin.FromAbility(source, by, index, 0)
            if (m.perTurn != null && activationsThisTurn(snap, source, alternativeKey(origin)) >= m.perTurn!!) return@mapNotNull null
            AbilityInstance(Ability.Static(listOf(m), affects = arcanum.api.Affected.Objects(arcanum.api.Objects.Self)), origin) to m
        }
        // msh: "the next red or green creature spell you cast this turn can be cast without paying its mana cost": an
        // effect's alternative cost for the next spells (CR 611.2f), tested on the card as the spell it would be (CR 601.2a)
        val next = snap.view.game.rules.mapNotNull { applied ->
            val m = applied.mechanic as? Mechanic.AlternativeCost ?: return@mapNotNull null
            val id = applied.effect ?: return@mapNotNull null
            val effect = snap.state.effects[id]?.takeIf { it.affects is arcanum.api.Affected.NextSpells } ?: return@mapNotNull null
            if (applied.controller != player) return@mapNotNull null
            val e = snap.evaluator(player, self = effect.source, names = effect.names)
            if (!NextSpells.appliesTo(snap.state, id, e.with(e.ctx.copy(prospectiveCast = true)), card)) return@mapNotNull null
            AbilityInstance(Ability.Static(listOf(m), affects = arcanum.api.Affected.Objects(arcanum.api.Objects.Self)),
                AbilityOrigin.FromEffect(id, effect.mechanics.indexOf(m), 0)) to m
        }
        return granted + next
    }

    /** The use count key of a granted alternative cost with a limit each turn, kept on the granting object. */
    fun alternativeKey(origin: AbilityOrigin.FromAbility): String = ALTERNATIVE_PREFIX + "${origin.by.key}/m${origin.mechanic}"

    private const val ALTERNATIVE_PREFIX = "$" + "alternative:"

    // ---- Activated abilities (CR 602, 606)

    /** Why [player] can't activate [instance] of [source] now, or null (CR 602.2, 602.5, 605.3a, 606.3); [paying]: for that cost ([Input.Activate.paying]). */
    fun cantActivate(snap: Snapshot, player: PlayerId, source: ObjectId, instance: AbilityInstance, paying: arcanum.api.Cost? = null): String? {
        val ability = instance.ability
        // CR 118.9: the effect that let it be paid has ended, or was for an earlier one
        if (paying != null && Plan(snap.state, Casting.activating(snap.state, player, source, instance)).activationCosts().none { it.parts == paying.parts })
            return "it can't be activated for that cost now (CR 118.9)"
        if (ability is Ability.SpecialAction) return cantTakeSpecialAction(snap, player, source, instance, ability)
        ability as? Ability.Activated ?: return "not an activated ability"
        if (!hasPriority(snap, player)) return "$player doesn't have priority"
        // Prod faults 2VLVQG, NNJWE3, S2AJML (2026-11-26): what stops it, not a list of what might
        // ogw fix 10, CR 601.2g, 602.2b, 119.4: where its cost asks mana, the mana abilities that pay it may make them gain the life it asks first
        val mayGain = { if (Mana.activationMana(snap, player, source, instance, printedMana(paying ?: ability.cost)) == null) snap.state.player(player).life else Mana.lifeReach(snap, player) }
        if (!Mana.canActivate(snap, player, source, instance, paying, life = mayGain) && (paying != null || !forAnotherCost(snap, player, source, instance)))
            return Mana.cantActivate(snap, player, source, instance, paying) ?: "it can't be activated now (zone, cost, condition or who may activate)"
        val loyalty = ability.cost.parts.any { it is CostPart.Loyalty }
        // CR 606.3: loyalty abilities as a sorcery, once each turn per permanent
        // fra: "you may activate loyalty abilities of … any time you could cast an instant" (still once each turn)
        val instantLoyalty = snap.view[source]?.has { it == arcanum.api.Mechanic.LoyaltyAtInstantSpeed } == true
        // one: "you may activate loyalty abilities of Kaito twice this turn rather than only once"
        // m15: The Chain Veil's "as though none have been activated": each adds one to however many there are
        val loyaltyRules = snap.view[source]?.mechanics.orEmpty()
        val loyaltyUses = (loyaltyRules.maxOfOrNull { (it.mechanic as? arcanum.api.Mechanic.LoyaltyActivationsPerTurn)?.count ?: 1 } ?: 1) +
            loyaltyRules.sumOf { (it.mechanic as? arcanum.api.Mechanic.AdditionalLoyaltyActivations)?.count ?: 0 }
        if (loyalty && (!(sorceryTiming(snap, player) || instantLoyalty) || activationsThisTurn(snap, source, LOYALTY_KEY) >= loyaltyUses)) {
            return "a loyalty ability: once each turn, as a sorcery (CR 606.3)"
        }
        // CR 606.6: a negative loyalty cost needs that many loyalty counters
        ability.cost.parts.filterIsInstance<CostPart.Loyalty>().forEach { part ->
            // mh2: "cost an additional [+1]"
            val n = ((part.amount as? arcanum.api.Value.Fixed)?.value ?: 0) + snap.view.players[player]?.mechanics.orEmpty()
                .sumOf { (it.mechanic as? arcanum.api.Mechanic.AdditionalLoyaltyCost)?.amount ?: 0 }
            if (n < 0 && (snap.state.obj(source)?.counters(arcanum.api.CounterKind.Loyalty) ?: 0) < -n) return "not enough loyalty (CR 606.6)"
        }
        when (ability.rules.timing) {
            Timing.Sorcery -> if (!sorceryTiming(snap, player) && !activatesAtInstantSpeed(snap, player, source, instance)) return "only as a sorcery (CR 602.5d)"
            Timing.AsThisCard -> if (!couldBeginToCast(snap, player, source)) return "only when this card could be cast"
            Timing.Any, Timing.Instant -> Unit
        }
        return usedUp(snap, source, instance)
    }

    /** The mana [cost] asks as it is written, null when none. */
    private fun printedMana(cost: arcanum.api.Cost): arcanum.api.ManaCost? =
        cost.parts.filterIsInstance<CostPart.Mana>().flatMap { it.cost.symbols }.takeIf { it.isNotEmpty() }?.let { arcanum.api.ManaCost(it) }

    /**
     * [player]'s activations of [ability] of [source], legal now or not: one for each cost it may be paid with, its own first ([Input.Activate.paying]), where
     * one that may be paid rather than its own is free ("You may pay {0} rather than pay the equip cost", CR 118.9b); else the one, which asks
     * which cost is paid where there are several (CR 601.2b).
     */
    fun activations(snap: Snapshot, player: PlayerId, source: ObjectId, ability: AbilityOrigin): List<Input.Activate> {
        val plain = Input.Activate(player, source, ability)
        if (!hasRule(snap, player) { it is Mechanic.AbilityAlternativeCost && free(it.cost) }) return listOf(plain)
        val instance = instance(snap, source, ability) ?: return listOf(plain)
        val plan = Plan(snap.state, Casting.activating(snap.state, player, source, instance))
        val costs = plan.activationCosts()
        return if (costs.size < 2 || plan.alternativeCosts().none(::free)) listOf(plain) else costs.map { plain.copy(paying = it) }
    }

    /** Whether nothing is paid for [cost]: {0} (CR 118.5). */
    private fun free(cost: arcanum.api.Cost): Boolean = cost.parts.all { part ->
        part is CostPart.Mana && part.cost.symbols.all { it is arcanum.api.ManaSymbol.Generic && it.amount == 0 } }

    /** cr 41, CR 118.9, 602.2b: whether [player] could activate [instance] of [source] for a cost they may pay rather than its own ([Mechanic.AbilityAlternativeCost]:
     * "You may pay {0} rather than pay the equip cost"), which is all that need be payable. */
    private fun forAnotherCost(snap: Snapshot, player: PlayerId, source: ObjectId, instance: AbilityInstance): Boolean =
        hasRule(snap, player) { it is Mechanic.AbilityAlternativeCost } &&
            Plan(snap.state, Casting.activating(snap.state, player, source, instance)).alternativeCosts().any { Mana.canActivate(snap, player, source, instance, it) }

    /**
     * Why [player] may not use [instance] of [source] (an activated ability or a special action) from where [source] is now
     * whatever the moment, or null when they may (CR 113.6, 602.2, 116.2): it functions in that zone, [player] may activate or
     * take it (who may activate it, its controller for a special action), its condition holds and it has uses left (CR 602.5b).
     * Not whether they can now: priority, timing, costs and effects that stop it aren't checked, as a cast permission doesn't
     * check them ([permissions]). [cantActivate] refuses whatever this refuses, so a host's status and the options agree.
     */
    fun cantUse(snap: Snapshot, player: PlayerId, source: ObjectId, instance: AbilityInstance): String? =
        notTheirs(snap, player, source, instance) ?: usedUp(snap, source, instance)

    /** otj: [instance], an ability of a keyword of [o], functions where [o] is by a [Mechanic.KeywordFunctionsIn] applied to it ("You may
     * plot nonland cards from the top of your library", CR 702.170f, 113.6). */
    private fun keywordFunctionsHere(snap: Snapshot, o: GameObject, instance: AbilityInstance): Boolean {
        val origin = instance.origin as? AbilityOrigin.Expansion ?: return false
        val view = snap.view[o.id] ?: return false
        val keyword = view.characteristics?.abilities.orEmpty().firstOrNull { it.origin == origin.keyword }?.ability as? Keyword ?: return false
        return view.mechanics.any { applied ->
            val m = applied.mechanic as? Mechanic.KeywordFunctionsIn ?: return@any false
            m.keyword == keyword.kind && m.zone == o.zone && (!m.topOnly || snap.state.player(o.owner).library.firstOrNull() == o.id)
        }
    }

    /** [cantUse] without the uses: it doesn't function where [source] is, or [player] may not activate or take it there. */
    private fun notTheirs(snap: Snapshot, player: PlayerId, source: ObjectId, instance: AbilityInstance): String? =
        when (val ability = instance.ability) {
            is Ability.Activated ->
                if (Mana.functionsFor(snap, player, source, instance)) null else "it can't be activated now (zone, cost, condition or who may activate)"
            is Ability.SpecialAction -> {
                val o = snap.state.obj(source) ?: return "no such object"
                val you = snap.board.controller(source) ?: o.owner
                when {
                    // reaudit cr 09, CR 702.26b: a phased-out permanent is treated as though it doesn't exist
                    o.phasedOut -> "it's phased out (CR 702.26b)"
                    o.zone !in Functioning.zones(ability, false) && !keywordFunctionsHere(snap, o, instance) -> "it doesn't work from ${o.zone}"
                    you != player -> "only its controller may take it"
                    // CR 702.37e, 702.168d: only a face-down permanent is turned face up (prod fault T3CN7C: a face-up Concealed Weapon)
                    ability.condition != null && !snap.evaluator(you, self = source).holds(ability.condition!!) ->
                        if (ability.condition == FACE_DOWN) "it isn't face down (CR 702.37e, 702.168d)" else "its condition isn't met"
                    else -> null
                }
            }
            else -> "not an activated ability"
        }

    /** A special action's condition that its object is face down (turning it face up, CR 702.37e, 702.168d). */
    internal val FACE_DOWN = arcanum.api.Condition.ObjectMatches(arcanum.api.Objects.Self, arcanum.api.ObjectFilter.HasStatus(arcanum.api.Status.FaceDown))

    /** [cantUse]'s uses: an activated ability used as often as it may be each turn or at all (CR 602.5b), a special action
     * once each game used. */
    private fun usedUp(snap: Snapshot, source: ObjectId, instance: AbilityInstance): String? {
        val key = instance.origin.key
        return when (val ability = instance.ability) {
            is Ability.Activated -> {
                perTurn(snap, source, ability)?.let { if (activationsThisTurn(snap, source, key) >= it) return "only $it time(s) each turn (CR 602.5b)" }
                if (ability.rules.once && activationsEver(snap, source, key) >= 1 + additionalUses(snap, source, ability) && !asThoughNotActivated(snap, source, ability))
                    "only once" else null
            }
            is Ability.SpecialAction -> if (ability.oncePerGame && activationsEver(snap, source, key) > 0) "only once each game" else null
            else -> null
        }
    }

    /**
     * The objects whose activated abilities and special actions [player] may activate (CR 602.2, 116.2): the battlefield, their
     * hand and graveyard, exile, the command zone, their cards outside the game (a revealed companion, CR 702.139a) and the top card
     * of their library (otj: plotted from there, CR 702.170f), in that order. What [arcanum.engine.Engine.options] tries, and where a
     * host's status looks outside a hand.
     */
    fun abilitySources(state: arcanum.engine.state.GameState, player: PlayerId): List<ObjectId> =
        state.battlefield + state.player(player).hand + state.player(player).graveyard + state.exile + state.command + state.player(player).outside +
            state.player(player).library.take(1)

    /** [id]'s activated abilities and special actions, those it shows and those the rules give it ([SpecialActions]). */
    fun activatable(snap: Snapshot, id: ObjectId): List<AbilityInstance> =
        (snap.view[id]?.characteristics?.abilities.orEmpty() + SpecialActions.of(snap, id))
            .filter { it.ability is Ability.Activated || it.ability is Ability.SpecialAction }

    /** How many more times mana ability [instance] of [source] may be activated (CR 602.5b): its limit each turn or once only (cr 19: as often
     * as [usedUp] allows it with priority), else no limit of its own. [begun]: the label of the ability whose activation it would pay for. */
    fun manaUsesLeft(snap: Snapshot, source: ObjectId, instance: AbilityInstance, begun: arcanum.api.AbilityLabel? = null): Int {
        val ability = instance.ability as? Ability.Activated ?: return 0
        var left = Int.MAX_VALUE
        perTurn(snap, source, ability)?.let { left = minOf(left, it - activationsThisTurn(snap, source, instance.origin.key)) }
        if (ability.rules.once) {
            val unused = 1 + additionalUses(snap, source, ability) - activationsEver(snap, source, instance.origin.key)
            left = minOf(left, if (unused > 0) unused else if (manaUsedAgain(snap, source, instance, begun)) 1 else 0)
        }
        return left
    }

    /** cr 19, CR 702.177b: whether once-only mana ability [instance] of [source], used up, may be activated only because an effect lets it be as
     * though it hadn't been: not while its controller is activating another ability with its label ([begun], or the provisional item of
     * [snap]), since they have begun to activate one this turn. */
    fun manaUsedAgain(snap: Snapshot, source: ObjectId, instance: AbilityInstance, begun: arcanum.api.AbilityLabel? = null): Boolean {
        val ability = instance.ability as? Ability.Activated ?: return false
        val label = ability.label ?: return false
        if (!ability.rules.once || activationsEver(snap, source, instance.origin.key) < 1 + additionalUses(snap, source, ability)) return false
        if (begun == label || !asThoughNotActivated(snap, source, ability)) return false
        val controller = snap.board.controller(source)
        // cr 50, CR 707.10: a copy of such an ability wasn't activated
        return snap.state.stackItems.values.none { it.controller == controller && it.copyOf == null && (it.ability as? Ability.Activated)?.label == label }
    }

    /** dft: a rule lets its [ability] be activated as though it hadn't been (CR 702.177b). */
    private fun asThoughNotActivated(snap: Snapshot, source: ObjectId, ability: Ability.Activated): Boolean = ability.label?.let { label ->
        snap.view[source]?.mechanics.orEmpty().any { (it.mechanic as? arcanum.api.Mechanic.AsThoughNotActivated)?.label == label }
    } ?: false

    // cr 69
    /** CR 702.62a, c: whether [player] could begin to cast [card] by putting it onto the Stack from where it is, whatever it would then cost: in some way, as any of its faces (an
     * instant Adventure of a creature card, CR 716.3a, the other half of a split card), both halves fused, face down or for another alternative cost. */
    private fun couldBeginToCast(snap: Snapshot, player: PlayerId, card: ObjectId): Boolean {
        if (cantCast(snap, player, card, CastWay()) == null) return true
        val o = snap.state.obj(card) ?: return false
        return castableFaces(o).any { face -> (listOf(null) + alternativeCosts(snap, card, player, face = face).map { it.first.origin }).any { alternative ->
            cantCast(snap, player, card, CastWay(face, alternative)) == null } } ||
            fusable(o) && cantCast(snap, player, card, CastWay(0, fused = true)) == null
    }

    private fun cantTakeSpecialAction(snap: Snapshot, player: PlayerId, source: ObjectId, instance: AbilityInstance, action: Ability.SpecialAction): String? {
        if (snap.state.obj(source) == null) return "no such object"
        if (!hasPriority(snap, player)) return "$player doesn't have priority"
        notTheirs(snap, player, source, instance)?.let { return it }
        when (action.timing) {
            Timing.Sorcery -> if (!sorceryTiming(snap, player)) return "only as a sorcery"
            Timing.AsThisCard -> if (!couldBeginToCast(snap, player, source)) return "only when this card could be cast"
            else -> Unit
        }
        usedUp(snap, source, instance)?.let { return it }
        // Unable to Scream: "can't be turned face up"
        if (action.instructions.steps.any { (it as? arcanum.api.Step.Do)?.effect is arcanum.api.Effect.TurnFaceUp } &&
            snap.view[source]?.has { it == arcanum.api.Mechanic.CantBeTurnedFaceUp } == true) return "it can't be turned face up"
        return null
    }

    /** How many times each turn [ability] of [source] may be activated: its own limit, or more where a rule lets its kind be
     * ("Creatures you control can boast twice during each of your turns rather than once", CR 702.142a). */
    private fun perTurn(snap: Snapshot, source: ObjectId, ability: Ability.Activated): Int? {
        val own = ability.rules.perTurn ?: return null
        val label = ability.label ?: return own
        return snap.view[source]?.mechanics.orEmpty().mapNotNull { (it.mechanic as? arcanum.api.Mechanic.LabelUsesPerTurn)?.takeIf { m -> m.label == label }?.count }
            .fold(own, ::maxOf)
    }

    /** msh: "Each power-up ability of permanents you control can be activated an additional time" (CR 702.193a). */
    private fun additionalUses(snap: Snapshot, source: ObjectId, ability: Ability.Activated): Int = ability.label?.let { label ->
        snap.view[source]?.mechanics.orEmpty().sumOf { (it.mechanic as? arcanum.api.Mechanic.LabelAdditionalUses)?.takeIf { m -> m.label == label }?.count ?: 0 }
    } ?: 0

    fun activationsThisTurn(snap: Snapshot, source: ObjectId, key: String): Int =
        snap.state.obj(source)?.uses?.activations.orEmpty().filter { it.key == key && it.turn == snap.state.turn.number }.sumOf { it.count }

    private fun activationsEver(snap: Snapshot, source: ObjectId, key: String): Int =
        snap.state.obj(source)?.uses?.activations.orEmpty().filter { it.key == key }.sumOf { it.count }

    /** [counts] with one more use of [key] this turn. */
    fun counted(counts: List<TurnCount>, key: String, turn: Int): List<TurnCount> {
        val existing = counts.firstOrNull { it.key == key && it.turn == turn }
        return if (existing == null) counts + TurnCount(key, turn, 1)
            else counts.map { if (it === existing) it.copy(count = it.count + 1) else it }
    }

    /** Whether [ability] is a mana ability that isn't limited to instant timing (CR 605.3a). */
    fun isManaAbility(ability: Ability): Boolean = ability is Ability.Activated && ability.isManaAbility()

    /** The activation count key every loyalty ability of a permanent shares (CR 606.3). */
    const val LOYALTY_KEY = "\$loyalty"
    /** Prefix of the use count of a once-per-turn permission (Lurrus), kept on the permission's source. */
    const val PERMISSION_PREFIX = "\$permission:"

    /** The origin of an ability instance by key, for lookups that survive the object changing zones. */
    fun instance(snap: Snapshot, id: ObjectId, origin: AbilityOrigin): AbilityInstance? =
        snap.view[id]?.characteristics?.abilities?.firstOrNull { it.origin == origin }
            ?: SpecialActions.of(snap, id).firstOrNull { it.origin == origin }
}
