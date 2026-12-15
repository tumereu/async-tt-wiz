package arcanum.engine.sets.m21

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.engine.state.TargetRef
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** Chunk 1 of M21: Auras. Enthralling Hold's targeting restriction is the one new rule; the others are checked once on the board. */
class M21Chunk01EnchantScenariosTest {
    private val hold = Cards.invent("Gripping Hold", "{3}{U}{U}", "Enchantment — Aura", """
        Enchant creature
        You can't choose an untapped creature as this spell's target as you cast it.
        You control enchanted creature.
    """)
    private val sphere = Cards.invent("Frost Sphere", "{3}{U}", "Enchantment — Aura", """
        Flash
        Enchant creature
        When this Aura enters, tap enchanted creature.
        Enchanted creature doesn't untap during its controller's untap step.
    """)
    private val embrace = Cards.invent("Fiendish Embrace", "{1}{B}{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +3/+1, has flying, and is a Demon in addition to its other types.
        You may cast this card from your graveyard by paying 3 life and discarding a card in addition to paying its other costs.
    """)
    private val rite = Cards.invent("Knighting Rite", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2, has first strike, and is a Knight in addition to its other types. (It deals combat damage before creatures without first strike.)
    """)
    private val chains = Cards.invent("Binding Chains", "{3}{W}", "Enchantment — Aura", """
        Enchant permanent
        When this Aura enters, you gain 4 life.
        Enchanted permanent can't attack or block, and its activated abilities can't be activated unless they're mana abilities.
    """)
    private val rage = Cards.invent("Rage of the Cursed", "{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2 and attacks each combat if able.
    """)
    private val memory = Cards.invent("Scarred Memory", "{1}{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+0 and has "When this creature dies, draw a card."
    """)
    private val blessing = Cards.invent("Blessing of Promise", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has "Whenever you gain life, put that many +1/+1 counters on this creature."
    """)
    private val read = Cards.invent("Studious Read", "{2}{U}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, draw two cards, then discard a card.
        Enchanted creature gets +1/+1 and has flying.
    """)
    private val drills = Cards.invent("Practice Drills", "{1}{G}", "Enchantment — Aura", """
        Enchant creature you control
        When this Aura enters, draw a card.
        Enchanted creature gets +1/+0 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
    """)
    private val bear = Cards.invent("Core Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Core Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val elf = Cards.invent("Core Elf", "{G}", "Creature — Elf", """
        {T}: Add {G}.
        {1}: Core Elf gets +1/+0 until end of turn.
    """, "1/1")
    private val rouse = Cards.invent("Core Rouse", "{U}", "Instant", "Untap target creature.")
    private val heal = Cards.invent("Core Heal", "{W}", "Instant", "You gain 3 life.")
    private val strike = Cards.invent("Core Strike", "{B}", "Instant", "Destroy target creature.")

    // CR 601.2c: an untapped creature can't be chosen as the spell's target; a tapped one can
    @Test
    fun grippingHoldOffersOnlyTappedCreatures() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", bear)
        bob.battlefield(ogre, tapped = true)
        bob.battlefield(elf)
        alice.hand(hold)
        alice.casts(hold)
        val options = decision<Decision.Targets>().options
        assertTrue(TargetRef.Object(card(ogre)) in options, "The tapped creature is offered: $options")
        assertTrue(options.none { it == TargetRef.Object(card(bear)) || it == TargetRef.Object(card(elf)) }, "Untapped creatures aren't offered: $options")
    }

    private val lynx = Cards.invent("Core Lynx", "{1}{W}", "Creature — Cat", "", "2/1")
    private val hound = Cards.invent("Core Hound", "{2}{G}", "Creature — Dog", "", "3/3")

    // CR 601.2c, 613.1b: with three players, only tapped creatures of every player are offered; the caster takes the chosen
    // creature of either opponent, and the other opponent's creatures stay theirs
    @Test
    fun grippingHoldWithThreePlayersOffersEachPlayersTappedCreatures() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", bear)
        bob.battlefield(ogre, tapped = true)
        bob.battlefield(elf)
        carol.battlefield(lynx, tapped = true)
        carol.battlefield(hound)
        alice.hand(hold)
        alice.casts(hold)
        val options = decision<Decision.Targets>().options
        assertTrue(TargetRef.Object(card(ogre)) in options && TargetRef.Object(card(lynx)) in options,
            "Both opponents' tapped creatures are offered: $options")
        assertTrue(options.none { it in listOf(bear, elf, hound).map { c -> TargetRef.Object(card(c)) } },
            "No untapped creature is offered: $options")
        answer(Answer.Targets(listOf(TargetRef.Object(card(lynx)))))
        playOut()
        resolveAll()
        expect {
            lynx.controller shouldBe alice.id
            hound.controller shouldBe carol.id
            ogre.controller shouldBe bob.id
            hold.zone shouldBe Zone.Battlefield
        }
    }

    // CR 613.1b, 303.4a: its controller controls the enchanted creature
    @Test
    fun grippingHoldTakesTheCreature() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        bob.battlefield(ogre, tapped = true)
        alice.hand(hold)
        alice.casts(hold, target = ogre)
        resolveAll()
        expect {
            ogre.controller shouldBe alice.id
            hold.zone shouldBe Zone.Battlefield
        }
    }

    // CR 601.2c, 608.2b: the restriction applies only as it's cast; the creature untapping in response doesn't make the target illegal
    @Test
    fun grippingHoldStillResolvesWhenTheCreatureUntaps() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        bob.battlefield("Island")
        bob.battlefield(ogre, tapped = true)
        alice.hand(hold)
        bob.hand(rouse)
        alice.casts(hold, target = ogre)
        alice.passes()
        bob.casts(rouse, target = ogre)
        resolveAll()
        expect {
            hold.zone shouldBe Zone.Battlefield
            ogre.controller shouldBe alice.id
            ogre.tapped shouldBe false
        }
    }

    // CR 601.2c: with no tapped creature the Aura has no legal target and can't be cast
    @Test
    fun grippingHoldNeedsATappedCreature() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", bear)
        bob.battlefield(ogre)
        alice.hand(hold)
        assertFails { alice.casts(hold) }
    }

    // CR 702.8a, 303.4f: flash; it taps the creature as it enters
    @Test
    fun frostSphereTapsWhenItEnters() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        bob.battlefield(ogre)
        alice.hand(sphere)
        alice.casts(sphere, target = ogre)
        resolveAll()
        expect { ogre.tapped shouldBe true }
    }

    // CR 502.3: the enchanted creature stays tapped through its controller's untap step
    @Test
    fun frostSphereHoldsTheCreatureThroughUntap() = scenario {
        alice.battlefield(sphere)
        bob.battlefield(ogre, bear, tapped = true)
        bob.library("Island", "Island")
        alice.library("Island", "Island")
        attach(sphere, ogre)
        turn(number = 1, active = alice, step = TurnStep.PrecombatMain)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            ogre.tapped shouldBe true
            bear.tapped shouldBe false
        }
    }

    // CR 601.3b, 118.8: cast from the graveyard by paying 3 life and discarding a card; the Aura grants +3/+1, flying and Demon
    @Test
    fun fiendishEmbraceFromTheGraveyard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", bear)
        alice.graveyard(embrace)
        alice.hand(ogre)
        alice.casts(embrace, target = bear, choosing = listOf(ogre))
        resolveAll()
        expect {
            alice.life shouldBe 17
            alice.graveyard has ogre
            embrace.zone shouldBe Zone.Battlefield
            bear.power shouldBe 5
            bear.toughness shouldBe 3
            bear hasKeyword Keyword.Flying.kind
            bear.subtypes.toSet() shouldBe setOf(Subtype("Bear"), Subtype("Demon"))
        }
    }

    // CR 613.4c, 205.1b, 702.7a
    @Test
    fun knightingRiteGrantsStatsStrikeAndType() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", bear)
        alice.hand(rite)
        alice.casts(rite, target = bear)
        resolveAll()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
            bear hasKeyword Keyword.FirstStrike.kind
            bear.subtypes.toSet() shouldBe setOf(Subtype("Bear"), Subtype("Knight"))
        }
    }

    // CR 508.1, 509.1, 602.5, 605.1a: the enchanted permanent can't attack or block or use non-mana activated abilities, but its mana ability works
    @Test
    fun bindingChainsStopsAttackBlockAndNonManaAbilities() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", elf)
        bob.battlefield(bear)
        alice.hand(chains)
        alice.casts(chains, target = elf)
        resolveAll()
        expect { alice.life shouldBe 24 }
        assertFails { alice.activates(elf, ability = 1) }
        alice.activates(elf, ability = 0)
        expect { alice.life shouldBe 24 }
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(elf) }
    }

    // CR 509.1a: the enchanted creature of an opponent can't block
    @Test
    fun bindingChainsStopsBlocking() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", bear)
        bob.battlefield(ogre)
        alice.hand(chains)
        alice.casts(chains, target = ogre)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        allPass()
        assertFails { bob.blocks(ogre to bear) }
    }

    // CR 508.1d: the enchanted creature attacks each combat if able
    @Test
    fun rageOfTheCursedForcesAnAttack() = scenario {
        alice.battlefield("Mountain", bear)
        alice.hand(rage)
        alice.casts(rage, target = bear)
        resolveAll()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks() }
    }

    // CR 613.1f, 603.10a: the creature's own granted dies trigger draws its controller a card
    @Test
    fun scarredMemoryDrawsWhenTheCreatureDies() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", bear)
        alice.hand(memory, strike)
        alice.library("Island")
        alice.casts(memory, target = bear)
        resolveAll()
        expect { bear.power shouldBe 4 }
        alice.casts(strike, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            alice.hand has "Island"
        }
    }

    // CR 613.1f, 120.3 and 119.9: gaining life puts that many counters on the creature
    @Test
    fun blessingOfPromiseCountsTheLifeGained() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", bear)
        alice.hand(blessing, heal)
        alice.casts(blessing, target = bear)
        resolveAll()
        alice.casts(heal)
        resolveAll()
        expect {
            bear.power shouldBe 5
            bear.toughness shouldBe 5
        }
    }

    // CR 121.1: draw two cards, then discard a card; +1/+1 and flying
    @Test
    fun studiousReadLoots() = scenario {
        alice.battlefield("Island", "Island", "Island", bear)
        alice.hand(read)
        alice.library("Forest", "Island")
        alice.casts(read, target = bear)
        resolveAll()
        alice.chooses("Forest")
        resolveAll()
        expect {
            alice.hand has "Island"
            alice.graveyard has "Forest"
            bear.power shouldBe 3
            bear hasKeyword Keyword.Flying.kind
        }
    }

    // CR 303.4a, 303.4d: it can enchant only a creature its controller controls
    @Test
    fun practiceDrillsEnchantsOnlyYourCreature() = scenario {
        alice.battlefield("Forest", "Forest", bear)
        bob.battlefield(ogre)
        alice.hand(drills)
        alice.library("Island")
        alice.casts(drills)
        val options = decision<Decision.Targets>().options
        assertTrue(options.none { it == TargetRef.Object(card(ogre)) }, "An opponent's creature isn't offered: $options")
        answer(Answer.Targets(listOf(TargetRef.Object(card(bear)))))
        playOut()
        resolveAll()
        expect {
            alice.hand has "Island"
            bear.power shouldBe 3
            bear hasKeyword Keyword.Trample.kind
        }
    }
}
