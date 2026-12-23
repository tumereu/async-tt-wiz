package arcanum.engine.sets.dom

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The DOM cards of chunk 03 that give the engine something new, played: the invented names carry the oracle text of Two-Headed Giant,
 * Urgoros, the Empty One, Darigaaz Reincarnated, The Flame of Keld, Rampaging Cyclops, Demonlord Belzenlok, Navigator's Compass, Sylvan
 * Awakening, Oath of Teferi and Grand Warlord Radha.
 */
class DomChunk03ConditionsAndManaScenariosTest {
    private val ogre = Cards.invent("Twin-Skulled Ogre", "{2}{R}{R}", "Creature — Giant Warrior",
        "Whenever this creature attacks, flip two coins. If both coins come up heads, this creature gains double strike until end of turn. If both coins come up tails, this creature gains menace until end of turn.",
        "4/4")
    private val pennant = Cards.invent("Gambler's Pennant", "{1}", "Artifact", "Whenever you win a coin flip, draw a card.")
    private val vorthas = Cards.invent("Vorthas, the Hollow Wing", "{4}{B}{B}", "Legendary Creature — Specter", """
        Flying
        Whenever Vorthas deals combat damage to a player, that player discards a card at random. If the player can't, you draw a card.
    """, "4/3")
    private val ashgaroth = Cards.invent("Ashgaroth Reborn", "{4}{B}{R}{G}", "Legendary Creature — Dragon", """
        Flying, trample, haste
        If Ashgaroth would die, instead exile it with three egg counters on it.
        At the beginning of your upkeep, if this card is exiled with an egg counter on it, remove an egg counter from it. Then if this card has no egg counters on it, return it to the battlefield.
    """, "7/7")
    private val ember = Cards.invent("The Ember of Tolvar", "{1}{R}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Discard your hand.
        II — Draw two cards.
        III — If a red source you control would deal damage to a permanent or player this turn, it deals that much damage plus 2 to that permanent or player instead.
    """)
    private val cyclops = Cards.invent("Bellowing Cyclops", "{3}{R}", "Creature — Cyclops",
        "This creature gets -2/-0 as long as two or more creatures are blocking it.", "4/4")
    private val morzhul = Cards.invent("Archfiend Morzhul", "{4}{B}{B}", "Legendary Creature — Elder Demon", """
        Flying, trample
        When Archfiend Morzhul enters, exile cards from the top of your library until you exile a nonland card, then put that card into your hand. If the card's mana value is 4 or greater, repeat this process. Archfiend Morzhul deals 1 damage to you for each card put into your hand this way.
    """, "6/6")
    private val sextant = Cards.invent("Wayfinder's Sextant", "{1}", "Artifact", """
        When this artifact enters, you gain 3 life.
        {T}: Until end of turn, target land you control becomes the basic land type of your choice in addition to its other types.
    """)
    private val rousing = Cards.invent("Grovewake Rousing", "{2}{G}", "Sorcery",
        "Until your next turn, all lands you control become 2/2 Elemental creatures with reach, indestructible, and haste. They're still lands.")
    private val vow = Cards.invent("Vow of the Chronomancer", "{3}{W}{U}", "Legendary Enchantment", """
        When Vow of the Chronomancer enters, exile another target permanent you control. Return it to the battlefield under its owner's control at the beginning of the next end step.
        You may activate the loyalty abilities of planeswalkers you control twice each turn rather than only once.
    """)
    private val kaelis = Cards.invent("Kaelis, Tide Seer", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: You gain 2 life.", loyalty = "3")
    private val mirelda = Cards.invent("Grand Raider Mirelda", "{2}{R}{G}", "Legendary Creature — Elf Warrior", """
        Haste
        Whenever one or more creatures you control attack, add that much mana in any combination of {R} and/or {G}. Until end of turn, you don't lose this mana as steps and phases end.
    """, "3/4")
    private val jab = Cards.invent("Kindlespit Jab", "{R}", "Instant", "This spell deals 2 damage to any target.")
    private val dart = Cards.invent("Thornpod Dart", "{G}", "Instant", "This spell deals 2 damage to any target.")
    private val rite = Cards.invent("Gravewhisper Rite", "{1}{B}", "Instant", "Destroy target creature.")
    private val grazer = Cards.invent("Dusthoof Grazer", "{1}{G}", "Creature — Ox", "", "2/2")
    private val sentry = Cards.invent("Stoneward Sentry", "{3}{W}", "Creature — Human Soldier", "", "1/4")
    private val colossus = Cards.invent("Tidal Colossus", "{3}{U}{U}", "Creature — Elemental", "", "5/5")
    private val skimmer = Cards.invent("Reef Skimmer", "{1}{U}", "Creature — Fish", "", "1/1")
    private val egg = CounterKind.Named("egg")

    // CR 705.2: both coins came up heads: double strike; nobody calls these flips, so nobody won one and "whenever you win a coin flip"
    // doesn't trigger
    @Test
    fun twoHeadedGiantBothHeadsGivesDoubleStrikeAndWinsNoFlip() = scenario {
        alice.battlefield(ogre, pennant)
        alice.library(grazer, grazer)
        random(Answer.CoinFlip(true), Answer.CoinFlip(true))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        playOut()
        expect {
            ogre hasKeyword Keyword.DoubleStrike.kind
            ogre lacksKeyword Keyword.Menace.kind
            alice.hand.size shouldBe 0
        }
    }

    // CR 705.2: both tails: menace, no double strike
    @Test
    fun twoHeadedGiantBothTailsGivesMenace() = scenario {
        alice.battlefield(ogre)
        random(Answer.CoinFlip(false), Answer.CoinFlip(false))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        playOut()
        expect {
            ogre hasKeyword Keyword.Menace.kind
            ogre lacksKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 701.9a, 609.3: Bob has no card to discard, so he can't: Alice draws a card
    @Test
    fun urgorosDrawsWhenThePlayerCantDiscard() = scenario(players = 3) {
        alice.battlefield(vorthas)
        alice.library(grazer, grazer)
        carol.hand(skimmer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(vorthas, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            bob.life shouldBe 16
            alice.hand.size shouldBe 1
            carol.hand.size shouldBe 1
        }
    }

    // CR 701.9a: Bob discards his only card at random, so Alice draws nothing
    @Test
    fun urgorosMakesThePlayerDiscardAtRandom() = scenario(players = 3) {
        alice.battlefield(vorthas)
        alice.library(grazer, grazer)
        bob.hand(skimmer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(vorthas, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            bob.graveyard has skimmer
            alice.hand.size shouldBe 0
        }
    }

    // CR 614.1a, 122.6: dying is replaced by exile with three egg counters; CR 113.6, 603.4: the upkeep ability works in exile, on its owner's
    // upkeeps only; CR 400.7: the last counter removed, it returns as a new permanent without counters
    @Test
    fun darigaazHatchesAfterThreeOfItsOwnersUpkeeps() = scenario {
        alice.battlefield(ashgaroth, "Swamp", "Swamp")
        alice.hand(rite)
        alice.casts(rite, target = ashgaroth)
        resolveAll()
        expect {
            ashgaroth.zone shouldBe Zone.Exile
            ashgaroth.counters(egg) shouldBe 3
            alice.graveyard.size shouldBe 1
        }
        beginStep(TurnStep.Upkeep, active = alice)
        playOut()
        expect { ashgaroth.counters(egg) shouldBe 2 }
        beginStep(TurnStep.Upkeep, active = bob)
        playOut()
        expect { ashgaroth.counters(egg) shouldBe 2 }
        beginStep(TurnStep.Upkeep, active = alice)
        playOut()
        expect {
            ashgaroth.zone shouldBe Zone.Exile
            ashgaroth.counters(egg) shouldBe 1
        }
        beginStep(TurnStep.Upkeep, active = alice)
        playOut()
        expect {
            ashgaroth.zone shouldBe Zone.Battlefield
            ashgaroth.controller shouldBe alice.id
            ashgaroth.counters(egg) shouldBe 0
        }
    }

    // CR 614.1a, 611.2a: after chapter III (the Saga then sacrificed, CR 714.4), Alice's red spells deal 2 more to a permanent and to a player;
    // her green spell and Carol's red spell deal what they would (CR 609.7: the spell is the source)
    @Test
    fun flameOfKeldAddsTwoToItsControllersRedSourcesThisTurn() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Forest")
        alice.hand(jab, jab, dart)
        bob.battlefield(sentry)
        carol.battlefield("Mountain")
        carol.hand(jab)
        loreChapter(ember, 3)
        resolveAll()
        expect { alice.graveyard has ember }
        alice.casts(jab, target = sentry)
        resolveAll()
        alice.casts(jab, target = "bob")
        resolveAll()
        alice.casts(dart, target = "bob")
        resolveAll()
        expect {
            bob.graveyard has sentry
            bob.life shouldBe 14
        }
        alice.passes()
        bob.passes()
        carol.casts(jab, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 18 }
    }

    // CR 509.1h, 613.4c: blocked by two creatures, it gets -2/-0
    @Test
    fun rampagingCyclopsGetsMinusTwoBlockedByTwo() = scenario {
        alice.battlefield(cyclops)
        bob.battlefield(grazer, skimmer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cyclops)
        expect { cyclops.power shouldBe 4 }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(grazer to cyclops, skimmer to cyclops)
        expect {
            cyclops.power shouldBe 2
            cyclops.toughness shouldBe 4
        }
    }

    // CR 608.2c: the first nonland card has mana value 5, so the process repeats; the next has 2, so it ends; CR 120.3: one damage event, 1
    // for each card put into Alice's hand this way; the lands turned over stay exiled
    @Test
    fun demonlordBelzenlokRepeatsWhileTheCardCostsFourOrMore() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(morzhul)
        alice.library("Forest", colossus, "Island", skimmer, "Forest", grazer)
        alice.casts(morzhul)
        resolveAll()
        expect {
            alice.hand has colossus
            alice.hand has skimmer
            alice.hand.size shouldBe 2
            alice.exile.size shouldBe 2
            alice.library.size shouldBe 2
            alice.life shouldBe 18
        }
    }

    // CR 205.1b, 305.6: a Forest in addition to its types: the Mountain keeps its type and gains {T}: Add {G}
    @Test
    fun navigatorsCompassAddsABasicLandType() = scenario {
        alice.battlefield(sextant, "Mountain")
        alice.hand(dart)
        alice.activates(sextant, target = "Mountain")
        resolveAll()
        answer(Answer.SubtypeChoice(Subtype("Forest")))
        resolveAll()
        expect {
            assertTrue(card("Mountain").view.characteristics!!.hasSubtype(Subtype("Forest")), "a Forest")
            assertTrue(card("Mountain").view.characteristics!!.hasSubtype(Subtype("Mountain")), "still a Mountain")
        }
        alice.casts(dart, target = "bob", paying = listOf("Mountain:G"))
        resolveAll()
        expect { bob.life shouldBe 18 }
    }

    // CR 611.2c: the lands Alice controlled as it resolved become 2/2 Elemental creatures, still lands (CR 205.1b), with reach, indestructible
    // and haste; a land played later doesn't; CR 611.2b: through the other players' turns until Alice's next turn
    @Test
    fun sylvanAwakeningLastsUntilYourNextTurn() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(rousing, "Mountain")
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.casts(rousing)
        resolveAll()
        alice.plays("Mountain")
        expect {
            card("Forest").types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            assertTrue(card("Forest").view.characteristics!!.hasSubtype(Subtype("Elemental")), "an Elemental")
            assertTrue(card("Forest").view.characteristics!!.hasSubtype(Subtype("Forest")), "still a Forest")
            card("Forest").power shouldBe 2
            card("Forest").toughness shouldBe 2
            card("Forest") hasKeyword Keyword.Reach.kind
            card("Forest") hasKeyword Keyword.Indestructible.kind
            card("Forest") hasKeyword Keyword.Haste.kind
            card("Mountain").types shouldBe listOf(CardType.Land)
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { card("Forest").types.toSet() shouldBe setOf(CardType.Land, CardType.Creature) }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { card("Forest").types shouldBe listOf(CardType.Land) }
    }

    // CR 606.3: with the Vow, a planeswalker Alice controls activates loyalty abilities twice in a turn, not three times
    @Test
    fun oathOfTeferiLetsPlaneswalkersActivateTwice() = scenario {
        alice.battlefield(vow)
        alice.battlefield(kaelis, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(kaelis)
        resolveAll()
        alice.activates(kaelis)
        resolveAll()
        expect {
            alice.life shouldBe 24
            kaelis.counters(CounterKind.Loyalty) shouldBe 5
        }
        assertTrue(runCatching { alice.activates(kaelis) }.isFailure, "a third loyalty ability this turn")
    }

    // CR 603.2c: one trigger for the three attackers, "that much" three mana; CR 106.1b: any mix of red and green; CR 106.4: kept as the
    // steps end
    @Test
    fun grandWarlordRadhaAddsManaForEachAttacker() = scenario(players = 3) {
        alice.battlefield(mirelda, grazer, sentry)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(mirelda, grazer, sentry, defender = "bob")
        resolveAll()
        answer(Answer.ColorChoice(Color.Red))
        answer(Answer.ColorChoice(Color.Green))
        answer(Answer.ColorChoice(Color.Green))
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        expect {
            alice.pool.count { it.color == Color.Red } shouldBe 1
            alice.pool.count { it.color == Color.Green } shouldBe 2
        }
    }
}
