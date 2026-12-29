@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.CardDefinition
import arcanum.api.Layout
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EnginePreferences
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent

/**
 * HIS-243, HIS-246 (owner 2026-11-29): a board on the engine where Alice, in her Main 1, casts invented spells with choices and
 * pays them from her lands and a Treasure, each cast or activation an event as a game records it ([cast], [activate]): Ember
 * Blaze ({X}{R}, kicker {1}, a creature sacrificed as it is cast: X damage to any target), Ember Charm (choose one: 2 damage to
 * any target, or you gain 3 life), Ember Toll ({1}{R}, discard a card and pay 2 life as it is cast: draw two cards) and Vahor's
 * Ember Defiler's granted cost (red permanent spells may cost 2 life and {R} less, the Defilers' wording); Bob has an Ember Cub.
 * Alice's Ash Pup may have a dies trigger ([pupDies]). With [prelude] Alice has an Ember Prelude, whose delayed trigger adds {C}{C} in her
 * Main 2 ([pass], [toMainTwo]).
 */
class CastLogFixture(defiler: Boolean = false, aliceLife: Int = 20, pupDies: Boolean = false, freeCasts: Boolean = false, prelude: Boolean = false) {
    val alice = PlayerId("alice")
    val bob = PlayerId("bob")
    val names = mapOf("alice" to "Alice", "bob" to "Bob")
    private val objects = LinkedHashMap<ObjectId, GameObject>()
    private val battlefield = mutableListOf<ObjectId>()
    private val hands = mutableMapOf<PlayerId, MutableList<ObjectId>>()
    private val graveyards = mutableMapOf<PlayerId, MutableList<ObjectId>>()
    private var time = 0L

    private fun add(owner: PlayerId, zone: Zone, definition: CardDefinition, token: Boolean = false): ObjectId.Card {
        val id = ObjectId.Card(CardId("${owner.value}.${objects.size}"), 0)
        objects[id] = GameObject(id, owner, if (zone == Zone.Battlefield) owner else null, zone, definition, token = token, timestamp = ++time,
            controlSince = if (zone == Zone.Battlefield) arcanum.engine.state.ControlSince(owner, 1) else null)
        when (zone) {
            Zone.Battlefield -> battlefield += id
            Zone.Graveyard -> graveyards.getOrPut(owner) { mutableListOf() } += id
            else -> hands.getOrPut(owner) { mutableListOf() } += id
        }
        return id
    }

    val mountain = add(alice, Zone.Battlefield, card("Mountain", null, "Basic Land — Mountain"))
    val forest = add(alice, Zone.Battlefield, card("Forest", null, "Basic Land — Forest"))
    val otherForest = add(alice, Zone.Battlefield, card("Forest", null, "Basic Land — Forest"))
    val treasure = add(alice, Zone.Battlefield, CardDefinition(Layout.Normal, listOf(arcanum.api.PredefinedTokens.face("Treasure")!!)), token = true)
    /** With [pupDies]: "When this creature dies, you gain 1 life." */
    val pup = add(alice, Zone.Battlefield, card("Ash Pup", "{R}", "Creature — Elemental Dog", if (pupDies) "When this creature dies, you gain 1 life." else "", "1", "1"))
    val cub = add(bob, Zone.Battlefield, card("Ember Cub", "{R}", "Creature — Elemental Cat", "", "2", "1"))
    val blaze = add(alice, Zone.Hand, card("Ember Blaze", "{X}{R}", "Sorcery",
        "Kicker {1}\nAs an additional cost to cast this spell, sacrifice a creature.\nEmber Blaze deals X damage to any target."))
    val charm = add(alice, Zone.Hand, card("Ember Charm", "{R}", "Instant",
        "Choose one —\n• Ember Charm deals 2 damage to any target.\n• You gain 3 life."))
    val toll = add(alice, Zone.Hand, card("Ember Toll", "{1}{R}", "Sorcery",
        "As an additional cost to cast this spell, discard a card and pay 2 life.\nDraw two cards."))
    val spare = add(alice, Zone.Hand, card("Ember Spare", "{R}", "Sorcery", "Draw a card."))
    val kit = add(alice, Zone.Hand, card("Ember Kit", "{R}", "Creature — Elemental Fox", "", "1", "1"))
    val defilerId = if (defiler) add(alice, Zone.Battlefield, card("Vahor's Ember Defiler", "{2}{R}", "Legendary Creature — Elemental",
        "As an additional cost to cast red permanent spells, you may pay 2 life. Those spells cost {R} less to cast if you paid life this way. " +
            "This effect reduces only the amount of red mana you pay.", "3", "3")) else null
    /** HIS-253 (owner, 2026-12-01): a creature with evoke, a sorcery with flashback in Alice's graveyard and, with [freeCasts], a
     * permanent letting her cast spells from her hand without paying their mana costs. */
    val wisp = add(alice, Zone.Hand, card("Ember Wisp", "{3}{R}", "Creature — Elemental", "Evoke {R}", "2", "2"))
    val reprise = add(alice, Zone.Graveyard, card("Ember Reprise", "{3}{R}", "Sorcery", "Draw a card.\nFlashback {R}"))
    val mind = if (freeCasts) add(alice, Zone.Battlefield, card("Ember Mind", "{7}{U}", "Enchantment",
        "You may cast spells from your hand without paying their mana costs.")) else null

    /** With [prelude]: a sorcery whose delayed trigger, once it has left, adds mana (CR 603.7d). */
    val prelude = if (prelude) add(alice, Zone.Hand, card("Ember Prelude", "{R}", "Sorcery",
        "You gain 1 life. Add {C}{C} at the beginning of your next main phase this turn.")) else null

    /** The board as it now is. */
    val state: GameState = GameState.of(
        players = listOf(PlayerState(alice, aliceLife, hand = hands[alice].orEmpty(), library = List(5) { lib(it) },
            graveyard = graveyards[alice].orEmpty()), PlayerState(bob, 20)),
        objects = objects + libraryCards, battlefield = battlefield,
        turn = TurnState(3, alice, TurnStep.PrecombatMain), priority = PriorityState(alice))

    private val libraryCards: Map<ObjectId, GameObject> get() = (0 until 5).associate { i ->
        lib(i) to GameObject(lib(i), alice, null, Zone.Library, card("Mountain", null, "Basic Land — Mountain"), timestamp = 100L + i)
    }

    private fun lib(i: Int) = ObjectId.Card(CardId("alice.library$i"), 0)

    /** Every event so far, oldest first. */
    val events = mutableListOf<GameEvent>()

    /**
     * Alice casts [card]: each question answered by [choose] (else Yes to a "may", the least X, [target] or the engine's
     * first), her mana paid by [sources] in order (the first way each offers) or, without them, the engine's suggestion.
     * Returns the cast's event, recorded.
     */
    fun cast(card: ObjectId, target: TargetRef? = null, sources: List<ObjectId>? = null, choose: (Decision) -> Answer? = { null }): GameEvent =
        record(Input.Cast(alice, card), target, sources, choose)

    /** Alice casts [card] the first way the engine offers her now that [way] accepts (evoke, flashback, a permission), each question
     * answered as [cast] does. */
    fun castWay(card: ObjectId, sources: List<ObjectId>? = null, way: (Input.Cast) -> Boolean): GameEvent =
        record(Engine.options(state, alice, EnginePreferences.of(state)).filterIsInstance<Input.Cast>().first { it.card == card && way(it) },
            null, sources) { null }

    /** Alice activates [source]'s first ability the engine offers her now (a land's mana ability: its mana floats). */
    fun activate(source: ObjectId): GameEvent {
        val input = Engine.options(state, alice, EnginePreferences.of(state)).filterIsInstance<Input.Activate>().first { it.source == source }
        return record(input, null, null) { null }
    }

    /** The player with priority passes it; the event. */
    fun pass(): GameEvent = record(Input.PassPriority(requireNotNull(state.priority.holder)), null, null) { null }

    /** Both pass, attacking and blocking with nothing, until Alice's Main 2. */
    fun toMainTwo() {
        while (state.turn.step != TurnStep.PostcombatMain) {
            if (state.priority.holder != null) pass()
            else record(listOf(alice, bob).flatMap { Engine.options(state, it, EnginePreferences.of(state)) }.first {
                (it is Input.DeclareAttackers && it.attacks.isEmpty()) || (it is Input.DeclareBlockers && it.blocks.isEmpty()) }, null, null) { null }
        }
    }

    private fun record(input: Input, target: TargetRef?, sources: List<ObjectId>?, choose: (Decision) -> Answer?): GameEvent {
        val steps = mutableListOf<EngineStep>()
        var next = input
        while (true) {
            val changes = Engine.perform(state, next, EnginePreferences.of(state)).changes
            changes.forEach(state::apply)
            steps += EngineStep(next, changes)
            val d = state.pending?.decision ?: break
            if (d is Decision.Random || Host.decider(state, d.player) != alice) break
            val answer = choose(d) ?: when (d) {
                is Decision.May -> Answer.YesNo(true)
                is Decision.Announce -> Answer.Number(maxOf(d.min, 1))
                is Decision.Targets -> target?.let { Answer.Targets(listOf(it)) }
                is Decision.ManaPayment -> Answer.ManaPayment(sources?.mapNotNull { s ->
                    d.options.filterIsInstance<ManaUse.Ability>().filter { it.source == s }
                        .let { ways -> ways.firstOrNull { it.color == arcanum.api.Color.Red } ?: ways.firstOrNull() } } ?: d.suggestion)
                else -> null
            }
            next = answer?.let { Input.Answer(d.id, it) }
                ?: Engine.options(state, alice, EnginePreferences.of(state)).filterIsInstance<Input.Answer>().first { it.decision == d.id }
        }
        return GameEvent("e${events.size}", "p", alice.value, EnginePart(0, steps)).also { events += it }
    }

    /** The text of [event] for [viewer] ([EngineEventText.of]) as the game log shows it, on the board as it now is. */
    fun text(event: GameEvent, viewer: PlayerId = alice): String = EngineEventText.of(event, state, viewer.value, names, Departed.NONE)

    /** The indented lines under [event]'s line for [viewer] ([EngineConsequences.of]). */
    fun under(event: GameEvent, viewer: PlayerId = alice): List<String> = EngineConsequences.of(event, state, viewer.value, names, Departed.NONE).map { it.text }

    /** The game log's lines of every event so far for [viewer], as [EngineTimeline] makes them (each name in its player's colour). */
    fun log(viewer: PlayerId = alice): List<GameLogLine> = events.map { e ->
        val text = text(e, viewer)
        val marks = EngineEventText.marks(e, state, viewer.value, names, Departed.NONE)
        GameLogLine(HistoryTimelineEvent(e.id, EngineEventText.icon(e), text, EngineEventText.colourOf(e, listOf(alice.value, bob.value))),
            EngineEventText.pieces(text, marks).map { (t, owner) -> StackTextPiece(t, owner) },
            EngineConsequences.of(e, state, viewer.value, names, Departed.NONE).map { line -> line.pieces.map { (t, owner) -> StackTextPiece(t, owner) } })
    }

    companion object {
        fun card(name: String, cost: String?, type: String, text: String = "", power: String? = null, toughness: String? = null) =
            CardDefinition(Layout.Normal, listOf(OracleParser.parse(OracleCard(name, cost, type, text, power, toughness))))
    }
}
