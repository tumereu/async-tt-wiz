package arcanum.engine.sets.m14

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Magic 2014 chunk 03 (first part) in play: the invented names carry the oracle text of Vastwood Hydra, Voracious Wurm, Pay No Heed, Festering Newt,
 * Liliana of the Dark Realms and Guardian of the Ages.
 */
class M14Chunk03aUnreadScenariosTest {
    private val hydra = Cards.invent("Thornroot Hydra", "{X}{G}{G}", "Creature — Hydra", """
        This creature enters with X +1/+1 counters on it.
        When this creature dies, you may distribute a number of +1/+1 counters equal to the number of +1/+1 counters on this creature among any number of creatures you control.
    """, "0/0")
    private val wurm = Cards.invent("Feastfattened Wurm", "{1}{G}", "Creature — Wurm",
        "This creature enters with X +1/+1 counters on it, where X is the amount of life you've gained this turn.", "2/2")
    private val disregard = Cards.invent("Gesture of Disregard", "{W}", "Instant", "Prevent all damage a source of your choice would deal this turn.")
    private val eft = Cards.invent("Pustulent Eft", "{B}", "Creature — Salamander",
        "When this creature dies, target creature an opponent controls gets -1/-1 until end of turn. " +
            "That creature gets -4/-4 instead if you control a creature named Fenbrew Hag.", "1/1")
    private val ysmira = Cards.invent("Ysmira of the Mire", "{2}{B}{B}", "Legendary Planeswalker — Liliana", """
        [+1]: Search your library for a Swamp card, reveal it, put it into your hand, then shuffle.
        [−3]: Target creature gets +X/+X or -X/-X until end of turn, where X is the number of Swamps you control.
        [−6]: You get an emblem with "Swamps you control have '{T}: Add {B}{B}{B}{B}.'"
    """, loyalty = "3")
    private val sentinel = Cards.invent("Sentinel of Forgotten Ages", "{7}", "Artifact Creature — Golem", """
        Defender (This creature can't attack.)
        When a creature attacks you or a planeswalker you control, if this creature has defender, it loses defender and gains trample.
    """, "7/7")

    private val hag = Cards.invent("Fenbrew Hag", "{3}{B}", "Creature — Human Warlock",
        "{2}, {T}: Search your library for a card named Pustulent Eft or Seething Cauldron, put it onto the battlefield tapped, then shuffle.", "1/3")
    private val whelp = Cards.invent("Bramble Whelp", "{G}", "Creature — Bear", "", "2/2")
    private val doe = Cards.invent("Veiled Doe", "{G}", "Creature — Elk", "Hexproof", "1/1")
    private val trampler = Cards.invent("Tusked Trampler", "{3}{G}", "Creature — Boar", "", "5/5")
    private val adept = Cards.invent("Emberfling Adept", "{R}", "Creature — Human Wizard", "{0}: This creature deals 1 damage to any target.", "3/3")
    private val lance = Cards.invent("Emberlance", "{R}", "Instant", "Emberlance deals 3 damage to any target.")
    private val strike = Cards.invent("Rotting Strike", "{B}", "Instant", "Destroy target creature.")
    private val collapse = Cards.invent("Sudden Subsidence", "{R}", "Instant", "Destroy target land.")
    private val sip = Cards.invent("Sip of Dew", "{W}", "Instant", "You gain 2 life.")
    private val toll = Cards.invent("Sour Levy", "{B}", "Instant", "You lose 3 life.")
    private val usher = Cards.invent("Beckon the Burrow", "{G}", "Sorcery", "You may put a creature card from your hand onto the battlefield.")
    private val tarn = Cards.invent("Tranquil Fen", null, "Land — Swamp Forest")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Players pass priority until [step] of the next turn, [Scenario.advanceTo] the turn's end first. */
    private fun Scenario.nextTurn(step: TurnStep) = advanceTo(step, turn = state.turn.number + 1)

    // ---- Thornroot Hydra (Vastwood Hydra)

    // CR 603.10a, 608.2h: as many counters as it had; CR 608.2d, 115.10a: chosen as it resolves, no targets, one or more each
    @Test
    fun hydraPassesItsCountersOn() = scenario {
        alice.battlefield(hydra, counters = listOf(p1p1 to 3))
        alice.battlefield(whelp, doe)
        bob.battlefield(trampler)
        bob.hand(strike)
        bob.castsWithoutCosts(strike, target = hydra)
        resolveAll()
        may(true)
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(whelp), card(doe)), asked.options.toSet())
        assertEquals(1, asked.min)
        alice.chooses(whelp, doe)
        assertEquals(3, decision<Decision.Divide>().amount)
        answer(Answer.Division(listOf(Share(target(whelp), 1), Share(target(doe), 2))))
        resolveAll()
        expect {
            alice.graveyard has hydra
            whelp.counters(p1p1) shouldBe 1
            doe.counters(p1p1) shouldBe 2
        }
    }

    // CR 608.2d: no more creatures than counters
    @Test
    fun hydraWithOneCounterFeedsOneCreature() = scenario {
        alice.battlefield(hydra, counters = listOf(p1p1 to 1))
        alice.battlefield(whelp, doe)
        alice.hand(strike)
        alice.castsWithoutCosts(strike, target = hydra)
        resolveAll()
        may(true)
        assertEquals(1, decision<Decision.ChooseObjects>().max)
        alice.chooses(doe)
        resolveAll()
        expect {
            whelp.counters(p1p1) shouldBe 0
            doe.counters(p1p1) shouldBe 1
        }
    }

    // "you may": declined, nobody gets any
    @Test
    fun hydraNeedNotPassThemOn() = scenario {
        alice.battlefield(hydra, counters = listOf(p1p1 to 2))
        alice.battlefield(whelp)
        alice.hand(strike)
        alice.castsWithoutCosts(strike, target = hydra)
        resolveAll()
        may(false)
        resolveAll()
        expect { whelp.counters(p1p1) shouldBe 0 }
    }

    // CR 614.1c, 704.5f: X is 0: a 0/0 that dies with nothing to pass on
    @Test
    fun hydraForNothing() = scenario {
        alice.battlefield("Forest", "Forest", whelp)
        alice.hand(hydra)
        alice.casts(hydra, x = 0)
        playOut()
        assertNull(pending)
        expect {
            alice.graveyard has hydra
            whelp.counters(p1p1) shouldBe 0
        }
    }

    // ---- Feastfattened Wurm (Voracious Wurm)

    // CR 119.3, 614.1c: each gain counts and no loss does, also when it isn't cast; only its controller's gains
    @Test
    fun wurmCountsAllLifeGained() {
        for (cast in listOf(true, false)) scenario(players = 3) {
            alice.hand(sip, sip, toll, wurm, usher)
            bob.hand(sip)
            for (spell in listOf(sip, sip, toll)) { alice.castsWithoutCosts(spell); resolveAll() }
            bob.castsWithoutCosts(sip)
            resolveAll()
            alice.castsWithoutCosts(if (cast) wurm else usher)
            playOut(wurm)
            expect {
                wurm.counters(p1p1) shouldBe 4
                wurm.power shouldBe 6
            }
        }
    }

    // CR 614.1c: life gained after it entered, or on an earlier turn, doesn't count
    @Test
    fun wurmWithoutLifeGained() = scenario {
        repeat(3) { alice.library("Forest"); bob.library("Forest") }
        alice.hand(sip, sip, wurm)
        alice.castsWithoutCosts(sip)
        resolveAll()
        nextTurn(TurnStep.PrecombatMain)
        alice.castsWithoutCosts(wurm)
        resolveAll()
        alice.castsWithoutCosts(sip)
        resolveAll()
        expect { wurm.counters(p1p1) shouldBe 0 }
    }

    // ---- Gesture of Disregard (Pay No Heed)

    // CR 609.7a, 615.3: every damage of the chosen creature this turn, combat or not, to whoever; another source's is dealt
    @Test
    fun disregardedCreatureDealsNoDamageAllTurn() = scenario(players = 3) {
        alice.battlefield(adept, trampler)
        carol.hand(disregard)
        carol.battlefield(eft)
        carol.castsWithoutCosts(disregard)
        resolve()
        carol.chooses(adept)
        for (at in listOf("bob", eft)) { alice.activates(adept, target = at); resolveAll() }
        expect {
            bob.life shouldBe 20
            carol.battlefield has eft
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(adept, trampler, defender = "bob")
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 15
            carol.life shouldBe 20
        }
    }

    // CR 609.7a: a spell on the Stack, aimed at anyone
    @Test
    fun disregardedSpellDealsNoDamage() = scenario(players = 3) {
        alice.hand(lance)
        carol.battlefield(whelp)
        bob.hand(disregard)
        alice.castsWithoutCosts(lance, target = whelp)
        bob.castsWithoutCosts(disregard)
        resolve()
        bob.chooses(lance)
        resolveAll()
        expect {
            carol.battlefield has whelp
            alice.graveyard has lance
        }
    }

    // CR 609.7a: a permanent spell covers the permanent it becomes
    @Test
    fun disregardedCreatureSpellBecomesAHarmlessCreature() = scenario {
        alice.hand(adept)
        bob.hand(disregard)
        alice.castsWithoutCosts(adept)
        bob.castsWithoutCosts(disregard)
        resolve()
        bob.chooses(adept)
        resolveAll()
        alice.activates(adept, target = "bob")
        resolveAll()
        expect {
            alice.battlefield has adept
            bob.life shouldBe 20
        }
    }

    // ---- Pustulent Eft (Festering Newt)

    private fun eftDies(block: Scenario.() -> Unit) = scenario(players = 3) {
        alice.battlefield(eft)
        alice.hand(strike)
        bob.battlefield(trampler)
        carol.battlefield(whelp)
        block()
    }

    // CR 608.2c: one change or the other, never both; the named creature must be yours; it ends with the turn (CR 514.2)
    @Test
    fun eftHurtsMoreBesideItsWitch() {
        for (whose in listOf("alice", "bob", null)) eftDies {
            if (whose == "alice") alice.battlefield(hag)
            if (whose == "bob") bob.battlefield(hag)
            repeat(3) { bob.library("Forest") }
            alice.castsWithoutCosts(strike, target = eft)
            resolveAll()
            targets(trampler)
            resolveAll()
            expect {
                trampler.power shouldBe if (whose == "alice") 1 else 4
                trampler.toughness shouldBe if (whose == "alice") 1 else 4
            }
            nextTurn(TurnStep.Upkeep)
            expect { trampler.toughness shouldBe 5 }
        }
    }

    // CR 608.2c: judged as it resolves
    @Test
    fun eftLosesItsWitchInResponse() = eftDies {
        alice.battlefield(hag)
        bob.hand(strike)
        alice.castsWithoutCosts(strike, target = eft)
        resolveAll()
        targets(trampler)
        bob.castsWithoutCosts(strike, target = hag)
        resolveAll()
        expect {
            alice.graveyard has hag
            trampler.toughness shouldBe 4
        }
    }

    // ---- Ysmira of the Mire (Liliana of the Dark Realms)

    // CR 608.2d: plus or minus is chosen as it resolves; CR 608.2h, 611.2c: X counted once, then
    @Test
    fun ysmiraStrengthensOrWithers() {
        for (plus in listOf(true, false)) scenario {
            alice.battlefield(ysmira, counters = listOf(CounterKind.Loyalty to 3))
            alice.battlefield("Swamp", "Swamp", tarn, "Forest")
            alice.hand(collapse)
            bob.battlefield(trampler, "Swamp")
            alice.activates(ysmira, ability = 1, target = trampler)
            assertTrue(pending !is Decision.ChooseOption, "not chosen on activation")
            resolveAll()
            assertEquals(listOf("+X/+X", "-X/-X"), decision<Decision.ChooseOption>().options)
            option(if (plus) "+X/+X" else "-X/-X")
            alice.castsWithoutCosts(collapse, target = tarn)
            resolveAll()
            expect {
                trampler.power shouldBe if (plus) 8 else 2
                trampler.toughness shouldBe if (plus) 8 else 2
            }
        }
    }

    // CR 704.5f
    @Test
    fun ysmiraWithersToDeath() = scenario {
        alice.battlefield(ysmira, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Swamp", tarn)
        bob.battlefield(whelp)
        alice.activates(ysmira, ability = 1, target = whelp)
        resolveAll()
        option("-X/-X")
        expect { bob.graveyard has whelp }
    }

    // CR 114.4: the emblem outlasts her; CR 613.1f: a Swamp has the ability beside its own (CR 305.6), any land of that type
    @Test
    fun ysmirasEmblemMakesSwampsOverflow() = scenario {
        alice.battlefield(ysmira, counters = listOf(CounterKind.Loyalty to 6))
        alice.battlefield("Swamp", tarn, "Forest")
        bob.battlefield("Swamp")
        alice.activates(ysmira, ability = 2)
        resolveAll()
        fun abilitiesOf(name: String, owner: arcanum.engine.scenario.ScenarioPlayer) =
            view()[card(name, owner = owner, zone = Zone.Battlefield)]!!.characteristics!!.abilities.count { it.ability is arcanum.api.Ability.Activated }
        assertEquals(listOf(2, 3, 1, 1), listOf(abilitiesOf("Swamp", alice), abilitiesOf(tarn, alice), abilitiesOf("Forest", alice), abilitiesOf("Swamp", bob)))
        alice.activates("Swamp", ability = 1)
        assertEquals(4, alice.pool.size)
        expect { alice.graveyard has ysmira }
    }

    // CR 701.23a, 305.6: a card with the land type Swamp, basic or not
    @Test
    fun ysmiraFindsAnySwamp() = scenario {
        alice.battlefield(ysmira, counters = listOf(CounterKind.Loyalty to 3))
        alice.library("Forest", tarn, "Swamp")
        alice.activates(ysmira, ability = 0)
        resolveAll()
        assertEquals(setOf(card(tarn), card("Swamp")), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(tarn)
        playOut()
        expect { alice.hand has tarn }
    }

    // ---- Sentinel of Forgotten Ages (Guardian of the Ages)

    // CR 508.3a, 603.4: once per attacker, the second finds no defender; CR 611.2a: still so on its controller's next turn, when it attacks
    @Test
    fun sentinelWakesForGood() = scenario {
        repeat(3) { alice.library("Forest"); bob.library("Forest") }
        alice.battlefield(sentinel)
        bob.battlefield(whelp, doe)
        turn(2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(whelp, doe, defender = "alice")
        (pending as? Decision.OrderTriggers)?.let { assertEquals(2, it.triggers.size) }
        playOut()
        expect {
            sentinel lacksKeyword Keyword.Defender.kind
            sentinel hasKeyword Keyword.Trample.kind
        }
        nextTurn(TurnStep.DeclareAttackers)
        alice.attacks(sentinel)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            sentinel hasKeyword Keyword.Trample.kind
            bob.life shouldBe 13
        }
    }

    // CR 508.3a: attacks on another player don't count, one on your planeswalker does
    @Test
    fun sentinelGuardsYouAndYourPlaneswalkers() {
        for ((at, wakes) in listOf("carol" to false, "alice" to true, ysmira to true)) scenario(players = 3) {
            alice.battlefield(sentinel)
            alice.battlefield(ysmira, counters = listOf(CounterKind.Loyalty to 3))
            bob.battlefield(whelp)
            turn(2, active = bob)
            advanceTo(TurnStep.DeclareAttackers)
            perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(whelp), target(at)))))
            assertEquals(if (wakes) 1 else 0, state.stack.size)
            playOut()
            expect { if (wakes) sentinel lacksKeyword Keyword.Defender.kind else sentinel hasKeyword Keyword.Defender.kind }
        }
    }
}
