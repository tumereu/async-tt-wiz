package arcanum.engine.sets.soi

import arcanum.api.CounterKind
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
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.ponder
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * SOI chunk 04 played: spells whose madness cost has X and that read whether it was paid (CR 702.35a-b): X, the targets and their division are settled as
 * they are cast (CR 601.2b-d), X within what can be paid (CR 601.2h, 734.1; for other casts SoiChunk04SpellXScenariosTest). Then what the other madness
 * cards bring: another player's upkeep with no cards in hand, two cards looked at, first strike for attackers, a counterspell from a discard. The
 * invented names carry the oracle text of the real cards (SoiChunk04MadnessTest).
 */
class SoiChunk04MadnessScenariosTest {
    private val madness = "(If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)"
    private val sentence = Cards.invent("Vessara's Sentence", "{1}{R}", "Sorcery", """
        Madness {X}{R} $madness
        Vessara's Sentence deals 2 damage divided as you choose among any number of targets. If this spell's madness cost was paid, it deals X damage divided as you choose among those permanents and/or players instead.
    """)
    private val cellar = Cards.invent("Out of the Cellar Dark", "{3}{B}{B}", "Sorcery", """
        Madness {X}{B}{B} $madness
        Create three tapped 2/2 black Zombie creature tokens and you gain 3 life. If this spell's madness cost was paid, instead create X of those tokens and you gain X life.
    """)
    private val choir = Cards.invent("Embraced by the Choir", "{2}{U}{U}", "Sorcery", """
        Madness {X}{U}{U} $madness
        Gain control of target creature if its toughness is 2 or less. If this spell's madness cost was paid, instead gain control of that creature if its toughness is X or less.
    """)
    private val caller = Cards.invent("Sanatorium Caller", "{1}{B}", "Creature — Vampire Wizard", """
        At the beginning of each player's upkeep, if that player has no cards in hand, you draw a card and you lose 1 life.
        Madness {1}{B} $madness
    """, "3/1")
    private val doubts = Cards.invent("Needling Doubts", "{1}{U}", "Sorcery", """
        Look at the top two cards of your library. Put one of them into your hand and the other into your graveyard.
        Madness {1}{U} $madness
    """)
    private val masque = Cards.invent("Vossgrad Masque", "{2}{R}", "Enchantment", """
        Attacking creatures you control have first strike.
        Whenever a Vampire you control deals combat damage to a player, put a +1/+1 counter on it.
        Madness {2}{R} $madness
    """)
    private val heirs = Cards.invent("Unruly Heirs", "{3}{R}{R}", "Creature — Vampire", """
        Haste (This creature can attack and {T} as soon as it comes under your control.)
        Madness {2}{R} $madness
    """, "4/3")
    private val focus = Cards.invent("Shattered Focus", "{1}{U}{U}", "Instant", """
        Counter target spell.
        Madness {3}{U} $madness
    """)

    // The same wordings with other words
    private val vandalism = Cards.invent("Spiteful Vandalism", "{1}{R}", "Sorcery", """
        Destroy target artifact. If this spell's madness cost was paid, destroy target nonland permanent instead.
        Madness {R} $madness
    """)

    private val rummager = Cards.invent("Crypt Rummager", "{3}{B}", "Creature — Zombie", """
        Madness {1}{B} $madness
        When this creature enters, if its madness cost was paid, you may return target creature card from a graveyard to its owner's hand.
    """, "2/2")
    private val apprentice = Cards.invent("Reckless Apprentice", "{1}{R}", "Creature — Human", "Discard a card: This creature gets +1/+1 until end of turn.", "1/1")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    /** Alice discards [card] to her Apprentice and says she casts it: the game is at the first question about the spell (its X, its target), or done. */
    private fun Scenario.discards(card: String) {
        alice.activates(apprentice, choosing = listOf(card))
        playOut()
    }

    // ---- X and "if this spell's madness cost was paid"

    // CR 601.2b-d: from the hand its madness cost isn't paid: 2 damage, so at most two targets, each dealt at least 1
    @Test
    fun fromTheHandTheSentenceDividesTwo() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(sentence)
        bob.battlefield(fenHeron)
        alice.casts(sentence)
        assertEquals(2, decision<Decision.Targets>().max)
        targets(fenHeron, "carol")
        answer(Answer.Division(listOf(Share(target(fenHeron), 1), Share(target("carol"), 1))))
        playOut()
        expect {
            bob.graveyard has fenHeron
            bob.life shouldBe 20
            carol.life shouldBe 19
        }
    }

    // CR 702.35a-b, 107.3a, 601.2b-d: cast for its madness cost: X first, then at most X targets, creatures and players, and the division of X among them
    @Test
    fun forItsMadnessCostTheSentenceDividesX() = scenario(players = 3) {
        alice.battlefield(apprentice, *lands("Mountain", 5))
        alice.hand(sentence)
        bob.battlefield(drudge)
        discards(sentence)
        answer(Answer.Number(4))
        assertEquals(4, decision<Decision.Targets>().max)
        targets(drudge, "bob", "carol")
        assertEquals(4, decision<Decision.Divide>().amount)
        answer(Answer.Division(listOf(Share(target(drudge), 2), Share(target("bob"), 1), Share(target("carol"), 1))))
        playOut()
        expect {
            bob.graveyard has drudge
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.graveyard has sentence
        }
    }

    // CR 608.2c, 107.3a: three Zombies, tapped, and 3 life, or for the madness cost X of those tokens, tapped too, and X life
    @Test
    fun theCellarHoldsThreeZombiesOrX() {
        fun Scenario.expectZombies(count: Int) {
            assertEquals(count, state.battlefield.count { state.objOrThrow(it).isToken && state.objOrThrow(it).tapped })
            expect {
                alice.battlefield.names.count { it == "Zombie Token" } shouldBe count
                alice.life shouldBe 20 + count
            }
        }
        scenario {
            alice.battlefield(*lands("Swamp", 5))
            alice.hand(cellar)
            alice.casts(cellar)
            playOut()
            expectZombies(3)
        }
        scenario {
            alice.battlefield(apprentice, *lands("Swamp", 7))
            alice.hand(cellar)
            discards(cellar)
            answer(Answer.Number(5))
            playOut()
            expectZombies(5)
        }
    }

    // CR 608.2c, 611.2a: judged as the spell resolves, against 2, or X for the madness cost; a creature within it is hers for good
    @Test
    fun theChoirTakesACreatureWithinItsLimit() {
        listOf(drudge to true, hauler to false).forEach { (creature, taken) ->
            scenario(players = 3) {
                alice.battlefield(*lands("Island", 4))
                alice.hand(choir)
                carol.battlefield(creature)
                alice.casts(choir, target = creature)
                playOut()
                advanceTo(TurnStep.Upkeep, turn = 2)
                expect { creature.controller shouldBe (if (taken) alice.id else carol.id) }
            }
        }
        listOf(3 to true, 2 to false).forEach { (x, taken) ->
            scenario(players = 3) {
                alice.battlefield(apprentice, *lands("Island", 5))
                alice.hand(choir)
                carol.battlefield(hauler)
                discards(choir)
                answer(Answer.Number(x))
                targets(hauler)
                playOut()
                advanceTo(TurnStep.Upkeep, turn = 2)
                expect { hauler.controller shouldBe (if (taken) alice.id else carol.id) }
            }
        }
    }

    // CR 601.2b, c: the cost it is cast for is announced before its targets, so only the target of what it will do is chosen
    @Test
    fun theMadnessCostPaidDecidesTheTarget() = scenario {
        alice.battlefield(apprentice, "Mountain")
        alice.hand(vandalism)
        bob.battlefield(lantern, hauler)
        discards(vandalism)
        targets(hauler)
        playOut()
        expect {
            bob.graveyard has hauler
            bob.battlefield has lantern
        }
    }

    // CR 702.35a-b, 603.4: the creature remembers which cost it was cast for as it enters: a creature card from any graveyard, to its owner's hand
    @Test
    fun aCreatureCastForItsMadnessCostSaysSoAsItEnters() {
        scenario(players = 3) {
            alice.battlefield(apprentice, *lands("Swamp", 2))
            alice.hand(rummager)
            carol.graveyard(hauler)
            discards(rummager)
            playOut(hauler)
            expect {
                alice.battlefield has rummager
                carol.hand has hauler
            }
        }
        scenario(players = 3) {
            alice.battlefield(*lands("Swamp", 4))
            alice.hand(rummager)
            carol.graveyard(hauler)
            alice.casts(rummager)
            playOut(hauler)
            expect {
                alice.battlefield has rummager
                carol.graveyard has hauler
            }
        }
    }

    // ---- The X of a madness cost

    // CR 601.2h, 734.1: with four lands, one of them a Swamp, {X}{R} is paid with X up to 3: a larger X is refused, and the spell still cast
    @Test
    fun anXMoreThanCanBePaidIsNotOffered() = scenario {
        alice.battlefield(apprentice, "Mountain", "Mountain", "Mountain", "Swamp")
        alice.hand(sentence)
        discards(sentence)
        assertEquals(3, decision<Decision.Announce>().max)
        assertEquals(listOf(0, 1, 2, 3), offeredNumbers())
        assertFailsWith<IllegalArgumentException> { answer(Answer.Number(4)) }
        answer(Answer.Number(3))
        targets("bob")
        playOut()
        expect { bob.life shouldBe 17 }
    }

    // CR 118.3, 702.35a: without {R} it can't be cast for any X: no X is asked for, and it goes to her graveyard
    @Test
    fun withoutItsColorNoXIsAskedFor() = scenario {
        alice.battlefield(apprentice, "Swamp", "Swamp")
        alice.hand(sentence)
        discards(sentence)
        assertNull(pending)
        expect {
            alice.graveyard has sentence
            bob.life shouldBe 20
        }
    }

    // ---- What the other cards bring

    // CR 603.2, 603.4: it is about the player whose upkeep it is, not about Alice, who draws and loses the life
    @Test
    fun theCallerDrawsInTheUpkeepOfAPlayerWithNoCards() = scenario(players = 3) {
        alice.battlefield(caller)
        alice.library("Forest", "Forest")
        alice.hand("Island")
        carol.hand("Swamp")
        beginStep(TurnStep.Upkeep, active = bob)
        playOut()
        beginStep(TurnStep.Upkeep, active = carol)
        playOut()
        expect {
            alice.hand.size shouldBe 2
            alice.life shouldBe 19
            bob.life shouldBe 20
        }
    }

    // CR 603.4: with a card in hand by the time the ability resolves, nothing happens
    @Test
    fun theCallerLooksAgainAsItResolves() = scenario {
        alice.battlefield(caller)
        alice.library("Forest")
        bob.exile("Swamp")
        beginStep(TurnStep.Upkeep, active = bob)
        expect { stack.size shouldBe 1 }
        move("Swamp", Zone.Hand)
        playOut()
        expect {
            alice.hand.isEmpty()
            alice.life shouldBe 20
        }
    }

    // CR 608.2c, 401.5: one of the two goes to her hand, the other to her graveyard; the third card isn't touched
    @Test
    fun theDoubtsKeepOneOfTwoCards() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(doubts)
        alice.library(drudge, hauler, fenHeron)
        alice.casts(doubts)
        playOut(hauler)
        expect {
            alice.hand has hauler
            alice.graveyard has drudge
            alice.library has fenHeron
            alice.library lacks drudge
        }
    }

    // CR 702.7b, 510.4: her attackers deal their damage before the blocker does; CR 510.3a: only the Vampire that hit a player gets a counter
    @Test
    fun theMasqueGivesAttackersFirstStrike() = scenario(players = 3) {
        alice.battlefield(masque, heirs, drudge, fenHeron)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(heirs to carol, drudge to bob, fenHeron to bob)
            .map { (name, player) -> Attack(card(name), TargetRef.Player(player.id)) }))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to drudge)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.graveyard has bear
            alice.battlefield has drudge
            bob.life shouldBe 19
            carol.life shouldBe 16
            heirs.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            fenHeron.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
        }
    }

    // CR 702.35a, 608.2g, 701.6a: discarded while Bob's spell is on the Stack, it is cast on top of it and counters it
    @Test
    fun theFocusDiscardedCountersASpell() = scenario(players = 3) {
        turn(number = 2, active = bob)
        bob.battlefield("Island")
        bob.hand(ponder)
        bob.library("Forest")
        alice.battlefield(apprentice, *lands("Island", 4))
        alice.hand(focus)
        bob.casts(ponder)
        bob.passes()
        carol.passes()
        discards(focus)
        expect {
            alice.graveyard has focus
            bob.graveyard has ponder
            bob.hand.isEmpty()
        }
    }
}
