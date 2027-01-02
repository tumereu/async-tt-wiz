package arcanum.engine.sets.reaudit3

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import arcanum.parser.OracleCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 3 batch 95 (push 2026-12-22): a creature put onto the battlefield blocking an attacker whose
 * planeswalker or battle was removed from combat (CR 506.3e, 506.4c), played. The cards are invented, with real cards' wordings.
 */
class Reaudit3CrFixes95ScenariosTest {
    private val loyalty = CounterKind.Loyalty
    private val lancer = Cards.invent("Dusk Lancer C95", "{4}{R}", "Creature — Human Knight", "Flanking", "5/5")
    private val shifter = Cards.invent("Mirage Shifter C95", "{2}{U}", "Creature — Illusion",
        "Whenever this creature blocks a creature, you may return this creature to its owner's hand. If you do, you may put a creature card from your hand onto the battlefield blocking that creature.",
        "1/1")
    private val golem = Cards.invent("Basalt Golem C95", "{4}", "Artifact Creature — Golem", "", "4/4")
    private val keeper = Cards.invent("Vale Keeper C95", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "4")
    private val downfall = Cards.invent("Sudden Downfall C95", "{1}{B}", "Instant", "Destroy target nonland permanent.")
    private val poach = Cards.invent("Loyalty Poached C95", "{U}", "Instant", "Gain control of target planeswalker until end of turn.")

    private val siege = Cards.inventFaces("Transform",
        OracleCard("Siege of the Basalt Gate C95", "{2}{W}", "Battle — Siege", "", defense = "5"),
        OracleCard("Basalt Gatewarden C95", null, "Creature — Spirit", "", power = "3", toughness = "3", colorIndicator = "W"),
    )

    /** The Lancer attacks Bob's planeswalker, or with [atBattle] Alice's battle that Bob protects, and the Shifter blocks it; with its trigger on the
     * Stack Carol casts [response], if any, at what is attacked, and the Shifter's trigger puts in the Golem. */
    private fun Scenario.swapAfter(response: String?, atBattle: Boolean = false) {
        val attacked = if (atBattle) siege else keeper
        alice.battlefield(lancer)
        bob.battlefield(shifter)
        if (atBattle) alice.battlefield(siege, counters = listOf(CounterKind.Defense to 5)) else bob.battlefield(keeper, counters = listOf(loyalty to 4))
        bob.hand(golem)
        carol.hand(downfall, poach)
        if (atBattle) {
            passPriority()
            decision<Decision.ChoosePlayer>()
            answer(Answer.Player(bob.id))
        }
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(lancer), TargetRef.Object(card(attacked))))))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(shifter to lancer)
        if (response != null) {
            while (state.priority.holder != carol.id) passPriority()
            carol.castsWithoutCosts(response, target = attacked)
        }
        playOut(golem)
        expect {
            bob.hand has shifter
            bob.battlefield has golem
        }
    }

    // CR 506.3e, 506.4c, 509.4a: the attacker of a planeswalker that left the battlefield or changed controller, or of a battle that left it, attacks nothing
    // any more, so the creature put in by the player who defended isn't blocking it: no flanking, no combat damage. The attacker stays blocked (CR 509.1h)
    @Test
    fun aCreatureDoesntEnterBlockingAnAttackerThatAttacksNothing() {
        for ((response, atBattle) in listOf(downfall to false, poach to false, downfall to true)) scenario(players = 3) {
            swapAfter(response, atBattle)
            assertTrue(state.combat!!.blockers.isEmpty())
            assertTrue(state.combat!!.attackers.single().blocked)
            expect { golem.power shouldBe 4 }
            advanceTo(TurnStep.EndOfCombat)
            assertEquals(0, state.objOrThrow(card(golem)).damage)
            assertEquals(0, state.objOrThrow(card(lancer)).damage)
            expect {
                golem.zone shouldBe Zone.Battlefield
                bob.life shouldBe 20
                carol.life shouldBe 20
            }
        }
    }

    // CR 506.3e, 509.4: while the planeswalker is still attacked, the creature does enter blocking, and flanking sees it (passes before the fix too)
    @Test
    fun aCreatureEntersBlockingAnAttackerOfItsControllersPlaneswalker() = scenario(players = 3) {
        swapAfter(null)
        assertEquals(listOf(card(lancer)), state.combat!!.blockers.single { it.id == card(golem) }.attackers)
        expect { golem.power shouldBe 3 }
        advanceTo(TurnStep.EndOfCombat)
        assertEquals(3, state.objOrThrow(card(lancer)).damage)
        expect {
            bob.graveyard has golem
            keeper.counters(loyalty) shouldBe 4
        }
    }
}
