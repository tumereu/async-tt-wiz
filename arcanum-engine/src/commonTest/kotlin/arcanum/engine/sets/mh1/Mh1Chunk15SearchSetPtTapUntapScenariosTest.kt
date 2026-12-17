package arcanum.engine.sets.mh1

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertFails

/** MH1 chunk 15, played: a search for a land type onto the battlefield tapped and the sacrifice when it leaves, a tutor to the hand
 * over 3 players, a search from the graveyard by name, a power and toughness from the snow permanents with a tap that lasts, an
 * activation allowed only after a creature entered, and an untap that skips itself. */
class Mh1Chunk15SearchSetPtTapUntapScenariosTest {
    private val guide = Cards.invent("Mh1c15 Alpine Guide", "{2}{R}", "Snow Creature — Human Scout", """
        When this creature enters, you may search your library for a Mountain card, put that card onto the battlefield tapped, then shuffle.
        This creature attacks each combat if able.
        When this creature leaves the battlefield, sacrifice a Mountain.
    """.trimIndent(), "3/3")
    private val matron = Cards.invent("Mh1c15 Goblin Matron", "{2}{R}", "Creature — Goblin",
        "When this creature enters, you may search your library for a Goblin card, reveal that card, put it into your hand, then shuffle.", "1/1")
    private val goblin = Cards.invent("Mh1c15 Goblin", "{R}", "Creature — Goblin", "", "1/1")
    private val scout = Cards.invent("Mh1c15 Trustworthy Scout", "{1}{W}", "Creature — Human Scout",
        "{1}{W}, Exile this card from your graveyard: Search your library for a card named Mh1c15 Trustworthy Scout, reveal it, put it into your hand, then shuffle.", "2/2")
    private val treefolk = Cards.invent("Mh1c15 Abominable Treefolk", "{2}{G}{U}", "Snow Creature — Treefolk", """
        Trample
        Mh1c15 Abominable Treefolk's power and toughness are each equal to the number of snow permanents you control.
        When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.
    """.trimIndent(), "*/*")
    private val decoy = Cards.invent("Mh1c15 Zhalfirin Decoy", "{1}{W}", "Creature — Human Soldier",
        "{T}: Tap target creature. Activate only if you had a creature enter the battlefield under your control this turn.", "1/3")
    private val tender = Cards.invent("Mh1c15 Rime Tender", "{1}{G}", "Snow Creature — Human Druid", "{T}: Untap another target snow permanent.", "2/2")
    private val doom = Cards.invent("Mh1c15 Doom", "{B}", "Instant", "Destroy target creature.")
    private val bear = Cards.invent("Mh1c15 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val victim = Cards.invent("Mh1c15 Victim", "{1}{G}", "Creature — Bear", "", "2/2")
    private val snowIsle = Cards.invent("Mh1c15 Snow Isle", null, "Snow Land", "{T}: Add {U}.")
    private val snowMountain = Cards.invent("Mh1c15 Snow Peak", null, "Basic Snow Land — Mountain", "{T}: Add {R}.")

    // CR 701.23a, 614.1: the Mountain comes onto the battlefield tapped; 603.6c: when it leaves, its controller sacrifices a Mountain
    @Test
    fun guideFetchesAMountainTappedAndSacrificesOneWhenItLeaves() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Swamp")
        alice.hand(guide, doom)
        alice.library("Forest", "Mountain")
        alice.casts(guide)
        resolveAll()
        alice.answers(Answer.YesNo(true))
        alice.chooses("Mountain")
        resolveAll()
        expect { alice.library.names shouldBe listOf("Forest") }
        alice.casts(doom, target = guide)
        resolveAll()
        alice.chooses("Mountain")
        resolveAll()
        expect {
            guide.zone shouldBe Zone.Graveyard
            alice.battlefield.names.count { it == "Mountain" } shouldBe 3
        }
    }

    // CR 701.23a, 701.16a: only the searching player's hand gets the card; with three players the others are untouched
    @Test
    fun matronTakesAGoblinIntoHandOverThreePlayers() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(matron)
        alice.library("Forest", goblin)
        bob.library(goblin)
        carol.library(goblin)
        alice.casts(matron)
        resolveAll()
        alice.answers(Answer.YesNo(true))
        alice.chooses(goblin)
        resolveAll()
        expect {
            alice.hand has goblin
            bob.hand.names shouldBe emptyList()
            carol.hand.names shouldBe emptyList()
            bob.library has goblin
        }
    }

    // CR 602.2, 400.1 (a graveyard ability), 201.2 (named), 701.23a: exiling itself as a cost, then fetching another copy
    @Test
    fun scoutSearchesForItsNameFromTheGraveyard() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.graveyard(scout)
        alice.library("Forest", scout)
        alice.activates(scout)
        resolveAll()
        alice.chooses(scout)
        resolveAll()
        expect { alice.hand has scout }
    }

    // CR 604.3, 205.4: power and toughness equal the snow permanents you control; 502.3: the tapped target stays tapped
    @Test
    fun treefolkCountsSnowAndKeepsTheTargetTapped() = scenario(players = 3) {
        alice.battlefield("Forest", "Island", "Forest", "Island", snowIsle, snowMountain)
        alice.hand(treefolk)
        bob.battlefield(victim)
        carol.battlefield(bear)
        listOf(alice, bob, carol).forEach { it.library("Forest", "Forest", "Forest", "Forest", "Forest") }
        alice.casts(treefolk)
        resolveAll()
        alice.answers(Answer.Targets(listOf(target(victim))))
        resolveAll()
        expect {
            treefolk.power shouldBe 3
            treefolk.toughness shouldBe 3
            victim.tapped shouldBe true
            bear.tapped shouldBe false
        }
        advanceTo(arcanum.api.TurnStep.Upkeep, turn = 2)
        expect { victim.tapped shouldBe true }
        advanceTo(arcanum.api.TurnStep.Upkeep, turn = 5)
        expect { victim.tapped shouldBe false }
    }

    // CR 602.5b: refused until a creature has entered under your control this turn, then allowed
    @Test
    fun decoyNeedsACreatureToHaveEnteredThisTurn() = scenario {
        alice.battlefield("Plains", "Forest", "Forest", decoy)
        alice.hand(bear)
        bob.battlefield(victim)
        assertFails { alice.activates(decoy, target = victim) }
        alice.casts(bear)
        resolveAll()
        alice.activates(decoy, target = victim)
        resolveAll()
        expect { victim.tapped shouldBe true }
    }

    // CR 701.26b: untaps another snow permanent
    @Test
    fun tenderUntapsAnotherSnowPermanent() = scenario {
        alice.battlefield(tender, snowIsle, "Forest")
        alice.activates(snowIsle)
        resolveAll()
        expect { snowIsle.tapped shouldBe true }
        alice.activates(tender, target = snowIsle)
        resolveAll()
        expect { snowIsle.tapped shouldBe false }
    }

    // CR 115.7-style "another target": with only itself and a non-snow permanent, there is nothing to target
    @Test
    fun tenderCannotTargetItselfOrANonSnowPermanent() = scenario {
        alice.battlefield(tender, "Forest")
        assertFails { alice.activates(tender, target = tender) }
    }
}
