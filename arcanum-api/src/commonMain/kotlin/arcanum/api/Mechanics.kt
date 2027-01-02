package arcanum.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How several instances of the same mechanic on one object combine. */
@Serializable
sealed interface Stacking {
    /** A yes/no rule: more **identical** instances change nothing (lifelink, CR 702.15f). Different instances of the
     * same mechanic all apply: protection from red and from blue (CR 702.16m). */
    @Serializable @SerialName("redundant") data object Redundant : Stacking
    /** Numbers add up (toxic's "total toxic value", CR 702.164b; extra land plays). */
    @Serializable @SerialName("additive") data object Additive : Stacking
    /** Each instance applies on its own, in timestamp order (two +1/+1 anthems give +2/+2; layer effects). */
    @Serializable @SerialName("independent") data object Independent : Stacking
}

/** Layers of continuous effects (CR 613.1); [Mechanic.layer] is null for mechanics that are not layer effects. */
@Serializable
sealed interface Layer {
    @Serializable @SerialName("1-copy") data object Copy : Layer
    @Serializable @SerialName("2-control") data object Control : Layer
    @Serializable @SerialName("3-text") data object Text : Layer
    @Serializable @SerialName("4-type") data object Type : Layer
    @Serializable @SerialName("5-color") data object Color : Layer
    @Serializable @SerialName("6-ability") data object Ability : Layer
    @Serializable @SerialName("7a-pt-defining") data object PowerToughnessDefining : Layer
    @Serializable @SerialName("7b-pt-set") data object PowerToughnessSet : Layer
    @Serializable @SerialName("7c-pt-modify") data object PowerToughnessModify : Layer
    @Serializable @SerialName("7d-pt-switch") data object PowerToughnessSwitch : Layer
}

/**
 * A continuous rule (CR 611): the engine's vocabulary for what static abilities and continuous effects do. Each
 * mechanic says which [layer] it applies in (if any) and how instances combine ([stacking]). Keywords map to
 * mechanics through the shared table: deathtouch to [Deathtouch] one to one, flying to the general [CantBeBlocked].
 *
 * Mechanics that are only the meaning of a keyword are [KeywordOnly]: they appear only in [KeywordExpansions], never
 * in a definition. "Has deathtouch" is a granted ability ([GainAbilities] with the keyword), so "loses all abilities"
 * removes it (CR 613.1f); other mechanics in a static ability or an effect are rules applied to an object that are
 * not abilities ("can't be blocked", CR 113.12). [DefinitionChecks] reports keyword-only mechanics in definitions.
 */
@Serializable
sealed interface Mechanic {
    val layer: Layer? get() = null
    val stacking: Stacking get() = Stacking.Redundant

    /** A mechanic that is only the meaning of a keyword; used only by [KeywordExpansions]. */
    sealed interface KeywordOnly : Mechanic

    // ---- Layer 1–7: characteristics (CR 613) ----
    // dgm
    /** A text-changing effect (CR 612): every instance of the word [from] in the affected objects' rules text becomes [to]
     * (layer 3, CR 613.1c); a basic land type also in their type line (CR 612.2). Mana symbols aren't words (CR 612.2). */
    @Serializable @SerialName("change-text") data class ChangeText(val from: TextWord, val to: TextWord) : Mechanic {
        override val layer: Layer get() = Layer.Text
        override val stacking: Stacking get() = Stacking.Independent
    }
    // tla
    /** Its name becomes [name] and it loses any other names ("… named Humble Merchant", CR 612.8: a text-changing effect, layer 3). */
    @Serializable @SerialName("set-name") data class SetName(val name: String) : Mechanic {
        override val layer: Layer get() = Layer.Text
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** Becomes a copy of [objects] (CR 707), with [except] as part of the copy (CR 707.9b). */
    @Serializable @SerialName("copy-of") data class CopyOf(val objects: Objects, val except: List<CopyException> = emptyList()) : Mechanic {
        override val layer: Layer get() = Layer.Copy
        override val stacking: Stacking get() = Stacking.Independent
    }
    @Serializable @SerialName("controlled-by") data class ControlledBy(val players: Players) : Mechanic {
        override val layer: Layer get() = Layer.Control
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** Add or replace types. [replaceSubtypes]: the new subtypes replace the old ones **of the same kind** only
     * ("becomes a Zombie" replaces creature types, not land types, CR 205.1a). When new basic land types replace a
     * land's old land types, it also loses all abilities from its rules text and old land types (CR 305.7, Blood Moon);
     * gaining a land type "in addition to its other types" keeps them. mh2: [removeSupertypes], "isn't legendary" (CR 205.4). */
    @Serializable @SerialName("types") data class SetTypes(
        val add: List<CardType> = emptyList(), val addSubtypes: List<SubtypeRef> = emptyList(),
        val addSupertypes: List<Supertype> = emptyList(), val remove: List<CardType> = emptyList(),
        val replaceTypes: Boolean = false, val replaceSubtypes: Boolean = false,
        // mh2
        val removeSupertypes: List<Supertype> = emptyList(),
        // afr
        /** Subtypes the object loses ("it isn't an Equipment", CR 205.1a), after [addSubtypes]. */
        val removeSubtypes: List<SubtypeRef> = emptyList(),
    ) : Mechanic {
        override val layer: Layer get() = Layer.Type
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** "Is every creature type" (changeling, CR 702.73). */
    @Serializable @SerialName("all-creature-types") data object AllCreatureTypes : Mechanic {
        override val layer: Layer get() = Layer.Type
    }
    // ecl
    /** "Loses all creature types" (layer 4, CR 613.1d): it has no creature types; its other types and subtypes stay. */
    @Serializable @SerialName("lose-all-creature-types") data object LoseAllCreatureTypes : Mechanic {
        override val layer: Layer get() = Layer.Type
    }
    // fin
    /** "Loses all land types" (layer 4, CR 613.1d, 205.3i): it has no land types; its other types and subtypes stay. */
    @Serializable @SerialName("lose-all-land-types") data object LoseAllLandTypes : Mechanic {
        override val layer: Layer get() = Layer.Type
    }
    @Serializable @SerialName("colors") data class SetColors(val colors: List<ColorRef>, val add: Boolean = false) : Mechanic {
        override val layer: Layer get() = Layer.Color
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** Gains [abilities] (layer 6). Inside a granted ability, "this creature"/[Objects.Self] is the object that has
     * it, not the source granting it, and that object's controller activates it (CR 113.10, 602.1). */
    @Serializable @SerialName("gain-abilities") data class GainAbilities(val abilities: List<arcanum.api.Ability>) : Mechanic {
        override val layer: Layer get() = Layer.Ability
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** Lose all abilities, or the keyword [keyword] ("loses flying"). rix chunk 03: [exceptMana], "lose all abilities except mana
     * abilities": the mana abilities stay (CR 605.1a, 605.1b, 613.1f). m15 fixes: [quality], only those abilities of [keyword] that are of this
     * quality ([Keyword.quality]): "loses protection from black" leaves its other protections, those "protection from each color" stands for
     * included (CR 702.16g, h); "lose islandwalk" its other landwalks (CR 702.14a). */
    @Serializable @SerialName("lose-abilities") data class LoseAbilities(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind? = null,
        val exceptMana: Boolean = false,
        val quality: ObjectFilter? = null,
    ) : Mechanic {
        override val layer: Layer get() = Layer.Ability
        override val stacking: Stacking get() = Stacking.Independent
    }
    @Serializable @SerialName("cant-have") data class CantHaveAbility(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind,
    ) : Mechanic {
        override val layer: Layer get() = Layer.Ability
    }
    /** "Has base power and toughness N/N" (layer 7b); in a characteristic-defining static ability ("~'s power is equal
     * to …", CR 604.3) it applies in layer 7a instead. */
    @Serializable @SerialName("set-pt") data class SetPowerToughness(val power: Value?, val toughness: Value?) : Mechanic {
        override val layer: Layer get() = Layer.PowerToughnessSet
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** "Gets +X/+Y" (layer 7c). A calculated X below 0 counts as 0 (CR 107.1b), unless [multiplied]: the effect doubles or triples the power
     * or toughness, so a negative one gets that much lower (CR 701.10b, c). */
    @Serializable @SerialName("modify-pt") data class ModifyPowerToughness(
        val power: Value, val toughness: Value, val multiplied: Boolean = false,
    ) : Mechanic {
        override val layer: Layer get() = Layer.PowerToughnessModify
        override val stacking: Stacking get() = Stacking.Independent
    }
    @Serializable @SerialName("switch-pt") data object SwitchPowerToughness : Mechanic {
        override val layer: Layer get() = Layer.PowerToughnessSwitch
        override val stacking: Stacking get() = Stacking.Independent
    }

    // ---- Rules the engine asks about (combat, damage, state-based actions) ----
    @Serializable @SerialName("deathtouch") data object Deathtouch : KeywordOnly
    @Serializable @SerialName("lifelink") data object Lifelink : KeywordOnly
    @Serializable @SerialName("first-strike") data object FirstStrike : KeywordOnly
    @Serializable @SerialName("double-strike") data object DoubleStrike : KeywordOnly
    /** Excess combat damage may go to the player or planeswalker it attacks (CR 702.19); [overPlaneswalkers] for
     * "trample over planeswalkers" (CR 702.19c). */
    @Serializable @SerialName("trample") data class Trample(val overPlaneswalkers: Boolean = false) : KeywordOnly
    @Serializable @SerialName("ignores-summoning-sickness") data object IgnoresSummoningSickness : Mechanic
    @Serializable @SerialName("attacks-without-tapping") data object AttacksWithoutTapping : Mechanic
    @Serializable @SerialName("indestructible") data object Indestructible : KeywordOnly
    @Serializable @SerialName("infect") data object Infect : KeywordOnly
    @Serializable @SerialName("wither") data object Wither : KeywordOnly
    @Serializable @SerialName("toxic") data class Toxic(val amount: Int) : KeywordOnly {
        override val stacking: Stacking get() = Stacking.Additive
    }
    /** Protection from objects matching [from] (CR 702.16: can't be damaged, enchanted/equipped, blocked or targeted
     * by them). For an ability, [from] is matched against its source (CR 702.16b); a card type means permanents of
     * that type, and sources not on the battlefield of that type (702.16a). "Protection from red and from blue" is two
     * keywords (702.16g), "protection from each color" five (702.16h). Auras matching [sparing] that are attached to what this protects aren't put into their owners' graveyards
     * by this instance as a state-based action (CR 702.16n, 704.5m); in everything else, attaching them included, it protects from them too. */
    @Serializable @SerialName("protection") data class Protection(val from: ObjectFilter, val sparing: ObjectFilter? = null) : KeywordOnly
    /** Can't be the target of spells or abilities matching [by], matched against the spell or ability itself (its
     * controller is the ability's controller), whose source matches [fromSource] when given (the spell itself, or the
     * object an ability came from). Hexproof: by = controlled by an opponent (CR 702.11b); hexproof from a quality adds
     * fromSource = that quality (702.11d); shroud: by = any (702.18a). [hexproof] (m19): a player's hexproof ("You have hexproof.", with
     * [fromSource] hexproof from a quality; CR 702.11c, d), which [TargetableDespiteHexproof] lifts as it does an object's hexproof keyword. */
    @Serializable @SerialName("cant-be-targeted") data class CantBeTargeted(
        val by: ObjectFilter, val fromSource: ObjectFilter? = null, val hexproof: Boolean = false,
    ) : Mechanic
    @Serializable @SerialName("phasing") data object Phasing : KeywordOnly
    /** The affected objects can be the targets of spells and abilities as though they didn't have hexproof (CR 702.11b): the
     * targeting restriction of their hexproof keywords doesn't apply; only for spells and abilities matching [by] when given
     * ("spells and abilities you control", gtc chunk 13). */
    @Serializable @SerialName("targetable-despite-hexproof") data class TargetableDespiteHexproof(val by: ObjectFilter? = null) : Mechanic
    /** The ward abilities of the affected objects don't trigger (CR 702.21a). */
    @Serializable @SerialName("ward-doesnt-trigger") data object WardDoesntTrigger : Mechanic
    /** What this Aura can target as a spell and be attached to (enchant, CR 702.5, 303.4). */
    @Serializable @SerialName("can-enchant") data class CanEnchant(val what: TargetKind) : KeywordOnly
    /** m21: "You can't choose an untapped creature as this spell's target as you cast it": objects matching [what] can't be chosen
     * as this spell's targets as it is cast (CR 601.2c); it stays a legal target if it later matches (CR 608.2b). */
    @Serializable @SerialName("cant-choose-as-target") data class CantChooseAsTarget(val what: ObjectFilter) : Mechanic
    /** What this Equipment or Fortification can be attached to besides the default (CR 301.5). */
    @Serializable @SerialName("can-attach-to") data class CanAttachTo(val what: ObjectFilter) : Mechanic
    // dtk chunk 07
    /** "This Equipment can be attached only to a creature with toughness 4 or greater": it can't be attached to anything that doesn't match
     * [what], on top of the usual rules (CR 301.5, 701.3a, b), and becomes unattached from what no longer does (CR 301.5c, 704.5n). It
     * restricts no targets: an equip ability may still target another creature, and then does nothing. */
    @Serializable @SerialName("can-attach-only-to") data class CanAttachOnlyTo(val what: ObjectFilter) : Mechanic

    // ---- Combat restrictions and requirements (CR 508, 509) ----
    // dft
    /** The affected permanents can't be attacked ("The Aetherspark can't be attacked", CR 508.1b: not chosen as what an attacker attacks). */
    @Serializable @SerialName("cant-be-attacked") data object CantBeAttacked : Mechanic
    /** Can't attack ([target]); [fromDefender]: this restriction is defender's, the one "as though it didn't have
     * defender" lifts (CR 702.3b). */
    @Serializable @SerialName("cant-attack") data class CantAttack(val target: Recipients? = null, val fromDefender: Boolean = false) : Mechanic
    @Serializable @SerialName("cant-block") data class CantBlock(val attackers: ObjectFilter) : Mechanic
    /** "Can't be blocked" (landwalk with its condition). */
    @Serializable @SerialName("cant-be-blocked") data object CantBeBlocked : Mechanic
    /** Can be blocked only by creatures matching [blockers] (flying: creatures with flying or reach; fear;
     * intimidate). */
    @Serializable @SerialName("blocked-only-by") data class CanBeBlockedOnlyBy(val blockers: ObjectFilter) : Mechanic
    /** Can't be blocked by creatures matching [blockers] ("can't be blocked by Walls"). */
    @Serializable @SerialName("cant-be-blocked-by") data class CantBeBlockedBy(val blockers: ObjectFilter) : Mechanic
    /** Can't be blocked except by [count] or more creatures (menace: 2, CR 702.111b). */
    @Serializable @SerialName("minimum-blockers") data class MinimumBlockers(val count: Int) : Mechanic
    // bng chunk 05a
    /** Can't be blocked unless all creatures defending player controls block it: the player defending against this attacker, no other opponent
     * (CR 509.1b). When one of those creatures can't block it, none can. */
    @Serializable @SerialName("blocked-only-by-all") data object BlockedOnlyByAllCreatures : Mechanic
    @Serializable @SerialName("can-block-only") data class CanBlockOnly(val attackers: ObjectFilter) : Mechanic
    /** Can't be blocked by more than [count] creatures. */
    @Serializable @SerialName("maximum-blockers") data class MaximumBlockers(val count: Int) : Mechanic
    /** Can attack as though it didn't have defender. */
    @Serializable @SerialName("attacks-despite-defender") data object CanAttackDespiteDefender : Mechanic
    /** "You may [cost] as this creature attacks. When you do, [then]" (exert, CR 701.43d, 508.1g): an optional cost paid
     * while declaring it as an attacker, with a reflexive trigger. */
    @Serializable @SerialName("as-attacks") data class AsAttacks(val cost: Cost, val then: Instructions? = null) : Mechanic
    /** No more than [count] creatures can attack [target] (or at all) each combat. */
    @Serializable @SerialName("maximum-attackers") data class MaximumAttackers(val count: Int, val target: Recipients? = null) : Mechanic
    /** "Creatures can't attack [target] unless their controller pays [cost] for each" (CR 508.1h). The static ability's
     * `affects` is the creatures restricted (as for [MaximumAttackers] and [CantAttack]); [target] what they attack. */
    @Serializable @SerialName("attack-cost") data class AttackCost(val cost: Cost, val target: Recipients? = null) : Mechanic {
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** "Creatures can't block [attackers] unless their controller pays [cost] for each" (CR 509.1d): the static ability's
     * `affects` is the creatures restricted; [attackers] what they block (any attacker when null). */
    @Serializable @SerialName("block-cost") data class BlockCost(val cost: Cost, val attackers: ObjectFilter? = null) : Mechanic {
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** Can block [count] additional creatures each combat. */
    @Serializable @SerialName("can-block-additional") data class CanBlockAdditional(val count: Int) : Mechanic {
        override val stacking: Stacking get() = Stacking.Additive
    }
    @Serializable @SerialName("can-block-any-number") data object CanBlockAnyNumber : Mechanic
    // dtk chunk 08a
    /** Can block creatures matching [attackers] as though it had reach ("This creature can block Dragons as though it had reach"): what says that only
     * creatures with reach (or flying) can block such a creature lets it block too (CR 609.4, 702.9b); it doesn't have reach (CR 702.17). */
    @Serializable @SerialName("can-block-as-though-reach") data class CanBlockAsThoughReach(val attackers: ObjectFilter) : Mechanic
    // rna chunk 07a
    /** It adapts as though it had no +1/+1 counters on it: its adapt puts the counters even when it has some (CR 701.46a). From an effect
     * with uses ("The next time target creature adapts this turn, …", [Effect.ApplyMechanics.uses] 1) it applies to its next adapt, counters
     * or not, and that adapt uses it up. */
    @Serializable @SerialName("adapts-as-though-no-counters") data object AdaptsAsThoughNoCounters : Mechanic
    /** Can't attack alone: it can be declared as an attacker only with another attacker (CR 506.5, 508.1c). */
    @Serializable @SerialName("cant-attack-alone") data object CantAttackAlone : Mechanic
    // dgm
    /** Can only attack alone: it can't be declared as an attacker together with another attacker (CR 506.5, 508.1c). */
    @Serializable @SerialName("can-only-attack-alone") data object CanOnlyAttackAlone : Mechanic
    /** Can't block alone: it can be declared as a blocker only with another blocker (CR 506.5, 509.1b). */
    @Serializable @SerialName("cant-block-alone") data object CantBlockAlone : Mechanic
    /** "Attacks each combat if able" (CR 508.1d); [target]: attacks that player or permanent if able. */
    @Serializable @SerialName("must-attack") data class MustAttack(
        val target: Recipients? = null,
        // khm
        /** "Attacks a player other than [playerOtherThan] if able" (Kardur: "attack a player other than you if able"): a requirement met only by
         * attacking a player who isn't one of these (a planeswalker or battle doesn't meet it, CR 508.1d). */
        val playerOtherThan: Players? = null,
    ) : Mechanic
    // xln
    /** A requirement on the players the static ability affects (Trove of Temptation, "Each opponent must attack you or a planeswalker you
     * control with at least one creature each combat if able"): an affected player's declaration of attackers obeys it when at least one
     * creature they control attacks one of [target]; their other creatures may attack anything or nothing (CR 508.1d). [target] reads "you"
     * as the ability's controller. One requirement per instance, however many creatures attack. */
    @Serializable @SerialName("must-attack-with-a-creature") data class MustAttackWithACreature(val target: Recipients) : Mechanic
    @Serializable @SerialName("must-block") data class MustBlock(val attackers: ObjectFilter) : Mechanic
    // frf chunk 10h
    /** "You choose how those creatures block" (Brutal Hordechief), on the players whose creatures those are ("creatures your opponents control":
     * your opponents): the effect's controller, not the affected player, chooses which of the affected player's creatures block and what each of
     * them blocks (CR 509.1a), each time that player declares blockers while the effect lasts. Only who chooses changes: the restrictions and
     * requirements bind the declaration as ever (CR 509.1b, c), a cost to block is the affected player's to pay or not (CR 509.1c, d), and the
     * creatures' controller stays the defending player (CR 802.4a). Of several, the latest works; one whose controller has left the game doesn't. */
    @Serializable @SerialName("you-choose-their-blocks") data object YouChooseTheirBlocks : Mechanic
    /** "Must be blocked if able": a requirement that at least one creature blocks it, when one can (CR 509.1c). */
    @Serializable @SerialName("must-be-blocked") data object MustBeBlocked : Mechanic
    // emn
    /** "Must be blocked by an Eldrazi if able": a requirement that at least one creature matching [blockers] blocks it, when one can (CR
     * 509.1c); other creatures may block it too, or instead when none matching can. */
    @Serializable @SerialName("must-be-blocked-by") data class MustBeBlockedBy(val blockers: ObjectFilter) : Mechanic
    /** Assigns combat damage equal to its toughness rather than its power (CR 510.1). */
    @Serializable @SerialName("damage-by-toughness") data object AssignsDamageByToughness : Mechanic
    /** Lethal damage dealt to it is determined by its power rather than its toughness: it is destroyed once the damage marked on
     * it is at least its power (CR 704.5g, 120.6), and so is lethal damage for trample and excess damage (CR 702.19b, 120.4a). */
    @Serializable @SerialName("lethal-damage-by-power") data object LethalDamageByPower : Mechanic
    /** May assign its combat damage as though it weren't blocked (card text; no general rule). */
    @Serializable @SerialName("damage-as-unblocked") data object AssignsDamageAsThoughUnblocked : Mechanic
    /** Assigns no combat damage. */
    @Serializable @SerialName("no-combat-damage") data object AssignsNoCombatDamage : Mechanic
    // fra
    /** With negative power, assigns combat damage as though its power were positive: as much as its power below 0 ("If
     * Loot's power is negative, he assigns combat damage as though his power were positive", CR 510.1a otherwise: none). */
    @Serializable @SerialName("damage-as-though-power-positive") data object AssignsDamageAsThoughPowerPositive : Mechanic
    // eoe
    /** Stations permanents using its toughness rather than its power (CR 702.184c): what [NumericProperty.Stationing] reads. */
    @Serializable @SerialName("stations-with-toughness") data object StationsWithToughness : Mechanic
    // dft
    /** Counts its toughness rather than its power as it is tapped to pay [keyword]'s cost ("This creature saddles Mounts and crews Vehicles
     * using its toughness rather than its power", CR 702.122a, 702.171a): what [NumericProperty.PowerFor] reads. */
    @Serializable @SerialName("uses-toughness-for") data class UsesToughnessFor(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind,
    ) : Mechanic
    /** Counts as though its power were [amount] greater as it is tapped to pay [keyword]'s cost ("This creature saddles Mounts and crews
     * Vehicles as though its power were 2 greater"): what [NumericProperty.PowerFor] reads; instances add up. */
    @Serializable @SerialName("power-greater-for") data class PowerGreaterFor(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind, val amount: Int,
    ) : Mechanic {
        override val stacking: Stacking get() = Stacking.Additive
    }
    // neo
    /** Can't be tapped to pay [keyword]'s cost ("Enchanted permanent can't attack, block, or crew Vehicles": never among the
     * creatures tapped for crew, CR 702.122a; saddle alike, CR 702.171a). */
    @Serializable @SerialName("cant-tap-for") data class CantTapFor(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind,
    ) : Mechanic

    // ---- Permissions, costs and casting (CR 601, 117, 118) ----
    /** May be cast (or activated) at any time it could cast an instant (flash, CR 702.8): the affected objects. */
    @Serializable @SerialName("instant-speed") data object InstantSpeed : Mechanic
    // dmr
    /** A static ability of a permanent spell that functions on the Stack: as the permanent the spell becomes is put onto the
     * battlefield, if [condition] holds of the spell then, it creates a delayed triggered ability ([trigger], [instructions]; CR 608.3g,
     * 603.7a), controlled by the spell's controller: it exists apart from the permanent, so it still triggers if the permanent loses
     * its abilities. In it, [Objects.Self] is the spell and [Objects.SelfAfter] the permanent it becomes (CR 400.7). (Dash, blitz, warp; "If
     * you cast it any time a sorcery couldn't have been cast, the controller of the permanent it becomes sacrifices it at the beginning
     * of the next cleanup step.") [text]: what the delayed trigger says, where it is a keyword's; null: its sentence of the static ability's
     * printed text. */
    @Serializable @SerialName("delayed-trigger-as-enters") data class DelayedTriggerAsEnters(
        val trigger: Trigger, val instructions: Instructions, val condition: Condition? = null, val text: String? = null,
    ) : Mechanic
    /** The affected players may cast spells matching [spells] as though they had flash, from wherever they could cast
     * them (Aluren-style); a permission of players, not of objects. */
    @Serializable @SerialName("cast-as-though-flash") data class CastAsThoughFlash(val spells: ObjectFilter) : Mechanic
    // ltr chunk 01
    /** The affected players may activate their abilities matching [abilities] any time they could cast an instant ("you may
     * activate equip abilities any time you could cast an instant", lifting "only as a sorcery", CR 602.5d); a permission of
     * players, like [CastAsThoughFlash]. */
    @Serializable @SerialName("activate-at-instant-speed") data class ActivateAtInstantSpeed(val abilities: ObjectFilter) : Mechanic
    /**
     * The permission to play or cast cards from [from] ("you may cast ~ from your graveyard", "until end of turn, you may
     * play those cards", "you may look at and play the top card of your library"). [how]: play (lands too, using a land
     * play, CR 305.1), cast (spells only, CR 601) or lands only ([PlayKind.Land]). Which cards: [Static.affects] or the effect's affected objects (for a
     * static ability on the card itself, the card); [resultingSpell] only conditions the spell it becomes ("if the
     * resulting spell is an instant or sorcery", CR 702.34a). [topOnly]: only the top card of a library; [cost] replaces
     * the mana cost (flashback, escape); [then] is where it goes when it leaves the Stack (flashback: exile);
     * [manaAsAnyColor]: mana of any type may be spent for them ("mana of any type can be spent", "as though it were mana of any
     * type": any colour or colorless, so it pays {C} too, CR 106.1b, 609.4b); "as though it were mana of any color" is
     * [manaAsAnyColorOnly]. Timing is the card's own
     * ("as though it had flash" is [InstantSpeed]). The permission belongs to "you" (the ability's or effect's
     * controller), also for cards in an opponent's library or exile.
     */
    @Serializable @SerialName("may-play") data class MayPlay(
        val from: Zone, val how: PlayKind, val resultingSpell: ObjectFilter? = null, val topOnly: Boolean = false,
        val cost: Cost? = null, val withoutPaying: Boolean = false,
        /** At most this many cards this way each turn ("Once during each of your turns, you may cast …", Lurrus). */
        val perTurn: Int? = null,
        /** Paid in addition to its other costs ("by discarding a land card in addition to paying its other costs":
         * retrace, jump-start). */
        val additionalCost: Cost? = null,
        /** Cast transformed (disturb, CR 702.146a). */
        val transformed: Boolean = false,
        /** Where it goes when it leaves the Stack: instead of anywhere other than the battlefield (flashback: exile), or
         * only instead of [thenInsteadOf] ("if that spell would be put into your graveyard, exile it instead"). */
        val then: Destination? = null, val thenInsteadOf: Zone? = null, val manaAsAnyColor: Boolean = false,
        /** Who may play them: [PlayerFilter.You], or "any player may cast" (Aluren). */
        val holder: PlayerFilter,
        /** Only by its [viaAlternative] alternative cost ("cast it from your graveyard using its bestow ability"). With a [cost], that is
         * the keyword's (a card cast for its madness cost as an effect tells its owner they may, [Effect.Cast.keyword]). */
        @Serializable(with = KeywordKindSerializer::class) val viaAlternative: KeywordKind? = null,
        /** What a spell cast with this permission and the permanent it becomes get ("If you cast a spell this way, that
         * creature enters with a finality counter on it", CR 400.7d); [Objects.Affected] in them is that spell (as
         * [Effect.SpellGets]). */
        val spellGets: List<Mechanic> = emptyList(),
        // hob
        /** The permission can be used only while this holds ("you may play them if you control a Wizard"). */
        val condition: Condition? = null,
        // eoe
        /** A spell cast with this permission costs more or less ("Each spell cast this way costs {1} more to cast", CR 601.2f). */
        val costChange: arcanum.api.CostChange? = null,
        /** A land played with this permission enters tapped ("Each land played this way enters tapped", CR 614.1c). */
        val landsEnterTapped: Boolean = false,
        // mh3
        /** Only colorless mana may be spent as though it were mana of any colour for them ("you may spend colorless mana as
         * though it were mana of any color to cast that spell", CR 609.4b); [manaAsAnyColor] is all mana. */
        val colorlessAsAnyColor: Boolean = false,
        // mom chunk 11
        /** At most this many spells cast with this permission in all, over the whole duration of the effect that grants it
         * ("Until the end of your next turn, you may cast an instant or sorcery spell from among those exiled cards": one, CR 611.2a);
         * snc: lands played with it count too ("you may play one of those cards", CR 305.1). */
        val total: Int? = null,
        // snc fixes
        /** All mana may be spent for them as though it were mana of any colour, but not as though it were colorless ("you may
         * spend mana as though it were mana of any color to cast that spell"): coloured mana doesn't pay {C} (colorless isn't a
         * colour, CR 106.1b, 609.4b); [manaAsAnyColor] is mana of any type. */
        val manaAsAnyColorOnly: Boolean = false,
        // khm chunk 08
        /** Only mana from snow sources may be spent as though it were mana of any colour for them ("you may spend mana from snow
         * sources as though it were mana of any color to cast those spells", CR 609.4b; snow mana, CR 106.3, 107.4h). */
        val snowAsAnyColor: Boolean = false,
        // cr 44
        /** A spell cast with this permission may be cast as though it had flash ("Any player may cast creature spells with mana value 3 or
         * less without paying their mana costs and as though they had flash", CR 601.3b): not one cast another way. */
        val asThoughFlash: Boolean = false,
    ) : Mechanic
    /** "You may pay [cost] rather than pay this spell's mana cost" (CR 118.9). [faceDown]: cast face down as a 2/2 for
     * {3} (morph, disguise, CR 702.37c); the keyword's own cost is paid in the special action that turns it face up.
     * In a static ability of another object, the affected spells get it when that ability's controller casts them ("You
     * may pay {W}{U}{B}{R}{G} rather than pay the mana cost for spells you cast": [ObjectFilter.WasCast]); a card is
     * tested as the spell it becomes as it is cast from where it is (CR 601.2a), so "a spell you cast from exile" is
     * `WasCast(Zone.Exile)`. [perTurn]: that player may use it only that many times each turn ("Once each turn, you may
     * pay {0} rather than pay the mana cost for a spell you cast from exile"), counted on the ability's object.
     * [duringYour] (msh, sneak, CR 702.190a): used only during that step of the caster's turn, any time they could cast
     * an instant then. [from] (eoe, warp, CR 702.185a): only for the card cast from that zone ("you may cast this card from
     * your hand by paying …"), or from a zone a permission names this keyword for ([MayPlay.viaAlternative]: "You may cast
     * this card from your graveyard using its warp ability"). */
    @Serializable @SerialName("alternative-cost") data class AlternativeCost(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind? = null,
        val cost: Cost, val faceDown: Boolean = false, val perTurn: Int? = null,
        val duringYour: TurnStep? = null,
        // eoe
        val from: Zone? = null,
        // mh3
        /** A spell cast by paying it may be cast as though it had flash ("If you cast a spell this way, you may cast it as though it
         * had flash", CR 601.3c). */
        val flash: Boolean = false,
        // snc fixes
        /** Only mana whose source matches it may be spent on the cost when the spell is cast this way ("Spend only mana produced by
         * Treasures to cast it this way"): the source of each mana (CR 106.3) as it is now, or as it last existed once it has left. */
        val manaFrom: ObjectFilter? = null,
        // eld chunk 04b
        /** "You may cast spells … without paying their mana costs" with no zone named: the alternative cost is to pay nothing, [cost] empty
         * (CR 118.9), for a spell cast from any zone its caster may cast it from, also under another permission (CR 601.2a); the spell was
         * cast without paying its mana cost. */
        val withoutPaying: Boolean = false,
    ) : Mechanic
    /** "As an additional cost to cast this spell, …" (CR 601.2f); [optional]/[repeatable] for kicker/multikicker;
     * [times] for a cost paid a computed number of times (escalate: once per mode beyond the first). */
    @Serializable @SerialName("additional-cost") data class AdditionalCost(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind? = null,
        val cost: Cost, val optional: Boolean = false, val repeatable: Boolean = false, val times: Value? = null,
        // tdm
        /** Paying it lets the spell be cast as though it had flash (CR 702.8a): cast when only an instant could be, the cost must be paid
         * ("You may cast this spell as though it had flash if you behold a Dragon as an additional cost to cast it"). */
        val flash: Boolean = false,
        // dmu
        /** Paid, the spell costs this much less, and only of these colours: a symbol the cost lacks reduces nothing, not generic mana
         * (the Defilers: "Those spells cost {W} less to cast if you paid life this way. This effect reduces only the amount of white mana
         * you pay", overriding CR 118.7b, c; reduced as the total cost is determined, CR 601.2f). */
        val reducesBy: ManaCost? = null,
    ) : Mechanic
    /** Some of the spell's mana may be paid another [way] (delve, convoke, improvise; CR 702.66a, 702.51a). */
    @Serializable @SerialName("pay-mana-by") data class PayManaBy(val way: ManaPaymentWay) : Mechanic
    // dmu
    /** Activated abilities of the affected objects ([manaAbilitiesOnly]: only their mana abilities) cost [cost] more to activate, paid in addition
     * to their other costs ("Mana abilities of this land cost an additional 1 life to activate", CR 602.2b, 601.2f). */
    @Serializable @SerialName("additional-activation-cost") data class AdditionalActivationCost(val cost: Cost, val manaAbilitiesOnly: Boolean = false) : Mechanic
    /** "You can't spend mana to cast this spell." */
    @Serializable @SerialName("cant-spend-mana") data object CantSpendMana : Mechanic
    /** "X can't be [lessThan − 1]" ("X can't be 0", CR 107.3). [castWith] (mid): only when the spell is cast with that keyword's
     * permission or alternative cost ("Flashback—{3}{R}, Remove X loyalty counters …. If you cast this spell this way, X can't be 0."). */
    @Serializable @SerialName("x-at-least") data class XAtLeast(
        val min: Int,
        @Serializable(with = KeywordKindSerializer::class) val castWith: KeywordKind? = null,
    ) : Mechanic
    // m12
    /** "Spend only black mana on X." ("black and/or red") of a spell: each mana paid for the {X} of its cost, whichever cost it is cast for, must be of one
     * of these [colors] (CR 107.3a, 601.2h). X stays generic mana (CR 107.4b), so a reduction by generic mana reduces it (CR 118.7a). An activated
     * ability's cost says it itself ([CostPart.Mana.xColors]). */
    @Serializable @SerialName("x-paid-with") data class XPaidWith(val colors: List<Color>) : Mechanic
    // ecl
    /** "X can't be greater than [max]" (CR 107.3a): the X chosen for this spell, worked out as the choice is made ("the greatest
     * toughness among creatures you control"). */
    @Serializable @SerialName("x-at-most") data class XAtMost(val max: Value) : Mechanic
    /** Splice onto [onto] (CR 702.47a): as you cast such a spell you may reveal this card and pay [cost]; the spell gains
     * this card's instructions. Functions in the hand. */
    @Serializable @SerialName("splice-onto") data class SpliceOnto(val onto: ObjectFilter, val cost: Cost) : Mechanic
    /** Has the activated abilities of [objects] (layer 6), loyalty abilities too unless [exceptLoyalty]; their triggered abilities too
     * when [triggered] ("has all activated and triggered abilities of the last chosen card", tla). */
    @Serializable @SerialName("gain-abilities-of") data class GainAbilitiesOf(
        val objects: Objects, val exceptLoyalty: Boolean = false,
        // tla
        val triggered: Boolean = false,
        // ltr chunk 13
        /** Not their mana abilities ("all activated abilities of lands your opponents control except mana abilities", CR 605.1a). */
        val exceptMana: Boolean = false,
        // rvr chunk 05
        /** Only their loyalty abilities ("has all loyalty abilities of all other planeswalkers on the battlefield", CR 606.2). */
        val onlyLoyalty: Boolean = false,
        // lci
        /** Each of those abilities may be activated only this many times each turn ("You may activate each of those abilities only once each
         * turn", CR 602.5b). */
        val perTurn: Int? = null,
        // neo
        /** Instead of their activated abilities, each of their keyword abilities of these kinds, every instance as it is ("As long as a card exiled
         * with this Equipment has flying, equipped creature has flying. The same is true for … protection …": each protection a card has, its
         * quality included, CR 702.16a; a "hexproof from" is a hexproof ability, CR 702.11e). */
        val onlyKeywords: List<@Serializable(with = KeywordKindSerializer::class) KeywordKind>? = null,
        // hou chunk 06
        /** With [onlyKeywords]: the keyword abilities [objects] have as the effect is created, each instance as it is, kept for the effect's
         * duration ("this creature gains flying until end of turn if you control a creature with flying. The same is true for …": determined
         * as the ability resolves, a "hexproof from" variant included, CR 608.2h, 611.2c, 702.11d). dka: without [onlyKeywords], likewise the activated
         * abilities they have then, or had as they last existed ("this creature gains all activated abilities of that card until end of turn", that card
         * being a spell). */
        val asResolved: Boolean = false,
    ) : Mechanic {
        override val layer: Layer get() = Layer.Ability
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** [label] abilities of the affected objects may be activated [count] times each turn ("can boast twice each turn"). */
    @Serializable @SerialName("label-uses") data class LabelUsesPerTurn(val label: AbilityLabel, val count: Int) : Mechanic
    // msh
    /** [label] abilities of the affected objects that may be activated only once (power-up, exhaust) may be activated [count]
     * more times ("Each power-up ability of permanents you control can be activated an additional time"). */
    @Serializable @SerialName("label-additional-uses") data class LabelAdditionalUses(val label: AbilityLabel, val count: Int) : Mechanic
    // dft
    /** [label] abilities of the affected objects may be activated as though they hadn't been activated ("you may activate exhaust abilities
     * as though they haven't been activated", CR 702.177b): their "activate only once" doesn't stop them while this applies. */
    @Serializable @SerialName("as-though-not-activated") data class AsThoughNotActivated(val label: AbilityLabel) : Mechanic
    /** Spells or abilities matching [what] cost more or less by [change] (CR 601.2f, 118.7); abilities by keyword with
     * [ObjectFilter.HasKeyword] ("equip abilities cost {1} less"). [minimum]: the mana, every symbol counted, a reduction can't take the
     * cost below (0: no minimum; 1: "This effect can't reduce the mana in that cost to less than one mana", CR 118.7). The change's
     * count may name the spell or ability being paid for as [Objects.Tested] ("{1} less for each of the chosen colors it is"). */
    @Serializable @SerialName("cost-change") data class CostChange(
        val what: ObjectFilter, val change: arcanum.api.CostChange, val minimum: Int = 0,
        // afr chunk 10
        /** A reduction that "reduces only the amount of colored mana you pay": each coloured symbol of [change] takes off one mana of its
         * colour, never generic mana for a colour the cost lacks (unlike CR 118.7b, c). */
        val coloredOnly: Boolean = false,
    ) : Mechanic {
        override val stacking: Stacking get() = Stacking.Independent
    }
    // otj
    /** Spells matching [what] cost an additional [cost] to cast ("Spells your opponents cast that target this creature cost an additional
     * 3 life to cast"): a cost increase that isn't mana, part of the total cost (CR 601.2f); a rule like [CostChange]. */
    @Serializable @SerialName("additional-cost-of") data class AdditionalCostOf(val what: ObjectFilter, val cost: Cost) : Mechanic {
        override val stacking: Stacking get() = Stacking.Independent
    }
    @Serializable @SerialName("cant-be-countered") data object CantBeCountered : Mechanic
    // m12
    /** The affected spells can't be countered by spells or abilities matching [by] ("Spells you control can't be countered by blue or black spells this turn",
     * CR 101.2), matched against what would counter them as it resolves (CR 701.6a): "spells" isn't an ability of one (CR 113.9). */
    @Serializable @SerialName("cant-be-countered-by") data class CantBeCounteredBy(val by: ObjectFilter) : Mechanic
    // sos
    /** The affected spells can't be copied ("This spell can't be copied."): an effect that would copy one creates no copy (CR 707.10). */
    @Serializable @SerialName("cant-be-copied") data object CantBeCopied : Mechanic
    /** Activated abilities of the affected objects can't be activated; [manaAbilities] false keeps mana abilities
     * ("unless they're mana abilities"). */
    @Serializable @SerialName("cant-be-activated") data class CantBeActivated(val manaAbilities: Boolean) : Mechanic
    /** The affected permanents can't be regenerated: regeneration shields don't apply to them (CR 701.19c). */
    @Serializable @SerialName("cant-be-regenerated") data object CantBeRegenerated : Mechanic
    /** The affected face-down permanents can't be turned face up: neither by a special action (CR 116.2b, 701.40b) nor by an
     * effect. */
    @Serializable @SerialName("cant-be-turned-face-up") data object CantBeTurnedFaceUp : Mechanic
    /** The affected permanents can't transform (and so can't convert) by any effect or by day and night (CR 701.27, 701.28g, 101.2). */
    @Serializable @SerialName("cant-transform") data object CantTransform : Mechanic
    /** When the card itself may be cast ("Cast this spell only during combat", "only if …"); prohibitions on other spells
     * are [CantCast]. */
    @Serializable @SerialName("cast-restriction") data class CastRestriction(val timing: Timing? = null, val condition: Condition? = null) : Mechanic
    /** The affected players can't cast spells matching [spells] ("Your opponents can't cast noncreature spells", "can't
     * cast more than one spell each turn" with a condition on [Players.Affected]); [Objects.Tested] is the spell. */
    @Serializable @SerialName("cant-cast") data class CantCast(val spells: ObjectFilter) : Mechanic
    // rvr chunk 04
    /** The affected players can cast spells matching [spells] only any time they could cast a sorcery ("Each opponent can cast spells only
     * any time they could cast a sorcery"): with priority, in their main phase, with an empty Stack, flash or not, and so never while
     * another spell or ability resolves (CR 307.5); [Objects.Tested] is the spell. */
    @Serializable @SerialName("cast-only-as-sorcery") data class CastOnlyAsSorcery(val spells: ObjectFilter) : Mechanic
    // rvr chunk 05
    /** The affected players can't play lands matching [lands] ("Your opponents can't play land cards from graveyards", CR 305.1, 101.2);
     * casting is [CantCast]. */
    @Serializable @SerialName("cant-play-lands") data class CantPlayLands(
        val lands: ObjectFilter,
        // bfz sweep
        /** "Can't play lands": the land played is judged, with the face it is played with up, so the land face of a modal double-faced card counts
         * whatever its front face is (CR 712.9). False for "land cards": the card as it is where it is, its front face only. */
        val asPlayed: Boolean = false,
    ) : Mechanic
    /** The affected permanents can't be sacrificed. */
    @Serializable @SerialName("cant-be-sacrificed") data object CantBeSacrificed : Mechanic
    // trk
    /** The affected creatures can't be returned to their owner's hand to pay a beam me up cost (CR 702.196b). */
    @Serializable @SerialName("cant-be-beamed-up") data object CantBeBeamedUp : Mechanic
    /** "Permanents can't phase in": a game rule while it applies; phased-out permanents stay phased out, in untap steps and when an effect
     * would phase them in (CR 702.26c, 101.2). */
    @Serializable @SerialName("permanents-cant-phase-in") data object PermanentsCantPhaseIn : Mechanic
    // m21 chunk 03b
    /** The affected permanents can't phase in ("Until the end of your next turn, they can't phase in"): while it lasts, phased-out ones
     * stay phased out, in their controllers' untap steps and when an effect would phase them in (CR 702.26a, 702.26c). Made by a resolving
     * ability for the permanents it phased out, it names them, phased out as they are (CR 702.26e). */
    @Serializable @SerialName("cant-phase-in") data object CantPhaseIn : Mechanic
    // thb chunk 08a
    /** The affected players' devotion to each color and each combination of colors is increased by [amount] ("Your devotion to each color
     * and each combination of colors is increased by one", CR 700.5a: counted with the effects that modify devotion, as the permanents are
     * after copy, control and text-changing effects). */
    @Serializable @SerialName("devotion-increase") data class DevotionIncrease(val amount: Int) : Mechanic {
        override val stacking: Stacking get() = Stacking.Additive
    }
    // inr chunk 09
    /** The affected permanents can't be sacrificed because of a spell or ability whose controller matches [controllers], seen
     * from this ability's controller (Sigarda, Host of Herons: "Spells and abilities your opponents control can't cause you to
     * sacrifice permanents" is [PlayerFilter.Opponent] on the permanents you control). A permanent that can't be sacrificed
     * isn't (CR 701.21a). The costs such a spell or ability contains ("unless you sacrifice", "you may sacrifice … If you do", ward, a cost to attack) are its
     * instructions too, so they can't be paid with it (CR 118.1, 614.17b); costs of its controller's own spells and abilities aren't caused by an opponent. */
    @Serializable @SerialName("cant-be-sacrificed-by") data class CantBeSacrificedBy(val controllers: PlayerFilter) : Mechanic
    // war chunk 05
    /** The affected players can't be made to discard cards by a spell or ability whose controller matches [controllers], seen from the
     * controller of the ability giving it (Tamiyo, Collector of Tales: "Spells and abilities your opponents control can't cause you to
     * discard cards" is [PlayerFilter.Opponent] on you): such a discard instruction discards none of their cards, the rest of it still
     * happens (CR 701.9a, 101.2, 609.3). A cost such a spell or ability contains ("unless you discard a card", ward) is its instruction too, so a discard can't
     * pay it (CR 118.1, 614.17b); the costs of their own spells and abilities and the discard to hand size (CR 514.1) aren't caused by it. */
    @Serializable @SerialName("cant-be-made-to-discard-by") data class CantBeMadeToDiscardBy(val controllers: PlayerFilter) : Mechanic
    /** The affected players can't draw more than [count] cards each turn. */
    @Serializable @SerialName("max-draws") data class MaxDrawsPerTurn(val count: Int) : Mechanic
    // war fixes
    /** "You may reveal the first card you draw each turn as you draw it" (CR 701.20a, 121.1): as an affected player draws the first card
     * they draw in a turn, they may reveal it. On an object itself, working in the hand: that card as it is drawn, if it's the first card
     * its owner draws in the turn (miracle, CR 702.94a). A draw outside a turn (the opening hand, CR 103.5) is no such draw. The reveal is
     * this ability's: only a triggered ability of the same object "Whenever you reveal … this way" triggers on it
     * ([EventPattern.Reveal.thisWay], CR 603.11, 607.2h); several such abilities each offer it, each asked (CR 701.20c).
     *
     * jou: "Reveal the first card you draw on each of your turns": [mandatory], revealed without a choice (CR 701.20a); [yourTurnsOnly], only
     * the first card drawn in a turn of the affected player's own (CR 102.1). */
    @Serializable @SerialName("reveal-first-draw") data class RevealFirstDraw(val mandatory: Boolean = false, val yourTurnsOnly: Boolean = false) : Mechanic
    // war chunk 03
    /** The affected players can't search a library (CR 701.23, 101.2): such a search doesn't happen, so they see none of its cards, find
     * nothing and it isn't searched for "whenever a player searches"; the rest of the instruction (a shuffle) still happens (CR 609.3).
     * [ownLibraryOnly]: only their own library; [onlyCausedByThemselves]: only when the spell or ability making them search is one they
     * control (Ashiok, Dream Render: "Spells and abilities your opponents control can't cause their controller to search their library"
     * is both, on each opponent). */
    @Serializable @SerialName("cant-search-libraries") data class CantSearchLibraries(
        val ownLibraryOnly: Boolean = false, val onlyCausedByThemselves: Boolean = false,
    ) : Mechanic
    /** [count] additional land plays each turn; null: any number (CR 305.2). znr chunk 07b: [amount] more, a number an effect fixes as it
     * resolves ("You may play X additional lands this turn", CR 608.2h). */
    @Serializable @SerialName("extra-land-plays") data class ExtraLandPlays(val count: Int?, val amount: Value? = null) : Mechanic {
        override val stacking: Stacking get() = Stacking.Additive
    }
    /** The affected players may spend mana as though it were mana of any colour (for everything they pay). */
    @Serializable @SerialName("spend-mana-as-any-color") data class SpendManaAsAnyColor(
        /** Only when paying for spells or abilities matching this ("to activate abilities of creatures you control"). */
        val onlyFor: ObjectFilter? = null,
        // fdn
        /** "Mana of any type": also as though it were colorless mana (CR 118.14, 609.4b: "You can spend mana of any type to cast
         * creature spells"). */
        val anyType: Boolean = false,
    ) : Mechanic
    /** May look at [objects] ("you may look at the top card of your library any time"); [reveal]: it's revealed to all
     * instead ("play with the top card of your library revealed"). [by]: given to a card, who may look at it now (cr 40: "The player who controls the
     * permanent that exiled this card may look at this card in the exile zone", CR 702.75a); null: the controller of what gives it. */
    @Serializable @SerialName("may-look-at") data class MayLookAt(val objects: Objects, val reveal: Boolean = false, val by: Players? = null) : Mechanic
    // otj
    /** The affected cards' [keyword] abilities function in [zone] too, not only where that keyword works ("You may plot nonland cards
     * from the top of your library", CR 702.170f, 113.6): its special action is taken from there, the card moving from that zone as
     * it is. [topOnly]: only the top card of a library. */
    @Serializable @SerialName("keyword-functions-in") data class KeywordFunctionsIn(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind, val zone: Zone, val topOnly: Boolean = false,
    ) : Mechanic
    /** Damage matching [event] can't be prevented (CR 615.12); replacement effects still apply. */
    @Serializable @SerialName("damage-cant-be-prevented") data class DamageCantBePrevented(val event: EventPattern) : Mechanic

    // ---- Player and game rules ----
    @Serializable @SerialName("cant-gain-life") data object CantGainLife : Mechanic
    // mh3
    /** The affected player can't lose life (CR 119.8): damage dealt to them doesn't reduce their life total, and they can't pay more than 0
     * life (CR 119.4b). With [CantGainLife]: "your life total can't change". */
    @Serializable @SerialName("cant-lose-life") data object CantLoseLife : Mechanic
    @Serializable @SerialName("cant-lose-game") data object CantLoseGame : Mechanic
    // afr
    /** The affected player can't do the keyword action [action] (CR 101.2): when they would, they don't, and it isn't done. With a
     * condition on the static: "Each opponent can't venture into the dungeon more than once each turn" (CR 701.49). */
    @Serializable @SerialName("cant-do-keyword-action") data class CantDoKeywordAction(val action: KeywordActionKind) : Mechanic
    // one chunk 07
    /** The affected players can't get counters of [kind] ("you can't get additional poison counters this turn", CR 122.1, 101.2): putting
     * them on such a player does nothing. */
    @Serializable @SerialName("cant-get-counters") data class CantGetCounters(val kind: CounterKind) : Mechanic
    /** The affected player can't win the game by an effect (CR 104.2b); being the last player left still wins (CR 104.2a). */
    @Serializable @SerialName("cant-win-game") data object CantWinGame : Mechanic
    @Serializable @SerialName("no-maximum-hand-size") data object NoMaximumHandSize : Mechanic
    // mid
    /** The affected player draws [count] cards during the draw step of each player matching [of] (judged from the affected player:
     * "You draw a card during each opponent's draw step"), right after that step's turn-based draw and without using the Stack
     * (CR 504.1, 504.2); a skipped draw step draws nothing (CR 103.8a). */
    @Serializable @SerialName("draws-during-draw-steps") data class DrawsDuringDrawSteps(val of: PlayerFilter, val count: Int = 1) : Mechanic
    // tla
    /** The affected players don't lose unspent mana of [colors] as steps and phases end ("you don't lose unspent red mana as steps and
     * phases end", CR 106.4). */
    @Serializable @SerialName("keeps-unspent-mana") data class KeepsUnspentMana(val colors: List<Color>) : Mechanic
    /** Mana the affected players would lose as steps and phases end becomes [color] instead (null: colorless, CR 106.1b) and stays in their mana
     * pool ("If you would lose unspent mana, that mana becomes red instead", CR 106.4, 614.1a). */
    @Serializable @SerialName("unspent-mana-becomes") data class UnspentManaBecomes(val color: Color?) : Mechanic
    @Serializable @SerialName("maximum-hand-size") data class MaximumHandSizeChange(val change: Int) : Mechanic {
        override val stacking: Stacking get() = Stacking.Additive
    }
    /** The affected players skip each of their [step]s ("Skip your untap step.", CR 500.11, 614.10); from [Effect.ApplyMechanics] with uses,
     * only that many of them, the next ones ("That player skips their next untap step.", CR 614.10a). */
    @Serializable @SerialName("skip-step") data class SkipStep(val step: TurnStep) : Mechanic
    // m12
    /** The affected players skip each of their combat phases, all its steps (CR 500.11, 506.1, 614.10), an additional one too; from
     * [Effect.ApplyMechanics] with uses, only that many of them, the next ones ("Target opponent skips their next combat phase.", CR 614.10a). A
     * combat phase that has begun is no longer skipped. */
    @Serializable @SerialName("skip-combat-phase") data object SkipCombatPhase : Mechanic
    // ktk
    /** The affected players skip each extra turn they would begin ("If a player would begin an extra turn, that player skips that turn
     * instead.", CR 500.7, 500.11, 614.10): it never begins, and nothing scheduled for it happens; their other turns are as usual. */
    @Serializable @SerialName("skip-extra-turns") data object SkipExtraTurns : Mechanic
    /** "If [event] causes a triggered ability of [sources] to trigger, it triggers an additional time" (CR 603.2d); [event]
     * null: whatever event ("If a triggered ability of a permanent you control triggers"). */
    @Serializable @SerialName("triggers-additional-time") data class TriggersAdditionalTime(
        val event: EventPattern?, val sources: ObjectFilter,
    ) : Mechanic {
        override val stacking: Stacking get() = Stacking.Independent
    }
    @Serializable @SerialName("doesnt-untap") data object DoesntUntap : Mechanic
    // mkm
    /** In its controller's untap step, that player may choose not to untap the affected permanent ("You may choose not to untap
     * this creature during your untap step", CR 502.3: the active player determines which permanents untap). */
    @Serializable @SerialName("may-choose-not-to-untap") data object MayChooseNotToUntap : Mechanic
    // ltr chunk 03
    /** In its controller's untap step the affected permanent doesn't untap as usual: a counter of [kind] is removed from it instead, and
     * if one was, it untaps ("If this creature would untap during your untap step, remove a +1/+1 counter from it instead. If you do,
     * untap it.", CR 614.1a, 502.3). */
    @Serializable @SerialName("untap-replaced-by-removing-counter") data class UntapReplacedByRemovingCounter(val kind: CounterKind) : Mechanic
    // fin
    /** "Damage isn't removed from this creature during cleanup steps" (CR 514.2): the affected permanents keep their marked damage. */
    @Serializable @SerialName("keeps-damage") data object DamageNotRemovedInCleanup : Mechanic
    // msh
    /** The affected permanents can't become untapped: not in an untap step and not by any effect ("can't become untapped"). */
    @Serializable @SerialName("cant-become-untapped") data object CantBecomeUntapped : Mechanic
    // mkm
    /** The affected permanents can't get [mark] ("can't become suspected", CR 701.60a): an effect that would give it to them does nothing for
     * them; taking it off still works. */
    @Serializable @SerialName("cant-become-marked") data class CantBecomeMarked(val mark: ObjectMark) : Mechanic
    /** The affected objects' abilities may be activated as though they had haste ({T} and {Q} in their costs, CR 302.6);
     * attacking still needs haste ("You may activate abilities of creatures you control as though those creatures had
     * haste"). */
    @Serializable @SerialName("abilities-ignore-summoning-sickness") data object AbilitiesIgnoreSummoningSickness : Mechanic
    /** The affected permanents untap during each other player's untap step too (CR 502.3). */
    @Serializable @SerialName("untaps-during-other-untap-steps") data object UntapsDuringOtherUntapSteps : Mechanic
    // mh3 fixes
    /** The affected players may pay 2 life rather than pay each {[color]} mana symbol in a cost ("For each {B} in a cost, you may pay 2
     * life rather than pay that mana"): only the plain coloured symbol, not a hybrid one (CR 107.4e, 601.2h); unlike Phyrexian mana it
     * changes no cost (CR 107.4f). */
    @Serializable @SerialName("pay-life-for-mana") data class PayLifeForMana(val color: Color) : Mechanic
    // dmu fixes
    /** The affected players can't pay life toward the cost of a spell they cast or an ability they activate ("Players can't pay life to cast
     * spells or to activate abilities that aren't mana abilities"): no Phyrexian or other mana symbol paid with life and no life in a cost
     * (CR 119.4, 601.2h, 602.2b); with [exceptManaAbilities] a mana ability's cost still may be (CR 605.1a). Life paid otherwise ("unless
     * that player pays 3 life") is unaffected. */
    @Serializable @SerialName("cant-pay-life-to-cast-or-activate") data class CantPayLifeToCastOrActivate(val exceptManaAbilities: Boolean = false) : Mechanic
    // znr chunk 07b
    /** The affected players can't sacrifice permanents matching [permanents] toward the cost of a spell they cast or an ability they
     * activate ("Players can't pay life or sacrifice nonland permanents to cast spells or activate abilities"): such a permanent can't be
     * chosen for, or be the source sacrificing itself as, a cost (CR 601.2h, 602.2b, 118.3); with [exceptManaAbilities] a mana ability's cost
     * still may (CR 605.1a). Sacrifices otherwise (an effect, "unless that player sacrifices") are unaffected. */
    @Serializable @SerialName("cant-sacrifice-to-cast-or-activate") data class CantSacrificeToCastOrActivate(val permanents: ObjectFilter,
        val exceptManaAbilities: Boolean = false) : Mechanic
    /** The affected players can't untap more than [max] permanents matching [filter] during their untap steps ("Players can't untap more
     * than one nonbasic land during their untap steps"): the active player chooses which of those untap (CR 502.3). */
    @Serializable @SerialName("untap-limit") data class UntapLimit(val max: Int, val filter: ObjectFilter) : Mechanic {
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** The affected players don't lose the game for having 0 or less life (CR 704.5a doesn't apply to them). */
    @Serializable @SerialName("no-loss-for-zero-life") data object NoLossForZeroLife : Mechanic
    /** The affected players' maximum hand size is [value] (CR 402.2), instead of seven. */
    @Serializable @SerialName("maximum-hand-size-is") data class MaximumHandSize(val value: Value) : Mechanic {
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** "If this card is in your opening hand, you may begin the game with it on the battlefield" (CR 103.6a): an
     * opening-hand action, taken after mulligans; works in the hand. */
    @Serializable @SerialName("may-begin-on-battlefield") data object MayBeginOnBattlefield : Mechanic
    // mh3 fixes
    /** "You may reveal this card from your opening hand. If you do, [instructions]" (CR 103.6b): an opening-hand action, taken after
     * mulligans; its owner reveals the card and [instructions] happen (usually a delayed trigger "at the beginning of your first upkeep",
     * CR 603.7); works in the hand. */
    @Serializable @SerialName("opening-hand-reveal") data class OpeningHandReveal(val instructions: Instructions) : Mechanic
    /** "Any time you could mulligan and this card is in your hand, you may [instructions]" (CR 103.5b): an action its owner may
     * take where they would declare whether they take a mulligan, then they declare; works in the hand. */
    @Serializable @SerialName("when-you-could-mulligan") data class WhenYouCouldMulligan(val instructions: Instructions) : Mechanic
    /** A dungeon's "You can't enter this dungeon unless you "venture into [quality]."" (CR 701.49d): only venturing into [quality]
     * brings it into the game, never a plain venture into the dungeon; works outside the game. */
    @Serializable @SerialName("only-venture-into") data class OnlyVentureInto(val quality: ObjectFilter) : Mechanic
    /** The affected players' starting hand size is changed by [change] (CR 103.5: "some effects can modify a player's starting
     * hand size", 103.5a); read as the game starts, from objects in the command zone (a conspiracy, a vanguard). */
    @Serializable @SerialName("starting-hand-size") data class StartingHandSize(val change: Int) : Mechanic {
        override val stacking: Stacking get() = Stacking.Additive
    }
    // fra
    /** "A deck can have any number of cards named ~" (CR 100.2a): a deck-construction rule, nothing during a game. */
    @Serializable @SerialName("any-number-in-deck") data object AnyNumberInDeck : Mechanic
    // ltr chunk 06
    /** "A deck can have up to [count] cards named ~" (CR 100.2a): a deck-construction rule, nothing during a game. */
    @Serializable @SerialName("up-to-in-deck") data class UpToInDeck(val count: Int) : Mechanic
    /** The affected planeswalkers aren't put into their owners' graveyards for having 0 loyalty (CR 704.5i doesn't apply to
     * them). */
    @Serializable @SerialName("no-graveyard-for-zero-loyalty") data object NoGraveyardForZeroLoyalty : Mechanic
    /** The "legend rule" (CR 704.5j) doesn't apply to the affected permanents. */
    @Serializable @SerialName("legend-rule-doesnt-apply") data object LegendRuleDoesntApply : Mechanic
    /** The affected players can't activate abilities matching [abilities] ([ObjectFilter.AbilityOf]: "can't activate
     * abilities that aren't mana abilities", split second, CR 702.61a); for players what [CantCast] is for spells. */
    @Serializable @SerialName("cant-activate") data class CantActivate(val abilities: ObjectFilter) : Mechanic
    /** Loyalty abilities of the affected permanents may be activated on any player's turn any time their controller could
     * cast an instant (CR 606.3 otherwise: only as a sorcery); still only once each turn. */
    @Serializable @SerialName("loyalty-at-instant-speed") data object LoyaltyAtInstantSpeed : Mechanic
    // one chunk 10
    /** Loyalty abilities of the affected permanents may be activated [count] times each turn rather than only once ("you may
     * activate loyalty abilities of Kaito twice this turn rather than only once", CR 606.3). */
    @Serializable @SerialName("loyalty-activations") data class LoyaltyActivationsPerTurn(val count: Int) : Mechanic
    // m15 chunk 04
    /** Loyalty abilities of the affected permanents may be activated [count] more times each turn than they otherwise could be ("for each planeswalker
     * you control, you may activate one of its loyalty abilities once this turn as though none of its loyalty abilities have been activated this
     * turn", CR 606.3): each such effect adds its own, on top of [LoyaltyActivationsPerTurn]. */
    @Serializable @SerialName("additional-loyalty-activations") data class AdditionalLoyaltyActivations(val count: Int) : Mechanic
    /** The affected cards can't enter the battlefield ("Permanent cards in graveyards can't enter the battlefield"): an effect that would
     * put one there leaves it where it is (CR 101.2); the affected objects name the zones it applies in. */
    @Serializable @SerialName("cant-enter-battlefield") data object CantEnterBattlefield : Mechanic
    // mh2
    /** For the affected players: loyalty abilities they activate cost an additional [[+amount]] ("Planeswalkers' loyalty abilities you activate cost an
     * additional [+1] to activate"): [amount] more loyalty counters are put on the planeswalker, or that many fewer removed, as the cost is paid
     * (CR 606.4, 601.2f). */
    @Serializable @SerialName("additional-loyalty-cost") data class AdditionalLoyaltyCost(val amount: Int) : Mechanic
    /** "[Event] doesn't cause abilities to trigger" ("Artifacts and creatures entering the battlefield don't cause abilities to
     * trigger", CR 603.2): triggered abilities don't trigger on events matching [event]. Scoped by its event, like
     * [TriggersAdditionalTime]. [sources] when given: only triggered abilities of objects matching it are muted ("Permanents entering don't
     * cause abilities of permanents your opponents control to trigger", one), relative to this ability's controller. */
    @Serializable @SerialName("event-doesnt-trigger") data class EventDoesntTrigger(
        val event: EventPattern,
        // one chunk 08
        val sources: ObjectFilter? = null,
    ) : Mechanic
    // hob
    /** The affected players get [designation] for the rest of the game any time the ability's condition holds and they don't
     * have it (storied, CR 702.195a): a static ability, not a trigger, so it happens at once, and continuous effects are
     * applied again before triggers are checked (702.195c). */
    @Serializable @SerialName("gets-designation") data class GetsDesignation(val designation: Designation) : Mechanic
    /** The affected players may pay [cost] rather than pay the activation cost of abilities matching [abilities]
     * ([ObjectFilter.AbilityOf]; with its source, one object's: "rather than pay ~'s crew cost") they activate (CR 118.9, 602.2b),
     * chosen as each is activated (CR 601.2b); [firstEachTurn]: only for the first such ability each of them activates each turn
     * ("the first equip ability you activate each turn"). */
    @Serializable @SerialName("ability-alternative-cost") data class AbilityAlternativeCost(
        val abilities: ObjectFilter, val cost: Cost, val firstEachTurn: Boolean = false,
    ) : Mechanic

    // ---- Replacement and prevention (CR 614, 615) ----
    /**
     * "If [event] would happen, [instead]" (CR 614). [modify] changes the event instead of replacing it entirely
     * (enters tapped, enters with counters, double the amount). [optional] for "you may". A spell's or ability's
     * replacement of its own effects goes in [Instructions.replacements] (CR 614.15), not here.
     *
     * When several apply to one event (CR 616.1), the affected player (or controller of the affected object) chooses
     * one, it is applied, and the rest are checked again (616.1f): self-replacements are chosen among first, then
     * those that set who controls an entering permanent, then [Modification.EntersAsCopy], then entering transformed,
     * then any other. A shield that is used up ("the next time …", regeneration) is created by an effect with a
     * count ([Effect.ApplyMechanics.uses]); the count lives in the effect object, not here.
     */
    @Serializable @SerialName("replacement") data class Replacement(
        val event: EventPattern,
        val instead: Instructions? = null,
        val modify: List<Modification> = emptyList(),
        val optional: Boolean = false,
        /** A triggered ability linked to this replacement, triggering each time it is applied ("When this card is
         * exiled this way", madness, CR 702.35a, 603.11); [Objects.EventObject] in it is the replaced event's object. */
        val whenApplied: Instructions? = null,
        // woe
        /** It applies only to an event for which [condition] holds, checked as the event would happen with the event as the trigger event
         * ([Value.EventAmount] its amount): "If you would pay life while your library has at least that many cards in it" (CR 614.1a). */
        val condition: Condition? = null,
    ) : Mechanic {
        override val stacking: Stacking get() = Stacking.Independent
    }
    /** Prevent all of the damage matching [event], or [each] of each such damage event ("prevent 1 of that damage",
     * CR 615). Shields with an amount that gets used up are [Effect.PreventDamage]. [additional]: what it also does,
     * immediately after the prevention (CR 615.5: "prevent that damage and each opponent mills that many cards"), with
     * the damage that would have been dealt as the event's amount ([Value.EventAmount]); for damage that can't be
     * prevented it still happens (CR 615.12), but not that of a shield with an amount ([Effect.PreventDamage.additional]). */
    @Serializable @SerialName("prevention") data class Prevention(
        val event: EventPattern, val each: Value? = null,
        // dsk gaps
        val additional: Instructions? = null,
        // rvr
        /** On a shield with an amount ([Effect.PreventDamage.redirectTo]): the damage is dealt to these instead of prevented (CR 614.9). */
        val redirectTo: Recipients? = null,
        // iko
        /** Names the damage this effect actually prevented for [additional] ("put a +1/+1 counter on this creature for each 1 damage prevented
         * this way", read with [Value.Bound]): none of damage that can't be prevented, whose additional effect still happens (CR 615.5, 615.12). */
        val bind: String? = null,
        // bng sweep
        /** "If a source (a creature) would deal damage to you, prevent that damage and …": [additional] is done for the damage of each source to each
         * recipient, also of several that deal it at once (CR 615.10, 510.2). False: once for all the damage dealt at once ("If damage would be dealt
         * to you, …"). */
        val perSource: Boolean = false,
    ) : Mechanic {
        override val stacking: Stacking get() = Stacking.Independent
    }
}

/**
 * An exception to a copy effect ("except it's a 1/1 Bird", "except it isn't legendary"). It becomes part of the copy's
 * copiable values (CR 707.9b), applied in layer 1, so copies of the copy carry it. Not a [Mechanic]: no later layer.
 */
@Serializable
sealed interface CopyException {
    @Serializable @SerialName("name") data class Name(val name: String) : CopyException
    @Serializable @SerialName("types") data class Types(
        val add: List<CardType> = emptyList(), val addSubtypes: List<SubtypeRef> = emptyList(),
        val addSupertypes: List<Supertype> = emptyList(), val removeSupertypes: List<Supertype> = emptyList(),
        /** Replaces the creature types ("except it's a Bird"). */
        val replaceSubtypes: Boolean = false,
        // ltr chunk 13
        /** The copy has only the card types in [add] ("except it's a Food artifact … and it loses all other card types"), and only the
         * subtypes that go with them (CR 205.1b). */
        val replaceTypes: Boolean = false,
    ) : CopyException
    /** Its colours become [colors], or also [colors] when [add] ("in addition to its other colors"). */
    @Serializable @SerialName("colors") data class Colors(val colors: List<ColorRef>, val add: Boolean = false) : CopyException
    @Serializable @SerialName("pt") data class PowerToughness(val power: Int, val toughness: Int) : CopyException
    @Serializable @SerialName("abilities") data class AddAbilities(val abilities: List<Ability>) : CopyException
    /** "Except for its [keyword] ability" (epic, CR 702.50a): the copy doesn't have it. */
    @Serializable @SerialName("without-keyword") data class WithoutKeyword(
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind,
    ) : CopyException
    @Serializable @SerialName("mana-cost") data class ManaCostOf(val cost: ManaCost?) : CopyException
    // gtc chunk 12
    /** "… and it has this ability": the copy also has the ability whose effect made it a copy (CR 707.9a, b). */
    @Serializable @SerialName("this-ability") data object ThisAbility : CopyException
    // bro chunk 03
    /** "… and its power and toughness are equal to this creature's power and toughness": the entering object's own power and
     * toughness (its prototype's when cast prototyped, CR 719.3b), fixed as it enters as a copy (CR 707.9b, 614.12). */
    @Serializable @SerialName("own-pt") data object OwnPowerToughness : CopyException
    // snc fixes
    /** "… and has starting loyalty X": the copy's printed loyalty (CR 707.9b, 306.5b), [loyalty] worked out as the copy is made and kept
     * fixed. */
    @Serializable @SerialName("loyalty") data class Loyalty(val loyalty: Value) : CopyException
    // khm chunk 05
    /** Applies [then] only if the copy, with the exceptions before this one, has the card type [type] ("if it's a creature, it ...
     * has changeling"), judged as the copiable values are made (CR 707.9b). */
    @Serializable @SerialName("if-type") data class IfType(val cardType: CardType, val then: List<CopyException>) : CopyException
    // akh chunk 04
    /** Applies [then] only if the object entering as the copy ([Modification.EntersAsCopy]) has [mark] as it enters: "except if this
     * creature was embalmed, the token has no mana cost, it's white, …" (an embalmed token, CR 702.128b, 707.9b, 614.12). */
    @Serializable @SerialName("if-marked") data class IfMarked(val mark: ObjectMark, val then: List<CopyException>) : CopyException
}

/** Other ways to pay a spell's mana. */
@Serializable
sealed interface ManaPaymentWay {
    /** Exile a card from your graveyard for each generic mana (delve, CR 702.66a). */
    @Serializable @SerialName("exile-from-graveyard") data object ExileFromGraveyard : ManaPaymentWay
    /** Tap an untapped creature you control for each generic mana, or for a coloured mana of its colour (convoke,
     * CR 702.51a). */
    @Serializable @SerialName("tap-creatures") data object TapCreatures : ManaPaymentWay
    /** Tap an untapped artifact you control for each generic mana (improvise, CR 702.126a). */
    @Serializable @SerialName("tap-artifacts") data object TapArtifacts : ManaPaymentWay
    // blb gaps 2
    /** Tap an untapped creature you control rather than pay one mana of any kind ("For each mana in this ability's
     * activation cost, you may tap an untapped creature you control rather than pay that mana"): unlike convoke (CR
     * 702.51a) the creature's colour doesn't matter. Used by [ActivationRules.payManaBy]. */
    @Serializable @SerialName("tap-creatures-for-any-mana") data object TapCreaturesForAnyMana : ManaPaymentWay
    // tla
    /** Tap an untapped artifact or creature you control rather than pay one generic mana of a waterbend cost (CR 701.67a); only for
     * the generic mana of the waterbend cost itself, not other generic mana of the total cost (701.67b). Comes from
     * [CostPart.Waterbend], never written in a definition. */
    @Serializable @SerialName("waterbend") data object Waterbend : ManaPaymentWay
}

/** Whether a permission lets a card be played (lands included), only cast, or only played as a land. */
@Serializable
sealed interface PlayKind {
    /** Played: as a land or cast as a spell ("you may play that card", CR 701.18b). */
    @Serializable @SerialName("play") data object Play : PlayKind
    /** Cast as a spell only, never played as a land (CR 305.9). */
    @Serializable @SerialName("cast") data object Cast : PlayKind
    // cr 43
    /** Played as a land only ("You may play lands from your graveyard", CR 305.1): it lets nobody cast anything, so neither a land card's
     * Adventure (CR 716.3a) nor a land face down for disguise (CR 702.168b). Which face is a land is judged as it is played (a modal
     * double-faced card's back, CR 712.9), so a [Mechanic.MayPlay] with it needs no filter for lands on the cards it affects. */
    @Serializable @SerialName("land") data object Land : PlayKind
}

/** A word a text-changing effect replaces (CR 612.2): a colour word or a basic land type. */
@Serializable
sealed interface TextWord {
    @Serializable @SerialName("color") data class ColorWord(val color: ColorRef) : TextWord
    @Serializable @SerialName("land-type") data class LandType(val subtype: SubtypeRef) : TextWord
}

/** How a replacement effect changes an event (CR 614.1). */
@Serializable
sealed interface Modification {
    @Serializable @SerialName("destination") data class ChangeDestination(
        val to: Destination,
        // mid chunk 10
        /** The replacement's source keeps the object the moved card becomes as card memory under this key, added to what it kept ("If a
         * creature an opponent controls would die, exile it instead." with "creature cards exiled with Gisa": linked abilities, CR
         * 607.2a, 400.7). */
        val remember: String? = null,
        // emn
        /** Its owner reveals the card as it goes there ("reveal that card and put it on top of your library", CR 701.20a): every player sees it,
         * so a discarded card put into a hidden zone keeps its characteristics (CR 701.9c). */
        val reveal: Boolean = false,
    ) : Modification
    @Serializable @SerialName("enters-tapped") data object EntersTapped : Modification
    @Serializable @SerialName("enters-with-counters") data class EntersWithCounters(
        val kind: CounterKind, val amount: Value,
        // rvr chunk 04
        /** Only if the permanent as it will enter matches ("if it's a creature"): its characteristics after the copy effect it enters with, if
         * any (CR 614.12). */
        val ifEntersAs: ObjectFilter? = null,
        // snc chunk 08
        /** In [EntersAsCopy.withCounters] only: only if the object it enters as a copy of matches ("except it enters with a shield counter on
         * it if you control that creature"), as that object is when the replacement applies (CR 614.1c, 707.9b). */
        val ifCopied: ObjectFilter? = null,
    ) : Modification
    @Serializable @SerialName("enters-as-copy") data class EntersAsCopy(
        val of: ObjectFilter, val except: List<CopyException> = emptyList(), val optional: Boolean,
        // spm
        /** Names the object copied, for the replacement's [Mechanic.Replacement.whenApplied] ("When you do, exile that card"). */
        val bind: String? = null,
        // rvr chunk 04
        /** Counters it enters with only when it enters as a copy ("except it enters with an additional +1/+1 counter on it if it's a
         * creature"): not copiable values, but part of the same replacement (CR 614.1c, 707.9b). */
        val withCounters: List<EntersWithCounters> = emptyList(),
        // lci
        /** "enter tapped as a copy of": tapped only if it enters as a copy (CR 614.1c, 707.9). */
        val tapped: Boolean = false,
        // mh3
        /** How long the copy effect lasts ("As this artifact enters, you may have it become a copy of any creature on the battlefield until end
         * of turn", CR 611.2a); null: for as long as it stays (CR 707.4). */
        val duration: Duration? = null,
        // trk chunk 10
        /** "If you do, it enters with additional counters on it equal to the same number and kinds of counters the copied permanent has on
         * it": the counters on the object copied, each kind, as it enters as a copy; counters aren't copiable values (CR 614.1c, 707.2). */
        val copiedCounters: Boolean = false,
    ) : Modification
    /** The event's amount times [factor]: damage, life, counters, tokens; for a keyword action ([EventPattern.KeywordActionDone]), the times
     * it is done; on an [EventPattern.Tap] with `forMana = true`, the mana produced by tapping that permanent for mana ("it produces three
     * times as much of that mana instead", CR 106.12b). */
    @Serializable @SerialName("multiply") data class MultiplyAmount(val factor: Int) : Modification
    // khm chunk 08
    /** The event's amount divided by [divisor], rounded down, or up if [roundUp] (CR 107.1a): "they put half that many of each of those
     * kinds of counters on that permanent or player instead, rounded down" (per kind of counter, CR 614.1a). */
    @Serializable @SerialName("divide") data class DivideAmount(val divisor: Int, val roundUp: Boolean = false) : Modification
    // dmr
    /** Of a permanent tapped for mana ([EventPattern.Tap] with forMana): it produces [mana] instead of any other type and amount
     * (CR 106.12, 614.1a; "If a land is tapped for two or more mana, it produces {C} instead", the amount checked by the
     * replacement's condition with [Value.EventAmount]). */
    @Serializable @SerialName("produces-instead") data class ProducesInstead(val mana: ManaCost) : Modification
    @Serializable @SerialName("add") data class AddAmount(val amount: Value) : Modification
    // mh1 chunk 06a
    /** On a [Mechanic.Replacement] of [EventPattern.LifeTotalReduced]: the reduction leaves the player at [life] instead ("damage that would
     * reduce your life total to less than 1 reduces it to 1 instead", CR 614.1a); the damage is still dealt, only less life is lost (CR 120.3a). */
    @Serializable @SerialName("reduce-life-to") data class ReduceLifeTo(val life: Int) : Modification
    /** "As ~ enters, …" (CR 614.12): [steps] happen as part of entering, not on the Stack: pay ("you may pay 2 life. If
     * you don't, it enters tapped"), choose ("choose a creature type"). Effects on [Objects.Self] apply to it as it
     * enters. */
    @Serializable @SerialName("as-enters") data class AsEnters(val steps: List<Step>) : Modification
    // fin
    /** "As this creature transforms into [face], …" (CR 701.27i): [steps] happen while the permanent transforms, not afterward and not on the
     * Stack, with the permanent already its new face; used on a [Mechanic.Replacement] of [EventPattern.Transform]. Unlike [AsEnters], the
     * steps may do anything ("you get an emblem", "choose an opponent"). */
    @Serializable @SerialName("as-transforms") data class AsTransforms(val steps: List<Step>) : Modification
    // mkm
    /** "As this creature is turned face up, …" (CR 614.1e): [steps] happen while the permanent is turned face up, not afterward and not on
     * the Stack, with the permanent already face up; used on a [Mechanic.Replacement] of [EventPattern.TurnedFaceUp]. */
    @Serializable @SerialName("as-turned-face-up") data class AsTurnedFaceUp(val steps: List<Step>) : Modification
    /** On a [Mechanic.Replacement] of [EventPattern.FlipCoin]: the coins come up heads and the flipping player wins those flips ("those
     * coins come up heads and you win those flips", CR 705.2). */
    @Serializable @SerialName("win-flips") data object WinFlips : Modification
    // afr
    /** On a [Mechanic.Replacement] of [EventPattern.RollDie]: the player rolls one more die and ignores the lowest roll ("instead roll that many
     * dice plus one and ignore the lowest roll", CR 614.1a). Each such replacement applies once, so two of them add two dice and ignore the
     * two lowest; an ignored roll never happened (CR 706.6). */
    @Serializable @SerialName("roll-extra-ignore-lowest") data object RollExtraIgnoreLowest : Modification
    /** "Lands you control enter untapped": the permanent enters untapped even if another effect would have it enter tapped (applied last). */
    @Serializable @SerialName("enters-untapped") data object EntersUntapped : Modification
    // trk
    /** "instead it enters tapped and attacking" (with [EntersTapped]): during combat the permanent enters attacking what its controller
     * chooses, a player, planeswalker or battle, without being declared as an attacker (CR 508.4, 614.1c); outside combat it isn't
     * attacking (CR 506.3). */
    @Serializable @SerialName("enters-attacking") data object EntersAttacking : Modification
    /** The damage is dealt to [to] instead ("is dealt to this creature instead"). */
    @Serializable @SerialName("redirect") data class ChangeRecipient(val to: Recipients) : Modification
    /** Also create [count] of [token] ("those tokens plus that many 1/1 Squirrel tokens"). */
    @Serializable @SerialName("also-create") data class AlsoCreate(val token: TokenSpec, val count: Value) : Modification
    /** "Enters under the control of [players]" (chosen among the first replacements, CR 616.1b). */
    @Serializable @SerialName("enters-under-control") data class EntersUnderControlOf(val players: Players) : Modification
    /** "Enters with [abilities]" ("If kicked, it enters with … and with trample"): part of the entering object. */
    @Serializable @SerialName("enters-with-abilities") data class EntersWithAbilities(val abilities: List<Ability>) : Modification
    // gtc chunk 12
    /** What the entering permanent is as it enters ("enters … as a Mutant in addition to its other types"): a continuous
     * effect on it that applies as it enters, so its enters triggers see it (CR 614.1c, 614.12, 611.2e). With a
     * [SetPowerToughness] of its own power and toughness ("As ~ enters, it becomes … a 3/3 creature with flying") it is part of
     * its copiable values (CR 613.2a). */
    @Serializable @SerialName("enters-as") data class EntersAs(val mechanics: List<Mechanic>) : Modification
    /** The event doesn't happen at all ("If you would draw a card, skip that draw instead"). Skipping a step is
     * [Mechanic.SkipStep]; preventing damage is [Mechanic.Prevention] or [Effect.PreventDamage] (CR 615, not 614). */
    @Serializable @SerialName("skip") data object Skip : Modification
    // fra
    /** The entering permanent enters with [mark] ("This creature enters prepared", CR 723.3a): it has the designation as it
     * enters, with what gaining it brings (a prepared permanent's copy of its prepare spell, 723.3c). otj: a moved card gets it wherever
     * [MarkRules] lets it live ("exile that spell instead of putting it into your graveyard as it resolves. If you do, it becomes
     * plotted", CR 702.170c); where it can't, nothing. cr 44: [ifPut]: only when the player doing this puts one or more counters of that kind on
     * it as it enters, whatever replaces their being put ("if tribute wasn't paid", CR 702.104b). */
    @Serializable @SerialName("enters-marked") data class EntersMarked(val mark: ObjectMark, val ifPut: CounterKind? = null) : Modification
    /** The tokens of a token-creating event that match the replacement's event are created as [token] instead, as many ("that
     * many 5/5 red Dragon creature tokens with flying are created instead", CR 614.1a); other tokens of the event stay. */
    @Serializable @SerialName("create-instead") data class CreateInstead(val token: TokenSpec) : Modification
    // snc
    /** As [CreateInstead], with the token one of [tokens] that the replacement's controller chooses as it applies ("you may instead create
     * that many 2/2 green Cat creature tokens with haste or that many 3/1 green Dog creature tokens with vigilance"): one replacement effect,
     * applied once to the event (CR 614.1a, 614.5). In an optional replacement ("you may instead") not replacing is one more option of
     * the same choice, not a separate question. */
    @Serializable @SerialName("create-instead-chosen") data class CreateInsteadChosen(val tokens: List<TokenSpec>) : Modification
    // msh
    /** The damage is dealt, but all other damage already marked on the permanent it is dealt to is healed first ("instead that
     * damage is dealt, but all other damage already dealt to him is healed", CR 701.69a). */
    @Serializable @SerialName("heals-other-damage") data object HealsOtherDamage : Modification
    // lci
    /** An amount less than [amount] is [amount] instead ("would deal an amount of noncombat damage less than Ojer's power …, that source
     * deals damage equal to Ojer's power instead", CR 614.1a): the replacement applies only to an event whose amount is less, checked again
     * after each other replacement (616.1f). */
    @Serializable @SerialName("raise-amount-to") data class RaiseAmountTo(val amount: Value) : Modification
    // akh
    /** A search of a library ([EventPattern.Search]) looks at only its top [count] cards, all of them when it has fewer ("If an opponent
     * would search a library, that player searches the top four cards of that library instead"): the rest of the instruction, a shuffle
     * included, still applies, and abilities that trigger on a library being searched still trigger (CR 701.23f, 614.1a). */
    @Serializable @SerialName("search-top") data class SearchTopCards(val count: Int) : Modification
}
