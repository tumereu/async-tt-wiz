package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.TargetRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.payIfAsked
import kotlin.test.Test
import kotlin.test.assertEquals

/** IKO chunk 06b: any number of permanent cards from the top onto the battlefield and the rest into your hand, an opponent's choice of their
 * creature for a counter, the creature tapped for an additional cost, a planeswalker's choice of keyword counter and its delayed search for
 * a lesser mana value, a Human put onto the battlefield attacking whom its controller chooses. */
class IkoChunk06bEffectsScenariosTest {
    private val ultimatum = Cards.invent("Wellspring Ultimatum", "{G}{U}{R}", "Sorcery", """
        Look at the top five cards of your library. Put any number of permanent cards from among them onto the battlefield and the rest into your hand. Exile Wellspring Ultimatum.
    """)
    private val dread = Cards.invent("Stalking Dread", "{1}{B}{B}", "Creature — Nightmare", """
        Menace
        When Stalking Dread enters, target opponent puts a deathtouch counter on a creature they control.
    """, "4/5")
    private val gulp = Cards.invent("Gulp Down", "{W}", "Sorcery", """
        As an additional cost to cast this spell, tap an untapped creature you control.
        Exile target tapped creature. Put a +1/+1 counter on the creature tapped to pay this spell's additional cost.
    """)
    private val vessa = Cards.invent("Vessa, Beastcaller Envoy", "{3}{G}{G}", "Legendary Planeswalker — Vivien", """
        You may look at the top card of your library any time.
        You may cast creature spells from the top of your library.
        [+1]: Create a 3/3 green Beast creature token. Put your choice of a reach counter, a vigilance counter, or a trample counter on it.
        [−2]: When you next cast a creature spell this turn, search your library for a creature card with lesser mana value, put it onto the battlefield, then shuffle.
    """)
    private val talia = Cards.invent("Talia, Rallier of Packs", "{2}{R}{W}", "Legendary Creature — Human Warrior", """
        Whenever a non-Human creature you control attacks, look at the top six cards of your library. You may put a Human creature card from among them onto the battlefield tapped and attacking. It gains indestructible until end of turn. Put the rest of the cards on the bottom of your library in a random order.
    """, "4/4")

    private val cub = Cards.invent("Iko6b Bramble Cub", "{G}", "Creature — Bear", "", "1/1")
    private val bear = Cards.invent("Iko6b Grove Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wurm = Cards.invent("Iko6b Deep Wurm", "{5}{G}", "Creature — Wurm", "", "6/6")
    private val shell = Cards.invent("Iko6b Hollow Shell", "{0}", "Artifact Creature — Construct", "", "1/1")
    private val wall = Cards.invent("Iko6b Stout Wall", "{2}{W}", "Creature — Wall", "", "0/4")
    private val elk = Cards.invent("Iko6b Meadow Elk", "{1}{G}", "Creature — Elk", "", "2/2")
    private val guard = Cards.invent("Iko6b Village Guard", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val shot = Cards.invent("Iko6b Ember Shot", "{R}", "Instant", "Iko6b Ember Shot deals 4 damage to target creature.")

    // CR 701.16, 110.4b: the permanent cards chosen (a creature and a land) enter; the rest, the instant and the unchosen creature included,
    // go to your hand; the Ultimatum exiles itself
    @Test
    fun ultimatumPutsChosenPermanentsOntoTheBattlefieldAndTheRestIntoYourHand() = scenario {
        alice.battlefield("Forest", "Island", "Mountain")
        alice.hand(ultimatum)
        alice.library(bear, "Plains", shot, wurm, "Swamp", cub)
        alice.casts(ultimatum)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(bear), card("Plains"), card(wurm), card("Swamp")), choice.options.toSet())
        alice.chooses(bear, "Plains")
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            "Plains".zone shouldBe Zone.Battlefield
            shot.zone shouldBe Zone.Hand
            wurm.zone shouldBe Zone.Hand
            "Swamp".zone shouldBe Zone.Hand
            cub.zone shouldBe Zone.Library
            ultimatum.zone shouldBe Zone.Exile
        }
    }

    // CR 608.2d, 122.1b: with three players the targeted opponent (carol) chooses which of her creatures gets the counter; bob's creature and
    // the other one are untouched
    @Test
    fun dreadsTargetOpponentChoosesTheirCreature() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(dread)
        bob.battlefield(elk)
        carol.battlefield(bear, wall)
        alice.casts(dread)
        resolveAll()
        answer(Answer.Targets(listOf(TargetRef.Player(carol.id))))
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, choice.player)
        assertEquals(setOf(card(bear), card(wall)), choice.options.toSet())
        carol.chooses(wall)
        resolveAll()
        val deathtouch = CounterKind.Keyword(Keyword.Deathtouch.kind)
        expect {
            wall.counters(deathtouch) shouldBe 1
            wall hasKeyword Keyword.Deathtouch.kind
            bear.counters(deathtouch) shouldBe 0
            elk.counters(deathtouch) shouldBe 0
        }
    }

    // CR 601.2h, 608.2b: the creature tapped to pay the additional cost gets the counter, not the other one; the tapped target is exiled
    @Test
    fun gulpDownPutsTheCounterOnTheCreatureTappedForItsCost() = scenario {
        alice.battlefield("Plains", bear, elk)
        alice.hand(gulp)
        bob.battlefield(wurm, tapped = true)
        alice.casts(gulp, target = wurm, choosing = listOf(bear))
        payIfAsked()
        resolveAll()
        expect {
            wurm.zone shouldBe Zone.Exile
            bear.tapped shouldBe true
            bear.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            elk.tapped shouldBe false
            elk.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
        }
    }

    // CR 122.1b, 608.2d: the +1 makes a 3/3 Beast and puts the one keyword counter you choose on it
    @Test
    fun vessaPlusOneGivesTheBeastTheChosenCounter() = scenario {
        alice.battlefield(vessa, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(vessa, ability = 0)
        resolveAll()
        answer(Answer.Option("trample"))
        resolveAll()
        expect {
            "Beast Token".power shouldBe 3
            "Beast Token" hasKeyword Keyword.Trample.kind
            "Beast Token" lacksKeyword Keyword.Reach.kind
            "Beast Token" lacksKeyword Keyword.Vigilance.kind
            "Beast Token".counters(CounterKind.Keyword(Keyword.Trample.kind)) shouldBe 1
            vessa.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    // CR 603.7c, 202.3, 701.23: the delayed trigger triggers on the next creature spell (mana value 2) and finds a creature card with lesser
    // mana value (the cub, 1; the wurm, 6, can't be found); it triggers only once, so the second creature spell finds nothing
    @Test
    fun vessaMinusTwoSearchesForALesserManaValueOnce() = scenario {
        alice.battlefield(vessa, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(bear, shell)
        alice.library(wurm, cub, "Plains")
        alice.activates(vessa, ability = 1)
        resolveAll()
        alice.casts(bear)
        resolveAll()
        val search = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(cub)), search.options.toSet())
        alice.chooses(cub)
        resolveAll()
        expect {
            cub.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Battlefield
            wurm.zone shouldBe Zone.Library
            vessa.counters(CounterKind.Loyalty) shouldBe 1
        }
        alice.casts(shell)
        resolveAll()
        expect {
            shell.zone shouldBe Zone.Battlefield
            wurm.zone shouldBe Zone.Library
        }
    }

    // CR 508.4: the Human enters tapped and attacking the player its controller chooses (carol, though the cub attacks bob), not declared as an
    // attacker; it gains indestructible (CR 702.12); the other five go to the bottom, the seventh card stays on top (CR 401.4)
    @Test
    fun taliaPutsAHumanOntoTheBattlefieldAttacking() = scenario(players = 3) {
        alice.battlefield(talia, cub)
        alice.library(guard, "Forest", elk, "Island", "Mountain", "Plains", "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cub, defender = "bob")
        resolveAll()
        assertEquals(setOf(card(guard)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(guard)
        val attacking = decision<Decision.Targets>()
        assertEquals(setOf(TargetRef.Player(bob.id), TargetRef.Player(carol.id)), attacking.options.toSet())
        answer(Answer.Targets(listOf(TargetRef.Player(carol.id))))
        resolveAll()
        assertEquals(TargetRef.Player(carol.id), state.combat?.attackers?.firstOrNull { it.id == card(guard) }?.target)
        expect {
            guard.zone shouldBe Zone.Battlefield
            guard.tapped shouldBe true
            guard hasKeyword Keyword.Indestructible.kind
            elk.zone shouldBe Zone.Library
        }
        assertEquals("Swamp", state.obj(state.player(alice.id).library.first())!!.definition.faces[0].name)
    }
}
