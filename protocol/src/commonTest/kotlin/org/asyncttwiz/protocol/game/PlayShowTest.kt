package org.asyncttwiz.protocol.game

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * HIS-112, HIS-140, HIS-141, HIS-142, HIS-143 (owner 2026-11-07, MTG Arena as the reference): the other player's casts, activations and triggers, and the
 * player's own triggers (never their own casts), are shown on the player's table for a moment before they move to the
 * Stack; while one shows only the player's view holds (the later events wait, their device makes none of its own), live
 * and in catch-up playback alike, one after another, after any reveal panel (HIS-110), and gone when taken back.
 */
class PlayShowTest {
    private val warden = Cards.invent("Hearth Warden", "{0}", "Creature — Elemental",
        "Whenever another creature you control enters, you gain 1 life.", "1/1")
    private val muster = Cards.invent("Ember Muster", "{0}", "Sorcery",
        "Reveal the top card of your library and put that card into your hand. Create a 1/1 red Elemental creature token.")

    /** Bob's deck of free Hearth Wardens and Ember Musters, Alice's of Forests. */
    private fun sim() = DeviceSim(EngineGames(3, List(40) { "Forest" } to List(40) { if (it % 2 == 0) warden else muster }))

    private fun hand(model: GameModel, player: PlayerId, name: String): ObjectId =
        model.engine.player(player).hand.first { model.engine.obj(it)?.definition?.faces?.first()?.name == name }

    private fun name(model: GameModel, id: ObjectId?): String? = id?.let { model.engine.obj(it)?.definition?.faces?.first()?.name }

    /** The name of the card [card] (wherever it is now). */
    private fun card(model: GameModel, card: arcanum.engine.state.CardId?): String? =
        model.engine.objects.values.firstOrNull { it.card == card }?.definition?.faces?.first()?.name

    /** Bob starts and keeps; Alice keeps and is away, so his device assumes her passes up to his main phase. */
    private fun DeviceSim.bobToMain() {
        start(bob)
        keepWhileAway(bob)
    }

    /** Alice's table live at the head, both phones showing plays. */
    private fun DeviceSim.aliceLive() {
        device(alice).play()
        settle()
        assertEquals(server.head, device(alice).session.localHead, "Alice live")
        showing()
    }

    private fun DeviceSim.showing() { device(alice).showPlays = true; device(bob).showPlays = true }

    /** Bob casts the hand card [card] (his device passes after it by his mode). */
    private fun DeviceSim.bobCasts(card: String) {
        val bob = bob
        val cast = device(bob).act(Input.Cast(bob, hand(device(bob).model, bob, card))) { m ->
            val d = m.engine.pending?.decision
            if (d == null || d is Decision.Random || d.player != bob) null
            else Engine.options(m.engine, bob, org.asyncttwiz.protocol.game.EnginePreferences.of(m.engine)).filterIsInstance<Input.Answer>().first()
        }
        assertIs<GameDevice.Acted.Sent>(cast)
    }

    // HIS-112, HIS-140, HIS-143: live, Bob's cast shows on Alice's table at its event, the Warden still on the Stack; the game goes on for
    // Bob (his phone assumes her pass and it resolves on the server) while her view and her device wait; done, her table
    // plays on. Bob's own cast shows nothing on his
    @Test
    fun theOtherPlayersCastHoldsTheViewUntilDone() {
        val sim = sim()
        sim.bobToMain()
        sim.aliceLive()
        sim.bobCasts(warden)
        sim.settle()
        val alices = sim.device(sim.alice)
        val show = assertNotNull(alices.show, "Bob's cast shown on Alice's table")
        assertEquals(GameDevice.PlayKind.Cast, show.kind)
        assertEquals(sim.bob, show.by)
        assertEquals(warden, card(alices.model, show.card))
        assertEquals(arcanum.api.Zone.Hand, show.from, "cast from his hand: it flies in from there (owner 2026-11-12)")
        assertEquals(show.event, alices.session.localHead, "her table at the cast")
        assertTrue(show.entry in alices.model.engine.stack, "the Warden still on the Stack on her table")
        assertNull(sim.device(sim.bob).show, "his own cast shows nothing")
        assertTrue(sim.server.line().indexOfFirst { it.id == show.event } < sim.server.line().size - 1, "the game went on")
        assertTrue(sim.device(sim.bob).model.engine.stack.isEmpty(), "the Warden resolved on Bob's phone")
        assertTrue(alices.session.behind, "his later events wait on her phone")
        assertNull(alices.step(), "playback waits while it shows")
        alices.advance(sim.now)
        assertEquals(show.event, alices.session.localHead, "her device makes nothing of its own meanwhile")
        assertTrue(alices.session.pending.isEmpty())
        assertTrue(alices.dismissShow(show))
        assertEquals(show.event, alices.showDone)
        sim.settle()
        assertNull(alices.show)
        assertEquals(sim.server.head, alices.session.localHead, "on to the head once done")
        assertTrue(alices.model.engine.battlefield.any { name(alices.model, it) == warden })
    }

    // HIS-112, HIS-141, HIS-143, HIS-110: Bob's Muster with a Warden out: on Alice's table the cast shows, then the Muster's reveal panel
    // comes first, then the Warden's trigger from the same event; on Bob's own table his cast shows nothing, his trigger does
    @Test
    fun revealFirstThenTheTriggerAndYourOwnTriggerToo() {
        val sim = sim()
        sim.bobToMain()
        sim.device(sim.alice).play()
        sim.settle()
        sim.bobCasts(warden)
        sim.settle()
        sim.showing()
        sim.bobCasts(muster)
        sim.settle()
        val alices = sim.device(sim.alice)
        val cast = assertNotNull(alices.show)
        assertEquals(GameDevice.PlayKind.Cast, cast.kind)
        assertEquals(muster, card(alices.model, cast.card))
        alices.dismissShow()
        sim.settle()
        val reveal = assertNotNull(alices.reveal, "the Muster's reveal panel")
        assertNull(alices.show, "the reveal comes first")
        val trigger = alices.openShows.single()
        assertEquals(GameDevice.PlayKind.Triggered, trigger.kind)
        assertEquals(sim.bob, trigger.by)
        assertEquals(warden, card(alices.model, trigger.card))
        assertEquals(reveal.event, trigger.event, "in the reveal's event")
        assertNull(alices.step())
        alices.dismissReveal()
        assertEquals(trigger, alices.show, "then the trigger")
        assertNull(alices.step(), "still held")
        alices.dismissShow()
        assertNull(alices.show)
        // Bob's own table: his trigger shows, his casts never did
        val bobs = sim.device(sim.bob)
        assertNotNull(bobs.reveal, "his own reveal first (HIS-110)")
        bobs.dismissReveal()
        val own = bobs.openShows.single()
        assertEquals(GameDevice.PlayKind.Triggered, own.kind)
        assertEquals(warden, card(bobs.model, own.card))
        assertTrue(bobs.dismissShow(own))
        sim.settle()
        assertTrue(alices.model.engine.stack.isEmpty(), "the trigger resolved")
        assertEquals(sim.server.head, alices.session.localHead)
    }

    // HIS-112, SYS-134, SYS-077 (push review 2026-12-24): Alice's phone passes on Bob's second Warden itself, and the first one's trigger shows on her
    // table in that own event of hers; Bob's assumption of the same pass takes its place meanwhile: the play shown is still the same
    // one, so her table goes on showing it where it was instead of starting it over, and it ends as it would have
    @Test
    fun aPlayShownGoesOnWhenTheOtherPhonesSameEventTakesItsPlace() {
        val sim = sim()
        sim.bobToMain()
        sim.device(sim.alice).play()
        sim.settle()
        sim.bobCasts(warden)
        sim.settle()
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        sim.bobCasts(warden)
        sim.flush(sim.bob)
        // Only his cast reaches her before her phone passes on it; plays show from here on
        sim.deliver(sim.alice, 1)
        alices.playToStop()
        sim.showing()
        alices.advance(sim.now)
        val mine = assertNotNull(alices.session.pending.singleOrNull(), "her own pass on its way")
        val shown = assertNotNull(alices.show, "the first Warden's trigger shows")
        assertEquals(mine.id, shown.event)
        assertEquals(GameDevice.PlayKind.Triggered, shown.kind)
        bobs.advance(sim.now)
        sim.flush(sim.bob)
        val assumption = sim.server.line().last()
        assertEquals(Input.PassPriority(sim.alice), assumption.assumed?.input, "Bob assumed her pass")
        sim.deliver(sim.alice)
        assertEquals(assumption.id, alices.adoptedAs(mine.id), "his event took her event's place")
        val now = assertNotNull(alices.show, "still shown")
        assertEquals(assumption.id, now.event, "now of his event")
        assertEquals(shown, now, "and still the same play")
        assertTrue(alices.dismissShow(shown), "it ends as the table began it")
        assertNull(alices.show)
    }

    // HIS-112, HIS-134, HIS-141: two Wardens' triggers going on the Stack at once (Bob orders them, STK-030) are open in the order they went
    // on the Stack, holding the view until both are done; put on the Stack in one go the first put there shows
    // and ends first (owner, 2026-12-29, problem report SW4863), so each lands on top of the Stack
    @Test
    fun severalShowOneAfterAnother() {
        val sim = sim()
        sim.bobToMain()
        // STK-185 (owner, 2026-12-23): Bob in Normal is asked their order (in Quick two life gains, alike in either order, aren't asked)
        sim.device(sim.bob).change(SettingsChange.Mode(ResponseMode.Normal))
        sim.flush(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        repeat(2) { sim.bobCasts(warden); sim.settle() }
        sim.bobCasts(muster)
        sim.settle()
        val bobs = sim.device(sim.bob)
        val order = assertIs<Decision.OrderTriggers>(bobs.model.engine.pending?.decision, "Bob orders his triggers")
        sim.showing()
        assertIs<GameDevice.Acted.Sent>(bobs.act(Engine.options(bobs.model.engine, sim.bob, org.asyncttwiz.protocol.game.EnginePreferences.of(bobs.model.engine)).filterIsInstance<Input.Answer>()
            .first { it.decision == order.id }))
        sim.settle()
        val alices = sim.device(sim.alice)
        // The Muster's reveal held her view before Bob's order: dismissed, his ordered triggers are shown
        alices.dismissReveal()
        sim.settle()
        val shows = alices.openShows
        assertEquals(2, shows.size, "both triggers: $shows")
        assertTrue(shows.all { it.kind == GameDevice.PlayKind.Triggered && card(alices.model, it.card) == warden })
        assertEquals(shows.map { it.entry }, shows.map { it.entry }.sortedBy { alices.model.engine.stack.indexOf(it) },
            "in the order they went on the Stack")
        assertEquals(shows[0].event, shows[1].event, "put on the Stack in one go")
        assertEquals(shows[0], alices.show)
        assertNull(alices.step())
        assertTrue(alices.dismissShow(shows[0]), "the first put on the Stack first")
        assertEquals(shows[1], alices.show, "the other still holds the view")
        assertNull(alices.step())
        assertTrue(!alices.dismissShow(shows[0]), "the first is done already")
        assertTrue(alices.dismissShow(shows[1]))
        assertNull(alices.show)
    }

    // HIS-112, HIS-140, HIS-021: in catch-up playback Bob's cast shows at its event, holding the later events until done
    @Test
    fun aCastShowsInCatchUpPlayback() {
        val sim = sim()
        sim.bobToMain()
        sim.bobCasts(warden)
        sim.settle(only = listOf(sim.bob))
        sim.device(sim.bob).endTurn(sim.now)
        sim.settle(only = listOf(sim.bob))
        val alices = sim.load(sim.alice)
        alices.showPlays = true
        assertNull(alices.show, "nothing shown yet")
        alices.play()
        alices.playToStop()
        val show = assertNotNull(alices.show, "playback at Bob's cast")
        assertEquals(show.event, alices.session.localHead)
        assertIs<GameDevice.Status.Playing>(alices.status)
        assertNull(alices.step())
        alices.dismissShow()
        alices.playToStop()
        assertNull(alices.show)
        assertEquals(sim.server.head, alices.session.localHead, "on to the head")
    }

    // HIS-112, HIS-136, LOB-082: at 0 s (off) nothing shows and playback plays straight on
    @Test
    fun offShowsNothing() {
        val sim = sim()
        sim.bobToMain()
        sim.bobCasts(warden)
        sim.settle(only = listOf(sim.bob))
        val alices = sim.load(sim.alice)
        alices.play()
        alices.playToStop()
        assertNull(alices.show)
        assertEquals(sim.server.head, alices.session.localHead)
        sim.settle(only = listOf(sim.alice))
        // A game opened again shows nothing of what was shown before
        val again = sim.load(sim.alice)
        again.showPlays = true
        again.playToStop()
        assertNull(again.show, "nothing of what was shown before the load")
    }

    // HIS-112, HIS-142, HIS-099: Bob's cast taken back before Alice's show was done (his undo: free, as it showed him nothing new,
    // or approved by her) ends it
    @Test
    fun aPlayTakenBackEndsItsShow() {
        val sim = sim()
        sim.bobToMain()
        sim.aliceLive()
        val beforeCast = sim.server.head
        sim.bobCasts(warden)
        sim.settle()
        val alices = sim.device(sim.alice)
        assertNotNull(alices.show)
        val bobs = sim.device(sim.bob)
        when (val undo = bobs.undo(beforeCast)) {
            is GameDevice.Undo.Free -> sim.settle()
            is GameDevice.Undo.Request -> {
                bobs.requestUndo(undo.target, "")
                sim.settle()
                alices.answerRequest(accept = true)
                sim.settle()
            }
            else -> error("no undo: $undo")
        }
        assertEquals(beforeCast, alices.session.localHead)
        assertNull(alices.show, "the show ended with its cast")
        assertTrue(alices.openShows.isEmpty())
    }

    // HIS-112, HIS-142, HIS-095, HIS-165 (prod reports 3LL6UZ, 3UQ9DY, 2026-11-16): while Bob's cast still shows on Alice's browser (and she
    // paused its playback), her phone, the same account, plays on past it: the server moves her head on, and her browser
    // follows it with the play shown done (the Warden left the Stack) and the pause ended, never left over a board past it
    @Test
    fun anotherDeviceOfTheirsGoingOnEndsTheShowAndThePause() {
        val sim = sim()
        sim.bobToMain()
        sim.aliceLive()
        sim.bobCasts(warden)
        sim.settle()
        val browser = sim.device(sim.alice)
        val show = assertNotNull(browser.show)
        assertTrue(browser.session.behind, "his later events wait on her browser")
        browser.pausing = true
        assertTrue(browser.pausing)
        // Her phone, opened beside the browser, plays to the head and tells the server
        val phone = sim.load(sim.alice)
        sim.devices[sim.alice] = browser
        phone.play()
        phone.playToStop()
        assertEquals(sim.server.head, phone.session.localHead, "her phone at the head")
        sim.flushOther(sim.alice, phone)
        sim.deliver(sim.alice)
        assertEquals(sim.server.head, browser.session.localHead, "her browser followed the server")
        assertTrue(show.entry !in browser.model.engine.stack, "the Warden left the Stack on her browser")
        assertNull(browser.show, "the play shown done")
        assertTrue(browser.openMoments.isEmpty(), "nothing holds her view")
        assertTrue(!browser.pausing, "the pause ended")
    }

    // HIS-112, HIS-136: turning the shows off closes the open one
    @Test
    fun turnedOffTheOpenShowCloses() {
        val sim = sim()
        sim.bobToMain()
        sim.aliceLive()
        sim.bobCasts(warden)
        sim.settle()
        val alices = sim.device(sim.alice)
        assertNotNull(alices.show)
        alices.showPlays = false
        assertNull(alices.show)
        sim.settle()
        assertEquals(sim.server.head, alices.session.localHead)
    }
}
