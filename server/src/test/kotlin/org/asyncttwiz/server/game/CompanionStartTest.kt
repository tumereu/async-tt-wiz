package org.asyncttwiz.server.game

import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.PlayerId
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.game.EngineJson
import org.asyncttwiz.server.ServiceRuntime
import org.asyncttwiz.server.TestPrintings
import org.asyncttwiz.server.accounts.AccountService
import org.asyncttwiz.server.database.FoundationMigrations
import org.asyncttwiz.server.database.FreshDatabase
import org.asyncttwiz.server.decks.DeckService
import org.asyncttwiz.server.lobby.LobbyService
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Owner, 2026-12-29 (LOB-293, LOB-294, LOB-296, HIS-301; CR 103.2b, 702.139a): the companion chosen with a Ready: the server takes one the main deck
 * may have, keeps it with the prepared deck, and starts the engine game with it revealed and nothing asked. Invented cards only.
 */
class CompanionStartTest {
    private fun id() = UUID.randomUUID().toString()
    private fun account(runtime: ServiceRuntime, name: String): AccountService.Principal {
        val accounts = AccountService(runtime); accounts.register(name, "$name@example.invalid", "synthetic password")
        return accounts.authenticate(accounts.login("$name@example.invalid", "synthetic password")!!.token)!!
    }
    private fun <T> withService(test: (ServiceRuntime) -> T): T = FreshDatabase().start().use { db ->
        FoundationMigrations.migrate(db.settings)
        ServiceRuntime(db.settings).use { runtime ->
            runtime.start(); val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (!runtime.ready()) { assertTrue(System.nanoTime() < end); Thread.sleep(20) }
            test(runtime)
        }
    }
    private inner class Fixture(runtime: ServiceRuntime, tag: String, aliceDeck: List<CardListEntry>) {
        val a = account(runtime, "CompanionA$tag"); val b = account(runtime, "CompanionB$tag")
        val games = GameService(runtime)
        val game: GameSummary
        val hello = GameHello(id(), id())
        private val connection = UUID.randomUUID()
        private val streams = mutableMapOf<AccountService.Principal, GameStreamReady>()
        init {
            val lobby = LobbyService(runtime); lobby.add(a, AddContact(id(), b.account.accountId))
            game = GameWire.json.decodeFromString(lobby.create(a, CreateInvitation(id(), b.account.accountId, "Companion game")).body)
            execute(b, GameAction.AcceptInvitation)
            for ((actor, deck) in listOf(a to aliceDeck, b to listOf(TestPrintings.entry("Forest", 40)))) {
                val service = DeckService(runtime)
                val saved = GameWire.json.decodeFromString<SavedDeck>(service.create(actor, CreateDeck(id(), "Companion deck", deck)).body)
                assertEquals("accepted", execute(actor, GameAction.SelectDeck(saved.deck.id, saved.deck.revision)).outcome)
            }
            assertEquals("accepted", execute(a, GameAction.SetStarter(StarterChoice(a.account.accountId))).outcome)
        }
        fun execute(actor: AccountService.Principal, action: GameAction): GameResult {
            val stream = streams.getOrPut(actor) { games.open(actor, hello, connection, game.id, id()) }
            val current = games.head(actor, game.id).summary
            val scope = GameScope(game.id, current.preparationRound, if (action == GameAction.AcceptInvitation) current.invitationId else null)
            val command = GameCommand(id(), scope, action, stream.streamId, stream.generation)
            games.admit(actor, hello, connection, command)
            assertTrue(games.executeOne())
            return games.results(actor, game.id, listOf(command.requestId)).statuses.single().result!!
        }
    }

    private val stowaway = "Ember Stowaway"
    private val digest get() = TestPrintings.digest(stowaway)
    /** Forty lands meet the Stowaway's condition (each permanent card of mana value 2 or less). */
    private fun meeting(section: SavedDeckSection = SavedDeckSection.SIDEBOARD) =
        listOf(TestPrintings.entry("Forest", 40), TestPrintings.entry(stowaway, 1, section))
    private fun GameHead.companionOf(player: AccountService.Principal) = preparation!!.players.single { it.accountId == player.account.accountId }
    private fun started(f: Fixture) = f.games.head(f.a, f.game.id).let { head ->
        assertEquals(GameLifecycle.ACTIVE, head.summary.lifecycle)
        head to EngineJson(EngineJson.decodeDefinitions(head.engine!!.definitions)).decodeModel(head.engine!!.state).engine
    }

    @Test fun `a Ready needs a choice among the companions outside Main, and one Main may have`() = withService { runtime ->
        val f = Fixture(runtime, "r", meeting(SavedDeckSection.MAYBEBOARD))
        assertEquals("companionNotChosen", f.execute(f.a, GameAction.Ready).reason)
        assertFalse(f.games.head(f.a, f.game.id).companionOf(f.a).ready)
        assertEquals("accepted", f.execute(f.a, GameAction.ReadyCompanion(CompanionChoice(digest))).outcome)
        val prepared = f.games.head(f.a, f.game.id).companionOf(f.a)
        assertTrue(prepared.ready)
        assertEquals(CompanionChoice(digest), prepared.deck!!.companion)
        // Ember Vanguard, a creature of mana value 4, in Main: the condition fails
        val g = Fixture(runtime, "f", meeting() + TestPrintings.entry("Ember Vanguard", 1))
        assertEquals("companionConditionFails", g.execute(g.a, GameAction.ReadyCompanion(CompanionChoice(digest))).reason)
        assertFalse(g.games.head(g.a, g.game.id).companionOf(g.a).ready)
        assertEquals("accepted", g.execute(g.a, GameAction.ReadyCompanion(CompanionChoice())).outcome)
    }

    @Test fun `the game starts with the chosen companion revealed, the other player's view before it`() = withService { runtime ->
        val f = Fixture(runtime, "s", meeting())
        assertEquals("accepted", f.execute(f.a, GameAction.ReadyCompanion(CompanionChoice(digest))).outcome)
        assertEquals("accepted", f.execute(f.b, GameAction.Ready).outcome)
        val (head, state) = started(f)
        val companion = state.obj(state.player(PlayerId(f.a.account.accountId)).outside.single())!!
        assertTrue(ObjectStatus.RevealedCompanion in companion.statuses)
        assertTrue(state.pending?.decision !is arcanum.engine.decision.Decision.ChooseObjects, "nothing asked: ${state.pending?.decision}")
        // Her own view starts at the start (she chose it); his before it, so his table tells him of it
        val heads = head.engine!!.localHeads
        assertEquals(head.engine!!.headId, heads[f.a.account.accountId])
        assertEquals(head.engine!!.rootId, heads[f.b.account.accountId])
    }

    @Test fun `the game starts without a companion when none was chosen`() = withService { runtime ->
        val f = Fixture(runtime, "n", meeting())
        assertEquals("accepted", f.execute(f.b, GameAction.Ready).outcome)
        assertEquals("accepted", f.execute(f.a, GameAction.ReadyCompanion(CompanionChoice())).outcome)
        val (head, state) = started(f)
        val outside = state.obj(state.player(PlayerId(f.a.account.accountId)).outside.single())!!
        assertTrue(ObjectStatus.RevealedCompanion !in outside.statuses)
        assertTrue(state.pending?.decision !is arcanum.engine.decision.Decision.ChooseObjects, "nothing asked: ${state.pending?.decision}")
        assertEquals(setOf(head.engine!!.headId), head.engine!!.localHeads.values.toSet())
    }
}
