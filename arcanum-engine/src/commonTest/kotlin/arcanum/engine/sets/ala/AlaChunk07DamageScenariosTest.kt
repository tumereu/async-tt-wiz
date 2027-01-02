package arcanum.engine.sets.ala

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ALA chunk 07 in play: the invented names carry the oracle text of Blightning, Blood Cultist, Bloodpyre Elemental, Branching Bolt, Exuberant
 * Firestoker, Hissing Iguanar, Naya Charm, Rockcaster Platoon, Vicious Shadows and Where Ancients Tread.
 */
class AlaChunk07DamageScenariosTest {
    private val ruin = Cards.invent("Blackfork Ruin", "{1}{B}{R}", "Sorcery",
        "Blackfork Ruin deals 3 damage to target player or planeswalker. That player or that planeswalker's controller discards two cards.")
    private val acolyte = Cards.invent("Scarletcup Acolyte", "{1}{B}{R}", "Creature — Human Wizard", """
        {T}: This creature deals 1 damage to target creature.
        Whenever a creature dealt damage by this creature this turn dies, put a +1/+1 counter on this creature.
    """, "1/1")
    private val gorepyre = Cards.invent("Gorepyre Elemental", "{4}{R}", "Creature — Elemental",
        "Sacrifice this creature: It deals 4 damage to target creature. Activate only as a sorcery.", "4/1")
    private val bolt = Cards.invent("Splitbough Bolt", "{1}{R}{G}", "Instant", """
        Choose one or both —
        • Splitbough Bolt deals 3 damage to target creature with flying.
        • Splitbough Bolt deals 3 damage to target creature without flying.
    """)
    private val emberkeeper = Cards.invent("Giddy Emberkeeper", "{2}{R}", "Creature — Human Druid Shaman", """
        At the beginning of your end step, if you control a creature with power 5 or greater, you may have this creature deal 2 damage to target player or planeswalker.
        {T}: Add {C}.
    """, "1/1")
    private val basker = Cards.invent("Spitting Basker", "{2}{R}", "Creature — Lizard",
        "Whenever another creature dies, you may have this creature deal 1 damage to target player or planeswalker.", "3/1")
    private val charm = Cards.invent("Sunwild Charm", "{R}{G}{W}", "Instant", """
        Choose one —
        • Sunwild Charm deals 3 damage to target creature.
        • Return target card from a graveyard to its owner's hand.
        • Tap all creatures target player controls.
    """)
    private val platoon = Cards.invent("Boulderhurl Platoon", "{5}{W}{W}", "Creature — Rhino Soldier",
        "{4}{G}: This creature deals 2 damage to each creature with flying and each player.", "5/7")
    private val gloom = Cards.invent("Gnashing Gloom", "{6}{R}", "Enchantment",
        "Whenever a creature dies, you may have this enchantment deal damage to target player equal to the number of cards in that player's hand.")
    private val stride = Cards.invent("Where Titans Stride", "{4}{R}", "Enchantment",
        "Whenever a creature you control with power 5 or greater enters, you may have this enchantment deal 5 damage to any target.")

    private val elf = Cards.invent("Ala07 Elf", "{G}", "Creature — Elf", "", "1/1")
    private val bear = Cards.invent("Ala07 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Ala07 Ox", "{1}{W}", "Creature — Ox", "", "1/4")
    private val ogre = Cards.invent("Ala07 Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val giant = Cards.invent("Ala07 Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val grower = Cards.invent("Ala07 Grower", "{3}{G}", "Creature — Beast", "This creature enters with four +1/+1 counters on it.", "1/1")
    private val hawk = Cards.invent("Ala07 Hawk", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val falcon = Cards.invent("Ala07 Falcon", "{1}{U}", "Creature — Bird", "Flying", "2/2")
    private val walker = Cards.invent("Ala07 Walker", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "3")
    private val hex = Cards.invent("Ala07 Hex", "{B}", "Instant", "Destroy target creature.")
    private val wrath = Cards.invent("Ala07 Wrath", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val wings = Cards.invent("Ala07 Wings", "{U}", "Instant", "Target creature gains flying until end of turn.")
    private val vigor = Cards.invent("Ala07 Vigor", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.libraries() = players.forEach { it.library("Plains", "Plains", "Plains") }

    private fun lands(name: String, count: Int) = Array(count) { name }

    private fun Scenario.canActivate(name: String, player: ScenarioPlayer = alice) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Blackfork Ruin (Blightning)

    // CR 608.2c: two cards in all, of the targeted player's choice
    @Test
    fun aTargetedPlayerDiscardsExactlyTwoCards() = scenario(players = 3) {
        alice.battlefield("Swamp", "Mountain", "Mountain")
        alice.hand(ruin)
        bob.hand(elf, ox)
        carol.hand(bear, ogre, giant, hawk, "Forest")
        alice.casts(ruin, target = "carol")
        resolveAll()
        decision<Decision.ChooseObjects>().let { assertEquals(listOf<Any?>(carol.id, 2, 2), listOf(it.player, it.min, it.max)) }
        carol.chooses(bear, giant)
        assertNull(pending)
        expect {
            stack.isEmpty()
            carol.life shouldBe 17
            carol.graveyard.names.toSet() shouldBe setOf(bear, giant)
            carol.hand.size shouldBe 3
            bob.hand.size shouldBe 2
        }
    }

    // CR 110.2, 608.2c: the planeswalker's controller discards, not its owner
    @Test
    fun aTargetedPlaneswalkersControllerDiscards() = scenario(players = 3) {
        alice.battlefield("Swamp", "Mountain", "Mountain")
        alice.hand(ruin)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 3))
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(walker), duration = Duration.Indefinitely)
        bob.hand(elf, ox, hawk)
        carol.hand(bear, ogre, giant)
        alice.casts(ruin, target = walker)
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(ogre, giant)
        assertNull(pending)
        expect {
            carol.hand.names shouldBe listOf(bear)
            bob.hand.size shouldBe 3
            listOf(bob.life, carol.life) shouldBe listOf(20, 20)
            bob.graveyard.names shouldBe listOf(walker)
        }
    }

    // ---- Scarletcup Acolyte (Blood Cultist)

    // CR 603.10a: dealt damage by it this turn, however the creature dies, and only this turn
    @Test
    fun theAcolyteGrowsWhenWhatItDamagedThisTurnDies() {
        scenario {
            alice.battlefield(acolyte)
            bob.battlefield(elf)
            alice.activates(acolyte, target = elf)
            playOut()
            expect { acolyte.counters(p1p1) shouldBe 1 }
        }
        for ((victim, later, grows) in listOf(Triple(ogre, false, 1), Triple(ogre, true, 0), Triple(ox, false, 0))) scenario {
            alice.battlefield(acolyte)
            alice.hand(hex)
            bob.battlefield(ogre, ox)
            libraries()
            alice.activates(acolyte, target = ogre)
            playOut()
            if (later) advanceTo(TurnStep.Upkeep, turn = 2)
            alice.castsWithoutCosts(hex, target = victim)
            playOut()
            expect {
                bob.graveyard has victim
                acolyte.counters(p1p1) shouldBe grows
            }
        }
    }

    // ---- Gorepyre Elemental (Bloodpyre Elemental)

    // CR 113.7a, 602.5d: sacrificed, it still deals the damage; not on another player's turn
    @Test
    fun theGorepyreSacrificesItselfAsASorcery() {
        scenario {
            alice.battlefield(gorepyre)
            bob.battlefield(ogre, giant)
            assertTrue(canActivate(gorepyre))
            alice.activates(gorepyre, target = ogre)
            expect { alice.graveyard has gorepyre }
            playOut()
            expect {
                bob.graveyard has ogre
                bob.battlefield has giant
            }
        }
        scenario {
            alice.battlefield(gorepyre)
            bob.battlefield(ogre)
            turn(number = 2, active = bob, priority = alice)
            assertEquals(false, canActivate(gorepyre))
        }
    }

    // ---- Splitbough Bolt (Branching Bolt)

    // CR 700.2d, 608.2b: both modes, or one; a creature that gains flying is no legal target of the second mode any more
    @Test
    fun theBoltSplitsOrNot() {
        scenario {
            alice.battlefield("Mountain", "Mountain", "Forest")
            alice.hand(bolt)
            bob.battlefield(hawk, bear, ox)
            alice.casts(bolt, modes = listOf(0, 1), targets = listOf(hawk, bear))
            resolveAll()
            expect {
                bob.graveyard.names.toSet() shouldBe setOf(hawk, bear)
                bob.battlefield.names shouldBe listOf(ox)
            }
        }
        scenario {
            alice.battlefield("Mountain", "Mountain", "Forest")
            alice.hand(bolt)
            bob.battlefield(hawk, bear, ox, "Island")
            bob.hand(wings)
            alice.casts(bolt, modes = listOf(1), target = bear)
            alice.passes()
            bob.casts(wings, target = bear)
            resolveAll()
            expect {
                stack.isEmpty()
                bob.battlefield.names.toSet() shouldBe setOf(hawk, bear, ox, "Island")
            }
        }
    }

    // ---- Giddy Emberkeeper (Exuberant Firestoker)

    // CR 603.4: with a power 5 creature of yours as your end step begins, and still as the ability resolves
    @Test
    fun theEmberkeeperNeedsAGiantTwice() {
        for (killed in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(emberkeeper, giant)
            bob.battlefield("Swamp")
            bob.hand(hex)
            advanceTo(TurnStep.End)
            targets("carol")
            if (killed) {
                alice.passes()
                bob.casts(hex, target = giant)
            }
            playOut()
            expect { carol.life shouldBe if (killed) 20 else 18 }
        }
        scenario {
            alice.battlefield(emberkeeper, ogre)
            bob.battlefield(giant)
            advanceTo(TurnStep.End)
            assertNull(pending)
            expect { stack.isEmpty() }
        }
    }

    // ---- Spitting Basker (Hissing Iguanar)

    // CR 603.10a: it sees the creatures that die together with it, not its own death
    @Test
    fun theBaskerSeesWhatDiesWithIt() {
        for (yes in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(basker, elf)
            alice.hand(wrath)
            bob.battlefield(bear)
            alice.castsWithoutCosts(wrath)
            playOut("carol", may = yes)
            expect {
                stack.isEmpty()
                alice.graveyard has basker
                carol.life shouldBe if (yes) 18 else 20
            }
        }
    }

    // CR 115.4, 120.3c
    @Test
    fun theBaskerSpitsAtAPlaneswalker() = scenario {
        alice.battlefield(basker)
        alice.hand(hex)
        bob.battlefield(bear)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 3))
        alice.castsWithoutCosts(hex, target = bear)
        playOut(walker)
        expect {
            walker.counters(CounterKind.Loyalty) shouldBe 2
            bob.life shouldBe 20
        }
    }

    // ---- Sunwild Charm (Naya Charm)

    // CR 400.3, 701.26a: any card of any graveyard to its owner's hand; only the target player's creatures are tapped
    @Test
    fun theCharmReturnsACardOrTapsOnePlayersCreatures() {
        for (mode in 1..2) scenario(players = 3) {
            alice.battlefield("Mountain", "Forest", "Plains", bear)
            alice.hand(charm)
            bob.battlefield(ogre)
            bob.graveyard(hex, giant)
            carol.battlefield(ox, hawk)
            alice.casts(charm, modes = listOf(mode), target = if (mode == 1) hex else "carol")
            resolveAll()
            expect {
                bob.hand.names shouldBe if (mode == 1) listOf(hex) else emptyList()
                listOf(bear, ogre, ox, hawk).filter { it.tapped } shouldBe if (mode == 1) emptyList() else listOf(ox, hawk)
            }
        }
    }

    // ---- Boulderhurl Platoon (Rockcaster Platoon)

    // CR 120.1: every player and every creature with flying, its controller's too
    @Test
    fun thePlatoonHitsFlyersAndPlayers() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 5), platoon, hawk)
        bob.battlefield(falcon, bear)
        alice.activates(platoon)
        playOut()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(18, 18, 18)
            alice.graveyard.names shouldBe listOf(hawk)
            bob.graveyard.names shouldBe listOf(falcon)
            bob.battlefield.names shouldBe listOf(bear)
        }
    }

    // ---- Gnashing Gloom (Vicious Shadows)

    // CR 608.2h: the hand as the ability resolves, one card fewer than as it triggered
    @Test
    fun theGloomCountsTheHandAsItResolves() = scenario(players = 3) {
        alice.battlefield(gloom, "Swamp")
        alice.hand(hex)
        bob.battlefield(bear, ox)
        carol.battlefield("Forest")
        carol.hand(vigor, "Plains", "Island")
        alice.casts(hex, target = bear)
        resolveAll()
        targets("carol")
        alice.passes()
        bob.passes()
        carol.casts(vigor, target = ox)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            carol.hand.size shouldBe 2
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 18)
        }
    }

    // ---- Where Titans Stride (Where Ancients Tread)

    // CR 603.6a, 614.12: power 5 as it enters, counters it enters with included, and only under your control
    @Test
    fun aTitanStridesInUnderYourControl() {
        val entering = listOf(Triple(giant, true, true), Triple(grower, true, true), Triple(ogre, true, false), Triple(giant, false, false))
        for ((creature, mine, triggers) in entering) scenario {
            alice.battlefield(stride)
            val caster = if (mine) alice else bob
            caster.hand(creature)
            caster.castsWithoutCosts(creature)
            playOut("bob")
            assertNull(pending)
            expect {
                caster.battlefield has creature
                bob.life shouldBe if (triggers) 15 else 20
            }
        }
    }
}
