package arcanum.engine.sets.vcube

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** VCUBE chunk 07: mana artifacts and mana lands. */
class VcubeChunk07ManaScenariosTest {
    private val charge = CounterKind.Named("charge")
    private val grail = Cards.invent("Overflowing Grail", "{0}", "Artifact", """
        Multikicker {2} (You may pay an additional {2} any number of times as you cast this spell.)
        This artifact enters with a charge counter on it for each time it was kicked.
        {T}: Add {C} for each charge counter on this artifact.
    """)
    private val candlestand = Cards.invent("Candlestand of Tolvar", "{1}", "Artifact", "{X}, {T}: Untap X target lands.")
    private val bleak = Cards.invent("Bleak Obelisk", "{2}", "Artifact", """
        This artifact doesn't untap during your untap step.
        {T}: Add {C}{C}{C}.
        {4}: Untap this artifact.
    """)
    private val slate = Cards.invent("Slate Obelisk", "{3}", "Artifact", """
        This artifact doesn't untap during your untap step.
        {T}: Add {C}{C}{C}.
        {3}: Untap this artifact.
    """)
    private val prism = Cards.invent("Fivefold Prism", "{2}", "Artifact", """
        Sunburst (This artifact enters with a charge counter on it for each color of mana spent to cast it.)
        Remove a charge counter from this artifact: Add one mana of any color.
    """)
    private val dominion = Cards.invent("Charm of Dominion", "{2}", "Artifact", """
        {T}: Add {C}.
        {T}: Add {U} or {B}. This artifact deals 1 damage to you.
    """)
    private val advancement = Cards.invent("Charm of Advancement", "{2}", "Artifact", """
        {T}: Add {C}.
        {T}: Add {W} or {U}. This artifact deals 1 damage to you.
    """)
    private val relic = Cards.invent("Confederate Relic", "{3}", "Artifact", """
        {T}: Add one mana of any color.
        {T}: Put a charge counter on this artifact.
        At the beginning of your first main phase, remove all charge counters from this artifact. Add one mana of any color for each charge counter removed this way.
    """)
    private val dreadRelic = Cards.invent("Relic of the Dread Lord", "{4}", "Artifact", """
        {T}: Add two mana in any combination of {U}, {B}, and/or {R}.
        {3}, {T}: Draw two cards, then discard a card.
    """)
    private val timberhewer = Cards.invent("Orcish Timberhewer", "{R}", "Creature — Orc",
        "{T}, Sacrifice a Forest: Add three mana in any combination of {R} and/or {G}.", "1/1")
    private val crypt = Cards.invent("Elder Crypt", null, "Land", "{T}: Add {C}{C}. This land deals 2 damage to you.")
    private val city = Cards.invent("City of Turncoats", null, "Land", """
        When you play another land, sacrifice this land.
        {T}: Add {C}{C}.
    """)
    private val canopy = Cards.invent("Skyline Canopy", null, "Land", """
        {T}, Pay 1 life: Add {G} or {W}.
        {1}, {T}, Sacrifice this land: Draw a card.
    """)
    private val archive = Cards.invent("Archive of Alendria", null, "Land", """
        {T}: Add {C}.
        {T}: Draw a card. Activate only if you have exactly seven cards in hand.
    """)
    private val grove = Cards.invent("Vc7 Grove", "{G}", "Enchantment", "{0}: You may put a land card from your hand onto the battlefield.")
    private val surveyor = Cards.invent("Vc7 Surveyor", "{G}", "Enchantment", "You may play an additional land on each of your turns.")

    private val ScenarioPlayer.colors: List<Color?> get() = pool.map { it.color }

    /** The number of the activated abilities [player] is offered of [name], mana abilities included. */
    private fun Scenario.offered(player: ScenarioPlayer, name: String): Int =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().filter { it.source == card(name) }.map { it.ability }.distinct().size

    /** Answers the colour choices, one for each mana of a combination, in order; every one must be asked. */
    private fun Scenario.colors(vararg colors: Color) = colors.forEach {
        assertTrue(pending is Decision.ChooseColor, "a colour is asked: $pending")
        answer(Answer.ColorChoice(it))
    }

    // CR 702.33c, 614.1c: one counter for each {2} paid; CR 605.1a
    @Test
    fun grailKickedTwiceMakesTwo() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(grail)
        alice.casts(grail, kicked = 2)
        resolveAll()
        expect { grail.counters(charge) shouldBe 2 }
        alice.activates(grail)
        expect { alice.colors shouldBe listOf(null, null) }
    }

    // CR 702.33c: not kicked, it enters with none and its ability adds nothing
    @Test
    fun grailUnkickedMakesNone() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(grail)
        alice.casts(grail, kicked = 0)
        resolveAll()
        expect {
            grail.zone shouldBe Zone.Battlefield
            grail.counters(charge) shouldBe 0
            alice.battlefield.names.count { it == "Island" } shouldBe 2
            alice.pool.size shouldBe 0
        }
    }

    // CR 601.2b-c, 602.2b: exactly X targets, any player's lands; lands only
    @Test
    fun candlestandUntapsExactlyXLands() = scenario(players = 3) {
        alice.battlefield("Island", "Swamp", tapped = true)
        alice.battlefield("Mountain", "Plains", candlestand)
        alice.battlefield(slate, tapped = true)
        bob.battlefield("Forest", tapped = true)
        alice.activates(candlestand, x = 2)
        val targets = decision<Decision.Targets>()
        assertEquals(2 to 2, targets.min to targets.max)
        assertFalse(targets.options.contains(target(slate)))
        answer(Answer.Targets(listOf(target("Island"), target("Forest"))))
        playOut()
        resolveAll()
        expect {
            "Island".tapped shouldBe false
            "Forest".tapped shouldBe false
            "Swamp".tapped shouldBe true
            slate.tapped shouldBe true
            candlestand.tapped shouldBe true
        }
    }

    // CR 107.3a, 601.2c: X can be 0, with no targets
    @Test
    fun candlestandForZero() = scenario {
        alice.battlefield("Island", tapped = true)
        alice.battlefield(candlestand)
        alice.activates(candlestand, x = 0)
        playOut()
        resolveAll()
        expect {
            candlestand.tapped shouldBe true
            "Island".tapped shouldBe true
        }
    }

    // CR 502.3: stays tapped through its controller's untap step; its own ability untaps it, on the Stack (it adds no mana, CR 605.1a)
    @Test
    fun bleakObeliskUntapsOnlyByItsAbility() = scenario {
        alice.battlefield(bleak, tapped = true)
        alice.battlefield("Island", "Island", "Island", "Island", tapped = true)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { bleak.tapped shouldBe true }
        alice.activates(bleak, ability = 1)
        assertEquals(1, state.stack.size)
        expect { bleak.tapped shouldBe true }
        resolveAll()
        expect { bleak.tapped shouldBe false }
        alice.activates(bleak)
        expect { alice.colors shouldBe listOf(null, null, null) }
    }

    // CR 106.4, 605.3a: its own three mana pays for untapping it
    @Test
    fun slateObeliskPaysForItsOwnUntap() = scenario {
        alice.battlefield(slate)
        alice.activates(slate)
        expect { alice.pool.size shouldBe 3 }
        alice.activates(slate, ability = 1)
        playOut()
        resolveAll()
        expect {
            slate.tapped shouldBe false
            alice.pool.size shouldBe 0
        }
        alice.activates(slate)
        expect { alice.pool.size shouldBe 3 }
    }

    // CR 502.3
    @Test
    fun slateObeliskStaysTappedInTheUntapStep() = scenario {
        alice.battlefield(slate, tapped = true)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { slate.tapped shouldBe true }
    }

    // CR 702.44a: one for each colour spent, not for each mana; the counters are spent for mana without tapping
    @Test
    fun prismCountsColorsSpent() = scenario {
        alice.battlefield("Island", "Swamp")
        alice.hand(prism)
        alice.casts(prism)
        resolveAll()
        expect { prism.counters(charge) shouldBe 2 }
        alice.activates(prism, color = Color.Green)
        alice.activates(prism, color = Color.Red)
        expect {
            alice.colors shouldBe listOf(Color.Green, Color.Red)
            prism.counters(charge) shouldBe 0
            prism.tapped shouldBe false
        }
    }

    // CR 702.44a-b: two mana of one colour is one counter
    @Test
    fun prismOfOneColor() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(prism)
        alice.casts(prism)
        resolveAll()
        expect { prism.counters(charge) shouldBe 1 }
    }

    // CR 702.44b: colourless mana gives none
    @Test
    fun prismOfColorlessManaHasNone() = scenario {
        alice.battlefield(crypt)
        alice.hand(prism)
        alice.casts(prism)
        resolveAll()
        expect {
            prism.zone shouldBe Zone.Battlefield
            prism.counters(charge) shouldBe 0
        }
    }

    // CR 605.3b, 120.3: only the coloured ability hurts, only its controller, at once; both use the one tap
    @Test
    fun charmsHurtOnlyForColors() = scenario(players = 3) {
        alice.battlefield(dominion, advancement)
        alice.activates(dominion, ability = 1, color = Color.Black)
        alice.activates(advancement, ability = 0)
        expect {
            alice.colors shouldBe listOf(Color.Black, null)
            alice.life shouldBe 19
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
        assertEquals(0, offered(alice, dominion))
        assertEquals(0, offered(alice, advancement))
    }

    // CR 605.1b: the trigger isn't a mana ability (nothing about mana triggers it), so it uses the Stack; CR 106.1b: each mana's colour is its
    // own choice; CR 106.4: the mana is gone as the phase ends
    @Test
    fun relicPaysItsCountersOutInTheFirstMainPhase() = scenario(players = 3) {
        alice.battlefield(relic, counters = listOf(charge to 2))
        turn(step = TurnStep.Upkeep)
        advanceTo(TurnStep.PrecombatMain)
        assertEquals(1, state.stack.size)
        expect {
            relic.counters(charge) shouldBe 2
            alice.pool.size shouldBe 0
        }
        // another counter in response counts too: the number is what is removed as it resolves (CR 608.2c)
        alice.activates(relic, ability = 1)
        resolve()
        expect { relic.counters(charge) shouldBe 3 }
        resolve()
        colors(Color.Red, Color.Green, Color.Red)
        expect {
            relic.counters(charge) shouldBe 0
            alice.colors shouldBe listOf(Color.Red, Color.Green, Color.Red)
        }
        advanceTo(TurnStep.BeginningOfCombat)
        expect { alice.pool.size shouldBe 0 }
    }

    // CR 505.1a: not in the second main phase, nor in another player's
    @Test
    fun relicKeepsItsCountersOutsideItsControllersFirstMainPhase() = scenario(players = 3) {
        alice.battlefield(relic)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.activates(relic, ability = 1)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        expect { relic.counters(charge) shouldBe 1 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertTrue(state.stack.isEmpty())
        expect { relic.counters(charge) shouldBe 1 }
    }

    // CR 609.3: with no counters it adds nothing and asks nothing
    @Test
    fun relicWithoutCountersAddsNothing() = scenario {
        alice.battlefield(relic)
        turn(step = TurnStep.Upkeep)
        advanceTo(TurnStep.PrecombatMain)
        assertEquals(1, state.stack.size)
        resolve()
        assertEquals(null, pending)
        expect { alice.pool.size shouldBe 0 }
    }

    // CR 106.1b: each of the two its own colour, of the three only; CR 605.3b: not on the Stack
    @Test
    fun dreadRelicMixesItsColors() = scenario {
        alice.battlefield(dreadRelic)
        alice.activates(dreadRelic)
        assertEquals(setOf(Color.Blue, Color.Black, Color.Red), decision<Decision.ChooseColor>().among.toSet())
        colors(Color.Blue, Color.Red)
        assertTrue(state.stack.isEmpty())
        expect { alice.colors shouldBe listOf(Color.Blue, Color.Red) }
    }

    // CR 701.21a: a Forest its controller controls, as a cost; CR 106.1b
    @Test
    fun timberhewerTurnsAForestIntoThreeMana() = scenario {
        alice.battlefield("Forest", "Mountain", timberhewer)
        bob.battlefield("Swamp")
        alice.activates(timberhewer)
        colors(Color.Red, Color.Green, Color.Red)
        expect {
            alice.graveyard has "Forest"
            alice.battlefield has "Mountain"
            alice.colors shouldBe listOf(Color.Red, Color.Green, Color.Red)
        }
    }

    // CR 302.6: its {T} ability waits while it is summoning sick; CR 118.3: nor can it be used without a Forest
    @Test
    fun timberhewerNeedsAForestAndNoSickness() {
        scenario {
            alice.battlefield("Forest")
            alice.battlefield(timberhewer, sick = true)
            assertEquals(0, offered(alice, timberhewer))
        }
        scenario {
            alice.battlefield("Mountain", timberhewer)
            assertEquals(0, offered(alice, timberhewer))
        }
    }

    // CR 605.3b, 120.3
    @Test
    fun cryptHurtsItsController() = scenario(players = 3) {
        alice.battlefield(crypt)
        alice.activates(crypt)
        expect {
            alice.colors shouldBe listOf(null, null)
            alice.life shouldBe 18
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 305.1, 603.3: playing another land triggers it, on the Stack: it can still be tapped for mana in response
    @Test
    fun cityFallsWhenAnotherLandIsPlayed() = scenario {
        alice.battlefield(city)
        alice.hand("Island")
        alice.plays("Island")
        assertEquals(1, state.stack.size)
        alice.activates(city)
        expect { alice.pool.size shouldBe 2 }
        resolveAll()
        expect {
            alice.graveyard has city
            alice.battlefield has "Island"
        }
    }

    // CR 305.4: a land put onto the battlefield isn't played
    @Test
    fun cityStaysWhenALandIsPutOntoTheBattlefield() = scenario {
        alice.battlefield(city, grove)
        alice.hand("Island", "Swamp")
        alice.activates(grove)
        playOut("Island")
        resolveAll()
        expect {
            alice.battlefield has "Island"
            alice.battlefield has city
        }
    }

    // CR 603.2: itself played, it isn't "another"; another player's land isn't one "you" play
    @Test
    fun cityStaysForItselfAndOtherPlayersLands() = scenario(players = 3) {
        alice.hand(city)
        bob.hand("Island")
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest")
        carol.library("Forest", "Forest")
        alice.plays(city)
        assertTrue(state.stack.isEmpty())
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.plays("Island")
        assertTrue(state.stack.isEmpty())
        expect { alice.battlefield has city }
    }

    // CR 603.2: a second one played is another land for the first alone
    @Test
    fun aSecondCityReplacesTheFirst() = scenario {
        alice.battlefield(surveyor)
        alice.hand(city, city)
        alice.plays(city)
        alice.plays(city)
        assertEquals(1, state.stack.size)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == city } shouldBe 1
            alice.graveyard has city
        }
    }

    // CR 119.4, 605.1a: the life is a cost of the mana ability
    @Test
    fun canopyPaysLifeForMana() = scenario {
        alice.battlefield(canopy)
        alice.activates(canopy, color = Color.White)
        expect {
            alice.colors shouldBe listOf(Color.White)
            alice.life shouldBe 19
        }
    }

    // CR 602.2b: the sacrifice ability taps it, so it can't pay for its own {1}
    @Test
    fun canopyDrawsForItself() = scenario {
        alice.battlefield(canopy, "Island")
        alice.library("Swamp")
        alice.activates(canopy, ability = 1)
        resolveAll()
        expect {
            alice.hand has "Swamp"
            alice.graveyard has canopy
            "Island".tapped shouldBe true
            alice.life shouldBe 20
        }
    }

    // CR 602.5: the draw is offered at exactly seven cards, not at six or eight
    @Test
    fun archiveDrawsAtExactlySeven() {
        for ((cards, abilities) in listOf(6 to 1, 7 to 2, 8 to 1)) scenario {
            alice.battlefield(archive)
            alice.hand(*Array(cards) { "Island" })
            alice.library("Swamp", "Swamp")
            assertEquals(abilities, offered(alice, archive), "$cards cards in hand")
            if (cards == 7) {
                alice.activates(archive, ability = 1)
                resolveAll()
                expect { alice.hand has "Swamp" }
            }
        }
    }
}
