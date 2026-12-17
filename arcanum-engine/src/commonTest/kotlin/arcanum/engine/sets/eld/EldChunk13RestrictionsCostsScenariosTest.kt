package arcanum.engine.sets.eld

import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.CastWay
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertTrue

/** ELD chunk 13: a copy trigger for Adventure instants and sorceries only, and a cost reduction while an opponent's graveyard is full. */
class EldChunk13RestrictionsCostsScenariosTest {
    private val clover = Cards.invent("Four-Leaf Charm", "{2}", "Artifact",
        "Whenever you cast an Adventure instant or sorcery spell, copy it. You may choose new targets for the copy.")
    private val gainer = Cards.inventFaces("Adventure",
        face("Hearthside Gnome", "{2}{W}", "Creature — Gnome", "", "2/2", null, null),
        face("Cozy Greeting", "{W}", "Sorcery — Adventure", "You gain 2 life. (Then exile this card. You may cast the creature later from exile.)", null, null, null))
    private val plainSorcery = Cards.invent("Plain Welcome", "{W}", "Sorcery", "You gain 2 life.")
    private val tale = Cards.invent("Down the Rabbit Hole", "{5}{U}{U}", "Instant", """
        This spell costs {3} less to cast if an opponent has seven or more cards in their graveyard.
        Draw four cards.
    """)

    // CR 716.2a, 707.10: the Adventure sorcery is copied; the copy and the spell each gain 2 life
    @Test
    fun theAdventureSideIsCopied() = scenario {
        alice.battlefield(clover, "Plains", "Plains")
        alice.hand(gainer)
        alice.casts(gainer, way = CastWay(face = 1))
        resolveAll()
        expect { alice.life shouldBe 24 }
    }

    // CR 716.2a: an ordinary sorcery is not an Adventure, so it isn't copied (the audit's misreading copied any sorcery)
    @Test
    fun anOrdinarySorceryIsNotCopied() = scenario {
        alice.battlefield(clover, "Plains", "Plains")
        alice.hand(plainSorcery)
        alice.casts(plainSorcery)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 716.2a: the creature side of the card is a creature spell, not an instant or sorcery
    @Test
    fun theCreatureSideIsNotCopied() = scenario {
        alice.battlefield(clover, "Plains", "Plains", "Plains", "Plains")
        alice.hand(gainer)
        alice.casts(gainer)
        resolveAll()
        expect { alice.battlefield has gainer }
    }

    // CR 601.2f: any one opponent's seven cards are enough, in three players too
    @Test
    fun oneOpponentsGraveyardReducesTheCost() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(tale)
        bob.graveyard(*Array(7) { "Island" })
        alice.library(*Array(5) { "Forest" })
        alice.casts(tale)
        resolveAll()
        expect { alice.graveyard has tale; alice.hand.names.size shouldBe 4 }
    }

    // CR 601.2f: your own graveyard doesn't count, nor do six cards
    @Test
    fun sixCardsOrYourOwnDoNotReduceTheCost() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(tale)
        alice.graveyard(*Array(7) { "Island" })
        bob.graveyard(*Array(6) { "Island" })
        carol.graveyard(*Array(3) { "Island" })
        alice.casts(tale)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }
}
