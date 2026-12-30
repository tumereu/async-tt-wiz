package arcanum.engine.sets.jou

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** JOU chunk 07: a payment for damage after each scry, damage to an enchantment creature's controller, everything destroyed at the next end step, targets that are
 * enchanted or enchantment creatures, a creature and a land destroyed together, each opponent drawing, and a look at as many cards as you have Forests. */
class JouChunk07DamageDestroyAndLooksScenariosTest {
    private val insight = Cards.invent("Insight and Ruin", "{4}{R}", "Enchantment",
        "Whenever you scry, you may pay {2}. If you do, this enchantment deals 2 damage to any target.")
    private val falling = Cards.invent("Falling Constellation", "{4}{R}", "Instant",
        "Falling Constellation deals 3 damage to target creature. If that creature is an enchantment, Falling Constellation deals 3 damage to that creature's controller.")
    private val herald = Cards.invent("Herald of the Final Sky", "{7}{R}", "Creature — Giant",
        "When this creature dies, destroy all permanents at the beginning of the next end step.", "10/10")
    private val snuff = Cards.invent("Snuff Out the Mortal", "{4}{B}{B}", "Sorcery", "Destroy all nonenchantment creatures.")
    private val banquet = Cards.invent("Banquet of Nightmares", "{1}{B}", "Instant", "Destroy target enchanted creature or enchantment creature.")
    private val strike = Cards.invent("Grudgeful Strike", "{4}{B}{B}", "Sorcery", "Destroy target creature and target land.")
    private val lord = Cards.invent("Lord of the Long Banquet", "{1}{B}{B}", "Enchantment Creature — Demon", """
        Flying
        At the beginning of your upkeep, each opponent draws a card.
    """, "5/5")
    private val watchbeast = Cards.invent("Oakhollow Watchbeast", "{3}{G}{G}", "Creature — Beast",
        "When this creature enters, look at the top X cards of your library, where X is the number of Forests you control. " +
            "You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in any order.", "4/5")
    private val foretelling = Cards.invent("Quiet Foretelling", "{U}", "Instant", "Scry 2.")
    private val doe = Cards.invent("Starlit Doe", "{1}{G}", "Enchantment Creature — Elk", "", "2/3")
    private val blessing = Cards.invent("Threadbare Blessing", "{W}", "Enchantment — Aura", "Enchant creature")
    private val mail = Cards.invent("Gilded Votary Mail", "{1}", "Artifact — Equipment", "Equip {1}")

    // ---- Insight and Ruin

    /** Alice casts her scry spell and leaves the cards on top; the trigger on Bob is on the Stack. */
    private fun Scenario.scryWithInsight() {
        alice.battlefield(insight, "Island", "Mountain", "Mountain")
        alice.hand(foretelling)
        alice.library("Island", "Plains", "Swamp")
        alice.casts(foretelling, paying = listOf("Island"))
        resolveAll()
        if (pending is Decision.ChooseObjects) playOut()
        targets("bob")
        resolveAll()
    }

    // CR 701.22d, 118.12: after the scry, the target chosen as it goes on the Stack and the payment made as it resolves
    @Test
    fun insightDealsDamageWhenPaidFor() = scenario {
        scryWithInsight()
        may(true)
        payIfAsked()
        resolveAll()
        expect { bob.life shouldBe 18 }
        assertEquals(3, tappedOf(alice))
    }

    // CR 118.12
    @Test
    fun insightDealsNothingUnpaid() = scenario {
        scryWithInsight()
        may(false)
        resolveAll()
        expect { bob.life shouldBe 20 }
        assertEquals(1, tappedOf(alice))
    }

    // ---- Falling Constellation

    // CR 608.2c, 704.3: the creature with lethal damage is still an enchantment as the spell asks; its controller, not the caster's other opponent
    @Test
    fun fallingConstellationAlsoHitsAnEnchantmentCreaturesController() = scenario(players = 3) {
        alice.hand(falling)
        carol.battlefield(doe)
        alice.castsWithoutCosts(falling, target = doe)
        resolveAll()
        expect {
            doe.zone shouldBe Zone.Graveyard
            listOf(alice, bob, carol).map { it.life } shouldBe listOf(20, 20, 17)
        }
    }

    // CR 608.2c: a creature with an Aura on it isn't an enchantment itself
    @Test
    fun fallingConstellationSparesAnotherCreaturesController() = scenario {
        alice.hand(falling)
        bob.battlefield(Plain.bear, blessing)
        attach(blessing, Plain.bear)
        alice.castsWithoutCosts(falling, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            bob.life shouldBe 20
        }
    }

    // ---- Herald of the Final Sky

    // CR 603.7a, b: at the beginning of that turn's end step, all permanents then on the battlefield, lands and others' too; only once
    @Test
    fun heraldTakesEverythingAtTheNextEndStep() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { p -> p.library("Island", "Island") }
        alice.battlefield(herald, "Forest")
        alice.hand(Plain.doom, "Swamp")
        bob.battlefield(Plain.idol, "Mountain")
        carol.battlefield(Plain.charm, Plain.bear)
        alice.castsWithoutCosts(Plain.doom, target = herald)
        resolveAll()
        alice.plays("Swamp")
        expect {
            herald.zone shouldBe Zone.Graveyard
            listOf(alice, bob, carol).map { it.battlefield.size } shouldBe listOf(2, 2, 2)
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { listOf(alice, bob, carol).map { it.battlefield.size } shouldBe listOf(0, 0, 0) }
    }

    // CR 603.7b, 513.1: dying during an end step, it waits for the next turn's
    @Test
    fun heraldDyingInTheEndStepWaitsForTheNext() = scenario {
        listOf(alice, bob).forEach { p -> p.library("Island", "Island") }
        alice.battlefield(herald, "Forest")
        alice.hand(Plain.doom)
        turn(step = TurnStep.End)
        alice.castsWithoutCosts(Plain.doom, target = herald)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { "Forest".zone shouldBe Zone.Battlefield }
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        expect { "Forest".zone shouldBe Zone.Graveyard }
    }

    // ---- Destroyed creatures

    // CR 205.2a: only an enchantment creature lives; one that is enchanted doesn't
    @Test
    fun snuffLeavesEnchantmentCreatures() = scenario(players = 3) {
        alice.hand(snuff)
        alice.battlefield(doe, Plain.elf)
        bob.battlefield(Plain.bear, Plain.golem, blessing)
        carol.battlefield(Plain.ogre, Plain.charm)
        attach(blessing, Plain.bear)
        alice.castsWithoutCosts(snuff)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe listOf(doe)
            bob.battlefield.isEmpty()
            carol.battlefield.names shouldBe listOf(Plain.charm)
        }
    }

    // CR 303.4b, 301.5a: a creature with an Aura on it, whoever controls the Aura, or an enchantment creature; not an equipped one, nor the Aura or another enchantment
    @Test
    fun banquetTargetsEnchantedOrEnchantmentCreatures() = scenario {
        alice.battlefield("Swamp", "Swamp", blessing, doe)
        alice.hand(banquet)
        bob.battlefield(Plain.bear, Plain.ogre, Plain.elf, mail, Plain.charm)
        attach(blessing, Plain.bear)
        attach(mail, Plain.ogre)
        alice.casts(banquet)
        assertEquals(setOf(target(Plain.bear), target(doe)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(Plain.bear))))
        playOut()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            blessing.zone shouldBe Zone.Graveyard
            doe.zone shouldBe Zone.Battlefield
        }
    }

    // CR 601.2c, 608.2b: a target for each; with the creature gone, the land is destroyed all the same
    @Test
    fun strikeDestroysTheLandWithoutTheCreature() = scenario {
        alice.battlefield(*Array(6) { "Swamp" })
        alice.hand(strike)
        bob.battlefield(Plain.bear, Plain.elf, "Forest", "Island")
        bob.hand(Plain.doom)
        alice.casts(strike, targets = listOf(Plain.bear, "Forest"))
        payIfAsked()
        expect { stack.names shouldBe listOf(strike) }
        alice.passes()
        bob.castsWithoutCosts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            bob.battlefield.names.toSet() shouldBe setOf(Plain.elf, "Island")
            bob.graveyard has "Forest"
        }
    }

    // ---- Lord of the Long Banquet

    // CR 503.1a, 121.1: each opponent, not its controller, and only in its controller's upkeep
    @Test
    fun lordFeedsEachOpponent() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { p -> p.library(*Array(4) { "Island" }) }
        alice.battlefield(lord)
        turn(number = 3, active = carol, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect { listOf(alice, bob, carol).map { it.hand.size } shouldBe listOf(0, 1, 1) }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect { listOf(alice, bob, carol).map { it.hand.size } shouldBe listOf(1, 2, 1) }
    }

    // ---- Oakhollow Watchbeast

    // CR 608.2h, 701.20a, 401.4: three Forests, three cards; only a creature card may be taken, and the rest go to the bottom in the order chosen
    @Test
    fun watchbeastLooksAtACardForEachForest() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Island")
        bob.battlefield("Forest")
        alice.hand(watchbeast)
        alice.library("Plains", Plain.bear, "Swamp", Plain.ogre, "Mountain")
        alice.castsWithoutCosts(watchbeast)
        resolveAll()
        assertFails { alice.chooses("Plains") }
        assertEquals(listOf(card(Plain.bear)), decision<Decision.ChooseObjects>().options)
        alice.chooses(Plain.bear)
        if (pending != null) alice.chooses("Swamp", "Plains")
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(Plain.bear)
            alice.library.names shouldBe listOf(Plain.ogre, "Mountain", "Swamp", "Plains")
        }
    }

    // CR 608.2d: none need be taken, even with a creature card there
    @Test
    fun watchbeastMayTakeNothing() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(watchbeast)
        alice.library(Plain.bear, "Swamp", Plain.ogre)
        alice.castsWithoutCosts(watchbeast)
        resolveAll()
        chooseNone()
        if (pending != null) alice.chooses(Plain.bear, "Swamp")
        resolveAll()
        expect {
            alice.hand.isEmpty()
            alice.library.names shouldBe listOf(Plain.ogre, Plain.bear, "Swamp")
        }
    }
}
