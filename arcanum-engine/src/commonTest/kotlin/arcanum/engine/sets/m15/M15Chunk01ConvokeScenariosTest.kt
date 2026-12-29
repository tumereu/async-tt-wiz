package arcanum.engine.sets.m15

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** M15 chunk 01, played: exactly X cards returned to the battlefield for an X paid in part by convoke, convoke after cost increases and
 * reductions (CR 702.51b), a multicolored creature paying either of its colors, permanents that care about the creatures that convoked
 * them. The cards are invented, with the real cards' oracle text. */
class M15Chunk01ConvokeScenariosTest {
    private val convoke = "Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)"

    private val muster = Cards.invent("Muster the Fallen Ranks", "{X}{W}{W}", "Sorcery", """
        $convoke
        Return X target creature cards with mana value 2 or less from your graveyard to the battlefield.
    """.trimIndent())
    private val bravery = Cards.invent("Borrow Bravery", "{G}", "Instant", """
        $convoke
        Target creature gets +2/+2 until end of turn.
    """.trimIndent())
    private val labyrinth = Cards.invent("Tranquil Labyrinth", "{3}{W}{W}", "Instant", """
        $convoke
        You gain 8 life.
    """.trimIndent())
    private val wurm = Cards.invent("Palisade Wurm", "{5}{G}{G}", "Creature — Wurm", """
        $convoke
        Trample
    """.trimIndent(), "5/5")
    private val idol = Cards.invent("Breathing Idol", "{3}{G}", "Creature — Plant Elemental", """
        $convoke
        When this creature enters, you may put a +1/+1 counter on another target creature.
    """.trimIndent(), "2/3")
    private val monolith = Cards.invent("Monolith of Kin", "{6}", "Artifact", """
        $convoke
        As this artifact enters, choose a creature type.
        Creatures you control of the chosen type get +2/+2.
    """.trimIndent())
    private val angel = Cards.invent("Angel of the Multitude", "{5}{W}{W}", "Creature — Angel", """
        $convoke
        Flying
        Angel of the Multitude's power and toughness are each equal to the number of creatures you control.
    """.trimIndent(), "*/*")

    private val pup = Cards.invent("Ashgrove Pup", "{G}", "Creature — Wolf", "", "1/1")
    private val rival = Cards.invent("Rivermouth Howler", "{1}{R}", "Creature — Wolf", "", "2/2")
    private val page = Cards.invent("Ivory Page", "{W}", "Creature — Human", "", "1/1")
    private val guide = Cards.invent("Twinleaf Guide", "{G}{W}", "Creature — Elf", "", "2/2")
    private val automaton = Cards.invent("Hollow Automaton", "{2}", "Artifact Creature — Construct", "", "1/1")
    private val colossus = Cards.invent("Bramble Colossus", "{2}{G}", "Creature — Beast", "", "3/3")
    private val seedling = Cards.invent("Wandering Seedling", "{X}{G}", "Creature — Plant", "This creature enters with X +1/+1 counters on it.", "1/1")
    private val warden = Cards.invent("Tollgate Warden", "{1}{W}", "Creature — Human Soldier", "Noncreature spells cost {1} more to cast.", "2/1")
    private val herald = Cards.invent("Thrifty Herald", "{1}{U}", "Enchantment", "Creature spells you cast cost {2} less to cast.")
    private val sweep = Cards.invent("Sweep the Crypt", "{B}", "Instant", "Exile target card from a graveyard.")

    // CR 702.51a, 107.3a: X stays 2 with the white creature paying {W} and the colorless one part of X; both cards enter at once
    @Test
    fun xCardsReturnWithXPaidInPartByConvoke() = scenario {
        alice.battlefield("Plains", "Swamp", page, automaton)
        alice.hand(muster)
        alice.graveyard(pup, guide, colossus)
        alice.casts(muster, x = 2, targets = listOf(pup, guide), paying = listOf("Plains", "Swamp", page, automaton))
        resolveAll()
        expect {
            pup.zone shouldBe Zone.Battlefield
            guide.zone shouldBe Zone.Battlefield
            colossus.zone shouldBe Zone.Graveyard
            page.tapped shouldBe true
            automaton.tapped shouldBe true
        }
    }

    // CR 601.2c: exactly X targets, only Alice's creature cards; CR 202.3e: {X} in a graveyard card's cost counts as 0
    @Test
    fun exactlyXOfYourOwnSmallCreatureCards() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(muster)
        alice.graveyard(pup, guide, seedling, colossus, sweep)
        bob.graveyard(page)
        carol.graveyard(automaton)
        perform(Input.Cast(alice.id, card(muster), CastWay()))
        answer(Answer.Number(2))
        val choice = decision<Decision.Targets>()
        assertEquals(setOf(target(pup), target(guide), target(seedling)), choice.options.toSet())
        assertEquals(2, choice.min)
        assertEquals(2, choice.max)
    }

    // CR 601.2c: with two legal cards X can't be 3
    @Test
    fun xCantBeMoreThanTheLegalCards() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(muster)
        alice.graveyard(pup, guide, colossus)
        perform(Input.Cast(alice.id, card(muster), CastWay()))
        assertFailsWith<IllegalArgumentException> { answer(Answer.Number(3)) }
        decision<Decision.Announce>()
    }

    // CR 107.3a, 601.2c: X = 0 is a legal cast with no targets
    @Test
    fun xMayBeZero() = scenario {
        alice.battlefield(page, guide)
        alice.hand(muster)
        alice.graveyard(pup)
        alice.casts(muster, x = 0, paying = listOf(page, guide))
        resolveAll()
        expect {
            muster.zone shouldBe Zone.Graveyard
            pup.zone shouldBe Zone.Graveyard
        }
    }

    // CR 608.2b: the card exiled in response is an illegal target, the other one still returns
    @Test
    fun theOtherCardReturnsWhenOneIsExiledInResponse() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(muster)
        alice.graveyard(pup, guide)
        bob.battlefield("Swamp")
        bob.hand(sweep)
        alice.casts(muster, x = 2, targets = listOf(pup, guide))
        alice.passes()
        bob.casts(sweep, target = pup)
        resolveAll()
        expect {
            pup.zone shouldBe Zone.Exile
            guide.zone shouldBe Zone.Battlefield
        }
    }

    // CR 702.51b: convoke applies to the total cost, the {1} added by Tollgate Warden included; any creature may pay that generic mana
    @Test
    fun convokePaysACostIncrease() = scenario {
        alice.battlefield(pup, automaton)
        bob.battlefield(warden)
        alice.hand(bravery)
        alice.casts(bravery, target = pup, paying = listOf(pup, automaton))
        resolveAll()
        expect {
            pup.power shouldBe 3
            automaton.tapped shouldBe true
        }
    }

    // CR 702.51b and its example: {5}{G}{G} costing {2} less is {3}{G}{G}, so two green creatures and three others pay it all
    @Test
    fun convokePaysTheReducedTotalCost() = scenario {
        alice.battlefield(herald, pup, pup, page, page, automaton, automaton)
        alice.hand(wurm)
        alice.casts(wurm)
        resolveAll()
        expect {
            wurm.zone shouldBe Zone.Battlefield
            listOf(card(pup, 0), card(pup, 1), card(page, 0), card(page, 1), card(automaton, 0), card(automaton, 1)).count { it.tapped } shouldBe 5
        }
    }

    // CR 702.51a, 105.2b: a green and white creature is a white one; a green one can't pay the second {W}
    @Test
    fun aMulticoloredCreaturePaysForEitherOfItsColors() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", guide, page)
        alice.hand(labyrinth)
        alice.casts(labyrinth, paying = listOf("Forest", "Forest", "Forest", guide, page))
        resolveAll()
        expect { alice.life shouldBe 28 }
    }

    @Test
    fun aGreenCreatureDoesntPayWhiteMana() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", pup, page)
        alice.hand(labyrinth)
        alice.casts(labyrinth)
        expect { decision<Decision.ManaPayment>().suggestion shouldBe emptyList() }
    }

    // CR 601.2c, 603.3d: any other creature, an opponent's or one that convoked it, but not itself; CR 608.2d: "you may" on resolution
    @Test
    fun theIdolsCounterGoesOnAnyOtherCreature() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", pup)
        bob.battlefield(page)
        carol.battlefield(colossus)
        alice.hand(idol)
        alice.casts(idol, paying = listOf("Forest", "Forest", "Forest", pup))
        resolveAll()
        assertEquals(setOf(target(pup), target(page), target(colossus)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(pup))))
        resolveAll()
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        expect {
            pup.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            pup.tapped shouldBe true
        }
    }

    // CR 702.51a, 105.2c: creatures of any color pay for a colorless artifact spell; CR 607.2d: only Alice's creatures of the chosen type
    @Test
    fun theMonolithRaisesTheCreaturesThatConvokedIt() = scenario {
        alice.battlefield("Swamp", "Swamp", pup, page, guide, automaton)
        bob.battlefield(rival)
        alice.hand(monolith)
        alice.casts(monolith, paying = listOf("Swamp", "Swamp", pup, page, guide, automaton))
        resolveAll()
        answer(Answer.SubtypeChoice(Subtype("Wolf")))
        resolveAll()
        expect {
            pup.power shouldBe 3
            pup.toughness shouldBe 3
            page.power shouldBe 1
            guide.power shouldBe 2
            rival.power shouldBe 2
        }
    }

    // CR 604.3, 208.2a: the tapped convokers and the Angel itself count, an opponent's creature doesn't
    @Test
    fun theAngelCountsItsConvokersAndItself() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", page, automaton)
        bob.battlefield(colossus)
        alice.hand(angel)
        alice.casts(angel, paying = listOf("Plains", "Plains", "Plains", "Plains", "Plains", page, automaton))
        resolveAll()
        expect {
            angel.power shouldBe 3
            angel.toughness shouldBe 3
        }
    }
}
