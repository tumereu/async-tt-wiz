package arcanum.engine.sets.mid

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/** MID chunk 11: flashback cards (CR 702.34a) whose effects the engine hadn't played with a flashback cast: investigate twice when cast from
 * a graveyard, half the creature cards rounded up, a granted trigger beside "it becomes night", a conditional scry after a search, look at three
 * and reveal a creature, "up to one target" with none, a token sacrificed at the end step, a sacrifice cost on the flashback. Invented names carry
 * the real cards' oracle text. */
class MidChunk11FlashbackScenariosTest {
    private val tail = "(You may cast this card from your graveyard for its flashback cost. Then exile it.)"

    private val secrets = Cards.invent("Riddles of the Lock", "{U}", "Instant", """
        Investigate. If this spell was cast from a graveyard, investigate twice instead.
        Flashback {3}{U}
    """)
    private val harvest = Cards.invent("Gravecaller's Reaping", "{B}{G}", "Sorcery", """
        Create X 2/2 black Zombie creature tokens with decayed, where X is half the number of creature cards in your graveyard, rounded up.
        Flashback {3}{B}{G} $tail
    """)
    private val moonfall = Cards.invent("Unseemly Moonfall", "{R}{G}", "Sorcery", """
        It becomes night. Until end of turn, target creature gets +1/+0 and gains trample and "Whenever this creature deals combat damage to a player, draw a card."
        Flashback {2}{R}{G} $tail
    """)
    private val festival = Cards.invent("Road to the Revel", "{2}{G}", "Sorcery", """
        Search your library for a basic land card, put that card onto the battlefield tapped, then shuffle. Then if there are three or more basic land types among lands you control, scry 1.
        Flashback {4}{G} $tail
    """)
    private val window = Cards.invent("Knocking at the Pane", "{1}{G}", "Sorcery", """
        Look at the top three cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest into your graveyard.
        Flashback {2}{G} $tail
    """)
    private val reunion = Cards.invent("Grim Reunion", "{B}", "Instant", """
        Exile up to one target card from a graveyard. Create a 2/2 black Zombie creature token with decayed.
        Flashback {1}{B} $tail
    """)
    private val hungry = Cards.invent("Hungry for Blood", "{B}{R}", "Sorcery", """
        Create a 3/1 black and red Vampire creature token with trample, lifelink, and haste. Sacrifice it at the beginning of the next end step.
        Flashback {1}{B}{R} $tail
    """)
    private val rite = Cards.invent("Rite of Erasure", "{W}{B}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice a nonland permanent.
        Exile target nonland permanent.
        Flashback {2}{W}{B} (You may cast this card from your graveyard for its flashback cost and any additional costs. Then exile it.)
    """)

    private val bear = Cards.invent("Mid11 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val relic = Cards.invent("Mid11 Relic", "{2}", "Artifact", "")
    private val idol = Cards.invent("Mid11 Idol", "{3}", "Artifact", "")
    private val ox = Cards.invent("Mid11 Ox", "{2}", "Creature — Ox", "", "2/2")

    // CR 702.34a, 608.2c ("instead"): cast from the hand it investigates once; cast from the graveyard, twice
    @Test
    fun secretsInvestigatesOnceFromTheHandAndTwiceFromTheGraveyard() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(secrets)
        alice.casts(secrets)
        resolveAll()
        assertEquals(1, tokens("Clue Token").size)
        expect { secrets.zone shouldBe Zone.Graveyard }
        alice.casts(secrets)
        resolveAll()
        assertEquals(3, tokens("Clue Token").size)
        expect { secrets.zone shouldBe Zone.Exile }
    }

    // CR 107.1a (half, rounded up: three creature cards make two tokens), 702.147a (decayed), 702.34a
    @Test
    fun harvestMakesHalfTheCreatureCardsRoundedUpAndFlashbackExilesIt() = scenario {
        alice.battlefield("Swamp", "Forest", "Swamp", "Forest", "Swamp")
        alice.graveyard(harvest, bear, bear, ox)
        alice.casts(harvest)
        resolveAll()
        assertEquals(2, tokens("Zombie Token").size)
        expect {
            "Zombie Token".power shouldBe 2
            "Zombie Token" hasKeyword Keyword.Decayed.kind
            harvest.zone shouldBe Zone.Exile
        }
    }

    // CR 107.1a: no creature cards in the graveyard makes no tokens
    @Test
    fun harvestWithNoCreatureCardsMakesNothing() = scenario {
        alice.battlefield("Swamp", "Forest")
        alice.hand(harvest)
        alice.casts(harvest)
        resolveAll()
        assertEquals(0, tokens("Zombie Token").size)
    }

    // CR 726.2 (it becomes night), 613.1f, 702.19 (trample), 702.34a
    @Test
    fun moonfallMakesItNightAndPumpsTheCreature() = scenario {
        alice.battlefield(bear, "Mountain", "Forest", "Mountain", "Forest")
        alice.graveyard(moonfall)
        alice.casts(moonfall, target = bear)
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear hasKeyword Keyword.Trample.kind
            moonfall.zone shouldBe Zone.Exile
        }
        assertEquals(arcanum.engine.query.Evaluator.NIGHT, arcanum.engine.turn.DayNight.of(state))
    }

    // CR 205.3i, 608.2c ("Then if"): with three basic land types, the search is followed by a scry
    @Test
    fun festivalScriesWithThreeBasicLandTypes() = scenario {
        alice.battlefield("Plains", "Island", "Forest", "Forest", "Forest", "Forest")
        alice.library("Forest", "Swamp", "Mountain")
        alice.hand(festival)
        alice.casts(festival)
        resolveAll()
        alice.chooses("Forest")
        resolveAll()
        // the search shuffled; the scry of the top card is asked, and keeping it leaves both cards in the library
        decision<Decision.ChooseObjects>()
        answer(Answer.Objects(emptyList()))
        assertEquals(2, alice.library.names.size)
    }

    // CR 205.3i: two basic land types, no scry (the flashback cast finds nothing to ask)
    @Test
    fun festivalDoesNotScryWithTwoBasicLandTypes() = scenario {
        alice.battlefield("Island", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.library("Forest", "Swamp")
        alice.graveyard(festival)
        alice.casts(festival)
        resolveAll()
        alice.chooses("Forest")
        resolveAll()
        expect {
            alice.library.names.first() shouldBe "Swamp"
            festival.zone shouldBe Zone.Exile
        }
    }

    // CR 701.20a, 701.8 (reveal): the creature card goes to the hand, the other two to the graveyard
    @Test
    fun windowTakesTheCreatureAndMillsTheRest() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.library("Forest", bear, "Mountain", "Plains")
        alice.graveyard(window)
        alice.casts(window)
        resolveAll()
        alice.chooses(bear)
        resolveAll()
        expect {
            alice.hand has bear
            alice.graveyard has "Forest"
            alice.graveyard has "Mountain"
            window.zone shouldBe Zone.Exile
            alice.library.names.first() shouldBe "Plains"
        }
    }

    // CR 115.2 (up to one target: none is allowed), 702.147a
    @Test
    fun reunionWorksWithNoTarget() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(reunion)
        alice.casts(reunion)
        resolveAll()
        expect {
            "Zombie Token" hasKeyword Keyword.Decayed.kind
            reunion.zone shouldBe Zone.Exile
        }
    }

    // CR 115.2, 701.13a: an opponent's graveyard card is exiled
    @Test
    fun reunionExilesTheTargetCard() = scenario {
        alice.battlefield("Swamp")
        bob.graveyard(bear)
        alice.hand(reunion)
        alice.casts(reunion, target = bear)
        resolveAll()
        expect { bear.zone shouldBe Zone.Exile }
        assertEquals(1, tokens("Zombie Token").size)
    }

    // CR 603.7 (a delayed trigger), 701.21a, 702.34a: the Vampire is sacrificed at the next end step
    @Test
    fun hungryTokenIsSacrificedAtTheEndStep() = scenario {
        alice.battlefield("Swamp", "Mountain", "Swamp")
        alice.graveyard(hungry)
        alice.casts(hungry)
        resolveAll()
        expect {
            "Vampire Token".power shouldBe 3
            "Vampire Token" hasKeyword Keyword.Lifelink.kind
            hungry.zone shouldBe Zone.Exile
        }
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(0, tokens("Vampire Token").size)
    }

    // CR 118.8, 702.34a: the flashback cast pays the additional sacrifice too
    @Test
    fun riteFlashbackSacrificesAPermanentAndExilesTheTarget() = scenario {
        alice.battlefield("Plains", "Swamp", "Plains", "Swamp", relic)
        bob.battlefield(idol)
        alice.graveyard(rite)
        alice.casts(rite, target = idol, choosing = listOf(relic))
        resolveAll()
        expect {
            alice.graveyard has relic
            idol.zone shouldBe Zone.Exile
            rite.zone shouldBe Zone.Exile
        }
    }
}
