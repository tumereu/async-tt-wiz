package arcanum.engine.sets.reaudit

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 17 (push 2026-12-22), played: what a phased-out permanent is safe from and what ends or comes back unattached
 * with it (CR 702.26b, e, f, i, j, k), echo asked by when control began (CR 702.30a) and fading on copies (CR 702.32a). The cards are
 * invented, with real cards' oracle wording.
 */
class ReauditCr17ScenariosTest {
    private val vanish = Cards.invent("Vanishing Stride C17", "{U}", "Instant", "Target creature phases out.")
    private val mislay = Cards.invent("Mislaid Tools C17", "{U}", "Instant", "Target artifact phases out.")
    private val smite = Cards.invent("Sudden Smite C17", "{1}{B}", "Instant", "Destroy target creature.")
    private val wolf = Cards.invent("Pack Wolf C17", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val ogre = Cards.invent("Hill Ogre C17", "{2}{R}", "Creature — Ogre", "", "3/3")

    private fun Scenario.libraries(count: Int = 10) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.phasedOut(name: String) = state.objOrThrow(card(name)).phasedOut
    private fun Scenario.fades(name: String, token: Boolean) =
        cards(name, zone = Zone.Battlefield).single { it.token == token && it.controller == alice.id }.counters(CounterKind.Named("fade"))

    // ---- 2. Effects naming a phased-out permanent (CR 702.26b, e)

    private val rusher = Cards.invent("Ember Rusher C17", "{R}{R}", "Creature — Elemental", """
        Haste
        At the beginning of the end step, sacrifice this creature.
    """, "4/1")
    private val sprout = Cards.invent("Eager Sprout C17", "{1}{G}", "Creature — Plant", "When this creature enters, put a +1/+1 counter on it.", "1/1")
    private val brawler = Cards.invent("Patient Brawler C17", "{2}{R}", "Creature — Human Warrior",
        "{1}: If this creature is a Human, it becomes a Giant Warrior with base power and toughness 5/5.", "2/2")

    // CR 702.26b: phased out in response, the Rusher isn't there to be sacrificed; it phases in during Alice's next untap step
    @Test
    fun aCreaturePhasedOutInResponseIsntSacrificed() = scenario {
        libraries()
        alice.battlefield(rusher)
        alice.hand(vanish)
        advanceTo(TurnStep.End)
        assertEquals(1, state.stack.size)
        alice.castsWithoutCosts(vanish, target = rusher)
        playOut()
        assertTrue(phasedOut(rusher))
        expect { alice.battlefield has rusher }
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertFalse(phasedOut(rusher))
        expect { alice.battlefield has rusher }
    }

    // CR 702.26b: no counter is put on it
    @Test
    fun aCreaturePhasedOutInResponseGetsNoCounter() = scenario {
        libraries()
        alice.hand(sprout, vanish)
        alice.castsWithoutCosts(sprout)
        resolve()
        assertEquals(1, state.stack.size)
        alice.castsWithoutCosts(vanish, target = sprout)
        playOut()
        assertTrue(phasedOut(sprout))
        assertEquals(0, state.objOrThrow(card(sprout)).counters(CounterKind.PowerToughness(1, 1)))
    }

    private val vigor = Cards.invent("Lone Vigor C17", "{1}{W}", "Creature — Dog Soldier", "When this creature enters, it endures 2.", "1/2")

    // CR 702.26b, 701.63a: no counter is put on it, so its controller creates the Spirit, once
    @Test
    fun aCreaturePhasedOutInResponseEnduresAsASpirit() = scenario {
        libraries()
        alice.hand(vigor, vanish)
        alice.castsWithoutCosts(vigor)
        resolve()
        alice.castsWithoutCosts(vanish, target = vigor)
        playOut(options = listOf("+1/+1 counters"))
        assertEquals(0, state.objOrThrow(card(vigor)).counters(CounterKind.PowerToughness(1, 1)))
        assertEquals(1, state.battlefield.count { state.objOrThrow(it).token })
    }

    // CR 702.26e: an effect resolving while it is phased out doesn't include it: phased in again, its power is still 2
    @Test
    fun anEffectMadeWhileItIsPhasedOutDoesntChangeIt() = scenario {
        libraries()
        alice.battlefield(brawler)
        alice.hand(vanish)
        alice.activatesWithoutCosts(brawler)
        alice.castsWithoutCosts(vanish, target = brawler)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertFalse(phasedOut(brawler))
        expect { brawler.power shouldBe 2 }
        // no duration (CR 611.2a): resolving with the Brawler there, the same ability does last
        alice.activatesWithoutCosts(brawler)
        playOut()
        expect { brawler.power shouldBe 5 }
    }

    // ---- 3. "For as long as" durations (CR 702.26f)

    private val jailer = Cards.invent("Tidal Jailer C17", "{2}{U}{U}", "Creature — Spirit",
        "When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's untap step for as long as you control this creature.", "3/3")

    // CR 702.26f, 611.2b: "for as long as you control this creature" can't see the phased-out Jailer: the effect ends, and has ended for good
    // when the Jailer phases in
    @Test
    fun forAsLongAsYouControlItEndsWhenItPhasesOut() = scenario(players = 3) {
        libraries()
        bob.battlefield(ogre)
        bob.hand(vanish)
        alice.hand(jailer)
        alice.castsWithoutCosts(jailer)
        playOut(ogre)
        expect { ogre.tapped shouldBe true }
        assertEquals(1, state.effects.values.count { it.duration is Duration.AsLongAs })
        bob.castsWithoutCosts(vanish, target = jailer)
        playOut()
        assertEquals(0, state.effects.values.count { it.duration is Duration.AsLongAs })
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { ogre.tapped shouldBe false }
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertFalse(phasedOut(jailer))
        assertEquals(0, state.effects.values.count { it.duration is Duration.AsLongAs })
    }

    // ---- 4. Phased out under a player who left (CR 702.26n)

    private val claim = Cards.invent("Lasting Claim C17", "{3}{U}{U}", "Sorcery", "Gain control of target creature.")

    /** Alice's Ogre phases out under Bob's control in turn 3, Carol's, and Bob leaves the game. */
    private fun Scenario.ogrePhasedOutUnderBob() {
        libraries()
        alice.battlefield(ogre)
        bob.hand(claim)
        carol.hand(vanish)
        turn(2, active = bob)
        bob.castsWithoutCosts(claim, target = ogre)
        playOut()
        expect { ogre.controller shouldBe bob.id }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.castsWithoutCosts(vanish, target = ogre)
        playOut()
        perform(Input.Concede(bob.id))
        playOut()
        assertTrue(phasedOut(ogre))
    }

    // CR 702.26n: Alice's turn 4 comes before Bob's next turn would have begun, so the Ogre stays phased out in her untap step; it phases in during
    // Carol's, the first after that
    @Test
    fun aPermanentPhasedOutUnderAPlayerWhoLeftPhasesInOnceTheirTurnWouldHaveBegun() = scenario(players = 3) {
        ogrePhasedOutUnderBob()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(alice.id, state.turn.active)
        assertTrue(phasedOut(ogre), "Bob's next turn wouldn't have begun yet")
        advanceTo(TurnStep.Upkeep, turn = 5)
        assertEquals(carol.id, state.turn.active)
        assertFalse(phasedOut(ogre))
        expect { ogre.controller shouldBe alice.id }
    }

    private val stillness = Cards.invent("Frozen Hours C17", "{1}{U}", "Enchantment", "Skip your untap step.")

    // CR 702.26n, 702.26m: Carol skips her untap step, so the next untap step is Alice's
    @Test
    fun itWaitsForTheNextUntapStepThatIsntSkipped() = scenario(players = 3) {
        carol.battlefield(stillness)
        ogrePhasedOutUnderBob()
        advanceTo(TurnStep.Upkeep, turn = 5)
        assertTrue(phasedOut(ogre))
        advanceTo(TurnStep.Upkeep, turn = 6)
        assertEquals(alice.id, state.turn.active)
        assertFalse(phasedOut(ogre))
    }

    // ---- 6. Leaving the game while phased out (CR 702.26k)

    private val tithe = Cards.invent("Grave Tithe C17", "{1}{B}", "Enchantment", "Whenever a creature an opponent controls leaves the battlefield, you gain 1 life.")

    // CR 702.26k, 603.6c: Bob leaves the game with two creatures: only the phased-in one's leaving triggers
    @Test
    fun aPhasedOutCreatureLeavingWithItsOwnerTriggersNothing() = scenario(players = 3) {
        libraries()
        carol.battlefield(tithe)
        bob.battlefield(wolf, ogre)
        alice.hand(vanish)
        alice.castsWithoutCosts(vanish, target = wolf)
        playOut()
        perform(Input.Concede(bob.id))
        playOut()
        expect { carol.life shouldBe 21 }
    }

    // ---- 7. Equipment phasing in (CR 702.26i, j)

    private val blade = Cards.invent("Gearbound Blade C17", "{2}", "Artifact — Equipment", """
        Equipped creature gets +2/+0.
        Whenever this Equipment becomes unattached from a permanent, you gain 1 life.
        Equip {2}
    """)

    private fun Scenario.bladePhasesOut() {
        libraries()
        alice.battlefield(wolf, blade)
        attach(blade, wolf)
        alice.hand(mislay)
        bob.hand(smite)
        alice.castsWithoutCosts(mislay, target = blade)
        playOut()
        assertTrue(phasedOut(blade))
    }

    // CR 702.26i, j: its creature died meanwhile: the Blade phases in unattached, and nothing triggers
    @Test
    fun anEquipmentWhoseCreatureLeftPhasesInUnattached() = scenario {
        bladePhasesOut()
        bob.castsWithoutCosts(smite, target = wolf)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertFalse(phasedOut(blade))
        assertEquals(null, state.objOrThrow(card(blade)).attachedTo)
        assertEquals(0, state.stack.size)
        expect { alice.life shouldBe 20 }
    }

    // CR 702.26i: its creature still there, it phases in attached to it
    @Test
    fun anEquipmentPhasesInAttachedToItsCreature() = scenario {
        bladePhasesOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals<TargetRef?>(TargetRef.Object(card(wolf)), state.objOrThrow(card(blade)).attachedTo)
        expect { wolf.power shouldBe 4 }
    }

    // ---- 8, 9, 11. Echo (CR 702.30a)

    private val reveler = Cards.invent("Ashen Reveler C17", "{2}{R}", "Creature — Goblin",
        "Echo {2}{R} (At the beginning of your upkeep, if this came under your control since the beginning of your last upkeep, sacrifice it unless you pay its echo cost.)", "3/3")
    private val fury = Cards.invent("Borrowed Fury C17", "{1}{R}", "Sorcery", "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")
    private val leash = Cards.invent("Mind Leash C17", "{3}{U}{U}", "Enchantment — Aura", """
        Enchant creature
        You control enchanted creature.
    """)
    private val arrival = Cards.invent("Veiled Arrival C17", "{1}{U}", "Sorcery", "Manifest the top card of your library.")
    private val mimic = Cards.invent("Mirror Mimic C17", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val twinning = Cards.invent("Twinning Rite C17", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature.")
    private val quell = Cards.invent("Quell the Echo C17", "{1}{U}", "Instant", "Counter target activated or triggered ability.")
    private val curse = Cards.invent("Curse of Husks C17", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature loses all abilities and is a black Skeleton creature with base power and toughness 1/1.
    """)
    private val dispel = Cards.invent("Clear Skies C17", "{1}{W}", "Instant", "Destroy target enchantment.")

    /** The upkeep of [turn]: how many echo abilities triggered. */
    private fun Scenario.echoesAt(turn: Int): Int {
        advanceTo(TurnStep.Upkeep, turn = turn)
        (pending as? Decision.OrderTriggers)?.let { answer(Answer.Order(it.triggers.indices.toList())) }
        return state.stack.size
    }

    private fun Scenario.echoDue(name: String) = ObjectStatus.EchoDue in view()[card(name)]!!.statuses

    /** Alice has three Mountains and casts the Reveler in turn 1; [also] is what else there is before it. */
    private fun Scenario.revelerCast(also: Scenario.() -> Unit) {
        libraries()
        also()
        alice.battlefield("Mountain", "Mountain", "Mountain")
        bob.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(reveler)
        alice.castsWithoutCosts(reveler)
        playOut()
    }

    // CR 702.30a: paid at Alice's turn-3 upkeep; Bob has it during his turn 4 and it comes back as that turn ends, so it came under her control
    // since her last upkeep: her turn-5 upkeep asks again, turn 7's doesn't
    @Test
    fun aCreatureComingBackAsksForItsEchoAgain() = scenario {
        revelerCast { bob.hand(fury) }
        assertEquals(1, echoesAt(3))
        assertTrue(echoDue(reveler), "still to be asked for while its ability is on the Stack")
        playOut()
        assertFalse(echoDue(reveler), "paid, still in that upkeep")
        expect { alice.battlefield has reveler }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertFalse(echoDue(reveler))
        bob.castsWithoutCosts(fury, target = reveler)
        playOut()
        expect { reveler.controller shouldBe bob.id }
        assertTrue(echoDue(reveler), "of its new controller")
        assertEquals(1, echoesAt(5))
        playOut()
        expect { alice.battlefield has reveler }
        assertEquals(0, echoesAt(7))
    }

    // CR 702.30a, 800.4a: Bob, taking it with an Aura, is asked at his next upkeep; when he leaves the game and it comes back to Alice, she is
    // asked at hers
    @Test
    fun eachPlayerGainingControlIsAskedForEcho() = scenario(players = 3) {
        revelerCast { bob.hand(leash) }
        assertEquals(1, echoesAt(4))
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        bob.castsWithoutCosts(leash, target = reveler)
        playOut()
        expect { reveler.controller shouldBe bob.id }
        assertEquals(0, echoesAt(7))
        assertEquals(1, echoesAt(8))
        playOut()
        expect { reveler.controller shouldBe bob.id }
        perform(Input.Concede(bob.id))
        playOut()
        expect { reveler.controller shouldBe alice.id }
        assertEquals(1, echoesAt(10))
        playOut(may = false)
        expect { alice.graveyard has reveler }
    }

    // CR 702.30a, 708.2: manifested and turned face up in turn 1, its echo is due at the next upkeep: it came under her control since the last
    @Test
    fun aManifestedCardTurnedFaceUpAsksForItsEcho() = scenario {
        libraries()
        alice.library(reveler)
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(arrival)
        alice.castsWithoutCosts(arrival)
        playOut()
        alice.takesSpecialAction(reveler, "manifested", paying = listOf("Mountain", "Mountain", "Mountain"))
        assertEquals(1, echoesAt(3))
    }

    // CR 702.30a, 614.12, 707.2: a creature that entered as a copy and a token copy have echo, and each came under Alice's control since her
    // last upkeep; Bob's own Reveler, long under his control, isn't asked for
    @Test
    fun copiesAskForTheirEcho() = scenario {
        libraries()
        bob.battlefield(reveler)
        alice.hand(mimic, twinning)
        alice.castsWithoutCosts(mimic)
        playOut(reveler)
        alice.castsWithoutCosts(twinning, target = reveler)
        playOut()
        assertEquals(3, cards(reveler, zone = Zone.Battlefield).size + cards(mimic, zone = Zone.Battlefield).size)
        assertEquals(0, echoesAt(2))
        assertEquals(2, echoesAt(3))
    }

    private val strider = Cards.invent("Clockwork Strider C17", "{3}", "Artifact Creature — Construct",
        "Echo {3} (At the beginning of your upkeep, if this came under your control since the beginning of your last upkeep, sacrifice it unless you pay its echo cost.)", "3/3")
    private val tinker = Cards.invent("Copperhand Tinker C17", "{1}{U}", "Creature — Human Artificer", "{3}, {T}: Copy target artifact spell you control.", "1/2")

    // CR 702.30a, 608.3f: the token a copy of a creature spell became came under Alice's control as it entered: it asks as the creature does
    @Test
    fun aCopiedCreatureSpellsTokenAsksForItsEcho() = scenario {
        libraries()
        alice.battlefield(tinker)
        alice.hand(strider)
        alice.castsWithoutCosts(strider)
        alice.activatesWithoutCosts(tinker, target = strider)
        playOut()
        assertEquals(2, cards(strider, zone = Zone.Battlefield).size)
        assertEquals(2, echoesAt(3))
    }

    // CR 702.30a, 603.4: Bob counters the echo ability at turn 3: at turn 5 the Reveler has been under Alice's control since before her last
    // upkeep, and nothing triggers
    @Test
    fun aCounteredEchoIsntAskedAgain() = scenario {
        revelerCast {
            bob.battlefield("Island", "Island")
            bob.hand(quell)
        }
        assertEquals(1, echoesAt(3))
        alice.passes()
        perform(Input.Cast(bob.id, card(quell)))
        (pending as? Decision.Targets)?.let { answer(Answer.Targets(it.options.take(1))) }
        playOut()
        expect { alice.battlefield has reveler }
        assertEquals(0, echoesAt(5))
    }

    // CR 702.30a: without abilities during the turn-3 upkeep it isn't asked for, and with them back at turn 5 it isn't due any more
    @Test
    fun anEchoMissedWithoutAbilitiesIsntAskedLater() = scenario {
        revelerCast { bob.hand(curse, dispel) }
        bob.castsWithoutCosts(curse, target = reveler)
        playOut()
        assertEquals(0, echoesAt(3))
        bob.castsWithoutCosts(dispel, target = curse)
        playOut()
        assertEquals(0, echoesAt(5))
    }

    // CR 702.30a, 500.8: an additional upkeep of the turn it came in is the first one since; the next turn's upkeep has that one as the last
    @Test
    fun echoCountsAdditionalUpkeeps() = scenario {
        libraries()
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(reveler)
        state._turn = state.turn.withExtraPhases(listOf(TurnStep.Upkeep))
        alice.castsWithoutCosts(reveler)
        playOut()
        assertEquals(1, echoesAt(1))
        playOut()
        expect { alice.battlefield has reveler }
        assertEquals(0, echoesAt(3))
    }

    // ---- 10. Fading on copies (CR 702.32a, 614.12)

    private val sprite = Cards.invent("Waning Sprite C17", "{1}{G}", "Creature — Spirit",
        "Fading 3 (This creature enters with three fade counters on it. At the beginning of your upkeep, remove a fade counter from it. If you can't, sacrifice it.)", "3/3")

    // CR 702.32a, 614.12, 707.2: a creature entering as a copy of the Sprite and a token copy enter with three fade counters
    @Test
    fun copiesOfAFadingCreatureEnterWithFadeCounters() = scenario {
        libraries()
        bob.battlefield(sprite)
        alice.hand(mimic, twinning)
        alice.castsWithoutCosts(mimic)
        playOut(sprite)
        alice.castsWithoutCosts(twinning, target = sprite)
        playOut()
        assertEquals(3, fades(sprite, token = true))
        assertEquals(3, fades(mimic, token = false))
    }
}
