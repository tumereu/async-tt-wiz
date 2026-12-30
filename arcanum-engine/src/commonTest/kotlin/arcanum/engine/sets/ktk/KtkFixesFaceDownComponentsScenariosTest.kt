package arcanum.engine.sets.ktk

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.cardsSeen
import arcanum.engine.state.status
import arcanum.engine.view.AbilityOrigin
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** KTK fixes 3: each card of a merged permanent lies face up or face down by itself (CR 731.2e-j), a face-down one hidden from those who may not look at it
 * (CR 708.5) until it is turned face up or leaves the battlefield (CR 708.9). */
class KtkFixesFaceDownComponentsScenariosTest {
    private val lurker = Cards.invent("Hushwing Lurker", "{2}{G}", "Creature — Beast", "Vigilance\nMorph {1}{G}", "3/3")
    private val brute = Cards.invent("Hushwing Brute", "{3}{G}{G}", "Creature — Beast", "Mutate {2}{G}\nTrample", "6/6")
    private val beetle = Cards.invent("Hushwing Beetle", "{3}{G}", "Creature — Insect", "Mutate {G}\nReach", "1/5")
    private val shifter = Cards.inventFaces("Transform",
        face("Hushwing Shifter", "{1}{G}", "Creature — Beast", "Mutate {G}", "2/2", null, null),
        face("Hushwing Shifted", null, "Creature — Beast", "", "4/4", null, null))
    private val recall = Cards.invent("Hushwing Recall", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val fell = Cards.invent("Hushwing Fall", "{B}", "Instant", "Destroy target creature.")
    private val mirror = Cards.invent("Hushwing Mirror", "{U}", "Sorcery", "Create a token that's a copy of target creature.")
    private val unveil = Cards.invent("Hushwing Unveiling", "{R}", "Instant", "Turn target face-down creature face up.")

    /** "Turn target creature face down." (no parsed wording says it alone) */
    private val veil = Cards.define("Hushwing Veil", CardDefinition(Layout.Normal, listOf(FaceDefinition("Hushwing Veil", types = listOf(CardType.Sorcery),
        abilities = listOf(Ability.Spell(Instructions(steps = listOf(Step.Do(Effect.TurnFaceDown(Objects.Target("creature")))), targets = listOf(TargetSlot("creature",
            TargetKind.Objects(ObjectFilter.Type(CardType.Creature)), min = Value.Fixed(1), max = Value.Fixed(1))))))))))

    private val creatures = setOf(lurker, brute, beetle)

    /** Alice's Lurker face down, with [hand] in her hand and Forests for it. */
    private fun Scenario.hiding(vararg hand: String, covered: String = lurker): ObjectId.Card {
        players.forEach { it.library("Forest", "Forest", "Forest") }
        alice.battlefield(*Array(8) { "Forest" })
        alice.battlefield(covered, faceDown = true)
        alice.hand(*hand)
        return card(covered) as ObjectId.Card
    }

    private fun Scenario.mutates(card: String, target: String, where: String) {
        // Its mutate keyword is its first printed ability
        alice.casts(card, way = CastWay(alternative = AbilityOrigin.Expansion(AbilityOrigin.Printed(0, 0), 0)), target = target)
        allPass()
        assertTrue(pending is Decision.ChooseOption, "on top or under, not $pending")
        answer(Answer.Option(where))
        resolveAll()
    }

    private fun Scenario.plays(player: ScenarioPlayer, spell: String, target: String) {
        player.castsWithoutCosts(spell, target = target)
        resolveAll()
    }

    private fun merged(o: GameObject) = o.statuses.status<ObjectStatus.Merged>()

    /** Every card of the game by name, a merged permanent's each by itself. */
    private fun names(state: GameState): Map<CardId, String> = state.objects.values.flatMap { o ->
        listOf(o.card to o.definition.faces.first().name) + merged(o)?.let { it.above + it.below }.orEmpty().map { it.id.card to it.definition.faces.first().name }
    }.toMap()

    /** Which of the creatures' cards [player] knows. */
    private fun Scenario.known(player: ScenarioPlayer): Set<String> {
        val seen = state.cardsSeen(Host.visible(state, player.id))
        return names(state).filterKeys { it in seen }.values.filter { it in creatures }.toSet()
    }

    private fun Scenario.has(id: ObjectId, keyword: KeywordKind) = view()[id]!!.characteristics!!.hasKeyword(keyword)

    /** What the reveals recorded since [from] showed, by name. */
    private fun Scenario.revealed(from: Int): List<List<String>> = applied.drop(from).filterIsInstance<Change.Happened>().mapNotNull { it.event as? GameEvent.Revealed }
        .map { r -> r.ids.map { names(state).getValue((it as ObjectId.Card).card) } }

    // CR 731.2e, 708.5, 708.2: the creature is face up, its covered card still face down: its controller alone may look at it, nothing shows it and it gives no abilities
    @Test
    fun aFaceDownCardUnderAFaceUpOneStaysHidden() = scenario(players = 3) {
        val id = hiding(brute)
        val before = state.deepCopy()
        val from = applied.size
        mutates(brute, lurker, Mutate.ON_TOP)
        assertFalse(state.objOrThrow(id).faceDown)
        assertEquals(setOf(lurker, brute), known(alice))
        listOf(bob, carol).forEach {
            assertEquals(setOf(brute), known(it))
            assertTrue(id in Host.visible(state, it.id), "The creature itself is seen")
            assertFalse(id.card in Host.revealed(before, applied.drop(from), it.id), "Nothing showed its card")
        }
        assertTrue(has(id, Keyword.Trample))
        assertFalse(has(id, Keyword.Vigilance))
    }

    // CR 731.2e, 708.2a: a card merged under a face-down creature is face up there: everyone knows it, though the creature is a 2/2 without abilities
    @Test
    fun aCardMergedUnderAFaceDownCreatureIsFaceUp() = scenario(players = 3) {
        val id = hiding(brute)
        mutates(brute, lurker, Mutate.UNDER)
        assertTrue(state.objOrThrow(id).faceDown)
        assertEquals(setOf(lurker, brute), known(alice))
        listOf(bob, carol).forEach { assertEquals(setOf(brute), known(it)) }
        assertEquals(2, view()[id]!!.characteristics!!.power)
        assertFalse(has(id, Keyword.Trample))
    }

    // CR 708.9, 731.3: as it goes to a hand its owner reveals the card that lay face down, on top or under; the other one was known
    @Test
    fun theFaceDownCardIsRevealedAsItLeaves() = listOf(Mutate.ON_TOP, Mutate.UNDER).forEach { where ->
        scenario(players = 3) {
            val id = hiding(brute)
            bob.hand(recall)
            mutates(brute, lurker, where)
            val before = state.deepCopy()
            val from = applied.size
            plays(bob, recall, if (where == Mutate.ON_TOP) brute else lurker)
            assertEquals(listOf(listOf(lurker)), revealed(from), where)
            // (what the spell itself showed aside: cast, its card is public)
            val shown = Host.revealed(before, applied.drop(from), carol.id).map { names(state).getValue(it) }
            assertEquals(setOf(lurker), shown.toSet() - recall, where)
            expect {
                alice.hand has lurker
                alice.hand has brute
            }
        }
    }

    // CR 708.9: in a graveyard everyone sees both
    @Test
    fun bothCardsAreSeenInTheGraveyard() = scenario(players = 3) {
        val id = hiding(brute)
        bob.hand(fell)
        mutates(brute, lurker, Mutate.ON_TOP)
        val before = state.deepCopy()
        val from = applied.size
        plays(bob, fell, brute)
        assertEquals(setOf(lurker, brute), known(carol))
        assertTrue(id.card in Host.revealed(before, applied.drop(from), carol.id))
    }

    // CR 731.2f, 708.8: turned face down every card of it is face down; turned face up again by the Lurker's morph every card is face up, with all their abilities
    @Test
    fun everyCardTurnsWithThePermanent() = scenario(players = 3) {
        val id = hiding(brute, veil)
        mutates(brute, lurker, Mutate.ON_TOP)
        plays(alice, veil, brute)
        assertTrue(state.objOrThrow(id).faceDown)
        assertEquals(setOf(lurker, brute), known(alice))
        assertEquals(emptySet(), known(bob))
        val before = state.deepCopy()
        val from = applied.size
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == id })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        assertFalse(state.objOrThrow(id).faceDown)
        assertEquals(setOf(lurker, brute), known(bob))
        assertEquals(setOf(lurker, brute), Host.revealed(before, applied.drop(from), bob.id).map { names(state).getValue(it) }.toSet())
        assertTrue(has(id, Keyword.Trample) && has(id, Keyword.Vigilance))
    }

    // CR 731.2f: face down again once it had all been turned face up, no card of it is seen, the one merged under it face up neither
    @Test
    fun oneMergedUnderItTurnsUpAndDownWithIt() = scenario(players = 3) {
        val id = hiding(brute, unveil, veil)
        mutates(brute, lurker, Mutate.UNDER)
        plays(alice, unveil, lurker)
        assertEquals(setOf(lurker, brute), known(bob))
        assertTrue(has(id, Keyword.Trample) && has(id, Keyword.Vigilance))
        plays(alice, veil, lurker)
        assertEquals(emptySet(), known(bob))
    }

    // CR 731.2e, 702.140e: three cards: each goes on lying as it did as another merges with them
    @Test
    fun eachOfThreeCardsLiesByItself() = listOf(true, false).forEach { underFirst ->
        scenario(players = 3) {
            val id = hiding(brute, beetle)
            if (underFirst) mutates(brute, lurker, Mutate.UNDER)
            mutates(beetle, lurker, Mutate.ON_TOP)
            if (!underFirst) mutates(brute, beetle, Mutate.UNDER)
            assertFalse(state.objOrThrow(id).faceDown)
            assertEquals(setOf(lurker, brute, beetle), known(alice))
            assertEquals(setOf(brute, beetle), known(bob))
            assertTrue(has(id, Keyword.Trample) && has(id, Keyword.Reach))
            assertFalse(has(id, Keyword.Vigilance))
        }
    }

    // CR 708.5: the player who controls the creature may look at its covered card, its owner no longer; CR 708.9, 800.4a: the owner leaving the game reveals it
    @Test
    fun itsControllerLooksAtItNotItsOwner() = scenario(players = 3) {
        hiding(brute)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(lurker))
        mutates(brute, lurker, Mutate.ON_TOP)
        assertEquals(setOf(lurker, brute), known(carol))
        assertEquals(setOf(brute), known(alice))
        assertEquals(setOf(brute), known(bob))
        val before = state.deepCopy()
        val covered = names(state)
        val from = applied.size
        perform(Input.Concede(alice.id))
        assertEquals(listOf(lurker), applied.drop(from).filterIsInstance<Change.Happened>().mapNotNull { it.event as? GameEvent.Revealed }
            .flatMap { it.ids }.map { covered.getValue((it as ObjectId.Card).card) })
        assertTrue(lurker in Host.revealed(before, applied.drop(from), bob.id).map { covered[it] })
    }

    // CR 707.2, 731.2a: a copy has what the creature shows: nothing of the card face down under it
    @Test
    fun aCopyHasNothingOfTheCoveredCard() = scenario(players = 3) {
        hiding(brute)
        bob.hand(mirror)
        mutates(brute, lurker, Mutate.ON_TOP)
        plays(bob, mirror, brute)
        val token = state.battlefield.single { state.objOrThrow(it).token }
        assertTrue(has(token, Keyword.Trample))
        assertFalse(has(token, Keyword.Vigilance))
        assertEquals(6, view()[token]!!.characteristics!!.power)
    }

    // CR 731.2j: a face-up merged permanent with a double-faced component can't be turned face down
    @Test
    fun aDoubleFacedComponentKeepsItFaceUp() = scenario {
        alice.battlefield(*Array(4) { "Forest" })
        alice.battlefield(lurker)
        alice.hand(shifter, veil)
        val id = card(lurker)
        mutates(shifter, lurker, Mutate.UNDER)
        plays(alice, veil, lurker)
        assertFalse(state.objOrThrow(id).faceDown)
    }

    // CR 731.2g: with an instant card among its cards it is revealed and stays face down
    @Test
    fun anInstantCardKeepsItFaceDown() = scenario(players = 3) {
        val id = hiding(brute, veil, unveil, covered = fell)
        mutates(brute, fell, Mutate.ON_TOP)
        plays(alice, veil, brute)
        val from = applied.size
        plays(alice, unveil, fell)
        assertTrue(state.objOrThrow(id).faceDown)
        assertEquals(setOf(fell, brute), revealed(from).single().toSet())
        assertTrue(applied.drop(from).none { (it as? Change.Status)?.id == id })
    }

    // CR 731.2e: how each card lies is kept with the game; a merged permanent with none lying otherwise is stored as before
    @Test
    fun itIsStoredWithTheGame() = scenario {
        val id = hiding(brute, veil)
        mutates(brute, lurker, Mutate.ON_TOP)
        // (the permanent alone: the state's log of the turn keeps the statuses it had)
        fun stored() = Json.encodeToString(GameObject.serializer(), state.objOrThrow(id))
        assertEquals(state, Json.decodeFromString(GameState.serializer(), Json.encodeToString(GameState.serializer(), state)))
        assertTrue("\"ownFaceDown\":true" in stored())
        assertEquals(true, merged(state.objOrThrow(id))!!.ownFaceDown)
        plays(alice, veil, brute)
        assertEquals(ObjectStatus.Merged(above = merged(state.objOrThrow(id))!!.above), merged(state.objOrThrow(id)))
        assertFalse("ownFaceDown" in stored())
    }
}
