package arcanum.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Card types (CR 300). Only the types of traditional Magic cards; others are added if ever needed. */
@Serializable
sealed interface CardType {
    @Serializable @SerialName("artifact") data object Artifact : CardType
    @Serializable @SerialName("battle") data object Battle : CardType
    @Serializable @SerialName("creature") data object Creature : CardType
    @Serializable @SerialName("enchantment") data object Enchantment : CardType
    @Serializable @SerialName("instant") data object Instant : CardType
    @Serializable @SerialName("kindred") data object Kindred : CardType
    @Serializable @SerialName("land") data object Land : CardType
    @Serializable @SerialName("planeswalker") data object Planeswalker : CardType
    @Serializable @SerialName("sorcery") data object Sorcery : CardType
    /** A dungeon card (CR 309): begins outside the game, brought into the command zone by venturing into the dungeon. */
    @Serializable @SerialName("dungeon") data object Dungeon : CardType
    /** A conspiracy card (Conspiracy Draft, CR 103.2e, 905.4): put into the command zone from the sideboard as the game starts. */
    @Serializable @SerialName("conspiracy") data object Conspiracy : CardType
}

/** Supertypes (CR 205.4). */
@Serializable
sealed interface Supertype {
    @Serializable @SerialName("basic") data object Basic : Supertype
    @Serializable @SerialName("legendary") data object Legendary : Supertype
    @Serializable @SerialName("snow") data object Snow : Supertype
    @Serializable @SerialName("world") data object World : Supertype
}

/** A subtype as printed (CR 205.3): creature types, land types, "Equipment", "Aura", "Saga", … There are hundreds and
 * new ones appear with sets, so they are names, not types. */
@Serializable
data class Subtype(val name: String)

/** A printed P/T, loyalty or defense value (CR 208): a number, or `*` with an optional addend ("1+*"), whose value a
 * characteristic-defining ability sets. */
@Serializable
sealed interface PrintedNumber {
    @Serializable @SerialName("fixed") data class Fixed(val value: Int) : PrintedNumber
    @Serializable @SerialName("star") data class Star(val plus: Int = 0) : PrintedNumber
    /** "X" (a planeswalker's starting loyalty set by X, CR 107.3). */
    @Serializable @SerialName("x") data object X : PrintedNumber
}

/** Zones (CR 400). */
@Serializable
sealed interface Zone {
    @Serializable @SerialName("battlefield") data object Battlefield : Zone
    @Serializable @SerialName("hand") data object Hand : Zone
    @Serializable @SerialName("library") data object Library : Zone
    @Serializable @SerialName("graveyard") data object Graveyard : Zone
    @Serializable @SerialName("exile") data object Exile : Zone
    @Serializable @SerialName("stack") data object Stack : Zone
    @Serializable @SerialName("command") data object Command : Zone
    /** Outside the game (sideboard, companion). Not a zone in the rules (CR 400.11); listed so abilities and moves can
     * name it. */
    @Serializable @SerialName("outside") data object Outside : Zone
}

/** Steps of a turn (CR 500–514). Main phases are listed as steps for simplicity. */
@Serializable
sealed interface TurnStep {
    @Serializable @SerialName("untap") data object Untap : TurnStep
    @Serializable @SerialName("upkeep") data object Upkeep : TurnStep
    @Serializable @SerialName("draw") data object Draw : TurnStep
    @Serializable @SerialName("precombat-main") data object PrecombatMain : TurnStep
    @Serializable @SerialName("beginning-of-combat") data object BeginningOfCombat : TurnStep
    @Serializable @SerialName("declare-attackers") data object DeclareAttackers : TurnStep
    @Serializable @SerialName("declare-blockers") data object DeclareBlockers : TurnStep
    @Serializable @SerialName("combat-damage") data object CombatDamage : TurnStep
    @Serializable @SerialName("end-of-combat") data object EndOfCombat : TurnStep
    @Serializable @SerialName("postcombat-main") data object PostcombatMain : TurnStep
    @Serializable @SerialName("end") data object End : TurnStep
    @Serializable @SerialName("cleanup") data object Cleanup : TurnStep
}

/** Counter kinds (CR 122). The ones the rules give meaning to are their own types; any other is [Named]. */
@Serializable
sealed interface CounterKind {
    /** A +X/+Y counter: +1/+1, -1/-1, +1/+0, -0/-1, … (CR 122.1a, 613.4c). */
    @Serializable @SerialName("pt") data class PowerToughness(val power: Int, val toughness: Int) : CounterKind
    /** A keyword counter: the object has that keyword while it has the counter (CR 122.1b, 613.1f). */
    @Serializable @SerialName("keyword") data class Keyword(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind,
    ) : CounterKind
    /** Prevents the next damage or destruction (CR 122.1c). */
    @Serializable @SerialName("shield") data object Shield : CounterKind
    /** Stops the next untap (CR 122.1d). */
    @Serializable @SerialName("stun") data object Stun : CounterKind
    /** Exiled instead of going to the graveyard (CR 122.1h). */
    @Serializable @SerialName("finality") data object Finality : CounterKind
    @Serializable @SerialName("rad") data object Rad : CounterKind
    @Serializable @SerialName("hone") data object Hone : CounterKind
    @Serializable @SerialName("time") data object Time : CounterKind
    /** Level counters of a leveler (CR 702.87). */
    @Serializable @SerialName("level") data object Level : CounterKind
    @Serializable @SerialName("loyalty") data object Loyalty : CounterKind
    @Serializable @SerialName("lore") data object Lore : CounterKind
    @Serializable @SerialName("defense") data object Defense : CounterKind
    @Serializable @SerialName("poison") data object Poison : CounterKind
    @Serializable @SerialName("energy") data object Energy : CounterKind
    /** Any other counter, without rules meaning of its own: "charge", "oil", … */
    @Serializable @SerialName("named") data class Named(val name: String) : CounterKind
}

/** States and designations an object can have (CR 110.5, 506.4, 701, 702). */
@Serializable
sealed interface Status {
    @Serializable @SerialName("tapped") data object Tapped : Status
    @Serializable @SerialName("face-down") data object FaceDown : Status
    @Serializable @SerialName("transformed") data object Transformed : Status
    @Serializable @SerialName("flipped") data object Flipped : Status
    @Serializable @SerialName("phased-out") data object PhasedOut : Status
    @Serializable @SerialName("attacking") data object Attacking : Status
    @Serializable @SerialName("blocking") data object Blocking : Status
    @Serializable @SerialName("blocked") data object Blocked : Status
    @Serializable @SerialName("unblocked") data object Unblocked : Status
    @Serializable @SerialName("goaded") data object Goaded : Status
    // reaudit cr 17
    /** Came under its controller's control since the beginning of that player's last upkeep, during their upkeep the one before it (echo,
     * CR 702.30a): it entered, was created or changed hands since then, whatever it was or could do at the time. */
    @Serializable @SerialName("came-under-control-since-last-upkeep") data object CameUnderControlSinceLastUpkeep : Status
    /** Has [mark] ("monstrous", "suspected"). */
    @Serializable @SerialName("marked") data class Marked(val mark: ObjectMark) : Status
}

/** A designation or marker on an object ([Effect.Mark]); tapping, turning face down and the like have their own effects. What the
 * rules say of each (where it lives, what it gives, when it clears, what it lets be cast) is in [MarkRules]. */
@Serializable
sealed interface ObjectMark {
    @Serializable @SerialName("monstrous") data object Monstrous : ObjectMark
    @Serializable @SerialName("renowned") data object Renowned : ObjectMark
    @Serializable @SerialName("suspected") data object Suspected : ObjectMark
    @Serializable @SerialName("saddled") data object Saddled : ObjectMark
    /** A solved Case (CR 720.3b). */
    @Serializable @SerialName("solved") data object Solved : ObjectMark
    /** "Left half unlocked" / "right half unlocked" (CR 709.5c): the unlocked designations of a permanent with a shared
     * type line (a Room). Given as it enters for the half cast (709.5d), by unlocking (709.5e, f), taken by locking
     * (709.5g); [Effect.UnlockDoor] and [Effect.LockDoor] set them, never [Effect.Mark]. A half without it is locked. */
    @Serializable @SerialName("unlocked") data class Unlocked(val door: Door) : ObjectMark
    /** A manifested permanent (CR 701.40a): face down because it was manifested, for as long as it stays face down; its
     * controller may turn it face up for its mana cost if it's a creature card (701.40b). Set by the engine as it
     * manifests. */
    @Serializable @SerialName("manifested") data object Manifested : ObjectMark
    // fra
    /** The prepared designation (CR 723.3a): only a permanent with a prepare spell ([Layout.Prepare]) can have it, and not
     * twice. As it gains it, its controller gets a copy of the prepare spell in exile that they may cast for as long as the
     * permanent stays prepared; casting it unprepares the permanent (723.3b, c). Set and removed with [Effect.Mark]
     * ("becomes prepared", "becomes unprepared"); "enters prepared" marks it as it enters. */
    @Serializable @SerialName("prepared") data object Prepared : ObjectMark
    // msh
    /** Harnessed (CR 701.64b): a permanent stays harnessed until it leaves the battlefield; its ∞ abilities work only then
     * ([AbilityLabel.Infinity], CR 702.186b). Set with [Effect.Mark] ("Harness [this permanent]", 701.64a). */
    @Serializable @SerialName("harnessed") data object Harnessed : ObjectMark
    // eoe
    /** A warped card in exile (CR 702.185b): exiled by the delayed triggered ability a warp ability created (its owner may cast
     * it after that turn, by that ability, not by this mark). Set with [Effect.Mark] on the exiled card. */
    @Serializable @SerialName("warped") data object Warped : ObjectMark
    /** A foretold card (CR 702.143a, c): exiled face down by its foretell special action; its owner may look at it and cast it
     * for a foretell cost it has after the turn it was foretold. Set by the engine as it foretells, or with [Effect.Mark] on a card in
     * exile (702.143d). */
    @Serializable @SerialName("foretold") data object Foretold : ObjectMark
    /** A plotted card (CR 702.170a, c): its owner may cast it from exile without paying its mana cost during their main phase
     * while the Stack is empty on any later turn (702.170d). Set by the plot special action, or with [Effect.Mark] on a card in exile
     * ("it becomes plotted"). */
    @Serializable @SerialName("plotted") data object Plotted : ObjectMark
    /** A cloaked permanent (CR 701.58a): face down as a 2/2 creature with ward {2} because it was cloaked; turned face up for
     * its mana cost if it's a creature card (701.58b). Set by the engine as it cloaks. */
    @Serializable @SerialName("cloaked") data object Cloaked : ObjectMark
    /** A Ring-bearer (CR 701.54a, b): the creature its controller chose as the Ring tempted them, until they choose another or
     * another player gains control of it. Not a copiable value. Set by the engine; "your Ring-bearer" is a creature you control
     * with it (701.54e). */
    @Serializable @SerialName("ring-bearer") data object RingBearer : ObjectMark
    // akh
    /** An embalmed token (CR 702.128b): created by a resolving embalm ability, which gives it this mark as it is created
     * ([Effect.CreateToken.marks]), so the replacements of its own entering see it (CR 614.12). Not a copiable value: a copy of an
     * embalmed token isn't embalmed. */
    @Serializable @SerialName("embalmed") data object Embalmed : ObjectMark
    /** Any other mark by name. */
    @Serializable @SerialName("named") data class Named(val name: String) : ObjectMark
}

/** A half of a permanent with a shared type line, a Room's door (CR 709.5, 709.5j): the left half is the card's first
 * face, the right half its second. */
@Serializable
sealed interface Door {
    /** The left half (face 0). */
    @Serializable @SerialName("left") data object Left : Door
    /** The right half (face 1). */
    @Serializable @SerialName("right") data object Right : Door
}

/** Player designations: the monarch (CR 726), the initiative (CR 727), the city's blessing (CR 702.131c), an enduring story
 * (CR 702.195b). */
@Serializable
sealed interface Designation {
    @Serializable @SerialName("monarch") data object Monarch : Designation
    @Serializable @SerialName("initiative") data object Initiative : Designation
    @Serializable @SerialName("citys-blessing") data object CitysBlessing : Designation
    // hob
    /** An enduring story, which storied gives for the rest of the game (CR 702.195a, b). */
    @Serializable @SerialName("enduring-story") data object EnduringStory : Designation
}

/** Comparisons used by filters and conditions. */
@Serializable
sealed interface Comparison {
    @Serializable @SerialName("eq") data object Equal : Comparison
    @Serializable @SerialName("ne") data object NotEqual : Comparison
    @Serializable @SerialName("lt") data object Less : Comparison
    @Serializable @SerialName("le") data object AtMost : Comparison
    @Serializable @SerialName("gt") data object Greater : Comparison
    @Serializable @SerialName("ge") data object AtLeast : Comparison
}
