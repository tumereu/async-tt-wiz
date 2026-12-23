package arcanum.engine.sets.xln

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * XLN chunk 13 in play: the audit's doubts on Fathom Fleet Cutthroat and Settle the Wreckage, played with the invented names Brinewake
 * Cutthroat and Quell the Onslaught. Rummaging Goblin's doubt (a cost span, no rules meaning) is a parser test only.
 */
class XlnChunk13AuditFindingsScenariosTest {
    private val cutthroat = Cards.invent("Brinewake Cutthroat", "{3}{B}", "Creature — Human Pirate",
        "When this creature enters, destroy target creature an opponent controls that was dealt damage this turn.", "3/3")
    private val quell = Cards.invent("Quell the Onslaught", "{2}{W}{W}", "Instant",
        "Exile all attacking creatures target player controls. That player may search their library for that many basic land cards, put those cards onto the battlefield tapped, then shuffle.")

    private val pinger = Cards.invent("Xln13 Pinger", "{1}{R}", "Creature — Goblin Shaman", "{T}: This creature deals 1 damage to any target.", "1/1")
    private val spark = Cards.invent("Xln13 Spark", "{R}", "Instant", "Xln13 Spark deals 1 damage to target creature.")
    private val rally = Cards.invent("Xln13 Rally", "{R}", "Sorcery", "Create a 1/1 red Goblin creature token with haste.")
    private val bear = Cards.invent("Xln13 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val sentry = Cards.invent("Xln13 Sentry", "{1}{W}", "Creature — Human Soldier", "", "2/2")

    // ---- Brinewake Cutthroat

    // CR 120.1, 115.1: "was dealt damage this turn" is the damage's recipient, not its source: Bob's pinger dealt 1 damage to Carol's
    // creature and was dealt none, so the trigger offers Carol's creature and Bob's sparked one, not the pinger (3 players); CR 701.8a
    @Test
    fun aCreatureThatOnlyDealtDamageIsNoTarget() = scenario(players = 3) {
        alice.battlefield("Mountain", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(spark, cutthroat)
        bob.battlefield(pinger, bear)
        carol.battlefield(sentry)
        turn(priority = bob)
        bob.activates(pinger, target = sentry)
        resolveAll()
        alice.casts(spark, target = bear)
        resolveAll()
        alice.casts(cutthroat)
        resolveAll()
        assertEquals(setOf(target(sentry), target(bear)), decision<Decision.Targets>().options.toSet())
        targets(bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            pinger.zone shouldBe Zone.Battlefield
            sentry.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Quell the Onslaught

    // CR 110.2a: the target player searches and puts the lands onto the battlefield, so they enter tapped under Bob's control, not under
    // Carol's, who cast the spell; CR 608.2h, 111.7, 704.3: "that many" counts the exiled token too, still in exile as the spell
    // resolves (3 players)
    @Test
    fun theSearcherGetsThatManyLandsTapped() = scenario(players = 3) {
        bob.battlefield("Mountain", bear)
        bob.hand(rally)
        bob.library("Forest", "Forest", "Forest")
        carol.battlefield("Plains", "Plains", "Plains", "Plains")
        carol.hand(quell)
        turn(2, active = bob)
        bob.casts(rally)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bear, "Goblin Token", defender = "alice")
        while (state.priority.holder != carol.id) passPriority()
        carol.casts(quell, target = "bob")
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        assertEquals(2, decision<Decision.ChooseObjects>().max)
        bob.chooses("Forest", "Forest")
        resolveAll()
        val forests = state.battlefield.mapNotNull { state.obj(it) }.filter { nameOf(it) == "Forest" }
        assertEquals(listOf(bob.id to true, bob.id to true), forests.map { it.controller to it.tapped })
        expect {
            bear.zone shouldBe Zone.Exile
            bob.library.size shouldBe 1
        }
    }
}
