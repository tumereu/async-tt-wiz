package arcanum.engine.sets.eld

import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** ELD chunk 04c: a counter or destroy limited by the graveyard of the target's controller, a revealed card discarded then an Adventure card
 * put from exile into its owner's graveyard, a chosen card its owner exiles with a cost for a nonblack one, control and lost abilities while
 * this creature remains, and a token whose characteristics are picked at random. */
class EldChunk04cChoicesScenariosTest {
    private val sink = Cards.invent("Sink in the Mere", "{U}{B}", "Instant", """
        Choose one —
        • Counter target spell with mana value less than or equal to the number of cards in its controller's graveyard.
        • Destroy target creature with mana value less than or equal to the number of cards in its controller's graveyard.
    """)
    private val pilfer = Cards.invent("Recollection Pilfer", "{2}{B}", "Sorcery",
        "Target opponent reveals their hand. You choose a nonland card from it. That player discards that card. You may put a card that has an Adventure that player owns from exile into that player's graveyard.")
    private val wail = Cards.invent("Wraith's Wail", "{B}", "Sorcery",
        "Target opponent reveals their hand. You may choose a nonland card from it. If you do, that player exiles that card. If a nonblack card is exiled this way, exile a card from your hand.")
    private val wyrm = Cards.invent("Scavenging Wyrm", "{2}{R}{R}", "Creature — Dragon", """
        Flying
        When this creature enters, choose target Human or artifact an opponent controls. For as long as this creature remains on the battlefield, gain control of that permanent, it loses all abilities, and it can't attack or block.
    """, "4/3")
    private val revelry = Cards.invent("Bandits' Revelry", "{1}{R}{W}{W}", "Enchantment", """
        At the beginning of your upkeep, choose one at random. Create a red and white creature token with those characteristics.
        • 3/1 Human Warrior with trample and haste.
        • 2/1 Human Cleric with lifelink and haste.
        • 1/2 Human Rogue with haste and "When this token enters, it deals 1 damage to any target."
    """)
    private val wanderer = Cards.inventFaces("Adventure",
        face("Mirefen Wanderer", "{2}{B}", "Creature — Human Peasant", "", "2/2", null, null),
        face("Lost Errand", "{B}", "Sorcery — Adventure", "Draw a card.", null, null, null))
    private val pilgrim = Cards.inventFaces("Adventure",
        face("Mirefen Pilgrim", "{1}{G}", "Creature — Human Peasant", "", "2/1", null, null),
        face("Long Errand", "{G}", "Sorcery — Adventure", "You gain 2 life.", null, null, null))
    private val flyingHuman = Cards.invent("Mirefen Skirmisher", "{1}{W}", "Creature — Human Soldier", "Flying", "2/2")
    private val shade = Cards.invent("Mirefen Shade", "{1}{B}", "Creature — Shade", "", "2/2")

    // CR 202.3, 404.1: Bob's 3-mana spell can be countered with three cards in Bob's graveyard, whatever Alice's holds
    @Test
    fun sinkCountersBySpellsControllersGraveyard() = scenario {
        alice.battlefield("Island", "Swamp")
        alice.hand(sink)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(Plain.ogre)
        bob.graveyard("Forest", "Forest", "Forest")
        turn(active = bob)
        bob.casts(Plain.ogre)
        bob.passes()
        alice.casts(sink, modes = listOf(0), target = Plain.ogre)
        playOut()
        expect { bob.graveyard has Plain.ogre }
    }

    // CR 115.1, 404.1: two cards in Bob's graveyard don't allow a 3-mana creature of his, however full Alice's graveyard is; a 2-mana one is destroyed
    @Test
    fun sinkDestroysOnlyUpToTheCreatureControllersGraveyard() = scenario {
        alice.battlefield("Island", "Swamp")
        alice.hand(sink)
        alice.graveyard("Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(Plain.ogre, Plain.bear)
        bob.graveyard("Forest", "Forest")
        alice.casts(sink, modes = listOf(1))
        val offered = decision<Decision.Targets>().options
        assertTrue(target(Plain.bear) in offered)
        assertFalse(target(Plain.ogre) in offered)
        answer(Answer.Targets(listOf(target(Plain.bear))))
        playOut()
        expect {
            bob.graveyard has Plain.bear
            bob.battlefield has Plain.ogre
        }
    }

    // CR 701.9a, 716.2a, 404.1; three players: Bob discards the card Alice chose, and of the exiled Adventure cards only Bob's can be put into a
    // graveyard (his)
    @Test
    fun pilferDiscardsThenPutsTheOpponentsAdventureCardIntoTheirGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(pilfer)
        bob.hand(Plain.ogre, "Forest")
        bob.exile(wanderer)
        carol.exile(pilgrim)
        alice.casts(pilfer, target = "bob")
        playOut(Plain.ogre, pilgrim, wanderer)
        expect {
            bob.graveyard has Plain.ogre
            bob.hand has "Forest"
            bob.graveyard has wanderer
            carol.exile has pilgrim
        }
    }

    // CR 608.2c: the card chosen is green, so after Bob exiles it Alice exiles a card from her hand
    @Test
    fun wailExilesFromYourHandForANonblackCard() = scenario {
        alice.battlefield("Swamp")
        alice.hand(wail, "Plains")
        bob.hand(Plain.bear, "Forest")
        alice.casts(wail, target = "bob")
        playOut(Plain.bear, "Plains")
        expect {
            bob.exile has Plain.bear
            alice.exile has "Plains"
            bob.hand has "Forest"
        }
    }

    // CR 105.2, 608.2c: a black card exiled costs Alice nothing
    @Test
    fun wailCostsNothingForABlackCard() = scenario {
        alice.battlefield("Swamp")
        alice.hand(wail, "Plains")
        bob.hand(shade)
        alice.casts(wail, target = "bob")
        playOut(shade, "Plains")
        expect {
            bob.exile has shade
            alice.hand has "Plains"
        }
    }

    // CR 608.2c: choosing no card exiles nothing from either hand
    @Test
    fun wailChoosingNothingExilesNothing() = scenario {
        alice.battlefield("Swamp")
        alice.hand(wail, "Plains")
        bob.hand(Plain.bear)
        alice.casts(wail, target = "bob")
        playOut(Plain.bear, "Plains", may = false)
        expect {
            bob.hand has Plain.bear
            alice.hand has "Plains"
        }
    }

    // CR 611.2b, 613.1b, 613.1f: Alice controls Bob's Human while the Wyrm remains, without its flying and unable to attack or block; it returns to
    // Bob, with its abilities, once the Wyrm leaves
    @Test
    fun wyrmTakesAHumanWhileItRemains() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(wyrm)
        bob.battlefield(flyingHuman)
        alice.casts(wyrm)
        targets(flyingHuman)
        expect {
            flyingHuman.controller shouldBe alice.id
            flyingHuman lacksKeyword Keyword.Flying.kind
            flyingHuman hasMechanic { it is Mechanic.CantAttack }
            flyingHuman hasMechanic { it is Mechanic.CantBlock }
        }
        change(arcanum.engine.change.Changes.move(state, listOf(card(wyrm)), Zone.Graveyard))
        expect {
            flyingHuman.controller shouldBe bob.id
            flyingHuman hasKeyword Keyword.Flying.kind
        }
    }

    // CR 611.2b: the Wyrm left before its ability resolved, so the duration has already ended and nothing changes
    @Test
    fun wyrmGoneBeforeResolutionTakesNothing() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(wyrm)
        bob.battlefield(Plain.idol)
        alice.casts(wyrm)
        allPass()
        (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(target(Plain.idol)))) }
        change(arcanum.engine.change.Changes.move(state, listOf(card(wyrm)), Zone.Graveyard))
        resolveAll()
        expect { Plain.idol.controller shouldBe bob.id }
    }

    // CR 111.1, 111.4: the random pick (the third line) makes a red and white 1/2 Human Rogue with haste, whose own enters trigger deals 1 damage
    @Test
    fun revelryMakesTheRandomlyPickedToken() = scenario {
        alice.battlefield(revelry)
        alice.library("Plains", "Plains")
        bob.library("Island")
        random(Answer.DieRolls(listOf(3)))
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut("bob")
        expect {
            "Human Rogue Token".power shouldBe 1
            "Human Rogue Token".toughness shouldBe 2
            "Human Rogue Token".colors.toSet() shouldBe setOf(arcanum.api.Color.Red, arcanum.api.Color.White)
            "Human Rogue Token" hasKeyword Keyword.Haste.kind
            bob.life shouldBe 19
        }
    }

    // CR 111.1: the first line's token, 3/1 with trample
    @Test
    fun revelryFirstLineIsAWarrior() = scenario {
        alice.battlefield(revelry)
        alice.library("Plains", "Plains")
        bob.library("Island")
        random(Answer.DieRolls(listOf(1)))
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            "Human Warrior Token".power shouldBe 3
            "Human Warrior Token" hasKeyword Keyword.Trample.kind
            alice.battlefield has "Human Warrior Token"
        }
    }
}
