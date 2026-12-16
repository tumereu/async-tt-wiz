package arcanum.engine.sets.mh1

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals

/** MH1 chunk 01, played: cycling (CR 702.29) with an enchantment that reacts to cycling, shroud, a granted cycling and a land that cycles. */
class Mh1Chunk01CyclingScenariosTest {
    private val whirl = Cards.invent("Astral Whirl", "{2}{W}", "Enchantment", """
        Whenever you cycle this card or cycle another card while this enchantment is on the battlefield, you may exile target creature. If you do, return that card to the battlefield under its owner's control at the beginning of the next end step.
        Cycling {2}{W} ({2}{W}, Discard this card: Draw a card.)
    """)
    private val scroll = Cards.invent("Idle Scroll", "{3}{U}", "Instant", "You gain 1 life.\nCycling {1} ({1}, Discard this card: Draw a card.)")
    private val glow = Cards.invent("Gilded Glow", "{1}{W}", "Instant", """
        You gain shroud until end of turn. (You can't be the target of spells or abilities.)
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """)
    private val bolt = Cards.invent("Ashen Bolt", "{R}", "Instant", "Ashen Bolt deals 2 damage to any target.")
    private val burrow = Cards.invent("Unearthed Return", "{B}", "Sorcery", """
        Return target creature card with mana value 3 or less from your graveyard to the battlefield.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """)
    private val reshaping = Cards.invent("Tectonic Reshaping", "{1}{R}", "Enchantment", """
        Each land card in your hand has cycling {R}.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """)
    private val hollow = Cards.invent("Tranquil Vale", null, "Land", """
        This land enters tapped.
        {T}: Add {G}.
        Cycling {G} ({G}, Discard this card: Draw a card.)
    """)
    private val cub = Cards.invent("Hollowreed Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Hollowreed Brute", "{3}{G}{G}", "Creature — Ogre", "", "4/4")

    /** Answers the trigger's target when asked and its "you may" with [yes], then resolves everything. */
    private fun Scenario.finish(target: String, yes: Boolean = true) {
        var guard = 30
        while (guard-- > 0) {
            (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(target(target)))) }
            if (pending is Decision.May) may(yes)
            if (pending != null || state.stack.isEmpty()) break
            allPass()
        }
    }

    // CR 702.29c, 603.2, 400.7, 603.7: cycling another card exiles the creature and it returns at the next end step, under its owner's control
    @Test
    fun cyclingAnotherCardBlinksACreatureUntilTheEndStep() = scenario {
        alice.battlefield(whirl, "Island")
        bob.battlefield(cub)
        alice.hand(scroll)
        alice.library("Plains")
        alice.activates(scroll)
        finish("Hollowreed Cub")
        expect {
            card(cub).zone shouldBe Zone.Exile
            alice.hand has "Plains"
        }
        advanceTo(TurnStep.End)
        allPass()
        expect {
            card(cub).zone shouldBe Zone.Battlefield
            card(cub).controller shouldBe bob.id
        }
    }

    // CR 702.29c: "cycle this card" works from the graveyard where the cycled card is
    @Test
    fun cyclingTheWhirlItselfTriggersFromTheGraveyard() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        bob.battlefield(cub)
        alice.hand(whirl)
        alice.library("Plains")
        alice.activates(whirl)
        finish("Hollowreed Cub")
        expect {
            alice.graveyard has whirl
            card(cub).zone shouldBe Zone.Exile
        }
    }

    // CR 113.6: "cycle another card" works only while it is on the battlefield: in hand it sees nothing
    @Test
    fun theWhirlInHandDoesNotSeeAnotherCardCycled() = scenario {
        alice.battlefield("Island")
        bob.battlefield(cub)
        alice.hand(whirl, scroll)
        alice.library("Plains")
        alice.activates(scroll)
        resolveAll()
        expect {
            card(cub).zone shouldBe Zone.Battlefield
            alice.hand has "Plains"
        }
    }

    // CR 603.2, 702.29c: "you cycle": an opponent cycling a card doesn't trigger it (three players)
    @Test
    fun anOpponentCyclingDoesNotTrigger() = scenario(players = 3) {
        alice.battlefield(whirl, "Island", "Island", "Island", "Island", cub)
        bob.battlefield("Island", "Island")
        bob.hand(glow)
        bob.library("Plains")
        alice.passes()
        bob.activates(glow)
        resolveAll()
        expect {
            card(cub).zone shouldBe Zone.Battlefield
            bob.hand has "Plains"
        }
    }

    // CR 702.18b: shroud on a player: nothing can target them, their opponents' burn included; others can still be targeted
    @Test
    fun shroudKeepsEveryoneFromTargetingThePlayer() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Island")
        alice.hand(glow)
        bob.battlefield("Mountain")
        bob.hand(bolt)
        alice.casts(glow)
        allPass()
        alice.passes()
        bob.casts("Ashen Bolt")
        assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.filterTo(mutableSetOf()) { it is arcanum.engine.state.TargetRef.Player })
    }

    // CR 400.7, 202.3: only creature cards with mana value 3 or less; the bigger one stays
    @Test
    fun unburrowReturnsOnlyACheapCreature() = scenario {
        alice.battlefield("Swamp")
        alice.hand(burrow)
        alice.graveyard(cub, brute)
        alice.casts(burrow)
        assertEquals(setOf(target("Hollowreed Cub")), decision<Decision.Targets>().options.toSet())
    }

    // CR 702.29a, 113.6: a land card in hand has the granted cycling; without the enchantment it has none
    @Test
    fun tectonicReshapingGivesLandsInHandCycling() = scenario {
        alice.battlefield(reshaping, "Mountain")
        alice.hand("Forest")
        alice.library("Plains")
        alice.activates("Forest", ability = 1)
        resolveAll()
        expect {
            alice.hand has "Plains"
            alice.graveyard has "Forest"
        }
    }

    // CR 614.1c: the land enters tapped
    @Test
    fun cyclingLandEntersTapped() = scenario {
        alice.hand(hollow)
        alice.plays(hollow)
        expect { card(hollow).tapped shouldBe true }
    }

    // CR 702.29a: the land cycles from the hand for {G}, after its own mana ability (index 0, which doesn't work in the hand)
    @Test
    fun cyclingLandCyclesFromTheHand() = scenario {
        alice.battlefield("Forest")
        alice.hand(hollow)
        alice.library("Plains")
        alice.activates(hollow, ability = 1)
        resolveAll()
        expect {
            alice.hand has "Plains"
            alice.graveyard has hollow
        }
    }
}
