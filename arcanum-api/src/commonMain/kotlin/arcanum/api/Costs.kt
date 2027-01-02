package arcanum.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A cost (CR 118): its parts are paid together, in any order the player chooses, except that random parts and moving
 * cards from a library to a public zone are paid last (CR 601.2h). It can't be paid in part. */
@Serializable
data class Cost(
    val parts: List<CostPart>,
    /**
     * Where each of [parts] sits in the printed text holding this cost, by index: a part's phrase ("{2}", "{T}", "Pay 2
     * life"; for a part that chooses objects the objects' phrase: "a creature" in "Sacrifice a creature", "two cards" in
     * "Discard two cards"). The text is [Ability.Activated.text] for an activated ability's cost, [Ability.Static.text] for
     * an additional or alternative cost a static ability states, and the keyword's printed line without its reminder text
     * for a keyword's cost ("Equip—Sacrifice a creature."; the keyword's expansion keeps the cost and its spans). For hosts
     * that show which part a choice is for and what was chosen for it. Empty when not known (a cost written by hand or made
     * by an effect or the engine, a wording whose phrases the parser couldn't pair with its parts). It has no rules meaning.
     */
    val spans: List<TextSpan> = emptyList(),
) {
    /** Where part [index] sits in its printed text ([spans]), or null when not known. */
    fun span(index: Int): TextSpan? = spans.getOrNull(index)

    companion object {
        fun mana(cost: ManaCost) = Cost(listOf(CostPart.Mana(cost)))
    }
}

/**
 * A change to what a spell or ability costs (CR 601.2f): [mana] more or less, [times] times ("costs {1} less to cast
 * for each artifact you control": `Less({1}, number of artifacts)`; "costs {W}{B} less": `Less({W}{B}, 1)`). The
 * engine applies the symbols by CR 118.7: generic reductions reduce only generic mana (118.7a), coloured or colourless
 * ones the cost doesn't need reduce generic mana (118.7b–d), hybrid halves are chosen as it applies (118.7e).
 */
@Serializable
sealed interface CostChange {
    val mana: ManaCost
    val times: Value

    /** An increase ("costs {1} more"). */
    @Serializable @SerialName("more") data class More(override val mana: ManaCost, override val times: Value) : CostChange
    /** A reduction ("costs {2} less", "{W}{B} less"); the cost's mana component can't go below {0} (CR 118.7). */
    @Serializable @SerialName("less") data class Less(override val mana: ManaCost, override val times: Value) : CostChange
}

/** One part of a cost. Parts that use objects name them for the effect ("the sacrificed creature's power"): [bind]
 * when they stay where they are (tap, reveal), `preBind`/`postBind` when they move (as in [Effect]). */
@Serializable
sealed interface CostPart {
    /** [cost], paid [times] times when given ("{1} for each creature"); [x] sets the value of {X} in it when the text
     * defines it ("pays {X}, where X is …"). */
    @Serializable @SerialName("mana") data class Mana(
        val cost: ManaCost, val times: Value? = null, val x: Value? = null,
        // mid chunk 10
        /** "Pay [cost] any number of times" as a spell or ability resolves: the payer chooses how many times as it is paid, from 0 up
         * to as many times as they can pay it, and that number is bound to this name ("When you pay this cost one or more times, put
         * that many …", CR 603.12a, 118.3). [times] isn't used with it. */
        val timesChosenAs: String? = null,
        // mh1 chunk 06a
        /** "Spend only black mana on X" ("black and/or red"): each mana paid for its {X} must be of one of these colours (CR 107.3, 601.2h);
         * null: any mana. A spell says it with [Mechanic.XPaidWith]. */
        val xColors: List<Color>? = null,
    ) : CostPart
    /** "Pay its mana cost" / a cost "equal to its mana cost" (the object's own mana cost). */
    @Serializable @SerialName("its-mana-cost") data object ItsManaCost : CostPart
    // isd
    /** "Pay its mana cost" where "it" is [objects], an object another part of the same cost chooses ("Exile a creature card from
     * your graveyard and pay its mana cost"): the mana cost of each of them, known once those choices are made (CR 601.2b, 601.2f);
     * an {X} in it is 0 (CR 107.3h). As a cost paid on resolution (CR 118.12), [objects] is what an earlier instruction named ("sacrifice
     * it unless you pay its mana cost" of a creature just put onto the battlefield).
     * vcube chunk 03: [less]: that cost "reduced by {2}", a cost reduction (CR 118.7); null: not reduced. */
    @Serializable @SerialName("mana-cost-of") data class ManaCostOf(val objects: Objects, val less: ManaCost? = null) : CostPart
    /** "Its mana cost reduced by [less]" (the object's own mana cost, [less] taken off as a cost reduction, CR 118.7; a foretell cost an
     * effect gives, CR 702.143d: "Its foretell cost is its mana cost reduced by {2}"). */
    @Serializable @SerialName("its-mana-cost-less") data class ItsManaCostLess(val less: ManaCost) : CostPart
    /** {T}: tap this permanent (CR 107.5). */
    @Serializable @SerialName("tap") data object TapSelf : CostPart
    /** {Q}: untap this permanent (CR 107.6). */
    @Serializable @SerialName("untap") data object UntapSelf : CostPart
    /** Tap untapped objects you control: [what] chooses them (crew: any number with total power N or more, through
     * [CostObjects.Choose.total]; crew taps other creatures, so its filter excludes the source, CR 702.122a). */
    @Serializable @SerialName("tap-objects") data class TapObjects(val what: CostObjects, val bind: String? = null) : CostPart
    // snc
    /** Untap tapped objects you control: [what] chooses them ("Untap two tapped creatures you control", CR 118.3, 701.26). [bind] (pcube), of a
     * cost paid as a spell or ability resolves, names those that became untapped: not one whose untapping was replaced (a stun counter, CR 122.1d, 614.6),
     * which still pays the cost (CR 118.11). */
    @Serializable @SerialName("untap-objects") data class UntapObjects(val what: CostObjects, val bind: String? = null) : CostPart
    @Serializable @SerialName("sacrifice") data class Sacrifice(
        val what: CostObjects, val preBind: String? = null, val postBind: String? = null,
        // emn
        /** Sacrificed at once with the sacrifice part just before it, both named by one cost ("Sacrifice this creature and any number of other
         * creatures"): one event (CR 118.1, 608.2f), so "whenever one or more creatures die" triggers once (CR 603.2c). Costs written apart
         * ("Sacrifice a creature, Sacrifice an artifact") are paid one after another (CR 601.2h). */
        val together: Boolean = false,
    ) : CostPart
    @Serializable @SerialName("discard") data class Discard(
        val what: CostObjects, val random: Boolean = false, val preBind: String? = null, val postBind: String? = null,
    ) : CostPart
    /** Exile [what] from [from]; [remember] keeps the exiled cards as card memory of the object, so the permanent a spell
     * becomes can still find them ("return the exiled card", CR 607.2q). */
    @Serializable @SerialName("exile") data class Exile(
        val what: CostObjects, val from: Zone, val preBind: String? = null, val postBind: String? = null, val remember: String? = null,
        // lci
        /** Zones it may also come from, the payer's own ("from among permanents you control and/or cards in your graveyard", craft,
         * CR 702.167a). Several exile parts remembering under one key add up there. */
        val alsoFrom: List<Zone> = emptyList(),
        // emn
        /** Exiled at once with the exile part just before it, both named by one cost ("Exile this card and two other cards named … from your
         * graveyard"), as [Sacrifice.together]. */
        val together: Boolean = false,
    ) : CostPart
    // dmr
    /** Put [what] from [from] on the bottom of its owner's library as a cost ("Put three cards from your graveyard on the bottom of your
     * library", CR 401.4: several at once are arranged by their owner). */
    @Serializable @SerialName("put-on-bottom-of-library") data class PutOnBottomOfLibrary(
        val what: CostObjects, val from: Zone, val preBind: String? = null, val postBind: String? = null,
    ) : CostPart
    // bfz
    /** Put [what] from [from] into its owner's graveyard as a cost ("Put a card an opponent owns from exile into that player's graveyard", CR 404.1):
     * cards of any player there, whose they must be being said by the filter ([ObjectFilter.OwnedBy]). A card a replacement effect puts
     * somewhere else instead still pays it (CR 118.11, 614.6). */
    @Serializable @SerialName("put-into-graveyard") data class PutIntoGraveyard(
        val what: CostObjects, val from: Zone, val preBind: String? = null, val postBind: String? = null,
    ) : CostPart
    // cr 33
    /** Pay [cost] [times] times, each choice in it made separately for each, all of it or nothing ("pay [cost] for each age counter on it", cumulative
     * upkeep, CR 702.24a). A cost paid as a spell or ability resolves only. */
    @Serializable @SerialName("repeated") data class Repeated(val cost: Cost, val times: Value) : CostPart
    /** Pay one of [options] ("discard a card or pay {5}"). */
    @Serializable @SerialName("one-of") data class OneOf(val options: List<Cost>) : CostPart
    /** A keyword action as a cost: behold, collect evidence, forage, exert; [bind] names what it used ("the beheld card"). [remember]: the
     * cards it exiles are kept as card memory under that key, for another ability that refers to the cards "exiled with" this object
     * (collecting evidence, CR 607.2a). */
    @Serializable @SerialName("action") data class Action(val action: KeywordAction, val bind: String? = null, val remember: String? = null) : CostPart
    @Serializable @SerialName("return-to-hand") data class ReturnToHand(val what: CostObjects, val preBind: String? = null, val postBind: String? = null) : CostPart
    @Serializable @SerialName("reveal") data class Reveal(val what: CostObjects, val bind: String? = null) : CostPart
    // mkm fix
    /** "Reveal the creature type you chose": reveals the secret choice the source keeps as card memory under [key] (a
     * [Step.Choose] with secret, CR 607.2d); it can't be paid when the source keeps no such choice (CR 118.3). */
    @Serializable @SerialName("reveal-choice") data class RevealChoice(val key: String) : CostPart
    @Serializable @SerialName("pay-life") data class PayLife(val amount: Value) : CostPart
    @Serializable @SerialName("pay-energy") data class PayEnergy(val amount: Value) : CostPart
    /** Remove [amount] counters of [kind] from each of [from]'s objects, or ([distributed]) [amount] in total from among
     * them as the payer chooses ("Remove one or more +1/+1 counters from among creatures you control", gtc chunk 04).
     * [bind] names the number of counters removed, read as [Value.Bound] by the ability ("Remove all charge counters from this
     * artifact: It deals that much damage …", znr chunk 05; the cost is paid as it is activated, CR 601.2h, 602.2b). */
    @Serializable @SerialName("remove-counters") data class RemoveCounters(
        val kind: CounterKind?, val amount: Value, val from: CostObjects, val distributed: Boolean = false, val bind: String? = null,
    ) : CostPart
    @Serializable @SerialName("put-counters") data class PutCounters(val kind: CounterKind, val amount: Value, val on: CostObjects) : CostPart
    /** A loyalty ability's cost: put or remove loyalty counters (CR 606); [amount] may be negative or announced (−X). */
    @Serializable @SerialName("loyalty") data class Loyalty(val amount: Value) : CostPart
    @Serializable @SerialName("mill") data class Mill(val count: Value) : CostPart
    /** Choose a player matching [filter] ("you may choose an opponent", gift, CR 702.174a); kept with the spell and the
     * permanent it becomes, read with [Players.ChosenAsCost]. */
    @Serializable @SerialName("choose-player") data class ChoosePlayer(val filter: PlayerFilter) : CostPart
    // ecl
    /** Make [choice] as part of paying the cost ("you may choose a creature type and behold two creatures of that type", CR 601.2f);
     * kept with the spell and the permanent it becomes under [bind], which [SubtypeRef.Chosen] and the other references read. */
    @Serializable @SerialName("choose") data class Choose(val choice: Choice, val bind: String) : CostPart
    // msh
    /** The payer gets [amount] [kind] counters ("Ward—Get five poison counters", CR 122.1). */
    @Serializable @SerialName("get-counters") data class GetCounters(val kind: CounterKind, val amount: Value) : CostPart
    // tla
    /** "Waterbend [cost]" (CR 701.67a): pay [cost]; for each generic mana in it, the payer may tap an untapped artifact or
     * creature they control rather than pay that mana ([ManaPaymentWay.Waterbend]; 701.67b: only that generic mana). [x] sets its
     * {X} when the text defines it ("waterbending {X} …, where X is its mana value"). Paying it is waterbending (701.67c). */
    @Serializable @SerialName("waterbend") data class Waterbend(val cost: ManaCost, val x: Value? = null) : CostPart
    /** Text the definition can't express as a cost part. An engine doesn't carry it out: a card with one isn't fully supported. */
    @Serializable @SerialName("manual") data class Manual(val text: String) : CostPart
}

/** The objects a cost part uses: this object ("Sacrifice ~", "Discard this card") or [count] chosen ones matching
 * [filter] (from the zone the part implies). */
@Serializable
sealed interface CostObjects {
    /** The source as it is now (its current object). */
    @Serializable @SerialName("self") data object Self : CostObjects
    /** These objects ("you may exile it", the new card in a dies trigger; a bound object). */
    @Serializable @SerialName("these") data class These(val objects: Objects) : CostObjects
    /** [count] objects matching [filter] ([count] null: any number), or (with [total]) any number whose
     * [Total.property] adds up to at least [Total.atLeast] ("tap any number of creatures with total power 3 or more").
     * "Your hand" is [These], not a count of its size. */
    @Serializable @SerialName("choose") data class Choose(
        val filter: ObjectFilter, val count: Value?, val total: Total? = null,
        // rtr chunk 07
        /** The chosen objects must all share this quality ("Discard two nonland cards with the same name", CR 201.2). */
        val shared: SharedQuality? = null,
        /** [count] is the most chosen, none being enough ("tapping up to one untapped creature you control", harmonize). */
        val upTo: Boolean = false,
        // lci
        /** With [count] null, at least this many ("one or more Dinosaurs", "four or more nonlands", craft, CR 702.167a). */
        val atLeast: Int? = null,
        // mh3 fixes
        /** The chosen objects have at least [Distinct.atLeast] different values of [Distinct.quality] among them ("Exile any number of
         * other cards from your graveyard with four or more card types among them", CR 205.2a, 601.2h). */
        val distinct: Distinct? = null,
    ) : CostObjects
}

/** At least [atLeast] different values of [quality] among the chosen objects ("with four or more card types among them"). */
@Serializable
data class Distinct(val quality: SharedQuality, val atLeast: Int)

/** Mana an ability or effect adds (CR 106). [restriction] limits what it may be spent on ("spend this mana only to
 * cast creature spells", CR 106.6). [spellGets] applies to a spell this mana is spent on ("that spell can't be
 * countered", "it enters with an additional +1/+1 counter", CR 106.6a); [Objects.Affected] in them is that spell and the
 * permanent it becomes (grn). */
@Serializable
data class ManaProduction(
    val kind: ManaKind, val restriction: ObjectFilter? = null, val spellGets: List<Mechanic> = emptyList(),
    /** The mana isn't lost as steps and phases end until this ends ("until end of turn, you don't lose this mana",
     * firebending). */
    val keptUntil: Duration? = null,
    /** "When that mana is spent to cast a spell, …" (Pyromancer's Goggles). */
    val whenSpent: Instructions? = null,
    /** [spellGets] applies only to a spell matching this ("If that mana is spent on a Dragon creature spell, it gains haste until end of
     * turn", CR 106.6a); null: to any spell. */
    val spellGetsIf: ObjectFilter? = null,
    /** How long [spellGets] lasts ("until end of turn"); null: as long as the spell and the permanent it becomes. */
    val spellGetsUntil: Duration? = null,
    // mh3 fixes
    /** "Spend this mana only on costs that contain {X}" (CR 106.6): only on a total cost that had an {X} before X was given its value
     * (CR 107.3, 601.2f), a spell's or an ability's, also one paid as a spell or ability resolves; not on a spell with {X} in its mana
     * cost cast for an alternative cost without {X} (CR 118.9). With [restriction], both must hold. */
    val onlyCostsWithX: Boolean = false,
    // iko chunk 03
    /** "This mana can't be spent to pay generic mana costs" (CR 106.6): it pays only symbols of a type or colour, never generic mana
     * ({2}, {X}, the generic half of {2/W}; CR 107.4b). */
    val notForGeneric: Boolean = false,
    // ogw chunk 01
    /** Besides what [restriction] allows, it may "pay a cost that contains {C}" (CR 106.6): any part of a total cost with the colorless mana
     * symbol in it (CR 107.4c, 601.2f), a spell's or an ability's whatever its color, also one paid as a spell or ability resolves (CR
     * 118.12). {C/W} is a colored hybrid symbol (CR 107.4e), not {C}. */
    val alsoCostsWithColorless: Boolean = false,
    /** Words for players: the printed sentence of each of its riders ([restriction], [onlyCostsWithX], [spellGets], [keptUntil],
     * [whenSpent]) as the text that made it says them ("Spend this mana only to cast creature spells.", "Until end of turn, you don't
     * lose this mana as steps and phases end."), in printed order; empty when it has none or they aren't known. An engine carries
     * them with each mana it adds, for hosts to show. */
    val words: List<String> = emptyList(),
) {
    /** It has a rider: something limiting what its mana may be spent on or given to the mana beyond its type (CR 106.4, 106.6). */
    val hasRiders: Boolean get() = restriction != null || onlyCostsWithX || notForGeneric || spellGets.isNotEmpty() || keptUntil != null || whenSpent != null
}

/** [property] of the chosen objects added up, at least [atLeast]; with [exactly], exactly [atLeast] ("Exile one or more other artifacts
 * you control with total mana value X", a cost paid as stated, CR 601.2h). */
@Serializable
data class Total(val property: NumericProperty, val atLeast: Value, val exactly: Boolean = false)

@Serializable
sealed interface ManaKind {
    /** One mana of any type the triggering mana ability produced, [amount] of it ("adds one additional mana of any type
     * that land produced"): a type, so colorless too when that ability made it (CR 106.1b, 106.12a). */
    @Serializable @SerialName("same-as-produced") data class SameAsProduced(val amount: Value) : ManaKind
    /** These symbols ("{G}{G}", "{C}"), [times] times when given ("Add {G} for each Elf you control"). */
    @Serializable @SerialName("fixed") data class Fixed(val mana: ManaCost, val times: Value? = null) : ManaKind
    /** [amount] mana of one colour among [colors] (two or more, "the chosen color" through [ColorRef.Chosen], "a color
     * among exiled cards" through [ColorRef.Of]; all five when null). [combination]: any combination of those colours
     * instead of one colour. */
    @Serializable @SerialName("choose") data class Choose(
        val amount: Value, val colors: List<ColorRef>? = null, val combination: Boolean = false,
        // war
        /** With [combination]: no two of the mana the same colour ("Add two mana of different colors", CR 106.1a); never more mana than
         * colours to choose from. */
        val different: Boolean = false,
    ) : ManaKind
    /** [amount] mana of any type a land matching [filter] could produce (Reflecting Pool style): colorless too when one could
     * make it (CR 106.1b, 106.7); not for "any color" such a land could produce, since colorless isn't a color (CR 105.4). */
    @Serializable @SerialName("as-could") data class AsCouldProduce(val filter: ObjectFilter, val amount: Value) : ManaKind
    // ecl
    /** One mana of each colour among [objects] ("For each color among permanents you control, add one mana of that color", CR 105.4,
     * 106.1). */
    @Serializable @SerialName("each-color-among") data class EachColorAmong(val objects: Objects) : ManaKind
}
