package arcanum.engine.action

import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.Progress
import arcanum.engine.change.DamageDealt
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * An event a flow outside resolution performs (combat damage, the draw step's draw, a land played): what was about to
 * happen before replacements, so it can be redone with the answers to its replacement decisions (D29,
 * [Continuation.Event]). [controller] and [source] are its cause ("you" of the replacement effects that care).
 */
@Serializable
sealed interface PlannedEvent {
    val controller: PlayerId
    val source: ObjectId?

    /** One damage event (CR 120, 510.2). */
    @Serializable @SerialName("damage")
    data class Damage(
        val dealt: List<DamageDealt>, override val controller: PlayerId, override val source: ObjectId? = null,
        val cantBePrevented: Boolean = false,
    ) : PlannedEvent

    /** [player] draws [count] cards (CR 121, 504.1); then each of [also] draws, one after another (mid chunk 09: "You draw a card during
     * each opponent's draw step", right after the turn-based draw, CR 504.1). */
    @Serializable @SerialName("draw")
    data class Draw(
        val player: PlayerId, val count: Int, override val controller: PlayerId = player, override val source: ObjectId? = null,
        val also: List<ExtraDraw> = emptyList(),
    ) : PlannedEvent

    /** [amount] counters of [kind] are put on each of [on] (CR 122.6): a Saga's lore counter after the draw step. */
    @Serializable @SerialName("counters")
    data class Counters(
        val on: List<ObjectId>, val kind: arcanum.api.CounterKind, val amount: Int,
        override val controller: PlayerId, override val source: ObjectId? = null,
    ) : PlannedEvent

    /** rtr chunk 07: the attackers without vigilance and the enlisted creatures are tapped (CR 508.1f, g), [controller] pays
     * the total cost to attack (CR 508.1h–j), then [attacks] become attacking creatures (CR 508.1k). The cost is worked out from the state the event starts in, so a redone event pays the same. */
    @Serializable @SerialName("declare-attackers")
    data class DeclareAttackers(
        val attacks: List<arcanum.engine.input.Attack>,
        override val controller: PlayerId, override val source: ObjectId? = null,
    ) : PlannedEvent

    /** [controller] pays the total cost to block (CR 509.1d–f), then [blocks] become blocking creatures (CR 509.1g). frf chunk 10h: with
     * [chosenBy], another player who chose the blocks ([arcanum.api.Mechanic.YouChooseTheirBlocks]), [controller] first says of each creature with a cost
     * whether they pay it (CR 509.1c: nobody has to); the first they don't pay for ends the declaration, which is chosen again without it. */
    @Serializable @SerialName("declare-blockers")
    data class DeclareBlockers(
        val blocks: List<arcanum.engine.input.Block>,
        override val controller: PlayerId, override val source: ObjectId? = null,
        val chosenBy: PlayerId? = null,
    ) : PlannedEvent

    /** [ids] move to [to] as one event; onto the battlefield under [under]'s control. */
    @Serializable @SerialName("move")
    data class Move(
        val ids: List<ObjectId>, val to: Zone, val meanings: List<Meaning> = emptyList(), val under: PlayerId? = null,
        val tapped: Boolean = false, override val controller: PlayerId, override val source: ObjectId? = null,
    ) : PlannedEvent

    // cr 56
    /** [controller] plays the land [card] with its [face] up from where several effects of different terms let them (CR 305.1, 611.3d): they say with which,
     * then it is played with that one. */
    @Serializable @SerialName("play-land")
    data class PlayLand(val card: ObjectId, val face: Int, override val controller: PlayerId) : PlannedEvent {
        override val source: ObjectId get() = card
    }

    // jou fixes
    /** CR 121.8: [cards], drawn while a spell was being cast or an ability activated and just turned face up, now that it is cast or activated: what
     * lets or makes their players reveal them as they are drawn does so now. The spell or ability is cast or activated whatever is
     * answered: this is no part of it that could be taken back. */
    @Serializable @SerialName("reveal-drawn")
    data class RevealDrawn(
        val cards: List<DrawnFaceDown>, override val controller: PlayerId, override val source: ObjectId? = null,
    ) : PlannedEvent
}

// jou fixes
/**
 * CR 121.8: [card], in [player]'s hand, drawn (it was [drawn] in the library) while a spell was being cast or an ability activated and kept face
 * down until that was done. [first]: it was the first card they drew in the turn; [reveals]: the abilities of other objects that let or made
 * them reveal it then.
 */
@Serializable
data class DrawnFaceDown(val player: PlayerId, val drawn: ObjectId, val card: ObjectId, val first: Boolean, val reveals: List<DrawReveal> = emptyList())

/** An ability that reveals a card as it is drawn: [reveal] of [source], named [name] as the card was drawn (it may have left since). [ability]: which of its
 * abilities, for the one linked to it (CR 607.2h, 607.5); [which]: how the question tells it from the card's others (one miracle of several). */
@Serializable
data class DrawReveal(val reveal: arcanum.api.Mechanic.RevealFirstDraw, val source: ObjectId, val name: String? = null,
    val ability: arcanum.engine.view.AbilityOrigin? = null, val which: String? = null)

/** mid chunk 09: [player] draws [count] cards as part of a [PlannedEvent.Draw]. */
@Serializable
data class ExtraDraw(val player: PlayerId, val count: Int)

/**
 * Performs [PlannedEvent]s for flows outside resolution, through the event pipeline ([Actions]): an event that needs a
 * replacement decision (CR 616.1) or an "as enters" choice (CR 614.12) stops with [Continuation.Event] and is redone from
 * its start with the answers so far (D29); nothing of it is applied while it waits.
 */
internal object Events {
    /** Performs [event]; [then] is what goes on afterwards (D58). */
    fun run(recorder: Recorder, event: PlannedEvent, then: Continuation? = null, answers: List<Answer> = emptyList()): Progress {
        val mark = recorder.changes.size
        val act = Act(recorder, Asker(answers, arcanum.engine.casting.askerPrefix(recorder.state, "event")))
        return try {
            perform(act, event)
            Progress.Done
        } catch (n: NeedDecision) {
            // CR 701.20a: what the event revealed before it stopped stays revealed while the decision waits
            val reveals = Knowledge.revealsSince(recorder, mark)
            recorder.rollback(mark)
            Progress.Waiting(Pending(n.decision, Continuation.Event(emptyList(), answers, then, event), reveals, n.about, act.answeredFor.toList(), n.secret, n.group))
        }
    }

    fun resume(recorder: Recorder, continuation: Continuation.Event, answer: Answer?): Progress {
        val event = continuation.planned ?: return Progress.Done
        return run(recorder, if (answer == null) withoutLeft(recorder.state, event) else event, continuation.then, continuation.answers + listOfNotNull(answer))
    }

    // cr 49
    /** [event] without what left the game with a player (CR 800.4a): the objects gone, and damage to that player (CR 800.4e). */
    private fun withoutLeft(s: arcanum.engine.state.GameState, event: PlannedEvent): PlannedEvent = when (event) {
        is PlannedEvent.Damage -> event.copy(dealt = event.dealt.filter { d ->
            when (val to = d.recipient) {
                is arcanum.engine.state.TargetRef.Player -> !s.player(to.id).lost
                is arcanum.engine.state.TargetRef.Object -> s.obj(to.id) != null
            }
        })
        is PlannedEvent.Draw -> event
        is PlannedEvent.Counters -> event.copy(on = event.on.filter { s.obj(it) != null })
        is PlannedEvent.DeclareAttackers -> event.copy(attacks = event.attacks.filter { s.obj(it.attacker) != null })
        is PlannedEvent.DeclareBlockers -> event.copy(blocks = event.blocks.filter { s.obj(it.blocker) != null && s.obj(it.attacker) != null })
        is PlannedEvent.Move -> event.copy(ids = event.ids.filter { s.obj(it) != null })
        is PlannedEvent.PlayLand -> event
        is PlannedEvent.RevealDrawn -> event.copy(cards = event.cards.filter { s.obj(it.card) != null })
    }

    private fun perform(act: Act, event: PlannedEvent) {
        val cause = Cause(event.controller, event.source, key = "event:${act.state.nextTimestamp()}")
        when (event) {
            is PlannedEvent.Damage -> Actions.damage(act, cause, event.dealt, event.cantBePrevented)
            is PlannedEvent.Draw -> {
                Actions.draw(act, cause, event.player, event.count)
                event.also.forEach { Actions.draw(act, cause.copy(controller = it.player), it.player, it.count) }
            }
            // cr 15, CR 715.3c, 603.2c: put at once, one event ("whenever you put one or more lore counters on one or more Sagas" triggers once)
            is PlannedEvent.Counters -> act.recorder.countersTogether { event.on.forEach {
                Actions.putCounters(act, cause, arcanum.engine.state.TargetRef.Object(it), event.kind, event.amount)
            } }
            is PlannedEvent.DeclareAttackers -> {
                val costs = arcanum.engine.combat.CombatRules.attackCosts(arcanum.engine.casting.Snapshot(act.state), event.attacks)
                // CR 508.1f before 508.1i–j: the attackers and the creatures enlisted are tapped before the costs are paid
                arcanum.engine.combat.Combat.tapForAttack(act.state, act::record, event.attacks)
                arcanum.engine.combat.Combat.payCosts(act, event.controller, costs)
                arcanum.engine.combat.Combat.becomeAttacking(act.state, act::record, event.attacks)
            }
            is PlannedEvent.DeclareBlockers -> {
                val costs = arcanum.engine.combat.CombatRules.blockCosts(arcanum.engine.casting.Snapshot(act.state), event.blocks)
                if (event.chosenBy != null) costs.groupBy { it.creature }.forEach { (creature, asked) ->
                    val cost = arcanum.api.Cost(asked.flatMap { it.cost.parts })
                    if (!act.yesNo(event.controller, creature, "Pay the cost for this creature to block?", cost)) {
                        arcanum.engine.combat.Combat.declinedToPay(act.state, act::record, creature)
                        return
                    }
                }
                arcanum.engine.combat.Combat.payCosts(act, event.controller, costs)
                arcanum.engine.combat.Combat.block(act.state, act::record, event.controller, event.blocks)
            }
            is PlannedEvent.Move -> Actions.move(act, cause, event.ids.map {
                PlannedMove(it, event.to, controller = event.under, tapped = event.tapped, meanings = event.meanings)
            })
            is PlannedEvent.PlayLand -> perform(act, arcanum.engine.casting.Casting.landPlay(act, event) ?: return)
            is PlannedEvent.RevealDrawn -> Actions.revealDrawn(act, event.cards)
        }
    }
}
