package arcanum.engine.sets.eld

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertFails

/** ELD chunk 15: a combat damage trigger with any number of modes (each player discards, loses life and draws), a creature that returns from the
 * graveyard by sacrificing a Food, a tap-two-untapped-artifacts cost, and a Knight lord. */
class EldChunk15ScenariosTest {
    private val prankster = Cards.invent("Skerrick, Jester of Mischief", "{2}{B}{B}", "Legendary Creature — Faerie Rogue", """
        Flying, haste
        Whenever Skerrick deals combat damage to a player, choose any number —
        • Each player discards a card.
        • Each player loses 1 life and draws a card.
        • Each player sacrifices a creature of their choice.
    """.trimIndent(), "3/3")
    private val kitten = Cards.invent("Hearth Kitten", "{B}", "Creature — Cat", """
        When this creature enters, each opponent loses 1 life and you gain 1 life.
        Sacrifice a Food: Return this card from your graveyard to the battlefield.
    """.trimIndent(), "1/1")
    private val wyrm = Cards.invent("Gleaming Wyrm", "{4}{U}{U}", "Creature — Dragon", """
        Flying
        As long as you control four or more artifacts, this creature has hexproof.
        Tap two untapped artifacts you control: Draw a card.
    """.trimIndent(), "5/6")
    private val trinket = Cards.invent("Brass Trinket", "{1}", "Artifact", "")
    private val veteran = Cards.invent("Rallying Veteran", "{R}{W}", "Creature — Human Knight", "Other Knights you control get +1/+1.", "2/2")
    private val squire = Cards.invent("Courtly Squire", "{1}{W}", "Creature — Human Knight", "", "2/2")
    private val rival = Cards.invent("Rival Squire", "{1}{W}", "Creature — Human Knight", "", "2/2")

    private fun Scenario.go() {
        var guard = 40
        while (guard-- > 0) {
            resolveAll()
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(true))
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(d.min.coerceAtLeast(1))))
                else -> return
            }
        }
    }

    // CR 700.2 (any number of modes), 701.9 (discard), 119.3, 121.1: all three players discard their card, lose 1 life and draw a replacement
    @Test
    fun combatDamageModesDiscardAndDrawForEveryPlayer() = scenario(players = 3) {
        alice.battlefield(prankster)
        alice.hand("Swamp")
        bob.hand("Island")
        carol.hand("Forest")
        players.forEach { it.library("Mountain", "Mountain", "Mountain") }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(prankster, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        decision<Decision.Modes>()
        answer(Answer.Modes(listOf(0, 1)))
        go()
        expect {
            alice.graveyard has "Swamp"
            bob.graveyard has "Island"
            carol.graveyard has "Forest"
            alice.hand has "Mountain"
            bob.hand has "Mountain"
            carol.hand has "Mountain"
            alice.life shouldBe 19
            bob.life shouldBe 16
            carol.life shouldBe 19
        }
    }

    // CR 603.2, 602.2, 400.7, 120.3: the ability works from the graveyard; its enter trigger drains each opponent
    @Test
    fun kittenReturnsFromTheGraveyardAndDrainsEachOpponent() = scenario(players = 3) {
        alice.graveyard(kitten)
        alice.battlefield(Blb.food)
        alice.activates(kitten, choosing = listOf(Blb.food))
        go()
        expect {
            alice.battlefield has kitten
            alice.graveyard has Blb.food
            alice.life shouldBe 21
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 602.2, 701.26a: only untapped artifacts can be tapped for the cost
    @Test
    fun wyrmCostNeedsTwoUntappedArtifacts() = scenario {
        alice.battlefield(wyrm)
        alice.battlefield(trinket, tapped = true)
        alice.battlefield(trinket)
        alice.library("Island", "Island")
        assertFails { alice.activates(wyrm, choosing = listOf(trinket, trinket)) }
        expect { alice.hand lacks "Island" }
    }

    // CR 602.2, 701.26a, 121.1: two untapped artifacts are tapped, the tapped one is left alone
    @Test
    fun wyrmTapsTwoUntappedArtifactsToDraw() = scenario {
        alice.battlefield(wyrm)
        alice.battlefield(trinket, tapped = true)
        alice.battlefield(trinket, trinket)
        alice.library("Island", "Island")
        alice.activates(wyrm, choosing = listOf(trinket, trinket))
        go()
        expect { alice.hand has "Island" }
    }

    // CR 613.4c, 205.3: only other Knights you control get +1/+1, not an opponent's
    @Test
    fun veteranPumpsOtherKnightsYouControl() = scenario {
        alice.battlefield(veteran, squire)
        bob.battlefield(rival)
        expect {
            veteran.power shouldBe 2
            squire.power shouldBe 3
            squire.toughness shouldBe 3
            rival.power shouldBe 2
        }
    }
}
