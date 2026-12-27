package arcanum.engine.sets.ori

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** Magic Origins chunk 01: spell mastery played, with and without two instant and/or sorcery cards in the caster's graveyard. */
class OriChunk01SpellMasteryScenariosTest {
    private val spark = Cards.invent("Spent Spark", "{R}", "Instant", "You gain 1 life.")
    private val verse = Cards.invent("Faded Verse", "{1}{U}", "Sorcery", "You gain 2 life.")
    private val stag = Cards.invent("Seasoned Stag", "{1}{G}", "Creature — Elk", "", "2/2")
    private val prowler = Cards.invent("Mossback Prowler", "{1}{G}", "Creature — Beast", "", "2/3")
    private val brute = Cards.invent("Timber Brute", "{3}{G}", "Creature — Ogre", "", "4/4")
    private val veto = Cards.invent("Dampening Veto", "{U}", "Instant", "Counter target spell.")
    private val jab = Cards.invent("Harsh Jab", "{R}", "Instant", "Harsh Jab deals 2 damage to target player.")
    private val sureJab = Cards.invent("Unerring Jab", "{R}", "Instant", "This spell can't be countered.\nUnerring Jab deals 2 damage to target player.")
    private val soleJab = Cards.invent("Peerless Jab", "{R}", "Instant", "This spell can't be copied.\nPeerless Jab deals 2 damage to target player.")

    private val mastery = "Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard,"
    private val stirring = Cards.invent("Verdant Stirring", "{X}{G}", "Sorcery",
        "Reveal the top X cards of your library. Put all land cards from among them onto the battlefield tapped and the rest on the bottom of your library in a random order.\n$mastery untap those lands.")
    private val scorching = Cards.invent("Artful Scorching", "{1}{R}{R}", "Sorcery",
        "Artful Scorching deals 4 damage to any target.\n$mastery this spell can't be countered.")
    private val den = Cards.invent("Call the Den", "{1}{G}", "Sorcery",
        "Reveal the top five cards of your library. You may put a creature card from among them into your hand. Put the rest into your graveyard.\n" +
            "$mastery put up to two creature cards from among the revealed cards into your hand instead of one.")
    private val accord = Cards.invent("Gravebound Accord", "{4}{B}", "Sorcery",
        "Put target creature card from a graveyard onto the battlefield under your control.\n$mastery that creature enters with two additional +1/+1 counters on it.")
    private val pilgrim = Cards.invent("Pilgrim of the Deep Grove", "{2}{G}", "Sorcery",
        "Search your library for up to two basic Forest cards, reveal those cards, and put one onto the battlefield tapped and the rest into your hand. Then shuffle.\n" +
            "$mastery search your library for up to three basic Forest cards instead of two.")
    private val backlash = Cards.invent("Mind's Backlash", "{1}{U}", "Instant",
        "Counter target instant or sorcery spell that targets you.\n$mastery you may copy the spell countered this way. You may choose new targets for the copy.")
    private val cinderstorm = Cards.invent("Raging Cinderstorm", "{X}{R}{R}", "Instant",
        "Raging Cinderstorm deals X damage to target creature.\n$mastery Raging Cinderstorm also deals X damage to that creature's controller.")
    private val lull = Cards.invent("Lull the Watch", "{1}{U}", "Instant",
        "Tap up to two target creatures.\n$mastery those creatures don't untap during their controllers' next untap steps.")
    private val gift = Cards.invent("Gift of the Mindreader", "{2}{U}{U}", "Sorcery",
        "Target opponent reveals the top seven cards of their library. You may cast an instant or sorcery spell from among them without paying its mana cost. " +
            "Then that player puts the rest into their graveyard.\n" +
            "$mastery you may cast up to two instant and/or sorcery spells from among the revealed cards instead of one.")
    private val plea = Cards.invent("Shadowed Plea", "{3}{B}{B}", "Sorcery",
        "Search your library for a card, put that card into your hand, then shuffle.\n$mastery add {B}{B}{B}.")
    private val reflex = Cards.invent("Kindled Reflex", "{R}", "Instant",
        "Kindled Reflex deals 2 damage to target creature.\n$mastery Kindled Reflex deals 3 damage instead.")
    private val bulwark = Cards.invent("Marshal's Bulwark", "{5}{W}{W}", "Instant",
        "Create four 2/2 white Knight creature tokens with vigilance.\n$mastery creatures you control gain indestructible until end of turn.")
    private val verdict = Cards.invent("Sudden Verdict", "{1}{W}", "Sorcery",
        "$mastery you may cast this spell as though it had flash. (You may cast it any time you could cast an instant.)\nDestroy target tapped creature.")

    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.canCast(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Cast && it.card == card(name) }

    // CR 608.2c, 400.7j: only the lands just put onto the battlefield untap
    @Test
    fun stirringUntapsOnlyThoseLandsWithMastery() {
        for (spells in listOf(listOf(spark, verse), listOf(spark))) scenario {
            alice.battlefield(*lands("Forest", 4))
            alice.hand(stirring)
            alice.graveyard(*spells.toTypedArray())
            alice.library("Island", stag, "Swamp", "Mountain")
            alice.casts(stirring, x = 3)
            resolveAll()
            expect {
                "Island".zone shouldBe Zone.Battlefield
                "Swamp".zone shouldBe Zone.Battlefield
                "Island".tapped shouldBe (spells.size < 2)
                "Swamp".tapped shouldBe (spells.size < 2)
                alice.library.names shouldBe listOf("Mountain", stag)
                card("Forest").tapped shouldBe true
            }
        }
    }

    // CR 101.2: checked as something would counter it; the graveyard is the spell's controller's
    @Test
    fun scorchingCantBeCounteredWithMastery() {
        for (mastered in listOf(true, false)) scenario {
            alice.battlefield(*lands("Mountain", 3))
            alice.hand(scorching)
            bob.battlefield("Island")
            bob.hand(veto)
            (if (mastered) alice else bob).graveyard(spark, verse)
            alice.casts(scorching, target = "bob")
            alice.passes()
            bob.casts(veto, target = scorching)
            resolveAll()
            expect { bob.life shouldBe if (mastered) 16 else 20 }
        }
    }

    // CR 608.2c, 107.1c: up to two creature cards, or up to one; the revealed instants aren't in the graveyard yet as that's asked
    @Test
    fun denTakesTwoWithMastery() {
        for (mastered in listOf(true, false)) scenario {
            alice.battlefield(*lands("Forest", 2))
            alice.hand(den)
            alice.library(stag, prowler, spark, verse, brute, "Swamp")
            if (mastered) alice.graveyard(jab, veto)
            alice.casts(den)
            resolveAll()
            val d = decision<Decision.ChooseObjects>()
            assertEquals(if (mastered) 2 else 1, d.max)
            assertEquals(0, d.min)
            assertFails { alice.chooses(spark) }
            if (mastered) alice.chooses(stag, brute) else alice.chooses(brute)
            expect {
                alice.hand.names.toSet() shouldBe if (mastered) setOf(stag, brute) else setOf(brute)
                prowler.zone shouldBe Zone.Graveyard
                spark.zone shouldBe Zone.Graveyard
                alice.library.names shouldBe listOf("Swamp")
            }
        }
    }

    // CR 614.1c, 110.2a: another player's creature card, under your control, with the counters as it enters
    @Test
    fun accordPutsCountersWithMastery() {
        for (mastered in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(*lands("Swamp", 5))
            alice.hand(accord)
            if (mastered) alice.graveyard(spark, verse) else bob.graveyard(spark, verse)
            carol.graveyard(stag, prowler)
            alice.casts(accord, target = stag)
            resolveAll()
            expect {
                stag.zone shouldBe Zone.Battlefield
                stag.controller shouldBe alice.id
                stag.counters(CounterKind.PowerToughness(1, 1)) shouldBe if (mastered) 2 else 0
            }
        }
    }

    // CR 701.23d: up to three Forests, one of them onto the battlefield tapped and every other one into the hand
    @Test
    fun pilgrimFindsThreeWithMastery() {
        for (mastered in listOf(true, false)) scenario {
            alice.battlefield(*lands("Island", 1), *lands("Mountain", 0), *lands("Forest", 2))
            alice.hand(pilgrim)
            alice.library("Forest", "Forest", "Swamp", "Forest", "Forest")
            if (mastered) alice.graveyard(spark, verse)
            alice.casts(pilgrim)
            resolveAll()
            val n = if (mastered) 3 else 2
            val d = decision<Decision.ChooseObjects>()
            assertEquals(n, d.max)
            alice.answers(Answer.Objects(d.options.take(n)))
            val one = decision<Decision.ChooseObjects>()
            assertEquals(1 to 1, one.min to one.max)
            alice.answers(Answer.Objects(one.options.take(1)))
            expect {
                alice.battlefield.names.count { it == "Forest" } shouldBe 3
                alice.hand.names shouldBe List(n - 1) { "Forest" }
                alice.library.size shouldBe 5 - n
            }
        }
    }

    // CR 701.23b: only one found is put onto the battlefield, none into the hand
    @Test
    fun pilgrimPutsASingleForestOntoTheBattlefield() = scenario {
        alice.battlefield("Forest", "Island", "Island")
        alice.hand(pilgrim)
        alice.library("Forest", "Swamp")
        alice.casts(pilgrim)
        resolveAll()
        alice.answers(Answer.Objects(decision<Decision.ChooseObjects>().options.take(1)))
        playOut()
        expect {
            alice.battlefield.names.count { it == "Forest" } shouldBe 2
            alice.hand.isEmpty()
        }
    }

    // CR 707.10, 707.10c, 608.2h: the countered spell copied as it last existed on the Stack, new targets for your copy
    @Test
    fun backlashCopiesTheCounteredSpell() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(backlash)
        alice.graveyard(spark, verse)
        bob.battlefield("Mountain")
        bob.hand(jab)
        turn(number = 2, active = bob)
        bob.casts(jab, target = "alice")
        while (state.priority.holder != alice.id) passPriority()
        alice.casts(backlash, target = jab)
        resolveAll()
        may(true)
        if (pending is Decision.May) may(true)
        targets("carol")
        resolveAll()
        expect {
            jab.zone shouldBe Zone.Graveyard
            alice.life shouldBe 20
            bob.life shouldBe 20
            carol.life shouldBe 18
        }
    }

    // CR 608.2c: without two such cards it only counters
    @Test
    fun backlashOnlyCountersWithoutMastery() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(backlash)
        alice.graveyard(spark)
        bob.battlefield("Mountain")
        bob.hand(jab)
        turn(number = 2, active = bob)
        bob.casts(jab, target = "alice")
        bob.passes()
        alice.casts(backlash, target = jab)
        resolveAll()
        expect {
            assertEquals(null, pending)
            alice.life shouldBe 20
        }
    }

    // CR 101.2: a spell that can't be countered wasn't countered this way, so there's nothing to copy
    @Test
    fun backlashDoesntCopyASpellItCantCounter() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(backlash)
        alice.graveyard(spark, verse)
        bob.battlefield("Mountain")
        bob.hand(sureJab)
        turn(number = 2, active = bob)
        bob.casts(sureJab, target = "alice")
        bob.passes()
        alice.casts(backlash, target = sureJab)
        resolveAll()
        expect {
            assertEquals(null, pending)
            alice.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    // CR 608.2h, 707.10: a spell that can't be copied still can't be once it has left the Stack
    @Test
    fun backlashDoesntCopyASpellThatCantBeCopied() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(backlash)
        alice.graveyard(spark, verse)
        bob.battlefield("Mountain")
        bob.hand(soleJab)
        turn(number = 2, active = bob)
        bob.casts(soleJab, target = "alice")
        bob.passes()
        alice.casts(backlash, target = soleJab)
        playOut("bob")
        expect {
            soleJab.zone shouldBe Zone.Graveyard
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // CR 608.2h: the controller of the creature, which the damage hasn't yet destroyed
    @Test
    fun cinderstormAlsoHitsTheController() {
        for (mastered in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(*lands("Mountain", 5))
            alice.hand(cinderstorm)
            if (mastered) alice.graveyard(spark, verse)
            carol.battlefield(prowler)
            alice.casts(cinderstorm, target = prowler, x = 3)
            resolveAll()
            expect {
                prowler.zone shouldBe Zone.Graveyard
                carol.life shouldBe if (mastered) 17 else 20
                bob.life shouldBe 20
            }
        }
    }

    // CR 502.3, 611.2: with several controllers, each creature stays tapped through its own controller's next untap step only
    @Test
    fun lullKeepsEachTappedThroughItsControllersStep() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(lull)
        alice.graveyard(spark, verse)
        bob.battlefield(stag, brute, tapped = true)
        carol.battlefield(prowler)
        for (p in listOf(alice, bob, carol)) p.library(*lands("Swamp", 6))
        alice.casts(lull, targets = listOf(stag, prowler))
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            stag.tapped shouldBe true
            brute.tapped shouldBe false
            prowler.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { prowler.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect {
            stag.tapped shouldBe false
            prowler.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { prowler.tapped shouldBe false }
    }

    // CR 608.2c
    @Test
    fun lullOnlyTapsWithoutMastery() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(lull)
        bob.battlefield(stag)
        for (p in listOf(alice, bob)) p.library(*lands("Swamp", 3))
        alice.casts(lull, targets = listOf(stag))
        resolveAll()
        expect { stag.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { stag.tapped shouldBe false }
    }

    // CR 608.2g, 118.9: two of the opponent's cards cast in the order chosen, the rest into that player's graveyard
    @Test
    fun giftCastsTwoWithMastery() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 4))
        alice.hand(gift)
        alice.graveyard(spark, verse)
        carol.library(jab, stag, sureJab, soleJab, "Swamp", brute, prowler, "Forest")
        alice.casts(gift, target = "carol")
        resolveAll()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(2, d.max)
        assertEquals(3, d.options.size)
        alice.chooses(jab, sureJab)
        playOut(jab, sureJab, "bob")
        expect {
            bob.life shouldBe 16
            carol.library.names shouldBe listOf("Forest")
            carol.graveyard.names.toSet() shouldBe setOf(jab, stag, sureJab, soleJab, "Swamp", brute, prowler)
            alice.hand.isEmpty()
        }
    }

    // CR 608.2g: one, or none
    @Test
    fun giftCastsOneWithoutMastery() {
        for (cast in listOf(true, false)) scenario {
            alice.battlefield(*lands("Island", 4))
            alice.hand(gift)
            alice.graveyard(spark)
            bob.library(jab, sureJab, stag, "Swamp", "Swamp", "Swamp", "Swamp", "Forest")
            alice.casts(gift, target = "bob")
            resolveAll()
            assertEquals(1, decision<Decision.ChooseObjects>().max)
            if (cast) alice.chooses(jab) else alice.chooses()
            playOut("bob")
            expect {
                bob.life shouldBe if (cast) 18 else 20
                bob.library.names shouldBe listOf("Forest")
                bob.graveyard.size shouldBe 7
            }
        }
    }

    // CR 106.4: the mana is there after the spell has resolved
    @Test
    fun pleaAddsManaWithMastery() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(plea)
        alice.graveyard(spark, verse)
        alice.library("Island", stag)
        alice.casts(plea)
        resolveAll()
        alice.chooses(stag)
        expect {
            alice.hand has stag
            alice.pool.map { it.color } shouldBe List(3) { Color.Black }
        }
    }

    // CR 608.2c: 3 damage instead of 2, not both; an opponent's graveyard doesn't count
    @Test
    fun reflexDealsThreeWithMastery() {
        for (mastered in listOf(true, false)) scenario {
            alice.battlefield("Mountain")
            alice.hand(reflex)
            (if (mastered) alice else bob).graveyard(spark, verse)
            bob.battlefield(brute)
            alice.casts(reflex, target = brute)
            resolveAll()
            expect { brute.view.obj?.damage shouldBe if (mastered) 3 else 2 }
        }
    }

    // CR 611.2c: the tokens just created are among the creatures
    @Test
    fun bulwarkTokensAreIndestructibleWithMastery() = scenario {
        alice.battlefield(*lands("Plains", 7), stag)
        alice.hand(bulwark)
        alice.graveyard(spark, verse)
        alice.casts(bulwark)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == "Knight Token" } shouldBe 4
            stag hasKeyword Keyword.Indestructible.kind
            for (i in 0..3) card("Knight Token", i) hasKeyword Keyword.Indestructible.kind
        }
    }

    // CR 702.8a, 601.3b: at instant speed only with two such cards
    @Test
    fun verdictHasFlashWithMastery() {
        for (mastered in listOf(true, false)) scenario {
            alice.battlefield("Plains", "Plains")
            alice.hand(verdict)
            alice.graveyard(*(if (mastered) arrayOf(spark, verse) else arrayOf(spark)))
            bob.battlefield(stag, tapped = true)
            turn(number = 2, active = bob, priority = alice)
            assertEquals(mastered, canCast(alice, verdict))
            if (mastered) {
                alice.casts(verdict, target = stag)
                resolveAll()
                expect { stag.zone shouldBe Zone.Graveyard }
            }
        }
        scenario {
            alice.battlefield("Plains", "Plains")
            alice.hand(verdict)
            bob.battlefield(stag, tapped = true)
            assertTrue(canCast(alice, verdict))
        }
    }
}
