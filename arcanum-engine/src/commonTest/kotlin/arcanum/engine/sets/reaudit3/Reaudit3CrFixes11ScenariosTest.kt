package arcanum.engine.sets.reaudit3

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 3 batch 11 (push 2026-12-22): craft (CR 702.167), disguise (CR 702.168) and what a phased-out
 * permanent is left out of (CR 702.26b, d), played; each scenario fails before its fix unless its comment says otherwise. The cards are
 * invented, with real cards' wordings.
 */
class Reaudit3CrFixes11ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val frame = Cards.inventFaces("Transform",
        face("Tinker's Frame C11", "{1}{R}", "Artifact", "Craft with one or more Dinosaurs {4}{R}", null, null, null),
        face("Runner of Gears C11", null, "Artifact Creature — Dinosaur",
            "Runner of Gears C11's power is equal to the total power of the exiled cards used to craft it.", "*/4", null, null))
    private val banner = Cards.inventFaces("Transform",
        face("Dawnfeather Banner C11", "{3}", "Artifact", "Craft with one or more {5}", null, null, null),
        face("Dawnfeather Totem C11", null, "Artifact Creature — Bird Construct",
            "Flying, vigilance, haste\nDawnfeather Totem C11's power and toughness are each equal to the number of colors among the exiled cards used to craft it.\n" +
                "{T}: For each color among the exiled cards used to craft this creature, add one mana of that color.", "*/*", null, null))
    private val seedgems = Cards.inventFaces("Transform",
        face("Mossy Seedgems C11", "{3}{G}", "Artifact", "Craft with creature {5}{G}{G}", null, null, null),
        face("Mossheart Warden C11", null, "Artifact Creature — Golem",
            "When this creature enters, you gain life equal to the mana value of the exiled card used to craft it.", "7/7", null, null))
    private val marker = Cards.inventFaces("Transform",
        face("Skyway Marker C11", "{W}", "Artifact", "Craft with artifact {2}{W}", null, null, null),
        face("Skyway Floater C11", null, "Artifact Creature — Golem", "Flying", "1/4", null, null))
    private val ingot = Cards.invent("Copying Ingot C11", "{3}", "Artifact", "You may have this artifact enter as a copy of any artifact on the battlefield.")
    private val trinket = Cards.invent("Tidal Trinket C11", "{U}", "Artifact", "")
    private val stomper = Cards.invent("Ridge Stomper C11", "{2}{R}", "Creature — Dinosaur", "", "3/3")
    private val runt = Cards.invent("Crested Runt C11", "{1}{G}", "Creature — Dinosaur", "", "2/2")
    private val hatch = Cards.invent("Sudden Hatching C11", "{2}{R}", "Sorcery", "Create a 3/3 red Dinosaur creature token.")

    private val vanish = Cards.invent("Vanishing Stride C11", "{U}", "Instant", "Target creature phases out.")
    private val fade = Cards.invent("Shared Vanishing C11", "{1}{W}", "Instant", "All permanents you control phase out.")

    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    private fun Scenario.activations(name: String, player: ScenarioPlayer = alice): List<Input.Activate> =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().filter { it.source == card(name) }

    /** Bob, with [vanish] in hand, phases [name] out. */
    private fun Scenario.phaseOut(name: String) {
        bob.castsWithoutCosts(vanish, target = name)
        playOut()
        assertTrue(state.objOrThrow(card(name)).phasedOut)
    }

    // ---- 1. "The exiled cards used to craft it" (CR 702.167c)

    // CR 702.167c, 111.7: a token exiled as a material is no card and ceases to exist: only the 2/2 card counts
    @Test
    fun aTokenMaterialIsNoExiledCard() = scenario {
        alice.battlefield(frame)
        lands(alice, "Mountain", 5)
        alice.graveyard(runt)
        alice.hand(hatch)
        alice.castsWithoutCosts(hatch)
        playOut()
        alice.activates(frame, choosing = listOf("Dinosaur Token", runt))
        playOut()
        expect {
            "Runner of Gears C11".power shouldBe 2
            "Runner of Gears C11".toughness shouldBe 4
        }
    }

    // CR 702.167c, 105.2: nor do its colours count, for its size and for its mana
    @Test
    fun aTokensColorsArentAmongTheExiledCards() = scenario {
        alice.battlefield(banner)
        lands(alice, "Plains", 5)
        alice.graveyard(runt)
        alice.hand(hatch)
        alice.castsWithoutCosts(hatch)
        playOut()
        alice.activates(banner, choosing = listOf("Dinosaur Token", runt), paying = List(5) { "Plains" })
        playOut()
        expect { "Dawnfeather Totem C11".power shouldBe 1 }
        alice.activates("Dawnfeather Totem C11")
        expect { alice.pool.size shouldBe 1 }
    }

    // CR 702.167c, 202.3: "the exiled card used to craft it" is no card when a token was the material: no mana value, no life
    @Test
    fun aCopyTokenMaterialHasNoManaValueForIt() = scenario {
        val twin = Cards.invent("Sudden Twin C11", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature.")
        alice.battlefield(seedgems)
        lands(alice, "Forest", 7)
        bob.battlefield(stomper)
        alice.hand(twin)
        alice.castsWithoutCosts(twin, target = stomper)
        playOut()
        alice.activates(seedgems, choosing = listOf(stomper))
        playOut()
        expect {
            "Mossheart Warden C11".zone shouldBe Zone.Battlefield
            bob.battlefield has stomper
            alice.life shouldBe 20
        }
    }

    // CR 702.167c, 400.7: a material card that left exile is a new object, no longer an exiled card
    @Test
    fun aMaterialThatLeftExileNoLongerCounts() = scenario(players = 3) {
        alice.battlefield(frame, stomper)
        lands(alice, "Mountain", 5)
        alice.graveyard(runt)
        alice.activates(frame, choosing = listOf(stomper, runt))
        playOut()
        expect { "Runner of Gears C11".power shouldBe 5 }
        move(stomper, Zone.Hand)
        expect {
            alice.hand has stomper
            "Runner of Gears C11".power shouldBe 2
        }
    }

    // ---- 6. A copy that isn't double-faced (already fixed by CR fixes 04; the craft case)

    // CR 702.167a, 712.11a: a one-faced card that is a copy of a craft artifact can't return transformed: it stays in exile
    @Test
    fun aOneFacedCopyThatCraftsStaysInExile() = scenario {
        alice.battlefield(marker, trinket)
        lands(alice, "Plains", 3)
        alice.hand(ingot)
        alice.castsWithoutCosts(ingot)
        playOut(marker)
        assertEquals("Skyway Marker C11", view()[card(ingot)]?.characteristics?.name)
        alice.activates(ingot, choosing = listOf(trinket))
        playOut()
        expect {
            alice.exile has ingot
            alice.exile has trinket
            alice.battlefield has marker
        }
    }

    // ---- 7. A phased-out permanent pays for nothing (CR 702.26b, d)

    // CR 702.167a, 702.26b: Alice's only Dinosaur is phased out: she has none to craft with; with another only that one can be chosen
    @Test
    fun aPhasedOutDinosaurIsNoMaterial() = scenario(players = 3) {
        bob.hand(vanish)
        alice.battlefield(frame, stomper)
        lands(alice, "Mountain", 5)
        alice.library(runt)
        assertEquals(1, activations(frame).size)
        phaseOut(stomper)
        assertEquals(emptyList(), activations(frame))
        assertFailsWith<IllegalArgumentException> { alice.activates(frame, choosing = listOf(stomper)) }
        move(runt, Zone.Graveyard)
        assertEquals(1, activations(frame).size)
        assertFailsWith<IllegalArgumentException> { alice.activates(frame, choosing = listOf(stomper, runt)) }
    }

    private val toll = Cards.invent("Toll of Passage C11", "{1}{B}", "Sorcery", "You may exile a creature you control. If you do, draw two cards.")

    // CR 702.26b, 118.3: nor is it exiled for a cost paid as a spell resolves
    @Test
    fun aPhasedOutCreatureIsntExiledAsASpellResolves() = scenario {
        bob.hand(vanish)
        alice.battlefield(stomper)
        alice.library("Island", "Island", "Island")
        alice.hand(toll)
        phaseOut(stomper)
        alice.castsWithoutCosts(toll)
        playOut()
        expect {
            alice.battlefield has stomper
            alice.hand.size shouldBe 0
        }
    }

    // ---- 8. A phased-out face-down permanent can't be turned face up

    private val cowled = Cards.invent("Cowled Sentry C11", "{4}{G}", "Creature — Elf Warrior", "Disguise {2}{G}", "5/5")

    // CR 702.168d, 702.26b, d: a phased-out permanent isn't one you control, so it isn't turned face up until it has phased in
    @Test
    fun aPhasedOutFaceDownCreatureStaysFaceDown() = scenario {
        bob.hand(vanish)
        lands(alice, "Forest", 3)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        put(alice, listOf(cowled), Zone.Battlefield, faceDown = true)
        val turnUp = activations(cowled).single()
        phaseOut(cowled)
        assertEquals(emptyList(), activations(cowled))
        assertFailsWith<IllegalArgumentException> { perform(turnUp) }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(1, activations(cowled).size)
    }

    // ---- What else treats a phased-out permanent as though it didn't exist (CR 702.26b), found along the way

    private val spread = Cards.invent("Quick Spreading C11", "{G}", "Instant", "Proliferate.")

    // CR 701.34a, 702.26b: proliferate doesn't offer it
    @Test
    fun proliferateDoesntOfferAPhasedOutPermanent() = scenario(players = 3) {
        bob.hand(vanish)
        alice.battlefield(stomper, counters = listOf(p1p1 to 1))
        carol.battlefield(runt, counters = listOf(p1p1 to 1))
        alice.hand(spread)
        phaseOut(stomper)
        alice.castsWithoutCosts(spread)
        allPass()
        val offered = (pending as Decision.Targets).options
        assertEquals(listOf<TargetRef>(TargetRef.Object(card(runt))), offered)
    }

    private val echo = Cards.invent("Growing Echo C11", "{W}", "Sorcery", "Populate.")

    // CR 701.36a, 702.26b: nor populate a phased-out token
    @Test
    fun populateDoesntCopyAPhasedOutToken() = scenario {
        bob.hand(vanish)
        alice.hand(hatch, echo)
        alice.castsWithoutCosts(hatch)
        playOut()
        phaseOut("Dinosaur Token")
        alice.castsWithoutCosts(echo)
        playOut()
        expect { alice.battlefield.names.count { it == "Dinosaur Token" } shouldBe 1 }
    }

    private val saga = Cards.invent("Tale of the Ridge C11", "{1}{W}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I, II — You gain 1 life.
        III — Draw a card.
    """)

    // CR 505.4, 715.3b, 702.26b: phased out in the upkeep, a Saga gets no lore counter in that turn's main phase
    @Test
    fun aPhasedOutSagaGetsNoLoreCounter() = scenario {
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.battlefield(saga, counters = listOf(CounterKind.Lore to 1))
        alice.hand(fade)
        turn(number = 3, active = alice, step = TurnStep.Upkeep)
        alice.castsWithoutCosts(fade)
        playOut()
        advanceTo(TurnStep.PrecombatMain)
        assertEquals(1, state.objOrThrow(card(saga)).counters(CounterKind.Lore))
        expect { alice.life shouldBe 20 }
    }

    private val hymn = Cards.invent("Hymn to the Grove C11", "{G}", "Sorcery", "You gain life equal to your devotion to green.")

    // CR 700.5, 702.26b: its mana symbols don't count for devotion
    @Test
    fun aPhasedOutPermanentAddsNoDevotion() = scenario {
        bob.hand(vanish)
        alice.battlefield(runt, cowled)
        alice.hand(hymn)
        phaseOut(cowled)
        alice.castsWithoutCosts(hymn)
        playOut()
        expect { alice.life shouldBe 21 }
    }

    private val ringing = Cards.invent("Call of the Band C11", "{B}", "Sorcery", "The Ring tempts you.")

    // CR 701.54a, 702.26b: the only creature is phased out: nobody becomes the Ring-bearer
    @Test
    fun aPhasedOutCreatureDoesntBecomeTheRingBearer() = scenario {
        bob.hand(vanish)
        alice.battlefield(stomper)
        alice.hand(ringing)
        phaseOut(stomper)
        alice.castsWithoutCosts(ringing)
        playOut()
        assertTrue(arcanum.api.ObjectMark.RingBearer !in state.objOrThrow(card(stomper)).marks)
    }

    private val blade = Cards.invent("Plain Blade C11", "{1}", "Artifact — Equipment", "Equip {1}")
    private val duelist = Cards.invent("Proud Duelist C11", "{1}{W}", "Creature — Human Knight", "As long as this creature is equipped, it gets +2/+2.", "2/2")
    private val mislay = Cards.invent("Mislaid Tools C11", "{U}", "Instant", "Target artifact phases out.")

    // CR 702.26b, 301.5: a creature whose Equipment alone is phased out isn't equipped
    @Test
    fun aPhasedOutEquipmentEquipsNothing() = scenario {
        alice.battlefield(blade, duelist)
        attach(blade, duelist)
        bob.hand(mislay)
        expect { duelist.power shouldBe 4 }
        bob.castsWithoutCosts(mislay, target = blade)
        playOut()
        assertTrue(state.objOrThrow(card(blade)).phasedOut)
        expect { duelist.power shouldBe 2 }
    }

    private val wolf = Cards.inventFaces("Transform",
        face("Hamlet Watcher C11", "{1}{G}", "Creature — Human Werewolf", "Daybound", "2/2", null, null),
        face("Hamlet Howler C11", null, "Creature — Werewolf", "Nightbound", "4/4", null, "G"))
    private val dusk = Cards.invent("Falling Dusk C11", "{B}", "Instant", "It becomes night.")

    // CR 702.145c, 702.26b: a phased-out daybound permanent doesn't transform as it becomes night
    @Test
    fun aPhasedOutDayboundCreatureDoesntTransform() = scenario {
        alice.battlefield(wolf)
        alice.hand(dusk)
        bob.hand(vanish)
        phaseOut(wolf)
        alice.castsWithoutCosts(dusk)
        playOut()
        assertEquals(0, state.objOrThrow(card(wolf)).face)
    }
}
