package arcanum.engine.sets.m20

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import kotlin.test.Test

/** M20 chunk 01, played: Auras that give the enchanted creature an ability, a combat rule, or a return when it dies. */
class M20Chunk01EnchantScenariosTest {
    private val glovesOfDawn = Cards.invent("Gloves of Dawn", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +0/+2 and assigns combat damage equal to its toughness rather than its power.
        Enchanted creature has "{2}{W}: Untap this creature."
    """)
    private val toughShell = Cards.invent("Tough Shell", "{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +0/+2 and has "{T}: Draw a card, then discard a card."
    """)
    private val profaneContract = Cards.invent("Profane Contract", "{2}{B}", "Enchantment — Aura", """
        Enchant creature
        When enchanted creature dies, return that card to the battlefield under your control with a +1/+1 counter on it.
    """)
    private val bear = Cards.invent("Reedmarsh Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wall = Cards.invent("Gravel Wall", "{1}{W}", "Creature — Wall", "", "0/3")
    private val slay = Cards.invent("Ruinous Decree", "{B}", "Instant", "Destroy target creature.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 613.4c (+0/+2), 510.1c: a 0/3 wall enchanted is 0/5 and deals 5 combat damage; CR 602.2: the granted ability untaps it after attacking
    @Test
    fun glovesMakeAWallHitForItsToughnessAndUntapIt() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", wall)
        alice.hand(glovesOfDawn)
        alice.casts(glovesOfDawn, target = wall)
        allPass()
        expect {
            card(wall).power shouldBe 0
            card(wall).toughness shouldBe 5
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wall)
        advanceTo(TurnStep.CombatDamage)
        allPass()
        expect {
            bob.life shouldBe 15
            card(wall).tapped shouldBe true
        }
        alice.activates(wall)
        allPass()
        expect { card(wall).tapped shouldBe false }
    }

    // CR 510.1c: without the Aura the same creature deals its power, so the damage comes from the Aura alone
    @Test
    fun aWallWithoutTheAuraDealsNoDamage() = scenario {
        alice.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wall)
        advanceTo(TurnStep.CombatDamage)
        allPass()
        expect { bob.life shouldBe 20 }
    }

    // CR 113.10, 602.5a: the granted loot taps the enchanted creature and draws, then discards
    @Test
    fun shellLetsTheEnchantedCreatureLoot() = scenario {
        alice.battlefield("Island", bear)
        alice.hand(toughShell, "Mountain")
        alice.library("Forest")
        alice.casts(toughShell, target = bear)
        allPass()
        alice.activates(bear)
        allPass()
        alice.chooses("Mountain")
        allPass()
        expect {
            card(bear).tapped shouldBe true
            card(bear).toughness shouldBe 4
            alice.hand has "Forest"
            alice.graveyard has "Mountain"
        }
    }

    // CR 603.10a, 110.2, 122.6: an opponent's creature that dies comes back under the Aura's controller with a +1/+1 counter; the Aura stays in the graveyard
    @Test
    fun contractTakesTheOpponentsCreatureWithACounter() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", profaneContract)
        bob.battlefield(bear)
        attach(profaneContract, bear)
        alice.hand(slay)
        alice.casts(slay, target = bear)
        allPass()
        allPass()
        expect {
            alice.battlefield has bear
            bob.battlefield lacks bear
            card(bear).counters(p1p1) shouldBe 1
            card(bear).power shouldBe 3
            alice.graveyard has profaneContract
        }
    }
}
