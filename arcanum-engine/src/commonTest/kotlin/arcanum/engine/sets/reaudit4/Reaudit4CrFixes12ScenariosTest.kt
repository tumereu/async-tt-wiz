package arcanum.engine.sets.reaudit4

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 4 batch 12 (push 2026-12-22): state-based actions (CR 704), coin flips (CR 705) and copies (CR 707),
 * played; each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit4CrFixes12ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val m1m1: CounterKind = CounterKind.PowerToughness(-1, -1)
    private val bear = Cards.invent("Grove Cub C12", "{1}{G}", "Creature — Bear", "", "2/2")
    private val library = arrayOf("Island", "Forest", "Plains", "Swamp", "Mountain", "Island", "Forest", "Plains")

    // ---- 5. What is known of a permanent state-based actions move (CR 704.8)

    private val pup = Cards.invent("Ridgeback Pup C12", "{G}", "Creature — Wolf",
        "Undying (When this creature dies, if it had no +1/+1 counters on it, return it to the battlefield under its owner's control with a +1/+1 counter on it.)", "1/1")
    private val hex = Cards.invent("Withering Hex C12", "{1}{B}", "Instant", "Put three -1/-1 counters on target creature.")
    private val hoarder = Cards.invent("Spore Hoarder C12", "{2}{G}", "Creature — Fungus",
        "When this creature dies, draw a card for each +1/+1 counter on it.", "1/1")

    // CR 704.8 (its Young Wolf example): the Pup had a +1/+1 counter when it was last on the battlefield
    @Test
    fun undyingSeesTheCounterThatWouldHaveCancelledOut() = scenario(players = 3) {
        alice.hand(hex)
        bob.battlefield(pup, counters = listOf(p1p1 to 1))
        alice.castsWithoutCosts(hex, target = pup)
        resolveAll()
        expect { bob.graveyard has pup }
    }

    // already worked: without a +1/+1 counter it returns with one
    @Test
    fun undyingReturnsOneWithoutACounter() = scenario {
        alice.hand(hex)
        bob.battlefield(pup)
        alice.castsWithoutCosts(hex, target = pup)
        resolveAll()
        expect {
            pup.zone shouldBe Zone.Battlefield
            pup.counters(p1p1) shouldBe 1
        }
    }

    // CR 704.8: "for each +1/+1 counter on it" counts those it had before any cancelled out
    @Test
    fun aDyingCreaturesCountersAreCountedBeforeTheyCancelOut() = scenario {
        alice.hand(hex)
        bob.library(*library)
        bob.battlefield(hoarder, counters = listOf(p1p1 to 2))
        alice.castsWithoutCosts(hex, target = hoarder)
        resolveAll()
        expect { bob.hand.size shouldBe 2 }
    }

    // CR 704.5q (already worked): a creature that stays has the pairs removed
    @Test
    fun countersCancelOutOnACreatureThatStays() = scenario {
        alice.hand(hex)
        bob.battlefield(bear, counters = listOf(p1p1 to 2))
        alice.castsWithoutCosts(hex, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.counters(p1p1) shouldBe 0
            bear.counters(m1m1) shouldBe 1
        }
    }

    // ---- 8. An Aura that's also a creature (CR 303.4d, 704.5m)

    private val halo = Cards.invent("Brass Halo C12", "{1}{W}", "Artifact Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val quicken = Cards.invent("Quicken Relic C12", "{2}{U}", "Enchantment — Aura",
        "Enchant artifact\nEnchanted artifact is a creature with base power and toughness 4/4 in addition to its other types.")

    // CR 303.4d: the Halo becomes unattached, then goes to its owner's graveyard, and so does the Aura that enchanted it (704.5m)
    @Test
    fun anAuraThatBecomesACreatureGoesToTheGraveyard() = scenario {
        alice.battlefield(bear, halo)
        attach(halo, bear)
        bob.hand(quicken)
        bob.castsWithoutCosts(quicken, target = halo)
        resolveAll()
        expect {
            alice.graveyard has halo
            bob.graveyard has quicken
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // ---- 9, 10. Coins flipped together (CR 705.2, 705.3)

    private val regent = Cards.invent("Lucky Regent C12", "{4}{U}", "Legendary Creature — Human Noble",
        "The first time you flip one or more coins each turn, those coins come up heads and you win those flips.", "4/5")
    private val charm = Cards.invent("Gambler's Charm C12", "{2}", "Artifact", "Whenever you win a coin flip, you gain 1 life.")
    private val lecturer = Cards.invent("Orren, Coin Lecturer C12", "{3}{U}", "Legendary Planeswalker — Orren",
        "[−7]: Flip five coins. Target opponent skips their next X turns, where X is the number of coins that came up heads.", loyalty = "7")
    private val storm = Cards.invent("Vex, Storm Gambler C12", "{2}{U}{R}", "Legendary Planeswalker — Vex",
        "[−7]: Flip five coins. Take an extra turn after this one for each coin that comes up heads.", loyalty = "7")
    private val runner = Cards.invent("Coin Runner C12", "{3}{R}", "Creature — Goblin",
        "Whenever this creature attacks, flip three coins. For each flip you win, create a 1/1 red Goblin creature token that's tapped and attacking.", "4/2")
    private val ringmaster = Cards.invent("Ringmaster of Ash C12", "{4}{B}{R}", "Legendary Creature — Demon",
        "When Ringmaster of Ash C12 enters, flip a coin for each creature that isn't a Demon, Devil, or Imp. Destroy each creature whose coin comes up tails.", "6/6")
    private val allTails = Array<Answer>(5) { Answer.CoinFlip(false) }

    // CR 705.3: "those coins" are all five of the instruction; the player wins flips nobody would have won
    @Test
    fun theFirstCoinsFlippedInATurnAllComeUpHeads() = scenario(players = 3) {
        alice.battlefield(regent, charm)
        alice.battlefield(lecturer, counters = listOf(CounterKind.Loyalty to 7))
        random(*allTails)
        alice.activates(lecturer, target = "carol")
        resolveAll()
        assertEquals(List(5) { carol.id }, state.turn.skippedTurns)
        expect { alice.life shouldBe 25 }
    }

    @Test
    fun extraTurnsForAllFiveCoins() = scenario {
        alice.battlefield(regent)
        alice.battlefield(storm, counters = listOf(CounterKind.Loyalty to 7))
        random(*allTails)
        alice.activates(storm)
        resolveAll()
        assertEquals(5, state.turn.extraTurns.size)
    }

    // CR 705.3: each of the three flips is won
    @Test
    fun aGoblinForEachOfTheFlipsTheReplacementWins() = scenario {
        alice.battlefield(regent, runner)
        random(*allTails)
        advanceTo(arcanum.api.TurnStep.DeclareAttackers)
        alice.attacks(runner)
        playOut()
        expect { alice.battlefield.names.count { it == "Goblin Token" } shouldBe 3 }
    }

    // CR 705.3: "flip a coin for each creature" is one flipping of several coins: none comes up tails
    @Test
    fun aCoinForEachCreatureAllComeUpHeads() = scenario(players = 3) {
        alice.battlefield(regent)
        alice.hand(ringmaster)
        bob.battlefield(bear)
        carol.battlefield(bear)
        random(*allTails)
        alice.castsWithoutCosts(ringmaster)
        resolveAll()
        expect {
            regent.zone shouldBe Zone.Battlefield
            bob.battlefield.names.count { it == bear } shouldBe 1
            carol.battlefield.names.count { it == bear } shouldBe 1
        }
    }

    private val march = Cards.invent("Marching Likeness C12", "{5}{R}", "Enchantment",
        "Whenever a nontoken creature you control enters, flip a coin until you lose a flip. For each flip you won, create a token that's a copy of that creature. Those tokens gain haste. Exile them at the beginning of the next end step.")

    // CR 705.3 (already worked): "until you lose a flip" flips one coin at a time: the first is won, the second is flipped as usual
    @Test
    fun onlyTheFirstCoinOfAFlipUntilYouLoseIsWon() = scenario {
        alice.battlefield(regent, march)
        alice.hand(bear)
        random(*allTails)
        alice.castsWithoutCosts(bear)
        resolveAll()
        assertEquals(1, state.battlefield.count { state.objOrThrow(it).token })
    }

    // CR 705.2 (already worked, DOM chunk 03): nobody wins a flip that cares only about heads or tails
    @Test
    fun headsAloneWinNoFlip() = scenario {
        alice.battlefield(charm)
        alice.battlefield(storm, counters = listOf(CounterKind.Loyalty to 7))
        random(*Array<Answer>(5) { Answer.CoinFlip(it < 3) })
        alice.activates(storm)
        resolveAll()
        assertEquals(3, state.turn.extraTurns.size)
        expect { alice.life shouldBe 20 }
    }

    // ---- 13. A copied "enter as a copy" (CR 707.5, 707.9e)

    private val dragon = Cards.invent("Skyreach Dragon C12", "{4}{R}{R}", "Creature — Dragon", "Flying", "5/5")
    private val mimic = Cards.invent("Mirror Mimic C12", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val grave = Cards.invent("Gravecast Mimic C12", "{3}{B}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature card in a graveyard, except it's a 4/4 black Zombie in addition to its other colors and types.", "0/0")
    private val double = Cards.invent("Sparkling Double C12", "{3}{U}", "Creature — Illusion",
        "You may have this creature enter as a copy of any creature on the battlefield, except it enters with an additional +1/+1 counter on it.", "0/0")
    private val mirror = Cards.invent("Likeness Rite C12", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature.")
    private val twin = Cards.invent("Twinned Calling C12", "{1}{U}", "Instant", "Copy target creature spell.")

    // CR 707.5: the ability copied from the Mirror Mimic card takes effect too
    @Test
    fun aCopiedEnterAsACopyApplies() = scenario(players = 3) {
        alice.hand(grave)
        alice.graveyard(mimic)
        carol.battlefield(dragon)
        alice.castsWithoutCosts(grave)
        resolve()
        alice.chooses(mimic)
        alice.chooses(dragon)
        playOut()
        val copy = card(grave)
        assertEquals("Skyreach Dragon C12", view()[copy]!!.characteristics!!.name)
        val c = view()[copy]!!.characteristics!!
        assertEquals(5 to 5, c.power to c.toughness)
        assertTrue(c.hasKeyword(Keyword.Flying) && c.subtypes.none { it.name == "Zombie" })
    }

    // CR 707.5: "you may": declined, it stays the copy it is
    @Test
    fun aCopiedEnterAsACopyMayBeDeclined() = scenario {
        alice.hand(grave)
        alice.graveyard(mimic)
        bob.battlefield(dragon)
        alice.castsWithoutCosts(grave)
        resolve()
        alice.chooses(mimic)
        answer(Answer.Objects(emptyList()))
        playOut()
        val copy = card(grave)
        assertEquals("Mirror Mimic C12", view()[copy]!!.characteristics!!.name)
        assertEquals(4, view()[copy]!!.characteristics!!.power)
    }

    // CR 707.9e (its Altered Ego example): the first copy effect's additional counter isn't put once another copy effect applies
    @Test
    fun theFirstCopysCounterIsntPut() = scenario {
        alice.hand(double)
        alice.battlefield(mimic, counters = listOf(p1p1 to 1))
        bob.battlefield(dragon)
        alice.castsWithoutCosts(double)
        resolve()
        alice.chooses(mimic)
        alice.chooses(dragon)
        playOut()
        assertEquals("Skyreach Dragon C12", view()[card(double)]!!.characteristics!!.name)
        expect { double.counters(p1p1) shouldBe 0 }
    }

    // CR 614.5: each copied object's ability once: a copy of a copier that copied nothing asks once more, not for ever
    @Test
    fun aCopierCopyingACopierIsAskedOnceForIt() = scenario {
        alice.hand(double)
        alice.battlefield(mimic, counters = listOf(p1p1 to 1))
        alice.castsWithoutCosts(double)
        resolve()
        alice.chooses(mimic)
        alice.chooses(mimic)
        assertEquals(null, pending)
    }

    // CR 707.5, 111.10: a token that's a copy of a copier may enter as a copy too, under its creator's choice
    @Test
    fun aTokenCopyOfACopierEntersAsACopy() = scenario(players = 3) {
        alice.hand(mirror)
        bob.battlefield(mimic, counters = listOf(p1p1 to 1))
        carol.battlefield(dragon)
        alice.castsWithoutCosts(mirror, target = mimic)
        resolve()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses(dragon)
        playOut()
        val token = state.battlefield.single { state.objOrThrow(it).token }
        assertEquals(5, view()[token]!!.characteristics!!.power)
        assertEquals("Skyreach Dragon C12", view()[token]!!.characteristics!!.name)
    }

    private val hush = Cards.invent("Hush the Choir C12", "{1}{U}", "Enchantment", "Creatures lose all abilities.")

    // CR 614.12: the token would have no abilities on the battlefield, so it doesn't enter as a copy: a 0/0
    @Test
    fun aTokenThatWouldLoseTheAbilityDoesntEnterAsACopy() = scenario {
        alice.hand(mirror)
        alice.battlefield(hush)
        alice.battlefield(mimic, counters = listOf(p1p1 to 1))
        bob.battlefield(dragon)
        alice.castsWithoutCosts(mirror, target = mimic)
        resolveAll()
        assertEquals(null, pending)
        assertEquals(0, state.battlefield.count { state.objOrThrow(it).token })
    }

    // CR 707.9e, 122.6: the token's own additional counter is put when it is the last copy effect
    @Test
    fun aTokenCopyOfADoubleEntersWithItsCounter() = scenario {
        alice.hand(mirror)
        alice.battlefield(double, counters = listOf(p1p1 to 1))
        bob.battlefield(dragon)
        alice.castsWithoutCosts(mirror, target = double)
        resolve()
        alice.chooses(dragon)
        playOut()
        val token = state.battlefield.single { state.objOrThrow(it).token }
        assertEquals(1, state.objOrThrow(token).counters(p1p1))
        assertEquals(6, view()[token]!!.characteristics!!.power)
    }

    // CR 707.10f: the token a copy of a creature spell becomes enters as a copy too
    @Test
    fun aCopyOfACopiersSpellEntersAsACopy() = scenario {
        alice.hand(mimic, twin)
        bob.battlefield(dragon)
        alice.castsWithoutCosts(mimic)
        alice.castsWithoutCosts(twin, target = mimic)
        resolve()
        resolve()
        alice.chooses(dragon)
        val token = state.battlefield.single { state.objOrThrow(it).token }
        assertEquals(5, view()[token]!!.characteristics!!.power)
    }
}
