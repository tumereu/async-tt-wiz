package arcanum.engine.sets.emn

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.eoe.EoeSet
import arcanum.engine.sets.fra.prepared
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.mh2.Mh2Set
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * emn chunk 01: a card is a Magic card, never a token or a copy of a card (CR 108.2, 108.2b, 109.1), and a description naming a hand, library,
 * graveyard or exile means cards there (CR 109.2a). A token that left the battlefield is in its new zone until state-based actions are next checked
 * (CR 111.7), so the rest of the same resolution neither counts nor offers it there, and it moves nowhere else (CR 111.8).
 */
class EmnTokensAreNotCardsScenariosTest {
    private val token = "Soldier Token"
    private val muster = Cards.invent("Fogfen Muster", "{W}", "Instant", "Create a 1/1 white Soldier creature token.")
    private val toll = Cards.invent("Fogfen Toll", "{2}{B}", "Sorcery", """
        Each player sacrifices a creature of their choice.
        Each opponent loses X life, where X is the number of creature cards in your graveyard.
    """)
    private val exchange = Cards.invent("Fogfen Exchange", "{4}{B}", "Sorcery",
        "Sacrifice any number of artifacts, enchantments, and/or tokens. Return that many creature cards from your graveyard to the battlefield.")
    private val blink = Cards.invent("Fogfen Blink", "{1}{W}", "Instant",
        "Exile target creature you control, then return it to the battlefield under its owner's control.")
    private val rebuff = Cards.invent("Fogfen Rebuff", "{1}{U}{B}", "Instant", "Return target permanent to its owner's hand. Then that player discards a card.")
    private val banishment = Cards.invent("Fogfen Banishment", "{3}{U}", "Instant", """
        Target nonland permanent's owner puts it on their choice of the top or bottom of their library. Surveil 1.
        Draw a card.
    """)
    private val undertow = Cards.invent("Fogfen Undertow", "{U}", "Instant",
        "Put target creature you control on top of its owner's library. You may mill two cards.")
    private val ebb = Cards.invent("Fogfen Ebb", "{2}{U}{U}", "Sorcery", "Each player chooses a nonland permanent they control. Return all nonland " +
        "permanents not chosen this way to their owners' hands. Then you draw a card for each opponent who has more cards in their hand than you.")
    private val scholar = "Fogfen Scholar"
    private val scholarCard = Cards.inventFaces("Prepare",
        face(scholar, "{U}", "Creature — Human Wizard",
            "This creature enters prepared. (While it's prepared, you may cast a copy of its spell. Doing so unprepares it.)", "1/1", null, null),
        face("Fogfen Lesson", "{1}{U}", "Sorcery", "Draw a card.", null, null, null),
    )

    private val drake = Cards.invent("Fogfen Drake", "{U}{U}{R}{R}", "Creature — Drake", """
        Flying
        Fogfen Drake's power is equal to the total number of instant and sorcery cards you own in exile and in your graveyard.
    """, "*/4")

    /** Alice makes a Soldier token with [muster] from her hand, paid with a Plains. */
    private fun Scenario.aliceMusters() {
        alice.casts(muster, paying = listOf("Plains"))
        resolveAll()
        expect { alice.battlefield has token }
    }

    /** The objects the open choice offers. */
    private fun Scenario.offered(): Set<ObjectId> = decision<Decision.ChooseObjects>().options.toSet()

    // ---- Graveyard

    // CR 109.2a: X counts the Bear, a creature card, and not the token sacrificed a moment ago
    @Test
    fun aTokenThatJustDiedIsNoCardInTheGraveyard() = scenario {
        alice.battlefield("Plains", "Swamp", "Swamp", "Swamp")
        alice.hand(muster, toll)
        alice.graveyard(bear)
        aliceMusters()
        alice.casts(toll)
        playOut(token)
        expect {
            alice.battlefield lacks token
            bob.life shouldBe 19
        }
    }

    // CR 109.2a: the sacrificed token isn't among the creature cards that can return
    @Test
    fun aSacrificedTokenIsNotOfferedAmongGraveyardCards() = scenario {
        alice.battlefield("Plains", *Array(5) { "Swamp" })
        alice.hand(muster, exchange)
        alice.graveyard(bear, ogre)
        aliceMusters()
        alice.casts(exchange)
        resolveAll()
        alice.chooses(token)
        assertEquals(setOf(card(bear), card(ogre)), offered())
        alice.chooses(ogre)
        resolveAll()
        expect {
            alice.battlefield has ogre
            alice.battlefield lacks token
            bear.zone shouldBe Zone.Graveyard
        }
    }

    // CR 109.2a: "a creature card put into a graveyard this way" is one of the two cards destroyed, not the token destroyed with them
    @Test
    fun aDestroyedTokenIsNoCardPutIntoAGraveyardThisWay() = scenario {
        alice.battlefield("Plains", *Array(7) { "Swamp" })
        alice.hand(muster, EoeSet.nullPointRequiem)
        bob.battlefield(bear, giant)
        aliceMusters()
        alice.casts(EoeSet.nullPointRequiem, x = 6)
        resolveAll()
        assertEquals(setOf(card(bear), card(giant)), offered())
        alice.chooses(giant)
        resolveAll()
        expect {
            giant.zone shouldBe Zone.Battlefield
            giant.controller shouldBe alice.id
            alice.battlefield lacks token
        }
    }

    // ---- Exile

    // CR 111.8: a token that left the battlefield doesn't come back; it ceases to exist in exile
    @Test
    fun anExiledTokenDoesNotReturn() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(muster, blink)
        aliceMusters()
        alice.casts(blink, target = token)
        resolveAll()
        expect { alice.battlefield lacks token }
        assertTrue(state.objects.values.none { it.token })
    }

    // CR 108.2, 109.1, 723.3c: the copy of its prepare spell, a sorcery, that a prepared creature keeps in exile isn't a sorcery card Alice owns
    // there: the Drake counts the instant in her graveyard alone
    @Test
    fun aPreparedCreaturesCopyIsNoCardInExile() = scenario {
        alice.battlefield(drake, "Island")
        alice.hand(scholarCard)
        alice.graveyard(shock)
        alice.casts(scholar)
        resolveAll()
        assertTrue(prepared(scholar))
        assertEquals(1, state.exile.size)
        expect { drake.power shouldBe 1 }
    }

    // ---- Hand

    // CR 701.9a: the token returned to Alice's hand isn't a card she can discard
    @Test
    fun aTokenReturnedToHandCannotBeDiscarded() = scenario {
        alice.battlefield("Plains", "Island", "Swamp", "Swamp")
        alice.hand(muster, rebuff, bear, ogre)
        aliceMusters()
        alice.casts(rebuff, target = token)
        resolveAll()
        assertEquals(setOf(card(bear), card(ogre)), offered())
        alice.chooses(bear)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(ogre)
            alice.graveyard has bear
        }
    }

    // CR 109.2a: Bob's returned token isn't a card in his hand, so only Carol has more cards there than Alice
    @Test
    fun aTokenReturnedToHandIsNotCountedThere() = scenario(players = 3) {
        alice.battlefield(*Array(4) { "Island" })
        alice.hand(ebb, giant)
        alice.library(giant, giant, giant)
        bob.battlefield("Plains", ogre)
        bob.hand(muster, bear)
        carol.hand(bear, bear)
        alice.passes()
        bob.casts(muster)
        resolveAll()
        expect { bob.battlefield has token }
        alice.casts(ebb)
        playOut(ogre)
        expect {
            bob.battlefield lacks token
            bob.battlefield has ogre
            alice.hand.size shouldBe 2
        }
    }

    // ---- Library

    // CR 701.25a, 121.1: under Alice's token on top of her library, the top card is the Ogre: she surveils it, then draws the Bear
    @Test
    fun aTokenOnTopOfTheLibraryIsNeitherSurveilledNorDrawn() = scenario {
        alice.battlefield("Plains", *Array(4) { "Island" })
        alice.hand(muster, banishment)
        alice.library(ogre, bear, giant)
        aliceMusters()
        alice.casts(banishment, target = token)
        resolveAll()
        option("top")
        assertEquals(setOf(card(ogre)), offered())
        alice.chooses(ogre)
        resolveAll()
        expect {
            alice.graveyard has ogre
            alice.hand.names shouldBe listOf(bear)
            alice.library.names shouldBe listOf(giant)
        }
    }

    // CR 109.2a, 701.17b: under Alice's token her library holds one card, so she can't choose to mill two
    @Test
    fun aTokenOnTopOfTheLibraryIsNoCardToMill() = scenario {
        alice.battlefield("Plains", "Island")
        alice.hand(muster, undertow)
        alice.library(bear)
        aliceMusters()
        alice.casts(undertow, target = token)
        resolveAll()
        assertNull(pending)
        expect {
            alice.battlefield lacks token
            alice.library.names shouldBe listOf(bear)
        }
    }

    // CR 109.2a, 701.24a: Alice shuffles in two permanents, the token on top of the shuffled library, and reveals two cards: the Bear and the Ogre
    @Test
    fun aTokenShuffledIntoTheLibraryIsNotRevealed() = scenario {
        alice.battlefield("Plains")
        alice.hand(muster, Mh2Set.glanceAtTomorrow)
        alice.library(bear, ogre, giant)
        aliceMusters()
        val order = listOf(token, bear, ogre, giant, "Plains").map { state.objOrThrow(card(it)).card }
        random({ kind -> Answer.RandomObjects((kind as RandomKind.Objects).among.sortedBy { order.indexOf((it as ObjectId.Card).card) }) })
        alice.castsWithoutCosts(Mh2Set.glanceAtTomorrow)
        resolve()
        playOut()
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(bear, ogre)
            alice.library.names.toSet() shouldBe setOf(giant, "Plains")
        }
    }
}
