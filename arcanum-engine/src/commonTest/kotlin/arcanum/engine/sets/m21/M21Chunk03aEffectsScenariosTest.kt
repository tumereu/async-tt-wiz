package arcanum.engine.sets.m21

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.TargetRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Chunk 3a of M21: counts of creatures that died this turn, halves rounded up, a colored-permanents sweep, a player's protection from a
 * name and a per-blocker life drain. */
class M21Chunk03aEffectsScenariosTest {
    private val vorrak = Cards.invent("Vorrak, the Ash Hoarder", "{2}{R}", "Legendary Creature — Dragon", """
        Flying
        Vorrak can't attack unless you control four or more artifacts.
        At the beginning of your end step, create a Treasure token for each nontoken creature that died this turn.
    """, "5/4")
    private val gaze = Cards.invent("Gaze into the Hollow Deep", "{4}{B}{B}{B}", "Sorcery",
        "Target player draws cards equal to half the number of cards in their library and loses half their life. Round up each time.")
    private val ulgrath = Cards.invent("Ulgrath, the Pale Wyrm", "{8}", "Legendary Planeswalker — Ugin", """
        [+2]: Ulgrath deals 3 damage to any target.
        [−X]: Exile each permanent with mana value X or less that's one or more colors.
        [−10]: You gain 7 life, draw seven cards, then put up to seven permanent cards from your hand onto the battlefield.
    """, loyalty = "7")
    private val prowler = Cards.invent("Bough Prowler", "{3}{G}", "Creature — Cat", """
        This creature must be blocked if able.
        When this creature dies, you gain 1 life for each creature that died this turn.
    """, "4/2")
    private val circle = Cards.invent("Etched Ward Circle", "{W}{W}", "Enchantment", """
        As this enchantment enters, choose a card name.
        You have protection from the chosen card name.
    """)
    private val tiller = Cards.invent("Murk Tiller", "{5}{B}{B}", "Creature — Horror",
        "Whenever this creature becomes blocked by a creature, that creature's controller loses 2 life and you gain 2 life.", "8/6")

    private val rally = Cards.invent("Hollow Rally", "{1}{W}", "Sorcery", "Create two 1/1 white Soldier creature tokens.")
    private val sweep = Cards.invent("Ashen Sweep", "{1}{R}", "Sorcery", "Ashen Sweep deals 2 damage to each creature.")
    private val idol = Cards.invent("Gloomfen Idol", "{1}", "Artifact", "")
    private val whelp = Cards.invent("Gloomfen Whelp", "{1}{R}", "Creature — Dragon", "", "2/2")
    private val squire = Cards.invent("Gloomfen Squire", "{W}", "Creature — Human Knight", "", "1/1")
    private val bear = Cards.invent("Gloomfen Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Gloomfen Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")

    // CR 700.4 (died: put into a graveyard from the battlefield), 603.10a (a token judged as it last existed: not counted), 111.10a
    @Test
    fun vorrakCountsOnlyNontokenCreaturesThatDied() = scenario(players = 3) {
        alice.battlefield(vorrak, squire)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.hand(rally, sweep)
        alice.castsWithoutCosts(rally)
        allPass()
        alice.castsWithoutCosts(sweep)
        allPass()
        expect {
            alice.graveyard has squire
            bob.graveyard has bear
            vorrak.zone shouldBe Zone.Battlefield
            ogre.zone shouldBe Zone.Battlefield
        }
        advanceTo(TurnStep.End)
        resolveAll()
        // the Squire and the Bear: two nontoken creatures, of any controller; the two Soldier tokens don't count
        assertEquals(2, alice.battlefield.names.count { it == "Treasure Token" })
    }

    // CR 107.1a, 608.2c: half of five cards rounded up is three; then half of the life after the draw, rounded up
    @Test
    fun gazeDrawsAndLosesHalvesRoundedUp() = scenario {
        alice.hand(gaze)
        bob.library("Island", "Island", "Island", "Island", "Island")
        bob.life = 15
        alice.castsWithoutCosts(gaze, target = "bob")
        allPass()
        expect {
            bob.hand.size shouldBe 3
            bob.library.size shouldBe 2
            bob.life shouldBe 7
        }
    }

    // CR 107.3, 606.4 (X of a loyalty cost), 105.2c (colorless isn't a color): every colored permanent with mana value X or less, its
    // controller's own included
    @Test
    fun ulgrathExilesColoredPermanentsUpToX() = scenario(players = 3) {
        alice.battlefield(ulgrath, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield(squire)
        bob.battlefield(whelp, idol, "Forest")
        carol.battlefield(ogre)
        alice.activates(ulgrath, ability = 1, x = 2)
        allPass()
        expect {
            alice.exile has squire
            bob.exile has whelp
            idol.zone shouldBe Zone.Battlefield
            "Forest".zone shouldBe Zone.Battlefield
            ogre.zone shouldBe Zone.Battlefield
            ulgrath.loyalty shouldBe 5
        }
    }

    // CR 700.4, 603.10a: it and every creature that died with it or earlier this turn, tokens included
    @Test
    fun prowlerGainsForEachCreatureThatDied() = scenario {
        alice.battlefield(prowler)
        bob.battlefield(bear)
        alice.hand(rally, sweep)
        alice.castsWithoutCosts(rally)
        allPass()
        alice.castsWithoutCosts(sweep)
        allPass()
        resolveAll()
        // the Prowler, the Bear and two Soldier tokens
        expect { alice.life shouldBe 24 }
    }

    // CR 702.16k: a player with protection from a name can't be targeted by it, and its damage to them is prevented (three players)
    @Test
    fun circleProtectsFromTheChosenName() = scenario(players = 3) {
        alice.hand(circle)
        bob.battlefield("Mountain")
        bob.hand("Storm Spark")
        alice.castsWithoutCosts(circle)
        allPass()
        answer(Answer.CardName("Storm Spark"))
        alice.passes()
        bob.casts("Storm Spark")
        val options = decision<Decision.Targets>().options
        assertFalse(TargetRef.Player(alice.id) in options)
        assertTrue(TargetRef.Player(carol.id) in options)
    }

    // CR 702.16k, 615.1: combat damage from a creature with the chosen name to that player is prevented
    @Test
    fun circlePreventsDamageFromTheChosenName() = scenario {
        alice.hand(circle)
        alice.library("Plains", "Plains")
        bob.library("Swamp", "Swamp")
        bob.battlefield(ogre)
        alice.castsWithoutCosts(circle)
        allPass()
        answer(Answer.CardName(ogre))
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(ogre)
        advanceTo(TurnStep.EndOfCombat)
        expect { alice.life shouldBe 20 }
    }

    // CR 509.3d (once for each blocking creature), 608.2h: each blocker's controller loses 2 and you gain 2 each time (three players)
    @Test
    fun tillerDrainsForEachBlocker() = scenario(players = 3) {
        alice.battlefield(tiller)
        bob.battlefield(bear, ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tiller, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to tiller, ogre to tiller)
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 24
            carol.life shouldBe 20
        }
    }
}
