package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** IKO chunk 05b: two different keyword counters chosen as it enters, counters kept from creatures that left and moved on, a token as big as a
 * batch of trample damage to each player, damage equal to a revealed card's power. */
class IkoChunk05bCountersDamageScenariosTest {
    private val dancer = Cards.invent("Gloomdancer", "{1}{B}{B}", "Creature — Nightmare",
        "Gloomdancer enters with your choice of two different counters on it from among menace, deathtouch, and lifelink.", "3/3")
    private val keepstone = Cards.invent("The Keepstone", "{1}", "Legendary Artifact", """
        Whenever a creature you control leaves the battlefield, if it had counters on it, put those counters on The Keepstone.
        At the beginning of combat on your turn, if The Keepstone has counters on it, you may move all counters from The Keepstone onto target creature.
    """)
    private val smasher = Cards.invent("Quartzhide Smasher", "{2}{R}{R}{G}", "Creature — Dinosaur Beast", """
        Trample
        Whenever one or more creatures you control with trample deal combat damage to a player, create an X/X green Dinosaur Beast creature token with trample, where X is the amount of damage those creatures dealt to that player.
    """, "6/6")
    private val stampede = Cards.invent("Stampede of the Ageless Beast", "{2}{G}", "Sorcery", """
        As an additional cost to cast this spell, reveal a creature card from your hand.
        Stampede of the Ageless Beast deals damage to target creature or planeswalker equal to the revealed card's power.
    """)
    private val boar = Cards.invent("Iko5b Trampling Boar", "{1}{G}", "Creature — Boar", "Trample", "2/2")
    private val pup = Cards.invent("Iko5b Plain Pup", "{1}{R}", "Creature — Dog", "", "3/3")
    private val bear = Cards.invent("Iko5b Grove Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wurm = Cards.invent("Iko5b Hand Wurm", "{5}{G}", "Creature — Wurm", "", "5/5")
    private val giant = Cards.invent("Iko5b Stone Giant", "{4}{W}", "Creature — Giant", "", "4/7")
    private val shot = Cards.invent("Iko5b Ember Shot", "{R}", "Instant", "Iko5b Ember Shot deals 4 damage to target creature.")
    private val recall = Cards.invent("Iko5b Recall Wave", "{U}", "Instant", "Return target creature to its owner's hand.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val menace = CounterKind.Keyword(Keyword.Menace.kind)
    private val deathtouch = CounterKind.Keyword(Keyword.Deathtouch.kind)
    private val lifelink = CounterKind.Keyword(Keyword.Lifelink.kind)
    private val flying = CounterKind.Keyword(Keyword.Flying.kind)

    // CR 614.1c, 614.12: two choices as it enters, the second only among the kinds not chosen first; one counter of each, CR 122.1b
    @Test
    fun gloomdancerEntersWithTwoDifferentChosenCounters() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(dancer)
        alice.casts(dancer)
        allPass()
        assertEquals(listOf("menace", "deathtouch", "lifelink"), decision<Decision.ChooseOption>().options)
        answer(Answer.Option("deathtouch"))
        assertEquals(listOf("menace", "lifelink"), decision<Decision.ChooseOption>().options)
        answer(Answer.Option("lifelink"))
        expect {
            card(dancer).counters(deathtouch) shouldBe 1
            card(dancer).counters(lifelink) shouldBe 1
            card(dancer).counters(menace) shouldBe 0
            dancer hasKeyword Keyword.Lifelink.kind
        }
    }

    // CR 603.10a (leaves-the-battlefield triggers look back: the counters the creature had), 122.1; returned to hand, not only dying
    @Test
    fun keepstoneKeepsTheCountersOfACreatureReturnedToHand() = scenario {
        alice.battlefield(keepstone, "Island")
        alice.battlefield(bear, counters = listOf(p1p1 to 2, flying to 1))
        alice.hand(recall)
        alice.casts(recall, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Hand
            card(keepstone).counters(p1p1) shouldBe 2
            card(keepstone).counters(flying) shouldBe 1
        }
    }

    // CR 603.4: a creature with no counters leaving puts nothing on it, and with none on it the combat trigger doesn't trigger
    @Test
    fun keepstoneIgnoresACreatureWithoutCounters() = scenario {
        alice.battlefield(keepstone, bear, "Mountain")
        alice.hand(shot)
        alice.casts(shot, target = bear)
        resolveAll()
        expect { bear.zone shouldBe Zone.Graveyard }
        advanceTo(TurnStep.BeginningOfCombat)
        expect { stack.isEmpty() }
    }

    // CR 603.10a, 603.4, 122.1: a creature that died leaves its counters on it; at the beginning of combat all of them move onto the target
    // (every kind, as many of each), the target chosen as the trigger goes on the Stack and "you may" as it resolves (CR 603.3d, 608.2d)
    @Test
    fun keepstoneMovesAllItsCountersOntoACreature() = scenario {
        alice.battlefield(keepstone, giant, "Mountain")
        alice.battlefield(bear, counters = listOf(p1p1 to 2, flying to 1))
        alice.hand(shot)
        alice.casts(shot, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            card(keepstone).counters(p1p1) shouldBe 2
            card(keepstone).counters(flying) shouldBe 1
        }
        advanceTo(TurnStep.BeginningOfCombat)
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(giant))))
        resolveAll()
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            card(giant).counters(p1p1) shouldBe 2
            card(giant).counters(flying) shouldBe 1
            card(keepstone).counters(p1p1) shouldBe 0
            card(keepstone).counters(flying) shouldBe 0
            giant.power shouldBe 6
        }
    }

    // CR 603.2c: one trigger per player dealt combat damage by the batch, X the damage the trample creatures dealt that player; the creature
    // without trample isn't counted (CR 510.2); three players
    @Test
    fun smasherMakesATokenPerPlayerAsBigAsTheTrampleDamage() = scenario(players = 3) {
        alice.battlefield(smasher, boar, pup)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(smasher), TargetRef.Player(bob.id)),
            Attack(card(pup), TargetRef.Player(bob.id)),
            Attack(card(boar), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.CombatDamage)
        // CR 603.3b: about different players and amounts: Alice orders them
        assertEquals(2, decision<arcanum.engine.decision.Decision.OrderTriggers>().triggers.size)
        resolveAll()
        expect {
            bob.life shouldBe 11
            carol.life shouldBe 18
            listOf(card("Dinosaur Beast Token", 0).power, card("Dinosaur Beast Token", 1).power).sortedBy { it } shouldBe listOf(2, 6)
            card("Dinosaur Beast Token", 0) hasKeyword Keyword.Trample.kind
        }
    }

    // CR 601.2b, 601.2h: the creature card revealed as the additional cost; its power is the damage (CR 608.2h, 120.3); it stays in hand
    @Test
    fun stampedeDealsTheRevealedCardsPower() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(stampede, wurm, bear)
        bob.battlefield(giant)
        alice.casts(stampede, target = giant, choosing = listOf(wurm))
        resolveAll()
        expect {
            card(giant).view.obj?.damage shouldBe 5
            alice.hand has wurm
            stampede.zone shouldBe Zone.Graveyard
        }
    }
}
