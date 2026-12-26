package arcanum.engine.sets.ogw

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.dft.yes
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.setup.GameResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** OGW chunk 02 in play, the rest: an Equipment that counts the kin of whoever wears it, a win over four zones, a choice of two costs twice over, and a shield
 * against one creature's next damage. */
class OgwChunk02SpellsAndArtifactsScenariosTest {
    private val cudgel = Cards.invent("Kinship Cudgel", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+1 for each other creature you control that shares a creature type with it.
        Equip {2}
    """)
    private val scuffler = Cards.invent("Forest Scuffler", "{1}{G}", "Creature — Elf Warrior", "", "2/2")
    private val recruit = Cards.invent("Prism Recruit", "{1}{W}", "Creature — Elf Soldier", "", "2/2")
    private val pikeman = Cards.invent("Rampart Pikeman", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val conjunction = Cards.invent("Lattice Conjunction", "{2}{U}", "Enchantment", """
        Hexproof
        At the beginning of your upkeep, you may reveal your hand. If you do, you win the game if you own a card named Lattice Conjunction in exile, in your hand, in your graveyard, and on the battlefield.
        {1}{U}: Scry 1.
    """)
    private val design = Cards.invent("Echoed Design", "{U}", "Sorcery", "Create a token that's a copy of target enchantment you control.")
    private val penalty = Cards.invent("Twofold Penalty", "{3}{B}{B}", "Sorcery",
        "Target opponent loses 5 life unless that player discards two cards or sacrifices a creature or planeswalker of their choice. Repeat this process once.")
    private val glint = Cards.invent("Blinding Glint", "{1}{W}", "Instant",
        "You gain life equal to target creature's power. The next time that creature would deal damage this turn, prevent that damage.")
    private val tusker = Cards.invent("Stampeding Tusker", "{3}{G}", "Creature — Boar", "Trample", "5/5")
    private val rush = Cards.invent("Goring Rush", "{1}{G}", "Instant", "Target creature you control deals damage equal to its power to target creature you don't control.")

    // CR 109.5, 301.5, 613.4c: "you" is the Equipment's controller, also while an opponent's creature wears it; the equipped creature itself never counts, nor does
    // a third player's of the same type
    @Test
    fun theCudgelCountsItsControllersKinOfTheEquippedCreature() = scenario(players = 3) {
        alice.battlefield(cudgel, Plain.elf, scuffler, Plain.bear, "Forest", "Forest")
        bob.battlefield(recruit)
        carol.battlefield(pikeman)
        attach(cudgel, recruit)
        expect { (recruit.power to recruit.toughness) shouldBe (4 to 4) }
        alice.activates(cudgel, target = Plain.elf)
        resolveAll()
        expect { listOf(recruit, Plain.elf, scuffler).map { it.power } shouldBe listOf(2, 2, 2) }
    }

    /** Alice owns a Conjunction in each of the four zones; the trigger of her upkeep waits for whether she reveals her hand. */
    private fun Scenario.conjunctionInFourZones() {
        alice.battlefield(conjunction, "Island")
        alice.hand(conjunction, design)
        alice.graveyard(conjunction)
        alice.exile(conjunction)
    }

    // CR 104.2b, 118.12: revealing her hand wins with one in each zone, among three players too; not revealing it doesn't
    @Test
    fun oneInEachZoneWins() {
        scenario(players = 3) {
            conjunctionInFourZones()
            beginStep(TurnStep.Upkeep)
            resolve()
            answer(Answer.YesNo(true))
            assertEquals(GameResult.Won(alice.id), Engine.result(state))
        }
        scenario {
            conjunctionInFourZones()
            beginStep(TurnStep.Upkeep)
            resolve()
            answer(Answer.YesNo(false))
            assertNull(Engine.result(state))
        }
    }

    // CR 108.2b, 111.1: a token copy on the battlefield has the name but is no card
    @Test
    fun aTokenOnTheBattlefieldIsNoCard() = scenario {
        conjunctionInFourZones()
        alice.casts(design, target = conjunction)
        resolveAll()
        change(Changes.move(state, card(conjunction, 0, zone = Zone.Battlefield), Zone.Graveyard))
        beginStep(TurnStep.Upkeep)
        resolve()
        answer(Answer.YesNo(true))
        assertNull(Engine.result(state))
        expect { alice.battlefield has conjunction }
    }

    /** Pays the open "unless" by the option that says [how], when more than one can be paid, with the cards [names]. */
    private fun Scenario.carolPays(how: String, vararg names: String) {
        answer(Answer.YesNo(true))
        (pending as? Decision.ChooseOption)?.let { d -> answer(Answer.Option(d.options.first { how in it })) }
        carol.chooses(*names)
        resolveAll()
    }

    // CR 118.12a, 608.2c, 701.21a: each time the whole process, so either cost may be paid each time: once by discarding, then, with one card left, by
    // sacrificing; 5 life for each time it isn't paid
    @Test
    fun thePenaltyIsPaidOrSufferedTwice() {
        fun Scenario.carolIsPenalized() {
            alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
            alice.hand(penalty)
            carol.battlefield(Plain.bear)
            carol.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 3))
            carol.hand("Island", "Forest", "Plains")
            alice.casts(penalty, target = "carol")
            resolveAll()
        }
        scenario(players = 3) {
            carolIsPenalized()
            carolPays("iscard", "Island", "Forest")
            carolPays("acrifice", Plain.walker)
            assertNull(pending)
            expect {
                carol.life shouldBe 20
                carol.hand.names shouldBe listOf("Plains")
                carol.graveyard has Plain.walker
                carol.battlefield has Plain.bear
            }
        }
        scenario(players = 3) {
            carolIsPenalized()
            carolPays("acrifice", Plain.bear)
            yes(false)
            expect {
                carol.life shouldBe 15
                carol.battlefield has Plain.walker
                carol.hand.size shouldBe 3
            }
        }
        scenario {
            alice.hand(penalty)
            alice.castsWithoutCosts(penalty, target = "bob")
            resolve()
            assertNull(pending)
            expect { bob.life shouldBe 10 }
        }
    }

    // CR 608.2h, 615.8, 702.19b: life for its power as it resolves; the next damage it would deal is all it would deal at once, to its blocker and to the player it
    // tramples over; the damage it deals after that is dealt
    @Test
    fun theNextDamageOfTheCreatureIsPreventedWhomeverItIsDealtTo() = scenario {
        alice.battlefield(Plain.turtle, "Plains", "Plains")
        alice.hand(glint)
        bob.battlefield(tusker, "Forest", "Forest")
        bob.hand(rush)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(tusker)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(Plain.turtle to tusker)
        bob.passes()
        alice.casts(glint, target = tusker)
        resolveAll()
        expect { alice.life shouldBe 25 }
        allPass()
        divideAsSuggested()
        expect {
            alice.life shouldBe 25
            Plain.turtle.view.obj?.damage shouldBe 0
            tusker.view.obj?.damage shouldBe 1
        }
        bob.casts(rush, targets = listOf(tusker, Plain.turtle))
        resolveAll()
        expect { alice.graveyard has Plain.turtle }
    }
}
