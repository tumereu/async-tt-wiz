package arcanum.engine.sets.avr

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored sweep: the siblings of the rules errors its chunks found. Impossible choices (CR 608.2d), the steps of a process done a number of times
 * (CR 608.2c), the order of effects that change an amount of damage (CR 616.1e) and an intervening "if" about what has left (CR 603.4).
 */
class AvrSweepScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val ox = Cards.invent("Saltmarsh Ox S04", "{2}{G}", "Creature — Ox", "", "3/3")
    private val wolf = Cards.invent("Saltmarsh Wolf S04", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val behemoth = Cards.invent("Saltmarsh Behemoth S04", "{5}{G}", "Creature — Beast", "", "6/6")
    private val warded = Cards.invent("Warded Behemoth S04", "{5}{W}", "Creature — Beast", "Protection from red", "5/5")
    private val unmake = Cards.invent("Quiet Unmaking S04", "{B}", "Instant", "Destroy target creature.")
    private val jolt = Cards.invent("Triple Jolt S04", "{R}", "Instant", "Triple Jolt S04 deals 3 damage to any target.")
    private val quadruple = Cards.invent("Quadruple Jolt S04", "{1}{R}", "Instant", "Quadruple Jolt S04 deals 4 damage to any target.")
    private val turnkey = Cards.invent("Mausoleum Turnkey S04", "{1}{W}", "Creature — Human", "Creature cards in graveyards can't enter the battlefield.", "1/1")

    private val updraft = Cards.invent("Cinder Updraft S04", "{1}{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has haste.
        When a creature with mana value 6 or greater enters, you may return this card from your graveyard to the battlefield attached to that creature.
    """)
    private val homely = Cards.invent("Homely Blessing S04", "{1}{R}", "Enchantment — Aura", """
        Enchant creature you control
        Enchanted creature has haste.
        When a creature with mana value 6 or greater enters, you may return this card from your graveyard to the battlefield attached to that creature.
    """)
    private val warder = Cards.invent("Sealing Warder S04", "{3}{W}", "Creature — Angel",
        "When this creature enters, you may exile target nonland permanent an opponent controls until this creature leaves the battlefield.", "3/4")
    private val cinderbird = Cards.invent("Cinderbird Retriever S04", "{3}{R}", "Creature — Phoenix",
        "As long as this card is in your graveyard, if you would learn, you may instead return this card to the battlefield.", "2/2")
    private val lecture = Cards.invent("Short Lecture S04", "{R}", "Sorcery", "You gain 1 life.\nLearn.")
    private val reviver = Cards.invent("Gentle Reviver S04", "{3}{W}", "Creature — Human Cleric",
        "When this creature enters, you may return target creature card from your graveyard to the battlefield.", "1/1")

    private val blinks = Cards.invent("Another Lap S04", "{X}{X}{2}{W}", "Sorcery",
        "Exile any number of creatures you control, then return them to the battlefield under their owner's control. Then repeat this process X more times.")
    private val torment = Cards.invent("Torment of Embers S04", "{X}{B}{B}", "Sorcery",
        "Repeat the following process X times. Each opponent loses 3 life unless that player sacrifices a nonland permanent of their choice or discards a card.")

    private val furnace = Cards.invent("Roaring Furnace S04", "{1}{R}{R}", "Enchantment",
        "If a source would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.")
    private val shelter = Cards.invent("Halving Shelter S04", "{3}{W}", "Enchantment",
        "If a source would deal damage to you or a permanent you control, prevent half that damage, rounded up.")

    private val grafter = Cards.invent("Bud Grafter S04", "{G}{U}", "Creature — Elf Mutant", "Graft 2", "0/0")
    private val climber = Cards.invent("Evolving Climber S04", "{G}", "Creature — Ooze", "Evolve", "1/1")
    private val glacier = Cards.invent("Creeping Glacier S04", "{U}", "Creature — Elemental", "Cumulative upkeep {1}", "2/2")

    private fun Scenario.play(player: ScenarioPlayer, name: String, vararg targets: String) {
        player.castsWithoutCosts(name, targets = targets.toList())
    }
    private fun Scenario.hostOf(name: String): String? = state.objOrThrow(card(name, zone = Zone.Battlefield)).attachedTo?.let { to ->
        nameOf(state.objOrThrow((to as arcanum.engine.state.TargetRef.Object).id)) }

    // ---- d: impossible choices

    /** Alice's Aura [aura] lies in her graveyard as [player]'s [creature] has entered: its trigger is on the Stack. */
    private fun Scenario.entersOver(aura: String, creature: String, player: ScenarioPlayer = alice) {
        alice.graveyard(aura)
        player.hand(creature)
        play(player, creature)
        resolve()
        assertEquals(1, state.stack.size)
    }

    // CR 303.4i: the Aura returns attached to the creature that entered
    @Test
    fun updraftReturnsOntoTheCreature() = scenario {
        entersOver(updraft, behemoth)
        resolveAll()
        may(true)
        assertEquals(behemoth, hostOf(updraft))
    }

    // CR 303.4i, 608.2d: the creature is gone, so the Aura would stay in the graveyard: nothing is asked
    @Test
    fun updraftIsntAskedAboutOnceTheCreatureIsGone() = scenario {
        bob.hand(unmake)
        entersOver(updraft, behemoth)
        play(bob, unmake, behemoth)
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has updraft }
    }

    // CR 303.4i, 702.16c, 608.2d: a red Aura can't enchant a creature with protection from red
    @Test
    fun updraftIsntAskedAboutForACreatureProtectedFromIt() = scenario {
        entersOver(updraft, warded)
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has updraft }
    }

    // CR 303.4i, 303.4e, 608.2d: "enchant creature you control" can't enchant Carol's creature; 3 players
    @Test
    fun blessingIsntAskedAboutForAnotherPlayersCreature() = scenario(players = 3) {
        entersOver(homely, behemoth, carol)
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has homely }
    }

    // CR 610.3b, 608.2d: the source has left since it triggered, so the target wouldn't move: nothing is asked
    @Test
    fun warderGoneBeforeItsTriggerResolvesAsksNothing() = scenario(players = 3) {
        bob.battlefield(ox)
        carol.hand(unmake)
        alice.hand(warder)
        play(alice, warder)
        resolve()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(ox))))
        assertEquals(1, state.stack.size)
        play(carol, unmake, warder)
        resolveAll()
        assertNull(pending)
        expect { bob.battlefield has ox }
    }

    // CR 610.3: with the source there it is asked, and the exile done
    @Test
    fun warderThereExilesTheTarget() = scenario {
        bob.battlefield(ox)
        alice.hand(warder)
        play(alice, warder)
        resolve()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(ox))))
        resolveAll()
        may(true)
        expect { bob.exile has ox }
    }

    // CR 614.1a, 701.48a: the optional replacement of learning
    @Test
    fun cinderbirdReturnsInsteadOfLearning() = scenario {
        alice.graveyard(cinderbird)
        alice.hand(lecture, ox)
        play(alice, lecture)
        resolveAll()
        answer(Answer.YesNo(true))
        expect { alice.battlefield has cinderbird }
    }

    // CR 608.2d, 614.17d: it can't enter from the graveyard, so returning it instead isn't offered: she learns (discards, then draws)
    @Test
    fun cinderbirdThatCantEnterIsntOffered() = scenario {
        bob.battlefield(turnkey)
        alice.graveyard(cinderbird)
        alice.library("Forest", "Forest")
        alice.hand(lecture, ox)
        play(alice, lecture)
        resolveAll()
        assertTrue("instead" !in pending.toString(), "Not offered: $pending")
        val how = decision<Decision.ChooseOption>()
        answer(Answer.Option(how.options.single { "iscard" in it }))
        if (pending is Decision.ChooseObjects) alice.chooses(ox)
        expect {
            alice.graveyard has cinderbird
            alice.graveyard has ox
            alice.hand has "Forest"
        }
    }

    // CR 614.17d, 608.2d: a target card that can't enter isn't asked about
    @Test
    fun reviverIsntAskedAboutACardThatCantEnter() = scenario {
        bob.battlefield(turnkey)
        alice.graveyard(ox)
        alice.hand(reviver)
        play(alice, reviver)
        resolve()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(ox))))
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has ox }
    }

    // ---- c: the steps of a process done a number of times

    // CR 608.2c, 400.7: what the process did before is on the battlefield while it asks again, as new objects
    @Test
    fun lapShowsWhatTheProcessDidBeforeItAsksAgain() = scenario {
        alice.battlefield(ox, wolf)
        alice.hand(blinks)
        val before = card(ox)
        alice.castsWithoutCosts(blinks, x = 1)
        allPass()
        alice.chooses(ox)
        val again = decision<Decision.ChooseObjects>()
        assertTrue(before !in again.options)
        assertTrue(card(ox) in again.options)
        assertTrue(again.options.all { state.obj(it)?.zone == Zone.Battlefield }, "Each option is there to see: ${again.options}")
        alice.chooses(ox, wolf)
        assertNull(pending)
        expect {
            alice.battlefield has ox
            alice.battlefield has wolf
            alice.graveyard has blinks
        }
    }

    // CR 608.2c, 119.3: the life lost and the permanent sacrificed in one run are seen in the next; each opponent, in turn order; 3 players
    @Test
    fun tormentShowsEachRunBeforeTheNext() = scenario(players = 3) {
        bob.battlefield(ox)
        carol.battlefield(wolf)
        alice.hand(torment)
        alice.castsWithoutCosts(torment, x = 2)
        allPass()
        // Bob declines, Carol sacrifices
        answers(bob, pay = null)
        answers(carol, pay = wolf)
        // the second run: Bob is asked again, with the first one's results on the table
        assertTrue(pending != null)
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 20
            carol.graveyard has wolf
        }
        answers(bob, pay = ox)
        assertNull(pending)
        expect {
            bob.life shouldBe 17
            bob.graveyard has ox
            carol.life shouldBe 17
            alice.graveyard has torment
        }
    }

    /** [player] answers Torment's question: sacrifices [pay], or declines. */
    private fun Scenario.answers(player: ScenarioPlayer, pay: String?) {
        var guard = 4
        while (guard-- > 0) {
            val d = pending ?: return
            if (d.player != player.id) return
            when (d) {
                is Decision.May -> may(pay != null)
                is Decision.ChooseOption -> answer(Answer.Option(d.options.first { o -> if (pay == null) "life" in o || "either" in o || "Don't" in o else "acrifice" in o }))
                is Decision.ChooseObjects -> if (pay == null) answer(Answer.Objects(emptyList())) else player.chooses(pay)
                else -> error("Not expected: $d")
            }
        }
    }

    // ---- b: effects that change one amount of damage

    // CR 616.1e, 615.1a: 3 doubled is 6, half of it prevented leaves 3; half of 3 prevented leaves 1, doubled 2: Alice chooses
    @Test
    fun doublingAndHalvingIsAskedWhenTheResultDiffers() = scenario {
        bob.battlefield(furnace)
        alice.battlefield(shelter)
        bob.hand(jolt)
        play(bob, jolt, "alice")
        resolveAll()
        val d = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, d.player)
        answer(Answer.Replacement(d.options.first { "half" in it.text.orEmpty() }.index))
        expect { alice.life shouldBe 18 }
    }

    // CR 616.1e: 4 damage is 4 either way: nothing to choose
    @Test
    fun doublingAndHalvingIsntAskedWhenTheResultIsTheSame() = scenario {
        bob.battlefield(furnace)
        alice.battlefield(shelter)
        bob.hand(quadruple)
        play(bob, quadruple, "alice")
        resolveAll()
        assertNull(pending)
        expect { alice.life shouldBe 16 }
    }

    // ---- g: an intervening "if" about what has left

    /** Alice's Grafter with two counters is there as Bob's Ox has entered: its trigger is on the Stack. */
    private fun Scenario.graftsOnto() {
        alice.battlefield(grafter, counters = listOf(p1p1 to 2))
        alice.hand(unmake)
        bob.hand(ox)
        play(bob, ox)
        resolve()
        assertEquals(1, state.stack.size)
    }

    // CR 702.58a: a counter moves onto any other creature that entered
    @Test
    fun grafterGivesACounter() = scenario {
        graftsOnto()
        resolveAll()
        may(true)
        expect {
            grafter.counters(p1p1) shouldBe 1
            ox.counters(p1p1) shouldBe 1
        }
    }

    // CR 603.4, 608.2d: the Grafter had counters as it last existed, but none can be moved from it now
    @Test
    fun grafterGoneAsksNothing() = scenario {
        graftsOnto()
        play(alice, unmake, grafter)
        resolveAll()
        assertNull(pending)
        expect { ox.counters(p1p1) shouldBe 0 }
    }

    // CR 603.4, 608.2d: nor onto a creature that has left
    @Test
    fun grafterAsksNothingForACreatureThatIsGone() = scenario {
        graftsOnto()
        play(alice, unmake, ox)
        resolveAll()
        assertNull(pending)
        expect { grafter.counters(p1p1) shouldBe 2 }
    }

    // CR 603.4, 608.2h, 702.100a: the creature that entered counts as it last existed; the one that evolves must be there
    @Test
    fun climberEvolvesForACreatureThatIsGone() = scenario {
        alice.battlefield(climber)
        bob.hand(unmake)
        alice.hand(ox)
        play(alice, ox)
        resolve()
        play(bob, unmake, ox)
        resolveAll()
        expect { climber.counters(p1p1) shouldBe 1 }
    }

    // CR 702.24a, 603.4: "if this permanent is on the battlefield": no cost is asked for once it has left
    @Test
    fun glacierGoneAsksForNoUpkeep() = scenario {
        alice.battlefield(glacier, "Island", "Island")
        bob.hand(unmake)
        players.forEach { it.library("Island", "Island") }
        turn(number = 3, step = TurnStep.Upkeep)
        beginStep(TurnStep.Upkeep)
        assertEquals(1, state.stack.size)
        play(bob, unmake, glacier)
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has glacier }
    }
}
