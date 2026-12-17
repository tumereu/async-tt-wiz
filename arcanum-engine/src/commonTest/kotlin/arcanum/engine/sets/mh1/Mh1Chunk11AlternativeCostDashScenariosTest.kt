package arcanum.engine.sets.mh1

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertFails

/** MH1 chunk 11, played: an alternative cost usable only when it's not your turn (3 players), and dash with an attack trigger. */
class Mh1Chunk11AlternativeCostDashScenariosTest {
    private val negation = Cards.invent("Hush of Refusal", "{1}{U}{U}", "Instant", """
        If it's not your turn, you may exile a blue card from your hand rather than pay this spell's mana cost.
        Counter target noncreature spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.
    """.trimIndent())
    private val wisp = Cards.invent("Azure Wisp", "{U}", "Creature — Spirit", "", "1/1")
    private val pair = Cards.invent("Draw Pair", "{U}", "Instant", "Draw two cards.")
    private val ambusher = Cards.invent("Quickdash Elf", "{1}{G}", "Creature — Elf Berserker", """
        Dash {1}{G} (You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)
        Whenever this creature attacks, target creature you control gets +1/+1 until end of turn.
    """.trimIndent(), "2/1")

    // CR 118.9, 118.9c, 701.5: exiling a blue card from hand instead of the mana cost on another player's turn; the countered spell is exiled
    @Test
    fun negationIsFreeOnAnotherPlayersTurnAndExilesTheSpell() = scenario(players = 3) {
        alice.hand(negation, wisp)
        bob.battlefield("Island")
        bob.hand(pair)
        turn(number = 2, active = bob)
        bob.casts(pair)
        bob.passes()
        carol.passes()
        alice.casts(negation, target = pair, way = ownAlternative(negation), choosing = listOf(wisp))
        resolveAll()
        expect {
            alice.exile has wisp
            bob.exile has pair
            bob.graveyard lacks pair
        }
    }

    // CR 118.9: the alternative cost is not available on your own turn
    @Test
    fun negationAlternativeCostIsRefusedOnYourOwnTurn() = scenario {
        alice.battlefield("Island")
        alice.hand(negation, wisp, pair)
        alice.casts(pair)
        assertFails { alice.casts(negation, target = pair, way = ownAlternative(negation), choosing = listOf(wisp)) }
    }

    // CR 702.109a, 508.1: a dashed creature has haste, its attack trigger targets, and it returns to hand at the end step
    @Test
    fun dashedCreatureAttacksTriggersAndReturnsToHand() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(ambusher)
        alice.library("Forest", "Forest")
        bob.library("Island", "Island")
        alice.casts(ambusher, way = alternativeOf(ambusher, Keyword.Dash.Kind))
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ambusher)
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 17 }
        advanceTo(TurnStep.End)
        allPass()
        expect { alice.hand has ambusher }
    }
}
