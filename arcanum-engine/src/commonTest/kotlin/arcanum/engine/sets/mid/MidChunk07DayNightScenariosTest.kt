package arcanum.engine.sets.mid

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.query.Evaluator
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.eoe.pay
import arcanum.engine.state.GameStatus
import kotlin.test.Test
import kotlin.test.assertEquals

/** MID chunk 07: day and night without daybound: it becomes day as a card enters when it's neither (CR 732.1), "Whenever day becomes
 * night or night becomes day" (CR 732.1a), a graveyard return on that change, and an artifact that switches the designation. */
class MidChunk07DayNightScenariosTest {
    private val enters = "If it's neither day nor night, it becomes day as this creature enters."
    private val changes = "Whenever day becomes night or night becomes day"
    private val wrecker = Cards.invent("Cinderhorn Wrecker", "{2}{R}", "Creature — Devil", """
        Menace
        $enters
        $changes, this creature deals 1 damage to each opponent.
    """, "2/3")
    private val scholar = Cards.invent("Skyvault Scholar", "{3}{U}", "Creature — Human Wizard", """
        $enters
        $changes, draw a card.
    """, "2/3")
    private val firebird = Cards.invent("Duskflare Firebird", "{2}{R}{R}", "Creature — Phoenix", """
        Flying
        $enters
        $changes, you may pay {1}{R}. If you do, return this card from your graveyard to the battlefield tapped.
    """, "4/2")
    private val orrery = Cards.invent("The Orrery of Hours", "{3}", "Legendary Artifact", """
        If it's neither day nor night, it becomes day as The Orrery of Hours enters.
        {T}: Add one mana of any color.
        {3}, {T}: If it's night, it becomes day. Otherwise, it becomes night. Activate only as a sorcery.
        $changes, you gain 1 life. You may draw a card. If you do, discard a card.
    """)

    private fun Scenario.dayNight() = arcanum.engine.turn.DayNight.of(state)

    /** The game gets a designation without "day becomes night" or "night becomes day" (from neither, CR 732.1a). */
    private fun Scenario.startAs(night: Boolean) = change(Change.GameStatusChanged(null, GameStatus.DayNight(night = night)))

    // CR 614.12, 732.1: it becomes day as the creature enters; from neither that isn't "night becomes day" (CR 732.1a), so nothing triggers.
    // CR 732.2a: Alice cast a spell in her turn, so it stays day in Bob's; Bob cast none, so it becomes night as Carol's turn begins, and the
    // trigger deals 1 damage to each opponent (CR 120.3), both of them
    @Test
    fun becomesDayAsItEntersAndDamagesEachOpponentWhenNightFalls() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(wrecker)
        players.forEach { it.library("Island", "Island", "Island") }
        assertEquals(0, dayNight())
        alice.casts(wrecker)
        resolveAll()
        assertEquals(Evaluator.DAY, dayNight())
        expect {
            wrecker.zone shouldBe Zone.Battlefield
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(Evaluator.DAY, dayNight())
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(Evaluator.NIGHT, dayNight())
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 732.1: at night the condition is false, so it stays night and nothing triggers (no "night becomes day")
    @Test
    fun staysNightWhenItEntersAtNight() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(scholar)
        alice.library("Island", "Island")
        startAs(night = true)
        alice.casts(scholar)
        resolveAll()
        assertEquals(Evaluator.NIGHT, dayNight())
        expect {
            scholar.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 0
        }
    }

    // CR 732.2a, 732.1a: Alice casts no spell, so day becomes night as Bob's turn begins; CR 113.6m: the return works from the graveyard;
    // paid {1}{R}, the card returns tapped (CR 400.7)
    @Test
    fun firebirdReturnsFromTheGraveyardWhenNightFalls() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.graveyard(firebird)
        players.forEach { it.library("Island", "Island") }
        startAs(night = false)
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        may(true)
        pay()
        resolveAll()
        assertEquals(Evaluator.NIGHT, dayNight())
        expect {
            firebird.zone shouldBe Zone.Battlefield
            firebird.tapped shouldBe true
        }
    }

    // CR 732.1: from neither the artifact's "Otherwise" makes it night, which isn't "day becomes night" (CR 732.1a): no trigger
    @Test
    fun orreryMakesItNightFromNeitherWithoutTriggering() = scenario {
        alice.battlefield(orrery, "Plains", "Plains", "Plains")
        alice.library("Island", "Island")
        alice.activates(orrery, ability = 1)
        resolveAll()
        assertEquals(Evaluator.NIGHT, dayNight())
        expect { alice.life shouldBe 20 }
    }

    // CR 732.1a: day becomes night, so its trigger gains 1 life; CR 608.2c: Alice draws, so she discards a card
    @Test
    fun orrerySwitchesDayToNightAndLoots() = scenario {
        alice.battlefield(orrery, "Plains", "Plains", "Plains")
        alice.hand("Mountain")
        alice.library("Island", "Island")
        startAs(night = false)
        alice.activates(orrery, ability = 1)
        resolveAll()
        assertEquals(Evaluator.NIGHT, dayNight())
        may(true)
        decision<Decision.ChooseObjects>()
        answer(Answer.Objects(listOf(card("Mountain"))))
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.hand has "Island"
            alice.graveyard has "Mountain"
        }
    }
}
