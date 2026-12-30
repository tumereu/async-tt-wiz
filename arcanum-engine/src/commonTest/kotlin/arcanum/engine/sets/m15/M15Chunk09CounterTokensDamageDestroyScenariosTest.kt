package arcanum.engine.sets.m15

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** M15 chunk 09, played: countering unless paid, tokens made by triggers and from the graveyard, damage to several targets and to a player's
 * creature, and destroying whole groups. The cards are invented, with the real cards' oracle text. */
class M15Chunk09CounterTokensDamageDestroyScenariosTest {
    private val repulsing = Cards.invent("Repulsing Sliver", "{1}{U}", "Creature — Sliver",
        "Whenever a Sliver creature you control becomes the target of a spell or ability an opponent controls, counter that spell or ability unless its controller pays {2}.", "1/1")
    private val edict = Cards.invent("Edict of Refusal", "{2}{U}{U}", "Instant", "Counter target spell. If you control a blue creature, draw a card, then discard a card.")
    private val muster = Cards.invent("Retribution Muster", "{3}{W}", "Enchantment",
        "At the beginning of each upkeep, if you lost life last turn, create a 1/1 white Soldier creature token.")
    private val hollow = Cards.invent("Wasp Hollow", "{2}{G}", "Creature — Insect",
        "Defender\nWhenever this creature is dealt damage, create that many 1/1 green Insect creature tokens with flying and deathtouch.", "0/2")
    private val deepwood = Cards.invent("Avatar of the Deepwood", "{4}{G}{G}", "Creature — Avatar", """
        Reach
        {3}{G}{G}: Create a 3/3 green Beast creature token.
        {3}{G}{G}, Exile this card from your graveyard: Create a 3/3 green Beast creature token.
    """.trimIndent(), "6/6")
    private val compact = Cards.invent("Ghostly Compact", "{1}{W}", "Enchantment", """
        Whenever a nontoken creature you control enters, you may pay {W}. If you do, create a 1/1 white Spirit creature token with flying.
        {1}{W}, Sacrifice a Spirit: Target non-Spirit creature gains indestructible until end of turn.
    """.trimIndent())
    private val slagfire = Cards.invent("Slagfire Bolt", "{5}{R}", "Instant", "Slagfire Bolt deals 5 damage to target creature. Destroy all Equipment attached to that creature.")
    private val ring = Cards.invent("Ring of Embers", "{1}{R}", "Enchantment",
        "Whenever a creature without flying attacks you or a planeswalker you control, this enchantment deals 1 damage to that creature.")
    private val cone = Cards.invent("Cone of Cinders", "{3}{R}{R}", "Sorcery",
        "Cone of Cinders deals 1 damage to any target, 2 damage to another target, and 3 damage to a third target.")
    private val imp = Cards.invent("Scorch Imp", "{R}", "Creature — Devil", "When this creature enters, it deals 1 damage to target creature and 1 damage to you.", "1/1")
    private val hatchet = Cards.invent("Magma Hatchet", "{4}{R}", "Sorcery", "Magma Hatchet deals 5 damage to target player or planeswalker.")
    private val quake = Cards.invent("Quake Strike", "{2}{R}", "Instant", "Quake Strike deals damage to target creature equal to the number of Mountains you control.")
    private val cinder = Cards.invent("Avatar of the Cinder Wastes", "{4}{R}{R}", "Creature — Avatar", """
        First strike
        {3}{R}{R}: This creature deals 3 damage to target player or planeswalker and 3 damage to up to one target creature that player or that planeswalker's controller controls.
        {3}{R}{R}, Exile this card from your graveyard: It deals 3 damage to target player or planeswalker and 3 damage to up to one target creature that player or that planeswalker's controller controls.
    """.trimIndent(), "6/6")
    private val wilds = Cards.invent("Return to Wilds", "{1}{G}", "Instant", "Destroy all enchantments.")
    private val petrify = Cards.invent("Mass Petrify", "{5}{W}{W}", "Sorcery", "Destroy all nonwhite creatures.")
    private val dragon = Cards.invent("Rampart Dragon", "{5}{R}{R}", "Creature — Dragon", """
        Flying
        When this creature enters, destroy all Walls your opponents control.
        Whenever this creature attacks, if defending player controls no Walls, it deals 2 damage to each creature without flying that player controls.
    """.trimIndent(), "5/5")

    private val hatchling = Cards.invent("Millet Hatchling", "{G}", "Creature — Sliver", pt = "1/1")
    private val ox = Cards.invent("Millet Ox", "{3}{G}", "Creature — Ox", pt = "2/4")
    private val mammoth = Cards.invent("Millet Mammoth", "{5}{G}", "Creature — Elephant", pt = "6/6")
    private val golem = Cards.invent("Millet Golem", "{4}", "Artifact Creature — Golem", pt = "3/3")
    private val hawk = Cards.invent("Millet Hawk", "{W}", "Creature — Bird", "Flying", "1/3")
    private val dryad = Cards.invent("Millet Dryad", "{G}{W}", "Creature — Dryad", pt = "2/2")
    private val sage = Cards.invent("Millet Sage", "{U}", "Creature — Human Wizard", pt = "1/1")
    private val rampart = Cards.invent("Millet Rampart", "{2}", "Artifact Creature — Wall", "Defender", "0/5")
    private val pinger = Cards.invent("Millet Pinger", "{R}", "Creature — Goblin", "{0}: This creature deals 1 damage to target creature.", "1/1")
    private val walker = Cards.invent("Millet Archivist", "{3}{U}", "Legendary Planeswalker — Jace", "[+1]: Draw a card.", loyalty = "7")
    private val blade = Cards.invent("Millet Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val shield = Cards.invent("Millet Shield", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {2}")
    private val spare = Cards.invent("Millet Spear", "{1}", "Artifact — Equipment", "Equipped creature gets +2/+0.\nEquip {2}")
    private val mantle = Cards.invent("Millet Mantle", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +0/+1.")
    private val glyph = Cards.invent("Millet Glyph", "{W}", "Enchantment", "Creatures you control get +0/+1.")
    private val forks = Cards.invent("Millet Forks", "{0}", "Instant", "Millet Forks deals 1 damage to each of up to two target creatures.")
    private val bolt = Cards.invent("Millet Bolt", "{0}", "Instant", "Millet Bolt deals 3 damage to any target.")
    private val whim = Cards.invent("Millet Whim", "{0}", "Instant", "You gain 1 life.")
    private val verdict = Cards.invent("Millet Verdict", "{0}", "Instant", "Destroy target creature.")
    private val calling = Cards.invent("Millet Calling", "{0}", "Sorcery", "Create a 1/1 green Elf creature token.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.libraries(cards: Int = 6) = players.forEach { it.library(*lands("Swamp", cards)) }
    private fun Scenario.damageOn(name: String): Int = state.objOrThrow(card(name)).damage
    private fun Scenario.offered(name: String) = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().filter { it.source == card(name) }
    private val loyal = listOf(CounterKind.Loyalty to 7)

    // CR 603.2c: one trigger for each Sliver targeted; CR 118.12: each asks for its own {2}, and with two lands only the first is paid
    @Test
    fun aSpellAtTwoSliversIsPaidForTwice() = scenario {
        alice.battlefield(repulsing, hatchling)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(forks)
        turn(number = 2, active = bob)
        bob.casts(forks, targets = listOf(repulsing, hatchling))
        playOut()
        expect {
            alice.battlefield has repulsing
            alice.battlefield has hatchling
            bob.graveyard has forks
            "Mountain".tapped shouldBe true
        }
    }

    // CR 118.12: paid, the ability resolves; CR 603.2: nor does your own spell trigger it
    @Test
    fun aPaidAbilityResolvesAndYourOwnSpellIsFree() = scenario(players = 3) {
        alice.battlefield(repulsing, hatchling)
        carol.battlefield(pinger, "Mountain", "Mountain")
        alice.hand(bolt)
        turn(number = 3, active = carol)
        carol.activates(pinger, target = hatchling)
        playOut()
        expect { alice.graveyard has hatchling }
        carol.passes()
        alice.casts(bolt, target = repulsing)
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has repulsing }
    }

    // CR 113.7a: an ability is countered and nothing else happens to its source
    @Test
    fun anUnpaidAbilityIsCountered() = scenario {
        alice.battlefield(hatchling, repulsing)
        bob.battlefield(pinger)
        turn(number = 2, active = bob)
        bob.activates(pinger, target = hatchling)
        playOut()
        expect {
            alice.battlefield has hatchling
            bob.battlefield has pinger
        }
    }

    // CR 608.2c: with a blue creature the draw comes before the discard; without one neither happens
    @Test
    fun theEdictLootsOnlyWithABlueCreature() {
        for (blue in listOf(true, false)) scenario {
            alice.battlefield(if (blue) sage else ox)
            alice.hand(edict, "Swamp")
            alice.library("Island")
            // an opponent's blue creature never counts
            bob.battlefield(Cards.invent("Millet Scholar", "{U}", "Creature — Human Wizard", pt = "1/1"))
            bob.hand(whim)
            turn(number = 2, active = bob)
            bob.casts(whim)
            bob.passes()
            alice.castsWithoutCosts(edict, target = whim)
            playOut("Swamp")
            expect {
                bob.life shouldBe 20
                bob.graveyard has whim
                alice.hand has if (blue) "Island" else "Swamp"
                alice.hand.size shouldBe 1
                alice.library.size shouldBe if (blue) 0 else 1
            }
        }
    }

    // CR 603.4, 500.1: the turn just before, whoever's it was; each player's upkeep; only your own life counts
    @Test
    fun theMusterAnswersLifeLostTheTurnBefore() = scenario(players = 3) {
        libraries()
        alice.battlefield(muster)
        bob.hand(bolt, bolt)
        alice.passes()
        bob.castsWithoutCosts(bolt, target = "alice")
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        assertEquals(1, tokens("Soldier Token").size)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.castsWithoutCosts(bolt, target = "carol")
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(1, tokens("Soldier Token").size)
        expect { "Soldier Token".controller shouldBe alice.id }
    }

    // CR 120.6, 603.10: all 3 damage counts, though 2 destroys it, and the trigger outlives the creature
    @Test
    fun theHollowReleasesAWaspForEachDamage() = scenario {
        alice.battlefield(hollow)
        bob.hand(bolt)
        turn(number = 2, active = bob)
        bob.casts(bolt, target = hollow)
        resolveAll()
        assertEquals(3, tokens("Insect Token").size)
        expect {
            alice.graveyard has hollow
            "Insect Token" hasKeyword Keyword.Flying.kind
            "Insect Token" hasKeyword Keyword.Deathtouch.kind
        }
    }

    // CR 113.6m: on the battlefield only the first ability is there, in the graveyard only the second
    @Test
    fun theAvatarMakesABeastFromEitherZone() {
        scenario {
            alice.battlefield(deepwood, *lands("Forest", 5))
            assertEquals(1, offered(deepwood).size)
            alice.activates(deepwood)
            playOut()
            expect {
                deepwood.zone shouldBe Zone.Battlefield
                "Beast Token".power shouldBe 3
            }
        }
        scenario {
            alice.battlefield(*lands("Forest", 5))
            alice.graveyard(deepwood)
            perform(offered(deepwood).single())
            playOut()
            expect {
                deepwood.zone shouldBe Zone.Exile
                "Beast Token".power shouldBe 3
            }
        }
    }

    // CR 118.12, 603.2: a nontoken creature of yours, the Spirit itself and other tokens don't ask again; CR 702.12b
    @Test
    fun theCompactTurnsASpiritIntoProtection() = scenario {
        alice.battlefield(compact, "Plains", "Plains", "Plains")
        alice.hand(ox, calling)
        bob.hand(verdict)
        alice.castsWithoutCosts(ox)
        playOut()
        assertEquals(1, tokens("Spirit Token").size)
        alice.castsWithoutCosts(calling)
        resolveAll()
        assertNull(pending)
        alice.activates(compact)
        assertEquals(setOf(target(ox), target("Elf Token")), decision<Decision.Targets>().options.toSet())
        playOut(ox)
        assertEquals(0, tokens("Spirit Token").size)
        alice.passes()
        bob.castsWithoutCosts(verdict, target = ox)
        resolveAll()
        expect { ox.zone shouldBe Zone.Battlefield }
    }

    // CR 118.12: the payment may be declined
    @Test
    fun theCompactAsksForItsPrice() = scenario {
        alice.battlefield(compact, "Plains")
        alice.hand(ox)
        alice.castsWithoutCosts(ox)
        playOut(may = false)
        assertEquals(0, tokens("Spirit Token").size)
    }

    // CR 608.2c, 704.3: a creature with lethal damage is still there, equipped, until the spell has resolved; each player's Equipment, no Aura
    @Test
    fun theBoltDestroysAllEquipmentOnTheCreature() {
        for (creature in listOf(ox, mammoth)) scenario {
            alice.battlefield(blade, spare)
            bob.battlefield(creature, shield, mantle, golem)
            attach(blade, creature)
            attach(shield, creature)
            attach(mantle, creature)
            attach(spare, golem)
            alice.hand(slagfire)
            alice.castsWithoutCosts(slagfire, target = creature)
            resolveAll()
            expect {
                alice.graveyard has blade
                bob.graveyard has shield
                alice.battlefield has spare
                creature.zone shouldBe if (creature == ox) Zone.Graveyard else Zone.Battlefield
                mantle.zone shouldBe if (creature == ox) Zone.Graveyard else Zone.Battlefield
            }
        }
    }

    // CR 508.3a: one trigger for each creature attacking you or your planeswalker; not for a flyer, nor for an attack on another player
    @Test
    fun theRingBurnsGroundAttackersOfYoursOnly() = scenario(players = 3) {
        libraries()
        alice.battlefield(ring)
        alice.battlefield(walker, counters = loyal)
        bob.battlefield(ox, hawk, mammoth, golem)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(
            Attack(card(ox), TargetRef.Player(alice.id)),
            Attack(card(hawk), TargetRef.Player(alice.id)),
            Attack(card(mammoth), target(walker)),
            Attack(card(golem), TargetRef.Player(carol.id)),
        )))
        resolveAll()
        assertEquals(listOf(1, 0, 1, 0), listOf(ox, hawk, mammoth, golem).map { damageOn(it) })
    }

    // CR 601.2c, 608.2b: three different targets; one that is gone changes nothing for the others
    @Test
    fun theConeDealsItsThreeDamages() {
        for (gone in listOf(false, true)) scenario(players = 3) {
            bob.battlefield(mammoth)
            carol.battlefield(golem)
            alice.hand(cone)
            bob.hand(verdict)
            alice.castsWithoutCosts(cone, targets = listOf("carol", mammoth, golem))
            if (gone) {
                alice.passes()
                bob.castsWithoutCosts(verdict, target = mammoth)
            }
            resolveAll()
            expect {
                carol.life shouldBe 19
                carol.graveyard has golem
                mammoth.zone shouldBe if (gone) Zone.Graveyard else Zone.Battlefield
            }
            if (!gone) assertEquals(2, damageOn(mammoth))
        }
    }

    // CR 608.2b: without its only target the trigger doesn't resolve, so it deals you no damage either
    @Test
    fun theImpBurnsYouOnlyWithItsTarget() {
        for (gone in listOf(false, true)) scenario {
            bob.battlefield(mammoth)
            alice.hand(imp)
            bob.hand(verdict)
            alice.castsWithoutCosts(imp)
            resolveAll()
            targets(mammoth)
            if (gone) {
                alice.passes()
                bob.castsWithoutCosts(verdict, target = mammoth)
            }
            resolveAll()
            expect { alice.life shouldBe if (gone) 20 else 19 }
            if (!gone) assertEquals(1, damageOn(mammoth))
        }
    }

    // CR 120.3a, 120.3c, 306.8
    @Test
    fun theHatchetHitsAPlayerOrAPlaneswalker() {
        for (at in listOf("carol", walker)) scenario(players = 3) {
            carol.battlefield(walker, counters = loyal)
            alice.hand(hatchet)
            alice.castsWithoutCosts(hatchet, target = at)
            resolveAll()
            expect {
                carol.life shouldBe if (at == "carol") 15 else 20
                walker.loyalty shouldBe if (at == "carol") 7 else 2
            }
        }
    }

    // CR 608.2h: your Mountains only, tapped or not
    @Test
    fun theQuakeCountsYourMountains() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Forest")
        bob.battlefield(mammoth, "Mountain")
        alice.hand(quake)
        alice.casts(quake, target = mammoth)
        resolveAll()
        assertEquals(3, damageOn(mammoth))
    }

    // CR 601.2c, 115.1: the creature must be one the targeted planeswalker's controller controls
    @Test
    fun theCinderAvatarHitsAPlaneswalkerAndItsControllersCreature() = scenario(players = 3) {
        alice.battlefield(cinder, *lands("Mountain", 5))
        bob.battlefield(walker, counters = loyal)
        bob.battlefield(mammoth)
        carol.battlefield(golem)
        assertEquals(1, offered(cinder).size)
        alice.activates(cinder)
        targets(walker)
        assertEquals(listOf(target(mammoth)), decision<Decision.Targets>().options)
        targets(mammoth)
        playOut()
        expect { walker.loyalty shouldBe 4 }
        assertEquals(3, damageOn(mammoth))
    }

    // CR 113.6m, 608.2h: from the graveyard the exiled card deals the damage; "up to one" may be none
    @Test
    fun theCinderAvatarBurnsFromTheGraveyard() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 5))
        alice.graveyard(cinder)
        bob.battlefield(mammoth)
        carol.battlefield(golem)
        perform(offered(cinder).single())
        targets("carol")
        assertEquals(listOf(target(golem)), decision<Decision.Targets>().options)
        targets()
        playOut()
        expect {
            cinder.zone shouldBe Zone.Exile
            carol.life shouldBe 17
            carol.battlefield has golem
        }
    }

    // CR 701.8a: each player's; CR 303.4 an Aura is an enchantment
    @Test
    fun theWildsTakeEveryEnchantment() = scenario {
        alice.battlefield(glyph, golem)
        bob.battlefield(ox, mantle)
        attach(mantle, ox)
        alice.hand(wilds)
        alice.castsWithoutCosts(wilds)
        resolveAll()
        expect {
            alice.graveyard has glyph
            bob.graveyard has mantle
            alice.battlefield has golem
            bob.battlefield has ox
        }
    }

    // CR 105.2: colorless is nonwhite, white and green is white
    @Test
    fun thePetrifierSparesWhiteCreatures() = scenario {
        alice.battlefield(golem, dryad)
        bob.battlefield(ox, hawk)
        alice.hand(petrify)
        alice.castsWithoutCosts(petrify)
        resolveAll()
        expect {
            alice.graveyard has golem
            bob.graveyard has ox
            alice.battlefield has dryad
            bob.battlefield has hawk
        }
    }

    // CR 603.6a: each opponent's Walls, not yours
    @Test
    fun theDragonLevelsItsOpponentsWalls() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { it.battlefield(rampart) }
        alice.hand(dragon)
        alice.castsWithoutCosts(dragon)
        resolveAll()
        expect {
            alice.battlefield has rampart
            bob.graveyard has rampart
            carol.graveyard has rampart
        }
    }

    // CR 508.5, 508.5a: attacking a planeswalker, its controller is the defending player; that it left since doesn't matter (CR 608.2h)
    @Test
    fun theDragonScorchesTheDefendersGroundCreatures() {
        for (gone in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(dragon, ox)
            bob.battlefield(walker, counters = loyal)
            bob.battlefield(mammoth, hawk)
            bob.hand(verdict)
            carol.battlefield(golem, rampart)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(dragon, defender = walker)
            if (gone) {
                alice.passes()
                bob.castsWithoutCosts(verdict, target = dragon)
            }
            resolveAll()
            assertEquals(listOf(0, 2, 0, 0, 0), listOf(ox, mammoth, hawk, golem, rampart).map { damageOn(it) })
        }
    }

    // CR 603.4: a Wall of the player attacked stops it
    @Test
    fun aWallHoldsTheDragonsFire() = scenario(players = 3) {
        alice.battlefield(dragon)
        carol.battlefield(golem, rampart)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dragon, defender = "carol")
        expect { stack.isEmpty() }
        resolveAll()
        assertEquals(0, damageOn(golem))
    }
}
