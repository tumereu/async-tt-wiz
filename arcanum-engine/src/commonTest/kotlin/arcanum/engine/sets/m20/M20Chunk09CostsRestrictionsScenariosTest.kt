package arcanum.engine.sets.m20

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.spm.playOut
import kotlin.test.Test
import kotlin.test.assertFails

/**
 * M20 chunk 09, played: a creature that can't attack or block alone, mana that can be spent only on some spells and abilities (and on
 * Elemental or Chandra spells), a land whose two abilities share its tapped state, an alternative cost that taps four fliers, a Chandra
 * loyalty ability copied for {1}, and conditional mana. The cards are invented, with the real cards' oracle text.
 */
class M20Chunk09CostsRestrictionsScenariosTest {
    private val horse = Cards.invent("Loyal Horse M20c9", "{W}", "Creature — Pegasus", "Flying\nThis creature can't attack or block alone.", "2/1")
    private val bear = Cards.invent("Plain Bear M20c9", "{1}{G}", "Creature — Bear", "", "2/2")
    private val boar = Cards.invent("Wild Boar M20c9", "{2}{G}", "Creature — Boar", "", "3/3")
    private val ogre = Cards.invent("Plain Ogre M20c9", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val smith = Cards.invent("Tinker Smith M20c9", "{1}{U}", "Creature — Human Artificer", """
        {T}: Add {C}{C}. Spend this mana only to cast artifact spells or activate abilities of artifacts.
        {U}, {T}: Search your library for a card named Bow Alpha M20c9 or Vial Beta M20c9, reveal it, put it into your hand, then shuffle.
    """, "1/3")
    private val cog = Cards.invent("Brass Cog M20c9", "{2}", "Artifact", "{2}: You gain 1 life.")
    private val bow = Cards.invent("Bow Alpha M20c9", "{2}", "Artifact", "")
    private val vase = Cards.invent("Vial Beta M20c9", "{3}", "Artifact", "")
    private val caves = Cards.invent("Hollow Caves M20c9", null, "Land", """
        {T}: Add {C}.
        {1}, {T}, Sacrifice this land: Draw a card. Activate only if you control five or more lands.
    """)
    private val seraph = Cards.invent("Sky Seraph M20c9", "{4}{W}{W}{W}", "Legendary Creature — Angel", """
        You may pay {W} and tap four untapped creatures you control with flying rather than pay this spell's mana cost.
        Flying, lifelink
        Other creatures you control with flying have indestructible. (Damage and effects that say "destroy" don't destroy them.)
    """, "7/7")
    private val gull = Cards.invent("Wind Gull M20c9", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val adept = Cards.invent("Flame Adept M20c9", "{R}", "Legendary Planeswalker — Chandra", "[+1]: Target player loses 1 life.", loyalty = "3")
    private val sage = Cards.invent("Frost Sage M20c9", "{R}", "Legendary Planeswalker — Jace", "[+1]: Target player loses 1 life.", loyalty = "3")
    private val regulator = Cards.invent("Flame Regulator M20c9", "{1}{R}", "Legendary Artifact", """
        Whenever you activate a loyalty ability of a Chandra planeswalker, you may pay {1}. If you do, copy that ability. You may choose new targets for the copy.
        {1}, {T}, Discard a Mountain card or a red card: Draw a card.
    """)
    private val cat = Cards.invent("Ember Cat M20c9", "{1}{R}", "Creature — Elemental Cat", """
        {T}: Add {R}. Spend this mana only to cast an Elemental spell or a Chandra planeswalker spell.
    """, "2/2")
    private val sprite = Cards.invent("Cinder Sprite M20c9", "{R}", "Creature — Elemental", "", "1/1")
    private val imp = Cards.invent("Cinder Imp M20c9", "{R}", "Creature — Imp", "", "1/1")
    private val druid = Cards.invent("Leaf Druid M20c9", "{1}{G}", "Creature — Elemental Druid", "{T}: Add {G}. If you control four or more creatures, add {G}{G} instead.", "0/3")
    private val mystic = Cards.invent("Starlit Mystic M20c9", "{1}{W}", "Creature — Human Cleric", """
        Enchantment spells you cast cost {1} less to cast.
        Whenever an enchantment you control is put into a graveyard from the battlefield, put a +1/+1 counter on this creature.
    """, "2/2")
    private val ward = Cards.invent("Quiet Ward M20c9", "{1}{W}", "Enchantment", "")
    private val smash = Cards.invent("Shatter Nook M20c9", "{R}", "Sorcery", "Destroy target enchantment.")

    // CR 508.1c, 509.1b: a restriction checked as attackers (blockers) are declared; a second creature declared with it satisfies "alone"
    @Test
    fun cantAttackAloneButWithAnother() = scenario {
        alice.battlefield(horse, bear)
        turn(step = arcanum.api.TurnStep.DeclareAttackers)
        assertFails { alice.attacks(horse) }
        alice.attacks(horse, bear)
        expect { horse.tapped shouldBe true }
    }

    // CR 509.1b: the same for blockers; both Bob's creatures blocking satisfies it
    @Test
    fun cantBlockAloneButWithAnother() = scenario {
        alice.battlefield(bear, ogre)
        bob.battlefield(horse, boar)
        turn(step = arcanum.api.TurnStep.DeclareAttackers)
        alice.attacks(bear, ogre)
        advanceTo(arcanum.api.TurnStep.DeclareBlockers)
        assertFails { bob.blocks(horse to bear) }
        bob.blocks(horse to bear, boar to ogre)
        expect { horse.zone shouldBe Zone.Battlefield }
    }

    // CR 106.6: the mana pays an artifact spell, and an activated ability of an artifact
    @Test
    fun smithManaPaysArtifactSpellsAndArtifactAbilities() = scenario {
        alice.battlefield(smith, cog)
        alice.hand(bow)
        alice.casts(bow, paying = listOf(smith))
        expect { smith.tapped shouldBe true; bow.zone shouldBe Zone.Stack }
        resolveAll()
        expect { bow.zone shouldBe Zone.Battlefield }
    }

    // CR 106.6, 602.2: the two colourless are spent on an artifact's ability but not on a creature spell
    @Test
    fun smithManaPaysArtifactAbility() = scenario {
        alice.battlefield(smith, cog)
        alice.activates(cog, paying = listOf(smith))
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    @Test
    fun smithManaDoesNotPayACreatureSpell() = scenario {
        alice.battlefield(smith)
        alice.hand(bear)
        assertFails { alice.casts(bear, paying = listOf(smith)) }
    }

    // CR 701.23a, 602.5: {U}, {T}: search for a card with one of two names
    @Test
    fun smithSearchesForANamedArtifact() = scenario {
        alice.battlefield(smith, "Island")
        alice.library(bow, vase, bear)
        alice.activates(smith, ability = 1)
        playOut(vase)
        expect { alice.hand has vase; alice.hand lacks bow }
    }

    // CR 602.2, 605.3b: tapping the land for mana uses its {T}: the second ability's cost can't be paid
    @Test
    fun cavesAbilitiesShareTheTap() = scenario {
        alice.battlefield(caves, "Forest", "Forest", "Forest", "Forest")
        alice.library(bear)
        alice.activates(caves, ability = 0)
        expect { caves.tapped shouldBe true }
        assertFails { alice.activates(caves, ability = 1, paying = listOf("Forest")) }
    }

    // CR 602.5b: with five lands it draws and the land is sacrificed; with four the restriction refuses it
    @Test
    fun cavesSacrificeWithFiveLands() = scenario {
        alice.battlefield(caves, "Forest", "Forest", "Forest", "Forest")
        alice.library(bear, ogre)
        alice.activates(caves, ability = 1, paying = listOf("Forest"))
        resolveAll()
        expect { caves.zone shouldBe Zone.Graveyard; alice.hand has bear }
    }

    @Test
    fun cavesNeedFiveLandsToSacrifice() = scenario {
        alice.battlefield(caves, "Forest", "Forest", "Forest")
        alice.library(bear, ogre)
        assertFails { alice.activates(caves, ability = 1, paying = listOf("Forest")) }
    }

    // CR 118.9, 118.9a: {W} and tapping four untapped fliers instead of {4}{W}{W}{W}; the fliers then are indestructible (CR 702.12)
    @Test
    fun seraphCastForWAndFourTappedFliers() = scenario {
        alice.battlefield("Plains", gull, gull, gull, gull)
        alice.hand(seraph)
        alice.casts(seraph, way = ownAlternative(seraph), choosing = listOf(gull, gull, gull, gull))
        resolveAll()
        expect {
            seraph.zone shouldBe Zone.Battlefield
            gull.tapped shouldBe true
            gull hasKeyword arcanum.api.Keyword.Indestructible
        }
    }

    // CR 118.3: only three fliers (a fourth creature without flying can't be tapped for it): the alternative cost can't be paid
    @Test
    fun seraphNeedsFourFliers() = scenario {
        alice.battlefield("Plains", gull, gull, gull, bear)
        alice.hand(seraph)
        assertFails { alice.casts(seraph, way = ownAlternative(seraph), choosing = listOf(gull, gull, gull, bear)) }
    }

    // CR 606.2, 707.10c, 118.12, 3 players: the copy of Alice's loyalty ability may take a new target (Carol)
    @Test
    fun regulatorCopiesAChandraAbilityWithANewTarget() = scenario(players = 3) {
        alice.battlefield(regulator, "Mountain", "Mountain")
        alice.battlefield(adept, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(adept, ability = 0, target = "bob")
        playOut("carol")
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            adept.loyalty shouldBe 4
        }
    }

    // CR 118.12: declining the payment copies nothing; a Jace's ability isn't a Chandra's, so the Regulator doesn't trigger
    @Test
    fun regulatorOnlyForChandraAndOnlyWhenPaid() = scenario(players = 3) {
        alice.battlefield(regulator, "Mountain", "Mountain")
        alice.battlefield(adept, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(sage, ability = 0, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 19; stack.isEmpty() }
        alice.activates(adept, ability = 0, target = "bob")
        playOut("carol", may = false)
        expect { bob.life shouldBe 18; carol.life shouldBe 20 }
    }

    // CR 106.6: the Cat's {R} pays an Elemental spell and a Chandra planeswalker spell, not another creature spell
    @Test
    fun catManaPaysElementalOrChandraSpells() = scenario {
        alice.battlefield(cat, "Mountain")
        alice.hand(sprite)
        alice.casts(sprite, paying = listOf("$cat:R"))
        resolveAll()
        expect { sprite.zone shouldBe Zone.Battlefield }
    }

    @Test
    fun catManaDoesNotPayAnotherCreatureSpell() = scenario {
        alice.battlefield(cat)
        alice.hand(imp)
        assertFails { alice.casts(imp, paying = listOf("$cat:R")) }
    }

    @Test
    fun catManaPaysAChandraSpell() = scenario {
        alice.battlefield(cat)
        alice.hand(adept)
        alice.casts(adept, paying = listOf("$cat:R"))
        resolveAll()
        expect { adept.zone shouldBe Zone.Battlefield }
    }

    // CR 106.3, 608.2c: with four creatures {G}{G} instead of {G}
    @Test
    fun druidAddsTwoWithFourCreatures() = scenario {
        alice.battlefield(druid, bear, bear, ogre)
        alice.activates(druid)
        expect { alice.pool.size shouldBe 2 }
    }

    @Test
    fun druidAddsOneWithThreeCreatures() = scenario {
        alice.battlefield(druid, bear, bear)
        alice.activates(druid)
        expect { alice.pool.size shouldBe 1 }
    }

    // CR 601.2f, 700.4, 603.2: the enchantment costs {W}; when it goes to the graveyard from the battlefield the Mystic gets a counter,
    // but an opponent's enchantment doing the same gives it none
    @Test
    fun mysticMakesEnchantmentsCheaperAndGrowsWhenOneDies() = scenario {
        alice.battlefield(mystic, "Plains", "Mountain", "Mountain")
        alice.hand(ward, smash, smash)
        bob.battlefield(ward)
        alice.casts(ward, paying = listOf("Plains"))
        resolveAll()
        alice.casts(smash, target = ward)
        resolveAll()
        expect { mystic.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1; mystic.power shouldBe 3 }
        alice.casts(smash, target = ward)
        playOut()
        expect { mystic.power shouldBe 3 }
    }
}
