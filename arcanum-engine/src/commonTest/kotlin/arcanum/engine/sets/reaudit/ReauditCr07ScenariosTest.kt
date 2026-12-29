package arcanum.engine.sets.reaudit

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Re-audit CR fixes, batch 07 (push 2026-12-22), played: replacement and prevention effects (CR 614–616): a shield hit by two sources at
 * once (CR 615.7), entering judged as the permanent will exist (CR 614.12), tokens entering (CR 614.1c, 614.12), an event that can't happen
 * (CR 614.17c), damage that can't be prevented (CR 615.12, 615.13), redirected damage (CR 614.5), a draw from an empty library (CR 614.11),
 * objects entering at the same time (CR 614.13a, b) and descending (CR 700.11). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr07ScenariosTest {
    private val bear = Cards.invent("Moss Bear C07", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hill Ogre C07", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val titan = Cards.invent("Hill Titan C07", "{5}{G}{G}", "Creature — Giant", "", "7/7")
    private val quickRemedy = Cards.invent("Quick Remedy C07", "{U}", "Instant", "Draw a card.", null)
    private val sparkLash = Cards.invent("Spark Lash C07", "{R}", "Instant", "Spark Lash C07 deals 3 damage to target creature.", null)
    private val ashveinBrute = Cards.invent("Ashvein Brute C07", "{1}{R}", "Creature — Ogre", """
        As this creature enters, you may pay 2 life. If you don't, it enters tapped.
    """, "3/3")
    private val secondDawn = Cards.invent("Second Dawn C07", "{1}{W}", "Sorcery", "Return target creature card from your graveyard to the battlefield.", null)
    private val graveTheft = Cards.invent("Grave Theft C07", "{2}{B}{B}", "Sorcery",
        "Put target creature card from a graveyard onto the battlefield under your control.", null)

    /** Passes priority and declares no blocks until combat damage is dealt or a decision is open. */
    private fun Scenario.toCombatDamage() {
        var guard = 40
        while (pending == null && state.turn.step != TurnStep.CombatDamage && guard-- > 0) {
            if (state.priority.holder == null) declareNone() else passPriority()
        }
    }

    /** Passes priority until Alice holds it (3 players: Bob, then Carol pass). */
    private fun Scenario.untilAlice() {
        var guard = 6
        while (state.priority.holder != alice.id && guard-- > 0) passPriority()
        assertEquals(alice.id, state.priority.holder, "Alice gets priority")
    }

    // ---- 1. A shield hit by two sources at once

    private val guardedMoment = Cards.invent("Guarded Moment C07", "{W}", "Instant", "Prevent the next 2 damage that would be dealt to you this turn.", null)
    private val leechfang = Cards.invent("Leechfang C07", "{1}{B}", "Creature — Bat", """
        Lifelink
        Whenever this creature deals combat damage to a player, draw a card.
    """, "2/2")

    // CR 615.7: Alice's shield, hit by two attackers' damage at once, prevents the damage she chooses: Leechfang's, so Bob gains no life and
    // draws no card, and she takes the Bear's 2
    @Test
    fun aShieldHitByTwoSourcesAtOncePreventsTheDamageItsPlayerChooses() = scenario(players = 3) {
        alice.hand(guardedMoment)
        bob.battlefield(bear, leechfang)
        bob.library("Island")
        turn(2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bear, leechfang, defender = "alice")
        untilAlice()
        alice.castsWithoutCosts(guardedMoment)
        playOut()
        toCombatDamage()
        val choice = pending as? Decision.Divide ?: fail("Alice chooses which damage the shield prevents: $pending")
        assertEquals(alice.id, choice.player)
        assertEquals(setOf<TargetRef>(TargetRef.Object(card(bear)), TargetRef.Object(card(leechfang))), choice.among.toSet())
        alice.answers(Answer.Division(listOf(Share(TargetRef.Object(card(leechfang)), choice.amount))))
        playOut()
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 20
            bob.hand.size shouldBe 0
        }
    }

    // CR 615.7: a shield that covers all the damage asks nothing
    @Test
    fun aShieldThatCoversAllTheDamageAsksNothing() = scenario(players = 3) {
        alice.hand(guardedMoment)
        bob.battlefield(bear)
        turn(2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bear, defender = "alice")
        untilAlice()
        alice.castsWithoutCosts(guardedMoment)
        playOut()
        toCombatDamage()
        assertNull(pending)
        expect { alice.life shouldBe 20 }
    }

    // ---- 2, 3. Entering judged as the permanent it will be

    private val edict = Cards.invent("Gatewarden's Edict C07", "{1}{W}", "Enchantment", "Artifacts and creatures your opponents control enter tapped.", null)
    private val veiledArrival = Cards.invent("Veiled Arrival C07", "{1}{U}", "Sorcery", "Manifest the top card of your library.", null)

    // CR 614.12, 701.40a: Bob's manifested instant card enters as a face-down 2/2 creature he controls, so Alice's "creatures your opponents
    // control enter tapped" applies to it
    @Test
    fun aManifestedInstantCardIsJudgedAsTheCreatureItEntersAs() = scenario(players = 3) {
        alice.battlefield(edict)
        bob.hand(veiledArrival)
        bob.library(quickRemedy)
        turn(2, active = bob)
        bob.castsWithoutCosts(veiledArrival)
        playOut()
        val manifested = state.battlefield.singleOrNull { state.objOrThrow(it).faceDown } ?: fail("a face-down creature: ${state.battlefield}")
        assertTrue(state.objOrThrow(manifested).tapped, "the face-down 2/2 enters tapped")
    }

    // CR 614.12, 110.2: put onto the battlefield under Alice's control, Bob's creature card enters as her creature, which her Edict doesn't
    // tap
    @Test
    fun anOpponentsCreatureCardEnteringUnderYourControlIsJudgedAsYours() = scenario(players = 3) {
        alice.battlefield(edict)
        alice.hand(graveTheft)
        bob.graveyard(bear)
        alice.castsWithoutCosts(graveTheft, target = bear)
        playOut()
        expect {
            bear.controller shouldBe alice.id
            bear.tapped shouldBe false
        }
    }

    // CR 614.12, 110.2: and Alice's creature card put onto the battlefield under Bob's control enters as his, which her Edict taps
    @Test
    fun yourCreatureCardEnteringUnderAnOpponentsControlIsJudgedAsTheirs() = scenario(players = 3) {
        alice.battlefield(edict)
        alice.graveyard(ogre)
        bob.hand(graveTheft)
        turn(2, active = bob)
        bob.castsWithoutCosts(graveTheft, target = ogre)
        playOut()
        expect {
            ogre.controller shouldBe bob.id
            ogre.tapped shouldBe true
        }
    }

    // CR 614.12, 109.5 (already right since CR fixes 03): the "you" of Bob's creature card's own "As this creature enters, you may pay 2 life"
    // is Alice, under whose control it enters: she is asked and pays
    @Test
    fun anEnteringCardsOwnPaymentIsMadeByThePlayerItEntersUnder() = scenario(players = 3) {
        alice.hand(graveTheft)
        bob.graveyard(ashveinBrute)
        alice.castsWithoutCosts(graveTheft, target = ashveinBrute)
        var guard = 10
        while (pending == null && state.stack.isNotEmpty() && guard-- > 0) if (state.priority.holder == null) resolve() else allPass()
        val may = pending as? Decision.May ?: fail("the payment is offered: $pending")
        assertEquals(alice.id, may.player)
        alice.answers(Answer.YesNo(true))
        playOut()
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 20
            ashveinBrute.controller shouldBe alice.id
            ashveinBrute.tapped shouldBe false
        }
    }

    // ---- 4. Tokens entering

    private val thicketMimic = Cards.invent("Thicket Mimic C07", "{3}{G}{G}", "Creature — Spirit", "Creatures you control enter as a copy of this creature.", "6/6")
    private val musterCall = Cards.invent("Muster Call C07", "{2}{W}", "Sorcery", "Create two 1/1 white Soldier creature tokens.", null)

    // CR 614.1c, 614.12, 616.1c, 111.10: created tokens enter the battlefield, so "Creatures you control enter as a copy of this creature"
    // makes Alice's two Soldier tokens copies of Thicket Mimic
    @Test
    fun createdTokensEnterAsCopies() = scenario(players = 3) {
        alice.battlefield(thicketMimic)
        alice.hand(musterCall)
        alice.castsWithoutCosts(musterCall)
        playOut(thicketMimic, thicketMimic)
        val tokens = state.battlefield.filter { state.objOrThrow(it).token }
        assertEquals(2, tokens.size)
        tokens.forEach { t ->
            val c = view()[t]?.characteristics ?: fail("token $t")
            assertEquals(thicketMimic, c.name)
            assertEquals(6, c.power)
            assertEquals(6, c.toughness)
        }
    }

    // ---- 5. An event that can't happen

    private val jailer = Cards.invent("Jailer of Souls C07", "{2}", "Artifact Creature — Phyrexian Golem", "Permanent cards in graveyards can't enter the battlefield.", "2/1")
    private val gateWarden = Cards.invent("Gate Warden Priest C07", "{1}{W}", "Creature — Human Cleric", """
        Flash
        If a nontoken creature would enter and it wasn't cast, exile it instead.
    """, "2/2")

    // CR 614.17c, 614.12a: Ashvein Brute can't enter from the graveyard, so its "as enters" payment isn't offered and nothing is paid
    @Test
    fun aCardThatCantEnterMakesNoAsEntersChoice() = scenario(players = 3) {
        bob.battlefield(jailer)
        alice.hand(secondDawn)
        alice.graveyard(ashveinBrute)
        alice.castsWithoutCosts(secondDawn, target = ashveinBrute)
        playOut(may = true)
        expect {
            alice.life shouldBe 20
            alice.graveyard has ashveinBrute
        }
    }

    // CR 614.17c: the move that can't happen isn't replaced by "exile it instead" either: the card stays in the graveyard
    @Test
    fun aCardThatCantEnterIsNotExiledInstead() = scenario(players = 3) {
        bob.battlefield(jailer, gateWarden)
        alice.hand(secondDawn)
        alice.graveyard(bear)
        alice.castsWithoutCosts(secondDawn, target = bear)
        playOut()
        expect {
            alice.graveyard has bear
            alice.exile lacks bear
        }
    }

    // ---- 6. A prevention effect and damage that can't be prevented

    private val turnaboutWard = Cards.invent("Turnabout Ward C07", "{1}{R}{W}", "Instant",
        "The next time a source of your choice would deal damage to you this turn, prevent that damage. When damage is prevented this way, " +
            "Turnabout Ward C07 deals that much damage to that source's controller and you draw that many cards.", null)
    private val searingBlast = Cards.invent("Searing Blast C07", "{3}{R}", "Instant", "Damage can't be prevented this turn. Searing Blast C07 deals 4 damage to any target.", null)

    // CR 615.12, 615.13, 615.8: the damage can't be prevented, so Turnabout Ward prevents none: its "when damage is prevented this way"
    // doesn't trigger (Bob takes nothing, Alice draws nothing), and the effect isn't used up
    @Test
    fun unpreventableDamageTriggersNoWhenPreventedAbility() = scenario(players = 3) {
        alice.hand(turnaboutWard)
        alice.library("Island", "Island", "Island", "Island")
        bob.hand(searingBlast)
        turn(2, active = bob)
        bob.castsWithoutCosts(searingBlast, target = "alice")
        untilAlice()
        alice.castsWithoutCosts(turnaboutWard)
        playOut(searingBlast)
        playOut()
        expect {
            alice.life shouldBe 16
            bob.life shouldBe 20
            alice.hand.size shouldBe 0
        }
        assertTrue(state.effects.values.any { e -> e.mechanics.any { it is arcanum.api.Mechanic.Prevention } }, "the prevention effect is still waiting")
    }

    // ---- 7. Redirected damage

    private val amplifier = Cards.invent("Fire Amplifier C07", "{2}{R}{R}", "Enchantment",
        "If a source you control would deal damage to a permanent or player, it deals double that damage instead.", null)
    private val feint = Cards.invent("Deflecting Feint C07", "{W}", "Instant",
        "The next 1 damage that would be dealt to target creature this turn is dealt to another target creature instead.", null)

    // CR 614.5, 614.9, 616.1: Bob applies Alice's doubling first (6 damage), then his redirection (5 to his Titan, 1 to Alice's Bear): the
    // doubling already applied to the event, so the 1 redirected isn't doubled again and the Bear survives
    @Test
    fun redirectedDamageIsNotDoubledAgain() = scenario(players = 3) {
        alice.battlefield(amplifier, bear)
        alice.hand(sparkLash)
        bob.battlefield(titan)
        bob.hand(feint)
        turn(2, active = bob)
        bob.castsWithoutCosts(feint, targets = listOf(titan, bear))
        playOut()
        untilAlice()
        alice.castsWithoutCosts(sparkLash, target = titan)
        playOut()
        val order = pending as? Decision.ChooseReplacement ?: fail("Bob orders the replacements: $pending")
        assertEquals(bob.id, order.player)
        bob.answers(Answer.Replacement(order.options.first { it.source == card(amplifier) }.index))
        playOut()
        expect {
            titan.view.obj?.damage shouldBe 5
            bear.view.obj?.damage shouldBe 1
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // ---- 9. A draw from an empty library

    private val cyclone = Cards.invent("Whirling Cyclone C07", "{3}{U}{R}", "Enchantment",
        "If a cycling ability of another nonland card would cause you to draw a card, instead exile cards from the top of your library until you " +
            "exile a card that shares a card type with the cycled card. You may cast that card without paying its mana cost. Then put the exiled " +
            "cards that weren't cast this way on the bottom of your library in a random order.", null)

    // CR 614.11, 121.4, 704.5b: the draw step's draw from Alice's empty library isn't caused by a cycling ability, so the Cyclone doesn't
    // replace it: she drew from an empty library and loses
    @Test
    fun aDrawReplacementOnlyForCyclingDoesntReplaceTheDrawStepsDraw() = scenario(players = 3) {
        alice.battlefield(cyclone)
        turn(4, active = alice, step = TurnStep.Upkeep)
        advanceTo(TurnStep.Draw)
        playOut()
        assertTrue(state.player(alice.id).lost, "Alice drew from an empty library")
    }

    // ---- 10, 11. Objects entering at the same time

    private val husk = Cards.invent("Gravecaller Husk C07", "{3}{B}", "Creature — Zombie", "Imprint — As this creature enters, exile a creature card from a graveyard.", "3/3")
    private val massDawn = Cards.invent("Mass Dawn C07", "{4}{W}{W}", "Sorcery", "Return all creature cards from your graveyard to the battlefield.", null)

    // CR 614.13a: the Husk can't exile itself as it enters: with no other creature card in a graveyard, nothing is exiled and it enters
    @Test
    fun anAsEntersExileCantChooseTheEnteringCard() = scenario(players = 3) {
        alice.hand(secondDawn)
        alice.graveyard(husk)
        alice.castsWithoutCosts(secondDawn, target = husk)
        playOut()
        expect {
            husk.zone shouldBe Zone.Battlefield
            alice.exile.size shouldBe 0
        }
    }

    // CR 614.13a: nor a card entering with it: the Bear returned at the same time stays out of the choice and enters too
    @Test
    fun anAsEntersExileCantChooseACardEnteringAtTheSameTime() = scenario(players = 3) {
        alice.hand(massDawn)
        alice.graveyard(husk, bear)
        alice.castsWithoutCosts(massDawn)
        playOut()
        expect {
            husk.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Battlefield
            alice.exile.size shouldBe 0
        }
    }

    private val bargain = Cards.invent("Ashen Bargain C07", "{2}{B}{B}", "Enchantment",
        "If you would pay life while your library has at least that many cards in it, exile that many cards from the top of your library instead.", null)
    private val earthenPath = Cards.invent("Earthen Path C07", "{1}{G}", "Enchantment", "You may play lands from the top of your library.", null)
    private val steamvent = Cards.invent("Steamvent Ruins C07", null, "Land — Island Mountain", """
        ({T}: Add {U} or {R}.)
        As this land enters, you may pay 2 life. If you don't, it enters tapped.
    """, null)

    // CR 614.13b: Alice plays Steamvent Ruins from the top of her library and pays 2 life, which Ashen Bargain replaces with exiling the top
    // two cards: the land entering from that library isn't one of them, the next two are, and the land enters untapped
    @Test
    fun anExileFromTheTopLeavesOutTheLandEnteringFromThatLibrary() = scenario(players = 3) {
        alice.battlefield(bargain, earthenPath)
        alice.library(steamvent, "Island", "Forest", "Plains")
        alice.plays(steamvent)
        playOut(may = true)
        expect {
            alice.life shouldBe 20
            steamvent.zone shouldBe Zone.Battlefield
            steamvent.tapped shouldBe false
            alice.exile.names shouldBe listOf("Island", "Forest")
            alice.library.names shouldBe listOf("Plains")
        }
    }

    // ---- 12. Descending

    private val lantern = Cards.invent("Depth Lantern C07", "{2}", "Artifact", "At the beginning of your end step, if you descended this turn, draw a card.", null)

    // CR 700.11, 110.4a, 708.2a: Alice's face-down 2/2 is an instant card, so its dying puts no permanent card into her graveyard: she hasn't
    // descended and draws nothing
    @Test
    fun aFaceDownInstantCardDyingIsNoDescend() = scenario(players = 3) {
        alice.battlefield(lantern)
        alice.battlefield(quickRemedy, faceDown = true)
        alice.hand(sparkLash)
        alice.library("Island")
        alice.castsWithoutCosts(sparkLash, target = quickRemedy)
        playOut()
        expect { alice.graveyard has quickRemedy }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.hand.size shouldBe 0 }
    }

    // CR 700.11: a creature card dying is a descend
    @Test
    fun aCreatureCardDyingIsADescend() = scenario(players = 3) {
        alice.battlefield(lantern, bear)
        alice.hand(sparkLash)
        alice.library("Island")
        alice.castsWithoutCosts(sparkLash, target = bear)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.hand.names shouldBe listOf("Island") }
        assertFalse(state.player(alice.id).lost)
    }

    private val scouring = Cards.invent("Grave Scouring C07", "{B}", "Instant", "Exile target card from a graveyard.", null)

    // CR 700.11: the permanent card put into the graveyard needn't still be there: the Bear exiled from it afterwards still made Alice descend
    @Test
    fun aDescendStillCountsOnceTheCardLeftTheGraveyard() = scenario(players = 3) {
        alice.battlefield(lantern, bear)
        alice.hand(sparkLash, scouring)
        alice.library("Island")
        alice.castsWithoutCosts(sparkLash, target = bear)
        playOut()
        alice.castsWithoutCosts(scouring, target = bear)
        playOut()
        expect { alice.exile has bear }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.hand.names shouldBe listOf("Island") }
    }
}
