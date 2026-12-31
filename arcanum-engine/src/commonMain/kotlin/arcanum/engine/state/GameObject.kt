package arcanum.engine.state

import arcanum.api.CardDefinition
import arcanum.api.Color
import arcanum.api.Cost
import arcanum.api.CounterKind
import arcanum.api.KeywordKind
import arcanum.api.KeywordKindSerializer
import arcanum.api.Layout
import arcanum.api.ObjectMark
import arcanum.api.Zone
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A card or token as an object in one zone (CR 109, 400.7): what the host knows about it, before any continuous
 * effect is applied. Its characteristics after layers come from the view ([arcanum.engine.Engine.view]).
 *
 * Immutable: a [arcanum.engine.change.Change] replaces it with a changed copy. Moving to another zone makes a new
 * object with a new [id] (D21).
 */
@Serializable
data class GameObject(
    val id: ObjectId.Card,
    val owner: PlayerId,
    /** The player it entered the battlefield (or was put on the Stack) under (CR 110.2); null in other zones, where
     * the owner answers for it (CR 108.4a). Control-changing effects apply in layer 2 of the view, not here. */
    val controller: PlayerId? = null,
    val zone: Zone,
    /** The card's definition (the state has full information: every card is known). */
    val definition: CardDefinition,
    /** Which face is up: 0 the front; 1 the back of a transformed or modal double-faced card, the flipped half of a
     * flip card (CR 710), or the second half / Adventure being cast (CR 709, 716). */
    val face: Int = 0,
    /** A token (CR 111); [definition] holds its characteristics as created. */
    val token: Boolean = false,
    val tapped: Boolean = false,
    /** Face down (CR 708): a 2/2 with no name, text, types other than creature, or mana cost (CR 708.2a); outside the battlefield and the Stack
     * without any characteristics: exiled face down (CR 406.3a), or in a hand, drawn while a spell is being cast or an ability activated (CR 121.8). */
    val faceDown: Boolean = false,
    /** Phased out: treated as though it doesn't exist (CR 702.26b). */
    val phasedOut: Boolean = false,
    /** Marks only effects put on it: monstrous, suspected, saddled, … ([arcanum.api.Effect.Mark]). */
    val marks: List<ObjectMark> = emptyList(),
    val counters: List<CounterEntry> = emptyList(),
    /** Damage marked on it (CR 120.3e), removed in the cleanup step. */
    val damage: Int = 0,
    /** The object or player this Aura, Equipment or Fortification is attached to (CR 301.5, 303.4). */
    val attachedTo: TargetRef? = null,
    /** CR 613.7: set as it enters a zone, becomes attached, turns face up or down, or transforms (D34). */
    val timestamp: Long,
    /** Who has controlled it continuously since which turn: the summoning sickness rule (CR 302.6, D39). */
    val controlSince: ControlSince? = null,
    /** Card memory of its linked abilities only (CR 607): chosen colours and names, "exiled with", keyword-linked cards (D41). */
    val linked: Bindings = Bindings.EMPTY,
    /** Facts about how it was cast (D22): null when it wasn't cast and nothing chose a mode for it. A permanent keeps the cast
     * facts of the spell it was (CR 400.7d). */
    val cast: CastFacts? = null,
    /** The states of mechanics the engine codes by hand ([ObjectStatus]), in key order, only those not at their default. */
    val statuses: List<ObjectStatus> = emptyList(),
    /** How often its abilities were used and its modes chosen in which turn (CR 602.5b, 603.2h): the engine's own counts. */
    internal val uses: UseCounts = UseCounts.NONE,
) {
    val card: CardId get() = id.card

    // cr 04
    /** Who controls it on the battlefield or the Stack as last noticed: control-changing effects count once [controlSince] has moved. */
    val heldBy: PlayerId get() = controlSince?.player ?: controller ?: owner

    /** A transformed permanent (CR 701.27h): a double-faced one, modal or not (CR 712.1), with its back face up; never a merged
     * permanent, which isn't double-faced (CR 731.2i). What it is physically: a permanent copying a double-faced permanent isn't
     * double-faced (CR 712.7), a token copy of one is (CR 707.8a, its [definition]). */
    val transformed: Boolean get() = (definition.layout == Layout.Transform || definition.layout == Layout.ModalDoubleFaced) && face == 1 && !merged

    /** A bestowed Aura spell or permanent (CR 702.103b): cast bestowed, on the Stack or the battlefield, and not ceased
     * to be bestowed (702.103e, f, which clear [CastFacts.alternative]). */
    val bestowed: Boolean get() = cast?.alternative?.keyword == arcanum.api.Keyword.Bestow.Kind && (zone == arcanum.api.Zone.Stack ||
        zone == arcanum.api.Zone.Battlefield)

    /** Flipped (CR 710), a status (CR 110.5) kept whatever it copies later (CR 110.5c): a flip card's is its [face]; any other
     * permanent's, flipped while a copy of a flip card, is [ObjectStatus.Flipped]. */
    val flipped: Boolean get() = if (definition.layout == Layout.Flip) face == 1 else statuses.status<ObjectStatus.Flipped>() != null

    fun counters(kind: CounterKind): Int = counters.firstOrNull { it.kind == kind }?.count ?: 0

    /** A merged permanent: represented by more than one card or token (CR 731.2). */
    val merged: Boolean get() = statuses.status<ObjectStatus.Merged>() != null

    /** A token (CR 111.1); a merged permanent only if its topmost component is one (CR 731.2d). */
    val isToken: Boolean get() = statuses.status<ObjectStatus.Merged>()?.above?.firstOrNull()?.token ?: token

    // ktk fixes 3
    /** Whether its own card lies face down: as the object itself does, but for a merged permanent's own card under one lying the other way (CR 731.2e). */
    val ownCardFaceDown: Boolean get() = statuses.status<ObjectStatus.Merged>()?.ownFaceDown ?: faceDown

    /** Whether [part], one of its other components, lies face down (CR 731.2e). */
    fun faceDown(part: MergedPart): Boolean = part.faceDown ?: faceDown

    /** Its cards that lie face down (CR 731.2e, 708.9), its own first: a merged permanent's components, any other object itself. */
    val faceDownCards: List<ObjectId.Card> get() = listOfNotNull(id.takeIf { ownCardFaceDown }) +
        statuses.status<ObjectStatus.Merged>()?.let { it.above + it.below }.orEmpty().filter(::faceDown).map { it.id }

    /** Its own card lies face down under a face-up one (CR 731.2e): the permanent is seen by everyone, that card isn't. */
    val coversOwnCard: Boolean get() = !faceDown && ownCardFaceDown

    /** The id its own card is among the visible ids ([arcanum.engine.Host.visible]) by while it [coversOwnCard], for the players who may look at it: the object
     * that card becomes as the permanent leaves the battlefield (CR 731.3). [id] says only that they see the permanent. */
    val coveredCard: ObjectId.Card get() = id.next()

    /** Whether a player who sees [visible] ([arcanum.engine.Host.visible]) may know its own card. */
    fun ownCardSeen(visible: Set<ObjectId>): Boolean = (if (coversOwnCard) coveredCard else id) in visible

    /** The printed face up of the card it shows: its topmost component's (CR 731.2a), its own card's for any object that isn't merged. */
    val shownFace: arcanum.api.FaceDefinition? get() = statuses.status<ObjectStatus.Merged>()?.above?.firstOrNull()?.let { it.definition.faces.getOrNull(it.face) }
        ?: definition.faces.getOrNull(face)
}

/** The cards a player who sees [visible] ([arcanum.engine.Host.visible]) knows: not one lying face down under the face-up card of a merged permanent they
 * see (CR 731.2e), unless they may look at it. */
fun GameState.cardsSeen(visible: Set<ObjectId>): Set<CardId> =
    visible.mapNotNullTo(HashSet()) { (it as? ObjectId.Card)?.card }.also { seen ->
        battlefield.forEach { id -> obj(id)?.let { if (it.coversOwnCard && !it.ownCardSeen(visible)) seen -= it.card } }
    }

/** The copiable [values] the static copy effect of [source]'s printed ability number [ability] fixed for an object as it first
 * started to apply to it (CR 707.2c). */
@Serializable
data class FixedCopy(val source: ObjectId, val ability: Int, val values: CopiableValues)

/**
 * One card or token among those representing a merged permanent other than its own card (CR 731.2): the object it was as it
 * merged ([id]; as the merged permanent leaves the battlefield it becomes [ObjectId.Card.next] in the new zone, CR 731.3), with
 * its definition.
 */
@Serializable
data class MergedPart(
    val id: ObjectId.Card,
    val owner: PlayerId,
    val definition: CardDefinition,
    val face: Int = 0,
    val token: Boolean = false,
    val copyOfCard: Boolean = false,
    /** When it merged (CR 731.2a: the merge is a copy effect with this timestamp, applied in timestamp order among the
     * permanent's copy effects, CR 613.7); 0: before every copy effect. */
    val timestamp: Long = 0,
    /** Whether it lies face down (CR 731.2e); null: as the permanent does ([GameObject.faceDown]), as every component does once the permanent
     * has been turned face up or down (CR 731.2f). */
    val faceDown: Boolean? = null,
)

/** [count] counters of [kind], with the timestamp the kind last got (CR 613.7c). */
@Serializable
data class CounterEntry(val kind: CounterKind, val count: Int, val timestamp: Long)

/** neo: [value] was [amount] as the spell was cast ([CastFacts.countedAsCast], CR 601.2i). */
@Serializable
data class CountedAsCast(val value: arcanum.api.Value, val amount: Int)

/** [player] has controlled the object continuously since the start of turn [turn] (CR 302.6). reaudit cr 17: [upkeeps] of that player's upkeeps
 * had begun by then ([TurnState.upkeeps]; echo, CR 702.30a); null: since before the game kept count, so not since their last one. */
@Serializable
data class ControlSince(val player: PlayerId, val turn: Int, val upkeeps: Int? = null)

/**
 * Facts about how an object was cast (D22, D41): where from, X, the mana and the costs paid, the modes chosen. A permanent keeps
 * the cast facts of the spell it was (CR 400.7d); a new object starts without.
 */
@Serializable
data class CastFacts(
    /** The zone it was cast from; null if it wasn't cast. */
    val castFrom: Zone? = null,
    // xln fixes
    /** The player who cast it (CR 601.2a) when that wasn't its owner (another player's card cast from their hand, graveyard, library or
     * exile); null when its owner cast it or it wasn't cast, so a player's cast of their own card stores nothing more. Read it with
     * [caster]. */
    val castBy: PlayerId? = null,
    /** The value of X chosen when cast (CR 107.3m). */
    val x: Int? = null,
    /** Mana spent to cast it, by kind. */
    val manaSpent: List<ManaSpent> = emptyList(),
    /** Optional and additional costs paid, with how often (kicker, CR 702.33). */
    val paid: List<PaidCost> = emptyList(),
    /** The alternative cost it was cast for, by keyword (evoke, dash, …), or [PaidCost.WITHOUT_KEYWORD]. */
    val alternative: PaidCost? = null,
    /** It was cast without paying its mana cost (CR 118.9, 601.2f): under a permission or an effect that says so. */
    val withoutPayingManaCost: Boolean = false,
    /** Mode indices ever chosen for it ("choose one that hasn't been chosen"). */
    val modesChosen: List<Int> = emptyList(),
    /** The player chosen by a "choose a player" cost (gift's opponent, CR 702.174a). */
    val chosenPlayer: PlayerId? = null,
    /** Objects used to pay its costs a special way (convoke, delve; CR 702.51c), by the way's name. */
    val paidWith: Bindings = Bindings.EMPTY,
    // frf chunk 02
    /** Those of [paidWith] that left their zone to pay (delve's cards), each as it last existed there: what a permanent still asks about them
     * turns later (CR 607.2q, 400.7d, 608.2h), when the events that exiled them may be forgotten ([GameState.forgetOlderTurns]). */
    val paidWithThen: List<ObjectSnapshot> = emptyList(),
    /** Cast as a fused split spell (CR 702.102): on the Stack it has both halves' characteristics (CR 709.4d). */
    val fused: Boolean = false,
    /** The sources of the mana spent to cast it, one entry per mana that had a source ("if mana from a Treasure was spent",
     * CR 106.3); read as they last existed once they have left. */
    val manaSources: List<ObjectId> = emptyList(),
    /** snc fixes: each of [manaSources] as it produced its mana ([ManaUnit.sourceThen], CR 106.3), in the same order; null (or none):
     * read it as it is, or last existed. */
    val manaSourcesThen: List<arcanum.engine.view.Characteristics?> = emptyList(),
    /** khm chunk 08: the colour of each of [manaSources]' mana (null: colorless), in the same order ("{S} of any of that spell's colors");
     * empty when all the mana spent was of one kind, which [manaSpent] then tells (read it with [manaSourceColor]). */
    val manaSourceColors: List<arcanum.api.Color?> = emptyList(),
    /** The [arcanum.api.Condition.AsCast] conditions of its instructions that held as it was cast (CR 601.2i). */
    val heldAsCast: List<arcanum.api.Condition> = emptyList(),
    // neo
    /** The [arcanum.api.Value.AsCast] values of its instructions, each as it was as it was cast (CR 601.2i). */
    val countedAsCast: List<CountedAsCast> = emptyList(),
    /** How many Phyrexian mana symbols of its cost were paid with life as it was cast (compleated, CR 702.150a). */
    val phyrexianPaidWithLife: Int = 0,
    /** Cast at a time a sorcery couldn't have been cast (CR 307.1), or while something resolved. */
    val outsideSorceryTiming: Boolean = false,
    // khm chunk 01
    /** The marks its card had as it was cast ("this spell was foretold": a foretold card before it was cast, CR 702.143c). */
    val marksAsCast: List<arcanum.api.ObjectMark> = emptyList(),
    // cr 15
    /** Cast prototyped (CR 719.3) for [alternative], another cost than its prototype's mana cost ("without paying its mana cost", escape,
     * madness); [prototyped] tells of every prototyped spell. */
    val prototypedAsWell: Boolean = false,
) {
    /** Cast as a prototyped spell (CR 719.3): the spell and the permanent it becomes have its prototype's characteristics (CR 719.3b). */
    val prototyped: Boolean get() = prototypedAsWell || alternative?.keyword == arcanum.api.Keyword.Prototype.Kind

    /** xln fixes: the player who cast it (CR 601.2a): [castBy], or else its [owner]; null if it wasn't cast. A permanent keeps it whoever
     * controls it now ("if you cast it"). */
    fun caster(owner: PlayerId): PlayerId? = castBy ?: owner.takeIf { castFrom != null }

    /** The colour (null: colorless) of the mana the [index]th of [manaSources] made for it. */
    fun manaSourceColor(index: Int): arcanum.api.Color? =
        if (manaSourceColors.isEmpty()) manaSpent.singleOrNull()?.color else manaSourceColors.getOrNull(index)

    companion object {
        /** No facts: what an object that wasn't cast has. */
        val NONE = CastFacts()

        /** [CastFacts.manaSourceColors] for mana of [colors] (null: colorless), the sourced ones [sourced]: none when all of it is
         * one kind, so a cast that doesn't mix colours stores nothing more. */
        internal fun sourceColors(colors: List<arcanum.api.Color?>, sourced: List<arcanum.api.Color?>): List<arcanum.api.Color?> =
            if (colors.distinct().size <= 1) emptyList() else sourced

        /** [CastFacts.castBy] for a spell [caster] casts that [owner] owns: none when they are the same player. */
        internal fun castBy(caster: PlayerId, owner: PlayerId): PlayerId? = caster.takeIf { it != owner }
    }
}

/** [facts] as an object keeps them: null when there are none. */
internal fun castFacts(facts: CastFacts?): CastFacts? = facts?.takeIf { it != CastFacts.NONE }

/**
 * How often an object's abilities were used and its modes chosen, by turn (D41: per turn number, so nothing resets at turn
 * start): what "activate only once each turn" (CR 602.5b, 606.3), "triggers only once each turn" (CR 603.2h) and "choose one
 * that hasn't been chosen this turn" read. The engine's own bookkeeping.
 */
@Serializable
data class UseCounts(
    /** Activations of its abilities by turn; key is the ability's origin key. */
    val activations: List<TurnCount> = emptyList(),
    /** Resolutions of its abilities by turn ("if this is the second time this ability has resolved this turn"). */
    val resolutions: List<TurnCount> = emptyList(),
    /** Triggers of its abilities by turn. */
    val triggers: List<TurnCount> = emptyList(),
    /** Modes chosen by turn; key is the mode's index. */
    val modeTurns: List<TurnCount> = emptyList(),
) {
    companion object {
        val NONE = UseCounts()
    }
}

/**
 * The object gained [mark] in turn [turn] (CR 702.143a, 702.170d). [costs]: the costs it had then of the keyword [mark]'s
 * [arcanum.api.MarkCost.OfKeyword] names, those another object gave it included (CR 702.143e).
 */
@Serializable
data class MarkGained(val mark: ObjectMark, val turn: Int, val costs: List<Cost> = emptyList())

/** Mana of one kind spent: a colour, or colourless when [color] is null. */
@Serializable
data class ManaSpent(val color: Color?, val amount: Int)

/** A cost paid [times] times: the cost of [keyword] (the [costIndex]th of its costs), or the spell's own additional
 * cost when [keyword] is null. */
@Serializable
data class PaidCost(
    @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind?,
    val times: Int,
    val costIndex: Int? = null,
    // cr 18
    /** The [arcanum.engine.view.AbilityOrigin.key] of the keyword ability whose cost it is, for one whose trigger counts only its own payments (replicate,
     * squad, casualty, conspire, offspring, blitz; CR 702.56b, 702.157b, 702.153b, 702.78b, 702.175b, 702.152b); null for the others. cr 67: for a cost
     * without a keyword that another object's ability gave the spell, what gave it ([arcanum.engine.view.givenBy]): "if evidence was collected", "if this
     * spell's additional cost was paid" ask only about the cost the same text lists (CR 607.2i, 701.59c). */
    val instance: String? = null,
) {
    companion object {
        /** An alternative cost without a keyword ("you may pay … rather than pay this spell's mana cost"). */
        val WITHOUT_KEYWORD = PaidCost(null, 1)
    }
}

/** [count] uses of ability [key] in turn [turn] (D41: per turn number, so nothing resets at turn start). */
@Serializable
data class TurnCount(val key: String, val turn: Int, val count: Int)

/** A status of an object (CR 110.5) a [arcanum.engine.change.Change.Status] switches on or off. */
@Serializable
sealed interface StatusFlag {
    @Serializable @SerialName("tapped") data object Tapped : StatusFlag
    @Serializable @SerialName("face-down") data object FaceDown : StatusFlag
    @Serializable @SerialName("phased-out") data object PhasedOut : StatusFlag
    @Serializable @SerialName("marked") data class Marked(val mark: ObjectMark) : StatusFlag
    /** [ObjectStatus.Flipped]. */
    @Serializable @SerialName("flipped") data object Flipped : StatusFlag
}
