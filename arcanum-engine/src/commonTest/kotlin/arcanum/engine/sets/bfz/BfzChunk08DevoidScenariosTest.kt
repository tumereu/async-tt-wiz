package arcanum.engine.sets.bfz

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/*
 * BFZ chunk 08: devoid cards (CR 702.114) that count, strengthen or are set off by colorless creatures and spells (CR 105.2c), and devoid spells.
 */
class BfzChunk08DevoidScenariosTest {
    private val brood = Cards.invent("Seething Brood", "{2}{R}", "Enchantment", """
        Devoid (This card has no color.)
        Whenever you cast a colorless spell, this enchantment deals 1 damage to any target.
    """)
    private val prickle = Cards.invent("Prickle Drone", "{2}{R}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {T}: This creature deals 1 damage to each opponent.
        Whenever you cast a colorless spell, untap this creature.
    """, "3/1")
    private val guide = Cards.invent("Wreckage Guide", "{2}{U}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
        Other colorless creatures you control get +1/+0.
    """, "3/2")
    private val flotsam = Cards.invent("Flotsam Drone", "{U}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
        When this creature dies, you may draw a card. If you do, discard a card.
    """, "1/1")
    private val glider = Cards.invent("Hushed Glider", "{3}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Flying
        Whenever this creature attacks, defending player loses 2 life.
    """, "0/4")
    private val sire = Cards.invent("Sire of Stillness", "{4}{U}{B}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        Whenever a land an opponent controls enters, that player exiles the top two cards of their library and you draw two cards.
    """, "5/7")
    private val slitherhide = Cards.invent("Slitherhide", "{3}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        This creature can't block.
        {1}{B}: Regenerate this creature. Activate only if you control another colorless creature.
    """, "4/3")
    private val horror = Cards.invent("Stifling Horror", "{2}{B}{B}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        Flying
        At the beginning of your upkeep, sacrifice a creature.
        Whenever you sacrifice a creature, draw a card.
    """, "4/3")
    private val wither = Cards.invent("Spell Wither", "{2}{U}", "Instant", """
        Devoid (This card has no color.)
        Counter target spell unless its controller pays {4}. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.
    """)
    private val surfeit = Cards.invent("Swarm Surfeit", "{2}{B}", "Sorcery", """
        Devoid (This card has no color.)
        Creatures you control get +2/+0 until end of turn. Colorless creatures you control also gain first strike until end of turn.
    """)
    private val drift = Cards.invent("Drift Drone", "{1}{U}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Other colorless creatures you control get +0/+1.
    """, "0/5")
    private val touch = Cards.invent("Touch of Nothing", "{2}{R}", "Sorcery", """
        Devoid (This card has no color.)
        Touch of Nothing deals 3 damage to any target. If a creature dealt damage this way would die this turn, exile it instead.
    """)
    private val turnAside = Cards.invent("Turn Aside the Mind", "{4}{R}", "Instant", """
        Devoid (This card has no color.)
        Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.
    """)
    private val amalgam = Cards.invent("Foul Amalgam", "{2}{R}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Foul Amalgam's power is equal to the number of colorless creatures you control.
        Trample
        Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
    """, "*/5")
    private val elk = Cards.invent("Cinderproof Elk", "{1}{W}", "Creature — Elk", "Protection from red", "2/2")

    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })
    private fun Scenario.priorityTo(player: ScenarioPlayer) { while (state.priority.holder != player.id) passPriority() }

    // ---- "Whenever you cast a colorless spell" (CR 105.2c, 603.2)

    // CR 702.114a: an artifact spell and a devoid spell trigger it, a green one doesn't
    @Test
    fun colorlessSpellsDealDamage() = listOf(Plain.idol to 19, drift to 19, Plain.bear to 20).forEach { (spell, life) ->
        scenario {
            alice.battlefield(brood)
            alice.lands("Forest", 2)
            alice.lands("Island", 2)
            alice.hand(spell)
            alice.casts(spell)
            playOut("bob")
            expect {
                spell.zone shouldBe Zone.Battlefield
                bob.life shouldBe life
            }
        }
    }

    // CR 603.2: an opponent's colorless spell is not yours
    @Test
    fun anOpponentsSpellDealsNothing() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(brood)
        bob.lands("Mountain", 5)
        bob.hand(Plain.idol)
        bob.casts(Plain.idol)
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect { Plain.idol.zone shouldBe Zone.Battlefield }
    }

    // CR 113.6: its ability works only on the battlefield, so its own casting doesn't trigger it
    @Test
    fun itsOwnCastingDealsNothing() = scenario {
        alice.lands("Mountain", 3)
        alice.hand(brood)
        alice.casts(brood)
        expect { stack.size shouldBe 1 }
    }

    // CR 120.3, 701.26b: 1 damage to each opponent; untapped as a colorless spell is cast, before it resolves (CR 603.3)
    @Test
    fun theDroneUntapsForAColorlessSpell() = scenario(players = 3) {
        alice.battlefield(prickle)
        alice.lands("Forest", 4)
        alice.hand(Plain.bear, Plain.idol)
        alice.activates(prickle)
        resolveAll()
        expect {
            prickle.tapped shouldBe true
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 19, 19)
        }
        alice.casts(Plain.bear)
        resolveAll()
        expect { prickle.tapped shouldBe true }
        alice.casts(Plain.idol)
        resolve()
        expect {
            prickle.tapped shouldBe false
            Plain.idol.zone shouldBe Zone.Stack
        }
    }

    // ---- Colorless creatures you control

    // CR 613.4c: each strengthens the other and an artifact creature, not itself, a green creature or an opponent's
    @Test
    fun otherColorlessCreaturesAreStronger() = scenario {
        alice.battlefield(guide, drift, Plain.golem, Plain.bear)
        bob.battlefield(prickle)
        expect {
            listOf(guide.power, guide.toughness) shouldBe listOf(3, 3)
            listOf(drift.power, drift.toughness) shouldBe listOf(1, 5)
            listOf(Plain.golem.power, Plain.golem.toughness) shouldBe listOf(4, 4)
            listOf(Plain.bear.power, Plain.bear.toughness) shouldBe listOf(2, 2)
            listOf(prickle.power, prickle.toughness) shouldBe listOf(3, 1)
        }
    }

    // CR 604.3, 702.114a: it counts itself on the battlefield; in the hand its power is defined too, without itself
    @Test
    fun theAmalgamCountsColorlessCreatures() = listOf(Zone.Battlefield to 3, Zone.Hand to 2).forEach { (zone, power) ->
        scenario {
            alice.battlefield(Plain.golem, drift, Plain.bear, Plain.idol)
            bob.battlefield(prickle)
            if (zone == Zone.Hand) alice.hand(amalgam) else alice.battlefield(amalgam)
            expect {
                amalgam.power shouldBe power
                if (zone == Zone.Battlefield) amalgam.toughness shouldBe 6
            }
        }
    }

    // CR 602.5b: only with another colorless creature of its controller's; itself, a green creature or an opponent's isn't enough
    @Test
    fun regeneratesOnlyBesideAnotherColorlessCreature() = listOf(true, false).forEach { another ->
        scenario {
            alice.battlefield(slitherhide, Plain.bear, Plain.idol)
            if (another) alice.battlefield(drift)
            alice.lands("Swamp", 2)
            bob.battlefield(Plain.golem)
            assertEquals(another, slitherhide in activatable())
        }
    }

    // CR 602.5b, 701.19a: asked only as it is activated; once regenerating, it stays, tapped, when it would be destroyed
    @Test
    fun regeneratesThoughTheOtherCreatureIsGone() = scenario {
        alice.battlefield(slitherhide, Plain.golem)
        alice.lands("Swamp", 4)
        alice.hand(Plain.doom, Plain.doom)
        alice.activates(slitherhide)
        alice.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        expect { Plain.golem.zone shouldBe Zone.Graveyard }
        alice.casts(Plain.doom, target = slitherhide)
        resolveAll()
        expect {
            slitherhide.zone shouldBe Zone.Battlefield
            slitherhide.tapped shouldBe true
        }
    }

    // CR 611.2c: every creature of yours gets +2/+0, the colorless ones first strike as well
    @Test
    fun onlyColorlessCreaturesGainFirstStrike() = scenario {
        alice.battlefield(Plain.golem, Plain.bear)
        alice.lands("Swamp", 3)
        alice.hand(surfeit)
        bob.battlefield(prickle)
        alice.casts(surfeit)
        resolveAll()
        expect {
            listOf(Plain.golem.power, Plain.bear.power, prickle.power) shouldBe listOf(5, 4, 3)
            Plain.golem hasKeyword Keyword.FirstStrike.kind
            Plain.bear lacksKeyword Keyword.FirstStrike.kind
            prickle lacksKeyword Keyword.FirstStrike.kind
        }
    }

    // ---- Triggers

    // CR 118.12, 608.2d: drawn first, then any card of the hand is discarded; without the draw nothing is
    @Test
    fun drawThenDiscardWhenItDies() = listOf(true, false).forEach { yes ->
        scenario {
            alice.battlefield(flotsam, "Mountain")
            alice.hand(Plain.shock, Plain.bear)
            alice.library("Island", "Swamp")
            alice.casts(Plain.shock, target = flotsam)
            resolveAll()
            decision<Decision.May>()
            playOut(Plain.bear, may = yes)
            expect {
                flotsam.zone shouldBe Zone.Graveyard
                alice.hand.names shouldBe listOf(if (yes) "Island" else Plain.bear)
                Plain.bear.zone shouldBe (if (yes) Zone.Graveyard else Zone.Hand)
            }
        }
    }

    // CR 508.5a: only the player it attacks
    @Test
    fun onlyTheAttackedPlayerLosesLife() = scenario(players = 3) {
        alice.battlefield(glider)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(glider, defender = "carol")
        resolveAll()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 18) }
    }

    // CR 603.6a: the player whose land entered exiles two cards, the Sire's controller draws two
    @Test
    fun theLandsControllerExilesTwoCards() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(sire)
        alice.library("Island", "Swamp", "Forest")
        bob.library(Plain.elf, Plain.elf)
        carol.hand("Plains")
        carol.library(Plain.ogre, Plain.idol, Plain.bear)
        carol.plays("Plains")
        resolveAll()
        expect {
            carol.exile.names.toSet() shouldBe setOf(Plain.ogre, Plain.idol)
            carol.library.names shouldBe listOf(Plain.bear)
            bob.exile.isEmpty()
            alice.hand.names.toSet() shouldBe setOf("Island", "Swamp")
        }
    }

    // CR 603.2, 609.3: its controller's land does nothing; one card left is exiled alone, and two cards are drawn all the same
    @Test
    fun ownLandsDoNothingAndAShortLibraryIsExiled() {
        scenario {
            alice.battlefield(sire)
            alice.hand("Plains")
            alice.plays("Plains")
            expect { stack.isEmpty() }
        }
        scenario {
            turn(number = 2, active = bob)
            alice.battlefield(sire)
            alice.library("Island", "Swamp", "Forest")
            bob.hand("Plains")
            bob.library(Plain.ogre)
            bob.plays("Plains")
            resolveAll()
            expect {
                bob.exile.names shouldBe listOf(Plain.ogre)
                alice.hand.size shouldBe 2
            }
        }
    }

    // CR 701.21a, 603.10a: a creature of its controller's choice; alone it sacrifices itself, and still sees that
    @Test
    fun aSacrificeEachUpkeepDrawsACard() = listOf(true, false).forEach { other ->
        scenario {
            alice.battlefield(horror)
            if (other) alice.battlefield(Plain.elf)
            alice.library("Island", "Swamp")
            bob.battlefield(Plain.bear)
            bob.library("Island", "Island")
            advanceTo(TurnStep.Upkeep, turn = 3)
            playOut(Plain.elf)
            expect {
                horror.zone shouldBe (if (other) Zone.Battlefield else Zone.Graveyard)
                alice.graveyard.names shouldBe listOf(if (other) Plain.elf else horror)
                alice.hand.names shouldBe listOf("Island")
                Plain.bear.zone shouldBe Zone.Battlefield
            }
        }
    }

    // ---- Devoid spells

    // CR 118.12a, 614.6: countered and exiled unless {4} is paid: when its controller won't, or can't
    @Test
    fun exiledUnlessItsControllerPays() = listOf(Triple(7, true, true), Triple(7, false, false), Triple(6, true, false)).forEach { (lands, pays, resolves) ->
        scenario {
            turn(number = 2, active = bob)
            alice.lands("Island", 3)
            alice.hand(wither)
            bob.lands("Mountain", lands)
            bob.hand(Plain.ogre)
            bob.casts(Plain.ogre)
            priorityTo(alice)
            alice.casts(wither, target = Plain.ogre)
            playOut(may = pays)
            expect {
                Plain.ogre.zone shouldBe (if (resolves) Zone.Battlefield else Zone.Exile)
                wither.zone shouldBe Zone.Graveyard
            }
        }
    }

    // CR 702.16b, 702.114a: a colorless spell with a red mana cost may target a creature with protection from red, which is exiled, not destroyed
    @Test
    fun protectionFromRedDoesntStopADevoidSpell() = scenario {
        alice.lands("Mountain", 3)
        alice.hand(touch)
        bob.battlefield(elk)
        alice.casts(touch, target = elk)
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(elk)
            bob.graveyard.isEmpty()
        }
    }

    // CR 506.4, 509.1a, 514.2: a stolen attacker leaves combat; untapped, it can block another one; its owner has it back after the turn
    @Test
    fun aStolenAttackerBlocks() = scenario {
        turn(number = 2, active = bob)
        alice.lands("Mountain", 5)
        alice.hand(turnAside)
        alice.library("Island", "Island")
        bob.battlefield(Plain.ogre, Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.ogre, Plain.bear)
        priorityTo(alice)
        alice.casts(turnAside, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.ogre.controller shouldBe alice.id
            Plain.ogre.tapped shouldBe false
            Plain.ogre hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(Plain.ogre to Plain.bear)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Battlefield
            alice.life shouldBe 20
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { Plain.ogre.controller shouldBe bob.id }
    }
}
