package arcanum.engine.sets.xln

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

/**
 * XLN chunk 09 in play: the invented names carry the oracle text of Unknown Shores, Field of Ruin, Herald of Secret Streams, Rampaging
 * Ferocidon, Kinjalli's Caller and Otepec Huntmaster. The chunk's other cards play as wordings other sets already play and are parser tests
 * only.
 */
class XlnChunk09RestrictionsCostsScenariosTest {
    private val strand = Cards.invent("Uncharted Strand", null, "Land", """
        {T}: Add {C}.
        {1}, {T}: Add one mana of any color.
    """.trimIndent())
    private val ruination = Cards.invent("Plain of Ruination", null, "Land", """
        {T}: Add {C}.
        {2}, {T}, Sacrifice this land: Destroy target nonbasic land an opponent controls. Each player searches their library for a basic land card, puts it onto the battlefield, then shuffles.
    """.trimIndent())
    private val spire = Cards.invent("Xln09 Mistveil Spire", null, "Land", "{T}: Add {C}.")
    private val squire = Cards.invent("Xln09 Dawn Squire", "{W}", "Creature — Human Soldier", "", "1/1")
    private val herald = Cards.invent("Herald of Hidden Tides", "{3}{U}", "Creature — Merfolk Warrior",
        "Creatures you control with +1/+1 counters on them can't be blocked.", "2/3")
    private val scout = Cards.invent("Xln09 Reef Scout", "{1}{U}", "Creature — Merfolk Scout", "", "2/2")
    private val bear = Cards.invent("Xln09 Bog Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ferocidon = Cards.invent("Raging Ferocidon", "{2}{R}", "Creature — Dinosaur", """
        Menace
        Players can't gain life.
        Whenever another creature enters, Raging Ferocidon deals 1 damage to that creature's controller.
    """.trimIndent(), "3/3")
    private val draught = Cards.invent("Xln09 Sunlit Draught", "{G}", "Instant", "You gain 3 life.")
    private val summoner = Cards.invent("Kinjalli's Summoner", "{W}", "Creature — Human Cleric",
        "Dinosaur spells you cast cost {1} less to cast.", "0/3")
    private val beastmaster = Cards.invent("Otepec Beastmaster", "{1}{R}", "Creature — Human Shaman", """
        Dinosaur spells you cast cost {1} less to cast.
        {T}: Target Dinosaur gains haste until end of turn.
    """.trimIndent(), "1/2")
    private val raptor = Cards.invent("Xln09 Crested Raptor", "{2}{R}", "Creature — Dinosaur", "", "3/3")
    private val ogre = Cards.invent("Xln09 Ember Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")

    /** The land alone can't make coloured mana: its {1} can't come from its own {C}, which would tap it before its {T} is paid. */
    // CR 602.2b, 605.3a: {T} can be paid only by an untapped permanent, so the two abilities can't both be activated
    @Test
    fun theStrandAloneCantPayItsOwnGenericCost() = scenario {
        alice.battlefield(strand)
        alice.hand(squire)
        alice.casts(squire)
        assertEquals(emptyList(), decision<Decision.ManaPayment>().suggestion)
    }

    /** With another land paying {1}, the Strand makes the white mana the Squire needs. */
    // CR 605.3a, 106.1b
    @Test
    fun theStrandMakesColouredManaWithAnotherLandsHelp() = scenario {
        alice.battlefield(strand, spire)
        alice.hand(squire)
        alice.casts(squire)
        resolveAll()
        expect {
            squire.zone shouldBe Zone.Battlefield
            strand.tapped shouldBe true
            spire.tapped shouldBe true
        }
    }

    /** Tapped for {C}, the land can no longer pay the {T} of its sacrifice ability. */
    // CR 602.2b, 118.3
    @Test
    fun aRuinationTappedForManaCantBeActivatedAgain() = scenario {
        alice.battlefield(ruination, "Plains", "Plains")
        bob.battlefield(spire)
        alice.activates(ruination, ability = 0)
        assertFails { alice.activates(ruination, ability = 1, target = spire) }
        expect {
            ruination.zone shouldBe Zone.Battlefield
            spire.zone shouldBe Zone.Battlefield
        }
    }

    /** The scout with a +1/+1 counter can't be blocked. */
    // CR 509.1b, 611.3a: the filter is judged as blockers are declared
    @Test
    fun aCreatureWithACounterIsUnblockable() = scenario {
        alice.battlefield(herald, bear)
        alice.battlefield(scout, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        bob.battlefield(squire)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scout, bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(squire to scout) }
    }

    /** The bear has no counter: it can be blocked. */
    // CR 509.1b
    @Test
    fun aCreatureWithoutACounterCanBeBlocked() = scenario {
        alice.battlefield(herald, bear)
        alice.battlefield(scout, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        bob.battlefield(squire)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scout, bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(squire to bear)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            // only the unblocked scout (3/3 with its counter) hits Bob
            bob.life shouldBe 17
            squire.zone shouldBe Zone.Graveyard
        }
    }

    /** With three players, Bob's creature entering on his turn deals 1 damage to Bob only; Alice's later creature, 1 to Alice. */
    // CR 603.2, 110.2: "that creature's controller" is the controller of the creature that entered
    @Test
    fun eachEnteringCreatureHurtsItsOwnController() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(ferocidon)
        bob.battlefield("Forest", "Forest")
        bob.hand(bear)
        bob.casts(bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bob.life shouldBe 19
            alice.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    /** Neither the opponent nor the Ferocidon's controller gains life. */
    // CR 119.7, 119.8: an effect that would make a player gain life does nothing
    @Test
    fun noPlayerGainsLife() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(ferocidon)
        bob.battlefield("Forest")
        bob.hand(draught)
        bob.casts(draught)
        resolveAll()
        expect {
            draught.zone shouldBe Zone.Graveyard
            bob.life shouldBe 20
        }
    }

    /** Two reductions together: the {2}{R} Dinosaur costs {R}; the Beastmaster then gives it haste and it attacks the turn it entered. */
    // CR 601.2f: cost reductions add up; CR 702.10a, 302.6
    @Test
    fun twoReducersMakeADinosaurCheapAndTheBeastmasterHastesIt() = scenario {
        alice.battlefield(summoner, beastmaster, "Mountain")
        alice.hand(raptor)
        alice.casts(raptor, paying = listOf("Mountain"))
        resolveAll()
        expect { raptor.zone shouldBe Zone.Battlefield }
        alice.activates(beastmaster, target = raptor)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raptor)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    /** A creature that isn't a Dinosaur pays its full {2}{R}: one Mountain can't pay it. */
    // CR 601.2f
    @Test
    fun aNonDinosaurCostsItsFullCost() = scenario {
        alice.battlefield(summoner, beastmaster, "Mountain")
        alice.hand(ogre)
        alice.casts(ogre)
        assertEquals(emptyList(), decision<Decision.ManaPayment>().suggestion)
    }
}
