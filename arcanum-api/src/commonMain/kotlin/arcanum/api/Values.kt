package arcanum.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A number worked out when used (CR 107): fixed, announced (X), counted, or read from the game. */
@Serializable
sealed interface Value {
    @Serializable @SerialName("fixed") data class Fixed(val value: Int) : Value
    /** A value announced when cast or activated ([Instructions.announced]), usually "X". */
    @Serializable @SerialName("announced") data class Announced(val name: String) : Value
    /** A number named by an earlier step of this resolution (the amount a damage or life effect actually dealt, gained
     * or lost, the number chosen, an X found once: [Step.BindValue]). Card memory is [Remembered]. */
    @Serializable @SerialName("bound") data class Bound(val name: String) : Value
    @Serializable @SerialName("remembered") data class Remembered(val key: String) : Value
    /** The value of X chosen when [of] was cast, for any of its costs (mana, kicker, flashback, …): read by the
     * permanent's enters triggers and replacements and by the spell's own static abilities (CR 107.3a, 107.3m). Inside
     * the spell's instructions, X is [Announced]. */
    @Serializable @SerialName("cast-x") data class CastX(val of: Objects) : Value
    /** Spells cast this turn before [of] (storm, CR 702.40a); spells cast in response to the storm trigger don't count. */
    @Serializable @SerialName("spells-cast-before") data class SpellsCastBefore(
        val of: Objects,
        // fdn
        /** Only spells matching this, as they were cast, and cast by a [caster] player ("each other instant and sorcery spell you've
         * cast before it this turn"). */
        val spells: ObjectFilter? = null, val caster: PlayerFilter? = null,
    ) : Value
    /** How many modes were chosen for the spell or ability (escalate counts those beyond the first, CR 702.120a). */
    @Serializable @SerialName("modes-chosen") data object ModesChosen : Value
    // otj
    /** How many times a mode was chosen for the spell [of] ("the number of times you chose a mode for that spell" in a cast trigger;
     * a mode chosen more than once counts each time, CR 700.2); 0 when it isn't a spell on the Stack. */
    @Serializable @SerialName("modes-chosen-for") data class ModesChosenFor(val of: Objects) : Value
    /** The amount the triggering or replaced event was about ("that much damage", "that much life"); in a batch
     * trigger, the batch's total. */
    @Serializable @SerialName("event-amount") data object EventAmount : Value

    @Serializable @SerialName("count") data class Count(val objects: Objects) : Value
    @Serializable @SerialName("count-players") data class CountPlayers(val players: Players) : Value
    /** How many distinct values of [quality] [objects] have ("the number of colours among permanents you control"). */
    @Serializable @SerialName("count-distinct") data class CountDistinct(val objects: Objects, val quality: SharedQuality) : Value
    // cr 40
    /** How many of [objects] there are that all differ in [quality], the most possible ("ten or more Gates with different names", "the number of
     * differently named lands you control"): objects, where [CountDistinct] counts values. One object with two names is one of them, and one without a
     * name none (CR 201.2b). */
    @Serializable @SerialName("count-differing") data class CountDiffering(val objects: Objects, val quality: SharedQuality) : Value
    /** A number read from [objects]: [property] of one object ("its power"), or of a group combined as [how] says
     * ("the greatest power among creatures you control", "their total power"). An empty group gives 0;
     * a [Condition.Compare] with a number of one object ([Combine.Single]) that doesn't exist is false. */
    @Serializable @SerialName("of") data class Of(val property: NumericProperty, val objects: Objects, val how: Combine) : Value
    @Serializable @SerialName("player-counters") data class PlayerCounters(val players: Players, val kind: CounterKind) : Value
    // m19
    /** The number of counters of every kind [players] have together ("Target opponent loses all counters", CR 122.1). */
    @Serializable @SerialName("all-player-counters") data class AllPlayerCounters(val players: Players) : Value
    @Serializable @SerialName("life") data class LifeOf(val players: Players) : Value
    @Serializable @SerialName("hand-size") data class HandSize(val players: Players) : Value
    /** Devotion to [colors] (CR 700.5). */
    @Serializable @SerialName("devotion") data class Devotion(val colors: List<Color>, val players: Players) : Value
    // thb chunk 07a
    /** Devotion to the colours [colors] stand for as the value is read ("your devotion to that color" after "Choose a color.", CR 700.5). */
    @Serializable @SerialName("devotion-to") data class DevotionTo(val colors: List<ColorRef>, val players: Players) : Value
    /** How many times [event] happened this turn ("the number of creatures that died this turn"). */
    @Serializable @SerialName("events-this-turn") data class EventsThisTurn(val event: EventPattern, val measure: Measure) : Value
    /** [players]'s starting life total (CR 103.4). */
    @Serializable @SerialName("starting-life") data class StartingLife(val players: Players) : Value
    /** Mana spent to cast [of] (this object, or "that spell" in a cast trigger): all of it, only mana of [color]
     * ("if at least three white mana was spent"), or the number of colours ([distinctColors]). A permanent keeps this
     * from the spell it was (CR 400.7d). snc: [of] = [Objects.ThisAbility] is the mana spent to activate this ability (CR 602.2b). */
    @Serializable @SerialName("mana-spent") data class ManaSpent(
        val color: Color? = null, val distinctColors: Boolean = false, val of: Objects,
        // hob
        /** Only mana produced by a source matching this ("if mana from a Treasure was spent to cast it", CR 106.3). */
        val source: ObjectFilter? = null,
        // mh3
        /** Only colorless mana ("if {C} was spent to cast it"; colorless is a type of mana, not a colour, CR 106.1b). */
        val colorless: Boolean = false,
        // khm chunk 08
        /** Only mana of a colour [colorsOf] has ("if {S} of any of that spell's colors was spent to cast it", CR 105.2, 106.3). */
        val colorsOf: Objects? = null,
    ) : Value
    /** How many times [keyword]'s optional cost was paid for [of] ("for each time it was kicked", CR 702.33d–f). */
    @Serializable @SerialName("times-paid") data class TimesPaid(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind, val of: Objects,
    ) : Value
    /** How many times this ability has been activated ([resolved] false) or has resolved this turn ("If this ability has
     * been activated four or more times this turn"). */
    /** Counted including the current activation or resolution ("if this is the second time this ability has resolved
     * this turn": `AbilityUsesThisTurn(resolved = true)` equals 2). */
    @Serializable @SerialName("ability-uses") data class AbilityUsesThisTurn(val resolved: Boolean = false) : Value
    /** The damage over lethal in a damage effect bound as [name] ("excess damage", CR 120.4a); [Bound] reads the whole
     * amount dealt. */
    @Serializable @SerialName("excess") data class Excess(val name: String) : Value
    /** In an effect on the targets of a slot with [TargetSlot.divided]: each target's share, chosen when the spell
     * or ability was put on the Stack ("3 damage divided as you choose", CR 601.2d). */
    @Serializable @SerialName("divided-share") data object DividedShare : Value

    // gtc chunk 05
    /** The greatest of [value] for each of [players], read with [Players.Tested] as that player ("the greatest number of cards
     * a player discarded this way"); 0 when there are none. */
    @Serializable @SerialName("greatest-for") data class GreatestFor(val players: Players, val value: Value) : Value
    // vcube chunk 03
    /** The least of [value] for each of [players], read with [Players.Tested] as that player ("the number of lands controlled by the
     * player who controls the fewest"); 0 when there are none. */
    @Serializable @SerialName("least-for") data class LeastFor(val players: Players, val value: Value) : Value

    @Serializable @SerialName("sum") data class Sum(val parts: List<Value>) : Value
    @Serializable @SerialName("difference") data class Difference(val from: Value, val minus: Value) : Value
    @Serializable @SerialName("times") data class Times(val value: Value, val factor: Int) : Value
    @Serializable @SerialName("half") data class Half(val value: Value, val roundUp: Boolean) : Value
    @Serializable @SerialName("max") data class Max(val parts: List<Value>) : Value
    // rtr chunk 09
    /** How many of [colors] [objects] has, each colour counted once ("1 life for each of the chosen colors it is", CR 105.2);
     * a [ColorRef] that stands for several colours (a [Choice.Colors]) counts each of them. */
    @Serializable @SerialName("shared-colors") data class SharedColors(val objects: Objects, val colors: List<ColorRef>) : Value
    @Serializable @SerialName("min") data class Min(val parts: List<Value>) : Value
    // fra
    /** How many whole times [divisor] fits in [value] ("for every seven cards in your graveyard": the count divided by
     * seven, rounded down). */
    @Serializable @SerialName("quotient") data class Quotient(
        val value: Value, val divisor: Int,
        // xln
        /** Rounded up instead ("loses a third of their life, rounded up": the life total divided by three, rounded up, CR 107.1a). */
        val roundUp: Boolean = false,
    ) : Value
    // m12
    /** [value] divided by another value [by], rounded down ("X damage divided evenly, rounded down, among any number of targets": X divided by
     * how many targets there are, CR 107.1a); 0 when [by] is 0 or less. [Quotient] divides by a number the card names. */
    @Serializable @SerialName("divided-by") data class DividedBy(val value: Value, val by: Value) : Value
    // sos
    /** [base] raised to the power [exponent] ("draws 2ˣ cards": 2⁰ = 1); a negative exponent counts as 0. */
    @Serializable @SerialName("exponential") data class Exponential(val base: Int, val exponent: Value) : Value
    // spm
    /** How many turns [players] (one player) has had this game, the current turn included ("during your first, second, or third
     * turns of the game": at most 3 during your turn). */
    @Serializable @SerialName("turns-taken") data class TurnsTaken(val players: Players) : Value
    // trk
    /** How many spells [players] have cast this game, each counted as its casting finishes (CR 601.2i), copies not (CR 707.10):
     * "if this spell is the first spell you've cast this game" is [Condition.AsCast] of this being 1. akh: [named], only spells with that
     * name as they were cast ("you've cast another spell named Approach of the Second Sun this game", CR 201.2). */
    @Serializable @SerialName("spells-cast-this-game") data class SpellsCastThisGame(
        val players: Players,
        // akh
        val named: String? = null,
    ) : Value
    // iko
    /** How many times [players] have cycled a card named [named] this game, each cycle counted as the card is discarded to pay the cost
     * of a cycling or typecycling ability (CR 702.29c, 702.29f): "If you've cycled a card named Yidaro four or more times this game". */
    @Serializable @SerialName("cycled-this-game") data class CycledThisGame(val players: Players, val named: String) : Value
    // neo
    /** [value] as this spell's casting finished (CR 601.2i): "for each modified creature you controlled as you cast this spell". It stays
     * fixed whatever happens later; a copy wasn't cast (CR 707.10), so for one it is 0. */
    @Serializable @SerialName("value-as-cast") data class AsCast(val value: Value) : Value
    // eld chunk 04b
    /** [value] as the continuous effect holding it is created by a resolving spell or ability, then fixed (CR 608.2h, 611.2c), while the rest
     * of the effect is read as the game goes on ("You can cast only one more spell this turn": spells cast after it resolves are counted
     * against the number cast as it resolved). Read outside such an effect, it is [value] now. */
    @Serializable @SerialName("value-as-resolved") data class AsResolved(val value: Value) : Value
    // tla
    /** The amount of unspent mana in the mana pools of [players] ("as long as you have six or more unspent mana", CR 106.4). */
    @Serializable @SerialName("mana-in-pool") data class ManaInPool(val players: Players) : Value
    /** The most of [objects] that share one value of [quality] ("the greatest number of creatures you control that have a creature type in
     * common"; a changeling shares every creature type). */
    /** How many times the Ring has tempted [players] this game (CR 701.54c). */
    @Serializable @SerialName("ring-temptations") data class RingTemptations(val players: Players) : Value
    /** How many dungeons [players] have completed this game (CR 309.7: "if you've completed a dungeon"). afr: [named], only completed
     * dungeons with that name ("if you haven't completed Tomb of Annihilation"); [differentlyNamed], each name once ("for each differently
     * named dungeon you've completed", CR 201.2). */
    @Serializable @SerialName("dungeons-completed") data class DungeonsCompleted(
        val players: Players, val named: String? = null, val differentlyNamed: Boolean = false,
    ) : Value
    /** The total power of the creatures [players] attacked with this combat, each with its power as it became an attacking creature when
     * attackers were declared (CR 508.1k); one since removed from combat or gone still counts with that power, and one put onto the
     * battlefield attacking was never declared and doesn't count (CR 508.4). 0 before attackers are declared. afr pack tactics: "if you
     * attacked with creatures with total power 6 or greater this combat". */
    @Serializable @SerialName("declared-attackers-power") data class DeclaredAttackersPower(val players: Players) : Value
    /** In a triggered ability of a die roll, the highest result among the dice the triggering event rolled, after the roll's modifiers
     * (CR 706.2): afr "If any of those results was 10 or higher" is "the highest is 10 or more"; 0 for an event that rolled no dice. */
    @Serializable @SerialName("highest-event-roll") data object HighestEventRoll : Value
    @Serializable @SerialName("most-sharing") data class MostSharing(val objects: Objects, val quality: SharedQuality) : Value
    // dft
    /** The speed of [players] (one player): 0 for a player with no speed (CR 702.179f; "where X is your speed"). */
    @Serializable @SerialName("speed") data class Speed(val players: Players) : Value
    /** In a triggered ability, the X announced for the ability whose cost the triggering event paid ("Cycling {X}{2}{W}" … "When you cycle
     * this card, create X tokens": the X of that cycling, CR 107.3a, 702.29c); 0 when there was none. */
    @Serializable @SerialName("event-x") data object EventX : Value
    // mh2
    /** How many of the coin flips named [name] ([Effect.FlipCoin.bind]) its player won ("For each flip you win, draw a card", CR 705.2). */
    @Serializable @SerialName("flips-won") data class FlipsWon(val name: String) : Value
    /** How many of the coin flips named [name] its player lost ("For each flip you lose, …", CR 705.2). */
    @Serializable @SerialName("flips-lost") data class FlipsLost(val name: String) : Value
    // woe
    /** [then] while [condition] holds, else [otherwise] ("This ability costs {1} less to activate during your turn": {1} less once
     * during your turn, CR 601.2f). */
    @Serializable @SerialName("if") data class If(val condition: Condition, val then: Value, val otherwise: Value = Fixed(0)) : Value
    // neo
    /** How many targets the spell or ability [of] has (CR 115.1): every target it was given, an object or player chosen for several
     * instances of the word "target" counted once for each ("Spells you cast cost {1} less to cast for each target": read as the cost is
     * determined, after the targets are chosen, CR 601.2c, 601.2f); 0 when it isn't on the Stack. */
    @Serializable @SerialName("targets-of") data class TargetsOf(val of: Objects) : Value
    // znr
    /** The number of creatures in the party of [players] (one player; several: the sum): up to one each of Cleric, Rogue, Warrior and Wizard
     * creatures that player controls, a creature of several of those types counted for only one, the way that gives the highest number, 0 to 4
     * (CR 700.8, 700.8a-b). "If you have a full party" is this being 4 (CR 700.8c). */
    @Serializable @SerialName("party-size") data class PartySize(val players: Players) : Value
}

/**
 * What a "this turn" count counts ([Value.EventsThisTurn], [Condition.HappenedThisTurn]): events (a board wipe is
 * one), objects (it is five creatures that died; each object once, a creature that attacked twice is one), or the amounts the events carried
 * (life gained, damage dealt).
 * Each tagged event (D33) is one event: one draw, one zone change of several objects at once, one damage event.
 */
@Serializable
sealed interface Measure {
    @Serializable @SerialName("events") data object Events : Measure
    @Serializable @SerialName("objects") data object Objects : Measure
    @Serializable @SerialName("amount") data object Amount : Measure
    // tmt
    /** The number of different [quality] values among the events' objects, each as it was in its event ("for each card type
     * among spells you've cast this turn": the types of the spells as they were cast). */
    @Serializable @SerialName("distinct") data class Distinct(val quality: SharedQuality) : Measure
    // mkm
    /** The number of different sources of the events ("three or more sources you controlled dealt damage this turn": a source that dealt
     * damage several times counts once, CR 120.1, 609.7). */
    @Serializable @SerialName("sources") data object Sources : Measure
}

/** A number an object has (part of its properties). */
@Serializable
sealed interface NumericProperty {
    @Serializable @SerialName("power") data object Power : NumericProperty
    @Serializable @SerialName("toughness") data object Toughness : NumericProperty
    @Serializable @SerialName("mana-value") data object ManaValue : NumericProperty
    @Serializable @SerialName("loyalty") data object Loyalty : NumericProperty
    /** Counters of [kind], or of every kind ("the number of counters on it") when null. */
    @Serializable @SerialName("counters") data class Counters(val kind: CounterKind?) : NumericProperty
    /** How many of its halves are unlocked (CR 709.5c): 0–2 for a Room, 0 for other objects ("the number of unlocked
     * doors among Rooms you control" is their total). */
    @Serializable @SerialName("unlocked-doors") data object UnlockedDoors : NumericProperty
    // msh
    /** The number of [color] mana symbols in its mana cost, hybrid symbols of that colour included (CR 107.4, 202.1: "a spell
     * with one or more blue mana symbols in its mana cost"). */
    @Serializable @SerialName("mana-symbols") data class ManaSymbols(val color: Color) : NumericProperty
    // mom
    /** The number of coloured mana symbols in its mana cost, each hybrid or Phyrexian symbol of a colour counted once (CR 107.4, 202.1:
     * "if it has three or more colored mana symbols in its mana cost"). */
    @Serializable @SerialName("colored-mana-symbols") data object ColoredManaSymbols : NumericProperty
    // tla
    /** How many creature types it has ("for each of its creature types"; a changeling has every one, CR 702.73a). */
    @Serializable @SerialName("creature-types") data object CreatureTypes : NumericProperty
    // eoe
    /** The number of charge counters it stations a permanent with (CR 702.184a): its power, or its toughness while it has
     * [Mechanic.StationsWithToughness] (CR 702.184c). */
    @Serializable @SerialName("stationing") data object Stationing : NumericProperty
    // dft
    /** What it counts for as it is tapped to pay the cost of a [keyword] ability, crew (CR 702.122a) or saddle (702.171a): its power, or
     * its toughness while it has [Mechanic.UsesToughnessFor] that keyword, plus the amounts of its [Mechanic.PowerGreaterFor] that keyword
     * ("crews Vehicles as though its power were 2 greater"). The crew and saddle expansions total it. */
    @Serializable @SerialName("power-for") data class PowerFor(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind,
    ) : NumericProperty
    // one
    /** The total of the amounts of its [keyword] abilities ("its total toxic value": the sum of its toxic N, CR 702.164c); 0 without one. */
    @Serializable @SerialName("keyword-total") data class KeywordTotal(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind,
    ) : NumericProperty
    // lci
    /** Its base power (CR 208.4b): its power after characteristic-defining abilities and effects that set power (layers 7a and
     * 7b), ignoring effects and counters that only modify it ("power greater than that creature's base power"). */
    @Serializable @SerialName("base-power") data object BasePower : NumericProperty
    // iko
    /** The number of times it has mutated (CR 702.140c-d): how many mutating creature spells have merged with it ("where X is the number
     * of times this creature has mutated"); 0 for an object that isn't merged. The count isn't copiable: a copy of a merged permanent has
     * mutated 0 times (CR 707.2). */
    @Serializable @SerialName("times-mutated") data object TimesMutated : NumericProperty
}

/** How [Value.Of] turns the objects' numbers into one. */
@Serializable
sealed interface Combine {
    /** Exactly one object ("its power"); a reference that finds several is a definition error. */
    @Serializable @SerialName("single") data object Single : Combine
    @Serializable @SerialName("total") data object Total : Combine
    @Serializable @SerialName("greatest") data object Greatest : Combine
    @Serializable @SerialName("least") data object Least : Combine
}

/** A yes/no test worked out when used. */
@Serializable
sealed interface Condition {
    @Serializable @SerialName("and") data class And(val all: List<Condition>) : Condition
    @Serializable @SerialName("or") data class Or(val any: List<Condition>) : Condition
    @Serializable @SerialName("not") data class Not(val condition: Condition) : Condition
    @Serializable @SerialName("compare") data class Compare(val left: Value, val comparison: Comparison, val right: Value) : Condition
    /** At least [atLeast] objects match ("if you control an artifact"). */
    /** At least [atLeast] objects match ("if you control three or more artifacts"); not written as a count compared
     * with a fixed number. */
    @Serializable @SerialName("exists") data class Exists(val filter: ObjectFilter, val atLeast: Int) : Condition
    /** Every one of [players] matches [filter]. */
    @Serializable @SerialName("player-is") data class PlayerMatches(val players: Players, val filter: PlayerFilter) : Condition
    /** At least [atLeast] players match [filter] ("if an opponent controls four or more lands": players who are an
     * opponent and [PlayerFilter.Where] that player controls four or more lands; every player = none fails). */
    @Serializable @SerialName("player-exists") data class PlayerExists(val filter: PlayerFilter, val atLeast: Int) : Condition
    /** Every one of [objects] matches [filter]; false when there are none ("if an artifact was destroyed this way"). */
    @Serializable @SerialName("object-is") data class ObjectMatches(val objects: Objects, val filter: ObjectFilter) : Condition
    @Serializable @SerialName("your-turn") data object YourTurn : Condition
    @Serializable @SerialName("step") data class StepIs(val step: TurnStep) : Condition
    /** "If you do": the [Step.Pay] named [name] was paid: the player chose to pay it, or began a mandatory payment,
     * whatever events then happened (CR 118.12). Also "if they accepted" for a [Step.May] named [name]. "… this way"
     * checks the effect's own binding instead ("if a creature died this way": at least one object bound). */
    @Serializable @SerialName("did") data class Did(val name: String) : Condition
    /** "If you can't": the mandatory [Step.Pay] named [name] couldn't be paid (CR 118.12). */
    @Serializable @SerialName("could-not") data class CouldNot(val name: String) : Condition
    /** The coin flip named [name] was won. */
    @Serializable @SerialName("won-flip") data class WonFlip(val name: String) : Condition
    /** An optional, additional or alternative cost of [keyword] was paid when casting [of] ("if it was kicked", "if
     * its evoke cost was paid", "if it escaped", "if that spell was kicked"; CR 607.2i). [keyword] null: the spell's own
     * additional cost written without a keyword ("if this spell's additional cost was paid"). */
    @Serializable @SerialName("paid") data class Paid(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind? = null,
        val times: Int,
        /** Which of the keyword's costs ("kicked with its {1}{G} kicker", CR 702.33f): index into [Keyword.Kicker.costs]. */
        val costIndex: Int? = null,
        val of: Objects,
        // stx chunk 03
        /** The cost was [of]'s alternative cost: with [keyword] null, one without a keyword ("If the {2}{U} cost was paid" after "You may
         * pay {2}{U} rather than pay this spell's mana cost", CR 118.9, 607.2i), never its additional cost. */
        val alternative: Boolean = false,
    ) : Condition
    // woe
    /** [condition] held as this spell was cast, checked as its casting finished (CR 601.2i): "if you controlled a Faerie as
     * you cast this spell"; addendum, "if you cast this spell during your main phase" (CR 207.2c, 505.1). The answer stays
     * fixed whatever happens later; a copy wasn't cast, so it doesn't hold for one (CR 707.10). */
    @Serializable @SerialName("as-cast") data class AsCast(val condition: Condition) : Condition
    /** [of] was cast from [zone], or cast at all (null): "if it was cast", "if this spell was cast from a graveyard", also about
     * another object. xln fixes: [by], the player who cast it (CR 601.2a), is such a player ("if you cast it"; null: whoever did);
     * [owner], its owner, whose hand, graveyard or library it was cast from (a card there is in its owner's, CR 400.3), is such a
     * player ("from your hand"; null: anyone's). "If you cast it from your hand" sets both: it doesn't hold when an opponent cast
     * it, even if it entered under your control, nor when you cast it from an opponent's hand. */
    @Serializable @SerialName("cast-from") data class CastFrom(
        val zone: Zone?,
        val of: Objects,
        val by: PlayerFilter? = null,
        val owner: PlayerFilter? = null,
    ) : Condition
    /** [of] was cast at a time a sorcery couldn't have been cast (CR 307.1: not in a main phase of its caster's turn with an
     * empty Stack while they had priority, so also cast while something resolved): "If you cast it any time a sorcery
     * couldn't have been cast, …". A permanent keeps it from the spell it was (CR 400.7d). */
    @Serializable @SerialName("cast-outside-sorcery-timing") data class CastOutsideSorceryTiming(val of: Objects) : Condition
    /** [event] happened this turn, at least [atLeast] times by [measure] ("if a creature died this turn", "if you gained
     * 3 or more life this turn"). */
    @Serializable @SerialName("this-turn") data class HappenedThisTurn(
        val event: EventPattern, val atLeast: Int, val measure: Measure,
    ) : Condition
    // fra
    /** [event] happened during the previous turn, at least [atLeast] times by [measure] ("if an opponent was dealt noncombat
     * damage last turn"). */
    @Serializable @SerialName("last-turn") data class HappenedLastTurn(
        val event: EventPattern, val atLeast: Int, val measure: Measure,
    ) : Condition
    // ori
    /** [event] happened during the current combat phase, since its beginning of combat step began (CR 506.1), at least [atLeast] times by
     * [measure] ("if at least two other creatures attacked this combat" counts the creatures declared as attackers, [Measure.Objects] of
     * [EventPattern.Attack], those since gone too, CR 508.1k). Never outside a combat phase. */
    @Serializable @SerialName("this-combat") data class HappenedThisCombat(
        val event: EventPattern, val atLeast: Int, val measure: Measure,
    ) : Condition
    // mom
    /** [event] happened since your most recent turn before this one ended (every turn after it, this one included, CR 500.1), at least
     * [atLeast] times by [measure] ("if you haven't been dealt combat damage since your last turn" is its [Condition.Not]); since the game
     * began when you haven't had such a turn. With three or more players this spans several turns. */
    @Serializable @SerialName("since-your-last-turn") data class HappenedSinceYourLastTurn(
        val event: EventPattern, val atLeast: Int, val measure: Measure,
    ) : Condition
    /** The objects named [name] by an effect are not empty ("if a creature died this way"). */
    @Serializable @SerialName("non-empty") data class NonEmpty(val name: String) : Condition
    /** Your speed is 4, the most it can be (max speed, CR 702.178). */
    @Serializable @SerialName("max-speed") data object MaxSpeed : Condition
    /** This card is the companion its owner revealed before the game (CR 702.139a). */
    @Serializable @SerialName("revealed-companion") data object RevealedCompanion : Condition
    /** The option [option] was chosen in the [Step.Choose] named [name]. */
    @Serializable @SerialName("chose") data class Chose(val name: String, val option: String) : Condition
    /** The mode at [index] (from 0) of the resolving spell or ability was chosen. */
    @Serializable @SerialName("mode-chosen") data class ModeChosen(val index: Int) : Condition
    /** The targets in [slots] are all still legal ("If both targets are still legal", CR 608.2b). */
    @Serializable @SerialName("targets-legal") data class TargetsLegal(val slots: List<String>) : Condition
    /** The [Effect.Search] named [name] searched [zone] ("If you search your library this way, shuffle"). */
    @Serializable @SerialName("searched") data class Searched(val name: String, val zone: Zone) : Condition
    /** The source's level, a designation any permanent can have, 1 without one (CR 717.2b, d), is [level] or higher: a Class's bars (CR
     * 717.2a). A leveler's symbols count [CounterKind.Level] counters instead ([ObjectFilter.HasCounter], CR 711.2, 717.4). */
    @Serializable @SerialName("class-level") data class ClassLevelAtLeast(val level: Int) : Condition
    /** [value] is a prime number ("you control a prime number of lands"). */
    @Serializable @SerialName("prime") data class Prime(val value: Value) : Condition
    // hob
    /** [value] is odd (zero is even): "a spell with mana value of the chosen quality" after "choose odd or even". */
    @Serializable @SerialName("odd") data class Odd(val value: Value) : Condition
    /** The option [option] was chosen in a choice kept as card memory under [key] ("As this creature enters, choose odd or
     * even", CR 607.2a); [Chose] reads a choice of the same resolution. */
    @Serializable @SerialName("remembered-option") data class RememberedOption(val key: String, val option: String) : Condition
    @Serializable @SerialName("day") data object IsDay : Condition
    @Serializable @SerialName("night") data object IsNight : Condition
    // sos
    /** A spell with [of]'s name controlled by a player matching [controller] has resolved earlier this game (paradigm: "if this is the
     * first time a spell you control with this spell's name has resolved this game" is its negation, CR 702.192a). */
    @Serializable @SerialName("resolved-earlier-this-game") data class ResolvedEarlierThisGame(val of: Objects, val controller: PlayerFilter) : Condition
    // trk
    /** A player matching [players] has begun an extra turn earlier this game, the current turn included (CR 500.7; "if you … haven't begun
     * an extra turn this game" is its negation). */
    @Serializable @SerialName("begun-extra-turn-this-game") data class BegunExtraTurnThisGame(val players: PlayerFilter) : Condition
    // ths
    /** The current turn is an extra turn, whoever takes it and whatever gave it ("can't attack during extra turns", CR 500.7). */
    @Serializable @SerialName("extra-turn") data object ExtraTurn : Condition
}

/** How long a continuous effect created by a resolving spell or ability lasts (CR 611.2). */
@Serializable
sealed interface Duration {
    @Serializable @SerialName("end-of-turn") data object EndOfTurn : Duration
    @Serializable @SerialName("end-of-combat") data object EndOfCombat : Duration
    /** "until your next turn": ends as your next turn begins. Not written as [UntilStep]. */
    @Serializable @SerialName("your-next-turn") data object UntilYourNextTurn : Duration
    /** Through the next [step] of [whose] turn, ending when that step ends ("doesn't untap during its controller's next
     * untap step"). */
    @Serializable @SerialName("through-next-step") data class ThroughNextStep(val step: TurnStep, val whose: Players) : Duration
    /** "until the end of your next turn" */
    @Serializable @SerialName("end-of-your-next-turn") data object UntilEndOfYourNextTurn : Duration
    /** "until your next upkeep", "until the beginning of the next end step" */
    @Serializable @SerialName("until-step") data class UntilStep(val step: TurnStep, val whose: PlayerFilter) : Duration
    /** "for as long as …" ("for as long as you control ~", "for as long as ~ remains tapped"). */
    @Serializable @SerialName("as-long-as") data class AsLongAs(val condition: Condition) : Duration
    /** "until ~ leaves the battlefield" (CR 610.3). */
    @Serializable @SerialName("until-leaves") data class UntilLeaves(val objects: Objects) : Duration
    /** No end ("gains control of target creature"). */
    @Serializable @SerialName("indefinitely") data object Indefinitely : Duration
    // fra
    /** "until this card is cast from exile": while the card stays where it is and while it is being cast, ending as it
     * becomes cast (CR 601.2i), so mana it helps make can pay for it. */
    @Serializable @SerialName("until-cast") data class UntilCast(val objects: Objects) : Duration
    // sos
    /** "until the end of their next turn": ends as the next turn of [players] (one player) ends; about you it is
     * [UntilEndOfYourNextTurn]. Fixed as the effect is created (CR 611.2c). */
    @Serializable @SerialName("end-of-next-turn-of") data class UntilEndOfNextTurnOf(val players: Players) : Duration
    // vow
    /** "During that turn, …" after taking an extra turn: applies only during the extra turn named [turn] ([Effect.ExtraTurn.mark]) and
     * ends as that turn ends (CR 500.7, 611.2a). */
    @Serializable @SerialName("during-turn") data class DuringTurn(val turn: String) : Duration
    // znr
    /** "During that combat phase": applies only during the additional phase named [phase] ([Effect.ExtraCombat.mark]) and ends with
     * the turn (CR 500.8, 611.2a). */
    @Serializable @SerialName("during-phase") data class DuringPhase(val phase: String) : Duration
    // reaudit
    /** "During your next turn, …": applies only during the first turn of [players] (one player, "you") that begins after the effect is
     * created, and ends as that turn ends (CR 611.2a). The effect exists from the start, so nothing triggers or uses the Stack to begin
     * it (no "at"/"when", CR 603.7). */
    @Serializable @SerialName("during-next-turn-of") data class DuringNextTurnOf(val players: Players) : Duration
}
