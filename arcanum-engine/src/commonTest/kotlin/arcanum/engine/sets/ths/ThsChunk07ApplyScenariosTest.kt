package arcanum.engine.sets.ths

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Chunk 7 of THS: attack triggers that count or lift the attackers, an extra block, pumps of up to two creatures, combat damage to players
 * prevented, a scry trigger, a creature that must be blocked. */
class ThsChunk07ApplyScenariosTest {
    private val runner = Cards.invent("Phalanx Runner", "{R}{W}", "Creature — Human Soldier",
        "Whenever this creature attacks, it gets +X/+0 until end of turn, where X is the number of attacking creatures you control.", "1/2")
    private val pegasus = Cards.invent("Skybridle Pegasus", "{1}{W}", "Creature — Pegasus", """
        Flying
        Whenever this creature attacks, each attacking Human gains flying until end of turn.
    """, "1/1")
    private val chimera = Cards.invent("Saltcliff Chimera", "{3}{U}", "Creature — Chimera", """
        Flying
        {1}{W}: This creature can block an additional creature this turn.
    """, "1/5")
    private val thrust = Cards.invent("Paired Thrust", "{R}", "Instant",
        "Up to two target creatures each get +1/+0 and gain first strike until end of turn. (They deal combat damage before creatures without first strike.)")
    private val gambit = Cards.invent("Backalley Gambit", "{3}{B}", "Instant",
        "Up to two target creatures each get +1/+1 and gain lifelink until end of turn.")
    private val guard = Cards.invent("Guard the Homestead", "{1}{G}", "Instant", "Prevent all combat damage that would be dealt to players this turn.")
    private val adept = Cards.invent("Emberspeech Adept", "{2}{R}", "Creature — Human Shaman",
        "Whenever you scry, this creature gets +2/+0 and gains first strike until end of turn.", "2/3")
    private val catoblepas = Cards.invent("Fetid Catoblepas", "{5}{B}", "Creature — Beast", """
        {2}{G}: This creature must be blocked this turn if able.
        When this creature dies, target creature an opponent controls gets -3/-3 until end of turn.
    """, "3/3")
    private val skullsplitter = Cards.invent("Horned Skullsplitter", "{2}{R}", "Creature — Minotaur Berserker", """
        Haste
        When this creature enters, it gets +2/+0 until end of turn.
    """, "2/2")

    private val scorching = Cards.invent("Plain Scorching", "{R}", "Instant", "Plain Scorching deals 3 damage to any target.")
    private val glint = Cards.invent("Glint of the Oracle", "{U}", "Instant", "Scry 2.")
    private val sage = Cards.invent("Wayside Sage", "{2}{G}", "Legendary Planeswalker — Sage", "[+1]: You gain 1 life.", loyalty = "4")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(8) { "Forest" }) }

    // ---- Phalanx Runner

    // CR 608.2h, 611.2d: X is counted as the trigger resolves: the Runner itself and the Ogre, which attacks another player, neither the Calf
    // destroyed in response nor the creatures that stayed home; it stays 2 when the Ogre goes too
    @Test
    fun theRunnerCountsTheAttackersOnceAsTheTriggerResolves() = scenario(players = 3) {
        alice.battlefield(runner, calf, ogre, votary)
        bob.battlefield(behemoth)
        bob.hand(unmaking, unmaking)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(runner), TargetRef.Player(bob.id)), Attack(card(calf), TargetRef.Player(bob.id)),
            Attack(card(ogre), TargetRef.Player(carol.id)))))
        bob.castsWithoutCosts(unmaking, target = calf)
        resolveAll()
        expect {
            alice.graveyard has calf
            runner.power shouldBe 3
            runner.toughness shouldBe 2
        }
        bob.castsWithoutCosts(unmaking, target = ogre)
        resolveAll()
        expect {
            alice.graveyard has ogre
            runner.power shouldBe 3
        }
    }

    // ---- Skybridle Pegasus

    // CR 611.2c, 702.9b: the attacking Human flies over the Ogre; the Calf, no Human, can be blocked by it, and the Human at home doesn't fly;
    // the flying ends with the turn
    @Test
    fun thePegasusLiftsOnlyTheHumansAttackingWithIt() = scenario {
        libraries()
        alice.battlefield(pegasus, votary, calf, adept)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pegasus, votary, calf)
        resolveAll()
        expect {
            votary hasKeyword Keyword.Flying.kind
            calf lacksKeyword Keyword.Flying.kind
            adept lacksKeyword Keyword.Flying.kind
        }
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ogre to votary) }
        bob.blocks(ogre to calf)
        fightOut()
        expect {
            bob.life shouldBe 18
            alice.graveyard has calf
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { votary lacksKeyword Keyword.Flying.kind }
    }

    // ---- Saltcliff Chimera

    // CR 509.1a, 510.1d: one activation: two attackers at once, not three
    @Test
    fun theChimeraBlocksOneMoreCreature() = scenario {
        alice.battlefield(calf, ogre, votary)
        bob.battlefield(chimera)
        bob.activatesWithoutCosts(chimera)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, ogre, votary)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(chimera to calf, chimera to ogre, chimera to votary) }
        bob.blocks(chimera to calf, chimera to ogre)
        fightOut()
        expect {
            bob.life shouldBe 19
            bob.graveyard has chimera
        }
    }

    // CR 509.1a: each activation adds one: three attackers after two
    @Test
    fun eachActivationAddsABlock() = scenario {
        alice.battlefield(calf, ogre, votary)
        bob.battlefield(chimera)
        repeat(2) { bob.activatesWithoutCosts(chimera) }
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, ogre, votary)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(chimera to calf, chimera to ogre, chimera to votary)
        fightOut()
        expect { bob.life shouldBe 20 }
    }

    // ---- Paired Thrust

    // CR 510.4, 702.7b: the Ogre deals its 5 first, so the Behemoth deals it nothing; the other target may be an opponent's
    @Test
    fun theThrustLetsTheOgreStrikeFirst() = scenario {
        alice.battlefield(ogre)
        alice.hand(thrust)
        bob.battlefield(behemoth, calf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(behemoth to ogre)
        alice.castsWithoutCosts(thrust, targets = listOf(ogre, calf))
        resolveAll()
        expect {
            ogre.power shouldBe 5
            calf.power shouldBe 3
            calf.toughness shouldBe 2
            calf hasKeyword Keyword.FirstStrike.kind
        }
        fightOut()
        expect {
            bob.graveyard has behemoth
            alice.battlefield has ogre
        }
    }

    // CR 608.2b: one target has gone, the other still gets everything
    @Test
    fun theThrustStillHelpsTheTargetThatIsLeft() = scenario {
        alice.battlefield(ogre, calf)
        alice.hand(thrust)
        bob.hand(unmaking)
        alice.castsWithoutCosts(thrust, targets = listOf(calf, ogre))
        bob.castsWithoutCosts(unmaking, target = calf)
        resolveAll()
        expect {
            alice.graveyard has calf
            ogre.power shouldBe 5
            ogre hasKeyword Keyword.FirstStrike.kind
        }
    }

    // CR 115.6, 601.2c: none, one or two targets, whoever controls them; with none it resolves and does nothing
    @Test
    fun theThrustNeedsNoTarget() = scenario(players = 3) {
        alice.battlefield("Mountain", ogre)
        alice.hand(thrust)
        bob.battlefield(calf)
        carol.battlefield(behemoth)
        alice.casts(thrust)
        val asked = decision<Decision.Targets>()
        assertEquals(0, asked.min)
        assertEquals(2, asked.max)
        assertEquals(setOf(target(ogre), target(calf), target(behemoth)), asked.options.toSet())
        answer(Answer.Targets(emptyList()))
        playOut()
        expect {
            alice.graveyard has thrust
            ogre.power shouldBe 4
        }
    }

    // ---- Backalley Gambit

    // CR 702.15b, 510.2: each creature's own controller gains the life for its damage
    @Test
    fun theGambitsLifeGoesToEachCreaturesController() = scenario(players = 3) {
        alice.battlefield(calf)
        alice.hand(gambit)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to calf)
        alice.castsWithoutCosts(gambit, targets = listOf(calf, ogre))
        resolveAll()
        fightOut()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 25
            carol.life shouldBe 20
            alice.graveyard has calf
            ogre.toughness shouldBe 5
        }
    }

    // ---- Guard the Homestead

    // CR 615.1a, 510.2: no player is dealt combat damage, whoever cast it; creatures and a planeswalker are, and a spell's damage isn't combat damage
    @Test
    fun theHomesteadGuardsPlayersFromCombatDamageOnly() = scenario(players = 3) {
        alice.battlefield(ogre, calf, votary, behemoth)
        bob.battlefield(adept)
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 4))
        bob.hand(guard, scorching)
        bob.castsWithoutCosts(guard)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(ogre), TargetRef.Player(bob.id)), Attack(card(behemoth), TargetRef.Player(bob.id)),
            Attack(card(votary), TargetRef.Object(card(sage))), Attack(card(calf), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(adept to behemoth)
        fightOut()
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 20
            sage.counters(CounterKind.Loyalty) shouldBe 3
            bob.graveyard has adept
        }
        bob.castsWithoutCosts(scorching, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 17 }
    }

    // ---- Emberspeech Adept

    // CR 701.22d, 603.2: once for each scry of Alice's, after it; not for Bob's
    @Test
    fun eachOfAlicesScriesStrengthensTheAdept() = scenario(players = 3) {
        libraries()
        alice.battlefield(adept)
        alice.hand(glint, glint)
        bob.hand(glint)
        bob.castsWithoutCosts(glint)
        playOut()
        expect {
            bob.graveyard has glint
            adept.power shouldBe 2
            adept lacksKeyword Keyword.FirstStrike.kind
        }
        for (power in listOf(4, 6)) {
            alice.castsWithoutCosts(glint)
            playOut()
            expect {
                adept.power shouldBe power
                adept.toughness shouldBe 3
                adept hasKeyword Keyword.FirstStrike.kind
            }
        }
    }

    // ---- Fetid Catoblepas

    // CR 509.1c: Bob must block it, with whichever creature; CR 603.3d, 704.5g: as it dies any opponent's creature may be its target, and the
    // Behemoth, dealt 3 damage, dies of -3/-3
    @Test
    fun theCatoblepasIsBlockedAndPoisonsItsKiller() = scenario(players = 3) {
        alice.battlefield(catoblepas, calf)
        bob.battlefield(behemoth, votary)
        carol.battlefield(ogre)
        alice.activatesWithoutCosts(catoblepas)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(catoblepas, calf, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks() }
        assertFailsWith<IllegalArgumentException> { bob.blocks(behemoth to calf) }
        bob.blocks(behemoth to catoblepas)
        fightOut()
        val asked = decision<Decision.Targets>()
        assertEquals(alice.id, asked.player)
        assertEquals(setOf(target(behemoth), target(votary), target(ogre)), asked.options.toSet())
        expect { alice.graveyard has catoblepas }
        answer(Answer.Targets(listOf(target(behemoth))))
        resolveAll()
        expect {
            bob.graveyard has behemoth
            bob.life shouldBe 18
        }
    }

    // CR 509.1c: without the ability nothing has to block it
    @Test
    fun theCatoblepasNeedsItsAbilityToBeBlocked() = scenario {
        alice.battlefield(catoblepas)
        bob.battlefield(behemoth)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(catoblepas)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks()
        fightOut()
        expect { bob.life shouldBe 17 }
    }

    // ---- Horned Skullsplitter

    // CR 603.6a, 702.10b, 514.2: it attacks as a 4/2 the turn it enters and is a 2/2 afterwards
    @Test
    fun theSkullsplitterHitsHardestAtOnce() = scenario {
        libraries()
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(skullsplitter)
        alice.casts(skullsplitter)
        resolveAll()
        expect {
            skullsplitter.zone shouldBe Zone.Battlefield
            skullsplitter.power shouldBe 4
            skullsplitter.toughness shouldBe 2
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(skullsplitter)
        fightOut()
        expect { bob.life shouldBe 16 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { skullsplitter.power shouldBe 2 }
    }
}
