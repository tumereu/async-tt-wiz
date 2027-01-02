package arcanum.engine.decision

import arcanum.api.Ability
import arcanum.api.TurnStep
import arcanum.engine.action.PlannedEvent
import arcanum.engine.change.Change
import arcanum.engine.input.CastWay
import arcanum.engine.state.Bindings
import arcanum.engine.state.DividedShare
import arcanum.engine.state.EffectId
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TriggerEvent
import arcanum.engine.view.AbilityOrigin
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A flow the engine left part-way to wait for a decision (D58): an open cast or activation, a resolution, triggers
 * waiting to go on the Stack, a state-based action or turn-based action with a choice. Hosts store it as-is (opaque
 * JSON) and pass it back with the state; only the engine reads it. Everything done before the decision was already
 * returned as changes and applied, so a continuation holds only the position and what was chosen so far.
 *
 * [then] is what the engine goes on with after this flow ends (a resolution is followed by trigger placement, which is
 * followed by priority).
 */
@Serializable
sealed interface Continuation {
    // avr chunk 03b
    /** In a process being repeated (CR 608.2c): the index of its next [step], after [times] whole runs of it. avr sweep: of one done a number of times, [of] in
     * all (known as it began, CR 608.2h), also the names there were [before] this run and the objects the runs so far named, [gathered] by name. */
    @Serializable
    data class Repeating(
        val times: Int = 0, val step: Int = 0, val of: Int? = null, val before: arcanum.engine.state.Bindings = arcanum.engine.state.Bindings.EMPTY,
        val gathered: arcanum.engine.state.Bindings = arcanum.engine.state.Bindings.EMPTY,
    )

    val then: Continuation?

    /** Casting a spell (CR 601.2) or activating an ability (CR 602.2), at [stage]. [made] are the changes made so far,
     * so [arcanum.engine.input.Input.Cancel] can take them all back (CR 601.2, D58). */
    @Serializable @SerialName("announcing")
    data class Announcing(
        val player: PlayerId,
        val what: Announced,
        val stage: AnnounceStage,
        val choices: Choices = Choices(),
        val made: List<Change> = emptyList(),
        override val then: Continuation? = null,
    ) : Continuation

    /** Resolving Stack item [item] (CR 608.2): [step] is the index of the next step of its instructions (the chosen
     * modes' steps, then the common ones); [names] what was bound so far (targets still legal, announced values, binds
     * of earlier steps). A step that needs decisions is redone from its start with [answers] so far (D29, D31); steps
     * before it are committed. [left] is the item once its card has left the Stack during its own resolution (a spell
     * shuffled into its library by its own steps, CR 400.7): it is then in no zone and not in `stackItems`, and its
     * remaining steps still run. [shown]: the hidden cards the committed steps showed, looked at by one player or revealed to
     * everyone ([Change.Shown]), each while it is the same object: a card stays revealed, or looked at by that player, for as long
     * as the parts of the effect it is relevant to take (CR 701.20a, 701.20e), so a host may show it to them with what a later step
     * asks ("Look at the top card of target player's library. You may …"). */
    @Serializable @SerialName("resolving")
    data class Resolving(
        val item: ObjectId,
        val step: Int = 0,
        val names: Bindings = Bindings.EMPTY,
        val answers: List<Answer> = emptyList(),
        val left: arcanum.engine.state.StackItem? = null,
        val shown: List<Change.Shown> = emptyList(),
        override val then: Continuation? = null,
        // reaudit7 cr 23
        /** The library searches of the steps so far that go on, those libraries not shuffled since (CR 701.23h). */
        val searches: List<LibrarySearch> = emptyList(),
        // jou fixes 3
        /** What the step has done already that stays done while it asks: the mana abilities of a spell cast within it have resolved, and what else its cost takes is asked
         * (CR 601.2g, h, 608.2g). Redone with the rest. */
        val kept: List<Change> = emptyList(),
        /** The game's timestamp counter before [kept] ([Paying.keptFrom]). */
        val keptFrom: Long = 0,
        // avr chunk 03b
        /** Where a repeated process ([arcanum.api.Step.RepeatWhile], [arcanum.api.Step.Repeat]) that is the step [step] is: its steps done so far are committed like any other, so what an earlier
         * one did ("Exile the top card of your library") is seen while a later one asks ("you may put it onto the battlefield"). Null: at its beginning. */
        val repeating: Repeating? = null,
    ) : Continuation

    /** Triggered abilities waiting to be put on the Stack (CR 603.3), next time a player would get priority; asks for
     * an order, targets or modes when there is a choice (P5). */
    @Serializable @SerialName("placing-triggers")
    data class PlacingTriggers(
        val waiting: List<WaitingTrigger>,
        /** The trigger being put on the Stack right now, with its choices so far. */
        val current: Announcing? = null,
        override val then: Continuation? = null,
        /** The answers so far to the order, mode and target decisions of putting [waiting] on the Stack; the placement is
         * redone from its start with them (D29). */
        val answers: List<Answer> = emptyList(),
    ) : Continuation

    /** State-based actions waiting on a choice (the legend rule, CR 704.5j); checked again afterwards (CR 704.3). [cleanup] (cr 36): in the cleanup
     * step's own check, none performed and no ability triggered so far: unless one still is, the turn goes on without priority (CR 514.3a). */
    @Serializable @SerialName("state-based")
    data class StateBased(override val then: Continuation? = null, val answers: List<Answer> = emptyList(), val cleanup: Boolean = false) : Continuation

    /** A turn-based action with a choice (CR 703): combat damage assignment (CR 510.1), the cleanup discard (CR 514.1). */
    @Serializable @SerialName("turn-based")
    data class TurnBased(val action: TurnAction, override val then: Continuation? = null) : Continuation

    /** Starting the game (CR 103) at [stage] with [options]: the stage is redone from its start with [answers] so far
     * (D29); earlier stages are committed ([arcanum.engine.setup.Setup]). */
    @Serializable @SerialName("setup")
    data class Setup(
        val stage: arcanum.engine.setup.SetupStage,
        val options: arcanum.engine.setup.StartOptions,
        val answers: List<Answer> = emptyList(),
        override val then: Continuation? = null,
    ) : Continuation

    /** An event paused for a replacement choice or an "as enters" step (CR 614.12, 616.1, D29/D36): [event] is redone
     * from its start with [answers] so far. */
    @Serializable @SerialName("event")
    data class Event(
        val event: List<Change>,
        val answers: List<Answer> = emptyList(),
        override val then: Continuation? = null,
        /** The event to redo: what was about to happen before replacements (D29). */
        val planned: PlannedEvent? = null,
    ) : Continuation

    /** The game stopped for a loop ([stop]), waiting on the loop choice: a [Decision.ChooseOption] of
     * [LoopStop.CONTINUE] and [LoopStop.DRAW] whose text says why (CR 104.4b). */
    @Serializable @SerialName("loop")
    data class Loop(val stop: LoopStop, override val then: Continuation? = null) : Continuation
}

/** Why a [Continuation.Loop] stopped the game. Either way the loop choice follows: [CONTINUE] goes on with the game,
 * [DRAW] ends it as a draw (CR 104.4b). */
@Serializable
sealed interface LoopStop {
    /** The safety cap of one [arcanum.engine.Engine.perform] call: too many rounds of state-based actions and triggers,
     * or too many changes (a possible loop no player can stop). */
    @Serializable @SerialName("cap") data object Cap : LoopStop

    /** A loop of mandatory actions the host found (CR 104.4b, 733.4) at a state with [key]. */
    @Serializable @SerialName("mandatory") data class Mandatory(val key: arcanum.engine.turn.LoopKey) : LoopStop

    companion object {
        /** The loop choice's option that goes on with the game (in a new call, up to the cap again). */
        const val CONTINUE = "Continue"
        /** The loop choice's option that ends the game as a draw (CR 104.4b). */
        const val DRAW = "Draw"
    }
}

/** What is being cast or activated. */
@Serializable
sealed interface Announced {
    /** The card [card], cast [way] (CR 601.2a); [permitted] is the permission it is cast under as it was before the card
     * moved (retrace granted only to cards in a graveyard still adds its cost, CR 601.2f). [byEffect]: cast while another
     * spell or ability resolves (CR 608.2g), on the terms [permitted] gives (without paying its mana cost, or for
     * another cost); nobody gets priority after it. */
    @Serializable @SerialName("spell") data class Spell(
        val card: ObjectId, val way: CastWay, val permitted: arcanum.api.Mechanic.MayPlay? = null,
        val byEffect: Boolean = false,
        // tmt
        /** The alternative cost [way] names as the card had it where it was cast from, before it moved to the Stack (CR 601.2a,
         * b): "creature cards in your graveyard have sneak" is used though the spell no longer has it. */
        val alternativeAsCast: arcanum.api.Mechanic.AlternativeCost? = null,
        // cr 15
        /** The keyword whose permission it is cast with (escape, flashback), as the card had it where it was cast from (CR 601.2a, 702.138b):
         * granted only to cards in a graveyard, the spell no longer has it. */
        @Serializable(with = arcanum.api.KeywordKindSerializer::class) val permissionKeyword: arcanum.api.KeywordKind? = null,
        // cr 44
        /** An effect let its player cast the card itself as though it had flash ("you may cast them as though they had flash", CR 601.3b): whatever
         * spell is made of it, bestowed or prototyped too, though the spell is another object than the card the effect names. cr 62: or the card's own words did,
         * their condition met as the cast began: it goes on when that condition stops being met (CR 601.3d, 601.6a). */
        val cardAsThoughFlash: Boolean = false,
    ) : Announced
    /** Ability [origin] of [source] (CR 602.2a), with a copy of the [ability] (D23). */
    @Serializable @SerialName("ability") data class Ability(
        val source: ObjectId, val origin: AbilityOrigin, val ability: arcanum.api.Ability,
    ) : Announced
    /** A triggered ability being put on the Stack (CR 603.3d). */
    @Serializable @SerialName("trigger") data class Trigger(val trigger: WaitingTrigger) : Announced
}

/** Where a cast or activation is (CR 601.2b–h, 602.2b). */
@Serializable
sealed interface AnnounceStage {
    @Serializable @SerialName("modes") data object Modes : AnnounceStage
    @Serializable @SerialName("announce") data object Announce : AnnounceStage
    @Serializable @SerialName("targets") data object Targets : AnnounceStage
    @Serializable @SerialName("divide") data object Divide : AnnounceStage
    @Serializable @SerialName("costs") data object Costs : AnnounceStage
    @Serializable @SerialName("mana") data object Mana : AnnounceStage
}

/** The choices made so far while casting or activating; they become the [arcanum.engine.state.StackItem]. */
@Serializable
data class Choices(
    val modes: List<Int> = emptyList(),
    val announced: Map<String, Int> = emptyMap(),
    val targets: Map<String, List<TargetRef>> = emptyMap(),
    val divided: List<DividedShare> = emptyList(),
    /** Optional and additional costs chosen (kicker, buyback), by name. */
    val costs: Bindings = Bindings.EMPTY,
    /** Names bound by paying costs ("the sacrificed creature"). */
    val names: Bindings = Bindings.EMPTY,
    val snapshots: List<ObjectSnapshot> = emptyList(),
    /** The payment under way when paying waits for a decision (a replacement effect on a cost's event, CR 601.2h,
     * 614): the mana [Paying.uses] answered and the answers so far; the payment is redone from its start with them (D29). */
    val paying: Paying? = null,
    /** Assist (CR 702.132a): the player chosen to help pay, how much of the generic mana they pay and with what. */
    val assist: Assisting? = null,
    /** An ability's: the id its Stack item gets (CR 602.2a: it is created on the Stack as it is announced). */
    val item: String? = null,
    /** A spell's: the zone its card was cast from (CR 601.2a), before the card moved to the Stack. */
    val from: arcanum.api.Zone? = null,
)

/** Assist (CR 702.132a): [player] chosen to help pay (null: nobody), the [amount] of generic mana they pay (once they chose), and
 * the mana abilities and pool mana they pay it with ([uses], once paid). [spent]: the mana they had paid it with before they left the game, as the
 * resolution the spell was cast in is redone without them (cr 54). */
@Serializable
data class Assisting(val player: PlayerId?, val amount: Int? = null, val uses: List<ManaUse>? = null, val spent: List<arcanum.engine.state.ManaUnit>? = null)

/** A payment being redone with its [uses] and the [answers] to the decisions it asked so far (D29). jou fixes: [seen]: before it asked, it took a card
 * from a library to where a player sees it, or revealed one, or something was decided at random, so it can't be taken back any more (CR 734.1). */
@Serializable
data class Paying(val uses: List<ManaUse>, val answers: List<Answer> = emptyList(), val seen: Boolean = false,
    // jou fixes 3
    /** How many of the last changes [Continuation.Announcing.made] lists are the payment's own: its mana abilities have resolved, and what else the cost takes is asked
     * with their results in the game (CR 601.2g, h). */
    val kept: Int = 0,
    /** The game's timestamp counter before those ([arcanum.engine.state.GameState.timestampCounter]), so that redone they are the same changes. */
    val keptFrom: Long = 0)

/** A triggered ability that triggered and waits to be put on the Stack (CR 603.3), with its controller (CR 109.4b),
 * a copy of the ability (D23), its source's last known information and the event it triggered on; a delayed trigger's
 * [snapshots] of the objects it refers to (D21). [oneShot]: not a triggered ability but the second one-shot effect of an
 * "until" (CR 610.3), done right after the event without the Stack. [enteringCaused]: a permanent entering caused it to trigger (CR 603.2:
 * "a permanent entering causes a triggered ability to trigger"). [delayedSince]: when the delayed or reflexive triggered ability was created
 * (CR 701.27g, 603.12). [keyword]: for an ability that is a keyword's expansion, that keyword as its source had it when it triggered, whatever
 * the source loses before or after the ability is put on the Stack (CR 113.7a). [stackId]: the id its object gets on the Stack, when other abilities can trigger
 * on it triggering. */
@Serializable
data class WaitingTrigger(
    val controller: PlayerId,
    val ability: Ability,
    val origin: AbilityOrigin?,
    val source: ObjectId?,
    val sourceSeen: ObjectSnapshot? = null,
    val event: TriggerEvent = TriggerEvent(),
    val delayedTrigger: EffectId? = null,
    val names: Bindings = Bindings.EMPTY,
    val snapshots: List<ObjectSnapshot> = emptyList(),
    val oneShot: Boolean = false,
    val enteringCaused: Boolean = false,
    val delayedSince: Long? = null,
    val keyword: arcanum.api.Keyword? = null,
    val stackId: ObjectId? = null,
)

/** reaudit7 cr 23: [searcher] is searching [library]'s library and has [found] these cards so far: until it is shuffled, further
 * instructions to search it are the same search (CR 701.23h), each finding cards not found yet. cr 65: [only], the cards a search of only a part of
 * the library is of ("searches the top four cards of that library instead", CR 701.23f); null: all of them. */
@Serializable
data class LibrarySearch(val searcher: PlayerId, val library: PlayerId, val found: List<ObjectId>, val only: List<ObjectId>? = null)

/** A turn-based action waiting for a choice (CR 703). */
@Serializable
sealed interface TurnAction {
    /** Assigning combat damage of [attackers] still to do (CR 510.1). */
    @Serializable @SerialName("combat-damage") data class CombatDamage(
        val firstStrike: Boolean, val assigned: List<Assignment> = emptyList(), val attackers: List<ObjectId>,
    ) : TurnAction
    /** The active player discards down to their maximum hand size (CR 514.1), through the event pipeline (madness):
     * redone from its start with the [answers] so far (D29). */
    @Serializable @SerialName("cleanup-discard") data class CleanupDiscard(val answers: List<Answer> = emptyList()) : TurnAction
    /** The active player chooses which permanents untap (CR 502.3): mkm: those they may choose not to untap, mh3: under an untap limit;
     * the untap step redone from its start with the [answers] so far. */
    @Serializable @SerialName("untap-choice") data class Untap(val answers: List<Answer> = emptyList()) : TurnAction
    /** ktk fixes: a player chooses which of the effects that would skip their turn or step does (CR 614.10, 616.1): the game's moving on from the
     * step that ended, redone with the [answers] so far. [passed]: the turn has begun without these steps, and only their skips are chosen. */
    @Serializable @SerialName("skip-choice") data class Skip(val answers: List<Answer> = emptyList(), val passed: List<TurnStep> = emptyList()) : TurnAction
    /** jou chunk 05: as a step ends, players with several effects that say what the unspent mana they would lose becomes instead choose which applies (CR 106.4,
     * 616.1): the step's end redone with the [answers] so far. [afterPriority]: players had priority in the step; [endingTurn]: an effect ends the
     * turn with it (CR 725.1d). */
    @Serializable @SerialName("unspent-mana-choice") data class UnspentMana(
        val answers: List<Answer> = emptyList(), val afterPriority: Boolean = false, val endingTurn: Boolean = false,
    ) : TurnAction
}

/** [amount] combat damage from [source] assigned to [target]. */
@Serializable
data class Assignment(val source: ObjectId, val target: TargetRef, val amount: Int)
