package arcanum.engine.sets.pcube

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.suspends
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Peasant Cube chunk 03: other ways to cast and return. */
class PcubeChunk03CastAndReturnScenariosTest {
    private val wyrm = Cards.inventFaces("Adventure",
        face("Geode Wyrm", "{4}{R}{R}", "Creature — Dragon", "Flying, haste", "4/4", null, null),
        face("Shatterstar Shard", "{4}{R}", "Sorcery — Adventure",
            "Shatterstar Shard deals 4 damage divided as you choose among any number of targets. (Then exile this card. You may cast the creature later from exile.)",
            null, null, null))
    private val vigil = Cards.invent("Vigil of Nine Lids", "{4}{W}{W}", "Creature — Alien Eye", """
        Flying
        When this creature enters, exile up to one target tapped creature.
        Suspend 5—{1}{W} (Rather than cast this card from your hand, you may pay {1}{W} and exile it with five time counters on it. At the beginning of your upkeep, remove a time counter. When the last is removed, you may cast it without paying its mana cost. It has haste.)
    """, "6/6")
    private val legionary = Cards.invent("Dissonant Legionary", "{4}{R}", "Creature — Astartes Warrior", """
        Cascade (When you cast this spell, exile cards from the top of your library until you exile a nonland card that costs less. You may cast it without paying its mana cost. Put the exiled cards on the bottom in a random order.)
        Sonic Blaster — When this creature enters, it deals damage equal to the number of spells you've cast this turn to any target.
    """, "3/2")
    private val slowfuse = Cards.invent("Slowfuse Bolt", "{2}{R}", "Sorcery", """
        Slowfuse Bolt deals 3 damage to any target.
        Suspend 1—{R} (Rather than cast this card from your hand, you may pay {R} and exile it with a time counter on it. At the beginning of your upkeep, remove a time counter. When the last is removed, you may cast it without paying its mana cost.)
    """)
    private val oracle = Cards.invent("Driftfin Oracle", "{4}{U}", "Creature — Elemental", """
        Flying
        When this creature enters, draw two cards.
        Evoke {2}{U} (You may cast this spell for its evoke cost. If you do, it's sacrificed when it enters.)
    """, "2/2")
    private val gullet = Cards.invent("Gloamgullet", "{4}{B}", "Creature — Elemental", """
        Fear (This creature can't be blocked except by artifact creatures and/or black creatures.)
        When this creature enters, destroy target nonartifact, nonblack creature.
        Evoke {1}{B} (You may cast this spell for its evoke cost. If you do, it's sacrificed when it enters.)
    """, "3/2")
    private val bounty = Cards.invent("Den Mother's Bounty", "{3}{G}{G}", "Sorcery", """
        Create two 2/2 green Bear creature tokens.
        Threshold — Create four 2/2 green Bear creature tokens instead if there are seven or more cards in your graveyard.
        Flashback {5}{G}{G} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
    """)
    private val chorus = Cards.invent("Seedling Chorus", "{1}{G}", "Instant", """
        Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)
        Buyback {3} (You may pay an additional {3} as you cast this spell. If you do, put this card into your hand as it resolves.)
        Create a 1/1 green Saproling creature token.
    """)
    private val engine = Cards.invent("Start the Blue Engine", "{1}{U}", "Sorcery", """
        Surveil 2, then draw a card. You may planeswalk. (To surveil 2, look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        Jump-start (You may cast this card from your graveyard by discarding a card in addition to paying its other costs. Then exile this card.)
    """)
    private val praetor = Cards.invent("Reawakened Praetor", "{1}{B}", "Artifact Creature — Necron", """
        Flying
        Dynastic Codes — When this creature enters from a graveyard, you draw two cards and you lose 2 life.
        Unearth {4}{B} ({4}{B}: Return this card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)
    """, "2/1")
    private val corsairs = Cards.invent("Saltcoast Corsairs", "{2}{R}", "Creature — Human Pirate", """
        Trample
        Whenever this creature attacks, it gets +1/+0 until end of turn for each land defending player controls.
        Encore {4}{R}{R} ({4}{R}{R}, Exile this card from your graveyard: For each opponent, create a token copy that attacks that opponent this turn if able. They gain haste. Sacrifice them at the beginning of the next end step. Activate only as a sorcery.)
    """, "0/3")
    private val emeric = Cards.invent("Emeric Vale, Cunning Magnate", "{4}{U}", "Legendary Creature — Human Artificer Villain",
        "When Emeric Vale enters, you may cast target artifact, instant, or sorcery card with mana value 4 or less from your graveyard without paying its mana cost. If that spell would be put into your graveyard, exile it instead.", "3/4")

    private val cub = Cards.invent("Plain Cub P03", "{1}{G}", "Creature — Bear", "", "2/2")
    private val yak = Cards.invent("Furrow Yak P03", "{2}{W}", "Creature — Ox", "", "2/4")
    private val imp = Cards.invent("Cellar Imp P03", "{1}{B}", "Creature — Imp", "", "1/1")
    private val golem = Cards.invent("Tin Golem P03", "{4}", "Artifact Creature — Golem", "", "3/3")
    private val idol = Cards.invent("Brass Idol P03", "{5}", "Artifact")
    private val spark = Cards.invent("Cheap Spark P03", "{R}", "Instant", "Cheap Spark P03 deals 1 damage to any target.")
    private val slay = Cards.invent("Quick End P03", "{W}", "Instant", "Destroy target creature.")
    private val lantern = Cards.invent("Cold Lantern P03", "{2}", "Artifact",
        "{T}: Put target creature card from a graveyard onto the battlefield under your control.")

    private fun lands(name: String, count: Int) = Array(count) { name }

    private fun Scenario.fillLibraries(vararg players: ScenarioPlayer) = players.forEach { it.library(*lands("Forest", 8)) }

    private fun Scenario.count(player: ScenarioPlayer, name: String): Int = player.battlefield.names.count { it == name }

    /** Passes until a trigger asks for its targets. */
    private fun Scenario.untilTargets(): Decision.Targets {
        repeat(10) { if (pending == null) allPass() }
        return decision<Decision.Targets>()
    }

    // ---- The Adventure, then the creature

    // CR 601.2d, 716.3d: 2 to a creature and 2 to a player; the card is exiled and its creature cast from there
    @Test
    fun theWyrmsShardIsDividedAndTheWyrmFollows() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 11))
        alice.hand(wyrm)
        bob.battlefield(cub)
        alice.casts(wyrm, way = CastWay(face = 1))
        answer(Answer.Targets(listOf(target(cub), target("carol"))))
        answer(Answer.Division(listOf(Share(target(cub), 2), Share(target("carol"), 2))))
        playOut()
        expect {
            bob.graveyard has cub
            carol.life shouldBe 18
            alice.exile has wyrm
        }
        alice.casts(wyrm, way = permitted(wyrm))
        playOut()
        expect {
            alice.battlefield has wyrm
            wyrm hasKeyword Keyword.Haste
        }
    }

    // ---- Exile a tapped creature, or none

    // CR 115.1d, 115.10a: any player's tapped creature, its controller's too; an untapped one is no target
    @Test
    fun theVigilExilesATappedCreature() = scenario {
        alice.battlefield(*lands("Plains", 6))
        alice.battlefield(cub, tapped = true)
        alice.hand(vigil)
        bob.battlefield(yak, tapped = true)
        bob.battlefield(golem)
        alice.casts(vigil)
        val asked = untilTargets()
        assertEquals(0, asked.min)
        assertEquals(setOf(target(cub), target(yak)), asked.options.toSet())
        playOut(yak)
        expect {
            bob.exile.names shouldBe listOf(yak)
            alice.battlefield has cub
            bob.battlefield has golem
        }
    }

    // CR 702.62a: its last time counter gone it is cast for nothing, has haste, and its enters trigger works
    @Test
    fun theVigilComesOutOfSuspendWithHaste() = scenario {
        put(alice, listOf(vigil), Zone.Exile, counters = listOf(CounterKind.Time to 1))
        bob.battlefield(yak, tapped = true)
        beginStep(TurnStep.Upkeep, active = alice)
        playOut(yak)
        expect {
            alice.battlefield has vigil
            vigil hasKeyword Keyword.Haste
            bob.exile has yak
        }
    }

    // ---- Damage for the spells cast this turn

    // CR 601.2i, 702.85a: its own cast counts; cascading through lands alone casts nothing
    @Test
    fun theLegionaryCountsItself() = scenario {
        alice.battlefield(*lands("Mountain", 5))
        alice.hand(legionary)
        alice.library("Forest", "Forest", "Forest")
        alice.casts(legionary)
        playOut("bob")
        expect {
            alice.battlefield has legionary
            bob.life shouldBe 19
        }
    }

    // CR 702.85a, 608.2h: the spell it cascaded into was cast too, and resolved first
    @Test
    fun theLegionaryCountsTheCascadedSpell() = scenario {
        alice.battlefield(*lands("Mountain", 5))
        alice.hand(legionary)
        alice.library("Forest", cub, "Forest")
        alice.casts(legionary)
        playOut("bob")
        expect {
            alice.battlefield has cub
            bob.life shouldBe 18
        }
    }

    // CR 109.5: "you've cast": Alice's earlier spell counts, Bob's doesn't
    @Test
    fun theLegionaryCountsOnlyItsControllersSpells() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 6))
        alice.hand(spark, legionary)
        alice.library("Forest", "Forest")
        bob.battlefield("Mountain")
        bob.hand(spark)
        alice.casts(spark, target = "bob")
        alice.passes()
        bob.casts(spark, target = "alice")
        playOut()
        alice.casts(legionary)
        playOut("carol")
        expect {
            alice.life shouldBe 19
            bob.life shouldBe 19
            carol.life shouldBe 18
        }
    }

    // CR 608.2h: counted as the trigger resolves: a spell cast in response to it counts
    @Test
    fun theLegionaryCountsASpellCastInResponse() = scenario {
        alice.battlefield(*lands("Mountain", 6))
        alice.hand(spark, legionary)
        alice.library("Forest", "Forest")
        alice.casts(legionary)
        untilTargets()
        answer(Answer.Targets(listOf(target("bob"))))
        alice.casts(spark, target = "bob")
        playOut()
        expect { bob.life shouldBe 17 }
    }

    // CR 120.8: put onto the battlefield with no spell cast this turn, it deals no damage
    @Test
    fun theLegionaryDealsNothingWhenNoSpellWasCast() = scenario {
        alice.battlefield(lantern)
        alice.graveyard(legionary)
        alice.activates(lantern, target = legionary)
        playOut("bob")
        expect {
            alice.battlefield has legionary
            bob.life shouldBe 20
        }
    }

    // ---- Suspend 1

    // CR 702.62a, 116.2f: exiled with one time counter, cast without paying in its owner's next upkeep, its target chosen then
    @Test
    fun theSlowfuseBoltGoesOffNextUpkeep() = scenario {
        fillLibraries(alice, bob)
        alice.battlefield("Mountain")
        alice.hand(slowfuse)
        suspends(slowfuse)
        expect {
            alice.exile has slowfuse
            slowfuse.counters(CounterKind.Time) shouldBe 1
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { bob.life shouldBe 20 }
        playOut("bob")
        expect {
            bob.life shouldBe 17
            alice.graveyard has slowfuse
            "Mountain".tapped shouldBe false
        }
    }

    // ---- Evoke

    // CR 702.74a, 603.3b: sacrificed, and its enters trigger still draws
    @Test
    fun theEvokedOracleDrawsAndIsSacrificed() = scenario {
        fillLibraries(alice)
        alice.battlefield(*lands("Island", 3))
        alice.hand(oracle)
        alice.casts(oracle, way = alternativeOf(oracle, Keyword.Evoke.Kind))
        playOut()
        expect {
            alice.graveyard has oracle
            alice.hand.size shouldBe 2
        }
    }

    // CR 702.74a, 115.1: an artifact creature or a black one is no target
    @Test
    fun theEvokedGulletDestroysANonartifactNonblackCreature() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(gullet)
        bob.battlefield(cub, yak, golem, imp)
        alice.casts(gullet, way = alternativeOf(gullet, Keyword.Evoke.Kind))
        playOut()
        assertEquals(setOf(target(cub), target(yak)), decision<Decision.Targets>().options.toSet())
        playOut(cub)
        expect {
            alice.graveyard has gullet
            bob.graveyard.names shouldBe listOf(cub)
            bob.battlefield.size shouldBe 3
        }
    }

    // ---- Threshold in place of the usual tokens

    private fun bountyFromHand(cardsInGraveyard: Int, bears: Int) = scenario {
        alice.battlefield(*lands("Forest", 5))
        alice.hand(bounty)
        alice.graveyard(*lands("Swamp", cardsInGraveyard))
        alice.casts(bounty)
        playOut()
        expect {
            count(alice, "Bear Token") shouldBe bears
            alice.graveyard has bounty
        }
    }

    // CR 608.2n: it goes to the graveyard only after it has resolved, so it isn't the seventh card
    @Test
    fun theBountyIsNotItsOwnSeventhCard() = bountyFromHand(cardsInGraveyard = 6, bears = 2)

    // CR 608.2c: four in place of the two
    @Test
    fun theBountyMakesFourWithThreshold() = bountyFromHand(cardsInGraveyard = 7, bears = 4)

    // CR 702.34a, 601.2a: cast from the graveyard it has left it: the other six cards are too few; then it is exiled
    @Test
    fun theFlashedBackBountyHasLeftTheGraveyard() = scenario {
        alice.battlefield(*lands("Forest", 7))
        alice.graveyard(bounty, *lands("Swamp", 6))
        alice.casts(bounty)
        playOut()
        expect {
            count(alice, "Bear Token") shouldBe 2
            alice.exile has bounty
        }
    }

    // ---- Convoke paying for buyback

    // CR 702.51a, 702.27a, 601.2f: creatures pay for the buyback cost too, it is part of the total cost
    @Test
    fun creaturesPayForTheChorusAndItsBuyback() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.battlefield(cub, yak, golem, sick = true)
        alice.hand(chorus)
        alice.casts(chorus, kicked = 1, paying = listOf("Forest", "Forest", cub, yak, golem))
        playOut()
        expect {
            alice.hand.names shouldBe listOf(chorus)
            count(alice, "Saproling Token") shouldBe 1
            cub.tapped shouldBe true
            yak.tapped shouldBe true
            golem.tapped shouldBe true
        }
    }

    // ---- Surveil, draw, and no planeswalking

    // CR 701.25a, 608.2c, 701.31a, 608.2d: the surveil first, then the draw; nobody can planeswalk here, so nothing more is asked
    @Test
    fun theBlueEngineSurveilsDrawsAndAsksNothingElse() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(engine)
        alice.library(cub, "Forest", "Plains")
        alice.casts(engine)
        allPass()
        alice.chooses(cub)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.hand.names shouldBe listOf("Forest")
            alice.graveyard has cub
            alice.graveyard has engine
            alice.library.names shouldBe listOf("Plains")
        }
    }

    // CR 702.133a: a card discarded to cast it from the graveyard; it is exiled
    @Test
    fun theBlueEngineJumpStarts() = scenario {
        alice.battlefield("Island", "Island")
        alice.graveyard(engine)
        alice.hand("Swamp")
        alice.library(cub, "Plains", "Forest")
        alice.casts(engine, choosing = listOf("Swamp"))
        allPass()
        alice.chooses(cub)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.exile.names shouldBe listOf(engine)
            alice.hand.names shouldBe listOf("Plains")
            alice.graveyard.names.toSet() shouldBe setOf("Swamp", cub)
        }
    }

    // ---- Enters from a graveyard

    // CR 702.84a, 603.6a
    @Test
    fun theUnearthedPraetorDrawsTwo() = scenario {
        fillLibraries(alice)
        alice.battlefield(*lands("Swamp", 5))
        alice.graveyard(praetor)
        alice.activates(praetor)
        playOut()
        expect {
            alice.hand.size shouldBe 2
            alice.life shouldBe 18
            praetor hasKeyword Keyword.Haste
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.exile has praetor }
    }

    // CR 603.6a: cast from the hand it enters from the Stack
    @Test
    fun thePraetorCastFromTheHandDrawsNothing() = scenario {
        fillLibraries(alice)
        alice.battlefield("Swamp", "Swamp")
        alice.hand(praetor)
        alice.casts(praetor)
        playOut()
        expect {
            alice.battlefield has praetor
            alice.hand.isEmpty()
            alice.life shouldBe 20
        }
    }

    // CR 404.1, 603.3a: from Alice's graveyard under Bob's control: Bob draws and loses life
    @Test
    fun thePraetorFromAnotherPlayersGraveyardWorksForItsController() = scenario(players = 3) {
        turn(number = 2, active = bob)
        fillLibraries(alice, bob, carol)
        alice.graveyard(praetor)
        bob.battlefield(lantern)
        bob.activates(lantern, target = praetor)
        playOut()
        expect {
            praetor.controller shouldBe bob.id
            bob.hand.size shouldBe 2
            bob.life shouldBe 18
            alice.hand.isEmpty()
            alice.life shouldBe 20
        }
    }

    // ---- Encore: each copy counts its own defending player's lands

    // CR 702.141a, 506.2, 608.2h: one copy attacks Bob with two lands, the other Carol with four
    @Test
    fun eachEncoredCorsairCountsTheLandsOfThePlayerItAttacks() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 6))
        alice.graveyard(corsairs)
        bob.battlefield(*lands("Island", 2))
        carol.battlefield(*lands("Plains", 4))
        alice.activates(corsairs)
        playOut()
        val copies = tokens(corsairs)
        assertEquals(2, copies.size)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(copies[0], target("bob")), Attack(copies[1], target("carol")))))
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 16
        }
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(0, tokens(corsairs).size)
        expect { alice.exile has corsairs }
    }

    // ---- A card cast from the graveyard for nothing

    // CR 115.1: an artifact, instant or sorcery card of hers with mana value 4 or less; CR 614.1a: the artifact spell became a permanent, so
    // dying later it goes to the graveyard as usual
    @Test
    fun emericCastsAnArtifactWhichLaterDiesNormally() = scenario {
        alice.battlefield(*lands("Island", 5), "Plains")
        alice.hand(emeric, slay)
        alice.graveyard(golem, spark, cub, idol)
        bob.graveyard(lantern)
        alice.casts(emeric, paying = lands("Island", 5).toList())
        playOut()
        assertEquals(setOf(target(golem), target(spark)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(golem))))
        playOut()
        expect { alice.battlefield has golem }
        alice.casts(slay, target = golem)
        playOut()
        expect {
            alice.graveyard has golem
            alice.exile.isEmpty()
        }
    }

    // CR 614.1a, 608.2n: an instant cast this way is exiled as it resolves
    @Test
    fun emericsInstantIsExiled() = scenario {
        alice.battlefield(*lands("Island", 5))
        alice.hand(emeric)
        alice.graveyard(golem, spark)
        alice.casts(emeric)
        playOut()
        answer(Answer.Targets(listOf(target(spark))))
        playOut("bob")
        expect {
            bob.life shouldBe 19
            alice.exile.names shouldBe listOf(spark)
            alice.graveyard has golem
        }
    }
}
