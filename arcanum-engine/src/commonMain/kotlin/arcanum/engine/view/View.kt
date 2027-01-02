package arcanum.engine.view

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.KeywordKindSerializer
import arcanum.api.ManaCost
import arcanum.api.ManaSymbol
import arcanum.api.Mechanic
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.Zone
import arcanum.engine.state.Bindings
import arcanum.engine.state.EffectId
import arcanum.engine.state.GameObject
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The derived state of a game ([arcanum.engine.Engine.view], P3): every object's characteristics after continuous
 * effects (CR 613), the rules applied to each object and player, and the game rules in force (CR 613.10, 613.11).
 */
@Serializable
data class View(
    /** Cards, tokens and copies of spells, in any zone; abilities on the Stack have no characteristics. */
    val objects: Map<ObjectId, ObjectView>,
    val players: Map<PlayerId, PlayerView>,
    /** The game as a whole: its statuses and the rules in force. */
    val game: GameView,
    /** thb fixes: the static abilities that modify devotion of each object that has one, as they are after copy, control and
     * text-changing effects (layers 1–3): devotion is worked out from them, not from the final abilities (CR 700.5a). */
    val devotionAbilities: Map<ObjectId, List<AbilityInstance>> = emptyMap(),
    // cr 22
    /** The rules applied to activated and triggered abilities on the Stack, which are objects without characteristics (CR 109.1, 113.9):
     * "Spells and abilities can't be countered." */
    val abilityMechanics: Map<ObjectId, List<AppliedMechanic>> = emptyMap(),
) {
    operator fun get(id: ObjectId): ObjectView? = objects[id]

    // cr 22
    /** Whether a spell or ability on the Stack can't be countered (CR 101.2, 701.6a). */
    fun cantBeCountered(id: ObjectId): Boolean =
        (objects[id]?.mechanics ?: abilityMechanics[id].orEmpty()).any { it.mechanic == Mechanic.CantBeCountered }
}

/** One object as the view sees it. */
@Serializable
data class ObjectView(
    val id: ObjectId,
    val owner: PlayerId,
    /** After control-changing effects (layer 2); null outside the battlefield and the Stack (CR 108.4). */
    val controller: PlayerId?,
    val zone: Zone,
    /** Null when it has none (an object whose characteristics couldn't be worked out). */
    val characteristics: Characteristics?,
    /** Rules applied to it that are not characteristics (D24): from its own abilities (keyword meanings: deathtouch,
     * "can't be blocked except by …") and from other sources ("can't block" from an Aura, CR 113.12). */
    val mechanics: List<AppliedMechanic>,
    /** CR 302.6: its controller hasn't controlled it continuously since their most recent turn began. */
    val summoningSick: Boolean,
    /** The object as stored, before continuous effects. */
    val obj: GameObject?,
    /** Its characteristics after layer 1 only (printed, copied or face down, CR 613.2), before every other continuous
     * effect: what [characteristics] is compared with to show what effects changed. */
    val base: Characteristics? = null,
    /** Its copiable values as a whole (CR 707.2): layout and all faces, printed or copied, before its Room's doors lock
     * anything (CR 709.5). */
    val copiable: arcanum.engine.state.CopiableValues? = null,
    /** lci: its base power (CR 208.4b): its power after layers 7a and 7b, before effects and counters that modify it; null for a
     * noncreature. */
    val basePower: Int? = null,
    /** Its statuses ([GameObject.statuses]) with those the view derives: a Class on the battlefield that has gained no level
     * shows level 1 ([arcanum.engine.state.ObjectStatus.ClassLevel], CR 717.2a), and an echo still to be asked for
     * ([arcanum.engine.state.ObjectStatus.EchoDue], CR 702.30a). */
    val statuses: List<arcanum.engine.state.ObjectStatus> = emptyList(),
    /** The objects the rules link to it now, both ways, one [ObjectLink] per kind ([LinkKind]): the cards its linked abilities
     * remember and the objects that remember it (CR 607.2a: "exiled with", imprint, hideaway, craft), what it exiled until it
     * leaves the battlefield and what holds it so (CR 610.3), the creature it haunts and the cards haunting it (CR 702.55b), the
     * creature it is paired with (CR 702.95b). Only objects that exist now; none on a copy of a spell. */
    val links: List<ObjectLink> = emptyList(),
    // vcube chunk 10
    /** What an effect that colors every object of the game ([arcanum.api.EveryObject]) did to it; null when there is none. */
    val coloredWithAll: ColoredWithAll? = null,
    // bng sweep
    /** The keywords it can't have (CR 113.11). */
    val cantHave: Set<@Serializable(with = KeywordKindSerializer::class) KeywordKind> = emptySet(),
) {
    val name: String? get() = characteristics?.name
    val power: Int? get() = characteristics?.power
    val toughness: Int? get() = characteristics?.toughness
    // cr 61
    /** Its [basePower] when that isn't its [power], for last known information ([arcanum.engine.state.ObjectSnapshot.basePower]). */
    internal val modifiedBasePower: Int? get() = basePower?.takeIf { it != (power ?: 0) }
    /** The number lethal damage is measured against (CR 120.6, 704.5g): its toughness, or its power under
     * [Mechanic.LethalDamageByPower] ("lethal damage dealt to creatures you control is determined by their power"). */
    val lethalDamageMeasure: Int? get() = if (has { it == Mechanic.LethalDamageByPower }) power else toughness

    fun has(mechanic: (Mechanic) -> Boolean): Boolean = mechanics.any { mechanic(it.mechanic) }
}

/** An object under effects that color every object of the game (CR 105.3: "all cards that aren't on the battlefield, spells, and permanents
 * are the chosen color in addition to their other colors"), so that they can be told from what is particular to it: [otherwise], the colors it
 * would have without them, and [by], the objects whose effects they are, in the order applied (CR 613.7). */
@Serializable
data class ColoredWithAll(val otherwise: List<Color>, val by: List<ObjectId>)

/** A player as the view sees it: their [life] total, the rules applied to them (CR 613.10) and their statuses
 * ([arcanum.engine.state.PlayerStatus]: speed, the Ring, dungeons completed, designations). */
@Serializable
data class PlayerView(
    val id: PlayerId,
    val life: Int,
    val mechanics: List<AppliedMechanic>,
    val statuses: List<arcanum.engine.state.PlayerStatus> = emptyList(),
)

/**
 * The game as the view sees it: its [statuses] ([arcanum.engine.state.GameStatus]: day or night) and the [rules] of the game
 * from static abilities and effects with their own scope: replacements, prevention, cost changes, "triggers an additional
 * time", "damage can't be prevented", effects on the next spells (CR 613.11).
 */
@Serializable
data class GameView(val statuses: List<arcanum.engine.state.GameStatus>, val rules: List<AppliedMechanic>)

/** A [mechanic] in force, with where it comes from: a static ability ([source], [origin]) or an effect object
 * ([effect]); [controller] is its "you" (CR 109.5) and [names] the names it uses. */
@Serializable
data class AppliedMechanic(
    val mechanic: Mechanic,
    val controller: PlayerId,
    val timestamp: Long,
    val source: ObjectId? = null,
    val origin: AbilityOrigin? = null,
    val effect: EffectId? = null,
    val names: Bindings = Bindings.EMPTY,
)

/**
 * An object's characteristics (CR 109.3) after continuous effects. [name] is null for a face-down object (CR
 * 708.2a); [colors] in WUBRG order; [allCreatureTypes] for "is every creature type" (CR 702.73a, 205.3m).
 */
@Serializable
data class Characteristics(
    val name: String?,
    val manaCost: ManaCost? = null,
    val colors: List<Color> = emptyList(),
    val supertypes: List<Supertype> = emptyList(),
    val types: List<CardType> = emptyList(),
    val subtypes: List<Subtype> = emptyList(),
    val allCreatureTypes: Boolean = false,
    val power: Int? = null,
    val toughness: Int? = null,
    val loyalty: Int? = null,
    val defense: Int? = null,
    val abilities: List<AbilityInstance> = emptyList(),
    /** The host's identity of the printed face its copiable values came from ([arcanum.api.FaceDefinition.identity]): the copied
     * card's for a copy (CR 707.2, 707.10), none face down (CR 708.2a). Not a characteristic: no rule reads it. */
    val identity: String? = null,
) {
    fun isType(type: CardType): Boolean = type in types

    /** Has [subtype]; "every creature type" covers every creature type (CR 702.73a). */
    fun hasSubtype(subtype: Subtype): Boolean =
        subtype in subtypes || (allCreatureTypes && Subtypes.kindOf(subtype) == SubtypeKind.Creature)

    /** The keyword abilities it has (CR 702), granted ones included. */
    val keywords: List<Keyword> get() = abilities.mapNotNull { it.ability as? Keyword }

    fun hasKeyword(kind: KeywordKind): Boolean = abilities.any { (it.ability as? Keyword)?.kind == kind }

    /** Mana value (CR 202.3): X counts as [x] (0 except on the Stack, CR 202.3e). */
    fun manaValue(x: Int = 0): Int = manaCost?.symbols?.sumOf { manaValueOf(it, x) } ?: 0

    private fun manaValueOf(symbol: ManaSymbol, x: Int): Int = when (symbol) {
        is ManaSymbol.Generic -> symbol.amount
        is ManaSymbol.Variable -> x
        is ManaSymbol.GenericHybrid -> symbol.amount
        else -> 1
    }
}

/** One ability an object has, with where it came from (D42, D44): its [origin] path identifies it, so "activate
 * ability 2" and per-turn counts survive other abilities coming and going. [timestamp] is the grant's, for granted
 * abilities (CR 613.7a). */
@Serializable
data class AbilityInstance(val ability: Ability, val origin: AbilityOrigin, val timestamp: Long? = null)

/** Where an ability came from (D42/D44): a path, so it stays the same while the object exists. */
@Serializable
sealed interface AbilityOrigin {
    /** A stable text form, for keys (activation counts per ability, D41). */
    val key: String

    /** Printed on face [face] (of its copiable values, so a copy's printed abilities are the copied card's) at
     * [index]. */
    @Serializable @SerialName("printed") data class Printed(
        val face: Int, val index: Int,
        /** Printed on this other component of a merged permanent (CR 702.140e), not on its own card. */
        val card: arcanum.engine.state.CardId? = null,
    ) : AbilityOrigin {
        override val key: String get() = if (card == null) "p$face.$index" else "p$face.$index@$card"
    }

    // cr 54
    /** In the rules text of a card spliced onto the spell, the ability at [index] of those the spell has by it besides its instructions (CR 702.47c, 612.10;
     * [arcanum.api.Instructions.splicedAbilities]). */
    @Serializable @SerialName("spliced") data class Spliced(val index: Int) : AbilityOrigin {
        override val key: String get() = "s$index"
    }

    /** From keyword ability [keyword]'s expansion ([arcanum.api.KeywordExpansions]), at [index]. */
    @Serializable @SerialName("expansion") data class Expansion(val keyword: AbilityOrigin, val index: Int) : AbilityOrigin {
        override val key: String get() = "${keyword.key}/x$index"
    }

    /** Granted by effect object [effect]: ability [index] of its mechanic [mechanic] (layer 6). */
    @Serializable @SerialName("effect") data class FromEffect(val effect: EffectId, val mechanic: Int, val index: Int) : AbilityOrigin {
        override val key: String get() = "e:${effect.value}/m$mechanic.$index"
    }

    /** Granted by static ability [by] of [source]: ability [index] of its mechanic [mechanic] (layer 6). */
    @Serializable @SerialName("granted") data class FromAbility(
        val source: ObjectId, val by: AbilityOrigin, val mechanic: Int, val index: Int,
    ) : AbilityOrigin {
        override val key: String get() = "g:$source/${by.key}/m$mechanic.$index"
    }

    /** The keyword of a keyword counter (CR 122.1b). */
    @Serializable @SerialName("counter") data class FromCounter(val kind: CounterKind) : AbilityOrigin {
        override val key: String get() = "k:$kind"
    }

    /** The intrinsic mana ability of basic land type [landType] (CR 305.6). */
    @Serializable @SerialName("land-type") data class LandType(val landType: Subtype) : AbilityOrigin {
        override val key: String get() = "l:${landType.name}"
    }

    /** Activated ability [origin] of [from], had through "has all activated abilities of" (layer 6). */
    @Serializable @SerialName("borrowed") data class Borrowed(val from: ObjectId, val origin: AbilityOrigin) : AbilityOrigin {
        override val key: String get() = "b:$from/${origin.key}"
    }

    /** A special action the rules give an object rather than an ability it has (CR 116.2): unlocking a Room's locked
     * door (CR 709.5e, [name] "unlock-left" / "unlock-right"), turning a manifested permanent face up (CR 701.40b,
     * "manifested"); or an inherent triggered ability the rules give a player, with no source (an exception to CR 113.8): speed's
     * ("speed", CR 702.179d), the initiative's ("initiative", CR 727.2). */
    @Serializable @SerialName("rule") data class Rule(val name: String) : AbilityOrigin {
        override val key: String get() = "r:$name"
    }

    /** The first origin in the path: where the ability chain started. */
    val root: AbilityOrigin
        get() = when (this) {
            is Expansion -> keyword.root
            else -> this
        }
}

// cr 71
/** The keyword an ability from [origin], of an object with [abilities], is the expansion of (crew, outlast), null for an ability of its own. One had through "has all
 * activated abilities of" another object, or gained from one as an effect resolved, is that object's keyword's (CR 113.7a, 702.107a), which is read as
 * the card exiled to pay for it if that left. */
internal fun View.keywordOf(state: arcanum.engine.state.GameState, origin: AbilityOrigin?, abilities: List<AbilityInstance>): arcanum.api.Keyword? = when (origin) {
    is AbilityOrigin.Expansion -> abilities.firstOrNull { it.origin == origin.keyword }?.ability as? arcanum.api.Keyword
    is AbilityOrigin.Borrowed -> keywordOf(state, origin.origin,
        (this[origin.from]?.characteristics ?: arcanum.engine.query.Lki.paidCard(state, origin.from)?.characteristics)?.abilities.orEmpty())
    // dka: gained as an effect resolved, which knows the keyword it was of then (CR 608.2h)
    is AbilityOrigin.FromEffect -> (state.effects[origin.effect]?.names?.get(arcanum.engine.query.GrantedMemory.lentKeyword(origin.mechanic, origin.index))
        as? arcanum.engine.state.NamedValue.KeywordValue)?.keyword
    else -> null
}

// cr 67
/** What gave the ability of this origin to the object that has it, another object's ability or an effect, the same for every ability it gives; null for an
 * ability of the object's own text. */
internal val AbilityOrigin.givenBy: String? get() = when (this) {
    is AbilityOrigin.FromEffect -> "e:${effect.value}"
    is AbilityOrigin.FromAbility -> "g:$source/${by.key}"
    is AbilityOrigin.Expansion -> keyword.givenBy
    else -> null
}
