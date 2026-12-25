package arcanum.engine.sets.aer

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AER chunk 08 in play, +1/+1 counters: the invented names carry the oracle text of Ajani's Comrade, Ajani, Valiant Protector, Defiant
 * Salvager, Implement of Ferocity, Ironclad Revolutionary, Lifecraft Awakening, Lifecrafter's Gift, Oath of Ajani, Rishkar, Peema Renegade
 * and Yahenni, Undying Partisan.
 */
class AerChunk08PutCountersScenariosTest {
    private val runner = Cards.invent("Pridewatch Runner", "{1}{G}", "Creature — Elf Soldier", """
        Trample
        At the beginning of combat on your turn, if you control an Ajani planeswalker, put a +1/+1 counter on this creature.
    """, "2/2")
    private val shepherd = Cards.invent("Ajani, Pride Shepherd", "{4}{G}{W}", "Legendary Planeswalker — Ajani", """
        [+2]: Put two +1/+1 counters on up to one target creature.
        [+1]: Reveal cards from the top of your library until you reveal a creature card. Put that card into your hand and the rest on the bottom of your library in a random order.
        [−11]: Put X +1/+1 counters on target creature, where X is your life total. That creature gains trample until end of turn.
    """, loyalty = "4")
    private val scrapper = Cards.invent("Backlot Scrapper", "{2}{B}", "Creature — Aetherborn Artificer",
        "Sacrifice an artifact or creature: Put a +1/+1 counter on this creature. Activate only as a sorcery.", "2/2")
    private val device = Cards.invent("Device of Savagery", "{1}", "Artifact", """
        {G}, Sacrifice this artifact: Put a +1/+1 counter on target creature. Activate only as a sorcery.
        When this artifact is put into a graveyard from the battlefield, draw a card.
    """)
    private val insurgent = Cards.invent("Tarnished Insurgent", "{4}{B}{B}", "Creature — Aetherborn Artificer",
        "When this creature enters, you may sacrifice an artifact. If you do, put two +1/+1 counters on this creature and each opponent loses 2 life.", "4/4")
    private val quickening = Cards.invent("Foundry Quickening", "{X}{G}", "Instant",
        "Put X +1/+1 counters on target artifact you control. If it isn't a creature or Vehicle, it becomes a 0/0 Construct artifact creature.")
    private val blessing = Cards.invent("Artificer's Blessing", "{3}{G}", "Instant",
        "Put a +1/+1 counter on target creature, then put a +1/+1 counter on each creature you control with a +1/+1 counter on it.")
    private val vow = Cards.invent("Vow of the Pride", "{G}{W}", "Legendary Enchantment", """
        When Vow of the Pride enters, put a +1/+1 counter on each creature you control.
        Planeswalker spells you cast cost {1} less to cast.
    """)
    private val nishka = Cards.invent("Nishka, Grovebound Rebel", "{2}{G}", "Legendary Creature — Elf Druid", """
        When Nishka enters, put a +1/+1 counter on each of up to two target creatures.
        Each creature you control with a counter on it has "{T}: Add {G}."
    """, "2/2")
    private val vesenni = Cards.invent("Vesenni, Deathless Host", "{2}{B}", "Legendary Creature — Aetherborn Vampire", """
        Haste
        Whenever a creature an opponent controls dies, put a +1/+1 counter on Vesenni.
        Sacrifice another creature: Vesenni gains indestructible until end of turn.
    """, "2/2")

    private val cub = Cards.invent("Aer08 Marsh Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Aer08 Hill Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Aer08 Ridge Boar", "{2}{R}", "Creature — Boar", "", "3/2")
    private val golem = Cards.invent("Aer08 Bronze Golem", "{2}", "Artifact Creature — Golem", "", "2/2")
    private val lantern = Cards.invent("Aer08 Tin Lantern", "{1}", "Artifact")
    private val lamp = Cards.invent("Aer08 Pewter Lamp", "{1}", "Artifact")
    private val blade = Cards.invent("Aer08 Short Blade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+0.
        Equip {1}
    """)
    private val coach = Cards.invent("Aer08 Mail Coach", "{2}", "Artifact — Vehicle", "Crew 1", "3/3")
    private val reader = Cards.invent("Aer08 Tide Reader", "{1}{U}{U}", "Legendary Planeswalker — Jace", "[+1]: Draw a card.", loyalty = "3")
    private val cut = Cards.invent("Aer08 Clean Cut", "{B}", "Instant", "Destroy target creature.")
    private val snuffer = Cards.invent("Aer08 Spark Snuffer", "{B}", "Instant", "Destroy target planeswalker.")
    private val sweep = Cards.invent("Aer08 Dread Sweep", "{2}{B}{B}", "Sorcery", "Destroy all creatures.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val charge = CounterKind.Named("charge")
    private fun loyal(n: Int) = listOf(CounterKind.Loyalty to n)
    private fun Scenario.quiet() { assertNull(pending); assertTrue(state.stack.isEmpty()) }

    // ---- Pridewatch Runner (Ajani's Comrade)

    // CR 603.4, 205.3j
    @Test
    fun runnerGrowsWithAnAjani() = scenario {
        alice.battlefield(runner)
        alice.battlefield(shepherd, counters = loyal(4))
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        quiet()
        expect { runner.counters(p1p1) shouldBe 1 }
    }

    /** Alice's own planeswalker is a Jace and the Ajani is Bob's: the ability doesn't even trigger. */
    // CR 603.4
    @Test
    fun runnerNeedsItsControllersAjani() = scenario {
        alice.battlefield(runner)
        alice.battlefield(reader, counters = loyal(3))
        bob.battlefield(shepherd, counters = loyal(4))
        advanceTo(TurnStep.BeginningOfCombat)
        quiet()
        expect { runner.counters(p1p1) shouldBe 0 }
    }

    // CR 603.4: the condition is checked again as the ability resolves
    @Test
    fun runnerGetsNothingWhenTheAjaniIsGone() = scenario {
        alice.battlefield(runner, "Swamp")
        alice.battlefield(shepherd, counters = loyal(4))
        alice.hand(snuffer)
        advanceTo(TurnStep.BeginningOfCombat)
        assertEquals(1, state.stack.size)
        alice.casts(snuffer, target = shepherd)
        resolveAll()
        expect {
            alice.graveyard has shepherd
            runner.counters(p1p1) shouldBe 0
        }
    }

    // ---- Ajani, Pride Shepherd (Ajani, Valiant Protector)

    // CR 606.4, 122.1a
    @Test
    fun shepherdPutsTwoCounters() = scenario {
        alice.battlefield(shepherd, counters = loyal(4))
        alice.battlefield(cub)
        alice.activates(shepherd, ability = 0, target = cub)
        resolveAll()
        expect {
            cub.power shouldBe 4
            shepherd.counters(CounterKind.Loyalty) shouldBe 6
        }
    }

    /** The two lands above the Cub go under the Forest that wasn't revealed. */
    // CR 701.20a, 401.4
    @Test
    fun shepherdFindsTheFirstCreatureCard() = scenario {
        alice.battlefield(shepherd, counters = loyal(4))
        alice.library("Island", "Swamp", cub, "Forest")
        alice.activates(shepherd, ability = 1)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(cub)
            alice.library.names.first() shouldBe "Forest"
            alice.library.names.drop(1).toSet() shouldBe setOf("Island", "Swamp")
            shepherd.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 701.20a, 609.3: with no creature card the whole library is revealed and put back
    @Test
    fun shepherdRevealsALibraryWithoutCreatures() = scenario {
        alice.battlefield(shepherd, counters = loyal(4))
        alice.library("Island", "Swamp")
        alice.activates(shepherd, ability = 1)
        resolveAll()
        quiet()
        expect {
            alice.hand.isEmpty()
            alice.library.names.toSet() shouldBe setOf("Island", "Swamp")
        }
    }

    /** The −11 takes the last loyalty; X is Alice's 7 life. The counters stay after the turn, trample doesn't. */
    // CR 608.2h, 704.5i, 611.2a, 514.2
    @Test
    fun shepherdPutsACounterForEachLife() = scenario {
        alice.life = 7
        alice.battlefield(shepherd, counters = loyal(11))
        alice.battlefield(cub)
        alice.activates(shepherd, ability = 2, target = cub)
        resolveAll()
        expect {
            alice.graveyard has shepherd
            cub.counters(p1p1) shouldBe 7
            cub.power shouldBe 9
            cub hasKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            cub.power shouldBe 9
            cub lacksKeyword Keyword.Trample.kind
        }
    }

    // ---- Backlot Scrapper (Defiant Salvager)

    // CR 602.2b, 701.21a
    @Test
    fun scrapperEatsAnArtifactThenACreature() = scenario {
        alice.battlefield(scrapper, lantern, cub)
        alice.activates(scrapper, choosing = listOf(lantern))
        resolveAll()
        alice.activates(scrapper, choosing = listOf(cub))
        resolveAll()
        expect {
            scrapper.counters(p1p1) shouldBe 2
            alice.graveyard.names.toSet() shouldBe setOf(lantern, cub)
        }
    }

    // CR 602.5d, 307.1: only with an empty Stack
    @Test
    fun scrapperCantAnswerItsOwnAbility() = scenario {
        alice.battlefield(scrapper, lantern, cub)
        alice.activates(scrapper, choosing = listOf(lantern))
        assertFailsWith<IllegalArgumentException> { alice.activates(scrapper, choosing = listOf(cub)) }
    }

    /** Nothing says "another": the Scrapper may pay with itself, and the counter then has nowhere to go. */
    // CR 701.21a, 608.2c, 400.7
    @Test
    fun scrapperMaySacrificeItself() = scenario {
        alice.battlefield(scrapper, lantern)
        alice.activates(scrapper, choosing = listOf(scrapper))
        resolveAll()
        quiet()
        expect {
            alice.graveyard has scrapper
            alice.battlefield has lantern
        }
    }

    // ---- Device of Savagery (Implement of Ferocity)

    /** Sacrificed as the cost, so its own trigger goes on the Stack above the ability and Alice draws first. */
    // CR 602.2b, 603.3b, 603.6c
    @Test
    fun deviceDrawsBeforeItsCounter() = scenario {
        alice.battlefield(device, cub, "Forest")
        alice.library("Island", "Island")
        alice.activates(device, target = cub)
        assertEquals(2, state.stack.size)
        allPass()
        expect {
            alice.hand.names shouldBe listOf("Island")
            cub.counters(p1p1) shouldBe 0
        }
        resolveAll()
        expect { cub.counters(p1p1) shouldBe 1 }
    }

    // CR 608.2b: the ability doesn't resolve without its target, the draw is another ability
    @Test
    fun deviceStillDrawsWhenItsTargetIsGone() = scenario {
        alice.battlefield(device, cub, "Forest", "Swamp")
        alice.library("Island", "Island")
        alice.hand(cut)
        alice.activates(device, target = cub, paying = listOf("Forest"))
        alice.casts(cut, target = cub)
        resolveAll()
        quiet()
        expect {
            alice.graveyard has cub
            alice.hand.names shouldBe listOf("Island")
        }
    }

    // ---- Tarnished Insurgent (Ironclad Revolutionary)

    private fun Scenario.insurgentEnters(vararg artifacts: String) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", *artifacts)
        alice.hand(insurgent)
        alice.casts(insurgent)
        resolveAll()
    }

    // CR 118.12, 608.2c, 119.3: each opponent
    @Test
    fun insurgentDrainsEachOpponent() = scenario(players = 3) {
        insurgentEnters(lantern, lamp)
        may(true)
        alice.chooses(lamp)
        resolveAll()
        quiet()
        expect {
            insurgent.counters(p1p1) shouldBe 2
            alice.graveyard has lamp
            alice.battlefield has lantern
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 118.12, 608.2c
    @Test
    fun insurgentDeclinedDoesNothing() = scenario {
        insurgentEnters(lantern)
        may(false)
        resolveAll()
        quiet()
        expect {
            insurgent.counters(p1p1) shouldBe 0
            alice.battlefield has lantern
            bob.life shouldBe 20
        }
    }

    // CR 118.3: with no artifact there is nothing to pay with, so nothing is asked
    @Test
    fun insurgentWithoutAnArtifactAsksNothing() = scenario {
        insurgentEnters(cub)
        quiet()
        expect {
            insurgent.counters(p1p1) shouldBe 0
            alice.battlefield has cub
            bob.life shouldBe 20
        }
    }

    /** The Insurgent dies with its trigger on the Stack: Alice may still sacrifice an artifact, and Bob loses the life. */
    // CR 113.7a, 608.2c
    @Test
    fun insurgentKilledInResponseStillDrains() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", lantern)
        alice.hand(insurgent, cut)
        alice.casts(insurgent)
        allPass()
        assertEquals(1, state.stack.size)
        alice.casts(cut, target = insurgent)
        resolveAll()
        may(true)
        resolveAll()
        quiet()
        expect {
            alice.graveyard.names.toSet() shouldBe setOf(insurgent, cut, lantern)
            bob.life shouldBe 18
        }
    }

    // ---- Foundry Quickening (Lifecraft Awakening)

    /** The Blade keeps being an Equipment, gains Construct, and falls off the Cub as an Equipment that is a creature. */
    // CR 205.1b, 122.1a, 301.5c, 704.5n
    @Test
    fun quickeningKeepsANoncreatureSubtype() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", cub, blade)
        attach(blade, cub)
        alice.hand(quickening)
        alice.casts(quickening, target = blade, x = 3)
        resolveAll()
        expect {
            blade.power shouldBe 3
            blade.toughness shouldBe 3
            blade.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            blade.subtypes.toSet() shouldBe setOf(Subtype("Equipment"), Subtype("Construct"))
            cub.power shouldBe 2
        }
        assertNull(state.obj(card(blade))!!.attachedTo)
    }

    /** A Vehicle only gets the counters: it stays no creature until crewed, and is then its own 3/3 with two counters. */
    // CR 301.7a, 122.1a, 702.122a
    @Test
    fun quickeningLeavesAVehicleAVehicle() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", cub, coach)
        alice.hand(quickening)
        alice.casts(quickening, target = coach, x = 2)
        resolveAll()
        expect {
            coach.counters(p1p1) shouldBe 2
            coach.types shouldBe listOf(CardType.Artifact)
            coach.subtypes shouldBe listOf(Subtype("Vehicle"))
        }
        alice.activates(coach, choosing = listOf(cub))
        resolveAll()
        expect {
            coach.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            coach.power shouldBe 5
            coach.toughness shouldBe 5
        }
    }

    // CR 608.2c: an artifact creature keeps its own power, toughness and creature type
    @Test
    fun quickeningOnlyGrowsAnArtifactCreature() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", golem)
        alice.hand(quickening)
        alice.casts(quickening, target = golem, x = 2)
        resolveAll()
        expect {
            golem.power shouldBe 4
            golem.toughness shouldBe 4
            golem.subtypes shouldBe listOf(Subtype("Golem"))
        }
    }

    // CR 107.3a, 704.5f: with X = 0 the artifact is a 0/0 creature and dies
    @Test
    fun quickeningForNothingKillsTheArtifact() = scenario {
        alice.battlefield("Forest", lantern)
        alice.hand(quickening)
        alice.casts(quickening, target = lantern, x = 0)
        resolveAll()
        expect { alice.graveyard has lantern }
    }

    // ---- Artificer's Blessing (Lifecrafter's Gift)

    /** The Cub gets its first counter from the first instruction and so another from the second; the Golem's charge counter doesn't count,
     * nor does Bob's Boar. */
    // CR 608.2c, 122.1
    @Test
    fun blessingCountsTheCounterItJustPut() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", cub)
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        alice.battlefield(golem, counters = listOf(charge to 1))
        bob.battlefield(boar, counters = listOf(p1p1 to 1))
        alice.hand(blessing)
        alice.casts(blessing, target = cub)
        resolveAll()
        expect {
            cub.counters(p1p1) shouldBe 2
            ox.counters(p1p1) shouldBe 2
            golem.counters(p1p1) shouldBe 0
            boar.counters(p1p1) shouldBe 1
        }
    }

    // CR 608.2c, 109.5: an opponent's creature may be the target, but isn't one "you control"
    @Test
    fun blessingOnAnOpponentsCreaturePutsOne() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", cub)
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        bob.battlefield(boar)
        alice.hand(blessing)
        alice.casts(blessing, target = boar)
        resolveAll()
        expect {
            boar.counters(p1p1) shouldBe 1
            ox.counters(p1p1) shouldBe 2
            cub.counters(p1p1) shouldBe 0
        }
    }

    // ---- Vow of the Pride (Oath of Ajani)

    // CR 603.6a, 122.1
    @Test
    fun vowGrowsItsControllersCreatures() = scenario {
        alice.battlefield("Forest", "Plains", cub, ox)
        bob.battlefield(boar)
        alice.hand(vow)
        alice.casts(vow)
        resolveAll()
        expect {
            cub.counters(p1p1) shouldBe 1
            ox.counters(p1p1) shouldBe 1
            boar.counters(p1p1) shouldBe 0
        }
    }

    // CR 601.2f, 118.7: {1}{U}{U} costs {U}{U}
    @Test
    fun vowMakesAPlaneswalkerCheaper() = scenario {
        alice.battlefield(vow, "Island", "Island", "Island")
        alice.hand(reader)
        alice.casts(reader)
        assertEquals(2, state.battlefield.count { state.obj(it)?.tapped == true })
        resolveAll()
        expect {
            alice.battlefield has reader
            reader.counters(CounterKind.Loyalty) shouldBe 3
        }
    }

    // CR 601.2f: a creature spell still costs all of its {1}{G}
    @Test
    fun vowDoesntReduceOtherSpells() = scenario {
        alice.battlefield(vow, "Forest")
        alice.hand(cub)
        alice.casts(cub)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // ---- Nishka, Grovebound Rebel (Rishkar, Peema Renegade)

    /** The Ox and Nishka get a counter; the Ox and the Golem, whose counter is another kind, tap for {G}, and Nishka, who just arrived, can't. */
    // CR 122.1, 613.1f, 605.1a, 302.6
    @Test
    fun nishkasCreaturesWithCountersTapForMana() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", cub, ox)
        alice.battlefield(golem, counters = listOf(charge to 1))
        bob.battlefield(boar, counters = listOf(p1p1 to 1))
        alice.hand(nishka)
        alice.casts(nishka)
        resolveAll()
        targets(ox, nishka)
        resolveAll()
        expect {
            ox.counters(p1p1) shouldBe 1
            nishka.counters(p1p1) shouldBe 1
            cub.counters(p1p1) shouldBe 0
            // without a counter, and with one but Bob's
            cub.view.characteristics!!.abilities.none { it.ability is Ability.Activated } shouldBe true
            boar.view.characteristics!!.abilities.none { it.ability is Ability.Activated } shouldBe true
        }
        alice.activates(ox)
        alice.activates(golem)
        expect {
            alice.pool.size shouldBe 2
            ox.tapped shouldBe true
            golem.tapped shouldBe true
        }
        assertFailsWith<IllegalArgumentException> { alice.activates(nishka) }
    }

    // CR 115.6: "up to two" may be none
    @Test
    fun nishkaMayChooseNoTargets() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", cub)
        alice.hand(nishka)
        alice.casts(nishka)
        resolveAll()
        alice.answers(Answer.Targets(emptyList()))
        resolveAll()
        quiet()
        expect {
            cub.counters(p1p1) shouldBe 0
            nishka.counters(p1p1) shouldBe 0
        }
    }

    // ---- Vesenni, Deathless Host (Yahenni, Undying Partisan)

    /** Alice's own Cub, sacrificed, gives no counter. The Sweep then kills Bob's and Carol's creatures, one counter for each, and not
     * Vesenni, who can't be destroyed this turn. */
    // CR 702.12b, 603.2c, 603.10a
    @Test
    fun vesenniOutlivesTheSweepAndGrows() = scenario(players = 3) {
        alice.battlefield(vesenni, cub, "Swamp", "Swamp", "Swamp", "Swamp")
        bob.battlefield(boar)
        carol.battlefield(ox)
        alice.hand(sweep)
        alice.activates(vesenni, choosing = listOf(cub))
        resolveAll()
        expect {
            alice.graveyard has cub
            vesenni.counters(p1p1) shouldBe 0
            vesenni hasKeyword Keyword.Indestructible.kind
        }
        alice.casts(sweep)
        resolveAll()
        quiet()
        expect {
            bob.graveyard has boar
            carol.graveyard has ox
            alice.battlefield has vesenni
            vesenni.counters(p1p1) shouldBe 2
            vesenni.power shouldBe 4
        }
    }

    // CR 118.3 ("another"): Vesenni can't pay with herself
    @Test
    fun vesenniNeedsAnotherCreature() = scenario {
        alice.battlefield(vesenni, lantern)
        assertFailsWith<IllegalArgumentException> { alice.activates(vesenni, choosing = listOf(vesenni)) }
    }
}
