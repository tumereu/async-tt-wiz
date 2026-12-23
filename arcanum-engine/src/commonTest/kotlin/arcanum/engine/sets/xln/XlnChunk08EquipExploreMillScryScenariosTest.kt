package arcanum.engine.sets.xln

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * XLN chunk 08 in play: the invented names carry the oracle text of Dowsing Dagger, Deadeye Tracker, Lurking Chupacabra and Wildgrowth
 * Walker. The chunk's other Equipment, explore, mill and scry cards play as wordings other sets already play and are parser tests only.
 */
class XlnChunk08EquipExploreMillScryScenariosTest {
    private val exploreReminder = "(Reveal the top card of your library. Put that card into your hand if it's a land. Otherwise, put a +1/+1 counter on " +
        "this creature, then put the card back or put it into your graveyard.)"
    private val dagger = Cards.inventFaces("Transform",
        face("Saltmarsh Dagger", "{2}", "Artifact — Equipment", """
            When this Equipment enters, target opponent creates two 0/2 green Plant creature tokens with defender.
            Equipped creature gets +2/+1.
            Whenever equipped creature deals combat damage to a player, you may transform this Equipment.
            Equip {2}
        """.trimIndent(), null, null, null),
        face("Glimmer Hollow", null, "Land", """
            (Transforms from Saltmarsh Dagger.)
            {T}: Add three mana of any one color.
        """.trimIndent(), null, null, null),
    )
    private val tracker = Cards.invent("Grave Tracker", "{B}", "Creature — Human Pirate",
        "{1}{B}, {T}: Exile two target cards from an opponent's graveyard. This creature explores. $exploreReminder", "1/1")
    private val stalker = Cards.invent("Hollowmaw Stalker", "{3}{B}", "Creature — Beast Horror",
        "Whenever a creature you control explores, target creature an opponent controls gets -2/-2 until end of turn.", "2/3")
    private val walker = Cards.invent("Tidegrown Walker", "{1}{G}", "Creature — Elemental",
        "Whenever a creature you control explores, put a +1/+1 counter on this creature and you gain 3 life.", "1/3")
    private val wader = Cards.invent("Mangrove Wader", "{1}{G}", "Creature — Lizard", "", "2/2")
    private val skulker = Cards.invent("Lagoon Skulker", "{1}{B}", "Creature — Horror", "", "2/2")
    private val turtle = Cards.invent("Reefback Turtle", "{1}{U}", "Creature — Turtle", "", "1/4")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face

    // ---- Saltmarsh Dagger // Glimmer Hollow (Dowsing Dagger)

    // CR 111.2, 115.1: the target opponent (Carol, not Bob) creates the two Plants and controls them
    @Test
    fun daggerGivesTheTargetOpponentTwoPlants() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(dagger)
        alice.casts(dagger)
        resolveAll()
        targets("carol")
        resolveAll()
        expect {
            carol.battlefield.names.count { it == "Plant Token" } shouldBe 2
            bob.battlefield lacks "Plant Token"
            alice.battlefield lacks "Plant Token"
        }
    }

    // CR 510.3a, 701.27a: the equipped creature's hit lets Alice transform it; CR 301.5c, 704.5n: a land is no Equipment and becomes
    // unattached, so the creature loses the bonus; CR 106.1b: the land adds three mana of the one colour chosen
    @Test
    fun daggerBecomesALandThatAddsThreeOfOneColour() = scenario {
        alice.battlefield(dagger, wader)
        attach(dagger, wader)
        expect { wader.power shouldBe 4 }
        hits(wader)
        may(true)
        resolveAll()
        assertEquals(1, face(dagger))
        expect {
            bob.life shouldBe 16
            card(dagger).types shouldBe listOf(CardType.Land)
            wader.power shouldBe 2
            wader.toughness shouldBe 2
        }
        assertEquals(null, state.obj(card(dagger))?.attachedTo)
        alice.activates(dagger)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Green))
        expect {
            alice.pool.size shouldBe 3
            alice.pool.count { it.color == Color.Green } shouldBe 3
        }
    }

    // CR 608.2d: declining keeps it an Equipment, still attached
    @Test
    fun daggerStaysWhenAliceDeclines() = scenario {
        alice.battlefield(dagger, wader)
        attach(dagger, wader)
        hits(wader)
        may(false)
        resolveAll()
        assertEquals(0, face(dagger))
        expect {
            bob.life shouldBe 16
            wader.power shouldBe 4
        }
    }

    // ---- Grave Tracker (Deadeye Tracker), Hollowmaw Stalker (Lurking Chupacabra), Tidegrown Walker (Wildgrowth Walker)

    // CR 115.1, 400.7: two of Bob's graveyard cards exiled, Carol's left; CR 701.44a: a nonland revealed, a +1/+1 counter, the card kept on
    // top; CR 603.2, 701.44: each "explores" trigger: the -2/-2 on the creature of the opponent Alice targets (Carol's, not Bob's), and the
    // Walker's counter and 3 life
    @Test
    fun trackerExploresAndBothExploreTriggersResolve() = scenario(players = 3) {
        alice.battlefield(tracker, stalker, walker, "Swamp", "Swamp")
        alice.library(wader, "Forest")
        bob.graveyard("Island", "Mountain")
        bob.battlefield(turtle)
        carol.graveyard("Plains")
        carol.battlefield(skulker)
        alice.activates(tracker, targets = listOf("Island", "Mountain"))
        playOut(skulker, may = false)
        expect {
            bob.exile has "Island"
            bob.exile has "Mountain"
            carol.graveyard has "Plains"
            tracker.counters(p1p1) shouldBe 1
            tracker.power shouldBe 2
            alice.library has wader
            carol.graveyard has skulker
            turtle.zone shouldBe Zone.Battlefield
            turtle.toughness shouldBe 4
            walker.counters(p1p1) shouldBe 1
            alice.life shouldBe 23
        }
    }

    // CR 115.1, 601.2c: "two target cards from an opponent's graveyard" are both in one opponent's graveyard
    @Test
    fun trackerCantTargetCardsOfTwoOpponentsGraveyards() = scenario(players = 3) {
        alice.battlefield(tracker, "Swamp", "Swamp")
        alice.library(wader)
        bob.graveyard("Island")
        carol.graveyard("Plains")
        assertFails { alice.activates(tracker, targets = listOf("Island", "Plains")) }
    }
}
