package arcanum.engine.sets.m21

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.libraries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Chunk 3b of M21: a phase-out its creatures can't phase in from, a delayed attack trigger making attacking tokens, a discard with a life
 * loss for opponents who can't, a life loss counted in the target's graveyard, a prevention for one creature type and a look whose
 * "cast from anywhere other than your hand" a copy doesn't meet. */
class M21Chunk03bEffectsScenariosTest {
    private val tovan = Cards.invent("Tovan, Timeless Drifter", "{4}{U}{U}", "Legendary Planeswalker — Teferi", """
        [+1]: Draw a card.
        [−3]: Put target creature on top of its owner's library.
        [−8]: Each creature target opponent controls phases out. Until the end of your next turn, they can't phase in. (Treat them and anything attached to them as though they don't exist.)
    """, loyalty = "4")
    private val bastian = Cards.invent("Bastian Kell", "{1}{W}{W}", "Legendary Planeswalker — Basri", """
        [+1]: Put a +1/+1 counter on up to one target creature. It gains indestructible until end of turn.
        [−2]: Whenever one or more nontoken creatures attack this turn, create that many 1/1 white Soldier creature tokens that are tapped and attacking.
        [−6]: You get an emblem with "At the beginning of combat on your turn, create a 1/1 white Soldier creature token, then put a +1/+1 counter on each creature you control."
    """, loyalty = "3")
    private val waker = Cards.invent("Veyra, Waker of Bones", "{2}{B}{B}", "Legendary Planeswalker — Liliana", """
        [+1]: Each player discards a card. Each opponent who can't loses 3 life.
        [−3]: Target creature gets -X/-X until end of turn, where X is the number of cards in your graveyard.
        [−7]: You get an emblem with "At the beginning of combat on your turn, put target creature card from a graveyard onto the battlefield under your control. It gains haste."
    """, loyalty = "4")
    private val adept = Cards.invent("Veyra, Death Adept", "{4}{B}{B}", "Legendary Planeswalker — Liliana", """
        [+1]: Return up to one target creature card from your graveyard to your hand.
        [−3]: Destroy target creature. Its controller loses 2 life.
        [−7]: Target opponent loses 2 life for each creature card in their graveyard.
    """, loyalty = "4")
    private val marshal = Cards.invent("Pack Marshal", "{1}{W}", "Creature — Dog", """
        Other Dogs you control get +1/+1.
        Whenever this creature attacks, prevent all combat damage that would be dealt this turn to Dogs you control.
    """, "2/2")
    private val glimpse = Cards.invent("Glimpse the Verity", "{1}{U}", "Sorcery",
        "Look at the top three cards of your library. Put one of those cards into your hand and the rest on the bottom of your library in any order. " +
            "If this spell was cast from anywhere other than your hand, put each of those cards into your hand instead.")

    private val echo = Cards.invent("Echoing Insight", "{U}{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val mantle = Cards.invent("Drifter's Mantle", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
    """)
    private val pup = Cards.invent("Brindle Pup", "{1}{W}", "Creature — Dog", "", "2/2")
    private val ghoul = Cards.invent("Gravecall Ghoul", "{3}{B}", "Creature — Zombie", "", "4/4")
    private val shambler = Cards.invent("Duskmire Shambler", "{2}{B}", "Creature — Zombie", "", "2/2")
    private val lurker = Cards.invent("Duskmire Lurker", "{1}{B}", "Creature — Horror", "", "1/1")

    // CR 702.26b (phased out: treated as though it doesn't exist), 702.26a (phasing in during its controller's untap step), 611.2b ("until
    // the end of your next turn": the next turn of the ability's controller), 608.2h (the creatures the target opponent controls as it resolves)
    @Test
    fun tovanKeepsTheOpponentsCreaturesOutUntilAfterYourNextTurn() = scenario(players = 3) {
        alice.battlefield(tovan, counters = listOf(CounterKind.Loyalty to 8))
        bob.battlefield(ghoul, shambler)
        carol.battlefield(lurker)
        libraries()
        carol.library("Island", "Island", "Island")
        alice.activates(tovan, ability = 2, target = "bob")
        allPass()
        assertTrue(state.obj(card(ghoul))!!.phasedOut)
        assertTrue(state.obj(card(shambler))!!.phasedOut)
        assertFalse(state.obj(card(lurker))!!.phasedOut)
        // Bob's next untap step: they can't phase in
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertTrue(state.obj(card(ghoul))!!.phasedOut)
        assertTrue(state.obj(card(shambler))!!.phasedOut)
        // Alice's next turn ends; in Bob's untap step after it they phase in as usual
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        // Carol, with a library, is still in the game: the turns go round all three players
        assertFalse(state.player(carol.id).lost)
        assertFalse(state.obj(card(ghoul))!!.phasedOut)
        assertFalse(state.obj(card(shambler))!!.phasedOut)
    }

    // CR 702.26g: an Aura attached to a creature that phases out phases out with it (indirectly) and phases in with it, still attached
    @Test
    fun tovanTakesTheAuraOutWithItsCreature() = scenario(players = 3) {
        alice.battlefield(tovan, counters = listOf(CounterKind.Loyalty to 8))
        bob.battlefield(ghoul, mantle)
        attach(mantle, ghoul)
        libraries()
        carol.library("Island", "Island", "Island")
        alice.activates(tovan, ability = 2, target = "bob")
        allPass()
        assertTrue(state.obj(card(ghoul))!!.phasedOut)
        assertTrue(state.obj(card(mantle))!!.phasedOut)
        expect { bob.battlefield has mantle }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        // Carol, with a library, is still in the game: the turns go round all three players
        assertFalse(state.player(carol.id).lost)
        assertFalse(state.obj(card(ghoul))!!.phasedOut)
        assertFalse(state.obj(card(mantle))!!.phasedOut)
        expect {
            ghoul.power shouldBe 5
            mantle.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.7c (a delayed trigger for the rest of the turn, each time), 508.4 (tokens put onto the battlefield attacking), 603.2c (one or
    // more attack: once for the declaration, "that many" the creatures declared)
    @Test
    fun bastianMakesAnAttackingSoldierForEachNontokenAttacker() = scenario {
        alice.battlefield(bastian, ghoul, shambler, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(bastian, ability = 1)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ghoul, shambler)
        resolveAll()
        assertEquals(2, alice.battlefield.names.count { it == "Soldier Token" })
        val attackers = state.combat?.attackers.orEmpty()
        assertEquals(4, attackers.size)
        attackers.forEach { assertTrue(state.obj(it.id)!!.tapped) }
    }

    // CR 701.9b (a player with an empty hand can't discard), 608.2e (each player discards, then each opponent who couldn't loses life): you
    // don't lose life for your own empty hand
    @Test
    fun veyraWakerMakesOpponentsWithEmptyHandsLoseLife() = scenario(players = 3) {
        alice.battlefield(waker, counters = listOf(CounterKind.Loyalty to 4))
        carol.hand(lurker)
        alice.activates(waker, ability = 0)
        allPass()
        expect {
            carol.graveyard has lurker
            alice.life shouldBe 20
            bob.life shouldBe 17
            carol.life shouldBe 20
        }
    }

    // CR 115.1, 404.2: only the creature cards in the target opponent's own graveyard count
    @Test
    fun veyraAdeptCountsCreatureCardsInTheTargetsGraveyard() = scenario(players = 3) {
        alice.battlefield(adept, counters = listOf(CounterKind.Loyalty to 7))
        alice.graveyard(pup)
        bob.graveyard(ghoul, shambler, "Swamp")
        carol.graveyard(lurker)
        alice.activates(adept, ability = 2, target = "bob")
        allPass()
        expect {
            bob.life shouldBe 16
            carol.life shouldBe 20
        }
    }

    // CR 615.1 (prevention of combat damage dealt to Dogs you control this turn), 510.2: the Dog still deals its damage
    @Test
    fun packMarshalPreventsCombatDamageToYourDogs() = scenario {
        alice.battlefield(marshal, pup)
        bob.battlefield(ghoul)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(marshal, pup)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ghoul to pup)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            pup.zone shouldBe Zone.Battlefield
            card(pup).view.obj?.damage shouldBe 0
            card(ghoul).view.obj?.damage shouldBe 3
            bob.life shouldBe 18
        }
    }

    // CR 707.10: a copy of a spell isn't cast, so it wasn't cast from anywhere other than your hand: the copy puts one card into your hand
    @Test
    fun glimpseCopiedPutsOnlyOneCardIntoYourHand() = scenario {
        alice.hand(glimpse, echo)
        alice.library("Island", "Plains", "Swamp", "Mountain", "Forest", "Island")
        alice.castsWithoutCosts(glimpse)
        alice.castsWithoutCosts(echo, target = glimpse)
        while (state.stack.isNotEmpty()) {
            when (val d = pending) {
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(maxOf(1, d.min))))
                null -> allPass()
                else -> answer(Answer.YesNo(false))
            }
        }
        assertEquals(2, alice.hand.size)
    }
}
