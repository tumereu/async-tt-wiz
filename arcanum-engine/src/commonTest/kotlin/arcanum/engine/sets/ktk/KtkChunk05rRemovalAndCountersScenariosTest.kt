package arcanum.engine.sets.ktk

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.option
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** KTK chunk 05r: X counters as a cost, X damage to a spell's controller, creatures destroyed with what is attached to them, counters on three
 * targets at once, a graveyard exiled as a creature dies. */
class KtkChunk05rRemovalAndCountersScenariosTest {
    private val plus = CounterKind.PowerToughness(1, 1)

    private val ogre = Cards.invent("Cindermoor Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val imp = Cards.invent("Cindermoor Imp", "{1}{B}", "Creature — Imp", "", "2/2")
    private val ox = Cards.invent("Cindermoor Ox", "{4}{G}", "Creature — Ox", "", "4/7")
    private val idol = Cards.invent("Cindermoor Idol", "{4}", "Artifact Creature — Golem", "Indestructible", "2/2")
    private val blade = Cards.invent("Cindermoor Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val spareBlade = Cards.invent("Cindermoor Spare Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val leash = Cards.invent("Cindermoor Leash", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val fertileSoil = Cards.invent("Cindermoor Soil", "{G}", "Enchantment — Aura", "Enchant land\nEnchanted land has \"{T}: You gain 1 life.\"")
    private val bolt = Cards.invent("Cindermoor Bolt", "{R}", "Instant", "Cindermoor Bolt deals 3 damage to any target.")
    private val doom = Cards.invent("Cindermoor Doom", "{B}", "Instant", "Destroy target creature.")
    private val tally = Cards.invent("Cindermoor Tally", "{1}", "Enchantment",
        "Whenever one or more +1/+1 counters are put on one or more creatures you control, you gain 1 life.")

    private val toll = Cards.invent("Toll of the Forebears", "{B}", "Enchantment",
        "{B}, Remove X +1/+1 counters from among creatures you control: Target creature gets -X/-X until end of turn.")
    private val mindlash = Cards.invent("Mindlash Toll", "{X}{U}{R}", "Instant",
        "Counter target spell unless its controller pays {X}. Mindlash Toll deals X damage to that spell's controller.")
    private val feud = Cards.invent("Cease the Feud", "{3}{W}{W}", "Sorcery", "Destroy all creatures and all permanents attached to creatures.")
    private val bloom = Cards.invent("Threefold Bloom", "{3}{G}{G}", "Sorcery",
        "Put a +1/+1 counter on target creature, two +1/+1 counters on another target creature, and three +1/+1 counters on a third target creature.")
    private val scour = Cards.invent("Scour to Cinders", "{4}{R}", "Instant",
        "Scour to Cinders deals 6 damage to target creature. When that creature dies this turn, exile its controller's graveyard.")

    // ---- X counters from among creatures

    // CR 118.3, 602.2b: three counters from two creatures, the payer saying how many each gives; only those on creatures you control
    @Test
    fun tollTakesXCountersFromAmongYourCreatures() = scenario(players = 3) {
        alice.battlefield(toll, "Swamp")
        alice.battlefield(imp, ogre, counters = listOf(plus to 2))
        bob.battlefield(idol, counters = listOf(plus to 5))
        carol.battlefield(ox)
        alice.activates(toll, target = ox, x = 3)
        assertEquals(setOf(card(imp), card(ogre)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(imp, ogre)
        option(imp)
        option(ogre)
        option(ogre)
        playOut()
        expect {
            imp.counters(plus) shouldBe 1
            ogre.counters(plus) shouldBe 0
            idol.counters(plus) shouldBe 5
            ox.power shouldBe 1
            ox.toughness shouldBe 4
        }
    }

    // CR 107.3a: X may be 0, without any counter to remove
    @Test
    fun tollMayBeActivatedForNothing() = scenario {
        alice.battlefield(toll, imp, "Swamp")
        bob.battlefield(ogre)
        alice.activates(toll, target = ogre, x = 0)
        playOut()
        expect {
            stack.isEmpty()
            "Swamp".tapped shouldBe true
            ogre.toughness shouldBe 3
        }
    }

    // CR 118.3: no more than there are
    @Test
    fun tollCantTakeMoreThanThereAre() = scenario {
        alice.battlefield(toll, "Swamp")
        alice.battlefield(imp, counters = listOf(plus to 2))
        bob.battlefield(ogre)
        assertFailsWith<IllegalArgumentException> {
            alice.activates(toll, target = ogre, x = 3)
            alice.chooses(imp)
        }
    }

    // ---- X damage to the spell's controller

    /** Bob's Bolt aimed at Carol, answered by Alice's Mindlash with X = 2, paid for or not. */
    private fun mindlashed(pays: Boolean) = scenario(players = 3) {
        bob.battlefield("Mountain", "Mountain")
        alice.hand(mindlash)
        bob.hand(bolt)
        turn(2, active = bob)
        bob.castsWithoutCosts(bolt, target = "carol")
        alice.castsWithoutCosts(mindlash, target = bolt, x = 2)
        playOut(may = pays)
        expect {
            carol.life shouldBe if (pays) 17 else 20
            bob.life shouldBe 18
            alice.life shouldBe 20
            bob.graveyard has bolt
        }
    }

    // CR 608.2c: the damage isn't part of the "unless"
    @Test
    fun mindlashHurtsTheOneWhoPaid() = mindlashed(pays = true)

    // CR 608.2h: the countered spell's controller, as it last existed on the stack
    @Test
    fun mindlashHurtsTheOneCountered() = mindlashed(pays = false)

    // ---- Creatures and what is attached to them

    // CR 608.2f, 701.8, 702.12b: at once, and also what is attached to a creature that can't be destroyed; what is attached to a land or to nothing stays
    @Test
    fun feudDestroysWhatIsAttachedToAnyCreature() = scenario(players = 3) {
        alice.battlefield(ogre, blade, spareBlade)
        bob.battlefield(idol)
        carol.battlefield(leash, "Forest", fertileSoil)
        attach(blade, ogre)
        attach(leash, idol)
        attach(fertileSoil, "Forest")
        alice.hand(feud)
        alice.castsWithoutCosts(feud)
        playOut()
        expect {
            ogre.zone shouldBe Zone.Graveyard
            blade.zone shouldBe Zone.Graveyard
            leash.zone shouldBe Zone.Graveyard
            idol.zone shouldBe Zone.Battlefield
            spareBlade.zone shouldBe Zone.Battlefield
            fertileSoil.zone shouldBe Zone.Battlefield
            "Forest".zone shouldBe Zone.Battlefield
        }
    }

    // ---- Counters on three targets

    // CR 608.2c, 603.2c: one event, so "one or more creatures" triggers once
    @Test
    fun bloomPutsAllTheCountersAtOnce() = scenario {
        alice.battlefield(tally, imp, ogre, ox)
        alice.hand(bloom)
        alice.castsWithoutCosts(bloom, targets = listOf(imp, ogre, ox))
        playOut()
        expect {
            imp.counters(plus) shouldBe 1
            ogre.counters(plus) shouldBe 2
            ox.counters(plus) shouldBe 3
            alice.life shouldBe 21
        }
    }

    // CR 608.2b: the second target gone, the others still get theirs
    @Test
    fun bloomGoesOnWithoutAMissingTarget() = scenario(players = 3) {
        alice.battlefield(imp)
        bob.battlefield(ogre)
        carol.battlefield(ox)
        alice.hand(bloom)
        bob.hand(doom)
        alice.castsWithoutCosts(bloom, targets = listOf(imp, ogre, ox))
        bob.castsWithoutCosts(doom, target = ogre)
        playOut()
        expect {
            imp.counters(plus) shouldBe 1
            ogre.zone shouldBe Zone.Graveyard
            ox.counters(plus) shouldBe 3
        }
    }

    // CR 115.3: "another", "a third"
    @Test
    fun bloomNeedsThreeDifferentCreatures() = scenario {
        alice.battlefield(imp, ogre, ox, "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(bloom)
        assertFailsWith<IllegalArgumentException> { alice.casts(bloom, targets = listOf(imp, ogre, imp)) }
    }

    // ---- A graveyard exiled

    // CR 603.10a, 608.2h, 404.2: Bob controlled Carol's creature as it died: his graveyard is exiled, hers, with that card in it, isn't
    @Test
    fun scourExilesTheControllersGraveyardNotTheOwners() = scenario(players = 3) {
        carol.battlefield(ogre)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(ogre), duration = Duration.Indefinitely)
        bob.graveyard(bolt, "Mountain")
        carol.graveyard(imp)
        alice.graveyard("Swamp")
        alice.hand(scour)
        alice.castsWithoutCosts(scour, target = ogre)
        playOut()
        expect {
            bolt.zone shouldBe Zone.Exile
            "Mountain".zone shouldBe Zone.Exile
            carol.graveyard has ogre
            carol.graveyard has imp
            alice.graveyard has "Swamp"
            alice.graveyard has scour
        }
    }

    // CR 603.7c: dying later this turn counts, and the creature's own card goes with the graveyard it was put into
    @Test
    fun scourWaitsForTheCreatureToDieThisTurn() = scenario {
        bob.battlefield(ox)
        bob.graveyard(imp)
        alice.hand(scour, doom)
        alice.castsWithoutCosts(scour, target = ox)
        playOut()
        expect { imp.zone shouldBe Zone.Graveyard }
        alice.castsWithoutCosts(doom, target = ox)
        playOut()
        expect {
            ox.zone shouldBe Zone.Exile
            imp.zone shouldBe Zone.Exile
        }
    }

    // CR 603.7c, 514.2: next turn is too late
    @Test
    fun scourIsOverNextTurn() = scenario {
        alice.library("Swamp", "Swamp")
        bob.library("Swamp", "Swamp")
        bob.battlefield(ox)
        bob.graveyard(imp)
        alice.hand(scour, doom)
        alice.castsWithoutCosts(scour, target = ox)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 2)
        alice.castsWithoutCosts(doom, target = ox)
        playOut()
        expect {
            ox.zone shouldBe Zone.Graveyard
            imp.zone shouldBe Zone.Graveyard
        }
    }
}
