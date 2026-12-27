package arcanum.engine.sets.vcube

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** VCUBE chunk 04: planeswalkers, libraries and blue tempo. */
class VcubeChunk04LibraryTempoScenariosTest {
    private val orlen = Cards.invent("Orlen, the Thought Smith", "{2}{U}{U}", "Legendary Planeswalker — Jace", """
        [+2]: Look at the top card of target player's library. You may put that card on the bottom of that player's library.
        [0]: Draw three cards, then put two cards from your hand on top of your library in any order.
        [−1]: Return target creature to its owner's hand.
        [−12]: Exile all cards from target player's library, then that player shuffles their hand into their library.
    """, loyalty = "3")
    private val vexor = Cards.invent("Vexor, the Art Thief", "{1}{U}{R}", "Legendary Planeswalker — Dack", """
        [+1]: Target player draws two cards, then discards two cards.
        [−2]: Gain control of target artifact.
        [−6]: You get an emblem with "Whenever you cast a spell that targets one or more permanents, gain control of those permanents."
    """, loyalty = "3")
    private val brann = Cards.invent("Brann & Pip, Ageless Heroes", "{2}{R}{G}", "Legendary Planeswalker — Minsc", """
        When Brann & Pip enters and at the beginning of your upkeep, you may create Pip, a legendary 1/1 red Hamster creature token with trample and haste.
        [+1]: Put three +1/+1 counters on up to one target creature with trample or haste.
        [−2]: Sacrifice a creature. When you do, Brann & Pip deals X damage to any target, where X is that creature's power. If the sacrificed creature was a Hamster, draw X cards.
        Brann & Pip, Ageless Heroes can be your commander.
    """, loyalty = "3")
    private val coupe = Cards.invent("The Wondrous Coupe", "{3}", "Legendary Artifact — Vehicle", """
        Flying
        Whenever you cast a noncreature spell, you may have The Wondrous Coupe become an artifact creature until end of turn.
        Whenever you cast your fourth noncreature spell each turn, you may sacrifice The Wondrous Coupe. If you do, create four 4/4 colorless Construct artifact creature tokens with flying and haste.
    """, "4/4")
    private val likeness = Cards.invent("Shared Likeness", "{3}{W}{U}", "Sorcery",
        "Exile target nonland permanent. Each player other than its controller creates a token that's a copy of it.")
    private val shenLu = Cards.invent("Shen Lu, Keeper of Scrolls", "{3}{U}{U}", "Legendary Creature — Bird Spirit", """
        Flying
        When Shen Lu enters, target nonland permanent's owner puts it into their library second from the top or on the bottom.
        Whenever one or more cards are put into a library from anywhere, create two 1/1 colorless Spirit creature tokens with "This token can't block or be blocked by non-Spirit creatures."
    """, "4/4")
    private val elsewhere = Cards.invent("Abruptly Elsewhere", "{X}{W}{W}", "Instant",
        "Put target nonland permanent into its owner's library just beneath the top X cards of that library.")
    private val snapper = Cards.invent("Reef Snapper", "{2}{U}", "Creature — Merfolk Pirate", """
        Flash
        If an opponent would draw a card except the first one they draw in each of their draw steps, instead you create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
    """, "3/2")
    private val convergence = Cards.invent("Riddling Convergence", "{3}{U}{U}", "Instant", """
        Choose three. You may choose the same mode more than once.
        • Counter target spell unless its controller pays {3}.
        • Return target creature to its owner's hand.
        • Draw a card.
    """)
    private val chain = Cards.invent("Chain of Soot", "{1}{B}", "Sorcery",
        "Target player discards two cards. That player may copy this spell and may choose a new target for that copy.")

    private val ox = Cards.invent("Vcube Tempo Ox", "{1}{G}", "Creature — Ox", "", "3/3")
    private val bear = Cards.invent("Vcube Tempo Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val lodestone = Cards.invent("Vcube Tempo Lodestone", "{2}", "Artifact")
    private val growth = Cards.invent("Vcube Tempo Growth", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val denial = Cards.invent("Vcube Tempo Denial", "{U}", "Instant", "Counter target spell.")
    private val study = Cards.invent("Vcube Tempo Study", "{U}", "Instant", "Target player draws two cards.")
    private val whisper = Cards.invent("Vcube Tempo Whisper", "{0}", "Instant", "You gain 1 life.")
    private val glance = Cards.invent("Vcube Tempo Glance", "{U}", "Sorcery", "Scry 2.")
    private val reset = Cards.invent("Vcube Tempo Reset", "{U}", "Sorcery", "Each player shuffles their hand and graveyard into their library, then draws two cards.")
    private val rider = Cards.invent("Vcube Tempo Windcaller", "{1}{G}", "Creature — Elf",
        "Whenever you cast a spell that targets one or more creatures, those creatures gain flying until end of turn.", "1/1")

    private val swerve = Cards.invent("Vcube Tempo Swerve", "{U}", "Instant", "Change the target of target spell or ability with a single target.")
    private val shaper = Cards.invent("Vcube Tempo Shaper", "{3}{U}", "Creature — Shapeshifter",
        "Whenever you cast an instant or sorcery spell, if it targets one or more other permanents you control, create a token that's a copy of one of those permanents.", "3/3")

    private fun loyal(n: Int) = listOf(CounterKind.Loyalty to n)
    private fun Scenario.namesIn(zone: Zone, player: ScenarioPlayer) = state.zone(zone, player.id).map { state.obj(it)!!.definition.faces.first().name }
    private fun Scenario.permanents(player: ScenarioPlayer, name: String) = state.battlefield.count {
        val o = state.obj(it)!!
        o.definition.faces.first().name == name && o.controller == player.id
    }

    // CR 401.2: only the player looking decides; the card goes to the bottom of that player's library, or stays
    @Test
    fun orlenPutsTheTopCardOnTheBottomOrLeavesIt() {
        for (put in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(orlen, counters = loyal(3))
            carol.library("Island", "Swamp", "Forest")
            alice.activates(orlen, ability = 0, target = "carol")
            allPass()
            assertEquals(alice.id, decision<Decision.May>().player)
            answer(Answer.YesNo(put))
            assertEquals(if (put) listOf("Swamp", "Forest", "Island") else listOf("Island", "Swamp", "Forest"), namesIn(Zone.Library, carol))
            expect { orlen.counters(CounterKind.Loyalty) shouldBe 5 }
        }
    }

    // CR 608.2c: the library is exiled first, then the hand becomes the library
    @Test
    fun orlensUltimateLeavesTheHandAsTheLibrary() = scenario(players = 3) {
        alice.battlefield(orlen, counters = loyal(12))
        bob.library("Island", "Swamp")
        bob.hand("Forest", ox)
        carol.library("Plains")
        alice.activates(orlen, ability = 3, target = "bob")
        playOut()
        assertEquals(setOf("Island", "Swamp"), namesIn(Zone.Exile, bob).toSet())
        assertEquals(setOf("Forest", ox), namesIn(Zone.Library, bob).toSet())
        assertTrue(namesIn(Zone.Hand, bob).isEmpty())
        assertEquals(listOf("Plains"), namesIn(Zone.Library, carol))
    }

    // CR 114.4, 603.3b: the emblem's trigger resolves before the spell; control lasts
    @Test
    fun vexorsEmblemTakesWhatTheSpellTargets() = scenario(players = 3) {
        alice.battlefield(vexor, "Forest", counters = loyal(6))
        carol.battlefield(ox)
        alice.hand(growth)
        alice.activates(vexor, ability = 2)
        playOut()
        alice.casts(growth, target = ox)
        assertEquals(2, state.stack.size)
        playOut()
        expect {
            card(ox).controller shouldBe alice.id
            card(ox).power shouldBe 4
        }
    }

    // CR 603.3, 608.2h: the trigger stands by itself: countering the spell doesn't save the permanent
    @Test
    fun vexorsEmblemTakesItThoughTheSpellIsCountered() = scenario {
        alice.battlefield(vexor, "Forest", counters = loyal(6))
        bob.battlefield(ox, "Island")
        alice.hand(growth)
        bob.hand(denial)
        alice.activates(vexor, ability = 2)
        playOut()
        alice.casts(growth, target = ox)
        alice.passes()
        bob.casts(denial, target = growth)
        resolve()
        expect { card(growth).zone shouldBe Zone.Graveyard }
        playOut()
        expect {
            card(ox).controller shouldBe alice.id
            card(ox).power shouldBe 3
        }
    }

    // CR 603.3, 608.2h: the same for "those creatures" of any such trigger
    @Test
    fun windcallersCreaturesFlyThoughTheSpellIsCountered() = scenario {
        alice.battlefield(rider, ox, "Forest")
        bob.battlefield("Island")
        alice.hand(growth)
        bob.hand(denial)
        alice.casts(growth, target = ox)
        alice.passes()
        bob.casts(denial, target = growth)
        playOut()
        expect {
            card(growth).zone shouldBe Zone.Graveyard
            ox hasKeyword Keyword.Flying.kind
        }
    }

    // CR 601.2c, 608.2h: those are the creatures it targeted as it was cast, not the one it targets since
    @Test
    fun windcallersCreaturesAreThoseFirstTargeted() = scenario {
        alice.battlefield(rider, ox, "Forest")
        bob.battlefield(bear, "Island")
        alice.hand(growth)
        bob.hand(swerve)
        alice.casts(growth, target = ox)
        alice.passes()
        bob.casts(swerve, target = growth)
        playOut(bear)
        while (pending != null) {
            answer(Answer.Targets(listOf(target(bear))))
            playOut()
        }
        expect {
            bear.power shouldBe 3
            ox hasKeyword Keyword.Flying.kind
            bear lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 603.4, 608.2h: the intervening if and "one of those permanents" read what the countered spell targeted
    @Test
    fun shaperCopiesATargetOfACounteredSpell() = scenario {
        alice.battlefield(shaper, ox, "Forest")
        bob.battlefield("Island")
        alice.hand(growth)
        bob.hand(denial)
        alice.casts(growth, target = ox)
        alice.passes()
        bob.casts(denial, target = growth)
        playOut()
        assertEquals(2, permanents(alice, ox))
    }

    // CR 603.12, 608.2h: X is the Hamster's power as it last existed, counters included; it is a Hamster, so X cards are drawn
    @Test
    fun brannThrowsPipForItsLastPower() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Forest", "Forest")
        alice.hand(brann)
        players.forEach { it.library(*Array(8) { "Island" }) }
        alice.casts(brann)
        playOut()
        val pip = state.battlefield.single { state.obj(it)!!.isToken }
        alice.activates(brann, ability = 0)
        answer(Answer.Targets(decision<Decision.Targets>().options))
        playOut()
        expect { arcanum.engine.scenario.CardRef(pip, "Pip").power shouldBe 4 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        while (pending == null && state.stack.isNotEmpty()) allPass()
        answer(Answer.YesNo(false))
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        val hand = namesIn(Zone.Hand, alice).size
        alice.activates(brann, ability = 1)
        while (pending == null) allPass()
        // a lone creature is sacrificed without asking; the reflexive trigger asks for its target
        answer(Answer.Targets(listOf(target("carol"))))
        playOut()
        assertEquals(16, carol.life)
        assertEquals(20, bob.life)
        assertEquals(hand + 4, namesIn(Zone.Hand, alice).size)
    }

    // CR 608.2h: another creature deals the damage but draws nothing
    @Test
    fun brannDrawsNothingForAnOx() = scenario {
        alice.battlefield(brann, counters = loyal(3))
        alice.battlefield(ox)
        alice.library("Island", "Island", "Island")
        alice.activates(brann, ability = 1)
        while (pending == null) allPass()
        answer(Answer.Targets(listOf(target("bob"))))
        playOut()
        assertEquals(17, bob.life)
        assertTrue(namesIn(Zone.Hand, alice).isEmpty())
    }

    // CR 603.2: spells cast before the Vehicle was there count; it is the fourth noncreature spell, not the fourth spell
    @Test
    fun coupeCountsSpellsCastBeforeItCame() = scenario {
        val more = Array(3) { whisper }
        alice.battlefield("Plains", "Plains", "Plains", "Forest", "Forest")
        alice.hand(coupe, bear, *more)
        alice.casts(whisper)
        playOut()
        alice.casts(coupe)
        playOut()
        alice.casts(bear)
        playOut()
        expect { card(coupe).types shouldBe listOf(CardType.Artifact) }
        alice.casts(whisper)
        playOut()
        expect {
            card(coupe).types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            card(coupe).zone shouldBe Zone.Battlefield
        }
        alice.casts(whisper)
        playOut()
        expect { card(coupe).zone shouldBe Zone.Graveyard }
        assertEquals(4, permanents(alice, "Construct Token"))
    }

    // CR 608.2h, 707.2: every player but the exiled permanent's controller, its owner too, gets a copy
    @Test
    fun likenessGivesEveryOtherPlayerACopy() = scenario(players = 3) {
        alice.battlefield("Plains", "Island", "Island", "Island", "Island")
        bob.battlefield(ox)
        alice.hand(likeness)
        alice.casts(likeness, target = ox)
        playOut()
        assertEquals(listOf(ox), namesIn(Zone.Exile, bob))
        assertEquals(listOf(1, 0, 1), players.map { permanents(it, ox) })
    }

    // CR 608.2h: exiling your own permanent gives every opponent one and you none
    @Test
    fun likenessOfYourOwnPermanentGivesTheOthersCopies() = scenario(players = 3) {
        alice.battlefield("Plains", "Island", "Island", "Island", "Island", lodestone)
        alice.hand(likeness)
        alice.casts(likeness, target = lodestone)
        playOut()
        assertEquals(listOf(0, 1, 1), players.map { permanents(it, lodestone) })
    }

    // CR 401.7, 603.2c: the owner chooses; the card put into a library triggers the other ability
    @Test
    fun shenLuPutsAPermanentAwayAndMakesSpirits() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        carol.battlefield(ox)
        carol.library("Plains", "Swamp")
        alice.hand(shenLu)
        alice.casts(shenLu)
        while (pending !is Decision.Targets) allPass()
        answer(Answer.Targets(listOf(target(ox))))
        allPass()
        assertEquals(carol.id, decision<Decision.ChooseOption>().player)
        answer(Answer.Option("second from the top"))
        playOut()
        assertEquals(listOf("Plains", ox, "Swamp"), namesIn(Zone.Library, carol))
        assertEquals(2, permanents(alice, "Spirit Token"))
    }

    // CR 400.7, 401.2: a scry moves no card into the library
    @Test
    fun shenLuIgnoresAScry() = scenario {
        alice.battlefield(shenLu, "Island")
        alice.library("Plains", "Swamp", "Forest")
        alice.hand(glance)
        alice.casts(glance)
        allPass()
        answer(Answer.Objects(decision<Decision.ChooseObjects>().options))
        playOut("Plains", "Swamp")
        assertEquals(0, permanents(alice, "Spirit Token"))
        assertEquals("Forest", namesIn(Zone.Library, alice).first())
    }

    // CR 400.7, 401.2: nor does moving a library's top card to its bottom
    @Test
    fun shenLuIgnoresACardMovedWithinItsLibrary() = scenario {
        alice.battlefield(shenLu)
        alice.battlefield(orlen, counters = loyal(3))
        bob.library("Plains", "Swamp")
        alice.activates(orlen, ability = 0, target = "bob")
        playOut()
        assertEquals(listOf("Swamp", "Plains"), namesIn(Zone.Library, bob))
        assertEquals(0, permanents(alice, "Spirit Token"))
    }

    // CR 603.2c: one trigger for each library cards are put into, however many cards; a player with none to put triggers nothing
    @Test
    fun shenLuTriggersOnceForEachLibrary() = scenario(players = 3) {
        alice.battlefield(shenLu, "Island")
        alice.hand(reset, "Plains", "Plains")
        bob.hand("Swamp", "Swamp", "Swamp")
        players.forEach { it.library("Forest", "Forest", "Forest") }
        alice.casts(reset)
        playOut()
        assertEquals(4, permanents(alice, "Spirit Token"))
    }

    // CR 111.7, 109.1: a token put into a library isn't a card
    @Test
    fun shenLuIgnoresATokenPutIntoALibrary() = scenario {
        alice.battlefield(shenLu, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Island")
        bob.battlefield(ox)
        bob.library("Swamp")
        alice.hand(likeness, elsewhere)
        alice.casts(likeness, target = ox)
        playOut()
        val copy = state.battlefield.single { state.obj(it)!!.isToken }
        alice.castsWithoutCosts(elsewhere, target = ox, x = 0)
        playOut()
        assertFalse(copy in state.battlefield)
        assertEquals(0, permanents(alice, "Spirit Token"))
    }

    // CR 603.10a: it looks back: Shen Lu put into a library sees itself go
    @Test
    fun shenLuSeesItselfPutIntoALibrary() = scenario {
        alice.battlefield(shenLu, "Plains", "Plains")
        alice.library("Swamp")
        alice.hand(elsewhere)
        alice.casts(elsewhere, target = shenLu, x = 0)
        playOut()
        assertEquals(2, permanents(alice, "Spirit Token"))
    }

    // CR 107.3a, 401.7: beneath X cards, on top with X = 0, on the bottom of a library with fewer than X cards
    @Test
    fun elsewherePutsItBeneathXCards() {
        for ((x, expected) in listOf(0 to listOf(ox, "Plains", "Swamp"), 1 to listOf("Plains", ox, "Swamp"), 2 to listOf("Plains", "Swamp", ox), 4 to listOf("Plains", "Swamp", ox)))
            scenario {
                alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
                bob.battlefield(ox)
                bob.library("Plains", "Swamp")
                alice.hand(elsewhere)
                alice.casts(elsewhere, target = ox, x = x)
                playOut()
                assertEquals(expected, namesIn(Zone.Library, bob), "X = $x")
            }
    }

    // CR 614.11, 121.6b: each card of a draw is replaced for itself; the drawing player gets none
    @Test
    fun snapperMakesATreasureForEachDraw() = scenario(players = 3) {
        alice.battlefield(snapper, "Island")
        bob.library("Plains", "Swamp")
        alice.hand(study)
        alice.casts(study, target = "bob")
        playOut()
        assertTrue(namesIn(Zone.Hand, bob).isEmpty())
        assertEquals(2, permanents(alice, "Treasure Token"))
    }

    // CR 504.1: the first card of the draw step is drawn; your own draws are never replaced
    @Test
    fun snapperLeavesTheDrawStepAndItsController() = scenario {
        alice.battlefield(snapper, "Island")
        alice.library("Forest", "Forest", "Forest")
        bob.library("Plains", "Swamp", "Swamp")
        alice.hand(study)
        alice.casts(study, target = "alice")
        playOut()
        assertEquals(listOf("Forest", "Forest"), namesIn(Zone.Hand, alice))
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(listOf("Plains"), namesIn(Zone.Hand, bob))
        assertEquals(0, permanents(alice, "Treasure Token"))
    }

    // CR 616.1, 614.6: with two of them, the player who would draw chooses which applies, and the draw is gone: one Treasure in all
    @Test
    fun twoSnappersReplaceADrawOnce() = scenario(players = 3) {
        alice.battlefield(snapper, "Island")
        carol.battlefield(snapper)
        bob.library("Plains", "Swamp")
        alice.hand(study)
        alice.casts(study, target = "bob")
        allPass()
        repeat(2) {
            assertEquals(bob.id, decision<Decision.ChooseReplacement>().player)
            answer(Answer.Replacement(it))
        }
        playOut()
        assertEquals(2, permanents(alice, "Treasure Token") + permanents(carol, "Treasure Token"))
        assertEquals(1, permanents(alice, "Treasure Token"))
    }

    // CR 700.2d, 601.2c: a mode chosen twice has a target for each time
    @Test
    fun convergenceReturnsTwoCreaturesAndDraws() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        bob.battlefield(ox, bear)
        alice.library("Plains", "Plains")
        alice.hand(convergence)
        alice.casts(convergence, targets = listOf(ox, bear), modes = listOf(1, 1, 2))
        playOut()
        assertEquals(setOf(ox, bear), namesIn(Zone.Hand, bob).toSet())
        assertEquals(listOf("Plains"), namesIn(Zone.Hand, alice))
    }

    // CR 707.10, 707.10c: the targeted player decides, controls the copy and may aim it anew; asked again with an empty hand
    @Test
    fun chainPassesFromPlayerToPlayer() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(chain, "Plains")
        bob.hand("Island", "Island")
        alice.casts(chain, target = "bob")
        allPass()
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        assertEquals(bob.id, assertIs<Decision.May>(pending).player)
        answer(Answer.YesNo(true))
        assertEquals(bob.id, decision<Decision.Targets>().player)
        answer(Answer.Targets(listOf(target("alice"))))
        assertEquals(bob.id, state.stackItems.getValue(state.stack.last()).controller)
        allPass()
        assertTrue(namesIn(Zone.Hand, alice).isEmpty())
        assertEquals(alice.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        // the target may stay as it is
        answer(Answer.YesNo(false))
        allPass()
        assertEquals(alice.id, decision<Decision.May>().player)
        answer(Answer.YesNo(false))
        assertTrue(state.stack.isEmpty())
    }
}
