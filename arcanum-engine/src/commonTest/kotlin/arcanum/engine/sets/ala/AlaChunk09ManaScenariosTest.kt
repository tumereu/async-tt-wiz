package arcanum.engine.sets.ala

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.ths.fightOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * ALA chunk 09 in play: the invented names carry the oracle text of Bant, Esper, Grixis, Jund and Naya Panorama, Druid of the Anima, Keeper of
 * Progenitus, Obelisk of Esper and Steward of Valeron. Obelisk of Naya is a parser test only.
 */
class AlaChunk09ManaScenariosTest {
    private val overlooks = listOf(
        "Aven Overlook" to listOf("Forest", "Plains", "Island"),
        "Seraph's Overlook" to listOf("Plains", "Island", "Swamp"),
        "Lichgate Overlook" to listOf("Island", "Swamp", "Mountain"),
        "Drakescale Overlook" to listOf("Swamp", "Mountain", "Forest"),
        "Behemoth's Overlook" to listOf("Mountain", "Forest", "Plains"),
    ).map { (name, types) ->
        Cards.invent(name, null, "Land", """
            {T}: Add {C}.
            {1}, {T}, Sacrifice this land: Search your library for a basic ${types[0]}, ${types[1]}, or ${types[2]} card, put it onto the battlefield tapped, then shuffle.
        """) to types
    }
    private val druid = Cards.invent("Druid of the Three Winds", "{1}{G}", "Creature — Elf Druid", "{T}: Add {R}, {G}, or {W}.", "1/1")
    private val warden = Cards.invent("Warden of the Primal Grove", "{3}{G}", "Creature — Elf Druid",
        "Whenever a player taps a Mountain, Forest, or Plains for mana, that player adds one mana of any type that land produced.", "1/3")
    private val pillar = Cards.invent("Pillar of the Sunken Archive", "{3}", "Artifact", "{T}: Add {W}, {U}, or {B}.")
    private val shieldmate = Cards.invent("Shieldmate of Vael", "{G}{W}", "Creature — Human Druid Knight", "Vigilance\n{T}: Add {G}.", "2/2")

    private val spring = Cards.invent("Ala09 Spring", null, "Land", "{T}: Add {C}.")
    private val grove = Cards.invent("Ala09 Grove", null, "Land — Forest Plains", "")
    private val salve = Cards.invent("Ala09 Salve", "{G}{G}", "Instant", "You gain 3 life.")

    private fun Scenario.canActivate(name: String) = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }

    // ---- The five Overlooks (the Panoramas)

    // CR 305.6, 305.8, 701.23a: a basic land of its three types, never another basic land nor the Grove, a Forest Plains that isn't basic
    @Test
    fun eachOverlookFetchesABasicLandOfItsThreeTypes() {
        for ((overlook, types) in overlooks) scenario {
            alice.battlefield(overlook, spring)
            alice.library("Plains", "Island", "Swamp", "Mountain", "Forest", grove)
            alice.activates(overlook, ability = 1)
            expect { alice.graveyard.names shouldBe listOf(overlook) }
            resolveAll()
            assertEquals(types.toSet<String?>(), decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet(), overlook)
            alice.chooses(types[1])
            resolveAll()
            assertNull(pending)
            expect {
                types[1].tapped shouldBe true
                alice.battlefield.names.toSet() shouldBe setOf(spring, types[1])
                alice.library.size shouldBe 5
            }
        }
    }

    // CR 118.3, 602.2b: tapped and sacrificed for the ability, an Overlook can't make the {1} as well
    @Test
    fun anOverlookCantPayForItself() = scenario {
        val overlook = overlooks.first().first
        alice.battlefield(overlook)
        alice.library("Plains", "Forest")
        alice.activates(overlook, ability = 1)
        assertEquals(emptyList(), decision<Decision.ManaPayment>().suggestion)
    }

    // ---- Druid of the Three Winds (Druid of the Anima), Pillar of the Sunken Archive (Obelisk of Esper)

    // CR 302.6, 602.5a: only creatures wait a turn to use {T}; 106.1a: one mana of the color chosen
    @Test
    fun thePillarWorksAtOnceTheDruidWaits() {
        scenario {
            alice.battlefield(druid, pillar, sick = true)
            assertEquals(listOf(false, true), listOf(canActivate(druid), canActivate(pillar)))
            alice.activates(pillar)
            assertEquals(setOf(Color.White, Color.Blue, Color.Black), decision<Decision.ChooseColor>().among.toSet())
            answer(Answer.ColorChoice(Color.Blue))
            assertEquals(listOf<Color?>(Color.Blue), alice.pool.map { it.color })
        }
        scenario {
            alice.battlefield(druid)
            alice.activates(druid, color = Color.White)
            assertEquals(listOf<Color?>(Color.White), alice.pool.map { it.color })
        }
    }

    // ---- Warden of the Primal Grove (Keeper of Progenitus)

    // CR 605.1b, 605.4a, 106.12a: at once, for the player who tapped the land, whoever that is; an Island gives nothing more
    @Test
    fun theWardenDoublesThreeKindsOfLandForEveryPlayer() = scenario(players = 3) {
        alice.battlefield(warden, "Mountain", "Island")
        bob.battlefield("Plains", "Swamp")
        carol.battlefield("Forest")
        listOf("Mountain", "Island").forEach { alice.activates(it) }
        assertEquals(listOf(Color.Red, Color.Red, Color.Blue), alice.pool.map { it.color })
        alice.passes()
        listOf("Plains", "Swamp").forEach { bob.activates(it) }
        assertEquals(listOf(Color.White, Color.White, Color.Black), bob.pool.map { it.color })
        bob.passes()
        carol.activates("Forest")
        assertEquals(listOf<Color?>(Color.Green, Color.Green), carol.pool.map { it.color })
        assertNull(pending)
        expect { stack.isEmpty() }
    }

    // CR 106.12a: a nonbasic land of two of the types triggers it once, for the type it made; the extra mana counts when a spell is paid for
    @Test
    fun theWardensManaPaysForSpells() = scenario {
        alice.battlefield(warden, grove)
        alice.hand(salve)
        assertEquals(listOf<String?>(salve), castable())
        alice.casts(salve)
        resolveAll()
        expect {
            alice.life shouldBe 23
            grove.tapped shouldBe true
        }
        assertEquals(0, alice.pool.size)
    }

    // ---- Shieldmate of Vael (Steward of Valeron)

    // CR 702.20b, 506.4: it attacks untapped, so its {T} is still there, and tapped for mana it stays in combat and deals its damage
    @Test
    fun theShieldmateAttacksAndMakesMana() = scenario {
        alice.battlefield(shieldmate, "Forest")
        alice.hand(salve)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shieldmate)
        expect { shieldmate.tapped shouldBe false }
        alice.casts(salve)
        expect { shieldmate.tapped shouldBe true }
        resolveAll()
        fightOut()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 18
        }
    }
}
