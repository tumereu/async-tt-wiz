package arcanum.engine.sets.ala

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.bng.attacksToBlocks
import arcanum.engine.sets.jou.tappedOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ALA chunk 03, first half: a three-coloured token, damage redirected to this creature, a creature hitting back, a life lost with a hand revealed, counters
 * for the life gained, a hasty token copy that sacrifices itself, a process repeated as often as its player wants. */
class AlaChunk03UnreadEffectsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val beast = "Beast Token"

    private val bear = Cards.invent("Duskvale Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Duskvale Ogre", "{4}{R}", "Creature — Ogre", "", "5/5")
    private val cutpurse = Cards.invent("Duskvale Cutpurse", "{2}{U}", "Creature — Human Rogue", "Whenever this creature deals combat damage to a player, draw a card.", "4/4")
    private val ambusher = Cards.invent("Duskvale Ambusher", "{1}{G}", "Creature — Elf", "Flash", "2/1")
    private val shock = Cards.invent("Duskvale Shock", "{R}", "Instant", "Duskvale Shock deals 2 damage to any target.")
    private val doom = Cards.invent("Duskvale Doom", "{B}", "Instant", "Destroy target creature.")
    private val balm = Cards.invent("Duskvale Balm", "{W}", "Instant", "You gain 3 life.")
    private val tonic = Cards.invent("Duskvale Tonic", "{W}", "Instant", "You gain 2 life.")
    private val doubling = Cards.invent("Duskvale Doubling", "{U}", "Sorcery", "Create a token that's a copy of target creature you control.")
    private val miasma = Cards.invent("Duskvale Miasma", "{2}{B}", "Enchantment", "Creatures you control have wither.")
    private val tether = Cards.invent("Duskvale Tether", "{2}{W}", "Enchantment — Aura",
        "Enchant creature\nAll damage that would be dealt to you is dealt to enchanted creature instead.")

    private val sire = Cards.invent("Sire of Thornfang", "{4}{R}{G}{G}{W}", "Creature — Beast",
        "Vigilance\n{T}: Create an 8/8 Beast creature token that's red, green, and white.", "8/8")
    private val seraph = Cards.invent("Zenithwing Seraph", "{4}{G}{W}{W}{U}", "Creature — Angel",
        "Flying\nShroud\nAll damage that would be dealt to you is dealt to this creature instead.", "5/8")
    private val fiend = Cards.invent("Gorget Fiend", "{4}{B}{B}", "Creature — Vampire",
        "Flying\n{R}, {T}: This creature deals damage equal to its power to target creature. That creature deals damage equal to its power to this creature.\n" +
            "Whenever a creature dealt damage by this creature this turn dies, put a +1/+1 counter on this creature.", "4/4")
    private val agent = Cards.invent("Mindpick Agent", "{U}{B}", "Artifact Creature — Human Rogue",
        "{U}{B}, {T}: Target player loses 1 life and reveals their hand.", "1/1")
    private val font = Cards.invent("Font of Thriving", "{3}{W}", "Enchantment",
        "Whenever you gain life, you may pay {1}{W}. If you do, put a +1/+1 counter on target creature for each 1 life you gained.")
    private val mirror = Cards.invent("Henchman Mirror", "{5}", "Artifact",
        "Whenever a nontoken creature you control enters, you may pay {2}. If you do, create a token that's a copy of that creature, except it has haste and " +
            "\"At the beginning of the end step, sacrifice this permanent.\"")
    private val craving = Cards.invent("Bottomless Craving", "{3}{B}{B}", "Instant",
        "Reveal the top card of your library and put that card into your hand. You lose life equal to its mana value. You may repeat this process any number of times.")

    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.damageOn(name: String) = state.objOrThrow(card(name, zone = Zone.Battlefield)).damage
    private fun Scenario.reveals() = applied.filterIsInstance<Change.Happened>().map { it.event }.filterIsInstance<GameEvent.Revealed>()
    private fun Scenario.lifeLostBy(player: ScenarioPlayer) = applied.filterIsInstance<Change.Life>().filter { it.player == player.id }.map { it.before - it.after }

    // ---- {T}: Create an 8/8 Beast creature token that's red, green, and white.

    // CR 702.20b, 111.3, 111.4: it attacks untapped and still makes its token, exactly those three colours, without the Sire's vigilance
    @Test
    fun theSireAttacksAndMakesAThreeColouredBeast() = scenario {
        alice.battlefield(sire)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sire)
        expect { sire.tapped shouldBe false }
        alice.activates(sire)
        playOut()
        assertEquals(1, tokens(beast).size)
        expect {
            beast.colors.toSet() shouldBe setOf(Color.Red, Color.Green, Color.White)
            beast.power shouldBe 8
            beast.toughness shouldBe 8
            beast lacksKeyword Keyword.Vigilance
            sire.tapped shouldBe true
        }
    }

    // CR 302.6, 602.5a
    @Test
    fun aSireThatJustCameCantMakeOne() = scenario {
        alice.battlefield(sire, sick = true)
        assertFalse(sire in activatable())
    }

    // ---- All damage that would be dealt to you is dealt to this creature instead.

    // CR 614.9: damage to its controller only, whoever deals it
    @Test
    fun theSeraphTakesDamageDealtToItsController() = scenario(players = 3) {
        alice.battlefield(seraph, ogre)
        bob.hand(shock, shock)
        carol.hand(shock, shock)
        for ((player, at) in listOf(bob to "alice", carol to "alice", bob to ogre, carol to "bob")) {
            player.castsWithoutCosts(shock, target = at)
            playOut()
        }
        assertEquals(listOf(20, 18, 20), listOf(alice, bob, carol).map { it.life })
        assertEquals(4, damageOn(seraph))
        assertEquals(2, damageOn(ogre))
    }

    // CR 510.2, 614.9, 704.5g: all the combat damage at once is the Seraph's, more than it has toughness too, and the player was dealt none (no draw);
    // once it is gone, damage is the player's again
    @Test
    fun theSeraphDiesOfAWholeAttack() = scenario {
        alice.battlefield(seraph)
        bob.battlefield(ogre, cutpurse)
        bob.library(bear)
        bob.hand(shock)
        attacksToBlocks(bob, ogre, cutpurse)
        if (state.priority.holder == null) alice.blocks()
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            alice.life shouldBe 20
            seraph.zone shouldBe Zone.Graveyard
            bob.library has bear
        }
        bob.castsWithoutCosts(shock, target = "alice")
        playOut()
        assertEquals(18, alice.life)
    }

    // CR 616.1, 614.5: two redirections, its controller chooses; the damage chosen for one isn't dealt to her any more, so the other has nothing to do
    @Test
    fun youChooseBetweenTwoRedirections() {
        for (chosen in listOf(seraph, tether)) scenario(players = 3) {
            alice.battlefield(seraph, ogre, tether)
            attach(tether, ogre)
            carol.hand(shock)
            carol.castsWithoutCosts(shock, target = "alice")
            resolve()
            val choice = decision<Decision.ChooseReplacement>()
            assertEquals(alice.id, choice.player)
            answer(Answer.Replacement(choice.options.first { it.source == card(chosen) }.index))
            playOut()
            assertEquals(20, alice.life)
            assertEquals(if (chosen == seraph) 2 to 0 else 0 to 2, damageOn(seraph) to damageOn(ogre))
        }
    }

    // ---- This creature deals damage equal to its power to target creature. That creature deals damage equal to its power to this creature.

    // CR 608.2c, 704.5g: the small one dies only after it hit back, and the Fiend grows
    @Test
    fun theFiendDrinksASmallCreature() = scenario {
        alice.battlefield(fiend, "Mountain")
        bob.battlefield(bear)
        alice.activates(fiend, target = bear)
        playOut()
        expect {
            bear.zone shouldBe Zone.Graveyard
            fiend.counters(p1p1) shouldBe 1
            fiend.tapped shouldBe true
        }
        assertEquals(2, damageOn(fiend))
    }

    // CR 704.5g: a bigger one kills it
    @Test
    fun theFiendDiesOfABiggerCreature() = scenario {
        alice.battlefield(fiend, "Mountain")
        bob.battlefield(ogre)
        alice.activates(fiend, target = ogre)
        playOut()
        expect { fiend.zone shouldBe Zone.Graveyard }
        assertEquals(4, damageOn(ogre))
    }

    // CR 608.2h, 113.7a: gone before its ability resolves, it still deals its last power; nothing is left to hit back at
    @Test
    fun theFiendGoneStillDealsItsLastPower() = scenario {
        alice.battlefield(fiend, "Mountain")
        bob.battlefield(ogre)
        bob.hand(doom)
        alice.activates(fiend, target = ogre)
        bob.castsWithoutCosts(doom, target = fiend)
        playOut()
        expect { fiend.zone shouldBe Zone.Graveyard }
        assertEquals(4, damageOn(ogre))
    }

    // CR 608.2b: its only target gone, nothing happens, to the Fiend neither
    @Test
    fun theFiendsTargetGoneDealsNothingBack() = scenario {
        alice.battlefield(fiend, "Mountain")
        bob.battlefield(ogre)
        bob.hand(doom)
        alice.activates(fiend, target = ogre)
        bob.castsWithoutCosts(doom, target = ogre)
        playOut()
        assertEquals(0, damageOn(fiend))
        expect { fiend.counters(p1p1) shouldBe 0 }
    }

    // CR 608.2c, 120.3d, 702.80a: the two instructions are in order, so the counters of the first make the second smaller
    @Test
    fun aWitheredCreatureHitsBackWithLess() = scenario {
        alice.battlefield(fiend, miasma, "Mountain")
        bob.battlefield(ogre)
        alice.activates(fiend, target = ogre)
        playOut()
        expect {
            ogre.power shouldBe 1
            fiend.zone shouldBe Zone.Battlefield
        }
        assertEquals(1, damageOn(fiend))
    }

    // ---- Target player loses 1 life and reveals their hand.

    // CR 701.20a-b: the whole hand once, and it stays in the hand; nobody else's
    @Test
    fun theAgentShowsOnePlayersHand() = scenario(players = 3) {
        alice.battlefield(agent, "Island", "Swamp")
        bob.hand("Plains")
        carol.hand(bear, "Forest")
        val cards = setOf(card(bear), card("Forest"))
        alice.activates(agent, target = "carol")
        playOut()
        assertEquals(listOf(20, 20, 19), listOf(alice, bob, carol).map { it.life })
        assertEquals(listOf(cards), reveals().map { it.ids.toSet() })
        expect { carol.hand.size shouldBe 2 }
    }

    // CR 609.3: nothing to reveal, the life is lost all the same
    @Test
    fun theAgentDrainsAnEmptyHand() = scenario {
        alice.battlefield(agent, "Island", "Swamp")
        alice.activates(agent, target = "bob")
        playOut()
        assertEquals(19, bob.life)
        assertTrue(reveals().isEmpty())
    }

    // ---- put a +1/+1 counter on target creature for each 1 life you gained

    // CR 118.12, 118.3: paid, declined, and without the mana
    @Test
    fun theFontCountsTheLifeGained() {
        for ((plains, yes, counters) in listOf(Triple(2, true, 3), Triple(2, false, 0), Triple(1, true, 0))) scenario {
            alice.battlefield(font, bear, *lands("Plains", plains))
            alice.hand(balm)
            alice.castsWithoutCosts(balm)
            playOut(bear, may = yes)
            assertEquals(23, alice.life)
            expect { bear.counters(p1p1) shouldBe counters }
        }
    }

    // CR 119.9, 603.2: each gain has its own trigger, amount and payment, also with both on the Stack: 2 for the later, 3 for the earlier
    @Test
    fun eachGainCountsItsOwnLife() = scenario {
        alice.battlefield(font, bear, *lands("Plains", 4))
        alice.hand(balm, tonic)
        alice.castsWithoutCosts(balm)
        resolve()
        targetsIfAsked(bear)
        alice.castsWithoutCosts(tonic)
        resolve()
        targetsIfAsked(bear)
        assertEquals(2, state.stack.size)
        playOut(bear)
        expect { bear.counters(p1p1) shouldBe 5 }
        assertEquals(4, tappedOf(alice))
    }

    // CR 608.2b: no target left, no payment asked
    @Test
    fun theFontAsksNothingWithoutItsTarget() = scenario {
        alice.battlefield(font, bear, *lands("Plains", 2))
        alice.hand(balm)
        bob.hand(doom)
        alice.castsWithoutCosts(balm)
        resolve()
        targetsIfAsked(bear)
        bob.castsWithoutCosts(doom, target = bear)
        resolve()
        resolve()
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        assertEquals(0, tappedOf(alice))
    }

    // CR 109.5: only its controller's gains; any player's creature
    @Test
    fun theFontIgnoresOthersGains() = scenario(players = 3) {
        alice.battlefield(font, *lands("Plains", 2))
        carol.battlefield(ogre)
        alice.hand(balm)
        bob.hand(balm)
        bob.castsWithoutCosts(balm)
        resolve()
        assertTrue(state.stack.isEmpty() && pending == null)
        alice.castsWithoutCosts(balm)
        playOut(ogre)
        expect { ogre.counters(p1p1) shouldBe 3 }
    }

    // ---- a token that's a copy of that creature, except it has haste and "At the beginning of the end step, sacrifice this permanent."

    // CR 707.9a, 702.10b, 701.21a: one token, which attacks at once and is sacrificed by its own ability; a token doesn't trigger the Mirror again
    @Test
    fun theMirrorMakesAHastyCopyForTheTurn() = scenario {
        alice.battlefield(mirror, *lands("Forest", 6))
        alice.hand(bear)
        alice.casts(bear)
        playOut()
        val copy = tokens(bear).single()
        assertEquals(4, tappedOf(alice))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(copy, TargetRef.Player(bob.id)))))
        advanceTo(TurnStep.EndOfCombat)
        assertEquals(18, bob.life)
        advanceTo(TurnStep.End)
        playOut()
        assertTrue(tokens(bear).isEmpty())
        expect { alice.battlefield has bear }
    }

    // CR 118.12
    @Test
    fun theMirrorNeedsThePayment() = scenario {
        alice.battlefield(mirror, *lands("Forest", 4))
        alice.hand(bear)
        alice.casts(bear)
        playOut(may = false)
        assertTrue(tokens(bear).isEmpty())
        assertEquals(2, tappedOf(alice))
    }

    // CR 608.2h, 707.2, 707.9a: a creature that died in response is copied as it last was; a copy of that token has haste and the sacrifice too
    @Test
    fun aCopyOfTheMirrorsTokenIsHastyAndSacrificedToo() = scenario {
        alice.battlefield(mirror, *lands("Forest", 4))
        alice.hand(bear, doubling)
        bob.hand(doom)
        alice.casts(bear)
        allPass()
        bob.castsWithoutCosts(doom, target = bear)
        playOut()
        assertEquals(1, tokens(bear).size)
        alice.castsWithoutCosts(doubling, target = bear)
        playOut()
        assertEquals(2, tokens(bear).size)
        expect { tokens(bear).forEach { CardRef(it, "token") hasKeyword Keyword.Haste } }
        advanceTo(TurnStep.End)
        playOut()
        assertTrue(tokens(bear).isEmpty())
    }

    // CR 513.2: made during an end step it stays until the next one begins, another player's
    @Test
    fun aTokenMadeInTheEndStepStaysUntilTheNext() = scenario {
        alice.battlefield(mirror, *lands("Forest", 4))
        alice.hand(ambusher)
        bob.library("Swamp", "Swamp")
        turn(number = 1, step = TurnStep.End)
        alice.casts(ambusher)
        playOut()
        assertEquals(1, tokens(ambusher).size)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(1, tokens(ambusher).size)
        advanceTo(TurnStep.End, turn = 2)
        playOut()
        assertTrue(tokens(ambusher).isEmpty())
    }

    // ---- You may repeat this process any number of times.

    // CR 608.2c, 701.20a, 202.3: asked after each card with the card's own sentence; each its own reveal and loss (none for a land); the next card stays
    @Test
    fun theCravingGoesOnUntilYouStop() = scenario {
        alice.hand(craving)
        alice.library("Swamp", bear, ogre, "Forest")
        alice.castsWithoutCosts(craving)
        resolve()
        assertEquals("You may repeat this process any number of times.", decision<Decision.May>().text)
        expect { alice.hand has "Swamp" }
        may(true)
        may(true)
        may(false)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        assertEquals(13, alice.life)
        assertEquals(listOf(2, 5), lifeLostBy(alice))
        assertEquals(listOf(1, 1, 1), reveals().map { it.ids.size })
        expect {
            alice.hand.names.toSet() shouldBe setOf("Swamp", bear, ogre)
            alice.library.names shouldBe listOf("Forest")
        }
    }

    // CR 608.2c: once at least, and no more than that when its player stops
    @Test
    fun theCravingOnce() = scenario {
        alice.hand(craving)
        alice.library(bear, ogre)
        alice.castsWithoutCosts(craving)
        resolve()
        may(false)
        assertEquals(18, alice.life)
        expect { alice.library.names shouldBe listOf(ogre) }
    }

    // CR 704.3, 704.5a: no life left is looked at only after the spell, so the process may go on below 0
    @Test
    fun theCravingMayGoBelowZero() = scenario(players = 3) {
        alice.life = 5
        alice.hand(craving)
        alice.library(ogre, bear, "Forest")
        alice.castsWithoutCosts(craving)
        resolve()
        assertEquals(0, alice.life)
        assertFalse(state.player(alice.id).lost)
        may(true)
        assertFalse(state.player(alice.id).lost)
        may(false)
        assertEquals(listOf(5, 2), lifeLostBy(alice))
        assertTrue(state.player(alice.id).lost)
    }

    // CR 608.2d: with no card left to reveal there is nothing to repeat, so nothing is asked; an empty library costs nothing (it isn't a draw, CR 121.5)
    @Test
    fun theCravingEndsWithTheLibrary() {
        for (count in 0..2) scenario {
            alice.hand(craving)
            alice.library(*List(count) { bear }.toTypedArray())
            alice.castsWithoutCosts(craving)
            resolve()
            if (count == 2) may(true)
            assertNull(pending)
            assertTrue(state.stack.isEmpty())
            assertEquals(20 - 2 * count, alice.life)
            assertFalse(state.player(alice.id).lost)
            expect { alice.hand.size shouldBe count }
        }
    }
}
