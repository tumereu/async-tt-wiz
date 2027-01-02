package arcanum.engine.sets.avr

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 04b in play: the invented names carry the oracle text of Rite of Ruin, Tyrant of Discord, Descent into Madness, Riders of Gavony
 * and Tamiyo, the Moon Sage.
 */
class AvrChunk04bChoicesAndRandomSacrificesScenariosTest {
    private val edict = Cards.invent("Edict of Three Ruins", "{5}{R}{R}", "Sorcery",
        "Choose an order for artifacts, creatures, and lands. Each player sacrifices one permanent of their choice of the first type, sacrifices two of their " +
            "choice of the second type, then sacrifices three of their choice of the third type.")
    private val despot = Cards.invent("Despot of Clamor", "{4}{R}{R}{R}", "Creature — Elemental",
        "When this creature enters, target opponent chooses a permanent they control at random and sacrifices it. If a nonland permanent is sacrificed this way, " +
            "repeat this process.", "7/7")
    private val slide = Cards.invent("Slide into Delirium", "{3}{B}{B}", "Enchantment",
        "At the beginning of your upkeep, put a despair counter on this enchantment, then each player exiles X permanents they control and/or cards from their " +
            "hand, where X is the number of despair counters on this enchantment.")
    private val lancers = Cards.invent("Lancers of Thornwick", "{2}{W}{W}", "Creature — Human Knight", """
        Vigilance
        As this creature enters, choose a creature type.
        Human creatures you control have protection from creatures of the chosen type.
    """, "3/3")
    private val kasumi = Cards.invent("Kasumi, the Tide Sage", "{3}{U}{U}", "Legendary Planeswalker — Tamiyo", """
        [+1]: Tap target permanent. It doesn't untap during its controller's next untap step.
        [−2]: Draw a card for each tapped creature target player controls.
        [−8]: You get an emblem with "You have no maximum hand size" and "Whenever a card is put into your graveyard from anywhere, you may return it to your hand."
    """, loyalty = "4")

    private val ox = Cards.invent("Brackish Ox B04", "{2}{G}", "Creature — Ox", "", "3/3")
    private val newt = Cards.invent("Brackish Newt B04", "{G}", "Creature — Salamander", "", "1/1")
    private val heron = Cards.invent("Brackish Heron B04", "{1}{U}", "Creature — Bird", "", "2/2")
    private val toad = Cards.invent("Brackish Toad B04", "{1}{G}", "Creature — Frog", "", "2/2")
    private val urn = Cards.invent("Dented Urn B04", "{1}", "Artifact", "")
    private val lamp = Cards.invent("Dented Lamp B04", "{2}", "Artifact", "")
    private val servo = Cards.invent("Dented Servant B04", "{2}", "Artifact Creature — Construct", "", "2/2")
    private val grove = Cards.invent("Waking Thicket B04", null, "Land Creature — Dryad", "", "1/1")
    private val stone = Cards.invent("Rooted Colossus B04", "{3}", "Artifact Creature — Golem", "This creature can't be sacrificed.", "4/4")
    private val oath = Cards.invent("Keepers' Oath B04", "{2}{W}", "Enchantment", "Spells and abilities your opponents control can't cause you to sacrifice permanents.")
    private val ghoul = Cards.invent("Ditch Ghoul B04", "{1}{B}", "Creature — Zombie", "{T}: This creature deals 1 damage to target creature.", "2/2")
    private val villager = Cards.invent("Ditch Villager B04", "{W}", "Creature — Human", "", "1/1")
    private val miasma = Cards.invent("Ditch Bloater B04", "{2}{B}", "Creature — Zombie", "{T}: This creature deals 1 damage to each other creature.", "0/4")
    private val reckoning = Cards.invent("Brackish Reckoning B04", "{B}", "Instant", "Destroy target creature.")
    private val unbinding = Cards.invent("Brackish Unbinding B04", "{W}", "Instant", "Destroy target enchantment.")
    private val insight = Cards.invent("Brackish Insight B04", "{U}", "Instant", "Draw a card, then discard a card.")

    private fun Scenario.offered(): List<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.sortedBy { it }
    private fun Scenario.asked(): ScenarioPlayer = player(pending!!.player)

    // ---- Rite of Ruin

    private fun Scenario.ruins(order: String) {
        alice.hand(edict)
        alice.castsWithoutCosts(edict)
        allPass()
        assertEquals(alice.id, pending!!.player)
        answer(Answer.Option(order))
    }

    // CR 608.2d, 608.2e, 101.4, 609.3: one land, two artifacts, three creatures of each player; one with no more than that isn't asked
    @Test
    fun eachPlayerSacrificesOneTwoAndThreeInTheChosenOrder() = scenario(players = 3) {
        alice.battlefield("Forest", "Island", urn, lamp, servo, ox)
        bob.battlefield("Swamp", newt, heron, toad, ox)
        carol.battlefield("Plains", "Mountain", urn)
        alice.hand(edict)
        alice.castsWithoutCosts(edict)
        allPass()
        assertEquals(listOf("artifacts, then creatures, then lands", "artifacts, then lands, then creatures", "creatures, then artifacts, then lands",
            "creatures, then lands, then artifacts", "lands, then artifacts, then creatures", "lands, then creatures, then artifacts"),
            decision<Decision.ChooseOption>().options)
        answer(Answer.Option("lands, then artifacts, then creatures"))
        assertEquals("Each player sacrifices one land of their choice.", decision<Decision.ChooseObjects>().text)
        assertEquals(listOf<String?>("Forest", "Island"), offered())
        alice.chooses("Island")
        // Bob has one land, so Carol is next
        assertEquals(carol.id, asked().id)
        // nothing leaves until everybody has chosen
        expect { alice.battlefield has "Island" }
        carol.chooses("Plains")
        // the lands are gone as the next type is asked about
        expect {
            alice.graveyard has "Island"
            bob.graveyard has "Swamp"
            carol.graveyard has "Plains"
            carol.battlefield has "Mountain"
        }
        assertEquals("Each player sacrifices two artifacts of their choice.", decision<Decision.ChooseObjects>().text)
        assertEquals(listOf<String?>(lamp, servo, urn), offered())
        alice.chooses(urn, servo)
        expect { carol.graveyard has urn }
        // Alice's only other creature goes without a question; Bob picks three of four
        assertEquals(bob.id, asked().id)
        bob.chooses(newt, heron, ox)
        assertNull(pending)
        expect {
            alice.battlefield.names.toSet() shouldBe setOf<String?>("Forest", lamp)
            bob.battlefield.names shouldBe listOf<String?>(toad)
            carol.battlefield.names shouldBe listOf<String?>("Mountain")
            alice.graveyard has edict
        }
    }

    // CR 205.2b, 608.2e: an artifact creature kept as the artifacts went is a creature to choose; lands last costs three of them
    @Test
    fun anArtifactCreatureCountsForEitherType() = scenario(players = 3) {
        alice.battlefield(urn, servo, ox, newt, "Forest", "Forest", "Forest", "Forest")
        ruins("artifacts, then creatures, then lands")
        assertEquals(listOf<String?>(servo, urn), offered())
        alice.chooses(urn)
        assertEquals(listOf<String?>(newt, ox, servo), offered())
        alice.chooses(servo, newt)
        alice.chooses("Forest", "Forest", "Forest")
        expect { alice.battlefield.names.toSet() shouldBe setOf<String?>(ox, "Forest") }
        assertEquals(2, state.objects.values.count { it.zone == Zone.Battlefield })
    }

    // ---- Tyrant of Discord

    /** Alice's Despot enters and its trigger targets Bob, one of two opponents; then it resolves. */
    private fun Scenario.clamors() {
        alice.hand(despot)
        alice.castsWithoutCosts(despot)
        allPass()
        targets("bob")
        resolveAll()
    }

    // CR 608.2c, 701.21a: again after each nonland permanent, until a land; the target is chosen once, and nobody else sacrifices
    @Test
    fun theDespotGoesOnUntilALandIsSacrificed() = scenario(players = 3) {
        bob.battlefield(ox, urn, "Swamp", "Forest", heron)
        carol.battlefield(newt, "Plains")
        random(Answer.RandomObjects(listOf(card(ox))), Answer.RandomObjects(listOf(card(urn))), Answer.RandomObjects(listOf(card("Swamp"))))
        clamors()
        assertNull(pending)
        expect {
            bob.graveyard.names.toSet() shouldBe setOf<String?>(ox, urn, "Swamp")
            bob.battlefield.names.toSet() shouldBe setOf<String?>("Forest", heron)
            carol.battlefield.size shouldBe 2
            alice.battlefield has despot
        }
    }

    // CR 609.3: with no permanent left nothing is sacrificed, and the process ends
    @Test
    fun theDespotEndsWhenNothingIsLeft() = scenario(players = 3) {
        bob.battlefield(ox, urn)
        clamors()
        expect {
            bob.battlefield.size shouldBe 0
            bob.graveyard.size shouldBe 2
        }
        assertTrue(state.stack.isEmpty())
    }

    // CR 608.2h, 205.2b: a land that is also a creature is no nonland permanent
    @Test
    fun aLandCreatureEndsTheProcess() = scenario(players = 3) {
        bob.battlefield(ox, grove)
        random(Answer.RandomObjects(listOf(card(grove))))
        clamors()
        expect {
            bob.graveyard has grove
            bob.battlefield has ox
        }
    }

    // CR 101.2, 701.21a: an opponent's ability can't make Bob sacrifice anything, so there is nothing to pick and nothing to repeat
    @Test
    fun aPlayerWhoCantBeMadeToSacrificeKeepsEverything() = scenario(players = 3) {
        bob.battlefield(oath, ox, "Swamp")
        random({ kind -> error("Nothing to pick: $kind") })
        clamors()
        expect { bob.battlefield.size shouldBe 3 }
    }

    // CR 608.2d, 701.21a: a permanent that can't be sacrificed can't be the one picked, so it doesn't end the process
    @Test
    fun aPermanentThatCantBeSacrificedIsntPicked() = scenario(players = 3) {
        bob.battlefield(stone, ox, "Swamp")
        var among = emptyList<String?>()
        random({ kind ->
            among = (kind as RandomKind.Objects).among.map { nameOf(state.objOrThrow(it)) }
            Answer.RandomObjects(listOf(card(ox)))
        })
        clamors()
        assertEquals(setOf<String?>(ox, "Swamp"), among.toSet())
        expect {
            bob.graveyard.names.toSet() shouldBe setOf<String?>(ox, "Swamp")
            bob.battlefield has stone
        }
    }

    // ---- Descent into Madness

    /** From the end of Carol's turn to Alice's upkeep, its triggers on the Stack. */
    private fun Scenario.aliceUpkeepBegins() {
        turn(number = 3, active = carol, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 4)
    }

    // CR 101.4, 608.2e, 608.2h: everybody picks in turn order among their permanents and hand together, and all of it is exiled at once
    @Test
    fun eachPlayerExilesPermanentsAndCardsFromHandTogether() = scenario(players = 3) {
        alice.battlefield(slide, counters = listOf(CounterKind.Named("despair") to 1))
        alice.battlefield(ox, "Forest")
        bob.battlefield(heron, "Swamp")
        bob.hand(toad)
        carol.battlefield("Plains")
        carol.hand(newt, urn)
        aliceUpkeepBegins()
        resolveAll()
        expect { slide.counters(CounterKind.Named("despair")) shouldBe 2 }
        assertEquals(alice.id, asked().id)
        assertEquals(listOf<String?>(ox, "Forest", slide).sortedBy { it }, offered())
        alice.chooses(ox, "Forest")
        assertEquals(bob.id, asked().id)
        decision<Decision.ChooseObjects>().let { assertEquals(2 to 2, it.min to it.max) }
        assertEquals(listOf<String?>(heron, toad, "Swamp").sortedBy { it }, offered())
        bob.chooses("Swamp", toad)
        assertEquals(carol.id, asked().id)
        expect {
            alice.battlefield has ox
            bob.hand has toad
        }
        carol.chooses(newt, urn)
        expect {
            alice.exile.names.toSet() shouldBe setOf<String?>(ox, "Forest")
            bob.exile.names.toSet() shouldBe setOf<String?>("Swamp", toad)
            carol.exile.names.toSet() shouldBe setOf<String?>(newt, urn)
            alice.battlefield has slide
            bob.battlefield has heron
            carol.battlefield has "Plains"
        }
    }

    // CR 609.3: a player with no more than X exiles all of it unasked; the enchantment itself may be what its controller exiles, and nothing follows
    @Test
    fun aPlayerWithTooFewExilesEverything() = scenario(players = 3) {
        alice.battlefield(slide, counters = listOf(CounterKind.Named("despair") to 2))
        alice.hand(ox)
        bob.battlefield(heron)
        bob.hand(toad)
        aliceUpkeepBegins()
        resolveAll()
        assertNull(pending)
        expect {
            alice.exile.names.toSet() shouldBe setOf<String?>(slide, ox)
            bob.exile.names.toSet() shouldBe setOf<String?>(heron, toad)
        }
    }

    // CR 113.7a, 608.2h: the enchantment destroyed in response gets no counter, and X is the counters it last had
    @Test
    fun aDestroyedDescentStillCountsItsLastCounters() = scenario(players = 3) {
        alice.battlefield(slide, counters = listOf(CounterKind.Named("despair") to 1))
        alice.battlefield(ox, newt)
        bob.battlefield("Plains", heron)
        bob.hand(unbinding)
        aliceUpkeepBegins()
        alice.passes()
        bob.casts(unbinding, target = slide)
        resolveAll()
        alice.chooses(newt)
        bob.chooses(heron)
        expect {
            alice.graveyard has slide
            alice.exile.names shouldBe listOf<String?>(newt)
            bob.exile.names shouldBe listOf<String?>(heron)
        }
    }

    // ---- Riders of Gavony

    /** Alice's Lancers enter with [type] chosen. */
    private fun Scenario.lancersAgainst(type: String) {
        alice.hand(lancers)
        alice.castsWithoutCosts(lancers)
        allPass()
        answer(Answer.SubtypeChoice(Subtype(type)))
        expect { alice.battlefield has lancers }
    }

    // CR 702.16f, 607.2d: a Zombie can't block the Lancers' controller's Humans, another creature can; a creature that is no Human has no protection
    @Test
    fun humansCantBeBlockedByTheChosenType() = scenario(players = 3) {
        alice.battlefield(villager, ox)
        bob.battlefield(ghoul, miasma, heron)
        lancersAgainst("Zombie")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(villager, ox)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ghoul to villager) }
        bob.blocks(ghoul to ox, heron to villager)
    }

    // CR 702.16b, 702.16e, 611.3a: not the target of a Zombie's ability and no damage from one, the Lancers themselves too; an opponent's Human is not
    // protected, and nobody is once the Lancers have left
    @Test
    fun humansArentTargetedOrDamagedByTheChosenType() = scenario(players = 3) {
        alice.battlefield(villager, ox)
        bob.battlefield(ghoul, miasma)
        carol.battlefield(toad)
        bob.battlefield(villager)
        bob.hand(reckoning)
        lancersAgainst("Zombie")
        val alices = card(villager, owner = alice)
        alice.passes()
        bob.activates(ghoul)
        val options = decision<Decision.Targets>().options
        assertTrue(TargetRef.Object(alices) !in options && TargetRef.Object(card(lancers)) !in options, "Alice's Humans aren't offered: $options")
        assertTrue(TargetRef.Object(card(villager, owner = bob)) in options && TargetRef.Object(card(ox)) in options, "Bob's Human and the Ox are: $options")
        answer(Answer.Targets(listOf(TargetRef.Object(card(ox)))))
        resolveAll()
        alice.passes()
        bob.activates(miasma)
        resolveAll()
        assertEquals(Zone.Battlefield, state.objOrThrow(alices).zone)
        expect {
            bob.graveyard has villager
            alice.battlefield has lancers
        }
        bob.castsWithoutCosts(reckoning, target = lancers)
        resolveAll()
        expect { alice.graveyard has lancers }
        // their protection is gone with them
        assertTrue(view()[alices]!!.characteristics!!.abilities.none { it.ability is arcanum.api.Keyword.Protection })
    }

    // ---- Tamiyo, the Moon Sage

    private val loyalty = CounterKind.Loyalty

    // CR 608.2h: that player's creatures that are tapped as it resolves, no land, no untapped one, no other player's
    @Test
    fun drawsForTheTappedCreaturesOfTheTargetPlayer() = scenario(players = 3) {
        alice.battlefield(kasumi, counters = listOf(loyalty to 4))
        alice.library(ox, newt, heron, toad)
        bob.battlefield(ox, newt, "Swamp", tapped = true)
        bob.battlefield(heron)
        carol.battlefield(toad, tapped = true)
        alice.activates(kasumi, ability = 1, target = "bob")
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(ox, newt)
            kasumi.counters(loyalty) shouldBe 2
        }
    }

    // CR 115.1: you are a player to target too
    @Test
    fun drawsForYourOwnTappedCreatures() = scenario(players = 3) {
        alice.battlefield(kasumi, counters = listOf(loyalty to 4))
        alice.battlefield(toad, tapped = true)
        alice.library(ox, newt)
        bob.battlefield(heron, servo, tapped = true)
        alice.activates(kasumi, ability = 1, target = "alice")
        resolveAll()
        expect { alice.hand.names shouldBe listOf<String?>(ox) }
    }

    // CR 502.3, 701.26a: a land already tapped can be the target; it stays tapped through its controller's next untap step, not the one after
    @Test
    fun aTappedLandStaysTappedOnce() = scenario {
        alice.battlefield(kasumi, counters = listOf(loyalty to 4))
        bob.battlefield("Swamp", tapped = true)
        listOf(alice, bob).forEach { it.library(ox, ox, ox, ox) }
        alice.activates(kasumi, ability = 0, target = "Swamp")
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            "Swamp".tapped shouldBe true
            kasumi.counters(loyalty) shouldBe 5
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { "Swamp".tapped shouldBe false }
    }

    // CR 114.1, 114.4, 603.2c, 404.1: the emblem works with its maker gone: a card discarded, the spell that discarded it and a creature that died each ask;
    // another player's card going to their graveyard doesn't
    @Test
    fun theEmblemReturnsWhatGoesToYourGraveyard() = scenario(players = 3) {
        alice.battlefield(kasumi, counters = listOf(loyalty to 8))
        alice.battlefield(toad)
        alice.library(ox)
        alice.hand(insight, newt)
        bob.battlefield(heron)
        bob.hand(reckoning, reckoning)
        alice.activates(kasumi, ability = 2)
        resolveAll()
        // she was there before the emblem was (CR 704.5i)
        expect { alice.graveyard.names shouldBe listOf<String?>(kasumi) }
        alice.castsWithoutCosts(insight)
        resolveAll()
        alice.chooses(newt)
        resolveAll()
        may(true)
        resolveAll()
        may(false)
        resolveAll()
        expect { alice.hand.size shouldBe 2 }
        bob.castsWithoutCosts(reckoning, target = toad)
        resolveAll()
        may(true)
        expect { alice.hand has toad }
        bob.castsWithoutCosts(reckoning, target = heron)
        resolveAll()
        assertNull(pending)
        expect { bob.graveyard has heron }
    }

    // CR 402.2, 514.1: no maximum hand size: nothing is discarded at cleanup
    @Test
    fun theEmblemLiftsTheHandLimit() = scenario {
        alice.battlefield(kasumi, counters = listOf(loyalty to 8))
        alice.hand(*Array(9) { ox })
        listOf(alice, bob).forEach { it.library(newt, newt) }
        alice.activates(kasumi, ability = 2)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { alice.hand.size shouldBe 9 }
    }
}
