package arcanum.engine.sets.vcube

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** VCUBE chunk 03: copies with more types and abilities, and effects on every player at once. */
class VcubeChunk03SymmetricScenariosTest {
    private val glimmer = Cards.invent("Glimmer of Another", "{1}{U}", "Creature — Illusion", """
        You may have this creature enter as a copy of any creature on the battlefield, except it's an Illusion in addition to its other types and it has "When this creature becomes the target of a spell or ability, sacrifice it."
    """, "0/0")
    private val mimic = Cards.invent("Cog-Skinned Mimic", "{3}{U/P}", "Artifact Creature — Phyrexian Shapeshifter", """
        ({U/P} can be paid with either {U} or 2 life.)
        You may have this creature enter as a copy of any artifact or creature on the battlefield, except it's an artifact in addition to its other types.
    """, "0/0")
    private val unveil = Cards.invent("Unveil the Hoard", "{2}{U}", "Sorcery",
        "Each player may put an artifact, creature, enchantment, or land card from their hand onto the battlefield.")
    private val blinkIn = Cards.invent("Blink Into Being", "{1}{U}", "Instant",
        "You may put a creature card from your hand onto the battlefield. If you do, sacrifice it unless you pay its mana cost reduced by {2}.")
    private val covenant = Cards.invent("Covenant of the Thicket", "{1}{G}", "Enchantment", """
        At the beginning of each player's upkeep, that player chooses target player who controls more creatures than they do and is their opponent. The first player may reveal cards from the top of their library until they reveal a creature card. If the first player does, that player puts that card onto the battlefield and all other cards revealed this way into their graveyard.
    """)
    private val ripple = Cards.invent("Ripple of Stolen Hours", "{2}{W}{W}", "Enchantment", """
        Fading 5 (This enchantment enters with five fade counters on it. At the beginning of your upkeep, remove a fade counter from it. If you can't, sacrifice it.)
        Remove a fade counter from this enchantment: Exile target creature.
        When this enchantment leaves the battlefield, each player returns to the battlefield all cards they own exiled with it.
    """)
    private val scales = Cards.invent("Even the Scales", "{1}{W}", "Sorcery",
        "Each player chooses a number of lands they control equal to the number of lands controlled by the player who controls the fewest, then sacrifices the rest. Players discard cards and sacrifice creatures the same way.")

    private val ox = Cards.invent("Vcube Yoke Ox", "{1}{G}", "Creature — Ox", "", "3/3")
    private val bear = Cards.invent("Vcube Yoke Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cat = Cards.invent("Vcube Yoke Cat", "{G}{G}", "Creature — Cat", "", "2/1")
    private val giant = Cards.invent("Vcube Yoke Giant", "{4}{G}", "Creature — Giant", "", "6/6")
    private val swell = Cards.invent("Vcube Yoke Hydra", "{X}{X}{G}", "Creature — Hydra", "This creature enters with X +1/+1 counters on it.", "1/1")
    private val herald = Cards.invent("Vcube Yoke Herald", "{4}{G}", "Creature — Elf", """
        When this creature enters, you gain 3 life.
        When this creature dies, you gain 5 life.
    """, "1/1")
    private val grove = Cards.invent("Vcube Yoke Grove", null, "Land Creature — Forest Dryad", "", "1/1")
    private val orb = Cards.invent("Vcube Yoke Orb", "{2}", "Artifact", "When this artifact enters, you gain 1 life.")
    private val tally = Cards.invent("Vcube Yoke Tally", "{W}", "Enchantment", "Whenever one or more creatures enter, you gain 1 life.")
    private val mantle = Cards.invent("Vcube Yoke Mantle", "{G}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val growth = Cards.invent("Vcube Yoke Growth", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val unmake = Cards.invent("Vcube Yoke Unweave", "{G}", "Instant", "Destroy target enchantment.")
    private val bolt = Cards.invent("Vcube Yoke Bolt", "{R}", "Instant", "Vcube Yoke Bolt deals 3 damage to target creature.")

    private fun Scenario.stock() = players.forEach { it.library(*Array(8) { "Island" }) }
    private fun Scenario.none() = answer(Answer.Objects(emptyList()))
    private fun Scenario.asked() = decision<Decision.ChooseObjects>()
    private fun Scenario.chooserIs(name: String) = assertEquals(target(name), TargetRef.Player(asked().player))

    // CR 707.9a, 707.9b: the Illusion type and the ability are added to what it copies
    @Test
    fun glimmerIsACopyThatIsSacrificedWhenTargeted() = scenario {
        alice.battlefield("Island", "Island", "Forest")
        bob.battlefield(ox)
        alice.hand(glimmer, growth)
        alice.casts(glimmer)
        playOut(ox)
        expect {
            card(glimmer).power shouldBe 3
            card(glimmer).subtypes shouldBe listOf(Subtype("Ox"), Subtype("Illusion"))
        }
        alice.casts(growth, target = glimmer)
        // the ability is put on the Stack above the spell that targets it (CR 603.3)
        assertEquals(2, state.stack.size)
        playOut()
        expect {
            card(glimmer).zone shouldBe Zone.Graveyard
            card(ox).zone shouldBe Zone.Battlefield
        }
    }

    // CR 614.1c: "you may": as itself it is a 0/0 that dies (CR 704.5f)
    @Test
    fun glimmerCopyingNothingDies() = scenario {
        alice.battlefield("Island", "Island")
        bob.battlefield(ox)
        alice.hand(glimmer)
        alice.casts(glimmer)
        playOut(may = false)
        expect { card(glimmer).zone shouldBe Zone.Graveyard }
    }

    // CR 707.2, 707.3, 707.9a, 707.9b: what the exceptions added is copied by the next copy, which adds its own
    @Test
    fun aCopyOfACopyKeepsWhatWasAdded() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Forest")
        bob.battlefield(ox)
        alice.hand(glimmer, mimic, growth)
        alice.casts(glimmer)
        playOut(ox)
        change(arcanum.engine.change.Changes.move(state, card(ox), Zone.Exile))
        alice.casts(mimic)
        playOut(glimmer)
        expect {
            card(mimic).types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            card(mimic).subtypes shouldBe listOf(Subtype("Ox"), Subtype("Illusion"))
            card(mimic).power shouldBe 3
        }
        alice.casts(growth, target = mimic)
        playOut()
        expect {
            card(mimic).zone shouldBe Zone.Graveyard
            card(glimmer).zone shouldBe Zone.Battlefield
        }
    }

    // CR 707.9b: artifact is added; a copied artifact that isn't a creature leaves it no creature, and its enters ability triggers (CR 603.6a)
    @Test
    fun mimicOfAnArtifactIsNoCreature() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        bob.battlefield(orb, ox)
        alice.hand(mimic)
        alice.casts(mimic)
        playOut(orb)
        expect {
            card(mimic).types shouldBe listOf(CardType.Artifact)
            alice.life shouldBe 21
        }
    }

    // CR 101.4, 101.4a: chosen in turn order from the active player, nothing moving before the last choice; then all enter as one event
    @Test
    fun unveilPutsEveryChosenCardOntoTheBattlefieldAtOnce() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", tally)
        alice.hand(unveil, ox, growth)
        bob.hand(bear, "Forest")
        carol.hand(giant, orb)
        alice.casts(unveil)
        allPass()
        chooserIs("alice")
        // an instant can't be put onto the battlefield
        assertEquals(listOf(card(ox)), asked().options)
        assertEquals(0, asked().min)
        alice.chooses(ox)
        chooserIs("bob")
        expect { card(ox).zone shouldBe Zone.Hand }
        bob.chooses(bear)
        chooserIs("carol")
        carol.chooses(giant)
        playOut()
        expect {
            card(ox).controller shouldBe alice.id
            card(bear).controller shouldBe bob.id
            card(giant).controller shouldBe carol.id
            card(orb).zone shouldBe Zone.Hand
            alice.life shouldBe 21
        }
    }

    // CR 608.2d: any player may put nothing; a land put this way isn't played (CR 305.4)
    @Test
    fun unveilLetsAPlayerPutNothing() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(unveil, ox)
        bob.hand("Forest", bear)
        alice.casts(unveil)
        allPass()
        none()
        bob.chooses("Forest")
        playOut()
        expect {
            card(ox).zone shouldBe Zone.Hand
            bob.battlefield has "Forest"
        }
    }

    // CR 303.4f, 303.4g: an Aura can't enchant a creature that enters with it: with no other creature it stays in the hand
    @Test
    fun anAuraCantEnchantWhatEntersWithIt() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(unveil, mantle)
        bob.hand(bear)
        alice.casts(unveil)
        allPass()
        // m14 sweep, CR 608.2d: so it isn't offered
        (pending as? Decision.ChooseObjects)?.takeIf { it.player == alice.id }?.let { d -> assertFalse(card(mantle) in d.options); alice.chooses() }
        bob.chooses(bear)
        playOut()
        expect {
            card(mantle).zone shouldBe Zone.Hand
            card(bear).zone shouldBe Zone.Battlefield
        }
    }

    // CR 118.7a, 118.12a: {4}{G} reduced by {2} is {2}{G}
    @Test
    fun blinkInPaysTheReducedCost() = scenario {
        alice.battlefield("Island", "Island", "Forest", "Forest", "Forest")
        alice.hand(blinkIn, giant)
        alice.casts(blinkIn, paying = listOf("Island", "Island#1"))
        allPass()
        alice.chooses(giant)
        assertEquals("If you do, sacrifice it unless you pay its mana cost reduced by {2}.", decision<Decision.May>().text)
        may(true)
        assertEquals("{2}{G}", decision<Decision.ManaPayment>().cost.toString())
        playOut()
        expect {
            card(giant).zone shouldBe Zone.Battlefield
            alice.battlefield.size shouldBe 6
        }
        assertTrue((0..2).all { state.objOrThrow(card("Forest", it)).tapped })
    }

    // CR 603.6a, 603.6c, 118.12a: unpaid, it is sacrificed at once; that it entered and died triggers all the same
    @Test
    fun blinkInUnpaidStillEntersAndDies() = scenario {
        alice.battlefield("Island", "Island", "Forest", "Forest", "Forest")
        alice.hand(blinkIn, herald)
        alice.casts(blinkIn, paying = listOf("Island", "Island#1"))
        allPass()
        alice.chooses(herald)
        may(false)
        expect { card(herald).zone shouldBe Zone.Graveyard }
        playOut()
        expect { alice.life shouldBe 28 }
    }

    // CR 118.7a: only generic mana is reduced: {G}{G} stays {G}{G}, which these lands can't pay (CR 118.3)
    @Test
    fun blinkInReducesNoColouredMana() = scenario {
        alice.battlefield("Island", "Island", "Forest", "Island")
        alice.hand(blinkIn, cat)
        alice.casts(blinkIn, paying = listOf("Island", "Island#1"))
        allPass()
        alice.chooses(cat)
        playOut()
        expect { card(cat).zone shouldBe Zone.Graveyard }
    }

    // CR 107.3h: the {X} of a permanent's mana cost is 0: {G} is left to pay
    @Test
    fun blinkInTakesXAsZero() = scenario {
        alice.battlefield("Island", "Island", "Forest", "Forest")
        alice.hand(blinkIn, swell)
        alice.casts(blinkIn, paying = listOf("Island", "Island#1"))
        allPass()
        alice.chooses(swell)
        may(true)
        assertEquals("{G}", decision<Decision.ManaPayment>().cost.toString())
        playOut()
        expect { card(swell).power shouldBe 1 }
    }

    // CR 118.6: a card with no mana cost has a cost that can't be paid
    @Test
    fun blinkInOfACardWithoutAManaCostSacrificesIt() = scenario {
        alice.battlefield("Island", "Island", "Forest", "Forest", "Forest")
        alice.hand(blinkIn, grove)
        alice.casts(blinkIn, paying = listOf("Island", "Island#1"))
        allPass()
        alice.chooses(grove)
        playOut()
        expect { card(grove).zone shouldBe Zone.Graveyard }
    }

    // CR 608.2d: no card put, nothing to pay or sacrifice
    @Test
    fun blinkInMayPutNothing() = scenario {
        alice.battlefield("Island", "Island", "Forest", "Forest", "Forest")
        alice.hand(blinkIn, giant)
        alice.casts(blinkIn, paying = listOf("Island", "Island#1"))
        allPass()
        none()
        assertNull(pending)
        expect { card(giant).zone shouldBe Zone.Hand }
    }

    private fun Scenario.bobsUpkeep() {
        turn(number = 1, active = alice)
        alice.library(*Array(8) { "Island" })
        carol.library(*Array(8) { "Island" })
        bob.library("Swamp", "Mountain", giant, "Plains", "Plains")
        advanceTo(TurnStep.Upkeep, turn = 2)
    }

    // CR 603.3d, 601.2c: the player whose upkeep it is, not the enchantment's controller, chooses among opponents with more creatures and decides
    @Test
    fun theUpkeepsPlayerChoosesTheTargetAndReveals() = scenario(players = 3) {
        alice.battlefield(covenant, ox, bear)
        carol.battlefield(cat)
        bobsUpkeep()
        val target = decision<Decision.Targets>()
        assertEquals(bob.id, target.player)
        assertEquals(setOf(target("alice"), target("carol")), target.options.toSet())
        answer(Answer.Targets(listOf(target("carol"))))
        allPass()
        assertEquals(bob.id, decision<Decision.May>().player)
        may(true)
        expect {
            card(giant).zone shouldBe Zone.Battlefield
            card(giant).controller shouldBe bob.id
            bob.graveyard.names.toSet() shouldBe setOf("Swamp", "Mountain")
            bob.library.size shouldBe 2
        }
    }

    @Test
    fun theUpkeepsPlayerMayDecline() = scenario(players = 3) {
        alice.battlefield(covenant, ox)
        bobsUpkeep()
        allPass()
        may(false)
        expect {
            bob.graveyard.size shouldBe 0
            bob.library.size shouldBe 5
        }
    }

    // CR 603.3d: with nobody controlling more creatures the ability is removed from the Stack
    @Test
    fun nobodyWithMoreCreaturesNoAbility() = scenario(players = 3) {
        alice.battlefield(covenant, ox)
        bob.battlefield(bear)
        carol.battlefield(cat)
        bobsUpkeep()
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
    }

    // CR 608.2b: the target has to control more creatures still as the ability resolves
    @Test
    fun nothingHappensOnceTheTargetHasNoMoreCreatures() = scenario(players = 3) {
        alice.battlefield(covenant, ox)
        bob.battlefield("Mountain")
        bob.hand(bolt)
        bobsUpkeep()
        assertEquals(1, state.stack.size)
        bob.casts(bolt, target = ox)
        allPass()
        allPass()
        assertFalse(pending is Decision.May)
        expect {
            card(ox).zone shouldBe Zone.Graveyard
            bob.library.size shouldBe 5
        }
    }

    // CR 701.20a: a library without a creature card is revealed whole and goes to the graveyard
    @Test
    fun withoutACreatureCardTheWholeLibraryGoesToTheGraveyard() = scenario {
        alice.battlefield(covenant, ox)
        stock()
        advanceTo(TurnStep.Upkeep, turn = 2)
        allPass()
        may(true)
        expect {
            bob.library.size shouldBe 0
            bob.graveyard.size shouldBe 8
        }
    }

    // CR 607.2a, 110.2a: every card exiled with it returns under its owner's control, a stolen creature too, all at once
    @Test
    fun rippleReturnsEveryCardToItsOwner() = scenario(players = 3) {
        alice.battlefield(tally, "Forest")
        alice.battlefield(ripple, counters = listOf(CounterKind.Named("fade") to 5))
        bob.battlefield(ox)
        carol.battlefield(bear)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(bear), duration = Duration.Indefinitely)
        alice.hand(unmake)
        alice.activates(ripple, target = ox)
        allPass()
        alice.activates(ripple, target = bear)
        allPass()
        expect {
            card(ox).zone shouldBe Zone.Exile
            card(bear).zone shouldBe Zone.Exile
            card(ripple).counters(CounterKind.Named("fade")) shouldBe 3
        }
        alice.casts(unmake, target = ripple)
        playOut()
        expect {
            card(ox).controller shouldBe bob.id
            card(bear).controller shouldBe carol.id
            alice.life shouldBe 21
        }
    }

    // CR 400.7, 607.2a, 610.3: exiled after the leaves-the-battlefield ability has resolved, a creature stays in exile
    @Test
    fun aCreatureExiledAfterItsReturnStaysExiled() = scenario {
        alice.battlefield("Forest")
        alice.battlefield(ripple, counters = listOf(CounterKind.Named("fade") to 5))
        bob.battlefield(ox)
        alice.hand(unmake)
        alice.activates(ripple, target = ox)
        alice.casts(unmake, target = ripple)
        allPass()
        // the leaves-the-battlefield ability is above the activated one
        assertEquals(2, state.stack.size)
        playOut()
        expect { card(ox).zone shouldBe Zone.Exile }
    }

    // CR 101.4, 608.2c, 608.2e: lands, then cards in hand, then creatures; each player keeps as many as the player with the fewest has
    @Test
    fun scalesEvenOutLandsHandsAndCreaturesInOrder() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Swamp", ox, bear)
        bob.battlefield("Forest", "Mountain", cat)
        carol.battlefield("Island", "Island", "Swamp", giant, herald)
        alice.hand(scales, growth)
        bob.hand(unmake, bolt, orb)
        carol.hand(tally, mantle)
        alice.casts(scales, paying = listOf("Plains", "Plains#1"))
        allPass()
        chooserIs("alice")
        assertEquals(2 to 2, asked().min to asked().max)
        alice.chooses("Plains", "Swamp")
        chooserIs("carol")
        expect { alice.battlefield.size shouldBe 5 }
        answer(Answer.Objects(asked().options.take(2)))
        expect { alice.battlefield.size shouldBe 4 }
        // alice has one card left in hand
        chooserIs("bob")
        assertEquals(1 to 1, asked().min to asked().max)
        bob.chooses(bolt)
        chooserIs("carol")
        expect { bob.hand.size shouldBe 3 }
        carol.chooses(mantle)
        chooserIs("alice")
        expect {
            bob.hand.names shouldBe listOf(bolt)
            carol.hand.names shouldBe listOf(mantle)
            alice.hand.names shouldBe listOf(growth)
        }
        alice.chooses(ox)
        carol.chooses(giant)
        playOut(herald)
        expect {
            alice.battlefield.size shouldBe 3
            card(ox).zone shouldBe Zone.Battlefield
            card(bear).zone shouldBe Zone.Graveyard
            card(cat).zone shouldBe Zone.Battlefield
            card(giant).zone shouldBe Zone.Battlefield
            card(herald).zone shouldBe Zone.Graveyard
            carol.life shouldBe 25
        }
    }

    // CR 608.2c, 608.2h: a land that is also a creature, sacrificed as a land, no longer counts among the creatures
    @Test
    fun scalesCountEachKindAsItsOwnStepStarts() = scenario {
        alice.battlefield("Plains", "Plains", grove)
        bob.battlefield(ox)
        alice.hand(scales)
        alice.casts(scales, paying = listOf("Plains", "Plains#1"))
        allPass()
        assertNull(pending)
        expect {
            alice.battlefield.size shouldBe 0
            card(grove).zone shouldBe Zone.Graveyard
            card(ox).zone shouldBe Zone.Graveyard
        }
    }
}
