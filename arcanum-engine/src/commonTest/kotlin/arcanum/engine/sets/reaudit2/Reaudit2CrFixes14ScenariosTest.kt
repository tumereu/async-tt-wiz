package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dsk.targetsIfAsked
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.option
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.state.TargetRef
import arcanum.engine.state.mergedAbove
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 14 (push 2026-12-22): entwine (CR 702.42), modular and sunburst on copies (CR 702.43, 702.44),
 * escape (CR 702.138), mutate (CR 702.140) and encore (CR 702.141), played; each scenario fails before its fix unless its comment says otherwise.
 * The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes14ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val charge: CounterKind = CounterKind.Named("charge")
    private val ox = Cards.invent("Meadow Ox C14", "{1}{W}", "Creature — Ox", "", "2/4")

    private fun Scenario.castsOf(name: String, player: ScenarioPlayer = alice): List<Input.Cast> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }

    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    private fun Scenario.tokens(name: String? = null) = state.battlefield.map { state.objOrThrow(it) }
        .filter { it.isToken && (name == null || view()[it.id]!!.characteristics!!.name == name) }

    // ---- 1. Entwine: the printed number of modes, or all of them for its cost (CR 702.42a)

    private val ruse = Cards.invent("Gravebinder's Ploy C14", "{1}{W}{B}", "Instant", """
        Choose two —
        • Each opponent sacrifices a creature of their choice.
        • Exile all opponents' graveyards.
        • Create a 1/1 white and black Spirit creature token with flying.
        • You gain 4 life.
        Entwine {3} (Choose all if you pay the entwine cost.)
    """.trimIndent())
    private val verse = Cards.invent("Threefold Verse C14", "{W}", "Instant", """
        Choose one —
        • You gain 1 life.
        • You gain 2 life.
        • You gain 4 life.
        Entwine {2}
    """.trimIndent())

    // CR 702.42a, 601.2f: the number the card says costs nothing more
    @Test
    fun thePrintedNumberOfModesCostsNoEntwine() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Swamp")
        alice.hand(ruse)
        alice.casts(ruse, modes = listOf(2, 3))
        playOut()
        expect {
            alice.life shouldBe 24
            alice.battlefield has "Spirit Token"
        }
    }

    // CR 702.42a: "all modes of this spell instead of just the number specified": no number between them
    @Test
    fun noNumberOfModesBetweenThePrintedAndAll() = scenario(players = 3) {
        lands(alice, "Plains", 3)
        lands(alice, "Swamp", 3)
        alice.hand(ruse)
        alice.casts(ruse)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Modes(listOf(0, 1, 2))) }
        val offered = Engine.options(state, alice.id).filterIsInstance<Input.Answer>().mapNotNull { (it.answer as? Answer.Modes)?.chosen?.size }.toSet()
        assertEquals(setOf(2, 4), offered)
    }

    // CR 702.42a: all four for {3} more (already worked)
    @Test
    fun allModesCostTheEntwineCost() = scenario(players = 3) {
        lands(alice, "Plains", 3)
        lands(alice, "Swamp", 3)
        alice.hand(ruse)
        alice.casts(ruse, modes = listOf(0, 1, 2, 3))
        expect { (0 until 3).all { card("Plains", it).tapped && card("Swamp", it).tapped } shouldBe true }
        playOut()
        expect { alice.life shouldBe 24 }
    }

    // CR 702.42a: of three modes with "choose one", one or all three
    @Test
    fun chooseOneOfThreeWithEntwine() = scenario {
        lands(alice, "Plains", 3)
        alice.hand(verse)
        alice.casts(verse)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Modes(listOf(0, 1))) }
        alice.answers(Answer.Modes(listOf(0, 1, 2)))
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        playOut()
        expect { alice.life shouldBe 27 }
    }

    // ---- 2, 3. Modular on a copy, and on a creature that will have no abilities (CR 702.43a, 614.12, 707.5)

    private val pup = Cards.invent("Rustbolt Pup C14", "{2}", "Artifact Creature — Dog",
        "Modular 2 (This creature enters with two +1/+1 counters on it. When it dies, you may put its +1/+1 counters on target artifact creature.)", "0/0")
    private val pool = Cards.invent("Mirrorpool Ooze C14", "{3}{U}", "Creature — Ooze", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val echo = Cards.invent("Mirrorpool Echo C14", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature you control.")
    private val hush = Cards.invent("Muffling Shroud C14", "{1}{U}", "Enchantment", "Creatures lose all abilities.")

    // CR 702.43a, 707.5, already worked (CR fixes 03)
    @Test
    fun aCopyOfAModularCreatureEntersWithItsCounters() = scenario {
        alice.battlefield(pup, counters = listOf(p1p1 to 2))
        alice.hand(pool, echo)
        alice.castsWithoutCosts(pool)
        resolve()
        alice.chooses(pup)
        alice.castsWithoutCosts(echo, target = pup)
        resolveAll()
        val pups = state.battlefield.map { view()[it]!! }.filter { it.characteristics!!.name == pup }
        assertEquals(listOf(2, 2, 2), pups.map { it.characteristics!!.power })
    }

    // CR 614.12, 702.43a, 704.5f, already worked (lane 1 CR fixes 10): it won't have modular there, so it enters as a 0/0
    @Test
    fun modularDoesNothingUnderAnAbilityRemovingEffect() = scenario {
        bob.battlefield(hush)
        alice.hand(pup)
        alice.castsWithoutCosts(pup)
        resolveAll()
        expect { alice.graveyard has pup }
    }

    // ---- 4. Sunburst on a copy (CR 702.44a, b, 707.5, 613.1)

    private val coil = Cards.invent("Prism Coil C14", "{3}", "Artifact",
        "Sunburst (This artifact enters with a charge counter on it for each color of mana spent to cast it.)")
    private val golem = Cards.invent("Prism Golem C14", "{4}", "Artifact Creature — Golem",
        "Sunburst (This creature enters with a +1/+1 counter on it for each color of mana spent to cast it.)", "1/1")
    private val alloy = Cards.invent("Mimic Alloy C14", "{3}{U}", "Artifact Creature — Shapeshifter",
        "You may have this creature enter as a copy of an artifact on the battlefield.", "0/0")
    private val kicker = Cards.invent("Kindled Newt C14", "{1}{G}", "Creature — Salamander", "Kicker {2}\nIf this creature was kicked, it enters with two +1/+1 counters on it.", "1/1")
    private val twin = Cards.invent("Twin Echo C14", "{G}{U}", "Instant", "Copy target creature spell you control.")
    private val rekindle = Cards.invent("Twin Echo Anew C14", "{G}{U}", "Instant", "Copy target creature spell. You may choose new targets for the copy.")

    private fun Scenario.alloyCopies(name: String) {
        alice.battlefield("Island", "Mountain", "Forest", "Island", name)
        alice.hand(alloy)
        alice.casts(alloy, paying = listOf("Island", "Mountain", "Forest", "Island"))
        allPass()
        alice.chooses(name)
        resolveAll()
    }

    // CR 702.44a, 613.1a, d: the copy enters as a noncreature artifact: a charge counter for each of the three colours spent ({U}{R}{G}{U})
    @Test
    fun aCopyOfASunburstArtifactEntersWithChargeCounters() = scenario {
        alloyCopies(coil)
        val copy = state.battlefield.map { state.objOrThrow(it) }.single { nameOf(it) == alloy }
        assertEquals(coil, view()[copy.id]!!.characteristics!!.name)
        assertEquals(3 to 0, copy.counters(charge) to copy.counters(p1p1))
    }

    // CR 702.44a: and as a copy of a creature with it, +1/+1 counters
    @Test
    fun aCopyOfASunburstCreatureEntersWithPowerCounters() = scenario {
        alloyCopies(golem)
        val copy = state.battlefield.map { state.objOrThrow(it) }.single { nameOf(it) == alloy }
        assertEquals(0 to 3, copy.counters(charge) to copy.counters(p1p1))
        assertEquals(4, view()[copy.id]!!.characteristics!!.power)
    }

    // CR 702.44b: a token wasn't cast: no counters (already worked)
    @Test
    fun aTokenCopyOfASunburstCreatureHasNoCounters() = scenario {
        alice.battlefield(golem)
        alice.hand(echo)
        alice.castsWithoutCosts(echo, target = golem)
        resolveAll()
        assertEquals(0, tokens(golem).single().let { it.counters(charge) + it.counters(p1p1) })
    }

    // CR 707.10, 608.3f, 702.33d: the copy of a kicked spell was kicked too, so the token enters with the counters; a copy of the permanent wasn't
    @Test
    fun aCopyOfAKickedSpellEntersWithItsCounters() = scenario {
        alice.hand(kicker, twin, echo)
        alice.castsWithoutCosts(kicker, kicked = 1)
        alice.castsWithoutCosts(twin, target = kicker)
        resolveAll()
        assertEquals(2, tokens(kicker).single().counters(p1p1))
        alice.castsWithoutCosts(echo, target = kicker)
        resolveAll()
        assertEquals(listOf(0, 2), tokens(kicker).map { it.counters(p1p1) }.sorted())
    }

    // ---- 5. Escape granted by another object (CR 702.138b, c)

    private val breach = Cards.invent("Crypt Breach C14", "{1}{R}", "Enchantment",
        "Each nonland card in your graveyard has escape. The escape cost is equal to the card's mana cost plus exile three other cards from your graveyard.")
    private val kroll = Cards.invent("Titanborn Kroll C14", "{1}{B}{R}", "Legendary Creature — Elder Giant", """
        When Titanborn Kroll C14 enters, sacrifice it unless it escaped.
        Whenever Titanborn Kroll C14 enters or attacks, each opponent discards a card.
        Escape—{B}{B}{R}{R}, Exile five other cards from your graveyard.
    """.trimIndent(), "6/6")
    private val hound = Cards.invent("Barrow Hound C14", "{B}", "Creature — Dog", """
        This creature escapes with two +1/+1 counters on it.
        Escape—{4}{B}, Exile four other cards from your graveyard.
    """.trimIndent(), "1/1")

    // CR 702.138b: cast from a graveyard with an escape ability, whatever gave it: it escaped (3 players)
    @Test
    fun aCreatureCastWithGrantedEscapeEscaped() = scenario(players = 3) {
        alice.battlefield(breach, "Swamp", "Mountain", "Mountain")
        alice.graveyard(kroll, "Plains", "Plains", "Plains")
        alice.casts(kroll, way = castsOf(kroll).single().way, choosing = listOf("Plains", "Plains", "Plains"))
        playOut()
        expect {
            alice.battlefield has kroll
            alice.exile.size shouldBe 3
        }
    }

    // CR 702.138c: and "escapes with" applies
    @Test
    fun grantedEscapeEscapesWithCounters() = scenario {
        alice.battlefield(breach, "Swamp")
        alice.graveyard(hound, "Plains", "Plains", "Plains")
        alice.casts(hound, way = castsOf(hound).single().way, choosing = listOf("Plains", "Plains", "Plains"))
        playOut()
        expect { hound.counters(p1p1) shouldBe 2 }
    }

    // CR 601.2a, 702.138c: with the game saved and loaded halfway through casting it, it still escapes
    @Test
    fun aGrantedEscapeHalfwayThroughCastingIsSaved() = scenario {
        alice.battlefield(breach, "Swamp")
        alice.graveyard(hound, "Plains", "Plains", "Plains", "Island")
        alice.casts(hound, way = castsOf(hound).single().way)
        assertTrue(pending != null, "asked which cards to exile")
        val json = kotlinx.serialization.json.Json
        val serializer = arcanum.engine.state.GameState.serializer()
        assertEquals(state, json.decodeFromString(serializer, json.encodeToString(serializer, state)))
    }

    // CR 702.138b, 707.10: a copy of an escaped spell wasn't cast, so it didn't escape
    @Test
    fun aCopyOfAnEscapedSpellDidntEscape() = scenario {
        alice.battlefield(breach, "Swamp")
        alice.graveyard(hound, "Plains", "Plains", "Plains")
        alice.hand(twin)
        alice.casts(hound, way = castsOf(hound).single().way, choosing = listOf("Plains", "Plains", "Plains"))
        alice.castsWithoutCosts(twin, target = hound)
        playOut()
        assertEquals(0, tokens(hound).single().counters(p1p1))
        expect { state.battlefield.map { state.objOrThrow(it) }.single { nameOf(it) == hound && !it.isToken }.counters(p1p1) shouldBe 2 }
    }

    // ---- 6. No second alternative cost (CR 118.9a, 702.138a, 702.170d)

    private val fury = Cards.invent("Cinderheart Fury C14", "{3}{R}{R}", "Creature — Elemental", "Double strike\nEvoke—Exile a red card from your hand.", "3/3")

    // already worked (CR fixes 02): only the escape cost casts it from the graveyard
    @Test
    fun escapeGoesWithNoEvokeCost() = scenario {
        alice.battlefield(breach)
        lands(alice, "Mountain", 5)
        alice.graveyard(fury, "Plains", "Plains", "Plains")
        alice.hand("Storm Spark")
        assertEquals(listOf(null), castsOf(fury).map { it.way.alternative })
        val evoke = alternativeOf(fury, Keyword.Evoke.Kind)
        assertFailsWith<IllegalArgumentException> { perform(Input.Cast(alice.id, card(fury), evoke)) }
        assertFailsWith<IllegalArgumentException> {
            perform(Input.Cast(alice.id, card(fury), CastWay(alternative = evoke.alternative, permission = castsOf(fury).single().way.permission)))
        }
    }

    // ---- 7. What a mutating spell was given is the mutated permanent's (CR 702.140f)

    private val corral = Cards.invent("Emberhoof Corral C14", null, "Land", "{T}: Add {R}. If that mana is spent on a creature spell, it gains haste until end of turn.")
    private val grazer = Cards.invent("Scaleback Grazer C14", "{1}{R}", "Creature — Dinosaur", "", "2/2")
    private val mauler = Cards.invent("Thunderhide Mauler C14", "{4}{R}{R}", "Creature — Dinosaur Beast", "Trample\nMutate {2}{R}{R}", "6/6")
    private val herald = Cards.invent("Herd Herald C14", "{G}", "Enchantment", "Whenever you cast a creature spell, that creature gains vigilance until end of turn.")

    private fun Scenario.mutates(name: String, onto: String, paying: List<String>? = null) {
        alice.casts(name, way = alternativeOf(name, Keyword.Mutate.Kind), target = onto, paying = paying)
    }

    // CR 702.140f, 106.6a: haste given by the mana spent reaches the merged creature, whichever is on top; the Grazer came this turn (CR 302.6)
    @Test
    fun manasHasteReachesTheMutatedCreature() {
        for (place in listOf(Mutate.ON_TOP, Mutate.UNDER)) scenario {
            alice.battlefield(corral, "Mountain", "Mountain", "Mountain")
            alice.hand(grazer, mauler)
            alice.castsWithoutCosts(grazer)
            resolveAll()
            mutates(mauler, grazer, listOf(corral, "Mountain", "Mountain", "Mountain"))
            allPass()
            option(place)
            resolveAll()
            val merged = card(grazer, zone = Zone.Battlefield)
            assertTrue(view()[merged]!!.characteristics!!.hasKeyword(Keyword.Haste), place)
            advanceTo(arcanum.api.TurnStep.DeclareAttackers)
            alice.attacks(if (place == Mutate.ON_TOP) mauler else grazer)
            assertEquals(listOf(merged), state.combat!!.attackers.map { it.id })
        }
    }

    // CR 702.140f: and what a cast trigger gave it; another creature merged with nothing keeps nothing of it
    @Test
    fun aCastTriggersGiftReachesTheMutatedCreature() = scenario(players = 3) {
        alice.battlefield(herald, grazer, ox, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(mauler)
        mutates(mauler, grazer)
        allPass()
        expect { mauler hasKeyword Keyword.Vigilance }
        allPass()
        option(Mutate.ON_TOP)
        expect {
            mauler hasKeyword Keyword.Vigilance
            ox lacksKeyword Keyword.Vigilance
        }
        advanceTo(arcanum.api.TurnStep.Upkeep, turn = 2)
        expect { mauler lacksKeyword Keyword.Vigilance }
    }

    // ---- 8. Encore's tokens are created at once (CR 702.141a, 608.2f, 603.6a)

    private val banner = Cards.invent("Rallying Banner C14", "{1}{W}", "Enchantment", "Whenever one or more creatures you control enter, draw a card.")
    private val marauder = Cards.invent("Raidclaw Marauder C14", "{3}{R}", "Creature — Goblin Pirate", "Whenever another creature enters, you gain 1 life.\nEncore {4}{R}", "3/3")

    @Test
    fun encoresTokensEnterTogether() = scenario(players = 3) {
        alice.battlefield(banner)
        lands(alice, "Mountain", 5)
        alice.graveyard(marauder)
        alice.library("Island", "Forest", "Plains")
        alice.activates(marauder)
        resolveAll()
        assertEquals(2, tokens(marauder).size)
        expect {
            alice.hand.size shouldBe 1
            alice.life shouldBe 22
        }
        // each still attacks its own opponent if able
        val attackers = tokens(marauder).map { it.id }
        advanceTo(arcanum.api.TurnStep.DeclareAttackers)
        val at = { a: Int, b: Int -> Input.DeclareAttackers(alice.id, listOf(arcanum.engine.input.Attack(attackers[0], target(listOf(bob, carol)[a].id.value)),
            arcanum.engine.input.Attack(attackers[1], target(listOf(bob, carol)[b].id.value)))) }
        assertFailsWith<IllegalArgumentException> { perform(at(0, 0)) }
        assertFailsWith<IllegalArgumentException> { perform(at(1, 0)) }
        perform(at(0, 1))
        assertEquals(2, state.combat!!.attackers.size)
        advanceTo(arcanum.api.TurnStep.End)
        resolveAll()
        assertEquals(0, tokens(marauder).size)
    }

    private val corsair = Cards.invent("Manyfold Corsair C14", "{2}{R}", "Creature — Goblin Pirate", "Myriad", "2/2")

    // CR 702.116a, 608.2f: myriad's tokens too: with four players, for the two opponents not attacked, one event
    @Test
    fun myriadsTokensEnterTogether() = scenario(players = 4) {
        alice.battlefield(banner, corsair)
        alice.library("Island", "Forest", "Plains")
        advanceTo(arcanum.api.TurnStep.DeclareAttackers)
        alice.attacks(corsair, defender = "bob")
        playOut()
        assertEquals(2, tokens(corsair).size)
        assertEquals(3, state.combat!!.attackers.map { it.target }.distinct().size)
        expect { alice.hand.size shouldBe 1 }
    }

    // ---- 9. A copy of a mutating creature spell (CR 702.140b, c, 707.10, 731.2d)

    private val leviathan = Cards.invent("Glowfin Leviathan C14", "{5}{U}{U}", "Creature — Fish Leviathan", "Mutate {3}{U}\nWhenever this creature mutates, draw a card.", "7/7")
    private val turtle = Cards.invent("Driftwood Turtle C14", "{1}{U}", "Creature — Turtle", "Vigilance", "1/4")
    private val doom = Cards.invent("Swift Doom C14", "{B}", "Instant", "Destroy target creature.")

    private fun Scenario.leviathanOnTurtle() {
        alice.battlefield("Island", "Island", "Island", "Island", turtle, ox)
        alice.library("Forest", "Plains", "Swamp", "Mountain")
        mutates(leviathan, turtle)
    }

    // CR 702.140c, d: the copy merges with the Turtle, and it mutated; then the spell itself does, and both cards' triggers happen
    @Test
    fun aCopyOfAMutatingSpellMerges() = scenario {
        alice.hand(leviathan, twin)
        leviathanOnTurtle()
        alice.castsWithoutCosts(twin, target = leviathan)
        resolve()
        resolve()
        option(Mutate.ON_TOP)
        val merged = state.objOrThrow(card(turtle, zone = Zone.Battlefield))
        assertEquals(1, merged.mergedAbove.size)
        // CR 731.2d: the topmost component is a token
        assertTrue(merged.isToken)
        assertEquals(7, view()[merged.id]!!.characteristics!!.power)
        assertTrue(view()[merged.id]!!.characteristics!!.hasKeyword(Keyword.Vigilance))
        assertEquals(1, state.stack.count { state.stackItems[it]?.source == merged.id })
        resolve()
        expect { alice.hand.size shouldBe 1 }
        resolve()
        option(Mutate.UNDER)
        resolveAll()
        // two "whenever this creature mutates" by now
        expect { alice.hand.size shouldBe 3 }
        assertEquals(1, tokens().size)
    }

    // CR 731.2d, 731.3: under, the permanent is the Turtle card's; dying, the Turtle is put into the graveyard and the token ceases to exist
    @Test
    fun aMergedCopyUnderneathLeavesAsATokenThatCeases() = scenario {
        alice.hand(leviathan, twin)
        bob.hand(doom)
        leviathanOnTurtle()
        alice.castsWithoutCosts(twin, target = leviathan)
        resolve()
        resolve()
        option(Mutate.UNDER)
        assertFalse(state.objOrThrow(card(turtle, zone = Zone.Battlefield)).isToken)
        expect { turtle.power shouldBe 1 }
        resolve()
        bob.castsWithoutCosts(doom, target = turtle)
        resolve()
        expect { alice.graveyard has turtle }
        assertEquals(2, alice.graveyard.size) // the Turtle and Twin Echo
        resolveAll()
        // the spell itself lost its target too: a creature (CR 702.140b)
        expect { leviathan.power shouldBe 7 }
    }

    // CR 702.140b, 608.3f: with its target gone the copy resolves as a creature spell: a 7/7 token
    @Test
    fun aCopyWithoutItsTargetBecomesACreatureToken() = scenario {
        alice.hand(leviathan, twin)
        bob.hand(doom)
        leviathanOnTurtle()
        alice.castsWithoutCosts(twin, target = leviathan)
        resolve()
        bob.castsWithoutCosts(doom, target = turtle)
        resolveAll()
        assertEquals(listOf<Int?>(7), tokens(leviathan).map { view()[it.id]!!.characteristics!!.power })
        expect { alice.hand.size shouldBe 0 }
    }

    // CR 702.140a, 707.10: the copy is owned by who put it on the Stack: Carol's copy of Alice's spell has an illegal target (another owner's
    // creature), so it becomes a creature token of hers, unless she chooses a creature she owns (CR 707.10c)
    @Test
    fun anotherPlayersCopyNeedsACreatureTheyOwn() {
        for (own in listOf(false, true)) scenario(players = 3) {
            alice.hand(leviathan)
            carol.hand(rekindle)
            if (own) carol.battlefield(grazer)
            leviathanOnTurtle()
            carol.castsWithoutCosts(rekindle, target = leviathan)
            resolve()
            if (own) {
                assertEquals(carol.id, pending?.player)
                answer(Answer.YesNo(true))
                (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(target(grazer)))) }
            }
            resolve()
            if (own) {
                option(Mutate.ON_TOP)
                assertEquals(carol.id, view()[card(grazer)]!!.controller)
                assertEquals(leviathan, view()[card(grazer)]!!.characteristics!!.name)
            } else assertEquals(carol.id, view()[tokens(leviathan).single().id]!!.controller)
        }
    }

    // CR 707.10c, 702.140a: the copy's new target is another creature that player owns; it merges with that one
    @Test
    fun aCopyWithANewTargetMergesWithIt() = scenario {
        alice.hand(leviathan, rekindle)
        leviathanOnTurtle()
        alice.castsWithoutCosts(rekindle, target = leviathan)
        resolve()
        answer(Answer.YesNo(true))
        (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(target(ox)))) }
        resolve()
        option(Mutate.ON_TOP)
        resolve()
        assertEquals(leviathan, view()[card(ox)]!!.characteristics!!.name)
        assertEquals(turtle, view()[card(turtle)]!!.characteristics!!.name)
    }

    private val heist = Cards.invent("Coin of Thievery C14", "{U}{U}{R}", "Instant",
        "Choose target spell, then flip a coin. If you win the flip, gain control of that spell and you may choose new targets for it. If you lose the flip, counter that spell.")

    // CR 702.140c, f, 112.2: Bob gained control of the mutating spell: he chooses on top or under, and the control he gained refers to the mutated permanent
    @Test
    fun aStolenMutatingSpellMergesForItsNewController() = scenario(players = 3) {
        alice.hand(leviathan)
        bob.hand(heist)
        leviathanOnTurtle()
        bob.castsWithoutCosts(heist, target = leviathan)
        random(Answer.CoinFlip(true))
        playOut(may = false)
        assertEquals(bob.id, decision<Decision.ChooseOption>().player)
        option(Mutate.ON_TOP)
        val merged = view()[card(turtle, zone = Zone.Battlefield)]!!
        assertEquals(leviathan, merged.characteristics!!.name)
        assertEquals(bob.id, merged.controller)
    }

    // ---- Along the way: the target a keyword gives a spell can be changed too (CR 115.7a, 303.4a, 702.140a)

    private val twist = Cards.invent("Sudden Twist C14", "{1}{U}", "Instant", "Change the target of target spell or ability with a single target.")
    private val wings = Cards.invent("Borrowed Wings C14", "{U}", "Enchantment — Aura", "Enchant creature\nEnchanted creature has flying.")

    @Test
    fun aMutatingSpellsTargetIsChanged() = scenario(players = 3) {
        alice.hand(leviathan)
        bob.hand(twist)
        carol.battlefield(grazer)
        leviathanOnTurtle()
        bob.castsWithoutCosts(twist, target = leviathan)
        resolve()
        // the Ox is the only other creature its owner owns, not Carol's Grazer
        targetsIfAsked(ox)
        resolve()
        option(Mutate.ON_TOP)
        assertEquals(leviathan, view()[card(ox, zone = Zone.Battlefield)]!!.characteristics!!.name)
        assertEquals(turtle, view()[card(turtle)]!!.characteristics!!.name)
    }

    @Test
    fun anAuraSpellsTargetIsChanged() = scenario(players = 3) {
        alice.battlefield("Island", ox)
        alice.hand(wings)
        bob.hand(twist)
        carol.battlefield(grazer)
        alice.casts(wings, target = ox)
        bob.castsWithoutCosts(twist, target = wings)
        resolve()
        targetsIfAsked(grazer)
        resolveAll()
        expect {
            grazer hasKeyword Keyword.Flying
            ox lacksKeyword Keyword.Flying
        }
    }
}
