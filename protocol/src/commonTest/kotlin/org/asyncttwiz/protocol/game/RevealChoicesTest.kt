package org.asyncttwiz.protocol.game

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STK-241..STK-245 (owner, 2026-12-06, prod report 5HZ5J7: Dread Fugue's only legal card was taken without a word): a choice from among a
 * group of cards shows in a panel ([GameDevice.Reveal.choice]) to its chooser when they weren't asked it (made without asking, the one
 * legal combination, CR 609.3; or answered by Quick) and to every other player who may see the cards, the revealing player too, in the
 * place of their reveal panel, with the answer once it is made. Each panel's OK is that player's own (HIS-153, HIS-154). Bob casts an
 * invented Dread Fugue-like spell at Alice, whose whole hand is dealt from a small deck so the test knows what can be chosen.
 */
class RevealChoicesTest {
    private val inquisition = Cards.invent("Ember Inquisition", "{0}", "Sorcery",
        "Target opponent reveals their hand. You choose a nonland card from it with mana value 2 or less. That player discards that card.")
    private val torment = Cards.invent("Ember Torment", "{0}", "Sorcery",
        "Target opponent reveals their hand. You choose a card from it. That player discards that card, then discards a card at random.")
    /** [inquisition] choosing two cards ("You choose two nonland cards from it …", written in the model: the parser reads no such
     * wording). */
    private val doubleInquisition: String by lazy {
        val base = Cards.definition(inquisition)
        Cards.define("Ember Double Inquisition", base.copy(faces = base.faces.map { face ->
            face.copy(name = "Ember Double Inquisition", abilities = face.abilities.map { ability ->
                val spell = ability as arcanum.api.Ability.Spell
                spell.copy(instructions = spell.instructions.copy(steps = spell.instructions.steps.map { step ->
                    val choice = (step as? arcanum.api.Step.Choose)?.choice as? arcanum.api.Choice.Objects
                    if (choice == null) step else step.copy(choice = choice.copy(min = arcanum.api.Value.Fixed(2), max = arcanum.api.Value.Fixed(2)))
                }))
            })
        }))
    }
    private val wolf = Cards.invent("Gray Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val knight = Cards.invent("Pale Knight", "{1}{W}", "Creature — Human Knight", "", "2/2")
    private val ogre = Cards.invent("Hulking Emberbrute", "{3}{R}{R}", "Creature — Ogre", "", "5/5")

    /** Alice's whole deck [hand] in her hand, Bob's of [spell]s; both playing live, Bob in his main phase. */
    private fun live(spell: String, hand: List<String>): DeviceSim {
        val sim = DeviceSim(EngineGames(3, hand to List(40) { spell }))
        sim.start(sim.bob, handSizes = mapOf(sim.games.alice to hand.size))
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        return sim
    }

    private fun name(model: GameModel, card: CardId): String? =
        model.engine.objects.values.firstOrNull { it.card == card }?.definition?.faces?.first()?.name

    private fun names(model: GameModel, cards: Collection<CardId>) = cards.map { name(model, it) }

    /** Bob casts [spell] at Alice; it resolves as far as it goes. */
    private fun DeviceSim.bobCasts(spell: String) {
        val bobs = device(bob)
        val card = bobs.model.engine.player(bob).hand.first { bobs.model.engine.obj(it)?.definition?.faces?.first()?.name == spell }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, card), follow = { m: GameModel ->
            (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == bob }
                ?.let { Input.Answer(it.id, Answer.Targets(listOf(TargetRef.Player(alice)))) }
        }))
        settle()
    }

    // STK-241, STK-242, STK-243, STK-244, CR 609.3 (prod report 5HZ5J7): of Alice's revealed hand only the Gray Wolf can be chosen: nothing asks
    // Bob, the Wolf is discarded, and both get the choice's panel with the Wolf as the answer: Bob's as its chooser, Alice's in the
    // place of her own hand's reveal; each OK closes only that player's panel, and neither waits for the other's
    @Test
    fun theOnlyLegalCardShowsAsChosenToTheChooserAndTheRevealingPlayer() {
        val sim = live(inquisition, listOf(wolf, ogre, "Forest", "Forest"))
        sim.bobCasts(inquisition)
        val bobs = sim.device(sim.bob)
        val alices = sim.device(sim.alice)
        assertNull(bobs.model.engine.pending?.decision?.takeIf { it is Decision.ChooseObjects }, "nothing asked")
        val his = assertNotNull(bobs.reveal, "Bob's panel")
        val choice = assertNotNull(his.choice, "a choice panel, not a plain reveal")
        assertEquals(sim.bob, choice.chooser)
        assertTrue(choice.forced)
        assertEquals(listOf<String?>(wolf), names(bobs.model, choice.options))
        assertEquals(listOf<String?>(wolf), names(bobs.model, assertNotNull(choice.chosen)))
        assertEquals(setOf<String?>(wolf, ogre, "Forest"), names(bobs.model, his.cards).toSet(), "the whole hand: the Wolf, then the other cards")
        assertEquals(1, bobs.openReveals.size, "one panel: no reveal of the hand before the choice (STK-225)")
        val hers = assertNotNull(alices.reveal, "Alice's panel, though it is her own hand (HIS-155)")
        assertEquals(sim.alice, hers.by, "titled by her reveal")
        assertEquals(listOf<String?>(wolf), names(alices.model, assertNotNull(hers.choice?.chosen)), "Bob's answer shown to her")
        assertEquals(1, alices.openReveals.size)
        assertTrue(bobs.dismissReveal())
        sim.settle()
        assertNotNull(alices.reveal, "Bob's OK closes nothing of Alice's")
        assertTrue(name(alices.model, alices.model.engine.player(sim.alice).graveyard.mapNotNull { (it as? ObjectId.Card)?.card }.first()) == wolf,
            "the Wolf discarded")
        assertTrue(alices.dismissReveal())
        assertNull(alices.reveal)
        assertNull(bobs.reveal, "Alice's OK opens nothing of Bob's")
    }

    // STK-242: nothing in the revealed hand can be chosen: the panel holds every card as another card, its answer empty
    @Test
    fun nothingToChooseShowsEveryCardAsAnotherCard() {
        val sim = live(inquisition, listOf(ogre, "Forest", "Forest"))
        sim.bobCasts(inquisition)
        for (p in listOf(sim.bob, sim.alice)) {
            val panel = assertNotNull(sim.device(p).reveal, "${p.value}'s panel")
            val choice = assertNotNull(panel.choice)
            assertTrue(choice.options.isEmpty() && choice.chosen == emptyList<CardId>() && choice.forced, "$choice")
            assertEquals(setOf<String?>(ogre, "Forest"), names(sim.device(p).model, panel.cards).toSet())
        }
    }

    // STK-244, STK-225: two cards can be chosen: Bob is asked, his choice's own panel the only one of his; Alice's panel shows the cards
    // with no answer until he chooses, then his pick, though his answer waits behind her open panel (HIS-153); after his tap he gets
    // no other panel
    @Test
    fun theRevealingPlayerSeesTheAnswerOnceItIsMade() {
        val sim = live(inquisition, listOf(wolf, knight, ogre, "Forest"))
        sim.bobCasts(inquisition)
        val bobs = sim.device(sim.bob)
        val alices = sim.device(sim.alice)
        val d = assertIs<Decision.ChooseObjects>(bobs.model.engine.pending?.decision, "Bob is asked")
        assertTrue(d.among)
        assertNull(bobs.reveal, "no panel of Bob's before his choice")
        val hers = assertNotNull(alices.reveal)
        val asked = assertNotNull(hers.choice)
        assertNull(asked.chosen, "no answer yet")
        assertEquals(setOf<String?>(wolf, knight), names(alices.model, asked.options).toSet())
        val pick = d.options.first { name(bobs.model, (it as ObjectId.Card).card) == knight }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(d.id, Answer.Objects(listOf(pick)))))
        sim.settle()
        assertNull(bobs.reveal, "his own tap opens no panel of his")
        val answered = assertNotNull(alices.reveal?.choice, "her panel still open")
        assertEquals(listOf<String?>(knight), names(alices.model, assertNotNull(answered.chosen)), "his pick shown to her")
        assertTrue(!answered.quick && !answered.forced)
        assertTrue(alices.dismissReveal())
        sim.settle()
        assertNull(alices.reveal, "his answer's event shows her hand again in no panel: ${alices.openReveals}")
    }

    // STK-242, SYS-208, SYS-063: two of three Gray Wolves alike is one answer, which Bob's Quick gives: his panel opens with the Wolves it
    // chose bordered, and Alice's shows them too
    @Test
    fun aQuickAnswerOpensTheChoosersPanelWithItsPick() {
        val sim = live(doubleInquisition, listOf(wolf, wolf, wolf, "Forest"))
        sim.bobCasts(doubleInquisition)
        val bobs = sim.device(sim.bob)
        assertNull(bobs.model.engine.pending?.decision?.takeIf { it is Decision.ChooseObjects }, "answered by Quick: ${bobs.recentRecord(12).joinToString("\n")}")
        val choice = assertNotNull(bobs.reveal?.choice, "Bob's panel")
        assertTrue(choice.quick && !choice.forced, "$choice")
        assertEquals(listOf<String?>(wolf, wolf), names(bobs.model, assertNotNull(choice.chosen)))
        assertEquals(listOf<String?>(wolf, wolf, wolf), names(bobs.model, choice.options))
        assertEquals(listOf<String?>(wolf, wolf), names(sim.device(sim.alice).model, assertNotNull(sim.device(sim.alice).reveal?.choice?.chosen)))
    }

    // STK-245: "That player discards that card, then discards a card at random": Alice's panel shows Bob's pick and, apart from it, the
    // card picked at random
    @Test
    fun aCardPickedAtRandomShowsApartFromThePick() {
        val sim = live(torment, listOf(wolf, knight, "Forest"))
        sim.bobCasts(torment)
        val bobs = sim.device(sim.bob)
        val alices = sim.device(sim.alice)
        val d = assertIs<Decision.ChooseObjects>(bobs.model.engine.pending?.decision)
        val pick = d.options.first { name(bobs.model, (it as ObjectId.Card).card) == wolf }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(d.id, Answer.Objects(listOf(pick)))))
        sim.settle()
        val hers = assertNotNull(alices.reveal)
        val chosen = assertNotNull(hers.choice?.chosen)
        assertEquals(listOf<String?>(wolf), names(alices.model, chosen))
        assertEquals(1, hers.random.size, "one card at random: ${hers.random}")
        assertTrue(hers.random.single() !in chosen && hers.random.single() in hers.cards)
    }

    // STK-244, HIS-233 (an Etali-like exile from every library, then "You may cast any number of spells from among the nonland cards
    // exiled this way"): Alice's phone opens one panel, the choice's, with the cards exiled from both libraries, instead of a panel per
    // library; Bob, asked, gets only his choice
    @Test
    fun aChoiceAmongCardsExiledFromEveryLibraryIsOnePanel() {
        val sweep = Cards.invent("Rift Sweep", "{0}", "Sorcery", "Each player exiles cards from the top of their library until they " +
            "exile a nonland card. You may cast any number of spells from among the nonland cards exiled this way without paying their mana costs.")
        val sim = DeviceSim(EngineGames(3, (List(20) { "Forest" } + List(20) { wolf }) to (List(20) { "Island" } + List(20) { sweep })))
        sim.reveals = org.asyncttwiz.protocol.AssumeReveals()
        sim.start(sim.bob)
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        sim.bobCasts(sweep)
        val bobs = sim.device(sim.bob)
        val d = assertIs<Decision.ChooseObjects>(bobs.model.engine.pending?.decision, "Bob's choice of spells to cast")
        assertNull(bobs.reveal, "no exile panel of Bob's: his choice shows the cards")
        val panels = sim.device(sim.alice).openReveals
        val hers = assertNotNull(panels.singleOrNull(), "one panel: $panels")
        assertNotNull(hers.choice)
        assertEquals((d.options + d.others).mapNotNull { (it as? ObjectId.Card)?.card }.toSet(), hers.cards.toSet(), "the cards of both libraries")
    }

    // STK-241, SYS-063, CR 609.3: "You may choose a nonland card from it" with one card that can be chosen is two combinations (it, or
    // none): Bob's Quick leaves it to him; Alice, whose hand he looks at, gets the choice's panel in the place of the look's (ZON-127)
    @Test
    fun aMayWithOneLegalCardIsNeverAnsweredByQuick() {
        val peek = Cards.invent("Ember Peek", "{0}", "Sorcery", "Look at target opponent's hand. You may choose a nonland card from it. " +
            "If you do, that player discards that card, then draws a card.")
        val sim = live(peek, listOf(wolf, "Forest", "Forest") + List(5) { "Forest" })
        sim.bobCasts(peek)
        val bobs = sim.device(sim.bob)
        val d = assertIs<Decision.ChooseObjects>(bobs.model.engine.pending?.decision, "Bob is asked: ${bobs.recentRecord(8).joinToString("\n")}")
        assertEquals(0, d.min)
        assertEquals(1, d.options.size)
        assertNull(bobs.reveal, "his choice is his one panel")
        val hers = assertNotNull(sim.device(sim.alice).reveal, "Alice's panel of her hand looked at")
        assertNotNull(hers.choice)
        assertNotNull(hers.looked, "titled by the look")
    }

    // SYS-208, STK-241, STK-242: "choose one" of two identical Gray Wolves (the chooser sees them both in the revealed hand) is one legal
    // combination: Bob's Quick answers it, and his panel opens with the Wolf it took bordered
    @Test
    fun oneOfTwoIdenticalCardsIsOneAnswerQuickGives() {
        val sim = live(inquisition, listOf(wolf, wolf, ogre, "Forest"))
        sim.bobCasts(inquisition)
        val bobs = sim.device(sim.bob)
        assertNull(bobs.model.engine.pending?.decision?.takeIf { it is Decision.ChooseObjects }, "answered by Quick: ${bobs.recentRecord(10).joinToString("\n")}")
        val choice = assertNotNull(bobs.reveal?.choice, "Bob's panel")
        assertTrue(choice.quick, "$choice")
        assertEquals(listOf<String?>(wolf), names(bobs.model, assertNotNull(choice.chosen)))
        assertEquals(listOf<String?>(wolf), names(sim.device(sim.alice).model, assertNotNull(sim.device(sim.alice).reveal?.choice?.chosen)))
    }

    // SYS-208: cards are alike only where the chooser may see them: Alice's two Forests in her hand are alike to her, never to Bob
    @Test
    fun cardsHiddenFromTheChooserAreNeverAlike() {
        val sim = live(inquisition, listOf("Forest", "Forest", wolf))
        val state = sim.device(sim.alice).model.engine
        val forests = state.player(sim.alice).hand.filter { state.obj(it)?.definition?.faces?.first()?.name == "Forest" }
        assertEquals(2, forests.size)
        val hers = WhoActs.alikeFor(state, sim.alice)
        val his = WhoActs.alikeFor(state, sim.bob)
        assertEquals(hers(forests[0]), hers(forests[1]), "alike to Alice, who sees them")
        assertTrue(his(forests[0]) != his(forests[1]), "not alike to Bob, who can't")
    }

    private val raid = Cards.invent("Ember Raid", "{0}", "Sorcery", "Search target opponent's library for a creature card and put that card onto the " +
        "battlefield under your control. Then that player shuffles.")
    private val quarry = Cards.invent("Ember Quarry", "{0}", "Sorcery", "Search your library for a creature card, reveal it, put it into your hand, then shuffle.")

    /** Bob's hand of [spell]s against Alice's deck of [deck]; both playing live, Bob in his main phase, his first [spell] cast (at Alice when it
     * targets) and resolved as far as it goes. */
    private fun searching(spell: String, deck: List<String>): DeviceSim {
        val sim = DeviceSim(EngineGames(3, deck to List(40) { spell }))
        sim.start(sim.bob)
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        sim.bobCasts(spell)
        return sim
    }

    // STK-190, STK-242, STK-243, CR 701.23a (owner, 2026-12-24): Bob searches Alice's library, which holds nothing to find: nothing is asked, but
    // he looked at all of it, so his panel shows it, every card another card and no answer; Alice, who sees none of it, gets no panel
    @Test
    fun aSearchOfTheOtherPlayersLibraryThatFindsNothingShowsItToTheSearcher() {
        val sim = searching(raid, List(40) { "Forest" })
        val bobs = sim.device(sim.bob)
        assertNull(bobs.model.engine.pending?.decision, "nothing asked")
        val panel = assertNotNull(bobs.reveal, "Bob's panel: ${bobs.recentRecord(8).joinToString("\n")}")
        val choice = assertNotNull(panel.choice)
        assertEquals(sim.bob, choice.chooser)
        assertTrue(choice.options.isEmpty() && choice.chosen == emptyList<CardId>() && choice.forced, "$choice")
        assertTrue(choice.text.startsWith("Search target opponent's library for a creature card"), choice.text)
        val library = bobs.model.engine.player(sim.alice).library.map { (it as ObjectId.Card).card }
        assertEquals(library.toSet(), panel.cards.toSet(), "Alice's whole library")
        assertEquals(1, bobs.openReveals.size)
        assertNull(sim.device(sim.alice).reveal, "her library isn't shown to her")
        assertTrue(bobs.dismissReveal())
        assertNull(bobs.reveal)
    }

    // STK-190, STK-225, CR 701.23a: with creatures to find Bob is asked, the library's other cards beside them; that is his one panel
    @Test
    fun aSearchOfTheOtherPlayersLibraryShowsItsOtherCardsBesideTheChoice() {
        val sim = searching(raid, List(20) { "Forest" } + List(20) { wolf })
        val bobs = sim.device(sim.bob)
        val d = assertIs<Decision.ChooseObjects>(bobs.model.engine.pending?.decision, "Bob is asked")
        assertNull(bobs.reveal)
        assertEquals(bobs.model.engine.player(sim.alice).library.toSet(), (d.options + d.others).toSet())
        assertEquals(setOf<String?>("Forest"), names(bobs.model, d.others.map { (it as ObjectId.Card).card }).toSet())
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(d.id, Answer.Objects(listOf(d.options.first())))))
        sim.settle()
        assertNull(bobs.reveal, "his own answer opens no panel of his")
        assertEquals(sim.bob, bobs.model.engine.battlefield.mapNotNull { bobs.model.engine.obj(it) }.single { it.definition.faces.first().name == wolf }.controller)
    }

    // STK-190 (owner, 2026-12-24): Bob's own library with nothing to find opens no panel: he can look at it any time. Passes before the change too
    @Test
    fun aSearchOfTheSearchersOwnLibraryThatFindsNothingOpensNoPanel() {
        val sim = searching(quarry, List(40) { "Forest" })
        assertNull(sim.device(sim.bob).model.engine.pending?.decision, "nothing asked")
        assertNull(sim.device(sim.bob).reveal)
        assertNull(sim.device(sim.alice).reveal)
    }

    /** Bob's Ember Gleaning ("Mill four cards. You may put a creature card from among them into your hand.") resolved up to his choice
     * with a Gray Wolf to choose, on the first seed that mills one; Alice live with her panel of the choice open. */
    private fun gleaningUpToHisChoice(): Pair<DeviceSim, Decision.ChooseObjects> {
        val gleaning = Cards.invent("Ember Gleaning", "{0}", "Sorcery", "Mill four cards. You may put a creature card from among them into your hand.")
        for (seed in 1L..60L) {
            val sim = DeviceSim(EngineGames(seed, List(40) { "Forest" } to (List(14) { gleaning } + List(13) { wolf } + List(13) { "Island" })))
            sim.start(sim.bob)
            sim.keepWhileAway(sim.bob)
            sim.device(sim.alice).play()
            sim.settle()
            val bobs = sim.device(sim.bob)
            if (bobs.model.engine.player(sim.bob).hand.none { bobs.model.engine.obj(it)?.definition?.faces?.first()?.name == gleaning }) continue
            sim.bobCasts(gleaning)
            val d = bobs.model.engine.pending?.decision as? Decision.ChooseObjects ?: continue
            if (d.options.isEmpty()) continue
            return sim to d
        }
        error("no seed mills a Wolf")
    }

    // STK-244, HIS-114: Alice saw Bob's answer in her choice panel of his mill before her OK: the Wolf leaving his graveyard for his hand
    // opens no panel of its own
    @Test
    fun aPileMoveShownAsTheAnswerOpensNoPanel() {
        val (sim, d) = gleaningUpToHisChoice()
        val alices = sim.device(sim.alice)
        assertNotNull(alices.reveal?.choice, "her panel of his choice among the milled cards")
        assertIs<GameDevice.Acted.Sent>(sim.device(sim.bob).act(Input.Answer(d.id, Answer.Objects(listOf(d.options.first())))))
        sim.settle()
        assertNotNull(alices.reveal?.choice?.chosen, "his answer in her panel")
        assertTrue(alices.dismissReveal())
        sim.settle()
        assertNull(alices.reveal, "no pile move panel after it: ${alices.openReveals}")
    }

    // HIS-114, STK-244: Alice dismissed her panel before Bob answered: the Wolf leaving his graveyard for his hand, the answer she never
    // saw, still opens its pile move panel, with that card alone (no duplicate: her choice panel showed no answer)
    @Test
    fun aPileMoveNotSeenAsTheAnswerStillOpensItsPanel() {
        val (sim, d) = gleaningUpToHisChoice()
        val alices = sim.device(sim.alice)
        assertNotNull(alices.reveal?.choice)
        assertTrue(alices.dismissReveal())
        sim.settle()
        assertIs<GameDevice.Acted.Sent>(sim.device(sim.bob).act(Input.Answer(d.id, Answer.Objects(listOf(d.options.first())))))
        sim.settle()
        val moved = assertNotNull(alices.reveal, "the pile move panel")
        assertNotNull(moved.left)
        assertEquals(listOf((d.options.first() as ObjectId.Card).card), moved.cards)
    }
}
