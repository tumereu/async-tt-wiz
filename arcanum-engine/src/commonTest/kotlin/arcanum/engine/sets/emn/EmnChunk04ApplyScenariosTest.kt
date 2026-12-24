package arcanum.engine.sets.emn

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.boar
import arcanum.engine.sets.blb.Blb.frog
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.otter
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.Blb.unsummon
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * EMN chunk 04 in play: pumps and granted keywords until end of turn, a creature that stays tapped, a creature that must block one attacker, a
 * counterspell for the sacrificed creature's power, and a trigger watching a creature this turn. The invented names carry the oracle text of the real
 * cards.
 */
class EmnChunk04ApplyScenariosTest {
    private val haze = Cards.invent("Crimson Haze", "{3}{R}", "Enchantment",
        "At the beginning of combat on your turn, target creature you control gains double strike until end of turn.")
    private val vantage = Cards.invent("Vantage Shot", "{2}{G}", "Instant",
        "Target creature you control gets +1/+1 until end of turn. It deals damage equal to its power to target creature you don't control.")
    private val blesser = Cards.invent("Waypost Blesser", "{G}", "Creature — Human Cleric", "{G}, {T}: Target attacking Human gets +1/+1 until end of turn.", "1/2")
    private val shieldbearer = Cards.invent("Mournful Shieldbearer", "{2}{W}", "Creature — Spirit Soldier", """
        Flash
        When this creature enters, other creatures you control get +0/+1 until end of turn.
    """, "2/3")
    private val walker = Cards.invent("Mistbound Walker", "{1}{U}", "Creature — Spirit", """
        Skulk (This creature can't be blocked by creatures with greater power.)
        When this creature enters, target creature an opponent controls doesn't untap during its controller's next untap step.
    """, "1/3")
    private val reveler = Cards.invent("Bloodrage Reveler", "{1}{R}", "Creature — Vampire Berserker", """
        Trample
        At the beginning of combat on your turn, you may discard a card. If you do, this creature gets +3/+0 until end of turn.
    """, "1/2")
    private val yieldNoStep = Cards.invent("Yield No Step", "{3}{W}", "Instant",
        "Target creature gets +2/+6 until end of turn and can block any number of creatures this turn.")
    private val warden = Cards.invent("Warden of Wayfarers", "{1}{W}", "Creature — Spirit Cleric", "When this creature enters, target creature gets +1/+1 until end of turn.", "2/2")
    private val champion = Cards.invent("Egret's Oath Champion", "{2}{G}{W}", "Creature — Human Knight", """
        Flash
        Lifelink
        When this creature enters, other Humans you control get +1/+1 and gain lifelink until end of turn.
    """, "3/3")
    private val imps = Cards.invent("Reckless Imps", "{2}{R}{R}", "Creature — Devil", """
        Trample, haste
        When this creature attacks, up to one target creature defending player controls blocks it this combat if able.
        At the beginning of the end step, sacrifice this creature.
    """, "6/1")
    private val drifter = Cards.invent("Crypt Drifter", "{U}", "Creature — Spirit", """
        Flying
        Whenever another Spirit you control enters, this creature gets +1/+1 until end of turn.
        Sacrifice this creature: Counter target instant or sorcery spell unless its controller pays {X}, where X is this creature's power.
    """, "1/1")
    private val flare = Cards.invent("Unearthly Flare", "{R}", "Instant",
        "Target creature gets +1/+0 until end of turn. When that creature dies this turn, create a 3/2 colorless Eldrazi Horror creature token.")
    private val hallower = Cards.invent("Hallower of Souls", "{3}{W}", "Creature — Human Cleric", """
        Whenever another creature you control enters, this creature gets +1/+1 until end of turn.
        {2}{W}, Exile a creature card from your graveyard: Create a 1/1 white Spirit creature token with flying.
    """, "2/3")
    private val shade = Cards.invent("Unselfish Shade", "{1}{W}", "Creature — Spirit Cleric", """
        Flying
        Sacrifice this creature: Creatures you control gain indestructible until end of turn.
    """, "2/1")
    private val chase = Cards.invent("Shade of the Chase", "{1}{G}{G}", "Creature — Wolf Spirit", """
        Flash
        When this creature enters, each other creature you control that's a Wolf or a Werewolf gets +0/+3 until end of turn.
    """, "3/3")
    private val damned = Cards.invent("Damned of Voldaren", "{B}{B}", "Creature — Vampire Horror",
        "Discard a card: Vampires you control get +1/+1 until end of turn. Activate only once each turn.", "2/2")
    private val ferryHand = Cards.invent("Ferry Hand", "{W}", "Creature — Human", "", "1/1")
    private val bailiff = Cards.invent("Toll Road Bailiff", "{1}{W}", "Creature — Human", "", "2/2")
    private val geist = Cards.invent("Hearth Geist", "{U}", "Creature — Spirit", "", "1/1")
    private val vampire = Cards.invent("Ballroom Vampire", "{1}{B}", "Creature — Vampire", "", "2/1")
    private val wolf = Cards.invent("Fen Prowling Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val strayWolf = Cards.invent("Dale Stalking Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val skinchanger = Cards.invent("Moonlit Skinchanger", "{2}{G}", "Creature — Werewolf Wolf", "", "3/2")
    private val horror = "Eldrazi Horror Token"

    /** Enough cards for every player to draw through several turns. */
    private fun Scenario.libraries(players: List<ScenarioPlayer>) = players.forEach { it.library(*Array(6) { "Swamp" }) }

    /** The names of the objects the open target decision offers. */
    private fun Scenario.offeredTargets(vararg among: String): Set<String> {
        val options = decision<Decision.Targets>().options
        val named = among.filter { target(it) in options }.toSet()
        assertEquals(named.size, options.size, "Other targets offered as well: $options")
        return named
    }

    /** The blocks [player] is offered: each declaration as its "blocker > attacker" pairs. */
    private fun Scenario.offeredBlocks(player: ScenarioPlayer): Set<Set<String>> =
        Engine.options(state, player.id).filterIsInstance<Input.DeclareBlockers>().map { d ->
            d.blocks.map { "${nameOf(state.objOrThrow(it.blocker))} > ${nameOf(state.objOrThrow(it.attacker))}" }.toSet()
        }.toSet()

    /** Alice attacks Bob with [attackers]. */
    private fun Scenario.attackBob(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
    }

    // ---- At the beginning of combat

    // CR 603.2b, 702.4b, 514.2: on its controller's turn alone, a creature of theirs; both combat damage steps, and gone with the turn
    @Test
    fun theHazeGivesDoubleStrikeForOneCombat() = scenario(players = 3) {
        alice.battlefield(haze, bear, ogre)
        bob.battlefield(boar)
        libraries(listOf(alice, bob, carol))
        advanceTo(TurnStep.BeginningOfCombat)
        assertEquals(setOf(bear, ogre), offeredTargets(bear, ogre, boar))
        targets(bear)
        resolveAll()
        expect {
            bear hasKeyword Keyword.DoubleStrike.kind
            ogre lacksKeyword Keyword.DoubleStrike.kind
        }
        attackBob(bear, ogre)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 13 }
        advanceTo(TurnStep.BeginningOfCombat, turn = 2)
        assertNull(pending)
        expect {
            stack.isEmpty()
            bear lacksKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 118.12: the player may decline (the audit's question about "you may discard a card"); only a discard pumps
    @Test
    fun theRevelersDiscardIsAChoice() = scenario {
        alice.battlefield(reveler)
        alice.hand(otter, mouse)
        libraries(listOf(alice, bob))
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            reveler.power shouldBe 1
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        advanceTo(TurnStep.BeginningOfCombat, turn = 3)
        resolveAll()
        may(true)
        alice.chooses(otter)
        resolveAll()
        expect {
            alice.graveyard has otter
            alice.hand has mouse
            reveler.power shouldBe 4
            reveler.toughness shouldBe 2
        }
    }

    // CR 118.12, 701.9a: with no card to discard the player can't, so no pump
    @Test
    fun anEmptyHandLeavesTheRevelerAsItIs() = scenario {
        alice.battlefield(reveler)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut()
        assertNull(pending)
        expect {
            stack.isEmpty()
            reveler.power shouldBe 1
        }
    }

    // ---- When it enters

    // CR 611.2c: the others there as it resolves, not one that comes later, nor an opponent's, nor itself
    @Test
    fun theShieldbearerGuardsTheCreaturesAlreadyThere() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Island", bear)
        alice.hand(shieldbearer, otter)
        carol.battlefield(ogre)
        alice.casts(shieldbearer, paying = listOf("Plains", "Plains", "Plains"))
        resolveAll()
        alice.casts(otter)
        resolveAll()
        expect {
            bear.power shouldBe 2
            bear.toughness shouldBe 3
            shieldbearer.toughness shouldBe 3
            otter.toughness shouldBe 1
            ogre.toughness shouldBe 3
        }
    }

    // CR 502.3, 611.2a: any opponent's creature; it isn't tapped by it, misses the next untap step of its own controller, and untaps in the one after
    @Test
    fun theWalkersTargetStaysTappedThroughItsControllersUntapStep() = scenario(players = 3) {
        alice.battlefield("Island", "Island", otter)
        alice.hand(walker)
        bob.battlefield(mouse)
        carol.battlefield(bear, ogre, tapped = true)
        libraries(listOf(alice, bob, carol))
        alice.casts(walker)
        resolveAll()
        assertEquals(setOf(mouse, bear, ogre), offeredTargets(otter, walker, mouse, bear, ogre))
        targets(bear)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            bear.tapped shouldBe true
            ogre.tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { bear.tapped shouldBe false }
    }

    // CR 115.1d, 603.6a: any player's creature may be the target, the Warden itself too
    @Test
    fun theWardenMayPumpItself() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(warden)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.casts(warden)
        resolveAll()
        assertEquals(setOf(warden, bear, ogre), offeredTargets(warden, bear, ogre))
        targets(warden)
        resolveAll()
        expect {
            warden.power shouldBe 3
            warden.toughness shouldBe 3
        }
    }

    // CR 702.8a, 611.2c, 702.15b: cast after blocks, the other Humans hit harder and gain their controller life
    @Test
    fun theChampionJoinsHumansInCombat() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Forest", "Forest", ferryHand, bear)
        alice.hand(champion)
        carol.battlefield(bailiff)
        attackBob(ferryHand, bear)
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) bob.blocks()
        alice.casts(champion)
        resolveAll()
        expect {
            ferryHand.power shouldBe 2
            ferryHand hasKeyword Keyword.Lifelink.kind
            bear.power shouldBe 2
            bear lacksKeyword Keyword.Lifelink.kind
            champion.power shouldBe 3
            bailiff.power shouldBe 2
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 22
        }
    }

    // CR 611.2c: Wolves and Werewolves of its controller, one that is both only once, not itself
    @Test
    fun theShadeOfTheChaseGuardsWolvesAndWerewolves() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", wolf, skinchanger, bear)
        alice.hand(chase)
        bob.battlefield(strayWolf)
        alice.casts(chase)
        resolveAll()
        expect {
            wolf.power shouldBe 2
            wolf.toughness shouldBe 5
            skinchanger.toughness shouldBe 5
            chase.toughness shouldBe 3
            bear.toughness shouldBe 2
            strayWolf.toughness shouldBe 2
        }
    }

    // ---- Attacking and blocking

    // CR 508.5, 509.1c, 702.19b: only a creature of the player it attacks; that creature has to block it, others may, and the end step takes it
    @Test
    fun theImpsAreBlockedByTheChosenCreature() = scenario(players = 3) {
        alice.battlefield(imps, sick = true)
        bob.battlefield(bear, otter)
        carol.battlefield(ogre)
        attackBob(imps)
        assertEquals(setOf(bear, otter), offeredTargets(bear, otter, ogre, imps))
        assertEquals(0, decision<Decision.Targets>().min)
        targets(bear)
        resolveAll()
        allPass()
        assertEquals(setOf(setOf("$bear > $imps"), setOf("$bear > $imps", "$otter > $imps")), offeredBlocks(bob))
        assertFailsWith<IllegalArgumentException> { bob.blocks(otter to imps) }
        bob.blocks(bear to imps)
        allPass()
        if (pending is Decision.Divide) divideAsSuggested()
        expect {
            bob.life shouldBe 16
            bob.graveyard has bear
            alice.graveyard has imps
        }
    }

    // CR 115.6 (no target chosen), 603.2b: nothing has to block, and it is sacrificed at the beginning of the end step
    @Test
    fun theImpsLeaveAtTheEndStep() = scenario {
        alice.battlefield(imps)
        bob.battlefield(bear)
        attackBob(imps)
        targets()
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 14
            alice.battlefield has imps
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.graveyard has imps }
    }

    // CR 508.1k: an attacking Human, also one that attacks somebody else; not one staying at home, not another attacker
    @Test
    fun theBlesserHelpsAnyAttackingHuman() = scenario(players = 3) {
        alice.battlefield("Forest", blesser)
        bob.battlefield(bailiff, bear, ferryHand)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bailiff, bear, defender = "carol")
        bob.passes()
        carol.passes()
        alice.activates(blesser)
        assertEquals(setOf(bailiff), offeredTargets(blesser, bailiff, bear, ferryHand))
        targets(bailiff)
        playOut()
        expect {
            bailiff.power shouldBe 3
            bailiff.toughness shouldBe 3
            "Forest".tapped shouldBe true
            blesser.tapped shouldBe true
        }
    }

    // CR 509.1a, 510.1d: one creature blocks all three attackers, survives with 6 more toughness and divides its damage
    @Test
    fun oneCreatureYieldsNoStepToThree() = scenario {
        alice.battlefield(bear, ogre, otter)
        bob.battlefield("Plains", "Plains", "Plains", "Plains", frog)
        bob.hand(yieldNoStep)
        attackBob(bear, ogre, otter)
        alice.passes()
        bob.casts(yieldNoStep, target = frog)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(frog to bear, frog to ogre, frog to otter)
        allPass()
        if (pending is Decision.Divide) divideAsSuggested()
        expect {
            bob.life shouldBe 20
            frog.power shouldBe 3
            frog.toughness shouldBe 7
            frog.view.obj?.damage shouldBe 6
        }
    }

    // ---- Instants

    // CR 608.2c, 120.7: the damage counts the +1/+1 and any opponent's creature may be hit; no damage comes back
    @Test
    fun theShotCountsThePump() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", bear)
        alice.hand(vantage)
        carol.battlefield(giant)
        alice.casts(vantage, targets = listOf(bear, giant))
        resolveAll()
        expect {
            bear.power shouldBe 3
            giant.view.obj?.damage shouldBe 3
            bear.view.obj?.damage shouldBe 0
        }
    }

    // CR 608.2b: with the shooter gone nothing deals damage
    @Test
    fun aShooterThatLeftDealsNoDamage() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", bear)
        alice.hand(vantage)
        bob.battlefield("Island", giant)
        bob.hand(unsummon)
        alice.casts(vantage, targets = listOf(bear, giant))
        alice.passes()
        bob.casts(unsummon, target = bear)
        resolveAll()
        expect {
            alice.hand has bear
            alice.graveyard has vantage
            giant.view.obj?.damage shouldBe 0
        }
    }

    // CR 608.2b: with the other target gone the pump still happens
    @Test
    fun theShooterIsPumpedWithoutTheOtherTarget() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", bear)
        alice.hand(vantage)
        bob.battlefield("Island", giant)
        bob.hand(unsummon)
        alice.casts(vantage, targets = listOf(bear, giant))
        alice.passes()
        bob.casts(unsummon, target = giant)
        resolveAll()
        expect {
            bob.hand has giant
            bear.power shouldBe 3
        }
    }

    // CR 603.7c, 603.7d: the caster gets the token, whoever controlled the creature
    @Test
    fun theFlareLeavesAHorrorWhenTheCreatureDies() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(flare, shock)
        carol.battlefield(bear)
        alice.casts(flare, target = bear)
        resolveAll()
        expect { bear.power shouldBe 3 }
        alice.casts(shock, target = bear)
        resolveAll()
        expect {
            carol.graveyard has bear
            alice.battlefield has horror
            horror.power shouldBe 3
            horror.toughness shouldBe 2
            horror.colors shouldBe emptyList()
        }
    }

    // CR 603.7b, 514.2: "this turn" is over
    @Test
    fun theFlareForgetsTheCreatureNextTurn() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(flare, shock)
        bob.battlefield(bear)
        libraries(listOf(alice, bob))
        alice.casts(flare, target = bear)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        alice.casts(shock, target = bear)
        resolveAll()
        expect {
            bob.graveyard has bear
            alice.battlefield lacks horror
        }
    }

    // ---- Costs

    /** Bob, with [lands] Mountains, casts the Shock at Alice; she sacrifices her Drifter, a 2/2 since the Geist came, in response. */
    private fun Scenario.drifterAnswersAShock(lands: Int) {
        alice.battlefield("Island", drifter)
        alice.hand(geist)
        bob.battlefield(*Array(lands) { "Mountain" })
        bob.hand(shock)
        alice.casts(geist)
        resolveAll()
        expect { drifter.power shouldBe 2 }
        alice.passes()
        bob.casts(shock, target = "alice")
        bob.passes()
        alice.activates(drifter, target = shock)
        expect { alice.graveyard has drifter }
        playOut()
    }

    // CR 608.2h: X is the 2 power it last had, so one land left doesn't pay
    @Test
    fun theDriftersPriceIsItsLastPower() = scenario {
        drifterAnswersAShock(lands = 2)
        expect {
            alice.life shouldBe 20
            bob.graveyard has shock
            card("Mountain", 1).tapped shouldBe false
        }
    }

    // CR 118.12a: the spell's controller pays 2 and it resolves
    @Test
    fun theDriftersPriceCanBePaid() = scenario {
        drifterAnswersAShock(lands = 3)
        expect {
            alice.life shouldBe 18
            (0..2).all { card("Mountain", it).tapped } shouldBe true
        }
    }

    // CR 602.1a, 603.2: the creature card is exiled as a cost, and the token entering pumps the Hallower
    @Test
    fun theHallowerMakesASpiritOfACreatureCard() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", hallower)
        alice.graveyard(bear, shock)
        alice.activates(hallower)
        expect {
            alice.exile has bear
            alice.graveyard has shock
        }
        resolveAll()
        expect {
            "Spirit Token" hasKeyword Keyword.Flying.kind
            hallower.power shouldBe 3
            hallower.toughness shouldBe 4
        }
    }

    // CR 602.2b, 601.2h: with no creature card there the cost can't be paid
    @Test
    fun theHallowerNeedsACreatureCard() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", hallower)
        alice.graveyard(shock)
        assertFailsWith<IllegalArgumentException> { alice.activates(hallower) }
    }

    // CR 611.2c, 702.12b: its controller's creatures there as it resolves survive lethal damage; one that comes later doesn't have it
    @Test
    fun theShadesSacrificeSavesTheOthers() = scenario {
        alice.battlefield("Island", shade, bear)
        alice.hand(otter)
        bob.battlefield("Mountain", ogre)
        bob.hand(shock)
        alice.passes()
        bob.casts(shock, target = bear)
        bob.passes()
        alice.activates(shade)
        resolveAll()
        alice.casts(otter)
        resolveAll()
        expect {
            alice.graveyard has shade
            bear.zone shouldBe Zone.Battlefield
            bear.view.obj?.damage shouldBe 2
            bear hasKeyword Keyword.Indestructible.kind
            otter lacksKeyword Keyword.Indestructible.kind
            ogre lacksKeyword Keyword.Indestructible.kind
        }
    }

    // CR 602.5b, 611.2c: itself and the other Vampires, once on each turn, an opponent's turn being another one
    @Test
    fun theDamnedFeedsOnceEachTurn() = scenario {
        alice.battlefield(damned, vampire, bear)
        alice.hand(otter, mouse, frog)
        libraries(listOf(alice, bob))
        alice.activates(damned, choosing = listOf(otter))
        resolveAll()
        expect {
            alice.graveyard has otter
            damned.power shouldBe 3
            vampire.power shouldBe 3
            vampire.toughness shouldBe 2
            bear.power shouldBe 2
        }
        assertFailsWith<IllegalArgumentException> { alice.activates(damned, choosing = listOf(mouse)) }
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        alice.activates(damned, choosing = listOf(mouse))
        resolveAll()
        expect {
            damned.power shouldBe 3
            alice.graveyard has mouse
        }
    }
}
