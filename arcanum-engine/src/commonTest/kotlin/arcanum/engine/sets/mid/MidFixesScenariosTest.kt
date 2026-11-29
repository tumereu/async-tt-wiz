package arcanum.engine.sets.mid

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** MID fixes: a replacement of a life total being reduced to 0 or less, judged on everything one event would take. */
class MidFixesScenariosTest {
    private val seraph = Cards.inventFaces("Transform",
        face("Unyielding Seraph", "{2}{W}{W}{W}", "Creature — Angel", """
            Flying, double strike
            You have hexproof.
            If your life total would be reduced to 0 or less, instead transform this creature and your life total becomes 3. Then if this creature didn't transform this way, you lose the game.
        """.trimIndent(), "3/3", null, null),
        face("Unyielding Warden", null, "Creature — Angel", """
            Flying
            You have hexproof.
            Unyielding Warden's power and toughness are each equal to your life total.
            Whenever this creature attacks, double your life total.
        """.trimIndent(), "*/*", null, "W"))
    private val brute = Cards.invent("Hulking Fenbrute", "{3}{G}", "Creature — Beast", pt = "5/5")
    private val wolf = Cards.invent("Fenrun Prowler", "{2}{G}", "Creature — Wolf", pt = "4/4")
    private val drain = Cards.invent("Shared Bleeding", "{2}{B}", "Sorcery", "Each player loses 5 life.")
    private val mimic = Cards.invent("Mirrorpool Mimic", "{3}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of a creature on the battlefield.", "0/0")

    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face

    // CR 510.2, 614.1a: two attackers' combat damage is one event, so the life total is reduced once by the total (9 from 3), replaced: it
    // transforms and the life total becomes 3 (CR 119.5); one source at a time, the second damage would have found it transformed and the
    // player at -2 (CR 704.5a)
    @Test
    fun simultaneousCombatDamageIsOneReduction() = scenario {
        alice.battlefield(seraph)
        alice.life = 3
        bob.battlefield(brute, wolf)
        alice.library("Plains", "Plains")
        bob.library("Forest", "Forest")
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(brute, wolf)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        assertEquals(1, face(seraph))
        expect {
            alice.life shouldBe 3
            state.player(alice.id).lost shouldBe false
            seraph.power shouldBe 3
        }
    }

    // CR 614.1a: damage that leaves the life total above 0 isn't replaced
    @Test
    fun aReductionAboveZeroIsLost() = scenario {
        alice.battlefield(seraph)
        alice.life = 10
        bob.battlefield(brute)
        alice.library("Plains", "Plains")
        bob.library("Forest", "Forest")
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(brute)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        assertEquals(0, face(seraph))
        expect { alice.life shouldBe 5 }
    }

    // CR 119.3, 614.1a, 101.4: with three players only the controller's own life total is replaced; the others lose the life
    @Test
    fun onlyYourLifeTotalIsReplaced() = scenario(players = 3) {
        alice.battlefield(seraph, "Swamp", "Swamp", "Swamp")
        alice.hand(drain)
        alice.life = 4
        bob.life = 5
        carol.life = 7
        alice.casts(drain)
        resolveAll()
        assertEquals(1, face(seraph))
        expect {
            alice.life shouldBe 3
            carol.life shouldBe 2
            state.player(alice.id).lost shouldBe false
            state.player(bob.id).lost shouldBe true
        }
    }

    // CR 707.2, 701.27d: a copy on a one-faced card can't transform, so the life total becomes 3 and then its controller loses the game
    @Test
    fun aCopyThatCantTransformLoses() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Swamp", "Swamp", "Swamp")
        alice.hand(mimic, drain)
        alice.life = 2
        bob.battlefield(seraph)
        alice.casts(mimic)
        playOut(seraph)
        expect { mimic.power shouldBe 3 }
        alice.casts(drain)
        resolveAll()
        expect {
            alice.life shouldBe 3
            state.player(alice.id).lost shouldBe true
        }
    }
}
