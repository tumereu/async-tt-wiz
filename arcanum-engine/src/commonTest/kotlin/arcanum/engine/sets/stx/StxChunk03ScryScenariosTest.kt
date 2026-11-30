package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * STX chunk 03: scry (CR 701.22a) on a college land, an alternative cost the spell checks on resolution (CR 118.9), a planeswalker that gives
 * its loyalty abilities to the other planeswalkers (CR 613.1f), a spell whose X picks paragraphs, and a cast trigger that copies the spell.
 * Invented cards with the real cards' oracle text.
 */
class StxChunk03ScryScenariosTest {
    private val campus = Cards.invent("Stormglass Commons", null, "Land", """
        This land enters tapped.
        {T}: Add {U} or {R}.
        {4}, {T}: Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
    """)
    private val mastery = Cards.invent("Cunning Erudition", "{X}{2}{U}", "Sorcery", """
        You may pay {2}{U} rather than pay this spell's mana cost.
        If the {2}{U} cost was paid, you draw three cards, then an opponent creates two Treasure tokens and they scry 2. If that cost wasn't paid, you draw X cards.
    """)
    private val sage = Cards.invent("Vasmira, Riddle Sage", "{1}{G}{U}", "Legendary Planeswalker — Vasmira", """
        Each other planeswalker you control has the loyalty abilities of Vasmira.
        [+2]: Scry 1.
        [−X]: Create a 0/0 green and blue Fractal creature token. Put X +1/+1 counters on it.
        [−8]: Search your library for an instant or sorcery card that shares a color with this planeswalker, exile that card, then shuffle. You may cast that card without paying its mana cost.
    """, loyalty = "2")
    private val emberWalker = Cards.invent("Ember Sage Planeswalker", "{2}{R}{R}", "Legendary Planeswalker — Embera", """
        [+1]: You gain 1 life.
    """, loyalty = "4")
    private val quiz = Cards.invent("Quiz Question", "{X}{U}", "Sorcery", """
        If X is 1, scry 1, then draw a card.
        If X is 2, you may choose a player. They return a creature they control to its owner's hand.
        If X is 3, create a 4/4 blue and red Elemental creature token.
        If X is 4 or more, do all of the above.
    """)
    private val counsel = Cards.invent("Tutor's Counsel", "{2}{U}", "Sorcery", """
        When you cast this spell, copy it if you control a planeswalker, Cleric, Druid, Shaman, Warlock, or Wizard.
        Scry 1, then draw a card.
    """)
    private val redSorcery = Cards.invent("Crimson Insight", "{R}", "Sorcery", "You gain 3 life.")
    private val blueSorcery = Cards.invent("Azure Insight", "{U}", "Sorcery", "You gain 5 life.")
    private val wizard = Cards.invent("Riddle Wizard", "{1}{U}", "Creature — Human Wizard", "", "1/1")
    private val bear = Cards.invent("Riddle Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Quiz Brute", "{3}{R}", "Creature — Ogre", "", "4/3")
    private val goblin = Cards.invent("Quiz Goblin", "{R}", "Creature — Goblin", "", "1/1")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 614.1c: it enters tapped
    @Test
    fun campusEntersTapped() = scenario {
        alice.hand(campus)
        alice.plays(campus)
        expect { campus.tapped shouldBe true }
    }

    // CR 602.2, 701.22a: its {4}, {T} ability puts the top card on the bottom
    @Test
    fun campusScries() = scenario {
        alice.battlefield(campus, "Island", "Island", "Island", "Island")
        alice.library("Forest", "Swamp", "Plains")
        alice.activates(campus, ability = 1)
        allPass()
        alice.chooses("Forest")
        expect { alice.library.names shouldBe listOf("Swamp", "Plains", "Forest") }
    }

    // CR 118.9: cast for {2}{U}, the first paragraph happens; CR 107.3b: X can only be 0, so it isn't asked; CR 608.2d: with two opponents Alice chooses Carol, who gets the
    // Treasures and scries (CR 701.22a), Bob nothing
    @Test
    fun alternativeCostDrawsThreeAndAChosenOpponentGetsTreasures() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(mastery)
        alice.library("Forest", "Swamp", "Plains", "Mountain")
        carol.library("Forest", "Swamp", "Plains")
        alice.casts(mastery, way = ownAlternative(mastery))
        allPass()
        val choose = pending as Decision.ChoosePlayer
        assertTrue(bob.id in choose.options && carol.id in choose.options && alice.id !in choose.options, "only opponents: ${choose.options}")
        answer(Answer.Player(carol.id))
        playOut()
        expect {
            alice.hand.size shouldBe 3
            carol.battlefield.names.count { it == "Treasure Token" } shouldBe 2
            bob.battlefield.size shouldBe 0
            alice.battlefield.names.count { it == "Treasure Token" } shouldBe 0
        }
    }

    // CR 118.9, 107.3m: cast for its mana cost with X 2, only the second paragraph happens
    @Test
    fun manaCostDrawsX() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(mastery)
        alice.library("Forest", "Swamp", "Plains", "Mountain")
        alice.casts(mastery, x = 2)
        playOut()
        expect {
            alice.hand.size shouldBe 2
            bob.battlefield.size shouldBe 0
            carol.battlefield.size shouldBe 0
        }
    }

    // CR 613.1f, 606.2: the other planeswalker has the sage's loyalty abilities after its own; CR 107.3, 606.4: its −X makes a 3/3 Fractal
    @Test
    fun otherPlaneswalkerUsesTheGrantedMinusX() = scenario {
        alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 2))
        alice.battlefield(emberWalker, counters = listOf(CounterKind.Loyalty to 4))
        alice.activates(emberWalker, ability = 2, x = 3)
        playOut()
        expect {
            emberWalker.loyalty shouldBe 1
            sage.loyalty shouldBe 2
            alice.battlefield has "Fractal Token"
            card("Fractal Token").counters(p1p1) shouldBe 3
            card("Fractal Token").power shouldBe 3
        }
    }

    // CR 113.7: "this planeswalker" is the red one activating the granted −8; CR 704.5i, 608.2h: it has gone to the graveyard with 0 loyalty before
    // the ability resolves, so its color as it last existed decides: only the red sorcery can be found, and it is cast free (CR 118.9)
    @Test
    fun grantedMinusEightSearchesForTheActivatingPlaneswalkersColor() = scenario {
        alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 2))
        alice.battlefield(emberWalker, counters = listOf(CounterKind.Loyalty to 8))
        alice.library(blueSorcery, redSorcery, "Forest")
        alice.activates(emberWalker, ability = 3)
        allPass()
        val search = pending as Decision.ChooseObjects
        assertEquals(listOf(redSorcery), search.options.map { nameOf(state.obj(it)!!) }, "only the red sorcery shares a color")
        answer(Answer.Objects(search.options))
        playOut()
        expect {
            emberWalker.zone shouldBe Zone.Graveyard
            alice.life shouldBe 23
            alice.graveyard has redSorcery
            alice.library has blueSorcery
        }
    }

    // CR 107.3m: X 2: Alice may choose a player; with three players she chooses Carol, who picks which of her creatures returns (CR 608.2d)
    @Test
    fun xTwoChosenPlayerReturnsACreatureOfTheirChoice() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(quiz)
        bob.battlefield(goblin)
        carol.battlefield(bear, brute)
        alice.casts(quiz, x = 2)
        allPass()
        assertTrue(pending is Decision.May, "you may choose a player: $pending")
        answer(Answer.YesNo(true))
        answer(Answer.Player(carol.id))
        playOut(bear)
        expect {
            carol.hand has bear
            carol.battlefield has brute
            bob.battlefield has goblin
            alice.battlefield.names.count { it == "Elemental Token" } shouldBe 0
        }
    }

    // CR 608.2c: X 4 does every paragraph in order: scry 1 and draw, Bob returns his creature, then the 4/4 Elemental
    @Test
    fun xFourDoesAllOfTheAbove() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(quiz)
        alice.library("Forest", "Swamp")
        bob.battlefield(goblin)
        alice.casts(quiz, x = 4)
        allPass()
        alice.chooses("Forest")
        answer(Answer.YesNo(true))
        answer(Answer.Player(bob.id))
        playOut()
        expect {
            alice.hand.names shouldBe listOf("Swamp")
            bob.hand has goblin
            alice.battlefield has "Elemental Token"
            card("Elemental Token").power shouldBe 4
        }
    }

    // CR 603.4: the condition is checked as the trigger resolves; CR 707.10: with a Wizard the copy scries and draws too, so two cards are drawn
    @Test
    fun copiedWhenYouControlAWizard() = scenario {
        alice.battlefield(wizard, "Island", "Island", "Island")
        alice.hand(counsel)
        alice.library("Forest", "Swamp", "Plains")
        alice.casts(counsel)
        playOut()
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 603.4: without a planeswalker or one of those creature types nothing is copied; a Bear isn't one
    @Test
    fun notCopiedWithoutOne() = scenario {
        alice.battlefield(bear, "Island", "Island", "Island")
        alice.hand(counsel)
        alice.library("Forest", "Swamp", "Plains")
        alice.casts(counsel)
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }
}
