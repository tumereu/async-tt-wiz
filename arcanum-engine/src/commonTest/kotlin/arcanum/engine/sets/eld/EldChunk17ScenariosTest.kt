package arcanum.engine.sets.eld

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import arcanum.engine.sets.blb.resolveAll
import arcanum.api.CounterKind
import kotlin.test.Test

/** ELD chunk 17: an optional Food sacrifice with "otherwise", and a sacrificed creature's last-known toughness. */
class EldChunk17ScenariosTest {
    private val whim = Cards.invent("Ravenous Whim", "{1}{G}", "Instant",
        "You may sacrifice a Food. If you do, target creature gets +5/+5 until end of turn. Otherwise, that creature gets +3/+3 until end of turn.")
    private val hearth = Cards.invent("Gourmand's Hearth", "{1}", "Artifact",
        "{T}, Sacrifice a creature: Create a Food token. If the sacrificed creature's toughness was 4 or greater, create two Food tokens instead.")
    private val slender = Cards.invent("Eld17 Slender", "{1}", "Creature — Elf", "", "2/3")
    private val stout = Cards.invent("Eld17 Stout", "{4}", "Creature — Ogre", "", "2/4")
    private val pie = Blb.food

    private fun Scenario.go(yes: Boolean = true) {
        var guard = 40
        while (guard-- > 0) {
            resolveAll()
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(yes))
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(d.min.coerceAtLeast(1))))
                else -> return
            }
        }
    }

    private fun ScenarioPlayer.foods() = battlefield.names.count { it?.startsWith("Food") == true }

    // CR 118.12: sacrificing the Food gives +5/+5
    @Test
    fun sacrificingTheFoodGivesPlusFive() = scenario {
        alice.battlefield(slender, "Forest", "Forest", pie)
        alice.hand(whim)
        alice.casts(whim, target = slender)
        go()
        expect {
            alice.graveyard has pie
            slender.power shouldBe 7
            slender.toughness shouldBe 8
        }
    }

    // CR 118.12, 608.2c: declining the sacrifice (or having no Food) gives +3/+3 and keeps the Food
    @Test
    fun decliningTheSacrificeGivesPlusThree() = scenario {
        alice.battlefield(slender, "Forest", "Forest", pie)
        alice.hand(whim)
        alice.casts(whim, target = slender)
        go(yes = false)
        expect {
            alice.battlefield has pie
            slender.power shouldBe 5
            slender.toughness shouldBe 6
        }
    }

    @Test
    fun withoutAFoodTheCreatureGetsPlusThree() = scenario {
        alice.battlefield(slender, "Forest", "Forest")
        alice.hand(whim)
        alice.casts(whim, target = slender)
        go()
        expect { slender.power shouldBe 5 }
    }

    // CR 608.2h: toughness 4 or greater is the creature as it last existed on the battlefield
    @Test
    fun ovenMakesOneFoodForToughnessThree() = scenario {
        alice.battlefield(hearth, slender)
        alice.activates(hearth, choosing = listOf(slender))
        go()
        expect { alice.foods() shouldBe 1 }
    }

    @Test
    fun ovenMakesTwoFoodsForToughnessFour() = scenario {
        alice.battlefield(hearth, stout)
        alice.activates(hearth, choosing = listOf(stout))
        go()
        expect { alice.foods() shouldBe 2 }
    }

    // CR 608.2h, 400.7: the +1/+1 counter counted, though it is gone once the creature is in the graveyard
    @Test
    fun ovenCountsCountersOfTheSacrificedCreature() = scenario {
        alice.battlefield(hearth)
        alice.battlefield(slender, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.activates(hearth, choosing = listOf(slender))
        go()
        expect { alice.foods() shouldBe 2 }
    }
}
