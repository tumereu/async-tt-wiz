package arcanum.engine.sets.zen

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The ZEN landfall cards, played: invented names with the real cards' oracle text. */
class ZenChunk02LandfallScenariosTest {
    private val charge = CounterKind.Named("charge")
    private val quest = CounterKind.Named("quest")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val urn = Cards.invent("Urn of Long Ages", "{6}", "Artifact", """
        This artifact enters with X charge counters on it, where X is your life total.
        Landfall — Whenever a land you control enters, you may have your life total become the number of charge counters on this artifact.
    """)
    private val basilisk = Cards.invent("Bramblehold Basilisk", "{1}{G}{G}", "Creature — Basilisk", """
        Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
        Landfall — Whenever a land you control enters, you may have target creature block this creature this turn if able.
    """, "2/1")
    private val crocodile = Cards.invent("Fenmaw Crocodile", "{3}{B}", "Creature — Crocodile", """
        This creature can't block.
        Landfall — Whenever a land you control enters, this creature gets +2/+2 until end of turn.
    """, "3/1")
    private val ruinForay = Cards.invent("Sunken Ruin Foray", "{1}{U}", "Enchantment", """
        Landfall — Whenever a land you control enters, you may put a quest counter on this enchantment.
        Remove three quest counters from this enchantment and sacrifice it: Draw two cards.
    """)
    private val cobra = Cards.invent("Bloomscale Cobra", "{1}{G}", "Creature — Snake",
        "Landfall — Whenever a land you control enters, add one mana of any color.", "2/1")
    private val kessith = Cards.invent("Vor Kessith, the Fallen", "{3}{B}{B}", "Legendary Creature — Demon",
        "Landfall — Whenever a land you control enters, you may have target player lose 3 life. If you do, put three +1/+1 counters on Vor Kessith.", "3/3")
    private val geopede = Cards.invent("Copperplate Geopede", "{1}{R}", "Creature — Insect", """
        First strike
        Landfall — Whenever a land you control enters, this creature gets +2/+2 until end of turn.
    """, "1/1")

    private val ox = Cards.invent("Foray Ox", "{2}{W}", "Creature — Ox", "", "3/3")
    private val wolf = Cards.invent("Foray Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val sundering = Cards.invent("Foray Sundering", "{W}", "Instant", "Destroy target artifact.")

    /** Alice plays [land]; its landfall trigger, targeting [target], waits for the answer to its "may". */
    private fun Scenario.landfall(land: String, vararg target: String) {
        alice.plays(land)
        if (pending is Decision.Targets) targets(*target)
        resolveAll()
    }

    private fun Scenario.attackPlayer(vararg attackers: Pair<String, TargetRef>) =
        perform(Input.DeclareAttackers(alice.id, attackers.map { (name, at) -> Attack(card(name), at) }))

    // ---- "your life total become the number of charge counters on this artifact"

    // CR 614.1c: X is your life total as it enters
    @Test
    fun urnEntersWithYourLifeInCounters() = scenario {
        alice.life = 14
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(urn)
        alice.casts(urn)
        resolveAll()
        expect { urn.counters(charge) shouldBe 14 }
    }

    // CR 119.5: gained or lost up to the number, yours only; CR 603.5: declined, nothing changes
    @Test
    fun urnSetsYourLifeUpOrDown() {
        for ((life, yes, after) in listOf(Triple(5, true, 14), Triple(20, true, 14), Triple(20, false, 20))) scenario(players = 3) {
            alice.life = life
            alice.battlefield(urn, counters = listOf(charge to 14))
            alice.hand("Plains")
            landfall("Plains")
            may(yes)
            resolveAll()
            expect {
                alice.life shouldBe after
                bob.life shouldBe 20
                carol.life shouldBe 20
                urn.counters(charge) shouldBe 14
            }
        }
    }

    // CR 109.5: "a land you control", not an opponent's
    @Test
    fun anOpponentsLandIsNoLandfallOfYours() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.life = 5
        alice.battlefield(urn, counters = listOf(charge to 14))
        bob.hand("Plains")
        bob.plays("Plains")
        assertTrue(state.stack.isEmpty())
        assertNull(pending)
    }

    // CR 608.2h: the artifact is gone, so the counters it last had on the battlefield count
    @Test
    fun urnDestroyedInResponseStillCounts() = scenario {
        alice.life = 5
        alice.battlefield(urn, counters = listOf(charge to 14))
        alice.hand("Plains")
        bob.battlefield("Plains")
        bob.hand(sundering)
        alice.plays("Plains")
        alice.passes()
        bob.casts(sundering, target = urn)
        resolve()
        expect { urn.zone shouldBe Zone.Graveyard }
        resolveAll()
        may(true)
        resolveAll()
        expect { alice.life shouldBe 14 }
    }

    // CR 119.5, 704.5a: no counters, so the life total becomes 0 and that player loses
    @Test
    fun anEmptyUrnLosesYouTheGame() = scenario(players = 3) {
        alice.battlefield(urn)
        alice.hand("Plains")
        landfall("Plains")
        may(true)
        expect { alice.life shouldBe 0 }
        assertTrue(state.player(alice.id).lost)
        assertFalse(state.player(bob.id).lost)
    }

    // ---- "you may have target creature block this creature this turn if able"

    // CR 509.1c: no block and a block of the other attacker disobey the requirement; CR 702.2b: one deathtouch damage kills
    @Test
    fun basiliskMakesTheTargetBlockIt() = scenario {
        alice.battlefield(basilisk, wolf)
        alice.hand("Forest")
        bob.battlefield(ox)
        alice.plays("Forest")
        assertEquals(setOf(target(basilisk), target(wolf), target(ox)), decision<Decision.Targets>().options.toSet())
        targets(ox)
        resolveAll()
        may(true)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(basilisk, wolf)
        allPass()
        assertFails { declareNone() }
        assertFails { bob.blocks(ox to wolf) }
        bob.blocks(ox to basilisk)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            ox.zone shouldBe Zone.Graveyard
            bob.life shouldBe 18
        }
    }

    // CR 603.5: declined as it resolves, nothing is required
    @Test
    fun basiliskDeclinedRequiresNothing() = scenario {
        alice.battlefield(basilisk)
        alice.hand("Forest")
        bob.battlefield(ox)
        landfall("Forest", ox)
        may(false)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(basilisk)
        allPass()
        declareNone()
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 509.1a, 509.1c: Bob's creature can't block an attacker of Carol's, so nothing is required of it, nor of Carol's
    @Test
    fun basiliskAttackingAnotherPlayerIsNotBlocked() = scenario(players = 3) {
        alice.battlefield(basilisk, wolf)
        alice.hand("Forest")
        bob.battlefield(ox)
        carol.battlefield("Foray Ox")
        alice.plays("Forest")
        answer(Answer.Targets(listOf(TargetRef.Object(card(ox, owner = bob)))))
        resolveAll()
        may(true)
        advanceTo(TurnStep.DeclareAttackers)
        attackPlayer(basilisk to TargetRef.Player(carol.id), wolf to TargetRef.Player(bob.id))
        allPass()
        declareNone()
        if (pending != null) declareNone()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // ---- The others

    // CR 509.1b: it may attack, never block
    @Test
    fun crocodileCantBlock() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(crocodile, ox)
        bob.battlefield(wolf)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(wolf)
        allPass()
        assertFails { alice.blocks(crocodile to wolf) }
        alice.blocks(ox to wolf)
    }

    // CR 602.2b, 118.3: both parts of the cost are paid, and only with three counters there
    @Test
    fun forayNeedsThreeCounters() = scenario {
        alice.battlefield(ruinForay, counters = listOf(quest to 2))
        alice.hand("Island")
        alice.library("Forest", "Swamp", "Plains")
        fun offered() = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(ruinForay) }
        assertFalse(offered())
        landfall("Island")
        may(true)
        resolveAll()
        expect { ruinForay.counters(quest) shouldBe 3 }
        assertTrue(offered())
        alice.activates(ruinForay)
        expect { ruinForay.zone shouldBe Zone.Graveyard }
        resolveAll()
        expect {
            alice.hand has "Forest"
            alice.hand has "Swamp"
            alice.library.size shouldBe 1
        }
    }

    // CR 106.1b: any of the five colours; CR 605.1b: no mana ability (it triggers on a land entering), so it uses the Stack
    @Test
    fun cobraAddsAnyOfTheFiveColors() {
        for (color in listOf(Color.White, Color.Blue, Color.Black, Color.Red, Color.Green)) scenario {
            alice.battlefield(cobra)
            alice.hand("Forest")
            alice.plays("Forest")
            assertEquals(1, state.stack.size)
            resolveAll()
            answer(Answer.ColorChoice(color))
            expect { alice.pool.map { it.color } shouldBe listOf(color) }
        }
    }

    // CR 118.12: done, the counters follow; declined, neither happens
    @Test
    fun kessithGrowsOnlyIfLifeWasLost() {
        for (yes in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(kessith)
            alice.hand("Swamp")
            landfall("Swamp", "carol")
            may(yes)
            resolveAll()
            expect {
                carol.life shouldBe if (yes) 17 else 20
                bob.life shouldBe 20
                kessith.counters(p1p1) shouldBe if (yes) 3 else 0
            }
        }
    }

    // CR 510.4, 702.7b: 3 first-strike damage kills the 3/3 before it deals its own
    @Test
    fun geopedeStrikesFirstWithItsBonus() = scenario {
        alice.battlefield(geopede)
        alice.hand("Mountain")
        bob.battlefield(ox)
        alice.plays("Mountain")
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(geopede)
        allPass()
        bob.blocks(ox to geopede)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            ox.zone shouldBe Zone.Graveyard
            geopede.zone shouldBe Zone.Battlefield
        }
    }
}
