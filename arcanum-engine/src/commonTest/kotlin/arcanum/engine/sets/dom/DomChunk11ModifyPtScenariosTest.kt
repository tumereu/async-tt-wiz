package arcanum.engine.sets.dom

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test

/**
 * The DOM cards of chunk 11 that give the engine something new, played: the invented names carry the oracle text of Arvad the Cursed,
 * Benalish Honor Guard, Benalish Marshal, Multani, Yavimaya's Avatar, Rat Colony and Tempest Djinn (the chunk's other lords and
 * conditional bonuses play exactly as earlier sets' scenarios).
 */
class DomChunk11ModifyPtScenariosTest {
    private val arvad = Cards.invent("Arvad the Hallowed", "{3}{W}{B}", "Legendary Creature — Vampire Knight", """
        Deathtouch, lifelink
        Other legendary creatures you control get +2/+2.
    """.trimIndent(), "3/3")
    private val honorGuard = Cards.invent("Benalish Crown Guard", "{1}{W}", "Creature — Human Knight",
        "This creature gets +1/+0 for each legendary creature you control.", "2/2")
    private val marshal = Cards.invent("Benalish Banner Knight", "{W}{W}{W}", "Creature — Human Knight", "Other creatures you control get +1/+1.", "3/3")
    private val multani = Cards.invent("Ulvanni, Grove Avatar", "{4}{G}{G}", "Legendary Creature — Elemental Avatar", """
        Reach, trample
        Ulvanni gets +1/+1 for each land you control and each land card in your graveyard.
        {1}{G}, Return two lands you control to their owner's hand: Return this card from your graveyard to your hand.
    """.trimIndent(), "0/0")
    private val rats = Cards.invent("Rat Warren", "{1}{B}", "Creature — Rat", """
        This creature gets +1/+0 for each other Rat you control.
        A deck can have any number of cards named Rat Warren.
    """.trimIndent(), "2/1")
    private val djinn = Cards.invent("Tempest Sky Djinn", "{U}{U}{U}", "Creature — Djinn", """
        Flying
        This creature gets +1/+0 for each basic Island you control.
    """.trimIndent(), "0/4")

    private val chieftain = Cards.invent("Hollowmere Chieftain", "{2}{B}", "Legendary Creature — Human Noble", "", "2/2")
    private val sewerRat = Cards.invent("Gutter Rat Scout", "{B}", "Creature — Rat", "", "1/1")
    private val squire = Cards.invent("Lowland Squire", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val tidePool = Cards.invent("Brackish Tidepool", null, "Land — Island Swamp", "({T}: Add {U} or {B}.)")

    // CR 613.4c, 604.3: Arvad pumps the other legendary creature, not itself or a nonlegendary one; the Guard counts both legends
    @Test
    fun arvadPumpsOtherLegendsAndTheGuardCountsThem() = scenario {
        alice.battlefield(arvad, chieftain, honorGuard)
        bob.battlefield(squire)
        expect {
            arvad.power shouldBe 3
            arvad.toughness shouldBe 3
            chieftain.power shouldBe 4
            chieftain.toughness shouldBe 4
            honorGuard.power shouldBe 4
            honorGuard.toughness shouldBe 2
        }
    }

    // CR 613.4c, 109.4: only the creatures its controller controls get +1/+1, not either opponent's (3 players), and not itself
    @Test
    fun marshalPumpsYourOtherCreaturesOnly() = scenario(players = 3) {
        alice.battlefield(marshal, squire)
        bob.battlefield(sewerRat)
        carol.battlefield(chieftain)
        expect {
            marshal.power shouldBe 3
            squire.power shouldBe 3
            squire.toughness shouldBe 3
            sewerRat.power shouldBe 1
            chieftain.power shouldBe 2
        }
    }

    // CR 604.3, 109.4: each Rat Warren counts the other Rats its controller controls, so two Warrens and a Rat make each 4/1;
    // an opponent's Rat doesn't count
    @Test
    fun ratWarrensCountTheOtherRatsYouControl() = scenario(players = 3) {
        alice.battlefield(rats, rats, sewerRat)
        bob.battlefield(sewerRat)
        expect {
            card(rats, 0).power shouldBe 4
            card(rats, 1).power shouldBe 4
            card(rats, 1).toughness shouldBe 1
        }
    }

    // CR 604.3, 205.3i, 205.4a: a nonbasic land with the Island type isn't a basic Island, so only the two basic Islands count
    @Test
    fun djinnSkipsANonbasicIsland() = scenario {
        alice.battlefield(djinn, "Island", "Island", tidePool)
        expect {
            djinn.power shouldBe 2
            djinn.toughness shouldBe 4
        }
    }

    // CR 604.3: the lands you control and the land cards in your graveyard, none of an opponent's
    @Test
    fun ulvanniCountsYourLandsAndYourLandCards() = scenario(players = 3) {
        alice.battlefield(multani, "Forest", "Forest", "Plains")
        alice.graveyard("Swamp", squire)
        bob.battlefield("Forest")
        bob.graveyard("Forest")
        expect {
            multani.power shouldBe 4
            multani.toughness shouldBe 4
        }
    }

    // CR 113.6, 602.2, 118.3: from the graveyard, paying {1}{G} and returning two lands (here the tapped ones) brings it back to hand
    @Test
    fun ulvanniReturnsFromTheGraveyardForTwoLands() = scenario {
        alice.battlefield("Forest", "Forest", "Plains")
        alice.graveyard(multani)
        alice.activates(multani, paying = listOf("Forest", "Forest"), choosing = listOf("Forest", "Forest"))
        resolveAll()
        expect {
            alice.hand has multani
            alice.hand has "Forest"
            multani.zone shouldBe Zone.Hand
            "Plains".zone shouldBe Zone.Battlefield
            state.player(alice.id).hand.size shouldBe 3
        }
    }
}
