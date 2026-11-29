package arcanum.engine.sets.afr

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/**
 * AFR chunk 06: pack tactics (the total power of the creatures you attacked with, as they were declared), an Aura whose -2/-2 becomes -5/-5
 * once you've completed a dungeon, an Aura that taps and silences only a red creature, an Aura that turns a permanent into a Treasure, and a
 * creature that becomes only a Werewolf. Invented cards with the real cards' oracle text.
 */
class AfrChunk06PackTacticsAndAurasScenariosTest {
    private val stalker = Cards.invent("Gnoll Packstalker", "{1}{G}", "Creature — Gnoll",
        "Pack tactics — Whenever Gnoll Packstalker attacks, if you attacked with creatures with total power 6 or greater this combat, put a +1/+1 counter on Gnoll Packstalker.",
        "2/2")
    private val ox = Cards.invent("Afr06 Burly Ox", "{2}{G}", "Creature — Ox", "", "4/4")
    private val bear = Cards.invent("Afr06 Hill Bear", "{1}{G}", "Creature — Bear", "", "3/3")
    private val drake = Cards.invent("Afr06 Ember Drake", "{1}{R}", "Creature — Drake", "Flying", "2/2")
    private val hex = Cards.invent("Afr06 Sapping Hex", "{B}", "Instant", "Target creature gets -3/-0 until end of turn.")
    private val jolt = Cards.invent("Afr06 Quick Jolt", "{R}", "Instant", "Afr06 Quick Jolt deals 4 damage to any target.")
    private val plummet = Cards.invent("Plummet Hex", "{2}{B}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, venture into the dungeon. (Enter the first room or advance to the next room.)
        Enchanted creature gets -2/-2. It gets -5/-5 instead as long as you've completed a dungeon.
    """.trimIndent())
    private val frostbeam = Cards.invent("Frostbeam Shackle", "{1}{U}", "Enchantment — Aura", """
        Flash
        Enchant creature
        When this Aura enters, if enchanted creature is red, tap it.
        As long as enchanted creature is red, it loses all abilities.
        Enchanted creature doesn't untap during its controller's untap step.
    """.trimIndent())
    private val prison = Cards.invent("Treasure Prison", "{2}{W}", "Enchantment — Aura", """
        Enchant nonland permanent
        Enchanted permanent is a Treasure artifact with "{T}, Sacrifice this artifact: Add one mana of any color," and it loses all other abilities. (If it was a creature, it's no longer a creature.)
    """.trimIndent())
    private val alpha = Cards.invent("Pack Alpha Werewolf", "{G}{G}", "Creature — Human Werewolf", """
        {3}{G}: Until end of turn, this creature has base power and toughness 5/3, gains trample, and is a Werewolf.
    """.trimIndent(), "3/3")

    // CR 603.4, 508.1k: 2 + 4 attacking two different opponents is 6, so it triggers and resolves
    @Test
    fun packTacticsCountsEveryCreatureYouAttackedWith() = scenario(players = 3) {
        alice.battlefield(stalker, ox)
        advanceTo(TurnStep.DeclareAttackers)
        perform(arcanum.engine.input.Input.DeclareAttackers(alice.id, listOf(
            arcanum.engine.input.Attack(card(stalker), arcanum.engine.state.TargetRef.Player(bob.id)),
            arcanum.engine.input.Attack(card(ox), arcanum.engine.state.TargetRef.Player(carol.id)))))
        resolveAll()
        expect { stalker.power shouldBe 3 }
    }

    // CR 603.4: 2 + 3 is less than 6: no trigger
    @Test
    fun packTacticsNeedsSixPower() = scenario {
        alice.battlefield(stalker, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(stalker, bear)
        resolveAll()
        expect { stalker.power shouldBe 2 }
    }

    // CR 603.4, 508.1k: the condition is about the power as attackers were declared, so shrinking one in response doesn't stop it
    @Test
    fun packTacticsResolvesAfterAnAttackerShrinks() = scenario {
        alice.battlefield(stalker, ox)
        bob.battlefield("Swamp")
        bob.hand(hex)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(stalker, ox)
        alice.passes()
        bob.casts(hex, target = ox)
        resolveAll()
        expect { ox.power shouldBe 1; stalker.power shouldBe 3 }
    }

    // CR 603.4, 508.1k: an attacker that died since it was declared still counts with its power as declared
    @Test
    fun packTacticsResolvesAfterAnAttackerDies() = scenario {
        alice.battlefield(stalker, ox)
        bob.battlefield("Mountain")
        bob.hand(jolt)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(stalker, ox)
        alice.passes()
        bob.casts(jolt, target = ox)
        resolveAll()
        expect { alice.graveyard has ox; stalker.power shouldBe 3 }
    }

    // CR 611.3a, 309.7: -2/-2 after the first room of a two-room dungeon; -5/-5 once it's completed, so the 4/4 dies
    @Test
    fun plummetHexGrowsOnceADungeonIsCompleted() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Plains")
        alice.hand(plummet, AfrDungeons.map)
        alice.outside(AfrDungeons.stair)
        bob.battlefield(ox)
        alice.casts(plummet, target = ox, paying = listOf("Swamp", "Swamp", "Swamp"))
        settleVenture(AfrDungeons.stair)
        expect { ox.power shouldBe 2; ox.toughness shouldBe 2 }
        alice.casts(AfrDungeons.map)
        settleVenture(AfrDungeons.stair)
        expect { bob.graveyard has ox }
    }

    // CR 603.4 (the enchanted creature is red: it's tapped), 613.1f (it loses flying while red)
    @Test
    fun frostbeamTapsAndSilencesARedCreature() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(frostbeam)
        bob.battlefield(drake)
        alice.casts(frostbeam, target = drake)
        resolveAll()
        expect { drake.tapped shouldBe true; drake lacksKeyword Keyword.Flying.kind }
    }

    // CR 603.4: a green creature isn't red, so the trigger doesn't tap it
    @Test
    fun frostbeamLeavesANonRedCreatureUntapped() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(frostbeam)
        bob.battlefield(bear)
        alice.casts(frostbeam, target = bear)
        resolveAll()
        expect { bear.tapped shouldBe false }
    }

    // CR 205.1a (only a Treasure artifact, no longer a creature), 613.1f: its controller can sacrifice it for mana
    @Test
    fun treasurePrisonTurnsACreatureIntoATreasure() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(prison)
        bob.battlefield(drake)
        alice.casts(prison, target = drake)
        resolveAll()
        expect {
            drake.types shouldBe listOf(CardType.Artifact)
            drake.subtypes shouldBe listOf(Subtype("Treasure"))
            drake lacksKeyword Keyword.Flying.kind
        }
        // CR 605.3a: a mana ability is activated while its controller has priority
        alice.passes()
        bob.activates(drake, color = arcanum.api.Color.Red)
        expect { bob.graveyard has drake; alice.graveyard has prison }
    }

    // CR 613.4b, 205.1a: base 5/3 with trample, and a Werewolf but no longer a Human
    @Test
    fun alphaBecomesOnlyAWerewolf() = scenario {
        alice.battlefield(alpha, "Forest", "Forest", "Forest", "Forest")
        alice.activates(alpha)
        resolveAll()
        expect {
            alpha.power shouldBe 5
            alpha.toughness shouldBe 3
            alpha hasKeyword Keyword.Trample.kind
            alpha.subtypes shouldBe listOf(Subtype("Werewolf"))
        }
    }
}
