package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.payIfAsked
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** IKO chunk 06a: attack triggers that check first strike, a planeswalker's exiled creature cards castable while you control a Lukka, reveal
 * until a greater mana value, each creature's damage to each opponent, protection from odd or even mana values, lethal damage by power, three
 * blockers for creatures with menace. */
class IkoChunk06aEffectsScenariosTest {
    private val stomper = Cards.invent("Surging Stomper", "{3}{R}", "Creature — Dinosaur", """
        Whenever Surging Stomper attacks, if it doesn't have first strike, put a first strike counter on it.
        Whenever Surging Stomper attacks, if it has first strike, it gains double strike until end of turn.
    """, "3/3")
    private val tobbin = Cards.invent("Tobbin, Copperhide Exile", "{3}{R}{R}", "Legendary Planeswalker — Lukka", """
        [+1]: Exile the top three cards of your library. Creature cards exiled this way gain "You may cast this card from exile as long as you control a Lukka planeswalker."
        [−2]: Exile target creature you control, then reveal cards from the top of your library until you reveal a creature card with greater mana value. Put that card onto the battlefield and the rest on the bottom of your library in a random order.
        [−7]: Each creature you control deals damage equal to its power to each opponent.
    """)
    private val wayfarer = Cards.invent("Cinderstep Wayfarer", "{2}{W}", "Creature — Human Soldier", """
        As Cinderstep Wayfarer enters, choose odd or even. (Zero is even.)
        Cinderstep Wayfarer has protection from each mana value of the chosen quality.
    """, "3/3")
    private val krovath = Cards.invent("Krovath, Might Unbound", "{3}{R}{G}", "Legendary Creature — Dinosaur", """
        Trample
        Lethal damage dealt to creatures you control is determined by their power rather than their toughness.
    """, "7/3")
    private val packbinder = Cards.invent("Droning Packbinder", "{1}{B/R}{B/R}", "Creature — Human Warrior", """
        Menace
        Each creature you control with menace can't be blocked except by three or more creatures.
    """, "2/2")

    private val cub = Cards.invent("Iko6a Bramble Cub", "{G}", "Creature — Bear", "", "1/1")
    private val bear = Cards.invent("Iko6a Grove Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wurm = Cards.invent("Iko6a Deep Wurm", "{5}{G}", "Creature — Wurm", "", "6/6")
    private val wall = Cards.invent("Iko6a Stout Wall", "{2}{W}", "Creature — Wall", "", "3/6")
    private val pebble = Cards.invent("Iko6a Pebble Golem", "{1}", "Artifact Creature — Golem", "", "0/4")
    private val rhino = Cards.invent("Iko6a Trampling Rhino", "{4}{G}", "Creature — Rhino", "Trample", "6/6")
    private val raider = Cards.invent("Iko6a Snarling Raider", "{1}{B}", "Creature — Human Rogue", "Menace", "2/2")
    private val shot = Cards.invent("Iko6a Ember Shot", "{R}", "Instant", "Iko6a Ember Shot deals 4 damage to target creature.")
    private val twinBolt = Cards.invent("Iko6a Twin Bolt", "{1}{R}", "Instant", "Iko6a Twin Bolt deals 1 damage to target creature.")
    private val broadWall = Cards.invent("Iko6a Broad Wall", "{2}{W}", "Creature — Wall", "", "3/6")
    private val searing = Cards.invent("Iko6a Searing Shot", "{R}", "Instant", "Iko6a Searing Shot deals 4 damage to target creature.")
    private val shell = Cards.invent("Iko6a Hollow Shell", "{0}", "Artifact Creature — Construct", "", "1/1")
    private val spark = Cards.invent("Iko6a Pinprick", "{R}", "Instant", "Iko6a Pinprick deals 1 damage to target creature.")

    private val firstStrike = CounterKind.Keyword(Keyword.FirstStrike.kind)

    // CR 603.4: as it attacks without first strike only the counter trigger triggers (the other's "if" is false then); the counter gives it
    // first strike (CR 122.1b), but not double strike this combat
    @Test
    fun stomperWithoutFirstStrikeGetsOnlyTheCounter() = scenario {
        alice.battlefield(stomper)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(stomper)
        resolveAll()
        expect {
            stomper.counters(firstStrike) shouldBe 1
            stomper hasKeyword Keyword.FirstStrike.kind
            stomper lacksKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 603.4: with first strike only the double strike trigger triggers; no second counter (CR 702.4)
    @Test
    fun stomperWithFirstStrikeGainsDoubleStrike() = scenario {
        alice.battlefield(stomper, counters = listOf(firstStrike to 1))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(stomper)
        resolveAll()
        expect {
            stomper.counters(firstStrike) shouldBe 1
            stomper hasKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 113.6f, 601.2a: only the creature cards exiled this way may be cast from exile, and only while you control a Lukka planeswalker
    // (CR 611.2b: the condition is checked as each is cast)
    @Test
    fun tobbinPlusOneLetsYouCastTheExiledCreatureCards() = scenario {
        alice.battlefield(tobbin, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield("Forest", "Forest", "Mountain")
        alice.library(bear, "Mountain", spark, cub)
        alice.activates(tobbin, ability = 0)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Exile
            spark.zone shouldBe Zone.Exile
            cub.zone shouldBe Zone.Library
            tobbin.counters(CounterKind.Loyalty) shouldBe 6
        }
        val exiled = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { state.obj(it.card)?.zone == Zone.Exile }
        assertTrue(exiled.isNotEmpty() && exiled.all { it.card == card(bear) })
        perform(exiled.first())
        payIfAsked()
        resolveAll()
        expect { bear.zone shouldBe Zone.Battlefield }
    }

    // CR 611.2b: the permission's condition fails once you no longer control a Lukka planeswalker
    @Test
    fun tobbinsExiledCreatureNeedsALukka() = scenario {
        alice.battlefield(tobbin, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield("Forest", "Forest")
        alice.library(bear, "Mountain", "Mountain", cub)
        alice.activates(tobbin, ability = 0)
        resolveAll()
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(bear) })
        move(tobbin, Zone.Graveyard)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(bear) })
    }

    // CR 701.20, 608.2h: "greater mana value" than the exiled creature as it last existed (2): the cub (1) and the land are passed over and
    // go to the bottom; the wurm enters
    @Test
    fun tobbinMinusTwoFindsACreatureWithGreaterManaValue() = scenario {
        alice.battlefield(tobbin, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(bear)
        alice.library(cub, "Forest", wurm, "Mountain")
        alice.activates(tobbin, ability = 1, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Exile
            wurm.zone shouldBe Zone.Battlefield
            cub.zone shouldBe Zone.Library
            tobbin.counters(CounterKind.Loyalty) shouldBe 3
        }
        expect { "Forest".zone shouldBe Zone.Library }
    }

    // CR 120.3, 608.2f: each creature you control deals damage equal to its power to each opponent (three players); an opponent's creature
    // deals none
    @Test
    fun tobbinMinusSevenHitsEachOpponentWithEachCreature() = scenario(players = 3) {
        alice.battlefield(tobbin, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield(bear, wurm)
        bob.battlefield(wall)
        alice.activates(tobbin, ability = 2)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 12
            carol.life shouldBe 12
        }
    }

    // CR 614.12, 702.16a, 702.16b: odd chosen: no odd mana value spell can target it (yours too); an even one can
    @Test
    fun wayfarerHasProtectionFromTheChosenQuality() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Mountain", "Mountain", "Mountain")
        alice.hand(wayfarer, shot, twinBolt)
        alice.casts(wayfarer, paying = listOf("Plains", "Plains#1", "Plains#2"))
        allPass()
        answer(Answer.Option("odd"))
        resolveAll()
        expect { wayfarer.zone shouldBe Zone.Battlefield }
        assertFails { alice.casts(shot, target = wayfarer) }
        alice.casts(twinBolt, target = wayfarer)
        resolveAll()
        expect { card(wayfarer).view.obj?.damage shouldBe 1 }
    }

    // CR 702.16a, 702.16c: even chosen: zero is even, so a 0-mana-value creature can't block it, nor a 2; a 1 can
    @Test
    fun wayfarerChoosingEvenIsUnblockableByEvenManaValues() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(wayfarer)
        alice.library("Plains", "Plains")
        bob.library("Island", "Island")
        bob.battlefield(bear, cub, shell)
        alice.casts(wayfarer)
        allPass()
        answer(Answer.Option("even"))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(wayfarer)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(bear to wayfarer) }
        assertFails { bob.blocks(shell to wayfarer) }
        bob.blocks(cub to wayfarer)
        advanceTo(TurnStep.EndOfCombat)
        expect { cub.zone shouldBe Zone.Graveyard }
    }

    // CR 704.5g with lethal damage by power: 4 damage destroys your 3/6, not an opponent's
    @Test
    fun krovathMakesYourCreaturesDieOfDamageEqualToPower() = scenario {
        alice.battlefield(krovath, wall, "Mountain", "Mountain")
        alice.hand(shot, searing)
        bob.battlefield(broadWall)
        alice.casts(shot, target = wall)
        resolveAll()
        alice.casts(searing, target = broadWall)
        resolveAll()
        expect {
            wall.zone shouldBe Zone.Graveyard
            broadWall.zone shouldBe Zone.Battlefield
        }
    }

    // CR 704.5g: "has damage marked on it" and that damage at least its power: a 0-power creature of yours dies of 1 damage, not before
    @Test
    fun krovathZeroPowerCreatureDiesOfAnyDamage() = scenario {
        alice.battlefield(krovath, pebble, "Mountain")
        alice.hand(spark)
        settle()
        expect { pebble.zone shouldBe Zone.Battlefield }
        alice.casts(spark, target = pebble)
        resolveAll()
        expect { pebble.zone shouldBe Zone.Graveyard }
    }

    // CR 702.19b: lethal damage to your blocker is its power (3), so the trampler assigns 3 to it and 3 to you; the 3/6 dies (CR 704.5g)
    @Test
    fun krovathLowersTheLethalDamageATramplerMustAssign() = scenario {
        alice.battlefield(krovath, wall)
        bob.battlefield(rhino)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(rhino)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(wall to rhino)
        while (pending !is Decision.Divide) passPriority()
        assertTrue(decision<Decision.Divide>().lethal.any { it.amount == 3 })
        divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 17
            wall.zone shouldBe Zone.Graveyard
        }
    }

    // CR 509.1b, 702.111b: another creature of yours with menace needs three blockers, not two
    @Test
    fun packbinderMakesMenaceNeedThreeBlockers() = scenario {
        alice.battlefield(packbinder, raider)
        bob.battlefield(bear, cub, wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(bear to raider, cub to raider) }
        bob.blocks(bear to raider, cub to raider, wall to raider)
        expect { raider.zone shouldBe Zone.Battlefield }
    }
}
