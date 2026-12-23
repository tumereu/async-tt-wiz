package arcanum.engine.sets.rna

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/** RNA chunk 07a, played: a draw for an opponent's creature becoming tapped for a cost or by an ability, not as it's declared as an attacker
 * and not for your own; coin flips until one is lost, a hasty token copy for each one won, exiled at the next end step; the next adapt of
 * one creature this turn as though it had no +1/+1 counters, used up by it; growth counters for the +1/+1 counters each of your creatures
 * gets, as it enters too; and any number of +1/+1 counters removed from among your creatures for twice that many.
 * Dovin's Dismissal and Macabre Mockery are mechanically the same as tested cards (a target put on top of its owner's library, a creature card
 * put onto the battlefield from a graveyard and sacrificed at the next end step). */
class RnaChunk07aEffectsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val growth = CounterKind.Named("growth")
    private val circle = Cards.invent("Rna07a Candor Ring", "{2}{U}", "Enchantment", """
        Whenever a creature an opponent controls becomes tapped, if it isn't being declared as an attacker, you may draw a card.
        {4}{U}: Tap target creature without flying.
    """)
    private val keeper = Cards.invent("Rna07a Toll Keeper", "{1}{W}", "Creature — Human Advisor", "{T}: You gain 1 life.", "1/1")
    private val raider = Cards.invent("Rna07a Ridge Raider", "{1}{R}", "Creature — Goblin Warrior", "", "2/2")
    private val march = Cards.invent("Rna07a Looking-Glass Parade", "{5}{R}", "Enchantment",
        "Whenever a nontoken creature you control enters, flip a coin until you lose a flip. For each flip you won, create a token that's a copy of that " +
            "creature. Those tokens gain haste. Exile them at the beginning of the next end step.")
    private val familiar = Cards.invent("Rna07a Gene-Splicer's Pet", "{G}{U}", "Creature — Mutant", """
        Activated abilities of creatures you control cost {2} less to activate. This effect can't reduce the mana in that cost to less than one mana.
        {T}: The next time target creature adapts this turn, it adapts as though it had no +1/+1 counters on it.
    """, "2/2")
    private val mutant = Cards.invent("Rna07a Vat-Grown Brute", "{2}{G}", "Creature — Mutant", """
        {2}{G}: Adapt 2. (If this creature has no +1/+1 counters on it, put two +1/+1 counters on it.)
    """, "2/2")
    private val otherMutant = Cards.invent("Rna07a Vat-Grown Runt", "{1}{G}", "Creature — Mutant", """
        {2}{G}: Adapt 1. (If this creature has no +1/+1 counters on it, put a +1/+1 counter on it.)
    """, "1/1")
    private val ascendancy = Cards.invent("Rna07a Growth Vat Dominion", "{G}{U}", "Enchantment", """
        {1}{G}{U}: Put a +1/+1 counter on target creature you control.
        Whenever one or more +1/+1 counters are put on a creature you control, put that many growth counters on this enchantment.
        At the beginning of your upkeep, if this enchantment has twenty or more growth counters on it, you win the game.
    """)
    private val rite = Cards.invent("Rna07a Rite of Swelling", "{1}{G}", "Instant", "Put two +1/+1 counters on each creature you control.")
    private val graft = Cards.invent("Rna07a Swelling Graft", "{G}", "Instant", "Put a +1/+1 counter on target creature.")
    private val hatchling = Cards.invent("Rna07a Brood Hatchling", "{1}{G}", "Creature — Frog", "This creature enters with three +1/+1 counters on it.", "0/0")
    private val lizrog = Cards.invent("Rna07a Bounding Toadlizard", "{3}{G}{U}", "Creature — Frog Lizard", """
        Trample
        When this creature enters, you may remove any number of +1/+1 counters from among creatures you control. If you do, put twice that many +1/+1 counters on this creature.
    """, "3/3")
    private val elk = Cards.invent("Rna07a Mossback Elk", "{2}{G}", "Creature — Elk", "", "2/2")
    private val boar = Cards.invent("Rna07a Thicket Boar", "{1}{G}", "Creature — Boar", "", "2/2")

    private fun Scenario.tappedOf(player: ScenarioPlayer): Int =
        state.battlefield.count { state.obj(it)?.tapped == true && state.obj(it)?.controller == player.id }

    // CR 603.2, 602.2b: bob's creature tapped to pay its own ability's cost triggers alice's enchantment (an opponent's creature);
    // CR 508.1f, 603.4: the creature bob then declares as an attacker becomes tapped without triggering it (3 players: it attacks carol)
    @Test
    fun drawsForACostTapButNotForAnAttack() = scenario(players = 3) {
        alice.battlefield(circle)
        alice.library("Island", "Island")
        bob.battlefield(keeper, raider)
        turn(number = 2, active = bob)
        bob.activates(keeper)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        may(true)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            bob.life shouldBe 21
        }
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(raider, defender = "carol")
        expect {
            raider.tapped shouldBe true
            stack.size shouldBe 0
            alice.hand.size shouldBe 1
        }
    }

    // CR 603.2: carol's creature tapped by alice's own ability triggers it; alice's own creature tapped for its cost doesn't (not an opponent's)
    @Test
    fun drawsWhenItTapsAnOpponentsCreatureNotForOwnCreature() = scenario(players = 3) {
        alice.battlefield(circle, keeper, "Island", "Island", "Island", "Island", "Island")
        alice.library("Island", "Island")
        carol.battlefield(raider)
        alice.activates(keeper)
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.hand.size shouldBe 0
        }
        alice.activates(circle, target = raider)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            raider.tapped shouldBe true
            alice.hand.size shouldBe 1
        }
    }

    // CR 705.2: two flips won, then one lost: two token copies of the creature, entering at once with haste (CR 707.2, 611.2a), and exiled
    // at the next end step while the creature stays (CR 603.7); the tokens, not nontoken, don't trigger it again
    @Test
    fun twoWonFlipsMakeTwoHastyCopiesExiledAtEndStep() = scenario {
        alice.battlefield(march, "Mountain", "Mountain")
        alice.hand(raider)
        random(Answer.CoinFlip(true), Answer.CoinFlip(true), Answer.CoinFlip(false))
        alice.casts(raider)
        resolveAll()
        val copies = tokens(raider)
        assertEquals(2, copies.size)
        val original = state.battlefield.first { id -> state.obj(id)?.let { !it.token && nameOf(it) == raider } == true }
        expect {
            copies.forEach { CardRef(it, "copy") hasKeyword Keyword.Haste.kind }
            CardRef(original, "original") lacksKeyword Keyword.Haste.kind
            alice.battlefield.names.count { it == raider } shouldBe 3
        }
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(0, tokens(raider).size)
        expect { alice.battlefield has raider }
    }

    // CR 705.2: the first flip lost: no flip won, no token
    @Test
    fun firstFlipLostMakesNoCopy() = scenario {
        alice.battlefield(march, "Mountain", "Mountain")
        alice.hand(raider)
        random(Answer.CoinFlip(false))
        alice.casts(raider)
        resolveAll()
        assertEquals(0, tokens(raider).size)
        expect { alice.battlefield.names.count { it == raider } shouldBe 1 }
    }

    // CR 701.46a: with the effect, the creature with a +1/+1 counter adapts anyway (two more counters); its next adapt is a plain one again (the
    // effect is used up) and another creature's adapt never had it; CR 602.2b, 601.2f: each adapt costs {G}, {2} less
    @Test
    fun nextAdaptAsThoughNoCountersOnce() = scenario {
        alice.battlefield(mutant, otherMutant, counters = listOf(p1p1 to 1))
        alice.battlefield(familiar, "Forest", "Forest", "Forest")
        alice.activates(familiar, target = mutant)
        resolveAll()
        alice.activates(otherMutant)
        resolveAll()
        alice.activates(mutant)
        resolveAll()
        expect {
            mutant.counters(p1p1) shouldBe 3
            otherMutant.counters(p1p1) shouldBe 1
        }
        // the familiar and one Forest for each adapt
        assertEquals(3, tappedOf(alice))
        alice.activates(mutant)
        resolveAll()
        expect { mutant.counters(p1p1) shouldBe 3 }
        assertEquals(4, tappedOf(alice))
    }

    // CR 122.6, 603.2c: one counter from its ability gives one growth counter; two on each of two creatures at once trigger it once for each,
    // two each; a creature entering with three gives three; counters on an opponent's creature give none
    @Test
    fun growthCountersForEachCreaturesCounters() = scenario {
        alice.battlefield(ascendancy, elk, boar, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Island")
        alice.hand(rite, hatchling, graft)
        bob.battlefield(raider)
        alice.activates(ascendancy, target = elk)
        resolveAll()
        expect { ascendancy.counters(growth) shouldBe 1 }
        alice.casts(rite)
        resolveAll()
        expect {
            elk.counters(p1p1) shouldBe 3
            boar.counters(p1p1) shouldBe 2
            ascendancy.counters(growth) shouldBe 5
        }
        alice.casts(hatchling)
        resolveAll()
        expect {
            hatchling.counters(p1p1) shouldBe 3
            ascendancy.counters(growth) shouldBe 8
        }
        alice.casts(graft, target = raider)
        resolveAll()
        expect {
            raider.counters(p1p1) shouldBe 1
            ascendancy.counters(growth) shouldBe 8
        }
    }

    // CR 608.2d: how many is chosen from the counters on alice's creatures only (3, not bob's); all three removed, so no counter to pick;
    // CR 608.2c: twice that many on it
    @Test
    fun removesAllOfThemForTwiceThatMany() = scenario {
        alice.battlefield(elk, counters = listOf(p1p1 to 2))
        alice.battlefield(boar, counters = listOf(p1p1 to 1))
        alice.battlefield("Forest", "Forest", "Forest", "Island", "Island")
        alice.hand(lizrog)
        bob.battlefield(raider, counters = listOf(p1p1 to 3))
        alice.casts(lizrog)
        resolveAll()
        val number = decision<Decision.ChooseNumber>()
        assertEquals(0, number.min)
        assertEquals(3, number.max)
        answer(Answer.Number(3))
        resolveAll()
        expect {
            lizrog.counters(p1p1) shouldBe 6
            elk.counters(p1p1) shouldBe 0
            boar.counters(p1p1) shouldBe 0
            raider.counters(p1p1) shouldBe 3
        }
    }

    // CR 608.2d: two of three, each counter picked: both from the elk; four on it
    @Test
    fun removesTwoPickedCounters() = scenario {
        alice.battlefield(elk, counters = listOf(p1p1 to 2))
        alice.battlefield(boar, counters = listOf(p1p1 to 1))
        alice.battlefield("Forest", "Forest", "Forest", "Island", "Island")
        alice.hand(lizrog)
        alice.casts(lizrog)
        resolveAll()
        answer(Answer.Number(2))
        repeat(2) {
            val pick = decision<Decision.ChooseOption>()
            answer(Answer.Option(pick.options.first { it.startsWith(elk) }))
        }
        resolveAll()
        expect {
            lizrog.counters(p1p1) shouldBe 4
            elk.counters(p1p1) shouldBe 0
            boar.counters(p1p1) shouldBe 1
        }
    }

    // CR 608.2c: none removed is not doing it: no counter on it
    @Test
    fun removingNoneAddsNothing() = scenario {
        alice.battlefield(elk, counters = listOf(p1p1 to 2))
        alice.battlefield("Forest", "Forest", "Forest", "Island", "Island")
        alice.hand(lizrog)
        alice.casts(lizrog)
        resolveAll()
        answer(Answer.Number(0))
        resolveAll()
        expect {
            lizrog.counters(p1p1) shouldBe 0
            elk.counters(p1p1) shouldBe 2
        }
    }
}
