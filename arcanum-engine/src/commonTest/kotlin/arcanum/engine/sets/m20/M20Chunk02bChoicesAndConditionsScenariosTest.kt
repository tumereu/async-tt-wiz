package arcanum.engine.sets.m20

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** M20 chunk 02b, played: a revealed card with the chosen name, "if you return four or more ... this way", legendary cards playable from the
 * graveyard for a turn, "the color or colors of your choice", two target players searching, and a returned attacker sacrificed at end step. */
class M20Chunk02bChoicesAndConditionsScenariosTest {
    private val strongbox = Cards.invent("Seer's Strongbox", "{4}", "Artifact",
        "{1}, {T}: Choose a card name, then reveal the top card of your library. If that card has the chosen name, sacrifice this artifact and " +
            "draw three cards. Activate only as a sorcery.")
    private val deluge = Cards.invent("Deluge of Recall", "{4}{U}{U}", "Sorcery",
        "Return all nonland permanents to their owners' hands. If you return four or more nontoken permanents you control this way, you may " +
            "put a permanent card from your hand onto the battlefield.")
    private val kessa = Cards.invent("Kessa, the Veiled Hand", "{W}{B}{G}", "Legendary Creature — Elf Advisor", """
        Legendary spells you cast cost {1} less to cast.
        Exile two legendary cards from your graveyard: Until end of turn, each legendary card in your graveyard gains "You may play this card from your graveyard."
    """, "3/4")
    private val rattlehusk = Cards.invent("Rattlehusk", "{3}", "Artifact Creature — Scarecrow", """
        {T}: Add one mana of any color.
        {T}: Target creature becomes the color or colors of your choice until end of turn.
    """, "2/2")
    private val parity = Cards.invent("Plotting Parity", "{B}", "Sorcery",
        "Choose two target players. Each of them searches their library for a card, then shuffles and puts that card on top.")
    private val rouser = Cards.invent("Stormkin Rouser", "{1}{R}", "Creature — Elemental Shaman", """
        Haste
        Whenever this creature attacks, choose target Elemental creature card in your graveyard with toughness less than this creature's toughness. Return that card to the battlefield tapped and attacking. Sacrifice it at the beginning of the next end step.
    """, "1/2")

    private val sovereign = Cards.invent("Gilded Sovereign", "{1}{W}", "Legendary Creature — Human Noble", "", "2/2")
    private val vanguard = Cards.invent("Opal Vanguard", "{W}", "Legendary Creature — Human Soldier", "", "1/1")
    private val crown = Cards.invent("Crown of the Wraith Queen", "{2}", "Legendary Artifact", "")
    private val citadel = Cards.invent("Sunspire Citadel", null, "Legendary Land", "{T}: Add {W}.")
    private val scout = Cards.invent("Kelpie Scout", "{U}", "Creature — Merfolk Scout", "", "1/1")
    private val elk = Cards.invent("Tidecall Elk", "{1}{G}", "Creature — Elk", "", "2/2")
    private val wisp = Cards.invent("Ember Wisp", "{R}", "Creature — Elemental", "", "1/1")
    private val colossus = Cards.invent("Blazing Colossus Spirit", "{3}{R}", "Creature — Elemental", "", "3/3")

    // CR 201.2, 701.20a: the top card has the chosen name: the artifact is sacrificed and three cards are drawn
    @Test
    fun strongboxDrawsThreeWhenTheRevealedCardHasTheChosenName() = scenario {
        alice.battlefield(strongbox, "Plains")
        alice.library("Island", "Forest", "Swamp", "Mountain")
        alice.activates(strongbox)
        allPass()
        answer(Answer.CardName("Island"))
        expect {
            alice.graveyard has strongbox
            alice.hand.size shouldBe 3
            alice.hand has "Island"
        }
    }

    // CR 201.2: another name: nothing happens, the revealed card stays on top
    @Test
    fun strongboxDoesNothingWhenTheNameDiffers() = scenario {
        alice.battlefield(strongbox, "Plains")
        alice.library("Island", "Forest", "Swamp", "Mountain")
        alice.activates(strongbox)
        allPass()
        answer(Answer.CardName("Forest"))
        expect {
            card(strongbox).zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 0
            alice.library.names.first() shouldBe "Island"
        }
    }

    // CR 602.5d: only as a sorcery: not on an opponent's turn
    @Test
    fun strongboxCantBeActivatedOnAnOpponentsTurn() = scenario {
        turn(2, active = bob, priority = alice)
        alice.battlefield(strongbox, "Plains")
        alice.library("Island")
        assertFailsWith<IllegalArgumentException> { alice.activates(strongbox) }
    }

    // CR 608.2h: four nontoken permanents of hers returned: she may put a permanent card from her hand onto the battlefield
    @Test
    fun delugeWithFourOfYourPermanentsReturnedLetsYouPutOneBack() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", scout, scout, scout, scout)
        bob.battlefield(elk)
        carol.battlefield(wisp)
        alice.hand(deluge)
        alice.casts(deluge)
        allPass()
        playOut(scout)
        expect {
            alice.battlefield.names.count { it == scout } shouldBe 1
            alice.hand.size shouldBe 3
            bob.hand has elk
            carol.hand has wisp
        }
    }

    // CR 608.2h: other players' returned permanents don't count as hers: three of hers, so nothing more happens
    @Test
    fun delugeCountsOnlyThePermanentsYouControlled() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", scout, scout, scout)
        bob.battlefield(elk, elk)
        carol.battlefield(wisp)
        alice.hand(deluge)
        alice.casts(deluge)
        allPass()
        assertNull(pending)
        expect {
            alice.battlefield lacks scout
            alice.hand.size shouldBe 3
            bob.hand.size shouldBe 2
        }
    }

    // CR 611.2c, 113.6f, 305.1: the legendary cards in her graveyard can be cast and played from there this turn; a nonlegendary card can't
    @Test
    fun kessaLetsLegendaryCardsBePlayedFromTheGraveyard() = scenario {
        alice.battlefield(kessa, "Plains")
        alice.graveyard(crown, vanguard, sovereign, citadel, scout)
        alice.activates(kessa, choosing = listOf(crown, vanguard))
        allPass()
        alice.plays(citadel)
        alice.casts(sovereign)
        allPass()
        expect {
            card(citadel).zone shouldBe Zone.Battlefield
            card(sovereign).zone shouldBe Zone.Battlefield
            card(crown).zone shouldBe Zone.Exile
            card(vanguard).zone shouldBe Zone.Exile
        }
        assertFailsWith<IllegalArgumentException> { alice.casts(scout) }
    }

    // CR 105.1, 105.3, 613.1e: two colours chosen: the creature is exactly those colours until end of turn; (owner, 2026-12-23) the
    // colours are chosen at once, one to all five
    @Test
    fun rattlehuskMakesTheTargetTheChosenColors() = scenario {
        alice.battlefield(rattlehusk, scout)
        alice.activates(rattlehusk, ability = 1, target = scout)
        allPass()
        val asked = decision<Decision.ChooseColors>()
        assertEquals(Color.all, asked.among)
        assertEquals(1 to 5, asked.min to asked.max)
        answer(Answer.Colors(listOf(Color.Red, Color.Green)))
        expect { card(scout).colors.toSet() shouldBe setOf(Color.Red, Color.Green) }
    }

    // CR 105.1: one colour is also a choice, none isn't
    @Test
    fun rattlehuskCanMakeTheTargetOneColor() = scenario {
        alice.battlefield(rattlehusk, scout)
        alice.activates(rattlehusk, ability = 1, target = scout)
        allPass()
        kotlin.test.assertFailsWith<IllegalArgumentException>("no colour") { answer(Answer.Colors(emptyList())) }
        answer(Answer.Colors(listOf(Color.Black)))
        expect { card(scout).colors shouldBe listOf(Color.Black) }
    }

    // CR 115.3, 701.23, 701.24, 401.1, 101.4: with three players, the two targets each search their own library and put the card on top; the
    // caster, not a target, doesn't
    @Test
    fun parityHasEachTargetPlayerPutACardOnTop() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(parity)
        alice.library("Island", "Plains")
        bob.library("Island", "Forest", "Mountain")
        carol.library("Plains", "Swamp", "Forest")
        alice.casts(parity, targets = listOf("bob", "carol"))
        allPass()
        repeat(2) {
            val d = decision<Decision.ChooseObjects>()
            if (d.player == bob.id) bob.chooses("Mountain") else carol.chooses("Forest")
        }
        playOut()
        expect {
            bob.library.names.first() shouldBe "Mountain"
            carol.library.names.first() shouldBe "Forest"
            alice.library.names.first() shouldBe "Island"
        }
    }

    // CR 508.4, 608.2h, 603.7: the Elemental with toughness less than the rouser's returns tapped and attacking and deals damage; it's
    // sacrificed at the next end step; the 3/3 Elemental isn't a legal target
    @Test
    fun rouserReturnsASmallerElementalAttackingAndSacrificesItAtEndStep() = scenario {
        alice.battlefield(rouser)
        alice.graveyard(colossus, wisp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rouser)
        playOut(colossus, wisp)
        expect {
            card(wisp).zone shouldBe Zone.Battlefield
            card(wisp).tapped shouldBe true
            card(colossus).zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
        advanceTo(TurnStep.End)
        playOut()
        expect { card(wisp).zone shouldBe Zone.Graveyard }
    }
}
