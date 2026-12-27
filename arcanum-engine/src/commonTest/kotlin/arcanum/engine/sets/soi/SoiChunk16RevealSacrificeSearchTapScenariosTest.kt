package arcanum.engine.sets.soi

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Shadows over Innistrad chunk 16 in play: what a reveal and a search offer, sacrifices of each opponent and of an attacker's or blocker's
 * controller, land plays and lands going to the graveyard, and a creature as large as its controller's lands are many.
 */
class SoiChunk16RevealSacrificeSearchTapScenariosTest {
    private val urn = Cards.invent("Urn of Sprouting", "{G}", "Enchantment",
        "{1}{G}, Sacrifice this enchantment: Reveal the top four cards of your library. You may put an artifact, creature, enchantment, " +
            "land, or planeswalker card from among them into your hand. Put the rest into your graveyard.")
    private val shear = Cards.invent("Shear Pinions", "{1}{G}", "Instant", "Each opponent sacrifices a creature of their choice with flying.")
    private val gastropod = Cards.invent("Mirefen Gastropod", "{5}{B}", "Creature — Slug Horror", """
        Menace (This creature can't be blocked except by two or more creatures.)
        Whenever this creature attacks or blocks, sacrifice another creature or land.
    """, "7/7")
    private val quagmaw = Cards.invent("The Quagmaw Horror", "{3}{B}{G}", "Legendary Creature — Frog Horror", """
        Deathtouch
        At the beginning of your upkeep, sacrifice The Quagmaw Horror unless you sacrifice a land.
        You may play an additional land on each of your turns.
        Whenever one or more land cards are put into your graveyard from anywhere, draw a card.
    """, "6/6")
    private val trails = Cards.invent("Parting of the Trails", "{1}{G}", "Sorcery",
        "Search your library for up to two basic land cards and reveal them. Put one into your hand and the other into your graveyard. Then shuffle.")
    private val arsenal = Cards.invent("Unlock the Arsenal", "{1}{W}", "Sorcery",
        "Search your library for an Aura or Equipment card, reveal it, put it into your hand, then shuffle.")
    private val fallow = Cards.invent("Fallow-Field Effigy", "{3}", "Artifact Creature — Scarecrow", """
        Defender
        {2}, Sacrifice this creature: Search your library for up to two basic land cards, reveal them, put them into your hand, then shuffle.
    """, "1/4")
    private val manyhead = Cards.invent("Wildwood Manyhead", "{4}{G}{G}", "Creature — Hydra", """
        Reach
        Wildwood Manyhead's power and toughness are each equal to the number of lands you control.
        When this creature enters, you may search your library for a land card, put it onto the battlefield tapped, then shuffle.
    """, "*/*")
    private val bailiff = Cards.invent("Dour Bailiff", "{W}", "Creature — Human Soldier", "{T}, Discard a card: Tap target creature.", "1/1")
    private val shroud = Cards.invent("Shroud of Damp Moss", "{1}{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val spade = Cards.invent("Sexton's Dull Spade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val silting = Cards.invent("Slow Silting", "{U}", "Sorcery", "Target player mills three cards.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // CR 701.20a, 608.2c: a sorcery card can't be taken; what isn't taken goes to the graveyard, and the fifth card stays
    @Test
    fun theUrnTakesAPermanentCardOnly() = scenario {
        alice.battlefield(urn, "Forest", "Forest")
        alice.library(dirge, damp, hauler, "Swamp", lantern)
        alice.activates(urn)
        allPass()
        assertFails { alice.chooses(dirge) }
        alice.chooses(damp)
        expect {
            alice.hand has damp
            alice.graveyard has dirge
            alice.graveyard has hauler
            alice.graveyard has "Swamp"
            alice.graveyard has urn
            alice.library has lantern
        }
    }

    // CR 608.2d: "you may": all four go to the graveyard
    @Test
    fun theUrnMayTakeNothing() = scenario {
        alice.battlefield(urn, "Forest", "Forest")
        alice.library(dirge, damp, hauler, "Swamp", lantern)
        alice.activates(urn)
        allPass()
        alice.chooses()
        expect {
            alice.hand.isEmpty()
            alice.graveyard.size shouldBe 5
        }
    }

    // CR 701.21a, 101.4: each opponent picks one of their own fliers; one with none sacrifices nothing, and the caster's stays
    @Test
    fun eachOpponentLosesAFlierOfTheirChoice() = scenario(players = 4) {
        val gull = Cards.invent("Marsh-End Gull", "{U}", "Creature — Bird", "Flying", "1/1")
        val rook = Cards.invent("Marsh-End Rook", "{U}", "Creature — Bird", "Flying", "1/1")
        alice.battlefield("Forest", "Forest", gull)
        alice.hand(shear)
        bob.battlefield(fenHeron, peatHeron, hauler)
        carol.battlefield(drudge)
        dave.battlefield(rook)
        alice.casts(shear)
        allPass()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        assertEquals(setOf(card(fenHeron), card(peatHeron)), decision<Decision.ChooseObjects>().options.toSet())
        bob.chooses(peatHeron)
        playOut()
        expect {
            bob.graveyard has peatHeron
            bob.battlefield has fenHeron
            bob.battlefield has hauler
            carol.battlefield has drudge
            dave.graveyard has rook
            alice.battlefield has gull
        }
    }

    // CR 701.21a: a land will do, the Gastropod itself will not
    @Test
    fun theGastropodAttacksForALand() = scenario {
        alice.battlefield(gastropod, drudge, "Swamp", lantern)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(gastropod)
        allPass()
        assertEquals(setOf(card(drudge), card("Swamp")), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses("Swamp")
        expect {
            alice.graveyard has "Swamp"
            alice.battlefield has drudge
        }
    }

    // CR 609.3: nothing else to sacrifice: it attacks on
    @Test
    fun theGastropodAloneSacrificesNothing() = scenario {
        alice.battlefield(gastropod, lantern)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(gastropod)
        playOut()
        expect {
            alice.battlefield has gastropod
            alice.battlefield has lantern
        }
    }

    // CR 509.3a: blocking two attackers is one "blocks": one sacrifice
    @Test
    fun theGastropodBlockingTwoSacrificesOnce() = scenario {
        alice.battlefield(drudge, hauler)
        bob.battlefield(gastropod, "Swamp", "Island", "Plains")
        effect(bob, Mechanic.CanBlockAdditional(1), on = listOf(gastropod), duration = Duration.Indefinitely)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge, hauler)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(gastropod to drudge, gastropod to hauler)
        assertEquals(1, state.stack.size)
        playOut("Swamp", "Island", "Plains")
        expect {
            bob.graveyard.size shouldBe 1
            bob.graveyard has "Swamp"
            bob.battlefield has "Island"
        }
    }

    // CR 305.2, 305.2b: two lands on your turn, not three
    @Test
    fun theQuagmawAllowsASecondLand() = scenario {
        alice.battlefield(quagmaw)
        alice.hand("Swamp", "Forest", "Island")
        alice.plays("Swamp")
        alice.plays("Forest")
        assertFails { alice.plays("Island") }
        expect {
            alice.battlefield has "Swamp"
            alice.battlefield has "Forest"
            alice.hand has "Island"
        }
    }

    // CR 118.12a, 603.2: the land sacrificed for it draws a card
    @Test
    fun theQuagmawKeptForALandDrawsACard() = scenario {
        alice.battlefield(quagmaw, "Swamp", "Forest")
        alice.library(lantern, damp, dirge)
        bob.library("Plains", "Plains")
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut("Swamp")
        expect {
            alice.battlefield has quagmaw
            alice.graveyard has "Swamp"
            alice.hand has lantern
            alice.library.size shouldBe 2
        }
    }

    // CR 118.12a: declining sacrifices it; it is no land card, so nothing is drawn
    @Test
    fun theQuagmawIsSacrificedWhenTheLandIsKept() = scenario {
        alice.battlefield(quagmaw, "Swamp", "Forest")
        alice.library(lantern, damp, dirge)
        bob.library("Plains", "Plains")
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut(may = false)
        expect {
            alice.graveyard has quagmaw
            alice.battlefield has "Swamp"
            alice.library.size shouldBe 3
        }
    }

    // CR 603.2c: two land cards milled at once are one event: one card
    @Test
    fun theQuagmawDrawsOnceForSeveralLands() = scenario {
        alice.battlefield(quagmaw, "Island")
        alice.hand(silting)
        alice.library("Swamp", "Forest", damp, lantern, dirge)
        alice.casts(silting, target = "alice")
        playOut()
        expect {
            alice.graveyard has "Swamp"
            alice.graveyard has "Forest"
            alice.hand has lantern
            alice.library.size shouldBe 1
        }
    }

    // CR 404.1: another player's graveyard is not yours
    @Test
    fun theQuagmawIgnoresAnOpponentsLands() = scenario {
        alice.battlefield(quagmaw, "Island")
        alice.hand(silting)
        alice.library(lantern)
        bob.library("Swamp", "Forest", damp, "Plains")
        alice.casts(silting, target = "bob")
        playOut()
        expect {
            bob.graveyard.size shouldBe 3
            alice.library has lantern
        }
    }

    // CR 701.23a, 608.2c: the searcher chooses which of the two goes to the hand
    @Test
    fun theTrailsPartTwoLands() = scenario {
        alice.battlefield(*lands("Forest", 2))
        alice.hand(trails)
        alice.library("Swamp", mire, "Island", lantern)
        alice.casts(trails)
        allPass()
        assertFails { alice.chooses("Swamp", mire) }
        alice.chooses("Swamp", "Island")
        alice.chooses("Island")
        playOut()
        expect {
            alice.hand has "Island"
            alice.graveyard has "Swamp"
            alice.library.size shouldBe 2
        }
    }

    // CR 609.3: with one land found, that one goes to the hand and there is no other
    @Test
    fun theTrailsWithOneLandPutItIntoTheHand() = scenario {
        alice.battlefield(*lands("Forest", 2))
        alice.hand(trails)
        alice.library("Swamp", "Island", lantern)
        alice.casts(trails)
        allPass()
        alice.chooses("Swamp")
        playOut("Swamp")
        expect {
            alice.hand has "Swamp"
            alice.graveyard has trails
            alice.graveyard lacks "Swamp"
            alice.library.size shouldBe 2
        }
    }

    // CR 205.3g, 205.3h: an Aura or an Equipment card, not any artifact or enchantment
    @Test
    fun theArsenalFindsAnAuraOrEquipment() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(arsenal)
        alice.library(lantern, shroud, damp, spade)
        alice.casts(arsenal)
        allPass()
        assertFails { alice.chooses(lantern) }
        assertFails { alice.chooses(damp) }
        alice.chooses(shroud)
        expect {
            alice.hand has shroud
            alice.library.size shouldBe 3
        }
    }

    // CR 701.23a: both go to the hand; only basic land cards
    @Test
    fun theFallowEffigyFindsTwoBasics() = scenario {
        alice.battlefield(fallow, "Plains", "Plains")
        alice.library("Swamp", mire, "Island", lantern)
        alice.activates(fallow)
        allPass()
        assertFails { alice.chooses(mire) }
        alice.chooses("Swamp", "Island")
        expect {
            alice.graveyard has fallow
            alice.hand has "Swamp"
            alice.hand has "Island"
            alice.library.size shouldBe 2
        }
    }

    // CR 604.3, 611.3a: it counts its controller's lands only, tapped ones too, and grows with the land it finds, basic or not
    @Test
    fun theManyheadGrowsWithTheLandItFinds() = scenario {
        alice.battlefield(*lands("Forest", 6))
        alice.hand(manyhead)
        alice.library(lantern, mire)
        bob.battlefield("Swamp", "Swamp")
        alice.casts(manyhead)
        allPass()
        expect {
            manyhead.power shouldBe 6
            manyhead.toughness shouldBe 6
        }
        playOut(mire)
        expect {
            mire.tapped shouldBe true
            manyhead.power shouldBe 7
            manyhead.toughness shouldBe 7
        }
    }

    // CR 604.3, 704.5f: under a player without lands it is 0/0 and dies
    @Test
    fun theManyheadDiesWithoutLands() = scenario {
        alice.battlefield("Forest", manyhead)
        expect { manyhead.power shouldBe 1 }
        move("Forest", Zone.Graveyard)
        settle()
        expect { alice.graveyard has manyhead }
    }

    // CR 602.1a: each use takes a card and taps the Bailiff
    @Test
    fun theBailiffTapsACreatureForACard() = scenario {
        alice.battlefield(bailiff)
        alice.hand(lantern)
        bob.battlefield(hauler, drudge)
        assertTrue(canActivate(alice, bailiff))
        alice.activates(bailiff, target = hauler)
        playOut(lantern)
        expect {
            hauler.tapped shouldBe true
            drudge.tapped shouldBe false
            bailiff.tapped shouldBe true
            alice.graveyard has lantern
        }
    }

    // CR 118.3: no card, no activation
    @Test
    fun theBailiffNeedsACard() = scenario {
        alice.battlefield(bailiff)
        bob.battlefield(hauler)
        assertFalse(canActivate(alice, bailiff))
    }

    // CR 302.6: a creature that came this turn can't use its {T} ability
    @Test
    fun aFreshBailiffWaits() = scenario {
        alice.battlefield(bailiff, sick = true)
        alice.hand(lantern)
        bob.battlefield(hauler)
        assertFalse(canActivate(alice, bailiff))
    }
}
