package arcanum.engine.sets.khm

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.foretell.Foretell
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * KHM chunk 01: foretell, part 1 (CR 702.143): foretelling cheaper and on any turn, spells that check they were foretold (CR 702.143c),
 * an X in a foretell cost, exile until this leaves, an upkeep trigger that works from the graveyard, "the difference" of a discard, and
 * the next creatures entering as copies. Invented cards with the real cards' oracle text.
 */
class KhmChunk01ForetellScenariosTest {
    private val reminder = "(During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)"
    private val bear = Cards.invent("Khm01 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm01 Plain Ogre", "{2}{G}", "Creature — Ogre", "", "4/4")
    private val giant = Cards.invent("Khm01 Plain Giant", "{2}{R}", "Creature — Giant", "", "3/3")
    private val salve = Cards.invent("Khm01 Plain Salve", "{0}", "Instant", "You gain 3 life.")

    private val cosmosCharger = Cards.invent("Starfield Courser", "{3}{U}", "Creature — Horse Spirit", """
        Flash
        Flying
        Foretelling cards from your hand costs {1} less and can be done on any player's turn.
        Foretell {2}{U} $reminder
    """, "3/3")
    private val gloriousProtector = Cards.invent("Radiant Warden", "{2}{W}{W}", "Creature — Angel Cleric", """
        Flash
        Flying
        When this creature enters, you may exile any number of non-Angel creatures you control until this creature leaves the battlefield.
        Foretell {2}{W}
    """, "3/4")
    private val hauntingVoyage = Cards.invent("Spectral Passage", "{4}{B}{B}", "Sorcery", """
        Choose a creature type. Return up to two creature cards of that type from your graveyard to the battlefield. If this spell was foretold, return all creature cards of that type from your graveyard to the battlefield instead.
        Foretell {5}{B}{B} $reminder
    """)
    private val mysticReflection = Cards.invent("Mirrored Omen", "{1}{U}", "Instant", """
        Choose target nonlegendary creature. The next time one or more creatures or planeswalkers enter this turn, they enter as copies of the chosen creature.
        Foretell {U} $reminder
    """)
    private val poisonTheCup = Cards.invent("Tainted Goblet", "{1}{B}{B}", "Instant", """
        Destroy target creature. If this spell was foretold, scry 2.
        Foretell {1}{B} $reminder
    """)
    private val quakebringer = Cards.invent("Tremor Herald", "{3}{R}{R}", "Creature — Giant Berserker", """
        Your opponents can't gain life.
        At the beginning of your upkeep, Tremor Herald deals 2 damage to each opponent. This ability triggers only if Tremor Herald is on the battlefield or if Tremor Herald is in your graveyard and you control a Giant.
        Foretell {2}{R}{R}
    """, "5/4")
    private val skullRaid = Cards.invent("Cranial Plunder", "{3}{B}", "Sorcery", """
        Target opponent discards two cards. If fewer than two cards were discarded this way, you draw cards equal to the difference.
        Foretell {1}{B} $reminder
    """)
    private val starnheimUnleashed = Cards.invent("Valkyrie Outpouring", "{2}{W}{W}", "Sorcery", """
        Create a 4/4 white Angel Warrior creature token with flying and vigilance. If this spell was foretold, create X of those tokens instead.
        Foretell {X}{X}{W} $reminder
    """)
    private val auguryRaven = Cards.invent("Omen Rook", "{3}{U}", "Creature — Bird", """
        Flying
        Foretell {1}{U} $reminder
    """, "3/3")
    private val doomskarTitan = Cards.invent("Ruinsky Colossus", "{4}{R}{R}", "Creature — Giant Berserker", """
        When this creature enters, creatures you control get +1/+0 and gain haste until end of turn.
        Foretell {4}{R} $reminder
    """, "4/4")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }
    private fun Scenario.foretellActions(player: ScenarioPlayer) =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().filter { it.ability == Foretell.RULE }
    private fun Scenario.castsOf(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }

    // ---- Foretelling itself

    // CR 702.143a, 601.2f: {2} less {1}; CR 116.2h: allowed on another player's turn while its controller has priority
    @Test
    fun cosmosChargerForetellsForOneOnAnOpponentsTurn() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(cosmosCharger, "Island")
        alice.hand(auguryRaven)
        assertEquals(1, foretellActions(alice).size)
        alice.takesSpecialAction(auguryRaven, "foretell", paying = listOf("Island"))
        expect { auguryRaven.zone shouldBe Zone.Exile }
    }

    // CR 702.143a: "from your hand": another player's foretelling still costs {2}, and only during their own turn
    @Test
    fun cosmosChargerLeavesOtherPlayersForetellingAlone() = scenario(players = 3) {
        alice.battlefield(cosmosCharger)
        bob.battlefield("Island")
        carol.battlefield("Island", "Island")
        bob.hand(auguryRaven)
        carol.hand(skullRaid)
        alice.passes()
        assertTrue(foretellActions(bob).isEmpty(), "bob pays {2} with one land, on alice's turn")
        bob.passes()
        assertTrue(foretellActions(carol).isEmpty(), "not carol's turn")
    }

    // CR 702.143a: foretold, then cast on a later turn for its foretell cost {1}{U}, as a creature at sorcery speed
    @Test
    fun auguryRavenIsCastForItsForetellCostOnALaterTurn() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(auguryRaven)
        libraries()
        alice.takesSpecialAction(auguryRaven, "foretell", paying = listOf("Island", "Island"))
        assertTrue(castsOf(alice, auguryRaven).isEmpty(), "not in the turn it was foretold")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(1, castsOf(alice, auguryRaven).size)
        alice.casts(auguryRaven)
        allPass()
        expect { auguryRaven.zone shouldBe Zone.Battlefield }
    }

    // ---- "If this spell was foretold"

    // CR 702.143c, 107.3: cast for {X}{X}{W} with X = 2: two tokens
    @Test
    fun starnheimUnleashedForetoldMakesXTokens() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(starnheimUnleashed)
        libraries()
        alice.takesSpecialAction(starnheimUnleashed, "foretell", paying = listOf("Plains", "Plains"))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.casts(starnheimUnleashed, x = 2)
        allPass()
        expect { alice.battlefield.names.count { it == "Angel Warrior Token" } shouldBe 2 }
    }

    // CR 702.143c: cast from the hand it wasn't foretold: one token
    @Test
    fun starnheimUnleashedFromHandMakesOneToken() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(starnheimUnleashed)
        alice.casts(starnheimUnleashed)
        allPass()
        expect { alice.battlefield.names.count { it == "Angel Warrior Token" } shouldBe 1 }
    }

    // CR 702.143c: foretold, it scries 2; CR 701.22a
    @Test
    fun poisonTheCupForetoldScries() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        bob.battlefield(bear)
        alice.hand(poisonTheCup)
        libraries()
        alice.takesSpecialAction(poisonTheCup, "foretell", paying = listOf("Swamp", "Swamp"))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.casts(poisonTheCup, target = bear)
        allPass()
        assertTrue(pending is arcanum.engine.decision.Decision.ChooseObjects, "scry 2 asks which cards go to the bottom: $pending")
        answer(arcanum.engine.decision.Answer.Objects(emptyList()))
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // CR 702.143c: from the hand, no scry
    @Test
    fun poisonTheCupFromHandDoesNotScry() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        bob.battlefield(bear)
        alice.hand(poisonTheCup)
        libraries()
        alice.casts(poisonTheCup, target = bear)
        allPass()
        assertEquals(null, pending)
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // CR 702.143c: foretold, every creature card of the chosen type returns; CR 205.3m
    @Test
    fun hauntingVoyageForetoldReturnsAll() = scenario {
        alice.battlefield(*Array(7) { "Swamp" })
        alice.graveyard(bear, bear, bear, ogre)
        alice.hand(hauntingVoyage)
        libraries()
        alice.takesSpecialAction(hauntingVoyage, "foretell", paying = listOf("Swamp", "Swamp"))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.casts(hauntingVoyage)
        allPass()
        answer(arcanum.engine.decision.Answer.SubtypeChoice(arcanum.api.Subtype("Bear")))
        expect {
            alice.battlefield.names.count { it == bear } shouldBe 3
            alice.graveyard has ogre
        }
    }

    // CR 609.3: not foretold, up to two of them
    @Test
    fun hauntingVoyageFromHandReturnsUpToTwo() = scenario {
        alice.battlefield(*Array(6) { "Swamp" })
        alice.graveyard(bear, bear, bear)
        alice.hand(hauntingVoyage)
        alice.casts(hauntingVoyage)
        allPass()
        answer(arcanum.engine.decision.Answer.SubtypeChoice(arcanum.api.Subtype("Bear")))
        val chooser = pending as arcanum.engine.decision.Decision.ChooseObjects
        assertEquals(2, chooser.max)
        answer(arcanum.engine.decision.Answer.Objects(chooser.options.take(2)))
        expect {
            alice.battlefield.names.count { it == bear } shouldBe 2
            alice.graveyard.names.count { it == bear } shouldBe 1
        }
    }

    // ---- Glorious Protector

    // CR 610.3: the chosen creatures are exiled until it leaves, then return; an Angel isn't offered
    @Test
    fun gloriousProtectorExilesUntilItLeaves() = scenario {
        alice.battlefield(bear, ogre, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield("Swamp", "Swamp")
        bob.hand(doom)
        alice.hand(gloriousProtector)
        alice.casts(gloriousProtector)
        allPass()
        resolveAll()
        val chooser = pending as arcanum.engine.decision.Decision.ChooseObjects
        assertEquals(setOf(card(bear), card(ogre)), chooser.options.toSet())
        answer(arcanum.engine.decision.Answer.Objects(listOf(card(bear), card(ogre))))
        expect {
            bear.zone shouldBe Zone.Exile
            ogre.zone shouldBe Zone.Exile
        }
        alice.passes()
        bob.casts(doom, target = gloriousProtector)
        allPass()
        expect {
            gloriousProtector.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
            ogre.zone shouldBe Zone.Battlefield
        }
    }
    private val doom = Cards.invent("Khm01 Plain Doom", "{1}{B}", "Instant", "Destroy target creature.")

    // ---- Quakebringer

    // CR 113.6, 603.2: from the graveyard it triggers while you control a Giant; damage to each opponent (CR 120.3); not without one
    @Test
    fun quakebringerTriggersFromTheGraveyardOnlyWithAGiant() = scenario(players = 3) {
        alice.graveyard(quakebringer)
        alice.battlefield(giant)
        libraries()
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    @Test
    fun quakebringerInTheGraveyardWithoutAGiantDoesNothing() = scenario(players = 3) {
        alice.graveyard(quakebringer)
        alice.battlefield(bear)
        libraries()
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 119.7: opponents can't gain life; you still can
    @Test
    fun quakebringerStopsOpponentsGainingLife() = scenario(players = 3) {
        alice.battlefield(quakebringer)
        alice.hand(salve)
        bob.hand(salve)
        alice.casts(salve)
        allPass()
        alice.passes()
        bob.casts(salve)
        allPass()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 20
        }
    }

    // ---- Skull Raid

    // CR 701.9a: one card discarded of two: you draw the difference, one
    @Test
    fun skullRaidDrawsTheDifference() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(skullRaid)
        alice.library("Island", "Island")
        bob.hand(bear)
        alice.casts(skullRaid, target = "bob")
        allPass()
        expect {
            bob.graveyard has bear
            alice.hand.size shouldBe 1
        }
    }

    // two discarded: nothing drawn
    @Test
    fun skullRaidDrawsNothingWhenTwoAreDiscarded() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(skullRaid)
        alice.library("Island", "Island")
        bob.hand(bear, ogre)
        alice.casts(skullRaid, target = "bob")
        allPass()
        expect {
            bob.hand.size shouldBe 0
            alice.hand.size shouldBe 0
        }
    }

    // ---- Mystic Reflection

    // CR 614.1c, 616.1, 707.2: the next creatures entering, under any player's control, are copies; the effect is used up after that event
    @Test
    fun mysticReflectionMakesTheNextEnteringCreaturesCopies() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(bear, "Island", "Island")
        bob.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(mysticReflection)
        bob.hand(ogre, cub)
        alice.casts(mysticReflection, target = bear)
        allPass()
        bob.casts(ogre)
        allPass()
        bob.casts(cub)
        allPass()
        expect {
            ogre.power shouldBe 2
            ogre.subtypes shouldBe listOf(arcanum.api.Subtype("Bear"))
            ogre.controller shouldBe bob.id
            cub.power shouldBe 1
        }
    }
    private val cub = Cards.invent("Khm01 Plain Cub", "{G}", "Creature — Bear", "", "1/1")

    // ---- Doomskar Titan

    // CR 611.2c: creatures you control as it resolves get +1/+0 and haste
    @Test
    fun doomskarTitanPumpsAndHastes() = scenario {
        alice.battlefield(bear, *Array(6) { "Mountain" })
        alice.hand(doomskarTitan)
        alice.casts(doomskarTitan)
        allPass()
        resolveAll()
        expect {
            bear.power shouldBe 3
            doomskarTitan.power shouldBe 5
            bear hasKeyword arcanum.api.Keyword.Haste.kind
            doomskarTitan hasKeyword arcanum.api.Keyword.Haste.kind
        }
    }
}
