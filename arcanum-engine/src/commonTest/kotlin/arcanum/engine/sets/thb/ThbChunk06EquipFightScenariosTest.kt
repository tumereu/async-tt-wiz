package arcanum.engine.sets.thb

import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test

/** Chunk 6a of THB, Equip and Fight: a granted trigger on a deathtouch creature blocking or being blocked by the equipped creature, an
 * Equipment sacrificed to make the creature it equipped unblockable (and sacrificed later), a fight on another creature becoming the
 * target of a named land's ability, a Saga chapter counting its lore counters, a creature's combat damage prevented into counters, an
 * exile replacement for creatures this creature damaged, and life equal to the mana value of a card put on top of the library. */
class ThbChunk06EquipFightScenariosTest {
    private val buckler = Cards.invent("Thb Gorgon-Glass Buckler", "{2}", "Artifact — Equipment", """
        Equipped creature gets +0/+2 and has hexproof and "Whenever a creature with deathtouch blocks or becomes blocked by this creature, destroy that creature."
        Equip {2}
    """.trimIndent())
    private val pinions = Cards.invent("Thb Pinions of Folly", "{2}", "Artifact — Equipment", """
        Equipped creature has flying.
        Sacrifice Thb Pinions of Folly: Equipped creature can't be blocked this turn. Sacrifice it at the beginning of the next end step.
        Equip {1}
    """.trimIndent())
    private val taurus = Cards.invent("Thb Labyrinth-Warden Taurus", "{3}{R}", "Creature — Minotaur Warrior", """
        {1}: Thb Labyrinth-Warden Taurus gets +1/-1 until end of turn.
        Whenever another creature becomes the target of an ability of a land you control named Maze of Skophos, you may have Thb Labyrinth-Warden Taurus fight that creature.
    """.trimIndent(), "3/4")
    private val maze = Cards.invent("Maze of Skophos", null, "Land", "{T}: Tap target creature.")
    private val conquest = Cards.invent("Thb The Conquest of Kalliax", "{2}{R}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after IV.)
        I, II, III — Until end of turn, target creature gains trample and gets +X/+0, where X is the number of lore counters on this Saga.
        IV — Target creature you control fights up to one target creature you don't control.
    """.trimIndent())
    private val hydra = Cards.invent("Thb Brassplate Hydra", "{3}{G}{G}", "Creature — Hydra",
        "If a creature would deal combat damage to Thb Brassplate Hydra, prevent that damage and put a +1/+1 counter on Thb Brassplate Hydra.", "5/5")
    private val seer = Cards.invent("Thb Cinderbrand Seer", "{1}{R}", "Creature — Human Shaman", """
        {1}{R}: This creature gets +1/+0 until end of turn.
        If a creature dealt damage by this creature this turn would die, exile it instead.
    """.trimIndent(), "2/2")
    private val lorekeeper = Cards.invent("Thb Lorekeeper of the Hoof-Band", "{3}{W}", "Creature — Centaur Advisor",
        "When Thb Lorekeeper of the Hoof-Band enters, you may put target enchantment card from your graveyard on top of your library. If you do, you gain life equal to its mana value.",
        "3/4")
    private val ward = Cards.invent("Thb Hoof-Band Ward", "{1}{W}{W}", "Enchantment", "Thb Hoof-Band Ward enters tapped.")
    private val viper = Cards.invent("Thb Deathtouch Viper", "{1}{B}", "Creature — Snake", "Deathtouch", "1/1")
    private val asp = Cards.invent("Thb Deathtouch Asp", "{1}{B}", "Creature — Snake", "Deathtouch", "1/1")
    private val bear = Cards.invent("Thb Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val jolt = Cards.invent("Thb Spark Jolt", "{R}", "Instant", "Thb Spark Jolt deals 2 damage to target creature.")

    // CR 509.3b, 509.3d: a deathtouch creature blocking the equipped creature is destroyed before combat damage; the creature without
    // deathtouch isn't (CR 702.2b: the equipped creature survives)
    @Test
    fun bucklerDestroysADeathtouchBlocker() = scenario(players = 3) {
        alice.battlefield(bear, buckler)
        attach(buckler, bear)
        bob.battlefield(viper, ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(viper to bear, ogre to bear)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has viper
            alice.battlefield has bear
            bear.toughness shouldBe 4
        }
    }

    // CR 509.3d: a deathtouch attacker blocked by the equipped creature is destroyed; "that creature" is the attacker, not the equipped one
    @Test
    fun bucklerDestroysADeathtouchAttackerItBlocks() = scenario {
        alice.battlefield(bear, buckler)
        attach(buckler, bear)
        bob.battlefield(asp)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(asp)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(bear to asp)
        playOut()
        expect {
            bob.graveyard has asp
            alice.battlefield has bear
        }
    }

    // CR 608.2h: the creature it was attached to when sacrificed can't be blocked this turn; CR 603.7c: that creature is sacrificed at
    // the beginning of the end step
    @Test
    fun pinionsMakeTheEquippedCreatureUnblockableThenSacrificeIt() = scenario {
        alice.battlefield(bear, pinions)
        attach(pinions, bear)
        alice.activates(pinions)
        playOut()
        expect {
            alice.graveyard has pinions
            bear hasMechanic { it == Mechanic.CantBeBlocked }
            bear lacksKeyword arcanum.api.Keyword.Flying.kind
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.graveyard has bear }
    }

    // CR 115.10, 701.14a: the land's ability targets Bob's creature; the Taurus may fight it, and does
    @Test
    fun taurusFightsTheCreatureTheMazeTargets() = scenario(players = 3) {
        alice.battlefield(taurus, maze)
        bob.battlefield(bear)
        alice.activates(maze, target = bear)
        playOut()
        expect {
            bob.graveyard has bear
            taurus.view.obj?.damage shouldBe 2
        }
    }

    // CR 603.2: another player's land of that name, or an ability of something else, doesn't trigger it
    @Test
    fun taurusIgnoresAnotherPlayersMaze() = scenario(players = 3) {
        alice.battlefield(taurus)
        carol.battlefield(maze)
        bob.battlefield(bear)
        turn(priority = carol)
        carol.activates(maze, target = bear)
        playOut()
        expect {
            bob.battlefield has bear
            taurus.view.obj?.damage shouldBe 0
        }
    }

    // CR 714.2b, 608.2h: chapter II counts two lore counters as it resolves
    @Test
    fun conquestChapterTwoGivesPlusTwoAndTrample() = scenario {
        alice.battlefield(bear)
        loreChapter(conquest, 2)
        playOut(bear)
        expect {
            bear.power shouldBe 4
            bear hasKeyword arcanum.api.Keyword.Trample.kind
        }
    }

    // CR 615.1a, 615.5: a blocking creature's combat damage to the Hydra is prevented and becomes a +1/+1 counter; the Hydra's damage kills it
    @Test
    fun hydraTurnsCombatDamageIntoACounter() = scenario {
        alice.battlefield(hydra)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hydra)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to hydra)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has ogre
            hydra.view.obj?.damage shouldBe 0
            hydra.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            hydra.power shouldBe 6
        }
    }

    // CR 615.1a: only combat damage from a creature: a spell's 2 damage is dealt and gives no counter
    @Test
    fun hydraTakesNoncombatDamage() = scenario {
        alice.battlefield(hydra, "Mountain")
        alice.hand(jolt)
        alice.casts(jolt, target = hydra)
        playOut()
        expect {
            hydra.view.obj?.damage shouldBe 2
            hydra.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
        }
    }

    // CR 614.1a, 700.4: a creature the Seer damaged this turn is exiled instead of dying; one damaged only by a spell dies as usual
    @Test
    fun seerExilesWhatItDamaged() = scenario {
        alice.battlefield(seer, "Mountain")
        alice.hand(jolt)
        bob.battlefield(bear, viper)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(seer)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to seer)
        advanceTo(TurnStep.EndOfCombat)
        alice.casts(jolt, target = viper)
        playOut()
        expect {
            bob.exile has bear
            bob.graveyard has viper
        }
    }

    // CR 603.5, 608.2h: the card goes on top of the library and Alice gains its mana value, 3
    @Test
    fun lorekeeperPutsTheEnchantmentBackAndGainsItsManaValue() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(lorekeeper)
        alice.graveyard(ward)
        alice.library("Island")
        alice.casts(lorekeeper)
        playOut(ward)
        expect {
            alice.library.names.first() shouldBe ward
            alice.life shouldBe 23
        }
    }
}
