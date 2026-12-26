package arcanum.engine.sets.kld

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.payYes
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Kaladesh chunk 06 in play: pumps and keywords until end of turn, more for artifact creatures, Vehicles made creatures (CR 205.1b),
 * affinity (CR 702.41), and triggers on artifacts entering, combat, untapping and getting energy. The invented names carry the oracle
 * text of Built to Last, Built to Smash, Demon of Dark Schemes, Engineered Might, Gearseeker Serpent, Hazardous Conditions, Hijack, Key
 * to the City, Nature's Way, Salivating Gremlins, Skyship Stalker, Start Your Engines, Subtle Strike, Territorial Gorger, Toolcraft
 * Exemplar and Weldfast Wingsmith.
 */
class KldChunk06ApplyScenariosTest {
    private val energy = CounterKind.Energy
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val endure = Cards.invent("Forged to Endure", "{W}", "Instant",
        "Target creature gets +2/+2 until end of turn. If it's an artifact creature, it gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)")
    private val shatter = Cards.invent("Forged to Shatter", "{R}", "Instant",
        "Target attacking creature gets +3/+3 until end of turn. If it's an artifact creature, it gains trample until end of turn.")
    private val fiend = Cards.invent("Fiend of Grim Designs", "{3}{B}{B}{B}", "Creature — Demon", """
        Flying
        When this creature enters, all other creatures get -2/-2 until end of turn.
        Whenever another creature dies, you get {E} (an energy counter).
        {2}{B}, Pay {E}{E}{E}{E}: Put target creature card from a graveyard onto the battlefield tapped under your control.
    """, "5/5")
    private val strength = Cards.invent("Contrived Strength", "{3}{G}{W}", "Sorcery", """
        Choose one —
        • Target creature gets +5/+5 and gains trample until end of turn.
        • Creatures you control get +2/+2 and gain vigilance until end of turn.
    """)
    private val serpent = Cards.invent("Cogwise Serpent", "{5}{U}{U}", "Creature — Serpent", """
        Affinity for artifacts (This spell costs {1} less to cast for each artifact you control.)
        {5}{U}: This creature can't be blocked this turn.
    """, "5/6")
    private val miasma = Cards.invent("Perilous Miasma", "{2}{B}{G}", "Sorcery",
        "Creatures with no counters on them get -2/-2 until end of turn.")
    private val commandeer = Cards.invent("Commandeered Goods", "{1}{R}{R}", "Sorcery",
        "Gain control of target artifact or creature until end of turn. Untap it. It gains haste until end of turn.")
    private val passkey = Cards.invent("Passkey of the Metropolis", "{2}", "Artifact", """
        {T}, Discard a card: Up to one target creature can't be blocked this turn.
        Whenever this artifact becomes untapped, you may pay {2}. If you do, draw a card.
    """)
    private val way = Cards.invent("Way of the Thicket", "{1}{G}", "Sorcery",
        "Target creature you control gains vigilance and trample until end of turn. It deals damage equal to its power to target creature you don't control.")
    private val gremlins = Cards.invent("Drooling Gremlins", "{2}{R}", "Creature — Gremlin",
        "Whenever an artifact you control enters, this creature gets +2/+0 and gains trample until end of turn.", "2/3")
    private val artificer = Cards.invent("Solderquick Artificer", "{3}{U}", "Creature — Human Artificer",
        "Whenever an artifact you control enters, this creature gains flying until end of turn.", "3/3")
    private val prowler = Cards.invent("Skyhull Prowler", "{2}{R}{R}", "Creature — Cat Dragon", """
        Flying
        {R}: This creature gets +1/+0 until end of turn.
        {R}: This creature gains first strike until end of turn.
        {R}: This creature gains haste until end of turn.
    """, "3/3")
    private val rev = Cards.invent("Rev the Motors", "{3}{R}", "Sorcery",
        "Vehicles you control become artifact creatures until end of turn. Creatures you control get +2/+0 until end of turn.")
    private val cut = Cards.invent("Deft Cut", "{1}{B}", "Instant", """
        Choose one or both —
        • Target creature gets -1/-1 until end of turn.
        • Put a +1/+1 counter on target creature.
    """)
    private val glutton = Cards.invent("Borderland Glutton", "{3}{R}", "Creature — Gremlin", """
        Trample
        Whenever you get one or more {E} (energy counters), this creature gets +2/+2 until end of turn.
    """, "2/2")
    private val paragon = Cards.invent("Gearwork Paragon", "{W}", "Creature — Dwarf Artificer",
        "At the beginning of combat on your turn, if you control an artifact, this creature gets +2/+1 until end of turn. If you control three or more artifacts, it also gains first strike until end of turn.", "1/1")

    // Supporting cards
    private val barge = Cards.invent("Kld06 Festooned Barge", "{3}", "Legendary Enchantment Artifact — Vehicle", "Crew 2", "3/4")
    private val dray = Cards.invent("Kld06 Freight Dray", "{2}", "Artifact — Vehicle", "Crew 1", "2/2")
    private val stag = Cards.invent("Kld06 Hearthglow Stag", "{2}{G}", "Creature — Elk", "Lifelink", "3/3")
    private val siphon = Cards.invent("Kld06 Spark Siphon", "{R}", "Instant", "You get {E}{E} (two energy counters).")

    // CR 608.2h, 702.12b: only the artifact creature is indestructible, and the destroy spell leaves it; both get +2/+2
    @Test
    fun endureProtectsOnlyAnArtifactCreature() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp", "Swamp", Plain.golem, Plain.bear)
        alice.hand(endure, endure, Plain.doom, Plain.doom)
        alice.casts(endure, target = Plain.golem)
        resolveAll()
        alice.casts(endure, target = Plain.bear)
        resolveAll()
        expect {
            Plain.golem.power shouldBe 5
            Plain.golem.toughness shouldBe 5
            Plain.golem hasKeyword Keyword.Indestructible.kind
            Plain.bear.power shouldBe 4
            Plain.bear.toughness shouldBe 4
            Plain.bear lacksKeyword Keyword.Indestructible.kind
        }
        alice.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            Plain.golem.zone shouldBe Zone.Battlefield
            Plain.bear.zone shouldBe Zone.Graveyard
        }
    }

    /** [attacker] attacks, Bob's 1/1 blocks it, and it's pumped before damage. */
    private fun Scenario.shatterABlockedAttacker(attacker: String) {
        alice.battlefield("Mountain", attacker)
        bob.battlefield(Plain.elf)
        alice.hand(shatter)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.elf to attacker)
        alice.casts(shatter, target = attacker)
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        if (pending is Decision.Divide) divideAsSuggested()
    }

    // CR 702.19b: a 6/6 artifact creature with trample blocked by a 1/1 deals 5 to the player
    @Test
    fun shatterGivesAnArtifactCreatureTrample() = scenario {
        shatterABlockedAttacker(Plain.golem)
        expect {
            Plain.golem.power shouldBe 6
            Plain.golem.toughness shouldBe 6
            Plain.golem hasKeyword Keyword.Trample.kind
            Plain.elf.zone shouldBe Zone.Graveyard
            bob.life shouldBe 15
        }
    }

    // CR 509.1h: any other blocked creature gets only +3/+3
    @Test
    fun shatterGivesAnotherCreatureNoTrample() = scenario {
        shatterABlockedAttacker(Plain.bear)
        expect {
            Plain.bear.power shouldBe 5
            Plain.bear lacksKeyword Keyword.Trample.kind
            bob.life shouldBe 20
        }
    }

    // CR 704.3, 603.2c: every player's creatures shrink, each that dies is one energy; CR 110.2a: a card from an opponent's graveyard
    // enters tapped under your control and stays its owner's
    @Test
    fun fiendTurnsDeathsIntoACreatureOfAnyGraveyard() = scenario(players = 3) {
        alice.battlefield(*Array(9) { "Swamp" }, Plain.elf)
        alice.counters(energy, 2)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.dragon)
        carol.graveyard(Plain.giant)
        alice.hand(fiend)
        alice.casts(fiend)
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.dragon.power shouldBe 2
            Plain.dragon.toughness shouldBe 2
            fiend.power shouldBe 5
            alice.counters(energy) shouldBe 4
            bob.counters(energy) shouldBe 0
        }
        alice.activates(fiend, targets = listOf(Plain.giant))
        resolveAll()
        expect {
            alice.counters(energy) shouldBe 0
            Plain.giant.zone shouldBe Zone.Battlefield
            Plain.giant.tapped shouldBe true
            Plain.giant.controller shouldBe alice.id
            // CR 611.2c: it wasn't there when the -2/-2 began
            Plain.giant.toughness shouldBe 5
        }
        assertEquals(carol.id, state.objOrThrow(card(Plain.giant)).owner)
    }

    // CR 700.2a: the mode chosen is the only one followed
    @Test
    fun strengthPumpsOneCreature() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Plains", "Plains", Plain.bear, Plain.elf)
        alice.hand(strength)
        alice.casts(strength, modes = listOf(0), target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 7
            Plain.bear.toughness shouldBe 7
            Plain.bear hasKeyword Keyword.Trample.kind
            Plain.bear lacksKeyword Keyword.Vigilance.kind
            Plain.elf.power shouldBe 1
        }
    }

    // CR 611.2c: the creatures you control as it resolves, no opponent's
    @Test
    fun strengthPumpsYourTeam() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Plains", "Plains", Plain.bear, Plain.elf)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.turtle)
        alice.hand(strength)
        alice.casts(strength, modes = listOf(1))
        resolveAll()
        expect {
            Plain.bear.power shouldBe 4
            Plain.elf.toughness shouldBe 3
            Plain.elf hasKeyword Keyword.Vigilance.kind
            Plain.bear lacksKeyword Keyword.Trample.kind
            Plain.ogre.power shouldBe 3
            Plain.turtle.power shouldBe 1
        }
    }

    // CR 702.41a, 601.2f: four artifacts of yours make {5}{U}{U} cost {1}{U}{U}; an opponent's artifact doesn't count
    @Test
    fun serpentCostsLessForYourArtifacts() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", Plain.idol, Plain.idol, Plain.idol, Plain.golem)
        bob.battlefield(Plain.idol)
        alice.hand(serpent)
        alice.casts(serpent)
        resolveAll()
        expect {
            serpent.zone shouldBe Zone.Battlefield
            (0..3).count { card("Island", it).tapped } shouldBe 3
        }
    }

    // CR 122.1: a counter of any kind spares a creature, whoever controls it; CR 611.2c: one put on later doesn't
    @Test
    fun miasmaSparesCreaturesWithCounters() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest", "Forest", Plain.ogre)
        bob.battlefield(Plain.bear, counters = listOf(CounterKind.Stun to 1))
        bob.battlefield(Plain.elf)
        carol.battlefield(Plain.turtle, counters = listOf(p1p1 to 1))
        carol.battlefield(Plain.giant)
        alice.hand(miasma, Plain.growth)
        alice.casts(miasma)
        resolveAll()
        expect {
            Plain.ogre.power shouldBe 1
            Plain.bear.toughness shouldBe 2
            Plain.elf.zone shouldBe Zone.Graveyard
            Plain.turtle.toughness shouldBe 5
            Plain.giant.power shouldBe 3
        }
        alice.casts(Plain.growth, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.ogre.power shouldBe 2
            Plain.ogre.toughness shouldBe 2
        }
    }

    // CR 613.1b, 702.10b: the creature untaps and attacks its owner; CR 514.2: it goes back at cleanup
    @Test
    fun commandeeredCreatureAttacksThenGoesBack() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        bob.battlefield(Plain.ogre, tapped = true)
        alice.hand(commandeer)
        alice.casts(commandeer, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.ogre.controller shouldBe alice.id
            Plain.ogre.tapped shouldBe false
        }
        hits(Plain.ogre)
        expect { bob.life shouldBe 17 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            Plain.ogre.controller shouldBe bob.id
            Plain.ogre lacksKeyword Keyword.Haste.kind
        }
    }

    // CR 115.1: an artifact that isn't a creature is a legal target too, and its new controller may use it
    @Test
    fun commandeeredArtifactIsUsed() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", Plain.bear, Plain.elf)
        bob.battlefield(passkey, tapped = true)
        alice.hand(commandeer, Plain.study)
        bob.hand(Plain.study)
        alice.casts(commandeer, target = passkey)
        resolveAll()
        // CR 603.2e, 603.3a: it became untapped under Alice's control, so she is asked for {2} and can't pay it
        if (pending is Decision.May) may(false)
        resolveAll()
        expect {
            passkey.controller shouldBe alice.id
            passkey.tapped shouldBe false
        }
        alice.activates(passkey, target = Plain.bear, choosing = listOf(Plain.study))
        resolveAll()
        expect {
            passkey.tapped shouldBe true
            bob.hand has Plain.study
            alice.graveyard has Plain.study
        }
    }

    // CR 115.6: with no target chosen the ability still resolves, its costs paid
    @Test
    fun passkeyMayTargetNothing() = scenario {
        alice.battlefield(passkey, Plain.bear)
        alice.hand(Plain.study)
        alice.activates(passkey)
        targets()
        if (pending is Decision.ChooseObjects) alice.chooses(Plain.study)
        resolveAll()
        expect {
            passkey.tapped shouldBe true
            alice.graveyard has Plain.study
            stack.isEmpty()
        }
    }

    // CR 502.3, 603.3: it untaps in the untap step and the trigger goes on the Stack in the upkeep; paying {2} draws
    @Test
    fun passkeyDrawsWhenItUntaps() = scenario {
        alice.battlefield(passkey, tapped = true)
        alice.battlefield("Island", "Island")
        alice.library(Plain.study, Plain.heal)
        turn(number = 2, active = bob, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { passkey.tapped shouldBe false }
        resolveAll()
        payYes()
        resolveAll()
        expect {
            alice.hand has Plain.study
            alice.hand.size shouldBe 1
            card("Island", 0).tapped shouldBe true
            card("Island", 1).tapped shouldBe true
        }
    }

    // CR 120.3, 702.15b: the creature, not the spell, deals the damage, so its lifelink counts; "you don't control" is any opponent's
    @Test
    fun wayOfTheThicketsCreatureDealsTheDamage() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", stag)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        alice.hand(way)
        alice.casts(way, targets = listOf(stag, Plain.ogre))
        resolveAll()
        expect {
            Plain.ogre.zone shouldBe Zone.Graveyard
            Plain.bear.zone shouldBe Zone.Battlefield
            stag.zone shouldBe Zone.Battlefield
            stag hasKeyword Keyword.Vigilance.kind
            stag hasKeyword Keyword.Trample.kind
            alice.life shouldBe 23
        }
    }

    // CR 603.6a: your artifact entering triggers both, for each artifact; an opponent's doesn't
    @Test
    fun yourArtifactsEnteringTrigger() = scenario {
        alice.battlefield(*Array(5) { "Mountain" }, gremlins, artificer)
        alice.hand(Plain.idol, Plain.golem)
        alice.casts(Plain.idol)
        resolveAll()
        expect {
            gremlins.power shouldBe 4
            gremlins.toughness shouldBe 3
            gremlins hasKeyword Keyword.Trample.kind
            artificer hasKeyword Keyword.Flying.kind
        }
        alice.casts(Plain.golem)
        resolveAll()
        expect { gremlins.power shouldBe 6 }
    }

    // CR 603.6a: "you control"
    @Test
    fun anOpponentsArtifactEnteringDoesntTrigger() = scenario(players = 3) {
        alice.battlefield(gremlins, artificer)
        carol.battlefield("Mountain", "Mountain")
        carol.hand(Plain.idol)
        turn(number = 3, active = carol)
        carol.casts(Plain.idol)
        resolveAll()
        expect {
            Plain.idol.zone shouldBe Zone.Battlefield
            gremlins.power shouldBe 2
            artificer lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 702.10b: haste lets a creature that just came under your control attack; the pump adds up
    @Test
    fun prowlerBuysHasteAndPower() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.battlefield(prowler, sick = true)
        alice.activates(prowler, ability = 0)
        resolveAll()
        alice.activates(prowler, ability = 0)
        resolveAll()
        alice.activates(prowler, ability = 1)
        resolveAll()
        alice.activates(prowler, ability = 2)
        resolveAll()
        expect {
            prowler.power shouldBe 5
            prowler hasKeyword Keyword.FirstStrike.kind
            prowler hasKeyword Keyword.Haste.kind
        }
        hits(prowler)
        expect { bob.life shouldBe 15 }
    }

    // CR 205.1b: a Vehicle that's also an enchantment stays one, and a Vehicle; CR 608.2c: made a creature first, it gets +2/+0 too;
    // CR 611.2c: a Vehicle that enters later isn't affected
    @Test
    fun revMakesYourVehiclesCreatures() = scenario {
        alice.battlefield(*Array(6) { "Mountain" }, barge, Plain.bear)
        bob.battlefield(Plain.ogre)
        alice.hand(rev, dray)
        alice.casts(rev)
        resolveAll()
        alice.casts(dray)
        resolveAll()
        expect {
            barge.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature, CardType.Enchantment)
            barge.subtypes shouldBe listOf(Subtype("Vehicle"))
            barge.view.characteristics!!.supertypes shouldBe listOf(Supertype.Legendary)
            barge.power shouldBe 5
            barge.toughness shouldBe 4
            Plain.bear.power shouldBe 4
            Plain.ogre.power shouldBe 3
            dray.types shouldBe listOf(CardType.Artifact)
        }
        hits(barge)
        expect { bob.life shouldBe 15 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { barge.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Enchantment) }
    }

    // CR 205.1b: only the caster's Vehicles
    @Test
    fun revLeavesOpponentsVehiclesAlone() = scenario(players = 3) {
        alice.battlefield(*Array(4) { "Mountain" })
        bob.battlefield(barge)
        carol.battlefield(dray)
        alice.hand(rev)
        alice.casts(rev)
        resolveAll()
        expect {
            (CardType.Creature in barge.types) shouldBe false
            (CardType.Creature in dray.types) shouldBe false
        }
    }

    // CR 700.2d, 704.3: both modes on the same 1/1: it is 0/0 only within the resolution, so it survives as a 1/1 with a counter
    @Test
    fun cutWithBothModesOnOneCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", Plain.elf)
        alice.hand(cut)
        alice.casts(cut, modes = listOf(0, 1), targets = listOf(Plain.elf, Plain.elf))
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Battlefield
            Plain.elf.power shouldBe 1
            Plain.elf.toughness shouldBe 1
            Plain.elf.counters(p1p1) shouldBe 1
        }
    }

    // CR 700.2d: the modes may have different targets, and one alone is enough
    @Test
    fun cutWithBothModesOnTwoCreaturesAndWithOne() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", Plain.bear)
        bob.battlefield(Plain.elf, Plain.ogre)
        alice.hand(cut, cut)
        alice.casts(cut, modes = listOf(0, 1), targets = listOf(Plain.elf, Plain.bear))
        resolveAll()
        alice.casts(cut, modes = listOf(0), target = Plain.ogre)
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            Plain.bear.power shouldBe 3
            Plain.ogre.power shouldBe 2
            Plain.ogre.counters(p1p1) shouldBe 0
        }
    }

    // CR 603.2c: two energy at once trigger once, each later time again; another player's energy doesn't
    @Test
    fun gluttonGrowsEachTimeYouGetEnergy() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", glutton)
        bob.battlefield("Mountain")
        alice.hand(siphon, siphon)
        bob.hand(siphon)
        alice.casts(siphon)
        resolveAll()
        expect {
            alice.counters(energy) shouldBe 2
            glutton.power shouldBe 4
            glutton.toughness shouldBe 4
        }
        alice.passes()
        bob.casts(siphon)
        resolveAll()
        expect {
            bob.counters(energy) shouldBe 2
            glutton.power shouldBe 4
        }
        alice.casts(siphon)
        resolveAll()
        expect { glutton.power shouldBe 6 }
    }

    /** Alice's beginning of combat with the Paragon and [artifacts], the trigger (if any) still on the Stack. */
    private fun Scenario.paragonsCombat(vararg artifacts: String) {
        alice.battlefield("Swamp", paragon, *artifacts)
        alice.hand(Plain.doom)
        advanceTo(TurnStep.BeginningOfCombat)
    }

    // CR 603.4: no artifact, no trigger, whatever an opponent controls
    @Test
    fun paragonWithoutArtifactsDoesntTrigger() = scenario {
        bob.battlefield(Plain.idol)
        paragonsCombat()
        expect {
            stack.isEmpty()
            paragon.power shouldBe 1
        }
    }

    // CR 603.4: one artifact gives +2/+1 only
    @Test
    fun paragonWithOneArtifact() = scenario {
        paragonsCombat(Plain.idol)
        resolveAll()
        expect {
            paragon.power shouldBe 3
            paragon.toughness shouldBe 2
            paragon lacksKeyword Keyword.FirstStrike.kind
        }
    }

    // CR 608.2c: three artifacts also give first strike
    @Test
    fun paragonWithThreeArtifacts() = scenario {
        paragonsCombat(Plain.idol, Plain.idol, Plain.golem)
        resolveAll()
        expect {
            paragon.power shouldBe 3
            paragon hasKeyword Keyword.FirstStrike.kind
        }
    }

    // CR 608.2h: the artifacts are counted as the ability resolves
    @Test
    fun paragonLosingTheThirdArtifactInResponse() = scenario {
        paragonsCombat(Plain.idol, Plain.idol, Plain.golem)
        alice.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        expect {
            paragon.power shouldBe 3
            paragon lacksKeyword Keyword.FirstStrike.kind
        }
    }

    // CR 603.4: the condition is checked again as it resolves
    @Test
    fun paragonLosingItsOnlyArtifactInResponse() = scenario {
        paragonsCombat(Plain.golem)
        alice.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        expect {
            paragon.power shouldBe 1
            paragon.toughness shouldBe 1
        }
    }
}
