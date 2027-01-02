package arcanum.engine.sets.bng

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.bng.BngPlain.bear
import arcanum.engine.sets.bng.BngPlain.golem
import arcanum.engine.sets.bng.BngPlain.hawk
import arcanum.engine.sets.bng.BngPlain.ogre
import arcanum.engine.sets.bng.BngPlain.ox
import arcanum.engine.sets.bng.BngPlain.slay
import arcanum.engine.sets.bng.BngPlain.study
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Born of the Gods chunk 10 (and 11's one card) in play: an untapped target tapped in response, a draw limit for everyone, lands from a revealed
 * library, legends counting each other, a sweep that spares sea creatures, two Gods, and a creature tapped for mana. */
class BngChunk10RemovalReturnsAndGodsScenariosTest {
    private val snuff = Cards.invent("Snuff the Resting", "{1}{B}{B}", "Sorcery", "Destroy target untapped creature.")
    private val adept = Cards.invent("Polisward Adept", "{W}", "Creature — Human Cleric", "{T}: You gain 1 life.", "1/1")
    private val warden = Cards.invent("Warden of the Winding Halls", "{1}{W}", "Enchantment Creature — Spirit",
        "Each player can't draw more than one card each turn.", "3/1")
    private val insight = Cards.invent("Polisward Insight", "{U}", "Instant", "Draw two cards.")
    private val courser = Cards.invent("Hearthglade Courser", "{1}{G}{G}", "Enchantment Creature — Centaur", """
        Play with the top card of your library revealed.
        You may play lands from the top of your library.
        Landfall — Whenever a land you control enters, you gain 1 life.
    """, "2/4")
    private val hall = Cards.invent("Hall of the Seven Champions", "{5}", "Legendary Artifact", """
        Each legendary creature you control gets +1/+1 for each other legendary creature you control.
        {X}, {T}: Look at the top X cards of your library. You may reveal a legendary creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
    """)
    private val aldric = Cards.invent("Sir Aldric of Polisward", "{1}{W}", "Legendary Creature — Human Knight", "", "2/2")
    private val oriel = Cards.invent("Dame Oriel of Polisward", "{1}{W}", "Legendary Creature — Human Knight", "", "1/3")
    private val maris = Cards.invent("Queen Maris of Polisward", "{2}{W}", "Legendary Creature — Human Noble", "", "2/3")
    private val mael = Cards.invent("Mael the Polisward Exile", "{2}{B}", "Legendary Creature — Human Rogue", "", "3/2")
    private val surge = Cards.invent("Surge of the Deep Kin", "{2}{U}{U}", "Sorcery",
        "Return all creatures to their owners' hands except for Krakens, Leviathans, Octopuses, and Serpents.")
    private val serpent = Cards.invent("Polisward Serpent", "{3}{U}", "Creature — Serpent", "", "3/4")
    private val kraken = Cards.invent("Polisward Kraken", "{5}{U}", "Creature — Kraken", "", "6/6")
    private val kalliste = Cards.invent("Kalliste, Mother of Harvests", "{3}{G}{W}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to green and white is less than seven, Kalliste isn't a creature.
        Whenever you cast a creature spell, you may search your library for a Forest or Plains card, put it onto the battlefield tapped, then shuffle.
    """, "6/7")
    private val grovefield = Cards.invent("Polisward Grovefield", null, "Land — Forest Plains")
    private val drakon = Cards.invent("Drakon, Lord of Revels", "{3}{R}{G}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to red and green is less than seven, Drakon isn't a creature.
        At the beginning of combat on your turn, another target creature you control gains haste and gets +X/+X until end of turn, where X is that creature's power.
    """, "6/5")
    private val swell = Cards.invent("Polisward Swell", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val drum = Cards.invent("Meadowleaf Drum", "{1}", "Artifact", "{T}, Tap an untapped creature you control: Add one mana of any color.")

    // ---- An untapped target

    // CR 608.2b: tapped in response, the creature is no longer a legal target
    @Test
    fun aCreatureTappedInResponseIsSpared() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(snuff)
        bob.battlefield(adept)
        alice.casts(snuff, target = adept)
        alice.passes()
        bob.activates(adept)
        playOut()
        expect {
            bob.life shouldBe 21
            bob.battlefield has adept
            alice.graveyard has snuff
        }
    }

    // CR 115.1, 601.2c
    @Test
    fun onlyAnUntappedCreatureCanBeChosen() {
        scenario {
            alice.battlefield("Swamp", "Swamp", "Swamp")
            alice.hand(snuff)
            bob.battlefield(bear, tapped = true)
            assertFails { alice.casts(snuff, target = bear) }
        }
        scenario {
            alice.battlefield("Swamp", "Swamp", "Swamp")
            alice.hand(snuff)
            bob.battlefield(bear)
            alice.casts(snuff, target = bear)
            playOut()
            expect { bob.graveyard has bear }
        }
    }

    // ---- One draw a turn for each player

    // CR 121.2, 101.2: of two draws only the first happens, for the Warden's controller as for each opponent
    @Test
    fun everyPlayerDrawsOnlyOnce() = scenario(players = 3) {
        alice.battlefield(warden, "Island", "Island")
        alice.hand(insight, study)
        alice.library("Plains", "Swamp", "Forest")
        bob.battlefield("Island")
        bob.hand(insight)
        bob.library("Plains", "Swamp", "Forest")
        alice.casts(insight)
        playOut()
        alice.casts(study)
        playOut()
        alice.passes()
        bob.casts(insight)
        playOut()
        expect {
            alice.hand.names shouldBe listOf("Plains")
            alice.library.size shouldBe 2
            bob.hand.names shouldBe listOf("Plains")
            bob.library.size shouldBe 2
        }
    }

    // CR 121.2: a card drawn before the Warden entered is one of this turn's
    @Test
    fun aDrawBeforeTheWardenCounts() = scenario {
        alice.battlefield("Island", "Island", "Island", "Plains")
        alice.hand(study, study, warden)
        alice.library("Swamp", "Forest", "Mountain")
        alice.casts(study)
        playOut()
        alice.casts(warden)
        playOut()
        alice.casts(study)
        playOut()
        expect {
            alice.battlefield has warden
            alice.hand.names shouldBe listOf("Swamp")
            alice.library.names shouldBe listOf("Forest", "Mountain")
        }
    }

    // ---- The library's top card

    // CR 401.5, 305.1, 603.6a: everyone sees the top card; a land there is played and triggers landfall; the creature card under it is only seen
    @Test
    fun aLandIsPlayedFromTheRevealedTop() = scenario(players = 3) {
        alice.battlefield(courser, "Forest", "Forest")
        alice.library("Plains", bear, "Island")
        settle()
        listOf(alice, bob, carol).forEach { p ->
            assertTrue(card("Plains") in Host.visible(state, p.id), "${p.id} sees the top card")
            assertFalse(card(bear) in Host.visible(state, p.id), "${p.id} doesn't see the card under it")
        }
        alice.plays("Plains")
        playOut()
        expect {
            alice.battlefield has "Plains"
            alice.life shouldBe 21
        }
        listOf(alice, bob, carol).forEach { p -> assertTrue(card(bear) in Host.visible(state, p.id), "${p.id} sees the new top card") }
        assertFalse(bear in castable(), "a creature card isn't cast from there")
    }

    // ---- Legends

    // CR 613.4c: each counts the others of its controller only
    @Test
    fun legendsCountEachOther() = scenario(players = 3) {
        alice.battlefield(hall, aldric, oriel, maris, bear)
        bob.battlefield(mael)
        expect {
            (aldric.power to aldric.toughness) shouldBe (4 to 4)
            (oriel.power to oriel.toughness) shouldBe (3 to 5)
            (maris.power to maris.toughness) shouldBe (4 to 5)
            (bear.power to bear.toughness) shouldBe (2 to 2)
            (mael.power to mael.toughness) shouldBe (3 to 2)
        }
    }

    // CR 107.3a, 401.4: X cards are looked at, only a legendary creature card may be taken, the rest go to the bottom
    @Test
    fun theHallFindsALegendAmongTheTopX() = scenario {
        alice.battlefield(hall, "Plains", "Plains")
        alice.library(ox, maris, aldric, "Island")
        alice.activates(hall, x = 2)
        allPass()
        assertEquals(listOf(card(maris)), decision<Decision.ChooseObjects>().options)
        alice.chooses(maris)
        expect {
            alice.hand.names shouldBe listOf(maris)
            alice.library.names shouldBe listOf(aldric, "Island", ox)
        }
    }

    // ---- The sweep

    // CR 400.3: each to its owner's hand; Serpents and Krakens stay, whoever controls them
    @Test
    fun theSurgeSparesSeaCreatures() = scenario(players = 3) {
        alice.battlefield(serpent, bear, "Island", "Island", "Island", "Island")
        alice.hand(surge)
        bob.battlefield(kraken, hawk)
        carol.battlefield(golem)
        alice.casts(surge)
        playOut()
        expect {
            alice.battlefield has serpent
            bob.battlefield has kraken
            alice.hand.names shouldBe listOf(bear)
            bob.hand.names shouldBe listOf(hawk)
            carol.hand.names shouldBe listOf(golem)
        }
    }

    // ---- Gods

    // CR 601.2i, 205.3i: as the creature spell is cast; a land with either type, basic or not; the God needn't be a creature
    @Test
    fun kallisteFindsAForestOrPlains() = scenario {
        alice.battlefield(kalliste, "Forest", "Forest")
        alice.hand(bear)
        alice.library("Island", grovefield, "Plains", "Mountain")
        expect { kalliste.types shouldBe listOf(CardType.Enchantment) }
        alice.casts(bear)
        allPass()
        may(true)
        assertEquals(setOf(card(grovefield), card("Plains")), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(grovefield)
        expect {
            grovefield.zone shouldBe Zone.Battlefield
            grovefield.tapped shouldBe true
            stack.names shouldBe listOf(bear)
        }
        playOut()
        expect { alice.battlefield has bear }
    }

    // CR 608.2h: X is the creature's power as the ability resolves, so a pump in response counts and a later one doesn't; CR 702.10b (haste)
    @Test
    fun drakonDoublesTheTargetsPower() = scenario {
        alice.battlefield(drakon, bear, "Forest", "Forest")
        alice.battlefield(ogre, sick = true)
        alice.hand(swell, swell)
        advanceTo(TurnStep.BeginningOfCombat)
        // CR 115.1: another creature she controls; Drakon is neither
        assertEquals(setOf(target(ogre), target(bear)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(ogre))))
        alice.casts(swell, target = ogre)
        playOut()
        expect {
            (ogre.power to ogre.toughness) shouldBe (14 to 14)
            ogre hasKeyword Keyword.Haste
        }
        alice.casts(swell, target = ogre)
        playOut()
        expect { (ogre.power to ogre.toughness) shouldBe (17 to 17) }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        expect { ogre.tapped shouldBe true }
    }

    // ---- Mana for a tapped creature

    // CR 118.3, 302.6, 605.1a: a creature that came under your control this turn can be tapped for the cost, which has no {T} of its own
    @Test
    fun theDrumTapsAnUntappedCreatureYouControl() = scenario {
        alice.battlefield(drum)
        alice.battlefield(bear, sick = true)
        alice.hand(slay)
        bob.battlefield(hawk)
        alice.activates(drum, choosing = listOf(bear), color = Color.Black)
        alice.casts(slay, target = hawk)
        playOut()
        expect {
            bear.tapped shouldBe true
            drum.tapped shouldBe true
            bob.graveyard has hawk
        }
    }

    // CR 118.3: neither a tapped creature nor an opponent's pays
    @Test
    fun theDrumTakesNoOtherCreature() = scenario(players = 3) {
        alice.battlefield(drum)
        alice.battlefield(bear, tapped = true)
        bob.battlefield(hawk)
        carol.battlefield(ogre)
        assertFails { alice.activates(drum, color = Color.Black) }
    }
}
