package arcanum.engine.sets.m20

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test

/** M20 chunk 14, played: the audit's doubts on the every-hand discard (3 players), the any-colour mana and the look-at-three. Invented cards with the real cards' oracle text. */
class M20Chunk14AuditScenariosTest {
    private val savant = Cards.invent("Wyrm Savant M20c14", "{5}{R}{R}", "Creature — Dragon Wizard", """
        Flying
        Whenever this creature deals combat damage to a player, each player discards their hand, then draws seven cards.
    """.trimIndent(), "5/5")
    private val golem = Cards.invent("Prismatic Golem M20c14", "{2}", "Artifact Creature — Golem", "{2}: Add one mana of any color.", "2/1")
    private val bear = Cards.invent("Hollow Bear M20c14", "{1}{G}", "Creature — Bear", "", "2/2")
    private val burn = Cards.invent("Hue Spark M20c14", "{G}", "Instant", "Destroy target creature.")
    private val pattern = Cards.invent("Foresee Pattern M20c14", "{1}{U}", "Instant", "Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.")

    // CR 701.9a, 121.1, 101.4: with three players every hand is discarded entirely, then each draws seven
    @Test
    fun everyHandOfThreePlayersIsDiscardedThenSevenDrawn() = scenario(players = 3) {
        alice.battlefield(savant)
        alice.hand("Forest", "Island")
        bob.hand("Swamp", "Mountain", "Plains")
        carol.hand("Forest")
        alice.library(*Array(8) { "Plains" })
        bob.library(*Array(8) { "Plains" })
        carol.library(*Array(8) { "Plains" })
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(savant, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            alice.graveyard has "Island"
            bob.graveyard has "Swamp"
            bob.graveyard has "Mountain"
            carol.graveyard has "Forest"
            alice.hand.size shouldBe 7
            bob.hand.size shouldBe 7
            carol.hand.size shouldBe 7
        }
    }

    // CR 106.1b, 605.3b: the colour of the one mana is chosen as the ability resolves; it pays a coloured cost
    @Test
    fun anyColorManaPaysAGreenCost() = scenario {
        alice.battlefield(golem, "Mountain", "Mountain")
        alice.hand(burn)
        bob.battlefield(bear)
        alice.activates(golem, color = Color.Green)
        alice.casts(burn, target = bear)
        resolveAll()
        expect { alice.graveyard has burn }
    }

    // CR 701.20a, 401.4, 401.4 (any order): one of the top three goes to the hand, the other two go to the bottom in the order the player picks
    @Test
    fun oneOfTopThreeToHandRestToTheBottom() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(pattern)
        alice.library("Forest", "Swamp", "Mountain", "Plains", "Island")
        alice.casts(pattern)
        resolveAll()
        alice.chooses("Swamp")
        // "in any order": the player is asked to order the two cards going to the bottom (first on top of the pair)
        alice.chooses("Mountain", "Forest")
        resolveAll()
        expect {
            alice.hand has "Swamp"
            alice.library.names shouldBe listOf("Plains", "Island", "Mountain", "Forest")
        }
    }
}
