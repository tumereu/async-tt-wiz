package arcanum.engine.sets.m21

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Chunk 11 of M21: cost increases and reductions, "can block only", "can attack despite defender", "can't be blocked as long as", and a counterspell with a tax. */
class M21Chunk11CostsCountersTokensScenariosTest {
    private val wyrm = Cards.invent("Peakfire Wyrm", "{3}{R}{R}", "Creature — Dragon", """
        Flying
        Spells your opponents cast that target this creature cost an additional 3 life to cast.
    """, "5/4")
    private val whale = Cards.invent("Hunted Leviathan", "{5}{U}{U}", "Creature — Whale", """
        Spells your opponents cast that target this creature cost {3} more to cast.
    """, "8/8")
    private val mender = Cards.invent("Sunrise Mender", "{3}{W}", "Creature — Human", "", "2/2")
    private val tyrannodon = Cards.invent("Drowsing Lizard", "{1}{G}", "Creature — Dinosaur", """
        Defender (This creature can't attack.)
        As long as you control a creature with power 4 or greater, this creature can attack as though it didn't have defender.
    """, "3/3")
    private val wraith = Cards.invent("Shackle Warden", "{1}{U}", "Creature — Spirit", """
        Flying
        This creature can block only creatures with flying.
    """, "2/2")
    private val tome = Cards.invent("Tome Spirit", "{3}{U}", "Creature — Spirit",
        "This creature can't be blocked as long as you've drawn two or more cards this turn.", "3/3")
    private val study = Cards.invent("Hasty Lesson", "{U}", "Instant", "Draw two cards.")
    private val indulgence = Cards.invent("Blood Reprieve", "{3}{B}", "Sorcery", """
        This spell costs {3} less to cast if you've gained 3 or more life this turn.
        Return up to two target creature cards from your graveyard to your hand.
    """)
    private val salvo = Cards.invent("Magma Volley", "{10}{R}{R}", "Sorcery", """
        This spell costs {X} less to cast, where X is the total power of creatures you control.
        Magma Volley deals 6 damage to each of up to two target creatures and/or planeswalkers.
    """)
    private val wingmare = Cards.invent("Vrynn Pegasus", "{2}{W}", "Creature — Pegasus", """
        Flying
        Noncreature spells cost {1} more to cast.
    """, "2/1")
    private val miscast = Cards.invent("Misfire", "{U}", "Instant", "Counter target instant or sorcery spell unless its controller pays {3}.")
    private val balm = Cards.invent("Small Boon", "{W}", "Instant", "You gain 3 life.")
    private val cheap = Cards.invent("Tiny Boon", "{1}", "Instant", "You gain 1 life.")

    private fun Scenario.resolveAll() {
        var guard = 40
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    // CR 601.2f, 119.4: an opponent's spell that targets the dragon costs 3 more life; the payment is part of casting it
    @Test
    fun spellTargetingThePeakWyrmCostsThreeLife() = scenario {
        alice.battlefield(wyrm)
        bob.battlefield("Mountain")
        bob.hand(Plain.shock)
        turn(active = bob)
        bob.casts(Plain.shock, target = wyrm)
        resolveAll()
        expect { bob.life shouldBe 17 }
    }

    // CR 601.2f: a spell that doesn't target the dragon costs no life
    @Test
    fun spellNotTargetingThePeakWyrmCostsNoLife() = scenario {
        alice.battlefield(wyrm)
        bob.battlefield("Mountain")
        bob.hand(Plain.shock)
        turn(active = bob)
        bob.casts(Plain.shock, target = "alice")
        resolveAll()
        expect { bob.life shouldBe 20 }
    }

    // CR 601.2f, 602.2b (the cost to activate is not a spell's cost), 113.3: "spells ... cast" never applies to activated abilities
    @Test
    fun abilityTargetingThePeakWyrmCostsNoLife() = scenario {
        alice.battlefield(wyrm)
        bob.battlefield(Plain.pinger)
        turn(active = bob)
        bob.activates(Plain.pinger, target = wyrm)
        resolveAll()
        expect { bob.life shouldBe 20; card(wyrm).view.obj?.damage shouldBe 1 }
    }

    // CR 601.2f: the {3} more applies to a spell that targets the whale: one Mountain can't pay {R} and {3}
    @Test
    fun spellTargetingTheWhaleCostsThreeMore() = scenario {
        alice.battlefield(whale)
        bob.battlefield("Mountain")
        bob.hand(Plain.shock)
        turn(active = bob)
        bob.casts(Plain.shock, target = whale)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 602.2b, 113.3: the {3} more is for spells only; an activated ability that targets the whale costs what it says
    @Test
    fun abilityTargetingTheWhaleCostsNoMore() = scenario {
        alice.battlefield(whale)
        bob.battlefield(Plain.pinger)
        turn(active = bob)
        bob.activates(Plain.pinger, target = whale)
        resolveAll()
        expect { card(whale).view.obj?.damage shouldBe 1 }
    }

    // CR 702.3b, 508.1c: the dragon's power 4 lets the Dinosaur attack despite its defender; without it the attack is illegal
    @Test
    fun dinosaurAttacksOnlyWithAFourPowerCreature() = scenario {
        alice.battlefield(tyrannodon)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<Throwable> { alice.attacks(tyrannodon) }
    }

    @Test
    fun dinosaurAttacksWithAFourPowerCreature() = scenario {
        alice.battlefield(tyrannodon, Plain.dragon)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tyrannodon)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 509.1b: a creature that can block only flyers can't block a ground creature but can block a flyer
    @Test
    fun wraithBlocksOnlyFlyers() = scenario {
        alice.battlefield(Plain.bear, Plain.flyer)
        bob.battlefield(wraith)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, Plain.flyer)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(wraith to Plain.bear) }
        bob.blocks(wraith to Plain.flyer)
        advanceTo(TurnStep.EndOfCombat)
        expect { Plain.flyer.zone shouldBe arcanum.api.Zone.Graveyard }
    }

    // CR 509.1b, 604.1: can't be blocked only as long as two cards were drawn this turn
    @Test
    fun tomeSpiritCantBeBlockedAfterTwoDraws() = scenario {
        alice.battlefield(tome, "Island")
        alice.hand(study)
        alice.library("Island", "Island", "Island")
        bob.battlefield(Plain.bear)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(study)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tome)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(Plain.bear to tome) }
    }

    @Test
    fun tomeSpiritCanBeBlockedWithoutTwoDraws() = scenario {
        alice.battlefield(tome)
        bob.battlefield(Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tome)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.bear to tome)
        advanceTo(TurnStep.EndOfCombat)
        expect { Plain.bear.zone shouldBe arcanum.api.Zone.Graveyard }
    }

    // CR 601.2f, 119.1: the {3} reduction applies only after 3 life was gained this turn
    @Test
    fun indulgenceCostsFullWithoutLifeGain() = scenario {
        alice.battlefield("Swamp")
        alice.hand(indulgence)
        alice.graveyard(Plain.bear)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(indulgence, target = Plain.bear)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    @Test
    fun indulgenceCostsOneBlackAfterGainingThreeLife() = scenario {
        alice.battlefield("Swamp", "Plains")
        alice.hand(indulgence, balm)
        alice.graveyard(Plain.bear)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(balm)
        resolveAll()
        expect { alice.life shouldBe 23 }
        alice.casts(indulgence, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.zone shouldBe arcanum.api.Zone.Hand }
    }

    // CR 601.2f: the reduction is the total power of creatures you control (generic only, never below the coloured part)
    @Test
    fun salvoCostsLessByTotalPower() = scenario {
        alice.battlefield("Mountain", "Mountain", Plain.giant, Plain.dragon, Plain.ogre)
        alice.hand(salvo)
        bob.battlefield(Plain.turtle)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(salvo, target = Plain.turtle)
        resolveAll()
        expect { bob.graveyard.size shouldBe 1 }
    }

    @Test
    fun salvoWithoutCreaturesIsTooExpensive() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(salvo)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(salvo)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 601.2f: each noncreature spell costs {1} more, a creature spell does not
    @Test
    fun noncreatureSpellsCostOneMoreEverywhere() = scenario {
        alice.battlefield(wingmare, "Plains")
        alice.hand(cheap)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(cheap)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    @Test
    fun creatureSpellsCostNoMoreWithTheWingmare() = scenario {
        alice.battlefield(wingmare, "Forest")
        alice.hand(Plain.elf)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(Plain.elf)
        resolveAll()
        expect { Plain.elf.zone shouldBe arcanum.api.Zone.Battlefield }
    }

    // CR 118.12a: the counterspell counters unless its controller pays {3}
    @Test
    fun miscastCountersAnUnpaidSorcery() = scenario {
        alice.battlefield("Mountain")
        alice.hand(Plain.bolt)
        bob.battlefield("Island")
        bob.hand(miscast)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(Plain.bolt, target = "bob")
        alice.passes()
        bob.casts(miscast, target = Plain.bolt)
        resolveAll()
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(emptyList()))
        resolveAll()
        expect { bob.life shouldBe 20 }
    }
}
