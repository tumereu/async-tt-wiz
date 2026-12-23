package arcanum.engine.sets.reaudit3

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.ObjectMark
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 3 batch 15 (push 2026-12-22): prototype (CR 702.160, 719), Sagas (CR 715) and preparation cards
 * (CR 723), played; each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit3CrFixes15ScenariosTest {
    private val hulk = Cards.invent("Clockwork Hulk C15", "{7}", "Artifact Creature — Construct", "Prototype {1}{B}{B} — 3/3", "6/6")
    private val surge = Cards.invent("Overclock Surge C15", "{2}{U}{R}", "Sorcery",
        "You may cast a spell with mana value 3 or less from your hand without paying its mana cost.")
    private val overload = Cards.invent("Grand Overclock C15", "{4}{U}{R}", "Sorcery",
        "You may cast a spell with mana value 7 or less from your hand without paying its mana cost.")

    private fun Scenario.castsOf(name: String, player: ScenarioPlayer = alice): List<CastWay> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }

    private fun Scenario.characteristicsOf(name: String) = view()[card(name)]!!.characteristics!!

    private fun Scenario.isPrototyped(name: String): Boolean = characteristicsOf(name).let { it.power == 3 && it.colors == listOf(Color.Black) && it.manaValue() == 3 }

    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    // ---- 1, 8. Prototype is no alternative cost (CR 702.160a, 719.3)

    // CR 719.3a, 601.3e, 702.160a: "a spell with mana value 3 or less": the {7} card may be cast prototyped for free, a black 3/3, and only so
    @Test
    fun aSpellCastForFreeMayBeCastPrototyped() = scenario(players = 3) {
        alice.hand(hulk, surge)
        alice.castsWithoutCosts(surge)
        playOut(hulk)
        assertTrue(isPrototyped(hulk))
        assertTrue(state.objOrThrow(card(hulk)).cast!!.withoutPayingManaCost)
        expect { alice.battlefield has hulk }
    }

    // CR 719.3: with both spells allowed, its caster chooses whether to cast it prototyped
    @Test
    fun theCasterChoosesWhetherToCastItPrototyped() {
        listOf("Cast it normally" to 6, "Cast it prototyped" to 3).forEach { (choice, power) ->
            scenario {
                alice.hand(hulk, overload)
                alice.castsWithoutCosts(overload)
                playOut(hulk, options = listOf(choice))
                expect {
                    alice.battlefield has hulk
                    hulk.power shouldBe power
                }
            }
        }
    }

    // CR 601.3a, 719.3a: "your opponents can't cast spells with mana value 4 or greater": the exiled card can still be cast prototyped
    @Test
    fun aProhibitedCardMayBeCastPrototypedByAnEffect() = scenario {
        val warden = Cards.invent("Gate Warden C15", "{1}{W}", "Creature — Human Soldier",
            "Your opponents can't cast spells with mana value 4 or greater.", "2/2")
        val larder = Cards.invent("Arcane Larder C15", "{3}{U}{R}", "Sorcery",
            "Exile cards from the top of your library until you exile a nonland card. You may cast that card without paying its mana cost.")
        bob.battlefield(warden)
        alice.library("Island", hulk, "Island")
        alice.hand(larder)
        alice.castsWithoutCosts(larder)
        playOut(hulk)
        expect { alice.battlefield has hulk }
        assertTrue(isPrototyped(hulk))
    }

    private val fires = Cards.invent("Fires of the Workshop C15", "{3}{R}", "Enchantment",
        "You may cast spells with mana value less than or equal to the number of lands you control without paying their mana costs.")

    // CR 118.9a, 719.3a, 601.3e: with three lands the prototyped spell (mana value 3) may be cast without paying its mana cost, the card as it
    // is not; with two neither
    @Test
    fun aGrantedAlternativeCostMayPayForThePrototypedSpell() = scenario {
        alice.battlefield(fires)
        lands(alice, "Forest", 2)
        alice.hand(hulk, "Forest")
        assertEquals(emptyList(), castsOf(hulk))
        alice.plays("Forest")
        alice.casts(hulk, way = castsOf(hulk).single())
        assertTrue(isPrototyped(hulk))
        assertTrue(state.objOrThrow(card(hulk)).cast!!.withoutPayingManaCost)
        playOut()
        assertTrue(isPrototyped(hulk))
        expect { alice.battlefield has hulk }
    }

    // CR 118.9a, 719.3: with seven lands it is cast for free either way, or prototyped for {1}{B}{B}
    @Test
    fun bothSpellsMayBeCastForTheGrantedCost() = scenario {
        alice.battlefield(fires)
        lands(alice, "Swamp", 7)
        alice.hand(hulk)
        val ways = castsOf(hulk)
        // for {7}, prototyped for {1}{B}{B}, free, prototyped for free
        assertEquals(4, ways.distinct().size)
        assertEquals(listOf(3, 3, 6, 6), ways.map { way ->
            val cast = state.deepCopy()
            Engine.perform(cast, Input.Cast(alice.id, card(hulk), way)).changes.forEach { cast.apply(it) }
            (cast.pending?.decision as? Decision.ManaPayment)?.let { payment ->
                Engine.perform(cast, Input.Answer(payment.id, Answer.ManaPayment(payment.suggestion))).changes.forEach { cast.apply(it) } }
            Engine.view(cast)[cast.objects.keys.first { cast.obj(it)?.zone == Zone.Stack }]!!.characteristics!!.power!!
        }.sorted())
    }

    // CR 719.3c: a copy of a spell cast prototyped for another cost is prototyped too
    @Test
    fun aCopyOfAFreePrototypedSpellIsPrototyped() = scenario {
        val twin = Cards.invent("Twinning Chant C15", "{U}{U}", "Instant", "Copy target creature spell you control.")
        alice.battlefield(fires)
        lands(alice, "Forest", 3)
        alice.hand(hulk, twin)
        alice.casts(hulk, way = castsOf(hulk).single())
        alice.castsWithoutCosts(twin, target = hulk)
        playOut()
        val made = state.battlefield.filter { state.obj(it)!!.let { o -> o.definition.faces.first().name == hulk } }
        assertEquals(listOf(3, 3), made.map { view()[it]!!.characteristics!!.power })
    }

    // ---- 2. A permission's own cost (CR 118.9a, 702.138a)

    private val rift = Cards.invent("Cinderbreach Rift C15", "{1}{R}", "Enchantment",
        "Each nonland card in your graveyard has escape. The escape cost is equal to the card's mana cost plus exile three other cards from your graveyard.")

    // CR 702.138b, c: a card given escape only while in the graveyard escaped too, so it escapes with its counter
    @Test
    fun aSpellCastWithGrantedEscapeEscaped() = scenario {
        val beast = Cards.invent("Barrow Beast C15", "{1}{B}", "Creature — Zombie Beast", "This creature escapes with a +1/+1 counter on it.", "2/2")
        alice.battlefield(rift)
        lands(alice, "Swamp", 2)
        alice.graveyard(beast, "Plains", "Plains", "Plains")
        alice.casts(beast, way = castsOf(beast).single(), choosing = listOf("Plains", "Plains", "Plains"))
        playOut()
        expect { beast.power shouldBe 3 }
    }

    // CR 702.138a, 719.3b: cast prototyped with escape it escaped, for the prototype's mana cost and three exiled cards, and is prototyped
    @Test
    fun aPrototypedSpellCastWithEscapeEscaped() = scenario {
        alice.battlefield(rift)
        lands(alice, "Swamp", 3)
        alice.graveyard(hulk, "Plains", "Plains")
        assertEquals(emptyList(), castsOf(hulk))
        put(alice, listOf("Plains"), Zone.Graveyard)
        alice.casts(hulk, way = castsOf(hulk).single(), choosing = listOf("Plains", "Plains", "Plains"))
        assertEquals(Keyword.Escape.Kind, state.objOrThrow(card(hulk)).cast!!.alternative?.keyword)
        playOut()
        assertTrue(isPrototyped(hulk))
        assertEquals(Keyword.Escape.Kind, state.objOrThrow(card(hulk)).cast!!.alternative?.keyword)
        expect { alice.exile.size shouldBe 3 }
    }

    // ---- 3, 4. The prototyped spell is judged and its cost determined as it is (fixed before this batch, CR fixes 03)

    // CR 601.3b, 719.3a: "green creature spells as though they had flash": castable on Bob's turn, prototyped only
    @Test
    fun aGreenPrototypeMayBeCastAsThoughItHadFlash() = scenario {
        val herald = Cards.invent("Grovecall Herald C15", "{2}{G}", "Creature — Elf Druid", "You may cast green creature spells as though they had flash.", "2/2")
        val moss = Cards.invent("Mossback Hulk C15", "{8}", "Artifact Creature — Golem", "Prototype {2}{G} — 3/3", "7/7")
        alice.battlefield(herald)
        lands(alice, "Forest", 8)
        alice.hand(moss)
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        alice.casts(moss, way = castsOf(moss).single())
        playOut()
        expect { moss.power shouldBe 3 }
    }

    // CR 601.2f, 719.3b: "creature spells with power 4 or greater cost {2} less" doesn't reduce the 3/3's cost; "black spells cost {1} less" does
    @Test
    fun costChangesSeeThePrototypedSpell() = scenario {
        val matron = Cards.invent("Thundermaw Matron C15", "{3}{G}", "Creature — Dinosaur", "Creature spells you cast with power 4 or greater cost {2} less to cast.", "4/4")
        alice.battlefield(matron)
        lands(alice, "Swamp", 2)
        alice.hand(hulk)
        assertEquals(emptyList(), castsOf(hulk))
        put(alice, listOf(Cards.invent("Umbral Medallion C15", "{2}", "Artifact", "Black spells you cast cost {1} less to cast.")), Zone.Battlefield)
        alice.casts(hulk, way = castsOf(hulk).single())
        assertTrue(isPrototyped(hulk))
    }

    // ---- 5, 6. Lore counters

    private val summon = Cards.invent("Summon: Ember Wyrm C15", "{3}{R}", "Enchantment Creature — Saga Dragon", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I, II, III — You gain 1 life.
    """, "5/5")
    private val hush = Cards.invent("Hush Field C15", "{2}{U}", "Enchantment", "Creatures lose all abilities.")

    // CR 715.3a, 614.12: entering without abilities, a Saga creature doesn't enter with a lore counter; CR 715.3c: nor does it get one later
    @Test
    fun aSagaWithoutAbilitiesEntersWithoutALoreCounter() = scenario {
        bob.battlefield(hush)
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        alice.hand(summon)
        alice.castsWithoutCosts(summon)
        playOut()
        expect { alice.battlefield has summon }
        assertEquals(0, state.objOrThrow(card(summon)).counters(CounterKind.Lore))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(0, state.objOrThrow(card(summon)).counters(CounterKind.Lore))
        expect { alice.life shouldBe 20 }
    }

    // CR 715.3a: with its abilities it does (as before this batch)
    @Test
    fun aSagaCreatureEntersWithALoreCounter() = scenario {
        alice.hand(summon)
        alice.castsWithoutCosts(summon)
        playOut()
        assertEquals(1, state.objOrThrow(card(summon)).counters(CounterKind.Lore))
        expect { alice.life shouldBe 21 }
    }

    // CR 305.7, 715.3a: a Saga land that is a Mountain lost the abilities of its rules text, not its Saga type's: it still gets the counter
    // (as before this batch)
    @Test
    fun aSagaLandThatBecameAMountainStillEntersWithALoreCounter() = scenario {
        val moon = Cards.invent("Scarlet Moon C15", "{2}{R}", "Enchantment", "Nonbasic lands are Mountains.")
        val homestead = Cards.invent("Tale of the Homestead C15", null, "Enchantment Land — Saga", """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after II.)
            I, II — You gain 1 life.
        """)
        bob.battlefield(moon)
        alice.hand(homestead)
        alice.plays(homestead)
        playOut()
        assertEquals(1, state.objOrThrow(card(homestead)).counters(CounterKind.Lore))
        expect { alice.life shouldBe 20 }
    }

    // ---- 9. The turn-based lore counters are one event

    // CR 715.3c, 603.2c: two Sagas get their counters at once: "one or more" triggers once
    @Test
    fun loreCountersOnSeveralSagasAreOneEvent() = scenario {
        val desk = Cards.invent("Lorekeeper's Desk C15", "{2}{U}", "Artifact",
            "Whenever you put one or more lore counters on one or more Sagas you control, you gain 5 life.")
        val dawn = Cards.invent("Tale of Dawn C15", "{1}{W}", "Enchantment — Saga", """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I, II, III — You gain 1 life.
        """)
        val dusk = Cards.invent("Tale of Dusk C15", "{1}{B}", "Enchantment — Saga", """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I, II, III — You gain 1 life.
        """)
        alice.battlefield(desk)
        alice.battlefield(dawn, counters = listOf(CounterKind.Lore to 1))
        alice.battlefield(dusk, counters = listOf(CounterKind.Lore to 1))
        turn(number = 3, active = alice, step = TurnStep.Draw)
        advanceTo(TurnStep.PrecombatMain)
        playOut()
        assertEquals(listOf(2, 2), listOf(dawn, dusk).map { state.objOrThrow(card(it)).counters(CounterKind.Lore) })
        expect { alice.life shouldBe 27 }
    }

    // ---- 11, 12. Preparation cards

    private val seraph = Cards.inventFaces("Prepare",
        face("Bloomveil Seraph C15", "{3}{W}", "Creature — Angel Cleric", "Flying\nThis creature enters prepared.", "2/4", null, null),
        face("Bloom Mending C15", "{G/W}", "Sorcery", "You gain 4 life.", null, null, null))
    private val vanish = Cards.invent("Vanishing Stride C15", "{U}", "Instant", "Target creature phases out.")

    private fun Scenario.prepared(): Boolean = ObjectMark.Prepared in state.objOrThrow(card("Bloomveil Seraph C15")).marks

    // CR 723.3c, 702.26b, 704.5e: phased out, the prepared creature keeps no copy to cast; phasing in prepared it gets a new one, for the player
    // who controls it
    @Test
    fun aPhasedOutPreparedCreaturesCopyCeasesToExist() = scenario(players = 3) {
        alice.library("Island", "Island")
        bob.library("Island", "Island", "Island")
        carol.library("Island", "Island")
        lands(alice, "Plains", 1)
        alice.hand(seraph)
        bob.hand(vanish)
        alice.castsWithoutCosts(seraph)
        playOut()
        expect { alice.exile has "Bloom Mending C15" }
        bob.castsWithoutCosts(vanish, target = "Bloomveil Seraph C15")
        playOut()
        assertTrue(prepared())
        expect { alice.exile lacks "Bloom Mending C15" }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertFalse(state.objOrThrow(card("Bloomveil Seraph C15")).phasedOut)
        assertTrue(prepared())
        expect { alice.exile.names.count { it == "Bloom Mending C15" } shouldBe 1 }
        alice.casts("Bloom Mending C15")
        playOut()
        assertFalse(prepared())
        expect { alice.life shouldBe 24 }
    }

    // CR 723.3d: a copy of a prepare spell is a prepared spell too, a copy of that copy as well, also once the first has left the Stack; a copy
    // of another spell isn't
    @Test
    fun aCopyOfAPrepareSpellIsAPreparedSpell() = scenario {
        val echo = Cards.invent("Echo Rite C15", "{U}{R}", "Instant", "Copy target instant or sorcery spell you control.")
        val refusal = Cards.invent("Pointed Refusal C15", "{U}", "Instant", "Counter target prepared spell.")
        val tonic = Cards.invent("Small Tonic C15", "{W}", "Sorcery", "You gain 2 life.")
        lands(alice, "Plains", 2)
        lands(alice, "Island", 3)
        lands(alice, "Mountain", 3)
        lands(bob, "Island", 1)
        alice.hand(seraph, echo, echo, echo, tonic)
        bob.hand(refusal)
        fun copies(): List<ObjectId> = state.stack.filter { state.obj(it) == null }
        /** Echo Rite copies [spell]. */
        fun copy(spell: ObjectId) {
            perform(Input.Cast(alice.id, state.player(alice.id).hand.first { nameOf(state.objOrThrow(it)) == echo }))
            (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(TargetRef.Object(spell)))) }
            answer(Answer.ManaPayment((pending as Decision.ManaPayment).suggestion))
            resolve()
        }
        alice.castsWithoutCosts(seraph)
        playOut()
        alice.casts("Bloom Mending C15", paying = listOf("Plains"))
        val original = card("Bloom Mending C15", zone = Zone.Stack)
        copy(original)
        val first = copies().single()
        copy(first)
        val second = copies().single { it != first }
        alice.castsWithoutCosts(tonic)
        copy(card(tonic))
        assertEquals(3, copies().size)
        alice.passes()
        perform(Input.Cast(bob.id, card(refusal)))
        assertEquals(setOf(original, first, second), (pending as Decision.Targets).options.map { (it as TargetRef.Object).id }.toSet())
    }
}
