package arcanum.engine.sets.jou

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test

/** JOU chunk 03: Auras that ask whether the enchanted creature is an enchantment, and one sacrificed for its trigger. */
class JouChunk03EnchantScenariosTest {
    private val panoply = Cards.invent("Panoply of the Starlit", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has double strike as long as it's an enchantment. Otherwise, prevent all damage that would be dealt by enchanted creature. (A creature with double strike deals both first-strike and regular combat damage.)
    """)
    private val infusion = Cards.invent("Starlit Infusion", "{2}{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2 as long as it's an enchantment. Otherwise, it gets -2/-2.
    """)
    private val will = Cards.invent("Will of the Flamecaller", "{R}", "Enchantment — Aura", """
        Enchant creature you control
        Enchanted creature gets +1/+1.
        Whenever enchanted creature deals combat damage to a player, you may sacrifice this Aura. If you do, destroy target artifact.
    """)
    private val ping = "{T}: This creature deals 1 damage to any target."
    private val starHound = Cards.invent("Jou3 Star Hound", "{1}{W}", "Enchantment Creature — Dog", "", "2/2")
    private val starPinger = Cards.invent("Jou3 Star Pinger", "{R}", "Enchantment Creature — Human", ping, "1/1")

    // CR 611.3a, 702.4b: an enchantment creature deals its damage twice, none of it prevented
    @Test
    fun anEnchantmentCreatureHasDoubleStrike() = scenario {
        alice.battlefield(starHound, panoply)
        attach(panoply, starHound)
        expect { starHound hasKeyword Keyword.DoubleStrike.kind }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(starHound)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
    }

    // CR 615.1: another creature deals no combat damage and has no double strike; damage dealt to it isn't prevented
    @Test
    fun anotherCreatureDealsNoCombatDamage() = scenario(players = 3) {
        alice.battlefield(Plain.ogre, panoply)
        attach(panoply, Plain.ogre)
        carol.battlefield(Plain.elf)
        expect { Plain.ogre lacksKeyword Keyword.DoubleStrike.kind }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(Plain.elf to Plain.ogre)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            Plain.elf.zone shouldBe Zone.Battlefield
            Plain.elf.view.obj?.damage shouldBe 0
            Plain.ogre.view.obj?.damage shouldBe 1
        }
    }

    private fun Scenario.pings(pinger: String) {
        alice.battlefield(panoply)
        bob.battlefield(pinger)
        attach(panoply, pinger)
        turn(number = 2, active = bob)
        bob.activates(pinger, target = "alice")
        playOut()
    }

    // CR 615.1: damage of its ability, which is no combat damage, is prevented too, and dealt to a player
    @Test
    fun itsAbilitysDamageIsPreventedToo() = scenario {
        pings(Plain.pinger)
        expect { alice.life shouldBe 20 }
    }

    // CR 611.3a: not that of an enchantment creature
    @Test
    fun anEnchantmentCreaturesAbilityDealsDamage() = scenario {
        pings(starPinger)
        expect { alice.life shouldBe 19 }
    }

    // CR 611.3a, 613.4c
    @Test
    fun theInfusionAsksWhetherTheCreatureIsAnEnchantment() {
        for ((creature, size) in listOf(starHound to 4, Plain.giant to 3)) scenario {
            alice.battlefield(creature, infusion)
            attach(infusion, creature)
            expect {
                creature.power shouldBe size
                creature.toughness shouldBe size
            }
        }
    }

    // CR 118.12, 603.3d: the Aura is sacrificed as the trigger resolves, and only then is the artifact destroyed; declined, both stay
    @Test
    fun theAuraIsSacrificedToDestroyTheArtifact() {
        for (may in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(Plain.bear, will)
            attach(will, Plain.bear)
            carol.battlefield(Plain.idol)
            hits(Plain.bear)
            playOut(Plain.idol, may = may)
            expect {
                bob.life shouldBe 17
                will.zone shouldBe if (may) Zone.Graveyard else Zone.Battlefield
                Plain.idol.zone shouldBe if (may) Zone.Graveyard else Zone.Battlefield
                Plain.bear.power shouldBe if (may) 2 else 3
            }
        }
    }
}
