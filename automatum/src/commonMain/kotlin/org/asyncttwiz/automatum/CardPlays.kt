package org.asyncttwiz.automatum

import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.game.EnginePreferences
import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CostPart
import arcanum.api.Zone
import arcanum.api.isManaAbility
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.view.AbilityInstance
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.Functioning
import arcanum.engine.view.View
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One thing the engine offers for a card (integration spec §3 I4, I-D28): casting it one way, playing it (a land),
 * activating one of its activated abilities (a mana ability too) or taking a special action it offers (turning a
 * face-down card face up, unlocking a door). [input] is what the engine takes now; null when it doesn't allow it now,
 * with [refusal] saying why. Serializable: it crosses the engine boundary ([org.asyncttwiz.automatum.boundary.EngineAnswer]).
 */
@Serializable
data class CardPlay(
    val kind: Kind,
    /** What the menu shows: the way to cast ("Flashback"), or the ability's printed text ("{T}: Add {G}."). */
    val text: String,
    val input: Input?,
    val refusal: Refusal? = null,
) {
    val legal: Boolean get() = input != null

    @Serializable
    sealed interface Kind {
        @Serializable @SerialName("cast") data object Cast : Kind
        @Serializable @SerialName("play") data object Play : Kind
        @Serializable @SerialName("ability") data object Ability : Kind
        @Serializable @SerialName("mana") data object Mana : Kind
        @Serializable @SerialName("special") data object Special : Kind
        /** SYS-207 (owner playtest 2026-11-19, N24): a prepared permanent's prepare spell, offered on the permanent like one of
         * its abilities: casting the spell's copy in exile (CR 723.3c), [input] that copy's cast. */
        @Serializable @SerialName("prepared") data object Prepared : Kind
    }

    /** A declaration nobody holds priority during (CR 508.1, 509.1). */
    @Serializable
    sealed interface Declaring {
        @Serializable @SerialName("attackers") data object Attackers : Declaring
        @Serializable @SerialName("blockers") data object Blockers : Declaring
    }

    /** Why the engine doesn't allow it now. */
    @Serializable
    sealed interface Refusal {
        /** Another player holds priority ([holder]; null: nobody does, as while attackers are awaited: then [declaring] says which
         * declaration is under way, when one is, CMB-047). */
        @Serializable @SerialName("priority") data class Priority(val holder: String?, val declaring: Declaring? = null) : Refusal
        /** Only as a sorcery: in its controller's main phase with an empty Stack (CR 307.1, 602.5d). */
        @Serializable @SerialName("timing") data object Timing : Refusal
        /** A loyalty ability: once each turn, as a sorcery (CR 606.3). */
        @Serializable @SerialName("loyalty") data object Loyalty : Refusal
        /** It was used as often as it may be [per] its limit's period: this turn ("only twice each turn", CR 602.5b), this game (a
         * once-per-game special action) or at all ("Activate only once"). */
        @Serializable @SerialName("used") data class Used(val per: UsePeriod = UsePeriod.Turn) : Refusal
        /** A land, its player having played as many as they may this turn (CR 305.2): one at least. */
        @Serializable @SerialName("land-played") data object LandPlayed : Refusal
        /** The card belongs to (or is controlled by) another player: only they may play it. */
        @Serializable @SerialName("not-yours") data object NotYours : Refusal
        /** A {T} ability of a permanent already tapped (CR 107.5). */
        @Serializable @SerialName("tapped") data object Tapped : Refusal
        /** A {Q} ability of a permanent already untapped (CR 107.6). */
        @Serializable @SerialName("untapped") data object Untapped : Refusal
        /** A creature's {T} or {Q} ability before it has been its controller's since their turn began (CR 302.6, 602.5a). */
        @Serializable @SerialName("summoning-sick") data object SummoningSick : Refusal
        /** No payment may exist for its mana cost now (CR 601.2g, 601.2h, 602.2b). */
        @Serializable @SerialName("mana") data object Mana : Refusal
        /** Not enough legal targets for it now (CR 601.2c, 602.2b). */
        @Serializable @SerialName("no-target") data object NoTarget : Refusal
        /** Turning face up a permanent that is face up (CR 702.37e, 702.168d). */
        @Serializable @SerialName("face-up") data object FaceUp : Refusal
        /** Its own restriction ("Activate only if …", CR 602.5b) or a special action's condition doesn't hold. */
        @Serializable @SerialName("condition") data object Condition : Refusal
        /** A loyalty ability whose cost removes more loyalty counters than the permanent has (CR 606.6; prod faults BQHYNK,
         * YNLNTX). */
        @Serializable @SerialName("loyalty-counters") data object LoyaltyCounters : Refusal
        /** An ability usable only when its card could be cast (an "activate only as … could cast" ability, a special action
         * timed as its card). */
        @Serializable @SerialName("as-cast") data object AsCast : Refusal
        /** It doesn't function from the zone its card is in (CR 113.6): [zone] in words ("the graveyard"), null when unknown. */
        @Serializable @SerialName("zone") data class NotHere(val zone: String?) : Refusal
        /** The player isn't among those who may activate it (CR 602.2: "Any player may activate", "an opponent"). */
        @Serializable @SerialName("who") data object NotTheirs : Refusal
        /** An effect says it (or what the player activates) can't be activated (CR 602.5). */
        @Serializable @SerialName("stopped") data object Stopped : Refusal
        /** A land an effect keeps from entering the battlefield, so it can't be played (CR 101.2, 116.2a). */
        @Serializable @SerialName("cant-enter") data object CantEnter : Refusal
        /** A {T} or {Q} cost of a card that isn't on the battlefield. */
        @Serializable @SerialName("off-battlefield") data object OffBattlefield : Refusal
        /** Its cost sacrifices it and it can't be sacrificed (CR 701.21). */
        @Serializable @SerialName("cant-sacrifice") data object CantSacrifice : Refusal
        /** Its cost pays life the player can't pay (CR 119.4, 119.8). */
        @Serializable @SerialName("life") data object Life : Refusal
        /** Another part of its cost can't be paid now (CR 602.2b, 118.6). */
        @Serializable @SerialName("cost") data object Cost : Refusal
        /** Too few objects for its cost ([what]: the cost's words, "discard", "sacrifice"; CR 601.2h, 602.2b). */
        @Serializable @SerialName("cost-objects") data class CostObjects(val what: String) : Refusal
        /** None of its modes can be chosen with what it needs (CR 700.2, 601.2c). */
        @Serializable @SerialName("no-mode") data object NoMode : Refusal
        /** A turn-face-up action of a permanent an effect says can't be turned face up. */
        @Serializable @SerialName("cant-turn-face-up") data object CantTurnFaceUp : Refusal
        /** Anything else, a spell also when it isn't known exactly what stops it (TBL-123: no reason rather than a wrong one). [detail]: the
         * engine's own refusal, or null when it gives none, for the report a catch-all reason makes (LOB-090, TBL-123). */
        @Serializable @SerialName("other") data class Other(val detail: String? = null) : Refusal
    }

    /** The period a limit on uses counts in ([Refusal.Used]). */
    @Serializable
    sealed interface UsePeriod {
        @Serializable @SerialName("turn") data object Turn : UsePeriod
        @Serializable @SerialName("game") data object Game : UsePeriod
        /** "Activate only once": as long as the object is that object. */
        @Serializable @SerialName("ever") data object Ever : UsePeriod
    }
}

/**
 * What a player may do with each card through the engine now (§3 I4): every card they can see in the hand, on the
 * battlefield, in a graveyard, in exile or in a library (its top card under "you may play lands from the top of your library"), with the
 * engine's casts, land plays, activated abilities and special actions ([Engine.options]: exactly what it accepts), and what it doesn't
 * allow now greyed with the reason. Cards of
 * other players list their abilities greyed ([CardPlay.Refusal.NotYours]); cards hidden from the player list nothing
 * (I-D27: a menu never tells what a hidden card can do).
 */
class CardPlays private constructor(
    /** By ATW card id, in the order shown: casts and land plays, then abilities in printed order. */
    val byCard: Map<String, List<CardPlay>>,
) {
    fun of(cardId: String): List<CardPlay> = byCard[cardId].orEmpty()

    companion object {
        val NONE = CardPlays(emptyMap())

        /** These plays as the engine boundary carried them ([org.asyncttwiz.automatum.boundary.CardPlaysSerializer]). */
        internal fun restored(byCard: Map<String, List<CardPlay>>): CardPlays = CardPlays(byCard)

        /**
         * [of] for a game on engine state (I-D56): [state] is its own state (full
         * information, not changed here; the card ids are the game's), [view] its view and [visible] what [viewer] may
         * see of it ([Host.visible]), which the caller already has (worked out once on the engine thread, nothing
         * copied).
         */
        fun of(state: GameState, viewer: String, view: View, visible: Set<ObjectId>): CardPlays =
            of(state, CardIds(), viewer, view, visible)

        private fun of(state: GameState, ids: CardIds, viewer: String, view: View, visible: Set<ObjectId>): CardPlays {
            val me = PlayerId(viewer)
            // TBL-123: why what the search tried isn't offered, from the search itself (nothing is tried twice)
            val leftOut = HashMap<Input, String>()
            val options = Engine.options(state, me, view, EnginePreferences.of(state), leftOut)
            val byCard = LinkedHashMap<String, MutableList<CardPlay>>()
            fun add(id: ObjectId.Card, play: CardPlay) { byCard.getOrPut(ids.atw(id.card)) { mutableListOf() } += play }

            for (input in options) when (input) {
                is Input.Cast -> (input.card as? ObjectId.Card)?.let { card ->
                    add(card, CardPlay(CardPlay.Kind.Cast, CastFlow.wayLabel(state.obj(card)?.definition, input, GrantedAbilities.of(view, card)) ?: "Cast", input))
                }
                is Input.PlayLand -> (input.card as? ObjectId.Card)?.let { card ->
                    add(card, CardPlay(CardPlay.Kind.Play, HandCasts.wayName(state.obj(card)?.definition, input), input))
                }
                else -> Unit
            }
            val activations = options.filterIsInstance<Input.Activate>()
            for (o in state.objects.values) {
                val id = o.id
                if (id !in visible || o.phasedOut) continue
                val shown = view[id] ?: continue
                // Outside the game: a revealed companion lists its special action (CR 702.139a), and a card a permission lets the viewer play from there
                // what it allows (ZON-149); nothing else there is listed
                if (o.zone !in ZONES && !OffZoneCards.companion(o) && !(o.zone == Zone.Outside &&
                        shown.statuses.any { status -> status is arcanum.engine.state.ObjectStatus.Playable && status.by.any { it.player == me } })) continue
                val characteristics = shown.characteristics ?: continue
                val mine = (shown.controller ?: o.owner) == me
                // The viewer's own hand card no cast or play is offered for: greyed, with the engine's reason
                if (o.zone == Zone.Hand && o.owner == me && byCard[ids.atw(id.card)].isNullOrEmpty())
                    add(id, greyed(state, view, me, id, CardType.Land in characteristics.types, HandCasts.castWays(view, me, id, o.definition), leftOut))
                // ZON-107, TBL-118 (prod fault TP6NRM: a flashback card in the graveyard shook without a reason): a card outside the
                // hand that a permission lets the viewer cast or play (their hand row's, ZON-105), with no cast or play offered now:
                // greyed, with the engine's reason, as a hand card is
                val how = if (o.zone == Zone.Hand || !byCard[ids.atw(id.card)].isNullOrEmpty()) null else
                    shown.statuses.filterIsInstance<arcanum.engine.state.ObjectStatus.Playable>().flatMap { it.by }.firstOrNull { it.player == me }?.how
                if (how != null) {
                    // As the part of the card the permission is for: the face that is a land played, else the card, or a land's Adventure, cast
                    val land = if (how == arcanum.api.PlayKind.Cast) null else HandCasts.landFace(o.definition)
                    if (land != null) {
                        val play = Input.PlayLand(me, id, land)
                        add(id, CardPlay(CardPlay.Kind.Play, HandCasts.wayName(o.definition, play), null, refusal(state, view, play)))
                    } else {
                        val cast = Input.Cast(me, id, HandCasts.plainWay(o.definition, characteristics.abilities))
                        val label = if (cast.way == arcanum.engine.input.CastWay()) null else CastFlow.wayLabel(o.definition, cast, GrantedAbilities.of(view, id))
                        add(id, CardPlay(CardPlay.Kind.Cast, label ?: "Cast", null,
                            castRefusal(state, view, me, id, HandCasts.ownPermissions(view, me, o), leftOut, plain = cast)))
                    }
                }
                // TBL-252 (owner, 2026-12-31): a face played as a land that can't enter the battlefield, beside what else the card may do
                if (byCard[ids.atw(id.card)].orEmpty().none { it.kind == CardPlay.Kind.Play }) HandCasts.barredLand(state, view, me, o)?.let { play ->
                    add(id, CardPlay(CardPlay.Kind.Play, HandCasts.wayName(o.definition, play), null, refusal(state, view, play)))
                }
                val instantOrSorcery = CardType.Instant in characteristics.types || CardType.Sorcery in characteristics.types
                val listed = mutableSetOf<AbilityOrigin>()
                for (instance in characteristics.abilities) {
                    val ability = instance.ability
                    if (ability !is Ability.Activated && ability !is Ability.SpecialAction) continue
                    if (o.zone !in Functioning.zones(ability, instantOrSorcery)) continue
                    listed += instance.origin
                    val text = text(o.definition, instance, characteristics.name.orEmpty(), ids.atw(id.card))
                    val own = (ability as? Ability.Activated)?.cost ?: (ability as? Ability.SpecialAction)?.cost
                    // TBL-257 (owner, 2026-12-31): one row for each cost it may be paid with where one is free, never asked
                    for (way in if (mine) CastScreen.activations(state, me, id, instance.origin, view) else listOf(Input.Activate(me, id, instance.origin))) {
                        val legal = activations.firstOrNull { it == way }
                        val refusal = when {
                            legal != null -> null
                            !mine -> CardPlay.Refusal.NotYours
                            else -> refusal(state, view, way, ability, leftOut[way])
                        }
                        add(id, CardPlay(kind(ability), CastFlow.payingText(text, own, way.paying), legal, refusal))
                    }
                }
                // Special actions the characteristics don't show (a face-down card's way to turn face up, a door)
                for (input in activations) if (input.source == id && input.ability !in listed) {
                    add(id, CardPlay(CardPlay.Kind.Special, CastFlow.specialActionText(o.definition, input.ability)
                    ?: CastFlow.abilityText(o.definition, input.ability)
                    ?: Faults.placeholder("CardPlays", "special action without text", "Special action", mapOf("card" to ids.atw(id.card), "ability" to input.ability.toString())), input))
                }
            }
            preparedSpells(state, ids, me, view, visible, byCard, leftOut)
            return CardPlays(byCard)
        }

        /** The greyed row of [id], a card with no cast (a [land]: no play) offered now, with why: [ways], the ways to cast it that are known, with
         * those the option search tried ([leftOut]); its plain cast when there are none. */
        private fun greyed(state: GameState, view: View, me: PlayerId, id: ObjectId.Card, land: Boolean, ways: List<Input.Cast>,
            leftOut: Map<Input, String>): CardPlay =
            if (land) CardPlay(CardPlay.Kind.Play, "Play", null, refusal(state, view, Input.PlayLand(me, id)))
            else CardPlay(CardPlay.Kind.Cast, "Cast", null, castRefusal(state, view, me, id, ways, leftOut))

        /** Why [id] can't be cast now: what [ways], and the casts of it the option search tried ([leftOut]), have in common ([ofWays]);
         * [plain] is tried when there are none. */
        private fun castRefusal(state: GameState, view: View, me: PlayerId, id: ObjectId, ways: List<Input.Cast>, leftOut: Map<Input, String>,
            plain: Input.Cast = Input.Cast(me, id)): CardPlay.Refusal =
            ofWays(state, view, (ways + leftOut.keys.filterIsInstance<Input.Cast>().filter { it.card == id }).distinct().ifEmpty { listOf(plain) }, leftOut)

        /**
         * TBL-252 (owner, 2026-12-24: the reason only where it is known exactly, a generic message is far better than a false one): why none of
         * [ways], the ways to cast one card, can be done now: the reason they all have, else none in particular ([CardPlay.Refusal.Other]). A way
         * the card doesn't have now ([noSuchWay]) is passed over. [leftOut]: the engine's words for those already tried.
         */
        internal fun ofWays(state: GameState, view: View, ways: List<Input.Cast>, leftOut: Map<Input, String> = emptyMap()): CardPlay.Refusal {
            val reasons = LinkedHashSet<CardPlay.Refusal>()
            for (way in ways) {
                if (state.priority.holder != way.player) return refusal(state, view, way)
                val words = leftOut[way] ?: CastScreen.refusal(state, way, view)
                if (words == null || !noSuchWay(words)) reasons += refusal(state, view, way, known = words)
            }
            return reasons.singleOrNull() ?: CardPlay.Refusal.Other("its ways to cast: " +
                reasons.joinToString("; ") { (it as? CardPlay.Refusal.Other)?.detail ?: it.toString() }.ifEmpty { "none" })
        }

        /** Whether the engine's [message] says the card doesn't have that way to be cast as things are: an alternative cost whose condition isn't met or
         * for another zone (CR 118.9), an aftermath half elsewhere than in a graveyard (CR 702.127a), both halves of a split card without fuse. */
        private fun noSuchWay(message: String): Boolean = "no such alternative cost" in message || "that alternative cost is only for" in message ||
            "that half is cast only from a graveyard" in message || "it has no fuse" in message

        /**
         * SYS-207 (owner playtest 2026-11-19, N24): each prepared permanent's prepare spell (its copy in exile, CR 723.3c) is
         * offered on the permanent as [CardPlay.Kind.Prepared], "{G}: Cast Mending", after its abilities: the copy's casts the
         * engine offers, or greyed with why. The copy keeps its own casts (its exile pile's menu).
         */
        private fun preparedSpells(state: GameState, ids: CardIds, me: PlayerId, view: View, visible: Set<ObjectId>,
            byCard: LinkedHashMap<String, MutableList<CardPlay>>, leftOut: Map<Input, String>) {
            for (o in state.objects.values) {
                if (o.zone != Zone.Exile) continue
                val copy = o.id as? ObjectId.Card ?: continue
                val of = o.statuses.filterIsInstance<arcanum.engine.state.ObjectStatus.PrepareSpellOf>().firstOrNull()?.permanent ?: continue
                val permanent = state.obj(of)?.takeIf { it.zone == Zone.Battlefield } ?: continue
                val host = permanent.id as? ObjectId.Card ?: continue
                if (copy !in visible || host !in visible || permanent.phasedOut) continue
                val face = o.definition.faces.firstOrNull()
                val name = view[copy]?.characteristics?.name ?: face?.name
                    ?: Faults.placeholder("CardPlays", "prepare spell without its name", "the prepared spell", mapOf("copy" to ids.atw(copy.card)))
                val text = (face?.manaCost?.toString()?.takeIf { it.isNotEmpty() }?.let { "$it: " } ?: "") + "Cast $name"
                val casts = byCard[ids.atw(copy.card)].orEmpty().filter { it.kind == CardPlay.Kind.Cast && it.legal }
                val plays = if (casts.isNotEmpty()) casts.map { cast ->
                    CardPlay(CardPlay.Kind.Prepared, if (casts.size == 1 || cast.text == "Cast") text else "$text · ${cast.text}", cast.input)
                } else listOf(CardPlay(CardPlay.Kind.Prepared, text, null,
                    if (o.owner != me) CardPlay.Refusal.NotYours else castRefusal(state, view, me, copy, emptyList(), leftOut)))
                byCard.getOrPut(ids.atw(host.card)) { mutableListOf() } += plays
            }
        }

        /** The zones whose cards list what they can't do now too. The library since cr 43 (TBL-212, ZON-105): its top card, which a permission
         * lets the viewer play, shook in their hand row without a reason. */
        private val ZONES = setOf(Zone.Hand, Zone.Battlefield, Zone.Graveyard, Zone.Exile, Zone.Library)

        private fun kind(ability: Ability): CardPlay.Kind = when {
            ability is Ability.SpecialAction -> CardPlay.Kind.Special
            ability.isManaAbility() -> CardPlay.Kind.Mana
            else -> CardPlay.Kind.Ability
        }

        /** The ability's printed text, or its keyword's ("Equip {1}"), or the words worked out from it (TBL-124: a mana
         * ability's mana in symbols, [AbilityText]); a special action as an ability reads ("{1}{R}: Plot", TBL-115). */
        private fun text(definition: CardDefinition?, instance: AbilityInstance, name: String, card: String): String =
            (instance.ability as? Ability.SpecialAction)?.let { CastFlow.specialActionText(definition, instance.origin, it) } ?:
            CastFlow.text(instance.ability) ?: CastFlow.abilityText(definition, instance.origin) ?: AbilityText.of(instance.ability, "CardPlays",
                // Which card and where the ability came from (owner fault 2PTQG5: a token's ability without text)
                mapOf("card" to "$name ($card)", "origin" to instance.origin.toString(), "printed faces" to definition?.faces?.joinToString(" // ") { it.name }.orEmpty()))

        /** CMB-047 (owner, 2026-12-01): the declaration under way while nobody holds priority (CR 508.1, 509.1), or null. */
        private fun declaring(state: GameState): CardPlay.Declaring? = when {
            state.priority.holder != null -> null
            state.turn.step == arcanum.api.TurnStep.DeclareAttackers && !state.attackersDeclared -> CardPlay.Declaring.Attackers
            state.turn.step == arcanum.api.TurnStep.DeclareBlockers && state.combat?.let { !it.blocksDecided && it.attackers.isNotEmpty() } == true ->
                CardPlay.Declaring.Blockers
            else -> null
        }

        /** Why the engine refuses [input] now, or what stops it once begun ([CastScreen.leftOut], on [view], [state]'s view, tried on a copy).
         * [known]: the engine's words for that when the caller has them already, so it isn't tried again. */
        internal fun refusal(state: GameState, view: View, input: Input, ability: Ability? = null, known: String? = null): CardPlay.Refusal {
            val player = when (input) { is Input.Activate -> input.player; is Input.Cast -> input.player; is Input.PlayLand -> input.player; else -> null }
            // Every cast, land play, activation and special action needs priority (CR 117.1, 116.2)
            if (state.priority.holder != player) return CardPlay.Refusal.Priority(state.priority.holder?.value, declaring(state))
            // LOB-090, TBL-123 (prod faults 8M35M6, WCT9GA, HMZSXN: a catch-all for an ability with all its mana sources tapped):
            // an activation the engine would begin says what then stops it, and so does a spell (owner, 2026-12-24)
            val message = known ?: (if (input is Input.PlayLand) CastScreen.refusal(state, input, view)
                else CastScreen.leftOut(state, input, view, EnginePreferences.of(state))) ?: return CardPlay.Refusal.Other()
            val loyalty = (ability as? Ability.Activated)?.cost?.parts?.any { it is CostPart.Loyalty } == true
            if (input is Input.Activate) return activation(message, loyalty).also { logged(state, input, message, it) }
            if (input is Input.Cast) castLogged(state, view, input, message)
            // (the reasons every hand card has turn after turn, which say all the engine did, would only push other lines out of the log)
            return casting(message).also {
                if (it != CardPlay.Refusal.Mana && it != CardPlay.Refusal.Timing && it != CardPlay.Refusal.LandPlayed) logged(state, input, message, it) }
        }

        /** Problem-report rule (SQNUTD): a cast a rule prohibits ("… can't cast it", CR 101.2), logged with each such rule's source and the
         * spells it names ([CastScreen.prohibitions]), once per card and message like [logged]. */
        @OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
        private fun castLogged(state: GameState, view: View, input: Input.Cast, message: String) {
            if (!message.endsWith("can't cast it")) return
            val key = "${input.card}|cast|$message"
            val seen = loggedRefusals.load()
            if (key in seen) return
            loggedRefusals.store((seen + key).toList().takeLast(500).toSet())
            val card = state.obj(input.card)?.let { o -> "${o.definition.faces.joinToString(" // ") { it.name }} in ${o.zone}" } ?: input.card.toString()
            val by = runCatching { CastScreen.prohibitions(state, input, view) }.getOrElse { listOf("not worked out: ${it.message}") }
            AutomatumLog.refusal("", "cast", "$card (${input.card}): engine \"${message.take(200)}\"; prohibited by ${by.joinToString("; ").ifEmpty { "no rule found" }}")
        }

        @OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
        private val loggedRefusals = kotlin.concurrent.atomics.AtomicReference<Set<String>>(emptySet())

        /** Problem-report rule (S9FE4U): which engine message became the refusal of an activation, a cast or a land play, once per card, ability
         * or way, and message (the last 500 kept; the menus are worked out often), so a report about a reason shows the engine's own words. */
        @OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
        private fun logged(state: GameState, input: Input, message: String, refusal: CardPlay.Refusal) {
            val (what, id, how) = when (input) {
                is Input.Activate -> Triple("activation", input.source, input.ability.toString())
                is Input.Cast -> Triple("cast", input.card, input.way.toString())
                is Input.PlayLand -> Triple("land play", input.card, "")
                else -> return
            }
            val key = "$id|$how|$message"
            val seen = loggedRefusals.load()
            if (key in seen) return
            loggedRefusals.store((seen + key).toList().takeLast(500).toSet())
            val card = state.obj(id)?.definition?.faces?.joinToString(" // ") { it.name } ?: id.toString()
            AutomatumLog.refusal("", what, "$card ($id) $how: engine \"${message.take(200)}\" -> $refusal")
        }

        /**
         * TBL-252 (owner, 2026-12-24): a cast's or a land play's refusal from the engine's [message] ([CastScreen.refusal], [CastScreen.leftOut]): each
         * reason those words prove, as an ability's is told; anything else (none of its choices leading to an end, a target missing while another
         * may be there, a way the card doesn't have, a cost nothing ever pays) is [CardPlay.Refusal.Other], which says no more than that it can't be done.
         */
        internal fun casting(message: String): CardPlay.Refusal = when {
            // CR 307.1, 307.5, 305.1
            "only as a sorcery" in message || "in your main phase with an empty Stack" in message -> CardPlay.Refusal.Timing
            "no land plays left" in message -> CardPlay.Refusal.LandPlayed
            message.startsWith("Not enough mana") -> CardPlay.Refusal.Mana
            message.startsWith("Not enough legal targets") && message.endsWith(CastScreen.NOTHING_TO_TARGET) -> CardPlay.Refusal.NoTarget
            // "Cast this spell only …" (CR 601.3e)
            "its casting condition isn't met" in message -> CardPlay.Refusal.Condition
            // CR 101.2, 116.2a (owner, 2026-12-31): the land itself, not its player, is what the effect stops
            CANT_ENTER in message -> CardPlay.Refusal.CantEnter
            // CR 101.2: a rule or effect says this player can't cast it, or can't play that land
            message.endsWith("can't cast it") || message.endsWith("can't cast it face down") || "an effect says" in message -> CardPlay.Refusal.Stopped
            else -> cost(message) ?: CardPlay.Refusal.Other(message.take(300))
        }

        /** The refusal the engine's [message] says of a mode or a part of a cost nothing can be chosen for (CR 601.2c, 601.2h, 602.2b, 700.2); null when
         * it is about something else. */
        private fun cost(message: String): CardPlay.Refusal? = when {
            message.startsWith("No mode can be chosen") -> CardPlay.Refusal.NoMode
            // ("remove counters from", "put counters on": without the objects, no sentence ends so; a choice's own sentence, its period once)
            message.startsWith("Not enough to ") -> CardPlay.Refusal.CostObjects(message.removePrefix("Not enough to ").substringBefore(":").trim().lowercase()
                .removeSuffix(".").removeSuffix(" from").removeSuffix(" on"))
            "its cost can't be paid" in message || (message.startsWith("None of ") && message.endsWith(" can be paid")) ||
                (message.startsWith("Not ") && " different " in message && " among them" in message) ||
                (message.startsWith("Their total ") && " can't reach " in message) ||
                // Problem report S9FE4U (Reckoner Bankbuster without charge counters, CR 602.2b): a cost part with nothing to pay it
                message.startsWith("Can't pay ") || message.startsWith("No choice adds up to a total ") ||
                // the same with no mana to pay first: the payment itself finds the counters missing
                message.startsWith("Not enough counters on ") ||
                message.startsWith("No object can pay two parts of the cost") -> CardPlay.Refusal.Cost
            else -> null
        }

        /**
         * An activation's (or special action's) refusal from the engine's [message] ([CastScreen.refusal], [CastScreen.leftOut]):
         * each specific reason the engine gives as its own [CardPlay.Refusal]; only the engine's own catch-alls ("it can't be
         * activated now (zone, cost, …)", none of its choices leading to its end) stay [CardPlay.Refusal.Other], reported.
         */
        internal fun activation(message: String, loyalty: Boolean): CardPlay.Refusal = when {
            // Prod faults 2VLVQG, NNJWE3, S2AJML, T3CN7C: the engine's specific reasons (CR 107.5, 302.6, 702.37e)
            "it's tapped" in message -> CardPlay.Refusal.Tapped
            "it's untapped" in message -> CardPlay.Refusal.Untapped
            "summoning sickness" in message -> CardPlay.Refusal.SummoningSick
            message.startsWith("Not enough mana") -> CardPlay.Refusal.Mana
            message.startsWith("Not enough legal targets") -> CardPlay.Refusal.NoTarget
            "it isn't face down" in message -> CardPlay.Refusal.FaceUp
            "its condition isn't met" in message -> CardPlay.Refusal.Condition
            // Prod faults BQHYNK, YNLNTX (Professor Dellian Fel's −3 with 2 loyalty): CR 606.6
            "not enough loyalty" in message -> CardPlay.Refusal.LoyaltyCounters
            "only when this card could be cast" in message -> CardPlay.Refusal.AsCast
            "it doesn't work from " in message -> CardPlay.Refusal.NotHere(zoneWords(message.substringAfter("it doesn't work from ").substringBefore(" (").trim()))
            " may not activate it" in message -> CardPlay.Refusal.NotTheirs
            "an effect says" in message -> CardPlay.Refusal.Stopped
            "it isn't on the battlefield" in message -> CardPlay.Refusal.OffBattlefield
            "it can't be sacrificed" in message -> CardPlay.Refusal.CantSacrifice
            "can't pay that life" in message -> CardPlay.Refusal.Life
            "it can't be turned face up" in message -> CardPlay.Refusal.CantTurnFaceUp
            "an unpayable cost" in message -> CardPlay.Refusal.Cost
            else -> cost(message) ?: legacy(message, loyalty)
        }

        /** What the engine's refusal of a land play says of a land an effect keeps from entering (CR 116.2a). */
        internal const val CANT_ENTER = "can't enter the battlefield"

        /** A zone as the engine names it ("Graveyard") in words ("the graveyard"); null for one it doesn't name. */
        private fun zoneWords(zone: String): String? = when (zone) {
            "Hand" -> "the hand"
            "Graveyard" -> "the graveyard"
            "Library" -> "the library"
            "Exile" -> "exile"
            "Battlefield" -> "the battlefield"
            "Stack" -> "the Stack"
            "Command" -> "the command zone"
            "Outside" -> "outside the game"
            else -> null
        }

        /** An activation's refusals told by its timing or its uses (each in its period), else [CardPlay.Refusal.Other]. Internal for its tests. */
        internal fun legacy(message: String, loyalty: Boolean): CardPlay.Refusal = when {
            loyalty && "loyalty ability" in message -> CardPlay.Refusal.Loyalty
            "as a sorcery" in message || "main phase" in message || "sorcery" in message -> CardPlay.Refusal.Timing
            // Each limit in its own period: "only once each game" (a once-per-game special action) before
            // "only once" (an "Activate only once" ability)
            "only once each game" in message -> CardPlay.Refusal.Used(CardPlay.UsePeriod.Game)
            "time(s) each turn" in message -> CardPlay.Refusal.Used(CardPlay.UsePeriod.Turn)
            "only once" in message -> CardPlay.Refusal.Used(CardPlay.UsePeriod.Ever)
            else -> CardPlay.Refusal.Other(message.take(300))
        }
    }
}
