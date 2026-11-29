package arcanum.engine.sets.mid

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.state.GameStatus
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** MID chunk 13: what the engine hadn't played among its Equipment, surveil, cost-change and counterspell cards: a death trigger that pays
 * life for the dead creature's power, a tap-three cost that takes only your own untapped creatures, a night-only cost reduction, an
 * attach-on-entering Equipment, and two exiling counterspells. Invented names carry the oracle text of the real cards. */
class MidChunk13EquipSurveilCostsScenariosTest {
    private val mask = Cards.invent("Mid13 Mask of Tarvoth", "{1}{B}{B}", "Legendary Artifact — Equipment", """
        Equipped creature has flying and lifelink.
        Whenever equipped creature dies, you may pay X life, where X is its power. If you do, draw X cards.
        Equip {3}
    """)
    private val zombie = Cards.invent("Mid13 Pantry Zombie", "{U}", "Creature — Zombie", """
        Defender
        Tap three untapped creatures you control: Surveil 1. (Look at the top card of your library. You may put that card into your graveyard.)
    """, "1/3")
    private val slash = Cards.invent("Mid13 Nightfall Slash", "{2}{R}", "Instant", """
        This spell costs {2} less to cast if it's night.
        Mid13 Nightfall Slash deals 3 damage to any target.
    """)
    private val armor = Cards.invent("Mid13 Thornwrap Armor", "{1}{G}", "Artifact — Equipment", """
        When this Equipment enters, attach it to target creature you control.
        Equipped creature gets +2/+1.
        Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val cover = Cards.invent("Mid13 Cunning Cover", "{2}{U}{U}", "Instant",
        "Counter target spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard. You may shuffle up to four target cards from your graveyard into your library.")
    private val toll = Cards.invent("Mid13 Toll of the Dead", "{2}{U}", "Instant",
        "Counter target spell unless its controller pays {4}. Create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)")
    private val strike = Cards.invent("Mid13 Strike", "{B}", "Instant", "Destroy target creature.")
    private val bear = Cards.invent("Mid13 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Mid13 Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val golem = Cards.invent("Mid13 Golem", "{2}", "Artifact Creature — Golem", "", "2/2")

    private fun Scenario.night() = change(Change.GameStatusChanged(null, GameStatus.DayNight(night = true)))

    // CR 700.4, 608.2h, 119.4: the dead creature's power (2) is the life paid and the cards drawn
    @Test
    fun maskPaysLifeForTheDeadCreaturesPowerAndDraws() = scenario {
        alice.battlefield(mask, bear, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(strike)
        alice.library(ogre, golem, golem)
        alice.activates(mask, target = bear)
        resolveAll()
        alice.casts(strike, target = bear)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            alice.life shouldBe 18
            alice.hand.size shouldBe 2
        }
    }

    // CR 119.4: declining the payment draws nothing and costs no life
    @Test
    fun maskDeclinedPaysNothing() = scenario {
        alice.battlefield(mask, bear, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(strike)
        alice.library(ogre, golem, golem)
        alice.activates(mask, target = bear)
        resolveAll()
        alice.casts(strike, target = bear)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.hand.size shouldBe 0
        }
    }

    // CR 702.15a, 702.9a: the attached creature has flying and lifelink
    @Test
    fun maskGivesFlyingAndLifelink() = scenario {
        alice.battlefield(mask, bear, "Swamp", "Swamp", "Swamp")
        alice.activates(mask, target = bear)
        resolveAll()
        expect {
            bear hasKeyword arcanum.api.Keyword.Flying.kind
            bear hasKeyword arcanum.api.Keyword.Lifelink.kind
        }
    }

    // Audit (incorrect): CR 118.3, 701.25a: three own untapped creatures are tapped, then the surveil puts the card in the graveyard
    @Test
    fun zombieTapsThreeOwnCreaturesToSurveil() = scenario {
        alice.battlefield(zombie, bear, ogre)
        alice.library("Island", "Forest")
        alice.activates(zombie, choosing = listOf(zombie, bear, ogre))
        resolveAll()
        alice.chooses("Island")
        resolveAll()
        expect {
            zombie.tapped shouldBe true
            bear.tapped shouldBe true
            alice.graveyard has "Island"
        }
    }

    // Audit (incorrect): an opponent's creature can't be tapped for the cost
    @Test
    fun zombieCantTapTheOpponentsCreature() = scenario {
        alice.battlefield(zombie, bear)
        bob.battlefield(ogre)
        alice.library("Island", "Forest")
        assertFailsWith<Throwable> { alice.activates(zombie, choosing = listOf(zombie, bear, ogre)) }
    }

    // Audit (incorrect): a tapped creature can't be tapped for the cost
    @Test
    fun zombieCantTapATappedCreature() = scenario {
        alice.battlefield(zombie, bear)
        alice.battlefield(ogre, tapped = true)
        alice.library("Island", "Forest")
        assertFailsWith<Throwable> { alice.activates(zombie, choosing = listOf(zombie, bear, ogre)) }
    }

    // CR 601.2f, 726.2: at night the spell costs {R}
    @Test
    fun slashCostsOneAtNight() = scenario {
        alice.battlefield("Mountain")
        alice.hand(slash)
        night()
        alice.casts(slash, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 17 }
    }

    // CR 601.2f: by day it costs all three
    @Test
    fun slashCostsThreeByDay() = scenario {
        alice.battlefield("Mountain")
        alice.hand(slash)
        assertTrue(Engine.options(state, alice.id).none { it is Input.Cast && it.card == card(slash) })
    }

    // CR 603.3d, 301.5, 613.4c: the Equipment attaches as it enters and the bonus applies
    @Test
    fun armorAttachesOnEnteringAndPumps() = scenario {
        alice.battlefield(bear, "Forest", "Forest")
        alice.hand(armor)
        alice.casts(armor)
        resolveAll()
        targetsIfAsked(bear)
        resolveAll()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 3
        }
    }

    // CR 701.6a, 614.6, 701.24: the countered spell is exiled, then up to four graveyard cards are shuffled into the library
    @Test
    fun coverExilesTheSpellAndShufflesGraveyardCards() = scenario {
        bob.battlefield("Mountain", "Mountain")
        bob.hand(golem)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(cover)
        alice.graveyard(ogre, bear)
        turn(active = bob)
        bob.casts(golem)
        bob.passes()
        alice.casts(cover, targets = listOf(golem, ogre, bear))
        resolveAll()
        if (pending is Decision.May) alice.answers(Answer.YesNo(true))
        resolveAll()
        expect {
            golem.zone shouldBe Zone.Exile
            alice.graveyard.names shouldBe listOf("Mid13 Cunning Cover")
            alice.library.size shouldBe 2
        }
    }

    // CR 118.12a, 111.4, 702.147a: not paying counters the spell; the Zombie token has decayed
    @Test
    fun tollCountersAndMakesADecayedZombie() = scenario {
        bob.battlefield("Mountain", "Mountain")
        bob.hand(golem)
        alice.battlefield("Island", "Island", "Island")
        alice.hand(toll)
        turn(active = bob)
        bob.casts(golem)
        bob.passes()
        alice.casts(toll, target = golem)
        resolveAll()
        if (pending is Decision.May) bob.answers(Answer.YesNo(false))
        resolveAll()
        expect {
            bob.graveyard has golem
            "Zombie Token" hasKeyword arcanum.api.Keyword.Decayed.kind
        }
    }
}
