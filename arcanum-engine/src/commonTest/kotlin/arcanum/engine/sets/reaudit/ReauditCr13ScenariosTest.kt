package arcanum.engine.sets.reaudit

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 13 (push 2026-12-22), played: a spell another player gained control of (CR 110.2b, 112.2, 400.7a), what a
 * permanent spell or a copy of one keeps as it becomes a permanent (CR 112.4, 111.13), instant cards that would enter the battlefield
 * (CR 400.4a), the top of a library while a spell is cast from it (CR 401.5), cards exiled face down (CR 406.3a), conspiracies outside the
 * game (CR 315.3) and a maximum hand size below zero (CR 402.2). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr13ScenariosTest {
    private val usurp = Cards.invent("Coin of Usurpation C13", "{U}{U}{R}", "Instant",
        "Choose target spell, then flip a coin. If you win the flip, gain control of that spell and you may choose new targets for it. If you lose the flip, counter that spell.")
    private val tithe = Cards.invent("Bleak Tithe C13", "{1}{B}", "Sorcery", "Each opponent loses 2 life and you gain 2 life.")
    private val grazer = Cards.invent("Mossback Grazer C13", "{2}{G}", "Creature — Beast", "When this creature enters, you gain 3 life.", "3/3")
    private val lash = Cards.invent("Spark Lash C13", "{R}", "Instant", "Spark Lash C13 deals 3 damage to target creature an opponent controls.")
    private val bear = Cards.invent("Moss Bear C13", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hill Ogre C13", "{2}{R}", "Creature — Ogre", "", "3/3")

    /** Carol puts [spell] on the Stack in her turn, targeting [targets], and Alice gets priority with it there. */
    private fun Scenario.carolCasts(spell: String, vararg targets: String) {
        carol.hand(spell)
        turn(number = 3, active = carol)
        carol.castsWithoutCosts(spell, targets = targets.toList())
        while (state.priority.holder != alice.id) passPriority()
    }

    // ---- 4. A spell's "you" is its controller now (CR 112.2, 109.5)

    // CR 112.2, 109.5: Alice won the flip and controls Carol's spell as it resolves: "each opponent" is Bob and Carol, "you" is Alice
    @Test
    fun aStolenSpellResolvesForItsNewController() = scenario(players = 3) {
        alice.hand(usurp)
        carolCasts(tithe)
        alice.castsWithoutCosts(usurp, target = tithe)
        random(Answer.CoinFlip(true))
        playOut()
        assertEquals(listOf(22, 18, 18), listOf(alice.life, bob.life, carol.life))
    }

    // CR 112.2, 115.7, 608.2b: the new target is chosen, and checked as it resolves, as the spell's new controller's: Carol's Ogre is a
    // creature an opponent of Alice controls, her own Bear isn't
    @Test
    fun aStolenSpellsNewTargetsAreLegalForItsNewController() = scenario(players = 3) {
        alice.battlefield(bear)
        carol.battlefield(ogre)
        alice.hand(usurp)
        carolCasts(lash, bear)
        alice.castsWithoutCosts(usurp, target = lash)
        random(Answer.CoinFlip(true))
        playOut(ogre)
        expect {
            carol.graveyard has ogre
            alice.battlefield has bear
        }
    }

    // ---- 1, 8. The permanent a stolen spell becomes (CR 110.2b, 400.7a)

    // CR 110.2b, 400.7a, 603.3a: Alice controls the Grazer Carol's spell became, so its "you gain 3 life" is hers; its controller by default
    // stays Carol, who put the spell on the Stack
    @Test
    fun aStolenPermanentSpellEntersUnderItsNewController() = scenario(players = 3) {
        alice.hand(usurp)
        carolCasts(grazer)
        alice.castsWithoutCosts(usurp, target = grazer)
        random(Answer.CoinFlip(true))
        playOut()
        expect {
            grazer.controller shouldBe alice.id
            alice.life shouldBe 23
            carol.life shouldBe 20
        }
        assertEquals(carol.id, state.objOrThrow(card(grazer)).controller, "the default controller (CR 110.2b)")
    }

    // ---- 6, 8. A permanent spell's characteristics changed on the Stack (CR 112.4, 400.7a)

    private val veil = Cards.invent("Painted Veil C13", "{U}", "Instant", "Target spell or permanent becomes the color of your choice until end of turn.")
    private val denial = Cards.invent("Swift Denial C13", "{U}{U}", "Instant", "Counter target spell.")

    /** [playOut], choosing [color] for each colour choice. */
    private fun Scenario.playOutChoosing(color: Color, vararg picks: String) {
        var guard = 20
        while (guard-- > 0) {
            playOut(*picks)
            if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(color)) else return
        }
    }

    // CR 112.4, 400.7a: made red as a spell, the Grazer is red as the permanent it becomes, until end of turn
    @Test
    fun aColorGivenToACreatureSpellStaysWithThePermanent() = scenario(players = 3) {
        alice.hand(veil)
        carolCasts(grazer)
        alice.castsWithoutCosts(veil, target = grazer)
        playOutChoosing(Color.Red)
        expect {
            carol.battlefield has grazer
            grazer.colors shouldBe listOf(Color.Red)
        }
    }

    // CR 400.7: countered, the spell's card is a new object in the graveyard, which the colour change doesn't follow
    @Test
    fun aColorGivenToACounteredSpellIsntOnTheCardInTheGraveyard() = scenario(players = 3) {
        alice.hand(denial, veil)
        carolCasts(grazer)
        alice.castsWithoutCosts(denial, target = grazer)
        alice.castsWithoutCosts(veil, target = grazer)
        playOutChoosing(Color.Red)
        expect {
            carol.graveyard has grazer
            grazer.colors shouldBe listOf(Color.Green)
        }
    }

    // ---- 3. A copy of a permanent spell becoming a token (CR 111.13)

    private val ox = Cards.invent("Ridgeback Ox C13", "{2}{G}", "Creature — Ox", "", "3/3")
    private val flame = Cards.invent("Doubling Flame C13", "{R}{R}", "Instant", """
        This spell can't be copied.
        Choose one or both —
        • Copy target instant or sorcery spell you control. You may choose new targets for the copy.
        • Copy target creature spell you control. The copy gains haste and "At the beginning of the end step, sacrifice this token."
    """)

    // CR 111.13, 112.4, 707.10: the token the copy becomes has what the copy gained: haste, and the end step's sacrifice
    @Test
    fun theTokenACreatureSpellCopyBecomesKeepsWhatTheCopyGained() = scenario(players = 3) {
        alice.hand(ox, flame)
        alice.castsWithoutCosts(ox)
        alice.castsWithoutCosts(flame, modes = listOf(1), targets = listOf(ox))
        playOut()
        val token = state.battlefield.single { state.objOrThrow(it).token }
        assertTrue(view()[token]?.characteristics?.hasKeyword(Keyword.Haste.kind) == true, "the token has haste")
        assertEquals(2, state.battlefield.count { state.obj(it)?.let { o -> nameOf(o) } == ox })
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(1, state.battlefield.count { state.obj(it)?.let { o -> nameOf(o) } == ox }, "the token was sacrificed")
    }

    // ---- 7. An instant card doesn't enter the battlefield (CR 400.4a)

    private val study = Cards.invent("Quick Study C13", "{U}", "Instant", "Draw two cards.")
    private val arrival = Cards.invent("Veiled Arrival C13", "{1}{U}", "Sorcery", "Manifest the top card of your library.")
    private val warden = Cards.invent("Warden of Exile C13", "{2}{W}", "Creature — Human Cleric",
        "When this creature enters, exile target creature an opponent controls until this creature leaves the battlefield.", "2/2")
    private val end = Cards.invent("Swift End C13", "{1}{B}{B}", "Instant", "Destroy target creature.")
    private val glance = Cards.invent("Second Glance C13", "{W}", "Instant",
        "Exile target creature you control, then return it to the battlefield under its owner's control.")

    /** Alice manifests the instant on top of her library (the cards the test plays later are put in place before it). */
    private fun Scenario.manifestTheInstant() {
        alice.hand(arrival)
        alice.library(study)
        alice.castsWithoutCosts(arrival)
        playOut()
        assertTrue(state.objOrThrow(card(study)).let { it.zone == Zone.Battlefield && it.faceDown }, "the instant is a face-down 2/2")
    }

    // CR 400.4a, 610.3c, 708.9: exiled face up until the Warden leaves, the instant card stays in exile when it does
    @Test
    fun aManifestedInstantExiledUntilStaysInExile() = scenario(players = 3) {
        bob.hand(warden)
        alice.hand(end)
        manifestTheInstant()
        bob.castsWithoutCosts(warden)
        playOut(study)
        assertEquals(Zone.Exile, state.objOrThrow(card(study)).zone)
        alice.castsWithoutCosts(end, target = warden)
        playOut()
        expect { bob.graveyard has warden }
        assertEquals(Zone.Exile, state.objOrThrow(card(study)).zone, "an instant card can't enter the battlefield")
    }

    // CR 400.4a: flickered, the manifested instant card stays in exile
    @Test
    fun aFlickeredManifestedInstantStaysInExile() = scenario(players = 3) {
        alice.hand(glance)
        manifestTheInstant()
        alice.castsWithoutCosts(glance, target = study)
        playOut()
        assertEquals(Zone.Exile, state.objOrThrow(card(study)).zone)
        assertTrue(state.battlefield.none { state.objOrThrow(it).faceDown })
    }

    // ---- 9. The new top card of a library while a spell is cast from it (CR 401.5)

    private val augur = Cards.invent("Tidewatch Augur C13", "{3}{U}", "Creature — Human Wizard", """
        You may look at the top card of your library any time.
        You may cast creature spells from the top of your library.
    """, "2/4")
    private val herald = Cards.invent("Open Book Herald C13", "{2}{U}", "Creature — Human Wizard", """
        Play with the top card of your library revealed.
        You may cast creature spells from the top of your library.
    """, "2/2")
    private val hydra = Cards.invent("Spiral Hydra C13", "{X}{G}", "Creature — Hydra", "This creature enters with X +1/+1 counters on it.", "0/0")
    private val find = Cards.invent("Buried Find C13", "{1}{U}", "Sorcery", "Draw a card.")

    /** Alice starts casting the hydra from the top of her library and [check]s who sees the card below it while she announces X and
     * pays; then she finishes the cast. */
    private fun Scenario.castTheHydra(check: (String) -> Unit) {
        alice.library(hydra, find)
        settle()
        alice.casts(hydra)
        decision<Decision.Announce>()
        check("while X is announced")
        answer(Answer.Number(1))
        val payment = decision<Decision.ManaPayment>()
        check("while the spell is paid for")
        answer(Answer.ManaPayment(payment.suggestion))
        assertEquals(null, pending)
        assertEquals(Zone.Stack, state.objOrThrow(card(hydra)).zone)
    }

    // CR 401.5, 601.2a, 601.2i: Alice may look at her top card any time, but not at the one the hydra's cast left on top until it is cast
    @Test
    fun theNewTopCardCantBeLookedAtUntilTheSpellIsCast() = scenario(players = 3) {
        alice.battlefield(augur, "Forest", "Forest")
        castTheHydra { stage -> assertFalse(card(find) in Host.visible(state, alice.id), "Alice looks at the new top card $stage") }
        assertTrue(card(find) in Host.visible(state, alice.id), "once the spell is cast")
        assertFalse(card(find) in Host.visible(state, bob.id))
    }

    // CR 401.5: the new top card is revealed to every player only once the spell is cast
    @Test
    fun theNewTopCardIsRevealedOnlyOnceTheSpellIsCast() = scenario(players = 3) {
        alice.battlefield(herald, "Forest", "Forest")
        castTheHydra { stage ->
            listOf(alice, bob, carol).forEach { p -> assertFalse(card(find) in Host.visible(state, p.id), "${p.id} sees the new top card $stage") }
        }
        listOf(alice, bob, carol).forEach { p -> assertTrue(card(find) in Host.visible(state, p.id), "${p.id}, once the spell is cast") }
    }

    // ---- 10. A card exiled face down has no characteristics (CR 406.3a)

    private val ruin = Cards.invent("Sudden Ruin C13", "{3}{R}", "Sorcery", """
        Destroy target land.
        Foretell {1}{R} (During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)
    """)
    private val harvester = Cards.invent("Bone Harvester C13", "{6}{B}", "Creature — Horror",
        "This spell costs {1} less to cast for each creature card you own in exile and in your graveyard.", "6/6")

    // CR 406.3a, 702.143a, 601.2f: the foretold sorcery is a card with no characteristics, not a creature card: only the two creature
    // cards in Alice's graveyard make the Harvester cheaper
    @Test
    fun aForetoldCardIsntACreatureCardInExile() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", *Array(7) { "Swamp" })
        alice.hand(ruin, harvester)
        alice.graveyard(bear, ogre)
        alice.takesSpecialAction(ruin, "foretell", paying = listOf("Mountain", "Mountain"))
        assertTrue(state.objOrThrow(card(ruin)).let { it.zone == Zone.Exile && it.faceDown })
        perform(Input.Cast(alice.id, card(harvester), CastWay()))
        assertEquals(ManaCost.parse("{4}{B}"), decision<Decision.ManaPayment>().cost)
    }

    // ---- 11. A conspiracy card outside the game stays there (CR 315.3)

    private val agenda = Cards.invent("Agenda Quiet Tithe C13", null, "Conspiracy", """
        Hidden agenda (Start the game with this conspiracy face down in the command zone and secretly choose a card name. You may turn this conspiracy face up any time and reveal that name.)
        Spells with the chosen name you cast cost {1} less to cast.
    """)
    private val wish = Cards.invent("Wishful Glance C13", "{1}{U}", "Sorcery",
        "You may reveal a noncreature card you own from outside the game and put it into your hand.")

    private val vault = Cards.invent("Sunless Vault C13", null, "Dungeon", "Sealed Door — You gain 1 life.")

    // CR 315.3, 309.2c, STK-294 (owner, 2026-12-27): neither a conspiracy nor a dungeon card can be brought into the game, so neither is offered
    @Test
    fun aConspiracyOutsideTheGameIsntBroughtIntoIt() = scenario(players = 3) {
        alice.hand(wish)
        alice.outside(agenda, vault, find)
        alice.castsWithoutCosts(wish)
        resolve()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(listOf(card(find)), choice.options)
        assertTrue(card(agenda) !in choice.others && card(vault) !in choice.others, "nor shown beside them: ${choice.others}")
        playOut(find)
        assertEquals(Zone.Outside, state.objOrThrow(card(agenda)).zone)
        expect { alice.hand has find; alice.hand lacks agenda }
    }

    // CR 315.3, STK-294: with nothing else outside the game nothing is asked and nothing comes
    @Test
    fun aWishWithOnlyAConspiracyFindsNothing() = scenario {
        alice.hand(wish)
        alice.outside(agenda)
        alice.castsWithoutCosts(wish)
        playOut(agenda)
        assertEquals(Zone.Outside, state.objOrThrow(card(agenda)).zone)
        assertTrue(state.stack.isEmpty())
    }

    // ---- 12. A maximum hand size below zero (CR 402.2, 514.1)

    private val toll = Cards.invent("Mind's Tithe C13", "{U}", "Sorcery", "Draw a card. Your maximum hand size is reduced by three for the rest of the game.")

    // CR 402.2, 514.1: reduced three times, Alice's maximum hand size is below zero: her cleanup step discards her whole hand, and her turn
    // ends
    @Test
    fun aMaximumHandSizeBelowZeroDiscardsTheWholeHand() = scenario(players = 3) {
        alice.hand(toll, toll, toll)
        alice.library(find, find, find, find)
        repeat(3) {
            alice.castsWithoutCosts(toll)
            playOut()
        }
        expect { alice.hand.size shouldBe 3 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard.size shouldBe 6
        }
    }
}
