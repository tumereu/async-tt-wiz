package arcanum.engine.decision

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.state.GameState
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A player asked every choice ([Host.askEveryChoice]): a choice with a single possible answer, which the engine otherwise makes itself (P5), is asked like any
 * other, with that one answer; nothing is asked where there is nothing to choose.
 */
class EveryChoiceAskedTest {
    private val plusOne = CounterKind.PowerToughness(1, 1)
    private val bear = Cards.invent("Quarry Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Quarry Auroch", "{2}{G}", "Creature — Ox", "", "2/5")
    private val golem = Cards.invent("Quarry Golem", "{2}", "Artifact Creature — Golem", "", "1/1")
    private val altar = Cards.invent("Quarry Altar", "{1}", "Artifact", "Sacrifice a creature: You gain 1 life.")
    private val tithe = Cards.invent("Quarry Tithe", "{0}", "Sorcery", "Sacrifice a creature. If you do, you gain life equal to that creature's toughness.")
    private val slayer = Cards.invent("Quarry Slayer", "{0}", "Creature — Human", "When this creature enters, destroy target creature an opponent controls.", "1/1")
    private val novice = Cards.invent("Quarry Novice", "{0}", "Creature — Human", "When this creature enters, you may pay {2}. If you do, draw a card.", "1/1")
    private val mirror = Cards.invent("Quarry Mirror", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")
    private val glass = Cards.invent("Quarry Glass", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")
    private val barrens = Cards.invent("Quarry Barrens", null, "Land", "{T}: Add {C}.")
    private val trinket = Cards.invent("Quarry Trinket", "{G}", "Artifact")
    private val unwinding = Cards.invent("Quarry Unwinding", "{0}", "Sorcery", "Remove a counter from target permanent.")
    private val scouring = Cards.invent("Quarry Scouring", "{0}", "Sorcery", "Remove all counters from target creature.")
    private val pairing = Cards.invent("Quarry Pairing", "{0}", "Sorcery", "Target creature you control fights another target creature.")
    private val verdict = Cards.invent("Quarry Verdict", "{0}", "Sorcery", "Choose one —\n• Target creature you control fights another target creature.\n• You gain 2 life.")
    private val gambit = Cards.invent("Quarry Gambit", "{0}", "Sorcery", "You control target opponent during their next turn.")

    private fun Scenario.askEvery(player: ScenarioPlayer, on: Boolean = true) = change(assertNotNull(Host.askEveryChoice(state, player.id, on)))

    private fun Scenario.resolveAll() {
        var guard = 40
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    // CR 601.2b, 602.2b: the only creature there is to sacrifice for a cost
    @Test
    fun theOnlyObjectForACostIsAsked() = scenario {
        alice.battlefield(altar, bear)
        askEvery(alice)
        alice.activates(altar)
        assertEquals(listOf(card(bear)), decision<Decision.ChooseObjects>().options)
        assertFailsWith<IllegalArgumentException>("the only answer there is") { answer(Answer.Objects(emptyList())) }
        alice.chooses(bear)
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.graveyard has bear
        }
    }

    // P5: as it is without the setting, and again once it is turned off
    @Test
    fun byDefaultTheOnlyAnswerIsTaken() = scenario {
        alice.battlefield(altar, bear)
        askEvery(bob)
        askEvery(alice)
        askEvery(alice, on = false)
        alice.activates(altar)
        assertNull(pending, "Bob's setting is about Bob's choices")
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    // CR 608.2d, 609.3: a choice made as something resolves, and nothing asked with nothing to choose
    @Test
    fun theOnlyObjectOnResolutionIsAskedAndNoneIsnt() = scenario {
        alice.battlefield(ox)
        alice.hand(tithe, tithe)
        askEvery(alice)
        alice.casts(tithe)
        resolveAll()
        assertEquals(listOf(card(ox)), decision<Decision.ChooseObjects>().options)
        alice.chooses(ox)
        resolveAll()
        expect { alice.life shouldBe 25 }
        alice.casts(tithe)
        resolveAll()
        assertNull(pending, "no creature to sacrifice: nothing to choose")
        expect { alice.life shouldBe 25 }
    }

    // CR 603.3d: a triggered ability's only legal target
    @Test
    fun theOnlyTargetOfATriggerIsAsked() = scenario {
        alice.hand(slayer)
        bob.battlefield(bear)
        askEvery(alice)
        alice.casts(slayer)
        resolveAll()
        assertEquals(listOf(target(bear)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(bear))))
        resolveAll()
        expect { bob.graveyard has bear }
    }

    /** "When this creature enters, for each opponent, gain control of target creature that player controls until end of turn. …": one each, not "up to one"
     * (written in the model: the parser reads the wording with "up to one"). */
    private val herald: String by lazy {
        val base = Cards.definition(Cards.invent("Quarry Usher", "{0}", "Creature — Human", "When this creature enters, for each opponent, gain control of " +
            "up to one target creature that player controls until end of turn. Untap those creatures. They gain haste until end of turn.", "1/1"))
        Cards.define("Quarry Herald", base.copy(faces = base.faces.map { face -> face.copy(name = "Quarry Herald", abilities = face.abilities.map { a ->
            val t = a as Ability.Triggered
            t.copy(instructions = t.instructions.copy(targets = t.instructions.targets.map { it.copy(min = Value.Fixed(1)) }))
        }) }))
    }

    // CR 601.2c, 603.3d: a target for each opponent (3 players): each opponent's only creature is asked for
    @Test
    fun theOnlyTargetForEachOpponentIsAsked() = scenario(players = 3) {
        alice.hand(herald)
        bob.battlefield(bear)
        carol.battlefield(ox)
        askEvery(alice)
        alice.casts(herald)
        resolveAll()
        assertEquals(listOf(target(bear)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(bear))))
        assertEquals(listOf(target(ox)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(ox))))
        resolveAll()
        expect {
            bear.controller shouldBe alice.id
            ox.controller shouldBe alice.id
        }
    }

    // CR 118.3, 118.12: a cost they can't pay is theirs to decline
    @Test
    fun aCostThatCantBePaidIsAskedWithOnlyNo() = scenario {
        alice.hand(novice)
        alice.library("Forest")
        askEvery(alice)
        alice.casts(novice)
        resolveAll()
        assertEquals(false, decision<Decision.May>().payable)
        assertFailsWith<IllegalArgumentException> { answer(Answer.YesNo(true)) }
        answer(Answer.YesNo(false))
        resolveAll()
        expect { alice.library has "Forest" }
    }

    // CR 118.3, 601.2h, 608.2d: two parts of a cost paid as something resolves: what the first may take is what leaves the second something, and that only answer is asked, for each
    @Test
    fun theOnlyObjectThatLeavesTheRestPayableIsAsked() {
        val levy = Cards.invent("Quarry Levy", "{0}", "Enchantment", "When this enchantment enters, you may sacrifice an artifact and a creature. If you do, draw a card.")
        scenario {
            alice.battlefield(golem, trinket)
            alice.hand(levy)
            alice.library("Plains")
            askEvery(alice)
            alice.casts(levy)
            resolveAll()
            answer(Answer.YesNo(true))
            assertEquals(listOf(card(trinket)), decision<Decision.ChooseObjects>().options, "the Golem is the only creature")
            alice.chooses(trinket)
            assertEquals(listOf(card(golem)), decision<Decision.ChooseObjects>().options)
            alice.chooses(golem)
            assertNull(pending)
            expect {
                alice.graveyard has trinket
                alice.graveyard has golem
                alice.hand has "Plains"
            }
        }
        // The Golem alone doesn't pay both parts: theirs to decline
        scenario {
            alice.battlefield(golem)
            alice.hand(levy)
            askEvery(alice)
            alice.casts(levy)
            resolveAll()
            assertEquals(false, decision<Decision.May>().payable)
            answer(Answer.YesNo(false))
            assertNull(pending)
            expect { alice.battlefield has golem }
        }
    }

    // CR 106.7, 605.3: the only colour a mana ability can make, tapped by hand; paying for something asks nothing new
    @Test
    fun theOnlyColourOfAManaAbilityIsAskedButNotInAPayment() = scenario {
        alice.battlefield(mirror, glass, "Forest")
        alice.hand(trinket)
        askEvery(alice)
        alice.casts(trinket, paying = listOf(mirror))
        assertNull(pending)
        resolveAll()
        alice.activates(glass)
        assertEquals(listOf<Color>(Color.Green), decision<Decision.ChooseColor>().among)
        answer(Answer.ColorChoice(Color.Green))
        assertEquals(listOf<Color?>(Color.Green), alice.pool.map { it.color })
    }

    // CR 106.1b, 106.7: the only type a mana ability can make, colorless, is asked like the only colour is; a payment asks nothing new
    @Test
    fun colorlessAsTheOnlyTypeOfAManaAbilityIsAskedButNotInAPayment() = scenario {
        alice.battlefield(mirror, glass, barrens)
        alice.hand(golem)
        askEvery(alice)
        alice.casts(golem, paying = listOf(barrens, mirror))
        assertNull(pending)
        resolveAll()
        alice.activates(glass)
        assertEquals(emptyList<Color>() to true, decision<Decision.ChooseColor>().let { it.among to it.colorless })
        answer(Answer.Colorless)
        assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
    }

    // CR 608.2d: "a counter" of no named kind is a choice, "all counters" isn't
    @Test
    fun theOnlyKindOfCounterIsAskedButNotForAllCounters() = scenario {
        bob.battlefield(bear, counters = listOf(plusOne to 3))
        alice.hand(unwinding, scouring)
        askEvery(alice)
        alice.casts(unwinding, target = bear)
        resolveAll()
        assertEquals(listOf("+1/+1"), decision<Decision.ChooseOption>().options)
        answer(Answer.Option("+1/+1"))
        resolveAll()
        expect { bear.counters(plusOne) shouldBe 2 }
        alice.casts(scouring, target = bear)
        resolveAll()
        assertNull(pending)
        expect { bear.counters(plusOne) shouldBe 0 }
    }

    /** Alice, asked every choice and with one creature, casts Splintered Envoy (cascade) and says yes to casting [spell] with it. */
    private fun Scenario.cascadesInto(spell: String) {
        alice.battlefield("Forest", "Island", "Forest", golem)
        alice.hand("Splintered Envoy")
        alice.library(spell, "Forest", "Forest")
        askEvery(alice)
        alice.casts("Splintered Envoy")
        allPass()
        answer(Answer.YesNo(true))
    }

    // CR 601.2c, 608.2g, 702.85a: a spell an effect casts whose only first target leaves none for its second can't be cast: nothing is asked for it
    @Test
    fun anOnlyAnswerThatLeadsNowhereIsntAskedFor() = scenario {
        cascadesInto(pairing)
        assertNull(pending, "one creature can't fight another")
        resolveAll()
        expect {
            alice.library has pairing
            alice.battlefield has golem
            alice.battlefield has "Splintered Envoy"
        }
    }

    // CR 601.2b, 601.2c, 700.2a: a mode whose only answers lead there is refused, so no question is left open that nobody could answer; the other mode is cast
    @Test
    fun aModeWhoseOnlyAnswersLeadNowhereIsRefused() = scenario {
        cascadesInto(verdict)
        decision<Decision.Modes>()
        assertFailsWith<IllegalArgumentException> { answer(Answer.Modes(listOf(0))) }
        answer(Answer.Modes(listOf(1)))
        resolveAll()
        assertNull(pending)
        expect {
            alice.life shouldBe 22
            alice.graveyard has verdict
            alice.battlefield has golem
        }
    }

    private val toll = Cards.invent("Quarry Toll", "{0}", "Sorcery", "As an additional cost to cast this spell, sacrifice a creature or pay {3}.\nYou gain 2 life.")

    // CR 118.3, 601.2h, 608.2g: of "A or B" only what can be paid is offered, and what there turns out to be no mana for is refused: neither loses the spell
    @Test
    fun ofACostOfOneOfTwoOnlyWhatCanBePaidIsOffered() {
        scenario {
            cascadesInto(toll)
            val ways = decision<Decision.ChooseOption>().options
            assertEquals(2, ways.size, "a creature to sacrifice, and mana that is only looked at as it is paid: $ways")
            assertFailsWith<IllegalArgumentException>("no mana left") { answer(Answer.Option(ways.single { "{3}" in it })) }
            answer(Answer.Option(ways.single { "{3}" !in it }))
            alice.chooses(golem)
            resolveAll()
            expect {
                alice.life shouldBe 22
                alice.graveyard has golem
            }
        }
        scenario {
            alice.battlefield("Forest", "Island", "Forest", "Forest", "Forest", "Forest")
            alice.hand("Splintered Envoy")
            alice.library(toll, "Forest", "Forest")
            askEvery(alice)
            alice.casts("Splintered Envoy")
            allPass()
            answer(Answer.YesNo(true))
            val way = decision<Decision.ChooseOption>().options.single()
            assertTrue("{3}" in way, way)
            assertFailsWith<IllegalArgumentException> { answer(Answer.Option("Sacrifice a creature")) }
            answer(Answer.Option(way))
            decision<Decision.ManaPayment>()
        }
    }

    // CR 118.3, 601.2h, 602.2b: counters "from among creatures" as a cost: which creatures they come from is asked, and which of several each comes from. Of a single one chosen nothing is left to
    // say, the counters being of one kind
    @Test
    fun whichOfSeveralEachCounterComesFromIsAsked() = scenario {
        val siphon = Cards.invent("Quarry Siphon", "{0}", "Artifact", "Remove two +1/+1 counters from among creatures you control: You gain 1 life.")
        alice.battlefield(siphon)
        alice.battlefield(bear, counters = listOf(plusOne to 3))
        alice.battlefield(golem, counters = listOf(plusOne to 1))
        askEvery(alice)
        alice.activates(siphon)
        assertEquals(setOf(card(bear), card(golem)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(bear)
        assertNull(pending, "both from the Bear")
        resolveAll()
        expect { bear.counters(plusOne) shouldBe 1 }
        alice.activates(siphon)
        alice.chooses(bear, golem)
        repeat(2) { said ->
            val left = decision<Decision.ChooseOption>().options
            assertEquals(2 - said, left.size, "$left")
            answer(Answer.Option(left.first()))
        }
        assertNull(pending)
        resolveAll()
        expect {
            bear.counters(plusOne) shouldBe 0
            golem.counters(plusOne) shouldBe 0
            alice.life shouldBe 22
        }
    }

    // CR 118.3, 118.12, 608.2d: the same as a spell resolves
    @Test
    fun whichOfSeveralEachCounterComesFromIsAskedAsASpellResolves() {
        val draining = Cards.invent("Quarry Draining", "{0}", "Sorcery", "You may remove two +1/+1 counters from among creatures you control. If you do, you gain 1 life.")
        for (both in listOf(false, true)) scenario {
            alice.battlefield(bear, counters = listOf(plusOne to 2))
            alice.battlefield(golem, counters = listOf(plusOne to 1))
            alice.hand(draining)
            askEvery(alice)
            alice.casts(draining)
            resolveAll()
            answer(Answer.YesNo(true))
            assertEquals(setOf(card(bear), card(golem)), decision<Decision.ChooseObjects>().options.toSet())
            if (both) alice.chooses(bear, golem) else alice.chooses(bear)
            var asked = 0
            while (pending is Decision.ChooseOption) { asked++; answer(Answer.Option(decision<Decision.ChooseOption>().options.first { "Bear" in it })) }
            assertEquals(if (both) 2 else 0, asked, "of the Bear alone nothing is left to say")
            assertNull(pending)
            expect {
                bear.counters(plusOne) shouldBe 0
                golem.counters(plusOne) shouldBe 1
                alice.life shouldBe 21
            }
        }
    }

    // CR 118.3, 602.2b: of a cost a loyalty counter can pay every way is told, those that can't be paid now as such; and the only planeswalker to give it is asked for too
    @Test
    fun aCostALoyaltyCounterCanPayTellsWhatCantBePaid() = scenario {
        val castellan = Cards.invent("Quarry Castellan", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "3")
        val galley = Cards.invent("Quarry Galley", "{2}", "Artifact — Vehicle",
            "Crew 3\nYou may remove a loyalty counter from a planeswalker you control rather than pay Quarry Galley's crew cost.", "4/4")
        alice.battlefield(galley, golem)
        alice.battlefield(castellan, counters = listOf(CounterKind.Loyalty to 3))
        askEvery(alice)
        alice.activates(galley)
        val ways = decision<Decision.ChooseOption>()
        assertEquals(2, ways.options.size, "${ways.options}")
        val counter = (ways.options - ways.unpayable.toSet()).single()
        assertTrue("loyalty" in counter, counter)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Option(ways.unpayable.single())) }
        answer(Answer.Option(counter))
        assertEquals(listOf(card(castellan)), decision<Decision.ChooseObjects>().options)
        alice.chooses(castellan)
        assertNull(pending)
        expect { castellan.counters(CounterKind.Loyalty) shouldBe 2 }
    }

    // CR 122.5, 608.2d: "one or more counters" of the only one there is
    @Test
    fun theOnlyNumberOfCountersToMoveIsAsked() = scenario {
        val ferrier = Cards.invent("Quarry Ferrier", "{0}", "Creature — Human",
            "{0}: Move one or more counters from Quarry Ferrier onto another target permanent you control. If you do, draw a card.", "1/1")
        alice.battlefield(ferrier, counters = listOf(plusOne to 1))
        alice.battlefield(bear)
        alice.library("Forest", "Forest")
        askEvery(alice)
        alice.activates(ferrier, target = bear)
        resolveAll()
        assertEquals(1, decision<Decision.ChooseNumber>().min)
        assertEquals(1, decision<Decision.ChooseNumber>().max)
        answer(Answer.Number(1))
        resolveAll()
        expect { bear.counters(plusOne) shouldBe 1 }
    }

    // CR 608.2d, 709.5f: the only door still locked
    @Test
    fun theOnlyLockedDoorIsAsked() = scenario {
        val key = Cards.invent("Quarry Key", "{0}", "Sorcery", "Unlock a locked door of up to one target Room you control.")
        val rooms = Cards.inventFaces("Split",
            face("Quarry Foyer", "{1}{W}", "Enchantment — Room", "Creatures you control have vigilance.", null, null, null),
            face("Quarry Cellar", "{2}{W}", "Enchantment — Room", "Creatures you control have lifelink.", null, null, null))
        alice.battlefield(rooms)
        alice.hand(key, key)
        askEvery(alice)
        repeat(2) { opened ->
            alice.casts(key, target = "Quarry Foyer")
            resolveAll()
            val doors = decision<Decision.ChooseOption>().options
            assertEquals(2 - opened, doors.size, "$doors")
            answer(Answer.Option(doors.first()))
            resolveAll()
        }
        assertNull(pending)
    }

    // CR 608.2d, 709.3: of a split card an effect casts, the only half with something to target
    @Test
    fun theOnlyHalfThatCanBeCastIsAsked() = scenario {
        val halves = Cards.inventFaces("Split",
            face("Quarry Rubble", "{0}", "Sorcery", "Destroy target artifact.", null, null, null),
            face("Quarry Silence", "{0}", "Sorcery", "Destroy target enchantment.", null, null, null))
        alice.battlefield("Forest", "Island", "Forest")
        alice.hand("Splintered Envoy")
        alice.library(halves, "Forest")
        bob.battlefield(Cards.invent("Quarry Relic", "{0}", "Artifact"))
        alice.casts("Splintered Envoy")
        askEvery(alice)
        allPass()
        answer(Answer.YesNo(true))
        assertEquals(listOf("Quarry Rubble"), decision<Decision.ChooseOption>().options)
        answer(Answer.Option("Quarry Rubble"))
        answer(Answer.Targets(decision<Decision.Targets>().options))
        expect { stack.names shouldBe listOf("Splintered Envoy", halves) }
    }

    // CR 106.1, 608.2d: a colour said once isn't asked again, neither "any one color" nor "the chosen color"
    @Test
    fun aColourSaidBeforeIsntAskedAgain() = scenario {
        val waygate = Cards.invent("Quarry Waygate", "{0}", "Sorcery", "Add two mana of any one color and two mana of any other color.")
        val prism = Cards.invent("Quarry Prism", "{0}", "Artifact", "As this artifact enters, choose a color.\n{T}: Add one mana of the chosen color.")
        alice.hand(waygate, prism)
        askEvery(alice)
        alice.casts(prism)
        resolveAll()
        answer(Answer.ColorChoice(Color.Red))
        resolveAll()
        alice.casts(waygate)
        resolveAll()
        answer(Answer.ColorChoice(Color.Green))
        assertEquals(4, decision<Decision.ChooseColor>().among.size)
        answer(Answer.ColorChoice(Color.Blue))
        assertNull(pending)
        alice.activates(prism)
        assertNull(pending)
        assertEquals(mapOf<Color?, Int>(Color.Green to 2, Color.Blue to 2, Color.Red to 1), alice.pool.groupingBy { it.color }.eachCount())
    }

    // CR 601.2c, 603.3d: a target "of an opponent's choice" is that opponent's choice, so it is their setting that counts
    @Test
    fun theOnlyTargetOfAnOpponentsChoiceIsTheirsToSay() = listOf(true, false).forEach { his ->
        scenario {
            val warden = Cards.invent("Quarry Warden", "{0}", "Creature — Human",
                "When this creature enters, return target creature card of an opponent's choice from your graveyard to your hand.", "1/1")
            alice.hand(warden)
            alice.graveyard(bear)
            askEvery(if (his) bob else alice)
            alice.casts(warden)
            resolve()
            if (his) {
                assertEquals(bob.id, decision<Decision.Targets>().player)
                answer(Answer.Targets(decision<Decision.Targets>().options))
            } else assertNull(pending, "the only card, and Bob is asked no more than ever")
            resolveAll()
            expect { alice.hand has bear }
        }
    }

    // CR 724.5: while Alice controls Bob, his choices are hers, so her setting counts and not his
    @Test
    fun whileAPlayerIsControlledTheDecidersSettingCounts() = listOf(true, false).forEach { hers ->
        scenario {
            alice.hand(gambit)
            bob.battlefield(altar, bear)
            players.forEach { it.library("Island", "Island", "Island") }
            alice.casts(gambit, target = "bob")
            allPass()
            advanceTo(TurnStep.PrecombatMain, turn = 2)
            askEvery(if (hers) alice else bob)
            bob.activates(altar)
            if (hers) assertEquals(bob.id, decision<Decision.ChooseObjects>().player) else assertNull(pending)
        }
    }

    // D29: a waiting step is redone from its start with the answers so far and has to ask the same, so nothing changes while a decision is open; and how a
    // player is asked is no part of the position (CR 733.2a's loops)
    @Test
    fun theSettingIsKeptInTheGameAndChangesOnlyBetweenDecisions() = scenario {
        alice.battlefield(altar, bear)
        assertNull(Host.askEveryChoice(state, alice.id, on = false), "it is so already")
        val before = state.deepCopy()
        askEvery(alice)
        assertEquals(setOf(alice.id), state.askedEveryChoice)
        assertEquals(Host.loopKey(before), Host.loopKey(state))
        players.forEach { assertEquals(Host.loopKey(before, it.id), Host.loopKey(state, it.id)) }
        assertTrue(Host.samePosition(before, state))
        assertNull(Host.askEveryChoice(state, alice.id, on = true), "it is so already")
        val json = Json.encodeToString(GameState.serializer(), state)
        assertEquals(state, Json.decodeFromString(GameState.serializer(), json))
        alice.activates(altar)
        decision<Decision.ChooseObjects>()
        assertNull(Host.askEveryChoice(state, alice.id, on = false), "a decision is open")
        alice.chooses(bear)
        askEvery(alice, on = false)
        assertEquals(emptySet(), state.askedEveryChoice)
    }
}
