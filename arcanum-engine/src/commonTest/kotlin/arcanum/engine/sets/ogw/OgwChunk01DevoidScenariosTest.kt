package arcanum.engine.sets.ogw

import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import arcanum.engine.sets.dft.payYes
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/*
 * OGW chunk 01: devoid cards (CR 702.114) with triggers on casting the spell itself paid with {C} (CR 601.2i, 107.4c), Eldrazi Scion tokens
 * (CR 111.4), the top card of a target opponent's library exiled (CR 701.13a), a library exiled face down (CR 406.3), a rule for whatever
 * creature has more toughness than power (CR 611.2c) and a card's "Otherwise" for both its "may" and its "if" (CR 608.2c).
 */
class OgwChunk01DevoidScenariosTest {
    private val barren = OgwPlain.barren
    private val herald = Cards.invent("Herald of the Hush", "{1}{B}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        When you cast this spell, you may pay {1}{C}. If you do, target opponent sacrifices a creature.
        Flying
        This creature can't block.
    """, "2/1")
    private val colossus = Cards.invent("Brooding Colossus", "{6}{G}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        When this creature enters, create two 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}."
        {1}{C}: Regenerate this creature.
    """, "5/4")
    private val trespasser = Cards.invent("Planar Trespasser", "{1}{U}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        Flash
        Flying
        {1}{C}: Target opponent exiles the top card of their library. If it's a land card, you may return this creature to its owner's hand.
    """, "2/1")
    private val desecrator = Cards.invent("Dread Desecrator", "{6}{B}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        {3}{C}, Exile a creature card from your graveyard: Target opponent loses life equal to the exiled card's power.
    """, "6/8")
    private val paralyzer = Cards.invent("Paralyzer Eldrazi", "{1}{R}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {2}{C}: Each creature with toughness greater than its power can't block this turn.
    """, "2/1")
    private val reverser = Cards.invent("Reverser of Verity", "{2}{B}{B}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        Flying
        When this creature enters, exile all cards from your library face down, then shuffle all cards from your graveyard into your library.
    """, "6/6")
    private val waste = Cards.invent("Waste in Their Path", "{1}{G}", "Sorcery", """
        Devoid (This card has no color.)
        Search your library for a basic land card and reveal it. You may put that card onto the battlefield tapped if you control a land named Barrenfield. Otherwise, put that card into your hand. Then shuffle.
    """)
    private val reaper = Cards.invent("Mind Reaper Drone", "{3}{U}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Flying
        Whenever you cast a colorless spell, target opponent exiles the top card of their library.
    """, "2/4")
    private val deliverer = Cards.invent("Foul Deliverer", "{2}{G}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        Flash
        When you cast this spell, you may pay {C}. If you do, create a 1/1 colorless Eldrazi Scion creature token for each nontoken creature that died under your control this turn. Those tokens have "Sacrifice this token: Add {C}."
    """, "3/3")
    private val dreams = Cards.invent("Dreams of Cruelty", "{1}{B}", "Enchantment — Aura", """
        Devoid (This card has no color.)
        Enchant creature
        Enchanted creature can't block.
        Whenever enchanted creature deals damage, its controller loses that much life.
    """)
    private val coercer = Cards.invent("Eldrazi Coercer", "{2}{R}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        When you cast this spell, you may pay {1}{C}. If you do, gain control of target creature until end of turn, untap that creature, and it gains haste until end of turn.
        Haste
    """, "3/1")
    private val assailant = Cards.invent("Eldrazi Assailant", "{2}{R}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        This creature has haste as long as you control another colorless creature.
    """, "2/3")
    private val skinner = Cards.invent("Skinner Drone", "{1}{B}{R}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        First strike
        Whenever another colorless creature you control enters, target opponent loses 1 life.
    """, "3/1")
    private val dazzling = Cards.invent("Dazzling Drone", "{1}{U}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {C}, {T}: Tap target creature.
    """, "1/3")
    private val sweep = Cards.invent("Wastemarch Doom", "{2}{B}{B}", "Sorcery", "Destroy all creatures.")
    private val shell = Cards.invent("Wastemarch Shell", "{W}", "Instant", "Target creature gets +0/+2 until end of turn.")

    private fun Scenario.cantBlock(name: String) = view()[preferred(name, inPlay)]!!.mechanics.any { it.mechanic is Mechanic.CantBlock }

    // ---- Devoid (CR 702.114a, 604.3): colourless on the Stack and on the battlefield

    // CR 702.114a, 105.2c: a devoid spell is colourless whatever its mana cost; a blue spell isn't. CR 701.13a: the player targeted exiles theirs
    @Test
    fun devoidSpellTriggersColorlessSpellTrigger() = scenario(players = 3) {
        alice.battlefield(reaper, "Island", "Island", "Island", "Island")
        alice.hand(Plain.turtle, dazzling)
        bob.library(Plain.idol, Plain.bear)
        carol.library(Plain.ogre, Plain.elf)
        alice.casts(Plain.turtle)
        expect { stack.names shouldBe listOf(Plain.turtle) }
        resolveAll()
        alice.casts(dazzling, target = "carol")
        expect { stack.size shouldBe 2 }
        resolveAll()
        expect {
            carol.exile.names shouldBe listOf(Plain.ogre)
            carol.library.names shouldBe listOf(Plain.elf)
            bob.exile.isEmpty()
            dazzling.zone shouldBe Zone.Battlefield
        }
    }

    // CR 702.114a, 603.6a: a devoid creature entering is a colourless creature, a blue one isn't
    @Test
    fun devoidCreatureEnteringIsColorless() = scenario(players = 3) {
        alice.battlefield(skinner, "Island", "Island", "Island", "Island")
        alice.hand(Plain.turtle, dazzling)
        alice.casts(Plain.turtle)
        resolveAll()
        expect { carol.life shouldBe 20 }
        alice.casts(dazzling)
        playOut("carol")
        expect {
            carol.life shouldBe 19
            bob.life shouldBe 20
        }
    }

    // CR 604.1, 105.2c: another colourless creature its controller controls: not itself, a green one, or an opponent's
    @Test
    fun hasteWithAnotherColorlessCreature() = scenario {
        alice.battlefield(assailant, Plain.bear, "Island", "Island", "Island")
        alice.hand(Plain.golem)
        bob.battlefield(dazzling)
        expect { assailant lacksKeyword Keyword.Haste }
        alice.casts(Plain.golem)
        resolveAll()
        expect { assailant hasKeyword Keyword.Haste }
    }

    // ---- "When you cast this spell, you may pay {…}{C}" (CR 601.2i, 118.12, 107.4c)

    // CR 601.2i, 603.3: the trigger resolves before the spell; CR 118.12: paid as it resolves; CR 701.21a: the opponent chooses the creature
    @Test
    fun castTriggerPaidAsItResolves() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", barren)
        alice.hand(herald)
        bob.battlefield(Plain.elf)
        carol.battlefield(Plain.bear, Plain.giant)
        alice.casts(herald, target = "carol", paying = listOf("Swamp", "Swamp#1"))
        resolveAll()
        assertTrue(decision<Decision.May>().payable)
        expect { stack has herald }
        payYes()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        expect { stack has herald }
        carol.chooses(Plain.bear)
        resolveAll()
        expect {
            carol.graveyard.names shouldBe listOf(Plain.bear)
            carol.battlefield.names shouldBe listOf(Plain.giant)
            bob.battlefield has Plain.elf
            herald.zone shouldBe Zone.Battlefield
            herald.colors shouldBe emptyList()
            barren.tapped shouldBe true
        }
    }

    // CR 107.4c, 118.3: {C} is paid only with colourless mana: two Swamps can't pay {1}{C}
    @Test
    fun coloredManaCantPayTheColorlessSymbol() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(herald)
        bob.battlefield(Plain.bear)
        alice.casts(herald, target = "bob", paying = listOf("Swamp", "Swamp#1"))
        playOut()
        expect {
            bob.battlefield has Plain.bear
            herald.zone shouldBe Zone.Battlefield
        }
    }

    // CR 700.4, 603.10a, 111.1: creature cards that died under your control, one you'd taken from another player too; no token, none of theirs
    @Test
    fun aTokenForEachNontokenCreatureThatDiedUnderYourControl() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", barren, Plain.bear)
        bob.battlefield(Plain.ogre, Plain.elf)
        carol.battlefield(Plain.giant)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(Plain.ogre))
        alice.hand(deliverer, Blb.rabbitCall, sweep)
        alice.castsWithoutCosts(Blb.rabbitCall)
        resolveStack()
        alice.castsWithoutCosts(sweep)
        resolveStack()
        expect { bob.graveyard has Plain.ogre }
        alice.casts(deliverer, paying = listOf("Forest", "Forest#1", "Forest#2"))
        resolveAll()
        payYes()
        assertEquals(2, tokens(OgwPlain.SCION).size)
        expect { deliverer.zone shouldBe Zone.Battlefield }
    }

    // CR 608.2c: the creature taken untaps and gains haste, not the spell that asked; CR 613.1b
    @Test
    fun takenCreatureUntapsAndGainsHaste() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", barren)
        alice.hand(coercer)
        bob.battlefield(Plain.giant, tapped = true)
        alice.casts(coercer, target = Plain.giant, paying = listOf("Mountain", "Mountain#1", "Mountain#2"))
        resolveAll()
        payYes()
        expect {
            Plain.giant.controller shouldBe alice.id
            Plain.giant.tapped shouldBe false
            Plain.giant hasKeyword Keyword.Haste
            coercer.zone shouldBe Zone.Battlefield
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.giant)
        expect { Plain.giant.tapped shouldBe true }
    }

    // ---- Eldrazi Scions (CR 111.4, 107.4c)

    // CR 113.3, 605.3a, 701.19a: "They have" is an ability of each token; their mana pays {1}{C}, and the regeneration keeps the creature
    @Test
    fun scionsPayForTheRegeneration() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(colossus)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        alice.casts(colossus)
        resolveAll()
        assertEquals(2, tokens(OgwPlain.SCION).size)
        alice.activates(colossus)
        assertEquals(0, tokens(OgwPlain.SCION).size)
        resolveAll()
        alice.passes()
        bob.casts(Plain.doom, target = colossus)
        resolveAll()
        expect {
            bob.graveyard has Plain.doom
            colossus.zone shouldBe Zone.Battlefield
            colossus.tapped shouldBe true
        }
    }

    // ---- "Target opponent exiles the top card of their library" (CR 701.13a, 608.2c)

    @Test
    fun anExiledLandLetsTheCreatureReturn() = scenario(players = 3) {
        alice.battlefield(trespasser, barren, "Island")
        bob.library(Plain.bear)
        carol.library("Forest", Plain.elf)
        alice.activates(trespasser, target = "carol")
        playOut(may = true)
        expect {
            carol.exile.names shouldBe listOf("Forest")
            carol.library.names shouldBe listOf(Plain.elf)
            bob.exile.isEmpty()
            alice.hand.names shouldBe listOf(trespasser)
        }
    }

    // CR 608.2c, 608.2d: the exiled card isn't a land: nothing is asked
    @Test
    fun anExiledNonlandDoesNot() = scenario(players = 3) {
        alice.battlefield(trespasser, barren, "Island")
        bob.library("Forest")
        carol.library(Plain.elf, "Forest")
        alice.activates(trespasser, target = "carol")
        playOut(may = true)
        expect {
            carol.exile.names shouldBe listOf(Plain.elf)
            trespasser.zone shouldBe Zone.Battlefield
        }
    }

    // CR 400.7j, 602.2b, 608.2h: the power of the card exiled as the cost
    @Test
    fun lifeLostIsTheExiledCardsPower() = scenario(players = 3) {
        alice.battlefield(desecrator, barren, "Swamp", "Swamp", "Swamp")
        alice.graveyard(Plain.giant, Plain.elf)
        alice.activates(desecrator, target = "carol", choosing = listOf(Plain.giant))
        resolveAll()
        expect {
            carol.life shouldBe 15
            bob.life shouldBe 20
            alice.exile.names shouldBe listOf(Plain.giant)
            alice.graveyard.names shouldBe listOf(Plain.elf)
        }
    }

    // ---- Rules for the turn, zones and the Aura

    // CR 611.2c, 509.1b: it changes a rule, no characteristics, so it goes on applying to whatever creature fits as blockers are declared
    @Test
    fun creaturesWithMoreToughnessThanPowerCantBlock() = scenario(players = 3) {
        alice.battlefield(paralyzer, barren, "Mountain", "Mountain", "Plains", "Plains")
        alice.hand(shell)
        bob.battlefield(Plain.turtle, Plain.bear)
        carol.battlefield(Plain.elf, Plain.wall)
        alice.activates(paralyzer, paying = listOf(barren, "Mountain", "Mountain#1"))
        resolveAll()
        assertEquals(listOf(true, false, false, true, false), listOf(Plain.turtle, Plain.bear, Plain.elf, Plain.wall, paralyzer).map { cantBlock(it) })
        alice.casts(shell, target = Plain.elf)
        resolveAll()
        assertTrue(cantBlock(Plain.elf), "a 1/3 now")
        advanceTo(TurnStep.Upkeep, turn = state.turn.number + 1)
        assertFalse(cantBlock(Plain.turtle), "only that turn")
    }

    // CR 406.3: the library exiled face down is known to nobody; CR 701.24a, 701.24d: the graveyard becomes the library
    @Test
    fun libraryExiledFaceDownAndGraveyardShuffledIn() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(reverser)
        alice.library(Plain.bear, Plain.ogre)
        alice.graveyard(Plain.elf, Plain.idol, Plain.shock)
        bob.graveyard(Plain.giant)
        bob.library(Plain.golem)
        alice.casts(reverser)
        resolveAll()
        expect {
            alice.library.names.map { it!! }.sorted() shouldBe listOf(Plain.elf, Plain.idol, Plain.shock).sorted()
            alice.graveyard.isEmpty()
            alice.exile.size shouldBe 2
            bob.graveyard.names shouldBe listOf(Plain.giant)
            bob.library.names shouldBe listOf(Plain.golem)
        }
        assertEquals(2, state.exile.size)
        state.exile.forEach { id ->
            assertTrue(state.objOrThrow(id).faceDown)
            listOf(alice, bob).forEach { p -> assertFalse(id in Host.visible(state, p.id), "${p.id} doesn't know it") }
        }
    }

    // CR 201.2, 608.2c, 110.5b: with the named land, the found card may go onto the battlefield; declined, it goes to the hand
    @Test
    fun theFoundLandMayEnterWithTheNamedLand() = listOf(true, false).forEach { yes ->
        scenario {
            alice.battlefield(barren, "Forest", "Forest")
            alice.library(Plain.bear, "Island")
            alice.hand(waste)
            alice.casts(waste, paying = listOf("Forest", "Forest#1"))
            playOut("Island", may = yes)
            expect {
                "Island".zone shouldBe (if (yes) Zone.Battlefield else Zone.Hand)
                if (yes) "Island".tapped shouldBe true
                alice.library.names shouldBe listOf(Plain.bear)
                alice.graveyard.names shouldBe listOf(waste)
            }
        }
    }

    // CR 608.2c: without the named land it goes to the hand and nothing is asked, an opponent's named land notwithstanding
    @Test
    fun theFoundLandGoesToTheHandWithoutTheNamedLand() = scenario {
        alice.battlefield("Forest", "Forest")
        bob.battlefield(barren)
        alice.library(Plain.bear, "Island")
        alice.hand(waste)
        alice.casts(waste)
        resolveAll()
        alice.chooses("Island")
        resolveAll()
        assertEquals(null, pending)
        expect {
            alice.hand.names shouldBe listOf("Island")
            alice.library.names shouldBe listOf(Plain.bear)
        }
    }

    // CR 701.23b: she needn't find one: nothing enters, nothing goes to her hand
    @Test
    fun nothingFoundPutsNothingAnywhere() = scenario {
        alice.battlefield(barren, "Forest", "Forest")
        alice.library(Plain.bear, "Island")
        alice.hand(waste)
        alice.casts(waste, paying = listOf("Forest", "Forest#1"))
        playOut(may = true)
        assertEquals(null, pending)
        expect {
            alice.hand.isEmpty()
            alice.library.size shouldBe 2
            alice.battlefield.size shouldBe 3
            alice.graveyard.names shouldBe listOf(waste)
        }
    }

    // CR 603.2c, 510.2, 120.3: what it deals to two blockers at once is one trigger with the total; the creature's controller loses the life
    @Test
    fun enchantedCreaturesDamageCostsItsController() = scenario(players = 3) {
        alice.battlefield(dreams)
        bob.battlefield(Plain.giant)
        carol.battlefield(Plain.bear, Plain.golem)
        attach(dreams, to = Plain.giant)
        turn(number = 2, active = bob)
        assertTrue(cantBlock(Plain.giant))
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.giant, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(Plain.bear to Plain.giant, Plain.golem to Plain.giant)
        advanceTo(TurnStep.CombatDamage)
        if (pending is Decision.Divide) divideAsSuggested()
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect {
            bob.life shouldBe 15
            alice.life shouldBe 20
            carol.life shouldBe 20
        }
    }
}
