package arcanum.engine.sets.kld

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test

/** Kaladesh chunk 01 in play: fabricate making two Servos an anthem pumps, an attack trigger giving the other attackers this creature's power
 * as it resolves, and an artifact's death draining the target opponent by this creature's power, as it last existed when both die at once. */
class KldChunk01FabricateScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val tender = Cards.invent("Bladegrove Tender", "{3}{G}{G}", "Creature — Elf Artificer", """
        Fabricate 2 (When this creature enters, put two +1/+1 counters on it or create two 1/1 colorless Servo artifact creature tokens.)
        Whenever this creature attacks, you may have other attacking creatures get +X/+X until end of turn, where X is this creature's power.
    """.trimIndent(), "1/1")
    private val maestro = Cards.invent("Puppetwire Maestro", "{4}{B}{B}", "Creature — Human Artificer", """
        Fabricate 3 (When this creature enters, put three +1/+1 counters on it or create three 1/1 colorless Servo artifact creature tokens.)
        Whenever an artifact you control is put into a graveyard from the battlefield, target opponent loses life equal to this creature's power.
    """.trimIndent(), "1/3")
    private val seraph = Cards.invent("Seraph of Contrivance", "{3}{W}{W}", "Creature — Angel", """
        Flying, vigilance, lifelink
        Fabricate 2 (When this creature enters, put two +1/+1 counters on it or create two 1/1 colorless Servo artifact creature tokens.)
        Other creatures you control get +1/+1.
    """.trimIndent(), "2/1")
    private val retrofitter = Cards.invent("Farsighted Retrofitter", "{2}{W}{W}", "Creature — Dwarf Artificer",
        "Fabricate 2 (When this creature enters, put two +1/+1 counters on it or create two 1/1 colorless Servo artifact creature tokens.)", "2/1")
    private val purge = Cards.invent("Kiln Purge", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")

    // CR 702.123a: fabricate 2 declined for counters makes two 1/1 Servos (one event); CR 613.4c: the Seraph's anthem makes each 2/2, not the
    // Seraph itself
    @Test
    fun seraphMakesTwoServosItsAnthemPumps() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(seraph)
        alice.casts(seraph)
        allPass()
        allPass()
        answer(Answer.YesNo(false))
        val servos = tokens("Servo Token")
        expect {
            servos.size shouldBe 2
            servos.forEach { id ->
                val servo = CardRef(id, "Servo")
                servo.power shouldBe 2
                servo.toughness shouldBe 2
            }
            seraph.power shouldBe 2
            seraph.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2d, 702.123a: the creature died before its fabricate resolved: no counter can be put on it, so even choosing the counters makes
    // the two Servos (nothing was done, so "if you don't" holds)
    @Test
    fun fabricateOfACreatureThatLeftMakesServos() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(retrofitter)
        bob.battlefield("Mountain")
        bob.hand(Plain.shock)
        alice.casts(retrofitter)
        allPass()
        alice.passes()
        bob.casts(Plain.shock, target = retrofitter)
        allPass()
        expect { retrofitter.zone shouldBe arcanum.api.Zone.Graveyard }
        allPass()
        if (pending != null) answer(Answer.YesNo(true))
        expect {
            tokens("Servo Token").size shouldBe 2
            alice.battlefield.names.count { it == "Servo Token" } shouldBe 2
        }
    }

    // CR 508.3a, 608.2d: the Tender (two +1/+1 counters, 3/3) attacks with a Bear; CR 608.2h: X is its power as the trigger resolves, fixed then
    // (a later pump of the Tender changes nothing); only the other attacking creatures get it (CR 611.2c), not the Tender or a creature at home
    @Test
    fun tenderGivesTheOtherAttackersItsPowerAsItResolves() = scenario {
        alice.battlefield(tender, counters = listOf(p1p1 to 2))
        alice.battlefield(Plain.bear, Plain.elf, "Forest")
        alice.hand(Plain.pump)
        turn(3, alice)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tender, Plain.bear)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 5
            Plain.bear.toughness shouldBe 5
            tender.power shouldBe 3
            Plain.elf.power shouldBe 1
        }
        alice.casts(Plain.pump, target = tender)
        resolveAll()
        expect {
            tender.power shouldBe 4
            Plain.bear.power shouldBe 5
        }
    }

    // CR 608.2d: declining leaves the other attackers as they are
    @Test
    fun tenderDeclined() = scenario {
        alice.battlefield(tender, Plain.bear)
        turn(3, alice)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tender, Plain.bear)
        resolveAll()
        may(false)
        resolveAll()
        expect { Plain.bear.power shouldBe 2 }
    }

    // CR 702.123a: fabricate 3 taken as counters (4/6); CR 603.2, 115.1: an artifact of Alice's put into her graveyard from the battlefield;
    // the opponent she targets (Carol, of two) loses life equal to the Maestro's power, the other opponent nothing
    @Test
    fun maestroDrainsTheTargetOpponentByItsPower() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", Plain.golem)
        alice.hand(maestro, Plain.doom)
        alice.casts(maestro)
        allPass()
        allPass()
        answer(Answer.YesNo(true))
        expect { maestro.power shouldBe 4 }
        alice.casts(Plain.doom, target = Plain.golem)
        allPass()
        targets("carol")
        resolveAll()
        expect {
            carol.life shouldBe 16
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 603.10a: the Maestro dies with the artifact creature in one destruction and still triggers; CR 113.7a, 608.2h: the loss is its power as
    // it last existed on the battlefield (three counters: 4), not the card's printed 1 in the graveyard
    @Test
    fun maestroDyingWithTheArtifactDrainsByItsLastPower() = scenario {
        alice.battlefield(maestro, counters = listOf(p1p1 to 3))
        alice.battlefield(Plain.golem, "Plains", "Plains", "Plains", "Plains")
        alice.hand(purge)
        alice.casts(purge)
        allPass()
        targetsIfAsked("bob")
        resolveAll()
        expect {
            maestro.zone shouldBe arcanum.api.Zone.Graveyard
            bob.life shouldBe 16
        }
    }
}
