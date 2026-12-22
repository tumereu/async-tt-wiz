package arcanum.engine.sets.dom

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The DOM kicker cards of chunk 01 that give the engine something new, played: the invented names carry the oracle text of Fight with
 * Fire, Grunn, the Lonely King, Skizzik and Goblin Barrage.
 */
class DomChunk01KickerScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val duel = Cards.invent("Duel of Embers", "{2}{R}", "Sorcery", """
        Kicker {5}{R} (You may pay an additional {5}{R} as you cast this spell.)
        Duel of Embers deals 5 damage to target creature. If this spell was kicked, it deals 10 damage divided as you choose among any number of targets instead. (Those targets can include players and planeswalkers.)
    """)
    private val brukk = Cards.invent("Brukk, the Solitary Lord", "{4}{G}{G}", "Legendary Creature — Ape Warrior", """
        Kicker {3} (You may pay an additional {3} as you cast this spell.)
        If Brukk was kicked, it enters with five +1/+1 counters on it.
        Whenever Brukk attacks alone, double its power and toughness until end of turn.
    """, "5/5")
    private val skitter = Cards.invent("Cinderskitter", "{3}{R}", "Creature — Elemental", """
        Kicker {R} (You may pay an additional {R} as you cast this spell.)
        Trample, haste
        At the beginning of the end step, if this creature wasn't kicked, sacrifice it.
    """, "5/3")
    private val salvo = Cards.invent("Shrapnel Salvo", "{3}{R}", "Sorcery", """
        Kicker—Sacrifice an artifact or Goblin. (You may sacrifice an artifact or Goblin in addition to any other costs as you cast this spell.)
        Shrapnel Salvo deals 4 damage to target creature. If this spell was kicked, it also deals 4 damage to target player or planeswalker.
    """)
    private val brute = Cards.invent("Ridgeback Brute", "{3}{G}", "Creature — Beast", "", "5/5")
    private val colossus = Cards.invent("Cragborn Colossus", "{6}", "Artifact Creature — Golem", "", "7/7")
    private val ox = Cards.invent("Pasture Ox", "{1}{W}", "Creature — Ox", "", "2/2")
    private val goblin = Cards.invent("Emberhill Goblin", "{R}", "Creature — Goblin", "", "1/1")
    private val giant = Cards.invent("Shalefist Brute", "{2}{R}", "Creature — Giant", "", "3/4")

    // CR 702.33g, 601.2c: unkicked, the one target is a creature (no player offered), dealt 5
    @Test
    fun fightWithFireUnkickedTargetsOnlyACreature() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", ox)
        bob.battlefield(brute)
        alice.hand(duel)
        alice.casts(duel, kicked = 0)
        val asked = decision<Decision.Targets>()
        assertEquals("creature", asked.slot)
        assertEquals(setOf(target(brute), target(ox)), asked.options.toSet())
        answer(Answer.Targets(listOf(target(brute))))
        playOut()
        expect {
            bob.graveyard has brute
            alice.battlefield has ox
            bob.life shouldBe 20
        }
    }

    // CR 702.33g, 601.2c: kicked, no creature target is chosen; CR 601.2d, 115.4: 10 damage divided among a creature and two players
    @Test
    fun fightWithFireKickedDividesTenAmongAnyNumberOfTargets() = scenario(players = 3) {
        alice.battlefield(*Array(9) { "Mountain" })
        bob.battlefield(colossus)
        alice.hand(duel)
        alice.casts(duel, kicked = 1)
        assertEquals("any", decision<Decision.Targets>().slot)
        answer(Answer.Targets(listOf(target(colossus), target("bob"), target("carol"))))
        answer(Answer.Division(listOf(Share(target(colossus), 7), Share(target("bob"), 2), Share(target("carol"), 1))))
        playOut()
        expect {
            bob.graveyard has colossus
            bob.life shouldBe 18
            carol.life shouldBe 19
            alice.life shouldBe 20
        }
    }

    // CR 506.5, 701.10b: attacking alone, a 10/10 (five +1/+1 counters) gets +10/+10 until end of turn
    @Test
    fun grunnAttackingAloneDoublesItsPowerAndToughness() = scenario {
        alice.battlefield(brukk, counters = listOf(p1p1 to 5))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brukk)
        resolveAll()
        expect {
            brukk.power shouldBe 20
            brukk.toughness shouldBe 20
        }
    }

    // CR 506.5: with another attacker it doesn't attack alone
    @Test
    fun grunnAttackingWithAnotherCreatureStaysTheSame() = scenario {
        alice.battlefield(brukk, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brukk, ox)
        resolveAll()
        expect {
            brukk.power shouldBe 5
            brukk.toughness shouldBe 5
        }
    }

    // CR 702.33d, 603.4: unkicked, it is sacrificed at the beginning of the end step
    @Test
    fun skizzikUnkickedIsSacrificedAtTheEndStep() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(skitter)
        alice.casts(skitter, kicked = 0)
        resolveAll()
        expect { alice.battlefield has skitter }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.graveyard has skitter }
    }

    // CR 702.33d, 603.4: kicked, the permanent's spell was kicked, so it stays through the end step
    @Test
    fun skizzikKickedStaysThroughTheEndStep() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(skitter)
        alice.casts(skitter, kicked = 1)
        resolveAll()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.battlefield has skitter
            alice.graveyard lacks skitter
        }
    }

    // CR 702.33a: kicked by sacrificing a Goblin as the spell is cast; CR 702.33g, 601.2c: the player is a target only when kicked
    @Test
    fun goblinBarrageKickedAlsoDealsFourToAPlayer() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", goblin)
        bob.battlefield(giant)
        alice.hand(salvo)
        alice.casts(salvo, targets = listOf(giant, "carol"), kicked = 1, choosing = listOf(goblin))
        resolveAll()
        expect {
            alice.graveyard has goblin
            bob.graveyard has giant
            carol.life shouldBe 16
            bob.life shouldBe 20
        }
    }

    // CR 702.33g: unkicked, no player or planeswalker is chosen and nothing is sacrificed
    @Test
    fun goblinBarrageUnkickedDealsFourToTheCreatureOnly() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", goblin)
        bob.battlefield(giant)
        alice.hand(salvo)
        alice.casts(salvo, target = giant, kicked = 0)
        resolveAll()
        expect {
            alice.battlefield has goblin
            bob.graveyard has giant
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }
}
