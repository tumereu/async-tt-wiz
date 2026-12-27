package arcanum.engine.sets.kld

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/** Kaladesh chunk 12 in play: destroying, drawing, an exchange of control and life. The invented names carry the oracle text of the chunk's cards. */
class KldChunk12DestroyDrawScenariosTest {
    private val level = Cards.invent("Level the Works", "{3}{R}", "Sorcery", "Destroy target artifact or land.")
    private val gremlin = Cards.invent("Wirechewer Gremlin", "{R}", "Creature — Gremlin",
        "{2}{R}, Sacrifice this creature: Destroy target artifact.", "1/1")
    private val ending = Cards.invent("Orderly Ending", "{3}{B}{B}", "Instant",
        "Destroy target creature. You gain 1 life for each artifact you control.")
    private val unmaking = Cards.invent("Unsanctioned Unmaking", "{1}{B}{R}", "Instant",
        "Destroy target creature. If you control an artifact, Unsanctioned Unmaking deals 3 damage to that creature's controller.")
    private val arbiter = Cards.invent("Platework Arbiter", "{3}{G}", "Creature — Elf Artificer",
        "When this creature enters, draw a card for each creature you control with a +1/+1 counter on it.", "3/3")
    private val burnBright = Cards.invent("Burn Bright Tonight", "{2}{B}", "Sorcery",
        "You draw two cards, lose 2 life, and get {E}{E} (two energy counters).")
    private val wireKnot = Cards.invent("Wirespinner's Riddleknot", "{2}", "Artifact", """
        When this artifact enters, you draw a card and you lose 1 life.
        {2}{B}, Sacrifice this artifact: You draw a card and you lose 1 life.
    """)
    private val prodigy = Cards.invent("Hastewright Prodigy", "{2}{R}", "Creature — Human Artificer",
        "Whenever an artifact you control enters, you may discard a card. If you do, draw a card.", "3/2")
    private val aspiration = Cards.invent("Velkarr's Aspiration", "{3}{U}{U}", "Sorcery",
        "Draw three cards. If you control no artifacts, discard a card.")
    private val bargain = Cards.invent("Canny Bargain", "{4}{U}", "Sorcery",
        "Exchange control of target artifact you control and target artifact or creature you don't control.")
    private val bazaar = Cards.invent("Tinkerers' Bazaar", null, "Legendary Land", """
        At the beginning of your upkeep, if you control three or more artifacts, you gain 1 life.
        {T}: Add {C}.
        {4}, {T}, Sacrifice Tinkerers' Bazaar: Search your library for an artifact card, reveal it, put it into your hand, then shuffle. Activate only if you control three or more artifacts.
    """)
    private val vineKnot = Cards.invent("Vinewright's Riddleknot", "{2}", "Artifact", """
        When this artifact enters, you gain 3 life and get {E}{E}{E} (three energy counters).
        {2}{G}, Sacrifice this artifact: You gain 3 life and get {E}{E}{E}.
    """)

    private fun ScenarioPlayer.lands(land: String, count: Int) = battlefield(*Array(count) { land })
    private fun Scenario.activations(player: ScenarioPlayer, name: String): Int =
        Engine.options(state, player.id).count { it is Input.Activate && it.source == card(name) }

    // ---- Destroy

    // CR 115.1: artifacts and lands of any player, no creature
    @Test
    fun levelDestroysALand() = scenario(players = 3) {
        alice.lands("Mountain", 4)
        alice.hand(level)
        bob.battlefield(Plain.idol, Plain.bear)
        carol.battlefield("Forest")
        perform(Input.Cast(alice.id, card(level)))
        assertEquals(6, decision<Decision.Targets>().options.size, "four Mountains, the Idol and the Forest")
        answer(Answer.Targets(listOf(target("Forest"))))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            carol.graveyard has "Forest"
            bob.battlefield has Plain.idol
        }
    }

    // CR 602.2b, 113.7a: sacrificed as a cost, the ability still destroys the artifact
    @Test
    fun gremlinDestroysAnArtifact() = scenario {
        alice.battlefield(gremlin)
        alice.lands("Mountain", 3)
        bob.battlefield(Plain.golem)
        alice.activates(gremlin, target = Plain.golem)
        expect { alice.graveyard has gremlin }
        resolveAll()
        expect { bob.graveyard has Plain.golem }
    }

    // CR 608.2c, 608.2h: the artifacts are counted after the destruction, yours only
    @Test
    fun endingCountsTheArtifactsLeft() = scenario {
        alice.battlefield(Plain.golem, Plain.idol, Plain.idol)
        alice.lands("Swamp", 5)
        alice.hand(ending)
        bob.battlefield(Plain.idol)
        alice.casts(ending, target = Plain.golem)
        resolveAll()
        expect {
            alice.graveyard has Plain.golem
            alice.life shouldBe 22
        }
    }

    // CR 608.2h: the creature's controller as it last was on the battlefield, not its owner; 3 players
    @Test
    fun unmakingDamagesTheControllerNotTheOwner() = scenario(players = 3) {
        alice.battlefield(Plain.idol)
        alice.lands("Swamp", 2)
        alice.lands("Mountain", 1)
        alice.hand(unmaking)
        carol.battlefield(Plain.ogre)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(Plain.ogre), duration = Duration.Indefinitely)
        alice.casts(unmaking, target = Plain.ogre)
        resolveAll()
        expect {
            carol.graveyard has Plain.ogre
            bob.life shouldBe 17
            carol.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 608.2c: the only artifact you controlled was the creature destroyed: none is left when the condition is read
    @Test
    fun unmakingYourLastArtifactDealsNoDamage() = scenario {
        alice.battlefield(Plain.golem)
        alice.lands("Swamp", 2)
        alice.lands("Mountain", 1)
        alice.hand(unmaking)
        bob.battlefield(Plain.idol)
        alice.casts(unmaking, target = Plain.golem)
        resolveAll()
        expect {
            alice.graveyard has Plain.golem
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // CR 702.12b, 608.2c: the damage doesn't depend on the creature being destroyed
    @Test
    fun unmakingAnIndestructibleCreatureStillDealsDamage() = scenario {
        alice.battlefield(Plain.idol)
        alice.lands("Swamp", 2)
        alice.lands("Mountain", 1)
        alice.hand(unmaking)
        bob.battlefield(Plain.ogre)
        effect(bob, Mechanic.GainAbilities(listOf(Keyword.Indestructible)), on = listOf(Plain.ogre), duration = Duration.Indefinitely)
        alice.casts(unmaking, target = Plain.ogre)
        resolveAll()
        expect {
            bob.battlefield has Plain.ogre
            bob.life shouldBe 17
        }
    }

    // CR 608.2b: its target gone, nothing happens
    @Test
    fun unmakingWithoutItsTargetDealsNoDamage() = scenario {
        alice.battlefield(Plain.idol)
        alice.lands("Swamp", 2)
        alice.lands("Mountain", 1)
        alice.hand(unmaking)
        bob.battlefield(Plain.ogre)
        bob.lands("Swamp", 1)
        bob.hand(Plain.doom)
        alice.casts(unmaking, target = Plain.ogre)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect { bob.life shouldBe 20 }
    }

    // ---- Draw

    // CR 122.1: creatures with a counter are counted, not the counters; an opponent's isn't yours, and an artifact isn't a creature
    @Test
    fun arbiterDrawsForEachCreatureWithACounter() = scenario {
        alice.battlefield(Plain.bear, counters = listOf(Plain.p1p1 to 3))
        alice.battlefield(Plain.elf, counters = listOf(Plain.p1p1 to 1))
        alice.battlefield(Plain.idol, counters = listOf(Plain.p1p1 to 1))
        alice.battlefield(Plain.giant)
        alice.lands("Forest", 4)
        alice.hand(arbiter)
        alice.library("Plains", "Island", "Swamp", "Mountain")
        bob.battlefield(Plain.ogre, counters = listOf(Plain.p1p1 to 1))
        alice.casts(arbiter)
        resolveAll()
        expect { alice.hand.names shouldBe listOf<String?>("Plains", "Island") }
    }

    @Test
    fun burnBrightDrawsLosesAndGetsEnergy() = scenario {
        alice.lands("Swamp", 3)
        alice.hand(burnBright)
        alice.library("Plains", "Island", "Swamp")
        alice.casts(burnBright)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf<String?>("Plains", "Island")
            alice.life shouldBe 18
            alice.counters(CounterKind.Energy) shouldBe 2
            bob.counters(CounterKind.Energy) shouldBe 0
        }
    }

    // CR 603.6a, 602.2b
    @Test
    fun wireKnotDrawsOnEnteringAndWhenSacrificed() = scenario {
        alice.lands("Swamp", 5)
        alice.hand(wireKnot)
        alice.library("Plains", "Island", "Forest")
        alice.casts(wireKnot)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf<String?>("Plains")
            alice.life shouldBe 19
        }
        alice.activates(wireKnot)
        resolveAll()
        expect {
            alice.graveyard has wireKnot
            alice.hand.names shouldBe listOf<String?>("Plains", "Island")
            alice.life shouldBe 18
        }
    }

    // CR 608.2c: discard, then draw
    @Test
    fun prodigyDiscardsToDraw() = scenario {
        alice.battlefield(prodigy)
        alice.lands("Mountain", 2)
        alice.hand(Plain.idol, Plain.bear, Plain.ogre)
        alice.library("Plains", "Island")
        alice.casts(Plain.idol)
        resolveAll()
        may(true)
        alice.chooses(Plain.bear)
        resolveAll()
        expect {
            alice.graveyard has Plain.bear
            alice.hand.names.toSet() shouldBe setOf<String?>(Plain.ogre, "Plains")
        }
    }

    @Test
    fun prodigyDeclinedDrawsNothing() = scenario {
        alice.battlefield(prodigy)
        alice.lands("Mountain", 2)
        alice.hand(Plain.idol, Plain.bear)
        alice.library("Plains")
        alice.casts(Plain.idol)
        resolveAll()
        may(false)
        resolveAll()
        expect { alice.hand.names shouldBe listOf<String?>(Plain.bear) }
    }

    // CR 118.3, 608.2c: with no card to discard there is no draw
    @Test
    fun prodigyWithAnEmptyHandDrawsNothing() = scenario {
        alice.battlefield(prodigy)
        alice.lands("Mountain", 2)
        alice.hand(Plain.idol)
        alice.library("Plains")
        alice.casts(Plain.idol)
        resolveAll()
        if (pending is Decision.May) { may(true); resolveAll() }
        assertNull(pending)
        expect { alice.hand.size shouldBe 0 }
    }

    // CR 608.2c: the cards drawn can be discarded; an opponent's artifact doesn't count
    @Test
    fun aspirationWithoutAnArtifactDiscards() = scenario {
        alice.lands("Island", 5)
        alice.hand(aspiration)
        alice.library("Plains", "Swamp", "Forest", "Mountain")
        bob.battlefield(Plain.idol)
        alice.casts(aspiration)
        resolveAll()
        alice.chooses("Swamp")
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf<String?>("Plains", "Forest")
            alice.graveyard has "Swamp"
        }
    }

    @Test
    fun aspirationWithAnArtifactKeepsAllThree() = scenario {
        alice.battlefield(Plain.idol)
        alice.lands("Island", 5)
        alice.hand(aspiration)
        alice.library("Plains", "Swamp", "Forest", "Mountain")
        alice.casts(aspiration)
        resolveAll()
        assertNull(pending)
        expect { alice.hand.size shouldBe 3 }
    }

    // ---- Exchange

    // CR 701.12b, 611.2a: control swaps for good; 3 players: any other player's artifact or creature
    @Test
    fun bargainSwapsAnArtifactForACreature() = scenario(players = 3) {
        alice.battlefield(Plain.idol)
        alice.lands("Island", 5)
        alice.hand(bargain)
        carol.battlefield(Plain.giant)
        alice.casts(bargain, targets = listOf(Plain.idol, Plain.giant))
        resolveAll()
        expect {
            Plain.giant.controller shouldBe alice.id
            Plain.idol.controller shouldBe carol.id
        }
    }

    // CR 701.12a, 608.2b: one of the two gone: the other doesn't change hands
    @Test
    fun bargainWithOneTargetGoneExchangesNothing() = scenario {
        alice.battlefield(Plain.idol)
        alice.lands("Island", 5)
        alice.hand(bargain)
        bob.battlefield(Plain.giant)
        bob.lands("Swamp", 1)
        bob.hand(Plain.doom)
        alice.casts(bargain, targets = listOf(Plain.idol, Plain.giant))
        alice.passes()
        bob.casts(Plain.doom, target = Plain.giant)
        resolveAll()
        expect {
            bob.graveyard has Plain.giant
            Plain.idol.controller shouldBe alice.id
        }
    }

    // ---- Tinkerers' Bazaar

    // CR 603.4: three artifacts of your own, in your upkeep only
    @Test
    fun bazaarGainsLifeInYourUpkeepWithThreeArtifacts() = scenario(players = 3) {
        turn(number = 3, active = carol, step = TurnStep.End)
        alice.battlefield(bazaar, Plain.idol, Plain.idol, Plain.golem)
        alice.library("Plains", "Plains")
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 20
        }
    }

    @Test
    fun bazaarWithTwoArtifactsDoesNothing() = scenario {
        turn(number = 2, active = bob, step = TurnStep.End)
        alice.battlefield(bazaar, Plain.idol, Plain.idol)
        alice.library("Plains", "Plains")
        bob.battlefield(Plain.idol)
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { stack.isEmpty() }
        resolveAll()
        expect { alice.life shouldBe 20 }
    }

    // CR 603.4: an artifact destroyed in response: the condition is checked again as the trigger resolves
    @Test
    fun bazaarChecksTheArtifactsAgainOnResolution() = scenario {
        turn(number = 2, active = bob, step = TurnStep.End)
        alice.battlefield(bazaar, Plain.idol, Plain.idol, Plain.golem)
        alice.library("Plains", "Plains")
        bob.lands("Swamp", 1)
        bob.hand(Plain.doom)
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { stack.size shouldBe 1 }
        alice.passes()
        bob.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        expect {
            alice.graveyard has Plain.golem
            alice.life shouldBe 20
        }
    }

    // CR 602.5b, 701.23a: only an artifact card is found
    @Test
    fun bazaarFindsAnArtifact() = scenario {
        alice.battlefield(bazaar, Plain.idol, Plain.idol)
        alice.lands("Plains", 6)
        alice.hand(Plain.idol)
        alice.library("Island", Plain.bear, Plain.golem, "Swamp")
        assertEquals(1, activations(alice, bazaar), "two artifacts: only the mana ability")
        alice.casts(Plain.idol, paying = listOf("Plains", "Plains#1"))
        resolveAll()
        assertEquals(2, activations(alice, bazaar), "three artifacts: the search too")
        alice.activates(bazaar, ability = 1, paying = listOf("Plains#2", "Plains#3", "Plains#4", "Plains#5"))
        resolveAll()
        assertFails { alice.chooses(Plain.bear) }
        alice.chooses(Plain.golem)
        resolveAll()
        expect {
            alice.graveyard has bazaar
            alice.hand.names shouldBe listOf<String?>(Plain.golem)
            alice.library.size shouldBe 3
        }
    }

    // ---- Vinewright's Riddleknot

    @Test
    fun vineKnotGainsLifeAndEnergyTwice() = scenario {
        alice.lands("Forest", 5)
        alice.hand(vineKnot)
        alice.casts(vineKnot)
        resolveAll()
        expect {
            alice.life shouldBe 23
            alice.counters(CounterKind.Energy) shouldBe 3
        }
        alice.activates(vineKnot)
        resolveAll()
        expect {
            alice.graveyard has vineKnot
            alice.life shouldBe 26
            alice.counters(CounterKind.Energy) shouldBe 6
        }
    }
}
