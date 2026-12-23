package arcanum.engine.sets.xln

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.rtr.may
import arcanum.engine.sets.rtr.payIfAsked
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * XLN chunk 11 in play: the invented names carry the oracle text of Elaborate Firecannon, Regisaur Alpha, Sanguine Sacrament, Verdant Sun's
 * Avatar and Bishop of the Bloodstained. The chunk's other cards play as wordings other sets already play and are parser tests only.
 */
class XlnChunk11UntapDrawLifeScenariosTest {
    private val cannon = Cards.invent("Ornate Siegecannon", "{2}", "Artifact", """
        This artifact doesn't untap during your untap step.
        {4}, {T}: This artifact deals 2 damage to any target.
        At the beginning of your upkeep, you may discard a card. If you do, untap this artifact.
    """.trimIndent())
    private val matriarch = Cards.invent("Regisaur Matriarch", "{3}{R}{G}", "Creature — Dinosaur", """
        Other Dinosaurs you control have haste.
        When this creature enters, create a 3/3 green Dinosaur creature token with trample.
    """.trimIndent(), "4/4")
    private val sacrament = Cards.invent("Crimson Sacrament Rite", "{X}{W}{W}", "Instant",
        "You gain twice X life. Put Crimson Sacrament Rite on the bottom of its owner's library.")
    private val avatar = Cards.invent("Greening Sun's Avatar", "{5}{G}{G}", "Creature — Dinosaur Avatar",
        "Whenever this creature or another creature you control enters, you gain life equal to that creature's toughness.", "5/5")
    private val prelate = Cards.invent("Prelate of the Bloodsworn", "{3}{B}{B}", "Creature — Vampire Cleric",
        "When this creature enters, target opponent loses 1 life for each Vampire you control.", "3/3")
    private val duskling = Cards.invent("Xln11 Duskling Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val sentry = Cards.invent("Xln11 Wall Sentry", "{1}{G}", "Creature — Plant Wall", "", "0/4")
    private val pebble = Cards.invent("Xln11 Loose Pebble", "{1}", "Artifact", "")

    // CR 502.3: it stays tapped through the untap step; CR 117.3, 608.2c: the upkeep discard is optional, and paying it untaps it
    @Test
    fun cannonUntapsOnlyForADiscard() = scenario {
        alice.battlefield(cannon, tapped = true)
        alice.hand(pebble)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { cannon.tapped shouldBe true }
        resolveAll()
        if (pending is Decision.May) may(true)
        if (pending is Decision.ChooseObjects) alice.chooses(pebble)
        resolveAll()
        expect {
            alice.graveyard has pebble
            cannon.tapped shouldBe false
        }
    }

    // CR 117.3: declining the discard leaves it tapped
    @Test
    fun cannonStaysTappedWithoutADiscard() = scenario {
        alice.battlefield(cannon, tapped = true)
        alice.hand(pebble)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        if (pending is Decision.May) may(false)
        if (pending is Decision.ChooseObjects) answer(Answer.Objects(emptyList()))
        resolveAll()
        expect {
            alice.hand has pebble
            cannon.tapped shouldBe true
        }
    }

    // CR 611.3a, 302.6: the token made this turn has haste from the other Dinosaurs' static and attacks; the Matriarch itself doesn't
    @Test
    fun matriarchsTokenAttacksAtOnce() = scenario {
        alice.battlefield("Mountain", "Mountain", "Forest", "Forest", "Forest")
        alice.hand(matriarch)
        alice.casts(matriarch)
        resolveAll()
        expect {
            "Dinosaur Token" hasKeyword Keyword.Haste
            matriarch lacksKeyword Keyword.Haste
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Dinosaur Token", defender = "bob")
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 107.3a, 608.2n: twice X life, and the spell goes to the bottom of its owner's library instead of the graveyard
    @Test
    fun sacramentGainsTwiceXAndGoesToTheBottom() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(sacrament)
        alice.library("Island", "Island")
        alice.casts(sacrament, x = 2)
        payIfAsked()
        resolveAll()
        expect {
            alice.life shouldBe 24
            alice.graveyard lacks sacrament
            alice.library.names.last() shouldBe sacrament
        }
    }

    // CR 603.6a, 608.2h: entering itself gains its own toughness, and another creature entering gains that creature's toughness
    @Test
    fun avatarGainsEachEnteringCreaturesToughness() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(avatar, sentry)
        alice.casts(avatar)
        resolveAll()
        expect { alice.life shouldBe 25 }
        alice.casts(sentry)
        resolveAll()
        expect { alice.life shouldBe 29 }
    }

    // CR 119.3, 608.2h, 115.1: only the target opponent loses, one life for each Vampire Alice controls as it resolves (the Prelate included)
    @Test
    fun prelateDrainsTheTargetForEachVampire() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", duskling)
        bob.battlefield(duskling)
        alice.hand(prelate)
        alice.casts(prelate)
        resolveAll()
        assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
        alice.answers(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
        }
    }
}
