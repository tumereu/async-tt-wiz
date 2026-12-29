package arcanum.engine.sets.frf

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** FRF chunk 06: a creature taken for a turn only if you pay, Dragons attacking different players, a spell for attacking or nonattacking creatures, and a
 * creature that becomes more step by step. */
class FrfChunk06EffectsUntilEndOfTurnScenariosTest {
    private val yevka = Cards.invent("Yevka Dragonclaw", "{2}{G}", "Legendary Creature — Human Warrior",
        "Trample\nAt the beginning of combat on your turn, you may pay {1}{U/R}{U/R}. If you do, gain control of target creature an opponent controls with power " +
            "less than Yevka Dragonclaw's power until end of turn, untap that creature, and it gains haste until end of turn.", "4/2")
    private val velumgar = Cards.invent("Velumgar, the Drifting Death", "{4}{U}{B}", "Legendary Creature — Dragon",
        "Flying, hexproof\nWhenever a Dragon you control attacks, creatures defending player controls get -1/-1 until end of turn.", "3/7")
    private val instincts = Cards.invent("Merciless Instincts", "{2}{G}", "Instant",
        "Choose one —\n• Target nonattacking creature gains reach and deathtouch until end of turn. Untap it.\n" +
            "• Target attacking creature gets +2/+2 and gains trample until end of turn.")
    private val warden = Cards.invent("Warden of the Eldest Tree", "{G}", "Creature — Human",
        "{1}{W/B}: This creature becomes a Human Warrior with base power and toughness 3/3.\n" +
            "{2}{W/B}{W/B}: If this creature is a Warrior, it becomes a Human Spirit Warrior with trample and lifelink.\n" +
            "{3}{W/B}{W/B}{W/B}: If this creature is a Spirit, put five +1/+1 counters on it.", "1/1")
    private val wither = Cards.invent("Frf06 Wither", "{0}", "Instant", "Target creature gets -2/-0 until end of turn.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.tappedMountains(): Int = (0..2).count { state.objOrThrow(card("Mountain", it)).tapped }

    // ---- Yevka Dragonclaw

    /** Alice's combat begins: Yevka (4/2) sees bob's tapped ogre (3/3) and carol's bear (2/2), not carol's wyrm (4/4); alice takes the ogre as the target. */
    private fun Scenario.yevkaTargetsTheOgre() {
        alice.battlefield(*lands("Mountain", 3), yevka, Plain.elf)
        bob.battlefield(Plain.ogre, tapped = true)
        bob.hand(wither)
        carol.battlefield(Plain.bear, Plain.dragon)
        listOf(alice, bob, carol).forEach { it.library("Island", "Island") }
        advanceTo(TurnStep.BeginningOfCombat)
        assertEquals(setOf(target(Plain.ogre), target(Plain.bear)), decision<Decision.Targets>().options.toSet())
        targets(Plain.ogre)
    }

    // CR 603.3d, 118.12, 613.1b, 514.2: paid as it resolves; the ogre untaps, can attack at once and goes back at end of turn
    @Test
    fun yevkaTakesACreatureIfYouPay() = scenario(players = 3) {
        yevkaTargetsTheOgre()
        assertEquals(0, tappedMountains())
        allPass()
        decision<Decision.May>()
        playOut()
        assertEquals(3, tappedMountains())
        expect {
            Plain.ogre.controller shouldBe alice.id
            Plain.ogre.tapped shouldBe false
            Plain.ogre hasKeyword Keyword.Haste
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre, defender = "bob")
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 17; Plain.ogre.controller shouldBe alice.id }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { Plain.ogre.controller shouldBe bob.id; Plain.ogre lacksKeyword Keyword.Haste }
    }

    // CR 603.5, 118.12: the payment is optional though the trigger has its target: nothing is paid and nothing happens
    @Test
    fun yevkaTakesNothingIfYouDecline() = scenario(players = 3) {
        yevkaTargetsTheOgre()
        allPass()
        decision<Decision.May>()
        answer(Answer.YesNo(false))
        assertEquals(0, tappedMountains())
        expect {
            stack.isEmpty()
            Plain.ogre.controller shouldBe bob.id
            Plain.ogre.tapped shouldBe true
            Plain.ogre lacksKeyword Keyword.Haste
        }
    }

    // CR 608.2b: its power isn't less than Yevka's any more as the ability would resolve: no payment is asked
    @Test
    fun yevkasTargetIsCheckedAgainWithHerPower() = scenario(players = 3) {
        yevkaTargetsTheOgre()
        alice.passes()
        bob.casts(wither, target = yevka)
        allPass()
        expect { yevka.power shouldBe 2; stack.size shouldBe 1 }
        allPass()
        assertEquals(null, pending)
        assertEquals(0, tappedMountains())
        expect { stack.isEmpty(); Plain.ogre.controller shouldBe bob.id }
    }

    // ---- Velumgar, the Drifting Death

    // CR 508.5, 802.2a, 508.3a: a trigger for each Dragon, each for the player that Dragon attacks; CR 611.2c: only creatures there as it resolves
    @Test
    fun eachDragonWeakensTheCreaturesOfThePlayerItAttacks() = scenario(players = 3) {
        alice.battlefield(velumgar, Plain.dragon, Plain.elf)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.giant, Plain.turtle)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(velumgar), TargetRef.Player(bob.id)), Attack(card(Plain.dragon), TargetRef.Player(carol.id)))))
        (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) }
        assertEquals(2, state.stack.size)
        playOut()
        expect {
            Plain.ogre.power shouldBe 2
            Plain.ogre.toughness shouldBe 2
            Plain.giant.power shouldBe 4
            Plain.giant.toughness shouldBe 4
            Plain.turtle.toughness shouldBe 3
            Plain.elf.power shouldBe 1
            Plain.dragon.power shouldBe 4
        }
    }

    // ---- Merciless Instincts

    // CR 508.1k, 700.2a: in combat the attackers are targets for the second mode only, every other creature for the first
    @Test
    fun instinctsForAttackersOrForTheOthers() = scenario {
        alice.battlefield(*lands("Forest", 6), Plain.bear)
        alice.battlefield(Plain.elf, tapped = true)
        bob.battlefield(Plain.ogre, Plain.turtle)
        alice.hand(instincts, instincts)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        alice.casts(instincts, modes = listOf(0))
        assertEquals(setOf(target(Plain.elf), target(Plain.ogre), target(Plain.turtle)), decision<Decision.Targets>().options.toSet())
        targets(Plain.elf)
        playOut()
        expect {
            Plain.elf.tapped shouldBe false
            Plain.elf hasKeyword Keyword.Reach
            Plain.elf hasKeyword Keyword.Deathtouch
        }
        alice.casts(instincts, modes = listOf(1))
        playOut(Plain.bear)
        expect {
            Plain.bear.power shouldBe 4
            Plain.bear hasKeyword Keyword.Trample
            Plain.bear.tapped shouldBe true
            Plain.ogre.power shouldBe 3
        }
    }

    // ---- Warden of the Eldest Tree

    // CR 608.2c, 205.1a, 611.2a, 613.7: each step only after the one before; the types are replaced, the keywords and the size stay
    @Test
    fun wardenGrowsStepByStep() = scenario {
        alice.battlefield(*lands("Plains", 24), warden)
        activateWarden(1)
        activateWarden(2)
        expect { warden.power shouldBe 1; warden lacksKeyword Keyword.Lifelink; warden.subtypes shouldBe listOf(Subtype("Human")) }
        activateWarden(0)
        expect { warden.power shouldBe 3; warden.subtypes shouldBe listOf("Human", "Warrior").map { Subtype(it) } }
        activateWarden(1)
        expect {
            warden.power shouldBe 3
            warden.subtypes shouldBe listOf("Human", "Spirit", "Warrior").map { Subtype(it) }
            warden hasKeyword Keyword.Trample
            warden hasKeyword Keyword.Lifelink
        }
        activateWarden(2)
        expect { warden.counters(p1p1) shouldBe 5; warden.power shouldBe 8 }
        // the first again: a Human Warrior, no Spirit any more, with the keywords and the counters it has
        activateWarden(0)
        expect {
            warden.power shouldBe 8
            warden.subtypes shouldBe listOf("Human", "Warrior").map { Subtype(it) }
            warden hasKeyword Keyword.Lifelink
        }
        activateWarden(2)
        expect { warden.counters(p1p1) shouldBe 5 }
    }

    private fun Scenario.activateWarden(ability: Int) {
        alice.activates(warden, ability = ability)
        playOut()
    }
}
