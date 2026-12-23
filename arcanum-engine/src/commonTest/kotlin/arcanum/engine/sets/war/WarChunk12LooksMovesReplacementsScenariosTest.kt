package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** War of the Spark chunk 12 in play: an opponent with only a nonlegendary planeswalker losing to the −8 while one with a legendary
 * creature stays in (3 players); a blocker limit on creatures with power 4 or greater only; an attack trigger's optional payment
 * declined and paid; a look at the top X cards offering only creatures of mana value X or less; Wolves and Werewolves you control,
 * the planeswalker's own Wolf token included, entering with a counter; one creature saved to its owner's hand before a wrath. */
class WarChunk12LooksMovesReplacementsScenariosTest {
    private val vexoth = Cards.invent("Vexoth, Dragon-Sovereign", "{U}{B}{B}{B}{R}", "Legendary Planeswalker — Bolas", """
        Vexoth has all loyalty abilities of all other planeswalkers on the battlefield.
        [+1]: You draw a card. Each opponent exiles a card from their hand or a permanent they control.
        [−3]: Destroy target creature or planeswalker.
        [−8]: Each opponent who doesn't control a legendary creature or planeswalker loses the game.
    """.trimIndent(), loyalty = "4")
    private val mirrorWalker = Cards.invent("Mirror Walker W12", "{2}{U}", "Planeswalker — Jace", "[+1]: You gain 1 life.", loyalty = "3")
    private val regent = Cards.invent("Gravecourt Regent", "{1}{B}", "Legendary Creature — Human Noble", "", "2/2")
    private val troll = Cards.invent("Contender Troll", "{4}{G}", "Creature — Troll",
        "Each creature you control with power 4 or greater can't be blocked by more than one creature.", "6/5")
    private val cub = Cards.invent("Bramblehide Cub", "{2}{G}", "Creature — Bear", "", "3/3")
    private val palisade = Cards.invent("Palisade Sentry", "{1}{W}", "Creature — Human Soldier", "", "1/4")
    private val rampart = Cards.invent("Rampart Sentry", "{1}{W}", "Creature — Human Soldier", "", "1/4")
    private val taskmaster = Cards.invent("Endless Taskmaster", "{1}{B}", "Creature — Zombie", """
        This creature enters tapped.
        Whenever this creature attacks, you may pay {2}{B}. If you do, return target creature card from your graveyard to your hand.
    """.trimIndent(), "2/3")
    private val prowler = Cards.invent("Glade Prowler", "{1}{G}", "Creature — Cat", "", "2/2")
    private val ambler = Cards.invent("Thicket Ambler", "{2}{G}", "Creature — Treefolk", "", "3/3")
    private val arkbow = Cards.invent("Wildwood Arkbow", "{1}{G}", "Legendary Artifact",
        "{X}, {T}, Discard a card: Look at the top X cards of your library. You may put a creature card with mana value X or less from among them onto the battlefield. Put the rest on the bottom of your library in a random order.")
    private val arvena = Cards.invent("Arvena, Voice of the Howl", "{4}{G}{G}", "Legendary Planeswalker — Arlinn", """
        Each creature you control that's a Wolf or a Werewolf enters with an additional +1/+1 counter on it.
        [−2]: Create a 2/2 green Wolf creature token.
    """.trimIndent(), loyalty = "7")
    private val pup = Cards.invent("Moonhowl Pup", "{1}{G}", "Creature — Human Werewolf", "", "2/2")
    private val hourWipe = Cards.invent("Hour Wipe", "{2}{W}{W}{U}", "Sorcery", "Return a creature you control to its owner's hand, then destroy all creatures.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Bob's only planeswalker isn't legendary, so he loses; Carol's legendary creature keeps her in. */
    // CR 104.3e; CR 205.4e: "a legendary creature or planeswalker" is a legendary creature or a legendary planeswalker
    @Test
    fun vexothMinusEightSparesOnlyLegends() = scenario(players = 3) {
        alice.battlefield(vexoth, counters = listOf(CounterKind.Loyalty to 8))
        bob.battlefield(mirrorWalker, counters = listOf(CounterKind.Loyalty to 3))
        carol.battlefield(regent)
        alice.activates(vexoth, ability = 2)
        resolveAll()
        expect {
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe false
        }
    }

    /** The troll (power 6) can't be blocked by both sentries; the 3/3 bear can. */
    // CR 509.1b, 509.1c: the restriction applies only to creatures you control with power 4 or greater
    @Test
    fun trollLimitsBlockersOfPowerFourOrMore() = scenario {
        alice.battlefield(troll, cub)
        bob.battlefield(palisade, rampart)
        turn(step = TurnStep.DeclareAttackers)
        alice.attacks(troll, cub)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(palisade to troll, rampart to troll) }
        bob.blocks(palisade to cub, rampart to cub)
        expect { state.combat!!.blockers.size shouldBe 2 }
    }

    /** Cast, it enters tapped. */
    // CR 614.1c
    @Test
    fun taskmasterEntersTapped() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(taskmaster)
        alice.casts(taskmaster)
        resolveAll()
        expect { taskmaster.tapped shouldBe true }
    }

    /** Declining the {2}{B} returns nothing and taps no land. */
    // CR 118.12, 608.2c: "you may pay"; nothing happens without the payment
    @Test
    fun taskmasterMayDeclineThePayment() = scenario {
        alice.battlefield(taskmaster, "Swamp", "Swamp", "Swamp")
        alice.graveyard(prowler)
        turn(step = TurnStep.DeclareAttackers)
        alice.attacks(taskmaster)
        playOut(prowler, may = false)
        expect {
            alice.graveyard has prowler
            (0..2).all { !card("Swamp", it).tapped } shouldBe true
        }
    }

    /** Paying {2}{B} returns the creature card. */
    // CR 118.12, 603.5
    @Test
    fun taskmasterPaysAndReturnsACreatureCard() = scenario {
        alice.battlefield(taskmaster, "Swamp", "Swamp", "Swamp")
        alice.graveyard(prowler)
        turn(step = TurnStep.DeclareAttackers)
        alice.attacks(taskmaster)
        playOut(prowler)
        expect { alice.hand has prowler }
    }

    /** With X = 2 the top two are a 3-drop and a 2-drop: only the 2-drop is offered; the 3-drop goes to the bottom. */
    // CR 107.3a: the announced X for both the look and the mana value; CR 202.3; CR 401.4
    @Test
    fun arkbowOffersOnlyCreaturesOfManaValueXOrLess() = scenario {
        alice.battlefield(arkbow, "Forest", "Forest")
        alice.hand("Island")
        alice.library(ambler, prowler, "Plains")
        alice.activates(arkbow, x = 2)
        resolveAll()
        val offered = decision<Decision.ChooseObjects>().options
        assertEquals(listOf(card(prowler)), offered)
        playOut(prowler)
        expect {
            alice.battlefield has prowler
            alice.graveyard has "Island"
            alice.library.names shouldBe listOf("Plains", ambler)
        }
    }

    /** The −2 Wolf token and a Werewolf card enter with a +1/+1 counter; a Bear doesn't. */
    // CR 614.1c, 111.1: the planeswalker's own token is a Wolf entering under your control
    @Test
    fun arvenaGivesWolvesAndWerewolvesACounter() = scenario {
        alice.battlefield(arvena, counters = listOf(CounterKind.Loyalty to 7))
        alice.hand(pup, cub)
        alice.activates(arvena, ability = 0)
        resolveAll()
        alice.castsWithoutCosts(pup)
        resolveAll()
        alice.castsWithoutCosts(cub)
        resolveAll()
        expect {
            "Wolf Token".power shouldBe 3
            "Wolf Token".counters(p1p1) shouldBe 1
            pup.counters(p1p1) shouldBe 1
            cub.counters(p1p1) shouldBe 0
        }
    }

    /** The chosen creature goes to its owner's hand first; every other creature is destroyed. */
    // CR 608.2c, 608.2d: chosen as it resolves, then the wrath
    @Test
    fun hourWipeSavesTheChosenCreature() = scenario {
        alice.battlefield(cub, prowler)
        alice.hand(hourWipe)
        bob.battlefield(palisade)
        alice.castsWithoutCosts(hourWipe)
        playOut(cub)
        expect {
            alice.hand has cub
            alice.graveyard has prowler
            bob.graveyard has palisade
            alice.battlefield.size shouldBe 0
        }
    }
}
