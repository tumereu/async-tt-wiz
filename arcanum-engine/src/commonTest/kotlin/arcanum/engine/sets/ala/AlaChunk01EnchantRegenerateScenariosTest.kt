package arcanum.engine.sets.ala

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.Engine
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** ALA chunk 01: Auras (a dead creature's toughness, three basic land types, no untapping), a token for a creature a spell's damage was dealt to, regeneration. */
class AlaChunk01EnchantRegenerateScenariosTest {
    private val skeleton = "Skeleton Token"

    private val ogre = Cards.invent("Dustmarsh Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val ox = Cards.invent("Dustmarsh Ox", "{4}{G}", "Creature — Ox", "", "4/7")
    private val guard = Cards.invent("Dustmarsh Guard", "{2}{W}", "Creature — Soldier",
        "All damage that would be dealt to you and other permanents you control is dealt to this creature instead.", "0/3")
    private val relic = Cards.invent("Dustmarsh Relic", "{2}", "Artifact", "{T}: You gain 1 life.")
    private val quarry = Cards.invent("Dustmarsh Quarry", null, "Land", "{T}: Add {C}{C}.")
    private val doom = Cards.invent("Dustmarsh Doom", "{B}", "Instant", "Destroy target permanent.")
    private val wither = Cards.invent("Dustmarsh Wither", "{B}", "Instant", "Target creature gets -9/-9 until end of turn.")
    private val growth = Cards.invent("Dustmarsh Growth", "{G}", "Instant", "Target creature gets +2/+2 until end of turn.")
    private val voyage = Cards.invent("Dustmarsh Voyage", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val shield = Cards.invent("Dustmarsh Shield", "{W}", "Instant", "Prevent the next 3 damage that would be dealt to target creature this turn.")

    private val curse = Cards.invent("Gravewasp Curse", "{1}{B}", "Enchantment — Aura",
        "Enchant creature\nWhen enchanted creature dies, that creature's controller loses life equal to its toughness.")
    private val meadow = Cards.invent("Threefold Meadow", "{G}", "Enchantment — Aura", "Enchant land\nEnchanted land is a Mountain, Forest, and Plains.")
    private val shroud = Cards.invent("Slumber Shroud", "{4}{U}", "Enchantment — Aura",
        "Enchant artifact or creature\nEnchanted permanent doesn't untap during its controller's untap step.")
    private val bare = Cards.invent("Bare the Bones", "{4}{R}", "Instant",
        "Bare the Bones deals 3 damage to target creature. When a creature dealt damage this way dies this turn, create a 1/1 black Skeleton creature token " +
            "with \"{B}: Regenerate this token.\"")
    private val mender = Cards.invent("Brass Mender", "{1}{W}", "Artifact Creature — Human Artificer", "{W}, {T}: Regenerate target artifact.", "1/2")

    private fun Scenario.libraries() = listOf(alice, bob).forEach { it.library(*Array(6) { "Plains" }) }
    private fun Scenario.skeletons(): Int = state.battlefield.count { view()[it]?.name == skeleton }

    // ---- When enchanted creature dies, that creature's controller loses life equal to its toughness.

    // CR 603.10a, 608.2h: whoever controlled it as it died, neither its owner (Carol) nor the Aura's controller (Alice); its toughness as it last was; returned to
    // hand it didn't die (CR 700.4); a toughness below 0 loses nothing (CR 107.1b)
    @Test
    fun itsLastControllerLosesItsLastToughness() {
        for ((how, lost) in listOf(listOf(doom) to 3, listOf(growth, doom) to 5, listOf(voyage) to 0, listOf(wither) to 0)) scenario(players = 3) {
            alice.battlefield(curse)
            carol.battlefield(ogre)
            effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(ogre), duration = Duration.Indefinitely)
            attach(curse, ogre)
            alice.hand(*how.toTypedArray())
            for (spell in how) {
                alice.castsWithoutCosts(spell, target = ogre)
                playOut()
            }
            assertEquals(listOf(20, 20 - lost, 20), listOf(alice, bob, carol).map { it.life }, "$how")
            expect { curse.zone shouldBe Zone.Graveyard }
        }
    }

    // ---- Enchanted land is a Mountain, Forest, and Plains.

    // CR 305.7, 305.6: an opponent's land loses its own ability and has one for each new type, for its controller; without the Aura it is what it was
    @Test
    fun theThreeTypesReplaceTheLandsOwn() {
        for (color in listOf("R", "G", "W")) scenario {
            turn(number = 2, active = bob)
            alice.battlefield(meadow)
            alice.hand(doom)
            bob.battlefield(quarry)
            val payoff = Cards.invent("Dustmarsh Payoff $color", "{$color}", "Creature — Scout", "", "1/1")
            bob.hand(payoff)
            attach(meadow, quarry)
            expect { quarry.subtypes.toSet() shouldBe setOf("Mountain", "Forest", "Plains").map { Subtype(it) }.toSet() }
            bob.casts(payoff, paying = listOf("$quarry:$color"))
            playOut()
            expect { bob.battlefield has payoff }
            alice.castsWithoutCosts(doom, target = meadow)
            playOut()
            expect { quarry.subtypes shouldBe emptyList() }
        }
    }

    // CR 305.7: a basic Island is no longer an Island, makes no blue mana, and is still basic
    @Test
    fun anIslandIsNoIslandAnyMore() = scenario {
        alice.battlefield(meadow, "Island")
        alice.hand(voyage, growth)
        bob.battlefield(ogre)
        attach(meadow, "Island")
        expect {
            "Island".subtypes.toSet() shouldBe setOf("Mountain", "Forest", "Plains").map { Subtype(it) }.toSet()
            assertTrue("Island".view.characteristics!!.supertypes.contains(Supertype.Basic))
        }
        assertEquals(listOf(card(growth)), Engine.options(state, alice.id).filterIsInstance<Input.Cast>().map { it.card })
    }

    // ---- Enchanted permanent doesn't untap during its controller's untap step.

    // CR 502.3: a noncreature artifact too; its controller's other permanents untap
    @Test
    fun theShroudKeepsAnArtifactTapped() = scenario {
        libraries()
        alice.battlefield(shroud)
        bob.battlefield(relic, ogre, tapped = true)
        attach(shroud, relic)
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            relic.tapped shouldBe true
            ogre.tapped shouldBe false
        }
    }

    // ---- When a creature dealt damage this way dies this turn

    // CR 603.7a, 603.7d, 701.19a: the spell's controller gets the Skeleton, which regenerates
    @Test
    fun theDeadOgreLeavesASkeletonThatRegenerates() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(bare, doom)
        bob.battlefield(ogre)
        alice.castsWithoutCosts(bare, target = ogre)
        playOut()
        expect {
            bob.graveyard has ogre
            alice.battlefield has skeleton
        }
        alice.activates(skeleton)
        playOut()
        alice.castsWithoutCosts(doom, target = skeleton)
        playOut()
        expect {
            alice.battlefield has skeleton
            skeleton.tapped shouldBe true
        }
    }

    // CR 603.7c, 514.2: dying later this turn, whatever kills it, but not next turn
    @Test
    fun dyingLaterThisTurnCountsNextTurnDoesnt() {
        for (sameTurn in listOf(true, false)) scenario {
            libraries()
            alice.hand(bare, doom)
            bob.battlefield(ox)
            alice.castsWithoutCosts(bare, target = ox)
            playOut()
            assertEquals(0, skeletons())
            if (!sameTurn) advanceTo(TurnStep.Upkeep, turn = 2)
            alice.castsWithoutCosts(doom, target = ox)
            playOut()
            assertEquals(if (sameTurn) 1 else 0, skeletons())
        }
    }

    // CR 615.1a, 608.2c: the damage all prevented, the creature wasn't dealt damage this way
    @Test
    fun preventedDamageLeavesNoSkeleton() = scenario {
        alice.hand(shield, bare, doom)
        bob.battlefield(ogre)
        alice.castsWithoutCosts(shield, target = ogre)
        playOut()
        alice.castsWithoutCosts(bare, target = ogre)
        playOut()
        alice.castsWithoutCosts(doom, target = ogre)
        playOut()
        expect { bob.graveyard has ogre }
        assertEquals(0, skeletons())
    }

    // CR 614.9, 608.2c: the damage dealt to another creature instead: that one's death counts, the target's doesn't
    @Test
    fun redirectedDamageCountsWhereItWasDealt() {
        for (targetDies in listOf(false, true)) scenario {
            alice.hand(growth, bare, doom)
            bob.battlefield(ogre, guard)
            if (targetDies) {
                alice.castsWithoutCosts(growth, target = guard)
                playOut()
            }
            alice.castsWithoutCosts(bare, target = ogre)
            playOut()
            expect { bob.battlefield has ogre }
            if (targetDies) {
                alice.castsWithoutCosts(doom, target = ogre)
                playOut()
                expect { bob.battlefield has guard }
            } else expect { bob.graveyard has guard }
            assertEquals(if (targetDies) 0 else 1, skeletons())
        }
    }

    // ---- Regenerate target artifact.

    // CR 701.19a: a noncreature artifact is tapped and stays; the shield is used up
    @Test
    fun theMenderRegeneratesANoncreatureArtifact() = scenario {
        alice.battlefield(mender, relic, "Plains")
        alice.hand(doom, doom)
        alice.activates(mender, target = relic)
        playOut()
        alice.castsWithoutCosts(doom, target = relic)
        playOut()
        expect {
            alice.battlefield has relic
            relic.tapped shouldBe true
        }
        alice.castsWithoutCosts(doom, target = relic)
        playOut()
        expect { alice.graveyard has relic }
    }
}
