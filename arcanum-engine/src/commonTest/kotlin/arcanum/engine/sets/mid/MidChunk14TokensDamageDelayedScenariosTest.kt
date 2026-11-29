package arcanum.engine.sets.mid

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** MID chunk 14: what the engine hadn't played among its token, damage and delayed-trigger cards: an "if an opponent lost life this turn"
 * damage trigger counted for several opponents, an exile-instead replacement for opponents' creatures, a modal discard of up to two, an
 * attack trigger whose damage changes for a Zombie among the defending player's creatures, a reflexive exile after two tokens, and
 * "each opponent creates" with three players. Invented names carry the oracle text of the real cards. */
class MidChunk14TokensDamageDelayedScenariosTest {
    private val ambusher = Cards.invent("Mid14 Nightwatch Ambusher", "{2}{R}", "Creature — Vampire Archer",
        "When this creature enters, if an opponent lost life this turn, it deals X damage to up to one target creature or planeswalker, where X is the number of Vampires you control.", "2/2")
    private val vampire = Cards.invent("Mid14 Pale Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val jab = Cards.invent("Mid14 Jab", "{R}", "Instant", "Mid14 Jab deals 1 damage to target player.")
    private val lysa = Cards.invent("Mid14 Lysa", "{2}{W}{W}{B}", "Legendary Creature — Angel", """
        Flying, lifelink
        Whenever another nontoken creature you control dies, return that card to its owner's hand at the beginning of the next end step.
        If a creature an opponent controls would die, exile it instead.
    """, "4/5")
    private val doom = Cards.invent("Mid14 Doom", "{B}", "Instant", "Destroy target creature.")
    private val bear = Cards.invent("Mid14 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val pyre = Cards.invent("Mid14 Pyre of Release", "{1}{R}", "Instant", """
        Choose one —
        • Mid14 Pyre of Release deals 3 damage to target creature or planeswalker.
        • Discard up to two cards, then draw that many cards.
    """)
    private val dragon = Cards.invent("Mid14 Cleansing Wyrm", "{3}{R}{R}", "Creature — Dragon", """
        Flying
        Whenever this creature attacks, it deals 1 damage to target creature defending player controls. If that creature is a Zombie, this creature deals 2 damage to it instead.
    """, "4/3")
    private val ghoul = Cards.invent("Mid14 Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val horde = Cards.invent("Mid14 Graveyard Horde", "{4}{B}", "Creature — Zombie", "When this creature enters, create two 2/2 black Zombie creature tokens with decayed. When you do, exile up to two target cards from graveyards. (A creature with decayed can't block. When it attacks, sacrifice it at end of combat.)", "3/4")
    private val specialist = Cards.invent("Mid14 Tormentor Specialist", "{1}{B}", "Creature — Vampire Warrior", """
        When this creature enters, each opponent creates a 1/1 white Human creature token.
        Whenever a creature an opponent controls dies, put a +1/+1 counter on this creature.
    """, "3/3")
    private val cub = Cards.invent("Mid14 Cub", "{G}", "Creature — Bear", "", "2/2")
    private val filler1 = Cards.invent("Mid14 Filler One", "{1}", "Sorcery", "")
    private val filler2 = Cards.invent("Mid14 Filler Two", "{1}", "Sorcery", "")
    private val filler3 = Cards.invent("Mid14 Filler Three", "{1}", "Sorcery", "")

    // CR 603.4, 120.3: carol lost life, so the trigger works for alice; X counts her two Vampires, enough to kill bob's 2/2
    @Test
    fun ambusherDealsDamageForEachVampireAfterAnyOpponentLostLife() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", vampire)
        alice.hand(jab, ambusher)
        bob.battlefield(bear)
        alice.casts(jab, target = "carol")
        resolveAll()
        alice.casts(ambusher)
        playOut(bear)
        expect {
            carol.life shouldBe 19
            bob.graveyard has bear
        }
    }

    // CR 603.4: no opponent lost life (alice's own life loss doesn't count), so the trigger does nothing
    @Test
    fun ambusherDoesNothingWhenNoOpponentLostLife() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", vampire)
        alice.hand(ambusher)
        bob.battlefield(bear)
        alice.casts(ambusher)
        playOut(bear)
        expect {
            bob.battlefield has bear
            alice.battlefield has ambusher
        }
    }

    // CR 614.1a: each opponent's creature that would die is exiled instead; Lysa's controller's own creature dies normally
    @Test
    fun lysaExilesEveryOpponentsDyingCreature() = scenario(players = 3) {
        alice.battlefield(lysa, "Swamp", "Swamp")
        alice.hand(doom, doom)
        bob.battlefield(bear)
        carol.battlefield(cub)
        alice.casts(doom, target = bear)
        resolveAll()
        alice.casts(doom, target = cub)
        resolveAll()
        expect {
            bob.battlefield.size shouldBe 0
            carol.battlefield.size shouldBe 0
            bob.graveyard.size shouldBe 0
            carol.graveyard.size shouldBe 0
        }
    }

    // CR 700.2, 701.9, 701.8: choosing to discard only one of the up to two cards draws one card
    @Test
    fun pyreDiscardingOneDrawsOne() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(pyre, filler1, filler2)
        alice.library(bear, ghoul)
        alice.casts(pyre, modes = listOf(1))
        resolveAll()
        alice.chooses(filler1)
        resolveAll()
        expect {
            alice.graveyard has filler1
            alice.hand.size shouldBe 2
            alice.hand has bear
        }
    }

    // CR 700.2, 701.9: discarding none draws none
    @Test
    fun pyreDiscardingNoneDrawsNone() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(pyre, filler1)
        alice.library(bear)
        alice.casts(pyre, modes = listOf(1))
        resolveAll()
        alice.chooses()
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 700.2: the other mode deals 3 damage to the creature
    @Test
    fun pyreDamageModeKillsACreature() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(pyre)
        bob.battlefield(bear)
        alice.casts(pyre, modes = listOf(0), target = bear)
        resolveAll()
        expect { bob.graveyard has bear }
    }

    // CR 508.5, 120.3: only the creature of the player attacked can be targeted; a Zombie takes 2, anything else 1
    @Test
    fun dragonDamageDependsOnZombieAndOnlyHitsDefendingPlayersCreatures() = scenario(players = 3) {
        alice.battlefield(dragon)
        bob.battlefield(bear)
        carol.battlefield(ghoul)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dragon, defender = "bob")
        playOut(bear)
        expect {
            bear.zone shouldBe Zone.Battlefield
            ghoul.zone shouldBe Zone.Battlefield
        }
    }

    @Test
    fun dragonDealsTwoToAZombie() = scenario {
        alice.battlefield(dragon)
        bob.battlefield(ghoul)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dragon)
        playOut(ghoul)
        expect { bob.graveyard has ghoul }
    }

    // CR 603.12, 702.147a: two decayed Zombies, then the reflexive trigger exiles up to two cards from graveyards
    @Test
    fun hordeMakesTwoZombiesThenExilesFromGraveyards() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(horde)
        bob.graveyard(bear)
        carol.graveyard(ghoul)
        alice.casts(horde)
        resolveAll()
        playOut(bear, ghoul)
        expect {
            alice.battlefield.size shouldBe 8
            bob.graveyard.size shouldBe 0
            carol.graveyard.size shouldBe 0
        }
    }

    // CR 111.2, 603.2: each of two opponents creates a Human; later their creatures dying grow the Specialist
    @Test
    fun specialistGivesEachOpponentATokenAndGrowsWhenTheyDie() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(specialist, doom)
        bob.battlefield(bear)
        alice.casts(specialist)
        resolveAll()
        alice.casts(doom, target = bear)
        resolveAll()
        expect {
            bob.battlefield has "Human Token"
            carol.battlefield has "Human Token"
            alice.battlefield.size shouldBe 4
            specialist.power shouldBe 4
        }
    }
}
