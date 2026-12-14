package arcanum.engine.sets.znr

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.fin.choose
import kotlin.test.Test

/**
 * The ZNR cards of chunk 13 that give the engine something new, in three players where opponents matter: a played card
 * exiled by a combat-damage trigger, "enters with counters" (fixed and by colors spent), counter-based menace, a counter
 * lord's death triggers, a tapped artifact that sacrifices for a card, an opponent's spell targeting a creature with a
 * counter, creatures that are Forest lands, a reflexive trigger after returning a land, and each player sacrificing.
 */
class ZnrChunk13MoveCountersReplacementSacrificeScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val runner = Cards.invent("Gritlock Night-Runner", "{2}{R}", "Creature — Goblin Rogue", """
        Whenever this creature deals combat damage to a player, exile the top card of your library. You may play that card this turn.
    """, "2/3")
    private val constrictor = Cards.invent("Hagri Constrictor", "{2}{B}", "Creature — Snake", """
        This creature enters with two +1/+1 counters on it.
        Each creature you control with a +1/+1 counter on it has menace. (A creature with menace can't be blocked except by two or more creatures.)
    """, "0/0")
    private val cub = Cards.invent("Znr Plain Cub", "{1}{B}", "Creature — Bear", "", "2/2")
    private val supplies = Cards.invent("Spare Provisions", "{2}", "Artifact", """
        This artifact enters tapped.
        When this artifact enters, draw a card.
        {2}, {T}, Sacrifice this artifact: Draw a card.
    """)
    private val springmoor = Cards.invent("Springmoor Cleric", "{4}{G}", "Creature — Elf Cleric",
        "This creature enters with a +1/+1 counter on it for each color of mana spent to cast it.", "2/3")
    private val stumbler = Cards.invent("Swarm Stumbler", "{G}", "Creature — Fungus Beast", """
        This creature enters with a +1/+1 counter on it.
        Whenever a creature you control with a +1/+1 counter on it becomes the target of a spell an opponent controls, create a 1/1 green Insect creature token.
        {1}, {T}: Put a +1/+1 counter on this creature.
    """, "0/0")
    private val freeze = Cards.invent("Znr Frost Touch", "{R}", "Instant", "Tap target creature.")
    private val smite = Cards.invent("Znr Smite", "{1}{B}", "Instant", "Destroy target creature.")
    private val ashoya = Cards.invent("Ashoya, Soul of the Glade", "{3}{G}{G}", "Legendary Creature — Elemental", """
        Ashoya's power and toughness are each equal to the number of lands you control.
        Nontoken creatures you control are Forest lands in addition to their other types. (They're still affected by summoning sickness.)
    """, "*/*")
    private val grakmoor = Cards.invent("Grakmoor, Skyfold Ravager", "{1}{B}{G}", "Legendary Creature — Hydra Horror", """
        Grakmoor enters with three +1/+1 counters on it.
        Whenever another creature you control dies, if it had a +1/+1 counter on it, put a +1/+1 counter on Grakmoor.
        When Grakmoor dies, create an X/X black and green Hydra creature token, where X is the number of +1/+1 counters on Grakmoor.
    """, "0/0")
    private val hellion = Cards.invent("Pyrolastic Hellion", "{4}{R}", "Creature — Hellion", """
        When this creature enters, you may return a land you control to its owner's hand. When you do, this creature deals 2 damage to each opponent.
    """, "4/5")
    private val disciple = Cards.invent("Fiend's Disciple", "{2}{B}", "Creature — Human Cleric", """
        When this creature enters, each player sacrifices a creature or planeswalker of their choice.
    """, "3/1")
    private val aliceCub = Cards.invent("Znr Alice Cub", "{1}{B}", "Creature — Bear", "", "2/2")
    private val bobCub = Cards.invent("Znr Bob Cub", "{1}{B}", "Creature — Bear", "", "2/2")
    private val carolCub = Cards.invent("Znr Carol Cub", "{1}{B}", "Creature — Bear", "", "2/2")

    // CR 510.2, 608.2c, 305.1: the exiled top card is played from exile the same turn (a land play)
    @Test
    fun exiledTopCardCanBePlayed() = scenario {
        alice.battlefield(runner)
        alice.library("Forest", "Island")
        hits(runner)
        expect {
            bob.life shouldBe 18
            card("Forest").zone shouldBe Zone.Exile
        }
        advanceTo(TurnStep.PostcombatMain)
        alice.plays("Forest")
        expect { card("Forest").zone shouldBe Zone.Battlefield }
    }

    // CR 614.1c, 122.1, 702.110a, 613.1f: two counters as it enters; menace for creatures with a counter only
    @Test
    fun constrictorGivesMenaceToCreaturesWithCounters() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", cub)
        alice.hand(constrictor)
        alice.casts(constrictor)
        resolveAll()
        expect {
            constrictor.counters(p1p1) shouldBe 2
            constrictor.power shouldBe 2
            constrictor hasKeyword Keyword.Menace.kind
            cub lacksKeyword Keyword.Menace.kind
        }
    }

    // CR 614.1d: enters tapped; 603.1: the draw trigger
    @Test
    fun suppliesEnterTappedAndDraw() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(supplies)
        alice.library("Forest")
        alice.casts(supplies)
        resolveAll()
        expect {
            supplies.tapped shouldBe true
            alice.hand has "Forest"
        }
    }

    // CR 602.2, 701.17a: tap and sacrifice as costs
    @Test
    fun suppliesSacrificeForACard() = scenario {
        alice.battlefield("Plains", "Plains", supplies)
        alice.library("Forest")
        alice.activates(supplies)
        resolveAll()
        expect {
            supplies.zone shouldBe Zone.Graveyard
            alice.hand has "Forest"
        }
    }

    // CR 614.1c, 601.2h: one counter for each color of mana spent: green, white and blue make three
    @Test
    fun clericEntersWithACounterForEachColorSpent() = scenario {
        alice.battlefield("Forest", "Plains", "Plains", "Island", "Island")
        alice.hand(springmoor)
        alice.casts(springmoor, paying = listOf("Forest", "Plains", "Plains", "Island", "Island"))
        resolveAll()
        expect {
            springmoor.counters(p1p1) shouldBe 3
            springmoor.power shouldBe 5
        }
    }

    // CR 115.1, 603.2: only an opponent's spell targeting the creature with a counter makes the token
    @Test
    fun stumblerMakesAnInsectWhenAnOpponentTargetsIt() = scenario(players = 3) {
        alice.battlefield(stumbler, counters = listOf(p1p1 to 1))
        bob.battlefield("Mountain")
        bob.hand(freeze)
        turn(priority = bob)
        bob.casts(freeze, target = stumbler)
        resolveAll()
        expect {
            stumbler.counters(p1p1) shouldBe 1
            alice.battlefield.names.count { it == "Insect Token" } shouldBe 1
        }
    }

    // CR 305.6, 205.3i, 613.1d: each nontoken creature is also a Forest land; Ashoya counts them
    @Test
    fun creaturesBecomeForestLands() = scenario {
        alice.battlefield("Forest", "Forest", ashoya, cub)
        expect {
            cub.types shouldBe listOf(CardType.Creature, CardType.Land)
            cub.subtypes.contains(Subtype("Forest")) shouldBe true
            ashoya.power shouldBe 4
            ashoya.toughness shouldBe 4
        }
    }

    // CR 603.10a, 122.1: a creature that had a counter dies: Grakmoor gets one; its own death makes an X/X token
    @Test
    fun grakmoorGrowsAndLeavesAHydra() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.battlefield(grakmoor, counters = listOf(p1p1 to 3))
        alice.battlefield(cub, counters = listOf(p1p1 to 1))
        alice.hand(smite, smite)
        alice.casts(smite, target = cub)
        resolveAll()
        expect { grakmoor.counters(p1p1) shouldBe 4 }
        alice.casts(smite, target = grakmoor)
        resolveAll()
        expect {
            grakmoor.zone shouldBe Zone.Graveyard
            "Hydra Token".power shouldBe 4
            "Hydra Token".toughness shouldBe 4
        }
    }

    // CR 603.12: the reflexive trigger deals 2 to each of the two opponents when a land was returned
    @Test
    fun hellionDamagesEachOpponentAfterReturningALand() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(hellion)
        alice.casts(hellion)
        resolveAll()
        may(true)
        choose("Mountain")
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.hand has "Mountain"
        }
    }

    // CR 603.12: declining to return a land gives no reflexive trigger
    @Test
    fun hellionDoesNothingWithoutReturningALand() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(hellion)
        alice.casts(hellion)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 701.21a (sacrifice), 101.4 (APNAP choices), 3 players: each player, the caster included, sacrifices one
    @Test
    fun discipleMakesEachPlayerSacrifice() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", aliceCub)
        bob.battlefield(bobCub)
        carol.battlefield(carolCub)
        alice.hand(disciple)
        alice.casts(disciple)
        resolveAll()
        choose(aliceCub)
        choose(bobCub)
        choose(carolCub)
        expect {
            aliceCub.zone shouldBe Zone.Graveyard
            bobCub.zone shouldBe Zone.Graveyard
            carolCub.zone shouldBe Zone.Graveyard
            disciple.zone shouldBe Zone.Battlefield
        }
    }
}
