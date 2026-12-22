package arcanum.engine.sets.rna

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import kotlin.test.Test

/** RNA chunk 03, played: what a creature does when its spectacle cost was paid: an enters trigger with that intervening if (each of two
 * opponents discards, nothing when cast for its mana cost) and an "instead" sentence checked on resolution (last known information once
 * the creature died), and an upkeep trigger that damages each player before checking its controller's life. Spectacle itself is played
 * in rvr chunk 11; the other cards are mechanically the same as tested ones. */
class RnaChunk03SpectacleScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val reminder = "(You may cast this spell for its spectacle cost rather than its mana cost if an opponent lost life this turn.)"
    private val spark = Cards.invent("Rna03 Spark", "{R}", "Sorcery", "Rna03 Spark deals 1 damage to any target.")
    private val jolt = Cards.invent("Rna03 Jolt", "{R}", "Instant", "Rna03 Jolt deals 2 damage to target creature.")
    private val demon = Cards.invent("Gantry Demon", "{2}{B}{R}", "Creature — Demon", """
        Spectacle {3}{B}{R} $reminder
        When this creature enters, if its spectacle cost was paid, each opponent discards a card.
    """, "4/2")
    private val carouser = Cards.invent("Rix Maadi Carouser", "{1}{R}", "Creature — Human Shaman", """
        Spectacle {2}{B}{R} $reminder
        When this creature enters, discard a card, then draw a card. If this creature's spectacle cost was paid, instead discard your hand, then draw three cards.
    """, "2/2")
    private val spawn = Cards.invent("Spawn of Tumult", "{2}{B}{B}", "Creature — Demon", """
        Spectacle {1}{B}{B} $reminder
        Flying, trample
        At the beginning of your upkeep, this creature deals 1 damage to each player. Then if you have 10 or less life, put a +1/+1 counter on this creature.
    """, "4/4")

    // CR 702.137a, 601.2b (cast for its spectacle cost); CR 603.4: the intervening if holds; CR 701.9a, 101.4: each opponent discards, not you
    @Test
    fun spectacleDemonMakesEachOpponentDiscard() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Swamp", "Swamp", "Swamp")
        alice.hand(spark, demon, "Plains")
        bob.hand("Island")
        carol.hand("Forest")
        alice.casts(spark, target = "carol")
        resolve()
        alice.casts(demon, way = alternativeOf(demon, Keyword.Spectacle.Kind))
        resolveAll()
        expect {
            alice.battlefield has demon
            bob.graveyard has "Island"
            carol.graveyard has "Forest"
            alice.hand has "Plains"
        }
    }

    // CR 603.4: cast for its mana cost while spectacle was available, the enters trigger doesn't trigger
    @Test
    fun demonCastForItsManaCostMakesNoOneDiscard() = scenario {
        alice.battlefield("Mountain", "Mountain", "Swamp", "Swamp", "Swamp")
        alice.hand(spark, demon)
        bob.hand("Island")
        alice.casts(spark, target = "bob")
        resolve()
        alice.casts(demon)
        resolveAll()
        expect {
            alice.battlefield has demon
            bob.hand has "Island"
            stack.isEmpty()
        }
    }

    // CR 608.2h: the creature died before its trigger resolved, so "this creature's spectacle cost was paid" reads its last known
    // information; CR 608.2c: "instead" discards the hand and draws three cards rather than looting
    @Test
    fun spectacleCarouserDiscardsTheHandAndDrawsThreeAfterDying() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Swamp")
        alice.hand(spark, carouser, jolt, "Plains", "Forest")
        alice.library("Island", "Island", "Island", "Swamp")
        alice.casts(spark, target = "bob")
        resolve()
        alice.casts(carouser, way = alternativeOf(carouser, Keyword.Spectacle.Kind))
        resolve()
        alice.casts(jolt, target = carouser)
        resolve()
        expect { alice.graveyard has carouser }
        resolveAll()
        expect {
            alice.graveyard has "Plains"
            alice.graveyard has "Forest"
            alice.hand.names shouldBe listOf("Island", "Island", "Island")
        }
    }

    // CR 608.2c: cast for its mana cost, the creature's controller discards a card, then draws a card
    @Test
    fun carouserCastForItsManaCostLoots() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(carouser, "Plains", "Forest")
        alice.library("Island", "Swamp")
        alice.casts(carouser)
        resolveAll()
        alice.chooses("Plains")
        resolveAll()
        expect {
            alice.graveyard has "Plains"
            alice.hand.names.sortedBy { it } shouldBe listOf("Forest", "Island")
        }
    }

    /** The upkeep trigger deals 1 damage to each of three players and then checks its controller's life total after the damage (11
     * becomes 10, the counter is put; 12 becomes 11, it isn't). */
    // CR 608.2c (instructions in written order), 120.3a; CR 603.6: not an intervening if, so it triggers whatever the life total
    @Test
    fun spawnGrowsWhenItsDamageLeavesItsControllerAtTenLife() = spawnUpkeep(life = 11, counters = 1)

    // CR 608.2c, 120.3a
    @Test
    fun spawnDoesNotGrowWhenItsControllerStaysAboveTenLife() = spawnUpkeep(life = 12, counters = 0)

    private fun spawnUpkeep(life: Int, counters: Int) = scenario(players = 3) {
        alice.battlefield(spawn)
        alice.life = life
        turn(number = 3, step = TurnStep.Upkeep)
        beginStep(TurnStep.Upkeep)
        resolveAll()
        expect {
            alice.life shouldBe life - 1
            bob.life shouldBe 19
            carol.life shouldBe 19
            spawn.counters(p1p1) shouldBe counters
        }
    }
}
