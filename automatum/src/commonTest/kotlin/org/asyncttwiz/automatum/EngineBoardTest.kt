@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.CombatState
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.setup
import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.EngineRecordKind
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.TurnPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the table draws of a game's own engine state as the game goes on ([EngineProjection]): cards leaving the
 * Battlefield, tokens, damage, the graveyard's order, spells on the Stack, emblems and combat copies. */
class EngineBoardTest {
    init {
        Cards.invent("Stout Bear", "{1}{G}", "Creature — Bear", "", "2/2")
        Cards.invent("Hill Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    }
    private val table = EngineTable()
    private val alice get() = table.alice
    private val bob get() = table.bob

    private fun run(state: GameState) = EngineRun.of(state, table.board(state), "game", table::seed)

    /** Every player passes in turn until [done] holds of the state. */
    private fun passUntil(start: GameState, done: (GameState) -> Boolean): GameState {
        var state = start
        repeat(80) {
            if (done(state)) return state
            val holder = assertNotNull(state.priority.holder, "nobody holds priority at ${state.turn.step}")
            state = run(state).also { it.perform(Input.PassPriority(holder)) }.working
        }
        error("never reached")
    }

    /** [player] casts the targeted spell [card] at [target], paid with the suggestion: the state after the cast alone. */
    private fun cast(state: GameState, player: String, card: String, target: TargetRef): GameState {
        var flow = CastFlow.start(table.source(state), player, HandPlays.of(state, player, null).of(card).first(), CastFlow.Seeds(table::seed))
        assertIs<Decision.Targets>(flow.pending)
        flow = flow.answer(Answer.Targets(listOf(target)))
        return flow.sending(assertIs<Decision.ManaPayment>(flow.pending).suggestion).cast.working
    }

    private fun resolved(state: GameState) = passUntil(state) { it.stack.isEmpty() && it.pending == null }
    private fun at(card: String) = TargetRef.Object(table.obj(card))
    private fun zoneOf(board: BoardState, card: String) =
        board.cards.singleOrNull { it.id == card }?.let { c -> board.containers.single { it.id == c.containerId }.zone }

    // ZON-071, ZON-030: a creature leaving the Battlefield untaps and loses its counters and damage; the
    // graveyard shows its newest card on top; STK-002: a hand card cast is shown to both players while on the Stack
    @Test fun aCreatureThatDiesLeavesItsStateBehind() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        val (spark, second) = table.put(alice, Zone.Hand, "Storm Spark", "Storm Spark")
        val (bear, ogre) = table.put(bob, Zone.Battlefield, "Stout Bear", "Hill Ogre", tapped = true)
        table.put(alice, Zone.Library, "Island", "Island")
        table.put(bob, Zone.Library, "Island", "Island")
        val start = table.state()
        start.setup.objects[table.obj(bear)] = start.objects.getValue(table.obj(bear)).copy(
            counters = listOf(CounterEntry(CounterKind.PowerToughness(1, 1), 1, 1)), damage = 1)
        val casting = cast(start, alice, spark, at(bear))
        val shownToBob = table.board(casting, viewer = bob).cards.single { it.id == spark }
        assertFalse(shownToBob.covered, "the spell's card on the Stack is shown to the other player")
        val first = resolved(casting)
        val board = table.board(first)
        assertEquals(PlayZone.GRAVEYARD, zoneOf(board, bear))
        val dead = board.cards.single { it.id == bear }
        assertFalse(dead.tapped)
        assertTrue(dead.typedCounters.isEmpty())
        assertEquals("", dead.damage)
        val both = table.board(resolved(cast(first, alice, second, at(ogre))))
        assertEquals(listOf(ogre, bear), both.containers.single { it.zone == PlayZone.GRAVEYARD && it.accountId == bob }.cards
            .filter { it == ogre || it == bear }, "the newest card on top")
    }

    // ZON-146, LOB-141 (owner, 2027-01-01: a companion's text began with "Flash", its companion line lost): a card that started outside the game
    // isn't among the play's cards, and is drawn with its own card data wherever it is, not with card data made from the engine's definition
    @Test fun aCardFromOutsideTheGameKeepsItsOwnCardData() {
        val table = EngineTable(pictured = true)
        val (bear) = table.put(table.alice, Zone.Battlefield, "Stout Bear")
        val (ogre) = table.put(table.alice, Zone.Hand, "Hill Ogre")
        val whole = table.base()
        val base = whole.copy(board = whole.board.copy(cards = emptyList()))
        for (viewer in listOf(table.alice, table.bob)) {
            val shown = EngineProjection.project(base, org.asyncttwiz.protocol.game.GameModel(table.state(), org.asyncttwiz.protocol.game.TableState()), viewer, "node")
            for (id in listOf(bear, ogre)) {
                val card = shown.board.cards.single { it.id == id }
                val own = whole.board.cards.single { it.id == id }
                assertEquals(own.definition to own.faceId, card.definition to card.faceId, "$id on $viewer's table")
            }
        }
    }

    // CR 702.139a: a copy of a card with companion, whose card data is made from the engine's definition, has its companion line too
    @Test fun aCopyOfACompanionReadsItsCompanionLine() {
        val companion = arcanum.api.FaceDefinition("Ember Stowaway", abilities = listOf(
            arcanum.api.Keyword.CompanionAbility("Each permanent card in your starting deck has mana value 2 or less."), arcanum.api.Keyword.Flash))
        assertEquals("Companion — Each permanent card in your starting deck has mana value 2 or less.\nFlash", AtwTokens.rulesText(companion))
    }

    // ZON-091, CR 702.62a: a card in exile keeps its counters on the table (a suspended card's time counters), as their
    // bubble shows them (owner, 2026-11-11: counters as visuals)
    @Test fun aCardInExileKeepsItsCounters() {
        val (bear) = table.put(alice, Zone.Exile, "Stout Bear")
        val start = table.state()
        start.setup.objects[table.obj(bear)] = start.objects.getValue(table.obj(bear)).copy(
            counters = listOf(CounterEntry(CounterKind.Time, 3, 1)))
        val board = table.board(start, viewer = bob)
        assertEquals(PlayZone.EXILE, zoneOf(board, bear))
        val shown = board.cards.single { it.id == bear }
        assertEquals(listOf(org.asyncttwiz.protocol.TypedCounter("time", 3, 1)), shown.typedCounters)
        assertEquals(listOf(ShownCounter(CounterKind.Time, "time", 3)), ComputedBoard.shownCounters(shown.typedCounters))
    }

    // TBL-103: a token that leaves the Battlefield stops existing; tokens get a place in their normal row (land tokens in
    // the land row, others in the main row; the table lays them out itself, TBL-004)
    @Test fun tokensStartInTheirRowAndStopExistingWhenTheyLeave() {
        table.put(alice, Zone.Battlefield, "Mountain")
        val (spark) = table.put(alice, Zone.Hand, "Storm Spark")
        val (soldier, land) = table.put(bob, Zone.Battlefield, "Stout Bear", "Mountain")
        val start = table.state()
        for (token in listOf(soldier, land)) start.setup.objects[table.obj(token)] = start.objects.getValue(table.obj(token)).copy(token = true)
        val board = table.board(start)
        assertEquals(1, board.cards.single { it.id == soldier }.placement!!.position.y)
        assertEquals(0, board.cards.single { it.id == land }.placement!!.position.y)
        val after = table.board(resolved(cast(start, alice, spark, at(soldier))))
        assertNull(zoneOf(after, soldier), "the token is gone")
    }

    // SYS-074, SYS-155, TBL-053, TBL-179: a merged permanent's other card (mutate, CR 731.2) lies on its Battlefield as a card attached to it;
    // merged on top, the card in front shows the top card's picture
    @Test fun aMergedPermanentsOtherCardLiesAttachedToIt() {
        val (bear, ogre) = table.put(alice, Zone.Battlefield, "Stout Bear", "Hill Ogre")
        val start = table.state()
        val digests = table.board(start).cards.associate { it.id to it.definition }
        val host = start.objects.getValue(table.obj(bear))
        val merging = start.objects.getValue(table.obj(ogre))
        start.setup.objects[host.id] = host.copy(statuses = listOf(arcanum.engine.state.ObjectStatus.Merged(above = listOf(arcanum.engine.state.MergedPart(merging.id as arcanum.engine.state.ObjectId.Card,
            merging.owner, merging.definition, timestamp = 99)))))
        start.setup.objects.remove(merging.id)
        start.setup.battlefield.remove(merging.id)
        val board = table.board(start)
        val part = board.cards.single { it.id == ogre }
        assertEquals(board.cards.single { it.id == bear }.containerId, part.containerId)
        assertEquals(org.asyncttwiz.protocol.MtgRef.Card(bear, host.id.zoneChanges), part.attachedTo)
        assertTrue(ogre in board.containers.single { it.id == part.containerId }.cards)
        assertEquals(digests.getValue(ogre), board.cards.single { it.id == bear }.definition, "the top card in front")
        assertEquals(digests.getValue(bear), part.definition)
    }

    // SYS-074, TBL-255, CR 731.2f, 708.5: a merged permanent turned face down: every card of it lies face down, its controller may look at each of them,
    // its opponent at none
    @Test fun aFaceDownMergedPermanentsOtherCardsLieFaceDown() = listOf(true, false).forEach { onTop ->
        val table = EngineTable()
        val (bear, ogre) = table.put(alice, Zone.Battlefield, "Stout Bear", "Hill Ogre")
        val start = table.state()
        val host = start.objects.getValue(table.obj(bear))
        val merging = start.objects.getValue(table.obj(ogre))
        val part = listOf(arcanum.engine.state.MergedPart(merging.id as arcanum.engine.state.ObjectId.Card, merging.owner, merging.definition, timestamp = 99))
        start.setup.objects[host.id] = host.copy(faceDown = true,
            statuses = listOf(arcanum.engine.state.ObjectStatus.Merged(above = part.takeIf { onTop }.orEmpty(), below = part.takeIf { !onTop }.orEmpty())))
        start.setup.objects.remove(merging.id)
        start.setup.battlefield.remove(merging.id)
        val board = table.board(start)
        listOf(bear, ogre).forEach { id -> assertTrue(board.cards.single { it.id == id }.isFaceDown, "$id lies face down (merged on top: $onTop)") }
        assertTrue(merging.id in arcanum.engine.Host.visible(start, arcanum.engine.state.PlayerId(alice)), "its controller may look at it")
        assertTrue(merging.id !in arcanum.engine.Host.visible(start, arcanum.engine.state.PlayerId(bob)), "its opponent may not")
    }

    // TBL-256, SYS-074, CR 731.2e, 708.5: each card of a merged permanent lies as it does by itself: the Bear face down under the Ogre merged on top of it (its card
    // behind the one in front, which shows the Ogre), and the Ogre face up under the face-down Bear
    @Test fun aMergedPermanentsCardsLieFaceUpOrDownByThemselves() = listOf(true, false).forEach { onTop ->
        val table = EngineTable()
        val (bear, ogre) = table.put(alice, Zone.Battlefield, "Stout Bear", "Hill Ogre")
        val start = table.state()
        val digests = table.board(start).cards.associate { it.id to it.definition }
        val host = start.objects.getValue(table.obj(bear))
        val merging = start.objects.getValue(table.obj(ogre))
        val part = arcanum.engine.state.MergedPart(merging.id as arcanum.engine.state.ObjectId.Card, merging.owner, merging.definition, timestamp = 99)
        start.setup.objects[host.id] = host.copy(faceDown = !onTop, statuses = listOf(if (onTop) arcanum.engine.state.ObjectStatus.Merged(above = listOf(part), ownFaceDown = true)
            else arcanum.engine.state.ObjectStatus.Merged(below = listOf(part.copy(faceDown = false)))))
        start.setup.objects.remove(merging.id)
        start.setup.battlefield.remove(merging.id)
        for (viewer in listOf(alice, bob)) {
            val cards = table.board(start, viewer = viewer).cards.associateBy { it.id }
            val (up, down) = if (onTop) cards.getValue(bear) to cards.getValue(ogre) else cards.getValue(ogre) to cards.getValue(bear)
            assertEquals(digests.getValue(ogre) to false, up.definition to up.covered, "the Ogre for $viewer (on top: $onTop)")
            assertEquals(digests.getValue(bear) to true, down.definition to down.isFaceDown, "the Bear for $viewer (on top: $onTop)")
        }
    }

    // TBL-095: damage on a creature clears when the turn passes
    @Test fun damageClearsWhenTheTurnPasses() {
        val (ogre) = table.put(bob, Zone.Battlefield, "Hill Ogre")
        table.put(alice, Zone.Library, "Island", "Island")
        table.put(bob, Zone.Library, "Island", "Island")
        val start = table.state()
        start.setup.objects[table.obj(ogre)] = start.objects.getValue(table.obj(ogre)).copy(damage = 2)
        assertEquals("2", table.board(start).cards.single { it.id == ogre }.damage)
        val next = passUntil(start) { it.turn.number == start.turn.number + 1 && it.priority.holder != null }
        assertEquals("", table.board(next).cards.single { it.id == ogre }.damage)
    }

    // SYS-066: an emblem in a player's command zone is kept with whose it is and its text, for its chip (TRN-053)
    @Test fun anEmblemIsShownWithItsPlayerAndText() {
        val anthem = Cards.invent("Banner of the Pack", "{2}{G}", "Enchantment", "Creatures you control get +1/+1.")
        val (emblem) = table.put(alice, Zone.Command, anthem)
        val record = table.board().engineRecords.single { it.kind == EngineRecordKind.Emblem }
        assertEquals(alice, record.player)
        assertTrue("+1/+1" in record.text, record.text)
        assertTrue(emblem in record.id)
    }

    // CMB-002, CMB-006: attackers are combat copies of the real cards, which stay on the Battlefield; when the real card
    // leaves the Battlefield its copy disappears and the other attacker's pair stays
    @Test fun combatCopiesFollowTheirRealCards() {
        table.put(alice, Zone.Battlefield, "Mountain")
        val (spark) = table.put(alice, Zone.Hand, "Storm Spark")
        val (bear, ogre) = table.put(alice, Zone.Battlefield, "Stout Bear", "Hill Ogre")
        table.step = TurnStep.DeclareAttackers
        table.priority = null
        val declared = run(table.state()).also {
            it.perform(Input.DeclareAttackers(PlayerId(alice), listOf(Attack(table.obj(bear), TargetRef.Player(PlayerId(bob))),
                Attack(table.obj(ogre), TargetRef.Player(PlayerId(bob))))))
        }.working
        val board = table.board(declared)
        assertEquals(setOf(bear, ogre), board.combat!!.pairs.flatMap { p -> p.attackers.map { it.sourceId } }.toSet())
        assertEquals(PlayZone.BATTLEFIELD, zoneOf(board, bear), "the real card stays where it is")
        val after = table.board(resolved(cast(declared, alice, spark, at(bear))))
        assertEquals(listOf(ogre), after.combat!!.pairs.flatMap { p -> p.attackers.map { it.sourceId } })
    }

    // TRN-001: a turn has 12 positions, Untap to Cleanup: each step of the engine's turn is drawn as one of them, in order;
    // the combat damage step is the first-strike one while its combat has one (TRN-056); passing on from the upkeep goes
    // through them in that order into the next turn
    @Test fun aTurnHasTwelvePositions() {
        table.put(alice, Zone.Library, "Island", "Island")
        table.put(bob, Zone.Library, "Island", "Island")
        val steps = listOf(TurnStep.Untap, TurnStep.Upkeep, TurnStep.Draw, TurnStep.PrecombatMain, TurnStep.BeginningOfCombat,
            TurnStep.DeclareAttackers, TurnStep.DeclareBlockers, TurnStep.CombatDamage, TurnStep.EndOfCombat,
            TurnStep.PostcombatMain, TurnStep.End, TurnStep.Cleanup)
        val drawn = steps.map { step ->
            table.step = step
            table.priority = alice.takeIf { step != TurnStep.Untap && step != TurnStep.Cleanup }
            TurnPosition.of(table.board().turn)
        }
        assertEquals(TurnPosition.MANUAL, drawn)
        assertEquals(12, drawn.toSet().size)
        table.step = TurnStep.CombatDamage
        table.priority = alice
        assertEquals(TurnPosition.FIRST_STRIKE_DAMAGE,
            TurnPosition.of(table.board(table.state().also { it.setup.combat = CombatState(firstStrikeStep = true) }).turn))
        table.step = TurnStep.Upkeep
        var state = table.state()
        val seen = mutableListOf<TurnPosition>()
        while (state.turn.number == table.turn) {
            TurnPosition.of(table.board(state).turn)!!.let { if (seen.lastOrNull() != it) seen += it }
            val holder = assertNotNull(state.priority.holder, "nobody holds priority at ${state.turn.step}")
            state = run(state).also { it.perform(Input.PassPriority(holder)) }.working
        }
        assertEquals(seen.sortedBy(TurnPosition.MANUAL::indexOf), seen, "in the turn's order")
        assertEquals(bob, table.board(state).turn.accountId)
    }

    // SYS-002: an action does what the rules make of it and nothing more, and a card's name decides nothing: Alice's
    // Storm Spark at one of Bob's two Stout Bears kills that one; the other Bear and every other card stay as they were
    // (but the Mountain tapped to pay), and so do both players
    @Test fun anActionChangesOnlyWhatTheRulesMakeOfIt() {
        val (mountain) = table.put(alice, Zone.Battlefield, "Mountain")
        val (spark) = table.put(alice, Zone.Hand, "Storm Spark")
        val (first, second) = table.put(bob, Zone.Battlefield, "Stout Bear", "Stout Bear")
        table.put(alice, Zone.Hand, "Stout Bear")
        table.put(alice, Zone.Library, "Island", "Island")
        table.put(bob, Zone.Library, "Island", "Island")
        val start = table.state()
        val before = table.board(start)
        val after = table.board(resolved(cast(start, alice, spark, at(first))))
        assertEquals(PlayZone.GRAVEYARD, zoneOf(after, first))
        assertEquals(PlayZone.BATTLEFIELD, zoneOf(after, second))
        assertEquals(PlayZone.GRAVEYARD, zoneOf(after, spark))
        // A battlefield place is the table's own (the device's), not the rules': left out here
        val changed = after.cards.filter { card -> before.cards.single { it.id == card.id }.copy(placement = null) != card.copy(placement = null) }
        assertEquals(setOf(first, spark, mountain), changed.map { it.id }.toSet())
        assertTrue(after.cards.single { it.id == mountain }.tapped)
        assertEquals(before.players, after.players)
    }

    // STK-022: an ability whose source isn't on the table (the dies trigger of a token that's gone) is a Stack entry of
    // its own: its own card, an ability token named after its source with the ability's text, its controller's
    @Test fun anAbilityWhoseSourceIsGoneIsAnEntryOfItsOwn() {
        val wisp = Cards.invent("Ashen Wisp", "{1}{B}", "Creature — Spirit", "When this creature dies, you gain 2 life.", "1/1")
        table.put(alice, Zone.Battlefield, "Mountain")
        val (spark) = table.put(alice, Zone.Hand, "Storm Spark")
        val (token) = table.put(bob, Zone.Battlefield, wisp)
        table.put(alice, Zone.Library, "Island")
        table.put(bob, Zone.Library, "Island")
        val start = table.state()
        start.setup.objects[table.obj(token)] = start.objects.getValue(table.obj(token)).copy(token = true)
        val triggered = passUntil(cast(start, alice, spark, at(token))) { s ->
            s.stack.any { s.stackItems[it]?.kind is arcanum.engine.state.StackItemKind.Triggered }
        }
        val projected = EngineProjection.project(table.base(), org.asyncttwiz.protocol.game.GameModel(triggered.deepCopy(),
            org.asyncttwiz.protocol.game.TableState()), alice, "node")
        val board = projected.board
        assertNull(zoneOf(board, token), "the token is gone")
        val entry = board.stackEffects.single()
        val own = assertNotNull(entry.frozen, "an entry of its own")
        assertEquals(own.id, entry.sourceId)
        assertTrue(own.token)
        assertEquals(bob, entry.controller)
        assertEquals(org.asyncttwiz.protocol.MtgStackKind.Triggered, entry.item?.kind)
        val face = projected.definitions.single { it.digest == own.definition }.definition.faces.single()
        assertEquals("Ashen Wisp", face.name)
        assertEquals("When this creature dies, you gain 2 life.", face.rulesText)
        assertEquals(face.rulesText, StackAbilityText.of(entry.item!!))
        assertEquals(listOf(entry.id), board.containers.single { it.zone == PlayZone.STACK }.cards)
        assertTrue(spark in board.cards.map { it.id })
    }

    // STK-022, CR 702.179d: speed's increase is a triggered ability with no source: an entry of its own named after the rule
    // ("Speed"), with the ability's text, never a stand-in name (owner 2026-11-14: it read "Ability's ability")
    @Test fun theSpeedIncreaseIsAnEntryNamedSpeed() {
        val kart = Cards.invent("Auto3 Racing Kart", "{1}{R}", "Creature — Goblin Pilot", "Start your engines!", "2/2")
        table.put(alice, Zone.Battlefield, "Mountain")
        table.put(alice, Zone.Battlefield, kart)
        val (spark) = table.put(alice, Zone.Hand, "Storm Spark")
        table.put(alice, Zone.Library, "Island")
        table.put(bob, Zone.Library, "Island")
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try {
            val triggered = passUntil(cast(table.state(), alice, spark, TargetRef.Player(PlayerId(bob)))) { s ->
                s.stack.any { s.stackItems[it]?.kind is arcanum.engine.state.StackItemKind.Triggered }
            }
            val projected = EngineProjection.project(table.base(), org.asyncttwiz.protocol.game.GameModel(triggered.deepCopy(),
                org.asyncttwiz.protocol.game.TableState()), alice, "node")
            val entry = projected.board.stackEffects.single()
            val own = assertNotNull(entry.frozen, "an entry of its own")
            assertEquals(alice, entry.controller)
            val face = projected.definitions.single { it.digest == own.definition }.definition.faces.single()
            assertEquals("Speed", face.name)
            assertEquals("Whenever one or more opponents lose life during your turn, if your speed is less than 4, your speed increases by 1. " +
                "This ability triggers only once each turn.", face.rulesText)
            assertEquals(emptyList(), faults)
        } finally {
            org.asyncttwiz.protocol.Faults.sink = sink
        }
    }
    // SYS-072 (owner playtest 2026-11-19, N25): a token's id comes from the point it was made at, so after an undo another token made
    // at the same point has the same id; the picture kept for the first is not drawn for the second: the second is looked up as itself
    @Test fun aTokenMadeWhereAnotherWasUndoneIsDrawnAsItself() {
        fun token(name: String, subtype: String) = arcanum.api.CardDefinition(arcanum.api.Layout.Normal, listOf(arcanum.api.FaceDefinition(name,
            colorIndicator = listOf(arcanum.api.Color.Blue), types = listOf(arcanum.api.CardType.Planeswalker),
            subtypes = listOf(arcanum.api.Subtype(subtype)), loyalty = arcanum.api.PrintedNumber.Fixed(0))))
        val asked = mutableListOf<String>()
        val art = TokenArt { query -> asked += query.face.name; TokenPicture("picture-of-${query.face.name}") }
        val pictures = HashMap<arcanum.engine.state.ObjectId, org.asyncttwiz.protocol.SubmittedDefinition>()
        fun drawn(table: EngineTable): List<org.asyncttwiz.protocol.DefinitionFace> {
            val board = EngineProjection.project(table.base(), org.asyncttwiz.protocol.game.GameModel(table.state(), org.asyncttwiz.protocol.game.TableState()),
                alice, "node", tokenArt = art, pictures = pictures)
            return board.board.cards.mapNotNull { card ->
                board.definitions.firstOrNull { it.digest == card.definition }?.definition?.takeIf { it.token }?.faces?.single() }
        }
        val first = EngineTable().apply { putToken(alice, token("Kael Token", "Kael")) }
        assertEquals(listOf("Kael Token" to "picture-of-Kael Token"), drawn(first).map { it.name to it.scryfallId })
        // The same id, another token: drawn as itself, with its own picture
        val second = EngineTable().apply { putToken(alice, token("Jace Token", "Jace")) }
        assertEquals(listOf("Jace Token" to "picture-of-Jace Token"), drawn(second).map { it.name to it.scryfallId })
        // The same token again keeps its picture without asking
        drawn(second)
        assertEquals(listOf("Kael Token", "Jace Token"), asked)
    }
    /** An Incubator token (two faces, CR 712: the front an artifact, the back a 0/0 Phyrexian artifact creature). */
    private fun incubator() = arcanum.api.CardDefinition(arcanum.api.Layout.Transform, listOf(
        arcanum.api.FaceDefinition("Incubator", types = listOf(arcanum.api.CardType.Artifact), subtypes = listOf(arcanum.api.Subtype("Incubator"))),
        arcanum.api.FaceDefinition("Phyrexian", colorIndicator = listOf(arcanum.api.Color.Black),
            types = listOf(arcanum.api.CardType.Artifact, arcanum.api.CardType.Creature), subtypes = listOf(arcanum.api.Subtype("Phyrexian")),
            power = arcanum.api.PrintedNumber.Fixed(0), toughness = arcanum.api.PrintedNumber.Fixed(0))))

    /** Card records knowing an Incubator token printing ("inc-a", side a) whose other side is its Phyrexian ("inc-b", side b). */
    private val incubatorArt = TokenArt { query -> when {
        query.face.name == "Incubator" -> TokenPicture("incubator-picture", "a", "inc-a")
        query.face.name == "Phyrexian" && query.otherSideOf == "inc-a" -> TokenPicture("incubator-picture", "b", "inc-b")
        else -> null
    } }

    private fun drawnFaces(state: arcanum.engine.state.GameState, table: EngineTable, art: TokenArt): List<org.asyncttwiz.protocol.DefinitionFace> {
        val board = EngineProjection.project(table.base(), org.asyncttwiz.protocol.game.GameModel(state, org.asyncttwiz.protocol.game.TableState()),
            alice, "node", tokenArt = art, pictures = HashMap())
        return board.board.cards.mapNotNull { card -> board.definitions.firstOrNull { it.digest == card.definition }?.definition?.takeIf { it.token } }
            .single().faces
    }

    private fun <T> faults(block: () -> T): Pair<T, List<String>> {
        val faults = mutableListOf<String>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it.key }
        try { return block() to faults } finally { org.asyncttwiz.protocol.Faults.sink = sink }
    }

    // SYS-072, LOB-283 (problem reports U93P7L, YVXYVD: Incubator tokens drawn plain, no fault): a double-faced token is drawn with its
    // token printing's picture on each face, the back face with that printing's other side; transformed, the back is drawn
    @Test fun aDoubleFacedTokenHasAPictureForEachFace() {
        val table = EngineTable().apply { putToken(alice, incubator()) }
        val (faces, faults) = faults { drawnFaces(table.state(), table, incubatorArt) }
        assertEquals(listOf("incubator-picture", "incubator-picture"), faces.map { it.scryfallId })
        assertTrue("\"side\":\"b\"" !in faces[0].sourceData.orEmpty(), "the front drawn with the printing's front")
        assertTrue("\"side\":\"b\"" in assertNotNull(faces[1].sourceData), "the back face drawn with the printing's back: ${faces[1].sourceData}")
        assertEquals(emptyList(), faults)
        // Transformed (face 1): the token on the table is its Phyrexian face, drawn with the back's picture
        val state = table.state()
        val token = state.battlefield.single()
        state.setup.objects[token] = state.objects.getValue(token as arcanum.engine.state.ObjectId.Card).copy(face = 1)
        val board = EngineProjection.project(table.base(), org.asyncttwiz.protocol.game.GameModel(state, org.asyncttwiz.protocol.game.TableState()),
            alice, "node", tokenArt = incubatorArt, pictures = HashMap())
        val card = board.board.cards.single { c -> board.definitions.first { it.digest == c.definition }.definition.token }
        val shown = board.definitions.first { it.digest == card.definition }.definition.faces.first { it.faceId == card.faceId }
        assertEquals("Phyrexian", shown.name)
        assertEquals("incubator-picture", shown.scryfallId)
        assertTrue("\"side\":\"b\"" in assertNotNull(shown.sourceData))
    }

    // SYS-072 (problem report YGBZ39, owner 2026-12-23): a token drawn with the upside-down half of a flip-layout token printing
    // (the Young Hero Role on the bottom of a two-Role token) is marked turned in its card data, so it is drawn turned 180°; a
    // double-faced token's back is a picture of its own, never turned
    @Test fun aTokenOnTheUpsideDownHalfOfItsPrintingIsDrawnTurned() {
        val role = arcanum.api.CardDefinition(arcanum.api.Layout.Normal, listOf(arcanum.api.FaceDefinition("Young Hero",
            types = listOf(arcanum.api.CardType.Enchantment), subtypes = listOf(arcanum.api.Subtype("Role")))))
        val table = EngineTable().apply { putToken(alice, role) }
        val roles = TokenArt { query -> if (query.face.name == "Young Hero") TokenPicture("roles-picture", "b", "roles-b", turned = true) else null }
        val (faces, _) = faults { drawnFaces(table.state(), table, roles) }
        val data = assertNotNull(faces.single().sourceData)
        assertTrue("\"side\":\"b\"" in data && "\"turned\":true" in data, data)
        val incubator = EngineTable().apply { putToken(alice, incubator()) }
        val (backs, _) = faults { drawnFaces(incubator.state(), incubator, incubatorArt) }
        assertTrue(backs.none { "\"turned\"" in it.sourceData.orEmpty() }, "${backs.map { it.sourceData }}")
    }

    // SYS-072 (prod report: a Pest token drawn with the plain frame two turns after it was made): what made a token is kept after the
    // engine's log forgets it, so a token looked up again then (the card records arriving, its plain frame forgotten) is still
    // looked up with its maker
    @Test fun aTokensMakerIsKeptAfterTheLogForgetsIt() {
        val table = EngineTable().apply { putToken(alice, incubator()) }
        val asked = mutableListOf<String?>()
        val art = TokenArt { query -> asked += query.sourceName; null }
        val makers = HashMap<arcanum.engine.state.ObjectId, arcanum.engine.change.CausedBy?>()
        fun project(state: GameState) = EngineProjection.project(table.base(), org.asyncttwiz.protocol.game.GameModel(state,
            org.asyncttwiz.protocol.game.TableState()), alice, "node", tokenArt = art, pictures = HashMap(), makers = makers)
        val logged = table.state()
        val token = logged.objects.getValue(logged.battlefield.single() as arcanum.engine.state.ObjectId.Card)
        logged.rememberOlderTurns(listOf(arcanum.engine.state.LoggedChange(logged.turn.number, arcanum.engine.change.Change.Created(
            listOf(arcanum.engine.change.Placed(token, 0)), by = arcanum.engine.change.CausedBy(null, "Brood Keeper", PlayerId(alice))))))
        faults { project(logged) }
        assertEquals("Brood Keeper", asked.first(), "made by the card the log names")
        asked.clear()
        // Two turns on: the log no longer says; looked up again, it is still Brood Keeper's
        faults { project(table.state()) }
        assertEquals("Brood Keeper", asked.first(), "the maker kept")
    }

    // SYS-072, LOB-283: a double-faced token whose back the card records answer nothing for is reported; so is a lookup that fails
    @Test fun aTokenFaceWithoutAPictureOrAFailedLookupIsReported() {
        val table = EngineTable().apply { putToken(alice, incubator()) }
        val frontOnly = TokenArt { query -> if (query.face.name == "Incubator") TokenPicture("incubator-picture", "a", "inc-a") else null }
        val (faces, faults) = faults { drawnFaces(table.state(), table, frontOnly) }
        assertEquals(listOf("incubator-picture", null), faces.map { it.scryfallId })
        assertEquals(listOf("ShownObjects: no picture for a token face"), faults.distinct())
        val (_, failed) = faults { drawnFaces(table.state(), table, TokenArt { error("records unreadable") }) }
        assertTrue("ShownObjects: token picture lookup failed" in failed, "$failed")
    }
}
