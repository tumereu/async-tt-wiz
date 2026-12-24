package arcanum.engine.sets.hou

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/** Hour of Devastation chunk 01 in play: a spell costing {2} less for each card its caster cycled or discarded this turn, an attack forced on
 * one opponent's creatures that then stay tapped through that player's next untap step, a Desert entering tapped, an opponent's ability
 * countered by cycling, and a creature growing with the cards with cycling (typecycling too) in its controller's graveyard. */
class HouChunk01CyclingScenariosTest {
    private val golem = Cards.invent("Emptied Golem", "{5}", "Artifact Creature — Golem", """
        This spell costs {2} less to cast for each card you've cycled or discarded this turn.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent(), "4/4")
    private val dangers = Cards.invent("Illusory Dangers", "{2}{U}{U}", "Instant", """
        Creatures target opponent controls attack this turn if able. During that player's next untap step, creatures they control don't untap.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val dunes = Cards.invent("Dunes of Ash", null, "Land — Desert", """
        This land enters tapped.
        {T}: Add {R}.
        Cycling {1}{R} ({1}{R}, Discard this card: Draw a card.)
    """.trimIndent())
    private val interceptor = Cards.invent("Deft Interceptor", "{2}{U}", "Creature — Bird Wizard", """
        Flash
        Flying
        Cycling {2}{U} ({2}{U}, Discard this card: Draw a card.)
        When you cycle this card, counter target activated or triggered ability you don't control.
    """.trimIndent(), "3/1")
    private val emanation = Cards.invent("Foul Emanation", "{1}{B}", "Creature — Horror", """
        This creature gets +1/+0 for each card with cycling in your graveyard.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent(), "0/4")

    private val wisp = Cards.invent("Hou01 Sand Wisp", "{1}{U}", "Creature — Spirit", "Cycling {2} ({2}, Discard this card: Draw a card.)", "1/1")
    private val bogWisp = Cards.invent("Hou01 Bog Wisp", "{1}{B}", "Creature — Spirit", "Cycling {2} ({2}, Discard this card: Draw a card.)", "1/1")
    private val shambler = Cards.invent("Hou01 Bog Shambler", "{4}{B}", "Creature — Zombie",
        "Swampcycling {2} ({2}, Discard this card: Search your library for a Swamp card, reveal it, put it into your hand, then shuffle.)", "4/4")
    private val study = Cards.invent("Hou01 Hasty Study", "{U}", "Sorcery", "Draw two cards, then discard two cards.")
    private val bear = Cards.invent("Hou01 Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hou01 Hill Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val carolBear = Cards.invent("Hou01 Glade Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val raider = Cards.invent("Hou01 Dune Raider", "{R}", "Creature — Human Warrior", "Haste", "1/1")
    private val spark = Cards.invent("Hou01 Spark", "{R}", "Instant", "Hou01 Spark deals 2 damage to any target.")
    private val reefPinger = Cards.invent("Hou01 Reef Pinger", "{1}", "Creature — Construct", "{T}: Hou01 Reef Pinger deals 1 damage to any target.", "1/1")
    private val cliffPinger = Cards.invent("Hou01 Cliff Pinger", "{1}", "Creature — Construct", "{T}: Hou01 Cliff Pinger deals 1 damage to any target.", "1/1")

    // CR 702.29a, 702.29c: cycling a card discards it; CR 702.29d: the cycled card counts once, so the Golem costs {3} (CR 601.2f)
    @Test
    fun golemCostsTwoLessForACycledCard() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(golem, wisp)
        alice.library("Island")
        alice.activates(wisp)
        resolveAll()
        alice.casts(golem)
        resolveAll()
        expect {
            alice.battlefield has golem
            alice.hand has "Island"
            (0..5).count { card("Mountain", it).tapped } shouldBe 5
        }
    }

    // CR 701.9a, 601.2f: each of the two cards a spell made Alice discard counts, so the Golem costs {1}; Bob's cycled card is his, not hers
    @Test
    fun golemCountsEachCardItsCasterDiscardedButNotAnOpponents() = scenario {
        alice.battlefield("Island", "Mountain", "Mountain")
        alice.hand(golem, study, bear, ogre)
        alice.library("Plains", "Plains")
        bob.battlefield("Swamp", "Swamp")
        bob.hand(bogWisp)
        bob.library("Swamp")
        alice.casts(study)
        resolveAll()
        alice.chooses(bear, ogre)
        resolveAll()
        alice.passes()
        bob.activates(bogWisp)
        resolveAll()
        expect { bob.graveyard has bogWisp }
        alice.casts(golem)
        resolveAll()
        expect {
            alice.battlefield has golem
            (0..1).count { card("Mountain", it).tapped } shouldBe 1
        }
    }

    // CR 508.1d, 611.2c: every creature Bob controls this turn must attack, the hasty one he casts after it resolved too; CR 502.3: in his next
    // untap step his creatures stay tapped while Carol's untapped in hers, and they untap in the one after; 3 players
    @Test
    fun dangersForceAnAttackAndKeepThatPlayersCreaturesTappedThroughTheirNextUntap() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(dangers)
        bob.battlefield(bear, ogre, "Mountain")
        bob.hand(raider)
        carol.battlefield(carolBear, tapped = true)
        listOf(alice, bob, carol).forEach { it.library("Plains", "Plains", "Plains") }
        turn(number = 2, active = bob, priority = alice)
        alice.casts(dangers, target = "bob")
        resolveAll()
        bob.casts(raider)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { bob.attacks(bear, ogre, defender = "alice") }
        bob.attacks(bear, ogre, raider, defender = "alice")
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            alice.life shouldBe 14
            carolBear.tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect { listOf(bear, ogre, raider).count { it.tapped } shouldBe 3 }
        advanceTo(TurnStep.Upkeep, turn = 8)
        expect { listOf(bear, ogre, raider).count { it.tapped } shouldBe 0 }
    }

    // CR 614.1d: the Desert enters tapped; CR 502.3, 605.1a: untapped in Alice's next untap step, it pays the {R}
    @Test
    fun dunesEnterTappedAndTapForRedNextTurn() = scenario {
        alice.hand(dunes, spark)
        bob.battlefield(bear)
        listOf(alice, bob).forEach { it.library("Plains", "Plains") }
        alice.plays(dunes)
        expect { dunes.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.casts(spark, target = bear)
        resolveAll()
        expect {
            bob.graveyard has bear
            dunes.tapped shouldBe true
        }
    }

    // CR 702.29c: cycling it triggers; CR 701.6a: Bob's activated ability is countered, Carol's still deals its damage; Alice's own cycling
    // ability on the Stack is no target ("you don't control"); 3 players
    @Test
    fun interceptorCountersAnOpponentsAbilityButNotItsControllers() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(interceptor)
        alice.library("Plains")
        bob.battlefield(reefPinger)
        carol.battlefield(cliffPinger)
        turn(number = 2, active = bob)
        bob.activates(reefPinger, target = "alice")
        bob.passes()
        carol.activates(cliffPinger, target = "alice")
        carol.passes()
        alice.activates(interceptor)
        val asked = pending as? Decision.Targets ?: fail("No target asked: $pending")
        val bobs = state.stack.first { state.stackItems[it]?.controller == bob.id }
        val carols = state.stack.first { state.stackItems[it]?.controller == carol.id }
        val alices = state.stack.first { state.stackItems[it]?.let { s -> s.controller == alice.id && s.kind == StackItemKind.Activated } == true }
        assertTrue(TargetRef.Object(bobs) in asked.options && TargetRef.Object(carols) in asked.options, "opponents' abilities: ${asked.options}")
        assertFalse(TargetRef.Object(alices) in asked.options, "Alice's own cycling ability offered")
        answer(Answer.Targets(listOf(TargetRef.Object(bobs))))
        resolveAll()
        expect {
            alice.life shouldBe 19
            alice.hand has "Plains"
            alice.graveyard has interceptor
        }
    }

    // CR 613.4c: +1/+0 for each card with cycling in Alice's graveyard, the swampcycling card one of them (CR 702.29f); her plain card and Bob's
    // cycling card don't count
    @Test
    fun emanationCountsCyclingAndTypecyclingCardsInItsControllersGraveyard() = scenario {
        alice.battlefield(emanation)
        alice.graveyard(wisp, shambler, bear)
        bob.graveyard(bogWisp)
        expect {
            emanation.power shouldBe 2
            emanation.toughness shouldBe 4
        }
    }
}
