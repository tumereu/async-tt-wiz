package arcanum.engine.sets.bng

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.BngPlain.balm
import arcanum.engine.sets.bng.BngPlain.bear
import arcanum.engine.sets.bng.BngPlain.goblin
import arcanum.engine.sets.bng.BngPlain.golem
import arcanum.engine.sets.bng.BngPlain.hawk
import arcanum.engine.sets.bng.BngPlain.ogre
import arcanum.engine.sets.bng.BngPlain.ox
import arcanum.engine.sets.bng.BngPlain.rat
import arcanum.engine.sets.bng.BngPlain.slay
import arcanum.engine.sets.bng.BngPlain.study
import arcanum.engine.sets.bng.BngPlain.unbind
import arcanum.engine.sets.bng.BngPlain.wolf
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.activatable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Born of the Gods chunk 06 in play: abilities Auras give the creature they enchant, and whose they are (CR 109.5, 303.4e). */
class BngChunk06EnchantScenariosTest {
    private fun aura(name: String, cost: String, vararg lines: String): String =
        Cards.invent(name, cost, "Enchantment — Aura", (listOf("Enchant creature") + lines).joinToString("\n"))

    private val draws = "When this Aura enters, draw a card."
    private val toll = aura("Toll of the Quiet God", "{1}{B}", "Enchanted creature has \"{1}{B}, {T}: Target player loses 2 life.\"")
    private val insight = aura("Polis-Born Insight", "{1}{W}{U}", "When this Aura enters, put a +1/+1 counter on enchanted creature.",
        "Enchanted creature has flying.", "Whenever a creature you control enters, you may return this Aura to its owner's hand.")
    private val radiance = aura("Radiance of the Polis", "{W}", "Enchanted creature has \"{1}{W}, {T}: You gain 3 life.\"")
    private val notions = aura("Tempest of Notions", "{R}", "Enchanted creature has \"{R}, {T}, Discard a card: Draw a card.\"")
    private val snare = aura("Snare of Endless Hours", "{5}{U}", draws, "Enchanted creature doesn't untap during its controller's untap step.")
    private val fading = aura("Fading Intellect", "{U}", "Enchanted creature has \"{1}{U}, {T}: Target player mills three cards.\"")
    private val temper = aura("Daunting Temper", "{2}{R}",
        "Enchanted creature gets +2/+2 and has \"{2}{R}: Target creature can't block this creature this turn.\"")
    private val remaking = aura("Ghastly Remaking", "{2}{B}", draws,
        "Enchanted creature has intimidate. (It can't be blocked except by artifact creatures and/or creatures that share a color with it.)")
    private val favor = aura("Favor of the Harvest", "{1}{G}", draws, "Enchanted creature has \"{T}: Add one mana of any color.\"")
    private val foresight = aura("Seer's Foresight", "{3}{U}", "Enchanted creature has \"{T}: Scry 1, then draw a card.\" " +
        "(To scry 1, look at the top card of your library, then you may put that card on the bottom.)")
    private val pack = aura("Reared by the Pack", "{3}{G}{G}", "When this Aura enters, create two 2/2 green Wolf creature tokens.",
        "Enchanted creature gets +1/+1 for each Wolf you control.")
    private val stride = aura("Nimbus Stride", "{1}{U}", draws, "Enchanted creature has flying. (It can't be blocked except by creatures with flying or reach.)",
        "Enchanted creature can block only creatures with flying.")
    private val bond = aura("Bond of Daybreak", "{3}{W}", "Enchanted creature has \"Whenever you gain life, put that many +1/+1 counters on this creature.\"")
    private val might = aura("Might of the Thunderhead", "{1}{R}", "Whenever enchanted creature attacks, it gets +X/+0 until end of turn, where X is your " +
        "devotion to red. (Each {R} in the mana costs of permanents you control counts toward your devotion to red.)")
    private val burden = aura("Burden of the Riverbed", "{3}{B}", "Enchanted creature gets -3/-2.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val wolfToken = "Wolf Token"

    // ---- Abilities that tap the creature

    // CR 303.4e, 602.2: only the creature's controller activates it, targeting any player
    @Test
    fun theCreaturesControllerActivatesTheToll() = scenario(players = 3) {
        alice.battlefield(toll, "Swamp", "Swamp")
        bob.battlefield(bear, "Swamp", "Swamp")
        attach(toll, bear)
        assertTrue(bear !in activatable(alice))
        alice.passes()
        bob.activates(bear, target = carol.id.value)
        playOut()
        expect {
            listOf(alice, bob, carol).map { it.life } shouldBe listOf(20, 20, 18)
            bear.tapped shouldBe true
        }
    }

    // CR 302.6: the {T} ability waits for a creature that came this turn; CR 109.5: "you" is its controller
    @Test
    fun aNewCreatureCantUseWhatItsAuraGives() = scenario {
        alice.battlefield(radiance, toll, hawk, "Plains", "Plains", "Swamp", "Swamp")
        alice.battlefield(bear, sick = true)
        attach(radiance, hawk)
        attach(toll, bear)
        assertTrue(bear !in activatable())
        alice.activates(hawk)
        playOut()
        expect { alice.life shouldBe 23; bob.life shouldBe 20 }
    }

    // CR 118.3, 601.2h: the discard is part of the cost, so an empty hand can't pay it, and the card is gone before the ability resolves
    @Test
    fun theDiscardIsPaidBeforeDrawing() {
        scenario {
            alice.battlefield(notions, bear, "Mountain")
            attach(notions, bear)
            assertTrue(bear !in activatable())
        }
        scenario {
            alice.battlefield(notions, bear, "Mountain")
            alice.hand(ox)
            alice.library("Island")
            attach(notions, bear)
            alice.activates(bear, choosing = listOf(ox))
            expect { alice.graveyard has ox; alice.hand.size shouldBe 0; stack.size shouldBe 1 }
            playOut()
            expect { alice.hand has "Island" }
        }
    }

    // CR 701.17a
    @Test
    fun theTargetPlayerMillsThree() = scenario {
        alice.battlefield(fading, bear, "Island", "Island")
        bob.library("Forest", "Forest", "Forest", "Plains")
        attach(fading, bear)
        alice.activates(bear, target = bob.id.value)
        playOut()
        expect { bob.graveyard.size shouldBe 3; bob.library.size shouldBe 1 }
    }

    // CR 605.3b, 106.1: one mana of any color, spent on a blue spell; CR 303.4e: the Aura's controller drew
    @Test
    fun theCreatureTapsForAnyColor() = scenario {
        alice.battlefield(bear)
        alice.hand(favor, study)
        alice.library("Island", "Plains")
        alice.castsWithoutCosts(favor, target = bear)
        playOut()
        expect { alice.hand has "Island" }
        alice.casts(study, paying = listOf("$bear:U"))
        playOut()
        expect { alice.hand has "Plains"; bear.tapped shouldBe true }
    }

    // CR 701.22a: the card put on the bottom isn't the one drawn
    @Test
    fun scryComesBeforeTheDraw() = scenario {
        alice.battlefield(foresight, bear)
        alice.library("Island", "Plains", "Forest")
        attach(foresight, bear)
        alice.activates(bear)
        resolveAll()
        assertTrue(pending is Decision.ChooseObjects, "$pending")
        alice.chooses("Island")
        resolveAll()
        expect { alice.hand.names shouldBe listOf("Plains"); alice.library.size shouldBe 2 }
    }

    // ---- What enters

    // CR 603.6a, 109.5: the Aura may go home when its controller's creature enters, not another player's; the counter stays
    @Test
    fun theInsightGoesHomeAndItsCounterStays() = scenario {
        alice.battlefield(bear)
        alice.hand(insight, ox)
        bob.hand(goblin)
        alice.castsWithoutCosts(insight, target = bear)
        playOut()
        expect { bear.power shouldBe 3; bear hasKeyword Keyword.Flying }
        bob.castsWithoutCosts(goblin)
        playOut()
        expect { goblin.zone shouldBe Zone.Battlefield; insight.zone shouldBe Zone.Battlefield }
        alice.castsWithoutCosts(ox)
        playOut()
        expect {
            alice.hand has insight
            bear lacksKeyword Keyword.Flying
            bear.counters(p1p1) shouldBe 1
            bear.power shouldBe 3
        }
    }

    // CR 608.2d
    @Test
    fun theInsightMayStay() = scenario {
        alice.battlefield(bear, insight)
        attach(insight, bear)
        alice.hand(ox)
        alice.castsWithoutCosts(ox)
        playOut(may = false)
        expect { insight.zone shouldBe Zone.Battlefield; bear hasKeyword Keyword.Flying }
    }

    // CR 109.5, 303.4e: on Bob's creature Alice's Wolves count, his own doesn't; CR 611.3a: the bonus follows their number
    @Test
    fun theAurasControllersWolvesCount() = scenario {
        bob.battlefield(bear, wolf)
        alice.hand(pack, slay)
        alice.castsWithoutCosts(pack, target = bear)
        playOut()
        assertEquals(2, tokens(wolfToken).size)
        expect { bear.power shouldBe 4; bear.toughness shouldBe 4 }
        alice.castsWithoutCosts(slay, target = wolfToken)
        playOut()
        expect { bear.power shouldBe 3; bear.toughness shouldBe 3 }
    }

    // CR 613.4c: an enchanted Wolf counts itself
    @Test
    fun anEnchantedWolfCountsItself() = scenario {
        alice.battlefield(wolf)
        alice.hand(pack)
        alice.castsWithoutCosts(pack, target = wolf)
        playOut()
        expect { wolf.power shouldBe 5; wolf.toughness shouldBe 5 }
    }

    // ---- Untapping, life, attacking, dying

    // CR 502.3: only the enchanted creature stays tapped; the Aura's controller drew
    @Test
    fun theSnaredCreatureStaysTapped() = scenario {
        bob.battlefield(bear, ogre, tapped = true)
        bob.library("Forest", "Forest")
        alice.hand(snare)
        alice.library("Island", "Plains")
        alice.castsWithoutCosts(snare, target = bear)
        playOut()
        expect { alice.hand has "Island" }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { bear.tapped shouldBe true; ogre.tapped shouldBe false }
    }

    // CR 109.5, 603.2: life its controller gains, not the Aura's
    @Test
    fun theBondGrowsWithItsCreaturesController() = scenario {
        alice.battlefield(bond)
        bob.battlefield(bear)
        attach(bond, bear)
        alice.hand(balm)
        bob.hand(balm)
        alice.castsWithoutCosts(balm)
        playOut()
        expect { alice.life shouldBe 23; bear.counters(p1p1) shouldBe 0 }
        bob.castsWithoutCosts(balm)
        playOut()
        expect { bob.life shouldBe 23; bear.counters(p1p1) shouldBe 3; bear.power shouldBe 5 }
    }

    // CR 700.5, 611.2d: the Aura's own {R} counts, another player's doesn't; the bonus stays as it was counted
    @Test
    fun theThunderheadCountsDevotionOnce() = scenario {
        alice.battlefield(might, bear, ogre, goblin)
        bob.battlefield(golem)
        attach(might, bear)
        alice.hand(slay)
        attacksToBlocks(alice, bear)
        expect { bear.power shouldBe 5; bear.toughness shouldBe 2 }
        alice.castsWithoutCosts(slay, target = ogre)
        playOut()
        expect { ogre.zone shouldBe Zone.Graveyard; bear.power shouldBe 5 }
    }

    // CR 109.5, 303.4e: on Bob's attacker the devotion is still that of the Aura's controller
    @Test
    fun theThunderheadCountsItsControllersDevotion() = scenario {
        alice.battlefield(might, ox)
        bob.battlefield(bear, ogre, goblin)
        attach(might, bear)
        attacksToBlocks(bob, bear)
        expect { bear.power shouldBe 3 }
    }

    // CR 704.5f, 704.5m
    @Test
    fun theBurdenKillsASmallCreature() = scenario {
        bob.battlefield(bear, ogre)
        alice.hand(burden, burden)
        alice.castsWithoutCosts(burden, target = bear)
        playOut()
        expect { bear.zone shouldBe Zone.Graveyard; alice.graveyard has burden }
        alice.castsWithoutCosts(burden, target = ogre)
        playOut()
        expect { ogre.power shouldBe 1; ogre.toughness shouldBe 2 }
    }

    // ---- Blocking

    // CR 509.1b: the target can't block the enchanted creature but may block another
    @Test
    fun theDauntedCreatureMayBlockAnother() = scenario {
        alice.battlefield(temper, bear, ogre, "Mountain", "Mountain", "Mountain")
        bob.battlefield(golem, ox)
        attach(temper, bear)
        alice.activates(bear, target = golem)
        playOut()
        attacksToBlocks(alice, bear, ogre)
        expect { bear.power shouldBe 4 }
        assertEquals(setOf(golem to ogre, ox to ogre, ox to bear), pairsOf(bob))
        assertFailsWith<IllegalArgumentException> { bob.blocks(golem to bear) }
        bob.blocks(golem to ogre, ox to bear)
    }

    // CR 113.7a, 611.2a: what the ability did to the target outlasts the Aura
    @Test
    fun theDauntedCreatureStaysDauntedWithoutTheAura() = scenario {
        alice.battlefield(temper, bear, "Mountain", "Mountain", "Mountain")
        bob.battlefield(golem, ox)
        attach(temper, bear)
        alice.hand(unbind)
        alice.activates(bear, target = golem)
        playOut()
        alice.castsWithoutCosts(unbind, target = temper)
        playOut()
        attacksToBlocks(alice, bear)
        expect { bear.power shouldBe 2 }
        assertEquals(setOf(ox to bear), pairsOf(bob))
    }

    // CR 702.13b: the creature's color counts, not the black Aura's
    @Test
    fun aRemadeCreatureIsBlockedByItsColorAndArtifacts() = scenario {
        alice.battlefield(bear)
        alice.hand(remaking)
        alice.library("Island")
        bob.battlefield(ox, goblin, golem, rat)
        alice.castsWithoutCosts(remaking, target = bear)
        playOut()
        expect { alice.hand has "Island" }
        attacksToBlocks(alice, bear)
        assertEquals(setOf(ox to bear, golem to bear), pairsOf(bob))
    }

    // CR 509.1b, 702.9b: it blocks a flyer and nothing else, and only a flyer blocks it
    @Test
    fun aStridingCreatureMeetsOnlyFlyers() {
        scenario {
            alice.battlefield(stride, bear)
            attach(stride, bear)
            bob.battlefield(hawk, ogre)
            attacksToBlocks(bob, hawk, ogre)
            assertEquals(setOf(bear to hawk), pairsOf(alice))
        }
        scenario {
            alice.battlefield(stride, bear)
            attach(stride, bear)
            bob.battlefield(hawk, ogre)
            attacksToBlocks(alice, bear)
            assertEquals(setOf(hawk to bear), pairsOf(bob))
        }
    }
}
