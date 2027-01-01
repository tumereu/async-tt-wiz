package arcanum.engine.state

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.Duration
import arcanum.api.Instructions
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.TurnStep
import kotlinx.serialization.Serializable

/**
 * A player (CR 102) and their own zones. Library index 0 is the top card; hand, graveyard and outside list cards in
 * the order they arrived (the last is the newest, the top of the graveyard).
 */
@Serializable
data class PlayerState(
    val id: PlayerId,
    val life: Int,
    /** Starting life total (CR 103.4). */
    val startingLife: Int = 20,
    /** Player counters: poison, energy, rad, … (CR 122.1). */
    val counters: List<CounterEntry> = emptyList(),
    /** Mana added and not yet spent (CR 106.4). */
    val manaPool: List<ManaUnit> = emptyList(),
    /** Why they lost the game (CR 104.3); null while they haven't. A player who lost is kept in turn order, skipped by turns and
     * priority. Set and taken back with [arcanum.engine.change.Change.Lost]. */
    val loss: arcanum.engine.setup.LossReason? = null,
    val library: List<ObjectId> = emptyList(),
    val hand: List<ObjectId> = emptyList(),
    val graveyard: List<ObjectId> = emptyList(),
    /** Outside the game: sideboard, companion (CR 400.11). */
    val outside: List<ObjectId> = emptyList(),
    /** The states of mechanics the engine codes by hand ([PlayerStatus]), in key order, only those not at their default. */
    val statuses: List<PlayerStatus> = emptyList(),
) {
    fun counters(kind: CounterKind): Int = counters.firstOrNull { it.kind == kind }?.count ?: 0

    /** Lost the game ([loss]). */
    val lost: Boolean get() = loss != null

    /** Their designations ([PlayerStatus.Designated]): the monarch, the initiative, … */
    val designations: List<Designation> get() = statuses.mapNotNull { (it as? PlayerStatus.Designated)?.designation }
}

/**
 * One mana in a pool (CR 106.4): its [color] (null: colourless), where it came from, what it may be spent on
 * ([restriction], CR 106.6), what it gives the spell it pays for ([spellGets], CR 106.6a), how long it stays, and
 * its "when spent" trigger (D42).
 */
@Serializable
data class ManaUnit(
    val color: Color?,
    val source: ObjectId? = null,
    val snow: Boolean = false,
    val restriction: ObjectFilter? = null,
    val spellGets: List<Mechanic> = emptyList(),
    val keptUntil: Duration? = null,
    val whenSpent: Instructions? = null,
    val spellGetsIf: ObjectFilter? = null,
    val spellGetsUntil: Duration? = null,
    /** mh3 fixes: spent only on a cost that contains {X} ([arcanum.api.ManaProduction.onlyCostsWithX], CR 106.6). */
    val onlyCostsWithX: Boolean = false,
    /** iko chunk 03: never pays generic mana ([arcanum.api.ManaProduction.notForGeneric], CR 106.6, 107.4b). */
    val notForGeneric: Boolean = false,
    /** ogw chunk 01: beside what [restriction] allows, spent on any cost that contains {C} ([arcanum.api.ManaProduction.alsoCostsWithColorless],
     * CR 106.6, 107.4c). */
    val alsoCostsWithColorless: Boolean = false,
    /** The printed words of its riders, from the ability that made it ([arcanum.api.ManaProduction.words]): what hosts show players
     * ("Spend this mana only to cast creature spells."); empty when it has none or the definition doesn't say them. */
    val words: List<String> = emptyList(),
    /** snc fixes: its source's characteristics as the source produced it (CR 106.3), its abilities left out: what "mana produced by
     * Treasures" and "if mana from a Treasure was spent" test, whatever has become of the source since. Null: read the source as it
     * is (or last existed). */
    val sourceThen: arcanum.engine.view.Characteristics? = null,
) {
    /** It carries a rider ([restriction], [onlyCostsWithX], [notForGeneric], [spellGets], [keptUntil], [whenSpent]; CR 106.4, 106.6), which [words]
     * should say. Snow isn't one: it is where the mana came from ([snow], CR 106.3). */
    val hasRiders: Boolean get() = restriction != null || onlyCostsWithX || notForGeneric || spellGets.isNotEmpty() || keptUntil != null || whenSpent != null
}

/**
 * Whose turn it is and where (CR 500). [turnStarted] holds, for each player, the number of the latest turn they
 * began: the summoning sickness rule reads it (CR 302.6).
 */
@Serializable
data class TurnState(
    val number: Int,
    val active: PlayerId,
    val step: TurnStep,
    /** Lands each player played this turn (CR 305.2). */
    val landsPlayed: Map<PlayerId, Int> = emptyMap(),
    val turnStarted: Map<PlayerId, Int> = emptyMap(),
    // mom
    /** For each player, the number of the turn they began before their latest one ("since your last turn" while it is their turn). */
    val previousTurnStarted: Map<PlayerId, Int> = emptyMap(),
    /** Players taking extra turns after this one, in order (CR 500.7). */
    val extraTurns: List<PlayerId> = emptyList(),
    // dmr
    /** The names of the [extraTurns] at the same positions, for those a delayed trigger waits for (null or missing: unnamed). */
    val extraTurnKeys: List<String?> = emptyList(),
    /** The name of this turn when it is a named extra turn (see [extraTurnKeys]). */
    val extraTurnKey: String? = null,
    // gtc
    /** Additional phases still to come, by their first step, in order (CR 500.8): each begins as the phase under way ends. */
    val extraPhases: List<TurnStep> = emptyList(),
    // znr
    /** The names of the [extraPhases] at the same positions, for those a delayed trigger waits for (null or missing: unnamed). */
    val extraPhaseKeys: List<String?> = emptyList(),
    /** The name of the phase under way when it is a named additional phase (see [extraPhaseKeys]). */
    val phaseKey: String? = null,
    /** Where the turn's own order goes on once the additional phases are over (CR 500.8). */
    val resumeAt: TurnStep? = null,
    /** The phase under way is an additional one holding only its upkeep or draw step (CR 500.10, 500.11): it ends with that step. */
    val lonePhase: Boolean = false,
    // cr 61
    /** The turn's ending phase is over and additional phases added after it follow (CR 500.8): once they are over, the turn is. */
    val pastEnding: Boolean = false,
    // sos
    /** One entry for each turn a player will skip: their next turns that don't happen (CR 614.10, "skips their next X turns"). */
    val skippedTurns: List<PlayerId> = emptyList(),
    // ktk fixes
    /** What said each of the [skippedTurns], at the same positions (null or missing: unknown), for the question which effect skips a turn (CR 616.1). */
    val skippedTurnSources: List<ObjectId?> = emptyList(),
    /** Control of players waiting for their next turn (or combat phase), oldest first (CR 724.1, 724.1a, b): each waits until
     * that player actually takes a turn. */
    val controlNext: List<PlayerControl> = emptyList(),
    /** The player controlled during this turn (CR 724.1: the whole turn, until the next one begins) or its next combat phase
     * (724.2: until that phase ends), and by whom. */
    val controlled: PlayerControl? = null,
    // reaudit cr 16
    /** Controls of the same player during this turn created before [controlled], oldest first (CR 724.1a: the last one works): one of them
     * works when no later one does, its controller having left the game (CR 800.4a) or it being for the combat phase only (724.2). */
    val controlledBefore: List<PlayerControl> = emptyList(),
    // fin
    /** Additional steps still to come right after the current one, in order (CR 500.9: "an additional end step after this step"). */
    val extraSteps: List<TurnStep> = emptyList(),
    /** An effect ended the turn (CR 725.1): once the resolving object has left the Stack, the game goes straight to the cleanup step. */
    val endingTurn: Boolean = false,
    // reaudit cr 01
    /** While this is an extra turn: the active player of the last turn that wasn't one. Extra turns are added directly after a turn
     * (CR 500.7), so once they are over the turn order goes on from that player. Null: this turn isn't an extra turn. */
    val orderFrom: PlayerId? = null,
    // reaudit cr 17
    /** How many upkeep steps of each player have begun this game, one under way included ("since the beginning of your last upkeep",
     * CR 702.30a: turn numbers don't tell, as upkeep steps are skipped and added). */
    val upkeeps: Map<PlayerId, Int> = emptyMap(),
    // m13 chunk 07
    /** How many turns each player has begun this game, kept from the first turn that didn't come in the regular order (an extra or skipped
     * turn, CR 500.7, 500.11; a player who left, CR 800.4). Empty until then, as the numbers of the turns tell: read it with [turnsBegunBy]. */
    val turnsBegun: Map<PlayerId, Int> = emptyMap(),
) {
    // m13 chunk 07
    /** How many turns [player] has begun this game, one under way included; [seats]: how many players the game began with. */
    fun turnsBegunBy(player: PlayerId, seats: Int): Int = turnsBegun[player] ?: regularTurns(turnStarted[player] ?: 0, seats)

    /** [turnsBegun] once [next] begins turn [number]; [seats]: the players the game began with. */
    internal fun turnsBegunWith(next: PlayerId, number: Int, seats: List<PlayerId>): Map<PlayerId, Int> {
        val begun = turnsBegunBy(next, seats.size) + 1
        return if (turnsBegun.isEmpty() && begun == regularTurns(number, seats.size)) emptyMap()
            else seats.associateWith { turnsBegunBy(it, seats.size) } + (next to begun)
    }

    /** How many turns the player who began turn [number] has had when [seats] players have taken every turn in order from turn 1. */
    private fun regularTurns(number: Int, seats: Int): Int = (number + seats - 1) / seats

    /** Control of an object by [player] beginning now. */
    internal fun controlStarts(player: PlayerId) = ControlSince(player, number, upkeeps[player] ?: 0)

    /** This turn with its [step] begun: an upkeep step is counted. */
    internal fun begun(step: TurnStep): TurnState =
        copy(step = step, upkeeps = if (step == TurnStep.Upkeep) upkeeps + (active to (upkeeps[active] ?: 0) + 1) else upkeeps)

    // cr 20
    /** Every control of a player during this turn, oldest first: [controlledBefore], then [controlled]. */
    val controls: List<PlayerControl> get() = controlledBefore + listOfNotNull(controlled)

    // ktk fixes
    /** [player] will skip their next turn, or one more of them (CR 614.10a), as [source] says. */
    internal fun withSkippedTurn(player: PlayerId, source: ObjectId?): TurnState =
        copy(skippedTurns = skippedTurns + player, skippedTurnSources = skippedTurns.indices.map { skippedTurnSources.getOrNull(it) } + source)

    fun withControls(controls: List<PlayerControl>): TurnState = copy(controlled = controls.lastOrNull(), controlledBefore = controls.dropLast(1))

    /** [added] phases put directly after the phase under way, before those added earlier (CR 500.8), named by [keys]. */
    fun withExtraPhases(added: List<TurnStep>, keys: List<String?> = emptyList()): TurnState {
        val named = keys.any { it != null } || extraPhaseKeys.isNotEmpty()
        return copy(extraPhases = added + extraPhases,
            extraPhaseKeys = if (!named) emptyList() else added.indices.map { keys.getOrNull(it) } + extraPhases.indices.map { extraPhaseKeys.getOrNull(it) })
    }
}

/**
 * [controller] controls [player] (CR 724): makes every choice and decision [player] is allowed or told to make, seeing what
 * they could see (724.4, 724.5), during [player]'s next turn, or only its combat phase when [combatOnly] (724.2).
 */
@Serializable
data class PlayerControl(val player: PlayerId, val controller: PlayerId, val combatOnly: Boolean = false, val thenExtraTurn: Boolean = false)

/** Who has priority and how many players in a row have passed (CR 117, D57). Null holder: nobody (untap, cleanup). */
@Serializable
data class PriorityState(val holder: PlayerId?, val passes: Int = 0)

/** The current combat (CR 506): attacking creatures and what they attack, blockers and what they block. It exists from
 * the declaration of attackers (CR 508.1), or a creature put onto the battlefield attacking before it (CR 508.4), to the end of combat (CR 511.3). */
@Serializable
data class CombatState(
    val attackers: List<Attacker> = emptyList(),
    val blockers: List<Blocker> = emptyList(),
    /** Defending players who have declared blockers (CR 509.1); the declare blockers step waits for the rest. */
    val blockersDeclaredBy: List<PlayerId> = emptyList(),
    /** The combat damage step now is the first-strike one (CR 510.4): a second one follows. */
    val firstStrikeStep: Boolean = false,
    /** The creatures that assigned combat damage in a first-strike step (CR 510.4, 702.4c–d); null when there was
     * none this combat. */
    val firstStrikers: List<ObjectId>? = null,
    /** CR 509.1h: every defending player has declared blockers, so each attacker is now blocked or unblocked
     * ([Attacker.blocked]); an attacker put onto the battlefield after that is unblocked (CR 508.4d). */
    val blocksDecided: Boolean = false,
    // reaudit cr 01
    /** A creature was declared as an attacker or put onto the battlefield attacking in this combat, though it may since have left
     * it: the declare blockers and combat damage steps happen (CR 508.8). */
    val hadAttackers: Boolean = false,
    // frf chunk 10h
    /** Creatures whose controller declined to pay their cost to block when another player chose that they block
     * ([arcanum.api.Mechanic.YouChooseTheirBlocks], CR 509.1c, d): they can't be chosen again in this combat. */
    val blockCostsDeclined: List<ObjectId> = emptyList(),
    // cr 62
    /** Attackers are yet to be declared: the [attackers] so far were put onto the battlefield attacking in the beginning of combat step (CR 506.1, 508.4). */
    val undeclared: Boolean = false,
) {
    /** [id] is a blocking creature (CR 509.1g), also once each creature it blocked has left combat. */
    internal fun isBlocking(id: ObjectId): Boolean = blockers.any { it.id == id }

    /** [id] is a blocked creature (CR 509.1h). */
    internal fun isBlocked(id: ObjectId): Boolean = attackers.any { it.id == id && it.blocked }

    /** [id] is attacking and no other creature is (CR 506.5), whatever was declared. */
    internal fun isAttackingAlone(id: ObjectId): Boolean = attackers.singleOrNull()?.id == id

    /** [id] is an unblocked creature: only once blockers are declared (CR 509.1h, 508.4d). */
    internal fun isUnblocked(id: ObjectId): Boolean = blocksDecided && attackers.any { it.id == id && !it.blocked }
}

/** [id] attacks [target] (a player, planeswalker or battle); [blocked] once blockers are declared (CR 509.1h). */
@Serializable
data class Attacker(
    val id: ObjectId, val target: TargetRef, val blocked: Boolean = false,
    /** CR 506.4, 506.4c: the planeswalker or battle it attacked was removed from combat (it left the battlefield or
     * stopped being a planeswalker or battle): it still attacks, but nothing, and deals no combat damage unblocked. */
    val targetRemoved: Boolean = false,
    /** The attacking band it is in (banding, CR 702.22c, e), by the number declared. */
    val band: Int? = null,
    // reaudit cr 01
    /** The player defending against it as it began attacking a planeswalker or battle, or as that planeswalker became a battle: its controller or protector (CR 506.2, 310.9d).
     * Should that change, the planeswalker or battle is removed from combat (CR 506.4), and this player stays the defending player for
     * it (CR 802.2a). Null when it attacks a player. */
    val defender: PlayerId? = null,
    // cr 44
    /** The controller of the planeswalker or battle as this began attacking it. A battle is removed from combat when its controller
     * changes too, though its protector stays (CR 506.4). Null when it attacks a player. */
    val targetController: PlayerId? = null,
    // cr 49
    /** While defending players still have to declare blockers: creatures were declared as blockers for it, so it becomes blocked though they
     * leave combat before the last declaration (CR 509.1h, 802.4). */
    val blockersDeclared: Boolean = false,
    // cr 53
    /** What it attacks is a planeswalker, or was one as it was removed from combat: a creature with trample over planeswalkers may then deal its damage to
     * [defender] instead (CR 702.19e). */
    val atPlaneswalker: Boolean = false,
    // cr 61
    /** What it attacks is a battle, or was one as it was removed from combat (CR 506.4, 506.4e). */
    val atBattle: Boolean = false,
)

/** [id] blocks [attackers]; [player] is the defending player who declared it (CR 509.1g), null when unknown. */
@Serializable
data class Blocker(val id: ObjectId, val attackers: List<ObjectId>, val player: PlayerId? = null)
