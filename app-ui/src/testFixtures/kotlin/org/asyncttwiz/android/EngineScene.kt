@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ControlSince
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import org.asyncttwiz.automatum.EngineProjection
import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.CardDefinition
import org.asyncttwiz.protocol.DeckJson
import org.asyncttwiz.protocol.DefinitionFace
import org.asyncttwiz.protocol.InitialStarter
import org.asyncttwiz.protocol.PlayCard
import org.asyncttwiz.protocol.PlayContainer
import org.asyncttwiz.protocol.PlayPlayer
import org.asyncttwiz.protocol.PlayRoot
import org.asyncttwiz.protocol.PlayState
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.StarterChoice
import org.asyncttwiz.protocol.SubmittedDefinition
import org.asyncttwiz.protocol.game.EnginePreferences
import org.asyncttwiz.protocol.game.EngineView
import org.asyncttwiz.protocol.game.GameCards
import org.asyncttwiz.protocol.game.GameModel
import org.asyncttwiz.protocol.game.TableState

/**
 * A table on engine state for the shared UI's common tests: Alice and Bob in the [active] player's Main 1, with invented cards put
 * straight into their zones ([put], before [state] is first read), then played on by the rules ([cast], [resolve], [answer]) and drawn as
 * a player's board ([board]) with the choice open on it as their panel has it ([flows]).
 */
internal class EngineScene(private val active: String = ALICE) {
    /** An invented card: its engine definition and the card data the table draws, from the same words. */
    class Card(val name: String, cost: String? = "{0}", type: String = "Creature — Elf Scout", text: String = "", power: String? = null, toughness: String? = null) {
        val engine = CastLogFixture.card(name, cost, type, text, power, toughness)
        val data = CardDefinition(name, listOf(DefinitionFace("face/$name", name, typeLine = type, manaCost = cost.orEmpty(), rulesText = text,
            power = power.orEmpty(), toughness = toughness.orEmpty()))).let { SubmittedDefinition(DeckJson.digest(it), it) }
    }

    private val players = listOf(ALICE, BOB)
    private val objects = LinkedHashMap<ObjectId, GameObject>()
    private val zones = HashMap<Pair<String, Zone>, MutableList<ObjectId>>()
    private val data = HashMap<String, SubmittedDefinition>()
    private var clock = 0L

    /** Puts [cards] into [player]'s [zone] (a library's top first), each as [change] leaves it (face down, …); returns them. */
    fun put(player: String, zone: Zone, vararg cards: Card, change: (GameObject) -> GameObject = { it }): List<ObjectId.Card> = cards.map { card ->
        val id = ObjectId.Card(CardId("$player.${objects.size}"), 0)
        val here = PlayerId(player).takeIf { zone == Zone.Battlefield }
        // A card outside the game isn't among the play's prepared cards: the table finds its card data by its identity, which a game's cards have
        val engine = if (zone == Zone.Outside) GameCards.identified(card.engine, card.data.definition, card.data.digest) else card.engine
        objects[id] = change(GameObject(id, PlayerId(player), here, zone, engine, timestamp = ++clock, controlSince = here?.let { ControlSince(it, 1) }))
        zones.getOrPut(player to zone) { mutableListOf() } += id
        data[id.card.value] = card.data
        id
    }

    /** The game as it now is. */
    val state: GameState by lazy {
        for (player in players) if (zones[player to Zone.Library] == null) put(player, Zone.Library, LAND, LAND, LAND)
        GameState.of(
            players = players.map { p -> PlayerState(PlayerId(p), 20, library = zones[p to Zone.Library].orEmpty(), hand = zones[p to Zone.Hand].orEmpty(),
                graveyard = zones[p to Zone.Graveyard].orEmpty(), outside = zones[p to Zone.Outside].orEmpty()) },
            objects = objects, battlefield = objects.values.filter { it.zone == Zone.Battlefield }.map { it.id },
            exile = objects.values.filter { it.zone == Zone.Exile }.map { it.id },
            turn = TurnState(3, PlayerId(active), TurnStep.PrecombatMain, turnStarted = players.associate { PlayerId(it) to if (it == active) 3 else 2 }),
            priority = PriorityState(PlayerId(active)), timestampCounter = clock)
    }

    /** Performs [input], chance taking the first cards it may and winning every flip. */
    fun perform(input: Input) {
        var next = input
        while (true) {
            Engine.perform(state, next, EnginePreferences.of(state)).changes.forEach(state::apply)
            val random = state.pending?.decision as? Decision.Random ?: return
            next = Input.Answer(random.id, when (val what = random.what) {
                is RandomKind.Objects -> Answer.RandomObjects(what.among.take(what.count))
                RandomKind.CoinFlip -> Answer.CoinFlip(true)
                is RandomKind.Die -> Answer.DieRolls(List(what.count) { what.sides })
            })
        }
    }

    /** The player holding priority passes it. */
    fun pass() = perform(Input.PassPriority(requireNotNull(state.priority.holder) { "Nobody holds priority" }))

    /** [player] casts the free [card] the first way offered. */
    fun cast(player: String, card: ObjectId) = perform(Engine.options(state, PlayerId(player), EnginePreferences.of(state))
        .filterIsInstance<Input.Cast>().first { it.card == card })

    /** Answers the open decision. */
    fun answer(answer: Answer) = perform(Input.Answer(requireNotNull(state.pending) { "Nothing asked" }.decision.id, answer))

    /** The players pass until something is asked or the Stack is empty. */
    fun resolve() {
        while (state.pending == null && state.stack.isNotEmpty()) pass()
    }

    /** The table [viewer] sees now. */
    fun board(viewer: String): TableBoard {
        val model = GameModel(state.deepCopy(), TableState())
        val projected = EngineProjection.project(base(), model, viewer, "node")
        val visible = model.visible(PlayerId(viewer))
        return TableBoard("game", "play", "node", projected.board, projected.definitions, EngineView(model.engine, model.table, PlayerId(viewer), visible),
            EngineBoardValues.make(projected, "game", model.engine, viewer, model.view(), visible, EngineWorker.Direct))
    }

    /** The choice open on [viewer]'s board [play], as their panel draws it. */
    fun flows(viewer: String, play: TableBoard = board(viewer)): SharedFlowController = SharedFlowController(viewer, { play }, { }).also { it.load(play) }

    /** The play as it started: every card in its owner's library but those outside the game, of which it has only the card data. */
    private fun base(): PlayState {
        state
        val containers = players.flatMap { p -> PlayZone.entries.filter { it != PlayZone.STACK }.map { PlayContainer("$p/$it", it, p) } } +
            PlayContainer("stack", PlayZone.STACK)
        return PlayState("game", "play", "round", "start", PlayRoot("root", "branch"),
            BoardState(players.map { PlayPlayer(it) }, objects.values.filter { it.zone != Zone.Outside }.map { o ->
                val card = data.getValue(o.card.value)
                PlayCard(o.card.value, card.digest, o.owner.value, "${o.owner.value}/${PlayZone.LIBRARY}", card.definition.faces.first().faceId)
            }, containers, org.asyncttwiz.protocol.TurnState(active)),
            data.values.distinctBy { it.digest }, emptyList(), InitialStarter(StarterChoice(active), active))
    }

    companion object {
        const val ALICE = "alice"
        const val BOB = "bob"
        val NAMES = mapOf(ALICE to "Alice", BOB to "Bob")
        val LAND = Card("Forest", null, "Basic Land — Forest")
    }
}
