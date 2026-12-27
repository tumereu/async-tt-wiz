package arcanum.engine.sets.soi

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.soi.Soi.damp
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Shadows over Innistrad chunk 14 in play: a card that returns after others left the same graveyard, a sacrifice at end of combat, a copy
 * made from the graveyard, and optional discards and draws whose "If you do" follows the choice.
 */
class SoiChunk14DamageDestroyDiscardDrawScenariosTest {
    private val contrivance = Cards.invent("Primed Contrivance", "{1}", "Artifact",
        "{3}, {T}, Sacrifice this artifact: It deals 2 damage to any target.")
    private val wraithflash = Cards.invent("Wraithflash", "{2}{R}", "Instant", """
        Wraithflash deals 2 damage to any target.
        {2}{U}, Exile this card from your graveyard: Copy target instant or sorcery spell you control. You may choose new targets for the copy.
    """)
    private val cinderWolf = Cards.invent("Wolf of Cinder Pass", "{3}{R}{R}", "Creature — Elemental Wolf",
        "Whenever this creature attacks, you may pay {1}{R} and discard a card. If you do, this creature deals damage to target creature or planeswalker equal to the discarded card's mana value.",
        "5/5")
    private val heap = Cards.invent("Stitched Revenant Heap", "{1}{U}{B}", "Creature — Zombie",
        "Whenever a creature enters, if it entered from your graveyard or you cast it from your graveyard, return this card from your graveyard to the battlefield tapped at the beginning of the next end step.",
        "3/3")
    private val coach = Cards.invent("Driverless Coach", "{4}", "Artifact Creature — Construct", """
        Trample
        When this creature attacks or blocks, sacrifice it at end of combat.
    """, "5/6")
    private val beam = Cards.invent("Lancing Beam", "{1}{W}", "Instant",
        "Destroy target attacking or blocking creature with power 3 or less.")
    private val experiment = Cards.invent("Discarded Experiment", "{3}{U}", "Creature — Zombie Horror", """
        Skulk (This creature can't be blocked by creatures with greater power.)
        At the beginning of your upkeep, you may discard all the cards in your hand. If you do, draw that many cards.
    """, "3/3")
    private val wickbearer = Cards.invent("Wickbearer of Selmoor", "{4}{U}", "Creature — Zombie Horror",
        "When this creature enters, if you control another Zombie, you may draw a card. If you do, discard a card.", "3/5")
    private val oracle = Cards.invent("Raving Oracle", "{3}{R}", "Creature — Human Shaman", """
        Haste
        {T}, Discard a card: Draw a card.
    """, "2/2")
    private val scour = Cards.invent("Scour the Archives", "{3}{U}{U}", "Sorcery",
        "Draw three cards, untap up to two lands, then discard a card.")
    private val scholar = Cards.invent("Rash Scholar", "{2}{U}", "Creature — Human Wizard",
        "{T}: Target player draws a card, then discards a card.", "2/1")

    private val cinders = Cards.invent("Stray Cinders", "{R}", "Instant", "Stray Cinders deals 3 damage to any target.")
    private val tug = Cards.invent("Grave Tug", "{B}", "Instant",
        "Put target creature card from a graveyard onto the battlefield under your control.")
    private val crow = Cards.invent("Restless Corpse Crow", "{B}", "Creature — Zombie Bird",
        "You may cast this card from your graveyard as long as you control a Zombie.", "2/1")
    private val zealot = Cards.invent("Murmuring Zealot", "{1}{B}", "Creature — Human Cleric",
        "Madness {B} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)", "2/1")
    private val tuskbeast = Cards.invent("Hulking Tuskbeast", "{5}{G}", "Creature — Beast", "", "6/6")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // CR 113.7a, 608.2h: the artifact as it was on the battlefield is still what deals the damage
    @Test
    fun theContrivanceDealsItsDamageFromTheGrave() = scenario {
        alice.battlefield(contrivance, *lands("Island", 3))
        val source = card(contrivance)
        alice.activates(contrivance, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 18
            alice.graveyard has contrivance
            log mentions "$source dealt 2 damage"
        }
    }

    // CR 707.10, 707.10c, 113.6m: from the graveyard only, and only for your own spell; the copy may hit someone else
    @Test
    fun theWraithflashCopiesASpellFromTheGraveyard() = scenario(players = 3) {
        alice.battlefield("Mountain", *lands("Island", 3))
        alice.graveyard(wraithflash)
        alice.hand(cinders)
        assertFalse(canActivate(alice, wraithflash))
        alice.casts(cinders, target = "bob")
        assertTrue(canActivate(alice, wraithflash))
        alice.activates(wraithflash, target = cinders)
        playOut("carol")
        expect {
            alice.exile has wraithflash
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    private fun Scenario.cinderWolfAttacks(vararg hand: String) {
        alice.battlefield(cinderWolf, "Mountain", "Mountain")
        alice.hand(*hand)
        bob.battlefield(hauler, tuskbeast)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cinderWolf)
    }

    // CR 118.12, 202.3: both parts are paid; the damage is the discarded card's mana value (3)
    @Test
    fun theCinderWolfBurnsForTheDiscardedCard() = scenario {
        cinderWolfAttacks(heap, "Swamp")
        playOut(hauler, heap)
        expect {
            alice.graveyard has heap
            alice.hand has "Swamp"
            bob.graveyard has hauler
            "Mountain".tapped shouldBe true
        }
    }

    // CR 118.12: audit false alarm: declining pays neither part and deals nothing
    @Test
    fun theCinderWolfsCostMayBeDeclined() = scenario {
        cinderWolfAttacks(heap)
        playOut(hauler, heap, may = false)
        expect {
            alice.hand has heap
            bob.battlefield has hauler
            "Mountain".tapped shouldBe false
        }
    }

    // CR 118.3, 118.12: without a card to discard the mana can't be paid alone
    @Test
    fun theCinderWolfNeedsACardToDiscard() = scenario {
        cinderWolfAttacks()
        playOut(hauler)
        expect {
            bob.battlefield has hauler
            "Mountain".tapped shouldBe false
        }
    }

    // CR 603.7: whoever puts it onto the battlefield, it entered from Alice's graveyard; back tapped at the next end step
    @Test
    fun theHeapFollowsACreatureThatLeftYourGraveyard() = scenario(players = 3) {
        alice.graveyard(heap, hauler)
        bob.battlefield("Swamp")
        bob.hand(tug)
        alice.passes()
        bob.casts(tug, target = hauler)
        playOut()
        expect {
            hauler.controller shouldBe bob.id
            heap.zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.battlefield has heap
            heap.tapped shouldBe true
        }
    }

    // CR 603.4: another player's graveyard isn't yours, even for a creature you now control
    @Test
    fun theHeapIgnoresAnotherPlayersGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(tug)
        alice.graveyard(heap)
        carol.graveyard(hauler)
        alice.casts(tug, target = hauler)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.battlefield has hauler
            alice.graveyard has heap
        }
    }

    // CR 603.4, 400.7d: the creature enters from the Stack, but was cast from the graveyard
    @Test
    fun theHeapFollowsACreatureCastFromYourGraveyard() = scenario {
        alice.battlefield(drudge, "Swamp")
        alice.graveyard(heap, crow)
        alice.casts(crow)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.battlefield has crow
            alice.battlefield has heap
        }
    }

    // CR 603.4: audit: a creature an opponent cast from their own graveyard doesn't count
    @Test
    fun theHeapIgnoresACreatureAnOpponentCastFromTheirGraveyard() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.graveyard(heap)
        bob.battlefield(drudge, "Swamp")
        bob.graveyard(crow)
        bob.casts(crow)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            bob.battlefield has crow
            alice.graveyard has heap
        }
    }

    // CR 603.7c, 400.7: gone from the graveyard before the end step, it stays where it is
    @Test
    fun theHeapExiledMeanwhileStaysExiled() = scenario {
        alice.battlefield("Swamp")
        alice.hand(tug)
        alice.graveyard(heap, hauler)
        alice.casts(tug, target = hauler)
        playOut()
        move(heap, Zone.Exile)
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.exile has heap }
    }

    // CR 603.7a, 513.2: set up during an end step, it waits for the next turn's
    @Test
    fun theHeapSetUpInTheEndStepWaitsATurn() = scenario {
        alice.battlefield("Swamp")
        alice.hand(tug)
        alice.graveyard(heap, hauler)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.End)
        alice.casts(tug, target = hauler)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { alice.graveyard has heap }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.battlefield has heap }
    }

    // CR 511.2, 603.7a: it deals its damage first
    @Test
    fun theCoachIsSacrificedAfterItsAttack() = scenario {
        alice.battlefield(coach)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(coach)
        playOut()
        advanceTo(TurnStep.CombatDamage)
        expect {
            bob.life shouldBe 15
            alice.battlefield has coach
        }
        advanceTo(TurnStep.EndOfCombat)
        playOut()
        expect { alice.graveyard has coach }
    }

    // CR 509.1i, 511.2: blocking does the same, for its controller, on another player's turn
    @Test
    fun theCoachIsSacrificedAfterItsBlock() = scenario {
        alice.battlefield(drudge)
        bob.battlefield(coach)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(coach to drudge)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        expect { alice.graveyard has drudge }
        playOut()
        expect { bob.graveyard has coach }
    }

    // CR 115.1: the attacker and the blocker with power 3 or less, not the stronger attacker nor the creature that stayed out
    @Test
    fun theBeamHitsWeakCreaturesInCombat() = scenario {
        alice.battlefield(drudge, tuskbeast, "Plains", "Plains")
        alice.hand(beam)
        bob.battlefield(hauler, fenHeron)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge, tuskbeast)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(hauler to drudge)
        alice.casts(beam)
        expect { decision<Decision.Targets>().options.toSet() shouldBe setOf(target(drudge), target(hauler)) }
        playOut(hauler)
        expect { bob.graveyard has hauler }
    }

    private fun Scenario.experimentUpkeep() {
        alice.battlefield(experiment)
        alice.hand(lantern, damp, zealot)
        alice.library("Island", "Island", "Island", "Swamp", "Swamp")
        bob.library("Island", "Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
    }

    // CR 608.2c: audit false alarm: all three cards go, and three are drawn; CR 702.35a: the one discarded into exile counts too
    @Test
    fun theExperimentTurnsOverTheWholeHand() = scenario {
        experimentUpkeep()
        may(true)
        expect {
            alice.hand.names shouldBe listOf<String?>("Island", "Island", "Island")
            alice.exile has zealot
        }
        playOut(may = false)
        expect { alice.graveyard.names.toSet() shouldBe setOf<String?>(lantern, damp, zealot) }
    }

    // CR 603.5
    @Test
    fun theExperimentsDiscardMayBeDeclined() = scenario {
        experimentUpkeep()
        may(false)
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(lantern, damp, zealot)
            alice.library.size shouldBe 5
        }
    }

    private fun Scenario.wickbearerCast() {
        alice.battlefield(*lands("Island", 5))
        alice.hand(wickbearer, lantern)
        alice.library(damp, "Swamp")
        alice.casts(wickbearer)
    }

    // CR 118.12: drawn first, so the drawn card may be the one discarded
    @Test
    fun theWickbearerLootsBesideAnotherZombie() = scenario {
        alice.battlefield(drudge)
        wickbearerCast()
        playOut(damp)
        expect {
            alice.graveyard has damp
            alice.hand.names shouldBe listOf<String?>(lantern)
        }
    }

    // CR 118.12: audit false alarm: the draw may be declined, and then nothing is discarded
    @Test
    fun theWickbearersDrawMayBeDeclined() = scenario {
        alice.battlefield(drudge)
        wickbearerCast()
        playOut(may = false)
        expect {
            alice.graveyard.isEmpty()
            alice.hand.names shouldBe listOf<String?>(lantern)
        }
    }

    // CR 603.4: the Wickbearer isn't another Zombie, and an opponent's isn't yours
    @Test
    fun theWickbearerAloneDoesNothing() = scenario {
        bob.battlefield(drudge)
        wickbearerCast()
        playOut(damp)
        expect {
            alice.battlefield has wickbearer
            alice.library has damp
            alice.hand.names shouldBe listOf<String?>(lantern)
        }
    }

    // CR 603.4: checked again as it resolves
    @Test
    fun theWickbearerDoesNothingWhenTheOtherZombieIsGone() = scenario {
        alice.battlefield(drudge)
        wickbearerCast()
        allPass()
        assertEquals(1, state.stack.size)
        move(drudge, Zone.Exile)
        playOut(damp)
        expect {
            alice.library has damp
            alice.hand.names shouldBe listOf<String?>(lantern)
        }
    }

    // CR 702.10c: {T} on the turn it came
    @Test
    fun theOracleUsesItsAbilityAtOnce() = scenario {
        alice.battlefield(oracle, sick = true)
        alice.hand(dirge)
        alice.library(lantern)
        assertTrue(canActivate(alice, oracle))
        alice.activates(oracle)
        playOut(dirge)
        expect {
            oracle.tapped shouldBe true
            alice.graveyard has dirge
            alice.hand has lantern
        }
    }

    // CR 608.2c: in the order written: the lands tapped for the spell may be untapped, two at most
    @Test
    fun theScourUntapsTwoOfItsOwnLands() = scenario {
        alice.battlefield(*lands("Island", 5))
        alice.hand(scour)
        alice.library(drudge, hauler, lantern, "Swamp")
        alice.casts(scour)
        resolveAll()
        val untap = decision<Decision.ChooseObjects>()
        assertEquals(0 to 2, untap.min to untap.max)
        expect { alice.hand.size shouldBe 3 }
        alice.chooses("Island", "Island")
        playOut(hauler)
        expect {
            alice.graveyard has hauler
            alice.hand.names.toSet() shouldBe setOf<String?>(drudge, lantern)
        }
        assertEquals(3, state.battlefield.count { state.obj(it)?.tapped == true })
    }

    // CR 608.2c, 701.9b: the targeted player draws and chooses what to discard, the drawn card included
    @Test
    fun theScholarMakesAnotherPlayerLoot() = scenario(players = 3) {
        alice.battlefield(scholar)
        alice.hand(dirge)
        carol.hand(lantern)
        carol.library(damp, "Swamp")
        alice.activates(scholar, target = "carol")
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(damp)
        expect {
            carol.graveyard has damp
            carol.hand.names shouldBe listOf<String?>(lantern)
            alice.hand has dirge
        }
    }
}
