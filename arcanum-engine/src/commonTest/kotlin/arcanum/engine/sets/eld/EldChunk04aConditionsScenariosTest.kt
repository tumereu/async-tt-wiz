package arcanum.engine.sets.eld

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/** ELD chunk 04a: an upkeep sacrifice whose fallback is a list of instructions for two players, damage dealt in full to each target when
 * enough red mana was spent, damage to one creature you choose then a draw, an artifact animated then given counters, a random discard
 * followed by a draw only when a card was discarded, and a mass base power and toughness with trample. */
class EldChunk04aConditionsScenariosTest {
    private val ruin = Cards.invent("Ruin Prophesied", "{2}{W}{B}", "Enchantment",
        "At the beginning of each player's upkeep, that player sacrifices a nonland, nontoken permanent of their choice. If that player can't, they discard a card, they lose 2 life, you draw a card, you gain 2 life, you create a 2/2 white Knight creature token with vigilance, then you sacrifice Ruin Prophesied.")
    private val torrent = Cards.invent("Cleaving Torrent", "{6}{R}", "Sorcery",
        "Cleaving Torrent deals 7 damage divided as you choose among one, two, or three targets. If at least seven red mana was spent to cast this spell, instead Cleaving Torrent deals 7 damage to each of those permanents and/or players.")
    private val steward = Cards.invent("Cruel Steward", "{3}{B}", "Creature — Human Noble",
        "When Cruel Steward enters, you may have it deal 2 damage to another creature you control. If you do, draw a card.", "4/2")
    private val elders = Cards.invent("Forge Elders", "{6}{U}", "Creature — Human Artificer", """
        Artifact creatures you control have flying.
        At the beginning of combat on your turn, you may have target noncreature artifact you control become a 0/0 artifact creature. If you do, put four +1/+1 counters on it.
    """, "4/4")
    private val ogre = Cards.invent("Brainrattler Ogre", "{3}{R}", "Creature — Ogre",
        "Whenever Brainrattler Ogre deals damage to an opponent, that player discards a card at random. If the player does, they draw a card.", "4/3")
    private val vasko = Cards.invent("Vasko, the Beguiler", "{4}{G}{U}", "Legendary Planeswalker — Oko", """
        [+1]: Put two +1/+1 counters on up to one target creature you control.
        [0]: Until end of turn, Vasko becomes a copy of target creature you control. Prevent all damage that would be dealt to him this turn.
        [−7]: Until end of turn, each creature you control has base power and toughness 10/10 and gains trample.
    """, loyalty = "4")
    private val squire = Cards.invent("Tallow Squire", "{1}{W}", "Creature — Human Knight", "", "2/2")
    private val warden = Cards.invent("Tallow Warden", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val hall = Cards.invent("Eld Sheltered Hall", "{2}{W}", "Enchantment", "Prevent all damage that would be dealt to creatures you control.")
    private val colossus = Cards.invent("Basalt Colossus", "{6}", "Artifact Creature — Golem", "", "7/7")
    private val trinket = Cards.invent("Brass Trinket", "{1}", "Artifact")

    // CR 701.21a, 608.2c; three players: Bob controls only lands on his upkeep, so he discards and loses 2 life, and Alice (the enchantment's
    // controller) draws, gains 2 life, creates the Knight and sacrifices the enchantment; Carol is untouched
    @Test
    fun ruinFallsBackWhenTheUpkeepPlayerCantSacrifice() = scenario(players = 3) {
        alice.battlefield(ruin)
        bob.battlefield("Forest")
        bob.hand("Island")
        alice.library("Plains", "Plains")
        bob.library("Plains", "Plains")
        carol.library("Plains", "Plains")
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect {
            bob.graveyard has "Island"
            bob.life shouldBe 18
            alice.life shouldBe 22
            carol.life shouldBe 20
            alice.hand has "Plains"
            alice.battlefield has "Knight Token"
            alice.graveyard has ruin
        }
    }

    // CR 701.21a: Bob has a nonland, nontoken permanent, so he sacrifices it and nothing else happens
    @Test
    fun ruinTakesAPermanentWhenThereIsOne() = scenario {
        alice.battlefield(ruin)
        bob.battlefield("Forest", squire)
        bob.hand("Island")
        alice.library("Plains", "Plains")
        bob.library("Plains", "Plains")
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect {
            bob.graveyard has squire
            bob.hand has "Island"
            bob.life shouldBe 20
            alice.life shouldBe 20
            alice.battlefield has ruin
        }
    }

    // CR 601.2d, 601.2h, 608.2c; three players: the damage is divided as it is cast, but with seven red mana spent each target is dealt 7
    @Test
    fun cleavingTorrentWithSevenRedDealsSevenToEach() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(colossus)
        alice.hand(torrent)
        alice.casts(torrent, targets = listOf(colossus, "bob", "carol"))
        assertTrue(pending is Decision.Divide, "pending: $pending")
        answer(Answer.Division(listOf(Share(target(colossus), 5), Share(target("bob"), 1), Share(target("carol"), 1))))
        playOut()
        expect {
            bob.graveyard has colossus
            bob.life shouldBe 13
            carol.life shouldBe 13
        }
    }

    // CR 601.2d, 120.3: one red mana only: the damage is dealt as divided
    @Test
    fun cleavingTorrentWithoutSevenRedDealsTheDivision() = scenario(players = 3) {
        alice.battlefield("Mountain", "Island", "Island", "Island", "Island", "Island", "Island")
        bob.battlefield(colossus)
        alice.hand(torrent)
        alice.casts(torrent, targets = listOf(colossus, "bob", "carol"))
        answer(Answer.Division(listOf(Share(target(colossus), 5), Share(target("bob"), 1), Share(target("carol"), 1))))
        playOut()
        expect {
            bob.battlefield has colossus
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 608.2c, 608.2d: one creature Alice chooses as it resolves (not each other creature), then she draws
    @Test
    fun stewardDamagesTheChosenCreatureAndDraws() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", squire, warden)
        alice.hand(steward)
        alice.library("Plains")
        alice.casts(steward)
        playOut(squire)
        expect {
            alice.graveyard has squire
            alice.battlefield has warden
            alice.battlefield has steward
            alice.hand has "Plains"
        }
    }

    // CR 118.3, 118.12: with no other creature Alice can't have it deal the damage, whatever she says, so she draws nothing (aer fixes: the reason
    // was "no damage was dealt", which prevented damage shows to be wrong)
    @Test
    fun stewardDrawsNothingWithoutAnotherCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(steward)
        alice.library("Plains")
        alice.casts(steward)
        playOut()
        expect {
            alice.battlefield has steward
            alice.hand.size shouldBe 0
        }
    }

    // CR 118.12, 615.1: the damage to the Squire is prevented; "if you do" checks that Alice chose to have it dealt, not what happened, so she draws
    @Test
    fun stewardDrawsWhenItsDamageIsPrevented() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", squire, hall)
        alice.hand(steward)
        alice.library("Plains")
        alice.casts(steward)
        playOut(squire)
        expect {
            alice.battlefield has squire
            squire.view.obj?.damage shouldBe 0
            alice.hand has "Plains"
        }
    }

    // CR 205.1b, 613.4b-c, 122.1a: the artifact becomes a 0/0 artifact creature, gets four +1/+1 counters and flies
    @Test
    fun eldersAnimateTheArtifactWithCounters() = scenario {
        alice.battlefield(elders, trinket)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(trinket)
        expect {
            trinket.power shouldBe 4
            trinket.toughness shouldBe 4
            trinket.counters(CounterKind.PowerToughness(1, 1)) shouldBe 4
            trinket hasKeyword Keyword.Flying.kind
        }
    }

    // CR 701.9b, 608.2c: a card was discarded at random, so Bob draws one
    @Test
    fun ogreDiscardThenDraw() = scenario {
        alice.battlefield(ogre)
        bob.hand("Island")
        bob.library("Plains")
        turn(step = TurnStep.DeclareAttackers)
        alice.attacks(ogre, defender = "bob")
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect {
            bob.life shouldBe 16
            bob.graveyard has "Island"
            bob.hand has "Plains"
        }
    }

    // CR 608.2c: with an empty hand nothing is discarded, so Bob draws nothing
    @Test
    fun ogreNoDiscardNoDraw() = scenario {
        alice.battlefield(ogre)
        bob.library("Plains")
        turn(step = TurnStep.DeclareAttackers)
        alice.attacks(ogre, defender = "bob")
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect {
            bob.life shouldBe 16
            bob.hand.size shouldBe 0
        }
    }

    // CR 613.4b-c, 611.2c: base 10/10 with a +1/+1 counter on top is 11/11; both gain trample
    @Test
    fun vaskoMakesEachCreatureTenTen() = scenario {
        alice.battlefield(vasko, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield(squire, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.battlefield(warden)
        alice.activates(vasko, ability = 2)
        resolveAll()
        expect {
            squire.power shouldBe 11
            squire.toughness shouldBe 11
            warden.power shouldBe 10
            warden hasKeyword Keyword.Trample.kind
            squire hasKeyword Keyword.Trample.kind
        }
    }
}
