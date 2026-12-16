package arcanum.engine.sets.m20

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** M20 chunk 02a, played: life for milled creature cards, a ban on +1/+1 counters, "spell that targets you", protection, Veil-style
 * hexproof from colours, damage to an entering creature, and a dies trigger that exiles its own card. */
class M20Chunk02aMillProtectionScenariosTest {
    private val buzzard = Cards.invent("Feasting Buzzard", "{2}{B}", "Creature — Bird", """
        Flying
        When this creature enters, mill four cards. You gain 1 life for each creature card milled this way.
    """, "2/2")
    private val scarab = Cards.invent("Rotgrub Scarab", "{1}{B}", "Creature — Insect", """
        Protection from green
        Creatures your opponents control can't have +1/+1 counters put on them.
    """, "1/1")
    private val drake = Cards.invent("Azure Warden Drake", "{1}{U}", "Creature — Drake", """
        Flying
        Protection from red
        Sacrifice this creature: Counter target spell that targets you.
    """, "1/1")
    private val acolyte = Cards.invent("Acolyte of Cleansing Dawn", "{1}{W}", "Creature — Human Cleric", """
        Protection from black
        {2}: Exile target card from a graveyard.
    """, "2/1")
    private val brute = Cards.invent("Adaptive Horned Brute", "{2}{G}{G}", "Creature — Dinosaur", """
        This spell can't be countered.
        Protection from blue
        {G}: This creature gains your choice of reach, trample, or haste until end of turn.
    """, "5/4")
    private val rager = Cards.invent("Unbound Rager", "{1}{R}", "Creature — Human Berserker", """
        Protection from white
        This creature gets +2/+0 as long as it's attacking.
    """, "1/1")
    private val shroud = Cards.invent("Shroud of Midsummer", "{G}", "Instant",
        "Draw a card if an opponent has cast a blue or black spell this turn. Spells you control can't be countered this turn. " +
            "You and permanents you control gain hexproof from blue and from black until end of turn.")
    private val clawfoot = Cards.invent("Ravenous Clawfoot", "{1}{R}", "Creature — Dinosaur", """
        Creature spells you cast cost {1} less to cast.
        Whenever another creature you control enters, this creature deals 2 damage to it. If a Dinosaur is dealt damage this way, this creature gets +2/+0 until end of turn.
    """, "2/3")
    private val paladin = Cards.invent("Paladin of Brambles", "{2}{G}{G}{G}", "Creature — Elemental Knight", """
        Reach
        When this creature enters, reveal the top five cards of your library. Put a land card from among them onto the battlefield and the rest into your graveyard.
        When this creature dies, you may exile it. If you do, put another target card from your graveyard on top of your library.
    """, "5/6")

    private val grazer = Cards.invent("Thicket Grazer", "{1}{G}", "Creature — Beast", "", "2/2")
    private val ram = Cards.invent("Hillside Ram", "{1}{G}", "Creature — Goat", "", "2/2")
    private val elk = Cards.invent("Mossback Elk", "{1}{G}", "Creature — Elk", "", "2/2")
    private val footman = Cards.invent("Dawnguard Footman", "{1}{W}", "Creature — Human Soldier", "", "1/3")
    private val thunderhorn = Cards.invent("Crested Thunderhorn", "{2}{R}", "Creature — Dinosaur", "", "3/3")
    private val sprout = Cards.invent("Budding Sprout", "{G}", "Creature — Plant", """
        Flash
        This creature enters with two +1/+1 counters on it.
    """, "1/1")
    private val blessing = Cards.invent("Communal Blessing", "{G}", "Instant", "Put a +1/+1 counter on each creature.")
    private val prick = Cards.invent("Ashen Prick", "{R}", "Instant", "Ashen Prick deals 2 damage to any target.")
    private val ruinBolt = Cards.invent("Ruin Bolt", "{B}", "Instant", "Destroy target creature.")
    private val quash = Cards.invent("Quash Thought", "{U}", "Instant", "Counter target spell.")
    private val sapping = Cards.invent("Sapping Curse", "{B}", "Instant", "Target opponent loses 2 life.")
    private val ripple = Cards.invent("Ripple of Insight", "{U}", "Instant", "Draw a card.")
    private val whisper = Cards.invent("Verdant Whisper", "{G}", "Instant", "You gain 1 life.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 701.17a, 701.17c, 119.1: four cards milled, two of them creature cards: 2 life
    @Test
    fun buzzardGainsOneLifeForEachCreatureCardMilled() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(buzzard)
        alice.library(grazer, "Island", ram, "Forest", "Plains")
        alice.casts(buzzard)
        allPass()
        allPass()
        expect {
            alice.life shouldBe 22
            alice.graveyard has grazer
            alice.graveyard has ram
            alice.library.size shouldBe 1
        }
    }

    // CR 122.1, 101.2: with three players, the counters of one instruction go on its controller's creatures only; each opponent's creatures get none
    @Test
    fun scarabKeepsCountersOffEveryOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield("Forest", scarab, ram)
        bob.battlefield(grazer)
        carol.battlefield(elk)
        alice.hand(blessing)
        alice.casts(blessing)
        allPass()
        expect {
            card(ram).counters(p1p1) shouldBe 1
            card(scarab).counters(p1p1) shouldBe 1
            card(grazer).counters(p1p1) shouldBe 0
            card(elk).counters(p1p1) shouldBe 0
        }
    }

    // CR 122.6, 614.1c: an opponent's creature that would enter with +1/+1 counters enters without them
    @Test
    fun scarabsOpponentsCreatureEntersWithoutItsCounters() = scenario {
        alice.battlefield(scarab)
        bob.battlefield("Forest")
        bob.hand(sprout)
        alice.passes()
        bob.casts(sprout)
        allPass()
        expect {
            card(sprout).zone shouldBe Zone.Battlefield
            card(sprout).counters(p1p1) shouldBe 0
            card(sprout).power shouldBe 1
        }
    }

    // CR 115.1, 701.6a: a spell that targets the drake's controller is countered
    @Test
    fun drakeCountersASpellThatTargetsYou() = scenario(players = 3) {
        turn(1, active = bob)
        alice.battlefield(drake)
        bob.battlefield("Mountain")
        bob.hand(prick)
        bob.casts(prick, target = "alice")
        bob.passes()
        carol.passes()
        alice.activates(drake, target = prick)
        allPass()
        expect {
            alice.life shouldBe 20
            bob.graveyard has prick
            alice.graveyard has drake
        }
    }

    // CR 115.1: a spell that targets another player isn't "a spell that targets you", so the drake has no legal target
    @Test
    fun drakeCantCounterASpellThatTargetsAnotherPlayer() = scenario(players = 3) {
        turn(1, active = bob)
        alice.battlefield(drake)
        bob.battlefield("Mountain")
        bob.hand(prick)
        bob.casts(prick, target = "carol")
        bob.passes()
        carol.passes()
        assertFails { alice.activates(drake, target = prick) }
    }

    // CR 702.16b: protection from black: a black spell can't target it; a spell of another colour can
    @Test
    fun acolyteCantBeTargetedByBlackSpells() = scenario {
        alice.battlefield(acolyte)
        bob.battlefield("Swamp", "Mountain")
        bob.hand(ruinBolt, prick)
        alice.passes()
        assertFails { bob.casts(ruinBolt, target = acolyte) }
        bob.casts(prick, target = acolyte)
        allPass()
        expect { alice.graveyard has acolyte }
    }

    // CR 101.2: a counterspell may target it but doesn't counter it; CR 608.2d: the controller chooses haste as the ability resolves
    @Test
    fun bruteCantBeCounteredAndGainsTheChosenKeyword() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(brute)
        bob.battlefield("Island")
        bob.hand(quash)
        alice.casts(brute)
        alice.passes()
        bob.casts(quash, target = brute)
        allPass()
        allPass()
        expect {
            card(brute).zone shouldBe Zone.Battlefield
            bob.graveyard has quash
        }
        alice.activates(brute)
        allPass()
        answer(Answer.Option(decision<Decision.ChooseOption>().options.first { it == "haste" }))
        expect {
            brute hasKeyword Keyword.Haste.kind
            brute lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 702.16b (can't be blocked by white creatures), 611.3a: +2/+0 only while attacking, so it kills a 2/2 blocker
    @Test
    fun ragerCantBeBlockedByWhiteCreaturesAndHitsForThree() = scenario {
        alice.battlefield(rager)
        bob.battlefield(footman, grazer)
        expect { card(rager).power shouldBe 1 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rager)
        expect { card(rager).power shouldBe 3 }
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(footman to rager) }
        bob.blocks(grazer to rager)
        advanceTo(TurnStep.CombatDamage)
        allPass()
        expect { bob.graveyard has grazer }
    }

    // CR 608.2c: an opponent cast a blue spell this turn: draw; CR 702.11d: no black spell of an opponent can target you or your creature;
    // CR 101.2, 611.2c: a spell you cast after it resolved can't be countered either
    @Test
    fun shroudDrawsAndProtectsYouYourPermanentsAndLaterSpells() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", ram)
        alice.hand(shroud, grazer)
        alice.library("Plains", "Plains")
        bob.battlefield("Island", "Island", "Swamp", "Swamp", "Mountain")
        bob.hand(ripple, ruinBolt, sapping, quash, prick)
        bob.library("Island")
        alice.passes()
        bob.casts(ripple)
        allPass()
        alice.casts(shroud)
        allPass()
        expect { alice.hand.size shouldBe 2 }
        alice.passes()
        assertFails { bob.casts(ruinBolt, target = ram) }
        assertFails { bob.casts(sapping, target = "alice") }
        // a red spell still can
        bob.casts(prick, target = "alice")
        allPass()
        expect { alice.life shouldBe 18 }
        alice.casts(grazer)
        alice.passes()
        bob.casts(quash, target = grazer)
        allPass()
        allPass()
        expect { card(grazer).zone shouldBe Zone.Battlefield }
    }

    // CR 608.2c: no opponent cast a blue or black spell this turn (only a green one): no card
    @Test
    fun shroudDrawsNothingAfterOnlyAGreenSpell() = scenario {
        alice.battlefield("Forest")
        alice.hand(shroud)
        alice.library("Plains")
        bob.battlefield("Forest")
        bob.hand(whisper)
        alice.passes()
        bob.casts(whisper)
        allPass()
        alice.casts(shroud)
        allPass()
        expect { alice.hand.size shouldBe 0 }
    }

    // CR 601.2f (a Dinosaur for {2}), 603.2, 608.2c: the Dinosaur that entered is dealt 2 damage, so the clawfoot gets +2/+0
    @Test
    fun clawfootHurtsAnEnteringDinosaurAndGrows() = scenario {
        alice.battlefield("Mountain", "Mountain", clawfoot)
        alice.hand(thunderhorn)
        alice.casts(thunderhorn)
        allPass()
        allPass()
        expect {
            card(thunderhorn).zone shouldBe Zone.Battlefield
            card(thunderhorn).view.obj?.damage shouldBe 2
            card(clawfoot).power shouldBe 4
        }
    }

    // CR 608.2c: a creature that isn't a Dinosaur is dealt the damage (and dies, CR 704.5g), with no bonus
    @Test
    fun clawfootGetsNothingFromANonDinosaur() = scenario {
        alice.battlefield("Forest", clawfoot)
        alice.hand(grazer)
        alice.casts(grazer)
        allPass()
        allPass()
        expect {
            alice.graveyard has grazer
            card(clawfoot).power shouldBe 2
        }
    }

    // CR 603.6c, 603.10a, 400.7: the dying paladin's own card isn't "another target card"; exiled, it puts the chosen card on top of the library
    @Test
    fun paladinExilesItselfToPutAnotherCardOnTop() = scenario {
        alice.battlefield("Swamp", paladin)
        alice.graveyard(grazer)
        alice.library("Plains")
        alice.hand(ruinBolt)
        alice.casts(ruinBolt, target = paladin)
        allPass()
        val offered = decision<Decision.Targets>().options
        assertTrue(target(grazer) in offered)
        assertFalse(target(paladin) in offered)
        playOut(grazer)
        expect {
            alice.exile has paladin
            alice.library.names.first() shouldBe grazer
        }
    }
}
