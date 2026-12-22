package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** GRN chunk 07, played: convoke (CR 702.51a) paying colored mana with creatures of that color, summoning-sick creatures convoking, a
 * colorless creature paying only generic mana, an attacking creature and a blocking creature tapped for convoke at instant speed, X paid
 * by convoke on an opponent's turn and counted for "enters with X counters". The creatures that convoked a permanent getting counters and
 * convoke with X searches are played by MOM and RVR. The cards are invented, with the real cards' oracle text. */
class GrnChunk07ConvokeScenariosTest {
    private val convoke = "Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)"
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val centaur = Cards.invent("Silvermane Centaur", "{3}{G}{W}", "Creature — Centaur Soldier", """
        $convoke
        Vigilance
    """.trimIndent(), "4/4")
    private val boon = Cards.invent("Pack's Boon", "{2}{G}", "Instant", """
        $convoke
        Target creature gets +3/+3 until end of turn.
    """.trimIndent())
    private val stillness = Cards.invent("Moment of Stillness", "{2}{G}", "Instant", """
        $convoke
        Prevent all combat damage that would be dealt this turn.
    """.trimIndent())
    private val muster = Cards.invent("Muster of the Throngs", "{X}{G}{W}{W}", "Instant", """
        $convoke
        Create X 1/1 white Soldier creature tokens with lifelink.
    """.trimIndent())
    private val colossus = Cards.invent("Earthsoul Colossus", "{X}{G}{W}", "Creature — Elemental", """
        $convoke
        This creature enters with X +1/+1 counters on it.
    """.trimIndent(), "0/0")
    private val pup = Cards.invent("Mossling Pup", "{G}", "Creature — Wolf", "", "1/1")
    private val squire = Cards.invent("Dawnfield Squire", "{W}", "Creature — Human Soldier", "", "1/1")
    private val drudge = Cards.invent("Brass Drudge", "{2}", "Artifact Creature — Construct", "", "1/1")
    private val bruiser = Cards.invent("Thornback Bruiser", "{1}{G}", "Creature — Beast", "", "3/3")

    // CR 702.51a: a green creature pays {G}, a white one {W}; CR 302.6: convoke isn't a {T} cost, so creatures that came under Alice's
    // control this turn may convoke
    @Test
    fun summoningSickCreaturesPayTheColoredManaOfTheirColor() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.battlefield(pup, squire, sick = true)
        alice.hand(centaur)
        alice.casts(centaur, paying = listOf("Swamp", "Swamp", "Swamp", pup, squire))
        resolveAll()
        expect {
            centaur.zone shouldBe Zone.Battlefield
            pup.tapped shouldBe true
            squire.tapped shouldBe true
        }
    }

    // CR 702.51a, 105.2c: a colorless creature pays only for {1}, so Swamps and a colorless creature can't pay {2}{G}
    @Test
    fun aColorlessCreatureCantPayColoredMana() = scenario {
        alice.battlefield("Swamp", "Swamp", drudge)
        alice.hand(boon)
        alice.casts(boon, target = drudge)
        expect { decision<Decision.ManaPayment>().suggestion shouldBe emptyList() }
    }

    // CR 702.51a: the attacking vigilance creature is tapped to help pay for the instant; CR 506.4: tapping doesn't remove it from
    // combat, so it deals 4 + 3 damage
    @Test
    fun anAttackingCreatureConvokesAPumpForItself() = scenario {
        alice.battlefield("Forest", "Forest", centaur)
        alice.hand(boon)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(centaur)
        alice.casts(boon, target = centaur, paying = listOf("Forest", "Forest", centaur))
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            centaur.tapped shouldBe true
            bob.life shouldBe 13
        }
    }

    // CR 702.51a: Bob taps his blocking creature to help pay; CR 615.1a, 510.2: all combat damage is prevented, to the player and to both
    // creatures (the audit's question: the empty recipient filter matches every recipient)
    @Test
    fun aBlockerConvokesAndAllCombatDamageIsPrevented() = scenario {
        alice.battlefield(centaur, squire)
        bob.battlefield("Forest", "Forest", bruiser)
        bob.hand(stillness)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(centaur, squire)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bruiser to centaur)
        alice.passes()
        bob.casts(stillness, paying = listOf("Forest", "Forest", bruiser))
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bruiser.tapped shouldBe true
            bruiser.zone shouldBe Zone.Battlefield
            centaur.view.obj?.damage shouldBe 0
            bob.life shouldBe 20
        }
    }

    // CR 702.51a, 107.3a: X = 3 on Bob's turn, paid in part by three creatures; CR 111.1: three Soldier tokens
    @Test
    fun xPaidByConvokeOnAnOpponentsTurn() = scenario {
        turn(number = 2, active = bob, step = TurnStep.End, priority = alice)
        alice.battlefield("Forest", "Plains", "Plains", pup, squire, drudge)
        alice.hand(muster)
        alice.casts(muster, x = 3, paying = listOf("Forest", "Plains", "Plains", pup, squire, drudge))
        resolveAll()
        expect {
            alice.battlefield.names.count { it == "Soldier Token" } shouldBe 3
            drudge.tapped shouldBe true
        }
    }

    // CR 107.3a, 614.1c: it enters with X counters, X being the announced 3, not the two creatures that convoked it
    @Test
    fun enteringWithXCountersCountsXNotTheConvokers() = scenario {
        alice.battlefield("Forest", "Plains", "Swamp", pup, squire)
        alice.hand(colossus)
        alice.casts(colossus, x = 3, paying = listOf("Forest", "Plains", "Swamp", pup, squire))
        resolveAll()
        expect {
            colossus.counters(p1p1) shouldBe 3
            colossus.power shouldBe 3
        }
    }
}
