package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** IKO chunk 07: cycling, part 2. */
class IkoChunk07CyclingScenariosTest {
    private val grotto = Cards.invent("Emberwild Trine Grotto", null, "Land — Forest Island Mountain", """
        ({T}: Add {G}, {U}, or {R}.)
        This land enters tapped.
        Cycling {3} ({3}, Discard this card: Draw a card.)
    """.trimIndent())
    private val talons = Cards.invent("Rending Talons", "{1}{R}", "Instant", """
        Target creature gains double strike until end of turn.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val haze = Cards.invent("Choking Haze", "{2}{B}", "Instant", """
        Creatures your opponents control get -1/-1 until end of turn.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val resolve = Cards.invent("Packhunter Resolve", "{1}{W}", "Instant", """
        Target creature gets +2/+2 until end of turn. If it's blocking, instead put two +1/+1 counters on it.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val lifeguard = Cards.invent("Brave Lifeguard", "{1}{W}", "Creature — Human Soldier", """
        Whenever you cycle another card for the first time each turn, create a 1/1 white Human Soldier creature token.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent(), "3/1")
    private val hunter = Cards.invent("Maelstrom Hunter", "{5}{U}", "Enchantment", """
        Whenever you cast a noncreature spell, create an X/X blue Shark creature token with flying, where X is that spell's mana value.
        Cycling {X}{1}{U} ({X}{1}{U}, Discard this card: Draw a card.)
        When you cycle this card, create an X/X blue Shark creature token with flying.
    """.trimIndent())
    private val omen = Cards.invent("Gloomtide Omen", "{1}{U}", "Enchantment", """
        Whenever you draw a card, put a foreshadow counter on this enchantment.
        Remove eight foreshadow counters from this enchantment: Create an 8/8 blue Kraken creature token.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val rigging = Cards.invent("Torn Rigging", "{1}{R}", "Instant", """
        Choose one —
        • Destroy target artifact.
        • Torn Rigging deals 4 damage to target creature with flying.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val bear = Cards.invent("Fernback Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val bird = Cards.invent("Cloudskipper", "{3}{U}", "Creature — Bird", "Flying", "3/3")
    private val vase = Cards.invent("Plain Vase", "{1}", "Artifact", "")
    private val quarry = Cards.invent("Simple Quarry", "{1}{B}", "Instant", """
        Destroy target creature with mana value 2 or less.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())

    // CR 614.1c: the triome enters tapped
    @Test
    fun triomeEntersTapped() = scenario {
        alice.hand(grotto)
        alice.plays(grotto)
        expect { grotto.tapped shouldBe true }
    }

    // CR 702.4a, 611.2a
    @Test
    fun talonsGiveDoubleStrike() = scenario {
        alice.battlefield("Mountain", "Mountain", bear)
        alice.hand(talons)
        alice.casts(talons, target = bear)
        allPass()
        expect { bear hasKeyword Keyword.DoubleStrike.kind }
    }

    // CR 611.2a: only creatures of opponents (each of them in a 3-player game) shrink
    @Test
    fun hazeShrinksEachOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", bear)
        bob.battlefield(Cards.invent("Bob Cub", "{1}{G}", "Creature — Bear", "", "2/2"))
        carol.battlefield(Cards.invent("Carol Cub", "{1}{G}", "Creature — Bear", "", "3/3"))
        alice.hand(haze)
        alice.casts(haze)
        allPass()
        expect {
            bear.power shouldBe 2
            "Bob Cub".power shouldBe 1
            "Carol Cub".power shouldBe 2
            "Carol Cub".toughness shouldBe 2
        }
    }

    // CR 608.2c: a blocking target gets the counters instead of the pump; CR 122.1
    @Test
    fun resolveGivesCountersToABlocker() = scenario {
        alice.battlefield(bear)
        bob.battlefield("Plains", "Plains", Cards.invent("Hill Guard", "{1}{W}", "Creature — Soldier", "", "2/2"))
        bob.hand(resolve)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        allPass()
        bob.blocks("Hill Guard" to bear)
        alice.passes()
        bob.casts(resolve, target = "Hill Guard")
        allPass()
        expect {
            "Hill Guard".counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            "Hill Guard".power shouldBe 4
        }
    }

    // CR 608.2c: a target that isn't blocking just gets +2/+2
    @Test
    fun resolvePumpsAnUnblockingCreature() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(resolve)
        alice.casts(resolve, target = bear)
        allPass()
        expect {
            bear.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
            bear.power shouldBe 4
        }
    }

    // CR 603.2, 702.29c: only the first other card cycled each turn makes a token; cycling the Lifeguard itself makes none
    @Test
    fun lifeguardTriggersOncePerTurnForOtherCards() = scenario {
        alice.battlefield(lifeguard, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(quarry, talons)
        alice.library("Island", "Island", "Island")
        alice.activates(quarry)
        resolveAll()
        alice.activates(talons)
        resolveAll()
        expect {
            alice.battlefield.size shouldBe 8
            "Human Soldier Token".power shouldBe 1
        }
    }

    // CR 702.29c: cycling Brave Lifeguard itself isn't "another card"
    @Test
    fun lifeguardCyclingItselfMakesNoToken() = scenario {
        alice.hand(lifeguard)
        alice.library("Island")
        alice.battlefield("Swamp", "Swamp")
        alice.activates(lifeguard)
        resolveAll()
        expect { alice.battlefield.size shouldBe 2 }
    }

    // CR 202.3, 107.3: the shark is as big as the spell's mana value
    @Test
    fun hunterMakesASharkOfTheSpellsManaValue() = scenario {
        alice.battlefield(hunter, "Mountain", "Mountain", bear)
        alice.hand(talons)
        alice.casts(talons, target = bear)
        resolveAll()
        expect {
            "Shark Token".power shouldBe 2
            "Shark Token".toughness shouldBe 2
            "Shark Token" hasKeyword Keyword.Flying.kind
        }
    }

    // CR 702.29c, 107.3k: X of the cycling cost is the shark's size
    @Test
    fun hunterCycledMakesASharkOfX() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Mountain", "Mountain")
        alice.hand(hunter)
        alice.library("Island")
        alice.activates(hunter, x = 3)
        resolveAll()
        expect {
            "Shark Token".power shouldBe 3
            "Shark Token".toughness shouldBe 3
            alice.hand has "Island"
        }
    }

    // CR 603.2, 122.1, 118.1: each draw (a cycling draw too) adds a counter; eight counters pay for the Kraken
    @Test
    fun omenCountsDrawsAndMakesAKraken() = scenario {
        alice.battlefield(omen, "Swamp", "Swamp", counters = listOf(CounterKind.Named("foreshadow") to 7))
        alice.hand(quarry)
        alice.library("Island")
        alice.activates(quarry)
        resolveAll()
        expect { omen.counters(CounterKind.Named("foreshadow")) shouldBe 8 }
        alice.activates(omen)
        resolveAll()
        expect {
            omen.counters(CounterKind.Named("foreshadow")) shouldBe 0
            "Kraken Token".power shouldBe 8
            "Kraken Token".toughness shouldBe 8
        }
    }

    // CR 700.2: the first mode destroys an artifact
    @Test
    fun riggingDestroysAnArtifact() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(rigging)
        bob.battlefield(vase)
        alice.casts(rigging, target = vase, modes = listOf(0))
        resolveAll()
        expect { vase.zone shouldBe Zone.Graveyard }
    }

    // CR 700.2, 120.3: the second mode deals 4 damage to a creature with flying
    @Test
    fun riggingHitsAFlyingCreatureFor4() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(rigging)
        bob.battlefield(bird, bear)
        alice.casts(rigging, target = bird, modes = listOf(1))
        resolveAll()
        expect { bird.zone shouldBe Zone.Graveyard }
    }
}
