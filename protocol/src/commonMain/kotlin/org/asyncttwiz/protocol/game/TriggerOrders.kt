package org.asyncttwiz.protocol.game

import arcanum.api.CardDefinition
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.DelayedTrigger
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.StackItem
import arcanum.engine.view.ObjectView
import arcanum.engine.view.View
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * STK-172, SYS-063, STK-185 (owner, 2026-12-23): whether every order of the triggers a player is asked to order ([Decision.OrderTriggers],
 * CR 603.3b) ends the same, so that Quick may put them on the Stack in the engine's order without asking. Each order is played on a copy
 * of the game: the triggers put on the Stack in that order, then every player passing until they (and whatever they trigger) have
 * resolved; the games those orders end in are then compared. Asked instead when any order meets a question on the way (a target, a
 * "you may", a random result, another order to choose), when resolving them would take over [INPUTS] inputs, or for more than [MOST]
 * triggers. The judgement is the same on every device and on the server (it counts inputs, never time), which takes a Quick answer
 * from the other player's device only when it judges it so too (SYS-206).
 *
 * The games are compared as the rules read them, where they differ from the game at the question: the objects, zones, players, Stack
 * items, effects, delayed triggers, the turn, combat and priority, and what the view makes of each object and player (its
 * characteristics after every continuous effect, so effects whose timestamps order them on one object differ where it shows). Not
 * compared: timestamps themselves, the ids the engine names new tokens, abilities and effects by (they follow the order they were made
 * in), the order of lists the rules never read in order (a hand, statuses, counters, mana in a pool, an object's use counts), and what
 * happened on the way (the game's log: what the rules ask of it is a count, the same in any order).
 */
internal object TriggerOrders {
    /** The most triggers whose orders are compared (4: 24 orders); more are always asked. */
    const val MOST = 4

    /** The most inputs one order is played with: its triggers' resolutions and what they trigger. One that needs more is asked. */
    const val INPUTS = 40

    /** The last judgement with what it was made for: the device asks again for the same decision as it plays and shows. */
    @kotlin.concurrent.Volatile private var last: Pair<Any, WhoActs.QuickJudgement>? = null

    /** The judgement of [d], open on [model]: the engine's own order when every order ends the same, else why the player is asked. */
    fun judged(model: GameModel, d: Decision.OrderTriggers): WhoActs.QuickJudgement {
        if (d.triggers.size > MOST) return WhoActs.QuickJudgement(null, "${d.triggers.size} triggers, more than $MOST to compare")
        val s = model.engine
        if (s.pending?.decision?.id != d.id) return WhoActs.QuickJudgement(null, "not the open decision")
        val key = listOf(s.pending, s.askedEveryChoice, s.timestampCounter, s.turn, s.priority, s.combat, s.statuses, s.players.toList(), s.objects.toMap(),
            s.battlefield.toList(), s.stack.toList(), s.exile.toList(), s.command.toList(), s.stackItems.toMap(), s.effects.toMap(),
            s.delayedTriggers.toMap())
        last?.let { (k, made) -> if (k == key) return made }
        return compare(model, d).also { last = key to it }
    }

    private fun compare(model: GameModel, d: Decision.OrderTriggers): WhoActs.QuickJudgement {
        val began = kotlin.time.TimeSource.Monotonic.markNow()
        fun slow(): String = began.elapsedNow().let { if (it.inWholeMilliseconds > SLOW_MS) ", judged slowly, in $it" else "" }
        val orders = orders(d.triggers.map { it.index })
        val probe = model.copy()
        val start = Start(probe.engine, probe.view())
        var first: List<String>? = null
        for (order in orders) {
            val ended = when (val played = play(probe, d, order, start)) {
                is Played.Stopped -> return WhoActs.QuickJudgement(null, "order ${said(order)}: ${played.why}${slow()}")
                is Played.Ended -> played.parts
            }
            val was = first
            if (was == null) first = ended
            else if (was != ended)
                return WhoActs.QuickJudgement(null, "orders ${said(orders.first())} and ${said(order)} end differently: ${difference(was, ended)}${slow()}")
        }
        return WhoActs.QuickJudgement(Input.Answer(d.id, Answer.Order(orders.first())),
            "every order of its ${d.triggers.size} triggers ends the same (${orders.size} orders compared: ${orders.joinToString(" ") { said(it) }}${slow()})")
    }

    /** Every order of [indices], the given one first. */
    private fun orders(indices: List<Int>): List<List<Int>> =
        if (indices.size <= 1) listOf(indices) else indices.flatMap { first -> orders(indices - first).map { listOf(first) + it } }

    /** An order as the record says it: its trigger indices in the order they go on the Stack. */
    private fun said(order: List<Int>): String =
        if (order.all { it in 0..9 }) order.joinToString("") else order.joinToString("-")

    /** Where two games' sorted parts first differ, in a few words: the start of the first part that differs, then each game's text
     * around the first character where they differ. */
    private fun difference(a: List<String>, b: List<String>): String {
        val i = a.indices.firstOrNull { it >= b.size || a[it] != b[it] } ?: return "the second has more: ${b.getOrNull(a.size)?.take(2 * AROUND)}"
        val x = a[i]
        val y = b.getOrNull(i) ?: return "the first has more: ${x.take(2 * AROUND)}"
        val at = x.commonPrefixWith(y).length
        val from = (at - AROUND).coerceAtLeast(0)
        fun near(t: String) = (if (from > 0) "…" else "") + t.substring(from, minOf(t.length, at + AROUND)) + (if (t.length > at + AROUND) "…" else "")
        return "${x.take(AROUND / 2)}… at ${near(x)} / ${near(y)}"
    }

    private sealed interface Played {
        class Ended(val parts: List<String>) : Played
        class Stopped(val why: String) : Played
    }

    /** [order] played on [probe] from the question to where its triggers have resolved, and taken back. */
    private fun play(probe: GameModel, d: Decision.OrderTriggers, order: List<Int>, start: Start): Played {
        val builder = EventBuilder(probe, "trigger-orders", "", d.player.value)
        try {
            builder.perform(Input.Answer(d.id, Answer.Order(order)))
            var inputs = 1
            while (Engine.result(probe.engine) == null) {
                val s = probe.engine
                s.pending?.decision?.let { return Played.Stopped("${it.kind} asked on the way") }
                if (s.stack.size <= start.stack.size) break
                val holder = s.priority.holder ?: return Played.Stopped("nobody holds priority with them on the Stack")
                if (inputs++ == INPUTS) return Played.Stopped("over $INPUTS inputs to resolve them")
                builder.perform(Input.PassPriority(holder))
            }
            return Played.Ended(parts(start, probe.engine, probe.view()))
        } catch (e: IllegalArgumentException) {
            return Played.Stopped("refused: ${e.message}")
        } catch (e: IllegalStateException) {
            return Played.Stopped("refused: ${e.message}")
        } finally {
            builder.abandon()
        }
    }

    /** The game at the question, as [parts] compares the games after it with it. */
    private class Start(state: GameState, val view: View) {
        val objects: Map<ObjectId, GameObject> = state.objects.toMap()
        val definitions: Map<CardId, CardDefinition> = objects.values.associate { it.card to it.definition }
        val players: Map<PlayerId, PlayerState> = state.players.associateBy { it.id }
        val battlefield = state.battlefield.toList()
        val stack = state.stack.toList()
        val exile = state.exile.toList()
        val command = state.command.toList()
        val stackItems: Map<ObjectId, StackItem> = state.stackItems.toMap()
        val effects: Map<EffectId, EffectObject> = state.effects.toMap()
        val delayed: Map<EffectId, DelayedTrigger> = state.delayedTriggers.toMap()
        val turn = state.turn
        val priority = state.priority
        val combat = state.combat
        val statuses = state.statuses
        val pending = state.pending
        val effectIds: Set<String> = (effects.keys + delayed.keys).map { it.value }.toSet()
        val stackIds: Set<String> = stackItems.keys.map { idText(it) }.toSet()
    }

    /**
     * What [end] (with its [view]) has that differs from [start], each part as text with the order-made names masked: a sorted list, so two
     * games are the same when their lists are.
     */
    private fun parts(start: Start, end: GameState, view: View): List<String> {
        val masks = Masks(start, end)
        val out = mutableListOf<String>()
        fun <T> add(label: String, serializer: KSerializer<T>, value: T) {
            out += "$label " + text(EngineJson.json.encodeToJsonElement(serializer, value), masks)
        }
        fun gone(label: String, id: String) { out += "$label gone ${masks(id)}" }
        for (id in start.objects.keys + end.objects.keys) {
            val was = start.objects[id]
            val now = end.objects[id]
            if (was == now) continue
            if (now == null) { gone("object", idText(id)); continue }
            val printed = start.definitions[now.card] == now.definition
            add("object", GameObject.serializer(), now.copy(definition = BLANK))
            if (!printed) add("definition of ${masks(idText(id))}", CardDefinition.serializer(), now.definition)
        }
        fun zone(label: String, was: List<ObjectId>, now: List<ObjectId>, ordered: Boolean = false) {
            if (was != now) out += "$label " + now.map { masks(idText(it)) }.let { if (ordered) it else it.sorted() }.joinToString(",")
        }
        zone("battlefield", start.battlefield, end.battlefield)
        zone("stack", start.stack, end.stack, ordered = true)
        zone("exile", start.exile, end.exile)
        zone("command", start.command, end.command)
        for (p in end.players) if (start.players[p.id] != p) add("player", PlayerState.serializer(), p)
        for (id in start.stackItems.keys + end.stackItems.keys) {
            val now = end.stackItems[id]
            if (start.stackItems[id] == now) continue
            if (now == null) gone("stack item", idText(id)) else add("stack item", StackItem.serializer(), now)
        }
        for (id in start.effects.keys + end.effects.keys) {
            val now = end.effects[id]
            if (start.effects[id] == now) continue
            if (now == null) gone("effect", id.value) else add("effect", EffectObject.serializer(), now)
        }
        for (id in start.delayed.keys + end.delayedTriggers.keys) {
            val now = end.delayedTriggers[id]
            if (start.delayed[id] == now) continue
            if (now == null) gone("delayed trigger", id.value) else add("delayed trigger", DelayedTrigger.serializer(), now)
        }
        if (start.turn != end.turn) add("turn", arcanum.engine.state.TurnState.serializer(), end.turn)
        if (start.priority != end.priority) add("priority", arcanum.engine.state.PriorityState.serializer(), end.priority)
        if (start.combat != end.combat) out += "combat " + (end.combat?.let { c ->
            text(EngineJson.json.encodeToJsonElement(arcanum.engine.state.CombatState.serializer(), c), masks) } ?: "none")
        if (start.statuses != end.statuses) out += "statuses " + end.statuses.map {
            text(EngineJson.json.encodeToJsonElement(arcanum.engine.state.GameStatus.serializer(), it), masks) }.sorted().joinToString(",")
        if (start.pending != end.pending) out += "pending ${end.pending?.decision?.kind}"
        Engine.result(end)?.let { add("result", arcanum.engine.setup.GameResult.serializer(), it) }
        // The view: what each object and player is now, after every continuous effect (an effect's place among others shows here)
        for ((id, now) in view.objects) {
            if (start.view.objects[id] == now) continue
            add("seen", ObjectView.serializer(), now.copy(obj = null, base = null, copiable = null))
        }
        for ((id, now) in view.players) if (start.view.players[id] != now) add("seen player", arcanum.engine.view.PlayerView.serializer(), now)
        if (start.view.game != view.game) add("seen game", arcanum.engine.view.GameView.serializer(), view.game)
        return out.sorted()
    }

    /** The names an order makes, masked: the ids of tokens and copies created on the way, and of the abilities and effects put on the
     * Stack or created (the engine names them by the timestamp they were made with). */
    private class Masks(private val start: Start, end: GameState) {
        private val newCards: Set<String> = end.objects.values.map { it.card.value }.filter { CardId(it) !in start.definitions }.toSet()
        private val newEffects: Set<String> = (end.effects.keys + end.delayedTriggers.keys).map { it.value }.filter { it !in start.effectIds }.toSet()

        operator fun invoke(s: String): String = when {
            s in newEffects -> "effect:new"
            s in newCards -> "card:new"
            s.startsWith("s:") && s !in start.stackIds -> "s:new"
            else -> cardOf(s)?.takeIf { CardId(it) !in start.definitions }?.let { "c:new" } ?: s
        }
    }

    /**
     * [e] as text: object keys sorted, [LEFT_OUT] ones left out, masked names. Lists keep their order but for [UNORDERED] ones and every
     * list inside a [COUNTS] object ([counts]).
     */
    private fun text(e: JsonElement, masks: Masks, ordered: Boolean = true, counts: Boolean = false): String = when (e) {
        is JsonObject -> e.entries.filter { it.key !in LEFT_OUT }.map { (k, v) ->
            JsonPrimitive(masks(k)).toString() + ":" + text(v, masks, !counts && k !in UNORDERED, counts || k == COUNTS)
        }.sorted().joinToString(",", "{", "}")
        is JsonArray -> e.map { text(it, masks, counts = counts) }.let { if (ordered) it else it.sorted() }.joinToString(",", "[", "]")
        // JsonNull too: its content is "null"
        is JsonPrimitive -> if (e.isString) JsonPrimitive(masks(e.content)).toString() else e.content
    }

    private fun idText(id: ObjectId): String = when (id) {
        is ObjectId.Card -> "c:${id.card.value}#${id.zoneChanges}"
        is ObjectId.StackItem -> "s:${id.id}"
    }

    /** The card of an object id's text (`c:<card>#<n>`), or null. */
    private fun cardOf(s: String): String? {
        if (!s.startsWith("c:")) return null
        val hash = s.lastIndexOf('#')
        return if (hash > 2 && s.substring(hash + 1).toIntOrNull() != null) s.substring(2, hash) else null
    }

    /**
     * What is left out of the comparison: timestamps (their order is what an order changes; where it matters it shows in the view), and
     * the counts of an ability's uses this turn a resolution names for its own "if this is the second time" (the engine's internal
     * `Evaluator.USES_RESOLVED` and `USES_ACTIVATED`), which the effects it creates keep with their names: the counts themselves are the
     * object's ([COUNTS]).
     */
    private val LEFT_OUT = setOf("timestamp", "\$uses-resolved", "\$uses-activated")
    /**
     * Lists whose order the rules never read: a hand's and the cards outside the game (CR 402.3), counter kinds, statuses and marks
     * (one of each kind), and mana in a pool (CR 106.4).
     */
    private val UNORDERED = setOf("hand", "outside", "counters", "statuses", "marks", "manaPool")
    /** An object's uses by turn (activations, resolutions, triggers, modes): counts by ability, kept in the order they were first made. */
    private const val COUNTS = "uses"
    private const val SLOW_MS = 50
    /** How many characters around a difference the record shows. */
    private const val AROUND = 60
    /** What a changed object is written with in place of its definition: its card's own, unchanged, is not compared again. */
    private val BLANK = CardDefinition(Layout.Normal, listOf(FaceDefinition("")))
}
