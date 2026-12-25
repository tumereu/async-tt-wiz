package arcanum.engine.sets.dom

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The DOM cards of chunk 14 that give the engine something new, played: the invented names carry the oracle text of Teferi, Hero of
 * Dominaria, Thallid Soothsayer, Urza's Tome, Evra, Halcyon Witness, Adventurous Impulse, Dark Bargain, Precognition Field and
 * Muldrotha, the Gravetide (the other draws, looks and the extra turn play exactly as earlier sets' scenarios).
 */
class DomChunk14DrawLookAndPermissionsScenariosTest {
    private val teferi = Cards.invent("Tovarin, Hero of Ages", "{3}{W}{U}", "Legendary Planeswalker — Teferi", """
        [+1]: Draw a card. At the beginning of the next end step, untap up to two lands.
        [−3]: Put target nonland permanent into its owner's library third from the top.
        [−8]: You get an emblem with "Whenever you draw a card, exile target permanent an opponent controls."
    """.trimIndent(), loyalty = "4")
    private val soothsayer = Cards.invent("Sporecall Seer", "{3}{B}", "Creature — Fungus", "{2}, Sacrifice a creature: Draw a card.", "2/3")
    private val tome = Cards.invent("Tome of the Lost Artificer", "{2}", "Artifact — Book",
        "{3}, {T}: Draw a card. Then discard a card unless you exile a historic card from your graveyard. (Artifacts, legendaries, and Sagas are historic.)")
    private val evra = Cards.invent("Velra, Tranquil Witness", "{4}{W}{W}", "Legendary Creature — Avatar", """
        Lifelink
        {4}: Exchange your life total with Velra's power.
    """.trimIndent(), "4/4")
    private val impulse = Cards.invent("Wildroot Impulse", "{G}", "Sorcery",
        "Look at the top three cards of your library. You may reveal a creature or land card from among them and put it into your hand. Put the rest on the bottom of your library in any order.")
    private val bargain = Cards.invent("Shadowed Wager", "{3}{B}", "Instant",
        "Look at the top three cards of your library. Put two of them into your hand and the other into your graveyard. Shadowed Wager deals 2 damage to you.")
    private val field = Cards.invent("Foresight Lattice", "{3}{U}", "Enchantment", """
        You may look at the top card of your library any time.
        You may cast instant and sorcery spells from the top of your library.
        {3}: Exile the top card of your library.
    """.trimIndent())
    private val muldrotha = Cards.invent("Morvessa, the Gravetide", "{3}{B}{G}{U}", "Legendary Creature — Elemental Avatar",
        "During each of your turns, you may play a land and cast a permanent spell of each permanent type from your graveyard. (If a card has multiple permanent types, choose one as you play it.)",
        "6/6")

    private val bolt = Cards.invent("Dom14 Spark Bolt", "{R}", "Instant", "Dom14 Spark Bolt deals 3 damage to any target.")
    private val bear = Cards.invent("Dom14 Glade Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val relic = Cards.invent("Dom14 Old Relic", "{1}", "Artifact", "")
    private val golem = Cards.invent("Dom14 Clay Golem", "{2}", "Artifact Creature — Golem", "", "2/2")

    // CR 606.3, 603.7a: the +1 sets up a delayed trigger; at the next end step up to two lands untap (any lands, chosen then)
    @Test
    fun teferiDrawsAndUntapsTwoLandsAtTheEndStep() = scenario {
        alice.battlefield(teferi, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Island", "Island", "Plains", tapped = true)
        alice.library(bear, "Island")
        alice.activates(teferi, ability = 0)
        resolveAll()
        expect {
            alice.hand has bear
            teferi.counters(CounterKind.Loyalty) shouldBe 5
        }
        advanceTo(TurnStep.End)
        playOut("Island", "Island")
        expect {
            card("Island", 0).tapped shouldBe false
            card("Island", 1).tapped shouldBe false
            "Plains".tapped shouldBe true
        }
    }

    // CR 401.4: third from the top of its owner's library, two cards above it; audit (unsure) false alarm: position 2 counts from 0
    @Test
    fun teferiPutsAPermanentThirdFromTheTopOfItsOwnersLibrary() = scenario {
        alice.battlefield(teferi, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield(golem)
        bob.library("Forest", "Swamp", "Mountain", "Plains")
        alice.activates(teferi, ability = 1, target = golem)
        resolveAll()
        expect {
            bob.library.names shouldBe listOf("Forest", "Swamp", golem, "Mountain", "Plains")
            teferi.counters(CounterKind.Loyalty) shouldBe 1
        }
    }

    // CR 114.1, 603.2: the emblem triggers on each card drawn; CR 115.1: its target is a permanent an opponent controls
    @Test
    fun teferiEmblemExilesAPermanentWhenItsOwnerDraws() = scenario(players = 3) {
        alice.battlefield(teferi, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield(soothsayer, bear, "Swamp", "Swamp")
        bob.battlefield(golem)
        carol.battlefield(relic)
        alice.library("Island", "Island")
        alice.activates(teferi, ability = 2)
        resolveAll()
        alice.activates(soothsayer, choosing = listOf(bear))
        resolveAll()
        playOut(relic)
        expect {
            alice.hand has "Island"
            carol.exile has relic
            bob.battlefield has golem
        }
    }

    // CR 602.2, 701.21a: the creature sacrificed to pay the cost is another one or this one
    @Test
    fun soothsayerSacrificesAnyCreatureToDraw() = scenario {
        alice.battlefield(soothsayer, bear, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.library("Island", "Plains")
        alice.activates(soothsayer, choosing = listOf(bear))
        resolveAll()
        alice.activates(soothsayer, choosing = listOf(soothsayer))
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.graveyard has soothsayer
            alice.hand.size shouldBe 2
        }
    }

    // CR 608.2c: "unless you exile": exiling a historic card from the graveyard replaces the discard
    @Test
    fun tomeKeepsTheCardWhenAHistoricCardIsExiled() = scenario {
        alice.battlefield(tome, "Island", "Island", "Island")
        alice.graveyard(relic, bear)
        alice.hand(bolt)
        alice.library("Island")
        alice.activates(tome, paying = listOf("Island", "Island", "Island"))
        playOut(relic)
        expect {
            alice.exile has relic
            alice.graveyard has bear
            alice.hand.size shouldBe 2
        }
    }

    // CR 608.2c, 700.6: with no historic card in the graveyard (a creature card isn't one) the card is discarded
    @Test
    fun tomeDiscardsWithoutAHistoricCardInTheGraveyard() = scenario {
        alice.battlefield(tome, "Island", "Island", "Island")
        alice.graveyard(bear)
        alice.hand(bolt)
        alice.library("Island")
        alice.activates(tome, paying = listOf("Island", "Island", "Island"))
        playOut(bolt)
        expect {
            alice.graveyard has bolt
            alice.graveyard has bear
            alice.hand.size shouldBe 1
        }
    }

    // CR 701.12a, 119.5: the life total becomes its power and its power the old life total
    @Test
    fun evraExchangesLifeWithItsPower() = scenario {
        alice.battlefield(evra, "Plains", "Plains", "Plains", "Plains")
        alice.life = 17
        alice.activates(evra, paying = listOf("Plains", "Plains", "Plains", "Plains"))
        resolveAll()
        expect {
            alice.life shouldBe 4
            evra.power shouldBe 17
            evra.toughness shouldBe 4
        }
    }

    // CR 701.20a, 401.4: a creature card into the hand, the other two on the bottom
    @Test
    fun impulseTakesACreatureAndBottomsTheRest() = scenario {
        alice.battlefield("Forest")
        alice.hand(impulse)
        alice.library(bolt, bear, relic, "Swamp")
        alice.casts(impulse)
        playOut(bear)
        expect {
            alice.hand has bear
            alice.library.names.first() shouldBe "Swamp"
            alice.library.names.drop(1).toSet() shouldBe setOf(bolt, relic)
        }
    }

    // CR 701.20a: two cards into the hand, the other into the graveyard; CR 120.3a: 2 damage to its controller
    @Test
    fun bargainKeepsTwoAndBinsOne() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(bargain)
        alice.library(bolt, bear, relic, "Island")
        alice.casts(bargain)
        playOut(bolt, relic)
        expect {
            alice.hand has bolt
            alice.hand has relic
            alice.graveyard has bear
            alice.library.names shouldBe listOf("Island")
            alice.life shouldBe 18
        }
    }

    // CR 601.3, 601.3e: an instant from the top of the library, never a creature; CR 401.5: the top card may be looked at
    @Test
    fun fieldCastsAnInstantFromTheTopButNotACreature() = scenario {
        alice.battlefield(field, "Mountain", "Forest", "Forest", "Forest")
        alice.library(bear, bolt)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(bear) })
        alice.activates(field, paying = listOf("Forest", "Forest", "Forest"))
        resolveAll()
        expect { alice.exile has bear }
        alice.casts(bolt, target = "bob", way = permitted(bolt))
        resolveAll()
        expect { bob.life shouldBe 17 }
    }

    // CR 601.3: a card with two permanent types is cast as one of them; the other type's permission stays for another card
    @Test
    fun muldrothaCastsAnArtifactCreatureAsAnArtifactAndStillCastsACreature() = scenario {
        alice.battlefield(muldrotha, "Forest", "Forest", "Forest", "Forest")
        alice.graveyard(golem, bear, relic)
        val ways = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(golem) && it.way.permission != null }
        val asArtifact = ways.first { (it.way.permission?.ability as? AbilityOrigin.Printed)?.index == 1 }
        perform(asArtifact)
        playOut()
        alice.casts(bear, way = permitted(bear))
        playOut()
        expect {
            alice.battlefield has golem
            alice.battlefield has bear
        }
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(relic) })
        expect { relic.zone shouldBe Zone.Graveyard }
    }
}
