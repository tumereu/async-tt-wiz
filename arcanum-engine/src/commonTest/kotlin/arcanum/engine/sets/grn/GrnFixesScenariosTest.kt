package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.LtrPlain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** GRN fixes, played: a spell that targets only this creature copied for another creature you control that the spell could target, chosen
 * as the trigger resolves (its intervening "if" checked as it triggers), and X targets of a creature type chosen as the spell is cast,
 * before its targets, and checked again as it resolves. The cards are invented, with the real cards' oracle text. */
class GrnFixesScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val savant = Cards.invent("Beamfork Savant", "{U}{R}", "Creature — Vedalken Wizard",
        "Whenever you cast an instant or sorcery spell that targets only this creature, if you control one or more other creatures that spell could target, choose one of those creatures. Copy that spell. The copy targets the chosen creature.",
        "2/2")
    private val boon = Cards.invent("Lineage Boon", "{G}", "Instant", "Put a +1/+1 counter on target creature with power 2 or less.")
    private val net = Cards.invent("Choosy Net", "{X}{U}", "Sorcery", "Return X target creatures of the creature type of your choice to their owner's hand.")
    private val unravel = Cards.invent("Kinship Unravel", "{1}{B}", "Instant", "Target creature gets +3/-3 and loses all creature types until end of turn.")
    private val ranger = Cards.invent("Moss Elf Ranger", "{2}{G}", "Creature — Elf Ranger", "", "2/5")
    private val scout = Cards.invent("Elm Elf Scout", "{G}", "Creature — Elf Scout", "", "1/1")
    private val runt = Cards.invent("Cinder Goblin Runt", "{R}", "Creature — Goblin", "", "1/1")
    private val drake = Cards.invent("Mistcloak Drake", "{1}{U}", "Creature — Drake", "Shroud", "1/1")
    private val giant = Cards.invent("Towering Hillgiant", "{3}{R}", "Creature — Giant", "", "4/4")

    // CR 115.9c: the spell targets only the savant; CR 707.10d: alice's other creatures the spell could target are the ones with power 2 or less
    // that can be targeted: not the giant (power 4), not the shroud drake (CR 702.18a), not bob's or carol's creatures (not hers), not the
    // savant itself (other); she chooses the runt as the trigger resolves (CR 608.2d), and the copy (not cast, CR 707.10) targets it (CR 707.10e)
    @Test
    fun savantCopiesTheSpellForTheChosenCreatureItCouldTarget() = scenario(players = 3) {
        alice.battlefield("Forest", savant, scout, runt, drake, giant)
        bob.battlefield(LtrPlain.bear)
        carol.battlefield(LtrPlain.elf)
        alice.hand(boon)
        alice.casts(boon, target = savant)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, choice.player)
        assertEquals(setOf(card(scout), card(runt)), choice.options.toSet())
        answer(Answer.Objects(listOf(card(runt))))
        val copy = state.stack.last()
        assertEquals(listOf(TargetRef.Object(card(runt))), state.stackItems[copy]!!.targets.values.single())
        resolveAll()
        expect {
            savant.counters(p1p1) shouldBe 1
            runt.counters(p1p1) shouldBe 1
            scout.counters(p1p1) shouldBe 0
            giant.counters(p1p1) shouldBe 0
            drake.counters(p1p1) shouldBe 0
            LtrPlain.bear.counters(p1p1) shouldBe 0
            LtrPlain.elf.counters(p1p1) shouldBe 0
        }
    }

    // CR 603.4: with no other creature of hers the spell could target (the giant's power is too high, the drake has shroud), the ability
    // doesn't trigger at all: only the spell is on the Stack
    @Test
    fun savantDoesntTriggerWithoutAnotherCreatureTheSpellCouldTarget() = scenario(players = 3) {
        alice.battlefield("Forest", savant, drake, giant)
        bob.battlefield(scout)
        alice.hand(boon)
        alice.casts(boon, target = savant)
        assertEquals(1, state.stack.size)
        resolveAll()
        expect {
            savant.counters(p1p1) shouldBe 1
            scout.counters(p1p1) shouldBe 0
        }
    }

    // CR 601.2c: the creature type is chosen as the spell is cast, after X (CR 601.2b) and before the X targets, which must be of that type
    // (the Elves of bob and carol, not the Goblin); CR 115.1: two targets for X = 2, returned to their owners' hands
    @Test
    fun netChoosesTheTypeBeforeItsTargets() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        bob.battlefield(ranger, runt)
        carol.battlefield(scout)
        alice.hand(net)
        alice.casts(net, x = 2)
        assertEquals(alice.id, decision<Decision.ChooseSubtype>().player)
        answer(Answer.SubtypeChoice(Subtype("Elf")))
        assertEquals(setOf(TargetRef.Object(card(ranger)), TargetRef.Object(card(scout))), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(TargetRef.Object(card(ranger)), TargetRef.Object(card(scout)))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect {
            bob.hand has ranger
            carol.hand has scout
            bob.battlefield has runt
            alice.graveyard has net
        }
    }

    // CR 608.2b: as it resolves, a target that is no longer of the chosen type (it lost all creature types in response) is illegal and stays;
    // the other target, still an Elf, is returned
    @Test
    fun netLeavesATargetNoLongerOfTheChosenType() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        bob.battlefield(ranger, "Swamp", "Swamp")
        carol.battlefield(scout)
        alice.hand(net)
        bob.hand(unravel)
        alice.casts(net, x = 2)
        answer(Answer.SubtypeChoice(Subtype("Elf")))
        answer(Answer.Targets(listOf(TargetRef.Object(card(ranger)), TargetRef.Object(card(scout)))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        alice.passes()
        bob.casts(unravel, target = ranger)
        resolveAll()
        expect {
            ranger.zone shouldBe Zone.Battlefield
            carol.hand has scout
            alice.graveyard has net
        }
        assertTrue(view()[card(ranger)]?.characteristics?.subtypes.orEmpty().none { it.name == "Elf" })
    }
}
