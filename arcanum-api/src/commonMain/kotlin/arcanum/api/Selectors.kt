package arcanum.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Which objects something refers to, worked out when it is used: the source itself, a target, something bound by
 * an earlier step, the object an event was about, or every object matching a filter.
 */
@Serializable
sealed interface Objects {
    /** The object the ability is on ("~", "this creature"). */
    @Serializable @SerialName("self") data object Self : Objects
    /** The chosen targets of slot [slot]. */
    @Serializable @SerialName("target") data class Target(val slot: String) : Objects
    /** What an earlier step bound under [name] ("the exiled card", "that creature"). */
    @Serializable @SerialName("bound") data class Bound(val name: String) : Objects
    /** Card memory kept on the source under [key] ("the exiled card" of an O-Ring, CR 607). [ofCreator]: the memory of the object whose
     * ability created this emblem or token instead, as it last existed if it has left (khm: the emblem's "cards exiled with Tibalt, Cosmic
     * Impostor" are the cards that Tibalt's abilities exiled, CR 607.1d, 607.2a). bng sweep: under [EXILED] and [IMPRINTED] only the cards still in
     * exile: one that left isn't an exiled card any more (CR 400.7), so there is no power, name or owner of it to read. Only the resolution that
     * took it out of exile itself still reads it, as it last was there (CR 608.2h), and [ObjectFilter.Is] still knows it in an event it left in. */
    @Serializable @SerialName("remembered") data class Remembered(val key: String, val ofCreator: Boolean = false) : Objects {
        companion object {
            const val EXILED = "exiled"
            const val IMPRINTED = "imprinted"
        }
    }
    /** An object of the triggering or replaced event ("it", "that creature"); [role] picks which one. In a trigger that
     * fires once for a batch ([Trigger.On.oneOrMore]) it is every object of the batch in that role ("those creatures"). */
    @Serializable @SerialName("event") data class EventObject(val role: EventRole) : Objects
    /** The object a source Aura or Equipment is attached to ("enchanted creature", "equipped creature"). */
    @Serializable @SerialName("attached-to") data class AttachedTo(val of: Objects) : Objects
    /** The source's new object after it changed zones, when it went to a public zone ("return this card from your
     * graveyard" in a trigger on the enchanted creature dying, CR 400.7e–f, 603.6e). */
    @Serializable @SerialName("self-after") data object SelfAfter : Objects
    /** Inside an [ObjectFilter]: the object being tested ("creatures whose power is greater than their toughness"). */
    @Serializable @SerialName("tested") data object Tested : Objects
    /** The planeswalkers or battles [attackers] are attacking ("the planeswalker it's attacking"); for a creature that left the battlefield or
     * phased out, what it was attacking as it last existed there (CR 608.2h). None for one that isn't or wasn't attacking then, or whose
     * planeswalker or battle was removed from combat (CR 506.4c). */
    @Serializable @SerialName("attacked-by") data class AttackedBy(val attackers: Objects) : Objects
    /** Objects attached to [of] ("Auras attached to it"). */
    @Serializable @SerialName("attachments") data class AttachmentsOf(val of: Objects, val filter: ObjectFilter) : Objects
    /** Every object matching [filter] ("each creature", "creatures you control"). On the battlefield unless the filter
     * names zones with [ObjectFilter.InZone] (anywhere in it: "cards you own in exile and in your graveyard"). */
    @Serializable @SerialName("each") data class Each(val filter: ObjectFilter) : Objects
    /** The top or bottom [count] cards of a library. */
    @Serializable @SerialName("library-cards") data class LibraryCards(val of: Players, val count: Value, val fromTop: Boolean) : Objects
    @Serializable @SerialName("union") data class Union(val parts: List<Objects>) : Objects
    /** The creature each of [of] is paired with by soulbond (CR 702.95b): "the creature it's paired with". */
    @Serializable @SerialName("paired-with") data class PairedWith(val of: Objects) : Objects
    /** In a static ability's or effect object's mechanics or condition: each affected object in turn ("for each other
     * creature that shares a creature type with it"). */
    @Serializable @SerialName("affected") data object Affected : Objects
    /** The cards linked to this object by its [keyword] ("the exiled card" of hideaway, "the haunted creature", the
     * cards used to craft it; CR 607.2a). The keyword table keeps them as card memory under the keyword's id. */
    @Serializable @SerialName("linked-to") data class LinkedTo(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind,
    ) : Objects
    /** The objects used to pay [of]'s costs in [way] ("each creature that convoked it", CR 702.51c). */
    @Serializable @SerialName("paid-with") data class PaidWith(val way: ManaPaymentWay, val of: Objects) : Objects
    /** [count] of [of] chosen at random ("a card at random in target player's hand"); answered by the host (D25). */
    @Serializable @SerialName("random") data class Random(val of: Objects, val count: Value) : Objects
    /** Those of [objects] that match [filter], wherever they are ("each nonland card discarded this way"); unlike
     * [Each], which looks at the battlefield unless the filter names zones. */
    @Serializable @SerialName("where") data class Where(val objects: Objects, val filter: ObjectFilter) : Objects
    /** [base] without [minus] ("the rest", "the other cards"). */
    @Serializable @SerialName("except") data class Except(val base: Objects, val minus: Objects) : Objects
    // tla
    /** In an ability another object's static ability gives (layer 6), the object giving it ('Equipped creature has "… Return this
     * Equipment to its owner's hand."', CR 113.10); elsewhere [Self]. */
    @Serializable @SerialName("granter") data object Granter : Objects
    // lci
    /** The source of each activated or triggered ability on the Stack among [of] (CR 113.7, 113.8): "that permanent" after "if an ability
     * of a creature is countered this way". Bind it before the ability leaves the Stack. */
    @Serializable @SerialName("source-of") data class SourceOf(val of: Objects) : Objects
    // isd
    /** In a token's ability, the object whose ability created the token, as long as it is still that object ('create a green Ooze
     * creature token with "This token's power and toughness are each equal to the number of slime counters on Gutter Grime."',
     * CR 201.5a); a copy of the token refers to the object that created the original. Nothing once that object has left its zone
     * (CR 400.7) or for an object no ability created. */
    @Serializable @SerialName("creator") data object Creator : Objects
    // snc
    /** The activated ability itself as it resolves, an object on the Stack (CR 113.1a, 113.7a): only what it was activated with is read
     * from it ("If mana from a Treasure was spent to activate this ability", [Value.ManaSpent], CR 106.3, 601.2h, 602.2b). */
    @Serializable @SerialName("this-ability") data object ThisAbility : Objects
    // vcube
    /** The topmost card matching [filter] in the graveyard of each of [of] ("the top creature card of your graveyard": not a test of the graveyard's
     * top card). It reads the order of a graveyard (CR 404.2, 404.3), as nothing else here does. */
    @Serializable @SerialName("top-of-graveyard") data class TopOfGraveyard(val of: Players, val filter: ObjectFilter) : Objects
    /** What got the most votes, or is tied for the most, in the vote named [vote] ([Step.Vote], CR 701.38); nothing when nobody voted. */
    @Serializable @SerialName("most-votes") data class MostVotes(val vote: String) : Objects
}

/**
 * Which object of an event a reference means. Each [EventPattern] names the roles it has; [DefinitionChecks] reports
 * roles an ability's trigger events don't have.
 */
@Serializable
sealed interface EventRole {
    /** The object the event is about: the spell cast, the creature attacking or blocking, the permanent tapped, the
     * object or player's object dealt damage, the object that became a target. */
    @Serializable @SerialName("object") data object Object : EventRole
    /** In a zone change: the object as it was before the move, its last known information (CR 603.10a, 608.2h). */
    @Serializable @SerialName("before") data object Before : EventRole
    /** In a zone change: the new object after the move (CR 400.7). */
    @Serializable @SerialName("after") data object After : EventRole
    /** The source of damage, or the spell or ability that targeted (for an ability, protection and hexproof-from look
     * at the object that generated it, CR 113.7); in a draw or a discard, the spell or ability that caused it (iko, m20 sweep). */
    @Serializable @SerialName("source") data object Source : EventRole
    /** In a block or becoming blocked: the creature on the other side ("destroy that creature" for "blocks or becomes
     * blocked by"); in an enlist: the creature enlisted. */
    @Serializable @SerialName("other-combatant") data object OtherCombatant : EventRole
    /** In an attack: the planeswalker or battle attacked (the attacked player is [Players.EventPlayer]). */
    @Serializable @SerialName("defender") data object Defender : EventRole
    /** In an unattach event: the object or player it was attached to. */
    @Serializable @SerialName("from") data object From : EventRole
    /** In a manifest-dread event: the cards put into the graveyard (CR 701.62a). */
    @Serializable @SerialName("rest") data object Rest : EventRole
    // otj, one
    /** In an attach event, or the move of something entering attached: the object or player it became attached to ("that creature" of "whenever
     * this Equipment becomes attached to a creature", "for as long as this Equipment remains attached to it", CR 701.3a, 608.2h). */
    @Serializable @SerialName("to") data object To : EventRole
    // dmu fixes
    /** In a cast: the objects the spell targeted as it became cast ("a copy of that artifact or creature" of "whenever you cast a spell that
     * targets only a single artifact or creature you control"), of "a spell that targets a creature you control" only those creatures; one that has left its zone since is read by its last known information
     * (CR 115.1, 601.2c, 608.2h). */
    @Serializable @SerialName("targeted") data object Targeted : EventRole
}

/**
 * A test an object passes or not. Combine with [And], [Or], [Not]. Filters without a zone mean the battlefield when
 * used for permanents (CR 109.2), the Stack for spells.
 */
@Serializable
sealed interface ObjectFilter {
    @Serializable @SerialName("any") data object Any : ObjectFilter
    @Serializable @SerialName("and") data class And(val all: List<ObjectFilter>) : ObjectFilter
    @Serializable @SerialName("or") data class Or(val any: List<ObjectFilter>) : ObjectFilter
    @Serializable @SerialName("not") data class Not(val filter: ObjectFilter) : ObjectFilter
    /** Is one of [objects] ("~", "that creature"); "another" is Not(Is(Self)). */
    @Serializable @SerialName("is") data class Is(val objects: Objects) : ObjectFilter

    /** What kind of object (CR 109.1): card, token, spell, permanent, ability on the Stack. */
    @Serializable @SerialName("category") data class Category(val category: ObjectCategory) : ObjectFilter
    /** Has [cardType] ("creature", or "the chosen type" through [CardTypeRef.Chosen]); [ignoringTypeChanges]: as it would
     * be without type-changing effects (sunburst, CR 702.44a). */
    @Serializable @SerialName("type") data class Type(val cardType: CardTypeRef, val ignoringTypeChanges: Boolean = false) : ObjectFilter {
        constructor(cardType: CardType, ignoringTypeChanges: Boolean = false) : this(CardTypeRef.Literal(cardType), ignoringTypeChanges)
    }
    @Serializable @SerialName("supertype") data class Super(val supertype: Supertype) : ObjectFilter
    /** Has [subtype] ("Elf", or "the chosen type" through [SubtypeRef.Chosen]). */
    @Serializable @SerialName("subtype") data class Sub(val subtype: SubtypeRef) : ObjectFilter {
        constructor(subtype: Subtype) : this(SubtypeRef.Literal(subtype))
    }
    /** Is [color] ("red", or "the chosen colour" through [ColorRef.Chosen]). */
    @Serializable @SerialName("color") data class OfColor(val color: ColorRef) : ObjectFilter {
        constructor(color: Color) : this(ColorRef.Literal(color))
    }
    @Serializable @SerialName("colorless") data object Colorless : ObjectFilter
    @Serializable @SerialName("multicolored") data object Multicolored : ObjectFilter
    @Serializable @SerialName("monocolored") data object Monocolored : ObjectFilter
    // mom
    /** Is exactly [count] of the five colours ("a spell that's exactly two colors", CR 105.2). */
    @Serializable @SerialName("color-count") data class ColorCount(val count: Int) : ObjectFilter
    /** Shares a colour / card type / creature type with [objects] (with one of them; [each] (dmr): with each of them, "shares a
     * creature type with each creature tapped this way", not necessarily the same one). */
    @Serializable @SerialName("shares") data class Shares(val quality: SharedQuality, val objects: Objects, val each: Boolean = false) : ObjectFilter
    /** mom chunk 09: a double-faced card or permanent: a nonmodal or modal double-faced card (CR 712.1; a meld card isn't one, 713.1),
     * also a double-faced token (CR 111.13), whichever face is up ("If it's a land or double-faced card"). */
    @Serializable @SerialName("double-faced") data object DoubleFaced : ObjectFilter

    @Serializable @SerialName("controlled-by") data class ControlledBy(val players: PlayerFilter) : ObjectFilter
    @Serializable @SerialName("owned-by") data class OwnedBy(val players: PlayerFilter) : ObjectFilter
    /** A battle whose protector matches [players] (CR 310.9): the defending player of a creature attacking it (CR 506.2). */
    @Serializable @SerialName("protected-by") data class ProtectedBy(val players: PlayerFilter) : ObjectFilter
    @Serializable @SerialName("in-zone") data class InZone(val zone: Zone) : ObjectFilter

    @Serializable @SerialName("name") data class Named(val name: String) : ObjectFilter
    /** Has the same name as an object of [objects] (CR 201.2). [other]: an object that is not the one tested ("doesn't have the same name as
     * another permanent you control": a permanent doesn't share its name with itself, CR 201.2a). */
    @Serializable @SerialName("same-name") data class SameNameAs(val objects: Objects, val other: Boolean = false) : ObjectFilter
    /** mkm: has a name ("creatures that don't have a name" = [Not] of this): a face-down permanent has none (CR 708.2a). */
    @Serializable @SerialName("has-name") data object HasName : ObjectFilter
    /** Has the card name chosen by the [Step.Choose] named [name] in this resolution. */
    @Serializable @SerialName("chosen-name") data class ChosenName(val name: String) : ObjectFilter
    /** Has the card name kept as card memory under [key] ("the chosen name" of a permanent). */
    @Serializable @SerialName("remembered-name") data class RememberedName(val key: String) : ObjectFilter

    /** Has the keyword ability [keyword] ("creatures with flying"), including typecycling for cycling (CR 702.29f). With [quality], only
     * an ability of [keyword] of that quality counts ([Keyword.quality]): "creatures without flying or islandwalk" (CR 702.14a), "a creature without
     * protection from black" (CR 702.16a), which one of the five "protection from each color" stands for is (CR 702.16h). */
    @Serializable @SerialName("has-keyword") data class HasKeyword(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind,
        // m15 chunk 04, sweep
        val quality: ObjectFilter? = null,
    ) : ObjectFilter
    /** Has at least one ability of [kind] ("creatures with activated abilities"); with [except], one of [kind] that isn't also of
     * [except] (rna: "a land with an activated ability that isn't a mana ability", CR 605.1a). */
    @Serializable @SerialName("has-ability-kind") data class HasAbilityKind(val kind: AbilityKind, val except: AbilityKind? = null) : ObjectFilter
    // rvr
    /** Has an activated ability with the tap symbol in its cost (CR 107.5: "a creature that has an activated ability with {T} in its
     * cost"); mana abilities count (CR 605.1a). */
    @Serializable @SerialName("has-tap-ability") data object HasTapAbility : ObjectFilter
    // iko chunk 03
    /** Has more than one of the same mana symbol in its mana cost ({R}{R}, {W/U}{W/U}; CR 107.4, 202.1): what "no card has more than one of
     * the same mana symbol in its mana cost" rules out (Jegantha's companion condition, CR 702.139a). */
    @Serializable @SerialName("repeated-mana-symbol") data object RepeatedManaSymbol : ObjectFilter
    // trk
    /** Is affected by a rule equal to [mechanic] that an ability or effect gives it ("can't be beamed up", CR 702.196b). */
    @Serializable @SerialName("has-mechanic") data class HasMechanic(val mechanic: Mechanic) : ObjectFilter
    /** A permanent one of [attachment] could legally be attached to as it is (CR 701.3b): an Aura as its enchant abilities allow
     * (CR 303.4d), an Equipment to a creature (CR 301.5c), a Fortification to a land (CR 301.6), never to itself or to a permanent
     * with protection from it (CR 702.16c, d) ("attach target Aura … to another permanent" chooses only among these). */
    @Serializable @SerialName("attachable-by") data class AttachableBy(val attachment: Objects) : ObjectFilter
    // m14 fixes
    /** An Aura, Equipment or Fortification that could legally be attached to one of the permanents [hosts] as they are (CR 701.3a, b; the
     * converse of [AttachableBy]): "you may attach an Equipment you control to it" chooses only among these (CR 608.2d). */
    @Serializable @SerialName("attachable-to") data class AttachableTo(val hosts: Objects) : ObjectFilter
    /** An ability (on the Stack, or being activated) of [kind] (any when null), whose source matches [source], labelled
     * [label] ("activated or triggered ability you control from an artifact source", "an exhaust ability"). Its
     * controller is the ability's controller. Spells and abilities in other filters are matched as Stack objects too. A special
     * action isn't an activated ability (CR 116.2): it matches only by [keyword], or a [kind] that is a special action. */
    @Serializable @SerialName("ability") data class AbilityOf(
        val kind: AbilityKind? = null, val source: ObjectFilter? = null, val label: AbilityLabel? = null,
        /** An ability from this keyword's expansion ("a modular triggered ability"), or foretelling, the special action the rules give
         * foretell (CR 702.143a; what changes its cost or timing names it this way). */
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind? = null,
    ) : ObjectFilter
    /** A spell (or the permanent it became, CR 400.7d) that was cast, from [from] when given ("spells you cast from
     * exile"). xln fixes: [by], the player who cast it (CR 601.2a), is such a player when given: "if you cast it from a graveyard"
     * about a creature, which may since have come under another player's control. */
    @Serializable @SerialName("was-cast") data class WasCast(
        val from: Zone? = null,
        val by: PlayerFilter? = null,
    ) : ObjectFilter
    /** Its [keyword] optional cost was paid at least [times] ("kicked spells"), or its [keyword] alternative cost (eoe: "a spell was warped",
     * CR 702.185c). */
    @Serializable @SerialName("was-paid") data class WasPaid(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind, val times: Int,
    ) : ObjectFilter
    // khm chunk 01
    /** A spell (or the permanent it became, CR 400.7d) whose card had [mark] as it was cast: "if this spell was foretold" is a spell that
     * was a foretold card before it was cast, whatever cost it was cast for (CR 702.143c). A copy was no such card (CR 707.10). */
    @Serializable @SerialName("cast-marked") data class CastMarked(val mark: ObjectMark) : ObjectFilter
    @Serializable @SerialName("status") data class HasStatus(val status: Status) : ObjectFilter
    /** Its controller hasn't controlled it continuously since their most recent turn began (CR 302.6). */
    @Serializable @SerialName("summoning-sick") data object SummoningSick : ObjectFilter
    /** A creature paired with another by soulbond (CR 702.95b); "unpaired" is its [Not]. */
    @Serializable @SerialName("paired") data object Paired : ObjectFilter
    /** Has [atLeast] counters of [kind], or of any kind when null ("with a counter on it"). */
    @Serializable @SerialName("counter") data class HasCounter(val kind: CounterKind?, val atLeast: Int) : ObjectFilter

    @Serializable @SerialName("power") data class Power(val comparison: Comparison, val value: Value) : ObjectFilter
    @Serializable @SerialName("toughness") data class Toughness(val comparison: Comparison, val value: Value) : ObjectFilter
    @Serializable @SerialName("mana-value") data class ManaValue(val comparison: Comparison, val value: Value) : ObjectFilter

    /** A spell or ability that targets something in [objects] or [players] ("spells that target you"). */
    @Serializable @SerialName("targets") data class Targets(val objects: Objects? = null, val players: Players? = null) : ObjectFilter
    // grn fixes
    /** An object one of [spell] could target ("other creatures that spell could target"): a legal target now for each target it was put on
     * the Stack with, every instance of the word "target" it has a target for (CR 707.10d, 115.3), as its controller would choose it: of that
     * target's quality, not the spell or ability itself (CR 115.5), not hexproof, shroud or protected from it (CR 702.11, 702.18, 702.16). A
     * spell or ability that has left the Stack is judged as it last existed there (CR 608.2h). */
    @Serializable @SerialName("could-be-targeted-by") data class CouldBeTargetedBy(val spell: Objects) : ObjectFilter
    /** Attached to something in [objects] ("Auras attached to it") or has attachments matching [attachments]
     * ("enchanted creatures"); or attached to one of [toPlayers] ("Curses attached to you", an Aura enchanting a player, CR 303.4e). */
    @Serializable @SerialName("attached") data class Attached(val to: Objects? = null, val attachments: ObjectFilter? = null, val toPlayers: Players? = null) : ObjectFilter
    /** Something happened to it this turn ("creatures that attacked this turn", "entered this turn"), in [role] of the
     * event when given (any role when null): "creature that dealt damage this turn" is the [EventRole.Source] of a damage
     * event, "creature that was dealt damage this turn" its [EventRole.Object]. */
    @Serializable @SerialName("this-turn") data class ThisTurn(
        val event: EventPattern,
        // rtr chunk 05
        val role: EventRole? = null,
    ) : ObjectFilter
    /** A spell or ability with exactly one target, which matches [target] when given ("target spell or ability with a
     * single target", "a spell that targets only a single creature you control", CR 115.7). */
    @Serializable @SerialName("single-target") data class SingleTarget(
        val target: ObjectFilter? = null,
        // mh2
        /** With [target]: the single target may also be a player matching this ("a spell that targets only a single permanent or player"). */
        val players: PlayerFilter? = null,
        // cr 05
        /** Counts the different objects and players targeted, however many times each was chosen ("a spell that targets only a single
         * creature", CR 115.9c); false: each time a target was chosen counts ("a spell with a single target", CR 115.9a). */
        val distinct: Boolean = false,
    ) : ObjectFilter
    // gtc chunk 07
    /** A blocking creature that blocks one of [objects] ("creatures blocking it", CR 509.1a). */
    @Serializable @SerialName("blocking") data class Blocking(val objects: Objects) : ObjectFilter
    /** An attacking creature blocked by one of [objects] ("creatures blocked by this creature", CR 509.1h). */
    @Serializable @SerialName("blocked-by") data class BlockedBy(val objects: Objects) : ObjectFilter
    // blb gaps 2
    /** Its mana cost has an {X} in it ("creature spells with {X} in their mana costs", CR 107.3, 202.1). */
    @Serializable @SerialName("x-in-mana-cost") data object XInManaCost : ObjectFilter
    // mh1 chunk 06b
    /** An activated ability on the Stack whose activation cost has an {X} in it ("that ability's activation cost contains {X}", CR 107.3a,
     * 602.1a); never a spell, a triggered ability or a card. */
    @Serializable @SerialName("x-in-activation-cost") data object XInActivationCost : ObjectFilter
    /** A spell that is the [n]th spell matching [spells] its caster cast this turn ("if it's the first instant spell …
     * you've cast this turn", CR 603.4): cast spells counted in order, as they were as cast (CR 601.2i); copies aren't
     * cast (CR 707.10). A spell that became this object (CR 400.7) is judged as this object, so "the first Otter spell other
     * than [this]" doesn't count the spell this permanent was. Which spell of the turn it is can't change once it is cast. */
    @Serializable @SerialName("nth-spell-this-turn") data class NthSpellThisTurn(val spells: ObjectFilter, val n: Int) : ObjectFilter
    // fra
    /** A prepare spell: the copy of a prepared permanent's prepare spell cast from exile, or a copy of such a spell
     * ("Whenever you cast a prepared spell", CR 723.3c, d). */
    @Serializable @SerialName("prepare-spell") data object PrepareSpell : ObjectFilter
    /** It has dealt combat damage since it became this object (CR 400.7): "as long as they haven't dealt combat damage
     * yet". */
    @Serializable @SerialName("has-dealt-combat-damage") data object HasDealtCombatDamage : ObjectFilter
    // tdm
    /** It has dealt damage, combat or not, since it became this object (CR 400.7): "as long as it hasn't dealt damage yet". */
    @Serializable @SerialName("has-dealt-damage") data object HasDealtDamage : ObjectFilter
    // msh
    /** A creature attacking alone: it is attacking and no other creature is, whatever was declared (CR 506.5, "a creature you control
     * that's attacking alone", "as long as it's attacking alone"). */
    @Serializable @SerialName("attacking-alone") data object AttackingAlone : ObjectFilter
    // mkm
    /** Declared as an attacker in the current combat, even if since removed from combat ("if Tolsimir attacked this combat",
     * CR 506.4, 508.1). Nothing matches outside the combat phase. */
    @Serializable @SerialName("attacked-this-combat") data object AttackedThisCombat : ObjectFilter
    /** Targeted by one of [objects], spells or abilities ("Whenever you cast a spell that targets one or more creatures, those
     * creatures gain flying": the creatures that spell targets, CR 115.1). */
    @Serializable @SerialName("targeted-by") data class TargetedBy(val objects: Objects) : ObjectFilter
    // hob
    /** The object passes [condition], read with [Objects.Tested] as that object ("a spell with mana value of the chosen
     * quality"). */
    @Serializable @SerialName("where") data class Where(val condition: Condition) : ObjectFilter
    // tmt
    /** It crewed one of [vehicles] this turn: it was tapped to pay the cost of that Vehicle's crew ability (CR 702.122b, c;
     * "target creature that crewed it this turn"). */
    @Serializable @SerialName("crewed-this-turn") data class CrewedThisTurn(val vehicles: Objects) : ObjectFilter
    // fin
    /** A Vehicle that [crew] crewed this turn (one of the creatures tapped to pay its crew cost, CR 702.122b; "a Vehicle crewed by Balthier
     * and Fran this turn"). */
    @Serializable @SerialName("crewed-by") data class CrewedBy(val crew: Objects) : ObjectFilter
    // otj
    /** It saddled one of [mounts] this turn: it was tapped to pay the cost of that Mount's saddle ability (CR 702.171c; "target
     * creature that saddled it this turn"). */
    @Serializable @SerialName("saddled-this-turn") data class SaddledThisTurn(val mounts: Objects) : ObjectFilter
    /** A modal spell or card (CR 700.2): its spell ability has modes ("Choose one —", spree's "+ {1} —" modes; a permanent spell
     * with a modal triggered ability isn't one). A card of several faces is judged by the face it has now (cast, CR 709.3). */
    @Serializable @SerialName("modal") data object Modal : ObjectFilter
    // spm
    /** A modified permanent (CR 700.9): it has a counter on it, is equipped, or is enchanted by an Aura its controller
     * controls ("a modified creature you control"). */
    @Serializable @SerialName("modified") data object Modified : ObjectFilter
    // dft
    /** It has no abilities (CR 113.1: no spell, activated, triggered or static ability, keywords included; "a creature card with no
     * abilities"). */
    @Serializable @SerialName("no-abilities") data object NoAbilities : ObjectFilter
    // mh2
    /** It could produce mana of [mana]'s kind, a single symbol ("{C}", "{R}"): one of its mana abilities, those its land types give
     * included, adds mana of that colour or colourless mana, whatever its costs (CR 106.7: "a land that could produce {C}"). */
    @Serializable @SerialName("could-produce") data class CouldProduce(val mana: ManaCost) : ObjectFilter
    /** Its mana cost is exactly [cost] ("an artifact card with mana cost {0} or {1}", CR 202.1); a card with no mana cost has none. */
    @Serializable @SerialName("has-mana-cost") data class HasManaCost(val cost: ManaCost) : ObjectFilter
    // woe
    /** It has an Adventure: its copiable values include an Adventure spell's alternative characteristics, whether or not it uses
     * them now ("permanent spells you cast that have an Adventure", "a card in exile that has an Adventure", CR 716.2a, b). */
    @Serializable @SerialName("has-adventure") data object HasAdventure : ObjectFilter
    // snc fixes
    /** A card in exile that was exiled by an ability one of [players] controlled ("if it was exiled by an ability you controlled"): the
     * controller of the ability, as it exiled the card (CR 113.8, 109.5), the cost of an activated ability included; [byAbility] false
     * also counts spells ("exiled by a spell or ability you controlled"). A card exiled by no spell or ability (a rule) never matches. */
    @Serializable @SerialName("exiled-by") data class ExiledBy(val players: PlayerFilter, val byAbility: Boolean = true) : ObjectFilter
    // eld
    /** The card designated as the commander of a player matching [players], or the permanent or spell it is ("your commander", CR 903.3:
     * the designation stays with the card in every zone). In a game without commanders nothing matches. */
    @Serializable @SerialName("commander-of") data class CommanderOf(val players: PlayerFilter) : ObjectFilter
    // war
    /** Something happened to it during the current combat phase, in [role] of the event when given, as [ThisTurn] judges it: "creature card in
     * your graveyard that wasn't put there this combat" is the [EventRole.After] object of a zone change to a graveyard since this combat
     * phase's beginning of combat step began (CR 506.1, 400.7). Nothing matches outside a combat phase. */
    @Serializable @SerialName("this-combat") data class ThisCombat(val event: EventPattern, val role: EventRole? = null) : ObjectFilter
}

/** A subtype written out, or the one chosen under [Chosen.key] (a choice of this resolution or remembered on the source,
 * CR 607.2d). */
@Serializable
sealed interface SubtypeRef {
    @Serializable @SerialName("literal") data class Literal(val subtype: Subtype) : SubtypeRef
    /** Chosen by the [Step.Choose] named [name] in this resolution. */
    @Serializable @SerialName("chosen") data class Chosen(val name: String) : SubtypeRef
    /** Kept as card memory under [key] ("the chosen type" of a permanent, CR 607.2d). */
    @Serializable @SerialName("remembered") data class Remembered(val key: String) : SubtypeRef
}

/** A card type written out, or the one chosen under [Chosen.name] (a choice of this resolution) or kept under
 * [Remembered.key] (card memory of the source, CR 607.2d). */
@Serializable
sealed interface CardTypeRef {
    @Serializable @SerialName("literal") data class Literal(val cardType: CardType) : CardTypeRef
    /** Chosen by the [Step.Choose] named [name] in this resolution. */
    @Serializable @SerialName("chosen") data class Chosen(val name: String) : CardTypeRef
    /** Kept as card memory under [key] ("the chosen card type" of a permanent, CR 607.2d). */
    @Serializable @SerialName("remembered") data class Remembered(val key: String) : CardTypeRef
}

/** A colour written out, the one chosen under [Chosen.key], or each colour of [Of.objects] ("a colour among the exiled
 * cards"). */
@Serializable
sealed interface ColorRef {
    /** [word] false: a color the text doesn't write, one of those "protection from each color" stands for (CR 702.16h): a text-changing effect
     * changes only words (CR 612.2). */
    @Serializable @SerialName("literal") data class Literal(val color: Color, val word: Boolean = true) : ColorRef
    @Serializable @SerialName("chosen") data class Chosen(val name: String) : ColorRef
    @Serializable @SerialName("remembered") data class Remembered(val key: String) : ColorRef
    /** Each colour of [objects]; for mana and colour-setting only (a filter for "shares a colour with" is
     * [ObjectFilter.Shares]). */
    @Serializable @SerialName("of") data class Of(val objects: Objects) : ColorRef
    // khm chunk 09
    /** Each colour that isn't one of [of]'s ("two mana of any one color and two mana of any other color": a colour other than the one chosen,
     * CR 105.1); all five when [of] stands for none. */
    @Serializable @SerialName("other") data class Other(val of: ColorRef) : ColorRef
    // eld chunk 04b
    /** Each colour in the color identity of [players]'s commander ("one mana of any color in your commander's color identity", CR 903.4).
     * A player without a commander has none: that part of the ability does nothing, and mana of such a colour is none (CR 903.4f, 106.5). */
    @Serializable @SerialName("commander-identity") data class CommanderIdentity(val players: Players) : ColorRef
}

/** Object categories (CR 109.1, 110, 111, 112, 113). */
@Serializable
sealed interface ObjectCategory {
    @Serializable @SerialName("card") data object Card : ObjectCategory
    @Serializable @SerialName("token") data object Token : ObjectCategory
    @Serializable @SerialName("permanent") data object Permanent : ObjectCategory
    @Serializable @SerialName("spell") data object Spell : ObjectCategory
    /** An ability on the Stack, of any kind; [ObjectFilter.AbilityOf] says which kind and source. */
    @Serializable @SerialName("ability") data object StackAbility : ObjectCategory
}

@Serializable
sealed interface AbilityKind {
    @Serializable @SerialName("activated") data object Activated : AbilityKind
    @Serializable @SerialName("triggered") data object Triggered : AbilityKind
    @Serializable @SerialName("static") data object Static : AbilityKind
    @Serializable @SerialName("mana") data object Mana : AbilityKind
    @Serializable @SerialName("loyalty") data object Loyalty : AbilityKind
    /** The special action of paying a locked door's mana cost to unlock it (CR 709.5e): "unlock costs", "spend this mana
     * only to unlock a door". */
    @Serializable @SerialName("unlock") data object Unlock : AbilityKind
    /** A special action that turns a face-down permanent face up (CR 116.2b: morph, disguise, manifest, cloak): "spend this
     * mana only to turn a permanent face up". */
    @Serializable @SerialName("turn-face-up") data object TurnFaceUp : AbilityKind
}

@Serializable
sealed interface SharedQuality {
    @Serializable @SerialName("color") data object Color : SharedQuality
    @Serializable @SerialName("card-type") data object CardType : SharedQuality
    @Serializable @SerialName("creature-type") data object CreatureType : SharedQuality
    @Serializable @SerialName("name") data object Name : SharedQuality
    // snc
    /** Its controller ("any number of target creatures controlled by different players", CR 601.2c). */
    @Serializable @SerialName("controller") data object Controller : SharedQuality
    /** Basic land types (domain: "the number of basic land types among lands you control"). */
    @Serializable @SerialName("basic-land-type") data object BasicLandType : SharedQuality
    // fra
    /** Planeswalker types (CR 205.3j: "the number of planeswalker types among planeswalkers you control"). */
    @Serializable @SerialName("planeswalker-type") data object PlaneswalkerType : SharedQuality
    /** The value of [property] ("creatures with different powers"). */
    @Serializable @SerialName("number") data class Number(val property: NumericProperty) : SharedQuality
    // tdm
    /** Kinds of counters on it (CR 122.1: "three or more different kinds of counters among creatures you control"). */
    @Serializable @SerialName("counter-kind") data object CounterKind : SharedQuality
    // mkm
    /** Its pair of colours, only for an object that is exactly two colours (CR 105.2: "the number of different color pairs among permanents
     * you control that are exactly two colors"); an object of any other number of colours has none. */
    @Serializable @SerialName("color-pair") data object ColorPair : SharedQuality
    // rvr, lci
    /** Permanent types: the card types artifact, battle, creature, enchantment, land and planeswalker only (CR 110.4a: "shares a permanent
     * type with it", "four or more permanent types among cards in your graveyard"; a kindred card's kindred type isn't one). */
    @Serializable @SerialName("permanent-type") data object PermanentType : SharedQuality
    // vow
    /** Land types, basic or not (CR 205.3i: "a basic land card that doesn't share a land type with a land you control"). */
    @Serializable @SerialName("land-type") data object LandType : SharedQuality
    // m20
    /** Its mana cost as a whole, its symbols regardless of order (CR 202.1: "each different mana cost among nonland cards in your graveyard":
     * {2}{B} and {1}{B}{B} differ); an object with no mana cost has none (CR 202.1b), while {0} is one. */
    @Serializable @SerialName("mana-cost") data object ManaCost : SharedQuality
}

/** Which players something refers to, worked out when it is used. "You" is the controller of the spell or ability
 * on the Stack, or of the effect it created, captured when it was put on the Stack or created; for a static ability,
 * the current controller of the object it's on, or its owner if it has none, so a granted ability's "you" is the
 * creature's controller, not the Aura's (CR 109.5). */
@Serializable
sealed interface Players {
    @Serializable @SerialName("you") data object You : Players
    @Serializable @SerialName("target") data class Target(val slot: String) : Players
    @Serializable @SerialName("bound") data class Bound(val name: String) : Players
    @Serializable @SerialName("remembered") data class Remembered(val key: String) : Players
    /** The player the triggering or replaced event was about ("that player"): the caster, the player dealt damage, the
     * player who drew, discarded, gained or lost life, the active player of a step that begins, the player attacked
     * (or controlling what was attacked). In a batch trigger, every such player. */
    @Serializable @SerialName("event-player") data object EventPlayer : Players
    // m12 sweep
    /** The player the trigger names as the controller of one of the event's objects ("that player" of "whenever this creature becomes the target of a
     * spell or ability an opponent controls", ward), where [EventPlayer] is another player or none: whoever controlled that object
     * ([EventPattern.controllerNamed]) as the event happened, also once another player controls it (CR 603.2, 702.21a). "Its controller" is
     * [ControllerOf] it, who may be another player by then (CR 608.2h). */
    @Serializable @SerialName("event-controller") data object EventController : Players
    @Serializable @SerialName("controller-of") data class ControllerOf(val objects: Objects) : Players
    @Serializable @SerialName("owner-of") data class OwnerOf(val objects: Objects) : Players
    @Serializable @SerialName("active") data object Active : Players
    /** "Defending player" of [attackers]: the player they attack, or the controller of the planeswalker or protector of
     * the battle they attack (CR 506.2, 802.2a). In an attack trigger, "defending player" is
     * `DefendingPlayerOf(EventObject())`; [EventPlayer] is only for "the player it's attacking". */
    @Serializable @SerialName("defending-player-of") data class DefendingPlayerOf(val attackers: Objects) : Players
    // mom chunk 10
    /** The protector of each battle in [battles] ("If an opponent protects it", CR 310.8, 310.9). */
    @Serializable @SerialName("protector-of") data class ProtectorOf(val battles: Objects) : Players
    /** In a permission ([Mechanic.MayPlay]): the player using it ("Any player may cast creature spells … from their
     * hand": cards owned by the holder). */
    @Serializable @SerialName("holder") data object Holder : Players
    /** Inside a [PlayerFilter.Where] condition: the player being tested. */
    @Serializable @SerialName("tested") data object Tested : Players
    /** In a [TargetSlot.perPlayer] slot's filter: the player this target is for ("target creature that player controls"). */
    @Serializable @SerialName("slot-player") data object SlotPlayer : Players
    /** The player [of] is attached to ("enchanted player", Curses, CR 303.4m). */
    @Serializable @SerialName("attached-to") data class AttachedTo(val of: Objects) : Players
    /** In a static ability's mechanics or condition: each affected player in turn ("Each player can't cast more than one
     * spell each turn"). */
    @Serializable @SerialName("affected") data object Affected : Players
    /** Every player matching [filter] ("each opponent"). */
    @Serializable @SerialName("each") data class Each(val filter: PlayerFilter) : Players
    /** The player chosen by a [CostPart.ChoosePlayer] cost of [of] ("the chosen player" of a gift, CR 702.174d), kept by
     * the permanent a spell becomes (CR 400.7d); none when it wasn't paid. */
    @Serializable @SerialName("chosen-as-cost") data class ChosenAsCost(val of: Objects) : Players
    // m20
    /** The players [attackers] are attacking directly ("the player or planeswalker it's attacking": a planeswalker's controller or a battle's
     * protector isn't one, CR 506.3, 508.1b); for a creature that left the battlefield or phased out, the one it was attacking as it last
     * existed there (CR 608.2h). None for one that isn't or wasn't attacking then. */
    @Serializable @SerialName("attacked-by") data class AttackedBy(val attackers: Objects) : Players
    /** reaudit cr 27: the players [by] attacked with a creature this combat: those creatures were declared as attackers attacking (CR 508.6),
     * whatever has become of the creatures since. Not one attacked only through a planeswalker or battle (CR 508.1b), nor by a creature put onto
     * the battlefield attacking (CR 508.4). None outside a combat with declared attackers. */
    @Serializable @SerialName("attacked-this-combat") data class AttackedThisCombat(val by: Players) : Players
}

/** A test a player passes or not, relative to the ability's controller ("you", "an opponent"). */
@Serializable
sealed interface PlayerFilter {
    @Serializable @SerialName("any") data object Any : PlayerFilter
    @Serializable @SerialName("you") data object You : PlayerFilter
    @Serializable @SerialName("opponent") data object Opponent : PlayerFilter
    /** The player passes [condition], read with [Players.Tested] ("each opponent who controls more lands than you", "the
     * player with the most life"). */
    @Serializable @SerialName("where") data class Where(val condition: Condition) : PlayerFilter
    @Serializable @SerialName("is") data class Is(val players: Players) : PlayerFilter
    @Serializable @SerialName("and") data class And(val all: List<PlayerFilter>) : PlayerFilter
    @Serializable @SerialName("or") data class Or(val any: List<PlayerFilter>) : PlayerFilter
    @Serializable @SerialName("not") data class Not(val filter: PlayerFilter) : PlayerFilter
    @Serializable @SerialName("designation") data class Has(val designation: Designation) : PlayerFilter
    @Serializable @SerialName("life") data class Life(val comparison: Comparison, val value: Value) : PlayerFilter
    @Serializable @SerialName("this-turn") data class ThisTurn(val event: EventPattern) : PlayerFilter
    // dmr fixes
    /** The player was a player of [event] during their last turn: the latest turn they began, this one while it is theirs (the
     * reference moves on as their next turn begins, CR 800.4i); a player who hasn't had a turn yet passes none ("unless that
     * player cast a spell or put a nontoken permanent onto the battlefield during their last turn"). */
    @Serializable @SerialName("last-turn") data class LastTurn(val event: EventPattern) : PlayerFilter
    // m14 fixes
    /** A player one of [attachment], an Aura, could legally be attached to as it is: its enchant abilities allow the player, who has no
     * protection from it (CR 303.4, 701.3a, b, 702.16c; [ObjectFilter.AttachableBy] for permanents). */
    @Serializable @SerialName("attachable-by") data class AttachableBy(val attachment: Objects) : PlayerFilter
}

// vcube chunk 10
/** Every object of the game that has characteristics, as "all cards that aren't on the battlefield, spells, and permanents" says it: cards in
 * every zone, hidden ones too (CR 109.2a), spells and copies of spells on the Stack (CR 112.1), tokens on the battlefield. Not a card outside
 * the game (CR 400.11c). */
object EveryObject {
    val objects: Objects = Objects.Union(listOf(
        Objects.Each(ObjectFilter.And(listOf(
            ObjectFilter.Category(ObjectCategory.Card),
            ObjectFilter.Or(listOf(Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command).map { ObjectFilter.InZone(it) }),
        ))),
        Objects.Each(ObjectFilter.Category(ObjectCategory.Spell)),
        Objects.Each(ObjectFilter.Category(ObjectCategory.Permanent)),
    ))
}
