package arcanum.engine.sets.ala

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ALA chunk 08 in play: the invented names carry the oracle text of Call to Heel, Carrion Thrash, Necrogenesis, Protomatter Powder, Relic of
 * Progenitus, Sanctum Gargoyle, Shadowfeed and Sharuum the Hegemon.
 */
class AlaChunk08MoveScenariosTest {
    private val whistled = Cards.invent("Whistled Back", "{1}{U}", "Instant", "Return target creature to its owner's hand. Its controller draws a card.")
    private val thrasher = Cards.invent("Offal Thrasher", "{2}{B}{R}{G}", "Creature — Lizard Warrior",
        "When this creature dies, you may pay {2}. If you do, return another target creature card from your graveyard to your hand.", "4/4")
    private val genesis = Cards.invent("Rotbloom Genesis", "{B}{G}", "Enchantment",
        "{2}: Exile target creature card from a graveyard. Create a 1/1 green Saproling creature token.")
    private val dust = Cards.invent("Primal Ether Dust", "{2}{U}", "Artifact",
        "{4}{W}, {T}, Sacrifice this artifact: Return target artifact card from your graveyard to the battlefield.")
    private val reliquary = Cards.invent("Reliquary of the First Line", "{1}", "Artifact", """
        {T}: Target player exiles a card from their graveyard.
        {1}, Exile this artifact: Exile all graveyards. Draw a card.
    """)
    private val gargoyle = Cards.invent("Chapelroof Gargoyle", "{3}{W}", "Artifact Creature — Gargoyle", """
        Flying
        When this creature enters, you may return target artifact card from your graveyard to your hand.
    """, "2/3")
    private val meal = Cards.invent("Umbral Meal", "{B}", "Instant", "Exile target card from a graveyard. You gain 3 life.")
    private val nefret = Cards.invent("Nefret the Archivist", "{3}{W}{U}{B}", "Legendary Artifact Creature — Sphinx", """
        Flying
        When Nefret enters, you may return target artifact card from your graveyard to the battlefield.
    """, "5/5")

    private val bear = Cards.invent("Ala08 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Ala08 Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val giant = Cards.invent("Ala08 Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val trinket = Cards.invent("Ala08 Trinket", "{1}", "Artifact", "")
    private val bauble = Cards.invent("Ala08 Bauble", "{1}", "Artifact", "")
    private val hex = Cards.invent("Ala08 Hex", "{B}", "Instant", "Destroy target creature.")
    private val wrath = Cards.invent("Ala08 Wrath", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")

    private fun lands(name: String, count: Int) = Array(count) { name }

    private fun Scenario.canActivate(name: String) = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Whistled Back (Call to Heel)

    // CR 400.3, 608.2h: Bob's Ogre under Carol's control goes to Bob's hand, and Carol, its last controller, draws
    @Test
    fun theLastControllerDrawsForTheReturnedCreature() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(whistled)
        bob.battlefield(ogre)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(ogre), duration = Duration.Indefinitely)
        alice.library("Plains")
        bob.library("Swamp")
        carol.library("Forest")
        alice.casts(whistled, target = ogre)
        resolveAll()
        expect {
            alice.hand.isEmpty()
            bob.hand.names shouldBe listOf(ogre)
            carol.hand.names shouldBe listOf("Forest")
        }
    }

    // ---- Offal Thrasher (Carrion Thrash)

    // CR 118.12, 603.5: the payment is asked as the ability resolves, and may be declined
    @Test
    fun payingForTheReturnIsOptional() {
        for (pays in listOf(true, false)) scenario {
            alice.battlefield("Forest", "Forest", thrasher)
            alice.hand(hex)
            alice.graveyard(bear)
            alice.castsWithoutCosts(hex, target = thrasher)
            resolveAll()
            assertTrue(decision<Decision.May>().payable)
            playOut(may = pays)
            assertNull(pending)
            expect {
                alice.hand.names shouldBe if (pays) listOf(bear) else emptyList()
                alice.graveyard has thrasher
                listOf(card("Forest", 0), card("Forest", 1)).map { it.tapped } shouldBe listOf(pays, pays)
            }
        }
    }

    // CR 603.3d, 603.10a: never itself nor another player's card: with no other creature card of yours there is no ability; one that died with it can return
    @Test
    fun theThrasherReturnsAnotherCreatureCardOfYours() {
        scenario {
            alice.battlefield("Forest", "Forest", thrasher)
            alice.hand(hex)
            bob.graveyard(ogre)
            alice.castsWithoutCosts(hex, target = thrasher)
            resolveAll()
            assertNull(pending)
            expect {
                stack.isEmpty()
                alice.graveyard has thrasher
            }
        }
        scenario {
            alice.battlefield("Forest", "Forest", thrasher, bear)
            alice.hand(wrath)
            alice.castsWithoutCosts(wrath)
            playOut()
            expect { alice.hand.names shouldBe listOf(bear) }
        }
    }

    // ---- Rotbloom Genesis (Necrogenesis)

    // CR 608.2b: a creature card of any graveyard; activated again for the same card, the second ability has no target left and makes no token
    @Test
    fun theGenesisFeedsOnAnyGraveyardOncePerCard() = scenario(players = 3) {
        alice.battlefield(genesis, *lands("Swamp", 4))
        carol.graveyard(giant, trinket)
        alice.activates(genesis, target = giant)
        alice.activates(genesis, target = giant)
        playOut()
        assertEquals(1, tokens("Saproling Token").size)
        expect {
            stack.isEmpty()
            carol.exile.names shouldBe listOf(giant)
            carol.graveyard.names shouldBe listOf(trinket)
            alice.battlefield has "Saproling Token"
        }
    }

    // ---- Primal Ether Dust (Protomatter Powder)

    // CR 601.2c, 602.2b: the target is chosen before the Dust is sacrificed, so never the Dust itself; only an artifact card of yours
    @Test
    fun theDustReturnsAnotherArtifact() {
        for (found in listOf(true, false)) scenario {
            alice.battlefield(dust, *lands("Plains", 5))
            alice.graveyard(bear)
            if (found) alice.graveyard(trinket)
            bob.graveyard(bauble)
            assertEquals(found, canActivate(dust))
            if (!found) return@scenario
            alice.activates(dust, target = trinket)
            playOut()
            expect {
                alice.battlefield has trinket
                alice.graveyard.names.toSet() shouldBe setOf(bear, dust)
            }
        }
    }

    // ---- Reliquary of the First Line (Relic of Progenitus)

    // CR 608.2d, 406.2: the target player chooses the card; then every graveyard goes, the Reliquary exiled as the cost
    @Test
    fun theReliquaryEmptiesGraveyards() = scenario(players = 3) {
        alice.battlefield(reliquary, "Island")
        alice.graveyard(bear)
        alice.library("Plains")
        bob.graveyard(hex)
        carol.graveyard(ogre, giant, trinket)
        alice.activates(reliquary, target = "carol")
        resolveAll()
        decision<Decision.ChooseObjects>().let {
            assertEquals(carol.id, it.player)
            assertEquals(setOf(ogre, giant, trinket), it.options.map { id -> nameOf(state.objOrThrow(id)) }.toSet())
        }
        carol.chooses(giant)
        resolveAll()
        expect {
            carol.exile.names shouldBe listOf(giant)
            carol.graveyard.size shouldBe 2
        }
        alice.activates(reliquary, ability = 1)
        expect { alice.exile.names shouldBe listOf(reliquary) }
        resolveAll()
        expect {
            players.forEach { it.graveyard.isEmpty() }
            alice.exile.names.toSet() shouldBe setOf(reliquary, bear)
            bob.exile.names shouldBe listOf(hex)
            carol.exile.names.toSet() shouldBe setOf(ogre, giant, trinket)
            alice.hand.names shouldBe listOf("Plains")
        }
    }

    // CR 609.3: an empty graveyard has nothing to exile
    @Test
    fun theReliquaryFindsAnEmptyGraveyard() = scenario {
        alice.battlefield(reliquary)
        alice.graveyard(bear)
        alice.activates(reliquary, target = "bob")
        resolveAll()
        assertNull(pending)
        expect {
            stack.isEmpty()
            alice.graveyard has bear
        }
    }

    // ---- Chapelroof Gargoyle (Sanctum Gargoyle)

    // CR 603.5
    @Test
    fun theGargoyleMayReturnAnArtifactCard() {
        for (yes in listOf(true, false)) scenario {
            alice.hand(gargoyle)
            alice.graveyard(trinket, bear)
            bob.graveyard(bauble)
            alice.castsWithoutCosts(gargoyle)
            resolveAll()
            may(yes)
            resolveAll()
            expect {
                alice.hand.names shouldBe if (yes) listOf(trinket) else emptyList()
                alice.graveyard.names.toSet() shouldBe if (yes) setOf(bear) else setOf(trinket, bear)
            }
        }
    }

    // ---- Umbral Meal (Shadowfeed)

    // CR 608.2b: the card gone before it resolves, the whole spell does nothing: no life either
    @Test
    fun aStolenMealGivesNoLife() = scenario {
        alice.battlefield("Swamp")
        alice.hand(meal)
        alice.graveyard(bear)
        bob.battlefield("Swamp")
        bob.hand(meal)
        alice.casts(meal, target = bear)
        alice.passes()
        bob.casts(meal, target = bear)
        resolveAll()
        expect {
            alice.exile.names shouldBe listOf(bear)
            listOf(alice.life, bob.life) shouldBe listOf(20, 23)
        }
    }

    // ---- Nefret the Archivist (Sharuum the Hegemon)

    // CR 603.6a: the artifact creature it returns has an enters ability of its own
    @Test
    fun nefretReturnsAGargoyleThatReturnsATrinket() = scenario {
        alice.hand(nefret)
        alice.graveyard(trinket, gargoyle, bear)
        alice.castsWithoutCosts(nefret)
        playOut(gargoyle, trinket)
        assertNull(pending)
        expect {
            alice.battlefield has gargoyle
            gargoyle.zone shouldBe Zone.Battlefield
            alice.hand.names shouldBe listOf(trinket)
            alice.graveyard.names shouldBe listOf(bear)
        }
    }
}
