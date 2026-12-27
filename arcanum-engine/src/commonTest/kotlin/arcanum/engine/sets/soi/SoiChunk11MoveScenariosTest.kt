package arcanum.engine.sets.soi

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.soi.Soi.damp
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.sets.soi.Soi.mire
import arcanum.engine.sets.soi.Soi.peatHeron
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Shadows over Innistrad chunk 11 in play: exiles and returns to hand from the battlefield, a graveyard or a hand, and what they do to the
 * permanent's owner or controller.
 */
class SoiChunk11MoveScenariosTest {
    private val undoing = Cards.invent("Harrowed Undoing", "{1}{W}{B}", "Instant", "Exile target nonland permanent. You lose 3 life.")
    private val rebuff = Cards.invent("Cowing Rebuff", "{1}{U}", "Instant",
        "Return target nonland permanent to its owner's hand. Then that player discards a card if you control a Zombie.")
    private val warden = Cards.invent("Lawnwarden", "{G}", "Creature — Human Druid",
        "{1}{G}: Return target basic land card from your graveyard to your hand.", "1/1")
    private val harvests = Cards.invent("Harvests Remembered", "{4}{G}{G}", "Sorcery",
        "Return any number of cards with different mana values from your graveyard to your hand. " +
            "Put Harvests Remembered on the bottom of its owner's library.")
    private val lurch = Cards.invent("Lurch Home", "{B}", "Sorcery",
        "Exile target creature card from a graveyard. Create a 2/2 black Zombie creature token. You gain 2 life.")
    private val herder = Cards.invent("Phantom Herder", "{2}{W}", "Creature — Spirit", """
        Flying
        {1}{U}: Return target Spirit you control to its owner's hand.
    """, "2/2")
    private val mason = Cards.invent("Unshaken Mason", "{2}{G}", "Creature — Human",
        "When this creature enters, you may return target land card from your graveyard to your hand.", "2/3")
    private val rupture = Cards.invent("Girder Rupture", "{3}{R}", "Sorcery",
        "Exile target artifact or land. Girder Rupture deals 2 damage to that permanent's controller.")
    private val urn = Cards.invent("Urn of Spite", "{1}{B}", "Enchantment",
        "{1}{B}, Sacrifice this enchantment: Target opponent exiles two cards from their hand. Activate only as a sorcery.")
    private val shade = Cards.invent("Peatlight Shade", "{1}{U}", "Creature — Spirit", pt = "2/1")
    private val idol = Cards.invent("Undying Peat Idol", "{3}", "Artifact Creature — Golem", "Indestructible", "3/3")
    private val cleansing = Cards.invent("Peat Cleansing", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.options(): Set<Any> = decision<Decision.Targets>().options.toSet()
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // CR 702.12b: exile isn't destruction; CR 119.3: its caster loses the life
    @Test
    fun theUndoingExilesAnIndestructiblePermanent() = scenario(players = 3) {
        alice.battlefield("Plains", "Swamp", "Swamp")
        alice.hand(undoing)
        carol.battlefield(idol)
        alice.casts(undoing, target = idol)
        resolveAll()
        expect {
            idol.zone shouldBe Zone.Exile
            alice.life shouldBe 17
            carol.life shouldBe 20
        }
    }

    // CR 608.2b: with its only target gone the spell doesn't resolve, and no life is lost
    @Test
    fun theUndoingCostsNoLifeWithoutItsTarget() = scenario {
        alice.battlefield("Plains", "Swamp", "Swamp")
        alice.hand(undoing)
        bob.battlefield(herder, "Island", "Island")
        alice.casts(undoing, target = herder)
        alice.passes()
        bob.activates(herder, target = herder)
        targetsIfAsked(herder)
        playOut()
        expect {
            bob.hand has herder
            alice.graveyard has undoing
            alice.life shouldBe 20
        }
    }

    // CR 108.3: the owner takes it back and discards, not its controller; the card just returned may be the one discarded (CR 701.9b)
    @Test
    fun theRebuffMakesTheOwnerDiscard() = scenario(players = 3) {
        alice.battlefield("Island", "Island", drudge)
        alice.hand(rebuff)
        bob.battlefield(hauler)
        bob.hand(lantern)
        carol.hand(damp)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(hauler), duration = Duration.Indefinitely)
        alice.casts(rebuff, target = hauler)
        allPass()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(hauler)
        expect {
            bob.graveyard has hauler
            bob.hand has lantern
            carol.hand has damp
        }
    }

    // CR 608.2c: the Zombie is looked for after the permanent has left: returning your only one makes nobody discard
    @Test
    fun theRebuffOnYourOnlyZombieDiscardsNothing() = scenario {
        alice.battlefield("Island", "Island", drudge)
        alice.hand(rebuff, lantern)
        bob.battlefield(hauler)
        alice.casts(rebuff, target = drudge)
        resolveAll()
        assertEquals(null, pending)
        expect {
            alice.hand has drudge
            alice.hand has lantern
        }
    }

    // CR 205.4c: no nonbasic land; CR 404.2: no other player's graveyard
    @Test
    fun theWardenReturnsOnlyYourBasicLands() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", warden)
        alice.graveyard("Swamp", "Plains", mire, hauler)
        bob.graveyard("Mountain")
        alice.activates(warden)
        assertEquals(setOf<Any>(target("Swamp"), target("Plains")), options())
        playOut("Swamp")
        expect {
            alice.hand has "Swamp"
            alice.graveyard has "Plains"
        }
    }

    // CR 603.10a, 400.7: two that die together see each other's cards in the graveyard: each is "another" for the other one, none for itself
    @Test
    fun theDeadThatDieTogetherReturnEachOther() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 4), *lands("Swamp", 4), "Unyielding Dead", "Unyielding Dead")
        alice.hand(cleansing)
        bob.battlefield(drudge)
        alice.casts(cleansing, paying = listOf("Plains", "Plains#1", "Plains#2", "Plains#3"))
        allPass()
        // {X} is 2 for each: the four Swamps bring both back
        playOutDeclining("{B}")
        expect {
            alice.battlefield.names.count { it == "Unyielding Dead" } shouldBe 2
            alice.graveyard lacks "Unyielding Dead"
            bob.graveyard has drudge
            (0..3).count { card("Swamp", it).tapped } shouldBe 4
        }
    }

    /** Plays the Stack out, paying every optional cost except [declined]. */
    private fun Scenario.playOutDeclining(declined: String) {
        while (state.stack.isNotEmpty() || pending != null) when (val d = pending) {
            null -> allPass()
            is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
            is Decision.May -> may(!d.text.startsWith("You may pay $declined"))
            is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
            else -> error("Unexpected $d")
        }
    }

    // CR 202.3a: lands all have mana value 0, so one of them at most; CR 608.2m: the spell goes under the library, not to the graveyard
    @Test
    fun theHarvestsReturnOneCardOfEachManaValue() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 6))
        alice.hand(harvests)
        alice.library("Island", "Plains")
        alice.graveyard("Swamp", mire, fenHeron, peatHeron, drudge, hauler)
        bob.graveyard(idol)
        alice.casts(harvests)
        allPass()
        assertEquals(6, decision<Decision.ChooseObjects>().options.size)
        assertFails { alice.chooses(fenHeron, peatHeron) }
        assertFails { alice.chooses("Swamp", mire) }
        alice.chooses(mire, peatHeron, drudge, hauler)
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf(mire, peatHeron, drudge, hauler)
            alice.graveyard.names.toSet() shouldBe setOf("Swamp", fenHeron)
            alice.library.names shouldBe listOf("Island", "Plains", harvests)
        }
    }

    // CR 107.1c: any number may be zero; the spell still goes under the library
    @Test
    fun theHarvestsMayReturnNothing() = scenario {
        alice.battlefield(*lands("Forest", 6))
        alice.hand(harvests)
        alice.library("Island")
        alice.graveyard("Swamp")
        alice.casts(harvests)
        allPass()
        alice.chooses()
        expect {
            alice.graveyard has "Swamp"
            alice.library.names shouldBe listOf("Island", harvests)
        }
    }

    // CR 404.2, 109.2a: a creature card of any player's graveyard, and nothing else there
    @Test
    fun lurchHomeExilesFromAnyGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(lurch)
        alice.graveyard(hauler, dirge)
        carol.graveyard(fenHeron, "Island")
        alice.casts(lurch)
        assertEquals(setOf<Any>(target(hauler), target(fenHeron)), options())
        playOut(fenHeron)
        val token = state.objOrThrow(tokens("Zombie Token").single())
        assertEquals(alice.id, token.controller)
        expect {
            fenHeron.zone shouldBe Zone.Exile
            alice.life shouldBe 22
        }
    }

    // CR 109.2, 108.3: itself or another Spirit you control, one you don't own going back to its owner
    @Test
    fun theHerderReturnsASpiritToItsOwner() = scenario(players = 3) {
        alice.battlefield("Island", "Island", herder, fenHeron)
        bob.battlefield(shade)
        carol.battlefield(Cards.invent("Reedbed Shade", "{U}", "Creature — Spirit", pt = "1/1"))
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(shade), duration = Duration.Indefinitely)
        alice.activates(herder)
        assertEquals(setOf<Any>(target(herder), target(shade)), options())
        playOut(shade)
        expect {
            bob.hand has shade
            herder.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.5: any land card of your graveyard; declining as it resolves leaves it there
    @Test
    fun theMasonMayReturnALand() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 3))
        alice.hand(mason)
        alice.graveyard("Swamp", mire, lantern)
        bob.graveyard("Mountain")
        alice.casts(mason)
        resolveAll()
        assertEquals(setOf<Any>(target("Swamp"), target(mire)), options())
        playOut(mire)
        expect {
            alice.hand has mire
            alice.graveyard has "Swamp"
        }
    }

    @Test
    fun theMasonMayLeaveTheLand() = scenario {
        alice.battlefield(*lands("Forest", 3))
        alice.hand(mason)
        alice.graveyard("Swamp")
        alice.casts(mason)
        resolveAll()
        targetsIfAsked("Swamp")
        resolveAll()
        may(false)
        expect { alice.graveyard has "Swamp" }
    }

    // CR 608.2h: the damage goes to the player who last controlled the permanent, not to its owner; the source is the spell
    @Test
    fun theRuptureHurtsTheLastController() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 4))
        alice.hand(rupture)
        bob.battlefield(idol)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(idol), duration = Duration.Indefinitely)
        alice.casts(rupture, target = idol)
        resolveAll()
        expect {
            bob.exile has idol
            bob.life shouldBe 20
            carol.life shouldBe 18
            log mentions "dealt 2 damage to Player(id=carol)"
        }
    }

    // CR 115.1, 608.2d: the target opponent picks the two cards
    @Test
    fun theUrnsTargetChoosesWhatToExile() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", urn)
        bob.hand(lantern)
        carol.hand(drudge, hauler, damp)
        alice.activates(urn, target = "carol")
        expect { alice.graveyard has urn }
        allPass()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(drudge, damp)
        expect {
            carol.hand.names shouldBe listOf(hauler)
            carol.exile has drudge
            carol.exile has damp
            bob.hand has lantern
        }
    }

    // CR 609.3: with one card in hand, that one
    @Test
    fun theUrnTakesALoneCard() = scenario {
        alice.battlefield("Swamp", "Swamp", urn)
        bob.hand(lantern)
        alice.activates(urn, target = "bob")
        playOut(lantern)
        expect { bob.exile has lantern }
    }

    // CR 602.5d: only in your main phase with the Stack empty
    @Test
    fun theUrnWaitsForSorceryTiming() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", urn)
        alice.hand(lurch)
        alice.graveyard(drudge)
        bob.hand(lantern)
        assertEquals(true, canActivate(alice, urn))
        alice.casts(lurch, target = drudge)
        assertEquals(alice.id, state.priority.holder)
        assertEquals(false, canActivate(alice, urn))
    }

    @Test
    fun theUrnStaysOnAnotherPlayersTurn() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield("Swamp", "Swamp", urn)
        bob.hand(lantern)
        assertEquals(false, canActivate(alice, urn))
    }
}
