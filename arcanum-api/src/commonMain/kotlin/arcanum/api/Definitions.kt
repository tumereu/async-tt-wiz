package arcanum.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Overview of the model (docs/specs/arcanum-automatum.md §5):
 * - [CardDefinition]: a layout and one or more [FaceDefinition]s.
 * - A face has its characteristics (name, mana cost, colour indicator, types, P/T, loyalty, defense) and [Ability]s.
 * - An ability is a container of one of the CR kinds: [Ability.Spell], [Ability.Activated], [Ability.Triggered],
 *   [Ability.Static]; or a [Keyword], which a shared table expands into such abilities; or [Ability.Unparsed].
 * - Spell, activated and triggered abilities carry [Instructions]: targets, modes and [Step]s of one-shot [Effect]s.
 * - Static abilities carry [Mechanic]s: continuous rules the engine applies.
 * - Shared building blocks: [Cost], [Trigger]/[EventPattern], [ObjectFilter]/[Objects], [PlayerFilter]/[Players],
 *   [Value], [Condition], [Duration].
 * - Defaults (D51): a field defaults only to an empty or absent value (`null`, `false`, an empty list, `0` meaning
 *   none); every other field, such as who acts, how many and which objects, is written out.
 */
@Serializable
data class CardDefinition(val layout: Layout, val faces: List<FaceDefinition>)

/** How a card's faces are arranged (CR 709–713, 716). */
@Serializable
sealed interface Layout {
    @Serializable @SerialName("normal") data object Normal : Layout
    /** Two halves on one face, cast separately or fused (CR 709). An aftermath card is a split card whose second half
     * has the aftermath keyword (CR 702.127). */
    @Serializable @SerialName("split") data object Split : Layout
    /** Flip card (CR 710). */
    @Serializable @SerialName("flip") data object Flip : Layout
    /** Double-faced card that transforms (CR 712). */
    @Serializable @SerialName("transform") data object Transform : Layout
    /** Modal double-faced card: either face can be played (CR 712). */
    @Serializable @SerialName("modal-dfc") data object ModalDoubleFaced : Layout
    /** Meld card: melds with [partner] into a combined back face (CR 713, 701.42); not a double-faced card (CR 713.1). */
    @Serializable @SerialName("meld") data class Meld(val partner: String) : Layout
    /** Adventurer card: the second face is the Adventure spell (CR 716). */
    @Serializable @SerialName("adventure") data object Adventure : Layout
    /** Omen card: the inset face is an Omen spell; cast that way it is shuffled into its owner's library as it resolves
     * (CR 721). */
    @Serializable @SerialName("omen") data object Omen : Layout
    // fra
    /** Preparation card (CR 723): the second face is the prepare spell, alternative characteristics never cast from the card
     * itself (723.3) but by a copy its permanent's controller may cast while the permanent is prepared ([ObjectMark.Prepared],
     * 723.3c). In every zone the card has only its first face's characteristics (723.4). */
    @Serializable @SerialName("prepare") data object Prepare : Layout
}

/** One face's characteristics (CR 109.3) and its abilities in printed order. Also used for tokens. A land's mana
 * abilities from its basic land types ("{T}: Add {G}" of a Forest) are not listed: the engine gives them from the
 * land's current types (CR 305.6, 305.7), and the parser drops their reminder text. */
@Serializable
data class FaceDefinition(
    val name: String,
    val manaCost: ManaCost? = null,
    /** Colour indicator (CR 204); without it, colour comes from the mana cost (CR 202.2). */
    val colorIndicator: List<Color>? = null,
    val supertypes: List<Supertype> = emptyList(),
    val types: List<CardType> = emptyList(),
    val subtypes: List<Subtype> = emptyList(),
    val power: PrintedNumber? = null,
    val toughness: PrintedNumber? = null,
    val loyalty: PrintedNumber? = null,
    val defense: PrintedNumber? = null,
    val abilities: List<Ability> = emptyList(),
    /** A dungeon's rooms, the topmost first (CR 309.4): [DungeonRoom]. */
    val rooms: List<DungeonRoom> = emptyList(),
    // one chunk 07
    /** Colours set by a copy effect's exception ("except it's a 1/1 white Spirit", CR 707.9b): the face is exactly these colours,
     * whatever its mana cost and [colorIndicator] say; null: colour from those (CR 202.2). Never printed on a card. */
    val colors: List<Color>? = null,
    /** The host's opaque identity of the printed card face these values came from (which card data, which face); null when
     * none was given. Never read by the rules: part of the copiable values (CR 707.2), so a copy of the face, a copy effect's
     * values, a spell copy and a token copy carry it (CR 707.2, 707.10) and the host can tell what the copy shows; a face-down
     * object's values have none (CR 708.2a). */
    val identity: String? = null,
) {
    /** For each of its [abilities] in order, the subtypes it refers to ([SubtypeReferences]), worked out when first read; not a
     * characteristic. */
    val abilitySubtypeReferences: List<Set<SubtypeRef>> by lazy(LazyThreadSafetyMode.PUBLICATION) { abilities.map(SubtypeReferences::of) }
    /** The subtypes its abilities and rooms refer to ([SubtypeReferences]), worked out when first read; not a characteristic. */
    val referencedSubtypes: Set<SubtypeRef> by lazy(LazyThreadSafetyMode.PUBLICATION) { SubtypeReferences.ofFace(this) }
    /** The conditions its abilities ask as a spell was cast ([AsCastReferences]), granted ones included, worked out when first read; not
     * a characteristic. */
    val asCastConditions: List<Condition> by lazy(LazyThreadSafetyMode.PUBLICATION) { AsCastReferences.ofFace(this) }
}

/**
 * One room of a dungeon card (CR 309.4): its [name] (flavour, CR 309.4b), its room ability's effect ("When you move your venture
 * marker into this room, [effect]", CR 309.4c) and the rooms its arrows lead to, by index ([next]; none: the bottommost room).
 */
@Serializable
data class DungeonRoom(val name: String, val instructions: Instructions, val next: List<Int>)

/** One ability of a face (CR 113). */
@Serializable
sealed interface Ability {
    /**
     * Instructions of an instant or sorcery (CR 113.3a).
     * [abilityWord] is an italic ability word ("Spell mastery") or flavor word ("Magical Tinkering"), which has no rules
     * meaning (CR 207.2c, 207.2d); the same field on the other ability kinds.
     */
    @Serializable @SerialName("spell")
    data class Spell(
        val instructions: Instructions,
        val abilityWord: String? = null,
        val text: String? = null,
    ) : Ability

    /** "[Cost]: [Effect]" (CR 602). It is a mana ability (CR 605.1a) when it could add mana, has no target, isn't a
     * loyalty ability, and its cost and effect don't move a card to or from a library ([isManaAbility]); a
     * [CostPart.Loyalty] cost makes it
     * a loyalty ability, activated only as a sorcery and only once
     * each turn for that permanent's loyalty abilities (CR 606.3). */
    @Serializable @SerialName("activated")
    data class Activated(
        val cost: Cost,
        val instructions: Instructions,
        val rules: ActivationRules,
        /** Zones it works in, only when the text states them (CR 113.6b, c). Null: the CR 113.6 default,
         * which the engine works out from what the ability does (battlefield; cost and casting rules of the card itself
         * on the Stack and where it can be cast from; "enters tapped/with counters" as it enters, CR 113.6d–j, 614.12;
         * costs or effects that move it out of a zone work in that zone; characteristic-defining everywhere; CR 113.6k, m). */
        val functionsIn: List<Zone>? = null,
        /** A keyword that adds rules to this ability (exhaust, boast, max speed, solved, power-up), kept so other
         * cards can refer to it ("an exhaust ability"); [KeywordExpansions.withLabelRules] adds those rules. */
        val label: AbilityLabel? = null,
        val abilityWord: String? = null,
        val text: String? = null,
    ) : Ability

    /** "When/Whenever/At [trigger], [effect]" (CR 603). [interveningIf] is checked on trigger and on resolution
     * (CR 603.4). A "you may" is a [Step.May] decided on resolution; the trigger goes on the Stack either way
     * (CR 603.5). */
    @Serializable @SerialName("triggered")
    data class Triggered(
        val trigger: Trigger,
        val instructions: Instructions,
        val interveningIf: Condition? = null,
        /** "This ability triggers only once each turn" = 1. */
        val perTurn: Int? = null,
        /** "This ability triggers only once": once for as long as its object exists (a new object after a zone change
         * may trigger it again, CR 400.7). */
        val once: Boolean = false,
        /** "… Do this only once each turn": triggers only if its source's controller hasn't yet taken that action this
         * turn (CR 603.2h). The action is the ability's first optional part ("you may discard a card. If you do, …"),
         * taken when it is done, or the whole ability when it has none; an instance that resolves after it was taken
         * that turn does nothing. */
        val actionOncePerTurn: Boolean = false,
        /** A condition checked only when it would trigger, not again on resolution ("This ability triggers only if this
         * Case is solved", CR 702.169c), unlike [interveningIf]. */
        val triggersOnlyIf: Condition? = null,
        /** Zones it works in, only when the text states them (CR 113.6b, c). Null: the CR 113.6 default,
         * which the engine works out from what the ability does (battlefield; cost and casting rules of the card itself
         * on the Stack and where it can be cast from; "enters tapped/with counters" as it enters, CR 113.6d–j, 614.12;
         * costs or effects that move it out of a zone work in that zone; characteristic-defining everywhere; CR 113.6k, m). */
        val functionsIn: List<Zone>? = null,
        /** A keyword that adds rules to this ability (exhaust, boast, max speed, solved, power-up), kept so other
         * cards can refer to it ("an exhaust ability"); [KeywordExpansions.withLabelRules] adds those rules. */
        val label: AbilityLabel? = null,
        val abilityWord: String? = null,
        val text: String? = null,
    ) : Ability

    /**
     * A continuous rule (CR 604): [mechanics] apply to [affects] while [condition] holds. [characteristicDefining]
     * marks a characteristic-defining ability (CR 604.3): it works in all zones, affects only its own object, has no
     * condition, and its P/T applies in layer 7a.
     *
     * Mechanics scoped by an event or filter of their own ([Mechanic.Replacement], [Mechanic.Prevention],
     * [Mechanic.CostChange], [Mechanic.TriggersAdditionalTime], [Mechanic.DamageCantBePrevented]) don't use [affects];
     * it is `Affected.Objects(Objects.Self)`. Inside [mechanics] and [condition], [Objects.Affected] / [Players.Affected] mean each
     * affected object or player in turn ("each creature gets +1/+1 for each other creature that shares a type with it").
     */
    @Serializable @SerialName("static")
    data class Static(
        val mechanics: List<Mechanic>,
        val affects: Affected,
        val condition: Condition? = null,
        val characteristicDefining: Boolean = false,
        /** Zones it works in, only when the text states them (CR 113.6b, c). Null: the CR 113.6 default,
         * which the engine works out from what the ability does (battlefield; cost and casting rules of the card itself
         * on the Stack and where it can be cast from; "enters tapped/with counters" as it enters, CR 113.6d–j, 614.12;
         * costs or effects that move it out of a zone work in that zone; characteristic-defining everywhere; CR 113.6k, m). */
        val functionsIn: List<Zone>? = null,
        /** A keyword that adds rules to this ability (exhaust, boast, max speed, solved, power-up), kept so other
         * cards can refer to it ("an exhaust ability"); [KeywordExpansions.withLabelRules] adds those rules. */
        val label: AbilityLabel? = null,
        val abilityWord: String? = null,
        val text: String? = null,
    ) : Ability

    /** A special action (CR 116.2): turning a face-down permanent face up (morph, disguise), foretelling, plotting,
     * suspending, unlocking a door. Doesn't use the Stack: as it is taken, its [cost] is paid and its [instructions] run at once, any steps a
     * resolution can have, "this" being the object it was taken from, followed if a step moves it. [timing] says when it may be taken. */
    @Serializable @SerialName("special-action")
    data class SpecialAction(
        val cost: Cost,
        val instructions: Instructions,
        val timing: Timing,
        val functionsIn: List<Zone>? = null,
        /** Only once each game (companion, CR 116.2g). */
        val oncePerGame: Boolean = false,
        /** Only while this holds ("turn a face-down permanent face up", CR 702.37e; "the companion you revealed"). */
        val condition: Condition? = null,
        val text: String? = null,
        // mkm
        /** A change of [cost] ("Disguise {5}{R}. This cost is reduced by {1} for each …", CR 118.7). */
        val costChange: CostChange? = null,
    ) : Ability

    /** Text the parser could not read, kept exactly as printed (reminder text included) so it can be shown and
     * handled by hand. */
    @Serializable @SerialName("unparsed")
    data class Unparsed(val text: String) : Ability
}

/** What a static ability's mechanics apply to. */
@Serializable
sealed interface Affected {
    @Serializable @SerialName("objects") data class Objects(val objects: arcanum.api.Objects) : Affected
    @Serializable @SerialName("players") data class Players(val players: arcanum.api.Players) : Affected
    /** The next [count] spells matching [spells] cast after the effect is created ("the next instant or sorcery spell
     * you cast this turn costs {2} less", CR 611.2f); used up as they are cast. */
    @Serializable @SerialName("next-spells") data class NextSpells(val spells: ObjectFilter, val count: Int) : Affected
}

/** Activation rules of an activated ability (CR 602.5). */
@Serializable
data class ActivationRules(
    val timing: Timing,
    /** Who may activate it: [PlayerFilter.You] for its controller; "any player may activate this ability" (CR 602.2). */
    val activatedBy: PlayerFilter,
    /** "Activate only once each turn" = 1. */
    val perTurn: Int? = null,
    /** "Activate only once": once for as long as the object exists (exhaust, CR 702.177a). */
    val once: Boolean = false,
    /** "This ability costs {1} less to activate for each …" (CR 601.2f, 118.7). */
    val costChange: CostChange? = null,
    /** "Activate only if …". */
    val condition: Condition? = null,
    // blb gaps 2
    /** Other ways the activation cost's mana may be paid ("For each mana in this ability's activation cost, you may tap an
     * untapped creature you control rather than pay that mana": [ManaPaymentWay.TapCreaturesForAnyMana]); cost changes
     * apply first, so they change how much may be paid this way (CR 601.2f, 602.2b). */
    val payManaBy: List<ManaPaymentWay> = emptyList(),
    // tla
    /** The least the X announced for it may be ("X can't be 0" = 1, CR 107.3); null: any. */
    val minimumX: Int? = null,
    // fin
    /** "This ability can't be copied" (CR 707.10): an effect that would copy it on the Stack does nothing. */
    val cantBeCopied: Boolean = false,
)

/** When something may be cast or activated. */
@Serializable
sealed interface Timing {
    /** Any time its controller has priority. */
    @Serializable @SerialName("any") data object Any : Timing
    /** Only as a sorcery (CR 307.1): own main phase, empty Stack. */
    @Serializable @SerialName("sorcery") data object Sorcery : Timing
    /** "Activate only as an instant": only when its controller has priority, which for a mana ability removes the
     * usual "while paying" timing (CR 602.5e, 605.3a). */
    @Serializable @SerialName("instant") data object Instant : Timing
    /** When this card could be cast (suspend: "if you could begin to cast this card", CR 702.62a). */
    @Serializable @SerialName("as-this-card") data object AsThisCard : Timing
}

/** Keywords that add rules to the ability they label (CR 702.142, 702.169, 702.177, 702.178, 702.193). Other timing
 * ("only during your turn", "only during combat") is an activation condition. */
@Serializable
sealed interface AbilityLabel {
    /** "Activate only if this creature attacked this turn and only once each turn" (CR 702.142a). */
    @Serializable @SerialName("boast") data object Boast : AbilityLabel
    /** Works only while this Case is solved (CR 702.169b–d). */
    @Serializable @SerialName("solved") data object Solved : AbilityLabel
    /** "Activate only once" (CR 702.177a). */
    @Serializable @SerialName("exhaust") data object Exhaust : AbilityLabel
    /** "As long as your speed is 4, this object has [the ability]" (CR 702.178a). */
    @Serializable @SerialName("max-speed") data object MaxSpeed : AbilityLabel
    /** "If this permanent entered this turn, this ability's cost is reduced by its mana cost. Activate only once"
     * (CR 702.193a). */
    @Serializable @SerialName("power-up") data object PowerUp : AbilityLabel
    // msh
    /** "∞ — [ability]": "As long as this permanent is harnessed, it has [ability]" (CR 702.186b, 701.64). */
    @Serializable @SerialName("infinity") data object Infinity : AbilityLabel
    // mh2
    /** "Forecast — [activated ability]": activated only from its owner's hand, only during their upkeep and only once each turn
     * (CR 702.57a, b). */
    @Serializable @SerialName("forecast") data object Forecast : AbilityLabel
}

/**
 * What a spell, activated or triggered ability does: the targets chosen when it is put on the Stack (CR 601.2c),
 * optional modes (CR 700.2), and the [steps] carried out on resolution (CR 608.2). With modes, each mode has its own
 * instructions, [stepsBeforeModes] holds anything done before the chosen modes and [steps] anything done after them.
 */
@Serializable
data class Instructions(
    val targets: List<TargetSlot> = emptyList(),
    val modes: Modes? = null,
    val steps: List<Step> = emptyList(),
    /** Values announced when cast or activated (X), by name. */
    val announced: List<String> = emptyList(),
    /** Replacements of this spell's or ability's own effects, applied only while it resolves and chosen before other
     * replacements ("Counter target spell. If that spell is countered this way, exile it instead", CR 614.15, 616.1a). */
    val replacements: List<Mechanic.Replacement> = emptyList(),
    // grn fixes
    /** Choices a spell or activated ability announces after its modes and announced values and before its targets, which depend on them
     * ("Return X target creatures of the creature type of your choice": the type first, CR 601.2b, 601.2c); see [AnnouncedChoice]. */
    val announcedChoices: List<AnnouncedChoice> = emptyList(),
    // cr 19
    /** Steps carried out before the chosen modes' (a gift happens before any other spell ability of the card, CR 702.174j); empty without modes. */
    val stepsBeforeModes: List<Step> = emptyList(),
    // cr 34
    /** The text of each card spliced onto the spell (CR 702.47a), in the order its controller chose: followed after everything else (CR 702.47b),
     * each with targets, division and names of its own, whatever the others call theirs (CR 702.47d). A modal text's [modes] are those chosen for it
     * only, in the order they are followed, one chosen twice there twice (CR 601.2b, 700.2d). Set by the engine as the spell is cast, never
     * by a definition; what they announce is among [announced] and [announcedChoices]. */
    val spliced: List<Instructions> = emptyList(),
    // cr 54
    /** The other abilities of the rules text of the cards spliced onto the spell ("This spell can't be countered."), which the spell has while it is on
     * the Stack (CR 702.47c, 612.10). Set by the engine as the spell is cast, never by a definition. */
    val splicedAbilities: List<Ability> = emptyList(),
)

/** A choice announced as a spell is cast or an ability activated, before its targets (CR 601.2c): [choice] (a creature type, or objects),
 * made by its controller, kept with the Stack item under [bind], which its target filters and its resolution read ([SubtypeRef.Chosen]); a
 * target that no longer matches as it resolves is illegal (CR 608.2b). A copy has the same choice (CR 707.10). */
@Serializable
data class AnnouncedChoice(val choice: Choice, val bind: String)

/** "Choose one —" (CR 700.2). */
@Serializable
data class Modes(
    val options: List<Mode>,
    val min: Int,
    val max: Int,
    /** "… If [condition], you may choose [maxIf] instead" (e.g. "you may choose both instead"). */
    val maxIf: Condition? = null,
    val maxIfCount: Int? = null,
    /** dsk backfill: when [maxIf] holds, any number from [min] up to [maxIfCount] modes are chosen ("choose one or more
     * instead", CR 700.2d) rather than exactly [maxIfCount] ("choose both instead"). */
    val upToMaxIf: Boolean = false,
    /** "Choose one that hasn't been chosen" (for this object). */
    val onlyUnchosen: Boolean = false,
    /** "Choose one that hasn't been chosen this turn". */
    val onlyUnchosenThisTurn: Boolean = false,
    /** The same mode may be chosen more than once. */
    val repeatable: Boolean = false,
    /** "Choose up to five {P} worth of modes" (CR 700.2i): any modes whose pawprints ([Mode.pawprints]) add up to at
     * most this many. */
    val pawprintLimit: Int? = null,
    /** Who chooses ("target opponent chooses one —"). */
    val chooser: Players,
    // msh
    /** "Choose up to X —", "choose up to that many —": at most this many modes, worked out as they are chosen; [max] is
     * then the most it can be. */
    val maxCount: Value? = null,
    // stx
    /** "You may choose two": no mode at all, or exactly [min] of them; a triggered ability with none chosen is removed from the
     * Stack (CR 700.2b, 603.3c). */
    val optional: Boolean = false,
    // reaudit fixes 02
    /** When [maxIf] holds, at least this many modes instead of [min]: "choose any number instead" is 0, as "any number" includes
     * zero (CR 107.1c, 601.4); null: [min]. */
    val minIfCount: Int? = null,
)

/** One mode. [extraCost] is paid for choosing it (spree, CR 702.172). A target slot of a mode not chosen is empty: the
 * spell is treated as though it doesn't have that target (CR 700.2c). */
@Serializable
data class Mode(
    val instructions: Instructions, val extraCost: Cost? = null, val text: String? = null,
    /** The pawprint symbols ({P}) listed for it (CR 107.18, 700.2i). */
    val pawprints: Int = 0,
)

/** A named target (CR 115): what can be chosen and how many ([max] null: any number; "X target creatures": a value).
 * [divided] splits an amount among the chosen targets (CR 601.2d), read with [Value.DividedShare]. [distinctFrom]
 * names slots whose choices it must differ from ("another target creature"). */
@Serializable
data class TargetSlot(
    val name: String,
    val what: TargetKind,
    val min: Value,
    val max: Value?,
    val divided: Value? = null,
    val distinctFrom: List<String> = emptyList(),
    /** One such choice for each player matching it ("for each opponent, up to one target creature that player
     * controls"); [Players.SlotPlayer] in [what] is that player. Chosen on casting (CR 601.2c). */
    val perPlayer: PlayerFilter? = null,
    /** The slot exists only if this holds as the targets are chosen, after the optional costs are (CR 601.2b, c): a part
     * that has its effect only if the gift was promised has its targets only then (CR 702.174m). Otherwise the spell is
     * treated as though it doesn't have that target. */
    val onlyIf: Condition? = null,
    /** The objects chosen must all have the same controller ("two target creatures controlled by the same opponent"). */
    val sameController: Boolean = false,
    // gtc chunk 10
    /** The objects chosen must all have the same owner ("up to three target cards from a single graveyard"). */
    val sameOwner: Boolean = false,
    // dgm
    /** The targets are chosen at random among the legal ones as it is put on the Stack ("any target chosen at random"); they are
     * still targets (CR 115.1). */
    val atRandom: Boolean = false,
    // fra
    /** At most one target for each value of this quality, each target standing for one value it has ("up to one target
     * nonland card of each card type", as [Choice.Objects.onePer]); [max] then counts all of them. */
    val onePer: SharedQuality? = null,
    // msh
    /** The chosen objects' [Choice.TotalLimit.property] adds up to at most [Choice.TotalLimit.atMost] ("up to two target creatures
     * with total mana value 6 or less", CR 601.2c). */
    val totalAtMost: Choice.TotalLimit? = null,
    // ecl
    /** The chosen objects must all share this quality ("two target creature cards that share a creature type", CR 601.2c). */
    val sharing: SharedQuality? = null,
    // spm
    /** The chosen objects must all differ in this quality ("up to six target creature cards with different names", CR 601.2c). */
    val distinct: SharedQuality? = null,
    /** Where the slot's target phrase ("any target", "up to two target creatures", "another target creature or
     * planeswalker") sits in the printed text of the ability holding it ([Ability.Spell.text], [Ability.Activated.text],
     * [Ability.Triggered.text]), or of the mode holding it ([Mode.text]) for a mode's slot: for hosts that show a spell or
     * ability with its chosen targets named in its text. Null when not known (a definition written by hand, a slot the
     * engine makes, a wording whose phrases the parser couldn't place). It has no rules meaning. */
    val span: TextSpan? = null,
    // rvr
    /** The target is chosen by a player matching this, not by the spell's or ability's controller ("target creature card of an
     * opponent's choice"); with several such players the controller picks which one chooses (CR 601.2c; CR 801.5a's example).
     * Null: the controller chooses it. */
    val chosenBy: PlayerFilter? = null,
    // m21
    /** Objects matching this can't be chosen as the targets as they are chosen ("You can't choose an untapped creature as this
     * spell's target as you cast it", CR 601.2c); not checked again as the spell resolves, when only [what] is (CR 608.2b). */
    val notChosen: ObjectFilter? = null,
)

/** A piece of a printed text: the characters from [start] (inclusive) to [end] (exclusive), counted in UTF-16 code
 * units as Kotlin strings count them ([String.substring]). */
@Serializable
data class TextSpan(val start: Int, val end: Int) {
    init { require(start in 0..end) { "A text span runs forwards from 0: $start..$end" } }

    /** The span's characters in [text], or null when [text] is too short for it. */
    fun of(text: String): String? = if (end <= text.length) text.substring(start, end) else null
}

/** What a target can be. "Any target" is [Either] of creatures, planeswalkers and battles, and players (CR 115.4). */
@Serializable
sealed interface TargetKind {
    @Serializable @SerialName("objects") data class Objects(val filter: ObjectFilter) : TargetKind
    @Serializable @SerialName("players") data class Players(val filter: PlayerFilter) : TargetKind
    @Serializable @SerialName("either") data class Either(val objects: ObjectFilter, val players: PlayerFilter) : TargetKind
}

/**
 * One step of resolution. Steps run in order; [Do] performs an [Effect]; the others add choice, condition and
 * repetition. Effects name the objects they produce themselves (see [Effect]). Effects inside [May] or [ForEach] are
 * done by that player (they put things onto the battlefield under their control, they cast).
 */
@Serializable
sealed interface Step {
    @Serializable @SerialName("do") data class Do(val effect: Effect) : Step
    /** [steps] happen as one event ("simultaneously sacrifices … and returns …", CR 608.2c). */
    @Serializable @SerialName("simultaneously") data class Simultaneously(val steps: List<Step>) : Step
    /** Name [objects] as [bind], fixed now ("that creature" for a delayed trigger created by this ability: "destroy that
     * creature at end of combat", CR 603.7c). No choice, no event. */
    @Serializable @SerialName("bind") data class Bind(val objects: Objects, val bind: String) : Step
    // dtk fixes 5
    /** Name the number [value] as [bind], found now and read with [Value.Bound]: one "X" that several of the steps after it use ("You draw X
     * cards and you lose X life, where X is the greatest power among creatures you control.") has one value (CR 107.3i), determined once
     * (CR 608.2h) as the first instruction with it is followed, whatever that instruction then changes. No choice, no event. */
    @Serializable @SerialName("bind-value") data class BindValue(val value: Value, val bind: String) : Step
    /** An action that is a cost paid on resolution (CR 118.12): "You may [do X]. If you do, …", or [mandatory], "[Do X].
     * If you can't, …". X is [cost] when it is something costs can say (sacrifice, discard, exile, tap, return, reveal,
     * pay life or mana), otherwise [steps] (draw, put onto the battlefield, cast, …); exactly one is given. A cost can be
     * chosen only if it can be paid in full (CR 601.2h, 118.3); a draw can always be chosen, even from an empty library
     * (CR 121.3); mana abilities are allowed (CR 608.2g). [steps] chosen count as done only when they did something (an
     * object moved, a card drawn, a counter put; "if you do" asks whether the action was performed, CR 608.2c), else
     * the outcome is couldn't pay; damage the player had dealt counts as done even when it is prevented or replaced (grn fixes,
     * CR 118.12). [bind] names the outcome: paid, declined or couldn't pay, read with [Condition.Did] and [Condition.CouldNot]. Any "you may X. If you do" is a Pay; [May] is for "you may X"
     * alone. "[Do Y] unless [player] pays [cost]" (CR 118.12a) and "you may pay [cost]. If you don't, [do Y]" are both
     * a Pay by that player followed by `If(Not(Did(bind)), then = [Y])`: one shape for both. */
    @Serializable @SerialName("pay") data class Pay(
        val cost: Cost? = null, val steps: List<Step> = emptyList(), val payer: Players,
        val mandatory: Boolean = false, val bind: String? = null,
        // inr
        /** Names the player who pays, for [steps] and the steps after ("any opponent may have it deal 4 damage to them").
         * When [payer] is several players ("any opponent may"), each is asked in turn order until one pays (CR 101.4). */
        val payerBind: String? = null,
    ) : Step
    /** Only inside [Modification.AsEnters]: change how the object enters (tapped, with counters, with abilities, as a
     * copy). Entering tapped is not becoming tapped (CR 110.5b, 603.2e). */
    @Serializable @SerialName("modify") data class Modify(val modification: Modification) : Step
    /** "You may …" / "Target player may …" with nothing depending on it (CR 608.2d): [player] decides whether [steps]
     * happen. With a following "if you do", it is a [Pay]; "you may put a card from among them …" is a [Choose] of zero
     * or one.
     * frf: [text]: the question's own words, for a choice asked when the spell or ability that made it is long gone ("If damage is prevented
     * this way, you may have ~ deal that much damage to target creature": a prevention effect's additional effect, CR 615.5); null: the sentence
     * of the resolving ability's text that asks for it does. */
    @Serializable @SerialName("may") data class May(val steps: List<Step>, val player: Players, val text: String? = null) : Step
    /** "If …, … Otherwise, …". "If you do" is [Condition.Did]. A conditional "If [condition], [do Y] instead" in a spell
     * is [otherwise]/[then]; an "instead" that replaces an event is [Instructions.replacements]. */
    @Serializable @SerialName("if") data class If(val condition: Condition, val then: List<Step>, val otherwise: List<Step> = emptyList()) : Step
    /** "For each …": [steps] run once per object or player in [each], bound to [bind]. [together] (CR 608.2e): step by
     * step, all players make that step's choices in turn order, then the step happens for all of them at once ("Each
     * opponent sacrifices a creature": one event, so "one or more" triggers trigger once); use it for every "each
     * player/opponent [does something]" (CR 101.4). A name bound inside is one per player and, for the joint action and
     * after the loop, the group of all of them. [startingWith]: turn order starting with that player ("starting with
     * you"). bng: several choices of each player, all made before the next player's ("each player separates all permanents they control into three
     * piles"), are a loop of choices that isn't [together]. */
    @Serializable @SerialName("for-each") data class ForEach(
        val each: Each, val bind: String, val steps: List<Step>, val together: Boolean = false, val startingWith: Players? = null,
    ) : Step
    @Serializable @SerialName("repeat") data class Repeat(val times: Value, val steps: List<Step>) : Step
    // dsk gaps
    /** "… and repeat this process" (CR 608.2c): [steps] run, then again for as long as [condition] holds after them
     * (names bound by the steps are those of the latest run). */
    @Serializable @SerialName("repeat-while") data class RepeatWhile(val steps: List<Step>, val condition: Condition) : Step
    /** A choice made during resolution (colour, creature type, number, card name, player, objects, option),
     * named [bind]. With [remember], it is kept on the source as card memory (CR 607 linked abilities, "As ~ enters,
     * choose a colour"). [secret]: "secretly choose" (kept with [remember]): only the chooser knows it until it is revealed
     * ([CostPart.RevealChoice]); a host doesn't show it to anyone else (CR 702.106b names secret choices).
     * khm: [atRandom]: "choose 1, 2, or 3 at random": nobody chooses, the host's randomness picks one of a [Choice.Number]'s numbers or a
     * [Choice.Option]'s options, or one of the players a [Choice.Player] allows (vcube: "choose an opponent at random"), each equally likely; it isn't a die roll (CR 706) nor a coin flip (CR 705).
     * [text]: the question's own words, from the chooser's side, when one sentence of the card asks several choices at once ("Each
     * opponent chooses a permanent they control of each permanent type": "Choose an artifact you control."); null: the sentence of the
     * resolving ability's text that asks for this choice does.
     * [they]: the players [text]'s "they" means when they aren't the chooser (iko: "you choose the permanents for each player instead":
     * "Choose a creature from among the nonland permanents they control." asked of you for each player in turn), so a host can name
     * them (the engine's decision carries who they are); null: its words name no other player. */
    @Serializable @SerialName("choose") data class Choose(
        val choice: Choice, val bind: String, val chooser: Players, val remember: Boolean = false, val secret: Boolean = false,
        val atRandom: Boolean = false, val text: String? = null, val they: Players? = null,
    ) : Step
    // vcube
    /** "Starting with [startingWith], each player votes for …" (CR 701.38): each player, in turn order from that player, votes for one of
     * the objects [among] allows ("you" in it is the controller of the spell or ability, whoever votes). A vote is an open choice, seen by
     * the players voting after it, and isn't a target (CR 115.10a); nobody may abstain, and with nothing to vote for nobody votes. [bind]
     * names what was voted for, once for each vote; [Objects.MostVotes] reads the result. */
    @Serializable @SerialName("vote") data class Vote(val among: ObjectFilter, val bind: String, val startingWith: Players = Players.You) : Step
    /** Part of the text the definition can't express. An engine doesn't carry it out: a card with one isn't fully supported. */
    @Serializable @SerialName("manual") data class Manual(val text: String) : Step
}

/** What [Step.ForEach] repeats over. */
@Serializable
sealed interface Each {
    @Serializable @SerialName("objects") data class Objects(val objects: arcanum.api.Objects) : Each
    @Serializable @SerialName("players") data class Players(val players: arcanum.api.Players) : Each
}

/** Kinds of choice made during resolution. */
@Serializable
sealed interface Choice {
    @Serializable @SerialName("color") data class Color(val among: List<ColorRef>? = null) : Choice
    // rtr chunk 09
    /** Choose [count] different colours ("choose two colors"); the name holds all of them, so [ColorRef.Chosen] and
     * [ColorRef.Remembered] stand for each of them ("one of the chosen colors"). m20 chunk 02b: with [min] below [count], the chooser first
     * picks how many, from [min] to [count] ("the color or colors of your choice": one to five, CR 105.1). */
    @Serializable @SerialName("colors") data class Colors(val count: Int, val min: Int = count) : Choice
    @Serializable @SerialName("creature-type") data object CreatureType : Choice
    // ltr chunk 10
    /** A creature type this choice of the same source hasn't chosen before, the source keeping the ones chosen ("Note a creature type that
     * hasn't been noted for this Saga"). */
    @Serializable @SerialName("creature-type-unchosen") data object CreatureTypeUnchosen : Choice
    // ecl
    /** One creature type of [among] ("choose Elemental, Elf, Faerie, Giant, Goblin, Kithkin, Merfolk, or Treefolk", CR 205.3m); read as
     * [SubtypeRef.Chosen] or, kept, [SubtypeRef.Remembered] like [CreatureType]. */
    @Serializable @SerialName("creature-type-among") data class CreatureTypeAmong(val among: List<Subtype>) : Choice
    @Serializable @SerialName("basic-land-type") data object BasicLandType : Choice
    /** A card type, one of [among] when given ("Choose artifact, creature, or land"). */
    @Serializable @SerialName("card-type") data class CardType(val among: List<arcanum.api.CardType>? = null) : Choice
    @Serializable @SerialName("card-name") data class CardName(
        val filter: ObjectFilter,
        // ori
        /** The name of one of these cards ("each opponent reveals their hand. You choose the name of a nonland card revealed this way"), a split
         * card's being that of either half (CR 201.4b); with none matching [filter] no name is chosen (CR 609.3). Null: any card's name
         * (CR 201.4). */
        val from: arcanum.api.Objects? = null,
    ) : Choice
    @Serializable @SerialName("number") data class Number(val min: Value, val max: Value? = null) : Choice
    @Serializable @SerialName("player") data class Player(val filter: PlayerFilter) : Choice
    /** Choose [min]..[max] objects matching [filter] (not targeting; [max] null: any number), from [from] when given
     * ("from among them"). With fewer available than [min], all available are chosen (CR 609.3). */
    @Serializable @SerialName("objects") data class Objects(
        val filter: ObjectFilter, val min: Value, val max: Value?, val from: arcanum.api.Objects? = null,
        /** The chosen objects must all differ in this quality ("creature cards with different powers"). */
        val distinct: SharedQuality? = null,
        // blb gaps
        /** At most one chosen object for each value of this quality, each object standing for one value it has ("For each
         * card type, you may exile a card of that type from among them": an artifact creature card may be the artifact or
         * the creature, so it can go with a creature card standing for the creature). Unlike [distinct], two chosen objects
         * may share a value as long as each can stand for a different one (CR 205.2a lists the card types). */
        val onePer: SharedQuality? = null,
        // fra
        /** The chosen objects' [TotalLimit.property] adds up to at most [TotalLimit.atMost] ("any number of spells with total
         * mana value 6 or less from among the copies"). */
        val totalAtMost: TotalLimit? = null,
        // gtc, dgm
        /** One chosen object for each of these filters, each object standing for a different one, and as many objects as can each stand
         * for one ("sacrifices an artifact and a land of their choice": an artifact land is the artifact or the land, not both, CR 701.21a;
         * as close to one of each as possible, CR 609.3). [min] and [max] are then that many. */
        val oneEach: List<ObjectFilter>? = null,
        // cr 08
        /** "A source of your choice": besides the objects matching [filter], any object referred to by an object on the Stack, by a prevention or
         * replacement effect waiting to apply or by a delayed triggered ability waiting to trigger, even one that has left the zone it was in
         * (CR 609.7a). A permanent spell chosen stands for the permanent it becomes too. */
        val orReferredTo: Boolean = false,
        // bng chunk 05c
        /** The chosen objects are one of the piles the chooser separates the objects into (CR 700.3); null: no pile. */
        val pile: Pile? = null,
    ) : Choice
    /** The [number]th, from 1, of the [of] piles a player separates objects into, one [Objects] choice after another: the first is chosen from all
     * of them, each other one from what the piles before it left. The last pile is what is left, so nothing chooses it. */
    @Serializable data class Pile(val number: Int, val of: Int)
    /** [property] of the chosen objects added up, at most [atMost] ([Objects.totalAtMost]). */
    @Serializable data class TotalLimit(val property: NumericProperty, val atMost: Value)
    /** Choose one of named options ("odd or even", "left or right").
     * iko: [available], one condition for each option, offers an option only while its condition holds as the choice is made ("choose a
     * kind of counter at random that this creature doesn't have on it from among …"); with none available nothing is chosen (CR 609.3).
     * bng chunk 05c: [piles]: each option stands for one of the chooser's piles (CR 700.3), the objects given for it here ("chooses one of their
     * piles at random"); null: the options are no piles. */
    @Serializable @SerialName("option") data class Option(val options: List<String>, val available: List<Condition>? = null,
        val piles: List<arcanum.api.Objects>? = null) : Choice
    // mh2
    /** "Choose a card name … from among [names]": bound as the chosen name; with [unchosen] ("that hasn't been chosen"), not one
     * this object chose before for this choice (it keeps the names it chose as its memory, CR 607.2a). */
    @Serializable @SerialName("card-name-among") data class CardNameAmong(val names: List<String>, val unchosen: Boolean) : Choice
}
