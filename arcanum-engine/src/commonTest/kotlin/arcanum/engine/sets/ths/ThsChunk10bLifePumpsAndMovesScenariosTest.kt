package arcanum.engine.sets.ths

import arcanum.api.Color
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.seal
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import kotlin.test.Test
import kotlin.test.assertEquals

/** Chunk 10b of THS: life drained from every opponent, Minotaurs pumped, exiles as a creature enters or dies, X creatures turned into Boars, a
 * white permanent or a weak creature exiled, and cards returned from the graveyard. */
class ThsChunk10bLifePumpsAndMovesScenariosTest {
    private val almsbearer = Cards.invent("Almsbearer of the Shore", "{2}{W}", "Creature — Human Cleric",
        "{2}{B}: Each opponent loses 1 life. You gain life equal to the life lost this way.", "1/4")
    private val shaman = Cards.invent("Bullwrath Shaman", "{1}{R}{R}", "Creature — Minotaur Shaman", """
        Trample
        Other Minotaur creatures you control get +1/+1 and have trample.
    """, "2/3")
    private val archon = Cards.invent("Cinder Archon", "{4}{W}{W}{B}{B}", "Creature — Archon", """
        Flying
        When this creature enters or dies, exile target permanent.
    """, "5/5")
    private val sty = Cards.invent("Rite of the Sty", "{X}{U}{U}", "Sorcery",
        "Exile X target creatures. For each creature exiled this way, its controller creates a 2/2 green Boar creature token.")
    private val glare = Cards.invent("Glare of Impiety", "{1}{W}", "Sorcery", "Exile target white permanent.")
    private val exhalation = Cards.invent("Final Exhalation", "{1}{W}", "Instant",
        "Exile target creature with power 2 or less. Its controller gains 4 life.")
    private val wall = Cards.invent("Reciting Wall", "{4}{U}", "Creature — Wall", """
        Defender
        When this creature enters, you may return target instant or sorcery card from your graveyard to your hand.
    """, "0/4")
    private val gorgon = Cards.invent("Gravebloom Gorgon", "{3}{B}{G}", "Creature — Gorgon",
        "When this creature enters, you may return target creature or enchantment card from your graveyard to your hand.", "4/3")

    private val bull = Cards.invent("Hollow-Horn Bull", "{1}{R}", "Creature — Minotaur", "", "2/3")
    private val stranger = Cards.invent("Labyrinth Bull", "{1}{R}", "Creature — Minotaur", "", "2/2")
    private val pilgrim = Cards.invent("Wayside Pilgrim", "{W}", "Creature — Human", "", "1/1")
    private val envoy = Cards.invent("Twinhue Envoy", "{W}{U}", "Creature — Human Advisor", "", "2/2")
    private val whiteSeal = Cards.invent("Dawnlit Seal", "{W}{W}{W}{W}", "Enchantment", "You have no maximum hand size.")
    private val muster = Cards.invent("Plain Muster", "{G}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val growth = Cards.invent("Plain Growth", "{G}", "Instant", "Put a +1/+1 counter on target creature.")
    private val study = Cards.invent("Plain Study", "{1}{U}", "Instant", "Draw two cards.")

    /** [thief] has controlled [creature], another player's, since an earlier turn. */
    private fun Scenario.stolen(thief: ScenarioPlayer, creature: String) =
        effect(thief, Mechanic.ControlledBy(Players.You), on = listOf(creature), duration = Duration.Indefinitely)

    // ---- Almsbearer of the Shore

    // CR 608.2c: 1 life from each of two opponents is 2 life lost this way
    @Test
    fun theAlmsbearerGainsWhatAllOpponentsLost() = scenario(players = 3) {
        alice.battlefield(almsbearer, "Swamp", "Plains", "Plains")
        alice.activates(almsbearer)
        resolveAll()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // ---- Bullwrath Shaman

    // CR 613.4c, 702.19b: Alice's other Minotaur tramples over a blocker as a 3/4; the Shaman, the Calf and Bob's Minotaur stay as they are
    @Test
    fun theShamansBullTramplesOverABlocker() = scenario {
        alice.battlefield(shaman, bull, calf)
        bob.battlefield(stranger, votary)
        expect {
            bull.power shouldBe 3
            bull.toughness shouldBe 4
            shaman.power shouldBe 2
            calf.power shouldBe 2
            calf lacksKeyword Keyword.Trample.kind
            stranger.power shouldBe 2
            stranger lacksKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bull)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(votary to bull)
        fightOut()
        expect {
            bob.graveyard has votary
            bob.life shouldBe 18
        }
    }

    // ---- Cinder Archon

    // CR 603.6a, 603.10a: any permanent, a land or the Archon itself too; again as it dies, when it is no permanent any more
    @Test
    fun theArchonExilesAsItEntersAndAsItDies() = scenario {
        alice.hand(archon)
        bob.battlefield(ogre, "Forest", seal)
        bob.hand(unmaking)
        alice.castsWithoutCosts(archon)
        resolve()
        assertEquals(listOf(archon, ogre, "Forest", seal).map { target(it) }.toSet(), decision<Decision.Targets>().options.toSet())
        playOut("Forest")
        expect { bob.exile.names shouldBe listOf("Forest") }
        bob.castsWithoutCosts(unmaking, target = archon)
        resolve()
        assertEquals(setOf(target(ogre), target(seal)), decision<Decision.Targets>().options.toSet())
        playOut(ogre)
        expect {
            alice.graveyard has archon
            bob.exile has ogre
            bob.battlefield.names shouldBe listOf(seal)
        }
    }

    // CR 603.3d, 700.4: alone on the battlefield it must target itself; exiled, it hasn't died, so nothing triggers again
    @Test
    fun theArchonAloneExilesItself() = scenario {
        alice.hand(archon)
        alice.castsWithoutCosts(archon)
        playOut()
        expect {
            alice.exile has archon
            stack.isEmpty()
        }
    }

    // ---- Rite of the Sty

    // CR 608.2b, 608.2h: Alice's own Calf and the Ogre Bob controls become Boars for those players, not for the Ogre's owner Carol; her
    // Behemoth, destroyed in response, wasn't exiled this way
    @Test
    fun theRiteGivesABoarForEachCreatureReallyExiled() = scenario(players = 3) {
        alice.battlefield(calf, "Island", "Island", "Island", "Island", "Island")
        alice.hand(sty)
        bob.hand(unmaking)
        carol.battlefield(ogre, behemoth)
        stolen(bob, ogre)
        alice.casts(sty, x = 3, targets = listOf(calf, ogre, behemoth))
        bob.castsWithoutCosts(unmaking, target = behemoth)
        playOut()
        expect {
            alice.exile has calf
            carol.exile has ogre
            carol.graveyard has behemoth
            "Boar Token".power shouldBe 2
            "Boar Token".toughness shouldBe 2
            "Boar Token".colors shouldBe listOf(Color.Green)
        }
        assertEquals(listOf(alice.id, bob.id), tokens("Boar Token").map { state.objOrThrow(it).controller })
    }

    // CR 111.7, 111.8: a token is exiled too before it ceases to exist
    @Test
    fun aTokenExiledByTheRiteBecomesABoar() = scenario {
        alice.hand(muster, sty)
        alice.castsWithoutCosts(muster)
        resolveAll()
        assertEquals(1, tokens("Soldier Token").size)
        alice.castsWithoutCosts(sty, x = 1, target = "Soldier Token")
        resolveAll()
        assertEquals(0, tokens("Soldier Token").size)
        assertEquals(1, tokens("Boar Token").size)
    }

    // ---- Glare of Impiety

    // CR 105.2, 110.1: white and multicolored with white, creature or not; no blue, red or colorless permanent, a Plains included
    @Test
    fun theGlareTakesAnyWhitePermanent() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(glare)
        bob.battlefield(pilgrim, envoy, whiteSeal, ogre, seal)
        alice.casts(glare)
        assertEquals(setOf(target(pilgrim), target(envoy), target(whiteSeal)), decision<Decision.Targets>().options.toSet())
        playOut(whiteSeal)
        expect { bob.exile.names shouldBe listOf(whiteSeal) }
    }

    // ---- Final Exhalation

    // CR 608.2h: Bob, who controls Carol's Calf, gains the life; CR 608.2b: with power 3 as the spell resolves, it does nothing
    @Test
    fun theExhalationsLifeGoesToTheCreaturesController() {
        for ((grown, life) in listOf(false to 24, true to 20)) scenario(players = 3) {
            alice.battlefield("Plains", "Plains", votary)
            alice.hand(exhalation)
            bob.hand(growth)
            carol.battlefield(calf, ogre)
            stolen(bob, calf)
            alice.casts(exhalation)
            assertEquals(setOf(target(votary), target(calf)), decision<Decision.Targets>().options.toSet())
            answer(Answer.Targets(listOf(target(calf))))
            (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
            if (grown) bob.castsWithoutCosts(growth, target = calf)
            playOut()
            expect {
                (calf in bob.battlefield.names) shouldBe grown
                (calf in carol.exile.names) shouldBe !grown
                bob.life shouldBe life
                alice.life shouldBe 20
                carol.life shouldBe 20
            }
        }
    }

    // ---- Reciting Wall, Gravebloom Gorgon

    // CR 603.5: an instant or sorcery card in Alice's own graveyard, if she still wants it as the ability resolves
    @Test
    fun theWallMayReturnAnInstantOrSorcery() {
        for (may in listOf(true, false)) scenario {
            alice.hand(wall)
            alice.graveyard(study, sty, calf, seal)
            bob.graveyard(unmaking)
            alice.castsWithoutCosts(wall)
            resolve()
            assertEquals(setOf(target(study), target(sty)), decision<Decision.Targets>().options.toSet())
            playOut(study, may = may)
            expect {
                alice.hand.names shouldBe if (may) listOf(study) else emptyList()
                (study in alice.graveyard.names) shouldBe !may
            }
        }
    }

    // CR 603.5: a creature or enchantment card in Alice's own graveyard
    @Test
    fun theGorgonMayReturnACreatureOrEnchantment() {
        for (may in listOf(true, false)) scenario {
            alice.hand(gorgon)
            alice.graveyard(study, calf, seal, "Forest")
            bob.graveyard(ogre)
            alice.castsWithoutCosts(gorgon)
            resolve()
            assertEquals(setOf(target(calf), target(seal)), decision<Decision.Targets>().options.toSet())
            playOut(seal, may = may)
            expect {
                alice.hand.names shouldBe if (may) listOf(seal) else emptyList()
                (seal in alice.graveyard.names) shouldBe !may
            }
        }
    }
}
