package org.asyncttwiz.e2e

import androidx.compose.ui.test.performClick
import org.asyncttwiz.android.AppLog
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Owner playtest (2026-12-01): a permanent you sacrifice as a cost showed its death's marker on the other player's table but not
 * on your own (TBL-125). Your action's board brought the ability's Stack entry with the death, and the entry's arrival took its
 * source (the sacrificed card) off the table at once, as a spell's card leaves the hand, so the marker had no card to sit on.
 */
class OwnSacrificeDeathMarkerTest : E2e() {
    /** Whether Alice's app log since line [from] has the death's marker of [card] (its id). */
    private fun marked(from: Int, card: String): Pair<Boolean, List<String>> {
        val log = AppLog.text().lines().drop(from)
        return log.any { "Death marker at" in it && card.take(8) in it } to
            log.filter { "Death marker" in it || "Death without a marker" in it || "Leaving the battlefield" in it || "Ability entry" in it }
    }

    // TBL-125, TBL-150 (owner, 2026-12-01): Alice sacrifices her Ember Ghoul to its own ability ("Sacrifice this creature: You gain
    // 1 life."), Bob away: her own table shows the Ghoul's death's marker before it flies to her graveyard
    @Test fun yourOwnSacrificeAsACostShowsItsDeathMarkerOnYourTable() {
        startGame(TestDeck("Ghouls", listOf(TestCards.mountain to 20, TestCards.ghoul to 20)), TestDeck.thirds(),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> "Ember Ghoul" in hand(a) })
        bothOpen()
        bothKeep(bobAway = true)
        alice.playFromHand("Ember Ghoul", this)
        waitUntil("the Ghoul on Alice's battlefield") { alice.field("Ember Ghoul").size == 1 && alice.settled(this) && alice.inOwnMain() }
        val ghoul = atw(alice.field("Ember Ghoul").single())
        val from = AppLog.text().lines().size
        alice.battlefieldCard("Ember Ghoul").performClick()
        waitUntil("the Ghoul in her graveyard") {
            alice.named(alice.state.player(alice.me).graveyard, "Ember Ghoul").size == 1 && alice.settled(this) && alice.inOwnMain()
        }
        repeat(3) { run() }
        val (shown, lines) = marked(from, ghoul)
        assertTrue(shown, "the Ghoul's death's marker on Alice's own table: $lines")
    }

    // TBL-125, TBL-150 (owner, 2026-12-01): Alice casts Altar Offering ("As an additional cost to cast this spell, sacrifice a
    // creature."), her Ember Ghoul sacrificed for it, Bob away: her own table shows the Ghoul's death's marker too
    @Test fun aCreatureSacrificedForYourOwnSpellShowsItsDeathMarkerOnYourTable() {
        startGame(TestDeck("Offerings", listOf(TestCards.mountain to 14, TestCards.ghoul to 13, TestCards.offering to 13)), TestDeck.thirds(),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> hand(a).let { h -> listOf("Mountain", "Ember Ghoul", "Altar Offering").all { it in h } } })
        bothOpen()
        bothKeep(bobAway = true)
        for (name in listOf("Mountain", "Ember Ghoul")) {
            alice.playFromHand(name, this)
            waitUntil("$name on Alice's battlefield") { alice.field(name).size == 1 && alice.settled(this) && alice.inOwnMain() }
        }
        val ghoul = atw(alice.field("Ember Ghoul").single())
        val from = AppLog.text().lines().size
        // The Ghoul, her only creature, is the sacrifice: nothing is asked
        alice.playFromHand("Altar Offering", this)
        waitUntil("the Ghoul in her graveyard and the Offering resolved") {
            alice.named(alice.state.player(alice.me).graveyard, "Ember Ghoul").size == 1 && alice.state.stack.isEmpty() &&
                alice.settled(this) && alice.inOwnMain()
        }
        repeat(3) { run() }
        val (shown, lines) = marked(from, ghoul)
        assertTrue(shown, "the Ghoul's death's marker on Alice's own table: $lines")
    }
}
