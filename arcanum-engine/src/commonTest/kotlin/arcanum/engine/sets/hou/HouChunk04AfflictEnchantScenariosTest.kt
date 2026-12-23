package arcanum.engine.sets.hou

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Hour of Devastation chunk 04 in play: afflict for the player a creature attacks, once however many block it (3 players); a creature shrunk
 * by each opponent's spell that sheds all its -1/-1 counters after dealing combat damage; a free instant or sorcery cast from hand when an
 * attacker isn't blocked; red mana for all the life the opponents lost this turn (3 players); a curse milling as many cards as were put into
 * its player's graveyard this turn (3 players); a curse turning its player's creatures into 1/1s without abilities and stopping that player's
 * activated abilities but mana and loyalty ones (3 players); an Aura's enters trigger needing a Desert you control or in your graveyard; a curse
 * taking 3 life at its player's upkeep unless they sacrifice a nonland permanent or discard (3 players). */
class HouChunk04AfflictEnchantScenariosTest {
    private val m1m1 = CounterKind.PowerToughness(-1, -1)

    private val ravager = Cards.invent("Hou04 Vanguard Ravager", "{3}{R}", "Creature — Zombie Minotaur Warrior", """
        Afflict 2 (Whenever this creature becomes blocked, defending player loses 2 life.)
        {1}{R}: This creature gets +1/+0 until end of turn.
    """.trimIndent(), "3/3")
    private val devourer = Cards.invent("Hou04 Devourer Eternal", "{2}{B}", "Creature — Zombie Crocodile Demon", """
        Afflict 3 (Whenever this creature becomes blocked, defending player loses 3 life.)
        Whenever an opponent casts a spell, put a -1/-1 counter on this creature.
        Whenever this creature deals combat damage to a player, remove all -1/-1 counters from it.
    """.trimIndent(), "5/5")
    private val pyreEternal = Cards.invent("Hou04 Pyre Eternal", "{3}{R}", "Creature — Zombie Jackal Cleric", """
        Afflict 4 (Whenever this creature becomes blocked, defending player loses 4 life.)
        Whenever this creature attacks and isn't blocked, you may cast an instant or sorcery spell from your hand without paying its mana cost.
    """.trimIndent(), "1/4")
    private val kherat = Cards.invent("Hou04 Kherat, the Undying", "{3}{R}{R}", "Legendary Creature — Zombie Minotaur Warrior", """
        Afflict 3 (Whenever this creature becomes blocked, defending player loses 3 life.)
        At the beginning of each of your postcombat main phases, add {R} for each 1 life your opponents have lost this turn.
    """.trimIndent(), "4/6")
    private val unraveling = Cards.invent("Hou04 Unraveling Mind", "{2}{U}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of each end step, enchanted player mills X cards, where X is the number of cards put into their graveyard from anywhere this turn.
    """.trimIndent())
    private val radiance = Cards.invent("Hou04 Crushing Radiance", "{6}{W}{W}", "Enchantment — Aura Curse", """
        Enchant player
        Creatures enchanted player controls lose all abilities and have base power and toughness 1/1.
        Enchanted player can't activate abilities that aren't mana abilities or loyalty abilities.
    """.trimIndent())
    private val drought = Cards.invent("Hou04 Endless Drought", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, if you control a Desert or there is a Desert card in your graveyard, tap enchanted creature.
        Enchanted creature doesn't untap during its controller's untap step.
    """.trimIndent())
    private val duneGrip = Cards.invent("Hou04 Dune's Grip", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, if you control a Desert or there is a Desert card in your graveyard, you gain 3 life.
        Enchanted creature can't attack or block, and its activated abilities can't be activated.
    """.trimIndent())
    private val beetles = Cards.invent("Hou04 Plague of Beetles", "{3}{B}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of enchanted player's upkeep, that player loses 3 life unless they sacrifice a nonland permanent of their choice or discard a card.
    """.trimIndent())

    private val dune = Cards.invent("Hou04 Shifting Dune", null, "Land — Desert", "{T}: Add {C}.")
    private val bear = Cards.invent("Hou04 Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elk = Cards.invent("Hou04 Hill Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val drake = Cards.invent("Hou04 Sky Drake", "{2}{U}", "Creature — Drake", "Flying", "3/3")
    private val carolDrake = Cards.invent("Hou04 Cloud Drake", "{2}{U}", "Creature — Drake", "Flying", "3/3")
    private val relic = Cards.invent("Hou04 Life Relic", "{1}", "Artifact", "{T}: You gain 1 life.")
    private val carolRelic = Cards.invent("Hou04 Second Life Relic", "{1}", "Artifact", "{T}: You gain 1 life.")
    private val sage = Cards.invent("Hou04 Sage of Dunes", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 2 life.", loyalty = "3")
    private val idol = Cards.invent("Hou04 Stone Idol", "{2}", "Artifact", "")
    private val insight = Cards.invent("Hou04 Insight", "{U}", "Instant", "Draw a card.")
    private val secondInsight = Cards.invent("Hou04 Second Insight", "{U}", "Instant", "Draw a card.")
    private val thirdInsight = Cards.invent("Hou04 Third Insight", "{U}", "Instant", "Draw a card.")
    private val sift = Cards.invent("Hou04 Mind Sift", "{1}{U}", "Sorcery", "Target player mills two cards.")
    private val finalWord = Cards.invent("Hou04 Final Word", "{1}{B}", "Instant", "Destroy target creature.")
    private val secondWord = Cards.invent("Hou04 Second Final Word", "{1}{B}", "Instant", "Destroy target creature.")
    private val leeching = Cards.invent("Hou04 Leeching", "{1}{B}", "Sorcery", "Each opponent loses 2 life. You lose 1 life.")
    private val burst = Cards.invent("Hou04 Lava Burst", "{4}{R}{R}", "Sorcery", "Hou04 Lava Burst deals 3 damage to any target.")

    /** Libraries for [players] to draw from as turns pass. */
    private fun libraries(vararg players: ScenarioPlayer) = players.forEach { it.library("Plains", "Plains", "Plains", "Plains", "Plains", "Plains") }

    // CR 702.130a, 509.3c: blocked by two creatures, afflict triggers once; CR 508.5, 508.5a: the defending player is the one it attacks (carol),
    // not the other opponent
    @Test
    fun afflictTakesLifeFromTheAttackedPlayerOnce() = scenario(players = 3) {
        alice.battlefield(ravager)
        carol.battlefield(bear, elk)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ravager, defender = "carol")
        allPass()
        carol.blocks(bear to ravager, elk to ravager)
        resolveAll()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    // CR 702.130a: an unblocked attacker's afflict doesn't trigger, only its combat damage is dealt (CR 510.2)
    @Test
    fun afflictDoesntTriggerUnblocked() = scenario {
        alice.battlefield(ravager)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ravager)
        allPass()
        bob.blocks()
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 17 }
    }

    // CR 603.2, 601.2i: each spell an opponent casts puts a -1/-1 counter on it (bob's and carol's), its controller's own spell doesn't
    @Test
    fun devourerShrinksForEachOpponentsSpell() = scenario(players = 3) {
        alice.battlefield(devourer, "Island")
        bob.battlefield("Island")
        carol.battlefield("Island")
        alice.hand(insight)
        bob.hand(secondInsight)
        carol.hand(thirdInsight)
        libraries(alice, bob, carol)
        alice.casts(insight)
        alice.passes()
        bob.casts(secondInsight)
        bob.passes()
        carol.casts(thirdInsight)
        resolveAll()
        expect {
            devourer.counters(m1m1) shouldBe 2
            devourer.power shouldBe 3
            alice.graveyard has insight
            bob.graveyard has secondInsight
            carol.graveyard has thirdInsight
        }
    }

    // CR 510.2: it deals combat damage with its power then (5 minus two -1/-1 counters: 3); CR 603.2, 122.1a: then every -1/-1 counter on it is
    // removed, so it's 5/5 again
    @Test
    fun devourerShedsItsCountersAfterHittingAPlayer() = scenario {
        alice.battlefield(devourer, counters = listOf(m1m1 to 2))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(devourer)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 17
            devourer.counters(m1m1) shouldBe 0
            devourer.power shouldBe 5
        }
    }

    // CR 509.3g: no blocker declared for it; CR 608.2g, 601.2a: the sorcery is cast while the trigger resolves, during combat (timing ignored),
    // without paying its mana cost (CR 118.9)
    @Test
    fun pyreEternalCastsASorceryFreeWhenUnblocked() = scenario {
        alice.battlefield(pyreEternal)
        alice.hand(burst)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pyreEternal)
        allPass()
        bob.blocks()
        playOut(burst, "bob")
        expect {
            alice.graveyard has burst
            bob.life shouldBe 17
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 16 }
    }

    // CR 509.3g: blocked, it doesn't trigger: the sorcery stays in hand
    @Test
    fun pyreEternalBlockedCastsNothing() = scenario {
        alice.battlefield(pyreEternal)
        alice.hand(burst)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pyreEternal)
        allPass()
        bob.blocks(bear to pyreEternal)
        resolveAll()
        expect {
            alice.hand has burst
            bob.life shouldBe 16
        }
    }

    // CR 505.1a, 119.3: as the postcombat main phase begins, one {R} for each 1 life the opponents together lost this turn (bob 2, carol 2), not
    // the life its controller lost; the mana is added as the ability resolves (CR 106.4) and stays through that phase (CR 500.5)
    @Test
    fun kheratAddsRedForTheLifeOpponentsLost() = scenario(players = 3) {
        alice.battlefield(kherat, "Swamp", "Swamp")
        alice.hand(leeching)
        alice.casts(leeching)
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 19
        }
        advanceTo(TurnStep.PostcombatMain)
        resolveAll()
        expect { alice.pool.map { it.color } shouldBe listOf<Color?>(Color.Red, Color.Red, Color.Red, Color.Red) }
    }

    // CR 303.4e, 513.1: at the end step, the enchanted player (bob) mills one card for each card put into his graveyard this turn from anywhere
    // (two milled, one creature destroyed), counted as it resolves (CR 608.2h); carol's dead creature and alice's own spells count for nobody
    @Test
    fun unravelingMindMillsWhatWentToItsPlayersGraveyard() = scenario(players = 3) {
        alice.battlefield(unraveling, "Island", "Island", "Island", "Swamp", "Swamp", "Swamp", "Swamp")
        attach(unraveling, "bob")
        alice.hand(sift, finalWord, secondWord)
        bob.battlefield(bear)
        carol.battlefield(elk)
        libraries(bob, carol)
        alice.casts(sift, target = "bob")
        resolveAll()
        alice.casts(finalWord, target = bear)
        resolveAll()
        alice.casts(secondWord, target = elk)
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 3
            carol.graveyard.size shouldBe 1
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 6
            bob.library.size shouldBe 1
            carol.library.size shouldBe 6
        }
    }

    // CR 303.4e, 613.1f (layer 6), 613.4b (layer 7b): the enchanted player's creatures are 1/1s without abilities, another player's aren't;
    // CR 602.5, 605.1a, 606.3: that player may still activate mana abilities and loyalty abilities, nothing else, while carol may
    @Test
    fun crushingRadianceShrinksAndSilencesItsPlayer() = scenario(players = 3) {
        alice.battlefield(radiance)
        attach(radiance, "bob")
        bob.battlefield(drake, relic, "Forest")
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        carol.battlefield(carolDrake, carolRelic)
        libraries(alice, bob, carol)
        expect {
            drake.power shouldBe 1
            drake.toughness shouldBe 1
            drake lacksKeyword Keyword.Flying.kind
            carolDrake.power shouldBe 3
            carolDrake hasKeyword Keyword.Flying.kind
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        val activations = Engine.options(state, bob.id).filterIsInstance<Input.Activate>().map { it.source }.toSet()
        assertTrue(card(relic) !in activations, "the relic's ability isn't a mana or loyalty ability")
        assertFailsWith<IllegalArgumentException> { bob.activates(relic) }
        bob.activates("Forest")
        bob.activates(sage)
        resolveAll()
        expect {
            bob.life shouldBe 22
            bob.pool.size shouldBe 1
        }
    }

    // CR 603.4: a Desert card only in your graveyard meets the intervening if, so the enchanted creature is tapped
    @Test
    fun endlessDroughtTapsWithADesertInYourGraveyard() = scenario {
        alice.battlefield("Island", "Island")
        alice.graveyard(dune)
        alice.hand(drought)
        bob.battlefield(bear, elk)
        alice.casts(drought, target = bear)
        resolveAll()
        expect { bear.tapped shouldBe true }
    }

    // CR 603.4: a Desert in another player's graveyard isn't one in yours, and none is on your battlefield: no trigger, the creature stays
    // untapped
    @Test
    fun endlessDroughtNeedsYourDesert() = scenario {
        alice.battlefield("Island", "Island")
        bob.graveyard(dune)
        alice.hand(drought)
        bob.battlefield(bear, elk)
        alice.casts(drought, target = bear)
        resolveAll()
        expect {
            alice.battlefield has drought
            bear.tapped shouldBe false
        }
    }

    // CR 603.4: a Desert you control meets it too
    @Test
    fun dunesGripGainsLifeWithADesertYouControl() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", dune)
        alice.hand(duneGrip)
        bob.battlefield(bear, elk)
        alice.casts(duneGrip, target = bear)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 303.4e, 503.1: at the enchanted player's upkeep only (bob's, not carol's), that player gives up a card or a nonland permanent, or loses
    // 3 life when he has neither (CR 118.12a)
    @Test
    fun plagueOfBeetlesTakesLifeAtItsPlayersUpkeep() = scenario(players = 3) {
        alice.battlefield(beetles)
        attach(beetles, "bob")
        libraries(alice, bob, carol)
        bob.battlefield("Forest")
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut()
        expect { bob.life shouldBe 17 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            carol.life shouldBe 20
            bob.life shouldBe 17
        }
    }

    // CR 118.12a: bob sacrifices his nonland permanent instead of losing 3 life
    @Test
    fun plagueOfBeetlesSacrificeInstead() = scenario(players = 3) {
        alice.battlefield(beetles)
        attach(beetles, "bob")
        libraries(alice, bob, carol)
        bob.battlefield(idol, "Forest")
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        may(true)
        if (pending is Decision.ChooseOption) option("Sacrifice")
        if (pending is Decision.ChooseObjects) bob.chooses(idol)
        resolveAll()
        expect {
            bob.life shouldBe 20
            bob.graveyard has idol
            bob.battlefield has "Forest"
        }
    }
}
