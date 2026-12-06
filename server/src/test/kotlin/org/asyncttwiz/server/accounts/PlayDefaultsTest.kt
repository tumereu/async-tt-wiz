package org.asyncttwiz.server.accounts

import java.util.UUID
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.asyncttwiz.protocol.GameWire
import org.asyncttwiz.server.history.HistoryWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** LOB-113, LOB-228, HIS-096 (owner, 2026-11-09): "No mana" is Assume's default in new games, for every account; games in play keep theirs. */
class PlayDefaultsTest {
    private fun json(settings: PlaySettings) = GameWire.json.encodeToString(PlaySettings.serializer(), settings)

    @Test fun `V73 moves every account's saved Assume to No mana and leaves the games in play theirs`() = HistoryWorld.run { w ->
        val saved = w.account("DefaultsSaved"); val none = w.account("DefaultsNone"); val other = w.account("DefaultsOther")
        val m = w.Match(saved, other, "Defaults Spark")
        // The game in play started on their old saved settings, Bob's in Control
        fun save(actor: AccountService.Principal, settings: PlaySettings?) = w.execute("UPDATE account SET play_defaults = ? WHERE id = ?",
            settings?.let(::json), UUID.fromString(actor.account.accountId))
        save(saved, PlaySettings(mode = ResponseMode.Normal, assume = AssumeResolves.Always, autotap = false))
        save(other, PlaySettings(assume = AssumeResolves.Never))
        save(none, null)
        m.start()
        fun seat(actor: AccountService.Principal) = w.sql { sql -> GameWire.json.decodeFromString(PlaySettings.serializer(),
            sql.fetchValue("SELECT settings FROM engine_seat WHERE account_id = ?", UUID.fromString(actor.account.accountId)) as String) }
        fun defaults(actor: AccountService.Principal) = w.sql { PlayDefaultsStore.read(it, UUID.fromString(actor.account.accountId)) }
        assertEquals(AssumeResolves.Always, seat(saved).assume)

        w.execute(checkNotNull(javaClass.getResourceAsStream("/db/migration/V73__assume_default_no_mana.sql")).reader().readText())

        assertEquals(PlaySettings(mode = ResponseMode.Normal, assume = AssumeResolves.WhenNoMana, autotap = false), defaults(saved), "only Assume moves")
        assertEquals(AssumeResolves.WhenNoMana, defaults(other).assume)
        assertEquals(PlaySettings.NEW_GAMES, defaults(none), "none saved: the new default")
        assertEquals(AssumeResolves.Always, seat(saved).assume, "the game in play keeps hers")
        assertEquals(AssumeResolves.Never, seat(other).assume)
        // A choice made afterwards stays what it is, Normal too
        w.sql { PlayDefaultsStore.save(it, UUID.fromString(none.account.accountId), PlaySettings(assume = AssumeResolves.Normal)) }
        assertEquals(AssumeResolves.Normal, defaults(none).assume)
    }

    // STK-240 (Autoplay, owner 2026-12-06): remembered answers belong to one game: an account's defaults never hold any, and a new game (a
    // rematch too) starts with none
    // STK-250 (Macros, owner 2026-12-06): so do macros: a rematch starts with none
    @Test fun `a new game starts with nothing remembered`() = HistoryWorld.run { w ->
        val alice = w.account("AutoplayAlice"); val bob = w.account("AutoplayBob")
        val remembered = PlaySettings(mode = ResponseMode.Normal, autoplay = org.asyncttwiz.protocol.game.Autoplay().with(
            org.asyncttwiz.protocol.game.Remembered.Order(listOf(org.asyncttwiz.protocol.game.AbilityKey("A", "a"), org.asyncttwiz.protocol.game.AbilityKey("B", "b")))),
            macros = listOf(org.asyncttwiz.protocol.game.Macro(UUID.randomUUID().toString(), listOf(org.asyncttwiz.protocol.game.MacroStep(
                arcanum.engine.input.Input.PassPriority(arcanum.engine.state.PlayerId(alice.account.accountId)), "Pass", text = "Pass")))))
        w.sql { PlayDefaultsStore.save(it, UUID.fromString(alice.account.accountId), remembered) }
        assertEquals(PlaySettings(mode = ResponseMode.Normal), w.sql { PlayDefaultsStore.read(it, UUID.fromString(alice.account.accountId)) })
        // Even defaults stored with some (written by hand) give a new game none
        w.execute("UPDATE account SET play_defaults = ? WHERE id = ?", json(remembered), UUID.fromString(alice.account.accountId))
        w.Match(alice, bob, "Autoplay Spark").start()
        val seat = w.sql { sql -> GameWire.json.decodeFromString(PlaySettings.serializer(),
            sql.fetchValue("SELECT settings FROM engine_seat WHERE account_id = ?", UUID.fromString(alice.account.accountId)) as String) }
        assertEquals(PlaySettings(mode = ResponseMode.Normal), seat)
    }
}
