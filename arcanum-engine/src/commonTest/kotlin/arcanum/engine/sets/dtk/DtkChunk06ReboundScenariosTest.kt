package arcanum.engine.sets.dtk

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** DTK chunk 06: rebound (CR 702.88) on spells of every kind of target and none, cast again, declined, without a legal target, and not
 * resolving the first time; a creature exchanged for the next one in its controller's library. */
class DtkChunk06ReboundScenariosTest {
    private val rebound = "Rebound (If you cast this spell from your hand, exile it as it resolves. At the beginning of your next upkeep, " +
        "you may cast this card from exile without paying its mana cost.)"
    private val returning = Cards.invent("Gracious Returning", "{3}{U}", "Instant", "Exile target creature an opponent controls. That player reveals cards from the top of their library until a creature card is revealed. The player puts that card onto the battlefield, then shuffles the rest into their library.\n$rebound")
    private val parry = Cards.invent("Cunning Parry", "{1}{W}", "Instant", "Target creature gets +2/+2 until end of turn.\n$rebound")
    private val spirit = Cards.invent("Still the Spirit", "{1}{W}", "Instant", "Target creature you control gains protection from the color of your choice until end of turn.\n$rebound")
    private val edict = Cards.invent("Wise Master's Edict", "{3}{W}", "Sorcery", "Creatures you control get +2/+1 until end of turn.\n$rebound")
    private val frost = Cards.invent("Frost of the Elder", "{2}{U}", "Instant", "Tap target creature. It doesn't untap during its controller's next untap step.\n$rebound")
    private val homeward = Cards.invent("Long Way Homeward", "{5}{W}{W}", "Sorcery", "Return target permanent card from your graveyard to the battlefield.\n$rebound")
    private val vision = Cards.invent("Vision Past Vision", "{3}{U}", "Sorcery", "Look at the top two cards of your library. Put one of them into your hand and the other on the bottom of your library.\n$rebound")
    private val gale = Cards.invent("Null Gale", "{4}{U}", "Sorcery", "Return target nonland permanent to its owner's hand.\n$rebound")
    private val bear = Cards.invent("Monastery Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Monastery Ox", "{3}{W}", "Creature — Ox", "", "2/4")
    private val crane = Cards.invent("Monastery Crane", "{2}{U}", "Creature — Bird", "", "1/3")
    private val slay = Cards.invent("Monastery Slaying", "{B}", "Instant", "Destroy target creature.")

    /** Alice's next upkeep in a two-player game, her rebound trigger (CR 702.88a) resolved with [picks]. */
    private fun Scenario.nextUpkeep(vararg picks: String, may: Boolean = true, turn: Int = 3) {
        advanceTo(TurnStep.Upkeep, turn = turn)
        playOut(*picks, may = may)
    }

    private fun Scenario.libraries() {
        alice.library("Island", "Island", "Island", "Island")
        bob.library("Island", "Island", "Island", "Island")
    }

    // CR 608.2c, 701.20a, 110.2a, 701.24a: the exiled creature's controller reveals, and the creature card is theirs; cast again at alice's
    // next upkeep it takes another opponent's creature (CR 702.88a)
    @Test
    fun theExiledCreaturesControllerGetsTheNextOneOfTheirLibrary() = scenario(players = 3) {
        alice.battlefield(*Array(4) { "Island" })
        alice.hand(returning)
        alice.library("Island", "Island", bear)
        bob.battlefield(bear)
        bob.library("Swamp", "Swamp", "Swamp", crane, "Swamp")
        carol.battlefield(ox)
        carol.library("Plains", "Plains", crane, "Plains")
        alice.casts(returning, target = ox)
        playOut()
        expect {
            alice.exile has returning
            carol.exile has ox
            carol.battlefield has crane
            bob.battlefield has bear
        }
        assertEquals(3, state.objects.values.count { it.owner == carol.id && it.zone == Zone.Library }, "the lands were shuffled back")
        nextUpkeep(bear, turn = 4)
        expect {
            alice.graveyard has returning
            bob.exile has bear
            bob.battlefield has crane
        }
    }

    // CR 701.20a, 609.3: with no creature card the whole library is revealed and shuffled back; the creature stays exiled
    @Test
    fun aLibraryWithoutACreatureCardGivesNothing() = scenario {
        alice.battlefield(*Array(4) { "Island" })
        alice.hand(returning)
        bob.battlefield(ox)
        bob.library("Plains", "Plains", "Plains")
        alice.casts(returning, target = ox)
        playOut()
        expect {
            bob.exile has ox
            alice.exile has returning
        }
        assertEquals(3, state.objects.values.count { it.owner == bob.id && it.zone == Zone.Library })
    }

    // CR 702.88a: +2/+2 again at the next upkeep, for free
    @Test
    fun theParryIsCastAgainWithoutPaying() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(parry)
        libraries()
        alice.casts(parry, target = bear)
        playOut()
        expect { bear.power shouldBe 4 }
        nextUpkeep(bear)
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
            alice.graveyard has parry
        }
    }

    // CR 608.2b, 702.88a: with its only target gone the spell doesn't resolve, so rebound doesn't exile it
    @Test
    fun aParryWithoutItsTargetGoesToTheGraveyard() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(parry)
        bob.battlefield("Swamp")
        bob.hand(slay)
        libraries()
        alice.casts(parry, target = bear)
        alice.passes()
        bob.casts(slay, target = bear)
        playOut()
        expect {
            alice.graveyard has bear
            alice.graveyard has parry
        }
    }

    // CR 702.88a: a declined card stays in exile, and no later upkeep offers it again
    @Test
    fun aDeclinedParryStaysExiledForGood() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(parry)
        libraries()
        alice.casts(parry, target = bear)
        playOut()
        nextUpkeep(may = false)
        expect {
            alice.exile has parry
            bear.power shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 5)
        assertTrue(pending == null && state.stack.isEmpty(), "rebound triggers once")
        expect { alice.exile has parry }
    }

    // CR 608.2d, 702.16b: the colour is chosen anew each time it resolves
    @Test
    fun theSpiritsColorIsChosenAsItResolves() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(spirit)
        bob.battlefield("Swamp")
        bob.hand(slay)
        libraries()
        alice.casts(spirit, target = bear)
        playOut()
        alice.answers(Answer.ColorChoice(Color.Red))
        nextUpkeep(bear)
        alice.answers(Answer.ColorChoice(Color.Black))
        alice.passes()
        assertFails { bob.casts(slay, target = bear) }
    }

    // CR 608.2g, 702.88a: a sorcery is cast in the upkeep; CR 611.2c: only creatures alice controls as it resolves
    @Test
    fun theEdictIsCastInTheUpkeep() = scenario {
        alice.battlefield(*Array(4) { "Plains" }, bear, ox)
        alice.hand(edict)
        bob.battlefield(crane)
        libraries()
        alice.casts(edict)
        playOut()
        nextUpkeep()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 3
            ox.power shouldBe 4
            crane.power shouldBe 1
            alice.graveyard has edict
        }
    }

    // CR 502.3: tapped through its controller's untap step, whichever player that is, and again after the rebound
    @Test
    fun theFrostHoldsACreatureThroughItsControllersUntapSteps() = scenario(players = 3) {
        alice.battlefield(*Array(3) { "Island" })
        alice.hand(frost)
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        carol.battlefield(ox)
        carol.library("Island", "Island", "Island")
        fun tapped() = state.objOrThrow(card(ox)).tapped
        alice.casts(frost, target = ox)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertTrue(tapped(), "carol's untap step on turn 3")
        nextUpkeep(ox, turn = 4)
        advanceTo(TurnStep.Upkeep, turn = 6)
        assertTrue(tapped(), "carol's untap step on turn 6")
        advanceTo(TurnStep.Upkeep, turn = 9)
        assertTrue(!tapped(), "carol's untap step on turn 9")
    }

    // CR 110.4a: a land card too; CR 601.2c, 702.88a: with no permanent card in the graveyard it can't be cast again and stays in exile
    @Test
    fun theWayHomeNeedsAPermanentCardToBeCastAgain() = scenario {
        alice.battlefield(*Array(7) { "Plains" })
        alice.hand(homeward)
        alice.graveyard("Forest", slay)
        libraries()
        alice.casts(homeward, target = "Forest")
        playOut()
        expect {
            alice.battlefield has "Forest"
            alice.exile has homeward
        }
        nextUpkeep()
        assertTrue(state.stack.isEmpty() && pending == null)
        expect {
            alice.exile has homeward
            alice.graveyard has slay
        }
    }

    // CR 608.2c, 702.88a: one card to the hand and the other on the bottom, both times (the second before that turn's draw)
    @Test
    fun theVisionLooksTwice() = scenario {
        alice.battlefield(*Array(4) { "Island" })
        alice.hand(vision)
        alice.library(bear, ox, crane, "Forest", "Swamp")
        bob.library("Island", "Island")
        alice.casts(vision)
        playOut(ox)
        expect {
            alice.hand has ox
            alice.exile has vision
        }
        nextUpkeep("Forest")
        expect {
            alice.hand has "Forest"
            alice.graveyard has vision
            bear.zone shouldBe Zone.Library
            crane.zone shouldBe Zone.Library
        }
    }

    // CR 400.3, 702.88a
    @Test
    fun theGaleReturnsAnotherPermanentAtTheUpkeep() = scenario {
        alice.battlefield(*Array(5) { "Island" })
        alice.hand(gale)
        libraries()
        bob.battlefield(ox, crane)
        alice.casts(gale, target = ox)
        playOut()
        expect { bob.hand has ox }
        nextUpkeep(crane)
        expect {
            bob.hand has crane
            alice.graveyard has gale
        }
    }
}
