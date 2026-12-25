package org.asyncttwiz.protocol.game

import arcanum.api.Ability
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A player's autoplay for one game (owner, 2026-12-06): the answers they asked to be remembered, in the order they were
 * remembered (the last one last). Part of their [PlaySettings], kept on the server like the response mode: outside undo,
 * rewinds and the game's history, and no event. Whichever device runs the step answers a remembered question for them as
 * their own answer ([WhoActs]'s engine-automatic answers), the other player's device too; never while they are in Control
 * (the caller passes no autoplay of a player in Control). A new game starts with none.
 */
@Serializable
data class Autoplay(val remembered: List<Remembered> = emptyList()) {
    /** This autoplay with [entry] remembered last; one already remembered for the same thing ([Remembered.same]) is replaced. */
    fun with(entry: Remembered): Autoplay = Autoplay((remembered.filterNot { it.same(entry) } + entry).takeLast(MAX_ENTRIES))

    /** This autoplay without [entry] (one for the same thing, [Remembered.same]). */
    fun without(entry: Remembered): Autoplay = Autoplay(remembered.filterNot { it.same(entry) })

    val isEmpty: Boolean get() = remembered.isEmpty()

    companion object {
        /** The most entries a game's autoplay keeps (the server refuses more). */
        const val MAX_ENTRIES = 200
        /** The longest text an entry may hold (a name, an ability's text, a question). */
        const val MAX_TEXT = 2000
        /** The most abilities a remembered trigger group holds (a larger one isn't remembered). */
        const val MAX_GROUP = 64
    }
}

/**
 * Which ability an autoplay entry is about: an ability of a card named [name] whose text reads [text] (owner, 2026-12-06:
 * the same ability of a card with the same name, or of a token of that card, a copy having its name and abilities).
 */
@Serializable
data class AbilityKey(val name: String, val text: String)

/** One remembered answer of a player's [Autoplay]. [cards]: an ATW card id per ability it is about, for drawing it (null: none known). */
@Serializable
sealed interface Remembered {
    val cards: List<String?>

    /** Whether this and [other] are about the same thing, so the later one replaces the earlier. */
    fun same(other: Remembered): Boolean

    /** The yes or no to the "you may" question [question] of [ability] (only the yes or no: what a yes asks next is asked). */
    @Serializable @SerialName("may")
    data class May(val ability: AbilityKey, val question: String, val yes: Boolean, override val cards: List<String?> = emptyList()) : Remembered {
        override fun same(other: Remembered): Boolean = other is May && other.ability == ability && other.question == question
    }

    /**
     * A group of triggers remembered as "I don't care" with the order sent locked: [abilities] distinct, in the order they
     * went on the Stack (the first first, CR 603.3b). Triggers to order that all belong to it go on in this order.
     */
    @Serializable @SerialName("order")
    data class Order(val abilities: List<AbilityKey>, override val cards: List<String?> = emptyList()) : Remembered {
        override fun same(other: Remembered): Boolean = other is Order && other.abilities.toSet() == abilities.toSet()
    }
}

/** How remembered answers find their questions (owner, 2026-12-06), the same on every device and the server. */
object Autoplays {
    /**
     * What [player]'s autoplay [autoplay] answers to [decision] on [model] (the open decision), with the entry that answers it,
     * or null: a "you may" whose ability and question have a remembered yes or no (a yes only where it can be paid), or triggers
     * to order that all belong to a remembered group (the smallest such group; of the same size, the one remembered last).
     */
    fun answer(model: GameModel, decision: Decision, autoplay: Autoplay?): Pair<Input.Answer, Remembered>? {
        if (autoplay == null || autoplay.isEmpty) return null
        if (model.engine.pending?.decision?.id != decision.id) return null
        return when (decision) {
            is Decision.May -> {
                // Owner, 2026-12-15 (problem report 6QKG9L): a question asked once per object is answered for each object
                if (perObject(model)) return null
                val (ability, question) = mayKey(model, decision) ?: return null
                val entry = autoplay.remembered.lastOrNull { it is Remembered.May && it.ability == ability && it.question == question }
                    as Remembered.May? ?: return null
                if (entry.yes && !decision.payable) return null
                Input.Answer(decision.id, Answer.YesNo(entry.yes)) to entry
            }
            is Decision.OrderTriggers -> {
                val keys = decision.triggers.map { triggerKey(model, it) ?: return null }
                val wanted = keys.toSet()
                val group = autoplay.remembered.withIndex().filter { (_, e) -> e is Remembered.Order && e.abilities.containsAll(wanted) }
                    .minWithOrNull(compareBy<IndexedValue<Remembered>> { (it.value as Remembered.Order).abilities.size }.thenByDescending { it.index })
                    ?.value as Remembered.Order? ?: return null
                val order = decision.triggers.zip(keys).sortedBy { (_, key) -> group.abilities.indexOf(key) }.map { it.first.index }
                Input.Answer(decision.id, Answer.Order(order)) to group
            }
            else -> null
        }
    }

    /** [answer]'s input alone. */
    fun answerOf(model: GameModel, decision: Decision, autoplay: Autoplay?): Input.Answer? = answer(model, decision, autoplay)?.first

    /**
     * The entry remembering [answer] to [decision] on [model] (the open decision), or null when it can't be remembered: a "you
     * may" of a spell or ability resolving (not one asked while casting), or triggers to order whose abilities are all known.
     */
    fun entry(model: GameModel, decision: Decision, answer: Answer): Remembered? = when {
        perObject(model) -> null
        decision is Decision.May && answer is Answer.YesNo -> mayKey(model, decision)?.takeIf { (k, q) -> fits(k) && q.length <= Autoplay.MAX_TEXT }?.let { (ability, question) ->
            Remembered.May(ability, question, answer.yes, listOf(mayCard(model, decision)))
        }
        decision is Decision.OrderTriggers && answer is Answer.Order -> {
            val byIndex = decision.triggers.associateBy { it.index }
            val placed = answer.order.map { byIndex[it] ?: return null }
            val keys = placed.map { triggerKey(model, it)?.takeIf(::fits) ?: return null }
            val first = keys.withIndex().distinctBy { it.value }
            if (first.size > Autoplay.MAX_GROUP) return null
            Remembered.Order(first.map { it.value }, first.map { (i, _) -> placed[i].source?.let(::cardOf) })
        }
        else -> null
    }

    /** Owner, 2026-12-15 (problem report 6QKG9L): whether the open decision on [model] is asked once per object ("For each creature, its
     * controller sacrifices it unless they pay X life", [arcanum.engine.Pending.about]): its answer is about that object only, so it is
     * neither remembered nor answered from a remembered one. */
    private fun perObject(model: GameModel): Boolean = model.engine.pending?.about?.isNotEmpty() == true

    private fun fits(key: AbilityKey) = key.name.length <= Autoplay.MAX_TEXT && key.text.length <= Autoplay.MAX_TEXT

    /** Whether [decision] on [model] has a Remember switch: an answer to it could be remembered ([entry]). */
    fun rememberable(model: GameModel, decision: Decision): Boolean = when (decision) {
        is Decision.May -> entry(model, decision, Answer.YesNo(true)) != null
        is Decision.OrderTriggers -> entry(model, decision, Answer.Order(decision.triggers.map { it.index })) != null
        else -> false
    }

    /** The ability and question of "you may" [decision]: the spell or ability resolving that asks it ([resolving]), or what asks
     * for the reveal of a card being drawn ([revealing]), whose ability is the question's own sentence. */
    private fun mayKey(model: GameModel, decision: Decision.May): Pair<AbilityKey, String>? {
        val item = resolving(model.engine) ?: return null
        revealing(model, decision, item)?.let { id -> return nameOf(model, id, item)?.let { AbilityKey(it, decision.text) to decision.text } }
        val source = itemSource(item)
        val name = nameOf(model, source, item) ?: return null
        val text = abilityText(item.ability) ?: item.origin?.key ?: return null
        return AbilityKey(name, text) to decision.text
    }

    private fun mayCard(model: GameModel, decision: Decision.May): String? =
        resolving(model.engine)?.let { revealing(model, decision, it) ?: itemSource(it) }?.let(::cardOf)

    /**
     * What asks for the reveal of a card being drawn while [item] resolves, null when [decision] isn't that question: the card drawn
     * itself, in the library until it is answered (miracle, CR 702.94a), or a permanent, about that card ([Decision.May.about]). It is
     * no question of [item], which only draws: kept for [item], one card's remembered answer was given for every other miracle card
     * [item] drew later (push review 2026-12-24).
     */
    private fun revealing(model: GameModel, decision: Decision.May, item: StackItem): ObjectId? = decision.source?.takeIf {
        decision.about.isNotEmpty() || it != itemSource(item) && model.engine.obj(it)?.zone == arcanum.api.Zone.Library
    }

    /** The spell or ability whose resolution the open decision on [state] is part of (CR 608.2), or null (a cast's question,
     * a trigger being put on the Stack, a turn-based action). */
    private fun resolving(state: GameState): StackItem? {
        val c = state.pending?.continuation as? Continuation.Resolving ?: return null
        return state.stackItems[c.item] ?: c.left
    }

    /** What [item] is about: its source for an ability, its card for a spell. */
    private fun itemSource(item: StackItem): ObjectId = item.source?.takeIf { item.id is ObjectId.StackItem } ?: item.id

    /** The ability of trigger [trigger] on [model]: its source's name and its text (a keyword's trigger by its keyword). */
    private fun triggerKey(model: GameModel, trigger: arcanum.engine.decision.TriggerOption): AbilityKey? {
        val name = trigger.source?.let { nameOf(model, it, null) } ?: return null
        val text = trigger.text ?: trigger.origin?.key ?: return null
        return AbilityKey(name, text)
    }

    /** The name of [id] on [model] (its last known name once it has left, CR 608.2h), or null when it has none. */
    private fun nameOf(model: GameModel, id: ObjectId, item: StackItem?): String? =
        model.view()[id]?.characteristics?.name?.takeIf { it.isNotEmpty() }
            ?: item?.snapshots?.firstOrNull { it.id == id }?.characteristics?.name?.takeIf { it.isNotEmpty() }
            ?: arcanum.engine.Inspect.lastKnown(model.engine, id)?.characteristics?.name?.takeIf { it.isNotEmpty() }

    private fun abilityText(ability: Ability?): String? = when (ability) {
        is Ability.Triggered -> ability.text
        is Ability.Activated -> ability.text
        is Ability.Spell -> ability.text
        else -> null
    }?.trim()?.takeIf { it.isNotEmpty() }

    /** The ATW card id of [id] (a card's engine id is its ATW id), for drawing an entry. */
    private fun cardOf(id: ObjectId): String? = (id as? ObjectId.Card)?.card?.value

    /** For the logs: an entry in a few words. */
    fun describe(entry: Remembered): String = when (entry) {
        is Remembered.May -> "${if (entry.yes) "yes" else "no"} to \"${entry.question.take(80)}\" of ${entry.ability.name}'s \"${entry.ability.text.take(80)}\""
        is Remembered.Order -> "the order " + entry.abilities.joinToString(" then ") { "${it.name}'s \"${it.text.take(60)}\"" }
    }

    /** For the logs: what changed from [before] to [after], one line per entry remembered or cleared, then how many it holds. */
    fun changes(before: Autoplay, after: Autoplay): List<String> {
        if (before == after) return emptyList()
        val cleared = before.remembered.filter { it !in after.remembered }.map { "cleared ${describe(it)}" }
        val added = after.remembered.filter { it !in before.remembered }.map { "remembered ${describe(it)}" }
        return cleared + added + "${after.remembered.size} remembered in all"
    }

    /** The players' autoplays a device or the server counts (SYS-071: never of a player in Control), from each player's mode and autoplay. */
    fun counted(settings: Map<PlayerId, Pair<ResponseMode, Autoplay>>): Map<PlayerId, Autoplay> =
        settings.filterValues { (mode, autoplay) -> mode != ResponseMode.FullControl && !autoplay.isEmpty }.mapValues { it.value.second }
}
