package arcanum.engine.sets.pcube

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** PCUBE sweep: siblings of the chunks' fixes and widened rules: what "that creature" names at a step, who pays and who draws, and types as last known. */
class PcubeSweepScenariosTest {
    private val call = Cards.invent("Call of the Cornered", "{4}{R}{G}", "Enchantment",
        "At the beginning of your upkeep, reveal the top card of your library. If it's a creature card, put it onto the battlefield. That creature gains haste until end of turn. Sacrifice it at the beginning of the next end step.")
    private val harness = Cards.invent("Harness of Long Watches", "{2}", "Artifact — Equipment", """
        At the beginning of your upkeep, untap equipped creature. That creature gains vigilance until end of turn.
        At the beginning of your end step, untap equipped creature. You gain life equal to that creature's power.
        {2}: Untap equipped creature. That creature gains first strike until end of turn.
        Equip {1}
    """)
    private val fetter = Cards.invent("Nettlecrown Fetter", "{2}{U}", "Enchantment — Aura", """
        Enchant permanent
        At the beginning of the draw step of enchanted permanent's controller, tap that permanent.
    """)
    private val recordkeeper = Cards.invent("Den Recordkeeper", "{2}{G}", "Creature — Human Scout", """
        Whenever another creature you control dies, you may reveal cards from the top of your library until you reveal a creature card that shares a creature type with it. Put that card into your hand and the rest on the bottom of your library in a random order.
        Whenever another creature you control enters, you may reveal cards from the top of your library until you reveal a creature card that shares a creature type with it. Put that card into your hand and the rest on the bottom of your library in a random order.
    """, "2/2")
    private val coin = Cards.invent("Coin for the Night Bell", "{2}", "Artifact",
        "At the beginning of each player's upkeep, that player may pay {1}. If the player does, they draw a card.")

    private val wrap = Cards.invent("Mirewood Wrap", "{1}{G}", "Enchantment — Aura", """
        Enchant permanent
        When this Aura enters, untap enchanted permanent. It gains haste until end of turn.
        At the beginning of your end step, untap enchanted permanent. When you do, it gains vigilance until end of turn.
    """)
    private val grazer = Cards.invent("Quarrelwood Grazer", "{5}{G}", "Creature — Beast",
        "When a spell or ability an opponent controls causes you to discard this card, return it to your hand.", "4/5")
    private val torment = Cards.invent("Pcubesweep Torment", "{B}", "Sorcery", "Target player discards two cards.")
    private val silence = Cards.invent("Pcubesweep Silence", "{1}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")

    // "When you do" after an action that may do nothing
    private val lull = Cards.invent("Pcubesweep Lull", "{U}", "Instant", "Tap target creature. When you do, you gain 2 life.")
    private val rouse = Cards.invent("Pcubesweep Rouse", "{G}", "Instant", "Untap all creatures you control. When you do, you gain 2 life.")
    private val sunder = Cards.invent("Pcubesweep Sunder", "{B}", "Instant", "Destroy target creature. When you do, you gain 2 life.")
    private val scour = Cards.invent("Pcubesweep Scour", "{G}", "Instant", "Remove a counter from target creature. When you do, you gain 2 life.")
    private val rig = Cards.invent("Pcubesweep Rig", "{2}", "Artifact — Equipment", "{0}: Attach this Equipment to target creature you control. When you do, you gain 2 life.\nEquip {3}")
    private val bulwark = Cards.invent("Pcubesweep Bulwark", "{3}", "Artifact Creature — Wall", "Defender, indestructible", "0/4")

    private val boar = Cards.invent("Pcubesweep Boar", "{2}{G}", "Creature — Boar", "", "4/4")
    private val whelp = Cards.invent("Pcubesweep Whelp", "{G}", "Creature — Bear", "", "1/1")
    private val litter = Cards.invent("Pcubesweep Litter", "{1}{G}", "Sorcery", "Create a 2/2 green Bear creature token.")
    private val cull = Cards.invent("Pcubesweep Cull", "{B}", "Instant", "Destroy target creature.")
    private val unweave = Cards.invent("Pcubesweep Unweave", "{G}", "Instant", "Destroy target enchantment.")

    private fun Scenario.stock(cards: Int = 6) = players.forEach { it.library(*Array(cards) { "Island" }) }

    // CR 400.7j, 302.6, 608.2c: the creature put onto the battlefield has haste and attacks; CR 603.7c: it is the one sacrificed
    @Test
    fun theRevealedCreatureGainsHasteAndIsSacrificed() = scenario {
        alice.battlefield(call)
        stock()
        alice.library(boar)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            boar.zone shouldBe Zone.Battlefield
            boar hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(boar)
        advanceTo(TurnStep.End, turn = 3)
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.graveyard has boar
        }
    }

    // CR 608.2c, 701.20b: a land revealed stays on top, and nothing gains haste or is sacrificed
    @Test
    fun aRevealedLandStaysOnTop() = scenario {
        alice.battlefield(call)
        stock()
        alice.library("Forest")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe listOf(call)
            alice.library.names.first() shouldBe "Forest"
        }
        advanceTo(TurnStep.End, turn = 3)
        resolveAll()
        expect { alice.hand has "Forest" }
    }

    // CR 608.2c, 608.2h: the equipped creature untaps, and its power is the life gained
    @Test
    fun theHarnessUntapsAndCountsTheEquippedCreature() = scenario {
        alice.battlefield(harness, boar)
        attach(harness, boar)
        stock()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        expect { boar.tapped shouldBe true }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            boar.tapped shouldBe false
            alice.life shouldBe 24
            bob.life shouldBe 16
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { boar hasKeyword Keyword.Vigilance.kind }
    }

    // CR 113.7a, 608.2h: the Aura gone in response, "that permanent" is still the one it last enchanted, and only in its controller's draw step
    @Test
    fun theFetterTapsWhatItLastEnchanted() = scenario(players = 3) {
        alice.battlefield(fetter)
        bob.battlefield(boar, "Forest")
        attach(fetter, boar)
        stock()
        bob.hand(unweave)
        advanceTo(TurnStep.Draw, turn = 2)
        bob.casts(unweave, target = fetter)
        resolveAll()
        expect {
            alice.graveyard has fetter
            boar.tapped shouldBe true
        }
    }

    // CR 608.2c, 603.12: the trigger of "When you do" gives the enchanted creature vigilance, not the Aura
    @Test
    fun whenYouDoTheEnchantedCreatureGainsVigilance() = scenario {
        alice.battlefield(wrap, boar)
        attach(wrap, boar)
        stock()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            boar.tapped shouldBe false
            boar hasKeyword Keyword.Vigilance.kind
            wrap lacksKeyword Keyword.Vigilance.kind
        }
    }

    // CR 603.12, 701.26b: only a tapped permanent can be untapped, so for one untapped already nothing was done and nothing triggers
    @Test
    fun whenYouDoNeedsThePermanentToHaveBeenTapped() = scenario {
        alice.battlefield(wrap, boar)
        attach(wrap, boar)
        stock()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            boar.tapped shouldBe false
            boar lacksKeyword Keyword.Vigilance.kind
        }
    }

    // CR 122.1d, 603.2g, 614.6: the stun counter is removed instead: it never untapped, so nothing triggers
    @Test
    fun aStunCounterRemovedInsteadIsNoUntapping() = scenario {
        alice.battlefield(wrap)
        alice.battlefield(boar, tapped = true, counters = listOf(CounterKind.Stun to 1))
        attach(wrap, boar)
        stock()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            boar.tapped shouldBe true
            boar.counters(CounterKind.Stun) shouldBe 0
            boar lacksKeyword Keyword.Vigilance.kind
        }
    }

    // CR 603.12, 701.26a: whoever controls the creature, tapping it triggers once; already tapped it can't be tapped
    @Test
    fun whenYouDoNeedsTheTargetToHaveBeenUntapped() = scenario(players = 3) {
        alice.hand(lull, lull)
        bob.battlefield(boar)
        carol.battlefield(whelp, tapped = true)
        alice.castsWithoutCosts(lull, target = whelp)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.castsWithoutCosts(lull, target = boar)
        resolveAll()
        expect {
            boar.tapped shouldBe true
            alice.life shouldBe 22
        }
    }

    // CR 118.12, 608.2f: an action on all of a group is carried out however many there were to do it to (as when it is optional, M14SweepScenariosTest)
    @Test
    fun untappingAllOfThemIsDoneWithNoneTapped() = scenario {
        alice.hand(rouse)
        alice.battlefield(boar)
        alice.castsWithoutCosts(rouse)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 603.12, 702.12b: an indestructible creature isn't destroyed
    @Test
    fun whenYouDoNeedsTheCreatureToHaveBeenDestroyed() = scenario(players = 3) {
        alice.hand(sunder, sunder)
        bob.battlefield(bulwark)
        carol.battlefield(boar)
        alice.castsWithoutCosts(sunder, target = bulwark)
        resolveAll()
        expect {
            bulwark.zone shouldBe Zone.Battlefield
            alice.life shouldBe 20
        }
        alice.castsWithoutCosts(sunder, target = boar)
        resolveAll()
        expect {
            carol.graveyard has boar
            alice.life shouldBe 22
        }
    }

    // CR 603.12, 609.3: a creature with no counters has none removed
    @Test
    fun whenYouDoNeedsACounterToHaveBeenRemoved() = scenario {
        alice.hand(scour, scour)
        bob.battlefield(boar)
        bob.battlefield(whelp, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.castsWithoutCosts(scour, target = boar)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.castsWithoutCosts(scour, target = whelp)
        resolveAll()
        expect {
            whelp.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
            alice.life shouldBe 22
        }
    }

    // CR 603.12, 701.3b: attaching it to the creature it is attached to already does nothing
    @Test
    fun whenYouDoNeedsTheEquipmentToHaveBeenAttached() = scenario {
        alice.battlefield(rig, boar, whelp)
        attach(rig, boar)
        alice.activates(rig, target = boar)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.activates(rig, target = whelp)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 400.7e, 701.9a: the card discarded to an opponent's spell returns from the graveyard; the other one stays there
    @Test
    fun theGrazerReturnsFromTheGraveyard() = scenario(players = 3) {
        alice.hand(grazer, "Island")
        carol.hand(torment)
        carol.castsWithoutCosts(torment, target = "alice")
        playOut(grazer, "Island")
        expect {
            alice.hand.names shouldBe listOf(grazer)
            alice.graveyard.names shouldBe listOf("Island")
        }
    }

    // CR 400.7e, 614.6: exiled instead it was still discarded, and exile is a public zone: it returns from there
    @Test
    fun theGrazerReturnsFromExileToo() = scenario(players = 3) {
        alice.hand(grazer, "Island")
        bob.battlefield(silence)
        carol.hand(torment)
        carol.castsWithoutCosts(torment, target = "alice")
        playOut(grazer, "Island")
        expect {
            alice.hand.names shouldBe listOf(grazer)
            alice.graveyard.isEmpty()
        }
    }

    // CR 603.10a, 608.2h, 704.5d: a token that died is gone, but shares the types it last had
    @Test
    fun aTokenThatDiedStillSharesItsType() = scenario {
        alice.battlefield(recordkeeper)
        alice.hand(litter, cull)
        alice.library(boar, "Forest", whelp, "Island")
        alice.castsWithoutCosts(litter)
        resolveAll()
        alice.answers(Answer.YesNo(false))
        resolveAll()
        alice.castsWithoutCosts(cull, target = "Bear Token")
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        alice.answers(Answer.YesNo(true))
        resolveAll()
        expect { alice.hand.names shouldBe listOf(whelp) }
    }

    // CR 118.12, 503.1a: with three players, the one whose upkeep it is pays and draws, asked with what paying does; who declines doesn't draw
    @Test
    fun whoeverPaysForTheBellDraws() = scenario(players = 3) {
        alice.battlefield(coin, "Island")
        bob.battlefield("Island")
        carol.battlefield("Island")
        stock()
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        assertEquals("That player may pay {1}. If the player does, they draw a card.", decision<Decision.May>().text)
        bob.answers(Answer.YesNo(true))
        paySuggested()
        resolveAll()
        expect {
            bob.hand.size shouldBe 1
            alice.hand.isEmpty()
            carol.hand.isEmpty()
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(carol.id, decision<Decision.May>().player)
        carol.answers(Answer.YesNo(false))
        resolveAll()
        expect { carol.hand.isEmpty() }
    }
}
