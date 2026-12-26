package arcanum.engine.sets.vcube

import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** VCUBE chunk 02: Auras that return what they enchant, and each player putting a card onto the battlefield at once. */
class VcubeChunk02ReanimationScenariosTest {
    private val rouse = Cards.invent("Rouse the Bones", "{1}{B}", "Enchantment — Aura", """
        Enchant creature card in a graveyard
        When this Aura enters, if it's on the battlefield, it loses "enchant creature card in a graveyard" and gains "enchant creature put onto the battlefield with this Aura." Return enchanted creature card to the battlefield under your control and attach this Aura to it. When this Aura leaves the battlefield, that creature's controller sacrifices it.
        Enchanted creature gets -1/-0.
    """)
    private val pact = Cards.invent("Midnight Exhumer's Pact", "{2}{B}", "Enchantment", """
        You may cast this spell as though it had flash. If you cast it any time a sorcery couldn't have been cast, the controller of the permanent it becomes sacrifices it at the beginning of the next cleanup step.
        When this enchantment enters, if it's on the battlefield, it becomes an Aura with "enchant creature put onto the battlefield with Midnight Exhumer's Pact." Put target creature card from a graveyard onto the battlefield under your control and attach this enchantment to it. When this enchantment leaves the battlefield, that creature's controller sacrifices it.
    """)
    private val unearthing = Cards.invent("Shared Unearthing", "{1}{B}", "Sorcery", "Each player puts a creature card from their graveyard onto the battlefield.")
    private val reverie = Cards.invent("Shattered Reverie", "{X}{B}", "Sorcery", "Target player discards X cards at random.")
    private val seal = Cards.invent("Wax Seal of the Regent", "{B}", "Sorcery", "Search your library for a card, then shuffle and put that card on top. You lose 2 life.")

    private val hulk = Cards.invent("Vcube Tomb Hulk", "{4}{G}", "Creature — Beast", "", "5/5")
    private val ward = Cards.invent("Vcube Pale Warden", "{W}{W}", "Creature — Human Knight", "Protection from black", "2/2")
    private val ox = Cards.invent("Vcube Tomb Ox", "{1}{G}", "Creature — Ox", "", "3/3")
    private val bear = Cards.invent("Vcube Tomb Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val counter = Cards.invent("Vcube Grave Tally", "{W}", "Enchantment", "Whenever one or more creatures enter, you gain 1 life.")
    private val unmake = Cards.invent("Vcube Unweave", "{G}", "Instant", "Destroy target enchantment.")
    private val purge = Cards.invent("Vcube Grave Purge", "{G}", "Instant", "Exile target card from a graveyard.")
    private val seize = Cards.invent("Vcube Seize Beast", "{R}", "Instant", "Gain control of target creature.")
    private val blink = Cards.invent("Vcube Blink Away", "{W}", "Instant", "Exile target creature, then return it to the battlefield under its owner's control.")
    private val restore = Cards.invent("Vcube Restore Relic", "{W}", "Sorcery", "Return target enchantment card from your graveyard to the battlefield.")

    private fun Scenario.host(aura: String): String? = (state.objOrThrow(card(aura)).attachedTo as? TargetRef.Object)?.let { nameOf(state.objOrThrow(it.id)) }
    private fun Scenario.swamps(n: Int) = alice.battlefield(*Array(n) { "Swamp" })
    private fun Scenario.stock() = players.forEach { it.library(*Array(8) { "Island" }) }

    // CR 303.4a, 303.4c, 109.2: it enters attached to the card in the graveyard, which isn't an enchanted creature yet; then it returns that card
    // under its controller's control and is attached to the creature
    @Test
    fun rouseReturnsTheCardItEnchantsFromAnyGraveyard() = scenario(players = 3) {
        swamps(2)
        carol.graveyard(hulk)
        alice.hand(rouse)
        alice.casts(rouse, target = hulk)
        allPass()
        assertEquals(1, state.stack.size)
        assertEquals(hulk, host(rouse))
        expect {
            card(hulk).zone shouldBe Zone.Graveyard
            card(hulk).power shouldBe 5
        }
        allPass()
        assertEquals(hulk, host(rouse))
        expect {
            card(hulk).zone shouldBe Zone.Battlefield
            card(hulk).controller shouldBe alice.id
            card(hulk).power shouldBe 4
            card(rouse).zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.7c, 701.21a: once the Aura leaves, whoever controls the creature then sacrifices it
    @Test
    fun theCreaturesControllerSacrificesItWhenTheAuraLeaves() = scenario(players = 3) {
        swamps(2)
        bob.battlefield("Mountain", "Forest")
        carol.graveyard(hulk)
        alice.hand(rouse)
        bob.hand(seize, unmake)
        alice.casts(rouse, target = hulk)
        allPass(); allPass()
        alice.passes()
        bob.casts(seize, target = hulk)
        allPass()
        expect { card(hulk).controller shouldBe bob.id }
        assertEquals(hulk, host(rouse))
        alice.passes()
        bob.casts(unmake, target = rouse)
        allPass()
        assertEquals(1, state.stack.size)
        allPass()
        expect {
            card(hulk).zone shouldBe Zone.Graveyard
            carol.graveyard has hulk
        }
    }

    // CR 303.4j, 702.16c, 704.5m: it can enchant a card with protection in a graveyard, but not the creature: the Aura goes to the graveyard and
    // the creature is sacrificed
    @Test
    fun aCreatureWithProtectionIsReturnedThenSacrificed() = scenario {
        swamps(2)
        alice.graveyard(ward)
        alice.hand(rouse)
        alice.casts(rouse, target = ward)
        allPass(); allPass()
        expect {
            card(ward).zone shouldBe Zone.Battlefield
            card(rouse).zone shouldBe Zone.Graveyard
        }
        allPass()
        expect { card(ward).zone shouldBe Zone.Graveyard }
    }

    // CR 608.2b: without its target the Aura spell doesn't resolve
    @Test
    fun rouseDoesntResolveOnceTheCardIsGone() = scenario {
        swamps(2)
        bob.battlefield("Forest")
        bob.graveyard(hulk)
        alice.hand(rouse)
        bob.hand(purge)
        alice.casts(rouse, target = hulk)
        alice.passes()
        bob.casts(purge, target = hulk)
        allPass(); allPass()
        expect {
            card(rouse).zone shouldBe Zone.Graveyard
            card(hulk).zone shouldBe Zone.Exile
        }
        assertTrue(state.stack.isEmpty())
    }

    // CR 704.5m, 603.4: with the enchanted card gone the Aura goes to the graveyard; its trigger then does nothing
    @Test
    fun theAuraFallsOffWhenTheEnchantedCardLeavesTheGraveyard() = scenario {
        swamps(2)
        bob.battlefield("Forest")
        bob.graveyard(hulk)
        alice.hand(rouse)
        bob.hand(purge)
        alice.casts(rouse, target = hulk)
        allPass()
        alice.passes()
        bob.casts(purge, target = hulk)
        allPass()
        expect { card(rouse).zone shouldBe Zone.Graveyard }
        allPass()
        expect { card(hulk).zone shouldBe Zone.Exile }
    }

    // CR 603.4: the Aura destroyed in response: "if it's on the battlefield" is no longer true, so nothing returns
    @Test
    fun nothingReturnsOnceTheAuraHasLeft() = scenario {
        swamps(2)
        bob.battlefield("Forest")
        bob.graveyard(hulk)
        alice.hand(rouse)
        bob.hand(unmake)
        alice.casts(rouse, target = hulk)
        allPass()
        alice.passes()
        bob.casts(unmake, target = rouse)
        allPass(); allPass()
        expect {
            card(rouse).zone shouldBe Zone.Graveyard
            card(hulk).zone shouldBe Zone.Graveyard
        }
        assertTrue(state.stack.isEmpty())
    }

    // CR 400.7: the creature that left and came back is another object: the Aura can't enchant it, and it isn't sacrificed
    @Test
    fun aBlinkedCreatureIsntSacrificed() = scenario {
        swamps(2)
        alice.battlefield("Plains")
        alice.graveyard(hulk)
        alice.hand(rouse, blink)
        alice.casts(rouse, target = hulk)
        allPass(); allPass()
        alice.casts(blink, target = hulk)
        playOut()
        expect {
            card(rouse).zone shouldBe Zone.Graveyard
            card(hulk).zone shouldBe Zone.Battlefield
            card(hulk).power shouldBe 5
        }
    }

    // CR 303.4f: put onto the battlefield without being cast, its controller chooses a creature card in any graveyard as it enters
    @Test
    fun enteringWithoutBeingCastItEnchantsAChosenCard() = scenario {
        alice.battlefield("Plains", ox)
        alice.graveyard(rouse, ward)
        bob.graveyard(hulk, unmake)
        alice.hand(restore)
        alice.casts(restore, target = rouse)
        allPass()
        assertEquals(setOf(card(hulk), card(ward)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(hulk)
        playOut()
        expect { card(hulk).controller shouldBe alice.id }
        assertEquals(hulk, host(rouse))
    }

    // CR 303.4g: with no creature card in a graveyard it stays where it is, though there is a creature on the battlefield
    @Test
    fun withNothingToEnchantItStaysInTheGraveyard() = scenario {
        alice.battlefield("Plains", ox)
        alice.graveyard(rouse)
        alice.hand(restore)
        alice.casts(restore, target = rouse)
        playOut()
        expect { card(rouse).zone shouldBe Zone.Graveyard }
    }

    // CR 205.1b, 303.4: cast as a sorcery it becomes an Aura attached to the creature and stays after the turn
    @Test
    fun pactCastInTheMainPhaseBecomesAnAuraAndStays() = scenario {
        stock()
        swamps(3)
        bob.graveyard(hulk)
        alice.hand(pact)
        alice.casts(pact)
        allPass()
        playOut(hulk)
        assertEquals(hulk, host(pact))
        expect {
            card(hulk).controller shouldBe alice.id
            card(pact).subtypes shouldBe listOf(Subtype("Aura"))
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(hulk, host(pact))
    }

    // CR 514.3a: cast on another player's turn it is sacrificed at the cleanup step, where players get priority; the creature follows it
    @Test
    fun pactCastOnAnotherTurnIsSacrificedAtCleanup() = scenario {
        turn(number = 2, active = bob)
        stock()
        swamps(3)
        alice.graveyard(hulk)
        alice.hand(pact)
        bob.passes()
        alice.casts(pact)
        allPass()
        playOut(hulk)
        advanceTo(TurnStep.Cleanup)
        assertEquals(1, state.stack.size)
        assertEquals(bob.id, state.priority.holder)
        allPass()
        expect { card(pact).zone shouldBe Zone.Graveyard }
        assertEquals(1, state.stack.size)
        allPass()
        expect { card(hulk).zone shouldBe Zone.Graveyard }
    }

    // CR 608.2b: its target gone, the trigger does nothing and it stays an enchantment that isn't an Aura
    @Test
    fun pactWithoutItsTargetStaysAPlainEnchantment() = scenario {
        swamps(3)
        bob.battlefield("Forest")
        bob.graveyard(hulk)
        bob.hand(purge)
        alice.hand(pact)
        alice.casts(pact)
        allPass()
        (pending as? Decision.Targets)?.let { alice.chooses(hulk) }
        alice.passes()
        bob.casts(purge, target = hulk)
        allPass(); allPass()
        expect {
            card(pact).zone shouldBe Zone.Battlefield
            card(pact).subtypes shouldBe emptyList()
        }
    }

    // CR 101.4, 110.2a, 603.2c: chosen in turn order by the players who have a creature card, put onto the battlefield at once, each under their own control
    @Test
    fun eachPlayerPutsTheirCreatureAtOnce() = scenario(players = 4) {
        alice.battlefield("Swamp", "Swamp", counter)
        alice.graveyard(hulk, ward)
        carol.graveyard(ox)
        dave.graveyard(bear, ox)
        bob.graveyard(unmake)
        alice.hand(unearthing)
        alice.casts(unearthing)
        allPass()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses(ward)
        assertEquals(dave.id, decision<Decision.ChooseObjects>().player)
        expect { card(ward).zone shouldBe Zone.Graveyard }
        dave.chooses(bear)
        assertEquals(1, state.stack.size)
        allPass()
        expect {
            card(ward).controller shouldBe alice.id
            card(bear).controller shouldBe dave.id
            alice.graveyard has hulk
        }
        assertEquals(carol.id, state.battlefield.map { state.objOrThrow(it) }.single { nameOf(it) == ox }.controller)
        assertEquals(21, state.player(alice.id).life)
    }

    // CR 701.9b, 107.3: X cards chosen at random, nobody choosing; a smaller hand is discarded whole
    @Test
    fun reverieDiscardsXAtRandom() = scenario {
        swamps(6)
        bob.hand("Forest", "Mountain", "Island")
        alice.hand(reverie, reverie)
        alice.casts(reverie, target = "bob", x = 2)
        allPass()
        assertEquals(1, state.player(bob.id).hand.size)
        assertEquals(2, state.player(bob.id).graveyard.size)
        alice.casts(reverie, target = "bob", x = 2)
        allPass()
        assertTrue(state.player(bob.id).hand.isEmpty())
    }

    // CR 701.23d: a search for "a card" must find one
    @Test
    fun aSearchForACardMustFindOne() = scenario {
        swamps(1)
        alice.library("Forest", hulk, "Mountain")
        alice.hand(seal)
        alice.casts(seal)
        allPass()
        assertEquals(1, decision<Decision.ChooseObjects>().min)
        alice.chooses(hulk)
        assertEquals(card(hulk), state.player(alice.id).library.first())
        assertEquals(18, state.player(alice.id).life)
        assertFalse(state.player(alice.id).library.size != 3)
    }
}
