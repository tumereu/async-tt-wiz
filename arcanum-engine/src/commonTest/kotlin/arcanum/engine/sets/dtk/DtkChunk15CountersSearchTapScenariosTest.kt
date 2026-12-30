package arcanum.engine.sets.dtk

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFalse

/** DTK chunk 15: counters counted as a creature enters, counters passed on from creature to creature, a Dragon untapped and protected. */
class DtkChunk15CountersSearchTapScenariosTest {
    private val avatar = Cards.invent("Avatar of the Steadfast", "{G}{G}", "Creature — Avatar", """
        Reach, trample
        This creature enters with a +1/+1 counter on it for each other creature you control with a +1/+1 counter on it.
    """, "3/2")
    private val provisioners = Cards.invent("Salt Road Provisioners", "{2}{G}", "Creature — Human Soldier", """
        This creature enters with two +1/+1 counters on it.
        {2}{G}, Remove a +1/+1 counter from this creature: Put a +1/+1 counter on target creature.
    """, "1/1")
    private val bearer = Cards.invent("Bearer of the Scale", "{G}", "Creature — Human Soldier", """
        This creature enters with a +1/+1 counter on it.
        When this creature dies, put X +1/+1 counters on target creature you control, where X is the number of +1/+1 counters on this creature.
    """, "0/0")
    private val cloudwing = Cards.invent("Pristine Cloudwing", "{4}{W}{U}", "Creature — Dragon", """
        Flying
        Whenever you cast a noncreature spell, untap this creature. It gains protection from the color of your choice until end of turn.
    """, "6/4")
    private val slay = Cards.invent("Dtk15 Slaying", "{B}", "Instant", "Destroy target creature.")
    private val spark = Cards.invent("Dtk15 Spark", "{R}", "Instant", "Dtk15 Spark deals 1 damage to target creature.")
    private val salve = Cards.invent("Dtk15 Salve", "{W}", "Instant", "You gain 1 life.")
    private val bear = Cards.invent("Dtk15 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dtk15 Ox", "{3}{W}", "Creature — Ox", "", "2/4")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 614.1c, 614.12: one counter for each such creature, however many counters it has; not for an opponent's
    @Test
    fun theAvatarCountsCreaturesWithCounters() = scenario {
        alice.battlefield(bear, counters = listOf(p1p1 to 3))
        alice.battlefield(ox, "Forest", "Forest")
        alice.hand(avatar)
        bob.battlefield(bear, counters = listOf(p1p1 to 1))
        alice.casts(avatar)
        playOut()
        expect { avatar.counters(p1p1) shouldBe 1 }
    }

    // CR 614.1c, 603.10a: the Bearer survives with its counter, gets a second one and leaves both behind
    @Test
    fun countersMoveFromSoldierToSoldier() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Swamp")
        alice.hand(provisioners, bearer, slay)
        alice.casts(provisioners)
        playOut()
        alice.casts(bearer)
        playOut()
        expect {
            provisioners.power shouldBe 3
            bearer.toughness shouldBe 1
        }
        alice.activates(provisioners, target = bearer)
        playOut()
        expect {
            provisioners.counters(p1p1) shouldBe 1
            bearer.counters(p1p1) shouldBe 2
        }
        alice.casts(slay, target = bearer, paying = listOf("Swamp"))
        playOut(provisioners)
        expect {
            alice.graveyard has bearer
            provisioners.counters(p1p1) shouldBe 3
        }
    }

    // CR 702.16a, 702.16b, 701.26b
    @Test
    fun theCloudwingUntapsAndIsProtected() = scenario {
        alice.battlefield(cloudwing, ox, "Plains")
        alice.hand(salve)
        bob.battlefield("Mountain")
        bob.hand(spark)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cloudwing)
        expect { cloudwing.tapped shouldBe true }
        alice.casts(salve)
        playOut()
        answer(Answer.ColorChoice(Color.Red))
        playOut()
        expect { cloudwing.tapped shouldBe false }
        alice.passes()
        bob.casts(spark)
        assertFalse(target(cloudwing) in decision<Decision.Targets>().options)
        playOut(ox)
        expect { ox.view.obj?.damage shouldBe 1 }
    }
}
