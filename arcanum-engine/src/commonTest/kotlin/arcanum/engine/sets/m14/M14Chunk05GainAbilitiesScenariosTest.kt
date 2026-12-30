package arcanum.engine.sets.m14

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.unblocked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Magic 2014 chunk 05 in play: the invented names carry the oracle text of Blur, Bonescythe, Galerider, Groundshaker, Manaweft, Sentinel,
 * Striking, Syphon and Thorncaster Sliver and Darksteel Forge.
 */
class M14Chunk05GainAbilitiesScenariosTest {
    private val hatchling = Cards.invent("Hatchling Sliver", "{1}", "Creature — Sliver", "", "1/1")
    private val heifer = Cards.invent("Pebbled Heifer", "{1}{G}", "Creature — Ox", "", "2/2")
    private val gear = Cards.invent("Idle Gearwork M14", "{1}", "Artifact")
    private val flywheel = Cards.invent("Idle Flywheel M14", "{1}", "Artifact")
    private val cog = Cards.invent("Cogwork Heifer M14", "{2}", "Artifact Creature — Ox", "", "2/2")
    private val raze = Cards.invent("Raze All Things", "{3}{W}{W}", "Sorcery", "Destroy all artifacts and creatures.")
    private val wither = Cards.invent("Withering Pall", "{1}{B}", "Sorcery", "All creatures get -1/-1 until end of turn.")

    private val racing = Cards.invent("Racing Sliver", "{2}{R}", "Creature — Sliver",
        "Sliver creatures you control have haste. (They can attack and {T} as soon as they come under your control.)", "2/2")
    private val scythelimb = Cards.invent("Scythelimb Sliver", "{3}{W}", "Creature — Sliver",
        "Sliver creatures you control have double strike. (They deal both first-strike and regular combat damage.)", "2/2")
    private val foundry = Cards.invent("Unbreaking Foundry", "{9}", "Artifact",
        "Artifacts you control have indestructible. (Effects that say \"destroy\" don't destroy them. Artifact creatures with indestructible can't be destroyed by damage.)")
    private val galesail = Cards.invent("Galesail Sliver", "{U}", "Creature — Sliver", "Sliver creatures you control have flying.", "1/1")
    private val tremorhide = Cards.invent("Tremorhide Sliver", "{6}{G}", "Creature — Sliver",
        "Sliver creatures you control have trample. (A creature with trample can deal excess combat damage to the player or planeswalker it's attacking.)", "5/5")
    private val manavein = Cards.invent("Manavein Sliver", "{1}{G}", "Creature — Sliver",
        "Sliver creatures you control have \"{T}: Add one mana of any color.\"", "1/1")
    private val sentry = Cards.invent("Sentry Sliver", "{1}{W}", "Creature — Sliver",
        "Sliver creatures you control have vigilance. (Attacking doesn't cause them to tap.)", "2/2")
    private val quickstab = Cards.invent("Quickstab Sliver", "{R}", "Creature — Sliver",
        "Sliver creatures you control have first strike. (They deal combat damage before creatures without first strike.)", "1/1")
    private val siphoning = Cards.invent("Siphoning Sliver", "{2}{B}", "Creature — Sliver",
        "Sliver creatures you control have lifelink. (Damage dealt by a Sliver creature you control also causes you to gain that much life.)", "2/2")
    private val barbcaster = Cards.invent("Barbcaster Sliver", "{4}{R}", "Creature — Sliver",
        "Sliver creatures you control have \"Whenever this creature attacks, it deals 1 damage to any target.\"", "2/2")

    /** Each Sliver shares its keyword with all of yours, itself included, while it's there; not with your other creatures or another's Slivers. */
    // CR 613.1f, 611.3a
    @Test
    fun yourSliversShareTheirKeywords() = scenario(players = 3) {
        val given = mapOf(racing to Keyword.Haste.kind, scythelimb to Keyword.DoubleStrike.kind, galesail to Keyword.Flying.kind,
            tremorhide to Keyword.Trample.kind, sentry to Keyword.Vigilance.kind, quickstab to Keyword.FirstStrike.kind,
            siphoning to Keyword.Lifelink.kind)
        alice.battlefield(heifer, manavein, *given.keys.toTypedArray())
        bob.battlefield(hatchling)
        expect {
            given.forEach { (giver, keyword) ->
                giver hasKeyword keyword
                manavein hasKeyword keyword
                heifer lacksKeyword keyword
                hatchling lacksKeyword keyword
            }
        }
        given.forEach { (giver, keyword) ->
            move(giver, Zone.Graveyard)
            expect { manavein lacksKeyword keyword }
        }
    }

    /** A Sliver that just came makes mana only once another gives it haste; tapped, it's Alice's mana of the colour she chooses. */
    // CR 302.6, 602.5a, 702.10c, 605.3b
    @Test
    fun aNewSliverTapsForManaOnlyWithHaste() = scenario {
        alice.battlefield(manavein)
        alice.battlefield(hatchling, sick = true)
        alice.hand(racing)
        assertFails { alice.activates(hatchling, color = Color.Blue) }
        move(racing, Zone.Battlefield)
        alice.activates(hatchling, color = Color.Blue)
        assertEquals(1, alice.pool.size)
        expect {
            hatchling.tapped shouldBe true
            manavein.tapped shouldBe false
        }
    }

    // CR 702.4b, 510.4: the Slivers deal damage in both steps, the Ox only in the second
    @Test
    fun sliversWithDoubleStrikeHitTwice() = scenario {
        alice.battlefield(scythelimb, hatchling, heifer)
        unblocked(hatchling, heifer)
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 19 }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
    }

    // CR 702.7c: the first strike it had is gone after it dealt damage, and it deals none in the second step
    @Test
    fun aSliverThatLosesFirstStrikeAfterItsDamageDealsNoMore() = scenario {
        alice.battlefield(quickstab, hatchling, heifer)
        unblocked(hatchling, heifer)
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 19 }
        move(quickstab, Zone.Graveyard)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 702.9b
    @Test
    fun flyingSliversArentBlockedFromTheGround() = scenario {
        alice.battlefield(galesail, hatchling, heifer)
        bob.battlefield(cog)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hatchling, heifer)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(cog to hatchling) }
        bob.blocks(cog to heifer)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 19 }
    }

    /** Your artifacts, the Foundry and an artifact creature too, survive "destroy"; toughness 0 still puts the creature into the graveyard. */
    // CR 702.12b, 704.5f
    @Test
    fun foundryKeepsYourArtifactsFromBeingDestroyed() = scenario {
        alice.battlefield(foundry, gear, cog, heifer)
        alice.hand(raze, wither, wither)
        bob.battlefield(scythelimb, flywheel)
        alice.castsWithoutCosts(raze)
        resolveAll()
        expect {
            foundry.zone shouldBe Zone.Battlefield
            gear.zone shouldBe Zone.Battlefield
            cog.zone shouldBe Zone.Battlefield
            alice.graveyard has heifer
            bob.graveyard has scythelimb
            bob.graveyard has flywheel
        }
        repeat(2) { alice.castsWithoutCosts(wither); resolveAll() }
        expect { alice.graveyard has cog }
    }

    /** Each attacking Sliver has its own trigger and its own target: a creature of one opponent, the other opponent; the Ox has none. */
    // CR 508.3a, 603.3d, 702.15b (each attacking Sliver is the source of its own damage)
    @Test
    fun eachAttackingSliverDealsItsOwnDamage() = scenario(players = 3) {
        alice.battlefield(barbcaster, siphoning, hatchling, heifer)
        bob.battlefield(quickstab)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hatchling, siphoning, heifer)
        resolveAll()
        targets(quickstab)
        resolveAll()
        targets(carol.id.value)
        resolveAll()
        expect {
            stack.isEmpty()
            bob.graveyard has quickstab
            carol.life shouldBe 19
            bob.life shouldBe 20
            alice.life shouldBe 22
        }
    }

    // CR 113.7a, 603.3a: the Sliver that gave the ability is gone; the trigger is the attacker's and still resolves
    @Test
    fun theTriggerOutlivesTheSliverThatGaveIt() = scenario {
        alice.battlefield(barbcaster, hatchling)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hatchling)
        targets(bob.id.value)
        move(barbcaster, Zone.Graveyard)
        playOut()
        expect { bob.life shouldBe 19 }
    }
}
