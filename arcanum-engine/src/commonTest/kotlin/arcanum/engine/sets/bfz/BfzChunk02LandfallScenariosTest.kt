package arcanum.engine.sets.bfz

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/*
 * BFZ chunk 02: landfall triggers that look at the land that entered (CR 608.2c, 608.2h), an optional payment, a modal one, and damage turned into
 * a counter removed (CR 615.5).
 */
class BfzChunk02LandfallScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val hellkite = Cards.invent("Ashpeak Hellkite", "{4}{R}{R}", "Creature — Dragon", """
        Flying
        Landfall — Whenever a land you control enters, this creature deals 1 damage to any target. If that land is a Mountain, this creature deals 2 damage instead.
    """, "4/4")
    private val shepherd = Cards.invent("Dawnfield Shepherd", "{5}{W}{W}", "Creature — Angel", """
        Flying
        Landfall — Whenever a land you control enters, you may return target nonland permanent card from your graveyard to your hand. If that land is a Plains, you may return that nonland permanent card to the battlefield instead.
    """, "4/4")
    private val sentinel = Cards.invent("Sentinel of Tidewrack", "{3}{U}{U}", "Creature — Sphinx", """
        Flying
        Landfall — Whenever a land you control enters, tap target creature an opponent controls. If that land is an Island, that creature doesn't untap during its controller's next untap step.
    """, "4/5")
    private val overseer = Cards.invent("Overseer of the Mire", "{4}{B}{B}", "Creature — Vampire", """
        Flying
        Landfall — Whenever a land you control enters, other creatures you control get +1/+0 until end of turn. If that land is a Swamp, those creatures get +2/+0 until end of turn instead.
    """, "3/4")
    private val hydra = Cards.invent("Tanglecliff Hydra", "{4}{G}{G}", "Creature — Hydra", """
        Trample
        Landfall — Whenever a land you control enters, put a +1/+1 counter on this creature. If that land is a Forest, put two +1/+1 counters on this creature instead.
    """, "5/5")
    private val outrider = Cards.invent("Thornbrake Outrider", "{3}{G}", "Creature — Human Warrior Ranger",
        "Landfall — Whenever a land you control enters, you may pay {3}{G}. If you do, put two +1/+1 counters on this creature.", "3/3")
    private val coralspire = Cards.invent("Refuge at Coralspire", "{2}{U}", "Enchantment", """
        Landfall — Whenever a land you control enters, choose one —
        • You may tap or untap target creature.
        • Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
    """)
    private val champion = Cards.invent("Bramblewood Champion", "{1}{G}{G}", "Creature — Elemental", """
        If damage would be dealt to this creature while it has a +1/+1 counter on it, prevent that damage and remove a +1/+1 counter from this creature.
        Landfall — Whenever a land you control enters, put a +1/+1 counter on this creature.
    """, "2/2")
    private val dualLand = Cards.invent("Emberfold Crag", null, "Land — Mountain Forest", "({T}: Add {R} or {G}.)")
    private val fleetingLand = Cards.invent("Crumbling Crag", null, "Land — Mountain", "Sacrifice this land: You gain 1 life.")
    private val lurcher = Cards.invent("Marsh Lurcher", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val ox = Cards.invent("Twinhorn Ox", "{2}{W}", "Creature — Ox", "", "2/2")
    private val insight = Cards.invent("Tidewrack Insight", "{U}", "Sorcery", "Draw a card.")

    /** Alice plays [land] and the landfall trigger resolves, targeting [target]. */
    private fun Scenario.landfall(land: String, vararg target: String) {
        alice.plays(land)
        playOut(*target)
    }

    // ---- "If that land is a …"

    // CR 608.2c: 1 damage for another land, 2 instead (not 3) for a Mountain; CR 305.6: a land of two types is a Mountain
    @Test
    fun theHellkiteDealsTwoForAMountain() {
        for ((land, life) in listOf("Forest" to 19, "Mountain" to 18, dualLand to 18)) scenario {
            alice.battlefield(hellkite)
            alice.hand(land)
            landfall(land, "bob")
            expect { bob.life shouldBe life }
        }
    }

    // CR 608.2h: the Mountain was sacrificed before the trigger resolves: it's judged as it last existed on the battlefield
    @Test
    fun aMountainThatLeftWasAMountain() = scenario {
        alice.battlefield(hellkite)
        alice.hand(fleetingLand)
        alice.plays(fleetingLand)
        targets("bob")
        alice.activates(fleetingLand)
        resolveAll()
        expect {
            fleetingLand.zone shouldBe Zone.Graveyard
            alice.life shouldBe 21
            bob.life shouldBe 18
        }
    }

    // CR 608.2d: without a Plains only the return to hand is offered
    @Test
    fun theShepherdReturnsToHandForAnotherLand() = scenario {
        alice.battlefield(shepherd)
        alice.hand("Forest")
        alice.graveyard(lurcher, insight, "Island")
        alice.plays("Forest")
        resolveAll()
        may(true)
        assertNull(pending)
        expect { alice.hand has lurcher }
    }

    // CR 608.2c-d: for a Plains to the battlefield; declined, still to the hand; both declined, it stays
    @Test
    fun theShepherdReturnsToTheBattlefieldForAPlains() {
        for ((answers, zone) in listOf(listOf(true) to Zone.Battlefield, listOf(false, true) to Zone.Hand, listOf(false, false) to Zone.Graveyard)) scenario {
            alice.battlefield(shepherd)
            alice.hand("Plains")
            alice.graveyard(lurcher)
            alice.plays("Plains")
            resolveAll()
            answers.forEach { may(it) }
            assertNull(pending)
            expect { lurcher.zone shouldBe zone }
        }
    }

    // CR 502.3, 611.2a: tapped by any land; for an Island it stays tapped through its own controller's next untap step, not another opponent's
    @Test
    fun theSentinelKeepsACreatureTappedForAnIsland() {
        for ((land, tapped) in listOf("Island" to true, "Forest" to false)) scenario(players = 3) {
            alice.battlefield(sentinel)
            alice.hand(land)
            for (p in listOf(alice, bob, carol)) p.library("Swamp", "Swamp", "Swamp")
            bob.battlefield(ox)
            carol.battlefield(lurcher)
            landfall(land, lurcher)
            expect {
                lurcher.tapped shouldBe true
                ox.tapped shouldBe false
            }
            advanceTo(TurnStep.Upkeep, turn = 3)
            assertEquals(carol.id, state.turn.active)
            expect { lurcher.tapped shouldBe tapped }
            if (tapped) {
                advanceTo(TurnStep.Upkeep, turn = 6)
                expect { lurcher.tapped shouldBe false }
            }
        }
    }

    // CR 608.2c, 611.2c: +2/+0 instead of +1/+0, only the other creatures you control
    @Test
    fun theOverseerPumpsTheOthersMoreForASwamp() {
        for ((land, power) in listOf("Swamp" to 4, "Forest" to 3)) scenario {
            alice.battlefield(overseer, lurcher)
            bob.battlefield(ox)
            alice.hand(land)
            landfall(land)
            expect {
                lurcher.power shouldBe power
                lurcher.toughness shouldBe 2
                overseer.power shouldBe 3
                ox.power shouldBe 2
            }
        }
    }

    // CR 608.2c, 122.1
    @Test
    fun theHydraGetsTwoCountersForAForest() {
        for ((land, count) in listOf("Forest" to 2, dualLand to 2, "Swamp" to 1)) scenario {
            alice.battlefield(hydra)
            alice.hand(land)
            landfall(land)
            expect { hydra.counters(p1p1) shouldBe count }
        }
    }

    // ---- Others

    // CR 118.12: the payment can be declined, and then nothing happens
    @Test
    fun theOutriderMayPay() {
        for ((pays, count) in listOf(true to 2, false to 0)) scenario {
            alice.battlefield(outrider, "Forest", "Forest", "Forest", "Forest")
            alice.hand("Swamp")
            alice.plays("Swamp")
            playOut(may = pays)
            expect {
                outrider.counters(p1p1) shouldBe count
                card("Forest", 0).tapped shouldBe pays
            }
        }
    }

    // CR 700.2b, 603.3d: the mode and its target as the trigger is put on the Stack; 608.2d: whether, and tap or untap, as it resolves
    @Test
    fun coralspireTapsOrUntapsOrNeither() {
        for ((may, option, tapped) in listOf(Triple(true, "tap", true to true), Triple(true, "untap", false to false), Triple(false, "tap", false to true))) {
            scenario {
                alice.battlefield(coralspire)
                bob.battlefield(ox)
                bob.battlefield(lurcher, tapped = true)
                alice.hand("Island")
                alice.plays("Island")
                modes(0)
                val target = if (option == "untap") lurcher else ox
                targets(target)
                playOut(may = may, options = listOf(option))
                assertNull(pending)
                expect {
                    ox.tapped shouldBe tapped.first
                    lurcher.tapped shouldBe tapped.second
                }
            }
        }
    }

    // CR 700.2b: the other mode
    @Test
    fun coralspireScries() = scenario {
        alice.battlefield(coralspire)
        bob.battlefield(ox)
        alice.library("Swamp", "Plains")
        alice.hand("Island")
        alice.plays("Island")
        modes(1)
        resolveAll()
        answer(Answer.Objects((pending as Decision.ChooseObjects).options))
        resolveAll()
        expect { alice.library.names shouldBe listOf<String?>("Plains", "Swamp") }
    }

    // CR 615.5, 614.5, 510.2: two blockers deal their damage at once: all of it is prevented and one counter removed
    @Test
    fun theChampionLosesOneCounterToTwoBlockers() = scenario {
        alice.battlefield(champion, counters = listOf(p1p1 to 2))
        bob.battlefield(ox, lurcher)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(champion)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to champion, lurcher to champion)
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        expect {
            champion.zone shouldBe Zone.Battlefield
            champion.counters(p1p1) shouldBe 1
            champion.view.obj?.damage shouldBe 0
        }
    }
}
