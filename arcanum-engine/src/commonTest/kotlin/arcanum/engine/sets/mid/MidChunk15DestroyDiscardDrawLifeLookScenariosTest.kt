package arcanum.engine.sets.mid

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** MID chunk 15: what the engine hadn't played among its destroy, draw, life and gained-ability cards: destroy with a life loss, destroy
 * limited by flying or toughness, a three-mode spell, a once-each-turn draw, first strike only while attacking, and the three
 * "an opponent has more" conditions with three players. Invented names carry the oracle text of the real cards. */
class MidChunk15DestroyDiscardDrawLifeLookScenariosTest {
    private val grasp = Cards.invent("Mid15 Hellish Clutch", "{1}{B}", "Instant", "Destroy target creature. You lose 2 life.")
    private val topple = Cards.invent("Mid15 Topple", "{1}{G}", "Instant", "Destroy target creature with flying.")
    private val volley = Cards.invent("Mid15 Gilded Volley", "{2}{W}", "Instant", "Destroy target creature with toughness 4 or greater.")
    private val wild = Cards.invent("Mid15 Back to the Wild", "{1}{G}", "Instant", """
        Choose one —
        • Destroy target artifact.
        • Destroy target enchantment.
        • Exile target card from a graveyard.
    """)
    private val doom = Cards.invent("Mid15 Doom", "{B}", "Instant", "Destroy target creature.")
    private val scavenger = Cards.invent("Mid15 Grim Scavenger", "{2}{B}", "Creature — Human Rogue",
        "Whenever one or more other creatures die, draw a card. This ability triggers only once each turn.", "1/3")
    private val sting = Cards.invent("Mid15 Crimson Sting", "{R}", "Creature — Vampire Warrior", """
        This creature has first strike as long as it's attacking.
        {2}{R}: This creature gets +2/+0 until end of turn.
    """, "1/1")
    private val festival = Cards.invent("Mid15 Dusk Festival", "{1}{W}", "Sorcery", """
        If an opponent has more life than you, you gain 4 life.
        If an opponent controls more creatures than you, create two 1/1 white Human creature tokens.
        If an opponent has more cards in hand than you, draw a card.
    """)
    private val bear = Cards.invent("Mid15 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val bird = Cards.invent("Mid15 Bird", "{1}{U}", "Creature — Bird", "Flying", "1/1")
    private val giant = Cards.invent("Mid15 Giant", "{3}{G}", "Creature — Giant", "", "3/4")
    private val relic = Cards.invent("Mid15 Relic", "{1}", "Artifact", "")
    private val aura = Cards.invent("Mid15 Blessing", "{1}{W}", "Enchantment", "")
    private val filler1 = Cards.invent("Mid15 Filler One", "{1}", "Sorcery", "")
    private val filler2 = Cards.invent("Mid15 Filler Two", "{1}", "Sorcery", "")

    // CR 701.8, 119.3: the creature is destroyed, then the caster loses 2 life
    @Test
    fun graspDestroysAndCostsTwoLife() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(grasp)
        bob.battlefield(bear)
        alice.casts(grasp, target = bear)
        resolveAll()
        expect {
            bob.graveyard has bear
            alice.life shouldBe 18
        }
    }

    // CR 115.1, 702.9: a creature with flying is the only legal target, so the other creature stays
    @Test
    fun toppleDestroysTheFlyerOnly() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(topple)
        bob.battlefield(bear, bird)
        alice.casts(topple, target = bird)
        resolveAll()
        expect {
            bob.graveyard has bird
            bob.battlefield has bear
        }
    }

    // CR 208.1: toughness 4 is enough; the 2/2 isn't a legal target but the 3/4 is
    @Test
    fun volleyDestroysToughnessFourOrGreater() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(volley)
        bob.battlefield(bear, giant)
        alice.casts(volley, target = giant)
        resolveAll()
        expect {
            bob.graveyard has giant
            bob.battlefield has bear
        }
    }

    // CR 700.2: each of three modes with its own target
    @Test
    fun wildDestroysAnArtifact() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(wild)
        bob.battlefield(relic, aura)
        alice.casts(wild, modes = listOf(0), target = relic)
        resolveAll()
        expect {
            bob.graveyard has relic
            bob.battlefield has aura
        }
    }

    @Test
    fun wildDestroysAnEnchantment() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(wild)
        bob.battlefield(relic, aura)
        alice.casts(wild, modes = listOf(1), target = aura)
        resolveAll()
        expect {
            bob.graveyard has aura
            bob.battlefield has relic
        }
    }

    @Test
    fun wildExilesACardFromAGraveyard() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(wild)
        bob.graveyard(bear)
        alice.casts(wild, modes = listOf(2), target = bear)
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 0
            bob.exile has bear
        }
    }

    // CR 603.2c, 603.4: two creatures dying in one turn, in separate events, draw only one card
    @Test
    fun scavengerDrawsOnlyOncePerTurn() = scenario {
        alice.battlefield(scavenger, "Swamp", "Swamp")
        alice.hand(doom, doom)
        alice.library(filler1, filler2)
        bob.battlefield(bear, giant)
        alice.casts(doom, target = bear)
        resolveAll()
        alice.casts(doom, target = giant)
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 2
            alice.hand has filler1
            alice.hand.size shouldBe 1
        }
    }

    // CR 603.2c: another creature, not the Scavenger itself, has to die
    @Test
    fun scavengerDoesNotDrawForItself() = scenario {
        alice.battlefield(scavenger, "Swamp")
        alice.hand(doom)
        alice.library(filler1)
        alice.casts(doom, target = scavenger)
        resolveAll()
        expect {
            alice.graveyard has scavenger
            alice.hand.size shouldBe 0
        }
    }

    // CR 611.3a, 702.7, 510.4: while attacking it has first strike, so it kills a blocking 1/1 and survives
    @Test
    fun stingHasFirstStrikeOnlyWhileAttacking() = scenario {
        alice.battlefield(sting)
        bob.battlefield(bird)
        expect { sting lacksKeyword Keyword.FirstStrike.kind }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sting)
        allPass()
        bob.blocks(bird to sting)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has bird
            alice.battlefield has sting
        }
    }

    // CR 608.2c, 102.3: carol alone has more life, more creatures and more cards, which is enough as "an opponent"; the checks happen in order
    @Test
    fun festivalChecksAnyOpponentWithThreePlayers() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(festival)
        alice.library(filler1)
        carol.life = 25
        carol.battlefield(bear, giant)
        carol.hand(filler1, filler2)
        alice.casts(festival)
        resolveAll()
        expect {
            alice.life shouldBe 24
            alice.battlefield.size shouldBe 4
            alice.hand has filler1
        }
    }

    // CR 608.2c: no opponent has more of anything, so nothing happens
    @Test
    fun festivalDoesNothingWhenNoOpponentHasMore() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(festival)
        alice.library(filler1)
        alice.casts(festival)
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.battlefield.size shouldBe 3
            alice.hand.size shouldBe 0
        }
    }
}
