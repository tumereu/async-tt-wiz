package arcanum.engine.sets.avr

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 04c in play: the invented names carry the oracle text of Outwit, Second Guess, Eaten by Spiders, Otherworld Atlas and Lair Delve.
 */
class AvrChunk04cCountersDestructionAndRevealsScenariosTest {
    private val retort = Cards.invent("Deft Retort", "{U}", "Instant", "Counter target spell that targets a player.")
    private val doubt = Cards.invent("Doubt the Encore", "{1}{U}", "Instant", "Counter target spell that's the second spell cast this turn.")
    private val snare = Cards.invent("Snared by Weavers", "{2}{G}", "Instant", "Destroy target creature with flying and all Equipment attached to that creature.")
    private val atlas = Cards.invent("Atlas of Far Moons", "{4}", "Artifact — Book", """
        {T}: Put a charge counter on this artifact.
        {T}: Each player draws a card for each charge counter on this artifact.
    """)
    private val excavation = Cards.invent("Den Excavation", "{2}{G}", "Sorcery",
        "Reveal the top two cards of your library. Put all creature and land cards revealed this way into your hand and the rest on the bottom of your " +
            "library in any order.")

    private val ox = Cards.invent("Dusky Ox C04", "{2}{G}", "Creature — Ox", "", "3/3")
    private val kite = Cards.invent("Dusky Kite C04", "{2}{U}", "Creature — Bird", "Flying", "2/2")
    private val eternal = Cards.invent("Dusky Seraph C04", "{4}{W}", "Creature — Angel", "Flying, indestructible", "4/4")
    private val servo = Cards.invent("Dusky Servo C04", "{2}", "Artifact Creature — Construct", "", "1/1")
    private val grove = Cards.invent("Dusky Grove C04", null, "Land Creature — Dryad", "", "1/1")
    private val blade = Cards.invent("Dusky Blade C04", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val helm = Cards.invent("Dusky Helm C04", "{1}", "Artifact — Equipment", "Hexproof\nEquipped creature gets +0/+1.\nEquip {1}")
    private val anvil = Cards.invent("Dusky Anvil C04", "{3}", "Artifact — Equipment", "Indestructible\nEquipped creature gets +2/+2.\nEquip {3}")
    private val mantle = Cards.invent("Dusky Mantle C04", "{1}{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val jolt = Cards.invent("Dusky Jolt C04", "{R}", "Instant", "Dusky Jolt C04 deals 2 damage to any target.")
    private val sear = Cards.invent("Dusky Sear C04", "{1}{R}", "Instant", "Dusky Sear C04 deals 3 damage to target player.")
    private val forked = Cards.invent("Dusky Fork C04", "{2}{R}", "Instant", "Dusky Fork C04 deals 1 damage to target creature and 1 damage to target player.")
    private val drain = Cards.invent("Dusky Drain C04", "{1}{B}", "Instant", "Each opponent loses 2 life.")
    private val insight = Cards.invent("Dusky Insight C04", "{U}", "Instant", "Draw a card.")
    private val hex = Cards.invent("Dusky Hex C04", "{1}{B}", "Enchantment — Aura Curse", "Enchant player\nAt the beginning of enchanted player's upkeep, that player loses 1 life.")
    private val needler = Cards.invent("Dusky Needler C04", "{1}{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to target player.", "1/1")
    private val twist = Cards.invent("Dusky Twist C04", "{3}{R}", "Instant", "Change the target of target spell or ability with a single target.")
    private val denial = Cards.invent("Dusky Denial C04", "{U}{U}", "Instant", "Counter target spell.")
    private val prism = Cards.invent("Dusky Prism C04", "{3}", "Artifact", "{T}: Copy target instant or sorcery spell.")
    private val grounding = Cards.invent("Dusky Grounding C04", "{G}", "Instant", "Target creature loses flying until end of turn.")
    private val crumble = Cards.invent("Dusky Crumble C04", "{R}", "Instant", "Destroy target artifact.")

    private val charge = CounterKind.Named("charge")

    /** The spells of [among] offered as the target being chosen; anything else offered fails. */
    private fun Scenario.offeredTargets(vararg among: String): Set<String> {
        val options = decision<Decision.Targets>().options
        val named = among.filter { target(it) in options }.toSet()
        assertEquals(named.size, options.size, "Other targets offered as well: $options")
        return named
    }

    private fun Scenario.pays() {
        answer(arcanum.engine.decision.Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    // ---- Outwit

    // CR 115.9b, 115.1, 303.4a: one target of several is enough, an Aura spell's too, whoever the player is; neither "each opponent" nor an ability counts
    @Test
    fun theRetortNeedsASpellWithAPlayerAmongItsTargets() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield("Island")
        alice.hand(retort)
        bob.battlefield(ox, needler)
        bob.hand(hex, sear, jolt, drain, forked)
        bob.castsWithoutCosts(hex, target = "alice")
        bob.castsWithoutCosts(sear, target = "carol")
        bob.castsWithoutCosts(jolt, target = ox)
        bob.castsWithoutCosts(drain)
        bob.castsWithoutCosts(forked, targets = listOf(ox, "bob"))
        bob.activates(needler, target = "carol")
        passPriority()
        passPriority()
        assertEquals(alice.id, state.priority.holder)
        alice.casts(retort)
        assertEquals(setOf(hex, sear, forked), offeredTargets(hex, sear, jolt, drain, forked))
        targets(sear)
        pays()
        resolveAll()
        expect {
            bob.graveyard has sear
            carol.life shouldBe 17 // the Needler's 1 and the Drain's 2
            bob.life shouldBe 19
            alice.life shouldBe 18
        }
    }

    // CR 115.9b, 608.2b: the target is a creature by then, so the spell isn't one that targets a player
    @Test
    fun theRetortFailsOnceTheSpellTargetsACreatureInstead() = scenario(players = 3) {
        alice.battlefield(ox)
        alice.hand(jolt)
        bob.hand(retort)
        carol.hand(twist)
        alice.castsWithoutCosts(jolt, target = "carol")
        passPriority()
        bob.castsWithoutCosts(retort, target = jolt)
        passPriority()
        carol.castsWithoutCosts(twist, target = jolt)
        allPass()
        targets(ox)
        resolveAll()
        expect {
            bob.graveyard has retort
            carol.life shouldBe 20
        }
        assertEquals(2, state.objOrThrow(card(ox)).damage)
    }

    // ---- Second Guess

    // CR 601.2i: Alice's spell resolved, then Bob's first of the turn is the turn's second
    @Test
    fun theDoubtCountersAnotherPlayersFirstSpellWhenItIsTheTurnsSecond() = scenario(players = 3) {
        alice.library("Plains", "Plains")
        alice.hand(insight)
        bob.hand(sear)
        carol.hand(doubt)
        alice.castsWithoutCosts(insight)
        allPass()
        passPriority()
        bob.castsWithoutCosts(sear, target = "alice")
        passPriority()
        carol.castsWithoutCosts(doubt, target = sear)
        resolveAll()
        expect {
            bob.graveyard has sear
            alice.life shouldBe 20
        }
    }

    // CR 601.2i: one player's own second spell, and only that one, though each of three players has a first
    @Test
    fun onlyTheSecondSpellOfAllPlayersIsOffered() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(jolt, doubt)
        bob.hand(sear, drain)
        carol.hand(denial)
        alice.castsWithoutCosts(jolt, target = "bob")
        passPriority()
        bob.castsWithoutCosts(sear, target = "carol")
        bob.castsWithoutCosts(drain)
        passPriority()
        carol.castsWithoutCosts(denial, target = drain)
        passPriority()
        alice.casts(doubt)
        // the only legal target may be chosen without asking
        if (pending is Decision.Targets) {
            assertEquals(setOf(sear), offeredTargets(jolt, sear, drain, denial))
            targets(sear)
        }
        pays()
        resolveAll()
        expect {
            carol.life shouldBe 20
            bob.life shouldBe 18
            bob.graveyard has sear
        }
    }

    // CR 601.2i: two spells of the same player
    @Test
    fun theDoubtCountersOnePlayersSecondSpell() = scenario(players = 3) {
        alice.hand(jolt, sear)
        bob.battlefield("Island", "Island")
        bob.hand(doubt)
        alice.castsWithoutCosts(jolt, target = "carol")
        passPriority()
        // the first spell alone is no target
        assertFalse(doubt in castable(bob))
        passPriority()
        passPriority()
        alice.castsWithoutCosts(sear, target = "carol")
        passPriority()
        assertTrue(doubt in castable(bob))
        bob.castsWithoutCosts(doubt, target = sear)
        resolveAll()
        expect { carol.life shouldBe 18 }
    }

    // CR 707.10, 601.2i: a copy isn't cast, so it is neither the second spell nor counted before the one that is
    @Test
    fun aCopyIsNotTheSecondSpellCast() = scenario(players = 3) {
        alice.battlefield(prism)
        alice.hand(sear)
        bob.battlefield("Island", "Island")
        bob.hand(doubt)
        carol.battlefield("Swamp", "Swamp")
        carol.hand(drain)
        alice.castsWithoutCosts(sear, target = "carol")
        alice.activates(prism, target = sear)
        allPass()
        assertEquals(2, state.stack.size)
        passPriority()
        assertFalse(doubt in castable(bob))
        passPriority()
        // above the copy and the original: Carol's, the second spell cast
        carol.casts(drain)
        passPriority()
        passPriority()
        assertEquals(3, state.stack.size)
        assertEquals(bob.id, state.priority.holder)
        assertTrue(doubt in castable(bob))
        bob.castsWithoutCosts(doubt, target = drain)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 20
            carol.life shouldBe 14
        }
    }

    // CR 601.2i, 701.6a: a countered spell was cast; the turn before doesn't count
    @Test
    fun aCounteredSpellCountsAndTheTurnBeforeDoesNot() = scenario(players = 3) {
        bob.library("Plains", "Plains")
        bob.battlefield("Island", "Island", "Mountain")
        carol.battlefield("Island", "Island", "Swamp", "Swamp")
        alice.hand(sear)
        bob.hand(doubt, jolt)
        carol.hand(drain, denial)
        alice.castsWithoutCosts(sear, target = "carol")
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        // the second of the game, the first of this turn
        bob.casts(jolt, target = "alice")
        assertEquals(bob.id, state.priority.holder)
        assertFalse(doubt in castable(bob))
        passPriority()
        carol.casts(denial, target = jolt)
        allPass()
        expect { bob.graveyard has jolt }
        passPriority()
        carol.casts(drain)
        passPriority()
        passPriority()
        // the third of the turn: the countered one and the one that countered it came before
        assertEquals(1, state.stack.size)
        assertEquals(bob.id, state.priority.holder)
        assertFalse(doubt in castable(bob))
        allPass()
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 18
        }
    }

    // ---- Eaten by Spiders

    // CR 701.8a, 301.5d, 115.1, 704.5m: Equipment of any controller, hexproof or not, and no other; the Aura goes as it enchants nothing
    @Test
    fun theFlierAndAllItsEquipmentAreDestroyed() = scenario(players = 3) {
        alice.hand(snare)
        bob.battlefield(kite, ox, blade, anvil)
        carol.battlefield(helm, mantle)
        attach(blade, to = kite)
        attach(helm, to = kite)
        attach(mantle, to = kite)
        attach(anvil, to = ox)
        alice.castsWithoutCosts(snare, target = kite)
        allPass()
        expect {
            bob.graveyard has kite
            bob.graveyard has blade
            carol.graveyard has helm
            carol.graveyard has mantle
            bob.battlefield has anvil
            ox.power shouldBe 5
        }
    }

    // CR 702.12b, 701.8a: each indestructible one stays, the rest are destroyed all the same
    @Test
    fun whatIsIndestructibleStays() = scenario(players = 3) {
        alice.hand(snare, snare)
        bob.battlefield(eternal, blade)
        carol.battlefield(kite, anvil)
        attach(blade, to = eternal)
        attach(anvil, to = kite)
        alice.castsWithoutCosts(snare, target = eternal)
        allPass()
        alice.castsWithoutCosts(snare, target = kite)
        allPass()
        expect {
            bob.battlefield has eternal
            bob.graveyard has blade
            carol.graveyard has kite
            carol.battlefield has anvil
        }
        assertEquals(null, state.objOrThrow(card(anvil)).attachedTo)
    }

    // CR 608.2b: its only target is illegal, so nothing of it happens
    @Test
    fun theEquipmentStaysWhenTheCreatureNoLongerFlies() = scenario {
        alice.hand(snare)
        bob.battlefield(kite, blade)
        bob.hand(grounding)
        attach(blade, to = kite)
        alice.castsWithoutCosts(snare, target = kite)
        passPriority()
        bob.castsWithoutCosts(grounding, target = kite)
        resolveAll()
        expect {
            alice.graveyard has snare
            bob.battlefield has kite
            bob.battlefield has blade
        }
    }

    // ---- Otherworld Atlas

    // CR 121.2, 121.2c
    @Test
    fun everyPlayerDrawsForEachChargeCounter() = scenario(players = 3) {
        alice.battlefield(atlas, counters = listOf(charge to 2))
        listOf(alice, bob, carol).forEach { it.library("Plains", "Plains", "Plains") }
        alice.activates(atlas, ability = 1)
        allPass()
        expect {
            alice.hand.size shouldBe 2
            bob.hand.size shouldBe 2
            carol.hand.size shouldBe 2
            atlas.counters(charge) shouldBe 2
        }
    }

    // CR 121.1, 704.5b: without a counter nobody draws, so an empty library costs nobody the game
    @Test
    fun nobodyDrawsWithoutACounter() = scenario(players = 3) {
        alice.battlefield(atlas)
        alice.library("Plains")
        alice.activates(atlas, ability = 1)
        allPass()
        expect {
            alice.hand.size shouldBe 0
            listOf(alice, bob, carol).any { state.player(it.id).lost } shouldBe false
        }
    }

    // CR 608.2h, 113.7a: the counters the Atlas last had; CR 704.3, 704.5b: those who drew from an empty library lose together, after all the draws
    @Test
    fun theDestroyedAtlasStillMakesEveryoneDraw() = scenario(players = 3) {
        alice.battlefield(atlas, counters = listOf(charge to 2))
        alice.library("Plains", "Plains", "Plains")
        bob.library("Plains")
        bob.hand(crumble)
        alice.activates(atlas, ability = 1)
        passPriority()
        bob.castsWithoutCosts(crumble, target = atlas)
        resolveAll()
        expect {
            alice.graveyard has atlas
            alice.hand.size shouldBe 2
            state.player(alice.id).lost shouldBe false
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe true
        }
    }

    // ---- Lair Delve

    // CR 608.2c: a card of both types, and an artifact creature, are kept once each
    @Test
    fun creaturesAndLandsGoToTheHand() = scenario {
        alice.hand(excavation)
        alice.library(grove, servo, "Plains")
        alice.castsWithoutCosts(excavation)
        resolveAll()
        expect {
            grove.zone shouldBe Zone.Hand
            servo.zone shouldBe Zone.Hand
            alice.library.names shouldBe listOf("Plains")
        }
    }

    // CR 608.2c, 401.4: the land is kept, the instant is the bottom card
    @Test
    fun theOtherCardGoesToTheBottom() = scenario {
        alice.hand(excavation)
        alice.library(insight, "Forest", "Plains", "Swamp")
        alice.castsWithoutCosts(excavation)
        resolveAll()
        expect {
            "Forest".zone shouldBe Zone.Hand
            alice.library.names shouldBe listOf("Plains", "Swamp", insight)
        }
    }

    // CR 401.4: two that are neither, in the order their owner picks
    @Test
    fun twoOtherCardsGoToTheBottomInTheOrderPicked() = scenario {
        alice.hand(excavation)
        alice.library(insight, atlas, "Plains", "Swamp")
        alice.castsWithoutCosts(excavation)
        resolveAll()
        alice.chooses(atlas, insight)
        resolveAll()
        expect {
            alice.hand.size shouldBe 0
            alice.library.names shouldBe listOf("Plains", "Swamp", atlas, insight)
        }
    }

    // CR 608.2h: a library of one card
    @Test
    fun aLibraryOfOneCardIsRevealedWhole() = scenario {
        alice.hand(excavation)
        alice.library(ox)
        alice.castsWithoutCosts(excavation)
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Hand
            alice.library.size shouldBe 0
        }
    }
}
