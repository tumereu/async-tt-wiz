package arcanum.engine.sets.kld

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Kaladesh chunk 05 in play: energy (CR 107.14, 122.1) got by entering, landfall, upkeep, casting and combat damage, and paid for mana
 * abilities, activated abilities, "you may pay … If you do" on an attack and "unless you pay" at the end step. The invented names carry
 * the oracle text of Aether Hub, Servant of the Conduit, Architect of the Untamed, Aethersquall Ancient, Aethertorch Renegade, Bristling
 * Hydra, Eddytrail Hawk, Longtusk Cub, Lathnu Hellion, Multiform Wonder, Electrostatic Pummeler, Era of Innovation, Aetherstorm Roc and
 * Dynavolt Tower.
 */
class KldChunk05PlayerCountersScenariosTest {
    private val energy = CounterKind.Energy
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val depot = Cards.invent("Sparkwell Depot", null, "Land", """
        When this land enters, you get {E} (an energy counter).
        {T}: Add {C}.
        {T}, Pay {E}: Add one mana of any color.
    """)
    private val acolyte = Cards.invent("Acolyte of the Lifeline", "{1}{G}", "Creature — Elf Druid", """
        When this creature enters, you get {E}{E} (two energy counters).
        {T}, Pay {E}: Add one mana of any color.
    """, "2/2")
    private val shaper = Cards.invent("Shaper of the Wildgrowth", "{2}{G}", "Creature — Elf Artificer Druid", """
        Landfall — Whenever a land you control enters, you get {E} (an energy counter).
        Pay eight {E}: Create a 6/6 colorless Beast artifact creature token.
    """, "2/3")
    private val leviathan = Cards.invent("Stormcurrent Leviathan", "{5}{U}{U}", "Creature — Leviathan", """
        Flying
        At the beginning of your upkeep, you get {E}{E}{E} (three energy counters).
        Pay eight {E}: Return all other creatures to their owners' hands. Activate only as a sorcery.
    """, "6/6")
    private val renegade = Cards.invent("Coilflare Renegade", "{2}{R}", "Creature — Human Rogue", """
        When this creature enters, you get {E}{E}{E}{E} (four energy counters).
        {T}, Pay {E}{E}: This creature deals 1 damage to target creature.
        {T}, Pay eight {E}: This creature deals 6 damage to target player or planeswalker.
    """, "1/2")
    private val hydra = Cards.invent("Quillback Hydra", "{2}{G}{G}", "Creature — Hydra", """
        When this creature enters, you get {E}{E}{E} (three energy counters).
        Pay {E}{E}{E}: Put a +1/+1 counter on this creature. It gains hexproof until end of turn.
    """, "4/3")
    private val hawk = Cards.invent("Driftcurrent Hawk", "{1}{W}", "Creature — Bird", """
        Flying
        When this creature enters, you get {E}{E} (two energy counters).
        Whenever this creature attacks, you may pay {E}. If you do, another target attacking creature gains flying until end of turn.
    """, "1/2")
    private val kitten = Cards.invent("Broadtusk Kitten", "{1}{G}", "Creature — Cat", """
        Whenever this creature deals combat damage to a player, you get {E}{E} (two energy counters).
        Pay {E}{E}: Put a +1/+1 counter on this creature.
    """, "2/2")
    private val hellion = Cards.invent("Scorchplain Hellion", "{2}{R}", "Creature — Hellion", """
        Haste
        When this creature enters, you get {E}{E} (two energy counters).
        At the beginning of your end step, sacrifice this creature unless you pay {E}{E}.
    """, "4/4")
    private val marvel = Cards.invent("Shapeshift Marvel", "{5}", "Artifact Creature — Construct", """
        When this creature enters, you get {E}{E}{E} (three energy counters).
        Pay {E}: This creature gains your choice of flying, vigilance, or lifelink until end of turn.
        Pay {E}: This creature gets +2/-2 or -2/+2 until end of turn.
    """, "3/3")
    private val bruiser = Cards.invent("Staticcoil Bruiser", "{3}", "Artifact Creature — Construct", """
        When this creature enters, you get {E}{E}{E} (three energy counters).
        Pay {E}{E}{E}: This creature gets +X/+X until end of turn, where X is its power.
    """, "1/1")
    private val age = Cards.invent("Age of Tinkering", "{1}{U}", "Enchantment", """
        Whenever an artifact or Artificer you control enters, you may pay {1}. If you do, you get {E}{E} (two energy counters).
        Pay six {E}, Sacrifice this enchantment: Draw three cards.
    """)
    private val roc = Cards.invent("Gustcharge Roc", "{2}{W}{W}", "Creature — Bird", """
        Flying
        Whenever this creature or another creature you control enters, you get {E} (an energy counter).
        Whenever this creature attacks, you may pay {E}{E}. If you do, put a +1/+1 counter on it and tap up to one target creature defending player controls.
    """, "3/3")
    private val spire = Cards.invent("Arcvolt Spire", "{3}", "Artifact", """
        Whenever you cast an instant or sorcery spell, you get {E}{E} (two energy counters).
        {T}, Pay {E}{E}{E}{E}{E}: This artifact deals 3 damage to any target.
    """)

    // CR 605.1a, 107.14: mana abilities paid with energy make coloured mana; CR 122.1: the land's enters trigger gives energy
    @Test
    fun energyPaysForManaOfAnyColor() = scenario {
        alice.hand(depot, Plain.heal, Plain.elf)
        alice.battlefield(acolyte)
        alice.counters(energy, 1)
        alice.plays(depot)
        resolveAll()
        expect { alice.counters(energy) shouldBe 2 }
        alice.casts(Plain.heal, paying = listOf("$depot:W"))
        resolveAll()
        alice.casts(Plain.elf, paying = listOf("$acolyte:G"))
        resolveAll()
        expect {
            alice.life shouldBe 22
            Plain.elf.zone shouldBe Zone.Battlefield
            depot.tapped shouldBe true
            acolyte.tapped shouldBe true
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 207.2c, 603.2: landfall gives energy; CR 107.14: eight energy pays for a 6/6 colorless Beast artifact creature token (CR 111.4)
    @Test
    fun landfallEnergyBuysABeast() = scenario {
        alice.battlefield(shaper)
        alice.counters(energy, 7)
        alice.hand("Forest")
        alice.plays("Forest")
        resolveAll()
        expect { alice.counters(energy) shouldBe 8 }
        alice.activates(shaper)
        resolveAll()
        expect {
            val beast = CardRef(tokens("Beast Token").single(), "beast")
            beast.power shouldBe 6
            beast.toughness shouldBe 6
            beast.colors shouldBe emptyList()
            beast.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 503.1a: the upkeep trigger; CR 602.5d: at sorcery speed, every other creature goes to its owner's hand (CR 400.7), with 3 players
    @Test
    fun upkeepEnergyThenEveryOtherCreatureReturnsToItsOwnersHand() = scenario(players = 3) {
        alice.battlefield(leviathan, Plain.bear)
        alice.counters(energy, 5)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.elf)
        carol.library("Forest", "Forest")
        aliceUpkeep()
        resolveAll()
        expect { alice.counters(energy) shouldBe 8 }
        advanceTo(TurnStep.PrecombatMain)
        alice.activates(leviathan)
        resolveAll()
        expect {
            leviathan.zone shouldBe Zone.Battlefield
            alice.hand has Plain.bear
            bob.hand has Plain.ogre
            carol.hand has Plain.elf
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 107.14: {T} and eight energy pay for 6 damage to a player; the first ability, for 1 damage to a creature
    @Test
    fun renegadeSpendsEnergyOnDamage() = scenario {
        alice.battlefield(renegade)
        alice.counters(energy, 8)
        alice.activates(renegade, ability = 1, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 14
            alice.counters(energy) shouldBe 0
            renegade.tapped shouldBe true
        }
    }

    // CR 122.1: a +1/+1 counter; CR 702.11: hexproof until end of turn, so an opponent can't target it
    @Test
    fun hydraGetsACounterAndHexproof() = scenario {
        alice.battlefield(hydra)
        alice.counters(energy, 3)
        alice.activates(hydra)
        resolveAll()
        expect {
            hydra.counters(p1p1) shouldBe 1
            hydra.power shouldBe 5
            hydra hasKeyword Keyword.Hexproof.kind
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 603.3d, 601.2c, 115.10: the target is chosen as the trigger is put on the Stack, and "another target attacking creature"
    // excludes the hawk (two other attackers, so the choice isn't forced); CR 118.12, 608.2c: "you may pay {E}" is asked as it resolves
    @Test
    fun hawkGivesAnotherAttackerFlying() = scenario {
        alice.battlefield(hawk, Plain.bear, Plain.ogre)
        alice.counters(energy, 1)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hawk, Plain.bear, Plain.ogre)
        resolveAll()
        val slot = decision<Decision.Targets>()
        assertEquals(setOf(target(Plain.bear), target(Plain.ogre)), slot.options.toSet())
        answer(Answer.Targets(listOf(target(Plain.bear))))
        resolveAll()
        may(true)
        resolveAll()
        expect {
            Plain.bear hasKeyword Keyword.Flying.kind
            Plain.ogre lacksKeyword Keyword.Flying.kind
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 510.3a: combat damage to a player gives two energy; CR 107.14: two energy pay for a +1/+1 counter
    @Test
    fun kittenGetsEnergyFromCombatDamageAndGrows() = scenario {
        alice.battlefield(kitten)
        hits(kitten)
        expect {
            bob.life shouldBe 18
            alice.counters(energy) shouldBe 2
        }
        alice.activates(kitten)
        resolveAll()
        expect {
            kitten.counters(p1p1) shouldBe 1
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 118.12a: without two energy the hellion is sacrificed at the end step
    @Test
    fun hellionIsSacrificedUnlessEnergyIsPaid() = scenario {
        alice.battlefield(hellion)
        alice.counters(energy, 1)
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            hellion.zone shouldBe Zone.Graveyard
            alice.counters(energy) shouldBe 1
        }
    }

    // CR 118.12a: paying two energy keeps it
    @Test
    fun hellionStaysWhenEnergyIsPaid() = scenario {
        alice.battlefield(hellion)
        alice.counters(energy, 3)
        advanceTo(TurnStep.End)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            hellion.zone shouldBe Zone.Battlefield
            alice.counters(energy) shouldBe 1
        }
    }

    // CR 608.2d: the controller chooses one of three keywords, then one of two power/toughness changes, as each ability resolves
    @Test
    fun marvelGainsTheChosenKeywordAndChange() = scenario {
        alice.battlefield(marvel)
        alice.counters(energy, 2)
        alice.activates(marvel, ability = 0)
        resolveAll()
        option("vigilance")
        resolveAll()
        alice.activates(marvel, ability = 1)
        resolveAll()
        option("-2/+2")
        resolveAll()
        expect {
            marvel hasKeyword Keyword.Vigilance.kind
            marvel lacksKeyword Keyword.Flying.kind
            marvel lacksKeyword Keyword.Lifelink.kind
            marvel.power shouldBe 1
            marvel.toughness shouldBe 5
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 608.2h: X is its power as the ability resolves and doesn't change afterwards; CR 613.4c
    @Test
    fun bruiserDoublesItsPowerOnceLockedIn() = scenario {
        alice.battlefield(bruiser, "Forest")
        alice.hand(Plain.pump)
        alice.counters(energy, 6)
        alice.activates(bruiser)
        resolveAll()
        expect { bruiser.power shouldBe 2 }
        alice.casts(Plain.pump, target = bruiser)
        resolveAll()
        expect {
            bruiser.power shouldBe 3
            bruiser.toughness shouldBe 3
        }
        alice.activates(bruiser)
        resolveAll()
        expect {
            bruiser.power shouldBe 6
            bruiser.toughness shouldBe 6
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 603.2: an artifact entering triggers; CR 118.12: paying {1} gives two energy; CR 602.2b: six energy and sacrificing it draw three
    @Test
    fun ageGivesEnergyForArtifactsThenDrawsThree() = scenario {
        alice.battlefield(age, "Island", "Island", "Island")
        alice.hand(Plain.idol)
        alice.library("Island", "Island", "Island", "Island")
        alice.counters(energy, 4)
        alice.casts(Plain.idol, paying = listOf("Island", "Island#1"))
        resolveAll()
        may(true)
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect { alice.counters(energy) shouldBe 6 }
        alice.activates(age)
        resolveAll()
        expect {
            age.zone shouldBe Zone.Graveyard
            alice.hand.size shouldBe 3
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 603.2: the roc entering and another creature entering each give energy
    @Test
    fun rocAndAnotherCreatureEnteringGiveEnergy() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Forest")
        alice.hand(roc, Plain.elf)
        alice.casts(roc, paying = listOf("Plains", "Plains#1", "Plains#2", "Plains#3"))
        resolveAll()
        alice.casts(Plain.elf)
        resolveAll()
        expect { alice.counters(energy) shouldBe 2 }
    }

    // CR 506.2, 508.1b: with 3 players only the attacked player's creatures can be targeted; CR 115.6: up to one; CR 118.12, 608.2c
    @Test
    fun rocTapsACreatureOfTheDefendingPlayer() = scenario(players = 3) {
        alice.battlefield(roc)
        alice.counters(energy, 2)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(roc, defender = "carol")
        resolveAll()
        val slot = decision<Decision.Targets>()
        assertEquals(listOf(target(Plain.ogre)), slot.options)
        answer(Answer.Targets(slot.options))
        resolveAll()
        may(true)
        resolveAll()
        expect {
            roc.counters(p1p1) shouldBe 1
            Plain.ogre.tapped shouldBe true
            Plain.bear.tapped shouldBe false
            alice.counters(energy) shouldBe 0
        }
    }

    // CR 601.2i: casting an instant gives two energy; CR 107.14: five energy and {T} deal 3 damage to any target
    @Test
    fun spireChargesFromSpellsAndFires() = scenario {
        alice.battlefield(spire, "Mountain")
        alice.hand(Plain.shock)
        alice.counters(energy, 3)
        alice.casts(Plain.shock, target = "bob")
        resolveAll()
        expect { alice.counters(energy) shouldBe 5 }
        alice.activates(spire, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 15
            alice.counters(energy) shouldBe 0
        }
    }
}
