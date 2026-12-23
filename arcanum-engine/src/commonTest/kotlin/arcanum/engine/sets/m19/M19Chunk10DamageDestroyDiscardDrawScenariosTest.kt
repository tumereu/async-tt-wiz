package arcanum.engine.sets.m19

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.setup.GameResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Core Set 2019 chunk 10 in play: an X spell that can't be countered from X 5, a sacrificed artifact's damage, damage to a target
 * player and that player's creatures only (3 players), an ability triggering on a Sarkhan planeswalker's loyalty ability only, a
 * planeswalker's damage to each opponent and their creatures (3 players), creatures without flying unable to block as the turn
 * goes on, life loss for every opponent's discard (3 players), two abilities sharing one {T}, four cards for 4 life and a win
 * with four differently named Demons, a draw for enchantment spells, an intervening "if" on entering, and a draw for any
 * player's flier attacking. The cards are invented, with the real cards' exact oracle text.
 */
class M19Chunk10DamageDestroyDiscardDrawScenariosTest {
    private val blast = Cards.invent("Hollowpyre Blast", "{X}{R}", "Sorcery", """
        Hollowpyre Blast deals X damage to any target.
        If X is 5 or more, this spell can't be countered and the damage can't be prevented.
    """)
    private val contraption = Cards.invent("Volatile Contraption", "{1}", "Artifact", "{3}, {T}, Sacrifice this artifact: It deals 2 damage to any target.")
    private val spark = Cards.invent("Branching Spark", "{3}{R}", "Instant",
        "Branching Spark deals 3 damage to target player and 1 damage to each creature that player controls.")
    private val whelp = Cards.invent("Emberhide Whelp", "{2}{R}", "Creature — Dragon", """
        Flying
        Whenever you activate an ability of a Sarkhan planeswalker, this creature deals 1 damage to any target.
    """, "2/2")
    private val cinderheart = Cards.invent("Sarkhan, Cinderheart", "{4}{R}{R}", "Legendary Planeswalker — Sarkhan", """
        [+2]: Sarkhan deals 1 damage to each opponent and each creature your opponents control.
        [−3]: Sarkhan deals 4 damage to target player or planeswalker.
        [−9]: Search your library for any number of Dragon creature cards, put them onto the battlefield, then shuffle.
    """, loyalty = "5")
    private val wyrmcaller = Cards.invent("Sarkhan, Ashen Wyrmcaller", "{1}{R}{R}", "Legendary Planeswalker — Sarkhan", """
        [+1]: You may discard a card. If you do, draw a card.
        [+1]: Add two mana in any combination of colors. Spend this mana only to cast Dragon spells.
        [−7]: Create four 5/5 red Dragon creature tokens with flying.
    """, loyalty = "3")
    private val brannoc = Cards.invent("Brannoc, Hill Warden M19c10", "{2}{G}{G}", "Legendary Planeswalker — Brannoc", "[+1]: You gain 1 life.", loyalty = "3")
    private val heave = Cards.invent("Faultline Heave", "{3}{R}", "Sorcery", "Destroy target land. Creatures without flying can't block this turn.")
    private val specter = Cards.invent("Grim Specter", "{3}{B}", "Creature — Specter", """
        Flying
        When this creature enters, target opponent discards a card.
        Whenever an opponent discards a card, that player loses 2 life.
    """, "1/3")
    private val pinch = Cards.invent("Cerebral Pinch M19c10", "{B}", "Sorcery", "Target player discards a card.")
    private val pyromancer = Cards.invent("Scornful Pyromancer", "{1}{R}", "Creature — Human Wizard", """
        {R}, {T}, Discard a card: Draw a card.
        {2}{R}, {T}, Sacrifice this creature: It deals 4 damage to target creature.
    """, "2/2")
    private val covenant = Cards.invent("Infernal Covenant", "{3}{B}{B}", "Enchantment", """
        When this enchantment enters, you draw four cards and you lose 4 life.
        At the beginning of your upkeep, if you control four or more Demons with different names, you win the game.
    """)
    private val charmweaver = Cards.invent("Satyr Charmweaver", "{1}{G}{W}", "Creature — Satyr Druid", "Whenever you cast an enchantment spell, draw a card.", "2/2")
    private val student = Cards.invent("Student of Constellations", "{3}{U}", "Creature — Human Artificer", "When this creature enters, if you control an artifact, draw a card.", "3/2")
    private val sphinx = Cards.invent("Skyreader Sphinx", "{5}{U}{U}", "Creature — Sphinx", """
        Flying
        Whenever a creature with flying attacks, you may draw a card.
    """, "3/7")

    private val gnat = Cards.invent("Dusk Gnat M19c10", "{B}", "Creature — Insect", "", "1/1")
    private val hound = Cards.invent("Ridge Hound M19c10", "{1}{R}", "Creature — Dog", "", "2/2")
    private val ogre = Cards.invent("Bulky Ogre M19c10", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val kestrel = Cards.invent("Cliff Kestrel M19c10", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val ambusher = Cards.invent("Hedge Ambusher M19c10", "{G}", "Creature — Elf", "Flash", "1/1")
    private val updraft = Cards.invent("Sudden Updraft M19c10", "{U}", "Instant", "Target creature gains flying until end of turn.")
    private val bauble = Cards.invent("Brass Bauble M19c10", "{1}", "Artifact", "")
    private val hearth = Cards.invent("Quiet Hearth M19c10", "{G}", "Enchantment", "")
    private val demons = listOf("Ashmaw", "Cinderhorn", "Gloomwing", "Pitbrand").map { Cards.invent("$it Demon M19c10", "{2}{B}", "Creature — Demon", "", "3/3") }

    /** Cast with X 5 the spell can't be countered: the counterspell resolves and does nothing (CR 101.2), and the damage is dealt. */
    // CR 101.2, 107.3, 701.6a
    @Test
    fun blastWithXFiveCantBeCountered() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(blast)
        bob.battlefield("Island", "Island")
        bob.hand("Denial")
        alice.casts(blast, x = 5, target = "bob")
        alice.passes()
        bob.casts("Denial", target = blast)
        allPass()
        allPass()
        expect {
            bob.life shouldBe 15
            bob.graveyard has "Denial"
            alice.graveyard has blast
        }
    }

    // CR 701.6a: with X 4 the spell can be countered
    @Test
    fun blastWithXFourIsCountered() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(blast)
        bob.battlefield("Island", "Island")
        bob.hand("Denial")
        alice.casts(blast, x = 4, target = "bob")
        alice.passes()
        bob.casts("Denial", target = blast)
        allPass()
        allPass()
        expect {
            bob.life shouldBe 20
            alice.graveyard has blast
        }
    }

    /** The sacrificed artifact deals the damage as it last existed. */
    // CR 602.2, 608.2h, 120.3
    @Test
    fun contraptionDealsTwoAfterItIsSacrificed() = scenario {
        alice.battlefield(contraption, "Mountain", "Mountain", "Mountain")
        alice.activates(contraption, target = "bob")
        expect { alice.graveyard has contraption }
        resolveAll()
        expect { bob.life shouldBe 18 }
    }

    /** With three players, only the target player and that player's creatures are dealt damage. */
    // CR 115.1, 120.3, 704.5g
    @Test
    fun sparkHitsThePlayerAndOnlyThatPlayersCreatures() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", kestrel)
        alice.hand(spark)
        bob.battlefield(gnat, hound)
        carol.battlefield(ambusher)
        alice.casts(spark, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 17
            bob.graveyard has gnat
            card(hound).view.obj?.damage shouldBe 1
            carol.life shouldBe 20
            carol.battlefield has ambusher
            alice.battlefield has kestrel
            alice.life shouldBe 20
        }
    }

    /** Another planeswalker's loyalty ability triggers nothing; a Sarkhan's does, and the damage resolves before the ability. */
    // CR 602.1, 603.2, 603.3 (the trigger goes on the Stack above the ability), 606.3
    @Test
    fun whelpTriggersOnlyOnASarkhansAbility() = scenario {
        alice.battlefield(whelp)
        alice.battlefield(wyrmcaller, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(brannoc, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(brannoc)
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 20
        }
        alice.activates(wyrmcaller, ability = 0)
        resolveAll()
        answer(Answer.Targets(listOf(target("bob"))))
        resolve()
        expect {
            bob.life shouldBe 19
            wyrmcaller.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    /** +2 deals 1 damage to each opponent and each creature they control, not to you or yours. */
    // CR 606.3, 120.3, 102.2 (each opponent, 3 players)
    @Test
    fun cinderheartHitsEachOpponentAndTheirCreatures() = scenario(players = 3) {
        alice.battlefield(cinderheart, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(gnat)
        bob.battlefield(kestrel, hound)
        carol.battlefield(ambusher)
        alice.activates(cinderheart, ability = 0)
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 20
            bob.graveyard has kestrel
            carol.graveyard has ambusher
            card(hound).view.obj?.damage shouldBe 1
            alice.battlefield has gnat
            cinderheart.counters(CounterKind.Loyalty) shouldBe 7
        }
    }

    // CR 606.3, 306.8 (damage to a planeswalker removes loyalty), 115.1
    @Test
    fun cinderheartMinusThreeHitsAPlaneswalker() = scenario {
        alice.battlefield(cinderheart, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield(brannoc, counters = listOf(CounterKind.Loyalty to 5))
        alice.activates(cinderheart, ability = 1, target = brannoc)
        resolveAll()
        expect {
            brannoc.counters(CounterKind.Loyalty) shouldBe 1
            cinderheart.counters(CounterKind.Loyalty) shouldBe 2
            bob.life shouldBe 20
        }
    }

    /** "Creatures without flying can't block this turn" changes no characteristics, so it is judged as the turn goes on: a creature
     * that enters afterwards can't block, one that gains flying afterwards can. */
    // CR 611.2c, 509.1b, 701.8
    @Test
    fun heaveStopsLaterNonfliersButNotALaterFlier() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", ogre)
        alice.hand(heave)
        bob.battlefield("Forest", "Island", hound, gnat, kestrel)
        bob.hand(updraft)
        alice.casts(heave, target = "Forest")
        resolveAll()
        expect { bob.graveyard has "Forest" }
        alice.passes()
        bob.casts(updraft, target = hound)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        expect { bob.graveyard has updraft }
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(gnat to ogre) }
        bob.blocks(hound to ogre, kestrel to ogre)
    }

    // CR 611.2c, 509.1b, 702.8a: a nonflier flashed in after the spell resolved can't block either
    @Test
    fun heaveStopsANonflierThatEntersLater() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", ogre)
        alice.hand(heave)
        bob.battlefield("Island", "Forest")
        bob.hand(ambusher)
        alice.casts(heave, target = "Island")
        resolveAll()
        alice.passes()
        bob.casts(ambusher)
        resolveAll()
        expect { bob.battlefield has ambusher }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ambusher to ogre) }
    }

    /** Each opponent's discard costs that player 2 life, the entering trigger's and a later spell's alike; yours costs nothing. */
    // CR 603.2, 701.9a, 119.3, 102.2 (3 players)
    @Test
    fun specterDrainsEveryOpponentWhoDiscards() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(specter, pinch, pinch, "Plains")
        bob.hand("Island")
        carol.hand("Forest")
        alice.casts(specter)
        resolveAll()
        answer(Answer.Targets(listOf(target("bob"))))
        resolveAll()
        expect {
            bob.graveyard has "Island"
            bob.life shouldBe 18
        }
        alice.casts(pinch, target = "carol")
        resolveAll()
        expect {
            carol.graveyard has "Forest"
            carol.life shouldBe 18
        }
        alice.casts(pinch, target = "alice")
        resolveAll()
        expect {
            alice.graveyard has "Plains"
            alice.life shouldBe 20
        }
    }

    /** Both abilities cost {T}: after the loot, the sacrifice ability can't be activated until it untaps. */
    // CR 602.2, 601.2h (an untapped permanent is needed to pay {T}), 701.9a
    @Test
    fun pyromancerTappedByItsLootCantSacrifice() = scenario {
        alice.battlefield(pyromancer, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand("Plains")
        alice.library("Island")
        bob.battlefield(ogre)
        alice.activates(pyromancer, ability = 0)
        resolveAll()
        expect {
            alice.graveyard has "Plains"
            alice.hand has "Island"
            pyromancer.tapped shouldBe true
        }
        assertFails { alice.activates(pyromancer, ability = 1, target = ogre) }
    }

    // CR 602.2, 608.2h (it deals the damage as it last existed), 704.5g
    @Test
    fun pyromancerSacrificedDealsFourToACreature() = scenario {
        alice.battlefield(pyromancer, "Mountain", "Mountain", "Mountain")
        bob.battlefield(ogre)
        alice.activates(pyromancer, ability = 1, target = ogre)
        expect { alice.graveyard has pyromancer }
        resolveAll()
        expect { bob.graveyard has ogre }
    }

    // CR 121.1, 119.3, 603.3
    @Test
    fun covenantDrawsFourForFourLife() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(covenant)
        alice.library("Plains", "Island", "Swamp", "Mountain", "Forest")
        alice.casts(covenant)
        resolveAll()
        expect {
            alice.hand.size shouldBe 4
            alice.library.size shouldBe 1
            alice.life shouldBe 16
        }
    }

    /** Four Demons with four names win at upkeep; four Demons with only three names don't. */
    // CR 104.2b, 603.4, 201.2
    @Test
    fun covenantWinsWithFourDifferentlyNamedDemons() = scenario {
        alice.battlefield(covenant, *demons.toTypedArray())
        beginStep(TurnStep.Upkeep)
        resolve()
        assertEquals(GameResult.Won(alice.id), Engine.result(state))
    }

    // CR 603.4, 201.2: two Demons sharing a name count once
    @Test
    fun covenantNeedsFourDifferentNames() = scenario {
        alice.battlefield(covenant, demons[0], demons[0], demons[1], demons[2])
        beginStep(TurnStep.Upkeep)
        resolveAll()
        assertNull(Engine.result(state))
        expect { stack.size shouldBe 0 }
    }

    /** An enchantment spell draws a card on cast, before it resolves; a creature spell doesn't. */
    // CR 601.2i, 603.2
    @Test
    fun charmweaverDrawsForEnchantmentSpellsOnly() = scenario {
        alice.battlefield(charmweaver, "Forest", "Forest")
        alice.hand(hearth, ambusher)
        alice.library("Plains", "Island")
        alice.casts(hearth)
        expect { stack.size shouldBe 2 }
        resolve()
        expect {
            alice.hand.size shouldBe 2
            alice.hand has "Plains"
        }
        resolveAll()
        alice.casts(ambusher)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            alice.library has "Island"
        }
    }

    // CR 603.4: with an artifact it draws; without one it doesn't trigger
    @Test
    fun studentDrawsOnlyWithAnArtifact() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", bauble)
        alice.hand(student)
        alice.library("Plains", "Island")
        alice.casts(student)
        resolveAll()
        expect {
            alice.hand has "Plains"
            alice.library.size shouldBe 1
        }
    }

    // CR 603.4
    @Test
    fun studentDrawsNothingWithoutAnArtifact() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(student)
        alice.library("Plains", "Island")
        alice.casts(student)
        resolveAll()
        expect {
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 2
        }
    }

    /** An opponent's flier attacking you triggers it once per flier; a creature without flying doesn't. */
    // CR 508.1, 603.2, 603.5
    @Test
    fun sphinxDrawsForEachFlierAttackingEvenAnOpponents() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(sphinx)
        alice.library("Plains", "Island", "Swamp")
        bob.battlefield(kestrel, hound)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(kestrel, hound)
        resolveAll()
        alice.answers(Answer.YesNo(true))
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            stack.size shouldBe 0
        }
    }
}
