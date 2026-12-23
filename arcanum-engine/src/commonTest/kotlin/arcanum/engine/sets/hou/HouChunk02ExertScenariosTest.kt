package arcanum.engine.sets.hou

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/** Hour of Devastation chunk 02 in play: exert (CR 701.43) as an activated ability's cost, as a mana ability's cost and as an optional cost
 * to attack; "Whenever you exert a creature" once for each creature its controller exerts, by any of those, and not for an opponent's; a
 * creature exiled until the exerted source leaves, or not exiled when the source left first (CR 610.3a); exactly two target lands untapped;
 * combat damage to an exerted attacker prevented. */
class HouChunk02ExertScenariosTest {
    private val seedkeeper = Cards.invent("Oasis Seedkeeper", "{1}{G}", "Creature — Human Druid", """
        {1}, {T}: Untap target land.
        {1}, {T}, Exert this creature: Untap two target lands. (An exerted creature won't untap during your next untap step.)
    """.trimIndent(), "2/2")
    private val angel = Cards.invent("Angel of Stern Verdicts", "{2}{W}{W}", "Creature — Angel", """
        Flying, vigilance
        {2}{W}, {T}: Exile another target creature. Return that card to the battlefield under its owner's control at the beginning of the next end step.
        {2}{W}, {T}, Exert this creature: Exile another target creature until this creature leaves the battlefield. (An exerted creature won't untap during your next untap step.)
    """.trimIndent(), "3/3")
    private val ritualist = Cards.invent("Spring Ritualist", "{3}{G}", "Creature — Snake Druid", """
        {T}: Add one mana of any color.
        {T}, Exert this creature: Add two mana of any one color. (An exerted creature won't untap during your next untap step.)
    """.trimIndent(), "2/4")
    private val survivors = Cards.invent("Unbowed Survivors", "{1}{R}{W}", "Creature — Human Warrior", """
        You may exert this creature as it attacks. (It won't untap during your next untap step.)
        Whenever you exert a creature, this creature deals 1 damage to each opponent and you gain 1 life.
    """.trimIndent(), "3/3")
    private val steward = Cards.invent("Steward of Kinship", "{1}{W}", "Creature — Human Warrior",
        "{T}, Exert this creature: Create a 1/1 white Warrior creature token with vigilance. (An exerted creature won't untap during your next untap step.)",
        "2/2")
    private val vizier = Cards.invent("Vizier of the Honest", "{3}{W}", "Creature — Human Cleric", """
        You may exert this creature as it attacks. (It won't untap during your next untap step.)
        Whenever you exert a creature, tap target creature an opponent controls.
    """.trimIndent(), "3/2")
    private val scrapfighter = Cards.invent("Jackal Scrapfighter", "{2}{R}", "Creature — Jackal Warrior", """
        Menace
        You may exert this creature as it attacks. When you do, it gets +2/+0 until end of turn. (An exerted creature won't untap during your next untap step.)
    """.trimIndent(), "2/3")
    private val avenger = Cards.invent("Sunblessed Avenger", "{1}{W}", "Creature — Human Warrior",
        "You may exert this creature as it attacks. When you do, prevent all combat damage that would be dealt to it this turn. (An exerted " +
            "creature won't untap during your next untap step.)", "3/1")

    private val ogre = Cards.invent("Hou02 Hill Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val bear = Cards.invent("Hou02 Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val carolBear = Cards.invent("Hou02 Glade Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val finalWord = Cards.invent("Hou02 Final Word", "{1}{B}", "Instant", "Destroy target creature.")
    private val spark = Cards.invent("Hou02 Spark", "{R}", "Instant", "Hou02 Spark deals 1 damage to any target.")

    /** Libraries for [players] to draw from as turns pass. */
    private fun libraries(vararg players: ScenarioPlayer) = players.forEach { it.library("Plains", "Plains", "Plains", "Plains") }

    /** Alice declares [attackers] attacking [defender], each exerted as it attacks: the pair's number is the printed index of its "You may
     * exert this creature as it attacks" (CR 508.1g). */
    private fun Scenario.exertedAttack(vararg attackers: Pair<String, Int>, defender: ScenarioPlayer = bob) {
        perform(Input.DeclareAttackers(alice.id, attackers.map { (name, index) ->
            Attack(card(name), TargetRef.Player(defender.id), paying = listOf(AbilityOrigin.Printed(0, index)))
        }))
    }

    // CR 115.1, 601.2c: exactly two target lands, tapped ones too; CR 701.43a: exerted as the cost, it doesn't untap during Alice's next
    // untap step, while the land tapped for the {1} does
    @Test
    fun seedkeeperUntapsTwoLandsAndStaysTapped() = scenario {
        libraries(alice, bob)
        alice.battlefield(seedkeeper, "Forest")
        alice.battlefield("Plains", "Island", tapped = true)
        alice.activates(seedkeeper, ability = 1)
        val asked = decision<Decision.Targets>()
        assertEquals(2 to 2, asked.min to asked.max)
        targets("Plains", "Island")
        playOut()
        expect {
            "Plains".tapped shouldBe false
            "Island".tapped shouldBe false
            "Forest".tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            seedkeeper.tapped shouldBe true
            "Forest".tapped shouldBe false
        }
    }

    // CR 610.3: exiled until the Angel leaves the battlefield; CR 701.43a: exerted, the Angel stays tapped through Alice's next untap step;
    // CR 610.3c: when it dies, the creature returns under its owner's control
    @Test
    fun angelExilesUntilItLeaves() = scenario {
        libraries(alice, bob)
        alice.battlefield(angel, "Plains", "Plains", "Plains")
        bob.battlefield(ogre, "Swamp", "Swamp")
        bob.hand(finalWord)
        alice.activates(angel, ability = 1, target = ogre)
        playOut()
        expect { bob.exile has ogre }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            angel.tapped shouldBe true
            bob.exile has ogre
        }
        alice.passes()
        bob.casts(finalWord, target = angel)
        playOut()
        expect {
            alice.graveyard has angel
            bob.battlefield has ogre
            ogre.controller shouldBe bob.id
        }
    }

    // CR 610.3a: the Angel left the battlefield after its ability was activated and before it resolved, so the creature isn't exiled
    @Test
    fun angelExilesNothingWhenItLeftFirst() = scenario {
        alice.battlefield(angel, "Plains", "Plains", "Plains")
        bob.battlefield(ogre, "Swamp", "Swamp")
        bob.hand(finalWord)
        alice.activates(angel, ability = 1, target = ogre)
        alice.passes()
        bob.casts(finalWord, target = angel)
        playOut()
        expect {
            alice.graveyard has angel
            bob.battlefield has ogre
        }
    }

    // CR 106.1a, 106.3: two mana of one chosen colour; CR 605.1a: a mana ability still, with an exert cost; CR 605.1b, 603.3: exerting for mana
    // triggers "Whenever you exert a creature", which uses the Stack: 1 damage to each opponent (3 players) and 1 life once (CR 120.3);
    // CR 701.43a: the Ritualist doesn't untap during Alice's next untap step
    @Test
    fun ritualistExertedForManaTriggersSurvivors() = scenario(players = 3) {
        libraries(alice, bob, carol)
        alice.battlefield(ritualist, survivors)
        alice.activates(ritualist, ability = 1, color = Color.White)
        expect { alice.pool.map { it.color } shouldBe listOf<Color?>(Color.White, Color.White) }
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { ritualist.tapped shouldBe true }
    }

    // CR 701.43a: "Whenever you exert a creature" triggers for a creature Alice exerts as a cost and for one exerted as it attacks (CR
    // 701.43d, 508.1g), not for Bob exerting his own creature
    @Test
    fun survivorsTriggerOnEachExertOfTheirController() = scenario(players = 3) {
        alice.battlefield(survivors, steward)
        bob.battlefield(ritualist)
        alice.activates(steward)
        resolveAll()
        expect {
            alice.battlefield has "Warrior Token"
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
        alice.passes()
        bob.activates(ritualist, ability = 1, color = Color.Green)
        expect {
            stack.isEmpty()
            alice.life shouldBe 21
        }
        advanceTo(TurnStep.DeclareAttackers)
        exertedAttack(survivors to 0)
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 22
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 15 }
    }

    // CR 603.2c: exerting two creatures as they attack triggers "Whenever you exert a creature" twice: Bob's and Carol's creatures are tapped
    // (any opponent's, CR 115.1); CR 603.12: the Scrapfighter's "When you do" gives it +2/+0; Bob's tapped creature can't block (CR 509.1a)
    @Test
    fun vizierTapsOnceForEachCreatureExerted() = scenario(players = 3) {
        alice.battlefield(vizier, scrapfighter)
        bob.battlefield(bear)
        carol.battlefield(carolBear)
        advanceTo(TurnStep.DeclareAttackers)
        exertedAttack(vizier to 0, scrapfighter to 1)
        val picks = ArrayDeque(listOf(bear, carolBear))
        var guard = 20
        while (guard-- > 0) {
            when (val d = pending) {
                is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
                is Decision.Targets -> answer(Answer.Targets(listOf(target(picks.removeFirst()))))
                null -> if (state.stack.isEmpty()) break else allPass()
                else -> fail("Unexpected decision $d")
            }
        }
        expect {
            bear.tapped shouldBe true
            carolBear.tapped shouldBe true
            scrapfighter.power shouldBe 4
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 13
            carol.life shouldBe 20
        }
    }

    // CR 615.1a, 510.2: exerted as it attacks, the Avenger is dealt no combat damage this turn and its blocker dies; damage that isn't
    // combat damage is still dealt
    @Test
    fun avengerTakesNoCombatDamageWhenExerted() = scenario {
        alice.battlefield(avenger, "Mountain")
        alice.hand(spark)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        exertedAttack(avenger to 0)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to avenger)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has ogre
            alice.battlefield has avenger
        }
        alice.casts(spark, target = avenger)
        resolveAll()
        expect { alice.graveyard has avenger }
    }
}
