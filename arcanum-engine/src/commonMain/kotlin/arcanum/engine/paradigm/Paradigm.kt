package arcanum.engine.paradigm

import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.engine.action.Act
import arcanum.engine.change.Change
import arcanum.engine.query.Context
import arcanum.engine.state.Bindings
import arcanum.engine.state.CopiableValues
import arcanum.engine.state.DelayedTrigger
import arcanum.engine.state.EffectId
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.view.Copiable

/**
 * Paradigm (CR 702.192a): "If this is the first time a spell you control with this spell's name has resolved this game, at the beginning of
 * each of your precombat main phases for the rest of the game, create a copy of this object in exile. You may cast the copy without paying
 * its mana cost" and "Exile this spell." Both are done as a spell with paradigm finishes resolving ([resolves]), a copy of one too (CR
 * 707.10): the repeating delayed trigger keeps the spell as it last was on the Stack ([NamedValue.Spell]), to copy it from wherever its card
 * is by then (CR 608.2h).
 */
internal object Paradigm {
    const val SPELL: String = "\$paradigm-spell"

    /** Whether [item], a spell or a copy of one, resolves with paradigm, so that it is exiled; if it is the first with its name that [player], who
     * controls it as it does, has resolved this game, the delayed triggered ability is created. Called before that resolution is counted. */
    fun resolves(act: Act, item: StackItem, player: PlayerId): Boolean {
        if (item.kind != StackItemKind.Spell && item.kind !is StackItemKind.SpellCopy) return false
        val times = act.view()[item.id]?.characteristics?.keywords.orEmpty().count { it == Keyword.Paradigm }
        if (times == 0) return false
        val first = !act.evaluator(Context(player, item.id, item.names, stackItem = item)).holds(Condition.ResolvedEarlierThisGame(Objects.Self, PlayerFilter.You))
        if (first) act.snapshot(item.id)?.let { seen ->
            val frozen = item.copy(snapshots = item.snapshots.filter { it.id != item.id } + seen.copy(copiable = Copiable(act.state).values(item.id) ?: seen.copiable))
            repeat(times) { act.record(Change.DelayedTriggerAdded(act.state.nextTimestamp().let { ts ->
                DelayedTrigger(EffectId("D$ts"), Trigger.On(EventPattern.StepBegins(TurnStep.PrecombatMain, PlayerFilter.You)), Instructions(steps = listOf(
                    Step.Do(Effect.CopyCard(Objects.Bound(SPELL), owner = Players.You, bind = "copy")),
                    Step.May(listOf(Step.Do(Effect.Cast(Objects.Bound("copy"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), player = Players.You))),
                    repeats = true, source = item.id, controller = player, timestamp = ts, createdTurn = act.state.turn.number,
                    names = Bindings.EMPTY.with(SPELL, NamedValue.Spell(frozen)), snapshots = listOf(seen),
                    text = "At the beginning of each of your precombat main phases for the rest of the game, create a copy of this spell in exile. You may cast the copy without " +
                        "paying its mana cost.")
            })) }
        }
        return true
    }

    /** The copiable values the spell [id] had as it last was on the Stack, kept in [names] by [resolves]; null when it isn't one. */
    fun lastValues(names: Bindings, id: ObjectId): CopiableValues? =
        (names[SPELL] as? NamedValue.Spell)?.item?.takeIf { it.id == id }?.snapshots?.lastOrNull { it.id == id }?.copiable
}
