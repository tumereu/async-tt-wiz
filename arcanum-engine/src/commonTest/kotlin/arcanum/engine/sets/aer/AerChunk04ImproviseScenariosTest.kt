package arcanum.engine.sets.aer

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * AER chunk 04 in play, improvise (CR 702.126): the invented names carry the oracle text of Battle at the Bridge, Fen Hauler, Foundry Assembler,
 * Herald of Anguish, Metallic Rebuke, Reverse Engineer, Sly Requisitioner and Whir of Invention. The chunk's other cards play as wordings
 * already played and are parser tests only.
 */
class AerChunk04ImproviseScenariosTest {
    private val improvise = "Improvise (Your artifacts can help cast this spell. Each artifact you tap after you're done activating mana abilities pays for {1}.)"
    private val clash = Cards.invent("Clash on the Causeway", "{X}{B}", "Sorcery", "$improvise\nTarget creature gets -X/-X until end of turn. You gain X life.")
    private val lugger = Cards.invent("Mire Lugger", "{6}{B}", "Creature — Insect", "$improvise\nThis creature can't be blocked by artifact creatures.", "5/5")
    private val constructor = Cards.invent("Millhouse Constructor", "{5}", "Artifact Creature — Assembly-Worker", improvise, "3/3")
    private val harbinger = Cards.invent("Harbinger of Torment", "{5}{B}{B}", "Creature — Demon", """
        $improvise
        Flying
        At the beginning of your end step, each opponent discards a card.
        {1}{B}, Sacrifice an artifact: Target creature gets -2/-2 until end of turn.
    """, "5/5")
    private val clang = Cards.invent("Scathing Clang", "{2}{U}", "Instant", "$improvise\nCounter target spell unless its controller pays {3}.")
    private val dismantle = Cards.invent("Dismantle and Learn", "{3}{U}{U}", "Sorcery", "$improvise\nDraw three cards.")
    private val quartermaster = Cards.invent("Crafty Quartermaster", "{4}{B}", "Creature — Human Artificer",
        "$improvise\nWhenever a nontoken artifact you control is put into a graveyard from the battlefield, create a 1/1 colorless Servo artifact creature token.", "2/2")
    private val whirl = Cards.invent("Whirl of Ingenuity", "{X}{U}{U}{U}", "Instant",
        "$improvise\nSearch your library for an artifact card with mana value X or less, put it onto the battlefield, then shuffle.")

    private val gear = Cards.invent("Aer04 Brass Gear", "{1}", "Artifact")
    private val rock = Cards.invent("Aer04 Mana Coil", "{2}", "Artifact", "{T}: Add {C}.")
    private val golem = Cards.invent("Aer04 Tin Golem", "{2}", "Artifact Creature — Golem", "", "2/2")
    private val vineGolem = Cards.invent("Aer04 Vine Golem", "{1}{G}", "Artifact Creature — Golem", "", "2/2")
    private val engine = Cards.invent("Aer04 Grand Engine", "{3}", "Artifact")
    private val cub = Cards.invent("Aer04 Moss Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Aer04 Harbor Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val study = Cards.invent("Aer04 Quiet Study", "{U}", "Sorcery", "Draw a card.")
    private val toll = Cards.invent("Aer04 Heavy Toll", "{1}{W}", "Enchantment", "Noncreature spells cost {1} more to cast.")
    private val punisher = Cards.invent("Aer04 Free Ride Fee", "{1}{R}", "Enchantment",
        "Whenever a player casts a spell, if no mana was spent to cast that spell, this enchantment deals 5 damage to that player.")
    private val workshop = Cards.invent("Aer04 Open Workshop", "{2}{U}", "Enchantment", "Noncreature spells you cast have improvise.")
    private val jointEffort = Cards.invent("Aer04 Joint Effort", "{2}", "Sorcery", "Convoke\nDraw a card.")
    private val jointGrowth = Cards.invent("Aer04 Joint Growth", "{1}{G}", "Sorcery", "Convoke\nDraw a card.")
    private val tideWorks = Cards.invent("Aer04 Tide Works", "{2}", "Sorcery",
        "Improvise\nAs an additional cost to cast this spell, waterbend {2}. (While paying a waterbend cost, you can tap your artifacts and creatures to help. Each one pays for {1}.)\nDraw a card.")

    private fun Scenario.castable(name: String) =
        Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(name, zone = Zone.Hand) }
    private fun Scenario.tappingWays() = decision<Decision.ManaPayment>().options.filterIsInstance<ManaUse.Special>()
    private fun Scenario.cantPay() = assertEquals(emptyList(), decision<Decision.ManaPayment>().suggestion)

    // ---- What improvise pays

    /** X = 2 from two artifacts, the blue mana from Islands; the search takes an artifact card of mana value 2, not 3. */
    // CR 702.126a, 107.3a
    @Test
    fun improvisePaysForXAndTheSearchStaysWithinIt() = scenario {
        alice.battlefield("Island", "Island", "Island", gear, gear)
        alice.hand(whirl)
        alice.library(golem, engine, cub)
        alice.casts(whirl, x = 2, paying = listOf("Island", "Island", "Island", gear, gear))
        resolveAll()
        assertEquals(listOf(card(golem)), decision<Decision.ChooseObjects>().options)
        alice.chooses(golem)
        resolveAll()
        expect {
            golem.zone shouldBe Zone.Battlefield
            engine.zone shouldBe Zone.Library
        }
        assertTrue(cards(gear).all { it.tapped })
    }

    // CR 702.126a, 107.3a: X = 3 paid by three artifacts is the X of both sentences
    @Test
    fun improvisedXShrinksAndGainsLife() = scenario {
        alice.battlefield("Swamp", gear, gear, gear)
        alice.hand(clash)
        bob.battlefield(ox)
        alice.casts(clash, target = ox, x = 3)
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Graveyard
            alice.life shouldBe 23
        }
    }

    // CR 702.126a: only generic mana: seven artifacts don't pay {6}{B}
    @Test
    fun artifactsDontPayColoredMana() = scenario {
        alice.battlefield(gear, gear, gear, gear, gear, gear, gear)
        alice.hand(lugger)
        assertTrue(!castable(lugger))
        alice.casts(lugger)
        cantPay()
    }

    /** Five artifacts, one of them a creature that just came: tapping it isn't a {T} cost. No mana was spent on the spell. */
    // CR 702.126a, 302.6
    @Test
    fun fullyImprovisedSpellHadNoManaSpent() = scenario {
        alice.battlefield(gear, gear, gear, gear)
        alice.battlefield(golem, sick = true)
        alice.hand(constructor)
        bob.battlefield(punisher)
        alice.casts(constructor)
        resolveAll()
        expect {
            constructor.zone shouldBe Zone.Battlefield
            golem.tapped shouldBe true
            alice.life shouldBe 15
        }
    }

    // CR 702.126a: an untapped artifact you control: not a tapped one, not another player's, not a nonartifact
    @Test
    fun onlyYourUntappedArtifactsHelp() = scenario(players = 3) {
        alice.battlefield(gear, cub)
        alice.battlefield(golem, tapped = true)
        bob.battlefield(engine)
        carol.battlefield(rock)
        alice.hand(constructor)
        alice.casts(constructor)
        assertEquals(listOf(listOf(card(gear))), tappingWays().map { it.objects })
        cantPay()
    }

    // CR 601.2g-h: an artifact tapped for its mana isn't there to tap for improvise too
    @Test
    fun manaArtifactPaysOnce() = scenario {
        alice.battlefield(rock, rock, rock, rock)
        alice.hand(constructor)
        assertTrue(!castable(constructor))
        alice.casts(constructor)
        cantPay()
        val all = decision<Decision.ManaPayment>().options
        assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(all)) }
    }

    // CR 702.126b, 601.2f: improvise pays the total cost, an increase included: {4}{U}{U}
    @Test
    fun improvisePaysACostIncrease() = scenario {
        alice.battlefield("Island", "Island", gear, gear, gear, gear)
        alice.hand(dismantle)
        alice.library("Plains", "Forest", "Swamp", "Mountain")
        bob.battlefield(toll)
        alice.casts(dismantle)
        resolveAll()
        expect { alice.hand.size shouldBe 3 }
        assertTrue(cards(gear).all { it.tapped })
    }

    // CR 702.126c: a second improvise adds nothing: two Islands and two artifacts don't pay {3}{U}{U}
    @Test
    fun improviseTwiceIsRedundant() = scenario {
        alice.battlefield("Island", "Island", gear, gear, workshop)
        alice.hand(dismantle)
        assertTrue(!castable(dismantle))
        alice.casts(dismantle)
        assertEquals(2, tappingWays().size)
        cantPay()
    }

    // ---- Improvise beside other ways to tap permanents for the cost

    /** An artifact creature could convoke or improvise a spell with both; tapped once, it pays for one mana. */
    // CR 702.51a, 702.126a, 601.2h
    @Test
    fun artifactCreatureDoesntPayForBothConvokeAndImprovise() = scenario {
        alice.battlefield(workshop, golem)
        alice.hand(jointEffort)
        assertTrue(!castable(jointEffort))
        alice.casts(jointEffort)
        cantPay()
        val both = tappingWays()
        assertEquals(2, both.size)
        assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(both)) }
    }

    // CR 702.51a, 702.126a: the green artifact creature convokes for {G}, the other artifact improvises for {1}
    @Test
    fun convokeAndImproviseShareACost() = scenario {
        alice.battlefield(workshop, vineGolem, gear)
        alice.hand(jointGrowth)
        alice.library("Forest", "Forest")
        assertTrue(castable(jointGrowth))
        alice.casts(jointGrowth)
        resolveAll()
        expect {
            vineGolem.tapped shouldBe true
            gear.tapped shouldBe true
            alice.hand has "Forest"
        }
    }

    // CR 701.67a-b, 702.126a, 601.2h: {2} and waterbend {2} take four artifacts, not two tapped for each
    @Test
    fun waterbendAndImproviseTapEachArtifactOnce() = scenario {
        alice.battlefield(gear, gear, gear)
        alice.hand(tideWorks)
        assertTrue(!castable(tideWorks))
        alice.casts(tideWorks)
        cantPay()
    }

    // CR 701.67a-b, 702.126a
    @Test
    fun waterbendAndImprovisePayTogether() = scenario {
        alice.battlefield(gear, gear, gear, gear)
        alice.hand(tideWorks)
        alice.library("Forest", "Forest")
        assertTrue(castable(tideWorks))
        alice.casts(tideWorks)
        resolveAll()
        expect { alice.hand has "Forest" }
    }

    // ---- The rest of the cards

    /** Bob's three untapped artifacts can't pay the {3}: improvise helps only its own spell (3 players: carol's lands don't either). */
    // CR 702.126a, 118.12a
    @Test
    fun counteredWhenItsControllerHasOnlyArtifactsToPay() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield("Island", gear, gear)
        alice.hand(clang)
        bob.battlefield("Island", engine, engine, engine)
        bob.hand(study)
        carol.battlefield("Forest", "Forest", "Forest")
        bob.casts(study)
        bob.passes()
        carol.passes()
        alice.casts(clang, target = study)
        resolveAll()
        (pending as? Decision.May)?.let { assertEquals(false, it.payable); answer(Answer.YesNo(false)); resolveAll() }
        expect { study.zone shouldBe Zone.Graveyard }
        assertTrue(cards(gear).all { it.tapped })
        assertTrue(cards(engine).none { it.tapped })
        assertEquals(0, bob.hand.size)
    }

    /** The Harbinger's ability sacrifices an artifact card (a Servo comes), then that Servo token (none does). */
    // CR 602.2b, 700.4, 111.1
    @Test
    fun sacrificedNontokenArtifactLeavesAServo() = scenario(players = 3) {
        alice.battlefield(harbinger, quartermaster, gear, "Swamp", "Swamp", "Swamp", "Swamp")
        bob.battlefield(cub)
        carol.battlefield(golem)
        alice.activates(harbinger, target = cub, choosing = listOf(gear))
        resolveAll()
        expect {
            cub.zone shouldBe Zone.Graveyard
            gear.zone shouldBe Zone.Graveyard
            "Servo Token".controller shouldBe alice.id
        }
        // carol's artifact dying is no artifact of alice's
        alice.activates(harbinger, target = golem, choosing = listOf("Servo Token"))
        resolveAll()
        expect {
            golem.zone shouldBe Zone.Graveyard
            alice.battlefield lacks "Servo Token"
        }
    }

    // CR 513.1a, 102.3: every opponent, not you
    @Test
    fun eachOpponentDiscardsAtYourEndStep() = scenario(players = 3) {
        alice.battlefield(harbinger)
        alice.hand("Plains")
        bob.hand("Forest")
        carol.hand("Mountain")
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.hand has "Plains"
            bob.graveyard has "Forest"
            carol.graveyard has "Mountain"
        }
    }
}
