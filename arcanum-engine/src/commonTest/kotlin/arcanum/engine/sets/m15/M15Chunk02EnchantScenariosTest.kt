package arcanum.engine.sets.m15

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** M15 chunk 02, played: a tax on the enchanted creature's activated abilities, a protection that doesn't remove Auras (CR 702.16n), abilities
 * Auras give to permanents of any player, blocking by Walls only. The cards are invented, with the real cards' oracle text. */
class M15Chunk02EnchantScenariosTest {
    private fun aura(name: String, cost: String, text: String) = Cards.invent(name, cost, "Enchantment — Aura", text.trimIndent())

    private val rays = aura("Tariff of Despair", "{W}", """
        Enchant creature
        Enchanted creature can't attack or block unless its controller pays {3}.
        Activated abilities of enchanted creature cost {3} more to activate.
    """)
    private val ward = aura("Prismatic Aegis Ward", "{3}{W}{W}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has protection from each color. This effect doesn't remove Auras. (It can't be blocked, targeted, or dealt damage by anything that's white, blue, black, red, or green.)
    """)
    private val anger = aura("Smoldering Grudge", "{4}{R}", """
        Enchant creature
        Enchanted creature has "{T}: This creature deals damage equal to its power to any target."
    """)
    private val tar = aura("Seeping Bile", "{4}{B}{B}", """
        Enchant land
        Enchanted land has "{T}: Target player loses 3 life."
    """)
    private val shell = aura("Barnacle Shell", "{1}{U}{U}", """
        Enchant artifact or creature
        Enchanted permanent doesn't untap during its controller's untap step and its activated abilities can't be activated.
    """)
    private val hunger = aura("Unending Hunger", "{1}{B}", """
        Enchant creature
        Enchanted creature has lifelink and "Whenever a creature an opponent controls dies, put a +1/+1 counter on this creature." (Damage dealt by a creature with lifelink also causes its controller to gain that much life.)
    """)
    private val fist = aura("Fist of the Forge", "{1}{R}", """
        Enchant creature you control
        Enchanted creature gets +2/+0.
        {R}, Sacrifice this Aura: This Aura deals 2 damage to any target.
    """)
    private val veil = aura("Veil from Sight", "{U}{U}", """
        Enchant creature
        Enchanted creature can't be blocked except by Walls.
    """)

    private val mark = aura("Scarlet Curse Mark", "{R}", """
        Enchant creature
        Enchanted creature gets +1/+0.
    """)
    private val prowler = Cards.invent("Cinder Prowler", "{1}{R}", "Creature — Goblin", "{1}: This creature gets +1/+0 until end of turn.", "2/2")
    private val loper = Cards.invent("Ember Loper", "{1}{R}", "Creature — Hound", "{1}: This creature gets +1/+0 until end of turn.", "2/2")
    private val trailguard = Cards.invent("Rowan Trailguard", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")
    private val wisp = Cards.invent("Tidal Wisp", "{U}", "Creature — Spirit", "", "2/2")
    private val mender = Cards.invent("Clockwork Mender", "{2}", "Artifact Creature — Construct", "", "2/2")
    private val bulwark = Cards.invent("Timber Bulwark", "{1}{G}", "Creature — Wall", "Defender", "0/4")
    private val gauntlet = Cards.invent("Rusted Gauntlet", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+1.\nEquip {1}")
    private val buckler = Cards.invent("Slag Buckler", "{R}", "Artifact — Equipment", "Equipped creature gets +0/+1.\nEquip {1}")
    private val baldric = Cards.invent("Crimson Baldric", "{1}", "Artifact — Equipment", "Equipped creature has protection from red.\nEquip {1}")
    private val execution = Cards.invent("Murk Execution", "{B}", "Instant", "Destroy target creature.")
    private val adept = Cards.invent("Graftmover Adept", "{G/U}{G/U}", "Creature — Elf Wizard", """
        {1}{U}: Attach target Aura attached to a permanent to another permanent with the same controller.
    """, "2/2")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.host(name: String): TargetRef? = state.objOrThrow(card(name)).attachedTo

    // ---- Oppressive Rays

    // CR 602.2b, 601.2f, 303.4m: Bob's enchanted creature's ability costs {4}, the other creature's {1} (three players, Alice's Aura)
    @Test
    fun onlyTheEnchantedCreaturesAbilitiesCostMore() = scenario(players = 3) {
        alice.battlefield(rays)
        bob.battlefield(prowler, loper, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        attach(rays, prowler)
        alice.passes()
        bob.activates(prowler)
        expect { (0 until 5).count { card("Mountain", it).tapped } shouldBe 4 }
        bob.activates(loper)
        expect { (0 until 5).count { card("Mountain", it).tapped } shouldBe 5 }
        resolveAll()
        expect {
            prowler.power shouldBe 3
            loper.power shouldBe 3
        }
    }

    // CR 605.1a: a mana ability is an activated ability, so it costs {3} too: it can't pay for itself
    @Test
    fun theEnchantedCreaturesManaAbilityCostsMore() = scenario {
        alice.battlefield(trailguard)
        alice.hand(gauntlet)
        assertEquals(listOf<String?>(gauntlet), castable())
        bob.battlefield(rays)
        attach(rays, trailguard)
        assertEquals(emptyList(), castable())
        alice.battlefield("Forest", "Forest", "Forest")
        alice.activates(trailguard)
        expect {
            trailguard.tapped shouldBe true
            (0 until 3).all { card("Forest", it).tapped } shouldBe true
        }
        assertEquals(1, alice.pool.size)
    }

    // CR 702.6a: the equip ability is the Equipment's, not the creature's it is attached to
    @Test
    fun theEquipAbilityOfItsEquipmentCostsNothingMore() = scenario {
        alice.battlefield(prowler, loper, gauntlet, "Mountain")
        bob.battlefield(rays)
        attach(rays, prowler)
        attach(gauntlet, prowler)
        alice.activates(gauntlet, target = loper)
        resolveAll()
        assertEquals(target(loper), host(gauntlet))
    }

    // ---- Spectra Ward

    private fun Scenario.castWard(on: String) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(ward)
        alice.casts(ward, target = on, paying = List(5) { if (it == 0) "Plains" else "Plains#$it" })
        resolveAll()
    }

    // CR 702.16n, 704.5m: neither Bob's red Aura nor the white Ward itself is put into the graveyard; the red Equipment becomes unattached
    // (CR 702.16d, 704.5n), the colorless one doesn't
    @Test
    fun theWardRemovesNoAurasButEquipment() = scenario(players = 3) {
        alice.battlefield(wisp, gauntlet, buckler)
        bob.battlefield(mark)
        attach(mark, wisp)
        attach(gauntlet, wisp)
        attach(buckler, wisp)
        castWard(wisp)
        expect {
            ward.zone shouldBe Zone.Battlefield
            mark.zone shouldBe Zone.Battlefield
            buckler.zone shouldBe Zone.Battlefield
            wisp.power shouldBe 6
            wisp.toughness shouldBe 5
        }
        assertEquals(target(wisp), host(mark))
        assertEquals(target(wisp), host(gauntlet))
        assertEquals(null, host(buckler))
    }

    // CR 702.16n: another protection, from red, removes the red Aura as normal; the Ward stays
    @Test
    fun anotherProtectionStillRemovesAuras() = scenario {
        alice.battlefield(wisp, baldric, "Island")
        bob.battlefield(mark)
        attach(mark, wisp)
        castWard(wisp)
        expect { mark.zone shouldBe Zone.Battlefield }
        alice.activates(baldric, target = wisp)
        resolveAll()
        expect {
            mark.zone shouldBe Zone.Graveyard
            ward.zone shouldBe Zone.Battlefield
            wisp.power shouldBe 4
        }
    }

    // CR 702.16b: a red Aura spell can't target the creature
    @Test
    fun aColoredAuraSpellCantTargetTheWardedCreature() = scenario(players = 3) {
        alice.battlefield(wisp, ward, "Mountain")
        alice.hand(mark)
        bob.battlefield(loper)
        carol.battlefield(mender)
        attach(ward, wisp)
        alice.casts(mark)
        assertEquals(setOf(target(loper), target(mender)), decision<Decision.Targets>().options.toSet())
    }

    // CR 702.16c, 701.3b: a colored Aura elsewhere can't be moved onto it: the Ward only spares those attached from the state-based action
    @Test
    fun aColoredAuraCantBeMovedOntoTheWardedCreature() = scenario(players = 3) {
        alice.battlefield(adept, "Island", "Island", mark)
        bob.battlefield(wisp, loper, mender, ward)
        carol.battlefield(prowler)
        attach(mark, loper)
        attach(ward, wisp)
        alice.activates(adept, target = mark)
        resolveAll()
        assertEquals(target(mender), host(mark))
    }

    // CR 702.16f: only the colorless creature can block it
    @Test
    fun coloredCreaturesCantBlockTheWardedCreature() = scenario {
        alice.battlefield(wisp, ward)
        bob.battlefield(loper, mender)
        attach(ward, wisp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wisp)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(loper to wisp) }
        bob.blocks(mender to wisp)
    }

    // ---- Abilities Auras give, and the rest

    // CR 113.7, 602.2: Bob, who controls the creature, activates the ability Alice's Aura gives it; the damage is its power as it resolves
    @Test
    fun theCreaturesControllerUsesTheGrantedAbility() = scenario(players = 3) {
        alice.battlefield(anger)
        bob.battlefield(prowler, "Mountain")
        attach(anger, prowler)
        assertEquals(emptyList(), activatable().filter { it == prowler })
        alice.passes()
        bob.activates(prowler, ability = 1, target = "carol")
        bob.activates(prowler, ability = 0)
        resolveAll()
        expect {
            carol.life shouldBe 17
            alice.life shouldBe 20
        }
    }

    // CR 119.3: the enchanted land's ability makes one player, any of them, lose 3 life
    @Test
    fun theEnchantedLandMakesAPlayerLoseLife() = scenario(players = 3) {
        alice.battlefield("Swamp", tar)
        attach(tar, "Swamp")
        alice.activates("Swamp", ability = 1, target = "carol")
        resolveAll()
        expect {
            carol.life shouldBe 17
            bob.life shouldBe 20
            "Swamp".tapped shouldBe true
        }
    }

    // CR 502.3, 602.5, 605.1a: the enchanted creature stays tapped in its controller's untap step, and untapped it can't make mana either
    @Test
    fun theEnchantedCreatureStaysTappedAndMakesNoMana() = scenario {
        alice.battlefield(shell)
        bob.battlefield(trailguard, wisp, tapped = true)
        attach(shell, trailguard)
        libraries()
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            trailguard.tapped shouldBe true
            wisp.tapped shouldBe false
        }
    }

    @Test
    fun theEnchantedCreaturesManaAbilityCantBeActivated() = scenario {
        alice.battlefield(trailguard, shell)
        assertEquals(listOf<String?>(trailguard), activatable())
        attach(shell, trailguard)
        assertEquals(emptyList(), activatable())
    }

    // CR 109.5, 603.2: "an opponent" is one of the creature's controller Bob, not of the Aura's controller Alice: her creature and Carol's count
    @Test
    fun theGrantedTriggerLooksAtTheCreaturesController() = scenario(players = 3) {
        alice.battlefield(loper, hunger)
        alice.hand(execution, execution, execution)
        bob.battlefield(wisp, prowler)
        carol.battlefield(mender)
        attach(hunger, wisp)
        listOf(loper, prowler, mender).forEach {
            alice.castsWithoutCosts(execution, target = it)
            resolveAll()
        }
        expect {
            wisp.counters(p1p1) shouldBe 2
            wisp hasKeyword Keyword.Lifelink
        }
    }

    // CR 303.4a, 602.2b, 608.2h: only a creature of the caster's; sacrificed as a cost, the Aura still deals its damage
    @Test
    fun theSacrificedAuraDealsDamage() = scenario(players = 3) {
        alice.battlefield(prowler, wisp, "Mountain", "Mountain", "Mountain")
        alice.hand(fist)
        bob.battlefield(loper)
        alice.casts(fist)
        assertEquals(setOf(target(prowler), target(wisp)), decision<Decision.Targets>().options.toSet())
        alice.answers(arcanum.engine.decision.Answer.Targets(listOf(target(wisp))))
        if (pending is Decision.ManaPayment) alice.answers(arcanum.engine.decision.Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect { wisp.power shouldBe 4 }
        alice.activates(fist, target = "carol")
        expect { wisp.power shouldBe 2 }
        resolveAll()
        expect {
            fist.zone shouldBe Zone.Graveyard
            carol.life shouldBe 18
        }
    }

    // CR 509.1b
    @Test
    fun onlyWallsCanBlock() = scenario {
        alice.battlefield(wisp, veil)
        bob.battlefield(loper, mender, bulwark)
        attach(veil, wisp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wisp)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(loper to wisp) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(mender to wisp) }
        bob.blocks(bulwark to wisp)
    }
}
