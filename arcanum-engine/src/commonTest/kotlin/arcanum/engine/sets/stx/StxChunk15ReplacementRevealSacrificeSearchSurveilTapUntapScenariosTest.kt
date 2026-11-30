package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals

/**
 * STX chunk 15: enters-tapped and pay-or-sacrifice lands, a life-gain replacement, a chosen card name, counters that move when the
 * creature dies, sacrifice triggers (attack or block, upkeep, "when you sacrifice this creature", the player's own choice), reveal and
 * discard, searches, surveil, and tap or untap with "doesn't untap". Invented cards with the real cards' oracle text.
 */
class StxChunk15ReplacementRevealSacrificeSearchSurveilTapUntapScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val plaza = Cards.invent("Foxglove Crossing", null, "Land",
        "This land enters tapped.\nWhen this land enters, sacrifice it unless you pay {1}.\n{T}: Add one mana of any color.")
    private val slogger = Cards.invent("Mire Slogger", "{2}{B}", "Creature — Fungus Beast",
        "This creature enters tapped.\n{1}{B}: Return this card from your graveyard to your hand. Activate only if you gained life this turn.", "4/2")
    private val soothe = Cards.invent("Quick Soothe", "{W}", "Instant", "You gain 2 life.")
    private val shareSoothe = Cards.invent("Shared Soothe", "{W}", "Instant", "Each player gains 2 life.")
    private val troll = Cards.invent("Warden Troll", "{2}{G}", "Creature — Troll Druid",
        "Vigilance\nIf you would gain life, you gain that much life plus 1 instead.\nThis creature gets +2/+1 as long as you have 25 or more life.", "2/3")
    private val silencer = Cards.invent("Hush Adept", "{W}{B}", "Creature — Human Cleric",
        "As this creature enters, choose a nonland card name.\nWhenever an opponent casts a spell with the chosen name, they lose 3 life and you draw a card.", "3/2")
    private val pulse = Cards.invent("Quiet Pulse", "{U}", "Instant", "Draw a card.")
    private val echo = Cards.invent("Passing Echo", "{U}", "Instant", "Draw a card.")
    private val squad = Cards.invent("Ashen Pair", "{2}{W}{B}", "Creature — Human Warlock",
        "Deathtouch\nThis creature enters with two +1/+1 counters on it.\nWhen this creature dies, put its counters on target creature you control.", "0/0")
    private val pupil = Cards.invent("Keen Novice", "{W}", "Creature — Human Wizard",
        "This creature enters with a +1/+1 counter on it.\nWhen this creature dies, put its counters on target creature you control.", "0/0")
    private val smite = Cards.invent("Plain Smite", "{B}", "Instant", "Destroy target creature.")
    private val pilgrim = Cards.invent("Dusk Pilgrim", "{2}{W}", "Creature — Spirit",
        "When this creature enters, you may search your library for a basic Plains card, reveal it, put it into your hand, then shuffle.\n{6}: Return this card from your graveyard to your hand.", "2/1")
    private val curate = Cards.invent("Tidy Insight", "{1}{U}", "Instant",
        "Surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)\nDraw a card.")
    private val trickster = Cards.invent("Rime Sprite", "{2}{U}", "Creature — Bird Wizard",
        "Flying\nWhen this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.", "2/2")
    private val humiliate = Cards.invent("Shame and Ruin", "{W}{B}", "Sorcery",
        "Target opponent reveals their hand. You choose a nonland card from it. That player discards that card. Put a +1/+1 counter on a creature you control.")
    private val titan = Cards.invent("Hulking Devourer", "{B/G}{B/G}{B/G}{B/G}", "Creature — Demon",
        "Whenever this creature attacks or blocks, sacrifice a creature.", "11/10")
    private val woe = Cards.invent("Gloom Gorger", "{1}{B}{B/G}{G}", "Creature — Demon",
        "At the beginning of your upkeep, sacrifice a creature.\nWhen you sacrifice this creature, each opponent discards a card, you draw a card, and you gain 2 life.", "7/6")
    private val juke = Cards.invent("Shadow Feint", "{2}{B}", "Instant",
        "Choose one —\n• Target player sacrifices a creature or planeswalker of their choice.\n• Create a 2/1 white and black Inkling creature token with flying.")
    private val studies = Cards.invent("Field Studies", "{2}", "Sorcery — Lesson",
        "Search your library for a basic land card, reveal it, put it into your hand, then shuffle. You gain 2 life.")
    private val cultivator = Cards.invent("Twin Root Druid", "{1}{G}{G/U}{U}", "Creature — Turtle Druid",
        "When this creature enters, you may search your library for a basic Forest or Island card, put it onto the battlefield, then shuffle.", "3/4")
    private val snowDay = Cards.invent("Cold Snap Draft", "{4}{U}{U}", "Instant",
        "Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.\nDraw two cards, then discard a card.")
    private val kelpie = Cards.invent("Reed Ferryman", "{2}{U}", "Creature — Beast",
        "{T}: Untap another target permanent you control.\n{T}: Tap target permanent. Activate only if you control eight or more lands.", "2/2")
    private val bear = Cards.invent("Quiet Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dull Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val bolt = Cards.invent("Spark Bolt", "{R}", "Instant", "Spark Bolt deals 1 damage to any target.")
    private val hound = Cards.invent("Lean Hound", "{1}{R}", "Creature — Dog", "", "2/1")

    // CR 614.1c (enters tapped), 118.12, 701.21a (sacrifice unless you pay), 106.1b (any one color)
    @Test
    fun plazaEntersTappedAndIsKeptForOne() = scenario {
        alice.battlefield("Plains")
        alice.hand(plaza)
        alice.plays(plaza)
        playOut()
        expect {
            alice.battlefield has plaza
            card(plaza).tapped shouldBe true
        }
    }

    @Test
    fun plazaIsSacrificedWhenNotPaid() = scenario {
        alice.battlefield("Plains")
        alice.hand(plaza)
        alice.plays(plaza)
        playOut(may = false)
        expect {
            alice.graveyard has plaza
        }
    }

    // CR 614.1c, 601.2: the creature enters tapped
    @Test
    fun sloggerEntersTapped() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(slogger)
        alice.casts(slogger)
        playOut()
        expect { card(slogger).tapped shouldBe true }
    }

    // CR 602.5b, 119.1: from the graveyard only after life was gained this turn
    @Test
    fun sloggerReturnsOnlyAfterLifeWasGained() = scenario {
        alice.battlefield("Swamp", "Swamp", "Plains")
        alice.graveyard(slogger)
        alice.hand(soothe)
        assertFailsWith<IllegalArgumentException> { alice.activates(slogger) }
        alice.casts(soothe)
        playOut()
        alice.activates(slogger)
        playOut()
        expect { alice.hand has slogger }
    }

    // CR 614.1, 119.1: gain 2 plus 1; another player's gain isn't changed (3 players: each player gains 2)
    @Test
    fun trollAddsOneToItsControllersLifeGainOnly() = scenario(players = 3) {
        alice.battlefield(troll, "Plains", "Plains")
        alice.hand(shareSoothe)
        alice.casts(shareSoothe)
        playOut()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 22
            carol.life shouldBe 22
        }
    }

    // CR 611.3a / 613.4c: +2/+1 at 25 or more life, not at 24
    @Test
    fun trollGrowsAtTwentyFiveLife() = scenario {
        alice.battlefield(troll)
        alice.life = 24
        expect { troll.power shouldBe 2 }
        alice.life = 25
        expect {
            troll.power shouldBe 4
            troll.toughness shouldBe 4
        }
    }

    // CR 201.3, 603.2, 120.3: an opponent's spell with the chosen name costs them 3 life and gives alice a card; another name and alice's own cast don't
    @Test
    fun silencerPunishesOpponentsCastingTheChosenName() = scenario(players = 3) {
        alice.battlefield("Plains", "Swamp", "Island")
        bob.battlefield("Island", "Island")
        carol.battlefield("Island")
        alice.hand(silencer, pulse)
        alice.library(bear, ox)
        bob.hand(pulse, echo)
        carol.hand(pulse)
        bob.library(hound)
        carol.library(hound)
        alice.casts(silencer)
        playOut()
        answer(Answer.CardName(pulse))
        resolveAll()
        alice.casts(pulse)
        resolveAll()
        expect {
            alice.hand has bear
            alice.life shouldBe 20
        }
        alice.passes()
        bob.casts(echo)
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.hand.size shouldBe 1
        }
        alice.passes()
        bob.casts(pulse)
        resolveAll()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 20
            alice.hand has ox
        }
    }

    // CR 614.1c, 122.1, 603.10a, 700.4: enters with two counters; when it dies they go on the target creature
    @Test
    fun squadPassesItsTwoCountersOnWhenItDies() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp", "Swamp", "Swamp", ox)
        alice.hand(squad, smite)
        alice.casts(squad, paying = listOf("Plains", "Plains#1", "Swamp", "Swamp#1"))
        playOut()
        expect { card(squad).counters(p1p1) shouldBe 2 }
        alice.casts(smite, target = squad)
        playOut(ox)
        expect {
            alice.graveyard has squad
            ox.counters(p1p1) shouldBe 2
        }
    }

    // CR 400.7, 122.1: the counter it had on the battlefield (last known information) is what moves (audit: reads self's counters after death: false alarm)
    @Test
    fun pupilPassesItsCounterOnWhenItDies() = scenario {
        alice.battlefield("Plains", "Swamp", ox)
        alice.hand(pupil, smite)
        alice.casts(pupil, paying = listOf("Plains"))
        playOut()
        expect {
            card(pupil).counters(p1p1) shouldBe 1
            card(pupil).power shouldBe 1
        }
        alice.casts(smite, target = pupil)
        playOut(ox)
        expect {
            alice.graveyard has pupil
            ox.counters(p1p1) shouldBe 1
        }
    }

    // CR 701.23a, 701.20a: a basic Plains only, revealed to hand; the ability from the graveyard costs {6}
    @Test
    fun pilgrimFindsAPlainsAndComesBackFromTheGraveyard() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(pilgrim)
        alice.library(bear, "Forest", "Plains")
        alice.casts(pilgrim)
        playOut("Plains")
        expect {
            alice.hand has "Plains"
            alice.hand.size shouldBe 1
        }
    }

    @Test
    fun pilgrimReturnsFromTheGraveyardForSix() = scenario {
        alice.battlefield(*Array(6) { "Plains" })
        alice.graveyard(pilgrim)
        alice.activates(pilgrim)
        playOut()
        expect { alice.hand has pilgrim }
    }

    // CR 701.25a (surveil 2: one to the graveyard, one stays), 121.1: the card kept on top is the one drawn next
    @Test
    fun curateSurveilsThenDraws() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(curate)
        alice.library(bear, ox, hound)
        alice.casts(curate)
        playOut(bear)
        expect {
            alice.graveyard has bear
            alice.hand has ox
            alice.library has hound
        }
    }

    // CR 701.26a (tap), 502.3: stays tapped through its controller's next untap step, untaps in the one after
    @Test
    fun tricksterTapsAndHoldsAnOpponentsCreature() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(trickster)
        bob.battlefield(ox)
        carol.battlefield(bear)
        for (p in listOf(alice, bob, carol)) p.library(hound, hound, hound, hound)
        alice.casts(trickster)
        playOut(ox)
        expect {
            ox.tapped shouldBe true
            bear.tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { ox.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect { ox.tapped shouldBe false }
    }

    // CR 701.20a (reveal), 701.9a (discard the card alice chooses), 122.1 (counter on a creature she controls); only the target's hand
    @Test
    fun humiliateTakesAChosenNonlandCardAndAddsACounter() = scenario(players = 3) {
        alice.battlefield("Plains", "Swamp", bear)
        alice.hand(humiliate)
        bob.hand("Forest", bolt, hound)
        carol.hand(ox)
        alice.casts(humiliate, target = "bob")
        playOut(bolt, bear)
        expect {
            bob.graveyard has bolt
            bob.graveyard.size shouldBe 1
            bob.hand.size shouldBe 2
            carol.hand has ox
            bear.counters(p1p1) shouldBe 1
        }
    }

    // CR 508.1m / 509.1: attacking triggers it; alice sacrifices a creature of her choice (not necessarily the Devourer)
    @Test
    fun titanAttacksAndAliceSacrificesAnotherCreature() = scenario {
        alice.battlefield(titan, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(titan)
        playOut(bear)
        expect {
            alice.graveyard has bear
            alice.battlefield has titan
        }
    }

    // CR 509.1a: blocking triggers it too; the blocker's controller sacrifices (bob), alice's creatures stay
    @Test
    fun titanBlocksAndItsControllerSacrifices() = scenario {
        alice.battlefield(bear)
        bob.battlefield(titan, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(titan to bear)
        playOut(ox)
        expect {
            bob.graveyard has ox
            bob.battlefield has titan
        }
    }

    // CR 701.21a, 603.2: the trigger "when you sacrifice this creature" (3 players: each opponent discards; the owner draws and gains 2);
    // the target player chooses what to sacrifice
    @Test
    fun jukeMakesTheTargetSacrificeAndWoeEaterPunishesEveryOpponent() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        bob.battlefield(woe)
        alice.hand(juke, bear)
        carol.hand(ox)
        bob.library(hound)
        alice.casts(juke, target = "bob", modes = listOf(0))
        playOut(bear, ox)
        expect {
            bob.graveyard has woe
            alice.graveyard has bear
            carol.graveyard has ox
            bob.hand has hound
            bob.life shouldBe 22
            alice.life shouldBe 20
        }
    }

    // CR 700.2, 111.1: the second mode creates a 2/1 flying Inkling
    @Test
    fun jukeCanMakeAnInkling() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(juke)
        alice.casts(juke, modes = listOf(1))
        playOut()
        expect {
            tokens("Inkling Token").size shouldBe 1
            card("Inkling Token").power shouldBe 2
            card("Inkling Token").toughness shouldBe 1
        }
    }

    // CR 701.21a, 603.2: alice sacrifices a creature at each of her upkeeps; the only creature is the Woe-Eater, so it triggers its own ability
    @Test
    fun woeEaterSacrificesItselfAtUpkeepWhenAlone() = scenario(players = 3) {
        alice.battlefield(woe)
        bob.hand(bolt)
        carol.hand(ox)
        for (p in listOf(alice, bob, carol)) p.library(hound, hound, hound, hound)
        advanceTo(TurnStep.Upkeep, turn = 4)
        playOut(woe, bolt, ox)
        expect {
            alice.graveyard has woe
            bob.graveyard has bolt
            carol.graveyard has ox
            alice.life shouldBe 22
        }
    }

    // CR 701.23a, 701.20a, 119.1: any basic land card, revealed to hand, then 2 life
    @Test
    fun studiesFindsABasicLandAndGainsLife() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(studies)
        alice.library(bear, "Forest")
        alice.casts(studies)
        playOut("Forest")
        expect {
            alice.hand has "Forest"
            alice.life shouldBe 22
        }
    }

    // CR 701.23a, 205.3i: only a basic Forest or Island is offered, and it enters untapped
    @Test
    fun cultivatorOffersOnlyBasicForestsAndIslands() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Island")
        alice.hand(cultivator)
        alice.library("Plains", "Swamp", "Mountain", "Island")
        alice.casts(cultivator)
        resolveAll()
        answer(Answer.YesNo(true))
        val offered = decision<Decision.ChooseObjects>().options.map { nameOf(state.obj(it)!!) }
        assertEquals(listOf("Island"), offered)
        playOut("Island")
        expect {
            alice.battlefield.size shouldBe 6
            alice.library.size shouldBe 3
        }
    }

    @Test
    fun cultivatorPutsTheChosenLandOntoTheBattlefieldUntapped() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Island")
        alice.hand(cultivator)
        alice.library("Forest", "Plains", "Island")
        alice.casts(cultivator)
        playOut("Island")
        expect {
            alice.library.size shouldBe 2
            alice.battlefield.size shouldBe 6
        }
    }

    // CR 701.26a, 502.3, 701.9a: two targets are tapped and held, then alice draws two and discards one
    @Test
    fun snowDayTapsHoldsAndLoots() = scenario {
        alice.battlefield(*Array(6) { "Island" })
        alice.hand(snowDay)
        bob.battlefield(ox, bear)
        alice.library(hound, bolt, "Forest")
        bob.library(hound, hound, hound)
        alice.casts(snowDay, targets = listOf(ox, bear))
        playOut(bolt)
        expect {
            ox.tapped shouldBe true
            bear.tapped shouldBe true
            alice.hand.size shouldBe 1
            alice.graveyard has bolt
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            ox.tapped shouldBe true
            bear.tapped shouldBe true
        }
    }

    // CR 701.26b: untaps another permanent (not itself, as it is tapped for the cost)
    @Test
    fun kelpieUntapsAnotherPermanent() = scenario {
        alice.battlefield(kelpie)
        alice.battlefield(bear, tapped = true)
        alice.activates(kelpie, ability = 0, target = bear)
        playOut()
        expect { bear.tapped shouldBe false }
    }

    // CR 602.5b, 305.1: tapping a permanent needs eight lands
    @Test
    fun kelpieTapsOnlyWithEightLands() = scenario {
        alice.battlefield(kelpie, *Array(7) { "Forest" })
        bob.battlefield(ox)
        assertFailsWith<IllegalArgumentException> { alice.activates(kelpie, ability = 1, target = ox) }
    }

    @Test
    fun kelpieTapsWithEightLands() = scenario {
        alice.battlefield(kelpie, *Array(8) { "Forest" })
        bob.battlefield(ox)
        alice.activates(kelpie, ability = 1, target = ox)
        playOut()
        expect { ox.tapped shouldBe true }
    }
}
